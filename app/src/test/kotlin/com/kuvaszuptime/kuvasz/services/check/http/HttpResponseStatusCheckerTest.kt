package com.kuvaszuptime.kuvasz.services.check.http

import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.handlers.DatabaseEventHandler
import com.kuvaszuptime.kuvasz.models.IneligibleStatusCodeException
import com.kuvaszuptime.kuvasz.models.InvalidRedirectionException
import com.kuvaszuptime.kuvasz.models.RedirectLoopException
import com.kuvaszuptime.kuvasz.models.TooManyRedirectsException
import com.kuvaszuptime.kuvasz.models.checks.HttpCheckResponse
import com.kuvaszuptime.kuvasz.models.checks.HttpCheckResult
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.monitor.http.toJsonNode
import com.kuvaszuptime.kuvasz.repositories.PendingFailureRepository
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.util.toUri
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.data.forAll
import io.kotest.data.headers
import io.kotest.data.row
import io.kotest.data.table
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.micronaut.core.io.buffer.ByteBuffer
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpStatus
import io.micronaut.http.simple.SimpleHttpResponseFactory
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

class HttpResponseStatusCheckerTest : ShouldSpec({

    val mockUptimeRepo = mockUptimeEventRepository()
    val mockDbEventHandler = mockk<DatabaseEventHandler>(relaxed = true)
    val mockPendingFailureRepo = mockk<PendingFailureRepository>()
    val dispatcher = EventDispatcher()
    val checker = HttpResponseStatusChecker(
        dispatcher,
        mockUptimeRepo,
        mockDbEventHandler,
        mockPendingFailureRepo,
        AppConfig(),
        HttpCheckRequestConfigurator(),
    )

    fun checkerWithMaxRedirects(maxRedirects: Int) = HttpResponseStatusChecker(
        dispatcher,
        mockUptimeRepo,
        mockDbEventHandler,
        mockPendingFailureRepo,
        AppConfig().apply { httpCheckMaxRedirects = maxRedirects },
        HttpCheckRequestConfigurator(),
    )

    fun mockResponse(mockStatus: HttpStatus, redirectLocation: String? = null): HttpCheckResponse {
        val mockHttpResponse = SimpleHttpResponseFactory()
            .status<ByteBuffer<*>>(mockStatus)
            .headers { headers ->
                if (redirectLocation != null) {
                    headers.add(HttpHeaders.LOCATION, redirectLocation)
                }
            }
        return mockk<HttpCheckResponse>(relaxed = true) {
            every { httpResponse } returns mockHttpResponse
        }
    }

    afterTest { clearMocks(mockDbEventHandler) }

    context("expected status is not explicitly set") {

        should("return Continue for 2xx status") {
            table(
                headers("status"),
                row(HttpStatus.OK),
                row(HttpStatus.CREATED),
                row(HttpStatus.ACCEPTED),
                row(HttpStatus.NON_AUTHORITATIVE_INFORMATION),
                row(HttpStatus.NO_CONTENT),
                row(HttpStatus.RESET_CONTENT),
                row(HttpStatus.PARTIAL_CONTENT),
                row(HttpStatus.MULTI_STATUS),
                row(HttpStatus.ALREADY_IMPORTED),
                row(HttpStatus.IM_USED),
            ).forAll { httpStatus ->
                val upSubscriber = dispatcher.upSubscriber()
                val downSubscriber = dispatcher.downSubscriber()
                val redirectSubscriber = dispatcher.redirectSubscriber()

                val mockMonitor = mockMonitor()
                val response = mockResponse(httpStatus)

                val result = checker.evaluate(responseCheckContext(mockMonitor, response, mutableListOf()))

                result shouldBe HttpCheckResult.Continue
                upSubscriber.assertNoValues()
                downSubscriber.assertNoValues()
                redirectSubscriber.assertNoValues()
                verify(inverse = true) { mockDbEventHandler.handleUptimeMonitorEvent(any()) }
            }
        }

        should("return Finished and dispatch a DOWN event for non-2xx status") {
            val upSubscriber = dispatcher.upSubscriber()
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor()
            val response = mockResponse(HttpStatus.NOT_FOUND)

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, mutableListOf()))

            result shouldBe HttpCheckResult.Finished
            upSubscriber.assertNoValues()
            redirectSubscriber.assertNoValues()
            downSubscriber.assertSingleError<IneligibleStatusCodeException>(
                "Response status code [404] was unexpected"
            )
            verify { mockDbEventHandler.handleUptimeMonitorEvent(any<HttpMonitorDownEvent>()) }
        }

        should("return Finished and dispatch a DOWN event for 3xx status when followRedirects is false") {
            val upSubscriber = dispatcher.upSubscriber()
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = false)
            val response = mockResponse(HttpStatus.MOVED_PERMANENTLY)

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, mutableListOf()))

            result shouldBe HttpCheckResult.Finished
            upSubscriber.assertNoValues()
            redirectSubscriber.assertNoValues()
            downSubscriber.assertSingleError<InvalidRedirectionException>(
                "The request was redirected, but following redirects is disabled"
            )
            verify { mockDbEventHandler.handleUptimeMonitorEvent(any<HttpMonitorDownEvent>()) }
        }

        should("return Redirected for 3xx status when followRedirects is true") {
            table(
                headers("status"),
                row(HttpStatus.SEE_OTHER),
                row(HttpStatus.MOVED_PERMANENTLY),
                row(HttpStatus.TEMPORARY_REDIRECT),
                row(HttpStatus.PERMANENT_REDIRECT),
                row(HttpStatus.FOUND),
                row(HttpStatus.NOT_MODIFIED),
            ).forAll { httpStatus ->
                val upSubscriber = dispatcher.upSubscriber()
                val downSubscriber = dispatcher.downSubscriber()
                val redirectSubscriber = dispatcher.redirectSubscriber()

                val mockMonitor = mockMonitor(followRedirects = true)
                val response = mockResponse(httpStatus, "https://else.com/redirect")

                val result = checker.evaluate(
                    responseCheckContext(
                        monitor = mockMonitor,
                        response = response,
                        visitedUrls = mutableListOf("/something".toUri())
                    )
                )

                redirectSubscriber.assertSingleValue(mockMonitor.id, "https://else.com/redirect")
                result shouldBe HttpCheckResult.Redirected(
                    redirectionUri = "https://else.com/redirect".toUri(),
                    visitedUrls = mutableListOf("/something".toUri())
                )
                upSubscriber.assertNoValues()
                downSubscriber.assertNoValues()
                verify(inverse = true) { mockDbEventHandler.handleUptimeMonitorEvent(any()) }
            }
        }

        should("return Finished and dispatch a DOWN event for 3xx status without Location header") {
            val upSubscriber = dispatcher.upSubscriber()
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.MOVED_PERMANENTLY)

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, mutableListOf()))

            result shouldBe HttpCheckResult.Finished
            upSubscriber.assertNoValues()
            redirectSubscriber.assertNoValues()
            downSubscriber.assertSingleError<InvalidRedirectionException>(
                "Invalid redirection without a Location header"
            )
            verify { mockDbEventHandler.handleUptimeMonitorEvent(any<HttpMonitorDownEvent>()) }
        }

        should("return Finished and dispatch a DOWN event without the location if the Location header is malformed") {
            val upSubscriber = dispatcher.upSubscriber()
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.FOUND, "/login?token=secret&next=a b")
            val visited = mutableListOf("http://example.com".toUri())

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, visited))

            result shouldBe HttpCheckResult.Finished
            upSubscriber.assertNoValues()
            redirectSubscriber.assertNoValues()
            downSubscriber.assertSingleError<InvalidRedirectionException>(
                "Invalid redirection with a malformed Location header"
            )
            verify { mockDbEventHandler.handleUptimeMonitorEvent(any<HttpMonitorDownEvent>()) }
        }

        should("return Finished and dispatch a DOWN event for 3xx status with visited redirection URI") {
            val upSubscriber = dispatcher.upSubscriber()
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.MOVED_PERMANENTLY, "/redirect")

            val result = checker.evaluate(
                responseCheckContext(
                    monitor = mockMonitor,
                    response = response,
                    visitedUrls = mutableListOf("http://example.com/redirect".toUri())
                )
            )

            redirectSubscriber.assertSingleValue(mockMonitor.id, "http://example.com/redirect")
            downSubscriber.assertSingleError<RedirectLoopException>("Redirect loop detected")
            upSubscriber.assertNoValues()
            result shouldBe HttpCheckResult.Finished
            verify { mockDbEventHandler.handleUptimeMonitorEvent(any<HttpMonitorDownEvent>()) }
        }

        should("return Redirected for a revisit if its Cookie header would change, but only once per check") {
            val gateUri = "http://example.com/gate".toUri()
            table(
                headers("visitedUrls", "prepareCookieJar"),
                // Redirect to the very same URL, after setting a cookie
                row(
                    listOf("http://example.com/gate"),
                    { jar: HttpCheckCookieJar ->
                        jar.recordRequestTo(gateUri, null)
                        jar.storeFrom(responseSettingCookies("PHPSESSID=abc; Path=/"), gateUri)
                    },
                ),
                // The cookie was set by an earlier hop of the chain, not by the redirect that leads back
                row(
                    listOf("http://example.com/gate", "http://example.com/challenge"),
                    { jar: HttpCheckCookieJar ->
                        jar.recordRequestTo(gateUri, null)
                        jar.storeFrom(responseSettingCookies("cf=1; Path=/"), gateUri)
                        jar.recordRequestTo("http://example.com/challenge".toUri(), "cf=1")
                    },
                ),
                // The value of a cookie that was already sent has changed
                row(
                    listOf("http://example.com/gate"),
                    { jar: HttpCheckCookieJar ->
                        jar.recordRequestTo(gateUri, "session=1")
                        jar.storeFrom(responseSettingCookies("session=2; Path=/"), gateUri)
                    },
                ),
            ).forAll { visitedUrls, prepareCookieJar ->
                val downSubscriber = dispatcher.downSubscriber()
                val redirectSubscriber = dispatcher.redirectSubscriber()

                val mockMonitor = mockMonitor(followRedirects = true)
                val visited = visitedUrls.map { it.toUri() }.toMutableList()
                val cookieJar = HttpCheckCookieJar().also(prepareCookieJar)
                val response = mockResponse(HttpStatus.FOUND, "/gate")

                val result = checker.evaluate(responseCheckContext(mockMonitor, response, visited, cookieJar))

                redirectSubscriber.assertSingleValue(mockMonitor.id, "http://example.com/gate")
                result shouldBe HttpCheckResult.Redirected(
                    redirectionUri = "http://example.com/gate".toUri(),
                    visitedUrls = visited,
                )
                cookieJar.isRevisitUsed.shouldBeTrue()
                downSubscriber.assertNoValues()
                verify(inverse = true) { mockDbEventHandler.handleUptimeMonitorEvent(any()) }
            }
        }

        should("return Finished and dispatch a DOWN event for a revisit if its Cookie header wouldn't change") {
            val gateUri = "http://example.com/gate".toUri()
            table(
                headers("customCookieHeader", "prepareCookieJar"),
                // The revisit was already used up by an earlier hop of the same check
                row(
                    null,
                    { jar: HttpCheckCookieJar ->
                        jar.recordRequestTo(gateUri, null)
                        jar.storeFrom(responseSettingCookies("PHPSESSID=abc"), gateUri)
                        jar.useRevisit()
                    },
                ),
                // The same value is set again, e.g. by a sticky load balancer
                row(
                    null,
                    { jar: HttpCheckCookieJar ->
                        jar.storeFrom(responseSettingCookies("lb=1"), gateUri)
                        jar.recordRequestTo(gateUri, "lb=1")
                        jar.storeFrom(responseSettingCookies("lb=1"), gateUri)
                    },
                ),
                // A cookie is expired and set again with the same value, which only changes the order of the cookies
                row(
                    null,
                    { jar: HttpCheckCookieJar ->
                        jar.storeFrom(responseSettingCookies("a=1", "b=2"), gateUri)
                        jar.recordRequestTo(gateUri, "a=1; b=2")
                        jar.storeFrom(responseSettingCookies("a=; Max-Age=0"), gateUri)
                        jar.storeFrom(responseSettingCookies("a=1"), gateUri)
                    },
                ),
                // The server sets the very same cookie that the custom Cookie header already sent
                row(
                    "sid=1",
                    { jar: HttpCheckCookieJar ->
                        jar.recordRequestTo(gateUri, "sid=1")
                        jar.storeFrom(responseSettingCookies("sid=1"), gateUri)
                    },
                ),
                // The cookie is not sent to the redirection URI
                row(
                    null,
                    { jar: HttpCheckCookieJar ->
                        jar.recordRequestTo(gateUri, null)
                        jar.storeFrom(responseSettingCookies("PHPSESSID=abc; Path=/other"), gateUri)
                    },
                ),
                // No cookies at all
                row(null, { jar: HttpCheckCookieJar -> jar.recordRequestTo(gateUri, null) }),
            ).forAll { customCookieHeader, prepareCookieJar ->
                val upSubscriber = dispatcher.upSubscriber()
                val downSubscriber = dispatcher.downSubscriber()

                val mockMonitor = mockMonitor(followRedirects = true).apply {
                    crossOriginHeaderPropagation = false
                    requestHeaders = customCookieHeader
                        ?.let { mapOf(HttpHeaders.COOKIE to it).toJsonNode() }
                }
                val cookieJar = HttpCheckCookieJar()
                prepareCookieJar(cookieJar)
                val wasRevisitUsed = cookieJar.isRevisitUsed
                val response = mockResponse(HttpStatus.FOUND, "/gate")

                val result = checker.evaluate(
                    responseCheckContext(mockMonitor, response, mutableListOf(gateUri), cookieJar)
                )

                result shouldBe HttpCheckResult.Finished
                downSubscriber.assertSingleError<RedirectLoopException>("Redirect loop detected")
                upSubscriber.assertNoValues()
                cookieJar.isRevisitUsed shouldBe wasRevisitUsed
            }
        }

        should("not use up the revisit when following a redirect to a new URL") {
            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.FOUND, "/next")
            val cookieJar = HttpCheckCookieJar()
            cookieJar.storeFrom(responseSettingCookies("session=abc"), "http://example.com/".toUri())

            val result = checker.evaluate(
                responseCheckContext(mockMonitor, response, mutableListOf("http://example.com/".toUri()), cookieJar)
            )

            result shouldBe HttpCheckResult.Redirected(
                redirectionUri = "http://example.com/next".toUri(),
                visitedUrls = mutableListOf("http://example.com/".toUri()),
            )
            cookieJar.isRevisitUsed.shouldBeFalse()
        }

        should("resolve a relative Location header against the most recently visited hop") {
            val upSubscriber = dispatcher.upSubscriber()
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.MOVED_PERMANENTLY, "/somewhere-else?marker=proof")
            val visited = mutableListOf(
                "http://example.com".toUri(),
                "http://intermediate.test/deep/path".toUri(),
            )

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, visited))

            // It must NOT be resolved against the monitor's own URL (http://example.com), otherwise the check would
            // be sent back to the monitor's own host instead of the resource the hop pointed at
            redirectSubscriber.assertSingleValue(mockMonitor.id, "http://intermediate.test/somewhere-else?marker=proof")
            result shouldBe HttpCheckResult.Redirected(
                redirectionUri = "http://intermediate.test/somewhere-else?marker=proof".toUri(),
                visitedUrls = visited,
            )
            upSubscriber.assertNoValues()
            downSubscriber.assertNoValues()
            verify(inverse = true) { mockDbEventHandler.handleUptimeMonitorEvent(any()) }
        }

        should("resolve a document-relative Location header against the path of the most recently visited hop") {
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.FOUND, "sibling")
            val visited = mutableListOf(
                "http://example.com".toUri(),
                "http://intermediate.test/a/b".toUri(),
            )

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, visited))

            redirectSubscriber.assertSingleValue(mockMonitor.id, "http://intermediate.test/a/sibling")
            result shouldBe HttpCheckResult.Redirected(
                redirectionUri = "http://intermediate.test/a/sibling".toUri(),
                visitedUrls = visited,
            )
            downSubscriber.assertNoValues()
        }

        should("resolve a relative Location header that starts with the http prefix as a relative reference") {
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            // A perfectly legal document-relative reference that happens to start with "http"
            val response = mockResponse(HttpStatus.FOUND, "httpdocs/index.html")
            val visited = mutableListOf(
                "http://example.com".toUri(),
                "http://intermediate.test/a/b".toUri(),
            )

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, visited))

            redirectSubscriber.assertSingleValue(mockMonitor.id, "http://intermediate.test/a/httpdocs/index.html")
            result shouldBe HttpCheckResult.Redirected(
                redirectionUri = "http://intermediate.test/a/httpdocs/index.html".toUri(),
                visitedUrls = visited,
            )
            downSubscriber.assertNoValues()
        }

        should("keep an absolute Location header with an uppercase scheme as it is") {
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.FOUND, "HTTP://else.com/redirect")
            val visited = mutableListOf("http://example.com".toUri())

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, visited))

            redirectSubscriber.assertSingleValue(mockMonitor.id, "HTTP://else.com/redirect")
            result shouldBe HttpCheckResult.Redirected(
                redirectionUri = "HTTP://else.com/redirect".toUri(),
                visitedUrls = visited,
            )
            downSubscriber.assertNoValues()
        }

        should("resolve a relative Location header against the monitor's URL when there is no visited hop yet") {
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.MOVED_PERMANENTLY, "/redirect")

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, mutableListOf()))

            redirectSubscriber.assertSingleValue(mockMonitor.id, "http://example.com/redirect")
            result shouldBe HttpCheckResult.Redirected(
                redirectionUri = "http://example.com/redirect".toUri(),
                visitedUrls = mutableListOf(),
            )
            downSubscriber.assertNoValues()
        }

        should("return Finished and dispatch a DOWN event when the redirect chain exceeds the configured maximum") {
            val upSubscriber = dispatcher.upSubscriber()
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            // Every hop has a distinct URI, so the redirect loop detection would never stop this chain
            val response = mockResponse(HttpStatus.MOVED_PERMANENTLY, "http://attacker.test/4")
            val visited = mutableListOf(
                "http://example.com".toUri(),
                "http://attacker.test/1".toUri(),
                "http://attacker.test/2".toUri(),
            )

            val result = checkerWithMaxRedirects(2)
                .evaluate(responseCheckContext(mockMonitor, response, visited))

            result shouldBe HttpCheckResult.Finished
            upSubscriber.assertNoValues()
            redirectSubscriber.assertNoValues()
            downSubscriber.assertSingleError<TooManyRedirectsException>(
                "The redirect chain was longer than the allowed maximum of 2 redirect(s)"
            )
            verify { mockDbEventHandler.handleUptimeMonitorEvent(any<HttpMonitorDownEvent>()) }
        }

        should("return Redirected for the last redirect that still fits into the configured maximum") {
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.MOVED_PERMANENTLY, "http://attacker.test/2")
            val visited = mutableListOf(
                "http://example.com".toUri(),
                "http://attacker.test/1".toUri(),
            )

            val result = checkerWithMaxRedirects(2)
                .evaluate(responseCheckContext(mockMonitor, response, visited))

            redirectSubscriber.assertSingleValue(mockMonitor.id, "http://attacker.test/2")
            result shouldBe HttpCheckResult.Redirected(
                redirectionUri = "http://attacker.test/2".toUri(),
                visitedUrls = visited,
            )
            downSubscriber.assertNoValues()
            verify(inverse = true) { mockDbEventHandler.handleUptimeMonitorEvent(any()) }
        }

        should("never follow a redirect when the configured maximum is zero") {
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(followRedirects = true)
            val response = mockResponse(HttpStatus.MOVED_PERMANENTLY, "http://attacker.test/1")

            val result = checkerWithMaxRedirects(0).evaluate(
                responseCheckContext(mockMonitor, response, mutableListOf("http://example.com".toUri()))
            )

            result shouldBe HttpCheckResult.Finished
            redirectSubscriber.assertNoValues()
            downSubscriber.assertSingleError<TooManyRedirectsException>(
                "The redirect chain was longer than the allowed maximum of 0 redirect(s)"
            )
        }
    }

    context("expected status is explicitly set") {

        should("return Continue for any of the expected statuses") {
            table(
                headers("statuses"),
                row(listOf(HttpStatus.OK)),
                row(listOf(HttpStatus.ACCEPTED, HttpStatus.NO_CONTENT)),
                row(listOf(HttpStatus.NOT_FOUND, HttpStatus.BAD_REQUEST)),
            ).forAll { expectedStatuses ->
                val upSubscriber = dispatcher.upSubscriber()
                val downSubscriber = dispatcher.downSubscriber()
                val redirectSubscriber = dispatcher.redirectSubscriber()

                val mockMonitor = mockMonitor(expectedStatusCodes = expectedStatuses.map { it.code }.toSet())
                val response = mockResponse(expectedStatuses.random())

                val result = checker.evaluate(responseCheckContext(mockMonitor, response, mutableListOf()))

                result shouldBe HttpCheckResult.Continue
                upSubscriber.assertNoValues()
                downSubscriber.assertNoValues()
                redirectSubscriber.assertNoValues()
                verify(inverse = true) { mockDbEventHandler.handleUptimeMonitorEvent(any()) }
            }
        }

        should("return Finished and dispatch a DOWN event for non-expected status") {
            val upSubscriber = dispatcher.upSubscriber()
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(expectedStatusCodes = setOf(HttpStatus.OK.code))
            val response = mockResponse(HttpStatus.NO_CONTENT)

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, mutableListOf()))

            result shouldBe HttpCheckResult.Finished
            upSubscriber.assertNoValues()
            redirectSubscriber.assertNoValues()
            downSubscriber.assertSingleError<IneligibleStatusCodeException>(
                "Response status code [204] was unexpected"
            )
            verify { mockDbEventHandler.handleUptimeMonitorEvent(any<HttpMonitorDownEvent>()) }
        }

        should("return Finished and dispatch a DOWN event for 3xx status if the status is not expected") {
            val upSubscriber = dispatcher.upSubscriber()
            val downSubscriber = dispatcher.downSubscriber()
            val redirectSubscriber = dispatcher.redirectSubscriber()

            val mockMonitor = mockMonitor(expectedStatusCodes = setOf(HttpStatus.OK.code), followRedirects = true)
            val response = mockResponse(HttpStatus.MOVED_PERMANENTLY)

            val result = checker.evaluate(responseCheckContext(mockMonitor, response, mutableListOf()))

            result shouldBe HttpCheckResult.Finished
            upSubscriber.assertNoValues()
            redirectSubscriber.assertNoValues()
            downSubscriber.assertSingleError<IneligibleStatusCodeException>(
                "Response status code [301] was unexpected"
            )
            verify { mockDbEventHandler.handleUptimeMonitorEvent(any<HttpMonitorDownEvent>()) }
        }

        should("return Redirected for 3xx status if the status is expected") {
            table(
                headers("status"),
                row(HttpStatus.SEE_OTHER),
                row(HttpStatus.MOVED_PERMANENTLY),
                row(HttpStatus.TEMPORARY_REDIRECT),
                row(HttpStatus.PERMANENT_REDIRECT),
                row(HttpStatus.FOUND),
                row(HttpStatus.NOT_MODIFIED),
            ).forAll { httpStatus ->
                val upSubscriber = dispatcher.upSubscriber()
                val downSubscriber = dispatcher.downSubscriber()
                val redirectSubscriber = dispatcher.redirectSubscriber()

                val mockMonitor = mockMonitor(
                    expectedStatusCodes = setOf(httpStatus.code),
                    followRedirects = true
                )
                val response = mockResponse(httpStatus, "/redirect")

                val result = checker.evaluate(
                    responseCheckContext(
                        monitor = mockMonitor,
                        response = response,
                        visitedUrls = mutableListOf("http://example.com".toUri())
                    )
                )

                redirectSubscriber.assertSingleValue(mockMonitor.id, "http://example.com/redirect")
                upSubscriber.assertNoValues()
                downSubscriber.assertNoValues()
                result shouldBe HttpCheckResult.Redirected(
                    redirectionUri = "http://example.com/redirect".toUri(),
                    visitedUrls = mutableListOf("http://example.com".toUri())
                )
                verify(inverse = true) { mockDbEventHandler.handleUptimeMonitorEvent(any()) }
            }
        }
    }
})
