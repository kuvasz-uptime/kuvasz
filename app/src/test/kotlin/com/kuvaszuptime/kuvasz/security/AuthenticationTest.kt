package com.kuvaszuptime.kuvasz.security

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.config.AdminAuthConfig
import com.kuvaszuptime.kuvasz.controllers.MCP_PATH
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.mocks.generateCredentials
import com.kuvaszuptime.kuvasz.security.api.HeaderApiKeyReader
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.micronaut.context.ApplicationContext
import io.micronaut.context.annotation.Property
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpMethod
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.http.client.multipart.MultipartBody
import io.micronaut.runtime.server.EmbeddedServer
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import kotlinx.coroutines.future.await
import kotlinx.coroutines.reactive.awaitFirst
import java.net.URI
import java.net.http.HttpResponse
import java.util.Base64
import java.net.http.HttpClient as JdkHttpClient
import java.net.http.HttpRequest as JdkHttpRequest

const val TEST_API_KEY = "Api1234567890123"
const val TEST_MCP_API_KEY = "Mcp1234567890123"
const val TEST_USERNAME = "test-user"
const val TEST_PASSWORD = "test-pass-test-pass-test-pass"

@MicronautTest(environments = ["enabled-metrics-prometheus"])
@Property(name = "micronaut.security.enabled", value = "true")
@Property(name = "admin-auth.api-key", value = TEST_API_KEY)
@Property(name = "admin-auth.username", value = TEST_USERNAME)
@Property(name = "admin-auth.password", value = TEST_PASSWORD)
@Property(name = "micronaut.http.client.follow-redirects", value = "false")
class AuthenticationTest(
    @Client("/") client: HttpClient,
    authConfig: AdminAuthConfig,
    applicationContext: ApplicationContext,
    embeddedServer: EmbeddedServer,
) : BehaviorSpec(
    {

        given("a public API endpoint") {

            `when`("an anonymous user calls it") {
                val response = client.exchange("/api/v2/health").awaitFirst()
                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }

        given("the heartbeat signaling endpoints") {

            `when`("an anonymous user calls it") {
                val heartbeatResponseGet = client.exchange("/api/v2/push-monitors/heartbeats/12345678").awaitFirst()
                val failureResponseGet = client
                    .exchange("/api/v2/push-monitors/heartbeats/12345678/failure")
                    .awaitFirst()
                val heartbeatResponsePost = client
                    .exchange(
                        HttpRequest.create<Any>(HttpMethod.POST, "/api/v2/push-monitors/heartbeats/12345678")
                    )
                    .awaitFirst()
                val failureResponsePost = client
                    .exchange(
                        HttpRequest.create<Any>(HttpMethod.POST, "/api/v2/push-monitors/heartbeats/12345678/failure")
                    )
                    .awaitFirst()

                then("it should return 200") {
                    heartbeatResponseGet.status shouldBe HttpStatus.ACCEPTED
                    failureResponseGet.status shouldBe HttpStatus.ACCEPTED
                    heartbeatResponsePost.status shouldBe HttpStatus.ACCEPTED
                    failureResponsePost.status shouldBe HttpStatus.ACCEPTED
                }
            }
        }

        given("the /auth/login endpoint") {

            `when`("the user provides the right credentials") {
                val credentials = generateCredentials(authConfig, valid = true)
                val request = HttpRequest.POST("/auth/login", credentials)
                val response = client.exchange(request, String::class.java).awaitFirst()

                then("it should set the JWT cookie and redirect to /") {
                    response.status shouldBe HttpStatus.SEE_OTHER
                    response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                        locationHeader shouldBe "/"
                    }
                    response.headers.get(HttpHeaders.SET_COOKIE).shouldNotBeNull().let { setCookieHeader ->
                        setCookieHeader shouldContain "JWT="
                        setCookieHeader shouldContain "SameSite=Lax"
                    }
                }
            }

            `when`("a user provides bad credentials") {
                val credentials = generateCredentials(authConfig, valid = false)
                val request = HttpRequest.POST("/auth/login", credentials)
                val response = client.exchange(request, String::class.java).awaitFirst()

                then("it should not set the JWT cookie and redirect to login with an error") {
                    response.status shouldBe HttpStatus.SEE_OTHER
                    response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                        locationHeader shouldBe "/login?error=true"
                    }
                    response.headers.get(HttpHeaders.SET_COOKIE).shouldBeNull()
                }
            }

            listOf("cross-site", "same-site").forEach { secFetchSite ->
                `when`("the browser reports that the login form was sent by a $secFetchSite page") {
                    val request = HttpRequest.POST("/auth/login", generateCredentials(authConfig, valid = true))
                        .header(HttpHeaders.SEC_FETCH_SITE, secFetchSite)
                    val exception = shouldThrow<HttpClientResponseException> {
                        client.exchange(request, String::class.java).awaitFirst()
                    }

                    then("it should be rejected even without a session cookie") {
                        exception.status shouldBe HttpStatus.FORBIDDEN
                    }
                }
            }

            `when`("the browser reports that the login form was sent by Kuvasz itself") {
                val request = HttpRequest.POST("/auth/login", generateCredentials(authConfig, valid = true))
                    .header(HttpHeaders.SEC_FETCH_SITE, "same-origin")
                val response = client.exchange(request, String::class.java).awaitFirst()

                then("it should log the user in") {
                    response.status shouldBe HttpStatus.SEE_OTHER
                    response.headers.get(HttpHeaders.LOCATION) shouldBe "/"
                }
            }
        }

        given("the logging of the failed authentication attempts") {

            `when`("it isn't turned on") {
                then("its filter shouldn't be loaded at all") {
                    applicationContext.containsBean(FailedAuthenticationLogger::class.java) shouldBe false
                }
            }
        }

        given("a state-changing request authenticated by the JWT cookie") {
            val importPath = "/api/v2/monitors/import/yaml?dryRun=true"

            suspend fun importRequest(secFetchSite: String?, withCookie: Boolean = true, withApiKey: Boolean = false) =
                HttpRequest.POST(
                    importPath,
                    MultipartBody.builder()
                        .addPart("file", "monitors.yml", MediaType.APPLICATION_YAML_TYPE, "{}".toByteArray())
                        .build(),
                )
                    .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                    .apply {
                        if (withCookie) header(HttpHeaders.COOKIE, "JWT=${getValidJWT(client, authConfig)}")
                        if (withApiKey) header(HeaderApiKeyReader.API_KEY_HEADER_NAME, TEST_API_KEY)
                        if (secFetchSite != null) header(HttpHeaders.SEC_FETCH_SITE, secFetchSite)
                    }

            listOf("cross-site", "same-site").forEach { secFetchSite ->
                `when`("the browser reports that it was initiated by a $secFetchSite page") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        client.exchange(importRequest(secFetchSite), String::class.java).awaitFirst()
                    }

                    then("it should return 403") {
                        exception.status shouldBe HttpStatus.FORBIDDEN
                    }
                }
            }

            listOf("same-origin", "none", null).forEach { secFetchSite ->
                `when`("the Sec-Fetch-Site header is ${secFetchSite ?: "missing"}") {
                    val response = client.exchange(importRequest(secFetchSite), String::class.java).awaitFirst()

                    then("it should return 200") {
                        response.status shouldBe HttpStatus.OK
                    }
                }
            }

            `when`("a cross-site request is authenticated by an API key instead of the cookie") {
                val request = importRequest("cross-site", withCookie = false, withApiKey = true)
                val response = client.exchange(request, String::class.java).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a cross-site request with the cookie only reads something") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors")
                    .header(HttpHeaders.COOKIE, "JWT=${getValidJWT(client, authConfig)}")
                    .header(HttpHeaders.SEC_FETCH_SITE, "cross-site")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a cross-site heartbeat of a push monitor carries the cookie") {
                val request = HttpRequest.create<Any>(HttpMethod.POST, "/api/v2/push-monitors/heartbeats/12345678")
                    .header(HttpHeaders.COOKIE, "JWT=${getValidJWT(client, authConfig)}")
                    .header(HttpHeaders.SEC_FETCH_SITE, "cross-site")
                val response = client.exchange(request).awaitFirst()

                then("it should be accepted, as the heartbeats are anonymous anyway") {
                    response.status shouldBe HttpStatus.ACCEPTED
                }
            }

            `when`("a cross-site request to an OAuth endpoint carries the cookie") {
                val request = HttpRequest.create<Any>(HttpMethod.POST, "/oauth/callback/oidc")
                    .header(HttpHeaders.COOKIE, "JWT=${getValidJWT(client, authConfig)}")
                    .header(HttpHeaders.SEC_FETCH_SITE, "cross-site")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should not be rejected as a cross-site request, the OAuth state protects it") {
                    exception.status shouldNotBe HttpStatus.FORBIDDEN
                }
            }
        }

        given("a secured API endpoint") {

            `when`("an anonymous user calls it") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/http-monitors").awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").header("X-API-KEY", "irrelevant")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides a wrong API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").bearerAuth("irrelevant")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides an empty API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").header("X-API-KEY", "")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides an empty API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").bearerAuth("")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            // Micronaut accepts them by default, but they'd bypass the cross-site protection and the failed login logs
            `when`("a user provides the right username and password with HTTP Basic authentication") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").basicAuth(TEST_USERNAME, TEST_PASSWORD)
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 401 without offering HTTP Basic authentication to the browser") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                    exception.response.headers.getAll(HttpHeaders.WWW_AUTHENTICATE).forEach {
                        it shouldNotContain "Basic"
                    }
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val jwt = getValidJWT(client, authConfig)

                val request = HttpRequest
                    .GET<Any>("/api/v2/http-monitors")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }

        // The API key used to be accepted only on the v2 paths
        given("a secured v3 API endpoint") {

            `when`("an anonymous user calls it") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v3/http-monitors").awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/api/v3/http-monitors").header("X-API-KEY", "irrelevant")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/api/v3/http-monitors").header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/api/v3/http-monitors").bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val jwt = getValidJWT(client, authConfig)

                val request = HttpRequest
                    .GET<Any>("/api/v3/http-monitors")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }

        given("a secured endpoint, requested with an unusual form of its path") {

            listOf(
                "/api//v2/http-monitors",
                "/api/v2/./http-monitors",
                "/api/v2/../v2/http-monitors",
                "/api/v2/http-monitors/",
                "/api/v2/http-monitors;x=y",
                "/api/v2/%68ttp-monitors",
                "/mcp/",
                "/%6Dcp",
            ).forEach { path ->
                `when`("an anonymous user calls $path") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        client.exchange(path).awaitFirst()
                    }
                    then("it should return 401") {
                        exception.status shouldBe HttpStatus.UNAUTHORIZED
                    }
                }
            }

            // The Micronaut client would take the first segment after the leading "//" as a host name
            listOf("//api/v2/http-monitors", "//mcp").forEach { path ->
                `when`("an anonymous user calls $path") {
                    val response = JdkHttpClient.newHttpClient().use { jdkClient ->
                        jdkClient.sendAsync(
                            JdkHttpRequest.newBuilder(URI.create("${embeddedServer.url}$path")).build(),
                            HttpResponse.BodyHandlers.discarding(),
                        ).await()
                    }
                    then("it should return 401") {
                        response.statusCode() shouldBe HttpStatus.UNAUTHORIZED.code
                    }
                }
            }

            // Their raw path matches a public rule, so only the router keeps them away from the secured endpoint
            listOf(
                "/api/v2/push-monitors/heartbeats/../../http-monitors",
                "/status/../api/v2/http-monitors",
                "/api%2Fv2/http-monitors",
            ).forEach { path ->
                `when`("an anonymous user calls $path") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        client.exchange(path).awaitFirst()
                    }
                    then("it should not reach the endpoint") {
                        exception.status shouldBe HttpStatus.NOT_FOUND
                    }
                }
            }
        }

        given("the token introspection endpoint of Micronaut") {

            listOf(HttpMethod.GET, HttpMethod.POST).forEach { method ->
                `when`("an anonymous user calls it with $method") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        client.exchange(HttpRequest.create<Any>(method, "/token_info")).awaitFirst()
                    }
                    then("it should return 401") {
                        exception.status shouldBe HttpStatus.UNAUTHORIZED
                    }
                }
            }
        }

        given("a JWT cookie that wasn't signed by Kuvasz") {
            val [header, payload, signature] = getValidJWT(client, authConfig).split(".")
            val claims = String(Base64.getUrlDecoder().decode(payload))
            fun encode(json: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())

            listOf(
                "unsigned" to "${encode("""{"alg":"none"}""")}.$payload.",
                "tampered" to "$header.${encode(claims.replaceFirst("{", """{"forged":true,"""))}.$signature",
            ).forEach { (kind, jwt) ->
                `when`("an API endpoint is called with a(n) $kind JWT") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        client.exchange(
                            HttpRequest.GET<Any>("/api/v2/http-monitors").header(HttpHeaders.COOKIE, "JWT=$jwt")
                        ).awaitFirst()
                    }
                    then("it should return 401") {
                        exception.status shouldBe HttpStatus.UNAUTHORIZED
                    }
                }

                `when`("a UI page is opened with a(n) $kind JWT") {
                    val response = client.exchange(
                        HttpRequest.GET<Any>("/settings").header(HttpHeaders.COOKIE, "JWT=$jwt")
                    ).awaitFirst()
                    then("it should redirect to the login page") {
                        response.status shouldBe HttpStatus.SEE_OTHER
                        response.headers.get(HttpHeaders.LOCATION) shouldBe "/login"
                    }
                }
            }
        }

        given("the management endpoints of Micronaut that Kuvasz doesn't use") {

            listOf(
                HttpMethod.GET to "beans",
                HttpMethod.GET to "info",
                HttpMethod.GET to "metrics",
                HttpMethod.POST to "refresh",
                HttpMethod.GET to "routes",
                HttpMethod.GET to "threaddump",
            ).forEach { (method, endpoint) ->
                `when`("a user with the API key calls $method /api/v2/$endpoint") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        client.exchange(
                            HttpRequest.create<Any>(method, "/api/v2/$endpoint")
                                .header(HeaderApiKeyReader.API_KEY_HEADER_NAME, TEST_API_KEY)
                        ).awaitFirst()
                    }
                    then("it should return 404, as the endpoint is turned off") {
                        exception.status shouldBe HttpStatus.NOT_FOUND
                    }
                }
            }
        }

        given("the CSV export of the incidents") {
            val exportPath = "/api/v3/incidents/export/csv"

            `when`("an anonymous user calls it") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(HttpRequest.GET<Any>(exportPath).accept("text/csv")).awaitFirst()
                }

                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides the right API key") {
                val request = HttpRequest.GET<Any>(exportPath).accept("text/csv").header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie, like on the web UI") {
                val request = HttpRequest.GET<Any>(exportPath)
                    .accept("text/csv")
                    .header(HttpHeaders.COOKIE, "JWT=${getValidJWT(client, authConfig)}")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }

        // Only the web UI calls the internal endpoints, so the API key is not accepted there
        given("an internal API endpoint") {

            `when`("an anonymous user calls it") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/internal/monitors").awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/api/internal/monitors").header("X-API-KEY", TEST_API_KEY)
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val jwt = getValidJWT(client, authConfig)

                val request = HttpRequest
                    .GET<Any>("/api/internal/monitors")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }

        given("the /prometheus API endpoint") {

            `when`("an anonymous user calls it") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/prometheus").awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/api/v2/prometheus").header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/api/v2/prometheus").bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }

        given("a secured UI endpoint") {

            `when`("an anonymous user calls it") {
                val response = client.exchange("/http-monitors").awaitFirst()

                then("it should return 303 to /login") {
                    response.status() shouldBe HttpStatus.SEE_OTHER
                    response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                        locationHeader shouldBe "/login"
                    }
                }
            }

            `when`("it receives a valid API key in the X-API-KEY header") {

                val request = HttpRequest.GET<Any>("/http-monitors").header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 303 to /login") {
                    response.status shouldBe HttpStatus.SEE_OTHER
                    response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                        locationHeader shouldBe "/login"
                    }
                }
            }

            `when`("it receives a valid API key in the Authorization header") {

                val request = HttpRequest.GET<Any>("/http-monitors").bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 303 to /login") {
                    response.status shouldBe HttpStatus.SEE_OTHER
                    response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                        locationHeader shouldBe "/login"
                    }
                }
            }

            `when`("it receives the right username and password with HTTP Basic authentication") {

                val request = HttpRequest.GET<Any>("/http-monitors").basicAuth(TEST_USERNAME, TEST_PASSWORD)
                val response = client.exchange(request).awaitFirst()

                then("it should return 303 to /login") {
                    response.status shouldBe HttpStatus.SEE_OTHER
                    response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                        locationHeader shouldBe "/login"
                    }
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val jwt = getValidJWT(client, authConfig)
                val response = client.exchange(
                    HttpRequest.GET<Any>("/http-monitors").header(HttpHeaders.COOKIE, "JWT=$jwt")
                ).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }
    }
)

@MicronautTest
@Property(name = "micronaut.security.enabled", value = "true")
@Property(name = "admin-auth.username", value = TEST_USERNAME)
@Property(name = "admin-auth.password", value = TEST_PASSWORD)
@Property(name = "micronaut.http.client.follow-redirects", value = "false")
class ApiKeyDisabledAuthenticationTest(
    @Client("/") client: HttpClient,
    authConfig: AdminAuthConfig,
) : BehaviorSpec(
    {
        // No admin-auth.api-key is configured, so API key-based authentication is disabled
        given("a secured API endpoint - without a configured API key") {

            `when`("an anonymous user calls it") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/http-monitors").awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides any API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").header("X-API-KEY", "irrelevant")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }
                then("it should return 401, as API key auth is disabled") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides any API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").bearerAuth("irrelevant")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }
                then("it should return 401, as API key auth is disabled") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides an empty API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").header("X-API-KEY", "")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }
                then("it should return 401, as API key auth is disabled") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides an empty API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/api/v2/http-monitors").bearerAuth("")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }
                then("it should return 401, as API key auth is disabled") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val jwt = getValidJWT(client, authConfig)
                val request = HttpRequest
                    .GET<Any>("/api/v2/http-monitors")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200, as the web UI session login still works") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }

        // No admin-auth.mcp-api-key is configured, so MCP API key-based authentication is disabled
        given("the MCP endpoint - without a configured MCP API key") {

            `when`("an anonymous user calls it") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(HttpRequest.POST(MCP_PATH, emptyMap<String, Any>())).awaitFirst()
                }
                then("it should return 401") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides any MCP API key in the X-API-KEY header") {
                val request = HttpRequest.POST(MCP_PATH, emptyMap<String, Any>()).header("X-API-KEY", "irrelevant")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }
                then("it should return 401, as MCP API key auth is disabled") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides any MCP API key in the Authorization header") {
                val request = HttpRequest.POST(MCP_PATH, emptyMap<String, Any>()).bearerAuth("irrelevant")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }
                then("it should return 401, as MCP API key auth is disabled") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides an empty MCP API key in the X-API-KEY header") {
                val request = HttpRequest.POST(MCP_PATH, emptyMap<String, Any>()).header("X-API-KEY", "")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }
                then("it should return 401, as MCP API key auth is disabled") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides an empty MCP API key in the Authorization header") {
                val request = HttpRequest.POST(MCP_PATH, emptyMap<String, Any>()).bearerAuth("")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }
                then("it should return 401, as MCP API key auth is disabled") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val jwt = getValidJWT(client, authConfig)
                val request = HttpRequest
                    .POST(MCP_PATH, emptyMap<String, Any>())
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }
                then("it should return 403, as a web UI session is authenticated but does not grant ROLE_MCP") {
                    exception.status shouldBe HttpStatus.FORBIDDEN
                }
            }
        }
    }
)

@MicronautTest(environments = ["full-default-status-page-config"])
@Property(name = "micronaut.security.enabled", value = "true")
@Property(name = "admin-auth.api-key", value = TEST_API_KEY)
@Property(name = "admin-auth.username", value = TEST_USERNAME)
@Property(name = "admin-auth.password", value = TEST_PASSWORD)
@Property(name = "micronaut.http.client.follow-redirects", value = "false")
class PublicStatusPageAuthenticationTest(
    @Client("/") client: HttpClient,
    authConfig: AdminAuthConfig,
) : DatabaseBehaviorSpec() {
    init {

        given("a public default status page") {

            `when`("an anonymous user requests it") {
                val response = client.exchange("/status").awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("an anonymous user requests it - API") {
                val response = client.exchange("/api/v2/status-pages/0/details").awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/status").header("X-API-KEY", "irrelevant")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header - API") {
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .header("X-API-KEY", "irrelevant")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides a wrong API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/status").bearerAuth("irrelevant")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides a wrong API key in the Authorization header - API") {
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .bearerAuth("irrelevant")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/status").header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header") {
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/status").bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the Authorization header") {
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val jwt = getValidJWT(client, authConfig)

                val request = HttpRequest
                    .GET<Any>("/status")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie - API") {
                val jwt = getValidJWT(client, authConfig)

                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }

        given("a public custom status page") {

            `when`("an anonymous user requests it") {
                val statusPage = createStatusPage(dslContext, public = true)
                val response = client.exchange("/status/${statusPage.slug}").awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("an anonymous user requests it - API") {
                val statusPage = createStatusPage(dslContext, public = true)
                val response = client.exchange("/api/v2/status-pages/${statusPage.id}/details").awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header") {
                val statusPage = createStatusPage(dslContext, public = true)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .header("X-API-KEY", "irrelevant")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header - API") {
                val statusPage = createStatusPage(dslContext, public = true)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .header("X-API-KEY", "irrelevant")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides a wrong API key in the Authorization header") {
                val statusPage = createStatusPage(dslContext, public = true)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .bearerAuth("irrelevant")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides a wrong API key in the Authorization header - API") {
                val statusPage = createStatusPage(dslContext, public = true)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .bearerAuth("irrelevant")
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header") {
                val statusPage = createStatusPage(dslContext, public = true)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header - API") {
                val statusPage = createStatusPage(dslContext, public = true)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the Authorization header") {
                val statusPage = createStatusPage(dslContext, public = true)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the Authorization header - API") {
                val statusPage = createStatusPage(dslContext, public = true)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val statusPage = createStatusPage(dslContext, public = true)
                val jwt = getValidJWT(client, authConfig)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie - API") {
                val statusPage = createStatusPage(dslContext, public = true)
                val jwt = getValidJWT(client, authConfig)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }
    }
}

@MicronautTest(environments = ["private-default-status-page-config"])
@Property(name = "micronaut.security.enabled", value = "true")
@Property(name = "admin-auth.api-key", value = TEST_API_KEY)
@Property(name = "admin-auth.username", value = TEST_USERNAME)
@Property(name = "admin-auth.password", value = TEST_PASSWORD)
@Property(name = "micronaut.http.client.follow-redirects", value = "false")
class PrivateStatusPageAuthenticationTest(
    @Client("/") client: HttpClient,
    authConfig: AdminAuthConfig,
) : DatabaseBehaviorSpec() {
    init {

        given("a private default status page") {

            `when`("an anonymous user requests it") {
                val ex = shouldThrow<HttpClientResponseException> { client.exchange("/status").awaitFirst() }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("an anonymous user requests it - API") {
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/status-pages/0/details").awaitFirst()
                }

                then("it should return 401") {
                    ex.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/status").header("X-API-KEY", "irrelevant")
                val ex = shouldThrow<HttpClientResponseException> { client.exchange(request).awaitFirst() }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header - API") {
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .header("X-API-KEY", "irrelevant")
                val ex = shouldThrow<HttpClientResponseException> { client.exchange(request).awaitFirst() }

                then("it should return 401") {
                    ex.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides a wrong API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/status").bearerAuth("irrelevant")
                val ex = shouldThrow<HttpClientResponseException> { client.exchange(request).awaitFirst() }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("a user provides a wrong API key in the Authorization header - API") {
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .bearerAuth("irrelevant")
                val ex = shouldThrow<HttpClientResponseException> { client.exchange(request).awaitFirst() }

                then("it should return 401") {
                    ex.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header") {
                val request = HttpRequest.GET<Any>("/status").header("X-API-KEY", TEST_API_KEY)
                val ex = shouldThrow<HttpClientResponseException> { client.exchange(request).awaitFirst() }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header - API") {
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the Authorization header") {
                val request = HttpRequest.GET<Any>("/status").bearerAuth(TEST_API_KEY)
                val ex = shouldThrow<HttpClientResponseException> { client.exchange(request).awaitFirst() }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("a user provides the right API key in the Authorization header - API") {
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val jwt = getValidJWT(client, authConfig)

                val request = HttpRequest
                    .GET<Any>("/status")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie - API") {
                val jwt = getValidJWT(client, authConfig)

                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/0/details")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }

        given("a private custom status page") {

            `when`("an anonymous user requests it") {
                val statusPage = createStatusPage(dslContext, public = false)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange("/status/${statusPage.slug}").awaitFirst()
                }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("an anonymous user requests it - API") {
                val statusPage = createStatusPage(dslContext, public = false)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/status-pages/${statusPage.id}/details").awaitFirst()
                }

                then("it should return 401") {
                    ex.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header") {
                val statusPage = createStatusPage(dslContext, public = false)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .header("X-API-KEY", "irrelevant")
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("a user provides a wrong API key in the X-API-KEY header - API") {
                val statusPage = createStatusPage(dslContext, public = false)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .header("X-API-KEY", "irrelevant")
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 401") {
                    ex.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides a wrong API key in the Authorization header") {
                val statusPage = createStatusPage(dslContext, public = false)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .bearerAuth("irrelevant")
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("a user provides a wrong API key in the Authorization header - API") {
                val statusPage = createStatusPage(dslContext, public = false)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .bearerAuth("irrelevant")
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 401") {
                    ex.status shouldBe HttpStatus.UNAUTHORIZED
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header") {
                val statusPage = createStatusPage(dslContext, public = false)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .header("X-API-KEY", TEST_API_KEY)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("a user provides the right API key in the X-API-KEY header - API") {
                val statusPage = createStatusPage(dslContext, public = false)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user provides the right API key in the Authorization header") {
                val statusPage = createStatusPage(dslContext, public = false)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .bearerAuth(TEST_API_KEY)
                val ex = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("it should return 404") {
                    ex.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("a user provides the right API key in the Authorization header - API") {
                val statusPage = createStatusPage(dslContext, public = false)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie") {
                val statusPage = createStatusPage(dslContext, public = false)
                val jwt = getValidJWT(client, authConfig)
                val request = HttpRequest
                    .GET<Any>("/status/${statusPage.slug}")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }

            `when`("a user is authenticated via a JWT cookie - API") {
                val statusPage = createStatusPage(dslContext, public = false)
                val jwt = getValidJWT(client, authConfig)
                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/${statusPage.id}/details")
                    .header(HttpHeaders.COOKIE, "JWT=$jwt")

                val response = client.exchange(request).awaitFirst()

                then("it should return 200") {
                    response.status shouldBe HttpStatus.OK
                }
            }
        }
    }
}

suspend fun getValidJWT(client: HttpClient, authConfig: AdminAuthConfig): String {
    val credentials = generateCredentials(authConfig, valid = true)
    val request = HttpRequest.POST("/auth/login", credentials)
    val response = client.exchange(request, String::class.java).awaitFirst()
    val jwt = response.headers.get(HttpHeaders.SET_COOKIE).let { cookieHeader ->
        cookieHeader
            ?.split(";")
            ?.firstOrNull { it.startsWith("JWT=") }
            ?.substringAfter("JWT=")
    }
    jwt.shouldNotBeNull()

    return jwt
}
