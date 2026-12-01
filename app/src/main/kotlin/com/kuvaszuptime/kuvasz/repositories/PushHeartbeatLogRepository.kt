package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.tables.PushHeartbeatLog.PUSH_HEARTBEAT_LOG
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.chart.PushHeartbeatSeriesDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.models.pagination.Sorting
import com.kuvaszuptime.kuvasz.util.fetchPage
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import com.kuvaszuptime.kuvasz.util.sortedIn
import jakarta.inject.Singleton
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.impl.DSL
import org.jooq.impl.DSL.inline
import org.jooq.impl.SQLDataType
import java.time.Duration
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

    /** The heartbeats of a monitor between [from] and [to], both inclusive, [to] can be open. */
    fun getLogsPage(
        monitorId: Long,
        from: OffsetDateTime,
        to: OffsetDateTime?,
        type: PushHeartbeatType?,
        sorting: Sorting<PushHeartbeatSortField>,
        pageRequest: PageRequest,
    ): PagedResult<PushHeartbeatDto> {
        val condition = logsCondition(monitorId, from, to, type)
        return dslContext
            .select(
                PUSH_HEARTBEAT_LOG.ID.`as`(PushHeartbeatDto::id.name),
                PUSH_HEARTBEAT_LOG.TYPE.`as`(PushHeartbeatDto::type.name),
                PUSH_HEARTBEAT_LOG.ERROR.`as`(PushHeartbeatDto::error.name),
                PUSH_HEARTBEAT_LOG.CREATED_AT.`as`(PushHeartbeatDto::createdAt.name),
            )
            .from(PUSH_HEARTBEAT_LOG)
            .where(condition)
            .fetchPage(
                countQuery = dslContext.selectCount().from(PUSH_HEARTBEAT_LOG).where(condition),
                pageRequest = pageRequest,
                orderBy = listOf(sorting.field.toField().sortedIn(sorting.order), PUSH_HEARTBEAT_LOG.ID.asc()),
                type = PushHeartbeatDto::class.java,
            )
    }

    /**
     * Counts the heartbeats of a monitor per type in the buckets of the given [width] between [from] and [to], both
     * inclusive, [to] can be open, the oldest first. The buckets are aligned to the epoch, so to whole hours, quarters,
     * etc., and the ones without any heartbeat are left out.
     */
    fun fetchBuckets(
        monitorId: Long,
        from: OffsetDateTime,
        to: OffsetDateTime?,
        width: Duration,
    ): PushHeartbeatSeriesDto {
        val bucketStart = DSL.field(
            "floor(extract(epoch from {0}) / {1})::bigint * {2}",
            SQLDataType.BIGINT,
            PUSH_HEARTBEAT_LOG.CREATED_AT,
            inline(width.toSeconds()),
            inline(width.toMillis()),
        )
        val buckets = dslContext
            .select(
                bucketStart.`as`(BUCKET_START),
                countOf(PushHeartbeatType.HEARTBEAT).`as`(HEARTBEATS),
                countOf(PushHeartbeatType.FAILURE).`as`(FAILURES),
                countOf(PushHeartbeatType.MISSED).`as`(MISSED),
            )
            .from(PUSH_HEARTBEAT_LOG)
            .where(logsCondition(monitorId, from, to, type = null))
            .groupBy(bucketStart)
            .asTable("buckets")
        // Ordered outside of the grouping, so the database can hash the logs into buckets instead of sorting them
        val rows = dslContext
            .selectFrom(buckets)
            .orderBy(checkNotNull(buckets.field(BUCKET_START)))
            .fetch()
        return PushHeartbeatSeriesDto(
            timestamps = rows.map { it.get(BUCKET_START, Long::class.java) },
            heartbeats = rows.map { it.get(HEARTBEATS, Int::class.java) },
            failures = rows.map { it.get(FAILURES, Int::class.java) },
            missed = rows.map { it.get(MISSED, Int::class.java) },
        )
    }

    fun deleteLogsBeforeDate(limit: OffsetDateTime) = dslContext
        .delete(PUSH_HEARTBEAT_LOG)
        .where(PUSH_HEARTBEAT_LOG.CREATED_AT.lessThan(limit))
        .execute()

    fun deleteAllByMonitorId(monitorId: Long, txCtx: DSLContext = dslContext) = txCtx
        .delete(PUSH_HEARTBEAT_LOG)
        .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
        .execute()

    private fun logsCondition(
        monitorId: Long,
        from: OffsetDateTime,
        to: OffsetDateTime?,
        type: PushHeartbeatType?,
    ): Condition = PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId)
        .and(isBetween(PUSH_HEARTBEAT_LOG.CREATED_AT, from, to))
        .and(type?.let { PUSH_HEARTBEAT_LOG.TYPE.eq(it) } ?: DSL.noCondition())

    private fun countOf(type: PushHeartbeatType): Field<Int> = DSL.count().filterWhere(PUSH_HEARTBEAT_LOG.TYPE.eq(type))

    private fun PushHeartbeatSortField.toField(): Field<*> = when (this) {
        PushHeartbeatSortField.ID -> PUSH_HEARTBEAT_LOG.ID
        PushHeartbeatSortField.TYPE -> PUSH_HEARTBEAT_LOG.TYPE
        PushHeartbeatSortField.CREATED_AT -> PUSH_HEARTBEAT_LOG.CREATED_AT
    }

    private companion object {
        const val BUCKET_START = "bucket_start"
        const val HEARTBEATS = "heartbeats"
        const val FAILURES = "failures"
        const val MISSED = "missed"
    }
}
