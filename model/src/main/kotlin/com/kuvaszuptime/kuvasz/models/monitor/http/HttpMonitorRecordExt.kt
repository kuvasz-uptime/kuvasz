package com.kuvaszuptime.kuvasz.models.monitor.http

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.JsonNodeToMapConverter
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.dto.Validation
import com.kuvaszuptime.kuvasz.models.monitor.InvalidMonitorTargetException
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.monitor.MonitorIDWithName
import com.kuvaszuptime.kuvasz.models.monitor.MonitorTemplates
import com.kuvaszuptime.kuvasz.models.monitor.NumericMonitorID
import com.kuvaszuptime.kuvasz.models.monitor.displayTarget
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import com.kuvaszuptime.kuvasz.models.monitor.resolveTarget
import tools.jackson.databind.JsonNode
import java.net.URI
import java.net.URISyntaxException

private val converter = JsonNodeToMapConverter()

fun HttpMonitorRecord.requestHeadersAsMap(): Map<String, String> = converter.from(requestHeaders)
fun HttpMonitorRecord.expectedHeadersAsMap(): Map<String, String> = converter.from(expectedHeaders)

fun Map<String, String>.toJsonNode(): JsonNode = converter.to(this)

fun HttpMonitorRecord.monitorId() = MonitorID(MonitorType.HTTP_SSL, name)
fun HttpMonitorRecord.numericMonitorId() = NumericMonitorID(MonitorType.HTTP_SSL, id)
fun HttpMonitorRecord.idWithName() = MonitorIDWithName(MonitorType.HTTP_SSL, id, name)

val HttpMonitorRecord.safeDisplayUrl: String
    get() = if (sensitiveUrl) Messages.maskedUrl() else displayTarget(url)

private val urlRegex = Regex(Validation.URI_REGEX)

/**
 * The URL regex lets a few values through (e.g. a `%` that doesn't start an escape) that can't be parsed as a URI,
 * which the checks need, and whose parsing error would contain the whole URL.
 */
fun isParsableUrl(url: String): Boolean =
    try {
        URI(url)
        true
    } catch (_: URISyntaxException) {
        false
    }

// A plain URL is checked against the regex on input like it always was, so only a rendered one is checked here
private fun isValidResolvedUrl(url: String, resolved: String): Boolean =
    (!MonitorTemplates.isTemplate(url) || urlRegex.matches(resolved)) && isParsableUrl(resolved)

fun resolvedUrlOrNull(url: String, metaValues: Map<String, String>): String? =
    MonitorTemplates.renderOrNull(url, metaValues)?.takeIf { resolved -> isValidResolvedUrl(url, resolved) }

fun HttpMonitorRecord.resolvedUrl(): String =
    resolveTarget("url", url).also { resolved ->
        if (!isValidResolvedUrl(url, resolved)) {
            val reason = if (MonitorTemplates.isTemplate(url)) {
                "it doesn't resolve to a valid HTTP(S) URL"
            } else {
                "it isn't a valid HTTP(S) URL"
            }
            throw InvalidMonitorTargetException(name, "url", reason)
        }
    }

fun HttpMonitorRecord.resolvedRequestHeaders(): Map<String, String> {
    val metaValues = metaValuesAsMap()
    return requestHeadersAsMap().mapValues { (headerName, value) ->
        resolveRequestHeader(headerName, value, metaValues)
    }
}

fun HttpMonitorRecord.resolveRequestHeader(
    headerName: String,
    value: String,
    metaValues: Map<String, String> = metaValuesAsMap(),
): String {
    val field = "request header [$headerName]"
    return resolveTarget(field, value, metaValues).also { resolved ->
        // A plain value is sent as it always was
        if (MonitorTemplates.isTemplate(value) && resolved.any { it == '\r' || it == '\n' || it == '\u0000' }) {
            throw InvalidMonitorTargetException(name, field, "it must not contain line breaks or null characters")
        }
    }
}
