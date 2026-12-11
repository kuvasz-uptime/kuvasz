package com.kuvaszuptime.kuvasz.models.handlers

import com.kuvaszuptime.kuvasz.models.dto.IntegrationValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.OpenApiExtensions
import com.kuvaszuptime.kuvasz.models.dto.Validation
import com.kuvaszuptime.kuvasz.validation.NotBlankEntries
import com.kuvaszuptime.kuvasz.validation.ValidHeaderNames
import io.micronaut.context.annotation.EachProperty
import io.micronaut.core.annotation.Introspected
import io.micronaut.core.bind.annotation.Bindable
import io.swagger.v3.oas.annotations.extensions.Extension
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern

sealed interface IntegrationConfig {
    val name: String

    @get:Bindable(defaultValue = "true")
    val enabled: Boolean

    @get:Bindable(defaultValue = "false")
    val global: Boolean

    val excludedEvents: List<IntegrationEventType>?

    companion object {
        const val CONFIG_PREFIX = "integrations"
    }
}

@EachProperty(PagerdutyConfig.CONFIG_PREFIX, list = true)
@Introspected
interface PagerdutyConfig : IntegrationConfig {

    @get:NotBlank(message = IntegrationValidationMessages.PAGERDUTY_KEY_NOT_BLANK)
    val integrationKey: String

