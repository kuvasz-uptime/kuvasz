package com.kuvaszuptime.kuvasz.models.monitor

import com.kuvaszuptime.kuvasz.jooq.MonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DnsMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DockerMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.IcmpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.TcpMonitorRecord
import com.kuvaszuptime.kuvasz.models.monitor.http.safeDisplayUrl
import jakarta.validation.ValidationException

/**
 * Renders a target field of the monitor (e.g. its URL or host) over its meta values. Everything that connects to the
 * target has to use the resolved value, while the column keeps the template as it was typed.
 */
fun MonitorRecord.resolveTarget(
    field: String,
    value: String,
    metaValues: Map<String, String> = metaValuesAsMap(),
): String =
    try {
        MonitorTemplates.render(value, metaValues)
    } catch (ex: MonitorTemplateException) {
        throw InvalidMonitorTargetException(name, field, ex)
    }

/**
 * A host-like target ends up in command arguments and request paths, so it can't look like an option or be split.
 */
fun MonitorRecord.resolveHostTarget(field: String, value: String): String =
    resolveTarget(field, value).also { resolved ->
        if (resolved.isEmpty() || resolved.startsWith('-') || resolved.any { it.isWhitespace() || it.isISOControl() }) {
            throw InvalidMonitorTargetException(
                name,
                field,
                "it must not be empty, start with a hyphen, or contain whitespace or control characters",
            )
        }
    }

/**
 * A target that renders the same as before is not checked again before it's saved, so a monitor that was saved before
 * the rules of its target existed doesn't fail the startup or an unrelated update. Its checks report it instead.
 */
fun MonitorRecord.needsTargetValidationOnSave(
    value: String,
    previous: MonitorRecord?,
    previousValue: String?,
): Boolean =
    value != previousValue ||
        MonitorTemplates.isTemplate(value) && metaValuesAsMap() != previous?.metaValuesAsMap()

/**
 * For logs, metrics and labels, which must not fail: the resolved value if there is one, the template otherwise.
 */
fun MonitorRecord.displayTarget(value: String): String =
    MonitorTemplates.renderOrNull(value, metaValuesAsMap()) ?: value

fun MonitorRecord.targetLabel(): String? = when (this) {
    is HttpMonitorRecord -> safeDisplayUrl
    is IcmpMonitorRecord -> displayTarget(host)
    is TcpMonitorRecord -> "${displayTarget(host)}:$port"
    is DnsMonitorRecord -> displayTarget(host)
    is DockerMonitorRecord -> "$dockerHost/${displayTarget(container)}"
    else -> null
}

/**
 * Its message is safe to show anywhere, it never contains the value of the target.
 */
class InvalidMonitorTargetException(monitorName: String, field: String, reason: String, cause: Throwable? = null) :
    ValidationException("The $field of the monitor [$monitorName] is invalid: $reason", cause) {
    constructor(monitorName: String, field: String, cause: MonitorTemplateException) :
        this(monitorName, field, cause.message.orEmpty(), cause)
}
