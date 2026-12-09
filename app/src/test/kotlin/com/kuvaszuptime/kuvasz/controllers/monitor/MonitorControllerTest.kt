package com.kuvaszuptime.kuvasz.controllers.monitor

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.enums.DnsResponseCode
import com.kuvaszuptime.kuvasz.jooq.enums.DnsTransport
import com.kuvaszuptime.kuvasz.jooq.enums.HttpMethod
import com.kuvaszuptime.kuvasz.mocks.createDnsMonitor
import com.kuvaszuptime.kuvasz.mocks.createDockerMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createIcmpMonitor
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createTcpMonitor
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.models.dto.ValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.importing.MonitorImportResultDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.dns.DnsMonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.dns.DnsMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.docker.DockerMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.tcp.TcpMonitorExportDto
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationType
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsMatchType
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordMatcher
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordType
import com.kuvaszuptime.kuvasz.models.monitor.dns.recordMatchersAsList
import com.kuvaszuptime.kuvasz.models.monitor.http.expectedHeadersAsMap
import com.kuvaszuptime.kuvasz.models.monitor.http.requestHeadersAsMap
import com.kuvaszuptime.kuvasz.models.monitor.metaValuesAsMap
import com.kuvaszuptime.kuvasz.repositories.DnsMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.DockerMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.TcpMonitorRepository
import com.kuvaszuptime.kuvasz.services.check.http.HttpCheckScheduler
import com.kuvaszuptime.kuvasz.testutils.PROXIES
import com.kuvaszuptime.kuvasz.util.getBodyAs
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.inspectors.forOne
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.http.client.multipart.MultipartBody
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import kotlinx.coroutines.reactive.awaitFirst
import tools.jackson.databind.node.ObjectNode
import tools.jackson.dataformat.yaml.YAMLMapper
import tools.jackson.module.kotlin.convertValue

