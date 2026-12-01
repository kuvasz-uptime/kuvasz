package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.tables.PushHeartbeatLog.PUSH_HEARTBEAT_LOG
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.models.dto.monitor.chart.ChartPauseDto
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
import java.math.BigDecimal
import java.time.Duration
import java.time.OffsetDateTime

@Singleton
class PushHeartbeatLogRepository(private val dslContext: DSLContext) {

    // Inlined, so the database can tell that the small partial index of the pauses covers it
    private val isPauseMarker =
        PUSH_HEARTBEAT_LOG.TYPE.`in`(inline(PushHeartbeatType.PAUSED), inline(PushHeartbeatType.RESUMED))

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
     * belongs to each interval without any sign of the monitor. A pause or a resume is not a sign of it, so a monitor
     * that is enabled again, while its job is still silent, gets its missed heartbeat at once, as the check counts it.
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
                            .and(
                                PUSH_HEARTBEAT_LOG.TYPE.`in`(
                                    PushHeartbeatType.HEARTBEAT,
                                    PushHeartbeatType.FAILURE,
                                    PushHeartbeatType.MISSED,
                                )
                            )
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
     * The signals of a monitor in the buckets of the given [width] between [from] and [to], both inclusive, [to] can be
     * open, the oldest first, see [PushHeartbeatSeriesDto]. The buckets are aligned to the epoch, so to whole hours,
     * quarters, etc. The gap of the first signal of the period is measured from the last one before it, if there is
     * one. The missed heartbeats are left out of the gaps, as they aren't signals of the monitor. A resumed monitor
     * has nothing recorded for the time when it was disabled, so the gap of its first signal is measured from the
     * resume, which is not a signal or a bucket of its own.
     */
    fun fetchBuckets(
        monitorId: Long,
        from: OffsetDateTime,
        to: OffsetDateTime?,
        width: Duration,
    ): PushHeartbeatSeriesDto {
        val isMissed = PUSH_HEARTBEAT_LOG.TYPE.eq(PushHeartbeatType.MISSED)
        val isSignal = PUSH_HEARTBEAT_LOG.TYPE.`in`(PushHeartbeatType.HEARTBEAT, PushHeartbeatType.FAILURE)
        val previousSignalAt = DSL.lag(PUSH_HEARTBEAT_LOG.CREATED_AT).over(
            DSL.partitionBy(DSL.field(isMissed)).orderBy(PUSH_HEARTBEAT_LOG.CREATED_AT, PUSH_HEARTBEAT_LOG.ID)
        )
        val lastSignalBeforePeriod = DSL.field(
            DSL.select(DSL.max(PUSH_HEARTBEAT_LOG.CREATED_AT))
                .from(PUSH_HEARTBEAT_LOG)
                .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
                .and(isMissed.not())
                .and(PUSH_HEARTBEAT_LOG.CREATED_AT.lessThan(from))
        )
        val signals = dslContext
            .select(
                PUSH_HEARTBEAT_LOG.CREATED_AT,
                PUSH_HEARTBEAT_LOG.TYPE,
                DSL.`when`(isSignal, secondsBetween(previousSignalAt, PUSH_HEARTBEAT_LOG.CREATED_AT)).`as`(GAP),
            )
            .from(PUSH_HEARTBEAT_LOG)
            .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
            .and(PUSH_HEARTBEAT_LOG.CREATED_AT.greaterOrEqual(DSL.coalesce(lastSignalBeforePeriod, DSL.`val`(from))))
            .and(to?.let { PUSH_HEARTBEAT_LOG.CREATED_AT.lessOrEqual(it) } ?: DSL.noCondition())
            .asTable(SIGNALS)
        val createdAt = checkNotNull(signals.field(PUSH_HEARTBEAT_LOG.CREATED_AT))
        val type = checkNotNull(signals.field(PUSH_HEARTBEAT_LOG.TYPE))
        val bucketStart = DSL.field(
            "floor(extract(epoch from {0}) / {1})::bigint * {2}",
            SQLDataType.BIGINT,
            createdAt,
            inline(width.toSeconds()),
            inline(width.toMillis()),
        )
        // Ordered outside of the grouping, so the database can hash the signals into buckets instead of sorting them
        val buckets = dslContext
            .select(
                bucketStart.`as`(BUCKET_START),
                DSL.round(DSL.max(checkNotNull(signals.field(GAP, BigDecimal::class.java))))
                    .cast(SQLDataType.BIGINT)
                    .`as`(LONGEST_GAP),
                DSL.count().filterWhere(type.eq(PushHeartbeatType.FAILURE)).`as`(FAILURES),
                DSL.count().filterWhere(type.eq(PushHeartbeatType.MISSED)).`as`(MISSED),
            )
            .from(signals)
            .where(isBetween(createdAt, from, to))
            .and(type.`in`(PushHeartbeatType.HEARTBEAT, PushHeartbeatType.FAILURE, PushHeartbeatType.MISSED))
            .groupBy(bucketStart)
            .asTable(BUCKETS)
        val rows = dslContext
            .selectFrom(buckets)
            .orderBy(checkNotNull(buckets.field(BUCKET_START)))
            .fetch()
        return PushHeartbeatSeriesDto(
            timestamps = rows.map { it.get(BUCKET_START, Long::class.java) },
            longestGaps = rows.map { it.get(LONGEST_GAP, Long::class.javaObjectType) },
            failures = rows.map { it.get(FAILURES, Int::class.java) },
            missed = rows.map { it.get(MISSED, Int::class.java) },
        )
    }

