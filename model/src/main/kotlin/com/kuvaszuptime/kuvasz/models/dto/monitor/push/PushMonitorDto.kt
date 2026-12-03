package com.kuvaszuptime.kuvasz.models.dto.monitor.push

import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDocs
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema
import java.time.OffsetDateTime

@Introspected
data class PushMonitorDto(
    @param:Schema(description = MonitorDocs.ID, required = true)
    val id: Long,
    @param:Schema(description = MonitorDocs.NAME, required = true)
    val name: String,
    @param:Schema(description = MonitorDocs.DISPLAY_NAME, required = true, nullable = true)
    val displayName: String?,
    @param:Schema(description = PushMonitorDocs.HEARTBEAT_INTERVAL, required = true)
    val heartbeatInterval: Long,
    @param:Schema(description = PushMonitorDocs.GRACE_PERIOD, required = true)
    val gracePeriod: Long,
    @param:Schema(description = PushMonitorDocs.LAST_HEARTBEAT, required = true, nullable = true)
    val lastHeartbeat: OffsetDateTime?,
    @param:Schema(description = PushMonitorDocs.CLIENT_SECRET, required = true)
    val clientSecret: String,
    @param:Schema(description = MonitorDocs.ENABLED, required = true)
    val enabled: Boolean,
    @param:Schema(description = MonitorDocs.INTEGRATIONS, required = true)
    val integrations: Set<IntegrationID>,
    @param:Schema(description = MonitorDocs.CREATED_AT, required = true)
    val createdAt: OffsetDateTime,
    @param:Schema(description = MonitorDocs.UPDATED_AT, required = true, nullable = true)
    val updatedAt: OffsetDateTime,
    @param:Schema(description = MonitorDocs.FAILURE_COUNT_THRESHOLD, required = true)
    val failureCountThreshold: Long,
    @param:Schema(description = MonitorDocs.CATEGORY, required = true, nullable = true)
    val category: String? = null,
    @param:Schema(description = MonitorDocs.IGNORE_CONNECTIVITY_CHECK, required = true)
    val ignoreConnectivityCheck: Boolean,
    @param:Schema(description = MonitorDocs.META_VALUES, required = true)
    val metaValues: Map<String, String>,
    @param:Schema(description = PushMonitorDocs.HEARTBEAT_HISTORY_ENABLED, required = true)
    val heartbeatHistoryEnabled: Boolean,
) {
    companion object {
        fun fromMonitorRecord(record: PushMonitorRecord) =
            PushMonitorDto(
                id = record.id,
                name = record.name,
                displayName = record.displayName,
                heartbeatInterval = record.heartbeatInterval,
                gracePeriod = record.gracePeriod,
                lastHeartbeat = record.lastHeartbeat,
                enabled = record.enabled,
                integrations = record.integrations.toSet(),
                clientSecret = record.clientSecret,
                createdAt = record.createdAt,
                updatedAt = record.updatedAt,
                failureCountThreshold = record.failureCountThreshold,
                category = record.category,
                ignoreConnectivityCheck = record.ignoreConnectivityCheck,
                metaValues = record.metaValuesAsMap(),
                heartbeatHistoryEnabled = record.heartbeatHistoryEnabled,
            )
    }
}
