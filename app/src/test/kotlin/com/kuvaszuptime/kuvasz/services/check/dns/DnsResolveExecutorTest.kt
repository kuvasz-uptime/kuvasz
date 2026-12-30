package com.kuvaszuptime.kuvasz.services.check.dns

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.enums.DnsResponseCode
import com.kuvaszuptime.kuvasz.jooq.enums.DnsTransport
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsMatchType
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordMatcher
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordType
import io.kotest.core.annotation.Ignored
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.inspectors.forAll
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.xbill.DNS.AAAARecord
import org.xbill.DNS.ARecord
import org.xbill.DNS.CNAMERecord
import org.xbill.DNS.DClass
import org.xbill.DNS.Message
import org.xbill.DNS.NSRecord
import org.xbill.DNS.Name
import org.xbill.DNS.OPTRecord
import org.xbill.DNS.Rcode
import org.xbill.DNS.Record
import org.xbill.DNS.Resolver
import org.xbill.DNS.Section
import org.xbill.DNS.TXTRecord
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.TimeoutException

private fun name(fqdn: String) = Name.fromConstantString(fqdn)

private fun response(rcode: Int, vararg answers: Record): Message = Message().apply {
    header.rcode = rcode
    answers.forEach { addRecord(it, Section.ANSWER) }
}

private fun response(
    answers: List<Record> = emptyList(),
    authority: List<Record> = emptyList(),
    additional: List<Record> = emptyList(),
): Message = Message().apply {
    header.rcode = Rcode.NOERROR
    answers.forEach { addRecord(it, Section.ANSWER) }
    authority.forEach { addRecord(it, Section.AUTHORITY) }
    additional.forEach { addRecord(it, Section.ADDITIONAL) }
}

