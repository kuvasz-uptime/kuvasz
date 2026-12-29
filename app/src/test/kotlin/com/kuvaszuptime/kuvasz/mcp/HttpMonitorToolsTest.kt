package com.kuvaszuptime.kuvasz.mcp

import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_HTTP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_HTTP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_HTTP_MONITOR_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_HTTP_MONITOR_STATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_HTTP_MONITORS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_HTTP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.schemas.DeleteResultSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.HttpMonitorDetailsSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.HttpMonitorListSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.HttpMonitorSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.HttpMonitorStatsSchema
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.dto.MonitorValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.ValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorSortField
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationType
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.repositories.HttpLatencyLogRepository
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.testutils.PROXIES
import com.kuvaszuptime.kuvasz.testutils.shouldHaveError
import com.kuvaszuptime.kuvasz.testutils.shouldHaveInputValidationError
import io.kotest.inspectors.forOne
import io.kotest.matchers.collections.shouldHaveSingleElement
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.modelcontextprotocol.client.McpSyncClient
import io.modelcontextprotocol.spec.McpSchema

@MicronautTest(environments = ["full-integrations-setup", PROXIES])
class HttpMonitorToolsTest(
    @param:Client("/") private val client: HttpClient,
    private val httpMonitorRepository: HttpMonitorRepository,
    private val latencyLogRepository: HttpLatencyLogRepository,
    mcpClient: McpSyncClient,
) : McpToolTest(client, mcpClient) {

    init {
        given("the list-http-monitors tool") {

            `when`("list-http-monitors is called with paging, sorting and a name filter") {
                listOf("a-x", "b-x", "c").forEach { createHttpMonitor(httpMonitorRepository, monitorName = it) }
                val response = callToolWithMcpClient(
                    LIST_HTTP_MONITORS,
                    mapOf("name" to "X", "size" to 1, "sortedBy" to "name", "sortOrder" to "desc"),
                )

                then("it should return the requested page of the matching ones, with the totals") {
                    response.isError shouldBe false

                    val list = response.structuredContentAs<HttpMonitorListSchema>().shouldNotBeNull()
                    list.monitors.map { it.name } shouldBe listOf("b-x")
                    list.page shouldBe 1
                    list.size shouldBe 1
                    list.totalCount shouldBe 2
                    list.totalPages shouldBe 2
                }
            }

            `when`("list-http-monitors is called without any args, with more monitors than fit on a page") {
                repeat(26) { createHttpMonitor(httpMonitorRepository) }
                val response = callToolWithMcpClient(LIST_HTTP_MONITORS)

                then("it should return the first page of 25 monitors, with the totals") {
                    val list = response.structuredContentAs<HttpMonitorListSchema>().shouldNotBeNull()
                    list.monitors shouldHaveSize 25
                    list.page shouldBe 1
                    list.size shouldBe 25
                    list.totalCount shouldBe 26
                    list.totalPages shouldBe 2
                }
            }

            `when`("list-http-monitors is called with an unknown sort field or order") {
                val unknownField = callTool(LIST_HTTP_MONITORS, mapOf("sortedBy" to "NOPE"))
                val unknownOrder = callTool(LIST_HTTP_MONITORS, mapOf("sortOrder" to "SIDEWAYS"))

                then("it should return an invalid-params protocol error, listing every valid value") {
                    unknownField.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS)
                    HttpMonitorSortField.entries.forEach { field ->
                        unknownField.error.shouldNotBeNull().message shouldContain "'${field.name}'"
                    }
                    unknownOrder.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, "'ASC', 'DESC'")
                }
            }

            `when`("list-http-monitors is called with a blank sort field and order") {
                listOf("b", "a").forEach { createHttpMonitor(httpMonitorRepository, monitorName = it) }
                val response = callToolWithMcpClient(LIST_HTTP_MONITORS, mapOf("sortedBy" to "", "sortOrder" to " "))

                then("it should ignore them, and sort by name") {
                    response.isError shouldBe false
                    val list = response.structuredContentAs<HttpMonitorListSchema>().shouldNotBeNull()
                    list.monitors.map { it.name } shouldBe listOf("a", "b")
                }
            }

            `when`("list-http-monitors is called with a page or a size below 1") {
                val zeroPage = callTool(LIST_HTTP_MONITORS, mapOf("page" to 0))
                val zeroSize = callTool(LIST_HTTP_MONITORS, mapOf("size" to 0))

                then("it should return an invalid-params protocol error") {
                    zeroPage.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, "at least 1")
                    zeroSize.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, "at least 1")
                }
            }

            `when`("list-http-monitors is called with monitors in the DB") {
                val monitor = createHttpMonitor(httpMonitorRepository, displayName = "Listed label")
                val response = callToolWithMcpClient(LIST_HTTP_MONITORS)

                then("it should return the list in both structured and text content") {
                    response.isError shouldBe false

                    val monitorList = response.structuredContentAs<HttpMonitorListSchema>().shouldNotBeNull()
                    monitorList.monitors.forOne { listed ->
                        listed.name shouldBe monitor.name
                        listed.displayName shouldBe "Listed label"
                    }

                    response.contentAs<HttpMonitorListSchema>() shouldBe monitorList
                }
            }
        }

        given("the get-http-monitor-details tool") {

            `when`("get-http-monitor-details is called with a valid ID") {
                val monitor = createHttpMonitor(
                    httpMonitorRepository,
                    displayName = "Details label",
                    metaValues = mapOf("env" to "mcp"),
                    url = "https://{{ metaValues.env }}.example.com",
                    integrations = listOf(IntegrationID(IntegrationType.SLACK, "test_implicitly_enabled")),
                    crossOriginHeaderPropagation = true,
                    proxy = "corporate-egress",
                )
                val response = callToolWithMcpClient(GET_HTTP_MONITOR_DETAILS, mapOf("monitorId" to monitor.id))

                then("it should return the details in both structured and text content") {
                    response.isError shouldBe false

                    val details = response.structuredContentAs<HttpMonitorDetailsSchema>().shouldNotBeNull()
                    details.id shouldBe monitor.id
                    details.name shouldBe monitor.name
                    details.displayName shouldBe "Details label"
                    details.metaValues shouldBe mapOf("env" to "mcp")
                    details.url shouldBe "https://{{ metaValues.env }}.example.com"
                    details.resolvedUrl shouldBe "https://mcp.example.com"
                    details.ignoreConnectivityCheck shouldBe monitor.ignoreConnectivityCheck
                    details.integrations shouldHaveSingleElement "slack:test_implicitly_enabled"
                    details.crossOriginHeaderPropagation shouldBe true
                    details.proxy shouldBe "corporate-egress"

                    response.contentAs<HttpMonitorDetailsSchema>() shouldBe details
                }
            }

            `when`("get-http-monitor-details is called for a monitor under an active maintenance window") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val window = createMaintenanceWindow(
                    dslContext,
                    name = "http-maintenance",
                    enabled = true,
                    monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name)),
                )
                val response = callToolWithMcpClient(GET_HTTP_MONITOR_DETAILS, mapOf("monitorId" to monitor.id))

                then("it should expose inMaintenance=true and the affecting maintenance window") {
                    response.isError shouldBe false

                    val details = response.structuredContentAs<HttpMonitorDetailsSchema>().shouldNotBeNull()
                    details.inMaintenance shouldBe true
                    details.maintenanceWindows.forOne { expectedWindow ->
                        expectedWindow.id shouldBe window.id
                        expectedWindow.name shouldBe window.name
                        expectedWindow.active shouldBe true
                    }
                }
            }

            `when`("get-http-monitor-details is called with a non-existent ID") {
                val response = callTool(GET_HTTP_MONITOR_DETAILS, mapOf("monitorId" to -999L))

                then("it should return a resource-not-found protocol error with no result") {
                    response.shouldHaveError(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
                }
            }
        }

        given("the create-http-monitor tool") {

            `when`("create-http-monitor is called with a display name") {
                val response = callToolWithMcpClient(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-monitor-with-display-name",
                        "url" to "https://example.com",
                        "uptimeCheckInterval" to 60,
                        "displayName" to "  MCP label  ",
                        "metaValues" to mapOf("env" to "mcp"),
                    )
                )

                then("the created monitor should have the trimmed display name") {
                    response.isError shouldBe false

                    response.structuredContentAs<HttpMonitorSchema>().shouldNotBeNull().displayName shouldBe "MCP label"
                    response.structuredContentAs<HttpMonitorSchema>().shouldNotBeNull()
                        .metaValues shouldBe mapOf("env" to "mcp")
                }
            }

            `when`("create-http-monitor is called with a minimal, valid input") {
                val response = callToolWithMcpClient(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-monitor",
                        "url" to "https://example.com",
                        "uptimeCheckInterval" to 60,
                    )
                )

                then("it should return the created monitor in both structured and text content") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<HttpMonitorSchema>().shouldNotBeNull()) {
                        name shouldBe "mcp-created-monitor"
                        url shouldBe "https://example.com"
                        uptimeCheckInterval shouldBe 60
                        enabled shouldBe true
                        crossOriginHeaderPropagation shouldBe false

                        ignoreConnectivityCheck shouldBe MonitorDefaults.IGNORE_CONNECTIVITY_CHECK
                        metaValues.shouldBeEmpty()

                        response.contentAs<HttpMonitorSchema>() shouldBe this
                    }
                }
            }

            `when`("create-http-monitor is called with a URL template over the meta values") {
                val response = callToolWithMcpClient(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-monitor-with-templated-url",
                        "url" to "https://{{ metaValues.host }}/health",
                        "uptimeCheckInterval" to 60,
                        "metaValues" to mapOf("host" to "example.com"),
                    )
                )

                then("the monitor should be created with the template kept as it is") {
                    response.isError shouldBe false
                    response.structuredContentAs<HttpMonitorSchema>().shouldNotBeNull()
                        .url shouldBe "https://{{ metaValues.host }}/health"
                }
            }

            `when`("create-http-monitor is called with a URL template that references a missing meta value") {
                val response = callTool(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-monitor-with-broken-template",
                        "url" to "https://{{ metaValues.host }}/health",
                        "uptimeCheckInterval" to 60,
                    )
                )

                then("it should return an invalid-params protocol error and not create the monitor") {
                    response.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, "it references `host`")
                    httpMonitorRepository.findByName("mcp-created-monitor-with-broken-template").shouldBeNull()
                }
            }

            `when`("create-http-monitor is called with a URL that is neither a valid URL nor a template") {
                val response = callTool(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-monitor-with-invalid-url",
                        "url" to "not-a-url",
                        "uptimeCheckInterval" to 60,
                    )
                )

                then("it should return an invalid-params protocol error and not create the monitor") {
                    response.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, MonitorValidationMessages.URL_PATTERN)
                    httpMonitorRepository.findByName("mcp-created-monitor-with-invalid-url").shouldBeNull()
                }
            }

            listOf(
                "25" to "Invalid integration ID format: 25. Expected format is 'type:name'.",
                "slack:ghost" to "Non-existing integration ID found: slack:ghost.",
            ).forEach { (integrationId, expectedMessage) ->

                `when`("create-http-monitor is called with '$integrationId' in integrations") {
                    val response = callTool(
                        CREATE_HTTP_MONITOR,
                        mapOf(
                            "name" to "mcp-created-monitor-with-invalid-integration",
                            "url" to "https://example.com",
                            "uptimeCheckInterval" to 60,
                            "integrations" to listOf(integrationId),
                        )
                    )

                    then("it should return an invalid-params protocol error and not create the monitor") {
                        response.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, expectedMessage)
                        httpMonitorRepository.findByName("mcp-created-monitor-with-invalid-integration").shouldBeNull()
                    }
                }
            }

            `when`("create-http-monitor is called with an invalid meta value key") {
                val response = callTool(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-monitor-with-invalid-meta-values",
                        "url" to "https://example.com",
                        "uptimeCheckInterval" to 60,
                        "metaValues" to mapOf("not-an-identifier" to "value"),
                    )
                )

                then("it should return an invalid-params protocol error and not create the monitor") {
                    response.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, ValidationMessages.VALID_META_VALUES)
                    httpMonitorRepository.findByName("mcp-created-monitor-with-invalid-meta-values").shouldBeNull()
                }
            }

            `when`("create-http-monitor is called with ignoreConnectivityCheck set") {
                val response = callToolWithMcpClient(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-monitor-ignoring-connectivity",
                        "url" to "https://example.org",
                        "uptimeCheckInterval" to 60,
                        "ignoreConnectivityCheck" to true,
                    )
                )

                then("the created monitor should keep being checked without outbound connectivity") {
                    response.isError shouldBe false

                    response.structuredContentAs<HttpMonitorSchema>().shouldNotBeNull()
                        .ignoreConnectivityCheck shouldBe true
                    httpMonitorRepository.findByName("mcp-created-monitor-ignoring-connectivity").shouldNotBeNull()
                        .ignoreConnectivityCheck shouldBe true
                }
            }

            `when`("create-http-monitor is called with cross-origin header propagation enabled") {
                val response = callToolWithMcpClient(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-propagating-monitor",
                        "url" to "https://example.com",
                        "uptimeCheckInterval" to 60,
                        "crossOriginHeaderPropagation" to true,
                    )
                )

                then("it should create the monitor with the given value") {
                    response.isError shouldBe false

                    response.structuredContentAs<HttpMonitorSchema>().shouldNotBeNull()
                        .crossOriginHeaderPropagation shouldBe true
                    httpMonitorRepository.findByName("mcp-created-propagating-monitor").shouldNotBeNull()
                        .crossOriginHeaderPropagation shouldBe true
                }
            }

            `when`("create-http-monitor is called with a configured proxy") {
                val response = callToolWithMcpClient(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-proxied-monitor",
                        "url" to "https://example.com",
                        "uptimeCheckInterval" to 60,
                        "proxy" to "office-network",
                    )
                )

                then("it should create the monitor with the given proxy") {
                    response.isError shouldBe false

                    response.structuredContentAs<HttpMonitorSchema>().shouldNotBeNull().proxy shouldBe "office-network"
                    httpMonitorRepository.findByName("mcp-created-proxied-monitor").shouldNotBeNull()
                        .proxy shouldBe "office-network"
                }
            }

            `when`("create-http-monitor is called with a proxy that is not configured") {
                val response = callTool(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-monitor-with-unknown-proxy",
                        "url" to "https://example.com",
                        "uptimeCheckInterval" to 60,
                        "proxy" to "not-configured",
                    )
                )

                then("it should return an invalid-params protocol error and not create the monitor") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_PARAMS,
                        "Non-existing proxy found: not-configured."
                    )
                    httpMonitorRepository.findByName("mcp-created-monitor-with-unknown-proxy").shouldBeNull()
                }
            }

            `when`("create-http-monitor is called with an invalid input") {
                val response = callToolWithMcpClient(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "mcp-created-monitor",
                        "url" to "https://example.com",
                        "uptimeCheckInterval" to -1,
                    )
                )

                then("it should return an input schema validation error") {
                    response.shouldHaveInputValidationError("/uptimeCheckInterval: must have a minimum value of 5")
                }
            }

            `when`("create-http-monitor is called with a duplicate name") {
                val existing = createHttpMonitor(httpMonitorRepository, monitorName = "duplicate-monitor")
                val response = callTool(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to existing.name,
                        "url" to "https://other.com",
                        "uptimeCheckInterval" to 60,
                    )
                )

                then("it should return an invalid-params protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_PARAMS,
                        "There is already a monitor with the given name"
                    )
                }
            }
        }

        given("the get-http-monitor-stats tool") {

            `when`("get-http-monitor-stats is called with a valid monitor ID") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val response = callToolWithMcpClient(
                    GET_HTTP_MONITOR_STATS,
                    mapOf("monitorId" to monitor.id, "period" to "PT12H"),
                )

                then("it should return stats in both structured and text content") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<HttpMonitorStatsSchema>().shouldNotBeNull()) {
                        id shouldBe monitor.id
                        latencyHistoryEnabled shouldBe monitor.metricsHistoryEnabled
                        period shouldBe "PT12H"
                        response.contentAs<HttpMonitorStatsSchema>() shouldBe this
                    }
                }
            }

            `when`("get-http-monitor-stats is called with an invalid period string") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val response = callTool(
                    GET_HTTP_MONITOR_STATS,
                    mapOf("monitorId" to monitor.id, "period" to "not-a-valid-period"),
                )

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "Text cannot be parsed to a Duration"
                    )
                }
            }

            `when`("get-http-monitor-stats is called with a non-existent monitor ID") {
                val response = callTool(GET_HTTP_MONITOR_STATS, mapOf("monitorId" to -999L))

                then("it should return a resource-not-found protocol error with no result") {
                    response.shouldHaveError(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
                }
            }

            `when`("get-http-monitor-stats is called for a monitor with latency history") {
                val monitor = createHttpMonitor(httpMonitorRepository, latencyHistoryEnabled = true)
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 100)
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 200)
                latencyLogRepository.insertLatencyForMonitor(monitor.id, 300)

                val response = callToolWithMcpClient(GET_HTTP_MONITOR_STATS, mapOf("monitorId" to monitor.id))

                then("it should return populated LatencyStatsSchema and LatencyLogSchema entries") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<HttpMonitorStatsSchema>().shouldNotBeNull()) {
                        with(latencyStats.shouldNotBeNull()) {
                            averageLatencyInMs.shouldNotBeNull()
                            minLatencyInMs.shouldNotBeNull()
                            maxLatencyInMs.shouldNotBeNull()
                        }
                        latencyLogs.first().latencyInMs shouldBe 300

                        response.contentAs<HttpMonitorStatsSchema>() shouldBe this
                    }
                }
            }
        }

        given("the toggle-http-monitor tool") {

            `when`("toggle-http-monitor is called to disable a monitor") {
                val monitor = createHttpMonitor(httpMonitorRepository, enabled = true)
                val response = callToolWithMcpClient(
                    TOGGLE_HTTP_MONITOR,
                    mapOf("monitorId" to monitor.id, "enabled" to false)
                )

                then("it should return the updated monitor with enabled=false in both structured and text content") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<HttpMonitorSchema>().shouldNotBeNull()) {
                        id shouldBe monitor.id
                        enabled shouldBe false

                        response.contentAs<HttpMonitorSchema>() shouldBe this
                    }
                }
            }

            `when`("toggle-http-monitor is called to enable a monitor") {
                val monitor = createHttpMonitor(httpMonitorRepository, enabled = false)
                val response = callToolWithMcpClient(
                    TOGGLE_HTTP_MONITOR,
                    mapOf("monitorId" to monitor.id, "enabled" to true)
                )

                then("it should return the updated monitor with enabled=true in both structured and text content") {
                    response.isError shouldBe false
                    with(response.structuredContentAs<HttpMonitorSchema>().shouldNotBeNull()) {
                        id shouldBe monitor.id
                        enabled shouldBe true

                        response.contentAs<HttpMonitorSchema>() shouldBe this
                    }
                }
            }

            `when`("toggle-http-monitor is called with a non-existent monitor ID") {
                val response = callTool(TOGGLE_HTTP_MONITOR, mapOf("monitorId" to -999L, "enabled" to false))

                then("it should return a resource-not-found protocol error with no result") {
                    response.shouldHaveError(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
                }
            }
        }

        given("the delete-http-monitor tool") {

            `when`("delete-http-monitor is called with a valid monitor ID") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val response = callToolWithMcpClient(DELETE_HTTP_MONITOR, mapOf("monitorId" to monitor.id))

                then("it should return a delete result with deleted=true in both structured and text content") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<DeleteResultSchema>().shouldNotBeNull()) {
                        deleted shouldBe true
                        id shouldBe monitor.id

                        response.contentAs<DeleteResultSchema>() shouldBe this
                    }
                }
            }

            `when`("delete-http-monitor is called with a non-existent monitor ID") {
                val response = callTool(DELETE_HTTP_MONITOR, mapOf("monitorId" to -999L))

                then("it should return a resource-not-found protocol error with no result") {
                    response.shouldHaveError(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
                }
            }
        }
    }
}

