package com.kuvaszuptime.kuvasz.mcp

import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_INCIDENT_NOTE
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_MAINTENANCE_WINDOW
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_HTTP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_APP_SETTINGS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_HTTP_MONITORS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_PUSH_MONITOR
import com.kuvaszuptime.kuvasz.mcp.schemas.HttpMonitorListSchema
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.models.IncidentType
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.IncidentNoteRepository
import com.kuvaszuptime.kuvasz.repositories.MaintenanceWindowRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.SettingsRepository
import com.kuvaszuptime.kuvasz.testutils.shouldHaveError
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.inspectors.forAll
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micronaut.context.BeanContext
import io.micronaut.context.annotation.Property
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.mcp.annotations.Tool
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.modelcontextprotocol.client.McpSyncClient
import io.modelcontextprotocol.spec.McpSchema

@MicronautTest
@Property(name = "app-config.mcp-read-only", value = "true")
class McpReadOnlyModeTest(
    @param:Client("/") private val client: HttpClient,
    private val mcpClient: McpSyncClient,
    private val beanContext: BeanContext,
    private val httpMonitorRepository: HttpMonitorRepository,
    private val pushMonitorRepository: PushMonitorRepository,
    private val maintenanceWindowRepository: MaintenanceWindowRepository,
    private val incidentNoteRepository: IncidentNoteRepository,
    private val settingsRepository: SettingsRepository,
) : McpToolTest(client, mcpClient) {

    init {
        given("the MCP server in read-only mode") {

            `when`("a tool deletes a monitor") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val response = callTool(DELETE_HTTP_MONITOR, mapOf("monitorId" to monitor.id))

                then("it should return an invalid-request protocol error, and keep the monitor") {
                    response.shouldHaveError(
                        McpSchema.ErrorCodes.INVALID_REQUEST,
                        "The MCP server of this instance is read-only",
                    )
                    httpMonitorRepository.findById(monitor.id, dslContext).shouldNotBeNull()
                }
            }

            `when`("a tool toggles a monitor") {
                val monitor = createPushMonitor(pushMonitorRepository, enabled = true)
                val response = callTool(TOGGLE_PUSH_MONITOR, mapOf("monitorId" to monitor.id, "enabled" to false))

                then("it should return an invalid-request protocol error, and leave the monitor enabled") {
                    response.shouldHaveError(McpSchema.ErrorCodes.INVALID_REQUEST, "read-only")
                    pushMonitorRepository.findById(monitor.id, dslContext).shouldNotBeNull().enabled shouldBe true
                }
            }

            `when`("a tool creates a maintenance window") {
                val response = callTool(CREATE_MAINTENANCE_WINDOW, mapOf("name" to "read-only-window"))

                then("it should return an invalid-request protocol error, and create nothing") {
                    response.shouldHaveError(McpSchema.ErrorCodes.INVALID_REQUEST, "read-only")
                    maintenanceWindowRepository.fetchAll().filter { it.name == "read-only-window" }.shouldBeEmpty()
                }
            }

            `when`("a tool creates an incident note") {
                val event = createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = createHttpMonitor(httpMonitorRepository).id,
                    status = UptimeStatus.DOWN,
                    startedAt = getCurrentTimestamp(),
                    endedAt = null,
                )
                val response = callTool(
                    CREATE_INCIDENT_NOTE,
                    mapOf(
                        "incidentType" to "HTTP",
                        "eventId" to event.id,
                        "status" to "INVESTIGATING",
                        "content" to "Planted",
                    ),
                )

                then("it should return an invalid-request protocol error, and create nothing") {
                    response.shouldHaveError(McpSchema.ErrorCodes.INVALID_REQUEST, "read-only")
                    incidentNoteRepository.fetchByEvent(IncidentType.HTTP, event.id).shouldBeEmpty()
                }
            }

            `when`("tools that only read data are called") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val listResponse = callToolWithMcpClient(LIST_HTTP_MONITORS)
                val settingsResponse = callToolWithMcpClient(GET_APP_SETTINGS)

                then("they should work as usual") {
                    listResponse.isError shouldBe false
                    listResponse.structuredContentAs<HttpMonitorListSchema>().shouldNotBeNull()
                        .monitors.map { it.id } shouldBe listOf(monitor.id)
                    settingsResponse.isError shouldBe false
                }
            }

            `when`("a client connects") {
                val instructions = mcpClient.initialize().instructions()

                then("the instructions should tell it that the server is read-only") {
                    instructions shouldBe UntrustedText.SERVER_INSTRUCTIONS + McpServerInstructions.READ_ONLY_NOTE
                }
            }

            `when`("the settings are requested") {
                val settings = settingsRepository.getSettings()

                then("they should show the read-only mode") {
                    settings.mcpServer.readOnly shouldBe true
                }
            }
        }

        given("the classes of the MCP tools") {

            `when`("they are collected from the application context") {
                val toolClasses = beanContext.allBeanDefinitions
                    .filter { definition -> definition.executableMethods.any { it.hasAnnotation(Tool::class.java) } }

                then("every one of them should be checked for the read-only mode") {
                    // The bean type of an intercepted class is a generated subclass of it
                    listOf(HttpMonitorTools::class.java, IncidentTools::class.java, SettingsTools::class.java)
                        .forAll { toolClass ->
                            toolClasses.any { toolClass.isAssignableFrom(it.beanType) } shouldBe true
                        }
                    toolClasses.filterNot { it.hasAnnotation(CheckMcpWritable::class.java) }
                        .map { it.beanType.name }
                        .shouldBeEmpty()
                }
            }
        }
    }
}
