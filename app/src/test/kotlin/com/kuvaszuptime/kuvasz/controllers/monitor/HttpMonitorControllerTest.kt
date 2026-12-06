package com.kuvaszuptime.kuvasz.controllers.monitor

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.jooq.enums.HttpMethod
import com.kuvaszuptime.kuvasz.jooq.enums.SslStatus
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.mocks.createSSLEventRecord
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.mocks.randomClientSecret
import com.kuvaszuptime.kuvasz.models.ApiErrorCode
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.models.dto.MonitorValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.ValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.monitor.IntegrationDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorCreateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorUpdateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitoringStatsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.stats.ActualUptimeStats
import com.kuvaszuptime.kuvasz.models.dto.monitor.stats.HistoricalUptimeStatsDto
import com.kuvaszuptime.kuvasz.models.events.MonitorLifecycleEvent
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationEventType
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationType
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.monitor.NumericMonitorID
import com.kuvaszuptime.kuvasz.models.monitor.http.expectedHeadersAsMap
import com.kuvaszuptime.kuvasz.models.monitor.http.requestHeadersAsMap
import com.kuvaszuptime.kuvasz.models.monitor.http.toJsonNode
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import com.kuvaszuptime.kuvasz.repositories.HttpLatencyLogRepository
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.StatusPageRepository
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.services.StatCalculator
import com.kuvaszuptime.kuvasz.services.UptimeOverview
import com.kuvaszuptime.kuvasz.services.check.http.HttpCheckScheduler
import com.kuvaszuptime.kuvasz.services.statuspage.StatusPageCacheInvalidator
import com.kuvaszuptime.kuvasz.services.statuspage.StatusPageDataActions
import com.kuvaszuptime.kuvasz.testutils.PROXIES
import com.kuvaszuptime.kuvasz.testutils.forwardToSubscriber
import com.kuvaszuptime.kuvasz.testutils.shouldBe
import com.kuvaszuptime.kuvasz.util.getBodyAs
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.test.TestCase
import io.kotest.engine.test.TestResult
import io.kotest.inspectors.forAll
import io.kotest.inspectors.forOne
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.date.shouldBeAfter
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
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
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.milliseconds

