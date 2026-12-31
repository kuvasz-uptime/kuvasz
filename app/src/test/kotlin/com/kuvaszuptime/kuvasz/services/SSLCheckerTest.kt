package com.kuvaszuptime.kuvasz.services

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.handlers.DatabaseEventHandler
import com.kuvaszuptime.kuvasz.jooq.enums.SslStatus
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.models.events.SSLInvalidEvent
import com.kuvaszuptime.kuvasz.models.events.SSLValidEvent
import com.kuvaszuptime.kuvasz.models.dto.proxy.ProxyType
import com.kuvaszuptime.kuvasz.models.events.SSLWillExpireEvent
import com.kuvaszuptime.kuvasz.models.monitor.ssl.CertificateInfo
import com.kuvaszuptime.kuvasz.models.monitor.ssl.SSLValidationError
import com.kuvaszuptime.kuvasz.models.monitor.ssl.SSLValidationResult
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.SSLEventRepository
import com.kuvaszuptime.kuvasz.services.check.ssl.SSLChecker
import com.kuvaszuptime.kuvasz.services.check.ssl.SSLValidator
import com.kuvaszuptime.kuvasz.services.proxy.ConfiguredProxy
import com.kuvaszuptime.kuvasz.services.proxy.ProxyRegistry
import com.kuvaszuptime.kuvasz.testutils.forwardToSubscriber
import com.kuvaszuptime.kuvasz.testutils.shouldBe
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import com.kuvaszuptime.kuvasz.util.toUri
import io.kotest.core.test.TestCase
import io.kotest.engine.test.TestResult
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import io.mockk.verifyOrder
import io.reactivex.rxjava3.subscribers.TestSubscriber
import java.time.OffsetDateTime

