package com.kuvaszuptime.kuvasz.controllers.monitor

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mocks.createIcmpMetricsLogRecord
import com.kuvaszuptime.kuvasz.mocks.createIcmpMonitor
import com.kuvaszuptime.kuvasz.mocks.createIcmpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.mocks.randomClientSecret
import com.kuvaszuptime.kuvasz.models.ApiErrorCode
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.models.dto.ValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorCreateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorUpdateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitoringStatsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.stats.ActualUptimeStats
import com.kuvaszuptime.kuvasz.models.dto.monitor.stats.HistoricalUptimeStatsDto
import com.kuvaszuptime.kuvasz.models.events.MonitorLifecycleEvent
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.monitor.NumericMonitorID
import com.kuvaszuptime.kuvasz.models.monitor.http.toJsonNode
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import com.kuvaszuptime.kuvasz.repositories.IcmpMetricsLogRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.StatusPageRepository
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.services.StatCalculator
import com.kuvaszuptime.kuvasz.services.check.icmp.IcmpCheckScheduler
import com.kuvaszuptime.kuvasz.services.check.icmp.PingExecutor
import com.kuvaszuptime.kuvasz.services.check.icmp.PingResult
import com.kuvaszuptime.kuvasz.testutils.forwardToSubscriber
import com.kuvaszuptime.kuvasz.util.getBodyAs
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.date.shouldBeAfter
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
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
class IcmpMonitorControllerTest(
    @param:Client("/") private val client: HttpClient,
    private val monitorClient: IcmpMonitorClient,
    private val monitorRepository: IcmpMonitorRepository,
    private val latencyLogRepository: IcmpMetricsLogRepository,
    private val checkScheduler: IcmpCheckScheduler,
    private val statCalculator: StatCalculator,
    private val eventDispatcher: EventDispatcher,
    private val statusPageRepository: StatusPageRepository,
    private val appConfig: AppConfig,
) : DatabaseBehaviorSpec() {

    private val mapper = jacksonObjectMapper()

    @MockBean(PingExecutor::class)
    fun pingExecutorMock(): PingExecutor = mockk {
        every { execute(any(), any(), any()) } returns PingResult(
            packetsSent = 3,
            packetsReceived = 3,
            packetLossPercentage = 0,
            avgLatencyMs = 10,
            rawOutput = "",
            isOutputRecognized = true,
        )
    }

    init {
        given("GET /api/v2/icmp-monitors/") {
            `when`("there are monitors in the database") {
                val monitor = createIcmpMonitor(monitorRepository)
                val now = getCurrentTimestamp()
                createIcmpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null,
                )

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    category = null,
                )

                then("it should return them with details") {
                    response shouldHaveSize 1
                    val item = response.first()
                    item.id shouldBe monitor.id
                    item.name shouldBe monitor.name
                    item.host shouldBe monitor.host
                    item.uptimeCheckInterval shouldBe monitor.uptimeCheckInterval
                    item.packetCount shouldBe monitor.packetCount
                    item.timeoutSeconds shouldBe monitor.timeoutSeconds
                    item.packetLossThreshold shouldBe monitor.packetLossThreshold
                    item.failureCountThreshold shouldBe monitor.failureCountThreshold
                    item.metricsHistoryEnabled shouldBe true
                    item.enabled shouldBe monitor.enabled
                    item.uptimeStatus shouldBe UptimeStatus.UP
                }
            }

            `when`("filtering by enabled=false") {
                createIcmpMonitor(monitorRepository, enabled = true)
                createIcmpMonitor(monitorRepository, enabled = false)

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = false,
                    uptimeStatus = null,
                    category = null,
                )

                then("only disabled monitors should be returned") {
                    response shouldHaveSize 1
                    response.first().enabled shouldBe false
                }
            }

            `when`("filtering by uptimeStatus=UP") {
                val upMonitor = createIcmpMonitor(monitorRepository)
                val downMonitor = createIcmpMonitor(monitorRepository)
                val now = getCurrentTimestamp()
                createIcmpUptimeEventRecord(
                    dslContext,
                    monitorId = upMonitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                createIcmpUptimeEventRecord(
                    dslContext,
                    monitorId = downMonitor.id,
                    startedAt = now,
                    status = UptimeStatus.DOWN,
                    endedAt = null
                )

                val response =
                    monitorClient.getMonitorsWithDetails(
                        enabled = null,
                        uptimeStatus = listOf(UptimeStatus.UP),
                        category = null,
                    )

                then("only UP monitors should be returned") {
                    response shouldHaveSize 1
                    response.first().id shouldBe upMonitor.id
                }
            }
            `when`("filtering by a category") {
                val payments = createIcmpMonitor(monitorRepository, monitorName = "pays", category = "Payments")
                createIcmpMonitor(monitorRepository, monitorName = "searches", category = "Search")
                createIcmpMonitor(monitorRepository, monitorName = "plain", category = null)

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
                createIcmpMonitor(monitorRepository, monitorName = "pays", category = "Payments")
                val plain = createIcmpMonitor(monitorRepository, monitorName = "plain", category = null)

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
                val enabledPayments = createIcmpMonitor(monitorRepository, monitorName = "pays", category = "Payments")
                createIcmpMonitor(monitorRepository, monitorName = "paused", category = "Payments", enabled = false)
                createIcmpMonitor(monitorRepository, monitorName = "searches", category = "Search")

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
                createIcmpMonitor(monitorRepository, monitorName = "pays", category = "Payments")

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    category = "Nobody uses me",
                )

                then("an empty list should be returned") {
                    response.shouldBeEmpty()
                }
            }
        }

        given("GET /api/v2/icmp-monitors/{id}") {
            `when`("the monitor exists") {
                val monitor = createIcmpMonitor(monitorRepository)
                createMaintenanceWindow(
                    dslContext,
                    name = "active-window",
                    enabled = true,
                    monitors = listOf(MonitorID(MonitorType.ICMP, monitor.name)),
                )

                val response = monitorClient.getMonitorDetails(monitor.id)

                then("it should return monitor details") {
                    response.id shouldBe monitor.id
                    response.name shouldBe monitor.name
                    response.host shouldBe monitor.host
                    response.uptimeStatus.shouldBeNull()
                    response.maintenanceWindows.map { it.name } shouldBe listOf("active-window")
                    response.maintenanceWindows.single().active shouldBe true
                    response.inMaintenance shouldBe true
                }
            }

            `when`("the monitor does not exist") {
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/icmp-monitors/999999").awaitFirst()
                }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("POST /api/v2/icmp-monitors/") {
            `when`("a valid monitor is created") {
                val monitorName = randomClientSecret()
                val createDto = IcmpMonitorCreateDto(
                    name = monitorName,
                    host = "127.0.0.1",
                    uptimeCheckInterval = 60,
                    packetCount = IcmpMonitorDefaults.PACKET_COUNT,
                    timeoutSeconds = IcmpMonitorDefaults.TIMEOUT_SECONDS,
                    packetLossThreshold = IcmpMonitorDefaults.PACKET_LOSS_THRESHOLD,
                    failureCountThreshold = IcmpMonitorDefaults.FAILURE_COUNT_THRESHOLD,
                    enabled = true,
                    integrations = null,
                )

                val response = client.exchange(
                    HttpRequest.POST("/api/v2/icmp-monitors/", createDto).header("X-Api-Key", "test"),
                    String::class.java
                ).awaitFirst()

                then("it should create the monitor and return 201") {
                    response.status shouldBe HttpStatus.CREATED
                    val createdMonitor = monitorRepository.findByName(monitorName)
                    createdMonitor.shouldNotBeNull()
                    createdMonitor.host shouldBe "127.0.0.1"
                    createdMonitor.uptimeCheckInterval shouldBe 60L
                }

                then("it should schedule checks for the monitor") {
                    val createdMonitor = monitorRepository.findByName(monitorName)
                    createdMonitor.shouldNotBeNull()
                    checkScheduler.getScheduledUptimeChecks().containsKey(createdMonitor.id) shouldBe true
                }
            }

            `when`("metricsHistoryEnabled is set to false when creating a monitor") {
                val monitorName = randomClientSecret()
                val createDto = IcmpMonitorCreateDto(
                    name = monitorName,
                    host = "127.0.0.1",
                    uptimeCheckInterval = 60,
                    packetCount = IcmpMonitorDefaults.PACKET_COUNT,
                    timeoutSeconds = IcmpMonitorDefaults.TIMEOUT_SECONDS,
                    packetLossThreshold = IcmpMonitorDefaults.PACKET_LOSS_THRESHOLD,
                    failureCountThreshold = IcmpMonitorDefaults.FAILURE_COUNT_THRESHOLD,
                    enabled = true,
                    integrations = null,
                    metricsHistoryEnabled = false,
                )

                val response = client.exchange(
                    HttpRequest.POST("/api/v2/icmp-monitors/", createDto).header("X-Api-Key", "test"),
                    String::class.java
                ).awaitFirst()

                then("it should create the monitor with metricsHistoryEnabled=false and return 201") {
                    response.status shouldBe HttpStatus.CREATED
                    val createdMonitor = monitorRepository.findByName(monitorName)
                    createdMonitor.shouldNotBeNull()
                    createdMonitor.metricsHistoryEnabled shouldBe false
                }
            }

            `when`("ignoreConnectivityCheck is set to true when creating a monitor") {
                val monitorName = randomClientSecret()
                val createDto = IcmpMonitorCreateDto(
                    name = monitorName,
                    host = "127.0.0.1",
                    uptimeCheckInterval = 60,
                    packetCount = IcmpMonitorDefaults.PACKET_COUNT,
                    timeoutSeconds = IcmpMonitorDefaults.TIMEOUT_SECONDS,
                    packetLossThreshold = IcmpMonitorDefaults.PACKET_LOSS_THRESHOLD,
                    failureCountThreshold = IcmpMonitorDefaults.FAILURE_COUNT_THRESHOLD,
                    enabled = true,
                    integrations = null,
                    ignoreConnectivityCheck = true,
                )

                val response = client.exchange(
                    HttpRequest.POST("/api/v2/icmp-monitors/", createDto).header("X-Api-Key", "test"),
                    String::class.java
                ).awaitFirst()

                then("it should create the monitor with ignoreConnectivityCheck=true and return 201") {
                    response.status shouldBe HttpStatus.CREATED
                    val createdMonitor = monitorRepository.findByName(monitorName)
                    createdMonitor.shouldNotBeNull()
                    createdMonitor.ignoreConnectivityCheck shouldBe true
                }
            }

            `when`("ignoreConnectivityCheck is updated") {
                val monitor = createIcmpMonitor(monitorRepository)
                monitor.ignoreConnectivityCheck shouldBe false
                val updateNode = mapper.createObjectNode().put("ignoreConnectivityCheck", true)

                val response = client.exchange(
                    HttpRequest.PATCH("/api/v2/icmp-monitors/${monitor.id}", updateNode).header("X-Api-Key", "test"),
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

            `when`("validation fails - blank host") {
                val request = HttpRequest.POST(
                    "/api/v2/icmp-monitors/",
                    mapOf(
                        "name" to "test",
                        "host" to " ",
                        "uptimeCheckInterval" to 60,
                        "packetCount" to 3,
                        "timeoutSeconds" to 5,
                        "packetLossThreshold" to 100,
                        "failureCountThreshold" to 1
                    )
                ).header("X-Api-Key", "test")

                val ex = io.kotest.assertions.throwables.shouldThrow<HttpClientResponseException> {
                    client.exchange(request, String::class.java).awaitFirst()
                }

                then("it should return 400") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                }
            }

            `when`("validation fails - packetCount out of range") {
                val request = HttpRequest.POST(
                    "/api/v2/icmp-monitors/",
                    mapOf(
                        "name" to "test",
                        "host" to "127.0.0.1",
                        "uptimeCheckInterval" to 60,
                        "packetCount" to 20,
                        "timeoutSeconds" to 5,
                        "packetLossThreshold" to 100,
                        "failureCountThreshold" to 1
                    )
                ).header("X-Api-Key", "test")

                val ex = io.kotest.assertions.throwables.shouldThrow<HttpClientResponseException> {
                    client.exchange(request, String::class.java).awaitFirst()
                }

                then("it should return 400") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                }
            }
        }

        given("PATCH /api/v2/icmp-monitors/{id}") {
            `when`("a monitor is updated") {
                val monitor = createIcmpMonitor(monitorRepository, host = "1.1.1.1", category = "Old category")

                val updateNode = mapper.createObjectNode()
                    .put("host", "8.8.8.8")
                    .put("category", "New category")
                val updatedMonitor = monitorClient.updateMonitor(monitor.id, updateNode)

                then("it should update the monitor") {
                    updatedMonitor.host shouldBe "8.8.8.8"
                    updatedMonitor.category shouldBe "New category"
                }

                then("it should reschedule checks") {
                    checkScheduler.getScheduledUptimeChecks().containsKey(monitor.id) shouldBe true
                }
            }

            `when`("metricsHistoryEnabled is updated to false and there are existing metrics logs") {
                val monitor = createIcmpMonitor(monitorRepository, metricsHistoryEnabled = true)
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    latencyMs = 100,
                    packetLossPercentage = 0
                )
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    latencyMs = 200,
                    packetLossPercentage = 5
                )
                latencyLogRepository.fetchLatestByMonitorId(monitor.id).shouldNotBeNull()

                val updateNode = mapper.createObjectNode().put("metricsHistoryEnabled", false)
                monitorClient.updateMonitor(monitor.id, updateNode)

                then("it should update the monitor and remove existing metrics log records") {
                    val monitorInDb = monitorRepository.findById(monitor.id, null).shouldNotBeNull()
                    monitorInDb.metricsHistoryEnabled shouldBe false
                    latencyLogRepository.fetchLatestByMonitorId(monitor.id).shouldBeEmpty()
                }
            }

            `when`("the monitor does not exist") {
                val updateNode = mapper.createObjectNode().put("host", "8.8.8.8")
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(
                        HttpRequest.PATCH("/api/v2/icmp-monitors/999999", updateNode)
                    ).awaitFirst()
                }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("it is called to update a monitor's name that is also present on a status page - writable") {
                val monitor1 = createIcmpMonitor(monitorRepository, monitorName = "monitor1")
                val monitor2 = createIcmpMonitor(monitorRepository, monitorName = "monitor2")
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.ICMP, monitor1.name),
                        MonitorID(MonitorType.ICMP, monitor2.name),
                    )
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.ICMP, monitor2.name))
                )

                delay(1000.milliseconds)
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(IcmpMonitorUpdateDto::name.name, "updated_monitor1")

                monitorClient.updateMonitor(monitor1.id, updateDto)
                val monitorInDb = monitorRepository.findById(monitor1.id, null).shouldNotBeNull()
                val statusPage1InDb = statusPageRepository.findById(statusPage1.id).shouldNotBeNull()
                val statusPage2InDb = statusPageRepository.findById(statusPage2.id).shouldNotBeNull()

                then("it should update the monitor and also update the monitor reference on the status pages") {
                    monitorInDb.name shouldBe "updated_monitor1"

                    statusPage1InDb.monitors.shouldContainExactly(
                        MonitorID(MonitorType.ICMP, "updated_monitor1"),
                        MonitorID(MonitorType.ICMP, monitor2.name),
                    )
                    statusPage1InDb.updatedAt shouldBeAfter statusPage1InDb.createdAt

                    statusPage2InDb.monitors.shouldContainExactly(
                        MonitorID(MonitorType.ICMP, monitor2.name),
                    )
                    statusPage2InDb.updatedAt shouldBe statusPage2InDb.createdAt
                }
            }

            `when`("it is called to update a monitor's name that is NOT present on a non-writable status page") {
                val monitor1 = createIcmpMonitor(monitorRepository, monitorName = "monitor1")
                val monitor2 = createIcmpMonitor(monitorRepository, monitorName = "monitor2")
                createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.ICMP, monitor2.name))
                )

                appConfig.disableStatusPageExternalWrite()

                delay(1000.milliseconds)
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(IcmpMonitorUpdateDto::name.name, "updated_monitor1")

                monitorClient.updateMonitor(monitor1.id, updateDto)
                val monitorInDb = monitorRepository.findById(monitor1.id, null).shouldNotBeNull()

                then("it should update the monitor") {
                    monitorInDb.name shouldBe "updated_monitor1"
                    appConfig.enableStatusPageExternalWrite()
                }
            }

            `when`("it is called to update a monitor's name that is present on a non-writable status page") {
                val monitor = createIcmpMonitor(monitorRepository, monitorName = "monitor1")
                createStatusPage(
                    dslContext,
                    public = false,
                    monitors = listOf(MonitorID(MonitorType.ICMP, monitor.name))
                )
                appConfig.disableStatusPageExternalWrite()
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(IcmpMonitorUpdateDto::name.name, "updated_monitor1")

                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(monitor.id, updateDto)
                }
                val monitorInDb = monitorRepository.findById(monitor.id, null).shouldNotBeNull()

                then("it should not let the update happen and return a 400") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    with(ex.response.getBodyAs<ServiceError>().shouldNotBeNull()) {
                        message shouldContain "The monitor's name cannot be changed, because it's already " +
                            "referenced in the YAML file by a status page."
                        errorCode shouldBe ApiErrorCode.MONITOR_NAME_CANNOT_BE_CHANGED
                    }
                    monitorInDb.name shouldBe monitor.name
                    appConfig.enableStatusPageExternalWrite()
                }
            }
        }

        given("DELETE /api/v2/icmp-monitors/{id}") {
            `when`("it is called to update the display name of a monitor on a non-writable status page") {
                val monitor = createIcmpMonitor(monitorRepository, monitorName = "monitor1")
                createStatusPage(
                    dslContext,
                    public = false,
                    monitors = listOf(MonitorID(MonitorType.ICMP, monitor.name))
                )
                appConfig.disableStatusPageExternalWrite()
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(IcmpMonitorUpdateDto::displayName.name, "Renamed monitor")

                val updated = monitorClient.updateMonitor(monitor.id, updateDto)

                then("it should let the update happen, because the status page references only the name") {
                    updated.displayName shouldBe "Renamed monitor"
                    updated.name shouldBe monitor.name
                    appConfig.enableStatusPageExternalWrite()
                }
            }

            `when`("the monitor exists") {
                val monitor = createIcmpMonitor(monitorRepository)

                monitorClient.deleteMonitor(monitor.id)

                then("it should delete the monitor") {
                    monitorRepository.findById(monitor.id, null).shouldBeNull()
                }

                then("it should remove scheduled checks") {
                    checkScheduler.getScheduledUptimeChecks().containsKey(monitor.id) shouldBe false
                }
            }

            `when`("the monitor does not exist") {
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(
                        HttpRequest.DELETE<String>("/api/v2/icmp-monitors/999999")
                    ).awaitFirst()
                }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("it is called with an existing monitor that belongs to more than one status page") {
                val monitor = createIcmpMonitor(monitorRepository, monitorName = "test_monitor")
                val anotherMonitor = createIcmpMonitor(monitorRepository, monitorName = "another_test_monitor")
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/icmp-monitors/${monitor.id}")
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.ICMP, monitor.name))
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.ICMP, monitor.name),
                        MonitorID(MonitorType.ICMP, anotherMonitor.name),
                    )
                )
                val statusPageWithoutDeletedMonitor = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.ICMP, anotherMonitor.name))
                )
                delay(1000.milliseconds)

                val response = client.exchange(deleteRequest).awaitFirst()
                val monitorInDb = monitorRepository.findById(monitor.id, null)

                then("it should delete the monitor from the status pages and also remove the checks of it") {
                    response.status shouldBe HttpStatus.NO_CONTENT
                    monitorInDb shouldBe null

                    checkScheduler.getScheduledUptimeChecks().containsKey(monitor.id) shouldBe false

                    val expectedEvent = subscriber.awaitCount(1).values().first()
                    expectedEvent.monitor shouldBe NumericMonitorID(MonitorType.ICMP, monitor.id)

                    val statusPage1InDb = statusPageRepository.findById(statusPage1.id).shouldNotBeNull()
                    statusPage1InDb.monitors.shouldBeEmpty()
                    statusPage1InDb.updatedAt shouldBeAfter statusPage1InDb.createdAt

                    val statusPage2InDb = statusPageRepository.findById(statusPage2.id).shouldNotBeNull()
                    statusPage2InDb.monitors.shouldContainExactly(
                        MonitorID(MonitorType.ICMP, anotherMonitor.name)
                    )
                    statusPage2InDb.updatedAt shouldBeAfter statusPage2InDb.createdAt

                    val statusPage3InDb = statusPageRepository.findById(statusPageWithoutDeletedMonitor.id)
                        .shouldNotBeNull()
                    statusPage3InDb.monitors.shouldContainExactly(statusPageWithoutDeletedMonitor.monitors)
                    statusPage3InDb.updatedAt shouldBe statusPage3InDb.createdAt
                }
            }

            `when`("it is called with an existing monitor that belongs to a non-writable status page") {
                val monitor = createIcmpMonitor(monitorRepository, monitorName = "test_monitor")
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/icmp-monitors/${monitor.id}")
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.ICMP, monitor.name))
                )
                delay(1000.milliseconds)
                appConfig.disableStatusPageExternalWrite()

                val ex = shouldThrow<HttpClientResponseException> { client.exchange(deleteRequest).awaitFirst() }
                val monitorInDb = monitorRepository.findById(monitor.id, null)

                then("it should reject the deletion and return a 400") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<ServiceError>()?.errorCode shouldBe ApiErrorCode.MONITOR_CANNOT_BE_DELETED
                    monitorInDb.shouldNotBeNull()

                    subscriber.assertNoValues()

                    val statusPage1InDb = statusPageRepository.findById(statusPage1.id).shouldNotBeNull()
                    statusPage1InDb.monitors shouldBe statusPage1.monitors
                    statusPage1InDb.updatedAt shouldBe statusPage1InDb.createdAt
                    appConfig.enableStatusPageExternalWrite()
                }
            }
        }

        given("GET /api/v2/icmp-monitors/{id}/uptime-events") {
            `when`("there are events for the monitor") {
                val monitor = createIcmpMonitor(monitorRepository)
                val now = getCurrentTimestamp()
                createIcmpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now.minusSeconds(60),
                    status = UptimeStatus.DOWN,
                    endedAt = now,
                )
                createIcmpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null,
                )

                val events = monitorClient.getUptimeEvents(monitor.id)

                then("it should return events in descending order") {
                    events shouldHaveSize 2
                    events.first().status shouldBe UptimeStatus.UP
                    events.last().status shouldBe UptimeStatus.DOWN
                }
            }
        }

        given("GET /api/v2/icmp-monitors/{id}/stats") {
            `when`("metrics log records are present") {
                val monitor = createIcmpMonitor(monitorRepository)
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    latencyMs = 100,
                    packetLossPercentage = 0
                )
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    latencyMs = 200,
                    packetLossPercentage = 10
                )
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    latencyMs = 150,
                    packetLossPercentage = 5
                )

                then("it should return the correct latency stats, packet loss stats and latency logs") {
                    val statCalculatorMock = getMock(statCalculator)
                    every {
                        statCalculatorMock.calculateHistoricalUptimeStats(
                            monitorType = MonitorType.ICMP,
                            period = Duration.ofDays(1),
                            monitorId = monitor.id,
                        )
                    } returns HistoricalUptimeStatsDto(
                        period = Duration.ofDays(1).toString(),
                        incidents = 0,
                        affectedMonitors = 0,
                        uptimeRatio = 1.0,
                        totalDowntimeSeconds = 0,
                    )

                    val stats = monitorClient.getMonitorStats(monitor.id, period = null)
                    stats.id shouldBe monitor.id
                    stats.metricsHistoryEnabled shouldBe true
                    stats.uptimeHistory.incidents shouldBe 0
                    stats.uptimeHistory.uptimeRatio shouldBe 1.0
                    stats.uptimeHistory.period shouldBe "PT24H"

                    stats.latencyStats shouldNotBeNull {
                        averageLatencyInMs shouldBe 150
                        minLatencyInMs shouldBe 100
                        maxLatencyInMs shouldBe 200
                        p90LatencyInMs.shouldNotBeNull()
                        p95LatencyInMs.shouldNotBeNull()
                        p99LatencyInMs.shouldNotBeNull()
                    }
                    stats.packetLossStats shouldNotBeNull {
                        averagePacketLossPercentage shouldBe 5
                        minPacketLossPercentage shouldBe 0
                        maxPacketLossPercentage shouldBe 10
                        p90PacketLossPercentage.shouldNotBeNull()
                        p95PacketLossPercentage.shouldNotBeNull()
                        p99PacketLossPercentage.shouldNotBeNull()
                    }
                    stats.metricsLogs shouldHaveSize 3
                    // Latency logs should be sorted by their creation in descending order
                    stats.metricsLogs[0].id shouldBeGreaterThan stats.metricsLogs[1].id
                }
            }

            `when`("metrics log records outside the period are excluded") {
                val monitor = createIcmpMonitor(monitorRepository)
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    latencyMs = 100,
                    packetLossPercentage = 0
                )
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    latencyMs = 300,
                    packetLossPercentage = 0
                )
                // This record is outside the 4-minute period
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    latencyMs = 600,
                    packetLossPercentage = 50,
                    createdAt = getCurrentTimestamp().minusMinutes(5),
                )

                then("only records within the period should be considered for latency and packet loss stats") {
                    val testPeriod = Duration.ofMinutes(4)
                    val statCalculatorMock = getMock(statCalculator)
                    every {
                        statCalculatorMock.calculateHistoricalUptimeStats(
                            monitorType = MonitorType.ICMP,
                            period = testPeriod,
                            monitorId = monitor.id,
                        )
                    } returns HistoricalUptimeStatsDto(
                        period = testPeriod.toString(),
                        incidents = 0,
                        affectedMonitors = 0,
                        uptimeRatio = 1.0,
                        totalDowntimeSeconds = 0,
                    )

                    val stats = monitorClient.getMonitorStats(monitor.id, period = testPeriod)
                    stats.metricsLogs shouldHaveSize 2
                    stats.latencyStats shouldNotBeNull {
                        averageLatencyInMs shouldBe 200
                        minLatencyInMs shouldBe 100
                        maxLatencyInMs shouldBe 300
                    }
                    stats.packetLossStats shouldNotBeNull {
                        averagePacketLossPercentage shouldBe 0
                        minPacketLossPercentage shouldBe 0
                        maxPacketLossPercentage shouldBe 0
                    }
                    stats.uptimeHistory.period shouldBe "PT4M"
                }
            }

            `when`("there are no metrics log records") {
                val monitor = createIcmpMonitor(monitorRepository)

                then("it should return null for latency and packet loss stats and an empty list for logs") {
                    val statCalculatorMock = getMock(statCalculator)
                    every {
                        statCalculatorMock.calculateHistoricalUptimeStats(
                            monitorType = MonitorType.ICMP,
                            period = Duration.ofDays(1),
                            monitorId = monitor.id,
                        )
                    } returns HistoricalUptimeStatsDto(
                        period = Duration.ofDays(1).toString(),
                        incidents = 0,
                        affectedMonitors = 0,
                        uptimeRatio = null,
                        totalDowntimeSeconds = 0,
                    )

                    val stats = monitorClient.getMonitorStats(monitor.id, period = null)
                    stats.id shouldBe monitor.id
                    stats.metricsHistoryEnabled shouldBe true
                    stats.latencyStats shouldBe null
                    stats.packetLossStats shouldBe null
                    stats.metricsLogs.shouldBeEmpty()
                }
            }

            `when`("metricsHistoryEnabled is false") {
                val monitor = createIcmpMonitor(monitorRepository, metricsHistoryEnabled = false)
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    latencyMs = 100,
                    packetLossPercentage = 0
                )

                then("it should return stats with metricsHistoryEnabled=false and no latency data") {
                    val statCalculatorMock = getMock(statCalculator)
                    every {
                        statCalculatorMock.calculateHistoricalUptimeStats(
                            monitorType = MonitorType.ICMP,
                            period = Duration.ofDays(1),
                            monitorId = monitor.id,
                        )
                    } returns HistoricalUptimeStatsDto(
                        period = Duration.ofDays(1).toString(),
                        incidents = 0,
                        affectedMonitors = 0,
                        uptimeRatio = null,
                        totalDowntimeSeconds = 0,
                    )

                    val stats = monitorClient.getMonitorStats(monitor.id, period = null)
                    stats.id shouldBe monitor.id
                    stats.metricsHistoryEnabled shouldBe false
                    stats.latencyStats shouldBe null
                    stats.packetLossStats shouldBe null
                    stats.metricsLogs.shouldBeEmpty()
                }
            }

            `when`("the monitor does not exist") {
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/icmp-monitors/999999/stats").awaitFirst()
                }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("GET /api/v2/icmp-monitors/monitoring-stats") {

            val monitoringStatsDtoStub = IcmpMonitoringStatsDto(
                actual = IcmpMonitoringStatsDto.ActualMonitoringStats(
                    uptimeStats = ActualUptimeStats(
                        total = 10000,
                        down = 8185,
                        up = 3535,
                        paused = 7157,
                        inProgress = 6139,
                        inMaintenance = 2914,
                        lastIncident = getCurrentTimestamp()
                    )
                ),
                history = IcmpMonitoringStatsDto.HistoricalMonitoringStats(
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
                every { statCalculatorMock.calculateOverallIcmpStats(any()) } returns monitoringStatsDtoStub

                val response = monitorClient.getMonitoringStats(period = null)

                then("it should delegate to the StatCalculator with the default period and return the stats") {
                    response.shouldNotBeNull()

                    verify(exactly = 1) { statCalculatorMock.calculateOverallIcmpStats(Duration.ofHours(168)) }
                }
            }

            `when`("it's called with an explicit period") {

                val statCalculatorMock = getMock(statCalculator)
                every { statCalculatorMock.calculateOverallIcmpStats(any()) } returns monitoringStatsDtoStub

                val response = monitorClient.getMonitoringStats(period = Duration.ofDays(1))

                then("it should delegate to the StatCalculator with the explicit period and return the stats") {
                    response.shouldNotBeNull()

                    verify(exactly = 1) { statCalculatorMock.calculateOverallIcmpStats(Duration.ofDays(1)) }
                }
            }
        }
    
        given("the display name of a ICMP monitor") {
            fun createWithDisplayName(displayName: String?, monitorName: String = randomClientSecret()) =
                monitorClient.createMonitor(
                    IcmpMonitorCreateDto(
                        name = monitorName,
                        host = "127.0.0.1",
                        uptimeCheckInterval = 60,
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
                val monitor = createIcmpMonitor(monitorRepository, displayName = "Old label")
                val updateNode = mapper.createObjectNode().put("displayName", "  New label  ")
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("it should be trimmed, and the name should stay intact") {
                    updated.displayName shouldBe "New label"
                    updated.name shouldBe monitor.name
                }
            }

            `when`("it is blank on update") {
                val monitor = createIcmpMonitor(monitorRepository, displayName = "Old label")
                val updateNode = mapper.createObjectNode().put("displayName", "   ")
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("it should be cleared") {
                    updated.displayName.shouldBeNull()
                }
            }

            `when`("it is explicitly set to null on update") {
                val monitor = createIcmpMonitor(monitorRepository, displayName = "Old label")
                val updated = monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().putNull("displayName"))

                then("it should be cleared") {
                    updated.displayName.shouldBeNull()
                }
            }

            `when`("it is not part of the update") {
                val monitor = createIcmpMonitor(monitorRepository, displayName = "Kept label")
                val updated = monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("enabled", false))

                then("it should be kept") {
                    updated.displayName shouldBe "Kept label"
                }
            }
        }

        given("the meta values of a ICMP monitor") {
            fun storedMetaValues(monitorId: Long) =
                monitorRepository.findById(monitorId, null).shouldNotBeNull().metaValuesAsMap()

            fun createDto(metaValues: Map<String, String>, monitorName: String = randomClientSecret()) =
                IcmpMonitorCreateDto(
                    name = monitorName,
                    host = "127.0.0.1",
                    uptimeCheckInterval = 60,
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
                    HttpRequest.POST("/api/v2/icmp-monitors", body),
                    IcmpMonitorDto::class.java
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
                    client.exchange(HttpRequest.POST("/api/v2/icmp-monitors", body)).awaitFirst()
                }

                then("it should be rejected already when the request body is read") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                }
            }

            `when`("they are changed on update") {
                val monitor = createIcmpMonitor(monitorRepository, metaValues = mapOf("env" to "staging", "old" to "x"))
                val updateNode = mapper.createObjectNode().apply { putObject("metaValues").put("env", "production") }
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("the whole map should be replaced") {
                    updated.metaValues shouldContainExactly mapOf("env" to "production")
                    storedMetaValues(monitor.id) shouldContainExactly mapOf("env" to "production")
                }
            }

            `when`("they are not part of the update") {
                val monitor = createIcmpMonitor(monitorRepository, metaValues = mapOf("env" to "staging"))
                val updated = monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("enabled", false))

                then("they should be kept") {
                    updated.metaValues shouldContainExactly mapOf("env" to "staging")
                }
            }

            `when`("they are explicitly set to null on update") {
                val monitor = createIcmpMonitor(monitorRepository, metaValues = mapOf("env" to "staging"))
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().putNull("metaValues"))
                }

                then("it should return a 400, and they should be kept") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    storedMetaValues(monitor.id) shouldContainExactly mapOf("env" to "staging")
                }
            }

            `when`("a value is null on update") {
                val monitor = createIcmpMonitor(monitorRepository, metaValues = mapOf("env" to "staging"))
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
                val monitor = createIcmpMonitor(monitorRepository)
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
                val monitor = createIcmpMonitor(monitorRepository)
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

        given("the templated host of a ICMP monitor") {
            fun createDto(host: String, metaValues: Map<String, String>) =
                IcmpMonitorCreateDto(
                    name = randomClientSecret(),
                    host = host,
                    uptimeCheckInterval = 60,
                    metaValues = metaValues,
                )


            `when`("it is a template over the meta values") {
                val created = monitorClient.createMonitor(
                    createDto("{{ metaValues.target }}", mapOf("target" to "target.example.com"))
                )

                then("the template should be kept as it is, and resolved in the details") {
                    created.host shouldBe "{{ metaValues.target }}"
                    monitorRepository.findById(created.id, null).shouldNotBeNull().host shouldBe
                        "{{ metaValues.target }}"
                    monitorClient.getMonitorDetails(created.id).resolvedHost shouldBe "target.example.com"
                }
            }

            `when`("it references a meta value that doesn't exist") {
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.createMonitor(createDto("{{ metaValues.target }}", mapOf("other" to "s3cr3t")))
                }

                then("it should return a 400 naming the missing key, but not the values") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "is invalid: it references `target`, which is not one of its meta values"
                    ex.message shouldNotContain "s3cr3t"
                }
            }

            `when`("it could be taken as an option or split up, typed or resolved") {
                val typed = shouldThrow<HttpClientResponseException> {
                    monitorClient.createMonitor(createDto("-f", emptyMap()))
                }
                val resolved = shouldThrow<HttpClientResponseException> {
                    monitorClient.createMonitor(createDto("{{ metaValues.target }}", mapOf("target" to "a b")))
                }

                then("it should return a 400") {
                    listOf(typed, resolved).forEach { ex ->
                        ex.status shouldBe HttpStatus.BAD_REQUEST
                        ex.message shouldContain "it must not be empty, start with a hyphen, or contain whitespace"
                    }
                }
            }

            `when`("only its meta values are changed") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    host = "{{ metaValues.target }}",
                    metaValues = mapOf("target" to "old.example.com"),
                )
                monitorClient.updateMonitor(
                    monitor.id,
                    mapper.createObjectNode().apply { putObject("metaValues").put("target", "new.example.com") },
                )

                then("the resolved value should change with them") {
                    monitorClient.getMonitorDetails(monitor.id).resolvedHost shouldBe "new.example.com"
                }
            }

            `when`("a stored template can't be resolved anymore") {
                val monitor = createIcmpMonitor(monitorRepository, host = "{{ metaValues.missing }}")

                then("the resolved value should be null in the details, next to the template") {
                    with(monitorClient.getMonitorDetails(monitor.id)) {
                        host shouldBe "{{ metaValues.missing }}"
                        resolvedHost.shouldBeNull()
                    }
                }
            }

            `when`("only its meta values are changed, so that it can't be resolved anymore") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    host = "{{ metaValues.target }}",
                    metaValues = mapOf("target" to "old.example.com"),
                )
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(
                        monitor.id,
                        mapper.createObjectNode().apply { putObject("metaValues").put("other", "value") },
                    )
                }

                then("it should return a 400, and keep the monitor as it was") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "references `target`"
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull()
                        .metaValuesAsMap() shouldContainExactly mapOf("target" to "old.example.com")
                }
            }

            `when`("a plain host was saved before the rules of the hosts existed") {
                val monitor = createIcmpMonitor(monitorRepository, host = "-legacy", uptimeCheckInterval = 60)
                monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("uptimeCheckInterval", 120))
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("host", "-other"))
                }

                then("an unrelated update should be saved, but a new host should be checked") {
                    with(monitorRepository.findById(monitor.id, null).shouldNotBeNull()) {
                        host shouldBe "-legacy"
                        uptimeCheckInterval shouldBe 120
                    }
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "start with a hyphen"
                }
            }
        }

        given("the category of a ICMP monitor") {
            fun createWithCategory(category: String?, monitorName: String = randomClientSecret()) =
                monitorClient.createMonitor(
                    IcmpMonitorCreateDto(
                        name = monitorName,
                        host = "127.0.0.1",
                        uptimeCheckInterval = 60,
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
                val monitor = createIcmpMonitor(monitorRepository, category = "Old category")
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
                val blanked = createIcmpMonitor(monitorRepository, category = "Old category")
                val padded = createIcmpMonitor(monitorRepository, category = "Old category")
                monitorClient.updateMonitor(blanked.id, mapper.createObjectNode().put("category", "   "))
                monitorClient.updateMonitor(padded.id, mapper.createObjectNode().put("category", "  Payments  "))

                then("a blank one should be cleared and a padded one trimmed") {
                    monitorRepository.findById(blanked.id, null).shouldNotBeNull().category.shouldBeNull()
                    monitorRepository.findById(padded.id, null).shouldNotBeNull().category shouldBe "Payments"
                }
            }

            `when`("it is explicitly set to null on update") {
                val monitor = createIcmpMonitor(monitorRepository, category = "Old category")
                monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().putNull("category"))

                then("it should be cleared") {
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull().category.shouldBeNull()
                }
            }

            `when`("it is not part of the update at all") {
                val monitor = createIcmpMonitor(monitorRepository, category = "Old category")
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
