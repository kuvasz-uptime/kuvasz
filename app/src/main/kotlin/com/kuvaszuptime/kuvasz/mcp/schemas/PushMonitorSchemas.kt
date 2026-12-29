package com.kuvaszuptime.kuvasz.mcp.schemas

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mcp.ReferenceDescriptions
import com.kuvaszuptime.kuvasz.models.dto.Validation
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.PushMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorCreateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorStatsDto
import io.micronaut.core.annotation.Introspected
import io.micronaut.jsonschema.JsonSchema
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size
import java.time.OffsetDateTime

@JsonSchema
@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class PushMonitorSchema(
    val id: Long,
    val name: String,
    val displayName: String?,
    val heartbeatInterval: Long,
    val gracePeriod: Long,
    val lastHeartbeat: OffsetDateTime?,
    val clientSecret: String,
    val enabled: Boolean,
    val integrations: Set<String>,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
    val category: String?,
    val ignoreConnectivityCheck: Boolean,
    val metaValues: Map<String, String>,
    val failureCountThreshold: Long,
    val heartbeatHistoryEnabled: Boolean,
) {
    companion object {
        fun fromDto(dto: PushMonitorDto) = PushMonitorSchema(
            id = dto.id,
            name = dto.name,
            displayName = dto.displayName,
            heartbeatInterval = dto.heartbeatInterval,
            gracePeriod = dto.gracePeriod,
            lastHeartbeat = dto.lastHeartbeat,
            clientSecret = dto.clientSecret,
            enabled = dto.enabled,
            integrations = dto.integrations.map { it.toString() }.toSet(),
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
            category = dto.category,
            ignoreConnectivityCheck = dto.ignoreConnectivityCheck,
            metaValues = dto.metaValues,
            failureCountThreshold = dto.failureCountThreshold,
            heartbeatHistoryEnabled = dto.heartbeatHistoryEnabled,
        )
    }
}

@JsonSchema
@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class PushMonitorDetailsSchema(
    val id: Long,
    val name: String,
    val displayName: String?,
    val heartbeatInterval: Long,
    val gracePeriod: Long,
    val clientSecret: String,
    val enabled: Boolean,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
    val category: String?,
    val ignoreConnectivityCheck: Boolean,
    val metaValues: Map<String, String>,
    val heartbeatHistoryEnabled: Boolean,
    val uptimeStatus: UptimeStatus?,
    val uptimeStatusStartedAt: OffsetDateTime?,
    val lastUptimeCheck: OffsetDateTime?,
    val lastHeartbeat: OffsetDateTime?,
    val nextExpectedHeartbeat: OffsetDateTime?,
    val uptimeError: String?,
    val integrations: Set<String>,
    val statusPages: Set<String>,
    val failureCountThreshold: Long,
    val inMaintenance: Boolean,
    val maintenanceWindows: List<MaintenanceWindowSummarySchema>,
) {
    companion object {
        fun fromDto(dto: PushMonitorDetailsDto) = PushMonitorDetailsSchema(
            id = dto.id,
            name = dto.name,
            displayName = dto.displayName,
            heartbeatInterval = dto.heartbeatInterval,
            gracePeriod = dto.gracePeriod,
            clientSecret = dto.clientSecret,
            enabled = dto.enabled,
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
            category = dto.category,
            ignoreConnectivityCheck = dto.ignoreConnectivityCheck,
            metaValues = dto.metaValues,
            heartbeatHistoryEnabled = dto.heartbeatHistoryEnabled,
            uptimeStatus = dto.uptimeStatus,
            uptimeStatusStartedAt = dto.uptimeStatusStartedAt,
            lastUptimeCheck = dto.lastUptimeCheck,
            lastHeartbeat = dto.lastHeartbeat,
            nextExpectedHeartbeat = dto.nextExpectedHeartbeat,
            uptimeError = dto.uptimeError,
            integrations = dto.integrations.map { it.toString() }.toSet(),
            statusPages = dto.statusPages,
            failureCountThreshold = dto.failureCountThreshold,
            inMaintenance = dto.inMaintenance,
            maintenanceWindows = dto.maintenanceWindows.map { MaintenanceWindowSummarySchema.fromDto(it) },
        )
    }
}

