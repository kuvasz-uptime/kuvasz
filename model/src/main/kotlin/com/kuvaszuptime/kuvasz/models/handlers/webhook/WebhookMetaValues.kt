package com.kuvaszuptime.kuvasz.models.handlers.webhook

/**
 * The meta values of a monitor as the webhook templates see them. A missing key reads as an empty string, so a template
 * that is shared by many monitors doesn't fail on the ones that don't have it.
 */
data class WebhookMetaValues(private val metaValues: Map<String, String>) : Map<String, String> by metaValues {

    override fun containsKey(key: String): Boolean = true

    override fun get(key: String): String = metaValues[key].orEmpty()

    override fun toString(): String = metaValues.toString()
}
