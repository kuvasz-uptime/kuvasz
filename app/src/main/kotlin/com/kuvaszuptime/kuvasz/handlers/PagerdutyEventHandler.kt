package com.kuvaszuptime.kuvasz.handlers

import com.kuvaszuptime.kuvasz.models.events.DnsMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.DnsMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.DnsRecordsChangedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerContainerRestartedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.DockerMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowEndEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowStartEvent
import com.kuvaszuptime.kuvasz.models.events.MonitorEvent
import com.kuvaszuptime.kuvasz.models.events.PushMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.PushMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.SSLInvalidEvent
import com.kuvaszuptime.kuvasz.models.events.SSLMonitorEvent
import com.kuvaszuptime.kuvasz.models.events.SSLValidEvent
import com.kuvaszuptime.kuvasz.models.events.SSLWillExpireEvent
import com.kuvaszuptime.kuvasz.models.events.StructuredDownMessage
import com.kuvaszuptime.kuvasz.models.events.StructuredSSLInvalidMessage
import com.kuvaszuptime.kuvasz.models.events.TcpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.TcpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.UptimeMonitorEvent
import com.kuvaszuptime.kuvasz.models.events.formatters.PlainTextMessageFormatter
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationType
import com.kuvaszuptime.kuvasz.models.handlers.PagerdutyConfig
import com.kuvaszuptime.kuvasz.models.handlers.pagerduty.PagerdutyResolveRequest
import com.kuvaszuptime.kuvasz.models.handlers.pagerduty.PagerdutySeverity
import com.kuvaszuptime.kuvasz.models.handlers.pagerduty.PagerdutyTriggerPayload
import com.kuvaszuptime.kuvasz.models.handlers.pagerduty.PagerdutyTriggerRequest
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.services.integrations.IntegrationRepository
import com.kuvaszuptime.kuvasz.services.integrations.PagerdutyAPIClient
import com.kuvaszuptime.kuvasz.util.loggerFor
import com.kuvaszuptime.kuvasz.util.truncatedTo
import io.micronaut.context.annotation.Context
import io.micronaut.context.annotation.Requires
import java.util.UUID

