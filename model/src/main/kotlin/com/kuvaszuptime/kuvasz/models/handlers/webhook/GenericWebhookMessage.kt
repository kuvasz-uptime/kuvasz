package com.kuvaszuptime.kuvasz.models.handlers.webhook

import com.fasterxml.jackson.annotation.JsonIgnore
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationEventType
import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema

@Introspected
data class GenericWebhookMessage(
    val monitorId: Long,
    val monitorUrn: String,
    val monitorName: String,
    val monitorLabel: String,
    val monitorDetailsUrl: String,
    val timestamp: Long,
    val type: IntegrationEventType,
    val eventDetails: String,
    // Only for the templates, so that the default payload never sends values that nobody chose to send
    @get:JsonIgnore
    @get:Schema(hidden = true)
    val metaValues: WebhookMetaValues,
)
