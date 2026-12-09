package com.kuvaszuptime.kuvasz.models.dto.monitor.dns

import com.kuvaszuptime.kuvasz.jooq.enums.DnsResponseCode
import com.kuvaszuptime.kuvasz.jooq.enums.DnsTransport
import com.kuvaszuptime.kuvasz.jooq.tables.records.DnsMonitorRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDocs
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordMatcher
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordType
import com.kuvaszuptime.kuvasz.models.monitor.dns.recordMatchersAsList
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema
import java.time.OffsetDateTime

@Introspected
data class DnsMonitorDto(
    @param:Schema(description = MonitorDocs.ID, required = true)
    val id: Long,
    @param:Schema(description = MonitorDocs.NAME, required = true)
    val name: String,
    @param:Schema(description = MonitorDocs.DISPLAY_NAME, required = true, nullable = true)
    val displayName: String?,
    @param:Schema(description = DnsMonitorDocs.HOST, required = true)
    val host: String,
    @param:Schema(description = DnsMonitorDocs.RESOLVER_HOST, required = true, nullable = true)
    val resolverHost: String?,
    @param:Schema(description = DnsMonitorDocs.RESOLVER_PORT, required = true)
    val resolverPort: Int,
    @param:Schema(description = DnsMonitorDocs.TRANSPORT, required = true)
    val transport: DnsTransport,
    @param:Schema(description = DnsMonitorDocs.RECORD_MATCHERS, required = true)
    val recordMatchers: List<DnsRecordMatcher>,
    @param:Schema(description = DnsMonitorDocs.EXPECTED_RESPONSE_CODE, required = true)
    val expectedResponseCode: DnsResponseCode,
    @param:Schema(description = DnsMonitorDocs.INCLUDE_ALL_SECTIONS, required = true)
    val includeAllSections: Boolean,
    @param:Schema(description = DnsMonitorDocs.DRIFT_DETECTION_ENABLED, required = true)
    val driftDetectionEnabled: Boolean,
    @param:Schema(description = DnsMonitorDocs.DRIFT_RECORD_TYPES, required = true)
    val driftRecordTypes: List<DnsRecordType>,
    @param:Schema(description = MonitorDocs.UPTIME_CHECK_INTERVAL, required = true)
    val uptimeCheckInterval: Int,
    @param:Schema(description = DnsMonitorDocs.TIMEOUT_MS, required = true)
    val timeoutMs: Int,
    @param:Schema(description = DnsMonitorDocs.LATENCY_THRESHOLD_MS, required = true, nullable = true)
    val latencyThresholdMs: Int?,
    @param:Schema(description = MonitorDocs.FAILURE_COUNT_THRESHOLD, required = true)
    val failureCountThreshold: Long,
    @param:Schema(description = DnsMonitorDocs.METRICS_HISTORY_ENABLED, required = true)
    val metricsHistoryEnabled: Boolean,
    @param:Schema(description = MonitorDocs.ENABLED, required = true)
    val enabled: Boolean,
    @param:Schema(description = MonitorDocs.INTEGRATIONS, required = true)
    val integrations: Set<IntegrationID>,
    @param:Schema(description = MonitorDocs.CREATED_AT, required = true)
    val createdAt: OffsetDateTime,
    @param:Schema(description = MonitorDocs.UPDATED_AT, required = true)
    val updatedAt: OffsetDateTime,
    @param:Schema(description = MonitorDocs.CATEGORY, required = true, nullable = true)
    val category: String? = null,
    @param:Schema(description = MonitorDocs.IGNORE_CONNECTIVITY_CHECK, required = true)
    val ignoreConnectivityCheck: Boolean,
    @param:Schema(description = MonitorDocs.META_VALUES, required = true)
    val metaValues: Map<String, String>,
) {
    companion object {
        fun fromMonitorRecord(record: DnsMonitorRecord) = DnsMonitorDto(
            id = record.id,
            name = record.name,
            displayName = record.displayName,
            host = record.host,
            resolverHost = record.resolverHost,
            resolverPort = record.resolverPort,
            transport = record.transport,
            recordMatchers = record.recordMatchersAsList(),
            expectedResponseCode = record.expectedResponseCode,
            includeAllSections = record.includeAllSections,
            driftDetectionEnabled = record.driftDetectionEnabled,
            driftRecordTypes = record.driftRecordTypes.toList(),
            uptimeCheckInterval = record.uptimeCheckInterval,
            timeoutMs = record.timeoutMs,
            latencyThresholdMs = record.latencyThresholdMs,
            failureCountThreshold = record.failureCountThreshold,
            metricsHistoryEnabled = record.metricsHistoryEnabled,
            enabled = record.enabled,
            integrations = record.integrations.toSet(),
            createdAt = record.createdAt,
            updatedAt = record.updatedAt,
            category = record.category,
            ignoreConnectivityCheck = record.ignoreConnectivityCheck,
            metaValues = record.metaValuesAsMap(),
        )
    }
}
