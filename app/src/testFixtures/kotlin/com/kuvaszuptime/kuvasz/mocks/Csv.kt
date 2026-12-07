package com.kuvaszuptime.kuvasz.mocks

// A value, quoted or plain, and what separates it from the next one
private val CSV_VALUE = Regex("(?:\"([^\"]*(?:\"\"[^\"]*)*)\"|([^\",\r\n]*))(,|\r\n)")

/**
 * The rows of a CSV (RFC 4180, CRLF line endings, an optional UTF-8 BOM), as maps from the names of the header row to
 * the values of the row.
 */
fun parseCsv(csv: String): List<Map<String, String>> {
    val records = csvRecords(csv)
    val header = records.first()
    return records.drop(1).map { values -> header.zip(values).toMap() }
}

/** The names of the columns of a CSV. */
fun csvHeader(csv: String): List<String> = csvRecords(csv).first()

private fun csvRecords(content: String): List<List<String>> {
    val csv = content.removePrefix("\uFEFF")
    val matches = CSV_VALUE.findAll(csv).toList()
    check(matches.joinToString("") { it.value } == csv) { "It's not a valid CSV: $csv" }
    val columnCount = matches.indexOfFirst { it.separator == "\r\n" } + 1

    return matches.chunked(columnCount).map { record ->
        check(record.size == columnCount && record.map { it.separator }.indexOf("\r\n") == columnCount - 1) {
            "A row doesn't match the header: ${record.joinToString("") { it.value }}"
        }
        record.map { it.csvValue }
    }
}

private val MatchResult.separator: String
    get() = groupValues[3]

private val MatchResult.csvValue: String
    get() = groups[1]?.value?.replace("\"\"", "\"") ?: groupValues[2]
