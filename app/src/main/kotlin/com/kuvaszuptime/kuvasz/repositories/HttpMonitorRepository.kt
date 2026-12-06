package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.jooq.JsonNodeToMapConverter
import com.kuvaszuptime.kuvasz.jooq.Keys.UNIQUE_MONITOR_NAME
import com.kuvaszuptime.kuvasz.jooq.enums.SslStatus
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.HttpMonitor.HTTP_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.HttpUptimeEvent.HTTP_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.SslEvent.SSL_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.HttpMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.HttpMonitorSummary
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.CategoryFilter
import com.kuvaszuptime.kuvasz.models.monitor.MonitorIDWithName
import com.kuvaszuptime.kuvasz.models.monitor.http.idWithName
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
class HttpMonitorRepository(
    private val dslContext: DSLContext,
) : MonitorRepository<HttpMonitorRecord, HttpMonitorDetailsDto> {

    private val jsonToMapConverter = JsonNodeToMapConverter()

    override fun fetchAllWithDetails(
        enabled: Boolean?,
        monitorNames: List<String>?,
        categories: List<String>?,
    ): List<HttpMonitorDetailsDto> =
        getMonitorsWithDetails(enabled = enabled, monitorNames = monitorNames, categories = categories)

    override fun fetchSummaries(): List<HttpMonitorSummary> = dslContext
        .select(
            HTTP_MONITOR.ID.`as`(HttpMonitorSummary::id.name),
            HTTP_MONITOR.NAME.`as`(HttpMonitorSummary::name.name),
            HTTP_MONITOR.DISPLAY_NAME.`as`(HttpMonitorSummary::displayName.name),
            HTTP_MONITOR.ENABLED.`as`(HttpMonitorSummary::enabled.name),
            HTTP_MONITOR.CATEGORY.`as`(HttpMonitorSummary::category.name),
            checkNotNull(latestUptimeEventSelect.field(HTTP_UPTIME_EVENT.STATUS))
                .`as`(HttpMonitorSummary::uptimeStatus.name),
            HTTP_MONITOR.SSL_CHECK_ENABLED.`as`(HttpMonitorSummary::sslCheckEnabled.name),
            SSL_EVENT.STATUS.`as`(HttpMonitorSummary::sslStatus.name),
            SSL_EVENT.SSL_EXPIRY_DATE.`as`(HttpMonitorSummary::sslValidUntil.name),
            SSL_EVENT.ERROR.`as`(HttpMonitorSummary::sslError.name),
        )
        .from(HTTP_MONITOR)
        .leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        .leftJoin(SSL_EVENT)
        .on(HTTP_MONITOR.ID.eq(SSL_EVENT.MONITOR_ID).and(SSL_EVENT.ENDED_AT.isNull))
        .fetchInto(HttpMonitorSummary::class.java)

    override fun findById(monitorId: Long, txCtx: DSLContext?): HttpMonitorRecord? = (txCtx ?: dslContext)
        .selectFrom(HTTP_MONITOR)
        .where(HTTP_MONITOR.ID.eq(monitorId))
        .fetchOne()

    override fun findByName(name: String, txCtx: DSLContext?): HttpMonitorRecord? = (txCtx ?: dslContext)
        .selectFrom(HTTP_MONITOR)
        .where(HTTP_MONITOR.NAME.eq(name))
        .fetchOne()

    fun fetchAll(): List<HttpMonitorRecord> = dslContext
        .selectFrom(HTTP_MONITOR)
        .fetch()

    fun fetchWithProxyNotIn(proxyNames: Collection<String>): List<HttpMonitorRecord> = dslContext
        .selectFrom(HTTP_MONITOR)
        .where(HTTP_MONITOR.PROXY.isNotNull)
        .and(HTTP_MONITOR.PROXY.notIn(proxyNames))
        .fetch()

    override fun fetchByEnabled(enabled: Boolean): List<HttpMonitorRecord> = dslContext
        .selectFrom(HTTP_MONITOR)
        .where(HTTP_MONITOR.ENABLED.eq(enabled))
        .fetch()

    override fun fetchDistinctCategories(): List<String> = dslContext
        .selectDistinct(HTTP_MONITOR.CATEGORY)
        .from(HTTP_MONITOR)
        .where(HTTP_MONITOR.CATEGORY.isNotNull)
        .fetch(HTTP_MONITOR.CATEGORY)

    override fun deleteById(monitorId: Long, txCtx: DSLContext?): Int = (txCtx ?: dslContext)
        .deleteFrom(HTTP_MONITOR)
        .where(HTTP_MONITOR.ID.eq(monitorId))
        .execute()

    @Suppress("IgnoredReturnValue")
    fun getMonitorsWithDetails(
        enabled: Boolean? = null,
        uptimeStatus: List<UptimeStatus> = emptyList(),
        sslStatus: List<SslStatus> = emptyList(),
        sslCheckEnabled: Boolean? = null,
        sortedBy: SortField<*>? = null,
        monitorNames: List<String>? = null,
        categories: List<String>? = null,
        categoryFilter: CategoryFilter? = null,
    ): List<HttpMonitorDetailsDto> =
        monitorDetailsSelect()
            .and(filterCondition(enabled, uptimeStatus, sslStatus, sslCheckEnabled, categoryFilter))
            .apply {
                selectionCondition(HTTP_MONITOR.NAME, HTTP_MONITOR.CATEGORY, monitorNames, categories)?.let { and(it) }
                sortedBy?.let { orderBy(it, HTTP_MONITOR.ID.asc()) }
            }
            .fetchInto(HttpMonitorDetailsDto::class.java)

    fun getMonitorsPage(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>,
        sslStatus: List<SslStatus>,
        sslCheckEnabled: Boolean?,
        categoryFilter: CategoryFilter?,
        name: String?,
        sorting: Sorting<HttpMonitorSortField>,
        pageRequest: PageRequest,
    ): PagedResult<HttpMonitorDetailsDto> {
        val condition = DSL.and(
            filterCondition(enabled, uptimeStatus, sslStatus, sslCheckEnabled, categoryFilter),
            containsIgnoreCaseCondition(listOf(HTTP_MONITOR.NAME, HTTP_MONITOR.DISPLAY_NAME), name),
        )
        return monitorDetailsSelect()
            .and(condition)
            .fetchPage(
                countQuery = countSelect(uptimeStatus, condition),
                pageRequest = pageRequest,
                orderBy = listOf(sorting.field.toField().sortedIn(sorting.order), HTTP_MONITOR.ID.asc()),
                type = HttpMonitorDetailsDto::class.java,
            )
    }

    fun getMonitorWithDetails(monitorId: Long): HttpMonitorDetailsDto? =
        monitorDetailsSelect()
            .and(HTTP_MONITOR.ID.eq(monitorId))
            .fetchOneInto(HttpMonitorDetailsDto::class.java)

    fun returningInsert(monitor: HttpMonitorRecord): HttpMonitorRecord =
        try {
            dslContext
                .insertInto(HTTP_MONITOR)
                .set(monitor)
                .returning(HTTP_MONITOR.asterisk())
                .fetchOneOrThrow<HttpMonitorRecord>()
        } catch (e: DataAccessException) {
            throw e.checkForDuplication()
        }

    override fun returningUpdate(
        updatedMonitor: HttpMonitorRecord,
        txCtx: DSLContext?,
    ): HttpMonitorRecord =
        try {
            (txCtx ?: dslContext)
                .update(HTTP_MONITOR)
                .set(HTTP_MONITOR.NAME, updatedMonitor.name)
                .set(HTTP_MONITOR.DISPLAY_NAME, updatedMonitor.displayName.nullIfBlank())
                .set(HTTP_MONITOR.URL, updatedMonitor.url)
                .set(HTTP_MONITOR.SENSITIVE_URL, updatedMonitor.sensitiveUrl)
                .set(HTTP_MONITOR.UPTIME_CHECK_INTERVAL, updatedMonitor.uptimeCheckInterval)
                .set(HTTP_MONITOR.ENABLED, updatedMonitor.enabled)
                .set(HTTP_MONITOR.SSL_CHECK_ENABLED, updatedMonitor.sslCheckEnabled)
                .set(HTTP_MONITOR.UPDATED_AT, getCurrentTimestamp())
                .set(HTTP_MONITOR.REQUEST_METHOD, updatedMonitor.requestMethod)
                .set(HTTP_MONITOR.FOLLOW_REDIRECTS, updatedMonitor.followRedirects)
                .set(HTTP_MONITOR.CROSS_ORIGIN_HEADER_PROPAGATION, updatedMonitor.crossOriginHeaderPropagation)
                .set(HTTP_MONITOR.PROXY, updatedMonitor.proxy.nullIfBlank())
                .set(HTTP_MONITOR.METRICS_HISTORY_ENABLED, updatedMonitor.metricsHistoryEnabled)
                .set(HTTP_MONITOR.FORCE_NO_CACHE, updatedMonitor.forceNoCache)
                .set(HTTP_MONITOR.SSL_EXPIRY_THRESHOLD, updatedMonitor.sslExpiryThreshold)
                .set(HTTP_MONITOR.FAILURE_COUNT_THRESHOLD, updatedMonitor.failureCountThreshold)
                .set(HTTP_MONITOR.INTEGRATIONS, updatedMonitor.integrations)
                .set(HTTP_MONITOR.EXPECTED_STATUS_CODES, updatedMonitor.expectedStatusCodes)
                .set(HTTP_MONITOR.RESPONSE_TIME_THRESHOLD_MILLIS, updatedMonitor.responseTimeThresholdMillis)
                .set(HTTP_MONITOR.EXPECTED_KEYWORD, updatedMonitor.expectedKeyword)
                .set(HTTP_MONITOR.EXPECTED_KEYWORD_CASE_SENSITIVE, updatedMonitor.expectedKeywordCaseSensitive)
                .set(HTTP_MONITOR.EXPECTED_KEYWORD_NEGATED, updatedMonitor.expectedKeywordNegated)
                .set(HTTP_MONITOR.REQUEST_HEADERS, updatedMonitor.requestHeaders)
                .set(HTTP_MONITOR.EXPECTED_HEADERS, updatedMonitor.expectedHeaders)
                .set(HTTP_MONITOR.REQUEST_BODY, updatedMonitor.requestBody)
                .set(HTTP_MONITOR.CATEGORY, updatedMonitor.normalizedCategory)
                .set(HTTP_MONITOR.IGNORE_CONNECTIVITY_CHECK, updatedMonitor.ignoreConnectivityCheck)
                .set(HTTP_MONITOR.META_VALUES, updatedMonitor.normalizedMetaValues())
                .where(HTTP_MONITOR.ID.eq(updatedMonitor.id))
                .returning(HTTP_MONITOR.asterisk())
                .fetchOneOrThrow<HttpMonitorRecord>()
        } catch (e: DataAccessException) {
            throw e.checkForDuplication()
        }

    override fun upsert(monitor: HttpMonitorRecord, txCtx: DSLContext?): HttpMonitorRecord = (txCtx ?: dslContext)
        .insertInto(HTTP_MONITOR)
        .set(monitor)
        .onConflictOnConstraint(UNIQUE_MONITOR_NAME)
        .doUpdate()
        .setNonKeyToExcluded()
        .set(HTTP_MONITOR.UPDATED_AT, getCurrentTimestamp())
        .returning(HTTP_MONITOR.asterisk())
        .fetchOneOrThrow()

    fun updateIntegrations(monitorId: Long, newIntegrations: Array<IntegrationID>) {
        dslContext
            .update(HTTP_MONITOR)
            .set(HTTP_MONITOR.INTEGRATIONS, newIntegrations)
            .where(HTTP_MONITOR.ID.eq(monitorId))
            .execute()
    }

    override fun deleteAllExcept(ignoredIds: List<Long>, txCtx: DSLContext?): List<MonitorIDWithName> =
        (txCtx ?: dslContext)
            .deleteFrom(HTTP_MONITOR)
            .where(HTTP_MONITOR.ID.notIn(ignoredIds))
            .returning(HTTP_MONITOR.ID, HTTP_MONITOR.NAME)
            .fetch()
            .map { it.idWithName() }

    private fun filterCondition(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>,
        sslStatus: List<SslStatus>,
        sslCheckEnabled: Boolean?,
        categoryFilter: CategoryFilter?,
    ): Condition = DSL.and(
        listOfNotNull(
            enabled?.let { HTTP_MONITOR.ENABLED.eq(it) },
            uptimeStatus.takeIf { it.isNotEmpty() }
                ?.let { checkNotNull(latestUptimeEventSelect.field(HTTP_UPTIME_EVENT.STATUS)).`in`(it) },
            sslStatus.takeIf { it.isNotEmpty() }?.let { SSL_EVENT.STATUS.`in`(it) },
            sslCheckEnabled?.let { HTTP_MONITOR.SSL_CHECK_ENABLED.eq(it) },
            categoryFilterCondition(HTTP_MONITOR.CATEGORY, categoryFilter),
        )
    )

    /**
     * Counts the monitors [condition] selects, joining only what it can refer to: the latest uptime event only when it
     * filters by the uptime status. The status pages can't change the number of the rows, so they are never joined.
     * The open SSL event is joined anyway: nothing in the schema prevents a monitor from having more than one, and the
     * count has to match the rows of the details query even then.
     */
    private fun countSelect(uptimeStatus: List<UptimeStatus>, condition: Condition): Select<Record1<Int>> {
        val monitors = if (uptimeStatus.isEmpty()) {
            HTTP_MONITOR
        } else {
            HTTP_MONITOR.leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        }
        return dslContext
            .selectCount()
            .from(
                monitors
                    .leftJoin(SSL_EVENT)
                    .on(HTTP_MONITOR.ID.eq(SSL_EVENT.MONITOR_ID).and(SSL_EVENT.ENDED_AT.isNull))
            )
            .where(condition)
    }

    private fun HttpMonitorSortField.toField(): Field<*> = when (this) {
        HttpMonitorSortField.ID -> HTTP_MONITOR.ID
        HttpMonitorSortField.NAME -> effectiveNameField(HTTP_MONITOR.NAME, HTTP_MONITOR.DISPLAY_NAME)
        HttpMonitorSortField.ENABLED -> HTTP_MONITOR.ENABLED
        HttpMonitorSortField.UPTIME_STATUS -> checkNotNull(latestUptimeEventSelect.field(HTTP_UPTIME_EVENT.STATUS))
        HttpMonitorSortField.UPTIME_STATUS_STARTED_AT ->
            checkNotNull(latestUptimeEventSelect.field(HTTP_UPTIME_EVENT.STARTED_AT))
        HttpMonitorSortField.LAST_UPTIME_CHECK ->
            checkNotNull(latestUptimeEventSelect.field(HTTP_UPTIME_EVENT.UPDATED_AT))
        HttpMonitorSortField.UPTIME_CHECK_INTERVAL -> HTTP_MONITOR.UPTIME_CHECK_INTERVAL
        HttpMonitorSortField.URL -> HTTP_MONITOR.URL
        HttpMonitorSortField.SSL_STATUS -> SSL_EVENT.STATUS
        HttpMonitorSortField.SSL_VALID_UNTIL -> SSL_EVENT.SSL_EXPIRY_DATE
        HttpMonitorSortField.CREATED_AT -> HTTP_MONITOR.CREATED_AT
        HttpMonitorSortField.UPDATED_AT -> HTTP_MONITOR.UPDATED_AT
    }

    val latestUptimeEventSelect: Table<HttpUptimeEventRecord?> = DSL.table(
        DSL.selectFrom(HTTP_UPTIME_EVENT)
            .where(HTTP_UPTIME_EVENT.MONITOR_ID.eq(HTTP_MONITOR.ID))
            .and(HTTP_UPTIME_EVENT.ENDED_AT.isNull)
            .orderBy(HTTP_UPTIME_EVENT.UPDATED_AT.desc())
            .limit(1)
    )

    @Suppress("LongMethod", "UnsafeCallOnNullableType")
    private fun monitorDetailsSelect(): SelectConditionStep<Record?> = dslContext
        .select(
            HTTP_MONITOR.ID.`as`(HttpMonitorDetailsDto::id.name),
            HTTP_MONITOR.NAME.`as`(HttpMonitorDetailsDto::name.name),
            HTTP_MONITOR.DISPLAY_NAME.`as`(HttpMonitorDetailsDto::displayName.name),
            HTTP_MONITOR.URL.`as`(HttpMonitorDetailsDto::url.name),
            HTTP_MONITOR.SENSITIVE_URL.`as`(HttpMonitorDetailsDto::sensitiveUrl.name),
            HTTP_MONITOR.UPTIME_CHECK_INTERVAL.`as`(HttpMonitorDetailsDto::uptimeCheckInterval.name),
            HTTP_MONITOR.ENABLED.`as`(HttpMonitorDetailsDto::enabled.name),
            HTTP_MONITOR.SSL_CHECK_ENABLED.`as`(HttpMonitorDetailsDto::sslCheckEnabled.name),
            HTTP_MONITOR.CREATED_AT.`as`(HttpMonitorDetailsDto::createdAt.name),
            HTTP_MONITOR.UPDATED_AT.`as`(HttpMonitorDetailsDto::updatedAt.name),
            latestUptimeEventSelect.field(HTTP_UPTIME_EVENT.STATUS)!!.`as`(HttpMonitorDetailsDto::uptimeStatus.name),
            latestUptimeEventSelect.field(HTTP_UPTIME_EVENT.STARTED_AT)!!
                .`as`(HttpMonitorDetailsDto::uptimeStatusStartedAt.name),
            latestUptimeEventSelect.field(HTTP_UPTIME_EVENT.UPDATED_AT)!!
                .`as`(HttpMonitorDetailsDto::lastUptimeCheck.name),
            SSL_EVENT.STATUS.`as`(HttpMonitorDetailsDto::sslStatus.name),
            SSL_EVENT.STARTED_AT.`as`(HttpMonitorDetailsDto::sslStatusStartedAt.name),
            SSL_EVENT.UPDATED_AT.`as`(HttpMonitorDetailsDto::lastSSLCheck.name),
            SSL_EVENT.SSL_EXPIRY_DATE.`as`(HttpMonitorDetailsDto::sslValidUntil.name),
            latestUptimeEventSelect.field(HTTP_UPTIME_EVENT.ERROR)!!.`as`(HttpMonitorDetailsDto::uptimeError.name),
            SSL_EVENT.ERROR.`as`(HttpMonitorDetailsDto::sslError.name),
            HTTP_MONITOR.METRICS_HISTORY_ENABLED.`as`(HttpMonitorDetailsDto::latencyHistoryEnabled.name),
            HTTP_MONITOR.FORCE_NO_CACHE.`as`(HttpMonitorDetailsDto::forceNoCache.name),
            HTTP_MONITOR.FOLLOW_REDIRECTS.`as`(HttpMonitorDetailsDto::followRedirects.name),
            HTTP_MONITOR.CROSS_ORIGIN_HEADER_PROPAGATION.`as`(HttpMonitorDetailsDto::crossOriginHeaderPropagation.name),
            HTTP_MONITOR.PROXY.`as`(HttpMonitorDetailsDto::proxy.name),
            HTTP_MONITOR.REQUEST_METHOD.`as`(HttpMonitorDetailsDto::requestMethod.name),
            HTTP_MONITOR.SSL_EXPIRY_THRESHOLD.`as`(HttpMonitorDetailsDto::sslExpiryThreshold.name),
            HTTP_MONITOR.FAILURE_COUNT_THRESHOLD.`as`(HttpMonitorDetailsDto::failureCountThreshold.name),
            DSL.array(arrayOf<String>()).`as`(HttpMonitorDetailsDto::effectiveIntegrations.name),
            HTTP_MONITOR.INTEGRATIONS.`as`(HttpMonitorDetailsDto::integrations.name),
            HTTP_MONITOR.EXPECTED_STATUS_CODES.`as`(HttpMonitorDetailsDto::expectedStatusCodes.name),
            HTTP_MONITOR.RESPONSE_TIME_THRESHOLD_MILLIS.`as`(HttpMonitorDetailsDto::responseTimeThresholdMillis.name),
            HTTP_MONITOR.EXPECTED_KEYWORD.`as`(HttpMonitorDetailsDto::expectedKeyword.name),
            HTTP_MONITOR.EXPECTED_KEYWORD_CASE_SENSITIVE.`as`(HttpMonitorDetailsDto::expectedKeywordCaseSensitive.name),
            HTTP_MONITOR.EXPECTED_KEYWORD_NEGATED.`as`(HttpMonitorDetailsDto::expectedKeywordNegated.name),
            HTTP_MONITOR.REQUEST_HEADERS.`as`(HttpMonitorDetailsDto::requestHeaders.name).convert(jsonToMapConverter),
            HTTP_MONITOR.EXPECTED_HEADERS.`as`(HttpMonitorDetailsDto::expectedHeaders.name).convert(jsonToMapConverter),
            HTTP_MONITOR.REQUEST_BODY.`as`(HttpMonitorDetailsDto::requestBody.name),
            HTTP_MONITOR.CATEGORY.`as`(HttpMonitorDetailsDto::category.name),
            HTTP_MONITOR.IGNORE_CONNECTIVITY_CHECK
                .`as`(HttpMonitorDetailsDto::ignoreConnectivityCheck.name),
            HTTP_MONITOR.META_VALUES.`as`(HttpMonitorDetailsDto::metaValues.name).convert(jsonToMapConverter),
            DSL.coalesce(statusPagesSubselect.field("slugs"), DSL.array(arrayOf<String>()))
                .`as`(HttpMonitorDetailsDto::statusPages.name),
            // Placeholders for fields populated by the actions layer, not by SQL
            DSL.array(arrayOf<String>()).`as`(HttpMonitorDetailsDto::maintenanceWindows.name),
            DSL.inline(false).`as`(HttpMonitorDetailsDto::inMaintenance.name),
        )
        .from(HTTP_MONITOR)
        .leftJoin(DSL.lateral(latestUptimeEventSelect)).on(DSL.trueCondition())
        .leftJoin(SSL_EVENT)
        .on(HTTP_MONITOR.ID.eq(SSL_EVENT.MONITOR_ID).and(SSL_EVENT.ENDED_AT.isNull))
        .leftJoin(statusPagesSubselect)
        .on(
            monitorNameField
                .eq(
                    DSL.`val`(monitorType.identifier)
                        .concat(":")
                        .concat(HTTP_MONITOR.NAME)
                )
        )
        .where(DSL.trueCondition())
}
