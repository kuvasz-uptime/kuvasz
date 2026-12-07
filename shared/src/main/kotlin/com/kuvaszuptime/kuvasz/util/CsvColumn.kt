package com.kuvaszuptime.kuvasz.util

class CsvColumn<in T>(val name: String, val value: (T) -> Any?)

private const val CSV_LINE_SEPARATOR = "\r\n"

// The characters that make a value quoted, besides a leading or trailing whitespace
private val CSV_SPECIAL_CHARACTERS = charArrayOf(',', '"', '\r', '\n')

// The places where a cell can start in a spreadsheet, and the character that makes it a formula, if there is one.
// A cell can start inside a value too: in many languages Excel expects semicolons between the values, so it splits
// the lines at those, and the quotes of a value don't prevent that.
private val CSV_CELL_START = Regex("((?:[;\t\r\n]|^)[\\s\"]*+)([=+\\-@]?)")

/** Appends the header row of a CSV (RFC 4180), with the names of the [columns], ending with CRLF. */
fun Appendable.appendCsvHeader(columns: List<CsvColumn<*>>) {
    appendCsvLine(columns.map { it.name })
}

/**
 * Appends the row of the [item] to a CSV (RFC 4180), ending with CRLF. The enums are their names, and a missing value
 * is empty. The formulas in a text get a leading apostrophe, otherwise a spreadsheet would run them, and they can come
 * from anywhere, e.g. from a monitored server.
 */
fun <T> Appendable.appendCsvRow(item: T, columns: List<CsvColumn<T>>) {
    appendCsvLine(columns.map { formatCsvValue(it.value(item)) })
}

private fun Appendable.appendCsvLine(values: List<String>) {
    values.joinTo(this, separator = ",", postfix = CSV_LINE_SEPARATOR) { it.quotedIfNeeded() }
}

private fun formatCsvValue(value: Any?): String = when (value) {
    null -> ""
    is String -> value.withoutFormulas()
    is Enum<*> -> value.name
    else -> value.toString()
}

private fun String.withoutFormulas(): String = replace(CSV_CELL_START) { match ->
    val [start: String, formulaPrefix: String] = match.destructured
    if (formulaPrefix.isEmpty()) start else "$start'$formulaPrefix"
}

private fun String.quotedIfNeeded(): String {
    val hasWhitespaceAround = isNotEmpty() && (first().isWhitespace() || last().isWhitespace())
    return if (indexOfAny(CSV_SPECIAL_CHARACTERS) >= 0 || hasWhitespaceAround) "\"${replace("\"", "\"\"")}\"" else this
}
