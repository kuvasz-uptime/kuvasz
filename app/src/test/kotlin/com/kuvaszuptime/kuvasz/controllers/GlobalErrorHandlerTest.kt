package com.kuvaszuptime.kuvasz.controllers

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.kuvaszuptime.kuvasz.models.DuplicationException
import com.kuvaszuptime.kuvasz.models.PersistenceException
import com.kuvaszuptime.kuvasz.models.SchedulingException
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorCreateDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorDto
import com.kuvaszuptime.kuvasz.services.check.http.HttpMonitorActions
import com.kuvaszuptime.kuvasz.util.getBodyAs
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.micronaut.core.type.Argument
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
import kotlinx.coroutines.reactive.awaitFirst
import org.slf4j.LoggerFactory

@MicronautTest
class GlobalErrorHandlerTest(
    @Client("/") client: HttpClient,
    httpMonitorActions: HttpMonitorActions
) : BehaviorSpec({

    given("an endpoint that accepts a payload") {

        `when`("it is called with an invalid JSON") {

            val request = HttpRequest.POST("/api/v2/http-monitors", "not-a-json")
            val exception = shouldThrow<HttpClientResponseException> {
                client
                    .exchange(request, Argument.of(HttpMonitorDto::class.java), Argument.of(ServiceError::class.java))
                    .awaitFirst()
            }

            then("should return a 400 with the correct error message") {

                exception.status shouldBe HttpStatus.BAD_REQUEST
                val responseBody = exception.response.getBodyAs<ServiceError>().shouldNotBeNull()
                responseBody.message shouldBe "Invalid JSON"
            }
        }

        `when`("it is called with a JSON that contains a non-convertible property") {

            val request =
                HttpRequest.POST("/api/v2/http-monitors", "{\"uptimeCheckInterval\":\"not-a-number\"}")
            val exception = shouldThrow<HttpClientResponseException> {
                client
                    .exchange(request, Argument.of(HttpMonitorDto::class.java), Argument.of(ServiceError::class.java))
                    .awaitFirst()
            }

            then("should return a 400 with the correct error message") {

                exception.status shouldBe HttpStatus.BAD_REQUEST
                val responseBody = exception.response.getBodyAs<ServiceError>().shouldNotBeNull()
                responseBody.message shouldStartWith "Invalid JSON"
            }
        }

        listOf(
            Triple(
                PersistenceException(
                    "ERROR: new row for relation \"http_monitor\" violates check constraint \"url_check\"\n" +
                        "  Detail: Failing row contains (1, https://user:secret@example.com)."
                ),
                PersistenceException.DEFAULT_MESSAGE,
                // Without the values of the row
                "ERROR: new row for relation \"http_monitor\" violates check constraint \"url_check\"",
            ),
            Triple(
                SchedulingException("Task executor rejected the task"),
                SchedulingException.DEFAULT_MESSAGE,
                "Task executor rejected the task",
            ),
            Triple(SchedulingException(null), SchedulingException.DEFAULT_MESSAGE, "SchedulingException"),
        ).forEach { (error, genericMessage, loggedError) ->

            `when`("the underlying logic throws a ${error::class.simpleName} with the message: [$loggedError]") {

                val monitorActionsMock = getMock(httpMonitorActions)
                val monitorDto = HttpMonitorCreateDto(
                    name = "test",
                    url = "https://valid-url.com",
                    uptimeCheckInterval = 60
                )
                val request = HttpRequest.POST("/api/v2/http-monitors", monitorDto)
                every { monitorActionsMock.createMonitor(any()) } throws error

                val logs = ListAppender<ILoggingEvent>().apply { start() }
                val handlerLogger = LoggerFactory.getLogger(GlobalErrorHandler::class.java) as Logger
                handlerLogger.addAppender(logs)
                val exception = try {
                    shouldThrow<HttpClientResponseException> {
                        client
                            .exchange(
                                request,
                                Argument.of(HttpMonitorDto::class.java),
                                Argument.of(ServiceError::class.java)
                            )
                            .awaitFirst()
                    }
                } finally {
                    handlerLogger.detachAppender(logs)
                }

                then("should return a 500 with a generic message, and log the details under the same error ID") {
                    exception.status shouldBe HttpStatus.INTERNAL_SERVER_ERROR
                    val message = exception.response.getBodyAs<ServiceError>().shouldNotBeNull().message.orEmpty()
                    val errorId = Regex("""^${Regex.escape(genericMessage)} \(error ID: ([0-9a-f]{8})\)$""")
                        .find(message).shouldNotBeNull().groupValues[1]
                    val logEvent = logs.list.single()
                    logEvent.level shouldBe Level.ERROR
                    logEvent.formattedMessage shouldBe
                        "[error ID: $errorId] POST [/api/v2/http-monitors] failed: $loggedError"
                }
            }
        }

        `when`("it is called with a valid body but the underlying logic throws a DuplicationError") {

            val monitorActionsMock = getMock(httpMonitorActions)
            val monitorDto = HttpMonitorCreateDto(
                name = "test",
                url = "https://valid-url.com",
                uptimeCheckInterval = 60
            )
            val request = HttpRequest.POST("/api/v2/http-monitors", monitorDto)

            every { monitorActionsMock.createMonitor(any()) } throws DuplicationException("This is an error message")

            val exception = shouldThrow<HttpClientResponseException> {
                client
                    .exchange(request, Argument.of(HttpMonitorDto::class.java), Argument.of(ServiceError::class.java))
                    .awaitFirst()
            }

            then("should return a 409 with the correct error message") {

                exception.status shouldBe HttpStatus.CONFLICT
                val responseBody = exception.response.getBodyAs<ServiceError>().shouldNotBeNull()
                responseBody.message shouldBe "This is an error message"
            }
        }
    }
}) {
    @MockBean(HttpMonitorActions::class)
    fun httpMonitorActions(): HttpMonitorActions = mockk()
}
