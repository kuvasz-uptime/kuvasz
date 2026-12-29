package com.kuvaszuptime.kuvasz.util

import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.UUID

inline fun <reified T : Any> loggerFor(): Logger = LoggerFactory.getLogger(T::class.java)

fun Logger.errorWithId(operation: String, ex: Throwable): String {
    val errorId = UUID.randomUUID().toString().substringBefore("-")
    // PostgreSQL lists the values of the failing row in the lines after the error (e.g. URLs, headers with secrets)
    val error = ex.message?.lineSequence()?.first() ?: ex::class.simpleName
    error("[error ID: $errorId] $operation failed: $error")
    return errorId
}
