package com.kuvaszuptime.kuvasz.mcp

import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_PUSH_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_PUSH_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_PUSH_MONITOR_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_PUSH_MONITOR_STATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_PUSH_MONITORS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_PUSH_MONITOR_HEARTBEATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_PUSH_MONITOR
import com.kuvaszuptime.kuvasz.mcp.schemas.DeleteResultSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushHeartbeatListSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorDetailsSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorListSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorStatsSchema
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.mocks.createPushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.dto.ValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorDefaults
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.testutils.shouldHaveError
import com.kuvaszuptime.kuvasz.testutils.shouldHaveInputValidationError
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.inspectors.forOne
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.modelcontextprotocol.client.McpSyncClient
import io.modelcontextprotocol.spec.McpSchema

@MicronautTest(environments = ["full-integrations-setup"])
class PushMonitorToolsTest(
    @param:Client("/") private val client: HttpClient,
    private val pushMonitorRepository: PushMonitorRepository,
    mcpClient: McpSyncClient,
) : McpToolTest(client, mcpClient) {

    init {
        given("the list-push-monitors tool") {

            `when`("list-push-monitors is called with paging, sorting and a name filter") {
                listOf("a-x", "b-x", "c").forEach { createPushMonitor(pushMonitorRepository, monitorName = it) }
                val response = callToolWithMcpClient(
                    LIST_PUSH_MONITORS,
                    mapOf("name" to "X", "size" to 1, "sortedBy" to "name", "sortOrder" to "desc"),
                )

                then("it should return the requested page of the matching ones, with the totals") {
                    response.isError shouldBe false

                    val list = response.structuredContentAs<PushMonitorListSchema>().shouldNotBeNull()
                    list.monitors.map { it.name } shouldBe listOf("b-x")
                    list.page shouldBe 1
                    list.size shouldBe 1
                    list.totalCount shouldBe 2
                    list.totalPages shouldBe 2
                }
            }

            `when`("list-push-monitors is called with monitors in the DB") {
                val monitor = createPushMonitor(
                    pushMonitorRepository,
                    displayName = "Listed label",
                    heartbeatHistoryEnabled = true,
                )
                val response = callToolWithMcpClient(LIST_PUSH_MONITORS)

                then("it should return the list in both structured and text content") {
                    response.isError shouldBe false

                    val monitorList = response.structuredContentAs<PushMonitorListSchema>().shouldNotBeNull()
                    monitorList.monitors.forOne { listed ->
                        listed.name shouldBe monitor.name
                        listed.displayName shouldBe "Listed label"
                        listed.heartbeatHistoryEnabled shouldBe true
                    }

                    response.contentAs<PushMonitorListSchema>() shouldBe monitorList
                }
            }
        }

        given("the get-push-monitor-details tool") {

            `when`("get-push-monitor-details is called with a valid ID") {
                val monitor = createPushMonitor(
                    pushMonitorRepository,
                    displayName = "Details label",
                    metaValues = mapOf("env" to "mcp"),
                )
                val response = callToolWithMcpClient(GET_PUSH_MONITOR_DETAILS, mapOf("monitorId" to monitor.id))

                then("it should return the details in both structured and text content") {
                    response.isError shouldBe false

                    val details = response.structuredContentAs<PushMonitorDetailsSchema>().shouldNotBeNull()
                    details.id shouldBe monitor.id
                    details.name shouldBe monitor.name
                    details.displayName shouldBe "Details label"
                    details.metaValues shouldBe mapOf("env" to "mcp")
                    details.ignoreConnectivityCheck shouldBe monitor.ignoreConnectivityCheck
                    details.heartbeatHistoryEnabled shouldBe monitor.heartbeatHistoryEnabled

                    response.contentAs<PushMonitorDetailsSchema>() shouldBe details
                }
            }

            `when`("get-push-monitor-details is called for a monitor under an active maintenance window") {
                val monitor = createPushMonitor(pushMonitorRepository)
                val window = createMaintenanceWindow(
                    dslContext,
                    name = "push-maintenance",
                    enabled = true,
                    monitors = listOf(MonitorID(MonitorType.PUSH, monitor.name)),
                )
                val response = callToolWithMcpClient(GET_PUSH_MONITOR_DETAILS, mapOf("monitorId" to monitor.id))

                then("it should expose inMaintenance=true and the affecting maintenance window") {
                    response.isError shouldBe false

                    val details = response.structuredContentAs<PushMonitorDetailsSchema>().shouldNotBeNull()
                    details.inMaintenance shouldBe true
                    details.maintenanceWindows.forOne { expectedWindow ->
                        expectedWindow.id shouldBe window.id
                        expectedWindow.name shouldBe window.name
                        expectedWindow.active shouldBe true
                    }
                }
            }

            `when`("get-push-monitor-details is called with a non-existent ID") {
                val response = callTool(GET_PUSH_MONITOR_DETAILS, mapOf("monitorId" to -999L))

                then("it should return a resource-not-found protocol error with no result") {
                    response.shouldHaveError(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
                }
            }
        }

        given("the create-push-monitor tool") {

            `when`("create-push-monitor is called with a display name") {
                val response = callToolWithMcpClient(
                    CREATE_PUSH_MONITOR,
                    mapOf(
                        "name" to "mcp-created-push-monitor-with-display-name",
                        "heartbeatInterval" to 300,
                        "clientSecret" to "test-secret-that-is-long-enough-abc123",
                        "displayName" to "  MCP label  ",
                        "metaValues" to mapOf("env" to "mcp"),
                    )
                )

                then("the created monitor should have the trimmed display name") {
                    response.isError shouldBe false

                    response.structuredContentAs<PushMonitorSchema>().shouldNotBeNull().displayName shouldBe "MCP label"
                    response.structuredContentAs<PushMonitorSchema>().shouldNotBeNull()
                        .metaValues shouldBe mapOf("env" to "mcp")
                }
            }

            `when`("create-push-monitor is called with a minimal, valid input") {
                val response = callToolWithMcpClient(
                    CREATE_PUSH_MONITOR,
                    mapOf(
                        "name" to "mcp-created-push-monitor",
                        "heartbeatInterval" to 300,
                        "clientSecret" to "test-secret-that-is-long-enough-abc123",
                    )
                )

                then("it should return the created monitor in both structured and text content") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<PushMonitorSchema>().shouldNotBeNull()) {
                        name shouldBe "mcp-created-push-monitor"
                        heartbeatInterval shouldBe 300
                        clientSecret shouldBe "test-secret-that-is-long-enough-abc123"
                        enabled shouldBe true

                        ignoreConnectivityCheck shouldBe MonitorDefaults.IGNORE_CONNECTIVITY_CHECK
                        heartbeatHistoryEnabled shouldBe PushMonitorDefaults.HEARTBEAT_HISTORY_ENABLED
                        metaValues.shouldBeEmpty()

                        response.contentAs<PushMonitorSchema>() shouldBe this
                    }
                }
            }

            `when`("create-push-monitor is called with an invalid meta value key") {
                val response = callTool(
                    CREATE_PUSH_MONITOR,
                    mapOf(
                        "name" to "mcp-created-push-monitor-with-invalid-meta-values",
                        "heartbeatInterval" to 300,
                        "clientSecret" to "test-secret-that-is-long-enough-abc123",
                        "metaValues" to mapOf("not-an-identifier" to "value"),
                    )
                )

                then("it should return an invalid-params protocol error and not create the monitor") {
                    response.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, ValidationMessages.VALID_META_VALUES)
                    pushMonitorRepository.findByName("mcp-created-push-monitor-with-invalid-meta-values").shouldBeNull()
                }
            }

            `when`("create-push-monitor is called with ignoreConnectivityCheck set") {
                val response = callToolWithMcpClient(
                    CREATE_PUSH_MONITOR,
                    mapOf(
                        "name" to "mcp-created-push-monitor-ignoring-connectivity",
                        "heartbeatInterval" to 300,
                        "clientSecret" to "another-secret-that-is-long-enough-abc123",
                        "ignoreConnectivityCheck" to true,
                    )
                )

                then("the created monitor should keep being checked without outbound connectivity") {
                    response.isError shouldBe false

                    response.structuredContentAs<PushMonitorSchema>().shouldNotBeNull()
                        .ignoreConnectivityCheck shouldBe true
                    pushMonitorRepository.findByName("mcp-created-push-monitor-ignoring-connectivity").shouldNotBeNull()
                        .ignoreConnectivityCheck shouldBe true
                }
            }

            `when`("create-push-monitor is called with heartbeatHistoryEnabled set") {
                val response = callToolWithMcpClient(
                    CREATE_PUSH_MONITOR,
                    mapOf(
                        "name" to "mcp-created-push-monitor-with-history",
                        "heartbeatInterval" to 300,
                        "clientSecret" to "yet-another-secret-that-is-long-enough-abc123",
                        "heartbeatHistoryEnabled" to true,
                    )
                )

                then("the created monitor should keep a heartbeat history") {
                    response.isError shouldBe false

                    response.structuredContentAs<PushMonitorSchema>().shouldNotBeNull()
                        .heartbeatHistoryEnabled shouldBe true
                    pushMonitorRepository.findByName("mcp-created-push-monitor-with-history").shouldNotBeNull()
                        .heartbeatHistoryEnabled shouldBe true
                }
            }

            `when`("create-push-monitor is called with an invalid heartbeatInterval") {
                val response = callToolWithMcpClient(
                    CREATE_PUSH_MONITOR,
                    mapOf(
                        "name" to "mcp-created-push-monitor",
                        "heartbeatInterval" to 1,
                        "clientSecret" to "test-secret-that-is-long-enough-abc123",
                    )
                )

                then("it should return an input schema validation error") {
                    response.shouldHaveInputValidationError("/heartbeatInterval: must have a minimum value of 10")
                }
            }

            `when`("create-push-monitor is called with a duplicate name") {
                val existing = createPushMonitor(pushMonitorRepository, monitorName = "duplicate-push-monitor")
                val response = callTool(
                    CREATE_PUSH_MONITOR,
                    mapOf(
                        "name" to existing.name,
                        "heartbeatInterval" to 300,
                        "clientSecret" to "test-secret-that-is-long-enough-abc123",
                    )
                )

                then("it should return an invalid-params protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_PARAMS,
                        "There is already a monitor with the given name",
                    )
                }
            }
        }

        given("the list-push-monitor-heartbeats tool") {

            `when`("it is called with a type filter, paging and sorting") {
                val monitor = createPushMonitor(pushMonitorRepository, heartbeatHistoryEnabled = true)
                val now = getCurrentTimestamp()
                val olderFailure = createPushHeartbeatLogRecord(
                    dslContext,
                    monitor.id,
                    type = PushHeartbeatType.FAILURE,
                    error = "older",
                    createdAt = now.minusMinutes(20),
                )
                createPushHeartbeatLogRecord(
                    dslContext,
                    monitor.id,
                    type = PushHeartbeatType.FAILURE,
                    error = "newer",
                    createdAt = now.minusMinutes(10),
                )
                createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = now.minusMinutes(5))
                val response = callToolWithMcpClient(
                    LIST_PUSH_MONITOR_HEARTBEATS,
                    mapOf(
                        "monitorId" to monitor.id,
                        "type" to "failure",
                        "size" to 1,
                        "sortedBy" to "created_at",
                        "sortOrder" to "asc",
                    ),
                )

                then("it should return the requested page of the matching ones, with the totals") {
                    response.isError shouldBe false

                    val list = response.structuredContentAs<PushHeartbeatListSchema>().shouldNotBeNull()
                    list.heartbeats.map { it.id } shouldBe listOf(olderFailure.id)
                    list.heartbeats.single().error shouldBe "older"
                    list.heartbeats.single().type shouldBe PushHeartbeatType.FAILURE
                    list.totalCount shouldBe 2
                    list.totalPages shouldBe 2

                    response.contentAs<PushHeartbeatListSchema>() shouldBe list
                }
            }

            `when`("it is called with a range") {
                val monitor = createPushMonitor(pushMonitorRepository, heartbeatHistoryEnabled = true)
                val now = getCurrentTimestamp()
                createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = now.minusDays(3))
                val inRange = createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = now.minusDays(2))
                val response = callToolWithMcpClient(
                    LIST_PUSH_MONITOR_HEARTBEATS,
                    mapOf(
                        "monitorId" to monitor.id,
                        "from" to now.minusDays(2).minusHours(1).toString(),
                        "to" to now.minusDays(1).toString(),
                    ),
                )

                then("it should return the heartbeats of the range only") {
                    response.structuredContentAs<PushHeartbeatListSchema>().shouldNotBeNull()
                        .heartbeats.map { it.id } shouldBe listOf(inRange.id)
                }
            }

            `when`("it is called with invalid arguments") {
                val monitor = createPushMonitor(pushMonitorRepository, heartbeatHistoryEnabled = true)

                then("an unknown type should be an invalid-params error") {
                    callTool(LIST_PUSH_MONITOR_HEARTBEATS, mapOf("monitorId" to monitor.id, "type" to "nope"))
                        .shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, "Unknown type: 'nope'")
                }

                then("a range without its end should be an invalid-params error") {
                    callTool(
                        LIST_PUSH_MONITOR_HEARTBEATS,
                        mapOf("monitorId" to monitor.id, "from" to "2026-11-01T00:00:00Z"),
                    ).shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, "has to be set")
                }

                then("an unparsable date-time should be an invalid-request error") {
                    callTool(
                        LIST_PUSH_MONITOR_HEARTBEATS,
                        mapOf("monitorId" to monitor.id, "from" to "yesterday", "to" to "today"),
                    ).shouldHaveError(McpSchema.ErrorCodes.INVALID_REQUEST, "could not be parsed")
                }

                then("a non-existent monitor should be a resource-not-found error") {
                    callTool(LIST_PUSH_MONITOR_HEARTBEATS, mapOf("monitorId" to -999L))
                        .shouldHaveError(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
                }
            }
        }

        given("the get-push-monitor-stats tool") {

            `when`("get-push-monitor-stats is called with a valid monitor ID") {
                val monitor = createPushMonitor(pushMonitorRepository)
                val response = callToolWithMcpClient(
                    GET_PUSH_MONITOR_STATS,
                    mapOf("monitorId" to monitor.id, "period" to "PT12H"),
                )

                then("it should return stats in both structured and text content") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<PushMonitorStatsSchema>().shouldNotBeNull()) {
                        id shouldBe monitor.id

                        response.contentAs<PushMonitorStatsSchema>() shouldBe this
                    }
                }
            }

            `when`("get-push-monitor-stats is called with an invalid period string") {
                val monitor = createPushMonitor(pushMonitorRepository)
                val response = callTool(
                    GET_PUSH_MONITOR_STATS,
                    mapOf("monitorId" to monitor.id, "period" to "not-a-valid-period"),
                )

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "Text cannot be parsed to a Duration",
                    )
                }
            }

            `when`("get-push-monitor-stats is called with a non-existent monitor ID") {
                val response = callTool(GET_PUSH_MONITOR_STATS, mapOf("monitorId" to -999L))

                then("it should return a resource-not-found protocol error with no result") {
                    response.shouldHaveError(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
                }
            }
        }

        given("the toggle-push-monitor tool") {

            `when`("toggle-push-monitor is called to disable a monitor") {
                val monitor = createPushMonitor(pushMonitorRepository, enabled = true)
                val response = callToolWithMcpClient(
                    TOGGLE_PUSH_MONITOR,
                    mapOf("monitorId" to monitor.id, "enabled" to false)
                )

                then("it should return the updated monitor with enabled=false in both structured and text content") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<PushMonitorSchema>().shouldNotBeNull()) {
                        id shouldBe monitor.id
                        enabled shouldBe false

                        response.contentAs<PushMonitorSchema>() shouldBe this
                    }
                }
            }

            `when`("toggle-push-monitor is called to enable a monitor") {
                val monitor = createPushMonitor(pushMonitorRepository, enabled = false)
                val response = callToolWithMcpClient(
                    TOGGLE_PUSH_MONITOR,
                    mapOf("monitorId" to monitor.id, "enabled" to true)
                )

                then("it should return the updated monitor with enabled=true in both structured and text content") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<PushMonitorSchema>().shouldNotBeNull()) {
                        id shouldBe monitor.id
                        enabled shouldBe true

                        response.contentAs<PushMonitorSchema>() shouldBe this
                    }
                }
            }

            `when`("toggle-push-monitor is called with a non-existent monitor ID") {
                val response = callTool(TOGGLE_PUSH_MONITOR, mapOf("monitorId" to -999L, "enabled" to false))

                then("it should return a resource-not-found protocol error with no result") {
                    response.shouldHaveError(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
                }
            }
        }

        given("the delete-push-monitor tool") {

            `when`("delete-push-monitor is called with a valid monitor ID") {
                val monitor = createPushMonitor(pushMonitorRepository)
                val response = callToolWithMcpClient(DELETE_PUSH_MONITOR, mapOf("monitorId" to monitor.id))

                then("it should return a delete result with deleted=true in both structured and text content") {
                    response.isError shouldBe false

                    with(response.structuredContentAs<DeleteResultSchema>().shouldNotBeNull()) {
                        deleted shouldBe true
                        id shouldBe monitor.id

                        response.contentAs<DeleteResultSchema>() shouldBe this
                    }
                }
            }

            `when`("delete-push-monitor is called with a non-existent monitor ID") {
                val response = callTool(DELETE_PUSH_MONITOR, mapOf("monitorId" to -999L))

                then("it should return a resource-not-found protocol error with no result") {
                    response.shouldHaveError(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
                }
            }
        }
    }
}

