package com.kuvaszuptime.kuvasz.services

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.models.monitor.http.monitorId
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.services.check.UptimeCheckLockRegistry
import com.kuvaszuptime.kuvasz.services.check.http.HttpCheckScheduler
import com.kuvaszuptime.kuvasz.services.check.http.HttpUptimeChecker
import com.kuvaszuptime.kuvasz.services.check.ssl.SSLChecker
import com.kuvaszuptime.kuvasz.services.connectivity.ConnectivityChecker
import com.kuvaszuptime.kuvasz.services.maintenance.MaintenanceWindowService
import com.kuvaszuptime.kuvasz.testutils.ENABLED_CONNECTIVITY_CHECK
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.test.TestCase
import io.kotest.engine.test.TestResult
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.micronaut.scheduling.TaskScheduler
import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.kotest5.MicronautKotest5Extension.getMock
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withTimeout
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

@MicronautTest(startApplication = false, environments = [ENABLED_CONNECTIVITY_CHECK])
class HttpCheckSchedulerTest(
    private val checkScheduler: HttpCheckScheduler,
    private val monitorRepository: HttpMonitorRepository,
    private val uptimeChecker: HttpUptimeChecker,
    private val uptimeCheckLockRegistry: UptimeCheckLockRegistry,
    private val maintenanceWindowService: MaintenanceWindowService,
    private val sslChecker: SSLChecker,
    private val connectivityChecker: ConnectivityChecker,
    private val dispatcher: CoroutineDispatcher,
) : DatabaseBehaviorSpec() {
    init {
        given("the CheckScheduler service") {
            `when`("there is an enabled monitor in the database and initialize has been called") {
                val monitor = createHttpMonitor(monitorRepository)

                checkScheduler.initialize()

                then("it should schedule the check for it") {
                    with(checkScheduler.getScheduledUptimeChecks()[monitor.id].shouldNotBeNull()) {
                        isCancelled.shouldBeFalse()
                        isDone.shouldBeFalse()
                    }
                    with(checkScheduler.getScheduledSSLChecks()[monitor.id].shouldNotBeNull()) {
                        isCancelled.shouldBeFalse()
                        isDone.shouldBeFalse()
                    }
                }
            }

            `when`("there is an enabled but unschedulable monitor in the database and initialize has been called") {
                createHttpMonitor(monitorRepository, uptimeCheckInterval = 0)

                checkScheduler.initialize()

                then("it should not schedule the check for it") {
                    checkScheduler.getScheduledUptimeChecks().shouldBeEmpty()
                    checkScheduler.getScheduledSSLChecks().shouldBeEmpty()
                }
            }

            `when`("there is a disabled monitor in the database and initialize has been called") {
                createHttpMonitor(monitorRepository, enabled = false)

                checkScheduler.initialize()

                then("it should not schedule the check for it") {
                    checkScheduler.getScheduledUptimeChecks().shouldBeEmpty()
                    checkScheduler.getScheduledSSLChecks().shouldBeEmpty()
                }
            }

            `when`(
                "there is an enabled monitor in the database with disabled SSL checks" +
                    " and initialize has been called"
            ) {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = false)

                checkScheduler.initialize()

                then("it should schedule only the uptime check for it") {
                    checkScheduler.getScheduledUptimeChecks()[monitor.id].shouldNotBeNull()
                    checkScheduler.getScheduledSSLChecks().shouldBeEmpty()
                }
            }

            `when`("an uptime check is executed") {
                val monitor = createHttpMonitor(monitorRepository, uptimeCheckInterval = 1)
                val uptimeCheckerMock = getMock(uptimeChecker)
                coEvery { uptimeCheckerMock.check(monitor, any(), any(), any(), any()) } just Runs
                val lockRegistryMock = getMock(uptimeCheckLockRegistry)
                coEvery { lockRegistryMock.tryAcquire(monitor.id) } returns true
                coEvery { lockRegistryMock.release(monitor.id) } just Runs

                checkScheduler.initialize()
                eventually(5.seconds) { coVerify(atLeast = 1) { lockRegistryMock.release(monitor.id) } }

                then("it should delegate the check to the HTTP uptime checker") {
                    coVerifyOrder {
                        lockRegistryMock.tryAcquire(monitor.id)
                        uptimeCheckerMock.check(monitor, any(), any(), any(), any())
                        lockRegistryMock.release(monitor.id)
                    }
                }
            }

            `when`("an SSL check is executed while Kuvasz has no outbound connectivity") {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = true)
                val sslCheckerMock = getMock(sslChecker)
                val connectivityCheckerMock = getMock(connectivityChecker)
                every { connectivityCheckerMock.isCheckSuppressedFor(monitor) } returns true

                checkScheduler.runSSLCheck(monitor)

                then("it should postpone the check by ~30 minutes instead of skipping it") {
                    verify(inverse = true) { sslCheckerMock.check(any()) }
                    with(checkScheduler.getScheduledSSLChecks()[monitor.id].shouldNotBeNull()) {
                        // 30 minutes = 1800 seconds, allowing a small margin for scheduling overhead
                        getDelay(TimeUnit.SECONDS) shouldBeInRange 1790L..1800L
                    }
                }
            }

            `when`("an SSL check is executed while the monitor is not under maintenance") {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = true)
                val sslCheckerMock = getMock(sslChecker)
                every { sslCheckerMock.check(monitor) } just Runs
                val maintenanceServiceMock = getMock(maintenanceWindowService)
                every { maintenanceServiceMock.isUnderMaintenance(monitor.monitorId(), any()) } returns false

                checkScheduler.runSSLCheck(monitor)

                then("it should run the SSL check without re-scheduling it") {
                    verify(exactly = 1) { sslCheckerMock.check(monitor) }
                    checkScheduler.getScheduledSSLChecks().shouldNotContainKey(monitor.id)
                }
            }

            `when`("an SSL check is executed while the monitor is under maintenance") {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = true, category = "Payments")
                val sslCheckerMock = getMock(sslChecker)
                val maintenanceServiceMock = getMock(maintenanceWindowService)
                every { maintenanceServiceMock.isUnderMaintenance(monitor.monitorId(), "Payments") } returns true

                checkScheduler.runSSLCheck(monitor)

                then("it should skip the check and re-schedule it with a ~30 minutes initial delay") {
                    verify(exactly = 1) { maintenanceServiceMock.isUnderMaintenance(monitor.monitorId(), "Payments") }
                    verify(inverse = true) { sslCheckerMock.check(any()) }
                    with(checkScheduler.getScheduledSSLChecks()[monitor.id].shouldNotBeNull()) {
                        // 30 minutes = 1800 seconds, allowing a small margin for scheduling overhead
                        getDelay(TimeUnit.SECONDS) shouldBeInRange 1790L..1800L
                    }
                }
            }

            `when`("an SSL check throws an unexpected exception") {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = true)
                val sslCheckerMock = getMock(sslChecker)
                every { sslCheckerMock.check(monitor) } throws RuntimeException("bad")
                val maintenanceServiceMock = getMock(maintenanceWindowService)
                every { maintenanceServiceMock.isUnderMaintenance(monitor.monitorId(), any()) } returns false

                val thrown = runCatching { checkScheduler.runSSLCheck(monitor) }.exceptionOrNull()

                then("it should be swallowed") {
                    thrown.shouldBeNull()
                    verify(exactly = 1) { sslCheckerMock.check(monitor) }
                }
            }

            `when`("a scheduled SSL check is due, but its target is slow") {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = true)
                // The initial delay of an SSL check is at least a minute, so the scheduled task is started by hand
                val taskScheduler = mockk<TaskScheduler>()
                val sslCheckTask = slot<Runnable>()
                every { taskScheduler.scheduleWithFixedDelay(any(), any(), any()) } returns mockk(relaxed = true)
                every {
                    taskScheduler.scheduleWithFixedDelay(any(), Duration.ofDays(1), capture(sslCheckTask))
                } returns mockk(relaxed = true)
                val checkStarted = CompletableDeferred<Boolean>()
                val targetAnswered = CountDownLatch(1)
                val checkFinished = CountDownLatch(1)
                every { getMock(sslChecker).check(monitor) } answers {
                    checkStarted.complete(Thread.currentThread().isVirtual)
                    targetAnswered.await(5, TimeUnit.SECONDS)
                    checkFinished.countDown()
                }
                HttpCheckScheduler(
                    taskScheduler = taskScheduler,
                    monitorRepository = monitorRepository,
                    uptimeChecker = uptimeChecker,
                    sslChecker = sslChecker,
                    dispatcher = dispatcher,
                    lockRegistry = uptimeCheckLockRegistry,
                    maintenanceWindowService = maintenanceWindowService,
                    connectivityChecker = connectivityChecker,
                ).createChecksForMonitor(monitor)

                sslCheckTask.captured.run()
                val wasStillRunning = checkFinished.count == 1L
                // The mocks are reset before the assertions, so the check has to finish before them
                val isOnVirtualThread = withTimeout(5.seconds) { checkStarted.await() }
                targetAnswered.countDown()
                val isFinished = checkFinished.await(5, TimeUnit.SECONDS)

                then("it should not hold up the thread of the task scheduler") {
                    wasStillRunning.shouldBeTrue()
                    isOnVirtualThread.shouldBeTrue()
                    isFinished.shouldBeTrue()
                }
            }

            `when`("a re-scheduled SSL check runs after the maintenance is over") {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = true)
                val sslCheckerMock = getMock(sslChecker)
                every { sslCheckerMock.check(monitor) } just Runs
                val maintenanceServiceMock = getMock(maintenanceWindowService)
                // The check is due while under maintenance, so it gets re-scheduled first
                every { maintenanceServiceMock.isUnderMaintenance(monitor.monitorId(), any()) } returns true
                checkScheduler.runSSLCheck(monitor)
                // By the time the re-scheduled check fires, the maintenance is over
                every { maintenanceServiceMock.isUnderMaintenance(monitor.monitorId(), any()) } returns false

                checkScheduler.runSSLCheck(monitor)

                then("it should run the SSL check") {
                    verify(exactly = 1) { sslCheckerMock.check(monitor) }
                }
            }

            `when`("the checks of a monitor with a re-scheduled SSL check are removed") {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = true)
                val maintenanceServiceMock = getMock(maintenanceWindowService)
                every { maintenanceServiceMock.isUnderMaintenance(monitor.monitorId(), any()) } returns true
                checkScheduler.runSSLCheck(monitor)
                checkScheduler.getScheduledSSLChecks().shouldContainKey(monitor.id)

                checkScheduler.removeChecksOfMonitor(monitor)

                then("the re-scheduled SSL check should be cancelled and removed") {
                    checkScheduler.getScheduledSSLChecks().shouldNotContainKey(monitor.id)
                }
            }

            `when`("the SSL check of a monitor gets turned off by an update") {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = true)
                checkScheduler.createChecksForMonitor(monitor)
                val sslCheckBefore = checkScheduler.getScheduledSSLChecks()[monitor.id].shouldNotBeNull()

                checkScheduler.createChecksForMonitor(monitor.also { it.sslCheckEnabled = false })

                then("the previously scheduled SSL check should be cancelled and removed") {
                    sslCheckBefore.isCancelled.shouldBeTrue()
                    checkScheduler.getScheduledSSLChecks().shouldNotContainKey(monitor.id)
                    // The uptime check of the monitor has to stay in place
                    checkScheduler.getScheduledUptimeChecks().shouldContainKey(monitor.id)
                }
            }

            `when`("the getNextCheck() method is called, but no check is scheduled for the given monitor") {
                val monitor = createHttpMonitor(monitorRepository, uptimeCheckInterval = 10, sslCheckEnabled = true)
                checkScheduler.initialize()

                then("it should return null") {
                    checkScheduler.getNextCheck(monitor.id + 100).shouldBeNull()
                    checkScheduler.getNextSSLCheck(monitor.id + 100).shouldBeNull()
                }
            }

            `when`("the getNextCheck() method is called, and there are scheduled checks for the monitor") {
                val monitor = createHttpMonitor(monitorRepository, uptimeCheckInterval = 100, sslCheckEnabled = true)
                checkScheduler.initialize()

                then("it should return them correctly") {
                    val nextUptimeCheck =
                        checkScheduler.getNextCheck(monitor.id).shouldNotBeNull().toEpochSecond()
                    val nextSSLCheck =
                        checkScheduler.getNextSSLCheck(monitor.id).shouldNotBeNull().toEpochSecond()
                    val expectedNextUptimeCheck = checkScheduler
                        .getScheduledUptimeChecks()[monitor.id]
                        .shouldNotBeNull()
                        .getDelay(TimeUnit.SECONDS)
                        .let { Instant.now().epochSecond + it }
                    val expectedNextSSLCheck = checkScheduler
                        .getScheduledSSLChecks()[monitor.id]
                        .shouldNotBeNull()
                        .getDelay(TimeUnit.SECONDS)
                        .let { Instant.now().epochSecond + it }

                    nextUptimeCheck shouldBeInRange expectedNextUptimeCheck - 1..expectedNextUptimeCheck + 1
                    nextSSLCheck shouldBeInRange expectedNextSSLCheck - 1..expectedNextSSLCheck + 1
                }
            }

        }
    }

    override suspend fun afterTest(testCase: TestCase, result: TestResult) {
        checkScheduler.removeAllChecks()
        super.afterTest(testCase, result)
    }

    @MockBean(HttpUptimeChecker::class)
    fun uptimeCheckerMock(): HttpUptimeChecker = mockk()

    @MockBean(UptimeCheckLockRegistry::class)
    fun uptimeCheckLockRegistryMock(): UptimeCheckLockRegistry = mockk()

    @MockBean(MaintenanceWindowService::class)
    fun maintenanceWindowServiceMock(): MaintenanceWindowService = mockk {
        every { isUnderMaintenance(any(), any()) } returns false
    }

    @MockBean(ConnectivityChecker::class)
    fun connectivityCheckerMock(): ConnectivityChecker = mockk(relaxed = true) {
        every { isCheckSuppressedFor(any()) } returns false
    }

    @MockBean(SSLChecker::class)
    fun sslCheckerMock(): SSLChecker = mockk()
}

