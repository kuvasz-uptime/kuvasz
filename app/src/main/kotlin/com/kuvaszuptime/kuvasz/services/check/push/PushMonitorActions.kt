package com.kuvaszuptime.kuvasz.services.check.push

import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.handlers.DatabaseEventHandler
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.pojos.PushMonitor
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.models.MonitorDuplicatedException
import com.kuvaszuptime.kuvasz.models.MonitorNotFoundException
import com.kuvaszuptime.kuvasz.models.dto.event.EventSortField
import com.kuvaszuptime.kuvasz.models.dto.event.PushUptimeEventDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.PushMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.monitorId
import com.kuvaszuptime.kuvasz.models.dto.monitor.monitorsWithCategory
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatSortField
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorCreateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorSortField
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorStatsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorUpdateDto
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPagePushMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.events.PushMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.PushMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.monitor.CategoryFilter
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.pagination.ListDefaults
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.models.pagination.Sorting
import com.kuvaszuptime.kuvasz.repositories.PushUptimeEventRepository
import com.kuvaszuptime.kuvasz.repositories.StatusPageRepository
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.services.StatCalculator
import com.kuvaszuptime.kuvasz.services.check.isDownNow
import com.kuvaszuptime.kuvasz.services.integrations.IntegrationRepository
import com.kuvaszuptime.kuvasz.services.maintenance.MaintenanceWindowService
import com.kuvaszuptime.kuvasz.services.monitor.MonitorActions
import com.kuvaszuptime.kuvasz.services.monitor.historyPeriodOf
import com.kuvaszuptime.kuvasz.services.statuspage.StatusPageCacheInvalidator
import com.kuvaszuptime.kuvasz.services.statuspage.StatusPageMonitorDataProvider
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import com.kuvaszuptime.kuvasz.util.transactionResultWithError
import com.kuvaszuptime.kuvasz.validation.IntegrationIdValidator
import io.micronaut.validation.validator.Validator
import jakarta.inject.Singleton
import org.jooq.DSLContext
import org.jooq.SortField
import tools.jackson.databind.node.ObjectNode
import java.time.Duration
import java.time.OffsetDateTime

