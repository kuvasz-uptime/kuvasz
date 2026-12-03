package com.kuvaszuptime.kuvasz.controllers.monitor

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.PendingFailure.PENDING_FAILURE
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.tables.PushHeartbeatLog.PUSH_HEARTBEAT_LOG
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.mocks.createPushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createPushUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.mocks.randomClientSecret
import com.kuvaszuptime.kuvasz.models.ApiErrorCode
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.models.dto.MonitorValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.ValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.monitor.IntegrationDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorCreateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorUpdateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitoringStatsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.stats.ActualUptimeStats
import com.kuvaszuptime.kuvasz.models.dto.monitor.stats.HistoricalUptimeStatsDto
import com.kuvaszuptime.kuvasz.models.events.MonitorLifecycleEvent
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationEventType
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationType
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.monitor.NumericMonitorID
import com.kuvaszuptime.kuvasz.models.monitor.http.toJsonNode
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import com.kuvaszuptime.kuvasz.repositories.PendingFailureRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.StatusPageRepository
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.services.StatCalculator
import com.kuvaszuptime.kuvasz.testutils.forwardToSubscriber
import com.kuvaszuptime.kuvasz.testutils.shouldBe
import com.kuvaszuptime.kuvasz.util.getBodyAs
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.inspectors.forAll
import io.kotest.inspectors.forOne
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.date.shouldBeAfter
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.kotest5.MicronautKotest5Extension.getMock
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.reactivex.rxjava3.subscribers.TestSubscriber
import kotlinx.coroutines.delay
import kotlinx.coroutines.reactive.awaitFirst
import tools.jackson.databind.node.JsonNodeFactory
import tools.jackson.databind.node.ObjectNode
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@MicronautTest(environments = ["full-integrations-setup"])
class PushMonitorControllerTest(
    @param:Client("/") private val client: HttpClient,
    private val monitorClient: PushMonitorClient,
    private val monitorRepository: PushMonitorRepository,
    private val statCalculator: StatCalculator,
    private val eventDispatcher: EventDispatcher,
    private val statusPageRepository: StatusPageRepository,
    private val pendingFailureRepository: PendingFailureRepository,
    private val appConfig: AppConfig,
) : DatabaseBehaviorSpec() {

    private val mapper = jacksonObjectMapper()

    private fun pendingFailureOf(monitorId: Long) = dslContext
        .selectFrom(PENDING_FAILURE)
        .where(PENDING_FAILURE.MONITOR_ID.eq(monitorId))
        .fetchOne()

    init {
        given("the getMonitorsWithDetails() endpoint") {
            `when`("there is a monitor in the database") {
                val setUpIntegrations = listOf(
                    IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.EMAIL, "disabled"),
                    IntegrationID(IntegrationType.DISCORD, "global"),
                    IntegrationID(IntegrationType.TELEGRAM, "global"),
                    IntegrationID(IntegrationType.PAGERDUTY, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.WEBHOOK, "test_implicitly_enabled"),
                )
                val now = getCurrentTimestamp()
                val monitor = createPushMonitor(
                    monitorRepository,
                    integrations = setUpIntegrations,
                    lastHeartbeat = now.minusSeconds(5),
                    clientSecret = randomClientSecret(),
                    heartbeatInterval = 10,
                    failureCountThreshold = 2,
                    gracePeriod = 8
                )
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.PUSH, monitor.name))
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.PUSH, monitor.name))
                )

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    category = null,
                )
                then("it should return them") {
                    response shouldHaveSize 1
                    val responseItem = response.first()
                    responseItem.id shouldBe monitor.id
                    responseItem.name shouldBe monitor.name
                    responseItem.heartbeatInterval shouldBe monitor.heartbeatInterval
                    responseItem.gracePeriod shouldBe monitor.gracePeriod
                    responseItem.clientSecret shouldBe monitor.clientSecret
                    responseItem.failureCountThreshold shouldBe monitor.failureCountThreshold
                    responseItem.enabled shouldBe monitor.enabled
                    responseItem.uptimeStatus shouldBe UptimeStatus.UP
                    responseItem.uptimeStatusStartedAt shouldBe now
                    responseItem.uptimeError shouldBe null
                    responseItem.lastUptimeCheck shouldBe now
                    responseItem.createdAt shouldBe monitor.createdAt
                    responseItem.lastHeartbeat shouldBe monitor.lastHeartbeat
                    responseItem.nextExpectedHeartbeat shouldBe monitor.lastHeartbeat.plusSeconds(18)
                    responseItem.statusPages.shouldContainExactlyInAnyOrder(
                        statusPage1.slug,
                        statusPage2.slug,
                    )

                    // Integrations
                    responseItem.integrations shouldContainExactlyInAnyOrder setUpIntegrations
                    responseItem.effectiveIntegrations shouldContainExactlyInAnyOrder setOf(
                        IntegrationDetailsDto(
                            id = "slack:test_implicitly_enabled",
                            enabled = true,
                            name = "test_implicitly_enabled",
                            type = IntegrationType.SLACK,
                            global = false,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "email:disabled",
                            enabled = false,
                            name = "disabled",
                            type = IntegrationType.EMAIL,
                            global = false,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "discord:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.DISCORD,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "ms-teams:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.MS_TEAMS,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "apprise:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.APPRISE,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "pushover:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.PUSHOVER,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "slack-bot:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.SLACK_BOT,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "telegram:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.TELEGRAM,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "pagerduty:test_implicitly_enabled",
                            enabled = true,
                            name = "test_implicitly_enabled",
                            type = IntegrationType.PAGERDUTY,
                            global = false,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "webhook:test_implicitly_enabled",
                            enabled = true,
                            name = "test_implicitly_enabled",
                            type = IntegrationType.WEBHOOK,
                            global = false,
                            excludedEvents = listOf(IntegrationEventType.HTTP_UP),
                        ),
                        // Implicit globals should be included too
                        IntegrationDetailsDto(
                            id = "email:Global-343",
                            enabled = true,
                            name = "Global-343",
                            type = IntegrationType.EMAIL,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "slack:Global2",
                            enabled = true,
                            name = "Global2",
                            type = IntegrationType.SLACK,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "pagerduty:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.PAGERDUTY,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "webhook:Global2_with_headers",
                            enabled = true,
                            name = "Global2_with_headers",
                            type = IntegrationType.WEBHOOK,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                    )
                }
            }

            `when`("enabled parameter is set to true") {
                createPushMonitor(monitorRepository, enabled = false, monitorName = "name1")
                val enabledMonitor = createPushMonitor(monitorRepository, monitorName = "name2")
                val response = monitorClient.getMonitorsWithDetails(
                    enabled = true,
                    uptimeStatus = null,
                    category = null,
                )

                then("it should not return disabled monitor") {
                    response shouldHaveSize 1
                    val responseItem = response.first()
                    responseItem.id shouldBe enabledMonitor.id
                    responseItem.name shouldBe enabledMonitor.name
                }
            }

            `when`("enabled parameter is set to false") {
                val disabledMonitor = createPushMonitor(monitorRepository, enabled = false, monitorName = "name1")
                createPushMonitor(monitorRepository, monitorName = "name2")

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = false,
                    uptimeStatus = null,
                    category = null,
                )

                then("it should return only the disabled monitors") {
                    response shouldHaveSize 1
                    val responseItem = response.first()
                    responseItem.id shouldBe disabledMonitor.id
                    responseItem.name shouldBe disabledMonitor.name
                }
            }

            `when`("result is filtered by the uptime status") {
                val upMonitor = createPushMonitor(monitorRepository, monitorName = "up_monitor")
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = upMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                val downMonitor = createPushMonitor(monitorRepository, monitorName = "down_monitor")
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = downMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = UptimeStatus.DOWN,
                    endedAt = null,
                    error = "some error"
                )

                val upResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = listOf(UptimeStatus.UP),
                    category = null,
                )
                val downResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = listOf(UptimeStatus.DOWN),
                    category = null,
                )

                then("it should return only the monitors with the specified uptime status") {
                    upResponse.single().id shouldBe upMonitor.id
                    with(downResponse.single()) {
                        id shouldBe downMonitor.id
                        uptimeError shouldBe "some error"
                    }
                }
            }

            `when`("filtering by a category") {
                val payments = createPushMonitor(monitorRepository, monitorName = "pays", category = "Payments")
                createPushMonitor(monitorRepository, monitorName = "searches", category = "Search")
                createPushMonitor(monitorRepository, monitorName = "plain", category = null)

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    category = "Payments",
                )

                then("only the monitors of that category should be returned") {
                    response.map { it.id } shouldContainExactly listOf(payments.id)
                }
            }

            `when`("filtering by an empty category") {
                createPushMonitor(monitorRepository, monitorName = "pays", category = "Payments")
                val plain = createPushMonitor(monitorRepository, monitorName = "plain", category = null)

                // An empty value is the uncategorized selector, in contrast to omitting the parameter entirely
                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    category = "",
                )

                then("only the monitors without a category should be returned") {
                    response.map { it.id } shouldContainExactly listOf(plain.id)
                }
            }

            `when`("combining the category filter with the other options") {
                val enabledPayments = createPushMonitor(monitorRepository, monitorName = "pays", category = "Payments")
                createPushMonitor(monitorRepository, monitorName = "paused", category = "Payments", enabled = false)
                createPushMonitor(monitorRepository, monitorName = "searches", category = "Search")

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = true,
                    uptimeStatus = null,
                    category = "Payments",
                )

                then("they should narrow the result together") {
                    response.map { it.id } shouldContainExactly listOf(enabledPayments.id)
                }
            }

            `when`("filtering by a category no monitor belongs to") {
                createPushMonitor(monitorRepository, monitorName = "pays", category = "Payments")

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    category = "Nobody uses me",
                )

                then("an empty list should be returned") {
                    response.shouldBeEmpty()
                }
            }

            `when`("there isn't any monitor in the database") {
                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    category = null,
                )
                then("it should return an empty list") {
                    response shouldHaveSize 0
                }
            }
        }

        given("MonitorController's getMonitorDetails() endpoint") {
            `when`("there is a monitor with the given ID in the database") {
                val setUpIntegrations = listOf(
                    IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.EMAIL, "disabled"),
                    IntegrationID(IntegrationType.DISCORD, "global"),
                    IntegrationID(IntegrationType.TELEGRAM, "global"),
                    IntegrationID(IntegrationType.PAGERDUTY, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.WEBHOOK, "test_implicitly_enabled"),
                )
                val now = getCurrentTimestamp()
                val monitor = createPushMonitor(
                    monitorRepository,
                    integrations = setUpIntegrations,
                    lastHeartbeat = now.minusSeconds(5),
                    clientSecret = randomClientSecret(),
                    heartbeatInterval = 10,
                    gracePeriod = 8,
                )
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.PUSH, monitor.name))
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.PUSH, monitor.name))
                )
                createMaintenanceWindow(
                    dslContext,
                    name = "active-window",
                    enabled = true,
                    monitors = listOf(MonitorID(MonitorType.PUSH, monitor.name)),
                )

                then("it should return it") {
                    val response = monitorClient.getMonitorDetails(monitorId = monitor.id)
                    response.id shouldBe monitor.id
                    response.name shouldBe monitor.name
                    response.enabled shouldBe monitor.enabled
                    response.uptimeStatus shouldBe UptimeStatus.UP
                    response.uptimeStatusStartedAt shouldBe now
                    response.failureCountThreshold shouldBe monitor.failureCountThreshold
                    response.createdAt shouldBe monitor.createdAt
                    response.lastUptimeCheck shouldBe now
                    response.statusPages.shouldContainExactlyInAnyOrder(
                        statusPage1.slug,
                        statusPage2.slug,
                    )
                    response.uptimeError shouldBe null
                    response.lastHeartbeat shouldBe monitor.lastHeartbeat
                    response.nextExpectedHeartbeat shouldBe monitor.lastHeartbeat.plusSeconds(18)

                    // Maintenance windows
                    response.maintenanceWindows.map { it.name } shouldContainExactlyInAnyOrder listOf("active-window")
                    response.maintenanceWindows.single().active shouldBe true
                    response.inMaintenance shouldBe true

                    // Integrations
                    response.integrations shouldContainExactlyInAnyOrder setUpIntegrations
                    response.effectiveIntegrations shouldContainExactlyInAnyOrder setOf(
                        IntegrationDetailsDto(
                            id = "slack:test_implicitly_enabled",
                            enabled = true,
                            name = "test_implicitly_enabled",
                            type = IntegrationType.SLACK,
                            global = false,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "email:disabled",
                            enabled = false,
                            name = "disabled",
                            type = IntegrationType.EMAIL,
                            global = false,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "discord:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.DISCORD,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "ms-teams:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.MS_TEAMS,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "apprise:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.APPRISE,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "pushover:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.PUSHOVER,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "slack-bot:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.SLACK_BOT,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "telegram:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.TELEGRAM,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "pagerduty:test_implicitly_enabled",
                            enabled = true,
                            name = "test_implicitly_enabled",
                            type = IntegrationType.PAGERDUTY,
                            global = false,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "webhook:test_implicitly_enabled",
                            enabled = true,
                            name = "test_implicitly_enabled",
                            type = IntegrationType.WEBHOOK,
                            global = false,
                            excludedEvents = listOf(IntegrationEventType.HTTP_UP),
                        ),
                        // Implicit globals should be included too
                        IntegrationDetailsDto(
                            id = "email:Global-343",
                            enabled = true,
                            name = "Global-343",
                            type = IntegrationType.EMAIL,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "slack:Global2",
                            enabled = true,
                            name = "Global2",
                            type = IntegrationType.SLACK,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "pagerduty:global",
                            enabled = true,
                            name = "global",
                            type = IntegrationType.PAGERDUTY,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                        IntegrationDetailsDto(
                            id = "webhook:Global2_with_headers",
                            enabled = true,
                            name = "Global2_with_headers",
                            type = IntegrationType.WEBHOOK,
                            global = true,
                            excludedEvents = emptyList(),
                        ),
                    )
                }
            }

            `when`("there is no monitor with the given ID in the database") {
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/push-monitors/1232132432").awaitFirst()
                }
                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("MonitorController's getMonitorStats() endpoint") {

            `when`("explicit limit is set") {
                val monitor = createPushMonitor(
                    monitorRepository,
                )

                then("it delegate the calculation to the statcalculator") {

                    val testPeriod = Duration.ofMinutes(4)
                    val statCalculatorMock = getMock(statCalculator)
                    every {
                        statCalculatorMock.calculateHistoricalUptimeStats(
                            monitorType = MonitorType.PUSH,
                            period = testPeriod,
                            monitorId = monitor.id,
                        )
                    } returns HistoricalUptimeStatsDto(
                        period = testPeriod.toString(),
                        incidents = 23,
                        affectedMonitors = 1,
                        uptimeRatio = 0.9823,
                        totalDowntimeSeconds = 8442,
                    )

                    val response = monitorClient.getMonitorStats(monitorId = monitor.id, period = testPeriod)
                    response.id shouldBe monitor.id
                    response.uptimeHistory.period shouldBe "PT4M"
                    response.uptimeHistory.incidents shouldBe 23
                    response.uptimeHistory.affectedMonitors shouldBe 1
                    response.uptimeHistory.uptimeRatio shouldBe 0.9823
                    response.uptimeHistory.totalDowntimeSeconds shouldBe 8442
                }
            }

            `when`("there is no monitor with the given ID in the database") {
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/push-monitors/1232132432/stats").awaitFirst()
                }
                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("MonitorController's createMonitor() endpoint") {

            `when`("it is called with a valid DTO - default parameters") {
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 12,
                    gracePeriod = 10,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)

                then("it should create a monitor") {

                    val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()
                    monitorInDb.name shouldBe createdMonitor.name
                    monitorInDb.heartbeatInterval shouldBe createdMonitor.heartbeatInterval
                    monitorInDb.gracePeriod shouldBe createdMonitor.gracePeriod
                    monitorInDb.enabled shouldBe true
                    monitorInDb.enabled shouldBe createdMonitor.enabled
                    monitorInDb.failureCountThreshold shouldBe 1
                    monitorInDb.failureCountThreshold shouldBe createdMonitor.failureCountThreshold
                    monitorInDb.clientSecret shouldBe createdMonitor.clientSecret
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                    monitorInDb.updatedAt shouldBe createdMonitor.createdAt
                    monitorInDb.integrations.shouldNotBeNull().shouldBeEmpty()
                }
            }

            `when`("it is called with a valid DTO - explicit parameters") {
                val setUpIntegrations = listOf(
                    IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.EMAIL, "disabled"),
                    IntegrationID(IntegrationType.TELEGRAM, "global"),
                    IntegrationID(IntegrationType.PAGERDUTY, "test_implicitly_enabled"),
                )
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 12,
                    gracePeriod = 10,
                    failureCountThreshold = 3,
                    clientSecret = randomClientSecret(),
                    enabled = false,
                    integrations = setUpIntegrations.map { it.toString() },
                    category = "Push category",
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)

                then("it should create a monitor") {
                    val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()
                    monitorInDb.name shouldBe "test_monitor"
                    monitorInDb.name shouldBe createdMonitor.name
                    monitorInDb.heartbeatInterval shouldBe 12
                    monitorInDb.heartbeatInterval shouldBe createdMonitor.heartbeatInterval
                    monitorInDb.gracePeriod shouldBe 10
                    monitorInDb.gracePeriod shouldBe createdMonitor.gracePeriod
                    monitorInDb.failureCountThreshold shouldBe 3
                    monitorInDb.failureCountThreshold shouldBe createdMonitor.failureCountThreshold
                    monitorInDb.enabled shouldBe false
                    monitorInDb.enabled shouldBe createdMonitor.enabled
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                    monitorInDb.updatedAt shouldBe createdMonitor.createdAt
                    monitorInDb.integrations.shouldNotBeNull() shouldContainExactlyInAnyOrder
                        setUpIntegrations.toTypedArray()
                    monitorInDb.category shouldBe "Push category"
                    monitorInDb.category shouldBe createdMonitor.category
                }
            }

            `when`("there is already a monitor with the same name") {
                val firstMonitor = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 12,
                    gracePeriod = 10,
                    clientSecret = randomClientSecret(),
                )
                val secondMonitor = PushMonitorCreateDto(
                    name = firstMonitor.name,
                    heartbeatInterval = 13,
                    gracePeriod = 11,
                    clientSecret = randomClientSecret(),
                )
                val firstCreatedMonitor = monitorClient.createMonitor(firstMonitor)
                val secondRequest = HttpRequest.POST("/api/v2/push-monitors", secondMonitor)
                val secondResponse = shouldThrow<HttpClientResponseException> {
                    client.exchange(secondRequest).awaitFirst()
                }

                then("it should return a 409") {
                    secondResponse.status shouldBe HttpStatus.CONFLICT
                    val monitorInDb = monitorRepository.findByName(firstCreatedMonitor.name)
                    monitorInDb.shouldNotBeNull()
                    monitorInDb.id shouldBe firstCreatedMonitor.id
                    monitorInDb.heartbeatInterval shouldBe firstCreatedMonitor.heartbeatInterval
                    monitorInDb.gracePeriod shouldBe firstCreatedMonitor.gracePeriod
                }
            }

            `when`("there is already a monitor with the same client secret") {
                val firstMonitor = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 12,
                    gracePeriod = 10,
                    clientSecret = randomClientSecret(),
                )
                val secondMonitor = PushMonitorCreateDto(
                    name = "test_monitor2",
                    heartbeatInterval = 13,
                    gracePeriod = 11,
                    clientSecret = firstMonitor.clientSecret,
                )
                val firstCreatedMonitor = monitorClient.createMonitor(firstMonitor)
                val secondRequest = HttpRequest.POST("/api/v2/push-monitors", secondMonitor)
                val secondResponse = shouldThrow<HttpClientResponseException> {
                    client.exchange(secondRequest).awaitFirst()
                }

                then("it should return a 409") {
                    secondResponse.status shouldBe HttpStatus.CONFLICT
                    val monitorInDb = monitorRepository.findByName(firstCreatedMonitor.name)
                    monitorInDb.shouldNotBeNull()
                    monitorInDb.id shouldBe firstCreatedMonitor.id
                    monitorInDb.heartbeatInterval shouldBe firstCreatedMonitor.heartbeatInterval
                    monitorInDb.gracePeriod shouldBe firstCreatedMonitor.gracePeriod
                }
            }

            `when`("it is called with an invalid heartbeat interval") {
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 9,
                    gracePeriod = 10,
                    clientSecret = randomClientSecret(),
                )
                val request = HttpRequest.POST("/api/v2/push-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain "Heartbeat interval must be at least 10 seconds"
                }
            }

            `when`("it is called with an invalid grace period") {
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = -1,
                    clientSecret = randomClientSecret(),
                )
                val request = HttpRequest.POST("/api/v2/push-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain "Grace period must be greater than or equal to 0 seconds"
                }
            }

            `when`("it is called with an invalid client secret") {
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = "this is too short",
                )
                val request = HttpRequest.POST("/api/v2/push-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain "Client secret must be at least 36 characters long"
                }
            }

            `when`("it is called with an invalid integration name") {
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                    integrations = listOf("invalid-integration")
                )
                val request = HttpRequest.POST("/api/v2/push-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        "Invalid integration ID format: invalid-integration. Expected format is 'type:name'"
                }
            }

            `when`("it is called with a non-existing integration") {
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                    integrations = listOf("email:non-existing-integration")
                )
                val request = HttpRequest.POST("/api/v2/push-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        "Non-existing integration ID found: email:non-existing-integration."
                }
            }
        }

        given("MonitorController's deleteMonitor() endpoint") {

            `when`("it is called with an existing monitor ID") {
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                    heartbeatHistoryEnabled = true,
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)
                createPushHeartbeatLogRecord(dslContext, createdMonitor.id)
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/push-monitors/${createdMonitor.id}")
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }

                val response = client.exchange(deleteRequest).awaitFirst()
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null)

                then("it should delete the monitor, together with its heartbeat history") {
                    response.status shouldBe HttpStatus.NO_CONTENT
                    monitorInDb shouldBe null
                    dslContext.fetchCount(
                        PUSH_HEARTBEAT_LOG,
                        PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(createdMonitor.id),
                    ) shouldBe 0

                    // A delete event should be dispatched
                    val expectedEvent = subscriber.awaitCount(1).values().first()
                    expectedEvent.monitor shouldBe NumericMonitorID(MonitorType.PUSH, createdMonitor.id)
                }
            }

            `when`("it is called with an existing monitor that belongs to more than one status page") {
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)
                val anotherMonitor = monitorClient.createMonitor(
                    monitorToCreate.copy(name = "another_test_monitor", clientSecret = randomClientSecret())
                )
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/push-monitors/${createdMonitor.id}")
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.PUSH, createdMonitor.name)
                    )
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.PUSH, createdMonitor.name),
                        MonitorID(MonitorType.PUSH, anotherMonitor.name),
                    )
                )
                val statusPageWithoutDeletedMonitor = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.PUSH, anotherMonitor.name),
                    )
                )
                delay(1000.milliseconds) // Make sure that the status page update time is after the creation time

                val response = client.exchange(deleteRequest).awaitFirst()
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null)

                then("it should delete the monitor from the status pages") {
                    response.status shouldBe HttpStatus.NO_CONTENT
                    monitorInDb shouldBe null

                    // A delete event should be dispatched
                    val expectedEvent = subscriber.awaitCount(1).values().first()
                    expectedEvent.monitor shouldBe NumericMonitorID(MonitorType.PUSH, createdMonitor.id)

                    // The monitor should be removed from both of the status pages
                    val statusPage1InDb = statusPageRepository.findById(statusPage1.id).shouldNotBeNull()
                    statusPage1InDb.monitors.shouldBeEmpty()
                    statusPage1InDb.updatedAt shouldBeAfter statusPage1InDb.createdAt

                    val statusPage2InDb = statusPageRepository.findById(statusPage2.id).shouldNotBeNull()
                    statusPage2InDb.monitors.shouldContainExactly(
                        MonitorID(MonitorType.PUSH, anotherMonitor.name)
                    )
                    statusPage2InDb.updatedAt shouldBeAfter statusPage2InDb.createdAt

                    val statusPage3InDb = statusPageRepository.findById(statusPageWithoutDeletedMonitor.id)
                        .shouldNotBeNull()
                    statusPage3InDb.monitors.shouldContainExactly(statusPageWithoutDeletedMonitor.monitors)
                    statusPage3InDb.updatedAt shouldBe statusPage3InDb.createdAt // Not updated
                }
            }

            `when`("it is called with an existing monitor that belongs to a non-writable status page") {
                val monitorToCreate = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/push-monitors/${createdMonitor.id}")
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.PUSH, createdMonitor.name)
                    )
                )
                delay(1000.milliseconds) // Make sure that the status page update time might be after the creation time
                appConfig.disableStatusPageExternalWrite()

                val ex = shouldThrow<HttpClientResponseException> { client.exchange(deleteRequest).awaitFirst() }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null)

                then("it should reject the deletion and return a 400") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<ServiceError>()?.errorCode shouldBe ApiErrorCode.MONITOR_CANNOT_BE_DELETED
                    monitorInDb.shouldNotBeNull()

                    // A delete event should not be dispatched
                    subscriber.assertNoValues()

                    // The monitor should be removed from both of the status pages
                    val statusPage1InDb = statusPageRepository.findById(statusPage1.id).shouldNotBeNull()
                    statusPage1InDb.monitors shouldBe statusPage1.monitors
                    statusPage1InDb.updatedAt shouldBe statusPage1InDb.createdAt
                    appConfig.enableStatusPageExternalWrite()
                }
            }

            `when`("it is called with a non existing monitor ID") {
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/push-monitors/123232")
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }

                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(deleteRequest).awaitFirst()
                }

                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND

                    // No delete event should be dispatched
                    subscriber.assertNoValues()
                }
            }
        }

        given("MonitorController's updateMonitor() endpoint") {

            `when`("it is called with an existing monitor ID and a valid DTO to update all of the values") {
                val setUpIntegrations = listOf(
                    IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.EMAIL, "disabled"),
                    IntegrationID(IntegrationType.TELEGRAM, "global"),
                    IntegrationID(IntegrationType.PAGERDUTY, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.WEBHOOK, "test_implicitly_enabled"),
                )
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    failureCountThreshold = 2,
                    clientSecret = randomClientSecret(),
                    integrations = setUpIntegrations.map { it.toString() },
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val newClientSecret = randomClientSecret()
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::enabled.name, false)
                    .put(PushMonitorUpdateDto::name.name, "updated_test_monitor")
                    .put(PushMonitorUpdateDto::heartbeatInterval.name, "5000")
                    .put(PushMonitorUpdateDto::gracePeriod.name, "20")
                    .put(PushMonitorUpdateDto::clientSecret.name, newClientSecret)
                    .put(PushMonitorUpdateDto::failureCountThreshold.name, 3)
                    .set(
                        PushMonitorUpdateDto::integrations.name,
                        mapper
                            .createArrayNode()
                            .add("slack:test_implicitly_enabled")
                            .add("webhook:test_implicitly_enabled")
                            .add("telegram:disabled")
                    )

                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }

                monitorClient.updateMonitor(createdMonitor.id, updateDto)
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should update the monitor") {
                    monitorInDb.name shouldBe "updated_test_monitor"
                    monitorInDb.heartbeatInterval shouldBe 5000
                    monitorInDb.gracePeriod shouldBe 20
                    monitorInDb.enabled shouldBe false
                    monitorInDb.failureCountThreshold shouldBe 3
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                    monitorInDb.updatedAt shouldBeAfter monitorInDb.createdAt
                    monitorInDb.clientSecret shouldBe newClientSecret
                    monitorInDb.integrations.shouldNotBeNull() shouldContainExactlyInAnyOrder
                        arrayOf(
                            IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                            IntegrationID(IntegrationType.WEBHOOK, "test_implicitly_enabled"),
                            IntegrationID(IntegrationType.TELEGRAM, "disabled"),
                        )

                    // An update event should be dispatched
                    val expectedEvent = subscriber.awaitCount(1).values().first()
                    expectedEvent.monitor shouldBe NumericMonitorID(MonitorType.PUSH, createdMonitor.id)
                }
            }

            listOf(
                PushMonitorUpdateDto::failureCountThreshold.name to 2,
                PushMonitorUpdateDto::heartbeatInterval.name to 60,
                PushMonitorUpdateDto::gracePeriod.name to 5,
            ).forEach { (settingName, newValue) ->

                `when`("the $settingName of a monitor with pending failures is updated") {
                    val createDto = PushMonitorCreateDto(
                        name = "test_monitor",
                        heartbeatInterval = 10,
                        gracePeriod = 0,
                        failureCountThreshold = 3,
                        clientSecret = randomClientSecret(),
                    )
                    val createdMonitor = monitorClient.createMonitor(createDto)
                    pendingFailureRepository.createOrIncrement(createdMonitor.id)

                    val updateDto = JsonNodeFactory.instance.objectNode().put(settingName, newValue)
                    monitorClient.updateMonitor(createdMonitor.id, updateDto)

                    then("it should reset the already recorded failures of it") {
                        pendingFailureOf(createdMonitor.id).shouldBeNull()
                    }
                }
            }

            `when`("a setting that doesn't affect the failure counting is updated") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    failureCountThreshold = 3,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)
                pendingFailureRepository.createOrIncrement(createdMonitor.id)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::name.name, "updated_test_monitor")
                    .put(PushMonitorUpdateDto::failureCountThreshold.name, 3)
                monitorClient.updateMonitor(createdMonitor.id, updateDto)

                then("it should keep the already recorded failures of it") {
                    pendingFailureOf(createdMonitor.id).shouldNotBeNull().failureCount shouldBe 1L
                }
            }

            `when`("it is called with an existing monitor ID and a valid DTO to enable the monitor") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                    enabled = false,
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::enabled.name, true)
                monitorClient.updateMonitor(createdMonitor.id, updateDto)
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should update the monitor and update only the present prop") {
                    monitorInDb.name shouldBe createdMonitor.name
                    monitorInDb.heartbeatInterval shouldBe createdMonitor.heartbeatInterval
                    monitorInDb.enabled shouldBe true
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                    monitorInDb.updatedAt shouldBeAfter createdMonitor.updatedAt
                }
            }

            `when`("it is called to remove all the set up integrations") {
                val setUpIntegrations = listOf(
                    IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.EMAIL, "disabled"),
                    IntegrationID(IntegrationType.TELEGRAM, "global"),
                    IntegrationID(IntegrationType.PAGERDUTY, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.WEBHOOK, "test_implicitly_enabled"),
                )
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                    integrations = setUpIntegrations.map { it.toString() },
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(PushMonitorUpdateDto::integrations.name, mapper.createArrayNode())
                monitorClient.updateMonitor(createdMonitor.id, updateDto)
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should remove all the integrations") {
                    monitorInDb.integrations.shouldNotBeNull().shouldBeEmpty()
                }
            }

            `when`("integrations are omitted") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                    integrations = listOf(
                        IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled").toString(),
                    ),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::name.name, "updated_test_monitor")
                monitorClient.updateMonitor(createdMonitor.id, updateDto)
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should not change the integrations") {
                    monitorInDb.name shouldBe "updated_test_monitor"
                    monitorInDb.integrations.shouldNotBeNull() shouldContainExactlyInAnyOrder
                        arrayOf(IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"))
                }
            }

            `when`("it is called with an existing monitor ID but there is an other monitor with the given name") {
                val firstCreateDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val firstCreatedMonitor = monitorClient.createMonitor(firstCreateDto)
                val secondCreateDto = PushMonitorCreateDto(
                    name = "test_monitor2",
                    heartbeatInterval = 11,
                    gracePeriod = 2,
                    clientSecret = randomClientSecret(),
                )
                val secondCreatedMonitor = monitorClient.createMonitor(secondCreateDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::name.name, secondCreatedMonitor.name)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${firstCreatedMonitor.id}", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(firstCreatedMonitor.id, null).shouldNotBeNull()

                then("it should return a 409") {
                    response.status shouldBe HttpStatus.CONFLICT
                    monitorInDb.name shouldBe firstCreatedMonitor.name
                }
            }

            `when`("it is called for an existing monitor but there is another monitor with the given client secret") {
                val firstCreateDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val firstCreatedMonitor = monitorClient.createMonitor(firstCreateDto)
                val secondCreateDto = PushMonitorCreateDto(
                    name = "test_monitor2",
                    heartbeatInterval = 11,
                    gracePeriod = 2,
                    clientSecret = randomClientSecret(),
                )
                val secondCreatedMonitor = monitorClient.createMonitor(secondCreateDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::clientSecret.name, secondCreatedMonitor.clientSecret)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${firstCreatedMonitor.id}", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(firstCreatedMonitor.id, null).shouldNotBeNull()

                then("it should return a 409") {
                    response.status shouldBe HttpStatus.CONFLICT
                    monitorInDb.name shouldBe firstCreatedMonitor.name
                }
            }

            `when`("it is called to update a monitor's name that is also present on a status page - writable") {

                val monitor1 = createPushMonitor(
                    monitorRepository,
                    monitorName = "monitor1",
                )
                val monitor2 = createPushMonitor(
                    monitorRepository,
                    monitorName = "monitor2",
                )
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.PUSH, monitor1.name),
                        MonitorID(MonitorType.PUSH, monitor2.name),
                    )
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.PUSH, monitor2.name),
                    )
                )

                delay(1000.milliseconds) // Make sure that the status page update time is after the creation time
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::name.name, "updated_monitor1")

                monitorClient.updateMonitor(monitor1.id, updateDto)
                val monitorInDb = monitorRepository.findById(monitor1.id, null).shouldNotBeNull()
                val statusPage1InDb = statusPageRepository.findById(statusPage1.id).shouldNotBeNull()
                val statusPage2InDb = statusPageRepository.findById(statusPage2.id).shouldNotBeNull()

                then("it should update the monitor and also update the monitor reference on the status pages") {
                    monitorInDb.name shouldBe "updated_monitor1"

                    statusPage1InDb.monitors.shouldContainExactly(
                        MonitorID(MonitorType.PUSH, "updated_monitor1"),
                        MonitorID(MonitorType.PUSH, monitor2.name),
                    )
                    statusPage1InDb.updatedAt shouldBeAfter statusPage1InDb.createdAt

                    statusPage2InDb.monitors.shouldContainExactly(
                        MonitorID(MonitorType.PUSH, monitor2.name),
                    )
                    statusPage2InDb.updatedAt shouldBe statusPage2InDb.createdAt // Not updated
                }
            }

            `when`("it is called to update a monitor's name that is NOT present on a non-writable status page") {

                val monitor1 = createPushMonitor(
                    monitorRepository,
                    monitorName = "monitor1",
                )
                val monitor2 = createPushMonitor(
                    monitorRepository,
                    monitorName = "monitor2",
                )
                createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.PUSH, monitor2.name),
                    )
                )

                appConfig.disableStatusPageExternalWrite()

                delay(1000.milliseconds) // Make sure that the status page update time is after the creation time
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::name.name, "updated_monitor1")

                monitorClient.updateMonitor(monitor1.id, updateDto)
                val monitorInDb = monitorRepository.findById(monitor1.id, null).shouldNotBeNull()

                then("it should update the monitor") {
                    monitorInDb.name shouldBe "updated_monitor1"
                    appConfig.enableStatusPageExternalWrite()
                }
            }

            `when`("it is called to update a monitor's name that is present on a non-writable a status page") {

                val createdMonitor = createPushMonitor(
                    monitorRepository,
                    monitorName = "monitor1",
                )
                createStatusPage(
                    dslContext,
                    public = false,
                    monitors = listOf(
                        MonitorID(MonitorType.PUSH, createdMonitor.name),
                    )
                )
                appConfig.disableStatusPageExternalWrite()
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::name.name, "updated_monitor1")

                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(createdMonitor.id, updateDto)
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should not let the update happen and return a 400") {

                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    with(ex.response.getBodyAs<ServiceError>().shouldNotBeNull()) {
                        message shouldContain "The monitor's name cannot be changed, because it's already " +
                            "referenced in the YAML file by a status page."
                        errorCode shouldBe ApiErrorCode.MONITOR_NAME_CANNOT_BE_CHANGED
                    }
                    monitorInDb.name shouldBe createdMonitor.name
                    appConfig.enableStatusPageExternalWrite()
                }
            }

            `when`("it is called to update the display name of a monitor on a non-writable status page") {
                val monitor = createPushMonitor(monitorRepository, monitorName = "monitor1")
                createStatusPage(
                    dslContext,
                    public = false,
                    monitors = listOf(MonitorID(MonitorType.PUSH, monitor.name))
                )
                appConfig.disableStatusPageExternalWrite()
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::displayName.name, "Renamed monitor")

                val updated = monitorClient.updateMonitor(monitor.id, updateDto)

                then("it should let the update happen, because the status page references only the name") {
                    updated.displayName shouldBe "Renamed monitor"
                    updated.name shouldBe monitor.name
                    appConfig.enableStatusPageExternalWrite()
                }
            }

            `when`("it is called with a blank name") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::name.name, "\n")
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Validation failed: name: Monitor name must not be blank"
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with an empty client secret") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::clientSecret.name, "".repeat(36))
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Validation failed: clientSecret: Client secret must not be blank"
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with a blank client secret") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::clientSecret.name, " ".repeat(36))
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Validation failed: clientSecret: Client secret must not be blank"
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with a short client secret") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::clientSecret.name, "a".repeat(35))
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Validation failed: clientSecret: Client secret must be at least 36 characters long"
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with a null on a property that is non-nullable") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .putNull(PushMonitorUpdateDto::enabled.name)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }

                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain "Validation failed: enabled: must not be null"
                    monitorInDb.name shouldBe createdMonitor.name

                    // No update event should be dispatched
                    subscriber.assertNoValues()
                }
            }

            `when`("it is called with a too short heartbeat interval") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::heartbeatInterval.name, 9)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Validation failed: heartbeatInterval: Heartbeat interval must be at least 10 seconds"
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with a too low failure threshold") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                    failureCountThreshold = 2,
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::failureCountThreshold.name, 0)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Validation failed: failureCountThreshold"
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with a non-existing monitor ID") {
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::enabled.name, false)
                val updateRequest = HttpRequest.PATCH("/api/v2/push-monitors/123232", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }

                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("it is called with an invalid integration name") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        PushMonitorUpdateDto::integrations.name,
                        mapper.createArrayNode().add("invalid-integration")
                    )
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain "Invalid JSON"
                    monitorInDb.integrations shouldContainExactlyInAnyOrder createdMonitor.integrations.toTypedArray()
                }
            }

            `when`("it is called with a non-existing integration") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        PushMonitorUpdateDto::integrations.name,
                        mapper.createArrayNode().add("email:non-existing-integration")
                    )
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        "Non-existing integration ID found: email:non-existing-integration."
                    monitorInDb.integrations shouldContainExactlyInAnyOrder createdMonitor.integrations.toTypedArray()
                }
            }
            `when`("it is called to update a non-updatable field") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put("createdAt", "2023-01-01T00:00:00Z")
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val response = client.exchange(updateRequest).awaitFirst()
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should not update the field and return a 200") {
                    response.status shouldBe HttpStatus.OK
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                }
            }

            `when`("it is called with a negative grace period") {
                val createDto = PushMonitorCreateDto(
                    name = "test_monitor",
                    heartbeatInterval = 10,
                    gracePeriod = 0,
                    clientSecret = randomClientSecret(),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(PushMonitorUpdateDto::gracePeriod.name, -1)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/push-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        MonitorValidationMessages.GRACE_PERIOD_POSITIVE_OR_ZERO
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }
        }

        given("MonitorController's getUptimeEvents() endpoint") {
            `when`("there is a monitor with the given ID in the database with uptime events") {
                val monitor = createPushMonitor(monitorRepository)
                val anotherMonitor =
                    createPushMonitor(monitorRepository, monitorName = "another_monitor")
                val now = getCurrentTimestamp()
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now.minusDays(1),
                    status = UptimeStatus.DOWN,
                    endedAt = now
                )
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = anotherMonitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null
                )

                then("it should return its uptime events") {
                    val response = monitorClient.getUptimeEvents(monitorId = monitor.id)
                    response shouldHaveSize 2
                    response.forAll { it.id shouldBeGreaterThan 0 }
                    response.forOne { it.status shouldBe UptimeStatus.UP }
                    response.forOne { it.status shouldBe UptimeStatus.DOWN }
                }
            }

            `when`("there is a monitor with the given ID in the database without uptime events") {
                val monitor = createPushMonitor(monitorRepository)

                then("it should return an empty list") {
                    val response = monitorClient.getUptimeEvents(monitorId = monitor.id)
                    response shouldHaveSize 0
                }
            }

            `when`("there is no monitor with the given ID in the database") {
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/push-monitors/1232132432/uptime-events").awaitFirst()
                }
                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("the getMonitoringStats() endpoint") {

            val monitoringStatsDtoStub = PushMonitoringStatsDto(
                actual = PushMonitoringStatsDto.ActualMonitoringStats(
                    uptimeStats = ActualUptimeStats(
                        total = 10000,
                        down = 8185,
                        up = 3535,
                        paused = 7157,
                        inProgress = 6139,
                        inMaintenance = 2914,
                        lastIncident = getCurrentTimestamp()
                    ),
                ),
                history = PushMonitoringStatsDto.HistoricalMonitoringStats(
                    uptimeStats = HistoricalUptimeStatsDto(
                        incidents = 7630,
                        affectedMonitors = 8313,
                        uptimeRatio = 0.12343784,
                        totalDowntimeSeconds = 123456789L,
                        period = Duration.ofDays(7).toString(),
                    )
                )
            )

            `when`("it's called without an explicit period") {

                val statCalculatorMock = getMock(statCalculator)
                every { statCalculatorMock.calculateOverallPushStats(any()) } returns monitoringStatsDtoStub

                val response = monitorClient.getMonitoringStats(period = null)

                then("it should delegate to the StatCalculator with the default period and return the stats") {
                    response.shouldNotBeNull()

                    verify(exactly = 1) { statCalculatorMock.calculateOverallPushStats(Duration.ofHours(168)) }
                }
            }

            `when`("it's called with an explicit period") {

                val statCalculatorMock = getMock(statCalculator)
                every { statCalculatorMock.calculateOverallPushStats(any()) } returns monitoringStatsDtoStub

                val response = monitorClient.getMonitoringStats(period = Duration.ofDays(1))

                then("it should delegate to the StatCalculator with the default period and return the stats") {
                    response.shouldNotBeNull()

                    verify(exactly = 1) { statCalculatorMock.calculateOverallPushStats(Duration.ofDays(1)) }
                }
            }
        }
    
        given("the display name of a PUSH monitor") {
            fun createWithDisplayName(displayName: String?, monitorName: String = randomClientSecret()) =
                monitorClient.createMonitor(
                    PushMonitorCreateDto(
                        name = monitorName,
                        heartbeatInterval = 12,
                        gracePeriod = 10,
                        clientSecret = randomClientSecret(),
                        displayName = displayName,
                    )
                )

            `when`("it is set on creation") {
                val created = createWithDisplayName("Payments API")

                then("it should be returned and persisted next to the unique name") {
                    created.displayName shouldBe "Payments API"
                    monitorClient.getMonitorDetails(created.id).displayName shouldBe "Payments API"
                    monitorRepository.findById(created.id, null).shouldNotBeNull().displayName shouldBe "Payments API"
                }
            }

            `when`("several monitors have the same display name") {
                val first = createWithDisplayName("Shared label")
                val second = createWithDisplayName("Shared label")

                then("it should be accepted, as only the name has to be unique") {
                    first.displayName shouldBe "Shared label"
                    second.displayName shouldBe "Shared label"
                }
            }

            `when`("it is blank or padded on creation") {
                val blank = createWithDisplayName("   ")
                val padded = createWithDisplayName("  Payments API  ")

                then("a blank one should be persisted as null and a padded one trimmed") {
                    blank.displayName.shouldBeNull()
                    padded.displayName shouldBe "Payments API"
                }
            }

            `when`("it is changed on update") {
                val monitor = createPushMonitor(monitorRepository, displayName = "Old label")
                val updateNode = mapper.createObjectNode().put("displayName", "  New label  ")
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("it should be trimmed, and the name should stay intact") {
                    updated.displayName shouldBe "New label"
                    updated.name shouldBe monitor.name
                }
            }

            `when`("it is blank on update") {
                val monitor = createPushMonitor(monitorRepository, displayName = "Old label")
                val updateNode = mapper.createObjectNode().put("displayName", "   ")
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("it should be cleared") {
                    updated.displayName.shouldBeNull()
                }
            }

            `when`("it is explicitly set to null on update") {
                val monitor = createPushMonitor(monitorRepository, displayName = "Old label")
                val updated = monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().putNull("displayName"))

                then("it should be cleared") {
                    updated.displayName.shouldBeNull()
                }
            }

            `when`("it is not part of the update") {
                val monitor = createPushMonitor(monitorRepository, displayName = "Kept label")
                val updated = monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("enabled", false))

                then("it should be kept") {
                    updated.displayName shouldBe "Kept label"
                }
            }
        }

        given("the meta values of a PUSH monitor") {
            fun storedMetaValues(monitorId: Long) =
                monitorRepository.findById(monitorId, null).shouldNotBeNull().metaValuesAsMap()

            fun createDto(metaValues: Map<String, String>, monitorName: String = randomClientSecret()) =
                PushMonitorCreateDto(
                    name = monitorName,
                    heartbeatInterval = 12,
                    gracePeriod = 10,
                    clientSecret = randomClientSecret(),
                    metaValues = metaValues,
                )

            `when`("they are set on creation") {
                val metaValues = mapOf("env" to "production", "customerId" to "acme", "empty" to "")
                val created = monitorClient.createMonitor(createDto(metaValues))

                then("they should be returned and persisted as they are") {
                    created.metaValues shouldContainExactly metaValues
                    monitorClient.getMonitorDetails(created.id).metaValues shouldContainExactly metaValues
                    storedMetaValues(created.id) shouldContainExactly metaValues
                }
            }

            `when`("they are absent on creation") {
                val body = mapper.valueToTree<ObjectNode>(createDto(emptyMap())).apply { remove("metaValues") }
                val created = client.exchange(
                    HttpRequest.POST("/api/v2/push-monitors", body),
                    PushMonitorDto::class.java
                ).awaitFirst().body().shouldNotBeNull()

                then("the monitor should be created without meta values") {
                    created.metaValues.shouldBeEmpty()
                }
            }

            `when`("a key is not a valid identifier on creation") {
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.createMonitor(createDto(mapOf("not-an-identifier" to "value")))
                }

                then("it should return a 400") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain ValidationMessages.VALID_META_VALUES
                }
            }

            `when`("a value is null on creation") {
                val body = mapper.valueToTree<ObjectNode>(createDto(emptyMap())).apply {
                    putObject("metaValues").putNull("env")
                }
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(HttpRequest.POST("/api/v2/push-monitors", body)).awaitFirst()
                }

                then("it should be rejected already when the request body is read") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                }
            }

            `when`("they are changed on update") {
                val monitor = createPushMonitor(monitorRepository, metaValues = mapOf("env" to "staging", "old" to "x"))
                val updateNode = mapper.createObjectNode().apply { putObject("metaValues").put("env", "production") }
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("the whole map should be replaced") {
                    updated.metaValues shouldContainExactly mapOf("env" to "production")
                    storedMetaValues(monitor.id) shouldContainExactly mapOf("env" to "production")
                }
            }

            `when`("they are not part of the update") {
                val monitor = createPushMonitor(monitorRepository, metaValues = mapOf("env" to "staging"))
                val updated = monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("enabled", false))

                then("they should be kept") {
                    updated.metaValues shouldContainExactly mapOf("env" to "staging")
                }
            }

            `when`("they are explicitly set to null on update") {
                val monitor = createPushMonitor(monitorRepository, metaValues = mapOf("env" to "staging"))
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().putNull("metaValues"))
                }

                then("it should return a 400, and they should be kept") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    storedMetaValues(monitor.id) shouldContainExactly mapOf("env" to "staging")
                }
            }

            `when`("a value is null on update") {
                val monitor = createPushMonitor(monitorRepository, metaValues = mapOf("env" to "staging"))
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().apply {
                        putObject("metaValues").putNull("env")
                    })
                }

                then("it should return a 400, and they should be kept") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    storedMetaValues(monitor.id) shouldContainExactly mapOf("env" to "staging")
                }
            }

            `when`("a value is a number or a boolean on update") {
                val monitor = createPushMonitor(monitorRepository)
                val updateNode = mapper.createObjectNode().apply {
                    putObject("metaValues").put("port", 8080).put("flag", true)
                }
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("they should be stored as strings, like on creation") {
                    val expected = mapOf("port" to "8080", "flag" to "true")
                    updated.metaValues shouldContainExactly expected
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull().metaValues shouldBe
                        expected.toJsonNode()
                }
            }

            `when`("a value contains a line break on update") {
                val monitor = createPushMonitor(monitorRepository)
                val updateNode = mapper.createObjectNode().apply {
                    putObject("metaValues").put("env", "production\r\nX-Injected: 1")
                }
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(monitor.id, updateNode)
                }

                then("it should return a 400") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain ValidationMessages.VALID_META_VALUES
                }
            }
        }

        given("the category of a PUSH monitor") {
            fun createWithCategory(category: String?, monitorName: String = randomClientSecret()) =
                monitorClient.createMonitor(
                    PushMonitorCreateDto(
                        name = monitorName,
                        heartbeatInterval = 12,
                        gracePeriod = 10,
                        clientSecret = randomClientSecret(),
                        category = category,
                    )
                )

            `when`("it is too long on creation") {
                val ex = shouldThrow<HttpClientResponseException> { createWithCategory("a".repeat(101)) }

                then("it should return a 400 with the interpolated maximum in its message") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "Monitor category must be at most 100 characters long"
                }
            }

            `when`("it is exactly as long as the maximum") {
                val created = createWithCategory("a".repeat(100))

                then("it should be accepted") {
                    created.category shouldBe "a".repeat(100)
                }
            }

            `when`("it is blank or padded on creation") {
                val blank = createWithCategory("   ")
                val padded = createWithCategory("  Core services  ")

                then("a blank one should be persisted as null and a padded one trimmed") {
                    monitorRepository.findById(blank.id, null).shouldNotBeNull().category.shouldBeNull()
                    monitorRepository.findById(padded.id, null).shouldNotBeNull().category shouldBe "Core services"
                }
            }

            `when`("it is too long on update") {
                val monitor = createPushMonitor(monitorRepository, category = "Old category")
                val updateNode = mapper.createObjectNode().put("category", "a".repeat(101))
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(monitor.id, updateNode)
                }

                then("it should return a 400 and leave the monitor untouched") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "Monitor category must be at most 100 characters long"
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull().category shouldBe "Old category"
                }
            }

            `when`("it is blank or padded on update") {
                val blanked = createPushMonitor(monitorRepository, category = "Old category")
                val padded = createPushMonitor(monitorRepository, category = "Old category")
                monitorClient.updateMonitor(blanked.id, mapper.createObjectNode().put("category", "   "))
                monitorClient.updateMonitor(padded.id, mapper.createObjectNode().put("category", "  Payments  "))

                then("a blank one should be cleared and a padded one trimmed") {
                    monitorRepository.findById(blanked.id, null).shouldNotBeNull().category.shouldBeNull()
                    monitorRepository.findById(padded.id, null).shouldNotBeNull().category shouldBe "Payments"
                }
            }

            `when`("it is explicitly set to null on update") {
                val monitor = createPushMonitor(monitorRepository, category = "Old category")
                monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().putNull("category"))

                then("it should be cleared") {
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull().category.shouldBeNull()
                }
            }

            `when`("ignoreConnectivityCheck is set to true when creating a monitor") {
                val monitorName = randomClientSecret()
                val createDto = PushMonitorCreateDto(
                    name = monitorName,
                    heartbeatInterval = 60,
                    clientSecret = randomClientSecret(),
                    ignoreConnectivityCheck = true,
                )

                val response = client.exchange(
                    HttpRequest.POST("/api/v2/push-monitors/", createDto).header("X-Api-Key", "test"),
                    String::class.java
                ).awaitFirst()

                then("it should create the monitor with ignoreConnectivityCheck=true and return 201") {
                    response.status shouldBe HttpStatus.CREATED
                    monitorRepository.findByName(monitorName).shouldNotBeNull()
                        .ignoreConnectivityCheck shouldBe true
                }
            }

            `when`("ignoreConnectivityCheck is updated") {
                val monitor = createPushMonitor(monitorRepository)
                monitor.ignoreConnectivityCheck shouldBe false
                val updateNode = mapper.createObjectNode().put("ignoreConnectivityCheck", true)

                val response = client.exchange(
                    HttpRequest.PATCH("/api/v2/push-monitors/${monitor.id}", updateNode).header("X-Api-Key", "test"),
                    String::class.java
                ).awaitFirst()

                then("it should persist the new value and return 200") {
                    response.status shouldBe HttpStatus.OK
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull()
                        .ignoreConnectivityCheck shouldBe true
                }

                then("the details projection should expose the new value too") {
                    monitorRepository.getMonitorWithDetails(monitor.id).shouldNotBeNull()
                        .ignoreConnectivityCheck shouldBe true
                }
            }

            `when`("monitors are created with and without heartbeatHistoryEnabled") {
                val withHistory = PushMonitorCreateDto(
                    name = randomClientSecret(),
                    heartbeatInterval = 60,
                    clientSecret = randomClientSecret(),
                    heartbeatHistoryEnabled = true,
                )
                val withoutHistory = mapper.createObjectNode()
                    .put("name", randomClientSecret())
                    .put("heartbeatInterval", 60)
                    .put("clientSecret", randomClientSecret())

                val responses = listOf(withHistory, withoutHistory).map { body ->
                    client.exchange(
                        HttpRequest.POST("/api/v2/push-monitors/", body).header("X-Api-Key", "test"),
                        PushMonitorDto::class.java
                    ).awaitFirst()
                }

                then("the history should be enabled only where it was asked for, and disabled by default") {
                    responses.map { it.status } shouldBe listOf(HttpStatus.CREATED, HttpStatus.CREATED)
                    responses.map { it.body().shouldNotBeNull().heartbeatHistoryEnabled } shouldBe listOf(true, false)
                    monitorRepository.findByName(withHistory.name).shouldNotBeNull()
                        .heartbeatHistoryEnabled shouldBe true
                }
            }

            `when`("disabled monitors are created with and without heartbeatHistoryEnabled") {
                suspend fun create(enabled: Boolean, historyEnabled: Boolean) = client.exchange(
                    HttpRequest.POST(
                        "/api/v2/push-monitors/",
                        mapper.createObjectNode()
                            .put("name", randomClientSecret())
                            .put("heartbeatInterval", 60)
                            .put("clientSecret", randomClientSecret())
                            .put("enabled", enabled)
                            .put("heartbeatHistoryEnabled", historyEnabled),
                    ).header("X-Api-Key", "test"),
                    PushMonitorDto::class.java
                ).awaitFirst().body().shouldNotBeNull()

                val pausedWithHistory = create(enabled = false, historyEnabled = true)
                val pausedWithoutHistory = create(enabled = false, historyEnabled = false)
                val enabledWithHistory = create(enabled = true, historyEnabled = true)

                then("only the disabled one with a history should start with a pause") {
                    fun typesOf(monitorId: Long) = dslContext
                        .select(PUSH_HEARTBEAT_LOG.TYPE)
                        .from(PUSH_HEARTBEAT_LOG)
                        .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
                        .fetch(PUSH_HEARTBEAT_LOG.TYPE)

                    typesOf(pausedWithHistory.id) shouldContainExactly listOf(PushHeartbeatType.PAUSED)
                    typesOf(pausedWithoutHistory.id) shouldBe emptyList()
                    typesOf(enabledWithHistory.id) shouldBe emptyList()
                }
            }

            `when`("heartbeatHistoryEnabled is switched on") {
                val monitor = createPushMonitor(monitorRepository)
                val updateNode = mapper.createObjectNode().put("heartbeatHistoryEnabled", true)

                val response = client.exchange(
                    HttpRequest.PATCH("/api/v2/push-monitors/${monitor.id}", updateNode).header("X-Api-Key", "test"),
                    String::class.java
                ).awaitFirst()

                then("it should persist the new value and expose it in the details too") {
                    response.status shouldBe HttpStatus.OK
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull()
                        .heartbeatHistoryEnabled shouldBe true
                    monitorRepository.getMonitorWithDetails(monitor.id).shouldNotBeNull()
                        .heartbeatHistoryEnabled shouldBe true
                }
            }

            `when`("heartbeatHistoryEnabled is switched off on a monitor with a recorded history") {
                val monitor = createPushMonitor(monitorRepository, heartbeatHistoryEnabled = true)
                val otherMonitor = createPushMonitor(monitorRepository, heartbeatHistoryEnabled = true)
                createPushHeartbeatLogRecord(dslContext, monitor.id)
                createPushHeartbeatLogRecord(dslContext, otherMonitor.id)

                monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("heartbeatHistoryEnabled", false))
                monitorClient.updateMonitor(otherMonitor.id, mapper.createObjectNode().put("enabled", false))

                then("it should delete the history of that monitor only") {
                    fun historySizeOf(monitorId: Long) =
                        dslContext.fetchCount(PUSH_HEARTBEAT_LOG, PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))

                    historySizeOf(monitor.id) shouldBe 0
                    // Its heartbeat, and that it was paused
                    historySizeOf(otherMonitor.id) shouldBe 2
                }
            }

            `when`("monitors with or without a heartbeat history are enabled again, or updated otherwise") {
                fun disabledMonitor(historyEnabled: Boolean) =
                    createPushMonitor(monitorRepository, enabled = false, heartbeatHistoryEnabled = historyEnabled)
                        .also { createPushHeartbeatLogRecord(dslContext, it.id) }

                val resumed = disabledMonitor(historyEnabled = true)
                val withoutHistory = disabledMonitor(historyEnabled = false)
                val historyTurnedOff = disabledMonitor(historyEnabled = true)
                val historyTurnedOn = disabledMonitor(historyEnabled = false)
                val stillDisabled = disabledMonitor(historyEnabled = true)
                val alreadyEnabled = createPushMonitor(monitorRepository, heartbeatHistoryEnabled = true)

                monitorClient.updateMonitor(resumed.id, mapper.createObjectNode().put("enabled", true))
                monitorClient.updateMonitor(withoutHistory.id, mapper.createObjectNode().put("enabled", true))
                monitorClient.updateMonitor(
                    historyTurnedOff.id,
                    mapper.createObjectNode().put("enabled", true).put("heartbeatHistoryEnabled", false),
                )
                monitorClient.updateMonitor(
                    historyTurnedOn.id,
                    mapper.createObjectNode().put("enabled", true).put("heartbeatHistoryEnabled", true),
                )
                monitorClient.updateMonitor(stillDisabled.id, mapper.createObjectNode().put("gracePeriod", 10))
                monitorClient.updateMonitor(alreadyEnabled.id, mapper.createObjectNode().put("enabled", true))

                then("only the re-enabled monitor that keeps its history should record that it was resumed") {
                    fun typesOf(monitorId: Long) = dslContext
                        .select(PUSH_HEARTBEAT_LOG.TYPE)
                        .from(PUSH_HEARTBEAT_LOG)
                        .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
                        .orderBy(PUSH_HEARTBEAT_LOG.ID)
                        .fetch(PUSH_HEARTBEAT_LOG.TYPE)

                    typesOf(resumed.id) shouldContainExactly
                        listOf(PushHeartbeatType.HEARTBEAT, PushHeartbeatType.RESUMED)
                    // A history that is just turned on has no gap to cut yet
                    listOf(withoutHistory, historyTurnedOn, stillDisabled).forAll {
                        typesOf(it.id) shouldContainExactly listOf(PushHeartbeatType.HEARTBEAT)
                    }
                    typesOf(historyTurnedOff.id) shouldBe emptyList()
                    typesOf(alreadyEnabled.id) shouldBe emptyList()
                }
            }

            `when`("monitors are disabled, or their heartbeat history is turned on while they are disabled") {
                fun monitorWithHeartbeat(enabled: Boolean, historyEnabled: Boolean) =
                    createPushMonitor(monitorRepository, enabled = enabled, heartbeatHistoryEnabled = historyEnabled)
                        .also { createPushHeartbeatLogRecord(dslContext, it.id) }

                val paused = monitorWithHeartbeat(enabled = true, historyEnabled = true)
                val historyOnWhileDisabled = monitorWithHeartbeat(enabled = false, historyEnabled = false)
                val disabledWithHistoryOn = monitorWithHeartbeat(enabled = true, historyEnabled = false)
                val disabledWithoutHistory = monitorWithHeartbeat(enabled = true, historyEnabled = false)
                val disabledWithHistoryOff = monitorWithHeartbeat(enabled = true, historyEnabled = true)

                monitorClient.updateMonitor(paused.id, mapper.createObjectNode().put("enabled", false))
                monitorClient.updateMonitor(
                    historyOnWhileDisabled.id,
                    mapper.createObjectNode().put("heartbeatHistoryEnabled", true),
                )
                monitorClient.updateMonitor(
                    disabledWithHistoryOn.id,
                    mapper.createObjectNode().put("enabled", false).put("heartbeatHistoryEnabled", true),
                )
                monitorClient.updateMonitor(disabledWithoutHistory.id, mapper.createObjectNode().put("enabled", false))
                monitorClient.updateMonitor(
                    disabledWithHistoryOff.id,
                    mapper.createObjectNode().put("enabled", false).put("heartbeatHistoryEnabled", false),
                )

                then("the monitors that are paused with their history on should record it, the others not") {
                    fun typesOf(monitorId: Long) = dslContext
                        .select(PUSH_HEARTBEAT_LOG.TYPE)
                        .from(PUSH_HEARTBEAT_LOG)
                        .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
                        .orderBy(PUSH_HEARTBEAT_LOG.ID)
                        .fetch(PUSH_HEARTBEAT_LOG.TYPE)

                    listOf(paused, historyOnWhileDisabled, disabledWithHistoryOn).forAll { pausedMonitor ->
                        typesOf(pausedMonitor.id) shouldContainExactly
                            listOf(PushHeartbeatType.HEARTBEAT, PushHeartbeatType.PAUSED)
                    }
                    typesOf(disabledWithoutHistory.id) shouldContainExactly listOf(PushHeartbeatType.HEARTBEAT)
                    typesOf(disabledWithHistoryOff.id) shouldBe emptyList()
                }
            }

            `when`("it is not part of the update at all") {
                val monitor = createPushMonitor(monitorRepository, category = "Old category")
                monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("enabled", false))

                then("it should be left untouched") {
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull().category shouldBe "Old category"
                }
            }
        }
}

    @MockBean(StatCalculator::class)
    fun mockStatCalculator() = mockk<StatCalculator>()
}
