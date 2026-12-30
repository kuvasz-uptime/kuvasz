package com.kuvaszuptime.kuvasz.services.check.icmp

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.MaintenanceWindow.MAINTENANCE_WINDOW
import com.kuvaszuptime.kuvasz.mocks.createIcmpMonitor
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.repositories.IcmpMetricsLogRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpUptimeEventRepository
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.testutils.forwardToSubscriber
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.kotest5.MicronautKotest5Extension.getMock
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.reactivex.rxjava3.subscribers.TestSubscriber
import kotlinx.coroutines.delay
import org.slf4j.LoggerFactory
import kotlin.time.Duration.Companion.milliseconds

@MicronautTest(startApplication = false)
class IcmpUptimeCheckerTest(
    private val uptimeChecker: IcmpUptimeChecker,
    private val monitorRepository: IcmpMonitorRepository,
    private val uptimeEventRepository: IcmpUptimeEventRepository,
    private val latencyLogRepository: IcmpMetricsLogRepository,
    private val eventDispatcher: EventDispatcher,
    private val pingExecutor: PingExecutor,
    private val checkScheduler: IcmpCheckScheduler,
) : DatabaseBehaviorSpec() {

    @MockBean(PingExecutor::class)
    fun pingExecutorMock(): PingExecutor = mockk()

    init {
        // Stop any scheduled checks set up by a test so they don't bleed into the next one
        afterTest { checkScheduler.removeAllChecks() }

        given("IcmpUptimeChecker") {

            `when`("all packets are received") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    packetCount = 3,
                    packetLossThreshold = 100,
                )
                val pingExecutorMock = getMock(pingExecutor)
                every {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                } returns PingResult(
                    packetsSent = 3,
                    packetsReceived = 3,
                    packetLossPercentage = 0,
                    avgLatencyMs = 12,
                    rawOutput = "",
                    isOutputRecognized = true
                )

                val upSubscriber = TestSubscriber<IcmpMonitorUpEvent>()
                val downSubscriber = TestSubscriber<IcmpMonitorDownEvent>()
                eventDispatcher.subscribeToIcmpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToIcmpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                uptimeChecker.check(monitor)

                then("an UP event should be dispatched") {
                    upSubscriber.awaitCount(1)
                    upSubscriber.values().shouldHaveSize(1)
                    val upEvent = upSubscriber.values().first()
                    upEvent.monitor.id shouldBe monitor.id
                    upEvent.uptimeStatus shouldBe UptimeStatus.UP
                    upEvent.latencyInMs shouldBe 12
                    upEvent.packetLossPercentage shouldBe 0
                }

                then("no DOWN event should be dispatched") {
                    downSubscriber.values().shouldHaveSize(0)
                }

                then("the event should be persisted") {
                    val events = uptimeEventRepository.fetchByMonitorId(monitor.id)
                    events.shouldHaveSize(1)
                    events.first().status shouldBe UptimeStatus.UP
                }
            }

            `when`("no packets are received and threshold is 100") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    packetCount = 3,
                    packetLossThreshold = 100,
                )
                val pingExecutorMock = getMock(pingExecutor)
                every {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                } returns PingResult(
                    packetsSent = 3,
                    packetsReceived = 0,
                    packetLossPercentage = 100,
                    avgLatencyMs = null,
                    rawOutput = "",
                    isOutputRecognized = true
                )

                val upSubscriber = TestSubscriber<IcmpMonitorUpEvent>()
                val downSubscriber = TestSubscriber<IcmpMonitorDownEvent>()
                eventDispatcher.subscribeToIcmpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToIcmpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                uptimeChecker.check(monitor)

                then("a DOWN event should be dispatched") {
                    downSubscriber.awaitCount(1)
                    downSubscriber.values().shouldHaveSize(1)
                    val downEvent = downSubscriber.values().first()
                    downEvent.monitor.id shouldBe monitor.id
                    downEvent.uptimeStatus shouldBe UptimeStatus.DOWN
                    downEvent.packetLossPercentage shouldBe 100
                    downEvent.latencyInMs shouldBe null
                }

                then("no UP event should be dispatched") {
                    upSubscriber.values().shouldHaveSize(0)
                }

                then("a DOWN event should be persisted") {
                    val events = uptimeEventRepository.fetchByMonitorId(monitor.id)
                    events.shouldHaveSize(1)
                    events.first().status shouldBe UptimeStatus.DOWN
                }
            }

            `when`("50% packets are lost but threshold is 100") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    packetCount = 4,
                    packetLossThreshold = 100,
                )
                val pingExecutorMock = getMock(pingExecutor)
                every {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                } returns PingResult(
                    packetsSent = 4,
                    packetsReceived = 2,
                    packetLossPercentage = 50,
                    avgLatencyMs = 20,
                    rawOutput = "",
                    isOutputRecognized = true
                )

                val upSubscriber = TestSubscriber<IcmpMonitorUpEvent>()
                eventDispatcher.subscribeToIcmpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }

                uptimeChecker.check(monitor)

                then("an UP event should be dispatched because loss is below threshold") {
                    upSubscriber.awaitCount(1)
                    upSubscriber.values().shouldHaveSize(1)
                    upSubscriber.values().first().packetLossPercentage shouldBe 50
                }
            }

            `when`("50% packets are lost and threshold is 50") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    packetCount = 4,
                    packetLossThreshold = 50,
                )
                val pingExecutorMock = getMock(pingExecutor)
                every {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                } returns PingResult(
                    packetsSent = 4,
                    packetsReceived = 2,
                    packetLossPercentage = 50,
                    avgLatencyMs = 20,
                    rawOutput = "",
                    isOutputRecognized = true
                )

                val downSubscriber = TestSubscriber<IcmpMonitorDownEvent>()
                eventDispatcher.subscribeToIcmpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                uptimeChecker.check(monitor)

                then("a DOWN event carrying the latency of the replies that arrived should be dispatched") {
                    downSubscriber.awaitCount(1)
                    downSubscriber.values().shouldHaveSize(1)
                    val downEvent = downSubscriber.values().first()
                    downEvent.packetLossPercentage shouldBe 50
                    downEvent.latencyInMs shouldBe 20
                }
            }

            `when`("a DOWN check occurs but failureCountThreshold is 2 (first occurrence)") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    packetCount = 3,
                    packetLossThreshold = 100,
                    failureCountThreshold = 2L,
                )
                val pingExecutorMock = getMock(pingExecutor)
                every {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                } returns PingResult(
                    packetsSent = 3,
                    packetsReceived = 0,
                    packetLossPercentage = 100,
                    avgLatencyMs = null,
                    rawOutput = "",
                    isOutputRecognized = true
                )

                val downSubscriber = TestSubscriber<IcmpMonitorDownEvent>()
                eventDispatcher.subscribeToIcmpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                uptimeChecker.check(monitor)

                then("no DOWN event should be dispatched on first occurrence") {
                    downSubscriber.values().shouldHaveSize(0)
                }
            }

            `when`("the ping output could not be parsed and packetLossThreshold is met") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    packetCount = 3,
                    packetLossThreshold = 100,
                )
                val pingExecutorMock = getMock(pingExecutor)
                val rawOutput = "ping: unknown host does-not-exist.invalid\n\n  Try again later\n"
                every {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                } returns PingResult(
                    packetsSent = 3,
                    packetsReceived = 0,
                    packetLossPercentage = 100,
                    avgLatencyMs = null,
                    rawOutput = rawOutput,
                    isOutputRecognized = false,
                )

                val downSubscriber = TestSubscriber<IcmpMonitorDownEvent>()
                eventDispatcher.subscribeToIcmpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                uptimeChecker.check(monitor)

                then("a DOWN event should be dispatched with rawOutput as the error, in a single line") {
                    downSubscriber.awaitCount(1)
                    downSubscriber.values().shouldHaveSize(1)
                    val downEvent = downSubscriber.values().first()
                    downEvent.error shouldBe
                        "ping: unknown host does-not-exist.invalid Try again later"
                    downEvent.packetLossPercentage shouldBe 100
                }
            }

            `when`("execute() throws a RuntimeException") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    packetCount = 3,
                    packetLossThreshold = 100,
                )
                val pingExecutorMock = getMock(pingExecutor)
                every {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                } throws RuntimeException("Unexpected ping failure")

                val upSubscriber = TestSubscriber<IcmpMonitorUpEvent>()
                val downSubscriber = TestSubscriber<IcmpMonitorDownEvent>()
                eventDispatcher.subscribeToIcmpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }
                eventDispatcher.subscribeToIcmpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                uptimeChecker.check(monitor)

                then("a DOWN event should be dispatched with the exception message as the error") {
                    downSubscriber.awaitCount(1)
                    downSubscriber.values().shouldHaveSize(1)
                    val downEvent = downSubscriber.values().first()
                    downEvent.monitor.id shouldBe monitor.id
                    downEvent.error shouldBe "Unexpected ping failure"
                    downEvent.packetLossPercentage shouldBe 100
                }

                then("no UP event should be dispatched") {
                    upSubscriber.values().shouldHaveSize(0)
                }
            }

            `when`("the host is a template over the meta values") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    host = "{{ metaValues.host }}",
                    metaValues = mapOf("host" to "10.0.0.1"),
                )
                val pingExecutorMock = getMock(pingExecutor)
                every { pingExecutorMock.execute("10.0.0.1", monitor.packetCount, monitor.timeoutSeconds) } returns
                    PingResult(
                        packetsSent = monitor.packetCount,
                        packetsReceived = monitor.packetCount,
                        packetLossPercentage = 0,
                        avgLatencyMs = 10,
                        rawOutput = "",
                        isOutputRecognized = true,
                    )

                val upSubscriber = TestSubscriber<IcmpMonitorUpEvent>()
                eventDispatcher.subscribeToIcmpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }

                uptimeChecker.check(monitor)

                then("the resolved host should be pinged") {
                    upSubscriber.awaitCount(1)
                    upSubscriber.values().single().monitor.id shouldBe monitor.id
                    verify(exactly = 1) {
                        pingExecutorMock.execute("10.0.0.1", monitor.packetCount, monitor.timeoutSeconds)
                    }
                }
            }

            `when`("the host template can't be resolved anymore") {
                val monitor = createIcmpMonitor(monitorRepository, host = "{{ metaValues.missing }}")
                val pingExecutorMock = getMock(pingExecutor)

                val downSubscriber = TestSubscriber<IcmpMonitorDownEvent>()
                eventDispatcher.subscribeToIcmpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                val logs = ListAppender<ILoggingEvent>().apply { start() }
                val checkerLogger = LoggerFactory.getLogger(IcmpUptimeChecker::class.java) as Logger
                checkerLogger.addAppender(logs)
                try {
                    uptimeChecker.check(monitor)
                } finally {
                    checkerLogger.detachAppender(logs)
                }

                then("a DOWN event should be dispatched with the reason, without pinging anything") {
                    downSubscriber.awaitCount(1)
                    downSubscriber.values().single().error shouldBe
                        "The host of the monitor [${monitor.name}] is invalid: it references `missing`, " +
                        "which is not one of its meta values"
                    verify(exactly = 0) { pingExecutorMock.execute(any(), any(), any()) }
                }

                then("it should not be logged as an error, as it's reported by the event") {
                    logs.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
                }
            }

            `when`("a host that could be taken as an option was stored before it was forbidden") {
                val monitor = createIcmpMonitor(monitorRepository, host = "-f")
                val pingExecutorMock = getMock(pingExecutor)

                val downSubscriber = TestSubscriber<IcmpMonitorDownEvent>()
                eventDispatcher.subscribeToIcmpMonitorDownEvents { it.forwardToSubscriber(downSubscriber) }

                uptimeChecker.check(monitor)

                then("a DOWN event should be dispatched, without running ping") {
                    downSubscriber.awaitCount(1)
                    downSubscriber.values().single().error shouldBe
                        "The host of the monitor [${monitor.name}] is invalid: it must not be empty, " +
                        "start with a hyphen, or contain whitespace or control characters"
                    verify(exactly = 0) { pingExecutorMock.execute(any(), any(), any()) }
                }
            }

            `when`("the monitor has metricsHistoryEnabled=false and a check runs") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    packetCount = 3,
                    packetLossThreshold = 100,
                    metricsHistoryEnabled = false,
                )
                val pingExecutorMock = getMock(pingExecutor)
                every {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                } returns PingResult(
                    packetsSent = 3,
                    packetsReceived = 3,
                    packetLossPercentage = 0,
                    avgLatencyMs = 10,
                    rawOutput = "",
                    isOutputRecognized = true,
                )

                uptimeChecker.check(monitor)

                then("no metrics log should be inserted") {
                    latencyLogRepository.fetchLatestByMonitorId(monitor.id).shouldBeEmpty()
                }
            }

            `when`("a monitor's maintenance window is active and then becomes inactive") {
                val monitor = createIcmpMonitor(
                    monitorRepository,
                    packetCount = 3,
                    packetLossThreshold = 100,
                    uptimeCheckInterval = 1,
                )
                val window = createMaintenanceWindow(
                    dslContext,
                    name = "maintenance-${monitor.id}",
                    enabled = true,
                    monitors = listOf(MonitorID(MonitorType.ICMP, monitor.name)),
                )
                val pingExecutorMock = getMock(pingExecutor)
                every {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                } returns PingResult(
                    packetsSent = 3,
                    packetsReceived = 3,
                    packetLossPercentage = 0,
                    avgLatencyMs = 10,
                    rawOutput = "",
                    isOutputRecognized = true,
                )
                val upSubscriber = TestSubscriber<IcmpMonitorUpEvent>()
                eventDispatcher.subscribeToIcmpMonitorUpEvents { it.forwardToSubscriber(upSubscriber) }

                checkScheduler.initialize()

                // then("no ping runs while the window is active, but checks resume once it becomes inactive")
                // Not using a real "then" block here because mocks are resetted inside, so we can't test this sequence

                // While the window is active, the scheduled checks are skipped: no ping is executed
                delay(2000.milliseconds)
                verify(exactly = 0) { pingExecutorMock.execute(monitor.host, any(), any()) }
                upSubscriber.assertNoValues()

                // Deactivate the window -> the monitor is no longer under maintenance
                dslContext.update(MAINTENANCE_WINDOW)
                    .set(MAINTENANCE_WINDOW.ENABLED, false)
                    .where(MAINTENANCE_WINDOW.ID.eq(window.id))
                    .execute()

                // The checks run again and a ping is executed
                val upEvent = upSubscriber.awaitCount(1).values().first()
                upEvent.monitor.id shouldBe monitor.id
                verify(atLeast = 1) {
                    pingExecutorMock.execute(monitor.host, monitor.packetCount, monitor.timeoutSeconds)
                }
            }
        }
    }
}
