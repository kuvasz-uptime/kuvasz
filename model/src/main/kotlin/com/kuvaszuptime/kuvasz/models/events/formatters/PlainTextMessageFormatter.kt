package com.kuvaszuptime.kuvasz.models.events.formatters

import com.kuvaszuptime.kuvasz.models.events.DnsRecordsChangedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerContainerRestartedEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowEvent
import com.kuvaszuptime.kuvasz.models.events.SSLInvalidEvent
import com.kuvaszuptime.kuvasz.models.events.SSLMonitorEvent
import com.kuvaszuptime.kuvasz.models.events.SSLValidEvent
import com.kuvaszuptime.kuvasz.models.events.SSLWillExpireEvent
import com.kuvaszuptime.kuvasz.models.events.StructuredDnsMonitorUpMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredDockerMonitorUpMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredDownMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredHttpMonitorUpMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredIcmpMonitorUpMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredMaintenanceEndMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredMaintenanceStartMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredMonitorMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredPushMonitorUpMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredTcpMonitorUpMessage
import com.kuvaszuptime.kuvasz.models.events.UptimeMonitorEvent

object PlainTextMessageFormatter : TextMessageFormatter {

    override fun toFormattedMessage(event: UptimeMonitorEvent): String =
        event.toStructuredMessage().let { message ->
            listOf(message.summary) + message.toDetails()
        }.assemble()

    private fun StructuredMonitorMessage.toDetails(): List<String> = when (this) {
        is StructuredHttpMonitorUpMessage -> listOfNotNull(latency, previousDownTime)
        is StructuredPushMonitorUpMessage -> listOfNotNull(previousDownTime)
        is StructuredDownMessage -> listOfNotNull(error, extraDetail, previousUpTime)
        is StructuredIcmpMonitorUpMessage -> listOfNotNull(latency, packetLoss, previousDownTime)
        is StructuredTcpMonitorUpMessage -> listOfNotNull(latency, previousDownTime)
        is StructuredDnsMonitorUpMessage -> listOfNotNull(latency, previousDownTime)
        is StructuredDockerMonitorUpMessage -> listOfNotNull(previousDownTime)
    }

    fun toFormattedMessage(event: DnsRecordsChangedEvent): String =
        event.toStructuredMessage().run { listOf(summary, details).assemble() }

    fun toFormattedMessage(event: DockerContainerRestartedEvent): String =
        event.toStructuredMessage().run { listOf(summary, details).assemble() }

    override fun toFormattedMessage(event: SSLMonitorEvent): String {
        val messageParts: List<String> = when (event) {
            is SSLValidEvent -> event.toStructuredMessage().let { details ->
                listOfNotNull(
                    details.summary,
                    details.previousInvalidEvent
                )
            }

            is SSLWillExpireEvent -> event.toStructuredMessage().let { details ->
                listOf(
                    details.summary,
                    details.validUntil
                )
            }

            is SSLInvalidEvent -> event.toStructuredMessage().let { details ->
                listOfNotNull(
                    details.summary,
                    details.error,
                    details.previousValidEvent
                )
            }
        }

        return messageParts.assemble()
    }

    override fun toFormattedMessage(event: MaintenanceWindowEvent): String =
        event.toStructuredMessage().let { details ->
            when (details) {
                is StructuredMaintenanceStartMessage -> listOfNotNull(details.summary, details.description)
                is StructuredMaintenanceEndMessage -> listOf(details.summary)
            }
        }.assemble()

    private fun List<String>.assemble(): String = joinToString("\n")
}
