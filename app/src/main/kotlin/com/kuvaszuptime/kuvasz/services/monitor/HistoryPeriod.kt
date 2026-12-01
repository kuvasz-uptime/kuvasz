package com.kuvaszuptime.kuvasz.services.monitor

import com.kuvaszuptime.kuvasz.repositories.periodStart
import jakarta.validation.ValidationException
import java.time.Duration
import java.time.OffsetDateTime

// Far beyond any history, it only keeps the arithmetic of the dates from overflowing
private const val MAX_HISTORY_SPAN_DAYS = 36_500L
private val MAX_HISTORY_SPAN: Duration = Duration.ofDays(MAX_HISTORY_SPAN_DAYS)

/** A period until now ([to] is null), or between two moments, both inclusive, and its length. */
data class HistoryPeriod(val from: OffsetDateTime, val to: OffsetDateTime?, val span: Duration)

/**
 * The period of a monitor's history to show: either a [period] until now (e.g. the last 24 hours), or a range between
 * [from] and [to], but never both of them.
 */
fun historyPeriodOf(period: Duration?, from: OffsetDateTime?, to: OffsetDateTime?): HistoryPeriod = when {
    period != null && from == null && to == null && period > Duration.ZERO && period <= MAX_HISTORY_SPAN ->
        HistoryPeriod(periodStart(period), null, period)

    period == null && from != null && to != null && from.isBefore(to) &&
        Duration.between(from, to) <= MAX_HISTORY_SPAN ->
        HistoryPeriod(from, to, Duration.between(from, to))

    else -> throw ValidationException(
        "Either a positive 'period', or a 'from' earlier than 'to' has to be set, " +
            "not longer than $MAX_HISTORY_SPAN"
    )
}
