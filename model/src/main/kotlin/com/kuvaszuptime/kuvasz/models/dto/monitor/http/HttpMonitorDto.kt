package com.kuvaszuptime.kuvasz.models.dto.monitor.http

import com.kuvaszuptime.kuvasz.jooq.enums.HttpMethod
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDocs
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.http.expectedHeadersAsMap
import com.kuvaszuptime.kuvasz.models.monitor.http.requestHeadersAsMap
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema
import java.time.OffsetDateTime

@Introspected
data class HttpMonitorDto(
    @param:Schema(description = MonitorDocs.ID, required = true)
    val id: Long,
    @param:Schema(description = MonitorDocs.NAME, required = true)
    val name: String,
    @param:Schema(description = MonitorDocs.DISPLAY_NAME, required = true, nullable = true)
    val displayName: String?,
    @param:Schema(description = HttpMonitorDocs.URL, required = true)
    val url: String,
    @param:Schema(description = HttpMonitorDocs.SENSITIVE_URL, required = true)
    val sensitiveUrl: Boolean,
    @param:Schema(description = MonitorDocs.UPTIME_CHECK_INTERVAL, required = true)
    val uptimeCheckInterval: Int,
    @param:Schema(description = MonitorDocs.ENABLED, required = true)
    val enabled: Boolean,
    @param:Schema(description = HttpMonitorDocs.SSL_CHECK_ENABLED, required = true)
    val sslCheckEnabled: Boolean,
    @param:Schema(description = HttpMonitorDocs.REQUEST_METHOD, required = true)
    val requestMethod: HttpMethod,
    @param:Schema(description = HttpMonitorDocs.LATENCY_HISTORY_ENABLED, required = true)
    val latencyHistoryEnabled: Boolean,
    @param:Schema(description = HttpMonitorDocs.FORCE_NO_CACHE, required = true)
    val forceNoCache: Boolean,
    @param:Schema(description = HttpMonitorDocs.FOLLOW_REDIRECTS, required = true)
    val followRedirects: Boolean,
    @param:Schema(description = HttpMonitorDocs.CROSS_ORIGIN_HEADER_PROPAGATION, required = true)
    val crossOriginHeaderPropagation: Boolean,
    @param:Schema(description = HttpMonitorDocs.PROXY, required = true, nullable = true)
    val proxy: String?,
    @param:Schema(description = HttpMonitorDocs.SSL_EXPIRY_THRESHOLD, required = true)
    val sslExpiryThreshold: Int,
    @param:Schema(description = MonitorDocs.FAILURE_COUNT_THRESHOLD, required = true)
    val failureCountThreshold: Long,
    @param:Schema(description = MonitorDocs.INTEGRATIONS, required = true)
    val integrations: Set<IntegrationID>,
    @param:Schema(description = HttpMonitorDocs.EXPECTED_STATUS_CODES, required = true)
    val expectedStatusCodes: Set<Int>,
    @param:Schema(description = HttpMonitorDocs.RESPONSE_TIME_THRESHOLD, required = true, nullable = true)
    val responseTimeThresholdMillis: Int? = null,
    @param:Schema(description = HttpMonitorDocs.EXPECTED_KEYWORD, required = true, nullable = true)
    val expectedKeyword: String? = null,
    @param:Schema(description = HttpMonitorDocs.EXPECTED_KEYWORD_CASE_SENSITIVE, required = true)
    val expectedKeywordCaseSensitive: Boolean,
    @param:Schema(description = HttpMonitorDocs.EXPECTED_KEYWORD_NEGATED, required = true)
    val expectedKeywordNegated: Boolean,
    @param:Schema(description = HttpMonitorDocs.REQUEST_HEADERS, required = true)
    val requestHeaders: Map<String, String>,
    @param:Schema(description = HttpMonitorDocs.EXPECTED_HEADERS, required = true)
    val expectedHeaders: Map<String, String>,
    @param:Schema(description = HttpMonitorDocs.REQUEST_BODY, required = true, nullable = true)
    val requestBody: String?,
    @param:Schema(description = MonitorDocs.CREATED_AT, required = true)
    val createdAt: OffsetDateTime,
    @param:Schema(description = MonitorDocs.UPDATED_AT, required = true, nullable = true)
    val updatedAt: OffsetDateTime?,
    @param:Schema(description = MonitorDocs.CATEGORY, required = true, nullable = true)
    val category: String? = null,
    @param:Schema(description = MonitorDocs.IGNORE_CONNECTIVITY_CHECK, required = true)
    val ignoreConnectivityCheck: Boolean,
    @param:Schema(description = MonitorDocs.META_VALUES, required = true)
    val metaValues: Map<String, String>,
) {
    companion object {
        fun fromMonitorRecord(record: HttpMonitorRecord) =
            HttpMonitorDto(
                id = record.id,
                name = record.name,
                displayName = record.displayName,
                url = record.url,
                sensitiveUrl = record.sensitiveUrl,
                uptimeCheckInterval = record.uptimeCheckInterval,
                enabled = record.enabled,
                sslCheckEnabled = record.sslCheckEnabled,
                requestMethod = record.requestMethod,
                latencyHistoryEnabled = record.metricsHistoryEnabled,
                forceNoCache = record.forceNoCache,
                followRedirects = record.followRedirects,
                crossOriginHeaderPropagation = record.crossOriginHeaderPropagation,
                proxy = record.proxy,
                sslExpiryThreshold = record.sslExpiryThreshold,
                failureCountThreshold = record.failureCountThreshold,
                integrations = record.integrations.toSet(),
                expectedStatusCodes = record.expectedStatusCodes.toSet(),
                responseTimeThresholdMillis = record.responseTimeThresholdMillis,
                expectedKeyword = record.expectedKeyword,
                expectedKeywordCaseSensitive = record.expectedKeywordCaseSensitive,
                expectedKeywordNegated = record.expectedKeywordNegated,
                requestHeaders = record.requestHeadersAsMap(),
                expectedHeaders = record.expectedHeadersAsMap(),
                requestBody = record.requestBody,
                createdAt = record.createdAt,
                updatedAt = record.updatedAt,
                category = record.category,
            ignoreConnectivityCheck = record.ignoreConnectivityCheck,
            metaValues = record.metaValuesAsMap(),
            )
    }
}