@Singleton
@Suppress("TooManyFunctions")
class PushMonitorActions(
    private val uptimeEventRepository: PushUptimeEventRepository,
    private val dslContext: DSLContext,
    validator: Validator,
    integrationIdValidator: IntegrationIdValidator,
    private val integrationRepository: IntegrationRepository,
    private val eventDispatcher: EventDispatcher,
    statCalculator: StatCalculator,
    maintenanceWindowService: MaintenanceWindowService,
    statusPageRepository: StatusPageRepository,
    appConfig: AppConfig,
    private val databaseEventHandler: DatabaseEventHandler,
    monitorTypeSupport: PushMonitorTypeSupport,
    statusPageCacheInvalidator: StatusPageCacheInvalidator,
) : StatusPageMonitorDataProvider,
    MonitorActions<PushMonitorRecord, PushMonitorDetailsDto>(
        dslContext,
        appConfig,
        statusPageRepository,
        eventDispatcher,
        statCalculator,
        maintenanceWindowService,
        monitorTypeSupport,
        validator,
        integrationIdValidator,
        statusPageCacheInvalidator,
    ) {

    private val monitorRepository = monitorTypeSupport.repository
    private val pendingFailureRepository = monitorTypeSupport.pendingFailureRepository
    private val heartbeatLogRepository = monitorTypeSupport.heartbeatLogRepository
    private val typeSupport = monitorTypeSupport

    fun getMonitorDetails(monitorId: Long): PushMonitorDetailsDto {
        val monitorFromRepo =
            monitorRepository.getMonitorWithDetails(monitorId) ?: throw MonitorNotFoundException(monitorId)
        val windows =
            maintenanceWindowService.getWindowsForMonitor(monitorFromRepo.monitorId(), monitorFromRepo.category)
        return monitorFromRepo.copy(
            effectiveIntegrations = integrationRepository
                .getEffectiveIntegrations(monitorFromRepo.integrations)
                .toSet(),
            maintenanceWindows = windows,
            inMaintenance = windows.any { it.active },
        )
    }

    /**
     * Updates the last heartbeat on the push monitor that matches the given client secret and dispatches an UP event
     * conditionally in case the monitor is enabled
     */
    fun updateLastHeartbeat(clientSecret: String, timestamp: OffsetDateTime): PushMonitorRecord? {
        val event = dslContext.transactionResultWithError { config ->
            val txCtx = config.dsl()
            monitorRepository.updateLastHeartbeat(clientSecret, timestamp, txCtx)
                ?.takeIf { it.enabled }
                ?.let { updatedMonitor ->
                    if (updatedMonitor.heartbeatHistoryEnabled) {
                        heartbeatLogRepository.insertLog(
                            updatedMonitor.id,
                            PushHeartbeatType.HEARTBEAT,
                            error = null,
                            createdAt = timestamp,
                            txCtx = txCtx,
                        )
                    }
                    PushMonitorUpEvent(
                        monitor = updatedMonitor,
                        previousEvent = uptimeEventRepository.getPreviousEventByMonitorId(updatedMonitor.id, txCtx),
                    ).also { event ->
                        pendingFailureRepository.deleteByMonitorId(event.monitor.id, txCtx)
                        databaseEventHandler.handleUptimeMonitorEvent(event, txCtx)
                    }
                }
        }
        // Only after the commit, so that the handlers can see the persisted event from their own connections
        event?.let { upEvent -> eventDispatcher.dispatch(upEvent) }

        return event?.monitor
    }

    fun getMonitorsWithDetails(
        enabled: Boolean? = null,
        uptimeStatus: List<UptimeStatus> = emptyList(),
        sortedBy: SortField<*>? = null,
        categoryFilter: CategoryFilter? = null,
    ): List<PushMonitorDetailsDto> =
        monitorRepository.getMonitorsWithDetails(
            enabled = enabled,
            uptimeStatus = uptimeStatus,
            sortedBy = sortedBy,
            categoryFilter = categoryFilter,
        ).withListDetails()

    fun getMonitorsPage(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>,
        categoryFilter: CategoryFilter?,
        name: String?,
        sorting: Sorting<PushMonitorSortField>,
        pageRequest: PageRequest,
    ): PagedResult<PushMonitorDetailsDto> {
        val page = monitorRepository.getMonitorsPage(
            enabled = enabled,
            uptimeStatus = uptimeStatus,
            categoryFilter = categoryFilter,
            name = name,
            sorting = sorting,
            pageRequest = pageRequest,
        )
        return page.withResult(page.result.withListDetails())
    }

    fun createMonitor(monitorCreateDto: PushMonitorCreateDto): PushMonitorRecord {
        // Validate the raw integrations from the DTO
        val validatedIntegrations =
            integrationIdValidator.validateIntegrationIds(monitorCreateDto.integrations.orEmpty())

        // Not in one transaction with the rest: the uniqueness of the client secret is only checked on commit (it's a
        // deferred constraint), which the duplication check of the insert couldn't catch then
        val toCreate = monitorCreateDto.toMonitorRecord(validatedIntegrations).also { validateCreation(it) }
        return monitorRepository.returningInsert(toCreate)
            .also { created -> typeSupport.onUpserted(previous = null, upserted = created, txCtx = dslContext) }
            .also { announceCreation() }
    }

    fun updateMonitor(monitorId: Long, updates: ObjectNode): PushMonitorRecord =
        updateMonitor(monitorId, updates, PushMonitor::class.java, PushMonitorUpdateDto::class.java) {
            PushMonitorRecord(it)
        }

    override fun checkUpdateConstraints(existingMonitor: PushMonitorRecord, updatedMonitor: PushMonitorRecord) {
        // Check if the client secret already exists. Need to do it before the actual update, because the
        // constraint is deferred on the client_secret column in PG, and it would be more cumbersome to juggle
        // with nested transactions, than checking it in advance
        val existingBySecret = monitorRepository.findByClientSecret(updatedMonitor.clientSecret)
        if (existingBySecret != null && existingBySecret.id != existingMonitor.id) {
            throw MonitorDuplicatedException()
        }
    }

    fun getUptimeEventsByMonitorId(monitorId: Long, limit: Int? = null): List<PushUptimeEventDto> =
        monitorRepository.findById(monitorId, null)
            .orThrowNotFound(monitorId)
            .let { monitor ->
                uptimeEventRepository.getEventsByMonitorId(monitor.id, limit)
            }

    fun getUptimeEventsPage(
        monitorId: Long,
        sorting: Sorting<EventSortField>,
        pageRequest: PageRequest,
    ): PagedResult<PushUptimeEventDto> =
        monitorRepository.findById(monitorId, null)
            .orThrowNotFound(monitorId)
            .let { monitor -> uptimeEventRepository.getEventsPage(monitor.id, sorting, pageRequest) }

    /**
     * The recorded heartbeats of a monitor in a [period] until now, or between [from] and [to]. If none of them is
     * given, it's the last [ListDefaults.HEARTBEAT_PERIOD].
     */
    fun getHeartbeatsPage(
        monitorId: Long,
        period: Duration?,
        from: OffsetDateTime?,
        to: OffsetDateTime?,
        type: PushHeartbeatType?,
        sorting: Sorting<PushHeartbeatSortField>,
        pageRequest: PageRequest,
    ): PagedResult<PushHeartbeatDto> {
        val defaultedPeriod = period ?: ListDefaults.HEARTBEAT_PERIOD.takeIf { from == null && to == null }
        val history = historyPeriodOf(defaultedPeriod, from, to)
        return monitorRepository.findById(monitorId, null)
            .orThrowNotFound(monitorId)
            .let { monitor ->
                heartbeatLogRepository.getLogsPage(monitor.id, history.from, history.to, type, sorting, pageRequest)
            }
    }

    fun getMonitorStats(monitorId: Long, period: Duration): PushMonitorStatsDto =
        withUptimeHistory(monitorId, period) { monitor, uptimeHistory ->
            PushMonitorStatsDto(
                id = monitor.id,
                uptimeHistory = uptimeHistory,
            )
        }

    fun getPushMonitorsExport(): List<PushMonitorRecord> = monitorRepository.fetchAll()

    override fun getStatusPageDataOfEnabledMonitors(
        period: Duration,
        monitorIds: List<MonitorID>?,
        categories: List<String>?,
    ): List<StatusPagePushMonitorDetailsDto> =
        buildStatusPageData(
            period = period,
            monitorIds = monitorIds,
            categories = categories,
            prefetch = {},
        ) { monitor, uptime, _ ->
            StatusPagePushMonitorDetailsDto(
                name = monitor.name,
                displayName = monitor.displayName,
                lastCheck = monitor.lastUptimeCheck,
                uptimeRatio = uptime.uptimeRatio,
                uptimeStatus = monitor.uptimeStatus,
                uptimeStatusHistory = uptime.uptimeStatusHistory,
                incidentCount = uptime.incidentCount,
                inMaintenance = uptime.inMaintenance,
                category = monitor.category,
                lastHeartbeat = monitor.lastHeartbeat,
            )
        }

    /**
     * Matches an enabled push monitor by the given client secret and dispatches a DOWN event with the given error.
     * The event will be flagged as a manual one to be able to differentiate later and update the error message of a
     * potentially existing event conditionally.
     */
    fun signalFailure(clientSecret: String, error: String): PushMonitorRecord? {
        val monitorWithEvent = dslContext.transactionResultWithError { config ->
            val txCtx = config.dsl()
            monitorRepository.findEnabledByClientSecret(clientSecret, txCtx)?.let { monitor ->
                // Recorded even if the failure doesn't reach the threshold of the monitor, as it was received anyway
                if (monitor.heartbeatHistoryEnabled) {
                    heartbeatLogRepository.insertLog(
                        monitor.id,
                        PushHeartbeatType.FAILURE,
                        error,
                        createdAt = getCurrentTimestamp(),
                        txCtx = txCtx,
                    )
                }
                val event = PushMonitorDownEvent(
                    monitor,
                    error,
                    previousEvent = uptimeEventRepository.getPreviousEventByMonitorId(monitor.id, txCtx),
                    isManual = true,
                ).takeIf { event -> event.isDownNow(pendingFailureRepository, txCtx) }
                    ?.also { event -> databaseEventHandler.handleUptimeMonitorEvent(event, txCtx) }
                monitor to event
            }
        }
        // Only after the commit, so that the handlers can see the persisted event from their own connections
        monitorWithEvent?.second?.let { event -> eventDispatcher.dispatch(event) }

        return monitorWithEvent?.first
    }

    private fun List<PushMonitorDetailsDto>.withListDetails(): List<PushMonitorDetailsDto> {
        val windowsByMonitor = maintenanceWindowService.getWindowsForMonitors(monitorsWithCategory())
        return map { detailsDto ->
            val windows = windowsByMonitor[detailsDto.monitorId()].orEmpty()
            detailsDto.copy(
                effectiveIntegrations = integrationRepository
                    .getEffectiveIntegrations(detailsDto.integrations)
                    .toSet(),
                maintenanceWindows = windows,
                inMaintenance = windows.any { it.active },
            )
        }
    }
}