@MicronautTest(environments = ["yaml-monitors-empty-array"])
class HttpReadOnlyMonitorMcpToolsTest(
    @param:Client("/") private val client: HttpClient,
    mcpClient: McpSyncClient,
) : McpToolTest(client, mcpClient) {

    init {
        given("the HTTP monitor MCP tools when monitors are configured via YAML") {

            `when`("create-http-monitor is called") {
                val response = callTool(
                    CREATE_HTTP_MONITOR,
                    mapOf(
                        "name" to "readonly-test-monitor",
                        "url" to "https://example.com",
                        "uptimeCheckInterval" to 60,
                    )
                )

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "The given type of monitors were configured via a YAML file"
                    )
                }
            }

            `when`("toggle-http-monitor is called") {
                val response = callTool(
                    TOGGLE_HTTP_MONITOR,
                    mapOf("monitorId" to 1L, "enabled" to false)
                )

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "The given type of monitors were configured via a YAML file"
                    )
                }
            }

            `when`("delete-http-monitor is called") {
                val response = callTool(DELETE_HTTP_MONITOR, mapOf("monitorId" to 1L))

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "The given type of monitors were configured via a YAML file"
                    )
                }
            }
        }
    }
}

@MicronautTest(environments = ["full-integrations-setup"])
class HttpMonitorReferencedByStatusPageMcpToolsTest(
    @param:Client("/") private val client: HttpClient,
    private val httpMonitorRepository: HttpMonitorRepository,
    private val appConfig: AppConfig,
    mcpClient: McpSyncClient,
) : McpToolTest(client, mcpClient) {

    init {
        given("the delete-http-monitor tool when the monitor is referenced by a read-only status page") {

            `when`("delete-http-monitor is called for such a monitor") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                createStatusPage(dslContext, monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name)))
                appConfig.disableStatusPageExternalWrite()

                val response = callTool(DELETE_HTTP_MONITOR, mapOf("monitorId" to monitor.id))

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "Monitor cannot be deleted because it is referenced by a read-only status page"
                    )
                }
            }

            `when`("the read-only page only reaches the monitor through its category") {
                val monitor = createHttpMonitor(httpMonitorRepository, category = "Payments")
                createStatusPage(dslContext, categories = listOf("Payments"))
                appConfig.disableStatusPageExternalWrite()

                val response = callToolWithMcpClient(DELETE_HTTP_MONITOR, mapOf("monitorId" to monitor.id))

                then("the deletion is allowed, because a category reference cannot be broken by it") {
                    response.isError shouldBe false
                    response.structuredContentAs<DeleteResultSchema>().shouldNotBeNull().deleted shouldBe true
                }
            }
        }
    }
}
