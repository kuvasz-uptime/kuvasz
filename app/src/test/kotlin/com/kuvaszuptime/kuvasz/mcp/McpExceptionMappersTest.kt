package com.kuvaszuptime.kuvasz.mcp

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_HTTP_MONITOR_DETAILS
import com.kuvaszuptime.kuvasz.models.DuplicationException
import com.kuvaszuptime.kuvasz.models.PersistenceException
import com.kuvaszuptime.kuvasz.models.SchedulingException
import com.kuvaszuptime.kuvasz.services.check.http.HttpMonitorActions
import com.kuvaszuptime.kuvasz.testutils.shouldHaveError
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.kotest5.MicronautKotest5Extension.getMock
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.client.McpSyncClient
import io.modelcontextprotocol.spec.McpSchema
import org.slf4j.LoggerFactory

@MicronautTest
class McpExceptionMappersTest(
    @param:Client("/") private val client: HttpClient,
    private val httpMonitorActions: HttpMonitorActions,
    mcpClient: McpSyncClient,
) : McpToolTest(client, mcpClient) {

    @MockBean(HttpMonitorActions::class)
    fun httpMonitorActionsMock(): HttpMonitorActions = mockk()

    init {
        given("a tool with a failing underlying logic") {

            listOf(
                Triple(
                    PersistenceException(
                        "ERROR: new row violates check constraint\n" +
                            "  Detail: Failing row contains (1, https://user:secret@example.com)."
                    ),
                    PersistenceException.DEFAULT_MESSAGE,
                    // Without the values of the row
                    "(PersistenceException) failed: ERROR: new row violates check constraint",
                ),
                Triple(
                    SchedulingException("Task executor rejected the task"),
                    SchedulingException.DEFAULT_MESSAGE,
                    "(SchedulingException) failed: Task executor rejected the task",
                ),
                Triple(
                    IllegalStateException("some internal detail"),
                    FallbackExceptionMcpMapper.DEFAULT_MESSAGE,
                    "(IllegalStateException) failed: some internal detail",
                ),
                Triple(
                    IllegalStateException(),
                    FallbackExceptionMcpMapper.DEFAULT_MESSAGE,
                    "(IllegalStateException) failed: IllegalStateException",
                ),
            ).forEach { (error, genericMessage, loggedError) ->

                `when`("it throws an exception without a mapper: $loggedError") {
                    every { getMock(httpMonitorActions).getMonitorDetails(any()) } throws error

                    val logs = ListAppender<ILoggingEvent>().apply { start() }
                    val mapperLogger = LoggerFactory.getLogger(FallbackExceptionMcpMapper::class.java) as Logger
                    mapperLogger.addAppender(logs)
                    val response = try {
                        callTool(GET_HTTP_MONITOR_DETAILS, mapOf("monitorId" to 1L))
                    } finally {
                        mapperLogger.detachAppender(logs)
                    }

                    then("it should return a generic message, and log the details under the same error ID") {
                        response.shouldHaveError(McpSchema.ErrorCodes.INTERNAL_ERROR)
                        val errorId = Regex("""^${Regex.escape(genericMessage)} \(error ID: ([0-9a-f]{8})\)$""")
                            .find(response.error.shouldNotBeNull().message.orEmpty())
                            .shouldNotBeNull().groupValues[1]
                        val logEvent = logs.list.single()
                        logEvent.level shouldBe Level.ERROR
                        logEvent.formattedMessage shouldBe "[error ID: $errorId] MCP request $loggedError"
                    }
                }
            }

            `when`("it throws an exception that has its own mapper") {
                every { getMock(httpMonitorActions).getMonitorDetails(any()) } throws
                    DuplicationException("This is an error message")
                val response = callTool(GET_HTTP_MONITOR_DETAILS, mapOf("monitorId" to 1L))

                then("the fallback should not take precedence over it") {
                    response.shouldHaveError(McpSchema.ErrorCodes.INVALID_PARAMS, "This is an error message")
                }
            }
        }
    }
}
