package com.kuvaszuptime.kuvasz.security

import com.kuvaszuptime.kuvasz.DatabaseStringSpec
import com.kuvaszuptime.kuvasz.config.AdminAuthConfig
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mocks.createDnsMonitor
import com.kuvaszuptime.kuvasz.mocks.createDockerMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createIcmpMonitor
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.mocks.createTcpMonitor
import com.kuvaszuptime.kuvasz.repositories.DnsMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.DockerMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.TcpMonitorRepository
import com.kuvaszuptime.kuvasz.security.ui.UnauthenticatedOnly
import com.kuvaszuptime.kuvasz.security.ui.WebSecured
import com.kuvaszuptime.kuvasz.util.UIDefaults
import com.kuvaszuptime.kuvasz.util.getBodyAs
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.data.forAll
import io.kotest.data.headers
import io.kotest.data.row
import io.kotest.data.table
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.optional.shouldBePresent
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.micronaut.context.annotation.Property
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpMethod
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.micronaut.views.htmx.http.HtmxRequestHeaders
import io.micronaut.views.htmx.http.HtmxResponseHeaders
import io.micronaut.web.router.Router
import kotlinx.coroutines.reactive.awaitFirst

@MicronautTest
@Property(name = "micronaut.security.enabled", value = "true")
@Property(name = "admin-auth.api-key", value = TEST_API_KEY)
@Property(name = "admin-auth.username", value = TEST_USERNAME)
@Property(name = "admin-auth.password", value = TEST_PASSWORD)
@Property(name = "micronaut.http.client.follow-redirects", value = "false")
class WebUIAuthenticationTest(
    @param:Client("/") private val client: HttpClient,
    private val authConfig: AdminAuthConfig,
    httpMonitorRepository: HttpMonitorRepository,
    pushMonitorRepository: PushMonitorRepository,
    icmpMonitorRepository: IcmpMonitorRepository,
    tcpMonitorRepository: TcpMonitorRepository,
    dnsMonitorRepository: DnsMonitorRepository,
    dockerMonitorRepository: DockerMonitorRepository,
    router: Router,
) : DatabaseStringSpec() {
    init {

        // The /api and /mcp routes are secured by the intercept-url-map, the UI routes by their annotations, as the
        // intercept-url-map lets everything else through
        "every web UI route should be secured, unless it's public on purpose" {
            val unsecuredRoutes = router.uriRoutes()
                .filter { route -> route.httpMethod != HttpMethod.HEAD }
                .filter { route -> listOf("/api/", "/mcp").none { route.uriMatchTemplate.toString().startsWith(it) } }
                .filter { route ->
                    with(route.annotationMetadata) {
                        !hasAnnotation(WebSecured::class.java) && !hasAnnotation(UnauthenticatedOnly::class.java)
                    }
                }
                .map { route -> "${route.httpMethod} ${route.uriMatchTemplate}" }
                .toList()

            unsecuredRoutes shouldContainExactlyInAnyOrder listOf(
                "GET ${UIDefaults.STATUS_PAGE_PATH}",
                "GET ${UIDefaults.STATUS_PAGE_PATH}/{slug}",
                // The endpoints of Micronaut Security, secured by their own @Secured annotations
                "POST /auth/login",
                "GET /auth/logout",
                "POST /auth/logout",
                "GET /token_info",
                "POST /token_info",
                // The OAuth metadata of the MCP server, public by the MCP specification
                "GET /.well-known/oauth-protected-resource",
                "GET /.well-known/oauth-protected-resource{path:.+}",
            )
        }

        "all the web UI endpoints should be secured - anonymous user" {

            table(
                headers("url"),
                row("/"),
                row("/fragments/dashboard"),
                row("/http-monitors"),
                row("/http-monitors/1"),
                row("/http-monitors/fragments/list"),
                row("/http-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/http/1"),
                row("/incidents/fragments/monitor/ssl/1"),
                row("/push-monitors"),
                row("/push-monitors/1"),
                row("/push-monitors/fragments/list"),
                row("/push-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/push/1"),
                row("/icmp-monitors"),
                row("/icmp-monitors/1"),
                row("/icmp-monitors/fragments/list"),
                row("/icmp-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/icmp/1"),
                row("/tcp-monitors"),
                row("/tcp-monitors/1"),
                row("/tcp-monitors/fragments/list"),
                row("/tcp-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/tcp/1"),
                row("/dns-monitors"),
                row("/dns-monitors/1"),
                row("/dns-monitors/fragments/list"),
                row("/dns-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/dns/1"),
                row("/dns-monitors/fragments/snapshot/1"),
                row("/docker-monitors"),
                row("/docker-monitors/1"),
                row("/docker-monitors/fragments/list"),
                row("/docker-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/docker/1"),
                row("/settings"),
                row("/integrations"),
                row("/incidents"),
                row("/incidents/http/1"),
                row("/incidents/fragments/details/http/1"),
                row("/status-pages"),
                row("/status-pages/1"),
                row("/status-pages/fragments/list"),
                row("/maintenance-windows"),
                row("/maintenance-windows/1"),
                row("/maintenance-windows/fragments/list"),
                row("/maintenance-windows/fragments/details-heading/1"),
            ).forAll { url ->
                val response = client.exchange(url).awaitFirst()

                response.status shouldBe HttpStatus.SEE_OTHER
                response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                    locationHeader shouldBe "/login"
                }
            }
        }

        "all the web UI endpoints should be secured - valid API key is used" {

            val cases = table(
                headers("url"),
                row("/"),
                row("/fragments/dashboard"),
                row("/http-monitors"),
                row("/http-monitors/1"),
                row("/http-monitors/fragments/list"),
                row("/http-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/http/1"),
                row("/incidents/fragments/monitor/ssl/1"),
                row("/push-monitors"),
                row("/push-monitors/1"),
                row("/push-monitors/fragments/list"),
                row("/push-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/push/1"),
                row("/icmp-monitors"),
                row("/icmp-monitors/1"),
                row("/icmp-monitors/fragments/list"),
                row("/icmp-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/icmp/1"),
                row("/tcp-monitors"),
                row("/tcp-monitors/1"),
                row("/tcp-monitors/fragments/list"),
                row("/tcp-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/tcp/1"),
                row("/dns-monitors"),
                row("/dns-monitors/1"),
                row("/dns-monitors/fragments/list"),
                row("/dns-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/dns/1"),
                row("/dns-monitors/fragments/snapshot/1"),
                row("/docker-monitors"),
                row("/docker-monitors/1"),
                row("/docker-monitors/fragments/list"),
                row("/docker-monitors/fragments/details-heading/1"),
                row("/incidents/fragments/monitor/docker/1"),
                row("/settings"),
                row("/integrations"),
                row("/incidents"),
                row("/incidents/http/1"),
                row("/incidents/fragments/details/http/1"),
                row("/status-pages"),
                row("/status-pages/1"),
                row("/status-pages/fragments/list"),
                row("/maintenance-windows"),
                row("/maintenance-windows/1"),
                row("/maintenance-windows/fragments/list"),
                row("/maintenance-windows/fragments/details-heading/1"),
            )
            cases.forAll { url ->
                val request = HttpRequest.GET<Any>(url).header("X-API-KEY", TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                response.status shouldBe HttpStatus.SEE_OTHER
                response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                    locationHeader shouldBe "/login"
                }
            }
            cases.forAll { url ->
                val request = HttpRequest.GET<Any>(url).bearerAuth(TEST_API_KEY)
                val response = client.exchange(request).awaitFirst()

                response.status shouldBe HttpStatus.SEE_OTHER
                response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                    locationHeader shouldBe "/login"
                }
            }
        }

        "all the web endpoints should be accessible with a valid JWT" {

            val jwt = getValidJWT(client, authConfig)
            val httpMonitor = createHttpMonitor(httpMonitorRepository)
            val pushMonitor = createPushMonitor(pushMonitorRepository)
            val icmpMonitor = createIcmpMonitor(icmpMonitorRepository)
            val tcpMonitor = createTcpMonitor(tcpMonitorRepository)
            val dnsMonitor = createDnsMonitor(dnsMonitorRepository)
            val dockerMonitor = createDockerMonitor(dockerMonitorRepository)
            val statusPage = createStatusPage(dslContext, public = false)
            val maintenanceWindow = createMaintenanceWindow(dslContext, cron = "0 2 * * *", duration = "PT1H")
            val incident = createHttpUptimeEventRecord(
                dslContext,
                monitorId = httpMonitor.id,
                status = UptimeStatus.DOWN,
                startedAt = getCurrentTimestamp(),
                endedAt = null,
            )

            table(
                headers("url"),
                row("/"),
                row("/fragments/dashboard"),
                row("/http-monitors"),
                row("/http-monitors/${httpMonitor.id}"),
                row("/http-monitors/fragments/list"),
                row("/http-monitors/fragments/details-heading/${httpMonitor.id}"),
                row("/incidents/fragments/monitor/http/${httpMonitor.id}"),
                row("/incidents/fragments/monitor/ssl/${httpMonitor.id}"),
                row("/push-monitors"),
                row("/push-monitors/${pushMonitor.id}"),
                row("/push-monitors/fragments/list"),
                row("/push-monitors/fragments/details-heading/${pushMonitor.id}"),
                row("/incidents/fragments/monitor/push/${pushMonitor.id}"),
                row("/icmp-monitors"),
                row("/icmp-monitors/${icmpMonitor.id}"),
                row("/icmp-monitors/fragments/list"),
                row("/icmp-monitors/fragments/details-heading/${icmpMonitor.id}"),
                row("/incidents/fragments/monitor/icmp/${icmpMonitor.id}"),
                row("/tcp-monitors"),
                row("/tcp-monitors/${tcpMonitor.id}"),
                row("/tcp-monitors/fragments/list"),
                row("/tcp-monitors/fragments/details-heading/${tcpMonitor.id}"),
                row("/incidents/fragments/monitor/tcp/${tcpMonitor.id}"),
                row("/dns-monitors"),
                row("/dns-monitors/${dnsMonitor.id}"),
                row("/dns-monitors/fragments/list"),
                row("/dns-monitors/fragments/details-heading/${dnsMonitor.id}"),
                row("/incidents/fragments/monitor/dns/${dnsMonitor.id}"),
                row("/dns-monitors/fragments/snapshot/${dnsMonitor.id}"),
                row("/docker-monitors"),
                row("/docker-monitors/${dockerMonitor.id}"),
                row("/docker-monitors/fragments/list"),
                row("/docker-monitors/fragments/details-heading/${dockerMonitor.id}"),
                row("/incidents/fragments/monitor/docker/${dockerMonitor.id}"),
                row("/settings"),
                row("/integrations"),
                row("/incidents"),
                row("/incidents/http/${incident.id}"),
                row("/incidents/fragments/details/http/${incident.id}"),
                row("/status-pages"),
                row("/status-pages/${statusPage.id}"),
                row("/status-pages/fragments/list"),
                row("/maintenance-windows"),
                row("/maintenance-windows/${maintenanceWindow.id}"),
                row("/maintenance-windows/fragments/list"),
                row("/maintenance-windows/fragments/details-heading/${maintenanceWindow.id}"),
            ).forAll { url ->
                val response = client.exchange(
                    HttpRequest.GET<Any>(url).header(HttpHeaders.COOKIE, "JWT=$jwt")
                ).awaitFirst()

                response.status shouldBe HttpStatus.OK
            }
        }

        "the sign-out link points to the local logout endpoint when OIDC is disabled" {
            val jwt = getValidJWT(client, authConfig)
            val response = client.exchange(
                HttpRequest.GET<Any>("/").header(HttpHeaders.COOKIE, "JWT=$jwt"),
                String::class.java,
            ).awaitFirst()

            response.status shouldBe HttpStatus.OK
            response.body().shouldNotBeNull().let { body ->
                body shouldContain "/auth/logout"
                body shouldNotContain "/oauth/logout"
            }
        }

        "robots.txt should be accessible anonymously, disallow every crawler but allow the public status pages" {
            val response = client.exchange(HttpRequest.GET("/robots.txt")).awaitFirst()

            response.status shouldBe HttpStatus.OK
            response.contentType.shouldBePresent().name shouldBe MediaType.TEXT_PLAIN
            response.getBodyAs<String>().shouldNotBeNull().let { body ->
                body shouldContain "User-agent: *"
                body shouldContain "Disallow: /"
                body shouldContain "Allow: ${UIDefaults.STATUS_PAGE_PATH}"
            }
        }

        "the robots.txt static mapping does not shadow the other static resources" {
            // The robots.txt file is served via a catch-all static mapping, better to make sure the more specific
            // /public/** mapping still resolves its assets
            val response = client.exchange(HttpRequest.GET("/public/kuvasz-avatar.png")).awaitFirst()

            response.status shouldBe HttpStatus.OK
        }

        "the static mappings should not serve files from outside their folders" {
            table(
                headers("url"),
                row("/..%2Fapplication.yml"),
                row("/%2e%2e/application.yml"),
                row("/public/..%2F..%2Fapplication.yml"),
                row("/schemas/..%2F..%2Fapplication.yml"),
            ).forAll { url ->
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(url).awaitFirst()
                }

                exception.status shouldBe HttpStatus.NOT_FOUND
            }
        }

        "already authenticated request against /login should be redirected to /" {
            val jwt = getValidJWT(client, authConfig)
            val request = HttpRequest.GET<Any>("/login").header(HttpHeaders.COOKIE, "JWT=$jwt")

            val response = client.exchange(request).awaitFirst()

            response.status shouldBe HttpStatus.SEE_OTHER
            response.headers.get(HttpHeaders.LOCATION).shouldNotBeNull().let { locationHeader ->
                locationHeader shouldBe "/"
            }
        }

        "anonymous HTMX requests should be redirected to the login page with a 204 and a specific header" {
            val request = HttpRequest.GET<Any>("/").header(HtmxRequestHeaders.HX_REQUEST, "true")
            val response = client.exchange(request).awaitFirst()

            response.status shouldBe HttpStatus.NO_CONTENT
            response.headers.get(HtmxResponseHeaders.HX_REDIRECT).shouldNotBeNull().let { redirectHeader ->
                redirectHeader shouldBe "/login"
            }
        }
    }
}
