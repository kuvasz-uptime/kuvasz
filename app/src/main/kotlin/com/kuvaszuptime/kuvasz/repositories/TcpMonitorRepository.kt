package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.jooq.JsonNodeToMapConverter
import com.kuvaszuptime.kuvasz.jooq.Keys.UNIQUE_TCP_MONITOR_NAME
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.TcpMonitor.TCP_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.TcpUptimeEvent.TCP_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.records.TcpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.TcpUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.TcpMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.TcpMonitorSummary
import com.kuvaszuptime.kuvasz.models.dto.monitor.tcp.TcpMonitorSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.CategoryFilter
import com.kuvaszuptime.kuvasz.models.monitor.MonitorIDWithName
import com.kuvaszuptime.kuvasz.models.monitor.normalizedCategory
import com.kuvaszuptime.kuvasz.models.monitor.normalizedMetaValues
import com.kuvaszuptime.kuvasz.models.monitor.tcp.idWithName
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.models.pagination.Sorting
import com.kuvaszuptime.kuvasz.util.fetchOneOrThrow
import com.kuvaszuptime.kuvasz.util.fetchPage
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import com.kuvaszuptime.kuvasz.util.nullIfBlank
import com.kuvaszuptime.kuvasz.util.sortedIn
import jakarta.inject.Singleton
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Record
import org.jooq.Record1
import org.jooq.Select
import org.jooq.SelectConditionStep
import org.jooq.SortField
import org.jooq.Table
import org.jooq.exception.DataAccessException
import org.jooq.impl.DSL

