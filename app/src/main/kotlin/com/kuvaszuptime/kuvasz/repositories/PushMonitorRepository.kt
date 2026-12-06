package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.jooq.JsonNodeToMapConverter
import com.kuvaszuptime.kuvasz.jooq.Keys.UNIQUE_PUSH_MONITOR_NAME
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.PendingFailure.PENDING_FAILURE
import com.kuvaszuptime.kuvasz.jooq.tables.PushMonitor.PUSH_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.PushUptimeEvent.PUSH_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.PushMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.PushMonitorSummary
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.CategoryFilter
import com.kuvaszuptime.kuvasz.models.monitor.MonitorIDWithName
import com.kuvaszuptime.kuvasz.models.monitor.normalizedCategory
import com.kuvaszuptime.kuvasz.models.monitor.normalizedMetaValues
import com.kuvaszuptime.kuvasz.models.monitor.push.idWithName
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
import org.jooq.impl.SQLDataType
import java.time.OffsetDateTime

@Singleton
@Suppress("TooManyFunctions")
class PushMonitorRepository(
    private val dslContext: DSLContext,
) : MonitorRepository<PushMonitorRecord, PushMonitorDetailsDto> {

    private val jsonToMapConverter = JsonNodeToMapConverter()

    override fun fetchAllWithDetails(
        enabled: Boolean?,
        monitorNames: List<String>?,
        categories: List<String>?,
    ): List<PushMonitorDetailsDto> =
        getMonitorsWithDetails(enabled = enabled, monitorNames = monitorNames, categories = categories)

    override fun fetchSummaries(): List<PushMonitorSummary> = dslContext
        .select(
            PUSH_MONITOR.ID.`as`(PushMonitorSummary::id.name),
            PUSH_MONITOR.NAME.`as`(PushMonitorSummary::name.name),
            PUSH_MONITOR.DISPLAY_NAME.`as`(PushMonitorSummary::displayName.name),
            PUSH_MONITOR.ENABLED.`as`(PushMonitorSummary::enabled.name),
            PUSH_MONITOR.CATEGORY.`as`(PushMonitorSummary::category.name),
            checkNotNull(latestUptimeEventSelect.field(PUSH_UPTIME_EVENT.STATUS))
                .`as`(PushMonitorSummary::uptimeStatus.name),
        )
        .from(PUSH_MONITOR)
        .leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        .fetchInto(PushMonitorSummary::class.java)

    override fun findById(monitorId: Long, txCtx: DSLContext?): PushMonitorRecord? = (txCtx ?: dslContext)
        .selectFrom(PUSH_MONITOR)
        .where(PUSH_MONITOR.ID.eq(monitorId))
        .fetchOne()

    override fun findByName(name: String, txCtx: DSLContext?): PushMonitorRecord? = (txCtx ?: dslContext)
        .selectFrom(PUSH_MONITOR)
        .where(PUSH_MONITOR.NAME.eq(name))
        .fetchOne()

    fun findEnabledByClientSecret(clientSecret: String, txtCtx: DSLContext = dslContext): PushMonitorRecord? = txtCtx
        .selectFrom(PUSH_MONITOR)
        .where(PUSH_MONITOR.CLIENT_SECRET.eq(clientSecret))
        .and(PUSH_MONITOR.ENABLED.isTrue)
        .fetchOne()

    fun findByClientSecret(clientSecret: String, txtCtx: DSLContext = dslContext): PushMonitorRecord? = txtCtx
        .selectFrom(PUSH_MONITOR)
        .where(PUSH_MONITOR.CLIENT_SECRET.eq(clientSecret))
        .fetchOne()

    fun fetchAll(): List<PushMonitorRecord> = dslContext
        .selectFrom(PUSH_MONITOR)
        .fetch()

    override fun fetchByEnabled(enabled: Boolean): List<PushMonitorRecord> = dslContext
        .selectFrom(PUSH_MONITOR)
        .where(PUSH_MONITOR.ENABLED.eq(enabled))
        .fetch()

    override fun fetchDistinctCategories(): List<String> = dslContext
        .selectDistinct(PUSH_MONITOR.CATEGORY)
        .from(PUSH_MONITOR)
        .where(PUSH_MONITOR.CATEGORY.isNotNull)
        .fetch(PUSH_MONITOR.CATEGORY)

    override fun deleteById(monitorId: Long, txCtx: DSLContext?): Int = (txCtx ?: dslContext)
        .deleteFrom(PUSH_MONITOR)
        .where(PUSH_MONITOR.ID.eq(monitorId))
        .execute()

    @Suppress("IgnoredReturnValue")
    fun getMonitorsWithDetails(
        enabled: Boolean? = null,
        uptimeStatus: List<UptimeStatus> = emptyList(),
        sortedBy: SortField<*>? = null,
        monitorNames: List<String>? = null,
        categories: List<String>? = null,
        categoryFilter: CategoryFilter? = null,
    ): List<PushMonitorDetailsDto> =
        monitorDetailsSelect()
            .and(filterCondition(enabled, uptimeStatus, categoryFilter))
            .apply {
                selectionCondition(PUSH_MONITOR.NAME, PUSH_MONITOR.CATEGORY, monitorNames, categories)?.let { and(it) }
                sortedBy?.let { orderBy(it, PUSH_MONITOR.ID.asc()) }
            }
            .fetchInto(PushMonitorDetailsDto::class.java)

    fun getMonitorsPage(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>,
        categoryFilter: CategoryFilter?,
        name: String?,
        sorting: Sorting<PushMonitorSortField>,
        pageRequest: PageRequest,
    ): PagedResult<PushMonitorDetailsDto> {
        val condition = DSL.and(
            filterCondition(enabled, uptimeStatus, categoryFilter),
            containsIgnoreCaseCondition(listOf(PUSH_MONITOR.NAME, PUSH_MONITOR.DISPLAY_NAME), name),
        )
        return monitorDetailsSelect()
            .and(condition)
            .fetchPage(
                countQuery = countSelect(uptimeStatus, condition),
                pageRequest = pageRequest,
                orderBy = listOf(sorting.field.toField().sortedIn(sorting.order), PUSH_MONITOR.ID.asc()),
                type = PushMonitorDetailsDto::class.java,
            )
    }

    private fun filterCondition(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>,
        categoryFilter: CategoryFilter?,
    ): Condition = DSL.and(
        listOfNotNull(
            enabled?.let { PUSH_MONITOR.ENABLED.eq(it) },
            uptimeStatus.takeIf { it.isNotEmpty() }
                ?.let { checkNotNull(latestUptimeEventSelect.field(PUSH_UPTIME_EVENT.STATUS)).`in`(it) },
            categoryFilterCondition(PUSH_MONITOR.CATEGORY, categoryFilter),
        )
    )

    /**
     * Counts the monitors [condition] selects, joining only what it can refer to: the latest uptime event only when it
     * filters by the uptime status. The status pages can't change the number of the rows, so they are never joined.
     */
    private fun countSelect(uptimeStatus: List<UptimeStatus>, condition: Condition): Select<Record1<Int>> {
        val monitors = if (uptimeStatus.isEmpty()) {
            PUSH_MONITOR
        } else {
            PUSH_MONITOR.leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        }
        return dslContext
            .selectCount()
            .from(monitors)
            .where(condition)
    }

    private fun PushMonitorSortField.toField(): Field<*> = when (this) {
        PushMonitorSortField.ID -> PUSH_MONITOR.ID
        PushMonitorSortField.NAME -> effectiveNameField(PUSH_MONITOR.NAME, PUSH_MONITOR.DISPLAY_NAME)
        PushMonitorSortField.ENABLED -> PUSH_MONITOR.ENABLED
        PushMonitorSortField.UPTIME_STATUS -> checkNotNull(latestUptimeEventSelect.field(PUSH_UPTIME_EVENT.STATUS))
        PushMonitorSortField.UPTIME_STATUS_STARTED_AT ->
            checkNotNull(latestUptimeEventSelect.field(PUSH_UPTIME_EVENT.STARTED_AT))
        PushMonitorSortField.LAST_UPTIME_CHECK ->
            checkNotNull(latestUptimeEventSelect.field(PUSH_UPTIME_EVENT.UPDATED_AT))
        PushMonitorSortField.HEARTBEAT_INTERVAL -> PUSH_MONITOR.HEARTBEAT_INTERVAL
        PushMonitorSortField.LAST_HEARTBEAT -> PUSH_MONITOR.LAST_HEARTBEAT
        PushMonitorSortField.CREATED_AT -> PUSH_MONITOR.CREATED_AT
        PushMonitorSortField.UPDATED_AT -> PUSH_MONITOR.UPDATED_AT
    }

    fun getMonitorWithDetails(monitorId: Long): PushMonitorDetailsDto? =
        monitorDetailsSelect()
            .and(PUSH_MONITOR.ID.eq(monitorId))
            .fetchOneInto(PushMonitorDetailsDto::class.java)

    fun returningInsert(monitor: PushMonitorRecord): PushMonitorRecord =
        try {
            dslContext
                .insertInto(PUSH_MONITOR)
                .set(monitor)
                .returning(PUSH_MONITOR.asterisk())
                .fetchOneOrThrow<PushMonitorRecord>()
        } catch (e: DataAccessException) {
            throw e.checkForDuplication()
        }

    override fun returningUpdate(
        updatedMonitor: PushMonitorRecord,
        txCtx: DSLContext?,
    ): PushMonitorRecord =
        try {
            (txCtx ?: dslContext)
                .update(PUSH_MONITOR)
                .set(PUSH_MONITOR.NAME, updatedMonitor.name)
                .set(PUSH_MONITOR.DISPLAY_NAME, updatedMonitor.displayName.nullIfBlank())
                .set(PUSH_MONITOR.HEARTBEAT_INTERVAL, updatedMonitor.heartbeatInterval)
                .set(PUSH_MONITOR.GRACE_PERIOD, updatedMonitor.gracePeriod)
                .set(PUSH_MONITOR.ENABLED, updatedMonitor.enabled)
                .set(PUSH_MONITOR.CLIENT_SECRET, updatedMonitor.clientSecret)
                .set(PUSH_MONITOR.INTEGRATIONS, updatedMonitor.integrations)
                .set(PUSH_MONITOR.FAILURE_COUNT_THRESHOLD, updatedMonitor.failureCountThreshold)
                .set(PUSH_MONITOR.CATEGORY, updatedMonitor.normalizedCategory)
                .set(PUSH_MONITOR.IGNORE_CONNECTIVITY_CHECK, updatedMonitor.ignoreConnectivityCheck)
                .set(PUSH_MONITOR.META_VALUES, updatedMonitor.normalizedMetaValues())
                .set(PUSH_MONITOR.HEARTBEAT_HISTORY_ENABLED, updatedMonitor.heartbeatHistoryEnabled)
                .set(PUSH_MONITOR.UPDATED_AT, getCurrentTimestamp())
                .where(PUSH_MONITOR.ID.eq(updatedMonitor.id))
                .returning(PUSH_MONITOR.asterisk())
                .fetchOneOrThrow<PushMonitorRecord>()
        } catch (e: DataAccessException) {
            throw e.checkForDuplication()
        }

    override fun upsert(monitor: PushMonitorRecord, txCtx: DSLContext?): PushMonitorRecord = (txCtx ?: dslContext)
        .insertInto(PUSH_MONITOR)
        .set(monitor)
        .onConflictOnConstraint(UNIQUE_PUSH_MONITOR_NAME)
        .doUpdate()
        .setNonConflictingKeyToExcluded()
        .set(PUSH_MONITOR.UPDATED_AT, getCurrentTimestamp())
        .returning(PUSH_MONITOR.asterisk())
        .fetchOneOrThrow()

    fun updateIntegrations(monitorId: Long, newIntegrations: Array<IntegrationID>) {
        dslContext
            .update(PUSH_MONITOR)
            .set(PUSH_MONITOR.INTEGRATIONS, newIntegrations)
            .where(PUSH_MONITOR.ID.eq(monitorId))
            .execute()
    }

    override fun deleteAllExcept(ignoredIds: List<Long>, txCtx: DSLContext?): List<MonitorIDWithName> =
        (txCtx ?: dslContext)
            .deleteFrom(PUSH_MONITOR)
            .where(PUSH_MONITOR.ID.notIn(ignoredIds))
            .returning(PUSH_MONITOR.ID, PUSH_MONITOR.NAME)
            .fetch()
            .map { it.idWithName() }

    val latestUptimeEventSelect: Table<PushUptimeEventRecord?> = DSL.table(
        DSL.selectFrom(PUSH_UPTIME_EVENT)
            .where(PUSH_UPTIME_EVENT.MONITOR_ID.eq(PUSH_MONITOR.ID))
            .and(PUSH_UPTIME_EVENT.ENDED_AT.isNull)
            .orderBy(PUSH_UPTIME_EVENT.UPDATED_AT.desc())
            .limit(1)
    )

    @Suppress("LongMethod", "UnsafeCallOnNullableType")
    private fun monitorDetailsSelect(): SelectConditionStep<out Record?> = dslContext
        .select(
            PUSH_MONITOR.ID.`as`(PushMonitorDetailsDto::id.name),
            PUSH_MONITOR.NAME.`as`(PushMonitorDetailsDto::name.name),
            PUSH_MONITOR.DISPLAY_NAME.`as`(PushMonitorDetailsDto::displayName.name),
            PUSH_MONITOR.CATEGORY.`as`(PushMonitorDetailsDto::category.name),
            PUSH_MONITOR.IGNORE_CONNECTIVITY_CHECK
                .`as`(PushMonitorDetailsDto::ignoreConnectivityCheck.name),
            PUSH_MONITOR.META_VALUES.`as`(PushMonitorDetailsDto::metaValues.name).convert(jsonToMapConverter),
            PUSH_MONITOR.HEARTBEAT_HISTORY_ENABLED
                .`as`(PushMonitorDetailsDto::heartbeatHistoryEnabled.name),
            PUSH_MONITOR.HEARTBEAT_INTERVAL.`as`(PushMonitorDetailsDto::heartbeatInterval.name),
            PUSH_MONITOR.GRACE_PERIOD.`as`(PushMonitorDetailsDto::gracePeriod.name),
            PUSH_MONITOR.CLIENT_SECRET.`as`(PushMonitorDetailsDto::clientSecret.name),
            PUSH_MONITOR.ENABLED.`as`(PushMonitorDetailsDto::enabled.name),
            PUSH_MONITOR.LAST_HEARTBEAT.`as`(PushMonitorDetailsDto::lastHeartbeat.name),
            PUSH_MONITOR.CREATED_AT.`as`(PushMonitorDetailsDto::createdAt.name),
            PUSH_MONITOR.UPDATED_AT.`as`(PushMonitorDetailsDto::updatedAt.name),
            PUSH_MONITOR.FAILURE_COUNT_THRESHOLD.`as`(PushMonitorDetailsDto::failureCountThreshold.name),
            latestUptimeEventSelect.field(PUSH_UPTIME_EVENT.STATUS)!!.`as`(PushMonitorDetailsDto::uptimeStatus.name),
            latestUptimeEventSelect.field(PUSH_UPTIME_EVENT.STARTED_AT)!!
                .`as`(PushMonitorDetailsDto::uptimeStatusStartedAt.name),
            latestUptimeEventSelect.field(PUSH_UPTIME_EVENT.UPDATED_AT)!!
                .`as`(PushMonitorDetailsDto::lastUptimeCheck.name),
            latestUptimeEventSelect.field(PUSH_UPTIME_EVENT.ERROR)!!.`as`(PushMonitorDetailsDto::uptimeError.name),
            DSL.array(arrayOf<String>()).`as`(PushMonitorDetailsDto::effectiveIntegrations.name),
            PUSH_MONITOR.INTEGRATIONS.`as`(PushMonitorDetailsDto::integrations.name),
            DSL.coalesce(statusPagesSubselect.field("slugs"), DSL.array(arrayOf<String>()))
                .`as`(PushMonitorDetailsDto::statusPages.name),
            nextExpectedHeartbeatField.`as`(PushMonitorDetailsDto::nextExpectedHeartbeat.name),
            // Placeholders for fields populated by the actions layer, not by SQL
            DSL.array(arrayOf<String>()).`as`(PushMonitorDetailsDto::maintenanceWindows.name),
            DSL.inline(false).`as`(PushMonitorDetailsDto::inMaintenance.name),
        )
        .from(PUSH_MONITOR)
        .leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        .leftJoin(statusPagesSubselect)
        .on(
            monitorNameField
                .eq(
                    DSL.`val`(monitorType.identifier)
                        .concat(":")
                        .concat(PUSH_MONITOR.NAME)
                )
        )
        .where(DSL.trueCondition())

    /**
     * Adds the given amount of seconds to a TIMESTAMPTZ field, which is the only part of the deadlines below that
     * can't be expressed with jOOQ's own DSL, because it doesn't support adding intervals to TIMESTAMPTZ fields yet.
     *
     * The result can be NULL in case the timestamp itself is also NULL
     */
    private fun Field<OffsetDateTime?>.plusSeconds(seconds: Field<out Number>): Field<OffsetDateTime?> = DSL.field(
        "{0} + {1} * interval '1 second'",
        SQLDataType.TIMESTAMPWITHTIMEZONE,
        this,
        seconds,
    )

    /**
     * The next expected heartbeat's timestamp: the heartbeat interval and the grace period after the last heartbeat.
     */
    val nextExpectedHeartbeatField: Field<OffsetDateTime?> = PUSH_MONITOR.LAST_HEARTBEAT
        .plusSeconds(PUSH_MONITOR.HEARTBEAT_INTERVAL.plus(PUSH_MONITOR.GRACE_PERIOD))

    /**
     * The deadline of the next heartbeat that can be counted as a missed one, calculated by taking the already
     * recorded pending failures of the monitor into account: the Nth missed heartbeat is due at
     * lastHeartbeat + N * heartbeatInterval + gracePeriod.
     *
     * Without it every single scheduled check would count as a separate failure for the monitors with a failure count
     * threshold greater than 1, instead of counting every missed heartbeat only once.
     */
    private val nextCountableHeartbeat: Field<OffsetDateTime?> = PUSH_MONITOR.LAST_HEARTBEAT
        .plusSeconds(
            DSL.coalesce(PENDING_FAILURE.FAILURE_COUNT, 0L)
                .plus(1)
                .times(PUSH_MONITOR.HEARTBEAT_INTERVAL)
                .plus(PUSH_MONITOR.GRACE_PERIOD)
        )

    /**
     * The deadline of the next failure that can be recorded at all, which is one heartbeat interval after the last
     * recorded one. Since every deadline that is derived from the last heartbeat is already behind us when that
     * heartbeat is long overdue, the checks would burn through the whole threshold of such a monitor within seconds
     * without it - which is exactly what happens after a maintenance window (where the missed heartbeats are not
     * counted at all), or after a restart of Kuvasz itself. In a steady state it is the same as
     * [nextCountableHeartbeat], because a pending failure is recorded exactly at the deadline of the heartbeat it
     * belongs to.
     */
    private val nextCountableFailure: Field<OffsetDateTime?> =
        DSL.coalesce(PENDING_FAILURE.UPDATED_AT, PUSH_MONITOR.LAST_HEARTBEAT)
            .plusSeconds(PUSH_MONITOR.HEARTBEAT_INTERVAL)

    /**
     * Fetches the push monitors that:
     * - are enabled
     * - have an already recorded heartbeat, and the deadline of their next countable missed heartbeat is behind us
     */
    fun fetchWithMissedHeartbeats(txCtx: DSLContext?): List<PushMonitorRecord> = (txCtx ?: dslContext)
        .select(PUSH_MONITOR.asterisk())
        .from(PUSH_MONITOR)
        .leftJoin(PENDING_FAILURE).on(PENDING_FAILURE.MONITOR_ID.eq(PUSH_MONITOR.ID))
        .where(PUSH_MONITOR.ENABLED.isTrue)
        .and(PUSH_MONITOR.LAST_HEARTBEAT.isNotNull)
        .and(nextCountableHeartbeat.le(DSL.currentOffsetDateTime()))
        .and(nextCountableFailure.le(DSL.currentOffsetDateTime()))
        .fetchInto(PUSH_MONITOR)

    /**
     * Updates a push monitor's last heartbeat to the provided timestamp by matching its client secret.
     * Doesn't check if the monitor is enabled, which is intentional to make the clients able to maintein a monitor's
     * heartbeat even if the monitor is temporarily paused, for example. So after the monitor gets resumed, we won't get
     * false positive alerts.
     */
    fun updateLastHeartbeat(
        clientSecret: String,
        timestamp: OffsetDateTime,
        txCtx: DSLContext = dslContext,
    ): PushMonitorRecord? = txCtx
        .update(PUSH_MONITOR)
        .set(PUSH_MONITOR.LAST_HEARTBEAT, timestamp)
        .set(PUSH_MONITOR.UPDATED_AT, getCurrentTimestamp())
        .where(PUSH_MONITOR.CLIENT_SECRET.eq(clientSecret))
        .returning(PUSH_MONITOR.asterisk())
        .fetchOne()
}
