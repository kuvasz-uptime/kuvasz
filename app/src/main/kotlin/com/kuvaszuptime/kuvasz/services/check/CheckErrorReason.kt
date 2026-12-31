package com.kuvaszuptime.kuvasz.services.check

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.events.sanitizeAsError

// Protects against a circular cause chain
private const val MAX_CAUSE_DEPTH = 10

/**
 * Looks for a failure that the checker knows, starting from the deepest cause, because that's the most specific one:
 * e.g. an expired certificate is wrapped into a generic TLS failure
 */
fun Throwable.findReason(reasonOf: (Throwable) -> String?): String? =
    generateSequence(this) { it.cause }
        .take(MAX_CAUSE_DEPTH)
        .toList()
        .asReversed()
        .firstNotNullOfOrNull(reasonOf)

/**
 * The reason of a failure that the checker doesn't know. The message can contain the target, so it's only used if the
 * target is not sensitive.
 */
fun Throwable.unknownReason(isTargetSensitive: Boolean = false): String =
    if (isTargetSensitive) {
        Messages.checkErrorUnexpected()
    } else {
        message?.takeIf { it.isNotBlank() }?.sanitizeAsError() ?: javaClass.simpleName
    }
