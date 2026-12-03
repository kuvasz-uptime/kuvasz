package com.kuvaszuptime.kuvasz.services.monitor

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.enums.DnsResponseCode
import com.kuvaszuptime.kuvasz.jooq.enums.DnsTransport
import com.kuvaszuptime.kuvasz.jooq.enums.HttpMethod
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.tables.PendingFailure.PENDING_FAILURE
import com.kuvaszuptime.kuvasz.jooq.tables.PushHeartbeatLog.PUSH_HEARTBEAT_LOG
import com.kuvaszuptime.kuvasz.mocks.createDnsMonitor
import com.kuvaszuptime.kuvasz.mocks.createDockerMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createIcmpMonitor
import com.kuvaszuptime.kuvasz.mocks.createPendingFailure
import com.kuvaszuptime.kuvasz.mocks.createPushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createTcpMonitor
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.dto.importing.DnsMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.DockerMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.HttpMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.IcmpMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.PushMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.TcpMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.monitor.dns.DnsMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.docker.DockerMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.tcp.TcpMonitorExportDto
import com.kuvaszuptime.kuvasz.models.events.MonitorDeleteEvent
import com.kuvaszuptime.kuvasz.models.events.MonitorLifecycleEvent
import com.kuvaszuptime.kuvasz.models.events.MonitorUpdateEvent
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationType
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.monitor.NumericMonitorID
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsMatchType
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordMatcher
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordType
import com.kuvaszuptime.kuvasz.models.monitor.dns.recordMatchersAsList
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import com.kuvaszuptime.kuvasz.repositories.DnsMetricsLogRepository
import com.kuvaszuptime.kuvasz.repositories.DnsMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.DnsResolutionSnapshotRepository
import com.kuvaszuptime.kuvasz.repositories.DockerMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.HttpLatencyLogRepository
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpMetricsLogRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.TcpMetricsLogRepository
import com.kuvaszuptime.kuvasz.repositories.TcpMonitorRepository
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.services.check.dns.DnsCheckScheduler
import com.kuvaszuptime.kuvasz.services.check.http.HttpCheckScheduler
import com.kuvaszuptime.kuvasz.services.check.icmp.IcmpCheckScheduler
import com.kuvaszuptime.kuvasz.services.check.tcp.TcpCheckScheduler
import com.kuvaszuptime.kuvasz.services.proxy.NonExistingProxyException
import com.kuvaszuptime.kuvasz.services.statuspage.StatusPageCacheInvalidator
import com.kuvaszuptime.kuvasz.testutils.PROXIES
import com.kuvaszuptime.kuvasz.testutils.forwardToSubscriber
import com.kuvaszuptime.kuvasz.validation.NonExistingDockerHostException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.kotest5.MicronautKotest5Extension.getMock
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.mockk
import io.mockk.verify
import io.reactivex.rxjava3.subscribers.TestSubscriber
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@MicronautTest(environments = ["docker-hosts", PROXIES])
class MonitorImporterTest(
    private val monitorImporter: MonitorImporter,
    private val httpMonitorRepository: HttpMonitorRepository,
    private val icmpMonitorRepository: IcmpMonitorRepository,
    private val httpCheckScheduler: HttpCheckScheduler,
    private val icmpCheckScheduler: IcmpCheckScheduler,
    private val dnsMonitorRepository: DnsMonitorRepository,
    private val snapshotRepository: DnsResolutionSnapshotRepository,
    private val dnsCheckScheduler: DnsCheckScheduler,
    private val tcpMonitorRepository: TcpMonitorRepository,
    private val dockerMonitorRepository: DockerMonitorRepository,
    private val tcpCheckScheduler: TcpCheckScheduler,
    private val pushMonitorRepository: PushMonitorRepository,
    private val latencyLogRepository: HttpLatencyLogRepository,
    private val icmpMetricsLogRepository: IcmpMetricsLogRepository,
    private val tcpMetricsLogRepository: TcpMetricsLogRepository,
    private val dnsMetricsLogRepository: DnsMetricsLogRepository,
    private val eventDispatcher: EventDispatcher,
    private val statusPageCacheInvalidator: StatusPageCacheInvalidator,
) : DatabaseBehaviorSpec() {
    init {

        given("MonitorImporter.importHttpMonitorConfigs()") {

            `when`("dryRun is true") {
                val existingMonitor = createHttpMonitor(httpMonitorRepository, monitorName = "existing")

                val httpMonitor = HttpMonitorImportAdapter(
                    HttpMonitorExportDto(
                        name = "dry-run-http",
                        url = "https://example.com",
                        sensitiveUrl = false,
                        uptimeCheckInterval = 60,
                        enabled = true,
                        sslCheckEnabled = true,
                        latencyHistoryEnabled = true,
                        requestMethod = HttpMethod.GET,
                        followRedirects = true,
                        forceNoCache = true,
                        sslExpiryThreshold = 30,
                        failureCountThreshold = 1,
                        integrations = emptySet(),
                        expectedStatusCodes = emptySet(),
                        responseTimeThresholdMillis = null,
                        expectedKeyword = null,
                        expectedKeywordCaseSensitive = false,
                        expectedKeywordNegated = false,
                        requestHeaders = emptyMap(),
                        expectedHeaders = emptyMap(),
                        requestBody = null,
                        category = null,
                        ignoreConnectivityCheck = false,
                    )
                )

                val result = monitorImporter.importHttpMonitorConfigs(listOf(httpMonitor), dryRun = true)

                then("it should return the result with the affected monitors without persisting changes") {
                    result.monitorType shouldBe MonitorType.HTTP_SSL
                    result.receivedCnt shouldBe 1
                    result.imported shouldContainExactly listOf(MonitorID(MonitorType.HTTP_SSL, "dry-run-http"))
                    result.deleted shouldContainExactly listOf(MonitorID(MonitorType.HTTP_SSL, "existing"))
                    result.ignoredIntegrations.shouldBeEmpty()
                    httpMonitorRepository.findById(existingMonitor.id, null).shouldNotBeNull()
                    httpMonitorRepository.findByName("dry-run-http").shouldBeNull()
                }
            }

            `when`("dryRun is false") {
                val httpMonitor = HttpMonitorImportAdapter(
                    HttpMonitorExportDto(
                        name = "persisted-http",
                        crossOriginHeaderPropagation = true,
                        url = "https://example.com",
                        sensitiveUrl = false,
                        uptimeCheckInterval = 60,
                        enabled = true,
                        sslCheckEnabled = true,
                        latencyHistoryEnabled = true,
                        requestMethod = HttpMethod.GET,
                        followRedirects = true,
                        forceNoCache = true,
                        sslExpiryThreshold = 30,
                        failureCountThreshold = 1,
                        integrations = emptySet(),
                        expectedStatusCodes = emptySet(),
                        responseTimeThresholdMillis = null,
                        expectedKeyword = null,
                        expectedKeywordCaseSensitive = false,
                        expectedKeywordNegated = false,
                        requestHeaders = emptyMap(),
                        expectedHeaders = emptyMap(),
                        requestBody = null,
                        category = null,
                        ignoreConnectivityCheck = false,
                    )
                )

                val result = monitorImporter.importHttpMonitorConfigs(listOf(httpMonitor), dryRun = false)

                then("it should persist the imported monitor") {
                    result.monitorType shouldBe MonitorType.HTTP_SSL
                    result.receivedCnt shouldBe 1
                    httpMonitorRepository.findByName("persisted-http").shouldNotBeNull()
                        .crossOriginHeaderPropagation shouldBe true
                }
            }

            `when`("a new monitor is checked through a configured proxy") {
                monitorImporter.importHttpMonitorConfigs(
                    listOf(httpAdapter("proxied-http", proxy = "office-network")),
                    dryRun = false,
                )

                then("it should persist the monitor with its proxy") {
                    httpMonitorRepository.findByName("proxied-http").shouldNotBeNull().proxy shouldBe "office-network"
                }
            }

            `when`("a new monitor is checked through a proxy that is not configured") {
                val ex = shouldThrow<NonExistingProxyException> {
                    monitorImporter.importHttpMonitorConfigs(
                        listOf(httpAdapter("dangling-proxy-http", proxy = "not-configured")),
                        dryRun = false,
                    )
                }

                then("it should reject it") {
                    ex.message shouldBe "Non-existing proxy found: not-configured."
                    httpMonitorRepository.findByName("dangling-proxy-http").shouldBeNull()
                }
            }

            // A YAML monitor whose proxy was removed from the config between two restarts is re-imported as it was
            `when`("an existing monitor is checked through a proxy that is not configured anymore") {
                val existing = createHttpMonitor(
                    httpMonitorRepository,
                    monitorName = "kept-http",
                    proxy = "removed-proxy",
                )

                val result = monitorImporter.importHttpMonitorConfigs(
                    listOf(httpAdapter("kept-http", proxy = "removed-proxy")),
                    dryRun = false,
                )

                then("it should keep the monitor with its proxy") {
                    result.imported shouldContainExactly listOf(MonitorID(MonitorType.HTTP_SSL, "kept-http"))
                    with(httpMonitorRepository.findByName("kept-http").shouldNotBeNull()) {
                        id shouldBe existing.id
                        proxy shouldBe "removed-proxy"
                    }
                }
            }

            `when`("a new TCP monitor is checked through a configured proxy") {
                monitorImporter.importTcpMonitorConfigs(
                    listOf(tcpAdapter("proxied-tcp", proxy = "office-network")),
                    dryRun = false,
                )

                then("it should persist the monitor with its proxy") {
                    tcpMonitorRepository.findByName("proxied-tcp").shouldNotBeNull().proxy shouldBe "office-network"
                }
            }

            `when`("a new TCP monitor is checked through a proxy that is not configured") {
                val ex = shouldThrow<NonExistingProxyException> {
                    monitorImporter.importTcpMonitorConfigs(
                        listOf(tcpAdapter("dangling-proxy-tcp", proxy = "not-configured")),
                        dryRun = false,
                    )
                }

                then("it should reject it") {
                    ex.message shouldBe "Non-existing proxy found: not-configured."
                    tcpMonitorRepository.findByName("dangling-proxy-tcp").shouldBeNull()
                }
            }

            `when`("an existing TCP monitor is checked through a proxy that is not configured anymore") {
                val existing = createTcpMonitor(tcpMonitorRepository, monitorName = "kept-tcp", proxy = "removed-proxy")

                val result = monitorImporter.importTcpMonitorConfigs(
                    listOf(tcpAdapter("kept-tcp", proxy = "removed-proxy")),
                    dryRun = false,
                )

                then("it should keep the monitor with its proxy") {
                    result.imported shouldContainExactly listOf(MonitorID(MonitorType.TCP, "kept-tcp"))
                    with(tcpMonitorRepository.findByName("kept-tcp").shouldNotBeNull()) {
                        id shouldBe existing.id
                        proxy shouldBe "removed-proxy"
                    }
                }
            }

            `when`("a monitor references a non-configured integration") {
                val ghostIntegration = IntegrationID(IntegrationType.SLACK, "ghost")
                val httpMonitor = HttpMonitorImportAdapter(
                    HttpMonitorExportDto(
                        name = "with-ghost-integration",
                        url = "https://example.com",
                        sensitiveUrl = false,
                        uptimeCheckInterval = 60,
                        enabled = true,
                        sslCheckEnabled = true,
                        latencyHistoryEnabled = true,
                        requestMethod = HttpMethod.GET,
                        followRedirects = true,
                        forceNoCache = true,
                        sslExpiryThreshold = 30,
                        failureCountThreshold = 1,
                        integrations = setOf(ghostIntegration),
                        expectedStatusCodes = emptySet(),
                        responseTimeThresholdMillis = null,
                        expectedKeyword = null,
                        expectedKeywordCaseSensitive = false,
                        expectedKeywordNegated = false,
                        requestHeaders = emptyMap(),
                        expectedHeaders = emptyMap(),
                        requestBody = null,
                        category = null,
                        ignoreConnectivityCheck = false,
                    )
                )

                val results = monitorImporter.batchImportMonitors(
                    httpMonitorConfigs = listOf(httpMonitor),
                    pushMonitorConfigs = emptyList(),
                    icmpMonitorConfigs = emptyList(),
                    tcpMonitorConfigs = emptyList(),
                    dnsMonitorConfigs = emptyList(),
                    dockerMonitorConfigs = emptyList(),
                    dryRun = false,
                )

                then("the non-configured integration is dropped, reported as ignored, and the monitor is imported") {
                    val result = results.single()
                    result.receivedCnt shouldBe 1
                    result.ignoredIntegrations shouldContainExactly listOf(ghostIntegration.toString())
                    val persisted = httpMonitorRepository.findByName("with-ghost-integration").shouldNotBeNull()
                    persisted.integrations.toList().shouldBeEmpty()
                }
            }
        }

        given("MonitorImporter.importIcmpMonitorConfigs()") {

            `when`("it receives ICMP monitors and dryRun is false") {
                val icmpMonitor = IcmpMonitorImportAdapter(
                    IcmpMonitorExportDto(
                        name = "persisted-icmp",
                        host = "1.2.3.4",
                        uptimeCheckInterval = 60,
                        packetCount = 4,
                        timeoutSeconds = 5,
                        packetLossThreshold = 50,
                        failureCountThreshold = 1,
                        enabled = true,
                        integrations = emptySet(),
                        metricsHistoryEnabled = true,
                        category = null,
                        ignoreConnectivityCheck = false,
                    )
                )

                val result = monitorImporter.importIcmpMonitorConfigs(listOf(icmpMonitor), dryRun = false)

                then("it should persist the ICMP monitor") {
                    result.monitorType shouldBe MonitorType.ICMP
                    result.receivedCnt shouldBe 1
                    icmpMonitorRepository.findByName("persisted-icmp").shouldNotBeNull()
                }
            }
        }

        given("MonitorImporter.importDockerMonitorConfigs()") {

            `when`("it receives Docker monitors and dryRun is false") {
                val result = monitorImporter.importDockerMonitorConfigs(
                    listOf(
                        dockerAdapter("persisted-docker", displayName = "  Docker label  ", restartAlertEnabled = true),
                    ),
                    dryRun = false,
                )

                then("it should persist the Docker monitor") {
                    result.monitorType shouldBe MonitorType.DOCKER
                    result.receivedCnt shouldBe 1
                    with(dockerMonitorRepository.findByName("persisted-docker").shouldNotBeNull()) {
                        restartAlertEnabled shouldBe true
                        displayName shouldBe "Docker label"
                    }
                }
            }

            `when`("only the display name of an existing monitor changes") {
                val existing = createDockerMonitor(
                    dockerMonitorRepository,
                    monitorName = "relabeled-docker",
                    displayName = "Old label",
                )

                monitorImporter.importDockerMonitorConfigs(
                    listOf(dockerAdapter("relabeled-docker", displayName = "New label")),
                    dryRun = false,
                )

                then("it should update the same monitor in place, instead of replacing it") {
                    with(dockerMonitorRepository.findByName("relabeled-docker").shouldNotBeNull()) {
                        id shouldBe existing.id
                        displayName shouldBe "New label"
                    }
                }
            }

            `when`("only the meta values of an existing monitor change") {
                val existing = createDockerMonitor(
                    dockerMonitorRepository,
                    monitorName = "retagged-docker",
                    metaValues = mapOf("env" to "staging", "removed" to "x"),
                )

                monitorImporter.importDockerMonitorConfigs(
                    listOf(dockerAdapter("retagged-docker", metaValues = mapOf("env" to "production"))),
                    dryRun = false,
                )

                then("it should replace them on the same monitor") {
                    with(dockerMonitorRepository.findByName("retagged-docker").shouldNotBeNull()) {
                        id shouldBe existing.id
                        metaValuesAsMap() shouldContainExactly mapOf("env" to "production")
                    }
                }
            }

            `when`("the display name of an existing monitor is removed from the config") {
                val existing = createDockerMonitor(
                    dockerMonitorRepository,
                    monitorName = "unlabeled-docker",
                    displayName = "Old label",
                )

                monitorImporter.importDockerMonitorConfigs(
                    listOf(dockerAdapter("unlabeled-docker", displayName = null)),
                    dryRun = false,
                )

                then("it should clear the display name, so the monitor is shown by its name again") {
                    with(dockerMonitorRepository.findByName("unlabeled-docker").shouldNotBeNull()) {
                        id shouldBe existing.id
                        displayName.shouldBeNull()
                    }
                }
            }

            `when`("dryRun is true") {
                val existingMonitor = createDockerMonitor(dockerMonitorRepository, monitorName = "existing-docker")

                val result = monitorImporter.importDockerMonitorConfigs(
                    listOf(dockerAdapter("dry-run-docker")),
                    dryRun = true,
                )

                then("it should report the affected monitors without persisting anything") {
                    result.imported shouldContainExactly listOf(MonitorID(MonitorType.DOCKER, "dry-run-docker"))
                    result.deleted shouldContainExactly listOf(MonitorID(MonitorType.DOCKER, "existing-docker"))
                    dockerMonitorRepository.findById(existingMonitor.id, null).shouldNotBeNull()
                    dockerMonitorRepository.findByName("dry-run-docker").shouldBeNull()
                }
            }

            `when`("a new monitor references a Docker host that is not configured") {
                val ex = shouldThrow<NonExistingDockerHostException> {
                    monitorImporter.importDockerMonitorConfigs(
                        listOf(dockerAdapter("dangling-host-docker", dockerHost = "not-configured")),
                        dryRun = false,
                    )
                }

                then("it should reject it") {
                    ex.message shouldBe "Non-existing Docker host found: not-configured."
                    dockerMonitorRepository.findByName("dangling-host-docker").shouldBeNull()
                }
            }

            // A YAML monitor whose host was removed from the config between two restarts is re-imported as it was
            `when`("an existing monitor references a Docker host that is not configured anymore") {
                val existing = createDockerMonitor(
                    dockerMonitorRepository,
                    monitorName = "kept-docker",
                    dockerHost = "removed-host",
                )

                val result = monitorImporter.importDockerMonitorConfigs(
                    listOf(dockerAdapter("kept-docker", dockerHost = "removed-host")),
                    dryRun = false,
                )

                then("it should keep the monitor with its host") {
                    result.imported shouldContainExactly listOf(MonitorID(MonitorType.DOCKER, "kept-docker"))
                    with(dockerMonitorRepository.findByName("kept-docker").shouldNotBeNull()) {
                        id shouldBe existing.id
                        dockerHost shouldBe "removed-host"
                    }
                }
            }
        }

        given("MonitorImporter.batchImportMonitors()") {

            `when`("the backup contains a new Docker monitor on a host that is not configured") {
                val existingHttp = createHttpMonitor(httpMonitorRepository, monitorName = "existing-http")

                shouldThrow<NonExistingDockerHostException> {
                    monitorImporter.batchImportMonitors(
                        httpMonitorConfigs = listOf(httpAdapter("imported-http")),
                        pushMonitorConfigs = emptyList(),
                        icmpMonitorConfigs = emptyList(),
                        tcpMonitorConfigs = emptyList(),
                        dnsMonitorConfigs = emptyList(),
                        dockerMonitorConfigs = listOf(dockerAdapter("imported-docker", dockerHost = "not-configured")),
                        dryRun = false,
                    )
                }

                then("it should roll back the whole import") {
                    httpMonitorRepository.findById(existingHttp.id, null).shouldNotBeNull()
                    httpMonitorRepository.findByName("imported-http").shouldBeNull()
                    dockerMonitorRepository.findByName("imported-docker").shouldBeNull()
                }
            }

            `when`("the backup contains no entry for a monitor type that already exists in the database") {
                val existingHttp = createHttpMonitor(httpMonitorRepository, monitorName = "existing-http")
                val existingIcmp = createIcmpMonitor(icmpMonitorRepository, monitorName = "existing-icmp")

                val importedHttp = HttpMonitorImportAdapter(
                    HttpMonitorExportDto(
                        name = "imported-http",
                        url = "https://example.com",
                        sensitiveUrl = false,
                        uptimeCheckInterval = 60,
                        enabled = true,
                        sslCheckEnabled = true,
                        latencyHistoryEnabled = true,
                        requestMethod = HttpMethod.GET,
                        followRedirects = true,
                        forceNoCache = true,
                        sslExpiryThreshold = 30,
                        failureCountThreshold = 1,
                        integrations = emptySet(),
                        expectedStatusCodes = emptySet(),
                        responseTimeThresholdMillis = null,
                        expectedKeyword = null,
                        expectedKeywordCaseSensitive = false,
                        expectedKeywordNegated = false,
                        requestHeaders = emptyMap(),
                        expectedHeaders = emptyMap(),
                        requestBody = null,
                        category = null,
                        ignoreConnectivityCheck = false,
                    )
                )

                val results = monitorImporter.batchImportMonitors(
                    httpMonitorConfigs = listOf(importedHttp),
                    pushMonitorConfigs = emptyList(),
                    icmpMonitorConfigs = emptyList(),
                    tcpMonitorConfigs = emptyList(),
                    dnsMonitorConfigs = emptyList(),
                    dockerMonitorConfigs = emptyList(),
                    dryRun = false,
                )

                then("it should reconcile only the present type and leave the absent types untouched") {
                    results.map { it.monitorType } shouldBe listOf(MonitorType.HTTP_SSL)

                    // The HTTP monitor that was not in the backup gets deleted, the backup one is created
                    httpMonitorRepository.findById(existingHttp.id, null).shouldBeNull()
                    httpMonitorRepository.findByName("imported-http").shouldNotBeNull()

                    // The ICMP monitor must survive, because ICMP was absent from the backup
                    icmpMonitorRepository.findById(existingIcmp.id, null).shouldNotBeNull()
                }
            }

            `when`("a real import persists HTTP and ICMP monitors") {
                val results = monitorImporter.batchImportMonitors(
                    httpMonitorConfigs = listOf(httpAdapter("scheduled-http")),
                    pushMonitorConfigs = emptyList(),
                    icmpMonitorConfigs = listOf(icmpAdapter("scheduled-icmp")),
                    tcpMonitorConfigs = emptyList(),
                    dnsMonitorConfigs = emptyList(),
                    dockerMonitorConfigs = emptyList(),
                    dryRun = false,
                )

                then("the imported monitors are scheduled for checks right away, not only after a restart") {
                    results.map { it.monitorType } shouldContainExactlyInAnyOrder
                        listOf(MonitorType.HTTP_SSL, MonitorType.ICMP)

                    val httpId = httpMonitorRepository.findByName("scheduled-http").shouldNotBeNull().id
                    val icmpId = icmpMonitorRepository.findByName("scheduled-icmp").shouldNotBeNull().id
                    httpCheckScheduler.getScheduledUptimeChecks()[httpId].shouldNotBeNull()
                    icmpCheckScheduler.getScheduledUptimeChecks()[icmpId].shouldNotBeNull()
                }
            }

            `when`("a real import persists TCP and push monitors") {
                val results = monitorImporter.batchImportMonitors(
                    httpMonitorConfigs = emptyList(),
                    pushMonitorConfigs = listOf(pushAdapter("scheduled-push")),
                    icmpMonitorConfigs = emptyList(),
                    tcpMonitorConfigs = listOf(tcpAdapter("scheduled-tcp")),
                    dnsMonitorConfigs = emptyList(),
                    dockerMonitorConfigs = emptyList(),
                    dryRun = false,
                )

                then("only the TCP monitor gets scheduled, the push one has no scheduler at all") {
                    results.map { it.monitorType } shouldContainExactlyInAnyOrder
                        listOf(MonitorType.TCP, MonitorType.PUSH)

                    val tcpId = tcpMonitorRepository.findByName("scheduled-tcp").shouldNotBeNull().id
                    // The TCP monitor is the only scheduled check, the push import doesn't schedule anything
                    tcpCheckScheduler.getScheduledUptimeChecks() shouldHaveSize 1
                    tcpCheckScheduler.getScheduledUptimeChecks()[tcpId].shouldNotBeNull()
                    pushMonitorRepository.findByName("scheduled-push").shouldNotBeNull()
                }
            }

            `when`("a dry-run import is performed") {
                val scheduledBefore = httpCheckScheduler.getScheduledUptimeChecks().keys.toSet()

                monitorImporter.batchImportMonitors(
                    httpMonitorConfigs = listOf(httpAdapter("dry-run-scheduling")),
                    pushMonitorConfigs = emptyList(),
                    icmpMonitorConfigs = emptyList(),
                    tcpMonitorConfigs = emptyList(),
                    dnsMonitorConfigs = emptyList(),
                    dockerMonitorConfigs = emptyList(),
                    dryRun = true,
                )

                then("nothing is persisted and no checks are scheduled") {
                    httpMonitorRepository.findByName("dry-run-scheduling").shouldBeNull()
                    httpCheckScheduler.getScheduledUptimeChecks().keys.toSet() shouldBe scheduledBefore
                }
            }
        }

        given("MonitorImporter.importDnsMonitorConfigs()") {

            `when`("a real import persists a DNS monitor with matchers and a drift watch list") {
                val matchers = listOf(DnsRecordMatcher(DnsRecordType.A, DnsMatchType.EXACT, "1.2.3.4"))
                val results = monitorImporter.batchImportMonitors(
                    httpMonitorConfigs = emptyList(),
                    pushMonitorConfigs = emptyList(),
                    icmpMonitorConfigs = emptyList(),
                    tcpMonitorConfigs = emptyList(),
                    dnsMonitorConfigs = listOf(dnsAdapter("imported-dns", matchers, listOf(DnsRecordType.NS))),
                    dockerMonitorConfigs = emptyList(),
                    dryRun = false,
                )

                then("every DNS-specific field survives the round-trip and the monitor is scheduled") {
                    val result = results.single()
                    result.monitorType shouldBe MonitorType.DNS
                    result.receivedCnt shouldBe 1

                    val persisted = dnsMonitorRepository.findByName("imported-dns").shouldNotBeNull()
                    persisted.resolverHost shouldBe "1.1.1.1"
                    persisted.resolverPort shouldBe 5353
                    persisted.transport shouldBe DnsTransport.TCP
                    persisted.driftDetectionEnabled shouldBe true
                    persisted.driftRecordTypes.toList() shouldContainExactly listOf(DnsRecordType.NS)
                    persisted.recordMatchersAsList() shouldContainExactly matchers

                    dnsCheckScheduler.getScheduledUptimeChecks()[persisted.id].shouldNotBeNull()
                }
            }

            `when`("a dry-run DNS import is performed") {
                val result = monitorImporter.importDnsMonitorConfigs(listOf(dnsAdapter("dry-run-dns")), dryRun = true)

                then("the result is reported but nothing is persisted") {
                    result.receivedCnt shouldBe 1
                    dnsMonitorRepository.findByName("dry-run-dns").shouldBeNull()
                }
            }

            `when`("a DNS monitor is not part of a subsequent import") {
                monitorImporter.importDnsMonitorConfigs(listOf(dnsAdapter("dns-to-delete")), dryRun = false)

                monitorImporter.importDnsMonitorConfigs(listOf(dnsAdapter("dns-to-keep")), dryRun = false)

                then("it is reconciled away, like the other monitor types") {
                    dnsMonitorRepository.findByName("dns-to-delete").shouldBeNull()
                    dnsMonitorRepository.findByName("dns-to-keep").shouldNotBeNull()
                }
            }

            `when`("a re-import changes the drift config of an existing DNS monitor") {
                monitorImporter.importDnsMonitorConfigs(
                    listOf(dnsAdapter("drift-reload", driftRecordTypes = listOf(DnsRecordType.NS))),
                    dryRun = false,
                )
                val monitor = dnsMonitorRepository.findByName("drift-reload").shouldNotBeNull()
                snapshotRepository.upsert(monitor.id, mapOf(DnsRecordType.A to listOf("1.2.3.4")))

                monitorImporter.importDnsMonitorConfigs(
                    listOf(dnsAdapter("drift-reload", driftRecordTypes = listOf(DnsRecordType.MX))),
                    dryRun = false,
                )

                then("the upsert fires the reset trigger, so the stale snapshot is dropped") {
                    snapshotRepository.getSnapshot(monitor.id).shouldBeNull()
                }
            }

            `when`("a re-import leaves an existing DNS monitor's config unchanged") {
                monitorImporter.importDnsMonitorConfigs(
                    listOf(dnsAdapter("drift-stable", driftRecordTypes = listOf(DnsRecordType.NS))),
                    dryRun = false,
                )
                val monitor = dnsMonitorRepository.findByName("drift-stable").shouldNotBeNull()
                val records = mapOf(DnsRecordType.A to listOf("1.2.3.4"))
                snapshotRepository.upsert(monitor.id, records)

                monitorImporter.importDnsMonitorConfigs(
                    listOf(dnsAdapter("drift-stable", driftRecordTypes = listOf(DnsRecordType.NS))),
                    dryRun = false,
                )

                then("the identical upsert keeps the baseline (survives no-op restarts)") {
                    snapshotRepository.getSnapshot(monitor.id)?.records.shouldNotBeNull().shouldContainExactly(records)
                }
            }
        }

        given("the side effects of an import") {

            `when`("a real import upserts and deletes monitors of every type") {
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                val toDelete = createHttpMonitor(httpMonitorRepository, monitorName = "http-to-delete")
                delay(1000.milliseconds)

                then("every affected monitor is announced and the status page caches are dropped") {
                    monitorImporter.batchImportMonitors(
                        httpMonitorConfigs = listOf(httpAdapter("http-kept")),
                        pushMonitorConfigs = listOf(pushAdapter("push-kept")),
                        icmpMonitorConfigs = listOf(icmpAdapter("icmp-kept")),
                        tcpMonitorConfigs = listOf(tcpAdapter("tcp-kept")),
                        dnsMonitorConfigs = listOf(dnsAdapter("dns-kept")),
                        dockerMonitorConfigs = emptyList(),
                        dryRun = false,
                    )

                    val httpKept = httpMonitorRepository.findByName("http-kept").shouldNotBeNull()
                    val pushKept = pushMonitorRepository.findByName("push-kept").shouldNotBeNull()
                    val icmpKept = icmpMonitorRepository.findByName("icmp-kept").shouldNotBeNull()
                    val tcpKept = tcpMonitorRepository.findByName("tcp-kept").shouldNotBeNull()
                    val dnsKept = dnsMonitorRepository.findByName("dns-kept").shouldNotBeNull()

                    subscriber.awaitCount(6).values() shouldContainExactlyInAnyOrder listOf(
                        MonitorUpdateEvent(NumericMonitorID(MonitorType.HTTP_SSL, httpKept.id)),
                        MonitorUpdateEvent(NumericMonitorID(MonitorType.PUSH, pushKept.id)),
                        MonitorUpdateEvent(NumericMonitorID(MonitorType.ICMP, icmpKept.id)),
                        MonitorUpdateEvent(NumericMonitorID(MonitorType.TCP, tcpKept.id)),
                        MonitorUpdateEvent(NumericMonitorID(MonitorType.DNS, dnsKept.id)),
                        MonitorDeleteEvent(NumericMonitorID(MonitorType.HTTP_SSL, toDelete.id)),
                    )
                    verify(exactly = 1) { getMock(statusPageCacheInvalidator).invalidateAllCaches() }
                }
            }

            `when`("a single type is imported through its own entry point") {
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                delay(1000.milliseconds)

                then("the change is announced the same way as from a batch import") {
                    monitorImporter.importIcmpMonitorConfigs(listOf(icmpAdapter("icmp-announced")), dryRun = false)

                    val imported = icmpMonitorRepository.findByName("icmp-announced").shouldNotBeNull()

                    subscriber.awaitCount(1).values() shouldContainExactlyInAnyOrder listOf(
                        MonitorUpdateEvent(NumericMonitorID(MonitorType.ICMP, imported.id)),
                    )
                    verify(exactly = 1) { getMock(statusPageCacheInvalidator).invalidateAllCaches() }
                }
            }

            `when`("a dry-run import would change everything") {
                val subscriber = TestSubscriber<MonitorLifecycleEvent>()
                eventDispatcher.subscribeToMonitorLifecycleEvents { it.forwardToSubscriber(subscriber) }
                val http = createHttpMonitor(httpMonitorRepository, monitorName = "dry-run-untouched")
                val push = createPushMonitor(pushMonitorRepository, monitorName = "dry-run-push")
                latencyLogRepository.insertLatencyForMonitor(http.id, 100)
                createPendingFailure(dslContext, push.id)
                delay(1000.milliseconds)

                then("nothing is announced, no cache is dropped and the derived data is rolled back with the rest") {
                    monitorImporter.batchImportMonitors(
                        httpMonitorConfigs = listOf(httpAdapter("dry-run-untouched", latencyHistoryEnabled = false)),
                        pushMonitorConfigs = listOf(pushAdapter("dry-run-push", heartbeatInterval = 900)),
                        icmpMonitorConfigs = emptyList(),
                        tcpMonitorConfigs = emptyList(),
                        dnsMonitorConfigs = emptyList(),
                        dockerMonitorConfigs = emptyList(),
                        dryRun = true,
                    )

                    subscriber.values().shouldBeEmpty()
                    verify(exactly = 0) { getMock(statusPageCacheInvalidator).invalidateAllCaches() }
                    latencyLogRepository.fetchLastByMonitorId(http.id).shouldNotBeNull()
                    pendingFailureCountOf(push.id) shouldBe 1L
                }
            }

            `when`("an import turns the latency and the metrics history off") {
                val http = createHttpMonitor(httpMonitorRepository, monitorName = "http-history")
                val icmp = createIcmpMonitor(icmpMonitorRepository, monitorName = "icmp-history")
                val tcp = createTcpMonitor(tcpMonitorRepository, monitorName = "tcp-history")
                val dns = createDnsMonitor(dnsMonitorRepository, monitorName = "dns-history")
                latencyLogRepository.insertLatencyForMonitor(http.id, 100)
                icmpMetricsLogRepository.insertLog(icmp.id, latencyMs = 100, packetLossPercentage = 0)
                tcpMetricsLogRepository.insertLog(tcp.id, latencyMs = 100)
                dnsMetricsLogRepository.insertLog(dns.id, latencyMs = 100)

                monitorImporter.batchImportMonitors(
                    httpMonitorConfigs = listOf(httpAdapter("http-history", latencyHistoryEnabled = false)),
                    pushMonitorConfigs = emptyList(),
                    icmpMonitorConfigs = listOf(icmpAdapter("icmp-history", metricsHistoryEnabled = false)),
                    tcpMonitorConfigs = listOf(tcpAdapter("tcp-history", metricsHistoryEnabled = false)),
                    dnsMonitorConfigs = listOf(dnsAdapter("dns-history", metricsHistoryEnabled = false)),
                    dockerMonitorConfigs = emptyList(),
                    dryRun = false,
                )

                then("the logs that are not reachable anymore are deleted") {
                    latencyLogRepository.fetchLastByMonitorId(http.id).shouldBeNull()
                    icmpMetricsLogRepository.fetchLastByMonitorId(icmp.id).shouldBeNull()
                    tcpMetricsLogRepository.fetchLastByMonitorId(tcp.id).shouldBeNull()
                    dnsMetricsLogRepository.fetchLastByMonitorId(dns.id).shouldBeNull()
                }
            }

            `when`("an import leaves the latency and the metrics history on") {
                val http = createHttpMonitor(httpMonitorRepository, monitorName = "http-history-kept")
                val icmp = createIcmpMonitor(icmpMonitorRepository, monitorName = "icmp-history-kept")
                val tcp = createTcpMonitor(tcpMonitorRepository, monitorName = "tcp-history-kept")
                val dns = createDnsMonitor(dnsMonitorRepository, monitorName = "dns-history-kept")
                latencyLogRepository.insertLatencyForMonitor(http.id, 100)
                icmpMetricsLogRepository.insertLog(icmp.id, latencyMs = 100, packetLossPercentage = 0)
                tcpMetricsLogRepository.insertLog(tcp.id, latencyMs = 100)
                dnsMetricsLogRepository.insertLog(dns.id, latencyMs = 100)

                monitorImporter.batchImportMonitors(
                    httpMonitorConfigs = listOf(httpAdapter("http-history-kept")),
                    pushMonitorConfigs = emptyList(),
                    icmpMonitorConfigs = listOf(icmpAdapter("icmp-history-kept")),
                    tcpMonitorConfigs = listOf(tcpAdapter("tcp-history-kept")),
                    dnsMonitorConfigs = listOf(dnsAdapter("dns-history-kept")),
                    dockerMonitorConfigs = emptyList(),
                    dryRun = false,
                )

                then("the already recorded logs are kept") {
                    latencyLogRepository.fetchLastByMonitorId(http.id).shouldNotBeNull()
                    icmpMetricsLogRepository.fetchLastByMonitorId(icmp.id).shouldNotBeNull()
                    tcpMetricsLogRepository.fetchLastByMonitorId(tcp.id).shouldNotBeNull()
                    dnsMetricsLogRepository.fetchLastByMonitorId(dns.id).shouldNotBeNull()
                }
            }

            `when`("an import changes the failure counting settings of an existing push monitor") {
                monitorImporter.importPushMonitorConfigs(listOf(pushAdapter("push-recounted")), dryRun = false)
                val monitor = pushMonitorRepository.findByName("push-recounted").shouldNotBeNull()
                createPendingFailure(dslContext, monitor.id)

                monitorImporter.importPushMonitorConfigs(
                    listOf(pushAdapter("push-recounted", failureCountThreshold = 5)),
                    dryRun = false,
                )

                then("the recorded failures are dropped, because they are not comparable to the new settings") {
                    pendingFailureCountOf(monitor.id).shouldBeNull()
                }
            }

            `when`("an import turns the heartbeat history of push monitors off, or leaves it on") {
                monitorImporter.importPushMonitorConfigs(
                    listOf(
                        pushAdapter("push-history-off", heartbeatHistoryEnabled = true),
                        pushAdapter("push-history-kept", heartbeatHistoryEnabled = true),
                    ),
                    dryRun = false,
                )
                val turnedOff = pushMonitorRepository.findByName("push-history-off").shouldNotBeNull()
                val kept = pushMonitorRepository.findByName("push-history-kept").shouldNotBeNull()
                createPushHeartbeatLogRecord(dslContext, turnedOff.id)
                createPushHeartbeatLogRecord(dslContext, kept.id)

                monitorImporter.importPushMonitorConfigs(
                    listOf(
                        pushAdapter("push-history-off", heartbeatHistoryEnabled = false),
                        pushAdapter("push-history-kept", heartbeatHistoryEnabled = true),
                    ),
                    dryRun = false,
                )

                then("only the history that is turned off is deleted") {
                    dslContext.fetchCount(PUSH_HEARTBEAT_LOG, PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(turnedOff.id)) shouldBe 0
                    dslContext.fetchCount(PUSH_HEARTBEAT_LOG, PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(kept.id)) shouldBe 1
                }
            }

            `when`("imports create a disabled push monitor with a heartbeat history, then enable and disable it") {
                listOf(false, true, false, true).forEach { enabled ->
                    monitorImporter.importPushMonitorConfigs(
                        listOf(pushAdapter("push-resumed", heartbeatHistoryEnabled = true, enabled = enabled)),
                        dryRun = false,
                    )
                }
                val resumed = pushMonitorRepository.findByName("push-resumed").shouldNotBeNull()

                then("they record that the monitor started with a pause, then each time it was resumed and paused") {
                    dslContext.select(PUSH_HEARTBEAT_LOG.TYPE)
                        .from(PUSH_HEARTBEAT_LOG)
                        .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(resumed.id))
                        .orderBy(PUSH_HEARTBEAT_LOG.ID)
                        .fetch(PUSH_HEARTBEAT_LOG.TYPE) shouldContainExactly listOf(
                        PushHeartbeatType.PAUSED,
                        PushHeartbeatType.RESUMED,
                        PushHeartbeatType.PAUSED,
                        PushHeartbeatType.RESUMED,
                    )
                }
            }

            `when`("an import leaves out a push monitor with a heartbeat history") {
                monitorImporter.importPushMonitorConfigs(
                    listOf(pushAdapter("push-removed", heartbeatHistoryEnabled = true)),
                    dryRun = false,
                )
                val removed = pushMonitorRepository.findByName("push-removed").shouldNotBeNull()
                createPushHeartbeatLogRecord(dslContext, removed.id)

                monitorImporter.importPushMonitorConfigs(emptyList(), dryRun = false)

                then("the monitor is deleted, together with its heartbeat history") {
                    pushMonitorRepository.findById(removed.id, null).shouldBeNull()
                    dslContext.fetchCount(PUSH_HEARTBEAT_LOG, PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(removed.id)) shouldBe 0
                }
            }

            `when`("an import leaves the failure counting settings of an existing push monitor intact") {
                monitorImporter.importPushMonitorConfigs(listOf(pushAdapter("push-untouched")), dryRun = false)
                val monitor = pushMonitorRepository.findByName("push-untouched").shouldNotBeNull()
                createPendingFailure(dslContext, monitor.id, failureCount = 2)

                monitorImporter.importPushMonitorConfigs(listOf(pushAdapter("push-untouched")), dryRun = false)

                then("the recorded failures survive the import") {
                    pendingFailureCountOf(monitor.id) shouldBe 2L
                }
            }
        }
    }

    private fun pendingFailureCountOf(monitorId: Long): Long? = dslContext
        .selectFrom(PENDING_FAILURE)
        .where(PENDING_FAILURE.MONITOR_ID.eq(monitorId))
        .fetchOne()
        ?.failureCount

    @MockBean(StatusPageCacheInvalidator::class)
    fun statusPageCacheInvalidatorMock(): StatusPageCacheInvalidator = mockk(relaxUnitFun = true)

    private fun dnsAdapter(
        name: String,
        recordMatchers: List<DnsRecordMatcher> = emptyList(),
        driftRecordTypes: List<DnsRecordType> = emptyList(),
        metricsHistoryEnabled: Boolean = true,
    ) = DnsMonitorImportAdapter(
        DnsMonitorExportDto(
            name = name,
            host = "example.com",
            resolverHost = "1.1.1.1",
            resolverPort = 5353,
            transport = DnsTransport.TCP,
            recordMatchers = recordMatchers,
            expectedResponseCode = DnsResponseCode.NOERROR,
            driftDetectionEnabled = true,
            driftRecordTypes = driftRecordTypes,
            uptimeCheckInterval = 60,
            timeoutMs = 5000,
            latencyThresholdMs = 250,
            failureCountThreshold = 2,
            enabled = true,
            integrations = emptySet(),
            metricsHistoryEnabled = metricsHistoryEnabled,
            category = null,
            ignoreConnectivityCheck = false,
        )
    )

    private fun httpAdapter(
        name: String,
        latencyHistoryEnabled: Boolean = true,
        proxy: String? = null,
    ) = HttpMonitorImportAdapter(
        HttpMonitorExportDto(
            name = name,
            proxy = proxy,
            url = "https://example.com",
            sensitiveUrl = false,
            uptimeCheckInterval = 60,
            enabled = true,
            sslCheckEnabled = true,
            latencyHistoryEnabled = latencyHistoryEnabled,
            requestMethod = HttpMethod.GET,
            followRedirects = true,
            forceNoCache = true,
            sslExpiryThreshold = 30,
            failureCountThreshold = 1,
            integrations = emptySet(),
            expectedStatusCodes = emptySet(),
            responseTimeThresholdMillis = null,
            expectedKeyword = null,
            expectedKeywordCaseSensitive = false,
            expectedKeywordNegated = false,
            requestHeaders = emptyMap(),
            expectedHeaders = emptyMap(),
            requestBody = null,
            category = null,
            ignoreConnectivityCheck = false,
        )
    )

    private fun tcpAdapter(
        name: String,
        metricsHistoryEnabled: Boolean = true,
        proxy: String? = null,
    ) = TcpMonitorImportAdapter(
        TcpMonitorExportDto(
            name = name,
            host = "1.2.3.4",
            port = 8080,
            uptimeCheckInterval = 60,
            timeoutMs = 5000,
            latencyThresholdMs = 250,
            failureCountThreshold = 1,
            enabled = true,
            integrations = emptySet(),
            metricsHistoryEnabled = metricsHistoryEnabled,
            category = null,
            ignoreConnectivityCheck = false,
            proxy = proxy,
        )
    )

    private fun pushAdapter(
        name: String,
        heartbeatInterval: Long = 60,
        gracePeriod: Long = 30,
        failureCountThreshold: Long = 1,
        heartbeatHistoryEnabled: Boolean = false,
        enabled: Boolean = true,
    ) = PushMonitorImportAdapter(
        PushMonitorExportDto(
            name = name,
            heartbeatInterval = heartbeatInterval,
            gracePeriod = gracePeriod,
            clientSecret = "secret-of-$name",
            enabled = enabled,
            integrations = emptySet(),
            failureCountThreshold = failureCountThreshold,
            category = null,
            ignoreConnectivityCheck = false,
            heartbeatHistoryEnabled = heartbeatHistoryEnabled,
        )
    )

    private fun icmpAdapter(name: String, metricsHistoryEnabled: Boolean = true) = IcmpMonitorImportAdapter(
        IcmpMonitorExportDto(
            name = name,
            host = "1.2.3.4",
            uptimeCheckInterval = 60,
            packetCount = 4,
            timeoutSeconds = 5,
            packetLossThreshold = 50,
            failureCountThreshold = 1,
            enabled = true,
            integrations = emptySet(),
            metricsHistoryEnabled = metricsHistoryEnabled,
            category = null,
            ignoreConnectivityCheck = false,
        )
    )

    private fun dockerAdapter(
        name: String,
        displayName: String? = null,
        dockerHost: String = "local",
        metricsHistoryEnabled: Boolean = true,
        restartAlertEnabled: Boolean = false,
        metaValues: Map<String, String> = emptyMap(),
    ) = DockerMonitorImportAdapter(
        DockerMonitorExportDto(
            name = name,
            displayName = displayName,
            metaValues = metaValues,
            dockerHost = dockerHost,
            container = "my-app",
            uptimeCheckInterval = 60,
            timeoutMs = 5000,
            failureCountThreshold = 1,
            enabled = true,
            integrations = emptySet(),
            metricsHistoryEnabled = metricsHistoryEnabled,
            restartAlertEnabled = restartAlertEnabled,
            category = null,
            ignoreConnectivityCheck = true,
        )
    )
}
