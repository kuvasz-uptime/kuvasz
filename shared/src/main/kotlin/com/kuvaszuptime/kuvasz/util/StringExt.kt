package com.kuvaszuptime.kuvasz.util

fun String?.nullIfBlank(): String? = this?.trim()?.ifBlank { null }

fun String.truncatedTo(maxLength: Int): String =
    if (length <= maxLength) this else take(maxLength - 1).trimEnd() + "…"
