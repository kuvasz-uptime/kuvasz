package com.kuvaszuptime.kuvasz.services.check.dns

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.enums.DnsResponseCode
import com.kuvaszuptime.kuvasz.jooq.enums.DnsTransport
import com.kuvaszuptime.kuvasz.models.dto.monitor.dns.DnsSnapshotRecords
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordType
import com.kuvaszuptime.kuvasz.services.check.findReason
import com.kuvaszuptime.kuvasz.services.check.unknownReason
import com.kuvaszuptime.kuvasz.util.elapsedMsSince
import com.kuvaszuptime.kuvasz.util.loggerFor
import jakarta.inject.Singleton
import org.xbill.DNS.DClass
import org.xbill.DNS.Message
import org.xbill.DNS.Name
import org.xbill.DNS.Rcode
import org.xbill.DNS.Record
import org.xbill.DNS.Resolver
import org.xbill.DNS.Section
import org.xbill.DNS.SimpleResolver
import org.xbill.DNS.Type
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.TimeoutException

/**
 * The result of resolving a name for a DNS monitor.
 *
 * @param records the normalized records, keyed by the queried [DnsRecordType]: the ANSWER section's records, plus the
 * AUTHORITY and ADDITIONAL sections' when the monitor includes all sections. The values are sorted: the order
 * of the records within an RRset is not significant, and resolvers routinely rotate it between responses (round-robin),
 * so a stable order is what makes two answer sets comparable for drift detection.
 * @param responseCode the (first non-NOERROR, else NOERROR) response code observed across the *assertion* queries, or
 * null when resolution failed before any response was received.
 * @param latencyMs wall-clock latency across the *assertion* queries, or null when resolution failed. Drift-only
 * lookups are deliberately excluded so that widening the drift watch list cannot inflate the latency threshold or the
 * stored metrics history.
 * @param error a human-readable error when resolution failed (timeout, network error, malformed name), else null.
 * @param driftRecordsComplete false when a drift-only lookup failed, leaving [records] without an entry that the
 * monitor watches. Comparing a partial answer set would report the missing type as a removal, so drift detection is
 * skipped for the round instead. Always true when no drift-only lookups were requested.
 */
data class DnsCheckResult(
    val records: DnsSnapshotRecords,
    val responseCode: DnsResponseCode?,
    val latencyMs: Int?,
    val error: String?,
    val driftRecordsComplete: Boolean = true,
)

@Singleton
class DnsResolverFactory {
    fun create(resolverHost: String?, transport: DnsTransport): Resolver =
        when (transport) {
            DnsTransport.UDP -> simpleResolver(resolverHost).apply { tcp = false }
            DnsTransport.TCP -> simpleResolver(resolverHost).apply { tcp = true }
        }

    private fun simpleResolver(resolverHost: String?): SimpleResolver =
        if (resolverHost != null) SimpleResolver(resolverHost) else SimpleResolver()
}

@Singleton
class DnsResolveExecutor(private val resolverFactory: DnsResolverFactory) {

    fun execute(
        host: String,
        recordTypes: Set<DnsRecordType>,
        resolverHost: String?,
        resolverPort: Int,
        transport: DnsTransport,
        timeoutMs: Int,
        includeAllSections: Boolean,
        driftRecordTypes: Set<DnsRecordType> = emptySet(),
    ): DnsCheckResult {
        val assertionTypes = recordTypes.ifEmpty { setOf(DnsRecordType.A) }
        val start = System.nanoTime()

        val resolver = try {
            resolverFactory.create(resolverHost, transport).apply {
                setPort(resolverPort)
            }
        } catch (ex: UnknownHostException) {
            logger.debug("The DNS resolver [$resolverHost] could not be resolved", ex)
            return DnsCheckResult(
                records = emptyMap(),
                responseCode = null,
                latencyMs = null,
                error = Messages.checkErrorUnknownDnsResolver(resolverHost.orEmpty()),
            )
        }

        return resolver.query(
            host = host,
            assertionTypes = assertionTypes,
            driftOnlyTypes = driftRecordTypes - assertionTypes,
            start = start,
            timeoutMs = timeoutMs,
            sections = if (includeAllSections) ALL_SECTIONS else ANSWER_SECTION_ONLY,
        )
    }

