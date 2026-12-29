package com.kuvaszuptime.kuvasz.mcp.schemas

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import com.kuvaszuptime.kuvasz.jooq.enums.HttpMethod
import com.kuvaszuptime.kuvasz.jooq.enums.SslStatus
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mcp.ReferenceDescriptions
import com.kuvaszuptime.kuvasz.models.dto.Validation
import com.kuvaszuptime.kuvasz.models.dto.monitor.HttpMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorCreateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorStatsDto
import io.micronaut.core.annotation.Introspected
import io.micronaut.jsonschema.JsonSchema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.PositiveOrZero
import java.time.Duration
import java.time.OffsetDateTime

@JsonSchema
@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class HttpMonitorSchema(
    val id: Long,
    val name: String,
    val displayName: String?,
    val url: String,
    val sensitiveUrl: Boolean,
    val uptimeCheckInterval: Int,
    val enabled: Boolean,
    val sslCheckEnabled: Boolean,
    val requestMethod: HttpMethod,
    val latencyHistoryEnabled: Boolean,
    val forceNoCache: Boolean,
    val followRedirects: Boolean,
    val crossOriginHeaderPropagation: Boolean,
    val proxy: String?,
    val sslExpiryThreshold: Int,
    val failureCountThreshold: Long,
    val integrations: Set<String>,
    val expectedStatusCodes: Set<Int>,
    val responseTimeThresholdMillis: Int?,
    val expectedKeyword: String?,
    val expectedKeywordCaseSensitive: Boolean,
    val expectedKeywordNegated: Boolean,
    val requestHeaders: Map<String, String>,
    val expectedHeaders: Map<String, String>,
    val requestBody: String?,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime?,
    val category: String?,
    val ignoreConnectivityCheck: Boolean,
    val metaValues: Map<String, String>,
) {
    companion object {
        fun fromDto(dto: HttpMonitorDto) = HttpMonitorSchema(
            id = dto.id,
            name = dto.name,
            displayName = dto.displayName,
            url = dto.url,
            sensitiveUrl = dto.sensitiveUrl,
            uptimeCheckInterval = dto.uptimeCheckInterval,
            enabled = dto.enabled,
            sslCheckEnabled = dto.sslCheckEnabled,
            requestMethod = dto.requestMethod,
            latencyHistoryEnabled = dto.latencyHistoryEnabled,
            forceNoCache = dto.forceNoCache,
            followRedirects = dto.followRedirects,
            crossOriginHeaderPropagation = dto.crossOriginHeaderPropagation,
            proxy = dto.proxy,
            sslExpiryThreshold = dto.sslExpiryThreshold,
            failureCountThreshold = dto.failureCountThreshold,
            integrations = dto.integrations.map { it.toString() }.toSet(),
            expectedStatusCodes = dto.expectedStatusCodes,
            responseTimeThresholdMillis = dto.responseTimeThresholdMillis,
            expectedKeyword = dto.expectedKeyword,
            expectedKeywordCaseSensitive = dto.expectedKeywordCaseSensitive,
            expectedKeywordNegated = dto.expectedKeywordNegated,
            requestHeaders = dto.requestHeaders,
            expectedHeaders = dto.expectedHeaders,
            requestBody = dto.requestBody,
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
            category = dto.category,
            ignoreConnectivityCheck = dto.ignoreConnectivityCheck,
            metaValues = dto.metaValues,
        )
    }
}