@MicronautTest(environments = ["full-integrations-setup", PROXIES])
class HttpMonitorControllerTest(
    @param:Client("/") private val client: HttpClient,
    private val monitorClient: HttpMonitorClient,
    private val monitorRepository: HttpMonitorRepository,
    private val latencyLogRepository: HttpLatencyLogRepository,
    private val checkScheduler: HttpCheckScheduler,
    private val statCalculator: StatCalculator,
    private val eventDispatcher: EventDispatcher,
    private val statusPageRepository: StatusPageRepository,
    private val appConfig: AppConfig,
    private val statusPageDataActions: StatusPageDataActions,
    private val statusPageCacheInvalidator: StatusPageCacheInvalidator,
) : DatabaseBehaviorSpec() {

    private val mapper = jacksonObjectMapper()

    init {
        given("MonitorController's getMonitorsWithDetails() endpoint") {
            `when`("there is a monitor in the database") {
                val setUpIntegrations = listOf(
                    IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.EMAIL, "disabled"),
                    IntegrationID(IntegrationType.DISCORD, "global"),
                    IntegrationID(IntegrationType.TELEGRAM, "global"),
                    IntegrationID(IntegrationType.PAGERDUTY, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.WEBHOOK, "test_implicitly_enabled"),
                )
                val monitor = createHttpMonitor(
                    monitorRepository,
                    integrations = setUpIntegrations
                )
                val now = getCurrentTimestamp()
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                createSSLEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    endedAt = null
                )
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name))
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name))
                )

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    sslStatus = null,
                    sslCheckEnabled = null,
                    category = null,
                )
                then("it should return them") {
                    response shouldHaveSize 1
                    val responseItem = response.first()
                    responseItem.id shouldBe monitor.id
                    responseItem.name shouldBe monitor.name
                    responseItem.url shouldBe monitor.url
                    responseItem.sensitiveUrl shouldBe false
                    responseItem.enabled shouldBe monitor.enabled
                    responseItem.sslCheckEnabled shouldBe monitor.sslCheckEnabled
                    responseItem.uptimeStatus shouldBe UptimeStatus.UP
                    responseItem.uptimeStatusStartedAt shouldBe now
                    responseItem.uptimeError shouldBe null
                    responseItem.lastUptimeCheck shouldBe now
                    responseItem.createdAt shouldBe monitor.createdAt
                    responseItem.sslStatus shouldBe SslStatus.VALID
                    responseItem.sslStatusStartedAt shouldBe now
                    responseItem.lastSSLCheck shouldBe now
                    responseItem.sslError shouldBe null
                    responseItem.requestMethod shouldBe HttpMethod.GET
                    responseItem.latencyHistoryEnabled shouldBe true
                    responseItem.forceNoCache shouldBe true
                    responseItem.followRedirects shouldBe true
                    responseItem.crossOriginHeaderPropagation shouldBe false
                    responseItem.sslExpiryThreshold shouldBe monitor.sslExpiryThreshold
                    responseItem.failureCountThreshold shouldBe monitor.failureCountThreshold
                    responseItem.sslValidUntil shouldBe null
                    responseItem.expectedStatusCodes.shouldBeEmpty()
                    responseItem.expectedKeyword shouldBe null
                    responseItem.expectedKeywordCaseSensitive shouldBe false
                    responseItem.expectedKeywordNegated shouldBe false
                    responseItem.responseTimeThresholdMillis.shouldBeNull()
                    responseItem.requestHeaders.shouldBeEmpty()
                    responseItem.expectedHeaders.shouldBeEmpty()
                    responseItem.requestBody.shouldBeNull()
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
                createHttpMonitor(monitorRepository, enabled = false, monitorName = "name1")
                val enabledMonitor = createHttpMonitor(monitorRepository, monitorName = "name2")
                val response = monitorClient.getMonitorsWithDetails(
                    enabled = true,
                    uptimeStatus = null,
                    sslStatus = null,
                    sslCheckEnabled = null,
                    category = null,
                )

                then("it should not return disabled monitor") {
                    response shouldHaveSize 1
                    val responseItem = response.first()
                    responseItem.id shouldBe enabledMonitor.id
                    responseItem.name shouldBe enabledMonitor.name
                    responseItem.url shouldBe enabledMonitor.url
                    responseItem.sensitiveUrl shouldBe enabledMonitor.sensitiveUrl
                    responseItem.enabled shouldBe enabledMonitor.enabled
                    responseItem.sslCheckEnabled shouldBe enabledMonitor.sslCheckEnabled
                    responseItem.uptimeStatus shouldBe null
                    responseItem.sslStatus shouldBe null
                    responseItem.createdAt shouldBe enabledMonitor.createdAt
                    responseItem.requestMethod shouldBe HttpMethod.GET
                    responseItem.latencyHistoryEnabled shouldBe true
                    responseItem.forceNoCache shouldBe true
                    responseItem.followRedirects shouldBe true
                    responseItem.crossOriginHeaderPropagation shouldBe false
                    responseItem.sslExpiryThreshold shouldBe enabledMonitor.sslExpiryThreshold
                    responseItem.failureCountThreshold shouldBe enabledMonitor.failureCountThreshold
                    responseItem.sslValidUntil shouldBe null
                }
            }

            `when`("enabled parameter is set to false") {
                val disabledMonitor =
                    createHttpMonitor(monitorRepository, enabled = false, monitorName = "name1", sensitiveUrl = true)
                createHttpMonitor(monitorRepository, monitorName = "name2")

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = false,
                    uptimeStatus = null,
                    sslStatus = null,
                    sslCheckEnabled = null,
                    category = null,
                )

                then("it should return only the disabled monitors") {
                    response shouldHaveSize 1
                    val responseItem = response.first()
                    responseItem.id shouldBe disabledMonitor.id
                    responseItem.name shouldBe disabledMonitor.name
                    responseItem.url shouldBe disabledMonitor.url
                    responseItem.sensitiveUrl shouldBe disabledMonitor.sensitiveUrl
                    responseItem.enabled shouldBe disabledMonitor.enabled
                    responseItem.sslCheckEnabled shouldBe disabledMonitor.sslCheckEnabled
                    responseItem.uptimeStatus shouldBe null
                    responseItem.sslStatus shouldBe null
                    responseItem.createdAt shouldBe disabledMonitor.createdAt
                    responseItem.requestMethod shouldBe HttpMethod.GET
                    responseItem.latencyHistoryEnabled shouldBe true
                    responseItem.forceNoCache shouldBe true
                    responseItem.followRedirects shouldBe true
                    responseItem.crossOriginHeaderPropagation shouldBe false
                    responseItem.sslExpiryThreshold shouldBe disabledMonitor.sslExpiryThreshold
                    responseItem.failureCountThreshold shouldBe disabledMonitor.failureCountThreshold
                    responseItem.sslValidUntil shouldBe null
                }
            }

            `when`("result is filtered by the uptime status") {
                val upMonitor = createHttpMonitor(monitorRepository, monitorName = "up_monitor")
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = upMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                val downMonitor = createHttpMonitor(monitorRepository, monitorName = "down_monitor")
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = downMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = UptimeStatus.DOWN,
                    endedAt = null
                )

                val upResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = listOf(UptimeStatus.UP),
                    sslStatus = null,
                    sslCheckEnabled = null,
                    category = null,
                )
                val downResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = listOf(UptimeStatus.DOWN),
                    sslStatus = null,
                    sslCheckEnabled = null,
                    category = null,
                )

                then("it should return only the monitors with the specified uptime status") {
                    upResponse.single().id shouldBe upMonitor.id
                    downResponse.single().id shouldBe downMonitor.id
                }
            }

            `when`("the filtering options are combined") {
                val upMonitor =
                    createHttpMonitor(monitorRepository, monitorName = "up_ssl_monitor", sslCheckEnabled = true)
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = upMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                createSSLEventRecord(
                    dslContext,
                    monitorId = upMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = SslStatus.VALID,
                    endedAt = null
                )
                val downMonitor =
                    createHttpMonitor(monitorRepository, monitorName = "down_ssl_monitor", sslCheckEnabled = true)
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = downMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = UptimeStatus.DOWN,
                    endedAt = null
                )
                createSSLEventRecord(
                    dslContext,
                    monitorId = downMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = SslStatus.INVALID,
                    endedAt = null
                )

                val upValidResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = listOf(UptimeStatus.UP),
                    sslStatus = listOf(SslStatus.VALID),
                    sslCheckEnabled = null,
                    category = null,
                )
                val downInvalidResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = listOf(UptimeStatus.DOWN),
                    sslStatus = listOf(SslStatus.INVALID),
                    sslCheckEnabled = null,
                    category = null,
                )
                val upInvalidResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = listOf(UptimeStatus.UP),
                    sslStatus = listOf(SslStatus.INVALID),
                    sslCheckEnabled = null,
                    category = null,
                )
                val downValidResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = listOf(UptimeStatus.DOWN),
                    sslStatus = listOf(SslStatus.VALID),
                    sslCheckEnabled = null,
                    category = null,
                )

                then("it should return only the monitors with the specified uptime and SSL status") {
                    upValidResponse.single().id shouldBe upMonitor.id
                    downInvalidResponse.single().id shouldBe downMonitor.id
                    upInvalidResponse.shouldBeEmpty()
                    downValidResponse.shouldBeEmpty()
                }
            }

            `when`("the result is filtered by the SSL status") {
                val validMonitor =
                    createHttpMonitor(monitorRepository, monitorName = "valid_ssl_monitor", sslCheckEnabled = true)
                createSSLEventRecord(
                    dslContext,
                    monitorId = validMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = SslStatus.VALID,
                    endedAt = null,
                    sslExpiryDate = getCurrentTimestamp().plusDays(60)
                )
                val expiredMonitor =
                    createHttpMonitor(monitorRepository, monitorName = "expired_ssl_monitor", sslCheckEnabled = true)
                createSSLEventRecord(
                    dslContext,
                    monitorId = expiredMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = SslStatus.INVALID,
                    endedAt = null,
                    sslExpiryDate = getCurrentTimestamp().minusDays(10)
                )
                val willExpireMonitor =
                    createHttpMonitor(
                        monitorRepository,
                        monitorName = "will_expire_ssl_monitor",
                        sslCheckEnabled = true
                    )
                createSSLEventRecord(
                    dslContext,
                    monitorId = willExpireMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = SslStatus.WILL_EXPIRE,
                    endedAt = null,
                    sslExpiryDate = getCurrentTimestamp().plusDays(10)
                )
                val invalidButDisabledMonitor = createHttpMonitor(
                    monitorRepository,
                    monitorName = "invalid_but_disabled_ssl_monitor",
                    sslCheckEnabled = false,
                    enabled = true
                )
                createSSLEventRecord(
                    dslContext,
                    monitorId = invalidButDisabledMonitor.id,
                    startedAt = getCurrentTimestamp(),
                    status = SslStatus.INVALID,
                    endedAt = null,
                    sslExpiryDate = getCurrentTimestamp().minusDays(10)
                )

                val validResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    sslStatus = listOf(SslStatus.VALID),
                    sslCheckEnabled = null,
                    category = null,
                )
                val expiredResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    sslStatus = listOf(SslStatus.INVALID),
                    sslCheckEnabled = null,
                    category = null,
                )
                val expiredSSLCheckEnabledResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    sslStatus = listOf(SslStatus.INVALID),
                    sslCheckEnabled = true,
                    category = null,
                )
                val willExpireResponse = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    sslStatus = listOf(SslStatus.WILL_EXPIRE),
                    sslCheckEnabled = null,
                    category = null,
                )

                then("it should return only the monitors with the specified SSL status") {
                    validResponse.single().id shouldBe validMonitor.id

                    expiredSSLCheckEnabledResponse.single().id shouldBe expiredMonitor.id

                    expiredResponse shouldHaveSize 2
                    expiredResponse.forOne { it.id shouldBe expiredMonitor.id }
                    expiredResponse.forOne { it.id shouldBe invalidButDisabledMonitor.id }

                    willExpireResponse.single().id shouldBe willExpireMonitor.id
                }
            }

            `when`("the result is filtered by a category") {
                val payments = createHttpMonitor(monitorRepository, monitorName = "pays", category = "Payments")
                createHttpMonitor(monitorRepository, monitorName = "searches", category = "Search")
                createHttpMonitor(monitorRepository, monitorName = "plain", category = null)

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    sslStatus = null,
                    sslCheckEnabled = null,
                    category = "Payments",
                )

                then("only the monitors of that category are returned") {
                    response.map { it.id } shouldContainExactly listOf(payments.id)
                }
            }

            `when`("the category parameter is present but empty") {
                createHttpMonitor(monitorRepository, monitorName = "pays", category = "Payments")
                val plain = createHttpMonitor(monitorRepository, monitorName = "plain", category = null)

                // An empty value is the uncategorized selector, in contrast to omitting the parameter entirely
                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    sslStatus = null,
                    sslCheckEnabled = null,
                    category = "",
                )

                then("only the monitors without a category are returned") {
                    response.map { it.id } shouldContainExactly listOf(plain.id)
                }
            }

            `when`("the category filter is combined with the other filtering options") {
                val enabledPayments = createHttpMonitor(monitorRepository, monitorName = "pays", category = "Payments")
                createHttpMonitor(
                    monitorRepository,
                    monitorName = "paused-pays",
                    category = "Payments",
                    enabled = false,
                )
                createHttpMonitor(monitorRepository, monitorName = "searches", category = "Search")

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = true,
                    uptimeStatus = null,
                    sslStatus = null,
                    sslCheckEnabled = null,
                    category = "Payments",
                )

                then("they narrow the result together, instead of one replacing the other") {
                    response.map { it.id } shouldContainExactly listOf(enabledPayments.id)
                }
            }

            `when`("the category filter is given a category no monitor belongs to") {
                createHttpMonitor(monitorRepository, monitorName = "pays", category = "Payments")

                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    sslStatus = null,
                    sslCheckEnabled = null,
                    category = "Nobody uses me",
                )

                then("an empty list is returned instead of an error") {
                    response.shouldBeEmpty()
                }
            }

            `when`("there isn't any monitor in the database") {
                val response = monitorClient.getMonitorsWithDetails(
                    enabled = null,
                    uptimeStatus = null,
                    sslStatus = null,
                    sslCheckEnabled = null,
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
                val monitor = createHttpMonitor(
                    monitorRepository,
                    requestMethod = HttpMethod.HEAD,
                    latencyHistoryEnabled = true,
                    forceNoCache = false,
                    followRedirects = false,
                    crossOriginHeaderPropagation = true,
                    proxy = "corporate-egress",
                    sslExpiryThreshold = 15,
                    failureCountThreshold = 2,
                    integrations = setUpIntegrations,
                    expectedStatusCodes = setOf(200, 201),
                    expectedKeyword = "keyword",
                    expectedKeywordCaseSensitive = false,
                    expectedKeywordNegated = true,
                    responseTimeThresholdMillis = 5000,
                    requestHeaders = mapOf("X-Test-Header" to "TestValue", "Another-Header" to "AnotherValue"),
                    expectedHeaders = mapOf(
                        "X-Expected-Header" to "ExpectedValue",
                        "Another-Expected-Header" to "AnotherExpectedValue"
                    ),
                    requestBody = "{\"key\": \"value\"}",
                )
                val now = getCurrentTimestamp()
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                val sslExpiryDate = getCurrentTimestamp().plusDays(60)
                createSSLEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    endedAt = null,
                    sslExpiryDate = sslExpiryDate,
                )
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name))
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name))
                )
                createMaintenanceWindow(
                    dslContext,
                    name = "active-window",
                    enabled = true,
                    monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name)),
                )

                then("it should return it") {
                    val response = monitorClient.getMonitorDetails(monitorId = monitor.id)
                    response.id shouldBe monitor.id
                    response.name shouldBe monitor.name
                    response.url shouldBe monitor.url
                    response.enabled shouldBe monitor.enabled
                    response.sslCheckEnabled shouldBe monitor.sslCheckEnabled
                    response.sensitiveUrl shouldBe monitor.sensitiveUrl
                    response.uptimeStatus shouldBe UptimeStatus.UP
                    response.createdAt shouldBe monitor.createdAt
                    response.lastUptimeCheck shouldBe now
                    response.sslStatus shouldBe SslStatus.VALID
                    response.sslStatusStartedAt shouldBe now
                    response.lastSSLCheck shouldBe now
                    response.sslError shouldBe null
                    response.requestMethod shouldBe HttpMethod.HEAD
                    response.latencyHistoryEnabled shouldBe true
                    response.forceNoCache shouldBe false
                    response.followRedirects shouldBe false
                    response.crossOriginHeaderPropagation shouldBe true
                    response.proxy shouldBe "corporate-egress"
                    response.sslExpiryThreshold shouldBe 15
                    response.failureCountThreshold shouldBe 2
                    response.sslValidUntil shouldBe sslExpiryDate
                    response.expectedStatusCodes shouldContainExactlyInAnyOrder setOf(200, 201)
                    response.expectedKeyword shouldBe "keyword"
                    response.expectedKeywordCaseSensitive shouldBe false
                    response.expectedKeywordNegated shouldBe true
                    response.responseTimeThresholdMillis shouldBe 5000
                    response.requestHeaders shouldContainExactly mapOf(
                        "X-Test-Header" to "TestValue",
                        "Another-Header" to "AnotherValue"
                    )
                    response.expectedHeaders shouldContainExactly mapOf(
                        "X-Expected-Header" to "ExpectedValue",
                        "Another-Expected-Header" to "AnotherExpectedValue"
                    )
                    response.requestBody shouldBe "{\"key\": \"value\"}"
                    response.statusPages.shouldContainExactlyInAnyOrder(
                        statusPage1.slug,
                        statusPage2.slug,
                    )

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

            `when`("there is a scheduled monitor") {
                val monitor = HttpMonitorCreateDto(
                    name = "test",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 60000,
                    sslCheckEnabled = true,
                )
                val createdMonitor = monitorClient.createMonitor(monitor)

                then("it should return the right values for the next scheduled checks") {
                    val response = monitorClient.getMonitorDetails(monitorId = createdMonitor.id)
                    response.nextUptimeCheck.shouldNotBeNull().toEpochSecond() shouldBe
                        checkScheduler.getNextCheck(response.id)?.toEpochSecond()
                    response.nextSSLCheck.shouldNotBeNull().toEpochSecond() shouldBe
                        checkScheduler.getNextSSLCheck(response.id)?.toEpochSecond()
                }
            }

            `when`("there is no monitor with the given ID in the database") {
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/http-monitors/1232132432").awaitFirst()
                }
                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("MonitorController's getMonitorStats() endpoint") {

            `when`("latency history enabled, latency records are present") {
                val monitor = createHttpMonitor(
                    monitorRepository,
                    requestMethod = HttpMethod.HEAD,
                    latencyHistoryEnabled = true,
                    forceNoCache = false,
                    followRedirects = false,
                )
                latencyLogRepository.insertLatencyForMonitor(monitorId = monitor.id, latency = 1200)
                latencyLogRepository.insertLatencyForMonitor(monitorId = monitor.id, latency = 600)
                latencyLogRepository.insertLatencyForMonitor(
                    monitorId = monitor.id,
                    latency = 600,
                    createdAt = getCurrentTimestamp().minusHours(25),
                )

                then("it should return the correct stats, by default from the last 1 day") {

                    val statCalculatorMock = getMock(statCalculator)
                    every {
                        statCalculatorMock.calculateHistoricalUptimeStats(
                            monitorType = MonitorType.HTTP_SSL,
                            period = Duration.ofDays(1),
                            monitorId = monitor.id,
                        )
                    } returns HistoricalUptimeStatsDto(
                        period = Duration.ofDays(1).toString(),
                        incidents = 23,
                        affectedMonitors = 1,
                        uptimeRatio = 0.9823,
                        totalDowntimeSeconds = 8442,
                    )

                    val response = monitorClient.getMonitorStats(monitorId = monitor.id, period = null)
                    response.id shouldBe monitor.id
                    response.latencyHistoryEnabled shouldBe true
                    response.latencyStats?.averageLatencyInMs shouldBe 900
                    response.latencyStats?.minLatencyInMs shouldBe 600
                    response.latencyStats?.maxLatencyInMs shouldBe 1200
                    response.latencyStats?.p90LatencyInMs shouldBe 1140
                    response.latencyStats?.p95LatencyInMs shouldBe 1170
                    response.latencyStats?.p99LatencyInMs shouldBe 1194
                    response.latencyLogs.shouldHaveSize(2)
                    // Latency logs should be sorted by their creation in descending order
                    response.latencyLogs[0].id shouldBeGreaterThan response.latencyLogs[1].id
                    // Uptime stats
                    response.uptimeHistory.period shouldBe "PT24H"
                    response.uptimeHistory.incidents shouldBe 23
                    response.uptimeHistory.affectedMonitors shouldBe 1
                    response.uptimeHistory.uptimeRatio shouldBe 0.9823
                    response.uptimeHistory.totalDowntimeSeconds shouldBe 8442
                }
            }

            `when`("latency history enabled, records are present, explicit limit is set") {
                val monitor = createHttpMonitor(
                    monitorRepository,
                    requestMethod = HttpMethod.HEAD,
                    latencyHistoryEnabled = true,
                    forceNoCache = false,
                    followRedirects = false,
                )
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 100)
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 200)
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 500, getCurrentTimestamp().minusMinutes(5))
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 400, getCurrentTimestamp().minusDays(1))
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 300)

                then("it should take only the fresh records into consideration") {

                    val testPeriod = Duration.ofMinutes(4)
                    val statCalculatorMock = getMock(statCalculator)
                    every {
                        statCalculatorMock.calculateHistoricalUptimeStats(
                            monitorType = MonitorType.HTTP_SSL,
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
                    response.latencyHistoryEnabled shouldBe true
                    response.latencyStats?.averageLatencyInMs shouldBe 200
                    response.latencyStats?.minLatencyInMs shouldBe 100
                    response.latencyStats?.maxLatencyInMs shouldBe 300
                    response.latencyStats?.p90LatencyInMs shouldBe 280
                    response.latencyStats?.p95LatencyInMs shouldBe 290
                    response.latencyStats?.p99LatencyInMs shouldBe 298

                    response.latencyLogs shouldHaveSize 3
                    response.latencyLogs[0].latencyInMs shouldBe 300
                    response.latencyLogs[1].latencyInMs shouldBe 200
                    response.latencyLogs[2].latencyInMs shouldBe 100

                    response.uptimeHistory.period shouldBe "PT4M"
                }
            }

            `when`("latency history enabled, but no records") {
                val monitor = createHttpMonitor(
                    monitorRepository,
                    requestMethod = HttpMethod.HEAD,
                    latencyHistoryEnabled = true,
                    forceNoCache = false,
                    followRedirects = false,
                )

                then("it should return null for the latency stats and an empty list for the logs") {
                    val statCalculatorMock = getMock(statCalculator)
                    every {
                        statCalculatorMock.calculateHistoricalUptimeStats(
                            monitorType = MonitorType.HTTP_SSL,
                            period = Duration.ofDays(1),
                            monitorId = monitor.id,
                        )
                    } returns HistoricalUptimeStatsDto(
                        period = Duration.ofDays(7).toString(),
                        incidents = 23,
                        affectedMonitors = 1,
                        uptimeRatio = 0.9823,
                        totalDowntimeSeconds = 8442,
                    )

                    val response = monitorClient.getMonitorStats(monitorId = monitor.id, period = null)
                    response.id shouldBe monitor.id
                    response.latencyHistoryEnabled shouldBe true
                    response.latencyStats?.averageLatencyInMs shouldBe null
                    response.latencyStats?.minLatencyInMs shouldBe null
                    response.latencyStats?.maxLatencyInMs shouldBe null
                    response.latencyStats?.p90LatencyInMs shouldBe null
                    response.latencyStats?.p95LatencyInMs shouldBe null
                    response.latencyStats?.p99LatencyInMs shouldBe null
                    response.latencyLogs.shouldBeEmpty()
                }
            }

            `when`("latency history disabled") {
                val monitor = createHttpMonitor(
                    monitorRepository,
                    requestMethod = HttpMethod.HEAD,
                    latencyHistoryEnabled = false,
                    forceNoCache = false,
                    followRedirects = false,
                )
                // This situation is quite unlikely, because we don't store latency log records if history for them
                // is disabled, but it's better to test if they are explicitly ignored
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 1200)
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 600)
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 600)

                then("it should return null for the latency stats and an empty list for the logs") {

                    val statCalculatorMock = getMock(statCalculator)
                    every {
                        statCalculatorMock.calculateHistoricalUptimeStats(
                            monitorType = MonitorType.HTTP_SSL,
                            period = Duration.ofDays(1),
                            monitorId = monitor.id,
                        )
                    } returns HistoricalUptimeStatsDto(
                        period = Duration.ofDays(1).toString(),
                        incidents = 23,
                        affectedMonitors = 1,
                        uptimeRatio = 0.9823,
                        totalDowntimeSeconds = 8442,
                    )

                    val response = monitorClient.getMonitorStats(monitorId = monitor.id, period = null)
                    response.id shouldBe monitor.id
                    response.latencyHistoryEnabled shouldBe false
                    response.latencyStats?.averageLatencyInMs shouldBe null
                    response.latencyStats?.minLatencyInMs shouldBe null
                    response.latencyStats?.maxLatencyInMs shouldBe null
                    response.latencyStats?.p90LatencyInMs shouldBe null
                    response.latencyStats?.p95LatencyInMs shouldBe null
                    response.latencyStats?.p99LatencyInMs shouldBe null
                    response.latencyLogs.shouldBeEmpty()

                    // Uptime stats
                    response.uptimeHistory.period shouldBe "PT24H"
                    response.uptimeHistory.incidents shouldBe 23
                    response.uptimeHistory.affectedMonitors shouldBe 1
                    response.uptimeHistory.uptimeRatio shouldBe 0.9823
                    response.uptimeHistory.totalDowntimeSeconds shouldBe 8442
                }
            }

            `when`("there is no monitor with the given ID in the database") {
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/http-monitors/1232132432/stats").awaitFirst()
                }
                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("MonitorController's createMonitor() endpoint") {

            `when`("it is called with a valid DTO - default parameters") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)

                then("it should create a monitor and also schedule checks for it") {

                    val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()
                    monitorInDb.name shouldBe createdMonitor.name
                    monitorInDb.url shouldBe createdMonitor.url
                    monitorInDb.sensitiveUrl shouldBe false
                    monitorInDb.sensitiveUrl shouldBe createdMonitor.sensitiveUrl
                    monitorInDb.uptimeCheckInterval shouldBe createdMonitor.uptimeCheckInterval
                    monitorInDb.enabled shouldBe true
                    monitorInDb.enabled shouldBe createdMonitor.enabled
                    monitorInDb.sslCheckEnabled shouldBe false
                    monitorInDb.sslCheckEnabled shouldBe createdMonitor.sslCheckEnabled
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                    monitorInDb.requestMethod shouldBe HttpMethod.GET
                    monitorInDb.requestMethod shouldBe createdMonitor.requestMethod
                    monitorInDb.metricsHistoryEnabled shouldBe true
                    monitorInDb.metricsHistoryEnabled shouldBe createdMonitor.latencyHistoryEnabled
                    monitorInDb.forceNoCache shouldBe true
                    monitorInDb.forceNoCache shouldBe createdMonitor.forceNoCache
                    monitorInDb.followRedirects shouldBe true
                    monitorInDb.followRedirects shouldBe createdMonitor.followRedirects
                    monitorInDb.crossOriginHeaderPropagation shouldBe false
                    monitorInDb.crossOriginHeaderPropagation shouldBe createdMonitor.crossOriginHeaderPropagation
                    monitorInDb.proxy shouldBe null
                    createdMonitor.proxy shouldBe null
                    monitorInDb.sslExpiryThreshold shouldBe 30
                    monitorInDb.sslExpiryThreshold shouldBe createdMonitor.sslExpiryThreshold
                    monitorInDb.failureCountThreshold shouldBe 1
                    monitorInDb.failureCountThreshold shouldBe createdMonitor.failureCountThreshold
                    monitorInDb.integrations.shouldNotBeNull().shouldBeEmpty()
                    monitorInDb.expectedStatusCodes.shouldNotBeNull().shouldBeEmpty()
                    monitorInDb.responseTimeThresholdMillis.shouldBeNull()
                    monitorInDb.expectedKeyword.shouldBeNull()
                    monitorInDb.expectedKeywordCaseSensitive shouldBe false
                    monitorInDb.expectedKeywordNegated shouldBe false
                    monitorInDb.requestHeadersAsMap().shouldBeEmpty()
                    monitorInDb.expectedHeadersAsMap().shouldBeEmpty()
                    monitorInDb.requestBody.shouldBeNull()
                    monitorInDb.category.shouldBeNull()

                    checkScheduler.getScheduledUptimeChecks()[createdMonitor.id].shouldNotBeNull()
                    checkScheduler.getScheduledSSLChecks().shouldBeEmpty()

                }
            }

            `when`("it is called with a valid DTO - explicit parameters") {
                val setUpIntegrations = listOf(
                    IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.EMAIL, "disabled"),
                    IntegrationID(IntegrationType.TELEGRAM, "global"),
                    IntegrationID(IntegrationType.PAGERDUTY, "test_implicitly_enabled"),
                )
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor2",
                    url = "https://valid-url2.com",
                    uptimeCheckInterval = 65,
                    enabled = false,
                    sslCheckEnabled = true,
                    requestMethod = HttpMethod.HEAD,
                    latencyHistoryEnabled = false,
                    forceNoCache = false,
                    followRedirects = false,
                    crossOriginHeaderPropagation = true,
                    proxy = " corporate-egress ",
                    sslExpiryThreshold = 20,
                    integrations = setUpIntegrations.map { it.toString() },
                    expectedStatusCodes = listOf(200, 201, 200),
                    responseTimeThresholdMillis = 5000,
                    expectedKeyword = "keyword",
                    expectedKeywordCaseSensitive = true,
                    expectedKeywordNegated = true,
                    requestHeaders = mapOf("X-Test-Header" to "TestValue", "Another-Header" to "AnotherValue"),
                    expectedHeaders = mapOf("X-Expected-Header" to "ExpectedValue"),
                    requestBody = "{\"key\": \"value\"}",
                    failureCountThreshold = 4,
                    sensitiveUrl = true,
                    category = "Backend services",
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)

                then("it should create a monitor and also schedule checks for it") {
                    val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()
                    monitorInDb.name shouldBe "test_monitor2"
                    monitorInDb.name shouldBe createdMonitor.name
                    monitorInDb.url shouldBe "https://valid-url2.com"
                    monitorInDb.url shouldBe createdMonitor.url
                    monitorInDb.sensitiveUrl shouldBe true
                    monitorInDb.sensitiveUrl shouldBe createdMonitor.sensitiveUrl
                    monitorInDb.uptimeCheckInterval shouldBe 65
                    monitorInDb.uptimeCheckInterval shouldBe createdMonitor.uptimeCheckInterval
                    monitorInDb.enabled shouldBe false
                    monitorInDb.enabled shouldBe createdMonitor.enabled
                    monitorInDb.sslCheckEnabled shouldBe true
                    monitorInDb.sslCheckEnabled shouldBe createdMonitor.sslCheckEnabled
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                    monitorInDb.requestMethod shouldBe HttpMethod.HEAD
                    monitorInDb.requestMethod shouldBe createdMonitor.requestMethod
                    monitorInDb.metricsHistoryEnabled shouldBe false
                    monitorInDb.metricsHistoryEnabled shouldBe createdMonitor.latencyHistoryEnabled
                    monitorInDb.forceNoCache shouldBe false
                    monitorInDb.forceNoCache shouldBe createdMonitor.forceNoCache
                    monitorInDb.followRedirects shouldBe false
                    monitorInDb.followRedirects shouldBe createdMonitor.followRedirects
                    monitorInDb.crossOriginHeaderPropagation shouldBe true
                    monitorInDb.crossOriginHeaderPropagation shouldBe createdMonitor.crossOriginHeaderPropagation
                    monitorInDb.proxy shouldBe "corporate-egress"
                    createdMonitor.proxy shouldBe "corporate-egress"
                    monitorInDb.sslExpiryThreshold shouldBe 20
                    monitorInDb.sslExpiryThreshold shouldBe createdMonitor.sslExpiryThreshold
                    monitorInDb.failureCountThreshold shouldBe 4
                    monitorInDb.failureCountThreshold shouldBe createdMonitor.failureCountThreshold
                    monitorInDb.integrations.shouldNotBeNull() shouldContainExactlyInAnyOrder
                        setUpIntegrations.toTypedArray()
                    monitorInDb.expectedStatusCodes.shouldNotBeNull() shouldContainExactlyInAnyOrder arrayOf(200, 201)
                    monitorInDb.responseTimeThresholdMillis shouldBe 5000
                    monitorInDb.expectedKeyword shouldBe "keyword"
                    monitorInDb.expectedKeywordCaseSensitive shouldBe true
                    monitorInDb.expectedKeywordNegated shouldBe true
                    monitorInDb.requestHeadersAsMap() shouldContainExactly mapOf(
                        "X-Test-Header" to "TestValue",
                        "Another-Header" to "AnotherValue"
                    )
                    monitorInDb.expectedHeadersAsMap() shouldContainExactly mapOf(
                        "X-Expected-Header" to "ExpectedValue"
                    )
                    monitorInDb.requestBody shouldBe "{\"key\": \"value\"}"
                    monitorInDb.category shouldBe "Backend services"

                    checkScheduler.getScheduledUptimeChecks().shouldBeEmpty()
                    checkScheduler.getScheduledSSLChecks().shouldBeEmpty()
                }
            }

            `when`("there is already a monitor with the same name") {
                val firstMonitor = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true
                )
                val secondMonitor = HttpMonitorCreateDto(
                    name = firstMonitor.name,
                    url = "https://valid-url2.com",
                    uptimeCheckInterval = 4000,
                    enabled = false
                )
                val firstCreatedMonitor = monitorClient.createMonitor(firstMonitor)
                val secondRequest = HttpRequest.POST("/api/v2/http-monitors", secondMonitor)
                val secondResponse = shouldThrow<HttpClientResponseException> {
                    client.exchange(secondRequest).awaitFirst()
                }

                then("it should return a 409") {
                    secondResponse.status shouldBe HttpStatus.CONFLICT
                    val monitorsInDb = monitorRepository.findByName(firstCreatedMonitor.name)
                    monitorsInDb.shouldNotBeNull()
                    checkScheduler.getScheduledUptimeChecks()[firstCreatedMonitor.id].shouldNotBeNull()
                }
            }

            `when`("it is called with an invalid URL") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "htt://invalid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain MonitorValidationMessages.URL_PATTERN
                }
            }

            `when`("it is called with a URL that matches the pattern, but can't be parsed") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com/?q=50%off",
                    uptimeCheckInterval = 6000,
                    enabled = true
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        "The url of the monitor [test_monitor] is invalid: it isn't a valid HTTP(S) URL"
                    monitorRepository.findByName(monitorToCreate.name).shouldBeNull()
                }
            }

            `when`("it is called with a too long category") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    category = "a".repeat(101),
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain "Monitor category must be at most 100 characters long"
                }
            }

            `when`("it is called with an invalid uptime check interval") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 4,
                    enabled = true
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain "Uptime check interval must be at least 5 seconds"
                }
            }

            `when`("it is called with an invalid SSL expiry threshold") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    sslExpiryThreshold = -1
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        MonitorValidationMessages.SSL_EXPIRY_THRESHOLD_POSITIVE_OR_ZERO
                }
            }

            `when`("it is called with an invalid integration name") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    integrations = listOf("invalid-integration")
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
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
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    integrations = listOf("email:non-existing-integration")
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        "Non-existing integration ID found: email:non-existing-integration."
                }
            }

            `when`("it is called with a proxy that is not configured") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "monitor_with_unknown_proxy",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    proxy = "not-configured",
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400 and not create the monitor") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.response.getBodyAs<ServiceError>()?.message shouldBe
                        "Non-existing proxy found: not-configured."
                    monitorRepository.findByName(monitorToCreate.name).shouldBeNull()
                }
            }

            `when`("it is called with a blank proxy") {
                val createdMonitor = monitorClient.createMonitor(
                    HttpMonitorCreateDto(
                        name = "monitor_with_blank_proxy",
                        url = "https://valid-url.com",
                        uptimeCheckInterval = 6000,
                        proxy = "  ",
                    )
                )

                then("it should be checked over a direct connection") {
                    createdMonitor.proxy shouldBe null
                    monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull().proxy shouldBe null
                }
            }

            `when`("it is called with an unsupported HTTP status code") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    expectedStatusCodes = listOf(200, 201, 999) // 999 is not a supported status code
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain MonitorValidationMessages.SUPPORTED_STATUS_CODES
                }
            }

            `when`("it is called with a negative response time threshold") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    responseTimeThresholdMillis = -100 // Negative value
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        MonitorValidationMessages.RESPONSE_TIME_THRESHOLD_POSITIVE
                }
            }

            `when`("it is called with a too high response time threshold") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    responseTimeThresholdMillis = 30001,
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        "Response time threshold must be less than or equal to 30000 milliseconds"
                }
            }

            `when`("it is called with an invalid request header") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    requestHeaders = mapOf("1 Invalid-Header" to "Value")
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain ValidationMessages.VALID_HEADER_NAMES
                }
            }

            `when`("it is called with an invalid expected header") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    expectedHeaders = mapOf("2 Header" to "Value")
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain ValidationMessages.VALID_HEADER_NAMES
                }
            }

            `when`("it is called with an invalid request body") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    requestBody = "Invalid JSON"
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain ValidationMessages.WELL_FORMED_JSON_STRING
                }
            }

            `when`("it is called with a too low failure count threshold") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    failureCountThreshold = 0
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorToCreate)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        MonitorValidationMessages.FAILURE_COUNT_THRESHOLD_POSITIVE
                }
            }
        }

        given("MonitorController's deleteMonitor() endpoint") {

            `when`("it is called with an existing monitor ID") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/http-monitors/${createdMonitor.id}")
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                // Reads the monitor on another connection at the moment the event is announced, so an announcement
                // that happens before the delete is committed is visible here
                val stillInDbWhenAnnounced = AtomicReference<Boolean>()
                eventDispatcher.subscribeToMonitorLifecycleEvents {
                    stillInDbWhenAnnounced.compareAndSet(
                        null,
                        monitorRepository.findById(createdMonitor.id, null) != null,
                    )
                }

                val response = client.exchange(deleteRequest).awaitFirst()
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null)

                then("it should delete the monitor and also remove the checks of it") {
                    response.status shouldBe HttpStatus.NO_CONTENT
                    monitorInDb shouldBe null

                    checkScheduler.getScheduledUptimeChecks().shouldBeEmpty()
                    checkScheduler.getScheduledSSLChecks().shouldBeEmpty()

                    // A delete event should be dispatched
                    val expectedEvent = subscriber.awaitCount(1).values().first()
                    expectedEvent.monitor shouldBe NumericMonitorID(MonitorType.HTTP_SSL, createdMonitor.id)

                    // ...but only once the delete is committed, otherwise the subscribers would rebuild their state
                    // from a monitor that is still there, and a failing commit would leave them out of sync for good
                    stillInDbWhenAnnounced.get() shouldBe false
                }
            }

            `when`("it is called with an existing monitor that belongs to more than one status page") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)
                val anotherMonitor = monitorClient.createMonitor(
                    monitorToCreate.copy(name = "another_test_monitor")
                )
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/http-monitors/${createdMonitor.id}")
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, createdMonitor.name)
                    )
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, createdMonitor.name),
                        MonitorID(MonitorType.HTTP_SSL, anotherMonitor.name),
                    )
                )
                val statusPageWithoutDeletedMonitor = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, anotherMonitor.name),
                    )
                )
                delay(1000.milliseconds) // Make sure that the status page update time is after the creation time

                val response = client.exchange(deleteRequest).awaitFirst()
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null)

                then("it should delete the monitor from the status pages and also remove the checks of it") {
                    response.status shouldBe HttpStatus.NO_CONTENT
                    monitorInDb shouldBe null

                    checkScheduler.getScheduledUptimeChecks().shouldNotContainKey(createdMonitor.id)
                    checkScheduler.getScheduledSSLChecks().shouldNotContainKey(createdMonitor.id)

                    // A delete event should be dispatched
                    val expectedEvent = subscriber.awaitCount(1).values().first()
                    expectedEvent.monitor shouldBe NumericMonitorID(MonitorType.HTTP_SSL, createdMonitor.id)

                    // The monitor should be removed from both of the status pages
                    val statusPage1InDb = statusPageRepository.findById(statusPage1.id).shouldNotBeNull()
                    statusPage1InDb.monitors.shouldBeEmpty()
                    statusPage1InDb.updatedAt shouldBeAfter statusPage1InDb.createdAt

                    val statusPage2InDb = statusPageRepository.findById(statusPage2.id).shouldNotBeNull()
                    statusPage2InDb.monitors.shouldContainExactly(
                        MonitorID(MonitorType.HTTP_SSL, anotherMonitor.name)
                    )
                    statusPage2InDb.updatedAt shouldBeAfter statusPage2InDb.createdAt

                    val statusPage3InDb = statusPageRepository.findById(statusPageWithoutDeletedMonitor.id)
                        .shouldNotBeNull()
                    statusPage3InDb.monitors.shouldContainExactly(statusPageWithoutDeletedMonitor.monitors)
                    statusPage3InDb.updatedAt shouldBe statusPage3InDb.createdAt // Not updated
                }
            }

            `when`("it is called with an existing monitor that belongs to a non-writable status page") {
                val monitorToCreate = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true
                )
                val createdMonitor = monitorClient.createMonitor(monitorToCreate)
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/http-monitors/${createdMonitor.id}")
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, createdMonitor.name)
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
                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/http-monitors/123232")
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
                )
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    sslCheckEnabled = true,
                    followRedirects = true,
                    requestMethod = HttpMethod.HEAD,
                    latencyHistoryEnabled = true,
                    forceNoCache = true,
                    sslExpiryThreshold = 10,
                    integrations = setUpIntegrations.map { it.toString() },
                    expectedStatusCodes = listOf(200, 201, 202),
                    responseTimeThresholdMillis = 5000,
                    expectedKeyword = "keyword",
                    expectedKeywordCaseSensitive = true,
                    expectedKeywordNegated = true,
                    requestHeaders = mapOf("X-Test-Header" to "TestValue", "Another-Header" to "AnotherValue"),
                    expectedHeaders = mapOf("X-Expected-Header" to "ExpectedValue"),
                    requestBody = "{\"key\": \"value\"}",
                )
                val createdMonitor = monitorClient.createMonitor(createDto)
                checkScheduler.getScheduledUptimeChecks()[createdMonitor.id].shouldNotBeNull()
                checkScheduler.getScheduledSSLChecks()[createdMonitor.id].shouldNotBeNull()

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::enabled.name, false)
                    .put(HttpMonitorUpdateDto::sslCheckEnabled.name, false)
                    .put(HttpMonitorUpdateDto::requestMethod.name, "GET")
                    .put(HttpMonitorUpdateDto::latencyHistoryEnabled.name, false)
                    .put(HttpMonitorUpdateDto::forceNoCache.name, false)
                    .put(HttpMonitorUpdateDto::followRedirects.name, false)
                    .put(HttpMonitorUpdateDto::crossOriginHeaderPropagation.name, true)
                    .put(HttpMonitorUpdateDto::proxy.name, "office-network")
                    .put(HttpMonitorUpdateDto::name.name, "updated_test_monitor")
                    .put(HttpMonitorUpdateDto::url.name, "https://updated-url.com")
                    .put(HttpMonitorUpdateDto::uptimeCheckInterval.name, "5000")
                    .put(HttpMonitorUpdateDto::sslExpiryThreshold.name, "20")
                    .put(HttpMonitorUpdateDto::failureCountThreshold.name, "2")
                    .set(
                        HttpMonitorUpdateDto::integrations.name,
                        mapper
                            .createArrayNode()
                            .add("slack:test_implicitly_enabled")
                            .add("telegram:disabled")
                    )
                    .set(
                        HttpMonitorUpdateDto::expectedStatusCodes.name,
                        mapper.createArrayNode().add(200).add(201)
                    )
                    .put(HttpMonitorUpdateDto::responseTimeThresholdMillis.name, 10000)
                    .put(HttpMonitorUpdateDto::expectedKeyword.name, "updated_keyword")
                    .put(HttpMonitorUpdateDto::expectedKeywordCaseSensitive.name, false)
                    .put(HttpMonitorUpdateDto::expectedKeywordNegated.name, false)
                    .set(
                        HttpMonitorUpdateDto::requestHeaders.name,
                        mapper.createObjectNode().put("X-New-Header", "UpdatedValue")
                    )
                    .set(
                        HttpMonitorUpdateDto::expectedHeaders.name,
                        mapper.createObjectNode()
                    )
                    .put(HttpMonitorUpdateDto::requestBody.name, "{\"newKey\": \"newValue\"}")
                    .put(HttpMonitorUpdateDto::sensitiveUrl.name, true)
                    .put(HttpMonitorUpdateDto::category.name, "Updated category")

                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }

                monitorClient.updateMonitor(createdMonitor.id, updateDto)
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should update the monitor and remove the checks of it") {
                    monitorInDb.name shouldBe "updated_test_monitor"
                    monitorInDb.url shouldBe "https://updated-url.com"
                    monitorInDb.sensitiveUrl shouldBe true
                    monitorInDb.uptimeCheckInterval shouldBe 5000
                    monitorInDb.enabled shouldBe false
                    monitorInDb.sslCheckEnabled shouldBe false
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                    monitorInDb.updatedAt shouldNotBe null
                    monitorInDb.requestMethod shouldBe HttpMethod.GET
                    monitorInDb.metricsHistoryEnabled shouldBe false
                    monitorInDb.forceNoCache shouldBe false
                    monitorInDb.followRedirects shouldBe false
                    monitorInDb.crossOriginHeaderPropagation shouldBe true
                    monitorInDb.proxy shouldBe "office-network"
                    monitorInDb.sslExpiryThreshold shouldBe 20
                    monitorInDb.failureCountThreshold shouldBe 2
                    monitorInDb.integrations.shouldNotBeNull() shouldContainExactlyInAnyOrder
                        arrayOf(
                            IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                            IntegrationID(IntegrationType.TELEGRAM, "disabled"),
                        )
                    monitorInDb.expectedStatusCodes.shouldNotBeNull() shouldContainExactlyInAnyOrder arrayOf(200, 201)
                    monitorInDb.responseTimeThresholdMillis shouldBe 10000
                    monitorInDb.expectedKeyword shouldBe "updated_keyword"
                    monitorInDb.expectedKeywordCaseSensitive shouldBe false
                    monitorInDb.expectedKeywordNegated shouldBe false
                    monitorInDb.requestHeadersAsMap() shouldContainExactly mapOf("X-New-Header" to "UpdatedValue")
                    monitorInDb.expectedHeadersAsMap().shouldBeEmpty()
                    monitorInDb.requestBody shouldBe "{\"newKey\": \"newValue\"}"
                    monitorInDb.category shouldBe "Updated category"

                    checkScheduler.getScheduledUptimeChecks().shouldBeEmpty()
                    checkScheduler.getScheduledSSLChecks().shouldBeEmpty()

                    // An update event should be dispatched
                    val expectedEvent = subscriber.awaitCount(1).values().first()
                    expectedEvent.monitor shouldBe NumericMonitorID(MonitorType.HTTP_SSL, createdMonitor.id)
                }
            }

            `when`("it is called with an existing monitor ID and a valid DTO to enable the monitor") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = false,
                    crossOriginHeaderPropagation = true,
                )
                val createdMonitor = monitorClient.createMonitor(createDto)
                checkScheduler.getScheduledUptimeChecks().shouldBeEmpty()
                checkScheduler.getScheduledSSLChecks().shouldBeEmpty()

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::enabled.name, true)
                    .put(HttpMonitorUpdateDto::sslCheckEnabled.name, true)
                    .put(HttpMonitorUpdateDto::requestMethod.name, "HEAD")
                    .put(HttpMonitorUpdateDto::latencyHistoryEnabled.name, false)
                monitorClient.updateMonitor(createdMonitor.id, updateDto)
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should update the monitor and create the checks of it and update only the present props") {
                    monitorInDb.name shouldBe createdMonitor.name
                    monitorInDb.url shouldBe createdMonitor.url
                    monitorInDb.sensitiveUrl shouldBe createdMonitor.sensitiveUrl
                    monitorInDb.uptimeCheckInterval shouldBe createdMonitor.uptimeCheckInterval
                    monitorInDb.enabled shouldBe true
                    monitorInDb.sslCheckEnabled shouldBe true
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                    monitorInDb.updatedAt shouldNotBe null
                    monitorInDb.requestMethod shouldBe HttpMethod.HEAD
                    monitorInDb.metricsHistoryEnabled shouldBe false
                    monitorInDb.forceNoCache shouldBe createdMonitor.forceNoCache
                    monitorInDb.followRedirects shouldBe createdMonitor.followRedirects
                    monitorInDb.crossOriginHeaderPropagation shouldBe true
                    monitorInDb.sslExpiryThreshold shouldBe createdMonitor.sslExpiryThreshold

                    checkScheduler.getScheduledUptimeChecks()[createdMonitor.id].shouldNotBeNull()
                    checkScheduler.getScheduledSSLChecks()[createdMonitor.id].shouldNotBeNull()
                }
            }

            `when`("it is called to disable the latency history and there are previous latency logs") {

                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    latencyHistoryEnabled = true
                )
                val createdMonitor = monitorClient.createMonitor(createDto)
                latencyLogRepository.insertLatencyForMonitor(createdMonitor.id, 1200)
                latencyLogRepository.fetchLatestByMonitorId(createdMonitor.id).shouldNotBeEmpty()

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::latencyHistoryEnabled.name, false)
                monitorClient.updateMonitor(createdMonitor.id, updateDto)

                then("it should remove the existing latency log records as well") {
                    latencyLogRepository.fetchLatestByMonitorId(createdMonitor.id).shouldBeEmpty()
                }
            }

            `when`("it is called to remove all the set up integrations") {
                val setUpIntegrations = listOf(
                    IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"),
                    IntegrationID(IntegrationType.EMAIL, "disabled"),
                    IntegrationID(IntegrationType.TELEGRAM, "global"),
                    IntegrationID(IntegrationType.PAGERDUTY, "test_implicitly_enabled"),
                )
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    sslCheckEnabled = true,
                    requestMethod = HttpMethod.HEAD,
                    latencyHistoryEnabled = true,
                    forceNoCache = true,
                    followRedirects = true,
                    sslExpiryThreshold = 10,
                    integrations = setUpIntegrations.map { it.toString() },
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(HttpMonitorUpdateDto::integrations.name, mapper.createArrayNode())
                monitorClient.updateMonitor(createdMonitor.id, updateDto)
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should remove all the integrations") {
                    monitorInDb.integrations.shouldNotBeNull().shouldBeEmpty()
                }
            }

            `when`("it is called to clear the previously set category") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = false,
                    category = "Backend services",
                )
                val createdMonitor = monitorClient.createMonitor(createDto)
                createdMonitor.category shouldBe "Backend services"

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .putNull(HttpMonitorUpdateDto::category.name)
                monitorClient.updateMonitor(createdMonitor.id, updateDto)
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should remove the category") {
                    monitorInDb.category.shouldBeNull()
                }
            }

            `when`("integrations are omitted") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    enabled = true,
                    sslCheckEnabled = true,
                    requestMethod = HttpMethod.HEAD,
                    latencyHistoryEnabled = true,
                    forceNoCache = true,
                    followRedirects = true,
                    sslExpiryThreshold = 10,
                    integrations = listOf(
                        IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled").toString(),
                    ),
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::name.name, "updated_test_monitor")
                monitorClient.updateMonitor(createdMonitor.id, updateDto)
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should not change the integrations") {
                    monitorInDb.name shouldBe "updated_test_monitor"
                    monitorInDb.integrations.shouldNotBeNull() shouldContainExactlyInAnyOrder
                        arrayOf(IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled"))
                }
            }

            `when`("it is called with an existing monitor ID but there is an other monitor with the given name") {
                val firstCreateDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val firstCreatedMonitor = monitorClient.createMonitor(firstCreateDto)
                val secondCreateDto = HttpMonitorCreateDto(
                    name = "test_monitor2",
                    url = "https://valid-url2.com",
                    uptimeCheckInterval = 6000
                )
                val secondCreatedMonitor = monitorClient.createMonitor(secondCreateDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::name.name, secondCreatedMonitor.name)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${firstCreatedMonitor.id}", updateDto)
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

                val monitor1 = createHttpMonitor(
                    monitorRepository,
                    monitorName = "monitor1",
                )
                val monitor2 = createHttpMonitor(
                    monitorRepository,
                    monitorName = "monitor2",
                )
                val statusPage1 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor1.name),
                        MonitorID(MonitorType.HTTP_SSL, monitor2.name),
                    )
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor2.name),
                    )
                )

                delay(1000.milliseconds) // Make sure that the status page update time is after the creation time
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::name.name, "updated_monitor1")

                monitorClient.updateMonitor(monitor1.id, updateDto)
                val monitorInDb = monitorRepository.findById(monitor1.id, null).shouldNotBeNull()
                val statusPage1InDb = statusPageRepository.findById(statusPage1.id).shouldNotBeNull()
                val statusPage2InDb = statusPageRepository.findById(statusPage2.id).shouldNotBeNull()

                then("it should update the monitor and also update the monitor reference on the status pages") {
                    monitorInDb.name shouldBe "updated_monitor1"

                    statusPage1InDb.monitors.shouldContainExactly(
                        MonitorID(MonitorType.HTTP_SSL, "updated_monitor1"),
                        MonitorID(MonitorType.HTTP_SSL, monitor2.name),
                    )
                    statusPage1InDb.updatedAt shouldBeAfter statusPage1InDb.createdAt

                    statusPage2InDb.monitors.shouldContainExactly(
                        MonitorID(MonitorType.HTTP_SSL, monitor2.name),
                    )
                    statusPage2InDb.updatedAt shouldBe statusPage2InDb.createdAt // Not updated
                }
            }

            `when`("it is called to update a monitor's name that is NOT present on a non-writable status page") {

                val monitor1 = createHttpMonitor(
                    monitorRepository,
                    monitorName = "monitor1",
                )
                val monitor2 = createHttpMonitor(
                    monitorRepository,
                    monitorName = "monitor2",
                )
                createStatusPage(
                    dslContext,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor2.name),
                    )
                )

                appConfig.disableStatusPageExternalWrite()

                delay(1000.milliseconds) // Make sure that the status page update time is after the creation time
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::name.name, "updated_monitor1")

                monitorClient.updateMonitor(monitor1.id, updateDto)
                val monitorInDb = monitorRepository.findById(monitor1.id, null).shouldNotBeNull()

                then("it should update the monitor") {
                    monitorInDb.name shouldBe "updated_monitor1"
                    appConfig.enableStatusPageExternalWrite()
                }
            }

            `when`("it is called to update a monitor's name that is present on a non-writable status page") {

                val createdMonitor = createHttpMonitor(
                    monitorRepository,
                    monitorName = "monitor1",
                )
                createStatusPage(
                    dslContext,
                    public = false,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, createdMonitor.name),
                    )
                )
                appConfig.disableStatusPageExternalWrite()
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::name.name, "updated_monitor1")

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
                val monitor = createHttpMonitor(monitorRepository, monitorName = "monitor1")
                createStatusPage(
                    dslContext,
                    public = false,
                    monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name))
                )
                appConfig.disableStatusPageExternalWrite()
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::displayName.name, "Renamed monitor")

                val updated = monitorClient.updateMonitor(monitor.id, updateDto)

                then("it should let the update happen, because the status page references only the name") {
                    updated.displayName shouldBe "Renamed monitor"
                    updated.name shouldBe monitor.name
                    appConfig.enableStatusPageExternalWrite()
                }
            }

            `when`("it is called with a blank name") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::name.name, "\n")
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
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

            `when`("it is called with a null on a property that is non-nullable") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .putNull(HttpMonitorUpdateDto::enabled.name)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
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

            `when`("it is called with a too short uptime check interval") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::uptimeCheckInterval.name, 4)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Validation failed: uptimeCheckInterval: Uptime check interval must be at least 5 seconds"
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with a too low failure count threshold") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    failureCountThreshold = 3,
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::failureCountThreshold.name, -2)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Validation failed: failureCountThreshold"
                    monitorInDb.failureCountThreshold shouldBe createdMonitor.failureCountThreshold
                }
            }

            `when`("it is called with an invalid URL") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::url.name, "h34l/2683")
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Validation failed: url: URL must be a valid HTTP(S) URI"
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with a non existing monitor ID") {
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::enabled.name, false)
                val updateRequest = HttpRequest.PATCH("/api/v2/http-monitors/123232", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }

                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("it is called with an invalid integration name") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        HttpMonitorUpdateDto::integrations.name,
                        mapper.createArrayNode().add("invalid-integration")
                    )
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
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
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        HttpMonitorUpdateDto::integrations.name,
                        mapper.createArrayNode().add("email:non-existing-integration")
                    )
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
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
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put("createdAt", "2023-01-01T00:00:00Z")
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val response = client.exchange(updateRequest).awaitFirst()
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should not update the field and return a 200") {
                    response.status shouldBe HttpStatus.OK
                    monitorInDb.createdAt shouldBe createdMonitor.createdAt
                }
            }

            `when`("it is called with a too high response time threshold") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::responseTimeThresholdMillis.name, 30001)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        "Response time threshold must be less than or equal to 30000 milliseconds"
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with a negative response time threshold") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::responseTimeThresholdMillis.name, -100)
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.response.getBodyAs<String>() shouldContain
                        MonitorValidationMessages.RESPONSE_TIME_THRESHOLD_POSITIVE
                    monitorInDb.name shouldBe createdMonitor.name
                }
            }

            `when`("it is called with an invalid expected status code") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        HttpMonitorUpdateDto::expectedStatusCodes.name,
                        mapper.createArrayNode().add(200).add(999) // 999 is not a valid status code
                    )
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain MonitorValidationMessages.SUPPORTED_STATUS_CODES
                    monitorInDb.expectedStatusCodes shouldContainExactlyInAnyOrder
                        createdMonitor.expectedStatusCodes.toTypedArray()
                }
            }

            `when`("it is called with an invalid request header") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    requestHeaders = mapOf("X-Test-Header" to "TestValue")
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        HttpMonitorUpdateDto::requestHeaders.name,
                        mapper.createObjectNode().put("- Header", "NewValue")
                    )
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain ValidationMessages.VALID_HEADER_NAMES
                    monitorInDb.requestHeadersAsMap() shouldContainExactly createdMonitor.requestHeaders
                }
            }

            `when`("it is called with an invalid expected header") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    expectedHeaders = mapOf("X-Expected-Header" to "ExpectedValue")
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        HttpMonitorUpdateDto::expectedHeaders.name,
                        mapper.createObjectNode().put("12 41", "NewValue")
                    )
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain ValidationMessages.VALID_HEADER_NAMES
                    monitorInDb.expectedHeadersAsMap() shouldContainExactly createdMonitor.expectedHeaders
                }
            }

            `when`("it is called with an invalid request body") {
                val createDto = HttpMonitorCreateDto(
                    name = "test_monitor",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
                    requestBody = "{\"key\": \"value\"}"
                )
                val createdMonitor = monitorClient.createMonitor(createDto)

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::requestBody.name, "not a-json")
                val updateRequest =
                    HttpRequest.PATCH("/api/v2/http-monitors/${createdMonitor.id}", updateDto)
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val monitorInDb = monitorRepository.findById(createdMonitor.id, null).shouldNotBeNull()

                then("it should return a 400 with a validation error") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain ValidationMessages.WELL_FORMED_JSON_STRING
                    monitorInDb.requestBody shouldBe createdMonitor.requestBody
                }
            }

            `when`("a monitor is pointed to a proxy that is not configured") {
                val monitor = createHttpMonitor(monitorRepository, proxy = "corporate-egress")

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::proxy.name, "not-configured")
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(HttpRequest.PATCH("/api/v2/http-monitors/${monitor.id}", updateDto))
                        .awaitFirst()
                }

                then("it should return a 400 and keep the previous proxy") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.response.getBodyAs<ServiceError>()?.message shouldBe
                        "Non-existing proxy found: not-configured."
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull().proxy shouldBe "corporate-egress"
                }
            }

            `when`("the proxy of a monitor is cleared") {
                val monitor = createHttpMonitor(monitorRepository, proxy = "corporate-egress")

                val updateDto = JsonNodeFactory.instance.objectNode().putNull(HttpMonitorUpdateDto::proxy.name)
                val updatedMonitor = monitorClient.updateMonitor(monitor.id, updateDto)

                then("it should be checked over a direct connection") {
                    updatedMonitor.proxy shouldBe null
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull().proxy shouldBe null
                }
            }

            `when`("the proxy of a monitor is set to a blank value") {
                val monitor = createHttpMonitor(monitorRepository, proxy = "corporate-egress")

                val updateDto = JsonNodeFactory.instance.objectNode().put(HttpMonitorUpdateDto::proxy.name, " ")
                val updatedMonitor = monitorClient.updateMonitor(monitor.id, updateDto)

                then("it should be stored as no proxy at all") {
                    updatedMonitor.proxy shouldBe null
                }
            }

            `when`("a monitor whose proxy was removed from the config is updated") {
                val monitor = createHttpMonitor(monitorRepository, proxy = "removed-proxy")

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::uptimeCheckInterval.name, 120)
                val updatedMonitor = monitorClient.updateMonitor(monitor.id, updateDto)

                then("it should keep the proxy and apply the update") {
                    updatedMonitor.proxy shouldBe "removed-proxy"
                    updatedMonitor.uptimeCheckInterval shouldBe 120
                }
            }

            `when`("a monitor whose proxy was removed from the config is sent with its proxy unchanged") {
                val monitor = createHttpMonitor(monitorRepository, proxy = "removed-proxy")

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(HttpMonitorUpdateDto::proxy.name, " removed-proxy ")
                    .put(HttpMonitorUpdateDto::uptimeCheckInterval.name, 180)
                val updatedMonitor = monitorClient.updateMonitor(monitor.id, updateDto)

                then("it should be accepted, as only a newly set proxy has to be configured") {
                    updatedMonitor.proxy shouldBe "removed-proxy"
                    updatedMonitor.uptimeCheckInterval shouldBe 180
                }
            }
        }

        given("the cached status page data and the monitors it is built from") {

            `when`("a monitor is created, then renamed, then deleted") {
                every { getMock(statCalculator).calculateUptimeOverviews(any(), any(), any()) } answers {
                    thirdArg<List<Long>>().associateWith {
                        UptimeOverview(uptimeRatio = null, statusHistory = emptyList(), incidentCount = 0)
                    }
                }
                // Starts from a known state and populates the cache with the current, empty set of monitors, so a
                // change that fails to drop it would keep serving this very response
                statusPageCacheInvalidator.invalidateAllCaches()
                statusPageDataActions.getCachedDefaultStatusPageData().monitors.shouldBeEmpty()

                val createdMonitor = monitorClient.createMonitor(
                    HttpMonitorCreateDto(
                        name = "cached_monitor",
                        url = "https://valid-url.com",
                        uptimeCheckInterval = 6000,
                    )
                )
                val afterCreate = statusPageDataActions.getCachedDefaultStatusPageData()

                monitorClient.updateMonitor(
                    createdMonitor.id,
                    JsonNodeFactory.instance.objectNode().put(HttpMonitorUpdateDto::name.name, "renamed_monitor"),
                )
                val afterUpdate = statusPageDataActions.getCachedDefaultStatusPageData()

                client.exchange(
                    HttpRequest.DELETE<Any>("/api/v2/http-monitors/${createdMonitor.id}")
                ).awaitFirst()
                val afterDelete = statusPageDataActions.getCachedDefaultStatusPageData()

                then("each of the changes should drop the cached data instead of serving the previous state") {
                    afterCreate.monitors.map { it.name } shouldContainExactly listOf("cached_monitor")
                    afterUpdate.monitors.map { it.name } shouldContainExactly listOf("renamed_monitor")
                    afterDelete.monitors.shouldBeEmpty()
                }
            }
        }

        given("MonitorController's getUptimeEvents() endpoint") {
            `when`("there is a monitor with the given ID in the database with uptime events") {
                val monitor = createHttpMonitor(monitorRepository)
                val anotherMonitor =
                    createHttpMonitor(monitorRepository, monitorName = "another_monitor")
                val now = getCurrentTimestamp()
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null
                )
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now.minusDays(1),
                    status = UptimeStatus.DOWN,
                    endedAt = now
                )
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = anotherMonitor.id,
                    startedAt = now,
                    status = UptimeStatus.UP,
                    endedAt = null
                )

                then("it should return its uptime events") {
                    val response = monitorClient.getUptimeEvents(monitorId = monitor.id)
                    response shouldHaveSize 2
                    response.forAll { it.id.shouldBeGreaterThan(0) }
                    response.forOne { it.status shouldBe UptimeStatus.UP }
                    response.forOne { it.status shouldBe UptimeStatus.DOWN }
                }
            }

            `when`("there is a monitor with the given ID in the database without uptime events") {
                val monitor = createHttpMonitor(monitorRepository)

                then("it should return an empty list") {
                    val response = monitorClient.getUptimeEvents(monitorId = monitor.id)
                    response shouldHaveSize 0
                }
            }

            `when`("there is no monitor with the given ID in the database") {
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/http-monitors/1232132432/uptime-events").awaitFirst()
                }
                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("MonitorController's getSSLEvents() endpoint") {
            `when`("there is a monitor with the given ID in the database with SSL events") {
                val monitor = createHttpMonitor(monitorRepository)
                val anotherMonitor =
                    createHttpMonitor(monitorRepository, monitorName = "another_monitor")
                val now = getCurrentTimestamp()
                createSSLEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now,
                    status = SslStatus.VALID,
                    sslExpiryDate = now.plusDays(40),
                    endedAt = null
                )
                createSSLEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = now.minusDays(1),
                    status = SslStatus.INVALID,
                    endedAt = now
                )
                createSSLEventRecord(
                    dslContext,
                    monitorId = anotherMonitor.id,
                    startedAt = now,
                    status = SslStatus.VALID,
                    endedAt = null
                )

                then("it should return its SSL events") {
                    val response = monitorClient.getSSLEvents(monitorId = monitor.id)
                    response shouldHaveSize 2
                    response.forAll { it.id.shouldBeGreaterThan(0) }
                    response.forOne { validEvent ->
                        validEvent.status shouldBe SslStatus.VALID
                        validEvent.sslValidUntil shouldBe now.plusDays(40)
                    }
                    response.forOne { it.status shouldBe SslStatus.INVALID }
                }
            }

            `when`("there is a monitor with the given ID in the database without ssl events") {
                val monitor = createHttpMonitor(monitorRepository)

                then("it should return an empty list") {
                    val response = monitorClient.getSSLEvents(monitorId = monitor.id)
                    response shouldHaveSize 0
                }
            }

            `when`("there is no monitor with the given ID in the database") {
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/http-monitors/1232132432/ssl-events").awaitFirst()
                }
                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("the getMonitoringStats() endpoint") {

            val monitoringStatsDtoStub = HttpMonitoringStatsDto(
                actual = HttpMonitoringStatsDto.ActualMonitoringStats(
                    uptimeStats = ActualUptimeStats(
                        total = 10000,
                        down = 8185,
                        up = 3535,
                        paused = 7157,
                        inProgress = 6139,
                        inMaintenance = 2914,
                        lastIncident = getCurrentTimestamp()
                    ),
                    sslStats = HttpMonitoringStatsDto.ActualMonitoringStats.SslStats(
                        invalid = 6381,
                        valid = 8827,
                        willExpire = 4208,
                        inProgress = 4622
                    )
                ),
                history = HttpMonitoringStatsDto.HistoricalMonitoringStats(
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
                every { statCalculatorMock.calculateOverallHttpStats(any()) } returns monitoringStatsDtoStub

                val response = monitorClient.getMonitoringStats(period = null)

                then("it should delegate to the StatCalculator with the default period and return the stats") {
                    response.shouldNotBeNull()

                    verify(exactly = 1) { statCalculatorMock.calculateOverallHttpStats(Duration.ofHours(168)) }
                }
            }

            `when`("it's called with an explicit period") {

                val statCalculatorMock = getMock(statCalculator)
                every { statCalculatorMock.calculateOverallHttpStats(any()) } returns monitoringStatsDtoStub

                val response = monitorClient.getMonitoringStats(period = Duration.ofDays(1))

                then("it should delegate to the StatCalculator with the default period and return the stats") {
                    response.shouldNotBeNull()

                    verify(exactly = 1) { statCalculatorMock.calculateOverallHttpStats(Duration.ofDays(1)) }
                }
            }
        }
    
        given("the display name of a HTTP monitor") {
            fun createWithDisplayName(displayName: String?, monitorName: String = randomClientSecret()) =
                monitorClient.createMonitor(
                    HttpMonitorCreateDto(
                        name = monitorName,
                        url = "https://valid-url.com",
                        uptimeCheckInterval = 6000,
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
                val monitor = createHttpMonitor(monitorRepository, displayName = "Old label")
                val updateNode = mapper.createObjectNode().put("displayName", "  New label  ")
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("it should be trimmed, and the name should stay intact") {
                    updated.displayName shouldBe "New label"
                    updated.name shouldBe monitor.name
                }
            }

            `when`("it is blank on update") {
                val monitor = createHttpMonitor(monitorRepository, displayName = "Old label")
                val updateNode = mapper.createObjectNode().put("displayName", "   ")
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("it should be cleared") {
                    updated.displayName.shouldBeNull()
                }
            }

            `when`("it is explicitly set to null on update") {
                val monitor = createHttpMonitor(monitorRepository, displayName = "Old label")
                val updated = monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().putNull("displayName"))

                then("it should be cleared") {
                    updated.displayName.shouldBeNull()
                }
            }

            `when`("it is not part of the update") {
                val monitor = createHttpMonitor(monitorRepository, displayName = "Kept label")
                val updated = monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("enabled", false))

                then("it should be kept") {
                    updated.displayName shouldBe "Kept label"
                }
            }
        }

        given("the meta values of a HTTP monitor") {
            fun storedMetaValues(monitorId: Long) =
                monitorRepository.findById(monitorId, null).shouldNotBeNull().metaValuesAsMap()

            fun createDto(metaValues: Map<String, String>, monitorName: String = randomClientSecret()) =
                HttpMonitorCreateDto(
                    name = monitorName,
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 6000,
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
                    HttpRequest.POST("/api/v2/http-monitors", body),
                    HttpMonitorDto::class.java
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
                    client.exchange(HttpRequest.POST("/api/v2/http-monitors", body)).awaitFirst()
                }

                then("it should be rejected already when the request body is read") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                }
            }

            `when`("they are changed on update") {
                val monitor = createHttpMonitor(monitorRepository, metaValues = mapOf("env" to "staging", "old" to "x"))
                val updateNode = mapper.createObjectNode().apply { putObject("metaValues").put("env", "production") }
                val updated = monitorClient.updateMonitor(monitor.id, updateNode)

                then("the whole map should be replaced") {
                    updated.metaValues shouldContainExactly mapOf("env" to "production")
                    storedMetaValues(monitor.id) shouldContainExactly mapOf("env" to "production")
                }
            }

            `when`("they are not part of the update") {
                val monitor = createHttpMonitor(monitorRepository, metaValues = mapOf("env" to "staging"))
                val updated = monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("enabled", false))

                then("they should be kept") {
                    updated.metaValues shouldContainExactly mapOf("env" to "staging")
                }
            }

            `when`("they are explicitly set to null on update") {
                val monitor = createHttpMonitor(monitorRepository, metaValues = mapOf("env" to "staging"))
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().putNull("metaValues"))
                }

                then("it should return a 400, and they should be kept") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    storedMetaValues(monitor.id) shouldContainExactly mapOf("env" to "staging")
                }
            }

            `when`("a value is null on update") {
                val monitor = createHttpMonitor(monitorRepository, metaValues = mapOf("env" to "staging"))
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
                val monitor = createHttpMonitor(monitorRepository)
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
                val monitor = createHttpMonitor(monitorRepository)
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

        given("the templated URL of a HTTP monitor") {
            fun createDto(
                url: String,
                metaValues: Map<String, String>,
                sensitiveUrl: Boolean = false,
                requestHeaders: Map<String, String> = emptyMap(),
            ) = HttpMonitorCreateDto(
                name = randomClientSecret(),
                url = url,
                sensitiveUrl = sensitiveUrl,
                uptimeCheckInterval = 6000,
                requestHeaders = requestHeaders,
                metaValues = metaValues,
            )


            `when`("it is a template over the meta values") {
                val created = monitorClient.createMonitor(
                    createDto(
                        url = "https://{{ metaValues.host }}/health?a=1&b=2",
                        metaValues = mapOf("host" to "example.com"),
                        requestHeaders = mapOf("X-Tenant" to "{{ metaValues.host }}"),
                    )
                )

                then("the template should be kept as it is, and resolved in the details") {
                    created.url shouldBe "https://{{ metaValues.host }}/health?a=1&b=2"
                    with(monitorRepository.findById(created.id, null).shouldNotBeNull()) {
                        url shouldBe "https://{{ metaValues.host }}/health?a=1&b=2"
                        requestHeadersAsMap() shouldContainExactly mapOf("X-Tenant" to "{{ metaValues.host }}")
                    }
                    with(monitorClient.getMonitorDetails(created.id)) {
                        url shouldBe "https://{{ metaValues.host }}/health?a=1&b=2"
                        resolvedUrl shouldBe "https://example.com/health?a=1&b=2"
                    }
                }
            }

            `when`("it references a meta value that doesn't exist, while the URL is sensitive") {
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.createMonitor(
                        createDto(
                            url = "https://{{ metaValues.host }}/?token=s3cr3t-token",
                            metaValues = mapOf("other" to "s3cr3t-value"),
                            sensitiveUrl = true,
                        )
                    )
                }

                then("it should return a 400 naming the missing key, but neither the URL nor the values") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "The url of the monitor"
                    ex.message shouldContain "is invalid: it references `host`, which is not one of its meta values"
                    ex.message shouldNotContain "s3cr3t"
                }
            }

            `when`("it doesn't resolve to an HTTP(S) URL") {
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.createMonitor(
                        createDto(url = "{{ metaValues.scheme }}://example.com", metaValues = mapOf("scheme" to "ftp"))
                    )
                }

                then("it should return a 400") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "it doesn't resolve to a valid HTTP(S) URL"
                }
            }

            `when`("it uses tags, filters and methods") {
                val monitor = monitorClient.createMonitor(
                    createDto(
                        url = "https://{% for part in metaValues.parts | split(',') %}{{ part | lower }}." +
                            "{% endfor %}{{ metaValues.domain.substring(1) }}",
                        metaValues = mapOf("parts" to "API,EU", "domain" to "xexample.com"),
                    )
                )

                then("it should be resolved with them") {
                    monitorClient.getMonitorDetails(monitor.id).resolvedUrl shouldBe "https://api.eu.example.com"
                }
            }

            `when`("it calls a method that reaches into the JVM") {
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.createMonitor(
                        createDto(url = "https://{{ metaValues.host.getClass() }}", metaValues = mapOf("host" to "a"))
                    )
                }

                then("it should return a 400") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "The url of the monitor"
                    ex.message shouldContain "its template could not be rendered"
                }
            }

            `when`("a request header value references a meta value that doesn't exist") {
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.createMonitor(
                        createDto(
                            url = "https://example.com",
                            metaValues = emptyMap(),
                            requestHeaders = mapOf("X-Tenant" to "{{ metaValues.tenant }}"),
                        )
                    )
                }

                then("it should return a 400 naming the header") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "The request header [X-Tenant] of the monitor"
                }
            }

            `when`("a stored template can't be resolved anymore") {
                val monitor = createHttpMonitor(monitorRepository, url = "https://{{ metaValues.missing }}")

                then("the resolved value should be null in the details, next to the template") {
                    with(monitorClient.getMonitorDetails(monitor.id)) {
                        url shouldBe "https://{{ metaValues.missing }}"
                        resolvedUrl.shouldBeNull()
                    }
                }
            }

            `when`("only its meta values are changed, so that it can't be resolved anymore") {
                val monitor = createHttpMonitor(
                    monitorRepository,
                    url = "https://{{ metaValues.host }}",
                    metaValues = mapOf("host" to "example.com"),
                )
                val ex = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(
                        monitor.id,
                        mapper.createObjectNode().apply { putObject("metaValues").put("other", "value") },
                    )
                }

                then("it should return a 400, and keep the monitor as it was") {
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                    ex.message shouldContain "references `host`"
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull()
                        .metaValuesAsMap() shouldContainExactly mapOf("host" to "example.com")
                }
            }

            `when`("only the URL is changed to a template over the existing meta values") {
                val monitor = createHttpMonitor(monitorRepository, metaValues = mapOf("host" to "example.com"))
                val updated = monitorClient.updateMonitor(
                    monitor.id,
                    mapper.createObjectNode().put("url", "https://{{ metaValues.host }}/new"),
                )

                then("it should be saved as a template, and resolved in the details") {
                    updated.url shouldBe "https://{{ metaValues.host }}/new"
                    monitorClient.getMonitorDetails(monitor.id).resolvedUrl shouldBe "https://example.com/new"
                }
            }

            `when`("a request header value looked like a template before the meta values existed") {
                val monitor = createHttpMonitor(
                    monitorRepository,
                    uptimeCheckInterval = 60,
                    requestHeaders = mapOf("X-Filter" to "{{legacy}}"),
                )
                monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("uptimeCheckInterval", 120))
                monitorClient.updateMonitor(
                    monitor.id,
                    mapper.createObjectNode().apply {
                        putObject("requestHeaders").put("X-Filter", "{{legacy}}").put("X-New", "plain")
                    },
                )
                val changedHeaderEx = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(
                        monitor.id,
                        mapper.createObjectNode().apply { putObject("requestHeaders").put("X-Filter", "{{other}}") },
                    )
                }
                val changedMetaValuesEx = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(
                        monitor.id,
                        mapper.createObjectNode().apply { putObject("metaValues").put("other", "value") },
                    )
                }

                then("the unchanged value should not block an update, but a change that affects it should be checked") {
                    with(monitorRepository.findById(monitor.id, null).shouldNotBeNull()) {
                        uptimeCheckInterval shouldBe 120
                        requestHeadersAsMap() shouldContainExactly mapOf("X-Filter" to "{{legacy}}", "X-New" to "plain")
                        metaValuesAsMap().shouldBeEmpty()
                    }
                    listOf(changedHeaderEx, changedMetaValuesEx).forEach { ex ->
                        ex.status shouldBe HttpStatus.BAD_REQUEST
                        ex.message shouldContain "The request header [X-Filter] of the monitor"
                    }
                }
            }
        }

        given("a HTTP monitor whose plain URL was saved before it had to be parsable") {
            `when`("it is updated") {
                val monitor = createHttpMonitor(
                    monitorRepository,
                    uptimeCheckInterval = 60,
                    url = "https://valid-url.com/?q=50%off",
                )
                monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("uptimeCheckInterval", 120))
                val changedUrlEx = shouldThrow<HttpClientResponseException> {
                    monitorClient.updateMonitor(
                        monitor.id,
                        mapper.createObjectNode().put("url", "https://valid-url.com/?q=60%off"),
                    )
                }

                then("the unchanged URL should not block an update, but a changed one should be checked") {
                    with(monitorRepository.findById(monitor.id, null).shouldNotBeNull()) {
                        uptimeCheckInterval shouldBe 120
                        url shouldBe "https://valid-url.com/?q=50%off"
                    }
                    changedUrlEx.status shouldBe HttpStatus.BAD_REQUEST
                    changedUrlEx.message shouldContain
                        "The url of the monitor [${monitor.name}] is invalid: it isn't a valid HTTP(S) URL"
                }
            }
        }

        given("the category of a HTTP monitor") {
            fun createWithCategory(category: String?, monitorName: String = randomClientSecret()) =
                monitorClient.createMonitor(
                    HttpMonitorCreateDto(
                        name = monitorName,
                        url = "https://valid-url.com",
                        uptimeCheckInterval = 6000,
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
                val monitor = createHttpMonitor(monitorRepository, category = "Old category")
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
                val blanked = createHttpMonitor(monitorRepository, category = "Old category")
                val padded = createHttpMonitor(monitorRepository, category = "Old category")
                monitorClient.updateMonitor(blanked.id, mapper.createObjectNode().put("category", "   "))
                monitorClient.updateMonitor(padded.id, mapper.createObjectNode().put("category", "  Payments  "))

                then("a blank one should be cleared and a padded one trimmed") {
                    monitorRepository.findById(blanked.id, null).shouldNotBeNull().category.shouldBeNull()
                    monitorRepository.findById(padded.id, null).shouldNotBeNull().category shouldBe "Payments"
                }
            }

            `when`("it is explicitly set to null on update") {
                val monitor = createHttpMonitor(monitorRepository, category = "Old category")
                monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().putNull("category"))

                then("it should be cleared") {
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull().category.shouldBeNull()
                }
            }

            `when`("ignoreConnectivityCheck is set to true when creating a monitor") {
                val monitorName = "ignore-connectivity-create"
                val createDto = HttpMonitorCreateDto(
                    name = monitorName,
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 60,
                    ignoreConnectivityCheck = true,
                )

                val response = client.exchange(
                    HttpRequest.POST("/api/v2/http-monitors/", createDto).header("X-Api-Key", "test"),
                    String::class.java
                ).awaitFirst()

                then("it should create the monitor with ignoreConnectivityCheck=true and return 201") {
                    response.status shouldBe HttpStatus.CREATED
                    monitorRepository.findByName(monitorName).shouldNotBeNull()
                        .ignoreConnectivityCheck shouldBe true
                }
            }

            `when`("ignoreConnectivityCheck is updated") {
                val monitor = createHttpMonitor(monitorRepository)
                monitor.ignoreConnectivityCheck shouldBe false
                val updateNode = mapper.createObjectNode().put("ignoreConnectivityCheck", true)

                val response = client.exchange(
                    HttpRequest.PATCH("/api/v2/http-monitors/${monitor.id}", updateNode).header("X-Api-Key", "test"),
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

            `when`("it is not part of the update at all") {
                val monitor = createHttpMonitor(monitorRepository, category = "Old category")
                monitorClient.updateMonitor(monitor.id, mapper.createObjectNode().put("enabled", false))

                then("it should be left untouched") {
                    monitorRepository.findById(monitor.id, null).shouldNotBeNull().category shouldBe "Old category"
                }
            }
        }
}

    override suspend fun afterTest(testCase: TestCase, result: TestResult) {
        checkScheduler.removeAllChecks()
        super.afterTest(testCase, result)
    }

    @MockBean(StatCalculator::class)
    fun mockStatCalculator() = mockk<StatCalculator>()
}
