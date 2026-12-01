package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.tables.PushHeartbeatLog.PUSH_HEARTBEAT_LOG
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import jakarta.inject.Singleton
import org.jooq.DSLContext
import org.jooq.impl.DSL
import java.time.OffsetDateTime

@Singleton
class PushHeartbeatLogRepository(private val dslContext: DSLContext) {

    fun insertLog(
        monitorId: Long,
        type: PushHeartbeatType,
        error: String?,
        createdAt: OffsetDateTime,
        txCtx: DSLContext = dslContext,
    ) {
        txCtx.insertInto(PUSH_HEARTBEAT_LOG)
            .set(
                PushHeartbeatLogRecord()
                    .setMonitorId(monitorId)
                    .setType(type)
                    .setError(error)
                    .setCreatedAt(createdAt)
            )
            .execute()
    }

    /**
     * Records a missed heartbeat, but only if nothing was recorded for the monitor within its last heartbeat interval.
     * The missed heartbeats of a monitor that is already down are found by every scheduled check, but only one of them
     * belongs to each interval without any sign of the monitor.
     */
    fun insertMissedIfSilent(monitor: PushMonitorRecord, txCtx: DSLContext = dslContext): Boolean {
        val now = getCurrentTimestamp()
        val silenceStart = now.minusSeconds(monitor.heartbeatInterval)
        return txCtx
            .insertInto(PUSH_HEARTBEAT_LOG)
            .columns(PUSH_HEARTBEAT_LOG.MONITOR_ID, PUSH_HEARTBEAT_LOG.TYPE, PUSH_HEARTBEAT_LOG.CREATED_AT)
            .select(
                DSL.select(DSL.`val`(monitor.id), DSL.`val`(PushHeartbeatType.MISSED), DSL.`val`(now))
                    .whereNotExists(
                        DSL.selectOne()
                            .from(PUSH_HEARTBEAT_LOG)
                            .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitor.id))
                            .and(PUSH_HEARTBEAT_LOG.CREATED_AT.greaterThan(silenceStart))
                    )
            )
            .execute() > 0
    }

    fun deleteLogsBeforeDate(limit: OffsetDateTime) = dslContext
        .delete(PUSH_HEARTBEAT_LOG)
        .where(PUSH_HEARTBEAT_LOG.CREATED_AT.lessThan(limit))
        .execute()

    fun deleteAllByMonitorId(monitorId: Long, txCtx: DSLContext = dslContext) = txCtx
        .delete(PUSH_HEARTBEAT_LOG)
        .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
        .execute()
}