class DnsResolveExecutorTest : BehaviorSpec({

    fun executorReturning(resolver: Resolver): DnsResolveExecutor {
        val factory = mockk<DnsResolverFactory>()
        every { factory.create(any(), any()) } returns resolver
        return DnsResolveExecutor(factory)
    }

    fun aRecord(ip: String) = ARecord(name("example.com."), DClass.IN, 300, InetAddress.getByName(ip))
    fun cnameRecord(target: String) = CNAMERecord(name("example.com."), DClass.IN, 300, name(target))
    fun nsRecord(target: String, ttl: Long = 300) = NSRecord(name("example.com."), DClass.IN, ttl, name(target))
    fun glueA(owner: String, ip: String) = ARecord(name(owner), DClass.IN, 172800, InetAddress.getByName(ip))
    fun glueAaaa(owner: String, ip: String) = AAAARecord(name(owner), DClass.IN, 172800, InetAddress.getByName(ip))

    // What a parent zone's nameserver answers for a delegated name: no ANSWER, the delegation's NS records in
    // AUTHORITY and their glue records in ADDITIONAL (plus the EDNS OPT pseudo-record).
    fun referral() = response(
        authority = listOf(nsRecord("ns2.example.com."), nsRecord("ns1.example.com.")),
        additional = listOf(
            glueAaaa("ns2.example.com.", "2001:db8::2"),
            glueA("ns2.example.com.", "192.0.2.2"),
            glueA("ns1.example.com.", "192.0.2.1"),
            glueAaaa("ns1.example.com.", "2001:db8::1"),
            OPTRecord(1232, 0, 0),
        ),
    )

    fun DnsResolveExecutor.resolveDelegation(
        includeAllSections: Boolean,
        recordTypes: Set<DnsRecordType> = linkedSetOf(DnsRecordType.NS, DnsRecordType.A, DnsRecordType.AAAA),
        driftRecordTypes: Set<DnsRecordType> = emptySet(),
    ) = execute(
        host = "example.com",
        recordTypes = recordTypes,
        resolverHost = "a.gtld-servers.net",
        resolverPort = 53,
        transport = DnsTransport.UDP,
        timeoutMs = 5000,
        includeAllSections = includeAllSections,
        driftRecordTypes = driftRecordTypes,
    )

    given("a DnsResolveExecutor") {

        `when`("a name resolves with NOERROR") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NOERROR, aRecord("1.2.3.4"), aRecord("5.6.7.8"))

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it returns the normalized A records, NOERROR and a latency reading") {
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("1.2.3.4", "5.6.7.8")
                result.responseCode shouldBe DnsResponseCode.NOERROR
                result.latencyMs.shouldNotBeNull() shouldBeGreaterThanOrEqual 0
                result.error.shouldBeNull()
            }
        }

        `when`("the same RRset comes back in a different order between two responses") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returnsMany listOf(
                response(Rcode.NOERROR, aRecord("1.2.3.4"), aRecord("5.6.7.8"), aRecord("9.9.9.9")),
                response(Rcode.NOERROR, aRecord("9.9.9.9"), aRecord("1.2.3.4"), aRecord("5.6.7.8")),
            )
            val executor = executorReturning(resolver)

            fun resolve() = executor.execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            val first = resolve()
            val second = resolve()

            then("both are sorted into the same canonical answer set, so a rotation cannot look like drift") {
                first.records[DnsRecordType.A].shouldNotBeNull()
                    .shouldContainExactly("1.2.3.4", "5.6.7.8", "9.9.9.9")
                second.records shouldBe first.records
            }
        }

        `when`("the name does not exist") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NXDOMAIN)

            val result = executorReturning(resolver).execute(
                host = "does-not-exist.example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it reports NXDOMAIN with an empty answer set and no error") {
                result.responseCode shouldBe DnsResponseCode.NXDOMAIN
                result.records[DnsRecordType.A].shouldNotBeNull() shouldBe emptyList()
                result.error.shouldBeNull()
            }
        }

        `when`("the server fails") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.SERVFAIL)

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it maps the rcode to SERVFAIL") {
                result.responseCode shouldBe DnsResponseCode.SERVFAIL
            }
        }

        `when`("resolution times out") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } throws IOException("timed out")

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it reports the error, a null latency and no response code") {
                result.error.shouldNotBeNull() shouldBe "timed out"
                result.latencyMs.shouldBeNull()
                result.responseCode.shouldBeNull()
            }
        }

        listOf(
            SocketTimeoutException("Query timed out") to Messages.checkErrorResponseTimeout(),
            IOException("too slow", TimeoutException()) to Messages.checkErrorResponseTimeout(),
            NoRouteToHostException("No route to host") to Messages.checkErrorHostUnreachable(),
            ConnectException("Connection refused") to Messages.checkErrorConnectionRefused(),
            PortUnreachableException() to Messages.checkErrorConnectionRefused(),
        ).forEachIndexed { index, (failure, reason) ->

            `when`("the query fails with a known failure #$index (${failure.javaClass.simpleName})") {
                val resolver = mockk<Resolver>(relaxed = true)
                every { resolver.send(any()) } throws failure

                val result = executorReturning(resolver).execute(
                    host = "example.com",
                    recordTypes = emptySet(),
                    resolverHost = null,
                    resolverPort = 53,
                    transport = DnsTransport.TCP,
                    timeoutMs = 5000,
                    includeAllSections = false,
                )

                then("it reports the reason: $reason") {
                    result.error shouldBe reason
                }
            }
        }

        `when`("the custom resolver itself cannot be resolved") {
            val factory = mockk<DnsResolverFactory>()
            every { factory.create(any(), any()) } throws
                UnknownHostException("not-a-real-resolver.invalid")

            val result = DnsResolveExecutor(factory).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = "not-a-real-resolver.invalid",
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it reports the error instead of letting it escape, so the monitor still gets a verdict") {
                result.error shouldBe
                    "The address of the DNS resolver \"not-a-real-resolver.invalid\" could not be resolved"
                result.latencyMs.shouldBeNull()
                result.responseCode.shouldBeNull()
                result.records.shouldBeEmpty()
            }
        }

        `when`("several record types are requested") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returnsMany listOf(
                response(Rcode.NOERROR, aRecord("1.2.3.4")),
                response(Rcode.NOERROR, TXTRecord(name("example.com."), DClass.IN, 300, "v=spf1 ~all")),
            )

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = linkedSetOf(DnsRecordType.A, DnsRecordType.TXT),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it queries and returns the answers for every requested type") {
                verify(exactly = 2) { resolver.send(any()) }
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("1.2.3.4")
                result.records[DnsRecordType.TXT].shouldNotBeNull().shouldContainExactly("v=spf1 ~all")
            }
        }

        `when`("drift record types are requested that the matchers do not already cover") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returnsMany listOf(
                response(Rcode.NOERROR, aRecord("1.2.3.4")),
                response(Rcode.NOERROR, nsRecord("ns1.example.com.")),
            )

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = setOf(DnsRecordType.A),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
                driftRecordTypes = setOf(DnsRecordType.A, DnsRecordType.NS),
            )

            then("the drift-only type is looked up as well, and the answer set is complete") {
                verify(exactly = 2) { resolver.send(any()) }
                result.records[DnsRecordType.NS].shouldNotBeNull().shouldContainExactly("ns1.example.com")
                result.driftRecordsComplete shouldBe true
            }
        }

        `when`("the drift record types are already covered by the matchers") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NOERROR, aRecord("1.2.3.4"))

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = setOf(DnsRecordType.A),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
                driftRecordTypes = setOf(DnsRecordType.A),
            )

            then("no extra lookup is made") {
                verify(exactly = 1) { resolver.send(any()) }
                result.driftRecordsComplete shouldBe true
            }
        }

        `when`("a drift-only lookup fails") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returnsMany listOf(
                response(Rcode.NOERROR, aRecord("1.2.3.4")),
            ) andThenThrows IOException("timed out")

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = setOf(DnsRecordType.A),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
                driftRecordTypes = setOf(DnsRecordType.MX),
            )

            then("the check itself still succeeds, but the answer set is flagged as incomplete") {
                result.error.shouldBeNull()
                result.responseCode shouldBe DnsResponseCode.NOERROR
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("1.2.3.4")
                result.driftRecordsComplete shouldBe false
            }
        }

        `when`("a drift-only lookup answers with a non-NOERROR response code") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returnsMany listOf(
                response(Rcode.NOERROR, aRecord("1.2.3.4")),
                response(Rcode.SERVFAIL),
            )

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = setOf(DnsRecordType.A),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
                driftRecordTypes = setOf(DnsRecordType.MX),
            )

            then("its empty answer is not recorded as a removal, and the uptime response code is untouched") {
                result.responseCode shouldBe DnsResponseCode.NOERROR
                result.records.containsKey(DnsRecordType.MX) shouldBe false
                result.driftRecordsComplete shouldBe false
            }
        }

        `when`("the transport is TCP") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NOERROR, aRecord("1.2.3.4"))
            val factory = mockk<DnsResolverFactory>()
            every { factory.create(any(), any()) } returns resolver

            DnsResolveExecutor(factory).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.TCP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it asks the factory for a resolver with TCP transport") {
                verify { factory.create(null, DnsTransport.TCP) }
            }
        }

        `when`("a custom resolver port is configured") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NOERROR, aRecord("1.2.3.4"))

            executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = "9.9.9.9",
                resolverPort = 5353,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it applies the port to the resolver") {
                verify { resolver.setPort(5353) }
            }
        }

        `when`("the answer section carries records of other types (e.g. a CNAME chain)") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns
                response(Rcode.NOERROR, cnameRecord("cdn.example.net."), aRecord("1.2.3.4"))

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("only records of the queried type are kept") {
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("1.2.3.4")
            }
        }

        `when`("a parent zone answers with a referral and the monitor reads the ANSWER section only") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns referral()

            val result = executorReturning(resolver).resolveDelegation(includeAllSections = false)

            then("the delegation and the glue records are not seen") {
                verify(exactly = 3) { resolver.send(any()) }
                result.responseCode shouldBe DnsResponseCode.NOERROR
                result.records[DnsRecordType.NS].shouldNotBeNull() shouldBe emptyList()
                result.records[DnsRecordType.A].shouldNotBeNull() shouldBe emptyList()
                result.records[DnsRecordType.AAAA].shouldNotBeNull() shouldBe emptyList()
            }
        }

        `when`("a parent zone answers with a referral and the monitor includes all sections") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns referral()

            val result = executorReturning(resolver).resolveDelegation(includeAllSections = true)

            then("the NS records come from AUTHORITY and the glue records from ADDITIONAL, without extra queries") {
                verify(exactly = 3) { resolver.send(any()) }
                result.responseCode shouldBe DnsResponseCode.NOERROR
                result.error.shouldBeNull()
                result.records[DnsRecordType.NS].shouldNotBeNull()
                    .shouldContainExactly("ns1.example.com", "ns2.example.com")
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("192.0.2.1", "192.0.2.2")
                result.records[DnsRecordType.AAAA].shouldNotBeNull()
                    .shouldContainExactly("2001:db8:0:0:0:0:0:1", "2001:db8:0:0:0:0:0:2")
            }
        }

        `when`("a drift-only type is watched on a monitor that includes all sections") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns referral()

            val result = executorReturning(resolver).resolveDelegation(
                includeAllSections = true,
                recordTypes = setOf(DnsRecordType.NS),
                driftRecordTypes = setOf(DnsRecordType.NS, DnsRecordType.A),
            )

            then("the drift-only lookup reads every section too") {
                verify(exactly = 2) { resolver.send(any()) }
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("192.0.2.1", "192.0.2.2")
                result.driftRecordsComplete shouldBe true
            }
        }

        `when`("the same record is present in more than one section") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(
                answers = listOf(nsRecord("ns1.example.com.", ttl = 300)),
                authority = listOf(nsRecord("ns1.example.com.", ttl = 3600), nsRecord("ns2.example.com.")),
            )

            val result = executorReturning(resolver).resolveDelegation(
                includeAllSections = true,
                recordTypes = setOf(DnsRecordType.NS),
            )

            then("it is listed only once, regardless of its TTL") {
                result.records[DnsRecordType.NS].shouldNotBeNull()
                    .shouldContainExactly("ns1.example.com", "ns2.example.com")
            }
        }

        `when`("a monitor that includes all sections gets a direct answer with extra records in other sections") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(
                answers = listOf(aRecord("9.9.9.9")),
                authority = listOf(nsRecord("ns1.example.com.")),
                additional = listOf(glueA("ns1.example.com.", "1.1.1.1")),
            )

            val result = executorReturning(resolver).resolveDelegation(
                includeAllSections = true,
                recordTypes = setOf(DnsRecordType.A),
            )

            then("the records of the ANSWER section are kept, and pooled with the others in a sorted list") {
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("1.1.1.1", "9.9.9.9")
            }
        }

        `when`("the ANSWER section holds the same record twice and the monitor reads only that section") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NOERROR, aRecord("1.2.3.4"), aRecord("1.2.3.4"))

            val result = executorReturning(resolver).resolveDelegation(
                includeAllSections = false,
                recordTypes = setOf(DnsRecordType.A),
            )

            then("both are kept, as the ANSWER-only results are left as they were before") {
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("1.2.3.4", "1.2.3.4")
            }
        }

        `when`("two different records only look the same after the normalization, in different sections") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(
                answers = listOf(TXTRecord(name("example.com."), DClass.IN, 300, "Hello")),
                authority = listOf(TXTRecord(name("example.com."), DClass.IN, 300, "hello")),
            )

            val result = executorReturning(resolver).resolveDelegation(
                includeAllSections = true,
                recordTypes = setOf(DnsRecordType.TXT),
            )

            then("the value is listed once") {
                result.records[DnsRecordType.TXT].shouldNotBeNull().shouldContainExactly("hello")
            }
        }

        `when`("the same address belongs to different names, in different sections") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(
                answers = listOf(aRecord("1.2.3.4")),
                additional = listOf(glueA("ns1.example.com.", "1.2.3.4"), glueA("ns2.example.com.", "5.6.7.8")),
            )

            val result = executorReturning(resolver).resolveDelegation(
                includeAllSections = true,
                recordTypes = setOf(DnsRecordType.A),
            )

            then("the address is listed once, as the values are pooled without their names") {
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("1.2.3.4", "5.6.7.8")
            }
        }

        `when`("the server refuses the query") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.REFUSED)

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it maps the rcode to REFUSED") {
                result.responseCode shouldBe DnsResponseCode.REFUSED
            }
        }

        `when`("the server returns an rcode outside the modelled set (e.g. NOTIMP)") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NOTIMP)

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it collapses to SERVFAIL") {
                result.responseCode shouldBe DnsResponseCode.SERVFAIL
            }
        }

        `when`("different queries return different non-NOERROR codes") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returnsMany listOf(
                response(Rcode.SERVFAIL),
                response(Rcode.NXDOMAIN),
            )

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = linkedSetOf(DnsRecordType.A, DnsRecordType.MX),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("the first non-NOERROR code is reported") {
                result.responseCode shouldBe DnsResponseCode.SERVFAIL
            }
        }

        `when`("an earlier query is NOERROR and a later one is NXDOMAIN") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returnsMany listOf(
                response(Rcode.NOERROR, aRecord("1.2.3.4")),
                response(Rcode.NXDOMAIN),
            )

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = linkedSetOf(DnsRecordType.A, DnsRecordType.MX),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("the problematic code surfaces over the NOERROR one") {
                result.responseCode shouldBe DnsResponseCode.NXDOMAIN
            }
        }

        `when`("a later query fails after an earlier one succeeded") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns
                response(Rcode.NOERROR, aRecord("1.2.3.4")) andThenThrows IOException("boom")

            val result = executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = linkedSetOf(DnsRecordType.A, DnsRecordType.MX),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it fails the whole check but keeps the answers gathered so far") {
                result.error.shouldNotBeNull() shouldBe "boom"
                result.responseCode.shouldBeNull()
                result.latencyMs.shouldBeNull()
                result.records[DnsRecordType.A].shouldNotBeNull().shouldContainExactly("1.2.3.4")
            }
        }

        `when`("the transport is UDP") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NOERROR, aRecord("1.2.3.4"))
            val factory = mockk<DnsResolverFactory>()
            every { factory.create(any(), any()) } returns resolver

            DnsResolveExecutor(factory).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it asks the factory for a resolver with UDP transport") {
                verify { factory.create(null, DnsTransport.UDP) }
            }
        }

        `when`("a custom resolver host and timeout are configured") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NOERROR, aRecord("1.2.3.4"))
            val factory = mockk<DnsResolverFactory>()
            every { factory.create(any(), any()) } returns resolver

            DnsResolveExecutor(factory).execute(
                host = "example.com",
                recordTypes = emptySet(),
                resolverHost = "9.9.9.9",
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 2000,
                includeAllSections = false,
            )

            then("the factory builds a resolver for that host and transport and the timeout is applied") {
                verify { factory.create("9.9.9.9", DnsTransport.UDP) }

                val applied = mutableListOf<Duration>()
                verify { resolver.timeout = capture(applied) }
                // The budget is what is left of the 2000ms, so the only query gets approximately all of it
                applied.single().toMillis() shouldBeGreaterThan 1500L
                applied.single().toMillis() shouldBeLessThanOrEqual 2000L
            }
        }

        `when`("a check asserts on several record types and watches another one for drift") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } returns response(Rcode.NOERROR, aRecord("1.2.3.4"))

            executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = setOf(DnsRecordType.A, DnsRecordType.AAAA, DnsRecordType.MX),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 2000,
                includeAllSections = false,
                driftRecordTypes = setOf(DnsRecordType.NS),
            )

            then("every query draws from the one budget instead of getting the full timeout each") {
                val applied = mutableListOf<Duration>()
                verify(exactly = 4) { resolver.timeout = capture(applied) }

                applied.forAll { it.toMillis() shouldBeLessThanOrEqual 2000L }
                // Monotonically shrinking: each query is handed only what the previous ones left over
                applied.zipWithNext().forAll { [earlier, later] ->
                    later.toMillis() shouldBeLessThanOrEqual earlier.toMillis()
                }
            }
        }

        `when`("the budget is already exhausted before a query is sent") {
            val resolver = mockk<Resolver>(relaxed = true)
            every { resolver.send(any()) } answers {
                burnBudget()
                response(Rcode.NOERROR, aRecord("1.2.3.4"))
            }

            executorReturning(resolver).execute(
                host = "example.com",
                recordTypes = setOf(DnsRecordType.A, DnsRecordType.AAAA),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 30,
                includeAllSections = false,
                driftRecordTypes = emptySet(),
            )

            then("the later query still gets a positive timeout instead of a zero or negative one") {
                val applied = mutableListOf<Duration>()
                verify(exactly = 2) { resolver.setTimeout(capture(applied)) }

                applied.forAll { it.toMillis() shouldBeGreaterThanOrEqual 1L }
            }
        }
    }
})

