package com.kuvaszuptime.kuvasz.models.dto.monitor.icmp

import com.kuvaszuptime.kuvasz.jooq.tables.records.IcmpMonitorRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import io.micronaut.core.annotation.Introspected

@Introspected
data class IcmpMonitorExportDto(
    val name: String,
    val displayName: String? = null,
    val host: String,
    val uptimeCheckInterval: Int,
    val packetCount: Int,
    val timeoutSeconds: Int,
    val packetLossThreshold: Int,
    val failureCountThreshold: Long,
    val enabled: Boolean,
    val integrations: Set<IntegrationID>,
    val metricsHistoryEnabled: Boolean,
    val category: String? = null,
    val ignoreConnectivityCheck: Boolean = MonitorDefaults.IGNORE_CONNECTIVITY_CHECK,
    val metaValues: Map<String, String> = emptyMap(),
) {
    companion object {
        fun fromMonitorRecord(record: IcmpMonitorRecord): IcmpMonitorExportDto {
            return IcmpMonitorExportDto(
                name = record.name,
                displayName = record.displayName,
                host = record.host,
                uptimeCheckInterval = record.uptimeCheckInterval,
                packetCount = record.packetCount,
                timeoutSeconds = record.timeoutSeconds,
                packetLossThreshold = record.packetLossThreshold,
                failureCountThreshold = record.failureCountThreshold,
                enabled = record.enabled,
                integrations = record.integrations.toSet(),
                metricsHistoryEnabled = record.metricsHistoryEnabled,
                category = record.category,
                ignoreConnectivityCheck = record.ignoreConnectivityCheck,
                metaValues = record.metaValuesAsMap(),
            )
        }
    }
}