@MicronautTest(environments = ["full-integrations-setup", PROXIES])
class MonitorControllerTest(
    @param:Client("/") private val client: HttpClient,
    private val httpMonitorRepository: HttpMonitorRepository,
    private val pushMonitorRepository: PushMonitorRepository,
    private val icmpMonitorRepository: IcmpMonitorRepository,
    private val tcpMonitorRepository: TcpMonitorRepository,
    private val dnsMonitorRepository: DnsMonitorRepository,
    private val dockerMonitorRepository: DockerMonitorRepository,
    private val yamlMapper: YAMLMapper,
    private val httpCheckScheduler: HttpCheckScheduler,
) : DatabaseBehaviorSpec() {

    init {
        fun buildYamlImportContent(
            httpMonitors: List<HttpMonitorExportDto> = emptyList(),
            pushMonitors: List<PushMonitorExportDto> = emptyList(),
            icmpMonitors: List<IcmpMonitorExportDto> = emptyList(),
            tcpMonitors: List<TcpMonitorExportDto> = emptyList(),
            dnsMonitors: List<DnsMonitorExportDto> = emptyList(),
        ): ByteArray {
            val content = mapOf(
                "http-monitors" to httpMonitors,
                "push-monitors" to pushMonitors,
                "icmp-monitors" to icmpMonitors,
                "tcp-monitors" to tcpMonitors,
                "dns-monitors" to dnsMonitors,
            )

            return yamlMapper.writeValueAsBytes(content)
        }

        fun proxiedExportDto(name: String, proxy: String) = HttpMonitorExportDto(
            name = name,
            url = "https://example.com",
            sensitiveUrl = false,
            uptimeCheckInterval = 60,
            enabled = true,
            sslCheckEnabled = false,
            latencyHistoryEnabled = true,
            requestMethod = HttpMethod.GET,
            followRedirects = true,
            proxy = proxy,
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
        )

        fun proxiedTcpExportDto(name: String, proxy: String) = TcpMonitorExportDto(
            name = name,
            host = "db.internal",
            port = 5432,
            uptimeCheckInterval = 60,
            timeoutMs = 5000,
            latencyThresholdMs = null,
            failureCountThreshold = 1,
            enabled = true,
            integrations = emptySet(),
            metricsHistoryEnabled = true,
            proxy = proxy,
        )

        given("MonitorController's getMonitorsExport() endpoint") {
            `when`("there are monitors in the database") {
                val httpMonitor = createHttpMonitor(
                    httpMonitorRepository,
                    monitorName = "irrelevant",
                )
                val httpMonitor2 = createHttpMonitor(
                    httpMonitorRepository,
                    enabled = false,
                    sensitiveUrl = true,
                    uptimeCheckInterval = 23234,
                    monitorName = "irrelevant2",
                    crossOriginHeaderPropagation = true,
                    proxy = "corporate-egress",
                    sslExpiryThreshold = 15,
                    failureCountThreshold = 5,
                    expectedStatusCodes = setOf(200, 404),
                    responseTimeThresholdMillis = 1400,
                    expectedKeyword = "somethingExpected",
                    expectedKeywordCaseSensitive = true,
                    expectedKeywordNegated = false,
                    requestHeaders = mapOf(
                        "X-Test-Header" to "TestValue",
                        "1-Starts-With-Number" to "Value1",
                        "Header-With-Ending-Dash-" to "Value2",
                        "X_Underscore_Header" to "ValueWithUnderscores",
                        "-Starts-With-dash" to "DashValue",
                        "!Special#$%&'*+." to "SymbolsValue",
                        "!#$%&'*+." to "SymbolsOnlyValue",
                        "\$NotAVariable" to "ValueWithEscapedMoney",
                        "MY-FANCY-`HEADER`" to "ValueWithBackticks"
                    ),
                    expectedHeaders = mapOf(
                        "X-Expected-Header" to "ExpectedValue",
                        "1-Starts-With-Number" to "Value1",
                        "Header-With-Ending-Dash-" to "Value2",
                        "X_Underscore_Header" to "ValueWithUnderscores",
                        "-Starts-With-dash" to "DashValue",
                        "!Special#$%&'*+." to "SymbolsValue",
                        "!#$%&'*+." to "SymbolsOnlyValue",
                        "\$NotAVariable" to "ValueWithEscapedMoney",
                        "MY-FANCY-`HEADER`" to "ValueWithBackticks"
                    ),
                    requestBody = "{\"key\": \"value\"}",
                    integrations = listOf(
                        IntegrationID(IntegrationType.SLACK, "disabled"),
                        IntegrationID(IntegrationType.DISCORD, "global"),
                    )
                )
                val pushMonitor = createPushMonitor(
                    pushMonitorRepository,
                    monitorName = "irrelevant3",
                    integrations = listOf(
                        IntegrationID(IntegrationType.EMAIL, "Global-343"),
                        IntegrationID(IntegrationType.PAGERDUTY, "global"),
                    )
                )
                val pushMonitor2 = createPushMonitor(
                    pushMonitorRepository,
                    enabled = false,
                    heartbeatInterval = 12345,
                    monitorName = "irrelevant4",
                    gracePeriod = 54321,
                    clientSecret = "ab".repeat(18),
                    failureCountThreshold = 3,
                    heartbeatHistoryEnabled = true,
                )
                val icmpMonitor = createIcmpMonitor(
                    icmpMonitorRepository,
                    monitorName = "irrelevant5",
                    integrations = listOf(
                        IntegrationID(IntegrationType.SLACK, "global"),
                        IntegrationID(IntegrationType.EMAIL, "global"),
                    ),
                )
                val icmpMonitor2 = createIcmpMonitor(
                    icmpMonitorRepository,
                    enabled = false,
                    host = "example.com",
                    monitorName = "irrelevant6",
                    uptimeCheckInterval = 120,
                    packetCount = 5,
                    timeoutSeconds = 10,
                    packetLossThreshold = 50,
                    failureCountThreshold = 3L,
                    metricsHistoryEnabled = false,
                )
                val tcpMonitor = createTcpMonitor(
                    tcpMonitorRepository,
                    monitorName = "irrelevant7",
                    port = 5432,
                    integrations = listOf(
                        IntegrationID(IntegrationType.SLACK, "global"),
                        IntegrationID(IntegrationType.EMAIL, "global"),
                    ),
                )
                val tcpMonitor2 = createTcpMonitor(
                    tcpMonitorRepository,
                    enabled = false,
                    host = "example.com",
                    port = 6379,
                    monitorName = "irrelevant8",
                    uptimeCheckInterval = 120,
                    timeoutMs = 10000,
                    latencyThresholdMs = 250,
                    failureCountThreshold = 3L,
                    metricsHistoryEnabled = false,
                    proxy = "office-network",
                )
                val dnsMonitor = createDnsMonitor(
                    dnsMonitorRepository,
                    monitorName = "irrelevant9",
                    integrations = listOf(
                        IntegrationID(IntegrationType.SLACK, "global"),
                        IntegrationID(IntegrationType.EMAIL, "global"),
                    ),
                )
                val dnsMonitor2 = createDnsMonitor(
                    dnsMonitorRepository,
                    enabled = false,
                    host = "example.com",
                    monitorName = "irrelevant10",
                    uptimeCheckInterval = 120,
                    resolverHost = "1.1.1.1",
                    resolverPort = 5353,
                    transport = DnsTransport.TCP,
                    recordMatchers = listOf(DnsRecordMatcher(DnsRecordType.A, DnsMatchType.EXACT, "1.2.3.4")),
                    expectedResponseCode = DnsResponseCode.NXDOMAIN,
                    includeAllSections = true,
                    driftDetectionEnabled = true,
                    driftRecordTypes = listOf(DnsRecordType.NS, DnsRecordType.MX),
                    timeoutMs = 10000,
                    latencyThresholdMs = 250,
                    failureCountThreshold = 3L,
                    metricsHistoryEnabled = false,
                )
                val dockerMonitor = createDockerMonitor(
                    dockerMonitorRepository,
                    monitorName = "irrelevant11",
                    displayName = "Exported container",
                    metaValues = mapOf("env" to "production", "customerId" to "acme"),
                    container = "exported-app",
                    restartAlertEnabled = true,
                    category = "Containers",
                )

                val request = HttpRequest.GET<Any>("/api/v2/monitors/export/yaml").accept(MediaType.APPLICATION_YAML)

                then("it should export them in YAML format") {
                    val response = client.exchange(request).awaitFirst()
                    val responseBody = response.getBody(ByteArray::class.java).get()

                    response.status shouldBe HttpStatus.OK
                    with(response.headers[HttpHeaders.CONTENT_DISPOSITION]) {
                        this shouldContain "attachment;"
                        this shouldContain Regex("filename=\"kuvasz-monitors-export-\\d+\\.yml\"")
                    }
                    response.headers[HttpHeaders.CONTENT_TYPE] shouldBe MediaType.APPLICATION_YAML
                    response.headers[HttpHeaders.CACHE_CONTROL] shouldBe "no-store"

                    val exportedHttpMonitorsRaw = yamlMapper.readTree(responseBody)["http-monitors"].shouldNotBeNull()
                    val parsedHttpMonitors =
                        yamlMapper.convertValue<List<HttpMonitorExportDto>>(exportedHttpMonitorsRaw).shouldNotBeEmpty()

                    parsedHttpMonitors.size shouldBe 2
                    parsedHttpMonitors.forOne { firstMonitor ->
                        firstMonitor.name shouldBe httpMonitor.name
                        firstMonitor.url shouldBe httpMonitor.url
                        firstMonitor.sensitiveUrl shouldBe httpMonitor.sensitiveUrl
                        firstMonitor.uptimeCheckInterval shouldBe httpMonitor.uptimeCheckInterval
                        firstMonitor.enabled shouldBe httpMonitor.enabled
                        firstMonitor.ignoreConnectivityCheck shouldBe httpMonitor.ignoreConnectivityCheck
                        firstMonitor.sslCheckEnabled shouldBe httpMonitor.sslCheckEnabled
                        firstMonitor.requestMethod shouldBe httpMonitor.requestMethod
                        firstMonitor.latencyHistoryEnabled shouldBe httpMonitor.metricsHistoryEnabled
                        firstMonitor.forceNoCache shouldBe httpMonitor.forceNoCache
                        firstMonitor.followRedirects shouldBe httpMonitor.followRedirects
                        firstMonitor.crossOriginHeaderPropagation shouldBe httpMonitor.crossOriginHeaderPropagation
                        firstMonitor.proxy shouldBe null
                        firstMonitor.sslExpiryThreshold shouldBe httpMonitor.sslExpiryThreshold
                        firstMonitor.failureCountThreshold shouldBe httpMonitor.failureCountThreshold
                    }
                    parsedHttpMonitors.forOne { secondMonitor ->
                        secondMonitor.name shouldBe httpMonitor2.name
                        secondMonitor.url shouldBe httpMonitor2.url
                        secondMonitor.sensitiveUrl shouldBe httpMonitor2.sensitiveUrl
                        secondMonitor.uptimeCheckInterval shouldBe httpMonitor2.uptimeCheckInterval
                        secondMonitor.enabled shouldBe httpMonitor2.enabled
                        secondMonitor.ignoreConnectivityCheck shouldBe httpMonitor2.ignoreConnectivityCheck
                        secondMonitor.sslCheckEnabled shouldBe httpMonitor2.sslCheckEnabled
                        secondMonitor.requestMethod shouldBe httpMonitor2.requestMethod
                        secondMonitor.latencyHistoryEnabled shouldBe httpMonitor2.metricsHistoryEnabled
                        secondMonitor.forceNoCache shouldBe httpMonitor2.forceNoCache
                        secondMonitor.followRedirects shouldBe httpMonitor2.followRedirects
                        secondMonitor.crossOriginHeaderPropagation shouldBe true
                        secondMonitor.proxy shouldBe "corporate-egress"
                        secondMonitor.sslExpiryThreshold shouldBe httpMonitor2.sslExpiryThreshold
                        secondMonitor.failureCountThreshold shouldBe httpMonitor2.failureCountThreshold
                        secondMonitor.expectedStatusCodes shouldBe httpMonitor2.expectedStatusCodes.toSet()
                        secondMonitor.responseTimeThresholdMillis shouldBe httpMonitor2.responseTimeThresholdMillis
                        secondMonitor.expectedKeyword shouldBe httpMonitor2.expectedKeyword
                        secondMonitor.expectedKeywordCaseSensitive shouldBe httpMonitor2.expectedKeywordCaseSensitive
                        secondMonitor.expectedKeywordNegated shouldBe httpMonitor2.expectedKeywordNegated
                        secondMonitor.requestHeaders shouldBe httpMonitor2.requestHeadersAsMap()
                        secondMonitor.expectedHeaders shouldBe httpMonitor2.expectedHeadersAsMap()
                        secondMonitor.requestBody shouldBe httpMonitor2.requestBody
                        secondMonitor.integrations shouldContainExactlyInAnyOrder setOf(
                            IntegrationID(IntegrationType.SLACK, "disabled"),
                            IntegrationID(IntegrationType.DISCORD, "global"),
                        )
                    }

                    val exportedPushMonitorsRaw = yamlMapper.readTree(responseBody)["push-monitors"].shouldNotBeNull()
                    val parsedPushMonitors =
                        yamlMapper.convertValue<List<PushMonitorExportDto>>(exportedPushMonitorsRaw).shouldNotBeEmpty()
                    parsedPushMonitors.size shouldBe 2
                    parsedPushMonitors.forOne { firstMonitor ->
                        firstMonitor.name shouldBe pushMonitor.name
                        firstMonitor.heartbeatInterval shouldBe pushMonitor.heartbeatInterval
                        firstMonitor.gracePeriod shouldBe pushMonitor.gracePeriod
                        firstMonitor.clientSecret shouldBe pushMonitor.clientSecret
                        firstMonitor.enabled shouldBe pushMonitor.enabled
                        firstMonitor.ignoreConnectivityCheck shouldBe pushMonitor.ignoreConnectivityCheck
                        firstMonitor.heartbeatHistoryEnabled shouldBe false
                        firstMonitor.failureCountThreshold shouldBe pushMonitor.failureCountThreshold
                        firstMonitor.integrations shouldContainExactlyInAnyOrder setOf(
                            IntegrationID(IntegrationType.EMAIL, "Global-343"),
                            IntegrationID(IntegrationType.PAGERDUTY, "global"),
                        )
                    }
                    parsedPushMonitors.forOne { secondMonitor ->
                        secondMonitor.name shouldBe pushMonitor2.name
                        secondMonitor.heartbeatInterval shouldBe pushMonitor2.heartbeatInterval
                        secondMonitor.gracePeriod shouldBe pushMonitor2.gracePeriod
                        secondMonitor.clientSecret shouldBe pushMonitor2.clientSecret
                        secondMonitor.enabled shouldBe pushMonitor2.enabled
                        secondMonitor.ignoreConnectivityCheck shouldBe pushMonitor2.ignoreConnectivityCheck
                        secondMonitor.heartbeatHistoryEnabled shouldBe true
                        secondMonitor.failureCountThreshold shouldBe pushMonitor2.failureCountThreshold
                        secondMonitor.integrations.shouldBeEmpty()
                    }

                    val exportedIcmpMonitorsRaw = yamlMapper.readTree(responseBody)["icmp-monitors"].shouldNotBeNull()
                    val parsedIcmpMonitors =
                        yamlMapper.convertValue<List<IcmpMonitorExportDto>>(exportedIcmpMonitorsRaw).shouldNotBeEmpty()
                    parsedIcmpMonitors.size shouldBe 2
                    parsedIcmpMonitors.forOne { firstMonitor ->
                        firstMonitor.name shouldBe icmpMonitor.name
                        firstMonitor.host shouldBe icmpMonitor.host
                        firstMonitor.uptimeCheckInterval shouldBe icmpMonitor.uptimeCheckInterval
                        firstMonitor.packetCount shouldBe icmpMonitor.packetCount
                        firstMonitor.timeoutSeconds shouldBe icmpMonitor.timeoutSeconds
                        firstMonitor.packetLossThreshold shouldBe icmpMonitor.packetLossThreshold
                        firstMonitor.failureCountThreshold shouldBe icmpMonitor.failureCountThreshold
                        firstMonitor.enabled shouldBe icmpMonitor.enabled
                        firstMonitor.ignoreConnectivityCheck shouldBe icmpMonitor.ignoreConnectivityCheck
                        firstMonitor.metricsHistoryEnabled shouldBe icmpMonitor.metricsHistoryEnabled
                        firstMonitor.integrations shouldContainExactlyInAnyOrder setOf(
                            IntegrationID(IntegrationType.SLACK, "global"),
                            IntegrationID(IntegrationType.EMAIL, "global"),
                        )
                    }
                    parsedIcmpMonitors.forOne { secondMonitor ->
                        secondMonitor.name shouldBe icmpMonitor2.name
                        secondMonitor.host shouldBe icmpMonitor2.host
                        secondMonitor.uptimeCheckInterval shouldBe icmpMonitor2.uptimeCheckInterval
                        secondMonitor.packetCount shouldBe icmpMonitor2.packetCount
                        secondMonitor.timeoutSeconds shouldBe icmpMonitor2.timeoutSeconds
                        secondMonitor.packetLossThreshold shouldBe icmpMonitor2.packetLossThreshold
                        secondMonitor.failureCountThreshold shouldBe icmpMonitor2.failureCountThreshold
                        secondMonitor.enabled shouldBe icmpMonitor2.enabled
                        secondMonitor.ignoreConnectivityCheck shouldBe icmpMonitor2.ignoreConnectivityCheck
                        secondMonitor.metricsHistoryEnabled shouldBe icmpMonitor2.metricsHistoryEnabled
                        secondMonitor.integrations.shouldBeEmpty()
                    }

                    val exportedTcpMonitorsRaw = yamlMapper.readTree(responseBody)["tcp-monitors"].shouldNotBeNull()
                    val parsedTcpMonitors =
                        yamlMapper.convertValue<List<TcpMonitorExportDto>>(exportedTcpMonitorsRaw).shouldNotBeEmpty()
                    parsedTcpMonitors.size shouldBe 2
                    parsedTcpMonitors.forOne { firstMonitor ->
                        firstMonitor.name shouldBe tcpMonitor.name
                        firstMonitor.host shouldBe tcpMonitor.host
                        firstMonitor.port shouldBe tcpMonitor.port
                        firstMonitor.uptimeCheckInterval shouldBe tcpMonitor.uptimeCheckInterval
                        firstMonitor.timeoutMs shouldBe tcpMonitor.timeoutMs
                        firstMonitor.latencyThresholdMs shouldBe tcpMonitor.latencyThresholdMs
                        firstMonitor.failureCountThreshold shouldBe tcpMonitor.failureCountThreshold
                        firstMonitor.enabled shouldBe tcpMonitor.enabled
                        firstMonitor.ignoreConnectivityCheck shouldBe tcpMonitor.ignoreConnectivityCheck
                        firstMonitor.metricsHistoryEnabled shouldBe tcpMonitor.metricsHistoryEnabled
                        firstMonitor.proxy shouldBe null
                        firstMonitor.integrations shouldContainExactlyInAnyOrder setOf(
                            IntegrationID(IntegrationType.SLACK, "global"),
                            IntegrationID(IntegrationType.EMAIL, "global"),
                        )
                    }
                    parsedTcpMonitors.forOne { secondMonitor ->
                        secondMonitor.name shouldBe tcpMonitor2.name
                        secondMonitor.host shouldBe tcpMonitor2.host
                        secondMonitor.port shouldBe tcpMonitor2.port
                        secondMonitor.uptimeCheckInterval shouldBe tcpMonitor2.uptimeCheckInterval
                        secondMonitor.timeoutMs shouldBe tcpMonitor2.timeoutMs
                        secondMonitor.latencyThresholdMs shouldBe tcpMonitor2.latencyThresholdMs
                        secondMonitor.failureCountThreshold shouldBe tcpMonitor2.failureCountThreshold
                        secondMonitor.enabled shouldBe tcpMonitor2.enabled
                        secondMonitor.ignoreConnectivityCheck shouldBe tcpMonitor2.ignoreConnectivityCheck
                        secondMonitor.metricsHistoryEnabled shouldBe tcpMonitor2.metricsHistoryEnabled
                        secondMonitor.proxy shouldBe "office-network"
                        secondMonitor.integrations.shouldBeEmpty()
                    }

                    val exportedDnsMonitorsRaw = yamlMapper.readTree(responseBody)["dns-monitors"].shouldNotBeNull()
                    val parsedDnsMonitors =
                        yamlMapper.convertValue<List<DnsMonitorExportDto>>(exportedDnsMonitorsRaw).shouldNotBeEmpty()
                    parsedDnsMonitors.size shouldBe 2
                    parsedDnsMonitors.forOne { firstMonitor ->
                        firstMonitor.name shouldBe dnsMonitor.name
                        firstMonitor.host shouldBe dnsMonitor.host
                        firstMonitor.uptimeCheckInterval shouldBe dnsMonitor.uptimeCheckInterval
                        firstMonitor.enabled shouldBe dnsMonitor.enabled
                        firstMonitor.ignoreConnectivityCheck shouldBe dnsMonitor.ignoreConnectivityCheck
                        firstMonitor.metricsHistoryEnabled shouldBe dnsMonitor.metricsHistoryEnabled
                        firstMonitor.includeAllSections shouldBe false
                        firstMonitor.integrations shouldContainExactlyInAnyOrder setOf(
                            IntegrationID(IntegrationType.SLACK, "global"),
                            IntegrationID(IntegrationType.EMAIL, "global"),
                        )
                    }
                    parsedDnsMonitors.forOne { secondMonitor ->
                        secondMonitor.name shouldBe dnsMonitor2.name
                        secondMonitor.host shouldBe dnsMonitor2.host
                        secondMonitor.resolverHost shouldBe dnsMonitor2.resolverHost
                        secondMonitor.resolverPort shouldBe dnsMonitor2.resolverPort
                        secondMonitor.transport shouldBe DnsTransport.TCP
                        secondMonitor.recordMatchers shouldBe dnsMonitor2.recordMatchersAsList()
                        secondMonitor.expectedResponseCode shouldBe DnsResponseCode.NXDOMAIN
                        secondMonitor.includeAllSections shouldBe true
                        secondMonitor.driftDetectionEnabled shouldBe true
                        secondMonitor.driftRecordTypes shouldContainExactly listOf(DnsRecordType.NS, DnsRecordType.MX)
                        secondMonitor.uptimeCheckInterval shouldBe dnsMonitor2.uptimeCheckInterval
                        secondMonitor.timeoutMs shouldBe dnsMonitor2.timeoutMs
                        secondMonitor.latencyThresholdMs shouldBe dnsMonitor2.latencyThresholdMs
                        secondMonitor.failureCountThreshold shouldBe dnsMonitor2.failureCountThreshold
                        secondMonitor.enabled shouldBe dnsMonitor2.enabled
                        secondMonitor.ignoreConnectivityCheck shouldBe dnsMonitor2.ignoreConnectivityCheck
                        secondMonitor.metricsHistoryEnabled shouldBe dnsMonitor2.metricsHistoryEnabled
                        secondMonitor.integrations.shouldBeEmpty()
                    }

                    val exportedDockerMonitorsRaw =
                        yamlMapper.readTree(responseBody)["docker-monitors"].shouldNotBeNull()
                    val parsedDockerMonitor =
                        yamlMapper.convertValue<List<DockerMonitorExportDto>>(exportedDockerMonitorsRaw).single()
                    exportedDockerMonitorsRaw[0]["meta-values"]["customerId"].asString() shouldBe "acme"
                    parsedDockerMonitor shouldBe DockerMonitorExportDto(
                        name = dockerMonitor.name,
                        displayName = "Exported container",
                        metaValues = mapOf("env" to "production", "customerId" to "acme"),
                        dockerHost = dockerMonitor.dockerHost,
                        container = "exported-app",
                        uptimeCheckInterval = dockerMonitor.uptimeCheckInterval,
                        timeoutMs = dockerMonitor.timeoutMs,
                        failureCountThreshold = dockerMonitor.failureCountThreshold,
                        enabled = dockerMonitor.enabled,
                        integrations = emptySet(),
                        metricsHistoryEnabled = dockerMonitor.metricsHistoryEnabled,
                        restartAlertEnabled = true,
                        category = "Containers",
                        ignoreConnectivityCheck = dockerMonitor.ignoreConnectivityCheck,
                    )
                }
            }

            `when`("there are no monitors in the database") {

                val request = HttpRequest.GET<Any>("/api/v2/monitors/export/yaml").accept(MediaType.APPLICATION_YAML)

                then("it should export an empty monitors list in YAML format") {
                    val response = client.exchange(request).awaitFirst()
                    val responseBody = response.getBodyAs<ByteArray>()

                    response.status shouldBe HttpStatus.OK
                    val exportedHttpMonitorsRaw = yamlMapper.readTree(responseBody)["http-monitors"].shouldNotBeNull()
                    yamlMapper.convertValue<List<HttpMonitorExportDto>>(exportedHttpMonitorsRaw).shouldBeEmpty()
                    val exportedPushMonitorsRaw = yamlMapper.readTree(responseBody)["push-monitors"].shouldNotBeNull()
                    yamlMapper.convertValue<List<PushMonitorExportDto>>(exportedPushMonitorsRaw).shouldBeEmpty()
                    val exportedIcmpMonitorsRaw = yamlMapper.readTree(responseBody)["icmp-monitors"].shouldNotBeNull()
                    yamlMapper.convertValue<List<IcmpMonitorExportDto>>(exportedIcmpMonitorsRaw).shouldBeEmpty()
                    val exportedTcpMonitorsRaw = yamlMapper.readTree(responseBody)["tcp-monitors"].shouldNotBeNull()
                    yamlMapper.convertValue<List<TcpMonitorExportDto>>(exportedTcpMonitorsRaw).shouldBeEmpty()
                    val exportedDnsMonitorsRaw = yamlMapper.readTree(responseBody)["dns-monitors"].shouldNotBeNull()
                    yamlMapper.convertValue<List<DnsMonitorExportDto>>(exportedDnsMonitorsRaw).shouldBeEmpty()
                }
            }
        }

        given("MonitorController's importYamlMonitors() endpoint") {

            `when`("a YAML file taken before the newer optional fields existed is uploaded") {
                // A backup from an older version simply doesn't carry the fields at all, so they're stripped from an
                // otherwise valid export here, instead of hand-writing the whole payload
                val currentYaml = buildYamlImportContent(
                    httpMonitors = listOf(
                        HttpMonitorExportDto(
                            name = "legacy-http",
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
                            crossOriginHeaderPropagation = false,
                            category = null,
                            ignoreConnectivityCheck = false,
                        )
                    ),
                    pushMonitors = listOf(
                        PushMonitorExportDto(
                            name = "legacy-push",
                            heartbeatInterval = 60,
                            gracePeriod = 0,
                            clientSecret = "ab".repeat(18),
                            enabled = true,
                            integrations = emptySet(),
                            failureCountThreshold = 1,
                            heartbeatHistoryEnabled = true,
                        )
                    ),
                )
                val legacyYaml = currentYaml.decodeToString()
                    .lineSequence()
                    .filterNot { line ->
                        listOf("ignore-connectivity-check", "display-name", "heartbeat-history-enabled", "meta-values")
                            .any { line.contains(it) }
                    }
                    .joinToString("\n")
                    .toByteArray()

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, legacyYaml)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=false", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should import it, falling back to the defaults of the missing fields") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    with(httpMonitorRepository.findByName("legacy-http").shouldNotBeNull()) {
                        ignoreConnectivityCheck shouldBe MonitorDefaults.IGNORE_CONNECTIVITY_CHECK
                        displayName.shouldBeNull()
                        metaValuesAsMap().shouldBeEmpty()
                    }
                    pushMonitorRepository.findByName("legacy-push").shouldNotBeNull()
                        .heartbeatHistoryEnabled shouldBe PushMonitorDefaults.HEARTBEAT_HISTORY_ENABLED
                }
            }

            `when`("a valid YAML file is uploaded") {
                val existingMonitor = createHttpMonitor(
                    httpMonitorRepository,
                    monitorName = "to-be-deleted",
                )

                val yamlContent = buildYamlImportContent(
                    httpMonitors = listOf(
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
                )

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=false", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should import the monitors and delete missing ones") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    response.body().shouldNotBeNull().dryRun shouldBe false
                    response.body().shouldNotBeNull().perTypeResults shouldHaveSize 1
                    response.body().shouldNotBeNull().perTypeResults.first().monitorType shouldBe MonitorType.HTTP_SSL
                    response.body().shouldNotBeNull().perTypeResults.first().receivedCnt shouldBe 1
                    response.body().shouldNotBeNull().perTypeResults.first().imported shouldContainExactly
                        listOf(MonitorID(MonitorType.HTTP_SSL, "imported-http"))
                    response.body().shouldNotBeNull().perTypeResults.first().deleted shouldContainExactly
                        listOf(MonitorID(MonitorType.HTTP_SSL, "to-be-deleted"))

                    httpMonitorRepository.findById(existingMonitor.id, null) shouldBe null
                    val importedMonitor = httpMonitorRepository.findByName("imported-http").shouldNotBeNull()
                    // The imported monitor must be scheduled for checks immediately, not only after the next restart
                    httpCheckScheduler.getScheduledUptimeChecks()[importedMonitor.id].shouldNotBeNull()
                }
            }

            `when`("an HTTP monitor in the uploaded YAML has no cross-origin header propagation setting") {
                val exportedContent = buildYamlImportContent(
                    httpMonitors = listOf(
                        HttpMonitorExportDto(
                            name = "legacy-http",
                            url = "https://example.com",
                            sensitiveUrl = false,
                            uptimeCheckInterval = 60,
                            enabled = true,
                            sslCheckEnabled = false,
                            latencyHistoryEnabled = true,
                            requestMethod = HttpMethod.GET,
                            followRedirects = true,
                            crossOriginHeaderPropagation = true,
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
                )
                // Simulating a backup that was exported before the setting was introduced
                val legacyContent = yamlMapper.readTree(exportedContent).also { root ->
                    root["http-monitors"].forEach { monitor ->
                        (monitor as ObjectNode).remove("cross-origin-header-propagation").shouldNotBeNull()
                    }
                }.let { yamlMapper.writeValueAsBytes(it) }

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, legacyContent)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=false", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should import the monitor with the default value of the setting") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    httpMonitorRepository.findByName("legacy-http").shouldNotBeNull()
                        .crossOriginHeaderPropagation shouldBe HttpMonitorDefaults.CROSS_ORIGIN_HEADER_PROPAGATION
                }
            }

            `when`("a DNS monitor in the uploaded YAML has no include all sections setting") {
                val exportedContent = buildYamlImportContent(
                    dnsMonitors = listOf(
                        DnsMonitorExportDto(
                            name = "legacy-dns",
                            host = "example.com",
                            resolverHost = null,
                            resolverPort = 53,
                            transport = DnsTransport.UDP,
                            recordMatchers = emptyList(),
                            expectedResponseCode = DnsResponseCode.NOERROR,
                            includeAllSections = true,
                            driftDetectionEnabled = false,
                            driftRecordTypes = emptyList(),
                            uptimeCheckInterval = 60,
                            timeoutMs = 5000,
                            latencyThresholdMs = null,
                            failureCountThreshold = 1,
                            enabled = true,
                            integrations = emptySet(),
                            metricsHistoryEnabled = true,
                        )
                    )
                )
                // Simulating a backup that was exported before the setting was introduced
                val legacyContent = yamlMapper.readTree(exportedContent).also { root ->
                    root["dns-monitors"].forEach { monitor ->
                        (monitor as ObjectNode).remove("include-all-sections").shouldNotBeNull()
                    }
                }.let { yamlMapper.writeValueAsBytes(it) }

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, legacyContent)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=false", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should import the monitor with the default value of the setting") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    dnsMonitorRepository.findByName("legacy-dns").shouldNotBeNull()
                        .includeAllSections shouldBe DnsMonitorDefaults.INCLUDE_ALL_SECTIONS
                }
            }

            `when`("an HTTP monitor in the uploaded YAML is checked through a configured proxy") {
                val yamlContent = buildYamlImportContent(
                    httpMonitors = listOf(proxiedExportDto(name = "proxied-http", proxy = "office-network"))
                )
                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()
                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=false", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should import the monitor with its proxy") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    httpMonitorRepository.findByName("proxied-http").shouldNotBeNull().proxy shouldBe "office-network"
                }
            }

            `when`("an HTTP monitor in the uploaded YAML is checked through a proxy that is not configured") {
                createHttpMonitor(httpMonitorRepository, monitorName = "should-survive")
                val yamlContent = buildYamlImportContent(
                    httpMonitors = listOf(proxiedExportDto(name = "proxied-http", proxy = "not-configured"))
                )
                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()
                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=false", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should reject the whole import, instead of silently checking it over a direct connection") {
                    val response = shouldThrow<HttpClientResponseException> {
                        client.exchange(request, ServiceError::class.java).awaitFirst()
                    }
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.response.getBodyAs<ServiceError>()?.message shouldBe
                        "Non-existing proxy found: not-configured."
                    httpMonitorRepository.findByName("should-survive").shouldNotBeNull()
                    httpMonitorRepository.findByName("proxied-http").shouldBeNull()
                }
            }

            `when`("a TCP monitor in the uploaded YAML is checked through a configured proxy") {
                val yamlContent = buildYamlImportContent(
                    tcpMonitors = listOf(proxiedTcpExportDto(name = "proxied-tcp", proxy = "office-network"))
                )
                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()
                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=false", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should import the monitor with its proxy") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    tcpMonitorRepository.findByName("proxied-tcp").shouldNotBeNull().proxy shouldBe "office-network"
                }
            }

            `when`("a TCP monitor in the uploaded YAML is checked through a proxy that is not configured") {
                createTcpMonitor(tcpMonitorRepository, monitorName = "should-survive")
                val yamlContent = buildYamlImportContent(
                    tcpMonitors = listOf(proxiedTcpExportDto(name = "proxied-tcp", proxy = "not-configured"))
                )
                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()
                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=false", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should reject the whole import, instead of silently checking it over a direct connection") {
                    val response = shouldThrow<HttpClientResponseException> {
                        client.exchange(request, ServiceError::class.java).awaitFirst()
                    }
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.response.getBodyAs<ServiceError>()?.message shouldBe
                        "Non-existing proxy found: not-configured."
                    tcpMonitorRepository.findByName("should-survive").shouldNotBeNull()
                    tcpMonitorRepository.findByName("proxied-tcp").shouldBeNull()
                }
            }

            `when`("dryRun is true") {
                val existingMonitor = createHttpMonitor(
                    httpMonitorRepository,
                    monitorName = "kept-monitor",
                )

                val yamlContent = buildYamlImportContent(
                    httpMonitors = listOf(
                        HttpMonitorExportDto(
                            name = "dry-run-http",
                            url = "https://example.com/dry-run",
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
                )

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=true", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should return the result without changing the database") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    response.body().shouldNotBeNull().dryRun shouldBe true
                    response.body().shouldNotBeNull().perTypeResults shouldHaveSize 1
                    response.body().shouldNotBeNull().perTypeResults.first().monitorType shouldBe MonitorType.HTTP_SSL
                    response.body().shouldNotBeNull().perTypeResults.first().receivedCnt shouldBe 1
                    response.body().shouldNotBeNull().perTypeResults.first().deleted.size shouldBe 1

                    httpMonitorRepository.findById(existingMonitor.id, null)?.name shouldBe existingMonitor.name
                    httpMonitorRepository.findByName("dry-run-http") shouldBe null
                }
            }

            `when`("a valid YAML file contains multiple monitor types") {
                val yamlContent = buildYamlImportContent(
                    httpMonitors = listOf(
                        HttpMonitorExportDto(
                            name = "multi-http",
                            displayName = "Multi HTTP",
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
                    ),
                    pushMonitors = listOf(
                        PushMonitorExportDto(
                            name = "multi-push",
                            displayName = "Multi PUSH",
                            heartbeatInterval = 60,
                            gracePeriod = 30,
                            clientSecret = "ab".repeat(18),
                            enabled = true,
                            integrations = emptySet(),
                            failureCountThreshold = 1,
                            category = null,
                            ignoreConnectivityCheck = false,
                        )
                    ),
                    icmpMonitors = listOf(
                        IcmpMonitorExportDto(
                            name = "multi-icmp",
                            displayName = "Multi ICMP",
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
                    ),
                    tcpMonitors = listOf(
                        TcpMonitorExportDto(
                            name = "multi-tcp",
                            displayName = "Multi TCP",
                            host = "1.2.3.4",
                            port = 5432,
                            uptimeCheckInterval = 60,
                            timeoutMs = 5000,
                            latencyThresholdMs = null,
                            failureCountThreshold = 1,
                            enabled = true,
                            integrations = emptySet(),
                            metricsHistoryEnabled = true,
                            category = null,
                            ignoreConnectivityCheck = false,
                        )
                    ),
                    dnsMonitors = listOf(
                        DnsMonitorExportDto(
                            name = "multi-dns",
                            displayName = "Multi DNS",
                            host = "example.com",
                            resolverHost = "1.1.1.1",
                            resolverPort = 5353,
                            transport = DnsTransport.TCP,
                            recordMatchers = listOf(DnsRecordMatcher(DnsRecordType.A, DnsMatchType.EXACT, "1.2.3.4")),
                            expectedResponseCode = DnsResponseCode.NOERROR,
                            includeAllSections = true,
                            driftDetectionEnabled = true,
                            driftRecordTypes = listOf(DnsRecordType.NS),
                            uptimeCheckInterval = 60,
                            timeoutMs = 5000,
                            latencyThresholdMs = null,
                            failureCountThreshold = 1,
                            enabled = true,
                            integrations = emptySet(),
                            metricsHistoryEnabled = true,
                            category = null,
                            ignoreConnectivityCheck = false,
                        )
                    ),
                )

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=false", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should import all monitor types") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    val perTypeResults = response.body().shouldNotBeNull().perTypeResults
                    perTypeResults shouldHaveSize 5
                    perTypeResults.sumOf { it.receivedCnt } shouldBe 5
                    perTypeResults.map { it.monitorType }.toSet() shouldBe setOf(
                        MonitorType.HTTP_SSL,
                        MonitorType.PUSH,
                        MonitorType.ICMP,
                        MonitorType.TCP,
                        MonitorType.DNS,
                    )

                    httpMonitorRepository.findByName("multi-http").shouldNotBeNull().displayName shouldBe "Multi HTTP"
                    pushMonitorRepository.findByName("multi-push").shouldNotBeNull().displayName shouldBe "Multi PUSH"
                    icmpMonitorRepository.findByName("multi-icmp").shouldNotBeNull().displayName shouldBe "Multi ICMP"
                    tcpMonitorRepository.findByName("multi-tcp").shouldNotBeNull().displayName shouldBe "Multi TCP"
                    dnsMonitorRepository.findByName("multi-dns").shouldNotBeNull().displayName shouldBe "Multi DNS"
                    // The DNS-specific fields, incl. the JSONB matchers, must survive the import
                    val importedDns = dnsMonitorRepository.findByName("multi-dns").shouldNotBeNull()
                    importedDns.transport shouldBe DnsTransport.TCP
                    importedDns.resolverPort shouldBe 5353
                    importedDns.includeAllSections shouldBe true
                    importedDns.driftDetectionEnabled shouldBe true
                    importedDns.driftRecordTypes.toList() shouldContainExactly listOf(DnsRecordType.NS)
                    importedDns.recordMatchersAsList() shouldContainExactly
                        listOf(DnsRecordMatcher(DnsRecordType.A, DnsMatchType.EXACT, "1.2.3.4"))
                }
            }

            `when`("the uploaded file is empty") {
                val multipartBody = MultipartBody.builder()
                    .addPart("file", "empty.yml", MediaType.APPLICATION_YAML_TYPE, ByteArray(0))
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should return 400 bad request") {
                    val response = shouldThrow<HttpClientResponseException> {
                        client.exchange(request, ServiceError::class.java).awaitFirst()
                    }
                    response.status shouldBe HttpStatus.BAD_REQUEST
                }
            }

            `when`("the uploaded YAML does not contain any monitors") {
                val yamlContent = buildYamlImportContent()

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "empty-monitors.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should return 200 with zero counts and not change the database") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    response.body().shouldNotBeNull().perTypeResults.shouldBeEmpty()
                }
            }

            `when`("the uploaded YAML is a null document") {
                val multipartBody = MultipartBody.builder()
                    .addPart("file", "null.yml", MediaType.APPLICATION_YAML_TYPE, "null".toByteArray())
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should return 200 with an empty result and not change the database") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()

                    response.status shouldBe HttpStatus.OK
                    response.body().shouldNotBeNull().perTypeResults.shouldBeEmpty()
                }
            }

            `when`("the uploaded YAML is malformed") {
                val multipartBody = MultipartBody.builder()
                    .addPart("file", "broken.yml", MediaType.APPLICATION_YAML_TYPE, "not: valid: [".toByteArray())
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should return 400 bad request") {
                    val response = shouldThrow<HttpClientResponseException> {
                        client.exchange(request, ServiceError::class.java).awaitFirst()
                    }
                    response.status shouldBe HttpStatus.BAD_REQUEST
                }
            }

            `when`("the uploaded YAML contains an invalid monitor") {
                val yamlContent = buildYamlImportContent(
                    httpMonitors = listOf(
                        HttpMonitorExportDto(
                            name = "",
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
                )

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "invalid-monitor.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should return 400 bad request") {
                    val response = shouldThrow<HttpClientResponseException> {
                        client.exchange(request, ServiceError::class.java).awaitFirst()
                    }
                    response.status shouldBe HttpStatus.BAD_REQUEST
                }
            }

            `when`("the uploaded YAML contains a DNS monitor with a conflicting response code and matchers") {
                val yamlContent = buildYamlImportContent(
                    dnsMonitors = listOf(
                        DnsMonitorExportDto(
                            name = "conflicting-dns",
                            host = "example.com",
                            resolverHost = null,
                            resolverPort = 53,
                            transport = DnsTransport.UDP,
                            recordMatchers = listOf(
                                DnsRecordMatcher(DnsRecordType.A, DnsMatchType.EXACT, "1.2.3.4")
                            ),
                            expectedResponseCode = DnsResponseCode.NXDOMAIN,
                            driftDetectionEnabled = false,
                            driftRecordTypes = emptyList(),
                            uptimeCheckInterval = 60,
                            timeoutMs = 5000,
                            latencyThresholdMs = null,
                            failureCountThreshold = 1,
                            enabled = true,
                            integrations = emptySet(),
                            metricsHistoryEnabled = true,
                            category = null,
                            ignoreConnectivityCheck = false,
                        )
                    ),
                )

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "conflicting-dns.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it should return 400 bad request") {
                    val response = shouldThrow<HttpClientResponseException> {
                        client.exchange(request, ServiceError::class.java).awaitFirst()
                    }
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    dnsMonitorRepository.findByName("conflicting-dns").shouldBeNull()
                }
            }

            `when`("a monitor of any type in the uploaded YAML has an invalid meta value key") {
                val invalidMetaValues = mapOf("not-an-identifier" to "value")
                val http = createHttpMonitor(httpMonitorRepository, monitorName = "invalid-meta-http")
                val push = createPushMonitor(pushMonitorRepository, monitorName = "invalid-meta-push")
                val icmp = createIcmpMonitor(icmpMonitorRepository, monitorName = "invalid-meta-icmp")
                val tcp = createTcpMonitor(tcpMonitorRepository, monitorName = "invalid-meta-tcp")
                val dns = createDnsMonitor(dnsMonitorRepository, monitorName = "invalid-meta-dns")
                val docker = createDockerMonitor(dockerMonitorRepository, monitorName = "invalid-meta-docker")
                val invalidMonitorsByYamlKey = mapOf(
                    "http-monitors" to
                        HttpMonitorExportDto.fromMonitorRecord(http).copy(metaValues = invalidMetaValues),
                    "push-monitors" to
                        PushMonitorExportDto.fromMonitorRecord(push).copy(metaValues = invalidMetaValues),
                    "icmp-monitors" to
                        IcmpMonitorExportDto.fromMonitorRecord(icmp).copy(metaValues = invalidMetaValues),
                    "tcp-monitors" to TcpMonitorExportDto.fromMonitorRecord(tcp).copy(metaValues = invalidMetaValues),
                    "dns-monitors" to DnsMonitorExportDto.fromMonitorRecord(dns).copy(metaValues = invalidMetaValues),
                    "docker-monitors" to
                        DockerMonitorExportDto.fromMonitorRecord(docker).copy(metaValues = invalidMetaValues),
                )

                then("it should return 400 for each of them, and keep the stored meta values") {
                    invalidMonitorsByYamlKey.forEach { (yamlKey, invalidMonitor) ->
                        val multipartBody = MultipartBody.builder()
                            .addPart(
                                "file",
                                "invalid-meta-values.yml",
                                MediaType.APPLICATION_YAML_TYPE,
                                yamlMapper.writeValueAsBytes(mapOf(yamlKey to listOf(invalidMonitor))),
                            )
                            .build()
                        val request = HttpRequest.POST("/api/v2/monitors/import/yaml", multipartBody)
                            .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                            .accept(MediaType.APPLICATION_JSON_TYPE)

                        val ex = shouldThrow<HttpClientResponseException> {
                            client.exchange(request, ServiceError::class.java).awaitFirst()
                        }
                        ex.status shouldBe HttpStatus.BAD_REQUEST
                        ex.message shouldContain ValidationMessages.VALID_META_VALUES
                    }
                    listOf(
                        httpMonitorRepository.findByName(http.name),
                        pushMonitorRepository.findByName(push.name),
                        icmpMonitorRepository.findByName(icmp.name),
                        tcpMonitorRepository.findByName(tcp.name),
                        dnsMonitorRepository.findByName(dns.name),
                        dockerMonitorRepository.findByName(docker.name),
                    ).forEach { it.shouldNotBeNull().metaValuesAsMap().shouldBeEmpty() }
                }
            }

            `when`("a monitor in the uploaded YAML has a target template that can't be resolved") {
                val existing = createHttpMonitor(httpMonitorRepository, monitorName = "keep-me", displayName = "Before")
                val brokenIcmpMonitor = mapOf(
                    "name" to "broken-template-icmp",
                    "host" to "{{ metaValues.missing }}.example.com",
                    "uptime-check-interval" to 60,
                    "packet-count" to 3,
                    "timeout-seconds" to 5,
                    "packet-loss-threshold" to 50,
                    "failure-count-threshold" to 1,
                    "enabled" to true,
                    "metrics-history-enabled" to false,
                    "ignore-connectivity-check" to false,
                    "integrations" to emptyList<String>(),
                    "meta-values" to mapOf("other" to "s3cr3t"),
                )
                val yamlContent = yamlMapper.writeValueAsBytes(
                    mapOf(
                        "http-monitors" to listOf(
                            HttpMonitorExportDto.fromMonitorRecord(existing).copy(displayName = "After")
                        ),
                        "icmp-monitors" to listOf(brokenIcmpMonitor),
                    )
                )

                then("it should return 400 naming the target, and import nothing, with or without a dry run") {
                    listOf(true, false).forEach { dryRun ->
                        val multipartBody = MultipartBody.builder()
                            .addPart("file", "broken-template.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                            .build()
                        val request = HttpRequest.POST("/api/v2/monitors/import/yaml?dryRun=$dryRun", multipartBody)
                            .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                            .accept(MediaType.APPLICATION_JSON_TYPE)

                        val ex = shouldThrow<HttpClientResponseException> {
                            client.exchange(request, ServiceError::class.java).awaitFirst()
                        }
                        ex.status shouldBe HttpStatus.BAD_REQUEST
                        ex.message shouldContain
                            "The host of the monitor [broken-template-icmp] is invalid: it references `missing`"
                        ex.message shouldNotContain "s3cr3t"
                    }
                    httpMonitorRepository.findByName("keep-me").shouldNotBeNull().displayName shouldBe "Before"
                    icmpMonitorRepository.findByName("broken-template-icmp").shouldBeNull()
                }
            }

            `when`("the uploaded YAML references a non-configured integration") {
                createHttpMonitor(httpMonitorRepository, monitorName = "should-not-survive")
                val ghostIntegration = IntegrationID(IntegrationType.SLACK, "does-not-exist")

                val yamlContent = buildYamlImportContent(
                    httpMonitors = listOf(
                        HttpMonitorExportDto(
                            name = "with-bad-integration",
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
                )

                val multipartBody = MultipartBody.builder()
                    .addPart("file", "bad-integration.yml", MediaType.APPLICATION_YAML_TYPE, yamlContent)
                    .build()

                val request = HttpRequest.POST("/api/v2/monitors/import/yaml", multipartBody)
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .accept(MediaType.APPLICATION_JSON_TYPE)

                then("it drops the non-configured integration, reports it as ignored, and imports the monitor") {
                    val response = client.exchange(request, MonitorImportResultDto::class.java).awaitFirst()
                    response.status shouldBe HttpStatus.OK

                    val httpResult = response.body().shouldNotBeNull().perTypeResults
                        .first { it.monitorType == MonitorType.HTTP_SSL }
                    httpResult.imported.size shouldBe 1
                    httpResult.ignoredIntegrations shouldContainExactly listOf(ghostIntegration.toString())

                    httpMonitorRepository.findByName("should-not-survive").shouldBeNull()
                    val imported = httpMonitorRepository.findByName("with-bad-integration").shouldNotBeNull()
                    imported.integrations.toList().shouldBeEmpty()
                }
            }

        }
    }
}
