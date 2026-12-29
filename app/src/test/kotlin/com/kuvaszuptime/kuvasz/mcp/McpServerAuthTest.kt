package com.kuvaszuptime.kuvasz.mcp

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.controllers.API_V2_PREFIX
import com.kuvaszuptime.kuvasz.controllers.MCP_PATH
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_DNS_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_DOCKER_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_HTTP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_ICMP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_INCIDENT_NOTE
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_MAINTENANCE_WINDOW
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_PUSH_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.CREATE_TCP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_DNS_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_DOCKER_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_HTTP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_ICMP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_INCIDENT_NOTE
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_MAINTENANCE_WINDOW
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_PUSH_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.DELETE_TCP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_APP_SETTINGS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_DNS_MONITOR_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_DNS_MONITOR_STATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_DOCKER_MONITOR_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_DOCKER_MONITOR_STATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_HTTP_MONITOR_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_HTTP_MONITOR_STATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_ICMP_MONITOR_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_ICMP_MONITOR_STATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_INCIDENT_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_MAINTENANCE_WINDOW_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_PUSH_MONITOR_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_PUSH_MONITOR_STATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_STATUS_PAGE_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_TCP_MONITOR_DETAILS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_TCP_MONITOR_STATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_DNS_MONITORS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_DOCKER_HOSTS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_DOCKER_MONITORS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_HTTP_MONITORS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_ICMP_MONITORS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_INCIDENTS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_INTEGRATIONS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_MAINTENANCE_WINDOWS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_PROXIES
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_PUSH_MONITORS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_PUSH_MONITOR_HEARTBEATS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_STATUS_PAGES
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_TCP_MONITORS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_DNS_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_DOCKER_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_HTTP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_ICMP_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_MAINTENANCE_WINDOW
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_PUSH_MONITOR
import com.kuvaszuptime.kuvasz.mcp.ToolNames.TOGGLE_TCP_MONITOR
import com.kuvaszuptime.kuvasz.security.TEST_API_KEY
import com.kuvaszuptime.kuvasz.security.TEST_MCP_API_KEY
import com.kuvaszuptime.kuvasz.security.TEST_PASSWORD
import com.kuvaszuptime.kuvasz.security.TEST_USERNAME
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micronaut.context.annotation.Property
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.modelcontextprotocol.spec.McpSchema
import io.modelcontextprotocol.spec.McpSchema.METHOD_INITIALIZE
import io.modelcontextprotocol.spec.McpSchema.METHOD_TOOLS_LIST
import io.modelcontextprotocol.spec.ProtocolVersions
import kotlinx.coroutines.reactive.awaitFirst
import tools.jackson.databind.JsonNode
import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue

