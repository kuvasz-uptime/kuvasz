package com.kuvaszuptime.kuvasz.models.dto.monitor.http

import com.kuvaszuptime.kuvasz.jooq.enums.HttpMethod
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.http.expectedHeadersAsMap
import com.kuvaszuptime.kuvasz.models.monitor.http.requestHeadersAsMap
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import io.micronaut.core.annotation.Introspected

@Introspected
data class HttpMonitorExportDto(
    val name: String,
    val displayName: String? = null,
    val url: String,
    val sensitiveUrl: Boolean,
    val uptimeCheckInterval: Int,
    val enabled: Boolean,
    val sslCheckEnabled: Boolean,
    val latencyHistoryEnabled: Boolean,
    val requestMethod: HttpMethod,
    val followRedirects: Boolean,
    val crossOriginHeaderPropagation: Boolean = HttpMonitorDefaults.CROSS_ORIGIN_HEADER_PROPAGATION,
    val proxy: String? = null,
    val forceNoCache: Boolean,
    val sslExpiryThreshold: Int,
    val failureCountThreshold: Long,
    val integrations: Set<IntegrationID>,
    val expectedStatusCodes: Set<Int>,
    val responseTimeThresholdMillis: Int?,
    val expectedKeyword: String?,
    val expectedKeywordCaseSensitive: Boolean,
    val expectedKeywordNegated: Boolean,
    val requestHeaders: Map<String, String>,
    val expectedHeaders: Map<String, String>,
    val requestBody: String?,
    val category: String? = null,
    val ignoreConnectivityCheck: Boolean = MonitorDefaults.IGNORE_CONNECTIVITY_CHECK,
    val metaValues: Map<String, String> = emptyMap(),
) {
    companion object {
        fun fromMonitorRecord(record: HttpMonitorRecord): HttpMonitorExportDto {
            return HttpMonitorExportDto(
                name = record.name,
                displayName = record.displayName,
                url = record.url,
                sensitiveUrl = record.sensitiveUrl,
                uptimeCheckInterval = record.uptimeCheckInterval,
                enabled = record.enabled,
                sslCheckEnabled = record.sslCheckEnabled,
                latencyHistoryEnabled = record.metricsHistoryEnabled,
                requestMethod = record.requestMethod,
                followRedirects = record.followRedirects,
                crossOriginHeaderPropagation = record.crossOriginHeaderPropagation,
                proxy = record.proxy,
                forceNoCache = record.forceNoCache,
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
                category = record.category,
                ignoreConnectivityCheck = record.ignoreConnectivityCheck,
                metaValues = record.metaValuesAsMap(),
            )
        }
    }
}