    /**
     * Deletes the records older than [limit], except the pauses that haven't ended before it: a pause is deleted only
     * together with its end (the RESUMED older than the limit), so a pause that is still going on, or ended after the
     * limit, keeps its start, and it's always known in full.
     */
    fun deleteLogsBeforeDate(limit: OffsetDateTime): Int {
        val resumed = PUSH_HEARTBEAT_LOG.`as`(RESUMED_LOG)
        val pauseEndedBeforeTheLimit = DSL.exists(
            DSL.selectOne()
                .from(resumed)
                .where(resumed.MONITOR_ID.eq(PUSH_HEARTBEAT_LOG.MONITOR_ID))
                .and(resumed.TYPE.eq(inline(PushHeartbeatType.RESUMED)))
                .and(
                    DSL.row(resumed.CREATED_AT, resumed.ID)
                        .gt(PUSH_HEARTBEAT_LOG.CREATED_AT, PUSH_HEARTBEAT_LOG.ID)
                )
                .and(resumed.CREATED_AT.lessThan(limit))
        )
        return dslContext
            .delete(PUSH_HEARTBEAT_LOG)
            .where(PUSH_HEARTBEAT_LOG.CREATED_AT.lessThan(limit))
            .and(PUSH_HEARTBEAT_LOG.TYPE.ne(inline(PushHeartbeatType.PAUSED)).or(pauseEndedBeforeTheLimit))
            .execute()
    }

    /**
     * The times when the monitor was disabled within the period, the oldest first, paired up from the rows recorded
     * when it was paused and resumed, which always come in turns. A pause that started before the period starts with
     * it, as does a resume without a start, which can't happen, see [deleteLogsBeforeDate].
     */
    fun fetchPauses(monitorId: Long, from: OffsetDateTime, to: OffsetDateTime?): List<ChartPauseDto> {
        val wasPausedAtTheStart = dslContext
            .select(PUSH_HEARTBEAT_LOG.TYPE)
            .from(PUSH_HEARTBEAT_LOG)
            .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
            .and(isPauseMarker)
            .and(PUSH_HEARTBEAT_LOG.CREATED_AT.lessThan(from))
            .orderBy(PUSH_HEARTBEAT_LOG.CREATED_AT.desc(), PUSH_HEARTBEAT_LOG.ID.desc())
            .limit(1)
            .fetchOne(PUSH_HEARTBEAT_LOG.TYPE) == PushHeartbeatType.PAUSED
        val markers = dslContext
            .select(PUSH_HEARTBEAT_LOG.TYPE, PUSH_HEARTBEAT_LOG.CREATED_AT)
            .from(PUSH_HEARTBEAT_LOG)
            .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
            .and(isPauseMarker)
            .and(isBetween(PUSH_HEARTBEAT_LOG.CREATED_AT, from, to))
            .orderBy(PUSH_HEARTBEAT_LOG.CREATED_AT, PUSH_HEARTBEAT_LOG.ID)
            .fetch()

        val (pauses, openPauseStart) = markers.fold(
            emptyList<ChartPauseDto>() to from.takeIf { wasPausedAtTheStart },
        ) { (pauses, pausedSince), (type, createdAt) ->
            if (type == PushHeartbeatType.PAUSED) {
                pauses to (pausedSince ?: createdAt)
            } else {
                pauses + pauseOf(pausedSince ?: from, createdAt) to null
            }
        }
        return pauses + listOfNotNull(openPauseStart?.let { pauseOf(it, end = null) })
    }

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

    private fun pauseOf(start: OffsetDateTime, end: OffsetDateTime?) = ChartPauseDto(
        startedAt = start.toInstant().toEpochMilli(),
        endedAt = end?.toInstant()?.toEpochMilli(),
    )

    private fun secondsBetween(start: Field<OffsetDateTime>, end: Field<OffsetDateTime>): Field<BigDecimal> =
        DSL.field("extract(epoch from {0} - {1})", SQLDataType.NUMERIC, end, start)

    private fun PushHeartbeatSortField.toField(): Field<*> = when (this) {
        PushHeartbeatSortField.ID -> PUSH_HEARTBEAT_LOG.ID
        PushHeartbeatSortField.TYPE -> PUSH_HEARTBEAT_LOG.TYPE
        PushHeartbeatSortField.CREATED_AT -> PUSH_HEARTBEAT_LOG.CREATED_AT
    }

    private companion object {
        const val SIGNALS = "signals"
        const val RESUMED_LOG = "resumed"
        const val GAP = "gap"
        const val BUCKETS = "buckets"
        const val BUCKET_START = "bucket_start"
        const val LONGEST_GAP = "longest_gap"
        const val FAILURES = "failures"
        const val MISSED = "missed"
    }
}