@MicronautTest(environments = ["yaml-push-monitors-empty-array"])
class PushReadOnlyMonitorMcpToolsTest(
    @param:Client("/") private val client: HttpClient,
    mcpClient: McpSyncClient,
) : McpToolTest(client, mcpClient) {

    init {
        given("the push monitor MCP tools when monitors are configured via YAML") {

            `when`("create-push-monitor is called") {
                val response = callTool(
                    CREATE_PUSH_MONITOR,
                    mapOf(
                        "name" to "readonly-test-push-monitor",
                        "heartbeatInterval" to 300,
                        "clientSecret" to "test-secret-that-is-long-enough-abc123",
                    )
                )

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "The given type of monitors were configured via a YAML file",
                    )
                }
            }

            `when`("toggle-push-monitor is called") {
                val response = callTool(
                    TOGGLE_PUSH_MONITOR,
                    mapOf("monitorId" to 1L, "enabled" to false)
                )

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "The given type of monitors were configured via a YAML file",
                    )
                }
            }

            `when`("delete-push-monitor is called") {
                val response = callTool(DELETE_PUSH_MONITOR, mapOf("monitorId" to 1L))

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "The given type of monitors were configured via a YAML file",
                    )
                }
            }
        }
    }
}

@MicronautTest(environments = ["full-integrations-setup"])
class PushMonitorReferencedByStatusPageMcpToolsTest(
    @param:Client("/") private val client: HttpClient,
    private val pushMonitorRepository: PushMonitorRepository,
    private val appConfig: AppConfig,
    mcpClient: McpSyncClient,
) : McpToolTest(client, mcpClient) {

    init {
        given("the delete-push-monitor tool when the monitor is referenced by a read-only status page") {

            `when`("delete-push-monitor is called for such a monitor") {
                val monitor = createPushMonitor(pushMonitorRepository)
                createStatusPage(dslContext, monitors = listOf(MonitorID(MonitorType.PUSH, monitor.name)))
                appConfig.disableStatusPageExternalWrite()

                val response = callTool(DELETE_PUSH_MONITOR, mapOf("monitorId" to monitor.id))

                then("it should return an invalid-request protocol error with no result") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "Monitor cannot be deleted because it is referenced by a read-only status page"
                    )
                }
            }
        }
    }
}
