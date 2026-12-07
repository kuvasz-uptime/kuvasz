package com.kuvaszuptime.kuvasz.controllers.incident

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.controllers.monitor.expectedOrder
import com.kuvaszuptime.kuvasz.controllers.monitor.shouldTellTheSortFieldsApart
import com.kuvaszuptime.kuvasz.jooq.enums.SslStatus
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.DnsUptimeEvent.DNS_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.HttpUptimeEvent.HTTP_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.IcmpUptimeEvent.ICMP_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.PushUptimeEvent.PUSH_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.SslEvent.SSL_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.TcpUptimeEvent.TCP_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.mocks.createDnsMonitor
import com.kuvaszuptime.kuvasz.mocks.createDnsUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createDockerMonitor
import com.kuvaszuptime.kuvasz.mocks.createDockerUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createIcmpMonitor
import com.kuvaszuptime.kuvasz.mocks.createIcmpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createPushUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createSSLEventRecord
import com.kuvaszuptime.kuvasz.mocks.createTcpMonitor
import com.kuvaszuptime.kuvasz.mocks.createTcpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.csvHeader
import com.kuvaszuptime.kuvasz.mocks.parseCsv
import com.kuvaszuptime.kuvasz.models.IncidentType
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentDto
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentSortField
import com.kuvaszuptime.kuvasz.models.dto.incident.effectiveMonitorName
import com.kuvaszuptime.kuvasz.models.dto.pagination.SortOrder
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.repositories.DnsMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.DockerMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.TcpMonitorRepository
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import kotlinx.coroutines.reactive.awaitFirst
import org.jooq.Record
import org.jooq.TableField
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

// Far above what the sequences of the event tables reach during the tests, so the IDs can be set explicitly
private const val EVENT_ID_BASE = 1_000_000L

