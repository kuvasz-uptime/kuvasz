package com.kuvaszuptime.kuvasz.models.events.formatters

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.events.DnsRecordsChangedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerContainerRestartedEvent
import com.kuvaszuptime.kuvasz.models.events.IncidentNoteCreatedEvent
import com.kuvaszuptime.kuvasz.models.events.IncidentNoteEvent
import com.kuvaszuptime.kuvasz.models.events.IncidentNoteUpdatedEvent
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
import com.kuvaszuptime.kuvasz.models.events.sanitizeAsDetails
import com.kuvaszuptime.kuvasz.models.label

abstract class RichTextMessageFormatter : TextMessageFormatter {
    abstract fun bold(input: String): String

    abstract fun italic(input: String): String

    /**
     * Escapes a text that comes from the users (e.g. the name of a monitor), so that it's shown as it is, instead of
     * being interpreted as markup
     */
    abstract fun escape(input: String): String

    /**
     * Same as [escape], but for a text that comes from an external source, e.g. the reason of a failure, or the records
     * of a DNS name
     */
    protected open fun escapeExternal(input: String): String = escape(input)

    private fun formatReason(reason: String): String = italic(escapeExternal(reason))

    override fun toFormattedMessage(event: UptimeMonitorEvent): String =
        event.toStructuredMessage().let { message ->
            listOf(event.getEmoji() + " " + bold(escape(message.summary))) + message.toDetails()
        }.assemble()

    private fun StructuredMonitorMessage.toDetails(): List<String> = when (this) {
        is StructuredHttpMonitorUpMessage -> listOfNotNull(italic(latency), previousDownTime)
        is StructuredPushMonitorUpMessage -> listOfNotNull(previousDownTime)
        is StructuredDownMessage -> listOfNotNull(formatReason(error), extraDetail, previousUpTime)
        is StructuredIcmpMonitorUpMessage -> listOfNotNull(latency?.let { italic(it) }, packetLoss, previousDownTime)
        is StructuredTcpMonitorUpMessage -> listOfNotNull(latency?.let { italic(it) }, previousDownTime)
        is StructuredDnsMonitorUpMessage -> listOfNotNull(latency?.let { italic(it) }, previousDownTime)
        is StructuredDockerMonitorUpMessage -> listOfNotNull(previousDownTime)
    }

    fun toFormattedMessage(event: DnsRecordsChangedEvent): String = event.toStructuredMessage().let { details ->
        listOfNotNull(
            event.getEmoji() + " " + bold(escape(details.summary)),
            details.details.takeIf { it.isNotBlank() }?.let { escapeExternal(it) },
        )
    }.assemble()

    fun toFormattedMessage(event: DockerContainerRestartedEvent): String = event.toStructuredMessage().let { details ->
        listOf(event.getEmoji() + " " + bold(escape(details.summary)), details.details)
    }.assemble()

    fun toFormattedMessage(event: IncidentNoteEvent): String = with(event.note) {
        val headline = when (event) {
            is IncidentNoteCreatedEvent -> Messages.incidentNoteAdded()
            is IncidentNoteUpdatedEvent -> Messages.incidentNoteUpdated()
        }
        listOfNotNull(
            Emoji.MEMO + " " + bold(headline) + " · " + italic(status.label),
            timestamp?.let { noteTime -> italic(Messages.incidentNoteTime(noteTime)) },
            escape(content.sanitizeAsDetails()),
        )
    }.assemble()

    override fun toFormattedMessage(event: SSLMonitorEvent): String = when (event) {
        is SSLValidEvent -> event.toStructuredMessage().let { details ->
            listOfNotNull(
                event.getEmoji() + " " + bold(escape(details.summary)),
                details.previousInvalidEvent
            )
        }

        is SSLWillExpireEvent -> event.toStructuredMessage().let { details ->
            listOf(
                event.getEmoji() + " " + bold(escape(details.summary)),
                italic(details.validUntil)
            )
        }

        is SSLInvalidEvent -> event.toStructuredMessage().let { details ->
            listOfNotNull(
                event.getEmoji() + " " + bold(escape(details.summary)),
                formatReason(details.error),
                details.previousValidEvent
            )
        }
    }.assemble()

    override fun toFormattedMessage(event: MaintenanceWindowEvent): String =
        event.toStructuredMessage().let { details ->
            val headline = event.getEmoji() + " " + bold(escape(details.summary))
            when (details) {
                is StructuredMaintenanceStartMessage ->
                    listOfNotNull(headline, details.description?.let { italic(escape(it)) })

                is StructuredMaintenanceEndMessage -> listOf(headline)
            }
        }.assemble()

    private fun List<String>.assemble(): String = joinToString("\n")
}