@MicronautTest(environments = ["yaml-monitors", "full-integrations-setup"])
@Property(name = "micronaut.security.enabled", value = "true")
@Property(name = "admin-auth.api-key", value = TEST_API_KEY)
@Property(name = "admin-auth.mcp-api-key", value = TEST_MCP_API_KEY)
@Property(name = "admin-auth.username", value = TEST_USERNAME)
@Property(name = "admin-auth.password", value = TEST_PASSWORD)
class McpServerAuthTest(
    @param:Client("/") private val client: HttpClient,
) : DatabaseBehaviorSpec() {

    private val objectMapper = jacksonObjectMapper()

    data class McpToolsListResponse(
        val result: ToolsResult? = null,
    ) {
        data class ToolsResult(val tools: List<ToolInfo> = emptyList())
        data class ToolInfo(val name: String, val description: String, val inputSchema: JsonNode)
    }

    data class McpInitializeResponse(
        val result: InitializeResult? = null,
    ) {
        data class InitializeResult(val instructions: String? = null)
    }

    fun toolsRequest() = HttpRequest.POST(
        MCP_PATH,
        McpSchema.JSONRPCRequest(McpSchema.JSONRPC_VERSION, METHOD_TOOLS_LIST, 1, emptyMap<String, Any>())
    )

    fun initializeRequest() = HttpRequest.POST(
        MCP_PATH,
        McpSchema.JSONRPCRequest(
            McpSchema.JSONRPC_VERSION,
            METHOD_INITIALIZE,
            1,
            McpSchema.InitializeRequest(
                ProtocolVersions.MCP_2025_11_25,
                McpSchema.ClientCapabilities.builder().build(),
                McpSchema.Implementation("test-client", "1.0.0"),
            ),
        )
    )

    init {
        given("the MCP endpoint") {

            `when`("an unauthenticated request is made") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(toolsRequest(), String::class.java).awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a request is made with a wrong API key") {
                val request = toolsRequest().header("X-API-KEY", "wrongkey1234567890")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request, String::class.java).awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a request is made with an empty API key in the X-API-KEY header") {
                val request = toolsRequest().header("X-API-KEY", "")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request, String::class.java).awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a request is made with an empty API key in the Authorization header") {
                val request = toolsRequest().bearerAuth("")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request, String::class.java).awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a request is made with the REST API key instead of the MCP API key") {
                val request = toolsRequest().header("X-API-KEY", TEST_API_KEY)
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request, String::class.java).awaitFirst()
                }
                then("it should return 401, as the REST API key does not grant ROLE_MCP") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a valid tools/list request is made") {
                val request = toolsRequest().header("X-API-KEY", TEST_MCP_API_KEY)
                val body = client.exchange(request, String::class.java).awaitFirst().body().shouldNotBeNull()
                val response = objectMapper.readValue<McpToolsListResponse>(body)

                then("the format of the monitor and integration references should be described") {
                    val tools = response.result.shouldNotBeNull().tools.associateBy { it.name }
                    fun descriptionOf(toolName: String, argument: String) = tools.getValue(toolName)
                        .inputSchema.path("properties").path(argument).path("description").asString()

                    descriptionOf(CREATE_MAINTENANCE_WINDOW, "monitors") shouldBe ReferenceDescriptions.MONITORS
                    listOf(
                        CREATE_MAINTENANCE_WINDOW,
                        CREATE_HTTP_MONITOR,
                        CREATE_PUSH_MONITOR,
                        CREATE_ICMP_MONITOR,
                        CREATE_TCP_MONITOR,
                        CREATE_DNS_MONITOR,
                        CREATE_DOCKER_MONITOR,
                    ).forEach { toolName ->
                        descriptionOf(toolName, "integrations") shouldBe ReferenceDescriptions.INTEGRATIONS
                    }
                }

                then("it should return all registered MCP tools") {
                    val toolNames = response.result.shouldNotBeNull().tools.map { it.name }
                    toolNames shouldContainExactlyInAnyOrder listOf(
                        CREATE_HTTP_MONITOR,
                        CREATE_ICMP_MONITOR,
                        CREATE_PUSH_MONITOR,
                        GET_APP_SETTINGS,
                        GET_HTTP_MONITOR_DETAILS,
                        GET_HTTP_MONITOR_STATS,
                        GET_ICMP_MONITOR_DETAILS,
                        GET_ICMP_MONITOR_STATS,
                        GET_PUSH_MONITOR_DETAILS,
                        GET_PUSH_MONITOR_STATS,
                        GET_STATUS_PAGE_DETAILS,
                        LIST_HTTP_MONITORS,
                        LIST_ICMP_MONITORS,
                        LIST_INCIDENTS,
                        LIST_INTEGRATIONS,
                        LIST_PUSH_MONITORS,
                        LIST_PUSH_MONITOR_HEARTBEATS,
                        LIST_STATUS_PAGES,
                        DELETE_HTTP_MONITOR,
                        DELETE_ICMP_MONITOR,
                        DELETE_PUSH_MONITOR,
                        TOGGLE_HTTP_MONITOR,
                        TOGGLE_ICMP_MONITOR,
                        TOGGLE_PUSH_MONITOR,
                        LIST_MAINTENANCE_WINDOWS,
                        GET_MAINTENANCE_WINDOW_DETAILS,
                        CREATE_MAINTENANCE_WINDOW,
                        TOGGLE_MAINTENANCE_WINDOW,
                        DELETE_MAINTENANCE_WINDOW,
                        CREATE_TCP_MONITOR,
                        GET_TCP_MONITOR_DETAILS,
                        GET_TCP_MONITOR_STATS,
                        LIST_TCP_MONITORS,
                        TOGGLE_TCP_MONITOR,
                        DELETE_TCP_MONITOR,
                        CREATE_DNS_MONITOR,
                        GET_DNS_MONITOR_DETAILS,
                        GET_DNS_MONITOR_STATS,
                        LIST_DNS_MONITORS,
                        TOGGLE_DNS_MONITOR,
                        DELETE_DNS_MONITOR,
                        CREATE_DOCKER_MONITOR,
                        GET_DOCKER_MONITOR_DETAILS,
                        GET_DOCKER_MONITOR_STATS,
                        LIST_DOCKER_MONITORS,
                        LIST_DOCKER_HOSTS,
                        LIST_PROXIES,
                        TOGGLE_DOCKER_MONITOR,
                        DELETE_DOCKER_MONITOR,
                        GET_INCIDENT_DETAILS,
                        CREATE_INCIDENT_NOTE,
                        DELETE_INCIDENT_NOTE,
                    )
                }

                then("the tools returning texts from the monitored systems should warn about them") {
                    val toolsWithNote = response.result.shouldNotBeNull().tools
                        .filter { it.description.contains(UntrustedText.TOOL_NOTE) }
                        .map { it.name }
                    toolsWithNote shouldContainExactlyInAnyOrder listOf(
                        LIST_HTTP_MONITORS,
                        GET_HTTP_MONITOR_DETAILS,
                        LIST_ICMP_MONITORS,
                        GET_ICMP_MONITOR_DETAILS,
                        LIST_TCP_MONITORS,
                        GET_TCP_MONITOR_DETAILS,
                        LIST_DNS_MONITORS,
                        GET_DNS_MONITOR_DETAILS,
                        LIST_DOCKER_MONITORS,
                        GET_DOCKER_MONITOR_DETAILS,
                        LIST_PUSH_MONITORS,
                        GET_PUSH_MONITOR_DETAILS,
                        LIST_PUSH_MONITOR_HEARTBEATS,
                        LIST_INCIDENTS,
                        GET_INCIDENT_DETAILS,
                    )
                }
            }

            `when`("a valid initialize request is made") {
                val request = initializeRequest().header("X-API-KEY", TEST_MCP_API_KEY)
                val body = client.exchange(request, String::class.java).awaitFirst().body().shouldNotBeNull()
                val response = objectMapper.readValue<McpInitializeResponse>(body)

                then("its instructions should warn about the texts from the monitored systems") {
                    response.result.shouldNotBeNull().instructions shouldBe UntrustedText.SERVER_INSTRUCTIONS
                }
            }
        }

        given("the REST API endpoint") {

            `when`("a request is made with the MCP API key instead of the REST API key") {
                val request = HttpRequest.GET<Any>("$API_V2_PREFIX/http-monitors")
                    .header("X-API-KEY", TEST_MCP_API_KEY)
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request, String::class.java).awaitFirst()
                }
                then("it should return 401, as the MCP API key does not grant ROLE_API") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }
        }
    }
}
