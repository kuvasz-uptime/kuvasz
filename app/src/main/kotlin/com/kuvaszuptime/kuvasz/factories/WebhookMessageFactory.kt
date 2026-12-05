package com.kuvaszuptime.kuvasz.factories

import com.kuvaszuptime.kuvasz.handlers.toIntegrationEventType
import com.kuvaszuptime.kuvasz.jooq.MonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DnsMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DockerMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.IcmpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.TcpMonitorRecord
import com.kuvaszuptime.kuvasz.models.events.DnsRecordsChangedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerContainerRestartedEvent
import com.kuvaszuptime.kuvasz.models.events.HttpRedirectEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowEvent
import com.kuvaszuptime.kuvasz.models.events.MonitorEvent
import com.kuvaszuptime.kuvasz.models.events.NotifiableEvent
import com.kuvaszuptime.kuvasz.models.events.SSLMonitorEvent
import com.kuvaszuptime.kuvasz.models.events.UptimeMonitorEvent
import com.kuvaszuptime.kuvasz.models.events.formatters.PlainTextMessageFormatter
import com.kuvaszuptime.kuvasz.models.handlers.webhook.GenericWebhookMessage
import com.kuvaszuptime.kuvasz.models.handlers.webhook.WebhookMetaValues
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.monitor.dns.monitorId
import com.kuvaszuptime.kuvasz.models.monitor.docker.monitorId
import com.kuvaszuptime.kuvasz.models.monitor.effectiveName
import com.kuvaszuptime.kuvasz.models.monitor.http.monitorId
import com.kuvaszuptime.kuvasz.models.monitor.icmp.monitorId
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import com.kuvaszuptime.kuvasz.models.monitor.push.monitorId
import com.kuvaszuptime.kuvasz.models.monitor.relativeDetailsUrl
import com.kuvaszuptime.kuvasz.models.monitor.tcp.monitorId
import io.pebbletemplates.pebble.PebbleEngine
import jakarta.inject.Singleton
import java.io.StringWriter

@Singleton
class WebhookMessageFactory(private val templateEngine: PebbleEngine) {

    companion object {
        private const val CONTEXT_TEMPLATE_KEY = "ctx"
    }

    private fun MonitorRecord.urn(): MonitorID = when (this) {
        is HttpMonitorRecord -> this.monitorId()
        is PushMonitorRecord -> this.monitorId()
        is IcmpMonitorRecord -> this.monitorId()
        is TcpMonitorRecord -> this.monitorId()
        is DnsMonitorRecord -> this.monitorId()
        is DockerMonitorRecord -> this.monitorId()
        else -> throw IllegalArgumentException("Invalid monitor type: $this")
    }

    fun fromEvent(event: NotifiableEvent): GenericWebhookMessage = when (event) {
        is MonitorEvent<*> -> fromMonitorEvent(event)
        is MaintenanceWindowEvent -> fromMaintenanceEvent(event)
    }

    private fun fromMonitorEvent(event: MonitorEvent<out MonitorRecord>): GenericWebhookMessage =
        GenericWebhookMessage(
            monitorId = event.monitor.id,
            monitorUrn = event.monitor.urn().toString(),
            monitorName = event.monitor.name,
            monitorLabel = event.monitor.effectiveName,
            monitorDetailsUrl = event.monitor.relativeDetailsUrl,
            timestamp = event.dispatchedAt.toInstant().toEpochMilli(),
            type = event.toIntegrationEventType(),
            eventDetails = event.toFormattedMessage(),
            metaValues = WebhookMetaValues(event.monitor.metaValuesAsMap()),
        )

    fun fromEvent(event: NotifiableEvent, literalTemplate: String): String {
        val compiledTemplate = templateEngine.getTemplate(literalTemplate)
        val writer = StringWriter()
        compiledTemplate.evaluate(writer, mapOf(CONTEXT_TEMPLATE_KEY to fromEvent(event)))

        return writer.toString()
    }

    private fun fromMaintenanceEvent(event: MaintenanceWindowEvent): GenericWebhookMessage =
        GenericWebhookMessage(
            monitorId = 0,
            monitorUrn = "",
            monitorName = "",
            monitorLabel = "",
            monitorDetailsUrl = "",
            timestamp = event.dispatchedAt.toInstant().toEpochMilli(),
            type = event.toIntegrationEventType(),
            eventDetails = PlainTextMessageFormatter.toFormattedMessage(event),
            metaValues = WebhookMetaValues(emptyMap()),
        )

    @Suppress("NotImplementedDeclaration")
    private fun MonitorEvent<*>.toFormattedMessage() = when (this) {
        is UptimeMonitorEvent -> PlainTextMessageFormatter.toFormattedMessage(this)
        is SSLMonitorEvent -> PlainTextMessageFormatter.toFormattedMessage(this)
        is DnsRecordsChangedEvent -> PlainTextMessageFormatter.toFormattedMessage(this)
        is DockerContainerRestartedEvent -> PlainTextMessageFormatter.toFormattedMessage(this)
        is HttpRedirectEvent -> throw NotImplementedError("Redirect events are not supported in webhooks")
    }
}
