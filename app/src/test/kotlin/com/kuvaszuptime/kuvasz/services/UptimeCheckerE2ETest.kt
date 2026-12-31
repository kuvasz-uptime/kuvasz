package com.kuvaszuptime.kuvasz.services

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.enums.HttpMethod
import com.kuvaszuptime.kuvasz.jooq.tables.MaintenanceWindow.MAINTENANCE_WINDOW
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.HttpRedirectEvent
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.services.check.http.HttpCheckRequestConfigurator
import com.kuvaszuptime.kuvasz.services.check.http.HttpCheckScheduler
import com.kuvaszuptime.kuvasz.services.check.http.HttpUptimeChecker
import com.kuvaszuptime.kuvasz.services.connectivity.ConnectivityChecker
import com.kuvaszuptime.kuvasz.testutils.ENABLED_CONNECTIVITY_CHECK
import com.kuvaszuptime.kuvasz.testutils.TEST_CONNECT_PROXY
import com.kuvaszuptime.kuvasz.testutils.TEST_CONNECT_PROXY_PORT
import com.kuvaszuptime.kuvasz.testutils.TestConnectProxy
import com.kuvaszuptime.kuvasz.testutils.forwardToSubscriber
import com.kuvaszuptime.kuvasz.testutils.shouldBeUriOf
import io.kotest.inspectors.forAll
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldBeEmpty
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.kotest5.MicronautKotest5Extension.getMock
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.every
import io.mockk.mockk
import io.reactivex.rxjava3.subscribers.TestSubscriber
import kotlinx.coroutines.delay
import org.mockserver.client.MockServerClient
import org.mockserver.integration.ClientAndServer
import org.mockserver.model.HttpError
import org.mockserver.model.HttpRequest
import org.mockserver.model.HttpRequest.request
import org.mockserver.model.HttpResponse.response
import org.mockserver.model.NottableString.not
import org.mockserver.model.NottableString.string
import org.mockserver.verify.VerificationTimes
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