@MicronautTest(startApplication = false)
class SSLCheckerTest(
    private val monitorRepository: HttpMonitorRepository,
    private val sslEventRepository: SSLEventRepository
) : DatabaseBehaviorSpec() {

    private val sslValidator = mockk<SSLValidator>()
    private val configuredProxy = ConfiguredProxy(
        name = "corporate-egress",
        type = ProxyType.HTTP,
        host = "10.0.0.10",
        port = 3128,
        credentials = null,
    )
    private val proxyRegistry = mockk<ProxyRegistry> {
        every { this@mockk[configuredProxy.name] } returns configuredProxy
        every { this@mockk["gone"] } returns null
    }

    init {
        val eventDispatcher = EventDispatcher()
        val mockDbEventHandler = mockk<DatabaseEventHandler>(relaxed = true)
        val sslChecker = spyk(
            SSLChecker(
                sslValidator = sslValidator,
                eventDispatcher = eventDispatcher,
                sslEventRepository = sslEventRepository,
                databaseEventHandler = mockDbEventHandler,
                proxyRegistry = proxyRegistry,
            )
        )

        given("the SSLChecker service") {

            `when`("it checks a monitor with a valid certificate") {
                val monitor = createHttpMonitor(monitorRepository)
                val subscriber = TestSubscriber<SSLValidEvent>()
                eventDispatcher.subscribeToSSLValidEvents { it.forwardToSubscriber(subscriber) }
                mockValidationResult(SslStatus.VALID)

                sslChecker.check(monitor)

                then("it should dispatch an SSLValidEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()
                    expectedEvent.monitor.id shouldBe monitor.id

                    verify { mockDbEventHandler.handleSSLMonitorEvent(expectedEvent) }
                }
            }

            `when`("it checks a monitor with an INVALID certificate") {
                val monitor = createHttpMonitor(monitorRepository)
                val subscriber = TestSubscriber<SSLInvalidEvent>()
                eventDispatcher.subscribeToSSLInvalidEvents { it.forwardToSubscriber(subscriber) }
                mockValidationResult(SslStatus.INVALID)

                sslChecker.check(monitor)

                then("it should dispatch an SSLInvalidEvent") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.error.message shouldBe "validation error"

                    verify { mockDbEventHandler.handleSSLMonitorEvent(expectedEvent) }
                }
            }

            `when`("it checks a monitor that has an INVALID cert then it's VALID again") {
                val monitor = createHttpMonitor(monitorRepository)
                val certValidSubscriber = TestSubscriber<SSLValidEvent>()
                val certInvalidSubscriber = TestSubscriber<SSLInvalidEvent>()
                eventDispatcher.subscribeToSSLValidEvents { it.forwardToSubscriber(certValidSubscriber) }
                eventDispatcher.subscribeToSSLInvalidEvents { it.forwardToSubscriber(certInvalidSubscriber) }
                mockValidationResult(SslStatus.INVALID)

                then("it should dispatch an SSLInvalid and an SSLValidEvent") {
                    sslChecker.check(monitor)
                    clearMocks(sslValidator)
                    mockValidationResult(SslStatus.VALID)
                    sslChecker.check(monitor)

                    val expectedInvalidEvent = certInvalidSubscriber.awaitCount(1).values().first()
                    val expectedValidEvent = certValidSubscriber.awaitCount(1).values().first()

                    expectedInvalidEvent.monitor.id shouldBe monitor.id
                    expectedValidEvent.monitor.id shouldBe monitor.id
                    expectedInvalidEvent.dispatchedAt shouldBeLessThan expectedValidEvent.dispatchedAt

                    verifyOrder {
                        mockDbEventHandler.handleSSLMonitorEvent(expectedInvalidEvent)
                        mockDbEventHandler.handleSSLMonitorEvent(expectedValidEvent)
                    }
                }
            }

            `when`("it checks a monitor that has a VALID cert but then it's INVALID again") {
                val monitor = createHttpMonitor(monitorRepository)
                val certValidSubscriber = TestSubscriber<SSLValidEvent>()
                val certInvalidSubscriber = TestSubscriber<SSLInvalidEvent>()
                eventDispatcher.subscribeToSSLValidEvents { it.forwardToSubscriber(certValidSubscriber) }
                eventDispatcher.subscribeToSSLInvalidEvents { it.forwardToSubscriber(certInvalidSubscriber) }
                mockValidationResult(SslStatus.VALID)

                then("it should dispatch an SSLValid and then an SSLInvalidEvent") {
                    sslChecker.check(monitor)
                    clearMocks(sslValidator)
                    mockValidationResult(SslStatus.INVALID)
                    sslChecker.check(monitor)

                    val expectedInvalidEvent = certInvalidSubscriber.awaitCount(1).values().first()
                    val expectedValidEvent = certValidSubscriber.awaitCount(1).values().first()

                    expectedInvalidEvent.monitor.id shouldBe monitor.id
                    expectedValidEvent.monitor.id shouldBe monitor.id
                    expectedInvalidEvent.dispatchedAt shouldBeGreaterThan expectedValidEvent.dispatchedAt

                    verifyOrder {
                        mockDbEventHandler.handleSSLMonitorEvent(expectedValidEvent)
                        mockDbEventHandler.handleSSLMonitorEvent(expectedInvalidEvent)
                    }
                }
            }

            `when`("it checks a monitor that has a cert that expires soon") {
                val monitor = createHttpMonitor(monitorRepository, sslExpiryThreshold = 15)
                val subscriber = TestSubscriber<SSLWillExpireEvent>()
                eventDispatcher.subscribeToSSLWillExpireEvents { it.forwardToSubscriber(subscriber) }
                val validTo = getCurrentTimestamp().plusDays(14)
                mockValidationResult(
                    status = SslStatus.WILL_EXPIRE,
                    validTo = validTo
                )

                sslChecker.check(monitor)

                then("it should dispatch an SSLWillExpireEvent with the right expiration date") {
                    val expectedEvent = subscriber.awaitCount(1).values().first()

                    expectedEvent.monitor.id shouldBe monitor.id
                    expectedEvent.certInfo.validTo shouldBe validTo

                    verify { mockDbEventHandler.handleSSLMonitorEvent(expectedEvent) }
                }
            }
        }
    }

    init {
        given("a monitor that is checked through a proxy") {

            fun sslCheckerWith(dbEventHandler: DatabaseEventHandler) = SSLChecker(
                sslValidator = sslValidator,
                eventDispatcher = EventDispatcher(),
                sslEventRepository = sslEventRepository,
                databaseEventHandler = dbEventHandler,
                proxyRegistry = proxyRegistry,
            )

            `when`("its URL is a template over its meta values") {
                val dbEventHandler = mockk<DatabaseEventHandler>(relaxed = true)
                val monitor = createHttpMonitor(
                    monitorRepository,
                    url = "https://{{ metaValues.host }}/health",
                    metaValues = mapOf("host" to "example.com"),
                )
                mockValidationResult(SslStatus.VALID)

                sslCheckerWith(dbEventHandler).check(monitor)

                then("the certificate of the resolved URL should be validated") {
                    verify { sslValidator.validateHttps("https://example.com/health".toUri(), false, null) }
                    verify(exactly = 1) { dbEventHandler.handleSSLMonitorEvent(any()) }
                }
            }

            `when`("its URL template can't be resolved anymore") {
                val dbEventHandler = mockk<DatabaseEventHandler>(relaxed = true)
                val monitor = createHttpMonitor(monitorRepository, url = "https://{{ metaValues.missing }}")

                sslCheckerWith(dbEventHandler).check(monitor)

                then("the check should be skipped, instead of blaming the certificate") {
                    verify(exactly = 0) { sslValidator.validateHttps(any(), any(), any()) }
                    verify(exactly = 0) { dbEventHandler.handleSSLMonitorEvent(any()) }
                }
            }

            `when`("its proxy is configured") {
                val dbEventHandler = mockk<DatabaseEventHandler>(relaxed = true)
                val monitor = createHttpMonitor(monitorRepository, proxy = configuredProxy.name)
                mockValidationResult(SslStatus.VALID)

                sslCheckerWith(dbEventHandler).check(monitor)

                then("the certificate should be validated through the proxy") {
                    verify { sslValidator.validateHttps(monitor.url.toUri(), false, configuredProxy) }
                    verify(exactly = 1) { dbEventHandler.handleSSLMonitorEvent(any()) }
                }
            }

            `when`("its URL is sensitive") {
                val monitor = createHttpMonitor(monitorRepository, sensitiveUrl = true)
                mockValidationResult(SslStatus.VALID)

                sslCheckerWith(mockk(relaxed = true)).check(monitor)

                then("the validator should know about it") {
                    verify { sslValidator.validateHttps(monitor.url.toUri(), true, null) }
                }
            }

            `when`("its proxy is not configured anymore") {
                val dbEventHandler = mockk<DatabaseEventHandler>(relaxed = true)
                val monitor = createHttpMonitor(monitorRepository, proxy = "gone")

                sslCheckerWith(dbEventHandler).check(monitor)

                then("the check should be skipped, instead of blaming the certificate") {
                    verify(exactly = 0) { sslValidator.validateHttps(any(), any(), any()) }
                    verify(exactly = 0) { dbEventHandler.handleSSLMonitorEvent(any()) }
                }
            }
        }
    }

    override suspend fun afterTest(testCase: TestCase, result: TestResult) {
        clearMocks(sslValidator)
        super.afterTest(testCase, result)
    }

    private fun mockValidationResult(
        status: SslStatus,
        validTo: OffsetDateTime = getCurrentTimestamp().plusDays(60)
    ) {
        val certInfo = CertificateInfo(validTo)
        val mockResult: SSLValidationResult = when (status) {
            SslStatus.VALID -> SSLValidationResult.Valid(certInfo)
            SslStatus.WILL_EXPIRE -> SSLValidationResult.Valid(certInfo)
            SslStatus.INVALID -> SSLValidationResult.Invalid(SSLValidationError("validation error"))
        }
        every { sslValidator.validateHttps(any(), any(), any()) } returns mockResult
    }
}