@Singleton
@Suppress("TooManyFunctions")
class TcpMonitorRepository(
    private val dslContext: DSLContext,
) : MonitorRepository<TcpMonitorRecord, TcpMonitorDetailsDto> {

    private val jsonToMapConverter = JsonNodeToMapConverter()

    override fun fetchAllWithDetails(
        enabled: Boolean?,
        monitorNames: List<String>?,
        categories: List<String>?,
    ): List<TcpMonitorDetailsDto> =
        getMonitorsWithDetails(enabled = enabled, monitorNames = monitorNames, categories = categories)

    override fun fetchSummaries(): List<TcpMonitorSummary> = dslContext
        .select(
            TCP_MONITOR.ID.`as`(TcpMonitorSummary::id.name),
            TCP_MONITOR.NAME.`as`(TcpMonitorSummary::name.name),
            TCP_MONITOR.DISPLAY_NAME.`as`(TcpMonitorSummary::displayName.name),
            TCP_MONITOR.ENABLED.`as`(TcpMonitorSummary::enabled.name),
            TCP_MONITOR.CATEGORY.`as`(TcpMonitorSummary::category.name),
            checkNotNull(latestUptimeEventSelect.field(TCP_UPTIME_EVENT.STATUS))
                .`as`(TcpMonitorSummary::uptimeStatus.name),
        )
        .from(TCP_MONITOR)
        .leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        .fetchInto(TcpMonitorSummary::class.java)

    override fun findById(monitorId: Long, txCtx: DSLContext?): TcpMonitorRecord? = (txCtx ?: dslContext)
        .selectFrom(TCP_MONITOR)
        .where(TCP_MONITOR.ID.eq(monitorId))
        .fetchOne()

    override fun findByName(name: String, txCtx: DSLContext?): TcpMonitorRecord? = (txCtx ?: dslContext)
        .selectFrom(TCP_MONITOR)
        .where(TCP_MONITOR.NAME.eq(name))
        .fetchOne()

    fun fetchAll(): List<TcpMonitorRecord> = dslContext
        .selectFrom(TCP_MONITOR)
        .fetch()

    fun fetchWithProxyNotIn(proxyNames: Collection<String>): List<TcpMonitorRecord> = dslContext
        .selectFrom(TCP_MONITOR)
        .where(TCP_MONITOR.PROXY.isNotNull)
        .and(TCP_MONITOR.PROXY.notIn(proxyNames))
        .fetch()

    override fun fetchByEnabled(enabled: Boolean): List<TcpMonitorRecord> = dslContext
        .selectFrom(TCP_MONITOR)
        .where(TCP_MONITOR.ENABLED.eq(enabled))
        .fetch()

    override fun fetchDistinctCategories(): List<String> = dslContext
        .selectDistinct(TCP_MONITOR.CATEGORY)
        .from(TCP_MONITOR)
        .where(TCP_MONITOR.CATEGORY.isNotNull)
        .fetch(TCP_MONITOR.CATEGORY)

    override fun deleteById(monitorId: Long, txCtx: DSLContext?): Int = (txCtx ?: dslContext)
        .deleteFrom(TCP_MONITOR)
        .where(TCP_MONITOR.ID.eq(monitorId))
        .execute()

    @Suppress("IgnoredReturnValue")
    fun getMonitorsWithDetails(
        enabled: Boolean? = null,
        uptimeStatus: List<UptimeStatus> = emptyList(),
        sortedBy: SortField<*>? = null,
        monitorNames: List<String>? = null,
        categories: List<String>? = null,
        categoryFilter: CategoryFilter? = null,
    ): List<TcpMonitorDetailsDto> =
        monitorDetailsSelect()
            .and(filterCondition(enabled, uptimeStatus, categoryFilter))
            .apply {
                selectionCondition(TCP_MONITOR.NAME, TCP_MONITOR.CATEGORY, monitorNames, categories)?.let { and(it) }
                sortedBy?.let { orderBy(it, TCP_MONITOR.ID.asc()) }
            }
            .fetchInto(TcpMonitorDetailsDto::class.java)

    fun getMonitorsPage(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>,
        categoryFilter: CategoryFilter?,
        name: String?,
        sorting: Sorting<TcpMonitorSortField>,
        pageRequest: PageRequest,
    ): PagedResult<TcpMonitorDetailsDto> {
        val condition = DSL.and(
            filterCondition(enabled, uptimeStatus, categoryFilter),
            containsIgnoreCaseCondition(listOf(TCP_MONITOR.NAME, TCP_MONITOR.DISPLAY_NAME), name),
        )
        return monitorDetailsSelect()
            .and(condition)
            .fetchPage(
                countQuery = countSelect(uptimeStatus, condition),
                pageRequest = pageRequest,
                orderBy = listOf(sorting.field.toField().sortedIn(sorting.order), TCP_MONITOR.ID.asc()),
                type = TcpMonitorDetailsDto::class.java,
            )
    }

    private fun filterCondition(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>,
        categoryFilter: CategoryFilter?,
    ): Condition = DSL.and(
        listOfNotNull(
            enabled?.let { TCP_MONITOR.ENABLED.eq(it) },
            uptimeStatus.takeIf { it.isNotEmpty() }
                ?.let { checkNotNull(latestUptimeEventSelect.field(TCP_UPTIME_EVENT.STATUS)).`in`(it) },
            categoryFilterCondition(TCP_MONITOR.CATEGORY, categoryFilter),
        )
    )

    /**
     * Counts the monitors [condition] selects, joining only what it can refer to: the latest uptime event only when it
     * filters by the uptime status. The status pages can't change the number of the rows, so they are never joined.
     */
    private fun countSelect(uptimeStatus: List<UptimeStatus>, condition: Condition): Select<Record1<Int>> {
        val monitors = if (uptimeStatus.isEmpty()) {
            TCP_MONITOR
        } else {
            TCP_MONITOR.leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        }
        return dslContext
            .selectCount()
            .from(monitors)
            .where(condition)
    }

    private fun TcpMonitorSortField.toField(): Field<*> = when (this) {
        TcpMonitorSortField.ID -> TCP_MONITOR.ID
        TcpMonitorSortField.NAME -> effectiveNameField(TCP_MONITOR.NAME, TCP_MONITOR.DISPLAY_NAME)
        TcpMonitorSortField.ENABLED -> TCP_MONITOR.ENABLED
        TcpMonitorSortField.UPTIME_STATUS -> checkNotNull(latestUptimeEventSelect.field(TCP_UPTIME_EVENT.STATUS))
        TcpMonitorSortField.UPTIME_STATUS_STARTED_AT ->
            checkNotNull(latestUptimeEventSelect.field(TCP_UPTIME_EVENT.STARTED_AT))
        TcpMonitorSortField.LAST_UPTIME_CHECK ->
            checkNotNull(latestUptimeEventSelect.field(TCP_UPTIME_EVENT.UPDATED_AT))
        TcpMonitorSortField.UPTIME_CHECK_INTERVAL -> TCP_MONITOR.UPTIME_CHECK_INTERVAL
        TcpMonitorSortField.HOST -> TCP_MONITOR.HOST
        TcpMonitorSortField.PORT -> TCP_MONITOR.PORT
        TcpMonitorSortField.CREATED_AT -> TCP_MONITOR.CREATED_AT
        TcpMonitorSortField.UPDATED_AT -> TCP_MONITOR.UPDATED_AT
    }

    fun getMonitorWithDetails(monitorId: Long): TcpMonitorDetailsDto? =
        monitorDetailsSelect()
            .and(TCP_MONITOR.ID.eq(monitorId))
            .fetchOneInto(TcpMonitorDetailsDto::class.java)

    fun returningInsert(monitor: TcpMonitorRecord): TcpMonitorRecord =
        try {
            dslContext
                .insertInto(TCP_MONITOR)
                .set(monitor)
                .returning(TCP_MONITOR.asterisk())
                .fetchOneOrThrow<TcpMonitorRecord>()
        } catch (e: DataAccessException) {
            throw e.checkForDuplication()
        }

    override fun returningUpdate(
        updatedMonitor: TcpMonitorRecord,
        txCtx: DSLContext?,
    ): TcpMonitorRecord =
        try {
            (txCtx ?: dslContext)
                .update(TCP_MONITOR)
                .set(TCP_MONITOR.NAME, updatedMonitor.name)
                .set(TCP_MONITOR.DISPLAY_NAME, updatedMonitor.displayName.nullIfBlank())
                .set(TCP_MONITOR.HOST, updatedMonitor.host)
                .set(TCP_MONITOR.PORT, updatedMonitor.port)
                .set(TCP_MONITOR.UPTIME_CHECK_INTERVAL, updatedMonitor.uptimeCheckInterval)
                .set(TCP_MONITOR.TIMEOUT_MS, updatedMonitor.timeoutMs)
                .set(TCP_MONITOR.LATENCY_THRESHOLD_MS, updatedMonitor.latencyThresholdMs)
                .set(TCP_MONITOR.FAILURE_COUNT_THRESHOLD, updatedMonitor.failureCountThreshold)
                .set(TCP_MONITOR.ENABLED, updatedMonitor.enabled)
                .set(TCP_MONITOR.INTEGRATIONS, updatedMonitor.integrations)
                .set(TCP_MONITOR.METRICS_HISTORY_ENABLED, updatedMonitor.metricsHistoryEnabled)
                .set(TCP_MONITOR.CATEGORY, updatedMonitor.normalizedCategory)
                .set(TCP_MONITOR.IGNORE_CONNECTIVITY_CHECK, updatedMonitor.ignoreConnectivityCheck)
                .set(TCP_MONITOR.META_VALUES, updatedMonitor.normalizedMetaValues())
                .set(TCP_MONITOR.PROXY, updatedMonitor.proxy.nullIfBlank())
                .set(TCP_MONITOR.UPDATED_AT, getCurrentTimestamp())
                .where(TCP_MONITOR.ID.eq(updatedMonitor.id))
                .returning(TCP_MONITOR.asterisk())
                .fetchOneOrThrow<TcpMonitorRecord>()
        } catch (e: DataAccessException) {
            throw e.checkForDuplication()
        }

    override fun upsert(monitor: TcpMonitorRecord, txCtx: DSLContext?): TcpMonitorRecord = (txCtx ?: dslContext)
        .insertInto(TCP_MONITOR)
        .set(monitor)
        .onConflictOnConstraint(UNIQUE_TCP_MONITOR_NAME)
        .doUpdate()
        .setNonKeyToExcluded()
        .set(TCP_MONITOR.UPDATED_AT, getCurrentTimestamp())
        .returning(TCP_MONITOR.asterisk())
        .fetchOneOrThrow()

    override fun deleteAllExcept(ignoredIds: List<Long>, txCtx: DSLContext?): List<MonitorIDWithName> =
        (txCtx ?: dslContext)
            .deleteFrom(TCP_MONITOR)
            .where(TCP_MONITOR.ID.notIn(ignoredIds))
            .returning(TCP_MONITOR.ID, TCP_MONITOR.NAME)
            .fetch()
            .map { it.idWithName() }

    fun updateIntegrations(monitorId: Long, newIntegrations: Array<IntegrationID>) {
        dslContext
            .update(TCP_MONITOR)
            .set(TCP_MONITOR.INTEGRATIONS, newIntegrations)
            .where(TCP_MONITOR.ID.eq(monitorId))
            .execute()
    }

    val latestUptimeEventSelect: Table<TcpUptimeEventRecord?> = DSL.table(
        DSL.selectFrom(TCP_UPTIME_EVENT)
            .where(TCP_UPTIME_EVENT.MONITOR_ID.eq(TCP_MONITOR.ID))
            .and(TCP_UPTIME_EVENT.ENDED_AT.isNull)
            .orderBy(TCP_UPTIME_EVENT.UPDATED_AT.desc())
            .limit(1)
    )

    @Suppress("LongMethod", "UnsafeCallOnNullableType")
    private fun monitorDetailsSelect(): SelectConditionStep<out Record?> = dslContext
        .select(
            TCP_MONITOR.ID.`as`(TcpMonitorDetailsDto::id.name),
            TCP_MONITOR.NAME.`as`(TcpMonitorDetailsDto::name.name),
            TCP_MONITOR.DISPLAY_NAME.`as`(TcpMonitorDetailsDto::displayName.name),
            TCP_MONITOR.CATEGORY.`as`(TcpMonitorDetailsDto::category.name),
            TCP_MONITOR.IGNORE_CONNECTIVITY_CHECK
                .`as`(TcpMonitorDetailsDto::ignoreConnectivityCheck.name),
            TCP_MONITOR.META_VALUES.`as`(TcpMonitorDetailsDto::metaValues.name).convert(jsonToMapConverter),
            TCP_MONITOR.HOST.`as`(TcpMonitorDetailsDto::host.name),
            TCP_MONITOR.PORT.`as`(TcpMonitorDetailsDto::port.name),
            TCP_MONITOR.UPTIME_CHECK_INTERVAL.`as`(TcpMonitorDetailsDto::uptimeCheckInterval.name),
            TCP_MONITOR.TIMEOUT_MS.`as`(TcpMonitorDetailsDto::timeoutMs.name),
            TCP_MONITOR.LATENCY_THRESHOLD_MS.`as`(TcpMonitorDetailsDto::latencyThresholdMs.name),
            TCP_MONITOR.PROXY.`as`(TcpMonitorDetailsDto::proxy.name),
            TCP_MONITOR.FAILURE_COUNT_THRESHOLD.`as`(TcpMonitorDetailsDto::failureCountThreshold.name),
            TCP_MONITOR.METRICS_HISTORY_ENABLED.`as`(TcpMonitorDetailsDto::metricsHistoryEnabled.name),
            TCP_MONITOR.ENABLED.`as`(TcpMonitorDetailsDto::enabled.name),
            TCP_MONITOR.CREATED_AT.`as`(TcpMonitorDetailsDto::createdAt.name),
            TCP_MONITOR.UPDATED_AT.`as`(TcpMonitorDetailsDto::updatedAt.name),
            latestUptimeEventSelect.field(TCP_UPTIME_EVENT.STATUS)!!.`as`(TcpMonitorDetailsDto::uptimeStatus.name),
            latestUptimeEventSelect.field(TCP_UPTIME_EVENT.STARTED_AT)!!
                .`as`(TcpMonitorDetailsDto::uptimeStatusStartedAt.name),
            latestUptimeEventSelect.field(TCP_UPTIME_EVENT.UPDATED_AT)!!
                .`as`(TcpMonitorDetailsDto::lastUptimeCheck.name),
            latestUptimeEventSelect.field(TCP_UPTIME_EVENT.ERROR)!!.`as`(TcpMonitorDetailsDto::uptimeError.name),
            DSL.array(arrayOf<String>()).`as`(TcpMonitorDetailsDto::effectiveIntegrations.name),
            TCP_MONITOR.INTEGRATIONS.`as`(TcpMonitorDetailsDto::integrations.name),
            DSL.coalesce(statusPagesSubselect.field("slugs"), DSL.array(arrayOf<String>()))
                .`as`(TcpMonitorDetailsDto::statusPages.name),
            // Placeholders for fields populated by the actions layer, not by SQL
            DSL.array(arrayOf<String>()).`as`(TcpMonitorDetailsDto::maintenanceWindows.name),
            DSL.inline(false).`as`(TcpMonitorDetailsDto::inMaintenance.name),
        )
        .from(TCP_MONITOR)
        .leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        .leftJoin(statusPagesSubselect)
        .on(
            monitorNameField
                .eq(
                    DSL.`val`(monitorType.identifier)
                        .concat(":")
                        .concat(TCP_MONITOR.NAME)
                )
        )
        .where(DSL.trueCondition())
}
