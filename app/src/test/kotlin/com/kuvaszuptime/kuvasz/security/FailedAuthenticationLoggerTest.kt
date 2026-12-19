package com.kuvaszuptime.kuvasz.security

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.kuvaszuptime.kuvasz.config.AdminAuthConfig
import com.kuvaszuptime.kuvasz.mocks.generateCredentials
import com.kuvaszuptime.kuvasz.repositories.SettingsRepository
import com.kuvaszuptime.kuvasz.security.api.HeaderApiKeyReader.Companion.API_KEY_HEADER_NAME
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.micronaut.context.annotation.Property
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpRequest
import io.micronaut.http.MutableHttpRequest
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.http.cookie.Cookie
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import kotlinx.coroutines.reactive.awaitFirst
import org.slf4j.LoggerFactory

@MicronautTest
@Property(name = "micronaut.security.enabled", value = "true")
@Property(name = "admin-auth.api-key", value = TEST_API_KEY)
@Property(name = "admin-auth.username", value = TEST_USERNAME)
@Property(name = "admin-auth.password", value = TEST_PASSWORD)
@Property(name = "micronaut.http.client.follow-redirects", value = "false")
@Property(name = "app-config.log-failed-authentications", value = "true")
class FailedAuthenticationLoggerTest(
    @Client("/") client: HttpClient,
    authConfig: AdminAuthConfig,
    settingsRepository: SettingsRepository,
) : BehaviorSpec({

    given("the settings") {

        `when`("they are requested") {
            val settings = settingsRepository.getSettings()

            then("they should show that the failed authentication attempts are logged") {
                settings.authentication.failedAttemptLoggingEnabled shouldBe true
            }
        }
    }

    suspend fun logsOf(request: MutableHttpRequest<*>): List<ILoggingEvent> {
        val logs = ListAppender<ILoggingEvent>().apply { start() }
        val filterLogger = LoggerFactory.getLogger(FailedAuthenticationLogger::class.java) as Logger
        filterLogger.addAppender(logs)
        try {
            client.exchange(request).awaitFirst()
        } catch (_: HttpClientResponseException) {
            // The status codes are covered by AuthenticationTest, only the logs matter here
        } finally {
            filterLogger.detachAppender(logs)
        }
        return logs.list
    }

    fun login(valid: Boolean, path: String = "/auth/login") =
        HttpRequest.POST(path, generateCredentials(authConfig, valid))

    given("a request that presents credentials") {

        mapOf(
            "the login form with a wrong password" to login(valid = false),
            "the login form with a trailing slash in the path" to login(valid = false, path = "/auth/login/"),
            "the login form with doubled slashes in the path" to login(valid = false, path = "/auth//login"),
            "a wrong API key in the X-API-KEY header" to
                HttpRequest.GET<Any>("/api/v2/http-monitors").header(API_KEY_HEADER_NAME, "wrong-api-key"),
            "a wrong API key in the Authorization header" to
                HttpRequest.GET<Any>("/api/v2/http-monitors").bearerAuth("wrong-api-key"),
            "a wrong API key to a public endpoint" to
                HttpRequest.GET<Any>("/api/v2/health").header(API_KEY_HEADER_NAME, "wrong-api-key"),
        ).forEach { [credentials, request] ->

            `when`("it presents $credentials") {
                val logs = logsOf(request)

                then("it should log the failed attempt with the address of the client, without the credentials") {
                    val logEvent = logs.single()
                    logEvent.level shouldBe Level.WARN
                    logEvent.formattedMessage shouldBe
                        "Failed authentication attempt from [127.0.0.1], no forwarded-for header " +
                        "(${request.method} [${request.path}])"
                }
            }
        }

        mapOf(
            "the login form with the right password" to login(valid = true),
            "the right API key in the X-API-KEY header" to
                HttpRequest.GET<Any>("/api/v2/http-monitors").header(API_KEY_HEADER_NAME, TEST_API_KEY),
            "the right API key in the Authorization header" to
                HttpRequest.GET<Any>("/api/v2/http-monitors").bearerAuth(TEST_API_KEY),
        ).forEach { [credentials, request] ->

            `when`("it presents $credentials") {
                val logs = logsOf(request)

                then("it should not log anything") {
                    logs.shouldBeEmpty()
                }
            }
        }

        mapOf(
            "X-Forwarded-For" to "203.0.113.7, 10.0.0.1",
            HttpHeaders.FORWARDED to "for=203.0.113.7, for=10.0.0.1;proto=https",
        ).forEach { [header, value] ->

            `when`("it fails through a proxy that sets the $header header") {
                val logs = logsOf(login(valid = false).header(header, value))

                then("it should log the address of the connection first, then the forwarded addresses") {
                    logs.single().formattedMessage shouldBe
                        "Failed authentication attempt from [127.0.0.1], forwarded for: [203.0.113.7, 10.0.0.1] " +
                        "(POST [/auth/login])"
                }
            }
        }

        `when`("it fails with a malformed Forwarded header, which can't be parsed") {
            val logs = logsOf(login(valid = false).header(HttpHeaders.FORWARDED, "for=\""))

            then("it should still log the attempt") {
                logs.single().formattedMessage shouldBe
                    "Failed authentication attempt from [127.0.0.1], unreadable forwarded-for header " +
                    "(POST [/auth/login])"
            }
        }
    }

    given("a request that doesn't present credentials") {

        mapOf(
            "a secured endpoint" to HttpRequest.GET("/api/v2/http-monitors"),
            "a secured endpoint with an outdated session cookie" to
                HttpRequest.GET<Any>("/api/v2/http-monitors").cookie(Cookie.of("JWT", "outdated")),
            "a public endpoint" to HttpRequest.GET("/api/v2/health"),
            "a public endpoint with the basic auth header of a proxy, which Kuvasz doesn't read" to
                HttpRequest.GET<Any>("/api/v2/health").basicAuth("proxy-user", "proxy-password"),
        ).forEach { [endpoint, request] ->

            `when`("it calls $endpoint") {
                val logs = logsOf(request)

                then("it should not log anything") {
                    logs.shouldBeEmpty()
                }
            }
        }
    }

    given("a login form sent from another site") {

        `when`("the browser of a visitor is made to send it with a wrong password") {
            val logs = logsOf(login(valid = false).header(HttpHeaders.SEC_FETCH_SITE, "cross-site"))

            then("it should not log anything, because it's rejected before the password is checked") {
                logs.shouldBeEmpty()
            }
        }
    }
})
