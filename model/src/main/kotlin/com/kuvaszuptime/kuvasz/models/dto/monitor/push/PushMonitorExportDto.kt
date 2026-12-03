package com.kuvaszuptime.kuvasz.models.dto.monitor.push

import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import io.micronaut.core.annotation.Introspected

@Introspected
data class PushMonitorExportDto(
    val name: String,
    val displayName: String? = null,
    val heartbeatInterval: Long,
    val gracePeriod: Long,
    val clientSecret: String,
    val enabled: Boolean,
    val integrations: Set<IntegrationID>,
    val failureCountThreshold: Long,
    val category: String? = null,
    val ignoreConnectivityCheck: Boolean = MonitorDefaults.IGNORE_CONNECTIVITY_CHECK,
    val metaValues: Map<String, String> = emptyMap(),
    val heartbeatHistoryEnabled: Boolean = PushMonitorDefaults.HEARTBEAT_HISTORY_ENABLED,
) {
    companion object {
        fun fromMonitorRecord(record: PushMonitorRecord): PushMonitorExportDto {
            return PushMonitorExportDto(
                name = record.name,
                displayName = record.displayName,
                heartbeatInterval = record.heartbeatInterval,
                gracePeriod = record.gracePeriod,
                clientSecret = record.clientSecret,
                enabled = record.enabled,
                integrations = record.integrations.toSet(),
                failureCountThreshold = record.failureCountThreshold,
                category = record.category,
                ignoreConnectivityCheck = record.ignoreConnectivityCheck,
                metaValues = record.metaValuesAsMap(),
                heartbeatHistoryEnabled = record.heartbeatHistoryEnabled,
            )
        }
    }
}