    private fun Resolver.query(
        host: String,
        assertionTypes: Set<DnsRecordType>,
        driftOnlyTypes: Set<DnsRecordType>,
        start: Long,
        timeoutMs: Int,
        sections: List<Int>,
    ): DnsCheckResult {
        val records = mutableMapOf<DnsRecordType, List<String>>()
        var problemResponseCode: DnsResponseCode? = null
        val latencyStart = System.nanoTime()

        assertionTypes.forEach { type ->
            val response = try {
                sendWithinBudget(host, type, start, timeoutMs)
            } catch (ex: IOException) {
                logger.debug("DNS lookup of $type for [$host] failed", ex)
                return DnsCheckResult(
                    records = records,
                    responseCode = null,
                    latencyMs = null,
                    error = ex.findReason { it.dnsReason() } ?: ex.unknownReason(),
                )
            }
            val rcode = response.rcode.toDnsResponseCode()
            if (problemResponseCode == null && rcode != DnsResponseCode.NOERROR) {
                problemResponseCode = rcode
            }
            records[type] = response.recordsOf(type, sections)
        }

        val latencyMs = elapsedMsSince(latencyStart)

        // Drift-only lookups are informational: a failure here must not flip the monitor to DOWN, it only means the
        // answer set is incomplete and cannot be compared this round. They share the check's budget, so a slow
        // assertion phase starves them into a skipped comparison rather than into extra blocking.
        var driftRecordsComplete = true
        driftOnlyTypes.forEach { type ->
            try {
                val response = sendWithinBudget(host, type, start, timeoutMs)
                // A non-NOERROR answer is empty for the same reason a non-existent record is, so it cannot be told
                // apart from "this type is genuinely absent" -- treat it as missing data rather than as a removal.
                val dnsResponseCode = response.rcode.toDnsResponseCode()
                if (dnsResponseCode == DnsResponseCode.NOERROR) {
                    records[type] = response.recordsOf(type, sections)
                } else {
                    logger.warn(
                        "Drift lookup of $type for [$host] resulted in [$dnsResponseCode], skipping drift " +
                            "detection this round"
                    )
                    driftRecordsComplete = false
                }
            } catch (ex: IOException) {
                logger.warn("Drift lookup of $type for [$host] failed, skipping drift detection this round", ex)
                driftRecordsComplete = false
            }
        }

        return DnsCheckResult(
            records = records,
            responseCode = problemResponseCode ?: DnsResponseCode.NOERROR,
            latencyMs = latencyMs,
            error = null,
            driftRecordsComplete = driftRecordsComplete,
        )
    }

    /**
     * Sends a single query with whatever is left of the check's timeout budget, the same way TcpConnectExecutor
     * hands the handshake what the name resolution left over. Without this a monitor asserting on several record
     * types (and watching more of them for drift) could block its scheduler slot for a multiple of the configured
     * timeout, since every query would get the full value on its own.
     */
    private fun Resolver.sendWithinBudget(host: String, type: DnsRecordType, start: Long, timeoutMs: Int): Message {
        val remainingMs = (timeoutMs - elapsedMsSince(start)).coerceAtLeast(MIN_QUERY_TIMEOUT_MS)
        timeout = Duration.ofMillis(remainingMs.toLong())

        return send(queryFor(host, type.toDnsJavaType()))
    }

    private fun Message.recordsOf(type: DnsRecordType, sections: List<Int>): List<String> {
        val dnsType = type.toDnsJavaType()
        val values = sections
            .flatMap { getSection(it) }
            .filter { it.type == dnsType }
            .map { DnsRecordNormalizer.normalize(it) }
        // The values are pooled without the name they belong to, so the same value can come from several records:
        // the same record in more than one section (e.g. NS in both ANSWER and AUTHORITY), or the same address under
        // different names. It is listed once. The ANSWER-only path is left untouched to keep its results as they were.
        val readsOtherSections = sections.any { it != Section.ANSWER }
        val uniqueValues = if (readsOtherSections) values.distinct() else values
        return uniqueValues.sorted()
    }

    private fun Throwable.dnsReason(): String? = when (this) {
        is SocketTimeoutException, is TimeoutException -> Messages.checkErrorResponseTimeout()
        is NoRouteToHostException -> Messages.checkErrorHostUnreachable()
        // The latter is the closed port of a resolver that is queried over UDP
        is ConnectException, is PortUnreachableException -> Messages.checkErrorConnectionRefused()
        else -> null
    }

    private fun queryFor(host: String, dnsType: Int): Message =
        Message.newQuery(
            Record.newRecord(
                Name.fromString(host, Name.root),
                dnsType,
                DClass.IN,
            )
        )

    companion object {
        private const val MIN_QUERY_TIMEOUT_MS = 1
        private val ANSWER_SECTION_ONLY = listOf(Section.ANSWER)
        private val ALL_SECTIONS = listOf(Section.ANSWER, Section.AUTHORITY, Section.ADDITIONAL)
        private val logger = loggerFor<DnsResolveExecutor>()
    }
}

internal fun DnsRecordType.toDnsJavaType(): Int = when (this) {
    DnsRecordType.A -> Type.A
    DnsRecordType.AAAA -> Type.AAAA
    DnsRecordType.CNAME -> Type.CNAME
    DnsRecordType.MX -> Type.MX
    DnsRecordType.NS -> Type.NS
    DnsRecordType.TXT -> Type.TXT
    DnsRecordType.SOA -> Type.SOA
    DnsRecordType.SRV -> Type.SRV
    DnsRecordType.CAA -> Type.CAA
    DnsRecordType.PTR -> Type.PTR
}

internal fun Int.toDnsResponseCode(): DnsResponseCode = when (this) {
    Rcode.NOERROR -> DnsResponseCode.NOERROR
    Rcode.NXDOMAIN -> DnsResponseCode.NXDOMAIN
    Rcode.REFUSED -> DnsResponseCode.REFUSED
    // Every other rcode (SERVFAIL, NOTIMP, FORMERR, ...) is a server-side failure from the monitor's perspective.
    else -> DnsResponseCode.SERVFAIL
}