private const val SLOW_RESPONSE_MS = 50L

private fun burnBudget() = Thread.sleep(SLOW_RESPONSE_MS)

@Ignored
class DnsResolveExecutorLiveTest : BehaviorSpec({

    val executor = DnsResolveExecutor(DnsResolverFactory())

    // The delegation of google.com in the com. zone, as reported in #614
    fun resolveGoogleDelegation(includeAllSections: Boolean, transport: DnsTransport = DnsTransport.UDP) =
        executor.execute(
            host = "google.com",
            recordTypes = linkedSetOf(DnsRecordType.NS, DnsRecordType.A, DnsRecordType.AAAA),
            resolverHost = "e.gtld-servers.net",
            resolverPort = 53,
            transport = transport,
            timeoutMs = 5000,
            includeAllSections = includeAllSections,
        )

    val issueMatchers = listOf(
        DnsRecordMatcher(DnsRecordType.NS, DnsMatchType.EXACT, "ns1.google.com"),
        DnsRecordMatcher(DnsRecordType.A, DnsMatchType.EXACT, "216.239.34.10"),
        DnsRecordMatcher(DnsRecordType.AAAA, DnsMatchType.EXACT, "2001:4860:4802:34::a"),
    )
    val googleNameservers = listOf("ns1.google.com", "ns2.google.com", "ns3.google.com", "ns4.google.com")

    given("real DNS resolution over the system resolver") {

        `when`("resolving a stable A name") {
            val result = executor.execute(
                host = "one.one.one.one",
                recordTypes = emptySet(),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it returns Cloudflare's well-known address with NOERROR and a latency reading") {
                result.error.shouldBeNull()
                result.responseCode shouldBe DnsResponseCode.NOERROR
                result.records[DnsRecordType.A].shouldNotBeNull() shouldContain "1.1.1.1"
                result.latencyMs.shouldNotBeNull() shouldBeGreaterThanOrEqual 0
            }
        }

        `when`("resolving TXT for a name that publishes an SPF record") {
            val result = executor.execute(
                host = "cloudflare.com",
                recordTypes = setOf(DnsRecordType.TXT),
                resolverHost = null,
                resolverPort = 53,
                transport = DnsTransport.UDP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("an SPF record is present among the TXT answers") {
                val txtRecords = result.records[DnsRecordType.TXT].shouldNotBeNull()
                txtRecords.any { it.contains("v=spf1") }.shouldBeTrue()
            }
        }
        // There is deliberately no live NXDOMAIN assertion here. NXDOMAIN cannot be observed reliably over live
        // DNS - resolvers, captive portals and transparent :53 proxies commonly rewrite it into a synthesized NOERROR
        // ("NXDOMAIN hijacking"), which you cannot route around.
    }

    given("real DNS resolution of a delegation at a nameserver of the parent zone") {

        `when`("the monitor reads only the ANSWER section") {
            (val records, val responseCode, val error) = resolveGoogleDelegation(includeAllSections = false)

            then("the referral has an empty ANSWER section, so the matchers of the issue fail") {
                error.shouldBeNull()
                responseCode shouldBe DnsResponseCode.NOERROR
                records[DnsRecordType.NS].shouldNotBeNull().shouldBeEmpty()
                records[DnsRecordType.A].shouldNotBeNull().shouldBeEmpty()
                records[DnsRecordType.AAAA].shouldNotBeNull().shouldBeEmpty()
                DnsRecordNormalizer.evaluate(issueMatchers, records).matched shouldBe false
            }
        }

        `when`("the monitor includes all sections") {
            (val records, val responseCode, val error) = resolveGoogleDelegation(includeAllSections = true)

            then("the delegation and its glue records are read, and the matchers of the issue pass") {
                error.shouldBeNull()
                responseCode shouldBe DnsResponseCode.NOERROR
                records[DnsRecordType.NS].shouldNotBeNull() shouldContainExactly googleNameservers
                records[DnsRecordType.A].shouldNotBeNull() shouldContain "216.239.34.10"
                records[DnsRecordType.AAAA].shouldNotBeNull() shouldContain "2001:4860:4802:34:0:0:0:a"
                DnsRecordNormalizer.evaluate(issueMatchers, records).matched shouldBe true
            }
        }

        `when`("the monitor includes all sections and forces TCP") {
            (val records, val error) = resolveGoogleDelegation(includeAllSections = true, transport = DnsTransport.TCP)

            then("the same delegation is read over TCP") {
                error.shouldBeNull()
                records[DnsRecordType.NS].shouldNotBeNull() shouldContainExactly googleNameservers
                DnsRecordNormalizer.evaluate(issueMatchers, records).matched shouldBe true
            }
        }
    }

    given("real DNS resolution against a custom resolver over forced TCP") {

        `when`("querying Cloudflare's resolver directly") {
            (val records, val error) = executor.execute(
                host = "one.one.one.one",
                recordTypes = setOf(DnsRecordType.A),
                resolverHost = "1.1.1.1",
                resolverPort = 53,
                transport = DnsTransport.TCP,
                timeoutMs = 5000,
                includeAllSections = false,
            )

            then("it still resolves to the well-known address") {
                error.shouldBeNull()
                records[DnsRecordType.A].shouldNotBeNull() shouldContain "1.1.1.1"
            }
        }
    }
})
