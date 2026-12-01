package com.kuvaszuptime.kuvasz.services.monitor

import com.kuvaszuptime.kuvasz.jooq.MonitorRecord
import com.kuvaszuptime.kuvasz.jooq.MonitorWithMetricsHistory
import com.kuvaszuptime.kuvasz.models.IncidentType
import com.kuvaszuptime.kuvasz.models.MonitorNotFoundException
import com.kuvaszuptime.kuvasz.models.dto.monitor.chart.ChartIncidentDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.chart.DockerChartDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.chart.IcmpChartDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.chart.LatencyChartDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.chart.PushHeartbeatChartDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.chart.PushHeartbeatSeriesDto
import com.kuvaszuptime.kuvasz.repositories.IncidentRepository
import com.kuvaszuptime.kuvasz.repositories.toStatsDto
import com.kuvaszuptime.kuvasz.services.check.dns.DnsMonitorTypeSupport
import com.kuvaszuptime.kuvasz.services.check.docker.DockerMonitorTypeSupport
import com.kuvaszuptime.kuvasz.services.check.http.HttpMonitorTypeSupport
import com.kuvaszuptime.kuvasz.services.check.icmp.IcmpMonitorTypeSupport
import com.kuvaszuptime.kuvasz.services.check.push.PushMonitorTypeSupport
import com.kuvaszuptime.kuvasz.services.check.tcp.TcpMonitorTypeSupport
import jakarta.inject.Singleton
import java.time.Duration
import java.time.OffsetDateTime

/**
 * The data of the metrics charts on the monitor details pages, either of a `period` until now (e.g. the last 24 hours),
 * or between `from` and `to` (both inclusive). The checks are grouped into buckets, see [chartBucketWidthOf].
 */
