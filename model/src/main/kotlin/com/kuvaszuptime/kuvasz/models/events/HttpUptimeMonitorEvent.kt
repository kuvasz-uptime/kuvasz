package com.kuvaszuptime.kuvasz.models.events

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.monitor.effectiveName
import com.kuvaszuptime.kuvasz.models.monitor.http.safeDisplayUrl
import com.kuvaszuptime.kuvasz.util.toDurationString
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.exceptions.HttpClientResponseException

sealed class HttpUptimeMonitorEvent : UptimeMonitorEvent() {
    abstract override val previousEvent: HttpUptimeEventRecord?
}

data class HttpMonitorUpEvent(
    override val monitor: HttpMonitorRecord,
    val status: HttpStatus,
    val latency: Int,
    override val previousEvent: HttpUptimeEventRecord?
) : HttpUptimeMonitorEvent() {

    override val uptimeStatus = UptimeStatus.UP

    override fun toStructuredMessage() =
        StructuredHttpMonitorUpMessage(
            summary = Messages.yourMonitorIsUp(monitor.effectiveName, monitor.safeDisplayUrl, status.code),
            latency = Messages.latencyIs(latency),
            previousDownTime = getEndedEventDuration().toDurationString()?.let { Messages.wasDownFor(it) }
        )
}

data class HttpMonitorDownEvent(
    override val monitor: HttpMonitorRecord,
    val status: HttpStatus?,
    val error: Exception,
    override val previousEvent: HttpUptimeEventRecord?
) : HttpUptimeMonitorEvent() {

    override val uptimeStatus = UptimeStatus.DOWN

    override fun toStructuredMessage(): StructuredMonitorDownMessage {
        // The message of a response exception either repeats the status, or comes from the body of the response
        val isStatusEnough = status != null && error is HttpClientResponseException
        val structuredError = listOfNotNull(
            status?.let { "${it.code} ${it.reason}" },
            error.takeUnless { isStatusEnough }?.message?.sanitizeAsError(),
        ).joinToString(": ")

        return StructuredMonitorDownMessage(
            summary = Messages.yourMonitorIsDown(
                monitor.effectiveName,
                monitor.safeDisplayUrl,
                status?.let { " (" + it.code + ")" }.orEmpty(),
            ),
            error = Messages.reasonExplanation(structuredError),
            previousUpTime = getEndedEventDuration().toDurationString()?.let { Messages.wasUpFor(it) }
        )
    }
}