/**
 * [HttpCheckScheduler.close] permanently shuts down the scheduler it is called on, so it gets a dedicated spec with
 * its own application context, instead of leaving a closed instance behind for the rest of the test cases.
 */
@MicronautTest(startApplication = false)
class HttpCheckSchedulerCloseTest(
    private val checkScheduler: HttpCheckScheduler,
    private val monitorRepository: HttpMonitorRepository,
    private val uptimeChecker: HttpUptimeChecker,
    private val uptimeCheckLockRegistry: UptimeCheckLockRegistry,
) : DatabaseBehaviorSpec() {
    init {
        given("a CheckScheduler service with scheduled uptime and SSL checks") {
            `when`("it is closed while an uptime check is still running") {
                val monitor = createHttpMonitor(monitorRepository, sslCheckEnabled = true, uptimeCheckInterval = 1)
                val checkStarted = CompletableDeferred<Unit>()
                val checkFinished = CompletableDeferred<Unit>()
                val lockReleased = CountDownLatch(1)
                val uptimeCheckerMock = getMock(uptimeChecker)
                coEvery { uptimeCheckerMock.check(monitor, any(), any(), any(), captureLambda()) } coAnswers {
                    checkStarted.complete(Unit)
                    checkFinished.await()
                    lambda<(HttpMonitorRecord) -> Unit>().captured.invoke(monitor)
                }
                val lockRegistryMock = getMock(uptimeCheckLockRegistry)
                every { lockRegistryMock.tryAcquire(monitor.id) } returns true
                every { lockRegistryMock.release(monitor.id) } answers { lockReleased.countDown() }
                // The running check finishes while the registry is being drained
                every { lockRegistryMock.drain(any()) } answers {
                    checkFinished.complete(Unit)
                    lockReleased.await(5, TimeUnit.SECONDS)
                }
                checkScheduler.initialize()
                val uptimeCheck = checkScheduler.getScheduledUptimeChecks()[monitor.id].shouldNotBeNull()
                val sslCheck = checkScheduler.getScheduledSSLChecks()[monitor.id].shouldNotBeNull()
                withTimeout(5.seconds) { checkStarted.await() }

                checkScheduler.close()

                then("it should cancel the scheduled SSL checks beside the uptime ones") {
                    uptimeCheck.isCancelled.shouldBeTrue()
                    sslCheck.isCancelled.shouldBeTrue()
                }

                then("it should drain the running checks, without re-scheduling the ones that finish meanwhile") {
                    verifyOrder {
                        lockRegistryMock.drain(any())
                        lockRegistryMock.release(monitor.id)
                    }
                    checkScheduler.getScheduledUptimeChecks()[monitor.id] shouldBeSameInstanceAs uptimeCheck
                }
            }
        }
    }

    @MockBean(HttpUptimeChecker::class)
    fun uptimeCheckerMock(): HttpUptimeChecker = mockk()

    @MockBean(UptimeCheckLockRegistry::class)
    fun uptimeCheckLockRegistryMock(): UptimeCheckLockRegistry = mockk()

    @MockBean(MaintenanceWindowService::class)
    fun maintenanceWindowServiceMock(): MaintenanceWindowService = mockk {
        every { isUnderMaintenance(any(), any()) } returns false
    }

    @MockBean(SSLChecker::class)
    fun sslCheckerMock(): SSLChecker = mockk()
}