@Singleton
class MonitorChartService(
    private val http: HttpMonitorTypeSupport,
    private val tcp: TcpMonitorTypeSupport,
    private val dns: DnsMonitorTypeSupport,
    private val icmp: IcmpMonitorTypeSupport,
    private val docker: DockerMonitorTypeSupport,
    private val push: PushMonitorTypeSupport,
    private val incidentRepository: IncidentRepository,
) {

    fun getHttpMonitorChart(monitorId: Long, period: Duration?, from: OffsetDateTime?, to: OffsetDateTime?) =
        latencyChart(http, IncidentType.HTTP, monitorId, chartPeriodOf(period, from, to))

    fun getTcpMonitorChart(monitorId: Long, period: Duration?, from: OffsetDateTime?, to: OffsetDateTime?) =
        latencyChart(tcp, IncidentType.TCP, monitorId, chartPeriodOf(period, from, to))

    fun getDnsMonitorChart(monitorId: Long, period: Duration?, from: OffsetDateTime?, to: OffsetDateTime?) =
        latencyChart(dns, IncidentType.DNS, monitorId, chartPeriodOf(period, from, to))

    fun getIcmpMonitorChart(monitorId: Long, period: Duration?, from: OffsetDateTime?, to: OffsetDateTime?) =
        icmpChart(monitorId, chartPeriodOf(period, from, to))

    fun getDockerMonitorChart(monitorId: Long, period: Duration?, from: OffsetDateTime?, to: OffsetDateTime?) =
        dockerChart(monitorId, chartPeriodOf(period, from, to))

    fun getPushMonitorChart(monitorId: Long, period: Duration?, from: OffsetDateTime?, to: OffsetDateTime?) =
        pushChart(monitorId, chartPeriodOf(period, from, to))

    private fun pushChart(monitorId: Long, chartPeriod: ChartPeriod): PushHeartbeatChartDto {
        val (from, to, bucketWidth) = chartPeriod
        val monitor = push.repository.findById(monitorId, null) ?: throw MonitorNotFoundException(monitorId)
        val hasHistory = monitor.heartbeatHistoryEnabled
        // The settings are the current ones on every refresh, so the chart follows their changes
        return PushHeartbeatChartDto(
            heartbeatInterval = monitor.heartbeatInterval,
            gracePeriod = monitor.gracePeriod,
            series = if (hasHistory) {
                push.heartbeatLogRepository.fetchBuckets(monitorId, from, to, bucketWidth)
            } else {
                PushHeartbeatSeriesDto.empty()
            },
            incidents = if (hasHistory) incidentsOf(IncidentType.PUSH, monitorId, from, to) else emptyList(),
            pauses = if (hasHistory) {
                push.heartbeatLogRepository.fetchPauses(monitorId, from, to)
            } else {
                emptyList()
            },
        )
    }

    private fun icmpChart(monitorId: Long, chartPeriod: ChartPeriod): IcmpChartDto {
        val (from, to, bucketWidth) = chartPeriod
        return if (!hasMetricsHistory(icmp, monitorId)) {
            IcmpChartDto.empty()
        } else {
            with(icmp.metricsLogRepository) {
                IcmpChartDto(
                    latencyStats = getLatencyMetricsBetween(monitorId, from, to)?.toStatsDto(),
                    packetLossStats = getPacketLossMetricsBetween(monitorId, from, to)?.toStatsDto(),
                    series = fetchIcmpSeries(monitorId, from, to, bucketWidth),
                    incidents = incidentsOf(IncidentType.ICMP, monitorId, from, to),
                )
            }
        }
    }

    private fun dockerChart(monitorId: Long, chartPeriod: ChartPeriod): DockerChartDto {
        val (from, to, bucketWidth) = chartPeriod
        return if (!hasMetricsHistory(docker, monitorId)) {
            DockerChartDto.empty()
        } else {
            with(docker.metricsLogRepository) {
                DockerChartDto(
                    cpuStats = getCpuUsageMetricsBetween(monitorId, from, to)?.toStatsDto(),
                    memoryStats = getMemoryUsageMetricsBetween(monitorId, from, to)?.toStatsDto(),
                    series = fetchDockerSeries(monitorId, from, to, bucketWidth),
                    restarts = fetchRestarts(monitorId, from, to),
                    incidents = incidentsOf(IncidentType.DOCKER, monitorId, from, to),
                )
            }
        }
    }

    private fun <R> latencyChart(
        typeSupport: MetricsHistoryMonitorTypeSupport<*, R, *>,
        incidentType: IncidentType,
        monitorId: Long,
        chartPeriod: ChartPeriod,
    ): LatencyChartDto where R : MonitorRecord, R : MonitorWithMetricsHistory {
        val (from, to, bucketWidth) = chartPeriod
        return if (!hasMetricsHistory(typeSupport, monitorId)) {
            LatencyChartDto.empty()
        } else {
            with(typeSupport.metricsLogRepository) {
                LatencyChartDto(
                    latencyStats = getLatencyMetricsBetween(monitorId, from, to)?.toStatsDto(),
                    series = fetchLatencySeries(monitorId, from, to, bucketWidth),
                    incidents = incidentsOf(incidentType, monitorId, from, to),
                )
            }
        }
    }

    /** Throws if there is no monitor with the given ID. */
    private fun <R> hasMetricsHistory(typeSupport: MetricsHistoryMonitorTypeSupport<*, R, *>, monitorId: Long): Boolean
        where R : MonitorRecord, R : MonitorWithMetricsHistory =
        typeSupport.repository.findById(monitorId, null)
            ?.metricsHistoryEnabled
            ?: throw MonitorNotFoundException(monitorId)

    /** A period until now ([to] is null), or between two moments, and the length of the buckets its checks go into. */
    private data class ChartPeriod(val from: OffsetDateTime, val to: OffsetDateTime?, val bucketWidth: Duration)

    private fun chartPeriodOf(period: Duration?, from: OffsetDateTime?, to: OffsetDateTime?): ChartPeriod =
        historyPeriodOf(period, from, to).let { history ->
            ChartPeriod(history.from, history.to, chartBucketWidthOf(history.span))
        }

    private fun incidentsOf(type: IncidentType, monitorId: Long, from: OffsetDateTime, to: OffsetDateTime?) =
        incidentRepository.getIncidentsOfMonitorBetween(type, monitorId, from, to).map { incident ->
            ChartIncidentDto(
                startedAt = incident.startedAt.toInstant().toEpochMilli(),
                endedAt = incident.endedAt?.toInstant()?.toEpochMilli(),
                details = incident.details,
            )
        }
}
