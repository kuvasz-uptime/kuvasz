package com.kuvaszuptime.kuvasz.models.monitor

import com.kuvaszuptime.kuvasz.jooq.JsonNodeToMapConverter
import com.kuvaszuptime.kuvasz.jooq.MonitorRecord
import tools.jackson.databind.JsonNode

private val converter = JsonNodeToMapConverter()

fun MonitorRecord.metaValuesAsMap(): Map<String, String> = converter.from(metaValues)

fun MonitorRecord.normalizedMetaValues(): JsonNode = converter.to(metaValuesAsMap())
