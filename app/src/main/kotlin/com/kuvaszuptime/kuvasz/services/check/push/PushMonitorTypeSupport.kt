package com.kuvaszuptime.kuvasz.services.check.push

import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.models.dto.monitor.PushMonitorDetailsDto
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.models.monitor.push.PushMonitorCreator
import com.kuvaszuptime.kuvasz.models.monitor.push.affectsFailureCounting
import com.kuvaszuptime.kuvasz.repositories.PendingFailureRepository
import com.kuvaszuptime.kuvasz.repositories.PushHeartbeatLogRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.services.monitor.MonitorTypeSupport
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import jakarta.inject.Singleton
import org.jooq.DSLContext

@Singleton
class PushMonitorTypeSupport(
    override val repository: PushMonitorRepository,
    val pendingFailureRepository: PendingFailureRepository,
    val heartbeatLogRepository: PushHeartbeatLogRepository,
) : MonitorTypeSupport<PushMonitorCreator, PushMonitorRecord, PushMonitorDetailsDto> {

    override fun onUpserted(previous: PushMonitorRecord?, upserted: PushMonitorRecord, txCtx: DSLContext) {
        // The already recorded failures were counted against the previous settings of the monitor, so they are not
        // comparable to the updated ones anymore
        if (previous != null && upserted.affectsFailureCounting(previous)) {
            pendingFailureRepository.deleteByMonitorId(upserted.id, txCtx)
        }
        if (previous != null && previous.heartbeatHistoryEnabled && !upserted.heartbeatHistoryEnabled) {
            heartbeatLogRepository.deleteAllByMonitorId(upserted.id, txCtx)
        }
        // Nothing is recorded while a monitor is disabled, so its pauses are marked: the chart shows them, and the gap
        // after a pause is measured from its end instead. A monitor created as disabled starts with a pause.
        val wasPaused = previous?.isPausedWithHistory == true
        val pauseMarker = when {
            !wasPaused && upserted.isPausedWithHistory -> PushHeartbeatType.PAUSED
            wasPaused && upserted.enabled && upserted.heartbeatHistoryEnabled -> PushHeartbeatType.RESUMED
            else -> null
        }
        pauseMarker?.let { type ->
            heartbeatLogRepository.insertLog(
                monitorId = upserted.id,
                type = type,
                error = null,
                createdAt = getCurrentTimestamp(),
                txCtx = txCtx,
            )
        }
    }
}

private val PushMonitorRecord.isPausedWithHistory: Boolean
    get() = !enabled && heartbeatHistoryEnabled
