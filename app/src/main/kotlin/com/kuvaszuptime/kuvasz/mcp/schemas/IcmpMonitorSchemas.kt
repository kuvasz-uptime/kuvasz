package com.kuvaszuptime.kuvasz.mcp.schemas

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mcp.ReferenceDescriptions
import com.kuvaszuptime.kuvasz.models.dto.Validation
import com.kuvaszuptime.kuvasz.models.dto.monitor.IcmpMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorCreateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorStatsDto
import io.micronaut.core.annotation.Introspected
import io.micronaut.jsonschema.JsonSchema
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import java.time.OffsetDateTime

@JsonSchema
@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class IcmpMonitorSchema(
    val id: Long,
    val name: String,
    val displayName: String?,
    val host: String,
    val uptimeCheckInterval: Int,
    val packetCount: Int,
    val timeoutSeconds: Int,
    val packetLossThreshold: Int,
    val failureCountThreshold: Long,
    val metricsHistoryEnabled: Boolean,
    val enabled: Boolean,
    val integrations: Set<String>,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
    val category: String?,
    val ignoreConnectivityCheck: Boolean,
    val metaValues: Map<String, String>,
) {
    companion object {
        fun fromDto(dto: IcmpMonitorDto) = IcmpMonitorSchema(
            id = dto.id,
            name = dto.name,
            displayName = dto.displayName,
            host = dto.host,
            uptimeCheckInterval = dto.uptimeCheckInterval,
            packetCount = dto.packetCount,
            timeoutSeconds = dto.timeoutSeconds,
            packetLossThreshold = dto.packetLossThreshold,
            failureCountThreshold = dto.failureCountThreshold,
            metricsHistoryEnabled = dto.metricsHistoryEnabled,
            enabled = dto.enabled,
            integrations = dto.integrations.map { it.toString() }.toSet(),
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
data class IcmpMonitorDetailsSchema(
    val id: Long,
    val name: String,
    val displayName: String?,
    val host: String,
    val uptimeCheckInterval: Int,
    val packetCount: Int,
    val timeoutSeconds: Int,
    val packetLossThreshold: Int,
    val failureCountThreshold: Long,
    val metricsHistoryEnabled: Boolean,
    val enabled: Boolean,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
    val category: String?,
    val ignoreConnectivityCheck: Boolean,
    val metaValues: Map<String, String>,
    val resolvedHost: String?,
    val uptimeStatus: UptimeStatus?,
    val uptimeStatusStartedAt: OffsetDateTime?,
    val lastUptimeCheck: OffsetDateTime?,
    val nextUptimeCheck: OffsetDateTime?,
    val uptimeError: String?,
    val integrations: Set<String>,
    val statusPages: Set<String>,
    val inMaintenance: Boolean,
    val maintenanceWindows: List<MaintenanceWindowSummarySchema>,
) {
    companion object {
        fun fromDto(dto: IcmpMonitorDetailsDto) = IcmpMonitorDetailsSchema(
            id = dto.id,
            name = dto.name,
            displayName = dto.displayName,
            host = dto.host,
            uptimeCheckInterval = dto.uptimeCheckInterval,
            packetCount = dto.packetCount,
            timeoutSeconds = dto.timeoutSeconds,
            packetLossThreshold = dto.packetLossThreshold,
            failureCountThreshold = dto.failureCountThreshold,
            metricsHistoryEnabled = dto.metricsHistoryEnabled,
            enabled = dto.enabled,
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
            category = dto.category,
            ignoreConnectivityCheck = dto.ignoreConnectivityCheck,
            metaValues = dto.metaValues,
            resolvedHost = dto.resolvedHost,
            uptimeStatus = dto.uptimeStatus,
            uptimeStatusStartedAt = dto.uptimeStatusStartedAt,
            lastUptimeCheck = dto.lastUptimeCheck,
            nextUptimeCheck = dto.nextUptimeCheck,
            uptimeError = dto.uptimeError,
            integrations = dto.integrations.map { it.toString() }.toSet(),
            statusPages = dto.statusPages,
            inMaintenance = dto.inMaintenance,
            maintenanceWindows = dto.maintenanceWindows.map { MaintenanceWindowSummarySchema.fromDto(it) },
        )
    }
}

@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class IcmpMonitorSummarySchema(
    val id: Long,
    val name: String,
    val displayName: String?,
    val host: String,
    val uptimeCheckInterval: Int,
    val enabled: Boolean,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
    val uptimeStatus: UptimeStatus?,
    val uptimeStatusStartedAt: OffsetDateTime?,
    val uptimeError: String?,
    val category: String?,
    val ignoreConnectivityCheck: Boolean,
) {
    companion object {
        fun fromDto(dto: IcmpMonitorDetailsDto) = IcmpMonitorSummarySchema(
            id = dto.id,
            name = dto.name,
            displayName = dto.displayName,
            host = dto.host,
            uptimeCheckInterval = dto.uptimeCheckInterval,
            enabled = dto.enabled,
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
            uptimeStatus = dto.uptimeStatus,
            uptimeStatusStartedAt = dto.uptimeStatusStartedAt,
            uptimeError = dto.uptimeError,
            category = dto.category,
            ignoreConnectivityCheck = dto.ignoreConnectivityCheck,
        )
    }
}

@JsonSchema
@Introspected
data class IcmpMonitorListSchema(
    val monitors: List<IcmpMonitorSummarySchema>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
    val totalPages: Int,
)

@JsonSchema
@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class IcmpMonitorStatsSchema(
    val id: Long,
    val metricsHistoryEnabled: Boolean,
    val uptimeHistory: HistoricalUptimeStatsSchema,
    val latencyStats: LatencyStatsSchema?,
    val packetLossStats: PacketLossStatsSchema?,
    val metricsLogs: List<IcmpMetricsLogSchema>,
) {
    companion object {
        fun fromDto(dto: IcmpMonitorStatsDto) = IcmpMonitorStatsSchema(
            id = dto.id,
            metricsHistoryEnabled = dto.metricsHistoryEnabled,
            uptimeHistory = HistoricalUptimeStatsSchema.fromDto(dto.uptimeHistory),
            latencyStats = dto.latencyStats?.let { LatencyStatsSchema.fromDto(it) },
            packetLossStats = dto.packetLossStats?.let { PacketLossStatsSchema.fromDto(it) },
            metricsLogs = dto.metricsLogs.map { IcmpMetricsLogSchema.fromDto(it) },
        )
    }
}

@JsonSchema
@Introspected
data class IcmpMonitorCreatorSchema(
    @get:NotBlank
    val name: String,
    val displayName: String? = null,
    @get:NotBlank
    val host: String,
    @get:Min(Validation.MIN_UPTIME_CHECK_INTERVAL)
    val uptimeCheckInterval: Int,
    val packetCount: Int?,
    val timeoutSeconds: Int?,
    val packetLossThreshold: Int?,
    val failureCountThreshold: Long?,
    val category: String? = null,
    val ignoreConnectivityCheck: Boolean?,
    val metaValues: Map<String, String>?,
    val enabled: Boolean?,
    @get:JsonPropertyDescription(ReferenceDescriptions.INTEGRATIONS)
    val integrations: List<String>?,
    val metricsHistoryEnabled: Boolean?,
) {
    fun toDto() = IcmpMonitorCreateDto(
        name = name,
        displayName = displayName,
        host = host,
        uptimeCheckInterval = uptimeCheckInterval,
        packetCount = packetCount ?: IcmpMonitorDefaults.PACKET_COUNT,
        timeoutSeconds = timeoutSeconds ?: IcmpMonitorDefaults.TIMEOUT_SECONDS,
        packetLossThreshold = packetLossThreshold ?: IcmpMonitorDefaults.PACKET_LOSS_THRESHOLD,
        failureCountThreshold = failureCountThreshold ?: IcmpMonitorDefaults.FAILURE_COUNT_THRESHOLD,
        category = category,
        ignoreConnectivityCheck = ignoreConnectivityCheck ?: MonitorDefaults.IGNORE_CONNECTIVITY_CHECK,
        metaValues = metaValues.orEmpty(),
        enabled = enabled ?: IcmpMonitorDefaults.MONITOR_ENABLED,
        integrations = integrations.orEmpty(),
        metricsHistoryEnabled = metricsHistoryEnabled ?: IcmpMonitorDefaults.METRICS_HISTORY_ENABLED
    )
}