@MicronautTest
class IncidentV3ControllerTest(
    @param:Client("/") private val client: HttpClient,
    private val incidentClient: IncidentV3Client,
    private val httpMonitorRepository: HttpMonitorRepository,
    private val tcpMonitorRepository: TcpMonitorRepository,
    private val icmpMonitorRepository: IcmpMonitorRepository,
    private val pushMonitorRepository: PushMonitorRepository,
    private val dnsMonitorRepository: DnsMonitorRepository,
    private val dockerMonitorRepository: DockerMonitorRepository,
) : DatabaseBehaviorSpec() {

    // The identity of an incident: the ID of its event is only unique within its type
    private val identity: (IncidentDto) -> Pair<IncidentType, Long> = { it.incidentType to it.eventId }
    private val csvIdentity: (Map<String, String>) -> Pair<IncidentType, Long> =
        { IncidentType.valueOf(it.getValue("incident_type")) to it.getValue("event_id").toLong() }
    private val csvTimestamp: (OffsetDateTime) -> String =
        { it.toInstant().truncatedTo(ChronoUnit.SECONDS).toString() }
    private val tieBreak = compareBy<IncidentDto>({ it.incidentType.name }, { it.eventId })

    init {
        given("the v3 getIncidentsPage() endpoint") {

            `when`("there are incidents of every kind") {
                val seeded = seedIncidents()

                val incidents = fetchIncidents().result
                val keys = mapOf<IncidentSortField, (IncidentDto) -> Comparable<*>?>(
                    IncidentSortField.ID to { it.eventId },
                    IncidentSortField.MONITOR_NAME to { it.effectiveMonitorName.lowercase() },
                    IncidentSortField.INCIDENT_TYPE to { it.incidentType.name.lowercase() },
                    IncidentSortField.STATUS to { it.status.name.lowercase() },
                    IncidentSortField.STARTED_AT to { it.startedAt.toInstant() },
                    IncidentSortField.ENDED_AT to { it.endedAt?.toInstant() },
                    IncidentSortField.UPDATED_AT to { it.updatedAt.toInstant() },
                )

                then("it should return the incidents of the period, of the enabled monitors only") {
                    incidents.map(identity) shouldContainExactlyInAnyOrder seeded
                }

                then("every field should be covered by the test") {
                    keys.keys shouldBe IncidentSortField.entries.toSet()
                }

                then("the seeded incidents should tell every field apart") {
                    incidents.shouldTellTheSortFieldsApart(keys, tieBreak, identity)
                }

                then("the latest started ones should come first by default") {
                    incidents.map(identity) shouldBe
                        incidents.expectedOrder(SortOrder.DESC, { it.startedAt.toInstant() }, tieBreak, identity)
                }

                then("they should be sorted in both orders, the ones without a value last, the same values by ID") {
                    keys.forEach { (field, key) ->
                        SortOrder.entries.forEach { order ->
                            withClue("$field $order") {
                                val page = fetchIncidents(sortedBy = field, sortOrder = order)

                                page.result.map(identity) shouldBe
                                    incidents.expectedOrder(order, key, tieBreak, identity)
                            }
                        }
                    }
                }

                then("walking the pages should return the same order, without any incident twice or missing") {
                    val walked = (1..3).flatMap { fetchIncidents(page = it, size = 2).result.map(identity) }

                    walked shouldBe incidents.map(identity)
                    fetchIncidents(page = 3, size = 2).totalPages shouldBe 3
                }

                then("the filters should narrow the incidents and their totals") {
                    fetchIncidents(name = "BRA").result.map { it.monitorName }.toSet() shouldBe setOf("Bravo")
                    fetchIncidents(name = "ECH").result.map { it.monitorName to it.monitorDisplayName } shouldBe
                        listOf("a-dns" to "echo")
                    fetchIncidents(includeResolved = false).result.map { it.incidentType } shouldContainExactly
                        listOf(IncidentType.HTTP, IncidentType.PUSH)
                    fetchIncidents(period = Duration.ofMinutes(30)).totalCount shouldBe 4
                    fetchIncidents(period = Duration.ofDays(10)).totalCount shouldBe 7
                }

                then("the incidents of the disabled monitors should be returned too, if they are asked for") {
                    val withDisabled = fetchIncidents(includeDisabled = true).result

                    withDisabled shouldHaveSize seeded.size + 1
                    withDisabled
                        .filterNot { identity(it) in seeded }
                        .map { it.monitorName to it.isMonitorEnabled } shouldBe listOf("disabled" to false)
                    fetchIncidents(includeDisabled = false).result.map(identity) shouldContainExactlyInAnyOrder seeded
                }
            }

            `when`("there are incidents before, during and after a range") {
                val now = getCurrentTimestamp()
                val from = now.minusDays(10)
                val to = now.minusDays(5)
                val monitor = createHttpMonitor(httpMonitorRepository)
                val sslDisabled = createHttpMonitor(httpMonitorRepository, sslCheckEnabled = false)

                fun incident(startedAt: OffsetDateTime, endedAt: OffsetDateTime?) = createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    status = UptimeStatus.DOWN,
                    startedAt = startedAt,
                    endedAt = endedAt,
                ).id

                incident(startedAt = now.minusDays(12), endedAt = now.minusDays(11))
                val overlappingTheStart = incident(startedAt = now.minusDays(12), endedAt = now.minusDays(9))
                val inside = incident(startedAt = now.minusDays(8), endedAt = now.minusDays(7))
                val overlappingTheEnd = incident(startedAt = now.minusDays(6), endedAt = now.minusDays(2))
                val startedAtTheEnd = incident(startedAt = to, endedAt = now.minusDays(4))
                val ongoing = incident(startedAt = now.minusDays(7), endedAt = null)
                incident(startedAt = now.minusDays(4), endedAt = now.minusDays(3))
                incident(startedAt = now.minusDays(1), endedAt = null)
                val sslIncident = createSSLEventRecord(
                    dslContext,
                    monitorId = sslDisabled.id,
                    status = SslStatus.INVALID,
                    startedAt = now.minusDays(8),
                    endedAt = now.minusDays(7),
                ).id

                then("it should return the incidents that were open at any time of the range") {
                    fetchIncidents(from = from, to = to).result.map { it.eventId } shouldContainExactlyInAnyOrder
                        listOf(overlappingTheStart, inside, overlappingTheEnd, startedAtTheEnd, ongoing)
                }

                then("the range should be combined with the other filters") {
                    fetchIncidents(from = from, to = to, includeResolved = false).result.map { it.eventId } shouldBe
                        listOf(ongoing)
                    fetchIncidents(from = from, to = to, name = "nope").result.shouldBeEmpty()
                }

                then("the type endpoint should apply the range too") {
                    incidentClient.getIncidentsOfTypePage(
                        incidentType = IncidentType.HTTP,
                        monitorId = null,
                        period = null,
                        from = from,
                        to = now.minusDays(7).minusHours(1),
                        includeResolved = null,
                        includeDisabled = null,
                        name = null,
                        page = 1,
                        size = 100,
                        sortedBy = IncidentSortField.STARTED_AT,
                        sortOrder = SortOrder.ASC,
                    ).result.map { it.eventId } shouldBe listOf(overlappingTheStart, inside)
                }

                then("the SSL incidents of a monitor with a disabled SSL check should be returned only if asked for") {
                    fetchIncidents(from = from, to = to).result
                        .none { it.incidentType == IncidentType.SSL } shouldBe true
                    fetchIncidents(from = from, to = to, includeDisabled = true).result
                        .single { it.incidentType == IncidentType.SSL }
                        .let { it.eventId to it.isMonitorEnabled } shouldBe (sslIncident to false)
                }
            }

            `when`("the parameters are invalid") {
                val invalidQueries = listOf(
                    "page=0",
                    "size=0",
                    "sortedBy=NOPE",
                    "sortOrder=SIDEWAYS",
                    "period=NOPE",
                    "from=NOPE&to=2026-01-02T00:00:00Z",
                    "from=2026-01-01T00:00:00Z",
                    "to=2026-01-02T00:00:00Z",
                    "from=2026-01-02T00:00:00Z&to=2026-01-02T00:00:00Z",
                    "from=2026-01-03T00:00:00Z&to=2026-01-02T00:00:00Z",
                    "period=P1D&from=2026-01-01T00:00:00Z&to=2026-01-02T00:00:00Z",
                )

                then("it should return 400") {
                    invalidQueries.forEach { query ->
                        withClue(query) {
                            val exception = shouldThrow<HttpClientResponseException> {
                                client.exchange("/api/v3/incidents?$query").awaitFirst()
                            }
                            exception.status shouldBe HttpStatus.BAD_REQUEST
                        }
                    }
                }
            }
        }

        given("the v3 getIncidentsOfTypePage() endpoint") {

            `when`("there are incidents of every kind") {
                seedIncidents()

                then("it should return the incidents of the given type only, with their totals") {
                    val page = incidentClient.getIncidentsOfTypePage(
                        incidentType = IncidentType.SSL,
                        monitorId = null,
                        period = null,
                        from = null,
                        to = null,
                        includeResolved = null,
                        includeDisabled = null,
                        name = null,
                        page = 1,
                        size = 100,
                        sortedBy = null,
                        sortOrder = null,
                    )

                    page.result.map(identity) shouldBe listOf(IncidentType.SSL to EVENT_ID_BASE + 1)
                    page.totalCount shouldBe 1
                }

                then("the monitor filter should be applied within the type") {
                    val tcpMonitorId = fetchIncidents().result.single { it.incidentType == IncidentType.TCP }.monitorId

                    incidentClient.getIncidentsOfTypePage(
                        incidentType = IncidentType.TCP,
                        monitorId = tcpMonitorId,
                        period = null,
                        from = null,
                        to = null,
                        includeResolved = null,
                        includeDisabled = null,
                        name = "ALPHA",
                        page = 1,
                        size = 100,
                        sortedBy = IncidentSortField.STARTED_AT,
                        sortOrder = SortOrder.DESC,
                    ).result.map(identity) shouldBe listOf(IncidentType.TCP to EVENT_ID_BASE + 5)
                }

                then("the period and the resolved filters should be applied within the type") {
                    fun sslIncidents(period: Duration, includeResolved: Boolean) =
                        incidentClient.getIncidentsOfTypePage(
                            incidentType = IncidentType.SSL,
                            monitorId = null,
                            period = period,
                            from = null,
                            to = null,
                            includeResolved = includeResolved,
                            includeDisabled = null,
                            name = null,
                            page = 1,
                            size = 100,
                            sortedBy = null,
                            sortOrder = null,
                        ).totalCount

                    // The SSL incident was resolved 20 minutes ago
                    sslIncidents(period = Duration.ofMinutes(30), includeResolved = true) shouldBe 1
                    sslIncidents(period = Duration.ofMinutes(10), includeResolved = true) shouldBe 0
                    sslIncidents(period = Duration.ofMinutes(30), includeResolved = false) shouldBe 0
                }
            }

            `when`("there is no incident of the given type") {
                then("it should return an empty page") {
                    val page = incidentClient.getIncidentsOfTypePage(
                        incidentType = IncidentType.DOCKER,
                        monitorId = null,
                        period = null,
                        from = null,
                        to = null,
                        includeResolved = null,
                        includeDisabled = null,
                        name = null,
                        page = 1,
                        size = 100,
                        sortedBy = null,
                        sortOrder = null,
                    )

                    page.result.shouldBeEmpty()
                    page.totalCount shouldBe 0
                }
            }

            `when`("the type is unknown") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v3/incidents/NOPE").awaitFirst()
                }

                then("it should return 400") {
                    exception.status shouldBe HttpStatus.BAD_REQUEST
                }
            }
        }

        given("the v3 getCsvIncidentsExport() endpoint") {

            `when`("there are incidents of every kind") {
                val seeded = seedIncidents()

                then("it should return them as a CSV file") {
                    val response = exportResponse()

                    response.status shouldBe HttpStatus.OK
                    response.header(HttpHeaders.CONTENT_TYPE) shouldBe "text/csv; charset=utf-8"
                    response.header(HttpHeaders.CACHE_CONTROL) shouldBe "no-store"
                    response.header(HttpHeaders.CONTENT_DISPOSITION) shouldMatch
                        "attachment; filename=\"kuvasz-incidents-export-\\d+\\.csv\""
                    response.body() shouldStartWith "\uFEFF"
                    csvHeader(response.body().shouldNotBeNull()) shouldBe listOf(
                        "incident_type",
                        "event_id",
                        "status",
                        "monitor_id",
                        "monitor_name",
                        "monitor_display_name",
                        "monitor_enabled",
                        "target",
                        "started_at",
                        "ended_at",
                        "duration_seconds",
                        "details",
                    )
                }

                then("it should return the same incidents as the list, in the same order") {
                    val exported = export()

                    exported.map(csvIdentity) shouldContainExactlyInAnyOrder seeded
                    exported.map(csvIdentity) shouldBe fetchIncidents().result.map(identity)
                    exported.zip(fetchIncidents().result).forEach { (row, incident) ->
                        row["status"] shouldBe incident.status.name
                        row["monitor_id"] shouldBe "${incident.monitorId}"
                        row["monitor_name"] shouldBe incident.monitorName
                        row["monitor_display_name"] shouldBe incident.monitorDisplayName.orEmpty()
                        row["monitor_enabled"] shouldBe "true"
                        row["started_at"] shouldBe csvTimestamp(incident.startedAt)
                        row["ended_at"] shouldBe incident.endedAt?.let(csvTimestamp).orEmpty()
                    }
                    IncidentSortField.entries.forEach { field ->
                        withClue(field) {
                            export("sortedBy=$field&sortOrder=DESC").map(csvIdentity) shouldBe
                                fetchIncidents(sortedBy = field, sortOrder = SortOrder.DESC).result.map(identity)
                        }
                    }
                }

                then("the filters should narrow the incidents") {
                    val bravoId = fetchIncidents(name = "bravo").result.first().monitorId

                    export("name=BRA").map { it["monitor_name"] }.toSet() shouldBe setOf("Bravo")
                    export("type=SSL").map(csvIdentity) shouldBe listOf(IncidentType.SSL to EVENT_ID_BASE + 1)
                    // The way the links of the web UI have it
                    export("type=ssl").map(csvIdentity) shouldBe listOf(IncidentType.SSL to EVENT_ID_BASE + 1)
                    export("type=http&monitorId=$bravoId").map(csvIdentity) shouldBe
                        listOf(IncidentType.HTTP to EVENT_ID_BASE + 3)
                    export("includeResolved=false").map { it["incident_type"] } shouldBe listOf("HTTP", "PUSH")
                    export("period=PT240H") shouldHaveSize seeded.size + 1
                    export("includeDisabled=true")
                        .filter { it["monitor_enabled"] == "false" }
                        .map { it["monitor_name"] } shouldBe listOf("disabled")

                    val now = getCurrentTimestamp()
                    export("from=${now.minusDays(10).toInstant()}&to=${now.minusDays(7).toInstant()}")
                        .map(csvIdentity) shouldBe listOf(IncidentType.TCP to EVENT_ID_BASE + 6)
                    // The links of the web UI leave the seconds out, if they are zero
                    val from = now.withOffsetSameInstant(ZoneOffset.UTC).minusDays(10).truncatedTo(ChronoUnit.HOURS)
                    export("from=$from&to=${from.plusDays(3)}")
                        .map(csvIdentity) shouldBe listOf(IncidentType.TCP to EVENT_ID_BASE + 6)
                }
            }

            `when`("there are more incidents than a page of the list") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val now = getCurrentTimestamp()
                val eventIds = (1L..PageRequest.DEFAULT_SIZE + 5L).map { hoursAgo ->
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusHours(hoursAgo),
                        endedAt = now.minusHours(hoursAgo).plusMinutes(1),
                    ).id
                }

                then("every one of them should be returned") {
                    export().map { it["event_id"] } shouldBe eventIds.map { "$it" }
                }
            }

            `when`("there are incidents of the monitors of every type") {
                val now = getCurrentTimestamp()
                val http = createHttpMonitor(
                    httpMonitorRepository,
                    url = "https://{{ metaValues.host }}/health",
                    metaValues = mapOf("host" to "example.com"),
                )
                val sensitive = createHttpMonitor(
                    httpMonitorRepository,
                    url = "https://example.com/s3cr3t",
                    sensitiveUrl = true,
                )
                val push = createPushMonitor(pushMonitorRepository)
                val icmp = createIcmpMonitor(icmpMonitorRepository, host = "icmp.example.com")
                val tcp = createTcpMonitor(tcpMonitorRepository, host = "tcp.example.com", port = 5432)
                val dns = createDnsMonitor(dnsMonitorRepository, host = "dns.example.com")
                val docker = createDockerMonitor(dockerMonitorRepository, dockerHost = "local", container = "app")
                val down = UptimeStatus.DOWN

                listOf(http, sensitive).forEach { createHttpUptimeEventRecord(dslContext, it.id, down, now, null) }
                createSSLEventRecord(dslContext, http.id, SslStatus.INVALID, now, null)
                createPushUptimeEventRecord(dslContext, push.id, down, now, null)
                createIcmpUptimeEventRecord(dslContext, icmp.id, down, now, null)
                createTcpUptimeEventRecord(dslContext, tcp.id, down, now, null)
                createDnsUptimeEventRecord(dslContext, dns.id, down, now, null)
                createDockerUptimeEventRecord(dslContext, docker.id, down, now, null)

                then("their target should be the one of their type, without the sensitive URLs") {
                    val csv = exportResponse().body().shouldNotBeNull()

                    csv shouldNotContain "s3cr3t"
                    parseCsv(csv).map { it["incident_type"] to it["target"] } shouldContainExactlyInAnyOrder listOf(
                        "HTTP" to "https://example.com/health",
                        "HTTP" to "MASKED URL",
                        "SSL" to "https://example.com/health",
                        "PUSH" to "",
                        "ICMP" to "icmp.example.com",
                        "TCP" to "tcp.example.com:5432",
                        "DNS" to "dns.example.com",
                        "DOCKER" to "local/app",
                    )
                }
            }

            `when`("there are resolved and ongoing incidents, of an enabled and a paused monitor") {
                val now = getCurrentTimestamp()
                val enabled = createHttpMonitor(httpMonitorRepository)
                val paused = createHttpMonitor(httpMonitorRepository, enabled = false)

                fun incident(monitorId: Long, endedAt: OffsetDateTime?) = createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitorId,
                    status = UptimeStatus.DOWN,
                    startedAt = now.minusHours(1),
                    updatedAt = now.minusMinutes(30),
                    endedAt = endedAt,
                ).id

                val resolved = incident(enabled.id, endedAt = now.minusMinutes(15))
                val ongoing = incident(enabled.id, endedAt = null)
                val ongoingOfPaused = incident(paused.id, endedAt = null)

                then("their duration should be the one that the list shows") {
                    val durations = export("includeDisabled=true")
                        .associate { it["event_id"]?.toLong() to it["duration_seconds"]?.toLong() }

                    durations[resolved] shouldBe Duration.ofMinutes(45).toSeconds()
                    durations[ongoing].shouldNotBeNull() shouldBeInRange
                        Duration.ofMinutes(60).toSeconds()..Duration.ofMinutes(65).toSeconds()
                    durations[ongoingOfPaused] shouldBe Duration.ofMinutes(30).toSeconds()
                }
            }

            `when`("the texts of an incident have special characters") {
                val now = getCurrentTimestamp()
                val displayName = "Café ✓, \"A\""
                val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "=1+1", displayName = displayName)
                val error = "Reason: \"Bad, gateway\"\r\nsecond line"
                createHttpUptimeEventRecord(dslContext, monitor.id, UptimeStatus.DOWN, now, null, error = error)

                then("they should be kept, but none of them should be a formula") {
                    val row = export().single()

                    row["monitor_name"] shouldBe "'=1+1"
                    row["monitor_display_name"] shouldBe displayName
                    row["details"] shouldBe error
                }
            }

            `when`("there are no incidents") {
                then("it should return only the header") {
                    export().shouldBeEmpty()
                }
            }

            `when`("the parameters are invalid") {
                val invalidQueries = listOf(
                    "sortedBy=NOPE",
                    "type=NOPE",
                    "period=NOPE",
                    "from=2026-01-01T00:00:00Z",
                    "from=2026-01-03T00:00:00Z&to=2026-01-02T00:00:00Z",
                    "period=P1D&from=2026-01-01T00:00:00Z&to=2026-01-02T00:00:00Z",
                )

                then("it should return 400") {
                    invalidQueries.forEach { query ->
                        withClue(query) {
                            val exception = shouldThrow<HttpClientResponseException> { exportResponse(query) }
                            exception.status shouldBe HttpStatus.BAD_REQUEST
                        }
                    }
                }
            }
        }
    }

    private suspend fun exportResponse(query: String = ""): HttpResponse<String> =
        client.exchange(
            HttpRequest.GET<Any>("/api/v3/incidents/export/csv?$query").accept("text/csv"),
            String::class.java,
        ).awaitFirst()

    private suspend fun export(query: String = ""): List<Map<String, String>> =
        parseCsv(exportResponse(query).body().shouldNotBeNull())

    /**
     * Seeds six incidents of the default period that tell every sort field apart, one that is resolved too long ago,
     * and one of a disabled monitor, then returns the identities of the six.
     */
    private fun seedIncidents(): List<Pair<IncidentType, Long>> {
        val now = getCurrentTimestamp()
        val bravo = createHttpMonitor(httpMonitorRepository, monitorName = "Bravo")
        val alpha = createTcpMonitor(tcpMonitorRepository, monitorName = "alpha")
        val charlie = createIcmpMonitor(icmpMonitorRepository, monitorName = "charlie")
        val delta = createPushMonitor(pushMonitorRepository, monitorName = "Delta")
        // Its name would put it first, but it is sorted and shown by its display name
        val echo = createDnsMonitor(dnsMonitorRepository, monitorName = "a-dns", displayName = "echo")
        val disabled = createTcpMonitor(tcpMonitorRepository, monitorName = "disabled", enabled = false)

        createHttpUptimeEventRecord(
            dslContext,
            monitorId = bravo.id,
            status = UptimeStatus.DOWN,
            startedAt = now.minusMinutes(10),
            updatedAt = now.minusMinutes(1),
            endedAt = null,
        ).id.withEventId(HTTP_UPTIME_EVENT.ID, 3)
        createSSLEventRecord(
            dslContext,
            monitorId = bravo.id,
            status = SslStatus.INVALID,
            startedAt = now.minusMinutes(50),
            endedAt = now.minusMinutes(20),
            updatedAt = now.minusMinutes(22),
        ).id.withEventId(SSL_EVENT.ID, 1)
        createTcpUptimeEventRecord(
            dslContext,
            monitorId = alpha.id,
            status = UptimeStatus.DOWN,
            startedAt = now.minusMinutes(30),
            endedAt = now.minusMinutes(25),
        ).id.withEventId(TCP_UPTIME_EVENT.ID, 5)
        createIcmpUptimeEventRecord(
            dslContext,
            monitorId = charlie.id,
            status = UptimeStatus.DOWN,
            startedAt = now.minusMinutes(40),
            endedAt = now.minusMinutes(35),
            updatedAt = now.minusMinutes(36),
        ).id.withEventId(ICMP_UPTIME_EVENT.ID, 2)
        createPushUptimeEventRecord(
            dslContext,
            monitorId = delta.id,
            status = UptimeStatus.DOWN,
            startedAt = now.minusMinutes(20),
            updatedAt = now.minusMinutes(5),
            endedAt = null,
        ).id.withEventId(PUSH_UPTIME_EVENT.ID, 4)
        // The same event ID as the HTTP one, so they are told apart by their type
        createDnsUptimeEventRecord(
            dslContext,
            monitorId = echo.id,
            status = UptimeStatus.DOWN,
            startedAt = now.minusMinutes(60),
            endedAt = now.minusMinutes(45),
            updatedAt = now.minusMinutes(44),
        ).id.withEventId(DNS_UPTIME_EVENT.ID, 3)
        // Resolved before the default period of 7 days
        createTcpUptimeEventRecord(
            dslContext,
            monitorId = alpha.id,
            status = UptimeStatus.DOWN,
            startedAt = now.minusDays(9),
            endedAt = now.minusDays(8),
        ).id.withEventId(TCP_UPTIME_EVENT.ID, 6)
        createTcpUptimeEventRecord(
            dslContext,
            monitorId = disabled.id,
            status = UptimeStatus.DOWN,
            startedAt = now.minusMinutes(10),
            endedAt = null,
        )

        return listOf(
            IncidentType.HTTP to EVENT_ID_BASE + 3,
            IncidentType.SSL to EVENT_ID_BASE + 1,
            IncidentType.TCP to EVENT_ID_BASE + 5,
            IncidentType.ICMP to EVENT_ID_BASE + 2,
            IncidentType.PUSH to EVENT_ID_BASE + 4,
            IncidentType.DNS to EVENT_ID_BASE + 3,
        )
    }

    private fun <R : Record> Long.withEventId(idField: TableField<R, Long>, offset: Long) {
        dslContext.update(checkNotNull(idField.table))
            .set(idField, EVENT_ID_BASE + offset)
            .where(idField.eq(this))
            .execute()
    }

    private fun fetchIncidents(
        includeResolved: Boolean? = null,
        includeDisabled: Boolean? = null,
        period: Duration? = null,
        from: OffsetDateTime? = null,
        to: OffsetDateTime? = null,
        name: String? = null,
        page: Int = 1,
        size: Int = 100,
        sortedBy: IncidentSortField? = null,
        sortOrder: SortOrder? = null,
    ) = incidentClient.getIncidentsPage(
        monitorId = null,
        period = period,
        from = from,
        to = to,
        includeResolved = includeResolved,
        includeDisabled = includeDisabled,
        name = name,
        page = page,
        size = size,
        sortedBy = sortedBy,
        sortOrder = sortOrder,
    )
}