@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class PushMonitorSummarySchema(
    val id: Long,
    val name: String,
    val displayName: String?,
    val heartbeatInterval: Long,
    val gracePeriod: Long,
    val enabled: Boolean,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
    val uptimeStatus: UptimeStatus?,
    val uptimeStatusStartedAt: OffsetDateTime?,
    val uptimeError: String?,
    val category: String?,
    val ignoreConnectivityCheck: Boolean,
    val heartbeatHistoryEnabled: Boolean,
) {
    companion object {
        fun fromDto(dto: PushMonitorDetailsDto) = PushMonitorSummarySchema(
            id = dto.id,
            name = dto.name,
            displayName = dto.displayName,
            heartbeatInterval = dto.heartbeatInterval,
            gracePeriod = dto.gracePeriod,
            enabled = dto.enabled,
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
            uptimeStatus = dto.uptimeStatus,
            uptimeStatusStartedAt = dto.uptimeStatusStartedAt,
            uptimeError = dto.uptimeError,
            category = dto.category,
            ignoreConnectivityCheck = dto.ignoreConnectivityCheck,
            heartbeatHistoryEnabled = dto.heartbeatHistoryEnabled,
        )
    }
}

@JsonSchema
@Introspected
data class PushMonitorListSchema(
    val monitors: List<PushMonitorSummarySchema>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
    val totalPages: Int,
)

@Introspected
@JsonInclude(JsonInclude.Include.NON_NULL)
data class PushHeartbeatSchema(
    val id: Long,
    val type: PushHeartbeatType,
    val error: String?,
    val createdAt: OffsetDateTime,
) {
    companion object {
        fun fromDto(dto: PushHeartbeatDto) = PushHeartbeatSchema(
            id = dto.id,
            type = dto.type,
            error = dto.error,
            createdAt = dto.createdAt,
        )
    }
}

@JsonSchema
@Introspected
data class PushHeartbeatListSchema(
    val heartbeats: List<PushHeartbeatSchema>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
    val totalPages: Int,
)

@JsonSchema
@Introspected
data class PushMonitorCreatorSchema(
    @get:NotBlank
    val name: String,
    val displayName: String? = null,
    @get:Min(Validation.MIN_HEARTBEAT_INTERVAL)
    val heartbeatInterval: Long,
    @get:PositiveOrZero
    val gracePeriod: Long?,
    @get:NotBlank
    @get:Size(min = Validation.MIN_CLIENT_SECRET_LENGTH)
    val clientSecret: String,
    val enabled: Boolean?,
    @get:JsonPropertyDescription(ReferenceDescriptions.INTEGRATIONS)
    val integrations: List<String>?,
    @get:Positive
    val failureCountThreshold: Long?,
    val category: String? = null,
    val ignoreConnectivityCheck: Boolean?,
    val metaValues: Map<String, String>?,
    val heartbeatHistoryEnabled: Boolean?,
) {
    fun toDto() = PushMonitorCreateDto(
        name = name,
        displayName = displayName,
        heartbeatInterval = heartbeatInterval,
        gracePeriod = gracePeriod ?: PushMonitorDefaults.GRACE_PERIOD_SECONDS,
        enabled = enabled ?: PushMonitorDefaults.MONITOR_ENABLED,
        integrations = integrations,
        clientSecret = clientSecret,
        failureCountThreshold = failureCountThreshold ?: PushMonitorDefaults.FAILURE_COUNT_THRESHOLD,
        category = category,
        ignoreConnectivityCheck = ignoreConnectivityCheck ?: MonitorDefaults.IGNORE_CONNECTIVITY_CHECK,
        metaValues = metaValues.orEmpty(),
        heartbeatHistoryEnabled = heartbeatHistoryEnabled ?: PushMonitorDefaults.HEARTBEAT_HISTORY_ENABLED,
    )
}

@JsonSchema
@Introspected
data class PushMonitorStatsSchema(
    val id: Long,
    val uptimeHistory: HistoricalUptimeStatsSchema,
) {
    companion object {
        fun fromDto(dto: PushMonitorStatsDto) = PushMonitorStatsSchema(
            id = dto.id,
            uptimeHistory = HistoricalUptimeStatsSchema.fromDto(dto.uptimeHistory),
        )
    }
}