@JsonSchema
@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class HttpMonitorDetailsSchema(
    val id: Long,
    val name: String,
    val displayName: String?,
    val url: String,
    val sensitiveUrl: Boolean,
    val uptimeCheckInterval: Int,
    val enabled: Boolean,
    val sslCheckEnabled: Boolean,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime?,
    val category: String?,
    val ignoreConnectivityCheck: Boolean,
    val metaValues: Map<String, String>,
    val resolvedUrl: String?,
    val uptimeStatus: UptimeStatus?,
    val uptimeStatusStartedAt: OffsetDateTime?,
    val lastUptimeCheck: OffsetDateTime?,
    val nextUptimeCheck: OffsetDateTime?,
    val sslStatus: SslStatus?,
    val sslStatusStartedAt: OffsetDateTime?,
    val lastSSLCheck: OffsetDateTime?,
    val nextSSLCheck: OffsetDateTime?,
    val uptimeError: String?,
    val sslError: String?,
    val requestMethod: HttpMethod,
    val latencyHistoryEnabled: Boolean,
    val forceNoCache: Boolean,
    val followRedirects: Boolean,
    val crossOriginHeaderPropagation: Boolean,
    val proxy: String?,
    val sslExpiryThreshold: Int,
    val failureCountThreshold: Long,
    val sslValidUntil: OffsetDateTime?,
    val integrations: Set<String>,
    val expectedStatusCodes: Set<Int>,
    val responseTimeThresholdMillis: Int?,
    val expectedKeyword: String?,
    val expectedKeywordCaseSensitive: Boolean,
    val expectedKeywordNegated: Boolean,
    val requestHeaders: Map<String, String>,
    val expectedHeaders: Map<String, String>,
    val requestBody: String?,
    val statusPages: Set<String>,
    val inMaintenance: Boolean,
    val maintenanceWindows: List<MaintenanceWindowSummarySchema>,
) {
    companion object {
        fun fromDto(dto: HttpMonitorDetailsDto) =
            HttpMonitorDetailsSchema(
                id = dto.id,
                name = dto.name,
                displayName = dto.displayName,
                url = dto.url,
                sensitiveUrl = dto.sensitiveUrl,
                uptimeCheckInterval = dto.uptimeCheckInterval,
                enabled = dto.enabled,
                sslCheckEnabled = dto.sslCheckEnabled,
                createdAt = dto.createdAt,
                updatedAt = dto.updatedAt,
                category = dto.category,
                ignoreConnectivityCheck = dto.ignoreConnectivityCheck,
                metaValues = dto.metaValues,
                resolvedUrl = dto.resolvedUrl,
                uptimeStatus = dto.uptimeStatus,
                uptimeStatusStartedAt = dto.uptimeStatusStartedAt,
                lastUptimeCheck = dto.lastUptimeCheck,
                nextUptimeCheck = dto.nextUptimeCheck,
                sslStatus = dto.sslStatus,
                sslStatusStartedAt = dto.sslStatusStartedAt,
                lastSSLCheck = dto.lastSSLCheck,
                nextSSLCheck = dto.nextSSLCheck,
                uptimeError = dto.uptimeError,
                sslError = dto.sslError,
                requestMethod = dto.requestMethod,
                latencyHistoryEnabled = dto.latencyHistoryEnabled,
                forceNoCache = dto.forceNoCache,
                followRedirects = dto.followRedirects,
                crossOriginHeaderPropagation = dto.crossOriginHeaderPropagation,
                proxy = dto.proxy,
                sslExpiryThreshold = dto.sslExpiryThreshold,
                failureCountThreshold = dto.failureCountThreshold,
                sslValidUntil = dto.sslValidUntil,
                integrations = dto.integrations.map { it.toString() }.toSet(),
                expectedStatusCodes = dto.expectedStatusCodes,
                responseTimeThresholdMillis = dto.responseTimeThresholdMillis,
                expectedKeyword = dto.expectedKeyword,
                expectedKeywordCaseSensitive = dto.expectedKeywordCaseSensitive,
                expectedKeywordNegated = dto.expectedKeywordNegated,
                requestHeaders = dto.requestHeaders,
                expectedHeaders = dto.expectedHeaders,
                requestBody = dto.requestBody,
                statusPages = dto.statusPages,
                inMaintenance = dto.inMaintenance,
                maintenanceWindows = dto.maintenanceWindows.map { MaintenanceWindowSummarySchema.fromDto(it) },
            )
    }
}

@JsonSchema
@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class HttpMonitorStatsSchema(
    val id: Long,
    val period: String,
    val latencyHistoryEnabled: Boolean,
    val latencyStats: LatencyStatsSchema?,
    val uptimeHistory: HistoricalUptimeStatsSchema,
    val latencyLogs: List<LatencyLogSchema>,
) {
    companion object {
        fun fromDto(dto: HttpMonitorStatsDto, period: Duration) = HttpMonitorStatsSchema(
            id = dto.id,
            period = period.toString(),
            latencyHistoryEnabled = dto.latencyHistoryEnabled,
            latencyStats = dto.latencyStats?.let { LatencyStatsSchema.fromDto(it) },
            uptimeHistory = HistoricalUptimeStatsSchema.fromDto(dto.uptimeHistory),
            latencyLogs = dto.latencyLogs.map { LatencyLogSchema.fromDto(it) },
        )
    }
}

@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class HttpMonitorSummarySchema(
    val id: Long,
    val name: String,
    val displayName: String?,
    val url: String,
    val enabled: Boolean,
    val sslCheckEnabled: Boolean,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime?,
    val uptimeStatus: UptimeStatus?,
    val uptimeStatusStartedAt: OffsetDateTime?,
    val sslStatus: SslStatus?,
    val sslStatusStartedAt: OffsetDateTime?,
    val uptimeError: String?,
    val sslError: String?,
    val sslValidUntil: OffsetDateTime?,
    val category: String?,
    val ignoreConnectivityCheck: Boolean,
) {
    companion object {
        fun fromDto(dto: HttpMonitorDetailsDto) =
            HttpMonitorSummarySchema(
                id = dto.id,
                name = dto.name,
                displayName = dto.displayName,
                url = dto.url,
                enabled = dto.enabled,
                sslCheckEnabled = dto.sslCheckEnabled,
                createdAt = dto.createdAt,
                updatedAt = dto.updatedAt,
                uptimeStatus = dto.uptimeStatus,
                uptimeStatusStartedAt = dto.uptimeStatusStartedAt,
                sslStatus = dto.sslStatus,
                sslStatusStartedAt = dto.sslStatusStartedAt,
                uptimeError = dto.uptimeError,
                sslError = dto.sslError,
                sslValidUntil = dto.sslValidUntil,
                category = dto.category,
                ignoreConnectivityCheck = dto.ignoreConnectivityCheck,
            )
    }
}

