package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.jooq.JsonNodeToMapConverter
import com.kuvaszuptime.kuvasz.jooq.JsonNodeToMatcherListConverter
import com.kuvaszuptime.kuvasz.jooq.Keys.UNIQUE_DNS_MONITOR_NAME
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.DnsMonitor.DNS_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.DnsUptimeEvent.DNS_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.records.DnsMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DnsUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.DnsMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.DnsMonitorSummary
import com.kuvaszuptime.kuvasz.models.dto.monitor.dns.DnsMonitorSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.CategoryFilter
import com.kuvaszuptime.kuvasz.models.monitor.MonitorIDWithName
import com.kuvaszuptime.kuvasz.models.monitor.dns.idWithName
import com.kuvaszuptime.kuvasz.models.monitor.normalizedCategory
import com.kuvaszuptime.kuvasz.models.monitor.normalizedMetaValues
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
class DnsMonitorRepository(
    private val dslContext: DSLContext,
) : MonitorRepository<DnsMonitorRecord, DnsMonitorDetailsDto> {

    private val jsonToMapConverter = JsonNodeToMapConverter()

    private val matcherListConverter = JsonNodeToMatcherListConverter()

    override fun fetchAllWithDetails(
        enabled: Boolean?,
        monitorNames: List<String>?,
        categories: List<String>?,
    ): List<DnsMonitorDetailsDto> =
        getMonitorsWithDetails(enabled = enabled, monitorNames = monitorNames, categories = categories)

    override fun fetchSummaries(): List<DnsMonitorSummary> = dslContext
        .select(
            DNS_MONITOR.ID.`as`(DnsMonitorSummary::id.name),
            DNS_MONITOR.NAME.`as`(DnsMonitorSummary::name.name),
            DNS_MONITOR.DISPLAY_NAME.`as`(DnsMonitorSummary::displayName.name),
            DNS_MONITOR.ENABLED.`as`(DnsMonitorSummary::enabled.name),
            DNS_MONITOR.CATEGORY.`as`(DnsMonitorSummary::category.name),
            checkNotNull(latestUptimeEventSelect.field(DNS_UPTIME_EVENT.STATUS))
                .`as`(DnsMonitorSummary::uptimeStatus.name),
        )
        .from(DNS_MONITOR)
        .leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        .fetchInto(DnsMonitorSummary::class.java)

    override fun findById(monitorId: Long, txCtx: DSLContext?): DnsMonitorRecord? = (txCtx ?: dslContext)
        .selectFrom(DNS_MONITOR)
        .where(DNS_MONITOR.ID.eq(monitorId))
        .fetchOne()

    override fun findByName(name: String, txCtx: DSLContext?): DnsMonitorRecord? = (txCtx ?: dslContext)
        .selectFrom(DNS_MONITOR)
        .where(DNS_MONITOR.NAME.eq(name))
        .fetchOne()

    fun fetchAll(): List<DnsMonitorRecord> = dslContext
        .selectFrom(DNS_MONITOR)
        .fetch()

    override fun fetchByEnabled(enabled: Boolean): List<DnsMonitorRecord> = dslContext
        .selectFrom(DNS_MONITOR)
        .where(DNS_MONITOR.ENABLED.eq(enabled))
        .fetch()

    override fun fetchDistinctCategories(): List<String> = dslContext
        .selectDistinct(DNS_MONITOR.CATEGORY)
        .from(DNS_MONITOR)
        .where(DNS_MONITOR.CATEGORY.isNotNull)
        .fetch(DNS_MONITOR.CATEGORY)

    override fun deleteById(monitorId: Long, txCtx: DSLContext?): Int = (txCtx ?: dslContext)
        .deleteFrom(DNS_MONITOR)
        .where(DNS_MONITOR.ID.eq(monitorId))
        .execute()

    fun returningInsert(monitor: DnsMonitorRecord): DnsMonitorRecord =
        try {
            dslContext
                .insertInto(DNS_MONITOR)
                .set(monitor)
                .returning(DNS_MONITOR.asterisk())
                .fetchOneOrThrow<DnsMonitorRecord>()
        } catch (e: DataAccessException) {
            throw e.checkForDuplication()
        }

    fun updateIntegrations(monitorId: Long, newIntegrations: Array<IntegrationID>) {
        dslContext
            .update(DNS_MONITOR)
            .set(DNS_MONITOR.INTEGRATIONS, newIntegrations)
            .where(DNS_MONITOR.ID.eq(monitorId))
            .execute()
    }

    @Suppress("IgnoredReturnValue")
    fun getMonitorsWithDetails(
        enabled: Boolean? = null,
        uptimeStatus: List<UptimeStatus> = emptyList(),
        sortedBy: SortField<*>? = null,
        monitorNames: List<String>? = null,
        categories: List<String>? = null,
        categoryFilter: CategoryFilter? = null,
    ): List<DnsMonitorDetailsDto> =
        monitorDetailsSelect()
            .and(filterCondition(enabled, uptimeStatus, categoryFilter))
            .apply {
                selectionCondition(DNS_MONITOR.NAME, DNS_MONITOR.CATEGORY, monitorNames, categories)?.let { and(it) }
                sortedBy?.let { orderBy(it, DNS_MONITOR.ID.asc()) }
            }
            .fetchInto(DnsMonitorDetailsDto::class.java)

    fun getMonitorsPage(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>,
        categoryFilter: CategoryFilter?,
        name: String?,
        sorting: Sorting<DnsMonitorSortField>,
        pageRequest: PageRequest,
    ): PagedResult<DnsMonitorDetailsDto> {
        val condition = DSL.and(
            filterCondition(enabled, uptimeStatus, categoryFilter),
            containsIgnoreCaseCondition(listOf(DNS_MONITOR.NAME, DNS_MONITOR.DISPLAY_NAME), name),
        )
        return monitorDetailsSelect()
            .and(condition)
            .fetchPage(
                countQuery = countSelect(uptimeStatus, condition),
                pageRequest = pageRequest,
                orderBy = listOf(sorting.field.toField().sortedIn(sorting.order), DNS_MONITOR.ID.asc()),
                type = DnsMonitorDetailsDto::class.java,
            )
    }

    private fun filterCondition(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>,
        categoryFilter: CategoryFilter?,
    ): Condition = DSL.and(
        listOfNotNull(
            enabled?.let { DNS_MONITOR.ENABLED.eq(it) },
            uptimeStatus.takeIf { it.isNotEmpty() }
                ?.let { checkNotNull(latestUptimeEventSelect.field(DNS_UPTIME_EVENT.STATUS)).`in`(it) },
            categoryFilterCondition(DNS_MONITOR.CATEGORY, categoryFilter),
        )
    )

    /**
     * Counts the monitors [condition] selects, joining only what it can refer to: the latest uptime event only when it
     * filters by the uptime status. The status pages can't change the number of the rows, so they are never joined.
     */
    private fun countSelect(uptimeStatus: List<UptimeStatus>, condition: Condition): Select<Record1<Int>> {
        val monitors = if (uptimeStatus.isEmpty()) {
            DNS_MONITOR
        } else {
            DNS_MONITOR.leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        }
        return dslContext
            .selectCount()
            .from(monitors)
            .where(condition)
    }

    private fun DnsMonitorSortField.toField(): Field<*> = when (this) {
        DnsMonitorSortField.ID -> DNS_MONITOR.ID
        DnsMonitorSortField.NAME -> effectiveNameField(DNS_MONITOR.NAME, DNS_MONITOR.DISPLAY_NAME)
        DnsMonitorSortField.ENABLED -> DNS_MONITOR.ENABLED
        DnsMonitorSortField.UPTIME_STATUS -> checkNotNull(latestUptimeEventSelect.field(DNS_UPTIME_EVENT.STATUS))
        DnsMonitorSortField.UPTIME_STATUS_STARTED_AT ->
            checkNotNull(latestUptimeEventSelect.field(DNS_UPTIME_EVENT.STARTED_AT))
        DnsMonitorSortField.LAST_UPTIME_CHECK ->
            checkNotNull(latestUptimeEventSelect.field(DNS_UPTIME_EVENT.UPDATED_AT))
        DnsMonitorSortField.UPTIME_CHECK_INTERVAL -> DNS_MONITOR.UPTIME_CHECK_INTERVAL
        DnsMonitorSortField.HOST -> DNS_MONITOR.HOST
        DnsMonitorSortField.CREATED_AT -> DNS_MONITOR.CREATED_AT
        DnsMonitorSortField.UPDATED_AT -> DNS_MONITOR.UPDATED_AT
    }

    fun getMonitorWithDetails(monitorId: Long): DnsMonitorDetailsDto? =
        monitorDetailsSelect()
            .and(DNS_MONITOR.ID.eq(monitorId))
            .fetchOneInto(DnsMonitorDetailsDto::class.java)

    override fun returningUpdate(
        updatedMonitor: DnsMonitorRecord,
        txCtx: DSLContext?,
    ): DnsMonitorRecord =
        try {
            (txCtx ?: dslContext)
                .update(DNS_MONITOR)
                .set(DNS_MONITOR.NAME, updatedMonitor.name)
                .set(DNS_MONITOR.DISPLAY_NAME, updatedMonitor.displayName.nullIfBlank())
                .set(DNS_MONITOR.HOST, updatedMonitor.host)
                .set(DNS_MONITOR.RESOLVER_HOST, updatedMonitor.resolverHost)
                .set(DNS_MONITOR.RESOLVER_PORT, updatedMonitor.resolverPort)
                .set(DNS_MONITOR.TRANSPORT, updatedMonitor.transport)
                .set(DNS_MONITOR.RECORD_MATCHERS, updatedMonitor.recordMatchers)
                .set(DNS_MONITOR.EXPECTED_RESPONSE_CODE, updatedMonitor.expectedResponseCode)
                .set(DNS_MONITOR.INCLUDE_ALL_SECTIONS, updatedMonitor.includeAllSections)
                .set(DNS_MONITOR.DRIFT_DETECTION_ENABLED, updatedMonitor.driftDetectionEnabled)
                .set(DNS_MONITOR.DRIFT_RECORD_TYPES, updatedMonitor.driftRecordTypes)
                .set(DNS_MONITOR.UPTIME_CHECK_INTERVAL, updatedMonitor.uptimeCheckInterval)
                .set(DNS_MONITOR.TIMEOUT_MS, updatedMonitor.timeoutMs)
                .set(DNS_MONITOR.LATENCY_THRESHOLD_MS, updatedMonitor.latencyThresholdMs)
                .set(DNS_MONITOR.FAILURE_COUNT_THRESHOLD, updatedMonitor.failureCountThreshold)
                .set(DNS_MONITOR.ENABLED, updatedMonitor.enabled)
                .set(DNS_MONITOR.INTEGRATIONS, updatedMonitor.integrations)
                .set(DNS_MONITOR.METRICS_HISTORY_ENABLED, updatedMonitor.metricsHistoryEnabled)
                .set(DNS_MONITOR.CATEGORY, updatedMonitor.normalizedCategory)
                .set(DNS_MONITOR.IGNORE_CONNECTIVITY_CHECK, updatedMonitor.ignoreConnectivityCheck)
                .set(DNS_MONITOR.META_VALUES, updatedMonitor.normalizedMetaValues())
                .set(DNS_MONITOR.UPDATED_AT, getCurrentTimestamp())
                .where(DNS_MONITOR.ID.eq(updatedMonitor.id))
                .returning(DNS_MONITOR.asterisk())
                .fetchOneOrThrow<DnsMonitorRecord>()
        } catch (e: DataAccessException) {
            throw e.checkForDuplication()
        }

    override fun upsert(monitor: DnsMonitorRecord, txCtx: DSLContext?): DnsMonitorRecord = (txCtx ?: dslContext)
        .insertInto(DNS_MONITOR)
        .set(monitor)
        .onConflictOnConstraint(UNIQUE_DNS_MONITOR_NAME)
        .doUpdate()
        .setNonKeyToExcluded()
        .set(DNS_MONITOR.UPDATED_AT, getCurrentTimestamp())
        .returning(DNS_MONITOR.asterisk())
        .fetchOneOrThrow()

    override fun deleteAllExcept(ignoredIds: List<Long>, txCtx: DSLContext?): List<MonitorIDWithName> =
        (txCtx ?: dslContext)
            .deleteFrom(DNS_MONITOR)
            .where(DNS_MONITOR.ID.notIn(ignoredIds))
            .returning(DNS_MONITOR.ID, DNS_MONITOR.NAME)
            .fetch()
            .map { it.idWithName() }

    val latestUptimeEventSelect: Table<DnsUptimeEventRecord?> = DSL.table(
        DSL.selectFrom(DNS_UPTIME_EVENT)
            .where(DNS_UPTIME_EVENT.MONITOR_ID.eq(DNS_MONITOR.ID))
            .and(DNS_UPTIME_EVENT.ENDED_AT.isNull)
            .orderBy(DNS_UPTIME_EVENT.UPDATED_AT.desc())
            .limit(1)
    )

    @Suppress("LongMethod", "UnsafeCallOnNullableType")
    private fun monitorDetailsSelect(): SelectConditionStep<out Record?> = dslContext
        .select(
            DNS_MONITOR.ID.`as`(DnsMonitorDetailsDto::id.name),
            DNS_MONITOR.NAME.`as`(DnsMonitorDetailsDto::name.name),
            DNS_MONITOR.DISPLAY_NAME.`as`(DnsMonitorDetailsDto::displayName.name),
            DNS_MONITOR.CATEGORY.`as`(DnsMonitorDetailsDto::category.name),
            DNS_MONITOR.IGNORE_CONNECTIVITY_CHECK
                .`as`(DnsMonitorDetailsDto::ignoreConnectivityCheck.name),
            DNS_MONITOR.META_VALUES.`as`(DnsMonitorDetailsDto::metaValues.name).convert(jsonToMapConverter),
            DNS_MONITOR.HOST.`as`(DnsMonitorDetailsDto::host.name),
            DNS_MONITOR.RESOLVER_HOST.`as`(DnsMonitorDetailsDto::resolverHost.name),
            DNS_MONITOR.RESOLVER_PORT.`as`(DnsMonitorDetailsDto::resolverPort.name),
            DNS_MONITOR.TRANSPORT.`as`(DnsMonitorDetailsDto::transport.name),
            DNS_MONITOR.RECORD_MATCHERS.`as`(DnsMonitorDetailsDto::recordMatchers.name).convert(matcherListConverter),
            DNS_MONITOR.EXPECTED_RESPONSE_CODE.`as`(DnsMonitorDetailsDto::expectedResponseCode.name),
            DNS_MONITOR.INCLUDE_ALL_SECTIONS.`as`(DnsMonitorDetailsDto::includeAllSections.name),
            DNS_MONITOR.DRIFT_DETECTION_ENABLED.`as`(DnsMonitorDetailsDto::driftDetectionEnabled.name),
            DNS_MONITOR.DRIFT_RECORD_TYPES.`as`(DnsMonitorDetailsDto::driftRecordTypes.name),
            DNS_MONITOR.UPTIME_CHECK_INTERVAL.`as`(DnsMonitorDetailsDto::uptimeCheckInterval.name),
            DNS_MONITOR.TIMEOUT_MS.`as`(DnsMonitorDetailsDto::timeoutMs.name),
            DNS_MONITOR.LATENCY_THRESHOLD_MS.`as`(DnsMonitorDetailsDto::latencyThresholdMs.name),
            DNS_MONITOR.FAILURE_COUNT_THRESHOLD.`as`(DnsMonitorDetailsDto::failureCountThreshold.name),
            DNS_MONITOR.METRICS_HISTORY_ENABLED.`as`(DnsMonitorDetailsDto::metricsHistoryEnabled.name),
            DNS_MONITOR.ENABLED.`as`(DnsMonitorDetailsDto::enabled.name),
            DNS_MONITOR.CREATED_AT.`as`(DnsMonitorDetailsDto::createdAt.name),
            DNS_MONITOR.UPDATED_AT.`as`(DnsMonitorDetailsDto::updatedAt.name),
            latestUptimeEventSelect.field(DNS_UPTIME_EVENT.STATUS)!!.`as`(DnsMonitorDetailsDto::uptimeStatus.name),
            latestUptimeEventSelect.field(DNS_UPTIME_EVENT.STARTED_AT)!!
                .`as`(DnsMonitorDetailsDto::uptimeStatusStartedAt.name),
            latestUptimeEventSelect.field(DNS_UPTIME_EVENT.UPDATED_AT)!!
                .`as`(DnsMonitorDetailsDto::lastUptimeCheck.name),
            latestUptimeEventSelect.field(DNS_UPTIME_EVENT.ERROR)!!.`as`(DnsMonitorDetailsDto::uptimeError.name),
            DSL.array(arrayOf<String>()).`as`(DnsMonitorDetailsDto::effectiveIntegrations.name),
            DNS_MONITOR.INTEGRATIONS.`as`(DnsMonitorDetailsDto::integrations.name),
            DSL.coalesce(statusPagesSubselect.field("slugs"), DSL.array(arrayOf<String>()))
                .`as`(DnsMonitorDetailsDto::statusPages.name),
            // Placeholders for fields populated by the actions layer, not by SQL
            DSL.array(arrayOf<String>()).`as`(DnsMonitorDetailsDto::maintenanceWindows.name),
            DSL.inline(false).`as`(DnsMonitorDetailsDto::inMaintenance.name),
        )
        .from(DNS_MONITOR)
        .leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        .leftJoin(statusPagesSubselect)
        .on(
            monitorNameField
                .eq(
                    DSL.`val`(monitorType.identifier)
                        .concat(":")
                        .concat(DNS_MONITOR.NAME)
                )
        )
        .where(DSL.trueCondition())
}
