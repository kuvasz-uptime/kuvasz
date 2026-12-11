package com.kuvaszuptime.kuvasz.models.monitor.dns

import com.kuvaszuptime.kuvasz.models.dto.OpenApiExtensions
import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.extensions.Extension
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty
import io.swagger.v3.oas.annotations.media.Schema

enum class DnsRecordType { A, AAAA, CNAME, MX, NS, TXT, SOA, SRV, CAA, PTR }

@Schema(
    extensions = [
        Extension(
            properties = [
                ExtensionProperty(
                    name = OpenApiExtensions.ENUM_DESCRIPTIONS,
                    parseValue = true,
                    value = """{
                        "EXACT": "A record is exactly the same as the value",
                        "CONTAINS": "A record contains the value",
                        "REGEX": "A record matches the value as a Java regular expression"
                    }""",
                ),
            ],
        ),
    ],
)
enum class DnsMatchType { EXACT, CONTAINS, REGEX }

/**
 * A single DNS assertion. A matcher is satisfied if **at least one** normalized record of [recordType] in the answer
 * satisfies the comparison described by [matchType] against [value]. All matchers configured on a monitor are ANDed.
 */
@Introspected
data class DnsRecordMatcher(
    val recordType: DnsRecordType,
    val matchType: DnsMatchType = DnsMatchType.CONTAINS,
    val value: String,
)