    companion object {
        const val IDENTIFIER = "pagerduty"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@EachProperty(EmailNotificationConfig.CONFIG_PREFIX, list = true)
@Introspected
interface EmailNotificationConfig : IntegrationConfig {

    @get:NotBlankEntries(message = IntegrationValidationMessages.EMAIL_INTEGRATION_TO_NOT_BLANK)
    val toAddress: List<String>

    @get:NotBlank(message = IntegrationValidationMessages.EMAIL_INTEGRATION_FROM_NOT_BLANK)
    val fromAddress: String

    @get:Pattern(
        regexp = Validation.EMAIL_FROM_NAME_REGEX,
        message = IntegrationValidationMessages.EMAIL_INTEGRATION_FROM_NAME_PATTERN,
    )
    val fromName: String?

    @get:Bindable(defaultValue = "true")
    val separateEmails: Boolean

    companion object {
        const val IDENTIFIER = "email"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@EachProperty(SlackNotificationConfig.CONFIG_PREFIX, list = true)
@Introspected
interface SlackNotificationConfig : IntegrationConfig {

    @get:NotBlank(message = IntegrationValidationMessages.SLACK_WEBHOOK_URL_NOT_BLANK)
    val webhookUrl: String

    companion object {
        const val IDENTIFIER = "slack"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@EachProperty(SlackBotNotificationConfig.CONFIG_PREFIX, list = true)
@Introspected
interface SlackBotNotificationConfig : IntegrationConfig {

    @get:NotBlank(message = IntegrationValidationMessages.SLACK_BOT_TOKEN_NOT_BLANK)
    val botToken: String

    @get:NotBlank(message = IntegrationValidationMessages.SLACK_BOT_CHANNEL_ID_NOT_BLANK)
    val channelId: String

    val triggerReaction: String?

    val resolutionReaction: String?

    @get:Bindable(defaultValue = "PUBLIC")
    val incidentNotes: IncidentNoteMirroring

    companion object {
        const val IDENTIFIER = "slack-bot"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@EachProperty(DiscordNotificationConfig.CONFIG_PREFIX, list = true)
@Introspected
interface DiscordNotificationConfig : IntegrationConfig {

    @get:NotBlank(message = IntegrationValidationMessages.DISCORD_WEBHOOK_URL_NOT_BLANK)
    val webhookUrl: String

    companion object {
        const val IDENTIFIER = "discord"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@EachProperty(MsTeamsNotificationConfig.CONFIG_PREFIX, list = true)
@Introspected
interface MsTeamsNotificationConfig : IntegrationConfig {

    @get:NotBlank(message = IntegrationValidationMessages.MS_TEAMS_WEBHOOK_URL_NOT_BLANK)
    val webhookUrl: String

    companion object {
        const val IDENTIFIER = "ms-teams"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@EachProperty(TelegramNotificationConfig.CONFIG_PREFIX, list = true)
@Introspected
interface TelegramNotificationConfig : IntegrationConfig {

    @get:NotBlank(message = IntegrationValidationMessages.TELEGRAM_BOT_TOKEN_NOT_BLANK)
    val apiToken: String

    @get:NotBlank(message = IntegrationValidationMessages.TELEGRAM_CHAT_ID_NOT_BLANK)
    val chatId: String

    companion object {
        const val IDENTIFIER = "telegram"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@EachProperty(AppriseNotificationConfig.CONFIG_PREFIX, list = true)
@Introspected
interface AppriseNotificationConfig : IntegrationConfig {

    @get:NotBlank(message = IntegrationValidationMessages.APPRISE_URL_NOT_BLANK)
    val url: String

    val targetUrls: List<String>?

    val tag: String?

    @get:ValidHeaderNames
    val requestHeaders: Map<String, String>?

    companion object {
        const val IDENTIFIER = "apprise"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@EachProperty(PushoverNotificationConfig.CONFIG_PREFIX, list = true)
@Introspected
interface PushoverNotificationConfig : IntegrationConfig {

    @get:NotBlank(message = IntegrationValidationMessages.PUSHOVER_API_TOKEN_NOT_BLANK)
    val apiToken: String

    @get:NotBlank(message = IntegrationValidationMessages.PUSHOVER_USER_KEY_NOT_BLANK)
    val userKey: String

    val device: String?

    val sound: String?

    @get:Bindable(defaultValue = "false")
    val emergencyEnabled: Boolean

    @get:Bindable(defaultValue = "60")
    @get:Min(
        Validation.MIN_PUSHOVER_EMERGENCY_RETRY_SECONDS,
        message = IntegrationValidationMessages.PUSHOVER_EMERGENCY_RETRY_SECONDS_MIN,
    )
    val emergencyRetrySeconds: Int

    @get:Bindable(defaultValue = "1800")
    @get:Max(
        Validation.MAX_PUSHOVER_EMERGENCY_EXPIRE_SECONDS,
        message = IntegrationValidationMessages.PUSHOVER_EMERGENCY_EXPIRE_SECONDS_MAX,
    )
    val emergencyExpireSeconds: Int

    companion object {
        const val IDENTIFIER = "pushover"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@EachProperty(WebhookNotificationConfig.CONFIG_PREFIX, list = true)
@Introspected
interface WebhookNotificationConfig : IntegrationConfig {

    @get:NotBlank(message = IntegrationValidationMessages.WEBHOOK_URL_NOT_BLANK)
    val url: String

    @get:ValidHeaderNames
    val requestHeaders: Map<String, String>?

    val payloadTemplate: String?

    @get:Bindable(defaultValue = "POST")
    val httpMethod: WebhookHttpMethod

    companion object {
        const val IDENTIFIER = "webhook"
        const val CONFIG_PREFIX = "${IntegrationConfig.CONFIG_PREFIX}.$IDENTIFIER"
    }
}

@Schema(
    extensions = [
        Extension(
            properties = [
                ExtensionProperty(
                    name = OpenApiExtensions.ENUM_DESCRIPTIONS,
                    parseValue = true,
                    value = """{
                        "ALL": "Every note, including the private ones",
                        "PUBLIC": "Only the public notes, the ones your users see on the status pages",
                        "NONE": "No notes"
                    }""",
                ),
            ],
        ),
    ],
)
enum class IncidentNoteMirroring {
    ALL,
    PUBLIC,
    NONE,
}

enum class WebhookHttpMethod {
    POST,
    PUT,
    PATCH,
    GET,
}

val IntegrationConfig.type: IntegrationType
    get() = when (this) {
        is EmailNotificationConfig -> IntegrationType.EMAIL
        is PagerdutyConfig -> IntegrationType.PAGERDUTY
        is SlackNotificationConfig -> IntegrationType.SLACK
        is SlackBotNotificationConfig -> IntegrationType.SLACK_BOT
        is TelegramNotificationConfig -> IntegrationType.TELEGRAM
        is DiscordNotificationConfig -> IntegrationType.DISCORD
        is MsTeamsNotificationConfig -> IntegrationType.MS_TEAMS
        is AppriseNotificationConfig -> IntegrationType.APPRISE
        is PushoverNotificationConfig -> IntegrationType.PUSHOVER
        is WebhookNotificationConfig -> IntegrationType.WEBHOOK
    }

val IntegrationConfig.id: IntegrationID
    get() = IntegrationID(type = type, name = name)

/**
 * The configured recipients without the surrounding whitespace and the duplicates. Trimming is needed because a
 * comma-separated value (e.g. `a@x.com, b@x.com` from an env variable) is bound into the list as-is.
 */
fun EmailNotificationConfig.recipientAddresses(): List<String> = toAddress.map { it.trim() }.distinct()

/**
 * The configured display name of the sender without the surrounding whitespace, or null if it's missing or blank.
 */
fun EmailNotificationConfig.senderName(): String? = fromName?.let { it.trim().ifEmpty { null } }

typealias IntegrationMap = Map<IntegrationID, IntegrationConfig>
