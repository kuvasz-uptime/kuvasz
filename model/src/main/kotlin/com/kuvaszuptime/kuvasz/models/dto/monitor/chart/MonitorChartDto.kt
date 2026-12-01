package com.kuvaszuptime.kuvasz.models.dto.monitor.chart

import com.kuvaszuptime.kuvasz.models.dto.monitor.docker.CpuUsageStatsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.docker.MemoryUsageStatsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.PacketLossStatsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.stats.LatencyStatsDto
import io.micronaut.core.annotation.Introspected
import java.math.BigDecimal

// The checks of the period are grouped into buckets, so a chart has a bounded number of points (see
// MonitorChartService). The series are sent as one array per column, the same index of the arrays belongs to the same
// bucket, the oldest first. The timestamp of a bucket is the average time of its checks in epoch milliseconds. The
// average, the lowest and the highest readings leave out the checks that have no reading of the measurement the chart
// is about (e.g. the failed ones), and they are null for a bucket that has no reading at all.

@Introspected
data class LatencyChartDto(
    val latencyStats: LatencyStatsDto?,
    val series: LatencySeriesDto,
    val incidents: List<ChartIncidentDto>,
) {
    companion object {
        fun empty() = LatencyChartDto(latencyStats = null, series = LatencySeriesDto.empty(), incidents = emptyList())
    }
}

@Introspected
data class LatencySeriesDto(
    val timestamps: List<Long>,
    val latencies: List<Int?>,
    val lowestLatencies: List<Int?>,
    val highestLatencies: List<Int?>,
) {
    companion object {
        fun empty() = LatencySeriesDto(
            timestamps = emptyList(),
            latencies = emptyList(),
            lowestLatencies = emptyList(),
            highestLatencies = emptyList(),
        )
    }
}

/**
 * How late the signals of a push monitor arrived, see [PushHeartbeatSeriesDto], with the [heartbeatInterval] and the
 * [gracePeriod] of the monitor in seconds, as they are set now, to compare the gaps between the signals with, and the
 * [pauses] of the monitor, when nothing was recorded, because it was disabled.
 */
@Introspected
data class PushHeartbeatChartDto(
    val heartbeatInterval: Long,
    val gracePeriod: Long,
    val series: PushHeartbeatSeriesDto,
    val incidents: List<ChartIncidentDto>,
    val pauses: List<ChartPauseDto>,
)

@Introspected
data class ChartPauseDto(
    val startedAt: Long,
    val endedAt: Long?,
)

/**
 * The signals of a push monitor in buckets: the longest time in seconds between a heartbeat or a failure and the signal
 * before it, which is null if the bucket only has missed heartbeats, and the number of the failures and the missed
 * heartbeats. Unlike the other charts, the timestamp of a bucket is its start, and only the buckets with a heartbeat, a
 * failure, or a missed heartbeat in them are there.
 */
@Introspected
data class PushHeartbeatSeriesDto(
    val timestamps: List<Long>,
    val longestGaps: List<Long?>,
    val failures: List<Int>,
    val missed: List<Int>,
) {
    companion object {
        fun empty() = PushHeartbeatSeriesDto(
            timestamps = emptyList(),
            longestGaps = emptyList(),
            failures = emptyList(),
            missed = emptyList(),
        )
    }
}

@Introspected
data class IcmpChartDto(
    val latencyStats: LatencyStatsDto?,
    val packetLossStats: PacketLossStatsDto?,
    val series: IcmpSeriesDto,
    val incidents: List<ChartIncidentDto>,
) {
    companion object {
        fun empty() = IcmpChartDto(
            latencyStats = null,
            packetLossStats = null,
            series = IcmpSeriesDto.empty(),
            incidents = emptyList(),
        )
    }
}

@Introspected
data class IcmpSeriesDto(
    val timestamps: List<Long>,
    val latencies: List<Int?>,
    val lowestLatencies: List<Int?>,
    val highestLatencies: List<Int?>,
    val packetLossPercentages: List<Int?>,
    val lowestPacketLossPercentages: List<Int?>,
    val highestPacketLossPercentages: List<Int?>,
) {
    companion object {
        fun empty() = IcmpSeriesDto(
            timestamps = emptyList(),
            latencies = emptyList(),
            lowestLatencies = emptyList(),
            highestLatencies = emptyList(),
            packetLossPercentages = emptyList(),
            lowestPacketLossPercentages = emptyList(),
            highestPacketLossPercentages = emptyList(),
        )
    }
}

@Introspected
data class DockerChartDto(
    val cpuStats: CpuUsageStatsDto?,
    val memoryStats: MemoryUsageStatsDto?,
    val series: DockerSeriesDto,
    val restarts: List<DockerRestartPointDto>,
    val incidents: List<ChartIncidentDto>,
) {
    companion object {
        fun empty() = DockerChartDto(
            cpuStats = null,
            memoryStats = null,
            series = DockerSeriesDto.empty(),
            restarts = emptyList(),
            incidents = emptyList(),
        )
    }
}

@Introspected
data class DockerSeriesDto(
    val timestamps: List<Long>,
    val cpuUsagePercentages: List<BigDecimal?>,
    val lowestCpuUsagePercentages: List<BigDecimal?>,
    val highestCpuUsagePercentages: List<BigDecimal?>,
    val memoryUsageBytes: List<Long?>,
    val lowestMemoryUsageBytes: List<Long?>,
    val highestMemoryUsageBytes: List<Long?>,
    val memoryLimitBytes: List<Long?>,
) {
    companion object {
        fun empty() = DockerSeriesDto(
            timestamps = emptyList(),
            cpuUsagePercentages = emptyList(),
            lowestCpuUsagePercentages = emptyList(),
            highestCpuUsagePercentages = emptyList(),
            memoryUsageBytes = emptyList(),
            lowestMemoryUsageBytes = emptyList(),
            highestMemoryUsageBytes = emptyList(),
            memoryLimitBytes = emptyList(),
        )
    }
}

/**
 * A check of a container whose restart count or creation time differs from the previous check that had a count, or the
 * baseline of the next one: the last check with a count before the period, or without one, the first one of the
 * period. The checks in between can't mark a restart, so they are left out. The times are epoch milliseconds, like the
 * timestamps of the series.
 */
@Introspected
data class DockerRestartPointDto(
    val timestamp: Long,
    val restartCount: Int,
    val containerCreatedAt: Long?,
)

/**
 * An incident of the monitor that was open at any point of the period, its times in epoch milliseconds.
 */
@Introspected
data class ChartIncidentDto(
    val startedAt: Long,
    val endedAt: Long?,
    val details: String?,
)