@Context
@Requires(bean = PagerdutyConfig::class)
class PagerdutyEventHandler(
    eventDispatcher: EventDispatcher,
    private val apiClient: PagerdutyAPIClient,
    integrationRepository: IntegrationRepository,
) : NotificationEventHandler(eventDispatcher, integrationRepository) {

    override val logger = loggerFor<PagerdutyEventHandler>()

    override val integrationType: IntegrationType = IntegrationType.PAGERDUTY

    init {
        logger.info("PagerDuty event handler has been initialized")
    }

    private val MaintenanceWindowEvent.deduplicationKey: String
        get() = "kuvasz_maintenance_${window.id}"

    private val UptimeMonitorEvent.deduplicationKey: String
        get() = "kuvasz_uptime_${monitor.id}"

    private val SSLMonitorEvent.deduplicationKey: String
        get() = "kuvasz_ssl_${monitor.id}"

    // Drift is a point-in-time signal rather than an incident: nothing ever resolves these alerts, so every
    // occurrence gets its own key. Deriving the key from the answer set instead would fold a monitor that flaps back
    // to a set it already alerted about into the still-open alert of the earlier change, dropping it silently.
    private val DnsRecordsChangedEvent.deduplicationKey: String
        get() = "kuvasz_dns_drift_${monitor.id}_${UUID.randomUUID()}"

    // A restart is a point-in-time signal as well, so every occurrence gets its own, never resolved alert
    private val DockerContainerRestartedEvent.deduplicationKey: String
        get() = "kuvasz_docker_restart_${monitor.id}_${UUID.randomUUID()}"

    override fun handleMaintenanceEvent(event: MaintenanceWindowEvent) {
        val integrationKeys = filterMaintenanceTargets(event).map { (it as PagerdutyConfig).integrationKey }
        when (event) {
            is MaintenanceWindowStartEvent ->
                integrationKeys.forEach { integrationKey ->
                    val request = event.toTriggerRequest(
                        serviceKey = integrationKey,
                        deduplicationKey = event.deduplicationKey,
                        severity = PagerdutySeverity.WARNING,
                    )
                    apiClient.triggerAlert(request).handleResponse()
                }

            is MaintenanceWindowEndEvent ->
                integrationKeys.forEach { integrationKey ->
                    val request = createResolveRequest(
                        serviceKey = integrationKey,
                        deduplicationKey = event.deduplicationKey,
                    )
                    apiClient.resolveAlert(request).handleResponse()
                }
        }
    }

    override fun handleUptimeEvent(event: UptimeMonitorEvent) {
        val integrationKeys = filterTargetConfigs(event).map { (it as PagerdutyConfig).integrationKey }
        when (event) {
            is HttpMonitorUpEvent, is PushMonitorUpEvent, is IcmpMonitorUpEvent, is TcpMonitorUpEvent,
            is DnsMonitorUpEvent, is DockerMonitorUpEvent ->
                integrationKeys.forEach { integrationKey ->
                    val request = createResolveRequest(
                        serviceKey = integrationKey,
                        deduplicationKey = event.deduplicationKey
                    )
                    apiClient.resolveAlert(request).handleResponse()
                }

            is HttpMonitorDownEvent, is PushMonitorDownEvent, is IcmpMonitorDownEvent, is TcpMonitorDownEvent,
            is DnsMonitorDownEvent, is DockerMonitorDownEvent ->
                integrationKeys.forEach { integrationKey ->
                    val request = event.toTriggerRequest(
                        serviceKey = integrationKey,
                        deduplicationKey = event.deduplicationKey
                    )
                    apiClient.triggerAlert(request).handleResponse()
                }
        }
    }

    override fun handleSSLEvent(event: SSLMonitorEvent) {
        val integrationKeys = filterTargetConfigs(event).map { (it as PagerdutyConfig).integrationKey }
        when (event) {
            is SSLValidEvent ->
                integrationKeys.forEach { integrationKey ->
                    val request = createResolveRequest(
                        serviceKey = integrationKey,
                        deduplicationKey = event.deduplicationKey
                    )
                    apiClient.resolveAlert(request).handleResponse()
                }

            is SSLInvalidEvent ->
                integrationKeys.forEach { integrationKey ->
                    val request = event.toTriggerRequest(
                        serviceKey = integrationKey,
                        deduplicationKey = event.deduplicationKey
                    )
                    apiClient.triggerAlert(request).handleResponse()
                }

            is SSLWillExpireEvent ->
                integrationKeys.forEach { integrationKey ->
                    val request = event.toTriggerRequest(
                        serviceKey = integrationKey,
                        deduplicationKey = event.deduplicationKey,
                        severity = PagerdutySeverity.WARNING
                    )
                    apiClient.triggerAlert(request).handleResponse()
                }
        }
    }

    override fun handleDnsRecordsChangedEvent(event: DnsRecordsChangedEvent) {
        val integrationKeys = filterTargetConfigs(event).map { (it as PagerdutyConfig).integrationKey }
        // Resolved once, so that a single change stays one alert identity across every targeted integration
        val deduplicationKey = event.deduplicationKey
        integrationKeys.forEach { integrationKey ->
            val request = event.toTriggerRequest(
                serviceKey = integrationKey,
                deduplicationKey = deduplicationKey,
                severity = PagerdutySeverity.WARNING,
            )
            apiClient.triggerAlert(request).handleResponse()
        }
    }

    override fun handleDockerContainerRestartedEvent(event: DockerContainerRestartedEvent) {
        val integrationKeys = filterTargetConfigs(event).map { (it as PagerdutyConfig).integrationKey }
        // Resolved once, so that a single restart stays one alert identity across every targeted integration
        val deduplicationKey = event.deduplicationKey
        integrationKeys.forEach { integrationKey ->
            val request = event.toTriggerRequest(
                serviceKey = integrationKey,
                deduplicationKey = deduplicationKey,
                severity = PagerdutySeverity.WARNING,
            )
            apiClient.triggerAlert(request).handleResponse()
        }
    }

    private fun MaintenanceWindowEvent.toTriggerRequest(
        serviceKey: String,
        deduplicationKey: String,
        severity: PagerdutySeverity,
    ) =
        PagerdutyTriggerRequest(
            routingKey = serviceKey,
            dedupKey = deduplicationKey,
            payload = PagerdutyTriggerPayload(
                summary = PlainTextMessageFormatter.toFormattedMessage(this),
                source = window.name,
                severity = severity
            )
        )

    private fun MonitorEvent<*>.toTriggerRequest(
        serviceKey: String,
        deduplicationKey: String,
        severity: PagerdutySeverity = PagerdutySeverity.CRITICAL
    ) =
        PagerdutyTriggerRequest(
            routingKey = serviceKey,
            dedupKey = deduplicationKey,
            payload = PagerdutyTriggerPayload(
                summary = toAlertSummary(),
                // The unique name, which doesn't change with the display name, so the routing rules keep matching
                source = monitor.name,
                severity = severity
            )
        )

    private fun MonitorEvent<*>.toAlertSummary(): String {
        val message = toStructuredMessage()
        val reason = when (message) {
            is StructuredDownMessage -> message.error
            is StructuredSSLInvalidMessage -> message.error
            else -> null
        }
        return listOfNotNull(message.summary, reason).joinToString(". ").truncatedTo(SUMMARY_MAX_LENGTH)
    }

    private fun createResolveRequest(serviceKey: String, deduplicationKey: String) =
        PagerdutyResolveRequest(
            routingKey = serviceKey,
            dedupKey = deduplicationKey
        )

    companion object {
        // PagerDuty rejects the alerts with a longer summary
        private const val SUMMARY_MAX_LENGTH = 1024
    }
}