@JsonSchema
@Introspected
data class HttpMonitorListSchema(
    val monitors: List<HttpMonitorSummarySchema>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
    val totalPages: Int,
)

@Introspected
@JsonSchema
data class HttpMonitorCreatorSchema(
    @get:NotBlank
    val name: String,
    val displayName: String? = null,
    val url: String,
    val sensitiveUrl: Boolean?,
    @get:Min(Validation.MIN_UPTIME_CHECK_INTERVAL)
    val uptimeCheckInterval: Int,
    val enabled: Boolean?,
    val sslCheckEnabled: Boolean?,
    val requestMethod: HttpMethod?,
    val latencyHistoryEnabled: Boolean?,
    val forceNoCache: Boolean?,
    val followRedirects: Boolean?,
    val crossOriginHeaderPropagation: Boolean?,
    val proxy: String? = null,
    @get:PositiveOrZero
    val sslExpiryThreshold: Int?,
    @get:JsonPropertyDescription(ReferenceDescriptions.INTEGRATIONS)
    val integrations: List<String>?,
    val expectedStatusCodes: List<Int>?,
    @get:Positive
    @get:Max(Validation.MAX_RESPONSE_TIME_THRESHOLD_MILLIS)
    val responseTimeThresholdMillis: Int? = null,
    val expectedKeyword: String? = null,
    val expectedKeywordCaseSensitive: Boolean?,
    val expectedKeywordNegated: Boolean?,
    val requestHeaders: Map<String, String>?,
    val expectedHeaders: Map<String, String>?,
    val requestBody: String? = null,
    @get:Positive
    val failureCountThreshold: Long?,
    val category: String? = null,
    val ignoreConnectivityCheck: Boolean?,
    val metaValues: Map<String, String>?,
) {

    fun toDto() = HttpMonitorCreateDto(
        name = name,
        displayName = displayName,
        url = url,
        sensitiveUrl = sensitiveUrl ?: HttpMonitorDefaults.SENSITIVE_URL,
        uptimeCheckInterval = uptimeCheckInterval,
        enabled = enabled ?: HttpMonitorDefaults.MONITOR_ENABLED,
        sslCheckEnabled = sslCheckEnabled ?: HttpMonitorDefaults.SSL_CHECK_ENABLED,
        requestMethod = requestMethod ?: HttpMethod.valueOf(HttpMonitorDefaults.REQUEST_METHOD),
        latencyHistoryEnabled = latencyHistoryEnabled ?: HttpMonitorDefaults.LATENCY_HISTORY_ENABLED,
        forceNoCache = forceNoCache ?: HttpMonitorDefaults.FORCE_NO_CACHE,
        followRedirects = followRedirects ?: HttpMonitorDefaults.FOLLOW_REDIRECTS,
        crossOriginHeaderPropagation = crossOriginHeaderPropagation
            ?: HttpMonitorDefaults.CROSS_ORIGIN_HEADER_PROPAGATION,
        proxy = proxy,
        sslExpiryThreshold = sslExpiryThreshold ?: HttpMonitorDefaults.SSL_EXPIRY_THRESHOLD_DAYS,
        integrations = integrations,
        expectedStatusCodes = expectedStatusCodes.orEmpty(),
        responseTimeThresholdMillis = responseTimeThresholdMillis,
        expectedKeyword = expectedKeyword,
        expectedKeywordCaseSensitive = expectedKeywordCaseSensitive
            ?: HttpMonitorDefaults.EXPECTED_KEYWORD_CASE_SENSITIVE,
        expectedKeywordNegated = expectedKeywordNegated ?: HttpMonitorDefaults.EXPECTED_KEYWORD_NEGATED,
        requestHeaders = requestHeaders.orEmpty(),
        expectedHeaders = expectedHeaders.orEmpty(),
        requestBody = requestBody,
        failureCountThreshold = failureCountThreshold ?: HttpMonitorDefaults.FAILURE_COUNT_THRESHOLD,
        category = category,
        ignoreConnectivityCheck = ignoreConnectivityCheck ?: MonitorDefaults.IGNORE_CONNECTIVITY_CHECK,
        metaValues = metaValues.orEmpty(),
    )
}
