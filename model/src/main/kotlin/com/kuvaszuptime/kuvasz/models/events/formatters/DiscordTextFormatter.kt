package com.kuvaszuptime.kuvasz.models.events.formatters

object DiscordTextFormatter : RichTextMessageFormatter() {

    // Escaping can double the length of a text, and Discord rejects the messages above 2000 characters
    private const val EXTERNAL_TEXT_MAX_LENGTH = 1500
    private const val ZERO_WIDTH_SPACE = "\u200B"

    private val URL_OR_SPECIAL_CHARACTER = Regex("""https?://[^\s<]+|[\\*_~`|\[<@]""")

    override fun bold(input: String): String = "**$input**"

    override fun italic(input: String): String = "*$input*"

    // Discord doesn't interpret &, < and > as a markup (like Slack or Telegram), it has no entities to escape with
    override fun escape(input: String): String = input

    // Unlike the name of a monitor, these texts are not written by the operator, so they must not mention anyone
    override fun escapeExternal(input: String): String {
        val escaped = input.replace(URL_OR_SPECIAL_CHARACTER) { match ->
            when {
                // A backslash or a zero-width space would break the link
                match.value.length > 1 -> match.value.replace("@", "%40")
                match.value == "@" -> "@$ZERO_WIDTH_SPACE"
                else -> "\\${match.value}"
            }
        }

        return if (escaped.length > EXTERNAL_TEXT_MAX_LENGTH) {
            // A backslash at the end would escape the markup that follows the text
            escaped.take(EXTERNAL_TEXT_MAX_LENGTH).trimEnd('\\') + "…"
        } else {
            escaped
        }
    }
}
