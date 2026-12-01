package com.kuvaszuptime.kuvasz.controllers.monitor

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.PushMonitor.PUSH_MONITOR
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.mocks.createPushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createPushUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.dto.event.EventSortField
import com.kuvaszuptime.kuvasz.models.dto.event.PushUptimeEventDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.PushMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatSortField
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.SortOrder
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import kotlinx.coroutines.reactive.awaitFirst
import java.time.Duration
import java.time.OffsetDateTime

@MicronautTest(environments = ["full-integrations-setup"])
class PushMonitorV3ControllerTest(
    @param:Client("/") private val client: HttpClient,
    private val monitorClient: PushMonitorV3Client,
    private val v2MonitorClient: PushMonitorClient,
    private val monitorRepository: PushMonitorRepository,
) : DatabaseBehaviorSpec() {

    init {
        given("the v3 getMonitorsPage() endpoint") {

            `when`("there are more monitors than fit on a page") {
                // Created in a different order than their names, so the default sorting by name can be told apart
                val ids = listOf("e", "c", "a", "d", "b").associateWith {
                    createPushMonitor(monitorRepository, monitorName = it).id
                }

                val firstPage = fetchPage(page = 1, size = 2)
                val lastPage = fetchPage(page = 3, size = 2)
                val pageAfterTheLast = fetchPage(page = 4, size = 2)

                then("it should return the requested page, sorted by the name by default") {
                    firstPage.result.map { it.id } shouldContainExactly listOf(ids["a"], ids["b"])
                    firstPage.totalCount shouldBe 5
                    firstPage.totalPages shouldBe 3
                }

                then("the last page should hold only the remaining monitors") {
                    lastPage.result.map { it.id } shouldContainExactly listOf(ids["e"])
                }

                then("a page after the last one should be empty, with the same totals") {
                    pageAfterTheLast.result.shouldBeEmpty()
                    pageAfterTheLast.totalCount shouldBe 5
                }
            }

            `when`("the monitors are sorted by any of the sortable fields") {
                // Every field puts these in a different order, see shouldTellTheSortFieldsApart below
                val now = getCurrentTimestamp()
                val seededIds = listOf(
                    seedMonitor(
                        now, "Bravo", enabled = true, heartbeatInterval = 300, lastHeartbeatMinutesAgo = 1,
                        uptime = SeededUptime(UptimeStatus.UP, startedMinutesAgo = 50, lastCheckMinutesAgo = 1),
                        createdMinutesAgo = 10, updatedMinutesAgo = 5,
                    ),
                    seedMonitor(
                        now, "alpha", enabled = false, heartbeatInterval = 60, lastHeartbeatMinutesAgo = 5,
                        uptime = SeededUptime(UptimeStatus.DOWN, startedMinutesAgo = 10, lastCheckMinutesAgo = 2),
                        createdMinutesAgo = 40, updatedMinutesAgo = 5,
                    ),
                    // Without any event, so every field of the checks is empty
                    seedMonitor(
                        now, "echo", enabled = true, heartbeatInterval = 300, lastHeartbeatMinutesAgo = null,
                        uptime = null,
                        createdMinutesAgo = 20, updatedMinutesAgo = 60,
                    ),
                    seedMonitor(
                        now, "Delta", enabled = false, heartbeatInterval = 600, lastHeartbeatMinutesAgo = 1,
                        uptime = SeededUptime(UptimeStatus.UP, startedMinutesAgo = 20, lastCheckMinutesAgo = 1),
                        createdMinutesAgo = 30, updatedMinutesAgo = 1,
                    ),
                    seedMonitor(
                        now, "charlie", enabled = true, heartbeatInterval = 120, lastHeartbeatMinutesAgo = 3,
                        uptime = SeededUptime(UptimeStatus.DOWN, startedMinutesAgo = 30, lastCheckMinutesAgo = 5),
                        createdMinutesAgo = 50, updatedMinutesAgo = 30,
                    ),
                )

                val monitors = fetchPage().result
                val keys = mapOf<PushMonitorSortField, (PushMonitorDetailsDto) -> Comparable<*>?>(
                    PushMonitorSortField.ID to { it.id },
                    PushMonitorSortField.NAME to { it.name.lowercase() },
                    PushMonitorSortField.ENABLED to { it.enabled },
                    PushMonitorSortField.UPTIME_STATUS to { it.uptimeStatus },
                    PushMonitorSortField.UPTIME_STATUS_STARTED_AT to { it.uptimeStatusStartedAt?.toInstant() },
                    PushMonitorSortField.LAST_UPTIME_CHECK to { it.lastUptimeCheck?.toInstant() },
                    PushMonitorSortField.HEARTBEAT_INTERVAL to { it.heartbeatInterval },
                    PushMonitorSortField.LAST_HEARTBEAT to { it.lastHeartbeat?.toInstant() },
                    PushMonitorSortField.CREATED_AT to { it.createdAt.toInstant() },
                    PushMonitorSortField.UPDATED_AT to { it.updatedAt.toInstant() },
                )

                then("the expectations should be calculated from every seeded monitor") {
                    monitors.map { it.id } shouldContainExactlyInAnyOrder seededIds
                }

                then("every field should be covered by the test") {
                    keys.keys shouldBe PushMonitorSortField.entries.toSet()
                }

                then("the seeded monitors should tell every field apart") {
                    monitors.shouldTellTheSortFieldsApart(keys)
                }

                then("they should be sorted in both orders, the ones without a value last, the same values by ID") {
                    keys.forEach { (field, key) ->
                        SortOrder.entries.forEach { order ->
                            withClue("$field $order") {
                                fetchPage(sortedBy = field, sortOrder = order).result.map { it.id } shouldBe
                                    monitors.expectedIdsSortedBy(order, key)
                            }
                        }
                    }
                }

                then("walking the pages should return the same order, without any monitor twice or missing") {
                    val walkedIds = (1..3).flatMap { page ->
                        fetchPage(
                            page = page,
                            size = 2,
                            sortedBy = PushMonitorSortField.ENABLED,
                            sortOrder = SortOrder.DESC,
                        ).result.map { it.id }
                    }

                    walkedIds shouldBe monitors.expectedIdsSortedBy(SortOrder.DESC) { it.enabled }
                }

                then("a field without an order should be sorted in ascending order") {
                    fetchPage(sortedBy = PushMonitorSortField.HEARTBEAT_INTERVAL).result.map { it.id } shouldBe
                        monitors.expectedIdsSortedBy(SortOrder.ASC) { it.heartbeatInterval }
                }

                then("an order without a field should sort by the name") {
                    fetchPage(sortOrder = SortOrder.DESC).result.map { it.id } shouldBe
                        monitors.expectedIdsSortedBy(SortOrder.DESC) { it.name.lowercase() }
                }
            }

            `when`("the monitors are filtered by their name") {
                listOf("Prod API", "prod-web", "staging", "100%_up").forEach {
                    createPushMonitor(monitorRepository, monitorName = it)
                }

                then("it should match a part of the name, without regard to the case of the letters") {
                    fetchPage(name = "PROD").result.map { it.name } shouldContainExactly listOf("Prod API", "prod-web")
                }

                then("the wildcards of LIKE should be matched literally") {
                    fetchPage(name = "_").result.map { it.name } shouldContainExactly listOf("100%_up")
                }
            }

            `when`("some of the monitors have a display name") {
                val payments =
                    createPushMonitor(monitorRepository, monitorName = "svc-1", displayName = "Payments API")
                val search = createPushMonitor(monitorRepository, monitorName = "svc-2", displayName = "search")
                val zulu = createPushMonitor(monitorRepository, monitorName = "Zulu")
                val alpha = createPushMonitor(monitorRepository, monitorName = "alpha")

                then("the name filter should match the display name too") {
                    fetchPage(name = "PAYMENTS").result.map { it.id } shouldContainExactly listOf(payments.id)
                    fetchPage(name = "svc").result.map { it.id } shouldContainExactlyInAnyOrder
                        listOf(payments.id, search.id)
                }

                then("sorting by the name should use the display name of the ones that have one") {
                    val ascending = fetchPage(sortedBy = PushMonitorSortField.NAME).result
                    val descending = fetchPage(sortedBy = PushMonitorSortField.NAME, sortOrder = SortOrder.DESC).result

                    ascending.map { it.id } shouldBe listOf(alpha.id, payments.id, search.id, zulu.id)
                    descending.map { it.id } shouldBe listOf(zulu.id, search.id, payments.id, alpha.id)
                }
            }

            `when`("the other filters are combined with the paging") {
                createPushMonitor(monitorRepository, monitorName = "shop-1", category = "shop")
                createPushMonitor(monitorRepository, monitorName = "shop-2", category = "shop")
                val disabledShop =
                    createPushMonitor(monitorRepository, monitorName = "shop-3", category = "shop", enabled = false)
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = disabledShop.id,
                    status = UptimeStatus.DOWN,
                    startedAt = getCurrentTimestamp(),
                    endedAt = null,
                )
                val down = createPushMonitor(monitorRepository, monitorName = "no-category")
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = down.id,
                    status = UptimeStatus.DOWN,
                    startedAt = getCurrentTimestamp(),
                    endedAt = null,
                )

                then("the totals should count only the matching monitors") {
                    val page = fetchPage(enabled = true, category = "shop", size = 1)

                    page.result.map { it.name } shouldContainExactly listOf("shop-1")
                    page.totalCount shouldBe 2
                    page.totalPages shouldBe 2
                }

                then("an empty category should select the monitors without one") {
                    fetchPage(category = "").result.map { it.id } shouldBe listOf(down.id)
                }

                then("the uptime status filter should be applied too") {
                    fetchPage(uptimeStatus = listOf(UptimeStatus.DOWN)).result.map { it.id } shouldBe
                        listOf(down.id, disabledShop.id)
                }

                // A full page can't tell the total itself, so this runs the count query with the join of the filter
                then("the totals of a full page should count with the uptime status filter too") {
                    fetchPage(uptimeStatus = listOf(UptimeStatus.DOWN), size = 1).totalCount shouldBe 2
                }
            }

            `when`("only some of the monitors are affected by a maintenance window") {
                val affected = createPushMonitor(monitorRepository)
                val notAffected = createPushMonitor(monitorRepository)
                createMaintenanceWindow(dslContext, monitors = listOf(MonitorID(MonitorType.PUSH, affected.name)))

                val page = fetchPage().result

                then("each monitor should get its own details, the same as the v2 endpoint returns") {
                    page.single { it.id == affected.id }.maintenanceWindows.shouldNotBeEmpty()
                    page.single { it.id == notAffected.id }.maintenanceWindows.shouldBeEmpty()
                    page.forEach { it.effectiveIntegrations.shouldNotBeEmpty() }
                    page.sortedBy { it.id } shouldBe v2MonitorClient.getMonitorsWithDetails(
                        enabled = null,
                        uptimeStatus = null,
                        category = null,
                    ).sortedBy { it.id }
                }
            }

            `when`("the uptime events of a monitor are fetched") {
                val monitor = createPushMonitor(monitorRepository)
                val otherMonitor = createPushMonitor(monitorRepository)
                // Every field puts these in a different order, see shouldTellTheSortFieldsApart below
                val now = getCurrentTimestamp()
                val seededIds = listOf(
                    seedUptimeEvent(
                        monitor.id,
                        now,
                        UptimeStatus.UP,
                        startedMinutesAgo = 10,
                        endedMinutesAgo = null,
                        updatedMinutesAgo = 1,
                    ),
                    seedUptimeEvent(
                        monitor.id,
                        now,
                        UptimeStatus.DOWN,
                        startedMinutesAgo = 50,
                        endedMinutesAgo = 20,
                        updatedMinutesAgo = 30,
                    ),
                    seedUptimeEvent(
                        monitor.id,
                        now,
                        UptimeStatus.UP,
                        startedMinutesAgo = 30,
                        endedMinutesAgo = 25,
                        updatedMinutesAgo = 26,
                    ),
                    seedUptimeEvent(
                        monitor.id,
                        now,
                        UptimeStatus.DOWN,
                        startedMinutesAgo = 40,
                        endedMinutesAgo = 35,
                        updatedMinutesAgo = 36,
                    ),
                    seedUptimeEvent(
                        monitor.id,
                        now,
                        UptimeStatus.UP,
                        startedMinutesAgo = 20,
                        endedMinutesAgo = 15,
                        updatedMinutesAgo = 5,
                    ),
                )
                seedUptimeEvent(
                    otherMonitor.id,
                    now,
                    UptimeStatus.DOWN,
                    startedMinutesAgo = 5,
                    endedMinutesAgo = null,
                    updatedMinutesAgo = 1,
                )

                val events = fetchUptimeEvents(monitor.id).result
                val keys = mapOf<EventSortField, (PushUptimeEventDto) -> Comparable<*>?>(
                    EventSortField.ID to { it.id },
                    EventSortField.STATUS to { it.status },
                    EventSortField.STARTED_AT to { it.startedAt.toInstant() },
                    EventSortField.ENDED_AT to { it.endedAt?.toInstant() },
                    EventSortField.UPDATED_AT to { it.updatedAt.toInstant() },
                )

                then("it should return the events of the monitor, and only those") {
                    events.map { it.id } shouldContainExactlyInAnyOrder seededIds
                }

                then("every field should be covered by the test") {
                    keys.keys shouldBe EventSortField.entries.toSet()
                }

                then("the seeded events should tell every field apart") {
                    events.shouldTellTheSortFieldsApart(keys) { it.id }
                }

                then("the newest events should come first by default") {
                    events.map { it.id } shouldBe
                        events.expectedIdsSortedBy(SortOrder.DESC, { it.id }) { it.startedAt }
                }

                then("they should be sorted in both orders, the ones without a value last, the same values by ID") {
                    keys.forEach { (field, key) ->
                        SortOrder.entries.forEach { order ->
                            withClue("$field $order") {
                                val page = fetchUptimeEvents(monitor.id, sortedBy = field, sortOrder = order)

                                page.result.map { it.id } shouldBe events.expectedIdsSortedBy(order, { it.id }, key)
                            }
                        }
                    }
                }

                then("an order without a field should sort by the start of the events") {
                    fetchUptimeEvents(monitor.id, sortOrder = SortOrder.ASC).result.map { it.id } shouldBe
                        events.expectedIdsSortedBy(SortOrder.ASC, { it.id }) { it.startedAt }
                }

                then("it should return the requested page with the totals") {
                    val page = fetchUptimeEvents(monitor.id, page = 3, size = 2)

                    page.result shouldHaveSize 1
                    page.totalCount shouldBe 5
                    page.totalPages shouldBe 3
                }
            }

            `when`("the uptime events of a monitor that doesn't exist are fetched") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v3/push-monitors/12345678/uptime-events").awaitFirst()
                }

                then("it should return 404") {
                    exception.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("the parameters are invalid") {
                val invalidQueries = listOf("page=0", "size=0", "sortedBy=NOPE", "sortOrder=SIDEWAYS")

                then("it should return 400") {
                    invalidQueries.forEach { query ->
                        withClue(query) {
                            val exception = shouldThrow<HttpClientResponseException> {
                                client.exchange("/api/v3/push-monitors?$query").awaitFirst()
                            }
                            exception.status shouldBe HttpStatus.BAD_REQUEST
                        }
                    }
                }
            }
        }

        given("the v3 getHeartbeatsPage() endpoint") {

            `when`("the heartbeats of a monitor are fetched") {
                val monitor = createPushMonitor(monitorRepository, heartbeatHistoryEnabled = true)
                val otherMonitor = createPushMonitor(monitorRepository, heartbeatHistoryEnabled = true)
                // Every field puts these in a different order, see shouldTellTheSortFieldsApart below
                val now = getCurrentTimestamp()
                val seededIds = listOf(
                    seedHeartbeat(monitor.id, now, PushHeartbeatType.FAILURE, minutesAgo = 10, error = "first"),
                    seedHeartbeat(monitor.id, now, PushHeartbeatType.HEARTBEAT, minutesAgo = 50),
                    seedHeartbeat(monitor.id, now, PushHeartbeatType.MISSED, minutesAgo = 30),
                    seedHeartbeat(monitor.id, now, PushHeartbeatType.HEARTBEAT, minutesAgo = 40),
                    seedHeartbeat(monitor.id, now, PushHeartbeatType.FAILURE, minutesAgo = 20, error = "second"),
                )
                val olderThanADayId = seedHeartbeat(monitor.id, now, PushHeartbeatType.HEARTBEAT, minutesAgo = 1500)
                seedHeartbeat(otherMonitor.id, now, PushHeartbeatType.HEARTBEAT, minutesAgo = 5)

                val heartbeats = fetchHeartbeats(monitor.id).result
                val keys = mapOf<PushHeartbeatSortField, (PushHeartbeatDto) -> Comparable<*>?>(
                    PushHeartbeatSortField.ID to { it.id },
                    PushHeartbeatSortField.TYPE to { it.type },
                    PushHeartbeatSortField.CREATED_AT to { it.createdAt.toInstant() },
                )

                then("it should return the heartbeats of the monitor in the last 24 hours by default, and only those") {
                    heartbeats.map { it.id } shouldContainExactlyInAnyOrder seededIds
                    heartbeats.single { it.id == seededIds[0] }.error shouldBe "first"
                    heartbeats.single { it.id == seededIds[1] }.error shouldBe null
                }

                then("every field should be covered by the test") {
                    keys.keys shouldBe PushHeartbeatSortField.entries.toSet()
                }

                then("the seeded heartbeats should tell every field apart") {
                    heartbeats.shouldTellTheSortFieldsApart(keys) { it.id }
                }

                then("the newest heartbeats should come first by default") {
                    heartbeats.map { it.id } shouldBe
                        heartbeats.expectedIdsSortedBy(SortOrder.DESC, { it.id }) { it.createdAt.toInstant() }
                }

                then("they should be sorted in both orders, the same values by ID") {
                    keys.forEach { (field, key) ->
                        SortOrder.entries.forEach { order ->
                            withClue("$field $order") {
                                val page = fetchHeartbeats(monitor.id, sortedBy = field, sortOrder = order)

                                page.result.map { it.id } shouldBe heartbeats.expectedIdsSortedBy(order, { it.id }, key)
                            }
                        }
                    }
                }

                then("it should return the heartbeats of the given type only") {
                    fetchHeartbeats(monitor.id, type = PushHeartbeatType.FAILURE).result.map { it.id } shouldBe
                        listOf(seededIds[0], seededIds[4])
                }

                then("it should return the heartbeats of a longer period") {
                    fetchHeartbeats(monitor.id, period = Duration.ofDays(2)).result.map { it.id } shouldContainExactly
                        listOf(seededIds[0], seededIds[4], seededIds[2], seededIds[3], seededIds[1], olderThanADayId)
                }

                then("it should return the heartbeats of a range, both ends included") {
                    val page = fetchHeartbeats(monitor.id, from = now.minusMinutes(40), to = now.minusMinutes(20))

                    page.result.map { it.id } shouldContainExactly listOf(seededIds[4], seededIds[2], seededIds[3])
                }

                then("it should return the requested page with the totals") {
                    val page = fetchHeartbeats(monitor.id, page = 3, size = 2)

                    page.result shouldHaveSize 1
                    page.totalCount shouldBe 5
                    page.totalPages shouldBe 3
                }
            }

            `when`("the heartbeats of a monitor that doesn't exist are fetched") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v3/push-monitors/12345678/heartbeats").awaitFirst()
                }

                then("it should return 404") {
                    exception.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("the parameters are invalid") {
                val monitor = createPushMonitor(monitorRepository, heartbeatHistoryEnabled = true)
                val invalidQueries = listOf(
                    "page=0",
                    "size=0",
                    "sortedBy=NOPE",
                    "sortOrder=SIDEWAYS",
                    "type=NOPE",
                    "period=PT0S",
                    "period=NOPE",
                    "period=PT1H&from=2026-11-01T00:00:00Z&to=2026-11-02T00:00:00Z",
                    "from=2026-11-01T00:00:00Z",
                    "to=2026-11-01T00:00:00Z",
                    "from=2026-11-02T00:00:00Z&to=2026-11-01T00:00:00Z",
                )

                then("it should return 400") {
                    invalidQueries.forEach { query ->
                        withClue(query) {
                            val exception = shouldThrow<HttpClientResponseException> {
                                client.exchange("/api/v3/push-monitors/${monitor.id}/heartbeats?$query").awaitFirst()
                            }
                            exception.status shouldBe HttpStatus.BAD_REQUEST
                        }
                    }
                }
            }
        }
    }

    private fun seedHeartbeat(
        monitorId: Long,
        now: OffsetDateTime,
        type: PushHeartbeatType,
        minutesAgo: Long,
        error: String? = null,
    ): Long = createPushHeartbeatLogRecord(
        dslContext,
        monitorId = monitorId,
        type = type,
        error = error,
        createdAt = now.minusMinutes(minutesAgo),
    ).id

    private fun fetchHeartbeats(
        monitorId: Long,
        period: Duration? = null,
        from: OffsetDateTime? = null,
        to: OffsetDateTime? = null,
        type: PushHeartbeatType? = null,
        page: Int = 1,
        size: Int = 100,
        sortedBy: PushHeartbeatSortField? = null,
        sortOrder: SortOrder? = null,
    ) = monitorClient.getHeartbeatsPage(monitorId, period, from, to, type, page, size, sortedBy, sortOrder)

    private fun seedMonitor(
        now: OffsetDateTime,
        name: String,
        enabled: Boolean,
        heartbeatInterval: Long,
        lastHeartbeatMinutesAgo: Long?,
        uptime: SeededUptime?,
        createdMinutesAgo: Long,
        updatedMinutesAgo: Long,
    ): Long {
        val monitor = createPushMonitor(
            monitorRepository,
            monitorName = name,
            enabled = enabled,
            heartbeatInterval = heartbeatInterval,
            lastHeartbeat = lastHeartbeatMinutesAgo?.let { now.minusMinutes(it) },
        )
        uptime?.let { seeded ->
            createPushUptimeEventRecord(
                dslContext,
                monitorId = monitor.id,
                status = seeded.status,
                startedAt = now.minusMinutes(seeded.startedMinutesAgo),
                updatedAt = now.minusMinutes(seeded.lastCheckMinutesAgo),
                endedAt = null,
            )
        }
        dslContext.setCreatedAndUpdatedAt(
            idField = PUSH_MONITOR.ID,
            createdAtField = PUSH_MONITOR.CREATED_AT,
            updatedAtField = PUSH_MONITOR.UPDATED_AT,
            monitorId = monitor.id,
            createdAt = now.minusMinutes(createdMinutesAgo),
            updatedAt = now.minusMinutes(updatedMinutesAgo),
        )
        return monitor.id
    }

    private fun seedUptimeEvent(
        monitorId: Long,
        now: OffsetDateTime,
        status: UptimeStatus,
        startedMinutesAgo: Long,
        endedMinutesAgo: Long?,
        updatedMinutesAgo: Long,
    ): Long = createPushUptimeEventRecord(
        dslContext,
        monitorId = monitorId,
        status = status,
        startedAt = now.minusMinutes(startedMinutesAgo),
        endedAt = endedMinutesAgo?.let { now.minusMinutes(it) },
        updatedAt = now.minusMinutes(updatedMinutesAgo),
    ).id

    private fun fetchUptimeEvents(
        monitorId: Long,
        page: Int = 1,
        size: Int = 100,
        sortedBy: EventSortField? = null,
        sortOrder: SortOrder? = null,
    ) = monitorClient.getUptimeEventsPage(monitorId, page, size, sortedBy, sortOrder)

    private fun fetchPage(
        enabled: Boolean? = null,
        uptimeStatus: List<UptimeStatus>? = null,
        category: String? = null,
        name: String? = null,
        page: Int = 1,
        size: Int = 100,
        sortedBy: PushMonitorSortField? = null,
        sortOrder: SortOrder? = null,
    ) = monitorClient.getMonitorsPage(
        enabled = enabled,
        uptimeStatus = uptimeStatus,
        category = category,
        name = name,
        page = page,
        size = size,
        sortedBy = sortedBy,
        sortOrder = sortOrder,
    )
}