@MicronautTest(startApplication = false, environments = [ENABLED_CONNECTIVITY_CHECK, TEST_CONNECT_PROXY])
class UptimeCheckerE2ETest(
    uptimeChecker: HttpUptimeChecker,
    private val monitorRepository: HttpMonitorRepository,
    private val eventDispatcher: EventDispatcher,
    private val checkScheduler: HttpCheckScheduler,
    private val connectivityChecker: ConnectivityChecker,
) : DatabaseBehaviorSpec() {
    init {
        lateinit var mockServer: ClientAndServer
        lateinit var connectProxy: TestConnectProxy
        val mockServerUrl = "http://localhost:1080"
        // The same mock server, reached through a host that differs from the one of the monitored URLs
        val otherHostMockServerUrl = "http://127.0.0.1:1080"

        beforeSpec {
            mockServer = ClientAndServer.startClientAndServer(1080)
            connectProxy = TestConnectProxy(port = TEST_CONNECT_PROXY_PORT)
        }

        afterSpec {
            mockServer.stop()
            connectProxy.close()
        }

        afterContainer {
            mockServer.reset()
            // Stop any scheduled checks set up by a test so they don't bleed into the next one
            checkScheduler.removeAllChecks()
        }

        given("the UptimeChecker service") {

            `when`("it checks a monitor that is UP - GET") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("Hello, world!")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorUpEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP through a proxy") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/proxied-path",
                    proxy = TEST_CONNECT_PROXY,
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/proxied-path")
                mockServer.`when`(request).respond(response().withStatusCode(HttpStatus.OK.code))

                uptimeChecker.check(monitor)

                then("it should reach the target through the tunnel of the proxy") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    mockServer.verifyRequest(request)
                    connectProxy.tunnels shouldContain "localhost:1080"
                }
            }

            `when`("it checks a monitor through a proxy, and the target redirects") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/proxied-redirect",
                    followRedirects = true,
                    proxy = TEST_CONNECT_PROXY,
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }
                val tunnelsBefore = connectProxy.tunnels.size

                val redirectRequest = getRequest("/proxied-redirect")
                val targetRequest = getRequest("/proxied-redirect-target")
                mockServer.`when`(redirectRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$otherHostMockServerUrl/proxied-redirect-target")
                )
                mockServer.`when`(targetRequest).respond(response().withStatusCode(HttpStatus.OK.code))

                uptimeChecker.check(monitor)

                then("every hop should go through the proxy") {
                    subscriber.awaitCount(1).values().first().monitor.id shouldBe monitor.id
                    mockServer.verifyRequest(redirectRequest)
                    mockServer.verifyRequest(targetRequest)
                    // The redirect points to another host, so it can't reuse the first tunnel
                    connectProxy.tunnels.drop(tunnelsBefore) shouldContain "127.0.0.1:1080"
                }
            }

            `when`("it checks a monitor whose proxy is not configured") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/dangling-proxy-path",
                    proxy = "gone",
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/dangling-proxy-path")
                mockServer.`when`(request).respond(response().withStatusCode(HttpStatus.OK.code))

                uptimeChecker.check(monitor)

                then("it should report it as DOWN, instead of falling back to a direct connection") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe "The proxy \"gone\" is not configured"
                    mockServer.verify(request, VerificationTimes.never())
                }
            }

            `when`("it checks a monitor through a proxy, and the target answers with a server error") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/proxied-error-path",
                    proxy = TEST_CONNECT_PROXY,
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/proxied-error-path")
                mockServer.`when`(request).respond(response().withStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.code))

                uptimeChecker.check(monitor)

                then("it should report the answer of the target, without blaming the proxy") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.status shouldBe HttpStatus.INTERNAL_SERVER_ERROR
                    expectedEvent.error.message.shouldNotBeNull() shouldNotContain "through the proxy"
                }
            }

            `when`("it checks a monitor whose proxy has a name that can't be resolved") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/unresolvable-proxy-path",
                    proxy = "unresolvable-proxy",
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/unresolvable-proxy-path")
                mockServer.`when`(request).respond(response().withStatusCode(HttpStatus.OK.code))

                uptimeChecker.check(monitor)

                then("it should report it as DOWN, instead of falling back to a direct connection") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.toStructuredMessage().error shouldBe Messages.reasonExplanation(
                        Messages.proxyCheckFailed("unresolvable-proxy", Messages.checkErrorUnknownHost())
                    )
                    mockServer.verify(request, VerificationTimes.never())
                }
            }

            `when`("it checks a monitor that returns a client error, but it's expected") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedStatusCodes = setOf(HttpStatus.NOT_FOUND.code)
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.NOT_FOUND.code)
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorUpEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.NOT_FOUND
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP - HEAD") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.HEAD,
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = headRequest("/some-path")
                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorUpEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor - forceNoCache is true") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.HEAD,
                    forceNoCache = true,
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = headRequest("/some-path")
                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should use the right Cache-Control header") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor - forceNoCache is false") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.HEAD,
                    forceNoCache = false,
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = headRequest("/some-path")
                    .withHeader(not("Cache-Control"), string(".*"))
                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should not use the Cache-Control header") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                }
            }

            `when`("it checks a monitor that is redirected - following redirects is enabled") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")
                val request2 = getRequest("/redirected-path1")
                val request3 = getRequest("/redirected-path2")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path1")
                )
                mockServer.`when`(request2).respond(
                    response()
                        .withStatusCode(HttpStatus.TEMPORARY_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path2")
                )
                mockServer.`when`(request3).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should follow the redirects") {
                    val expectedRedirectEvents = redirectSubscriber.awaitCount(2).values()
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    downSubscriber.assertNoValues()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    expectedUpEvent.monitor.id shouldBe monitor.id

                    expectedRedirectEvents.forAll { it.monitor.id shouldBe monitor.id }
                    expectedRedirectEvents[0].redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path1"
                    expectedRedirectEvents[1].redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path2"

                    mockServer.verifyRequest(request1)
                    mockServer.verifyRequest(request2)
                    mockServer.verifyRequest(request3)
                }
            }

            `when`("it checks a monitor that is redirected - following redirects is enabled, explicit status codes") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                    expectedStatusCodes = setOf(200, 307, 308)
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")
                val request2 = getRequest("/redirected-path1")
                val request3 = getRequest("/redirected-path2")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path1")
                )
                mockServer.`when`(request2).respond(
                    response()
                        .withStatusCode(HttpStatus.TEMPORARY_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path2")
                )
                mockServer.`when`(request3).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should follow the redirects") {
                    val expectedRedirectEvents = redirectSubscriber.awaitCount(2).values()
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    downSubscriber.assertNoValues()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    expectedUpEvent.monitor.id shouldBe monitor.id

                    expectedRedirectEvents.forAll { it.monitor.id shouldBe monitor.id }
                    expectedRedirectEvents[0].redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path1"
                    expectedRedirectEvents[1].redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path2"

                    mockServer.verifyRequest(request1)
                    mockServer.verifyRequest(request2)
                    mockServer.verifyRequest(request3)
                }
            }

            `when`(
                "it checks a monitor that is redirected - following redirects is enabled, " +
                    "but the returned redirect status code is not expected"
            ) {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                    expectedStatusCodes = setOf(200, 201, 301)
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path1")
                )

                uptimeChecker.check(monitor)

                then("it should not follow the redirect and dispatch a DOWN event") {
                    redirectSubscriber.assertNoValues()
                    upSubscriber.assertNoValues()

                    val expectedDownEvent = downSubscriber.awaitCount(1).values().first()

                    expectedDownEvent.monitor.id shouldBe monitor.id
                    expectedDownEvent.status shouldBe HttpStatus.PERMANENT_REDIRECT
                    expectedDownEvent.error.message shouldStartWith
                        "Response status code [308] was unexpected"

                    mockServer.verifyRequest(request1)
                }
            }

            `when`(
                "it checks a monitor that is redirected - following redirects is enabled - " +
                    "final status code is not acceptable"
            ) {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                    expectedStatusCodes = setOf(201, 308)
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")
                val request2 = getRequest("/redirected-path1")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path1")
                )
                mockServer.`when`(request2).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should follow the redirect and should dispatch a MonitorDownEvent") {
                    val expectedDownEvent = downSubscriber.awaitCount(1).values().first()
                    val expectedRedirectEvent = redirectSubscriber.awaitCount(1).values().first()

                    upSubscriber.assertNoValues()

                    expectedRedirectEvent.monitor.id shouldBe monitor.id
                    expectedRedirectEvent.redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path1"

                    expectedDownEvent.status shouldBe HttpStatus.OK
                    expectedDownEvent.monitor.id shouldBe monitor.id
                    expectedDownEvent.error.message shouldBe "Response status code [200] was unexpected"

                    mockServer.verifyRequest(request1)
                    mockServer.verifyRequest(request2)
                }
            }

            `when`("it checks a monitor that is redirected - following redirects is enabled - relative redirect") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")
                val request2 = getRequest("/redirected-path1")
                val request3 = getRequest("/redirected-path2")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "/redirected-path1")
                )
                mockServer.`when`(request2).respond(
                    response()
                        .withStatusCode(HttpStatus.TEMPORARY_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "/redirected-path2")
                )
                mockServer.`when`(request3).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should follow the redirects") {
                    val expectedRedirectEvents = redirectSubscriber.awaitCount(2).values()
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    downSubscriber.assertNoValues()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    expectedUpEvent.monitor.id shouldBe monitor.id

                    expectedRedirectEvents.forAll { it.monitor.id shouldBe monitor.id }
                    expectedRedirectEvents[0].redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path1"
                    expectedRedirectEvents[1].redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path2"

                    mockServer.verifyRequest(request1)
                    mockServer.verifyRequest(request2)
                    mockServer.verifyRequest(request3)
                }
            }

            `when`("it checks a monitor that is redirected - relative redirect returned by a later hop") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/base/start",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/base/start")
                val request2 = getRequest("/other/second")
                val request3 = getRequest("/other/final")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/other/second")
                )
                // A document-relative Location returned by the second hop, which has a different base path than the
                // monitor's own URL
                mockServer.`when`(request2).respond(
                    response()
                        .withStatusCode(HttpStatus.TEMPORARY_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "final")
                )
                mockServer.`when`(request3).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should resolve the relative location against the hop that returned it") {
                    val expectedRedirectEvents = redirectSubscriber.awaitCount(2).values()
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    downSubscriber.assertNoValues()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    expectedUpEvent.monitor.id shouldBe monitor.id

                    expectedRedirectEvents.forAll { it.monitor.id shouldBe monitor.id }
                    expectedRedirectEvents[0].redirectLocation shouldBeUriOf "$mockServerUrl/other/second"
                    expectedRedirectEvents[1].redirectLocation shouldBeUriOf "$mockServerUrl/other/final"

                    mockServer.verifyRequest(request1)
                    mockServer.verifyRequest(request2)
                    mockServer.verifyRequest(request3)
                    // Resolving against the monitor's URL instead would have targeted this path
                    mockServer.verifyRequest(getRequest("/base/final"), exactly = 0)
                }
            }

            `when`("it checks a monitor whose redirect chain is longer than the allowed maximum") {
                // The default of app-config.http-check-max-redirects
                val maxRedirects = 10
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/hop-0",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                // Every hop is a distinct URI, so the redirect loop detection alone would never stop this chain
                (0..maxRedirects).forEach { hop ->
                    mockServer.`when`(getRequest("/hop-$hop")).respond(
                        response()
                            .withStatusCode(HttpStatus.FOUND.code)
                            .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/hop-${hop + 1}")
                    )
                }

                uptimeChecker.check(monitor)

                then("it should stop following the chain and dispatch a MonitorDownEvent") {
                    val expectedDownEvent = downSubscriber.awaitCount(1).values().first()

                    expectedDownEvent.monitor.id shouldBe monitor.id
                    expectedDownEvent.error.message shouldBe
                        "The redirect chain was longer than the allowed maximum of $maxRedirects redirect(s)"

                    redirectSubscriber.awaitCount(maxRedirects).values().size shouldBe maxRedirects
                    // The hop right after the limit must never be requested
                    mockServer.verifyRequest(getRequest("/hop-${maxRedirects + 1}"), exactly = 0)
                }
            }

            `when`("it checks a monitor that is redirected to a different origin - header propagation is disabled") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                    crossOriginHeaderPropagation = false,
                    requestHeaders = mapOf(SECRET_HEADER to SECRET_HEADER_VALUE),
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }

                val originalRequest = getRequest("/some-path").withHeader(SECRET_HEADER, SECRET_HEADER_VALUE)
                val sameHostRequest = getRequest("/same-host-path").withHeader(SECRET_HEADER, SECRET_HEADER_VALUE)
                val otherHostRequest = getRequest("/other-host-path").withHeader(not(SECRET_HEADER), string(".*"))

                mockServer.`when`(originalRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/same-host-path")
                )
                mockServer.`when`(sameHostRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$otherHostMockServerUrl/other-host-path")
                )
                mockServer.`when`(otherHostRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should send the custom headers only to the origin of the monitored URL") {
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    expectedUpEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(originalRequest)
                    mockServer.verifyRequest(sameHostRequest)
                    mockServer.verifyRequest(otherHostRequest)
                }
            }

            `when`("it checks a monitor with a templated URL and header, redirected to a different origin") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "http://{{ metaValues.host }}:1080/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                    crossOriginHeaderPropagation = false,
                    requestHeaders = mapOf(SECRET_HEADER to "{{ metaValues.secret }}"),
                    metaValues = mapOf("host" to "localhost", "secret" to SECRET_HEADER_VALUE),
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }

                val originalRequest = getRequest("/some-path").withHeader(SECRET_HEADER, SECRET_HEADER_VALUE)
                val sameHostRequest = getRequest("/same-host-path").withHeader(SECRET_HEADER, SECRET_HEADER_VALUE)
                val otherHostRequest = getRequest("/other-host-path").withHeader(not(SECRET_HEADER), string(".*"))

                mockServer.`when`(originalRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/same-host-path")
                )
                mockServer.`when`(sameHostRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$otherHostMockServerUrl/other-host-path")
                )
                mockServer.`when`(otherHostRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should compare the origins with the resolved URL, and send the resolved header only to it") {
                    upSubscriber.awaitCount(1).values().first().status shouldBe HttpStatus.OK

                    mockServer.verifyRequest(originalRequest)
                    mockServer.verifyRequest(sameHostRequest)
                    mockServer.verifyRequest(otherHostRequest)
                }
            }

            `when`("it checks a monitor that is redirected to a different origin - header propagation is enabled") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                    crossOriginHeaderPropagation = true,
                    requestHeaders = mapOf(SECRET_HEADER to SECRET_HEADER_VALUE),
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }

                val originalRequest = getRequest("/some-path").withHeader(SECRET_HEADER, SECRET_HEADER_VALUE)
                val otherHostRequest = getRequest("/other-host-path").withHeader(SECRET_HEADER, SECRET_HEADER_VALUE)

                mockServer.`when`(originalRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$otherHostMockServerUrl/other-host-path")
                )
                mockServer.`when`(otherHostRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should send the custom headers to the other origin as well") {
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    expectedUpEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(originalRequest)
                    mockServer.verifyRequest(otherHostRequest)
                }
            }

            `when`("it checks a monitor that is redirected - following redirects is disabled") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = false,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")
                val request2 = getRequest("/redirected-path1")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path1")
                )
                mockServer.`when`(request2).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should not follow the redirects and should dispatch a MonitorDownEvent") {
                    val expectedDownEvent = downSubscriber.awaitCount(1).values().first()

                    redirectSubscriber.assertNoValues()
                    upSubscriber.assertNoValues()

                    expectedDownEvent.status shouldBe HttpStatus.PERMANENT_REDIRECT
                    expectedDownEvent.monitor.id shouldBe monitor.id
                    expectedDownEvent.error.message shouldBe
                        "The request was redirected, but following redirects is disabled"

                    mockServer.verifyRequest(request1)
                    mockServer.verifyRequest(request2, exactly = 0)
                }
            }

            `when`(
                "it checks a monitor that is redirected - following redirects is disabled, " +
                    "but the returned status code is explicitly accepted"
            ) {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = false,
                    expectedStatusCodes = setOf(HttpStatus.PERMANENT_REDIRECT.code)
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path1")
                )

                uptimeChecker.check(monitor)

                then("it should not follow the redirects and should dispatch a MonitorUpEvent") {
                    redirectSubscriber.assertNoValues()
                    downSubscriber.assertNoValues()

                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    expectedUpEvent.status shouldBe HttpStatus.PERMANENT_REDIRECT
                    expectedUpEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request1)
                }
            }

            `when`("it checks a monitor that is redirected - following redirect enabled - but no Location header") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedDownEvent = downSubscriber.awaitCount(1).values().first()

                    redirectSubscriber.assertNoValues()
                    upSubscriber.assertNoValues()

                    expectedDownEvent.status shouldBe HttpStatus.PERMANENT_REDIRECT
                    expectedDownEvent.monitor.id shouldBe monitor.id
                    expectedDownEvent.error.message shouldBe "Invalid redirection without a Location header"

                    mockServer.verifyRequest(request1)
                }
            }

            `when`("it checks a monitor that is redirected - following redirects is enabled - target is down") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")
                val request2 = getRequest("/redirected-path1")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path1")
                )
                mockServer.`when`(request2).respond(
                    response()
                        .withStatusCode(HttpStatus.BAD_GATEWAY.code)
                )

                uptimeChecker.check(monitor)

                then("it should follow the redirect and should dispatch a MonitorDownEvent") {
                    val expectedDownEvent = downSubscriber.awaitCount(1).values().first()
                    val expectedRedirectEvent = redirectSubscriber.awaitCount(1).values().first()

                    upSubscriber.assertNoValues()

                    expectedRedirectEvent.monitor.id shouldBe monitor.id
                    expectedRedirectEvent.redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path1"

                    expectedDownEvent.status shouldBe HttpStatus.BAD_GATEWAY
                    expectedDownEvent.monitor.id shouldBe monitor.id
                    expectedDownEvent.error.message shouldBe "Bad Gateway"

                    mockServer.verifyRequest(request1)
                    mockServer.verifyRequest(request2, exactly = 3)
                }
            }

            `when`("it checks a monitor that is DOWN - valid client-related HTTP status code") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.HEAD,
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = headRequest("/some-path")
                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.NOT_ACCEPTABLE.code)
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.NOT_ACCEPTABLE
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe "Response status code [406] was unexpected"

                    mockServer.verifyRequest(request, exactly = 1)
                }
            }

            `when`("it checks a monitor that is DOWN - failure threshold is greater than 1") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.HEAD,
                    failureCountThreshold = 2,
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = headRequest("/some-path")
                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.NOT_ACCEPTABLE.code)
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent only on the second fail") {
                    subscriber.assertNoValues()

                    uptimeChecker.check(monitor)
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.NOT_ACCEPTABLE
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe "Response status code [406] was unexpected"

                    mockServer.verifyRequest(request, exactly = 2)
                }
            }

            `when`("it checks a monitor that is DOWN - valid server-related HTTP status code") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.HEAD,
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = headRequest("/some-path")
                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.BAD_GATEWAY.code)
                )

                uptimeChecker.check(monitor)

                then("it should retry the request 3 times before it dispatches a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.BAD_GATEWAY
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe "Bad Gateway"
                    expectedEvent.toStructuredMessage().error shouldBe "Reason: 502 Bad Gateway"

                    mockServer.verifyRequest(request, exactly = 3)
                }
            }

            `when`("it checks a monitor that drops the connection") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.HEAD,
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = headRequest("/some-path")
                mockServer.`when`(request).error(HttpError().withDropConnection(true))

                uptimeChecker.check(monitor)

                then("it should retry the check 3 times in total before it dispatches a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    mockServer.verifyRequest(request, exactly = 3)

                    expectedEvent.status.shouldBeNull()
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.cause?.message shouldBe "Connection closed before response was received"
                    expectedEvent.toStructuredMessage().error shouldBe
                        Messages.reasonExplanation(Messages.checkErrorConnectionClosed())
                }
            }

            `when`("it checks a monitor that is unreachable") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "https://34hkl2jklvd.com/some-path",
                    requestMethod = HttpMethod.HEAD,
                    sensitiveUrl = true,
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                uptimeChecker.check(monitor)

                then("it should handle the connection the right way") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status.shouldBeNull()
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.cause?.message shouldBe "Connect Error: 34hkl2jklvd.com"
                    expectedEvent.toStructuredMessage().error shouldBe
                        Messages.reasonExplanation(Messages.checkErrorUnknownHost())
                }
            }

            `when`("it checks a monitor that refuses the connection") {
                val closedPort = ServerSocket(0).use { it.localPort }
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "http://localhost:$closedPort/some-path",
                    sensitiveUrl = true,
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                uptimeChecker.check(monitor)

                then("the reason should not contain the target") {
                    subscriber.awaitCount(1).values().first().toStructuredMessage().error shouldBe
                        Messages.reasonExplanation(Messages.checkErrorConnectionRefused())
                }
            }

            `when`("it checks a monitor that is DOWN - invalid HTTP status code") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.HEAD,
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = headRequest("/some-path")
                mockServer.`when`(request).respond(
                    response().withStatusCode(489)
                )

                uptimeChecker.check(monitor)

                then("it should handle the invalid status code gracefully") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe null
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe "Invalid HTTP status code: 489"

                    mockServer.verifyRequest(request, exactly = 1)
                }
            }

            `when`("it checks a monitor and it's done with it") {

                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                var doAfterCalledWithMonitorId: Long = -1

                uptimeChecker.check(monitor) { doAfterCalledWithMonitorId = it.id }

                then("it should invoke the doAfter() hook") {
                    subscriber.awaitCount(1)

                    doAfterCalledWithMonitorId shouldBe monitor.id
                }
            }

            `when`("it checks a monitor that is redirected - but there is a redirect loop") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val redirectSubscriber = TestSubscriber<HttpRedirectEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpRedirectEvents { it.forwardToSubscriber(redirectSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request1 = getRequest("/some-path")
                val request2 = getRequest("/redirected-path1")
                val request3 = getRequest("/redirected-path2")

                mockServer.`when`(request1).respond(
                    response()
                        .withStatusCode(HttpStatus.PERMANENT_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path1")
                )
                mockServer.`when`(request2).respond(
                    response()
                        .withStatusCode(HttpStatus.TEMPORARY_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/redirected-path2")
                )
                mockServer.`when`(request3).respond(
                    response()
                        .withStatusCode(HttpStatus.TEMPORARY_REDIRECT.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/some-path")
                )

                uptimeChecker.check(monitor)

                then("it should break the redirect loop and dispatch a MonitorDownEvent") {
                    val expectedRedirectEvents = redirectSubscriber.awaitCount(3).values()
                    val expectedDownEvent = downSubscriber.awaitCount(1).values().first()

                    upSubscriber.assertNoValues()

                    expectedDownEvent.status shouldBe HttpStatus.TEMPORARY_REDIRECT
                    expectedDownEvent.monitor.id shouldBe monitor.id
                    expectedDownEvent.error.message shouldBe "Redirect loop detected"

                    expectedRedirectEvents.forAll { it.monitor.id shouldBe monitor.id }
                    expectedRedirectEvents[0].redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path1"
                    expectedRedirectEvents[1].redirectLocation shouldBeUriOf "$mockServerUrl/redirected-path2"
                    expectedRedirectEvents[2].redirectLocation shouldBeUriOf "$mockServerUrl/some-path"

                    mockServer.verifyRequest(request1)
                    mockServer.verifyRequest(request2)
                    mockServer.verifyRequest(request3)
                }
            }

            `when`("it checks a monitor that is redirected to the same URL to set a cookie") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/cookie-gate",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val requestWithCookie = getRequest("/cookie-gate").withCookie("PHPSESSID", "abc")
                // The expectations are matched in the order of their creation, so the one with the cookie comes first
                mockServer.`when`(requestWithCookie).respond(
                    response().withStatusCode(HttpStatus.OK.code)
                )
                mockServer.`when`(getRequest("/cookie-gate")).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/cookie-gate")
                        .withHeader(HttpHeaders.SET_COOKIE, "PHPSESSID=abc; Path=/; HttpOnly")
                )

                uptimeChecker.check(monitor)

                then("it should follow the redirect once more with the cookie, instead of reporting a loop") {
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    expectedUpEvent.monitor.id shouldBe monitor.id
                    downSubscriber.assertNoValues()

                    mockServer.verifyRequest(getRequest("/cookie-gate"), exactly = 2)
                    mockServer.verifyRequest(requestWithCookie)
                }
            }

            `when`("it checks a monitor that is redirected to the same URL to set a non-RFC 6265 compliant cookie") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/consent-gate",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }

                // A JSON value contains quotes and commas, which a strict parser would refuse
                val consentValue = """{"v":1,"all":true}"""
                val requestWithCookie = getRequest("/consent-gate")
                    .withHeader(HttpHeaders.COOKIE, Regex.escape("consent=$consentValue"))
                mockServer.`when`(requestWithCookie).respond(
                    response().withStatusCode(HttpStatus.OK.code)
                )
                mockServer.`when`(getRequest("/consent-gate")).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/consent-gate")
                        .withHeader(HttpHeaders.SET_COOKIE, "consent=$consentValue; Path=/")
                )

                uptimeChecker.check(monitor)

                then("it should send the cookie back as it was set") {
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    mockServer.verifyRequest(requestWithCookie)
                }
            }

            `when`("it checks a monitor that sets a cookie, then bounces back through another URL") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/challenge-gate",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val gateWithCookie = getRequest("/challenge-gate").withCookie("cf", "1")
                val challengeRequest = getRequest("/challenge")
                mockServer.`when`(gateWithCookie).respond(
                    response().withStatusCode(HttpStatus.OK.code)
                )
                mockServer.`when`(getRequest("/challenge-gate")).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/challenge")
                        .withHeader(HttpHeaders.SET_COOKIE, "cf=1; Path=/")
                )
                // The redirect back to the gate doesn't set any cookie itself
                mockServer.`when`(challengeRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/challenge-gate")
                )

                uptimeChecker.check(monitor)

                then("it should revisit the gate with the cookie, instead of reporting a loop") {
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    downSubscriber.assertNoValues()

                    mockServer.verifyRequest(getRequest("/challenge-gate"), exactly = 2)
                    mockServer.verifyRequest(challengeRequest)
                    mockServer.verifyRequest(gateWithCookie)
                }
            }

            `when`("it checks a monitor that is redirected to the same URL, setting a cookie every time") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/cookie-loop",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request = getRequest("/cookie-loop")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/cookie-loop")
                        .withHeader(HttpHeaders.SET_COOKIE, "PHPSESSID=abc; Path=/")
                )

                uptimeChecker.check(monitor)

                then("it should retry with the cookie only once, then report the redirect loop") {
                    val expectedDownEvent = downSubscriber.awaitCount(1).values().first()

                    upSubscriber.assertNoValues()
                    expectedDownEvent.monitor.id shouldBe monitor.id
                    expectedDownEvent.error.message shouldBe "Redirect loop detected"

                    mockServer.verifyRequest(request, exactly = 2)
                }
            }

            `when`("it checks a monitor that sets a cookie in the middle of a redirect chain") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/cookie-hop-1",
                    requestMethod = HttpMethod.GET,
                    followRedirects = true,
                )
                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }

                val firstRequest = getRequest("/cookie-hop-1")
                val sameHostRequest = getRequest("/cookie-hop-2").withCookie("session", "xyz")
                val otherHostRequest = getRequest("/cookie-hop-3")

                mockServer.`when`(firstRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$mockServerUrl/cookie-hop-2")
                        .withHeader(HttpHeaders.SET_COOKIE, "session=xyz; Path=/")
                )
                mockServer.`when`(sameHostRequest).respond(
                    response()
                        .withStatusCode(HttpStatus.FOUND.code)
                        .withHeader(HttpHeaders.LOCATION, "$otherHostMockServerUrl/cookie-hop-3")
                )
                mockServer.`when`(otherHostRequest).respond(
                    response().withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should send the cookie to the later hops on the same host only") {
                    val expectedUpEvent = upSubscriber.awaitCount(1).values().first()

                    expectedUpEvent.status shouldBe HttpStatus.OK
                    expectedUpEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(firstRequest)
                    mockServer.verifyRequest(sameHostRequest)
                    mockServer.verifyRequest(otherHostRequest)
                    mockServer.retrieveRecordedRequests(otherHostRequest).single()
                        .getFirstHeader(HttpHeaders.COOKIE).shouldBeEmpty()
                }
            }

            `when`("it checks a monitor that is UP - the response time exceeds the threshold") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    responseTimeThresholdMillis = 1000
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withDelay(org.mockserver.model.Delay.delay(TimeUnit.MILLISECONDS, 1005))
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldStartWith
                        "Response time exceeded the threshold of 1000 ms"

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP - the response time is below the threshold") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    responseTimeThresholdMillis = 1000
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withDelay(org.mockserver.model.Delay.delay(TimeUnit.MILLISECONDS, 500))
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorUpEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP - the expected keyword is not found in the response") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "darkness"
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("Hello, world!")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe
                        "Response body does not contain the expected keyword: darkness (case-insensitive)"

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP - the expected keyword is found in the response") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "lo, w"
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("Hello, world!")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorUpEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP - the response body is empty") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "darkness"
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe "Response body is empty or not a string"

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP - the response body is null") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "darkness"
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe "Response body is empty or not a string"

                    mockServer.verifyRequest(request)
                }
            }

            `when`(
                "it checks a monitor that is UP - " +
                    "the expected keyword is not found in the response - case sensitive"
            ) {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "Hello, world!",
                    expectedKeywordCaseSensitive = true
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("hello, world!")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe
                        "Response body does not contain the expected keyword: Hello, world! (case-sensitive)"

                    mockServer.verifyRequest(request)
                }
            }

            `when`(
                "it checks a monitor that is UP - " +
                    "the expected keyword is found in the response - case insensitive"
            ) {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "Hello, world!",
                    expectedKeywordCaseSensitive = false
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("hello, world!")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorUpEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP - the expected keyword is not found in the response - negated") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "darkness",
                    expectedKeywordNegated = true
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("Hello, world!")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorUpEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP - the expected keyword is found in the response - negated") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "Hello, world!",
                    expectedKeywordNegated = true
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("Hello, world!")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe
                        "Response body should not contain the expected keyword: Hello, world! (case-insensitive)"

                    mockServer.verifyRequest(request)
                }
            }

            `when`(
                "it checks a monitor that is UP - " +
                    "the expected keyword is not found in the response - negated and case sensitive"
            ) {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "Hello, world!",
                    expectedKeywordNegated = true,
                    expectedKeywordCaseSensitive = true
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("hello, world!")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorUpEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`(
                "it checks a monitor that is UP - " +
                    "the expected keyword is found in the response - negated and case sensitive"
            ) {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = "Hello, world!",
                    expectedKeywordNegated = true,
                    expectedKeywordCaseSensitive = true
                )
                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withBody("Hello, world!")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe
                        "Response body should not contain the expected keyword: Hello, world! (case-sensitive)"

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor that is UP - the expected keyword is an empty string") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedKeyword = ""
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/some-path")
                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                )

                uptimeChecker.check(monitor)

                then("it should not check the body, but dispatch a MonitorUpEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor with overriding the built-in headers") {

                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    requestHeaders = mapOf(
                        "X-Custom-Header" to "CustomValue",
                        HttpHeaders.USER_AGENT to "CustomUserAgent/1.0",
                        HttpHeaders.ACCEPT to "application/json",
                        HttpHeaders.ACCEPT_ENCODING to "gzip",
                        HttpHeaders.HOST to "example.com",
                        HttpHeaders.CACHE_CONTROL to "must-revalidate, no-cache"
                    )
                )

                val request = request()
                    .withMethod(HttpMethod.GET.literal)
                    .withPath("/some-path")
                    .withHeader("X-Custom-Header", "CustomValue")
                    .withHeader(HttpHeaders.USER_AGENT, "CustomUserAgent/1.0")
                    .withHeader(HttpHeaders.ACCEPT, "application/json")
                    .withHeader(HttpHeaders.ACCEPT_ENCODING, "gzip")
                    .withHeader(HttpHeaders.HOST, "example.com")
                    .withHeader(HttpHeaders.CACHE_CONTROL, "must-revalidate, no-cache")

                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.NO_CONTENT.code)
                )

                uptimeChecker.check(monitor)

                then("it should really override them in the request") {

                    subscriber.awaitCount(1)
                    mockServer.verify(
                        request,
                        VerificationTimes.exactly(1)
                    )
                }
            }

            `when`("it checks a monitor whose URL and request headers are templates over its meta values") {

                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "http://{{ metaValues.host }}:1080/{{ metaValues.path }}",
                    requestMethod = HttpMethod.GET,
                    requestHeaders = mapOf("X-Tenant" to "{{ metaValues.tenant }}"),
                    metaValues = mapOf("host" to "localhost", "path" to "templated-path", "tenant" to "acme"),
                )

                val request = request()
                    .withMethod(HttpMethod.GET.literal)
                    .withPath("/templated-path")
                    .withHeader("X-Tenant", "acme")

                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.NO_CONTENT.code)
                )

                uptimeChecker.check(monitor)

                then("it should send the request to the resolved URL with the resolved headers") {

                    subscriber.awaitCount(1).values().single().monitor.id shouldBe monitor.id
                    mockServer.verify(request, VerificationTimes.exactly(1))
                }
            }

            `when`("it checks a monitor whose URL template can't be resolved anymore") {

                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/{{ metaValues.missing }}",
                    requestMethod = HttpMethod.GET,
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent with the reason, without sending any request") {

                    subscriber.awaitCount(1).values().single().error.message shouldBe
                        "The url of the monitor [${monitor.name}] is invalid: it references `missing`, " +
                        "which is not one of its meta values"
                    mockServer.verify(request(), VerificationTimes.never())
                }
            }

            `when`("it checks a sensitive monitor whose URL template resolves to a URL that can't be parsed") {

                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/?q={{ metaValues.q }}",
                    requestMethod = HttpMethod.GET,
                    sensitiveUrl = true,
                    metaValues = mapOf("q" to "50%off-s3cr3t"),
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent without the URL in it") {

                    subscriber.awaitCount(1).values().single().error.message shouldBe
                        "The url of the monitor [${monitor.name}] is invalid: it doesn't resolve to a valid HTTP(S) URL"
                    mockServer.verify(request(), VerificationTimes.never())
                }
            }

            `when`("it checks a sensitive monitor whose plain URL can't be parsed") {

                val subscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(subscriber) }

                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/?q=50%off-s3cr3t",
                    requestMethod = HttpMethod.GET,
                    sensitiveUrl = true,
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent without the URL in it") {

                    subscriber.awaitCount(1).values().single().error.message shouldBe
                        "The url of the monitor [${monitor.name}] is invalid: it isn't a valid HTTP(S) URL"
                    mockServer.verify(request(), VerificationTimes.never())
                }
            }

            `when`("it checks a monitor with a custom request body") {

                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.POST,
                    requestBody = """{"key": "value"}"""
                )

                val request = request()
                    .withMethod(monitor.requestMethod.literal)
                    .withPath("/some-path")
                    .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON)
                    .withBody(monitor.requestBody)

                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.CREATED.code)
                )

                uptimeChecker.check(monitor)

                then("it should send the request with the custom body") {

                    subscriber.awaitCount(1)
                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor with explicitly set expected headers - they are matching") {

                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedHeaders = mapOf(
                        HttpHeaders.CONTENT_TYPE to MediaType.APPLICATION_JSON,
                        "X-Custom-Header" to "CustomValue"
                    )
                )

                val upSubscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }

                val request = getRequest("/some-path")

                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON)
                        .withHeader("x-custom-header", "CustomValue ")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorUpEvent") {
                    val expectedEvent = upSubscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id

                    mockServer.verifyRequest(request)
                }
            }

            `when`("it checks a monitor with explicitly set expected headers - they are not matching") {

                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/some-path",
                    requestMethod = HttpMethod.GET,
                    expectedHeaders = mapOf(
                        HttpHeaders.CONTENT_TYPE to MediaType.APPLICATION_JSON,
                        "X-Custom-Header" to "CustomValue",
                        "X-Another-Header" to "AnotherValue",
                    )
                )

                val downSubscriber = TestSubscriber<HttpMonitorDownEvent>()
                eventDispatcher.subscribeToHttpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val request = getRequest("/some-path")

                mockServer.`when`(request).respond(
                    response()
                        .withStatusCode(HttpStatus.OK.code)
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON)
                        .withHeader("X-Custom-Header", "WrongValue")
                )

                uptimeChecker.check(monitor)

                then("it should dispatch a MonitorDownEvent") {
                    val expectedEvent = downSubscriber.awaitCount(1).values().first()

                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe
                        "Response headers did not match the expected headers: [X-Custom-Header, X-Another-Header]"

                    mockServer.verifyRequest(request)
                }
            }

            `when`("a monitor's maintenance window is active and then becomes inactive") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/maintenance-path",
                    requestMethod = HttpMethod.GET,
                    uptimeCheckInterval = 1,
                )
                val window = createMaintenanceWindow(
                    dslContext,
                    name = "maintenance-${monitor.id}",
                    enabled = true,
                    monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name)),
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/maintenance-path")
                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.OK.code)
                )

                checkScheduler.initialize()

                then("no check runs while the window is active, but checks resume once it becomes inactive") {
                    // While the window is active, the scheduled checks are skipped: no request reaches the target
                    delay(2500.milliseconds)
                    mockServer.verifyRequest(request, exactly = 0)
                    subscriber.assertNoValues()

                    // Deactivate the window -> the monitor is no longer under maintenance
                    dslContext.update(MAINTENANCE_WINDOW)
                        .set(MAINTENANCE_WINDOW.ENABLED, false)
                        .where(MAINTENANCE_WINDOW.ID.eq(window.id))
                        .execute()

                    // The checks should run again and reach the target
                    val expectedEvent = subscriber.awaitCount(1).values().first()
                    expectedEvent.status shouldBe HttpStatus.OK
                    expectedEvent.monitor.id shouldBe monitor.id
                    mockServer.verify(request, VerificationTimes.atLeast(1))
                }
            }

            `when`("Kuvasz loses its outbound connectivity and then regains it") {
                val monitor = createHttpMonitor(
                    repository = monitorRepository,
                    url = "$mockServerUrl/connectivity-path",
                    requestMethod = HttpMethod.GET,
                    uptimeCheckInterval = 1,
                )
                val subscriber = TestSubscriber<HttpMonitorUpEvent>()
                eventDispatcher.subscribeToHttpMonitorUpEvents { it.forwardToSubscriber(subscriber) }

                val request = getRequest("/connectivity-path")
                mockServer.`when`(request).respond(
                    response().withStatusCode(HttpStatus.OK.code)
                )

                // The whole cycle has to be driven here, because the stubbing of a mocked bean doesn't survive
                // until the `then` blocks
                val connectivityCheckerMock = getMock(connectivityChecker)
                every { connectivityCheckerMock.isCheckSuppressedFor(any()) } returns true

                checkScheduler.initialize()

                // While Kuvasz is considered to be offline, the scheduled checks are skipped entirely
                delay(2500.milliseconds)
                val requestsWhileSuppressed = mockServer.retrieveRecordedRequests(request).size
                val eventsWhileSuppressed = subscriber.values().size

                // The connectivity is restored, without re-scheduling or restarting anything
                every { connectivityCheckerMock.isCheckSuppressedFor(any()) } returns false
                val eventAfterRecovery = subscriber.awaitCount(1).values().first()

                then("nothing reaches the target while the connectivity is lost") {
                    requestsWhileSuppressed shouldBe 0
                    eventsWhileSuppressed shouldBe 0
                }

                then("the checks resume on their own once the connectivity is back") {
                    eventAfterRecovery.status shouldBe HttpStatus.OK
                    eventAfterRecovery.monitor.id shouldBe monitor.id
                    mockServer.verify(request, VerificationTimes.atLeast(1))
                }
            }
        }
    }

    @MockBean(ConnectivityChecker::class)
    fun connectivityCheckerMock(): ConnectivityChecker = mockk(relaxed = true) {
        every { isCheckSuppressedFor(any()) } returns false
    }
}

private const val SECRET_HEADER = "X-Secret-Token"
private const val SECRET_HEADER_VALUE = "super-secret-value"

private fun getRequest(path: String) =
    request()
        .withMethod(HttpMethod.GET.literal)
        .withPath(path)
        .withHeader(HttpHeaders.USER_AGENT, HttpCheckRequestConfigurator.USER_AGENT)

private fun headRequest(path: String) =
    request()
        .withMethod(HttpMethod.HEAD.literal)
        .withPath(path)
        .withHeader(HttpHeaders.USER_AGENT, HttpCheckRequestConfigurator.USER_AGENT)

private fun MockServerClient.verifyRequest(request: HttpRequest, exactly: Int = 1) =
    verify(
        request,
        if (exactly == 0) VerificationTimes.never() else VerificationTimes.exactly(exactly)
    )
