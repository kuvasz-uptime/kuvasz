package com.kuvaszuptime.kuvasz.services.check.push

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.handlers.DatabaseEventHandler
import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.PushHeartbeatLog.PUSH_HEARTBEAT_LOG
import com.kuvaszuptime.kuvasz.jooq.tables.PendingFailure.PENDING_FAILURE
import com.kuvaszuptime.kuvasz.jooq.tables.records.PendingFailureRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.models.events.PushMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.PushUptimeMonitorEvent
import com.kuvaszuptime.kuvasz.models.monitor.push.monitorId
import com.kuvaszuptime.kuvasz.repositories.PendingFailureRepository
import com.kuvaszuptime.kuvasz.repositories.PushHeartbeatLogRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.PushUptimeEventRepository
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.services.connectivity.ConnectivityChecker
import com.kuvaszuptime.kuvasz.services.maintenance.MaintenanceWindowService
import com.kuvaszuptime.kuvasz.testutils.forwardToSubscriber
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.inspectors.forAll
import io.kotest.inspectors.forOne
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.reactivex.rxjava3.subscribers.TestSubscriber
import org.jooq.DSLContext

@MicronautTest(startApplication = false)
class HeartbeatCheckerTest(
    dslContext: DSLContext,
    pushMonitorRepository: PushMonitorRepository,
    pushUptimeEventRepository: PushUptimeEventRepository,
    pendingFailureRepository: PendingFailureRepository,
    pushHeartbeatLogRepository: PushHeartbeatLogRepository,
    databaseEventHandler: DatabaseEventHandler,
) : DatabaseBehaviorSpec() {
    init {

        val dispatcher = EventDispatcher()
        val monitorRepoMock = mockk<PushMonitorRepository>()
        val uptimeEventRepoMock = mockk<PushUptimeEventRepository>()
        val mockDbEventHandler = mockk<DatabaseEventHandler>(relaxed = true)
        val mockPendingFailureRepo = mockk<PendingFailureRepository>()
        val mockHeartbeatLogRepo = mockk<PushHeartbeatLogRepository>(relaxed = true)
        val maintenanceWindowServiceMock = mockk<MaintenanceWindowService> {
            every { isUnderMaintenance(any(), any()) } returns false
        }
        val connectivityCheckerMock = mockk<ConnectivityChecker> {
            every { isCheckSuppressedFor(any()) } returns false
        }
        val heartbeatChecker = HeartbeatChecker(
            dslCtx = dslContext,
            eventDispatcher = dispatcher,
            pushMonitorRepository = monitorRepoMock,
            uptimeEventRepository = uptimeEventRepoMock,
            databaseEventHandler = mockDbEventHandler,
            pendingFailureRepository = mockPendingFailureRepo,
            heartbeatLogRepository = mockHeartbeatLogRepo,
            maintenanceWindowService = maintenanceWindowServiceMock,
            connectivityChecker = connectivityCheckerMock,
        )
        val checkerWithRealRepos = HeartbeatChecker(
            dslCtx = dslContext,
            eventDispatcher = dispatcher,
            pushMonitorRepository = pushMonitorRepository,
            uptimeEventRepository = pushUptimeEventRepository,
            databaseEventHandler = mockDbEventHandler,
            pendingFailureRepository = pendingFailureRepository,
            heartbeatLogRepository = pushHeartbeatLogRepository,
            maintenanceWindowService = maintenanceWindowServiceMock,
            connectivityChecker = connectivityCheckerMock,
        )

        // Persists the uptime events too, so a monitor that goes down really stays down for the next checks
        val checkerWithRealEventHandling = HeartbeatChecker(
            dslCtx = dslContext,
            eventDispatcher = dispatcher,
            pushMonitorRepository = pushMonitorRepository,
            uptimeEventRepository = pushUptimeEventRepository,
            databaseEventHandler = databaseEventHandler,
            pendingFailureRepository = pendingFailureRepository,
            heartbeatLogRepository = pushHeartbeatLogRepository,
            maintenanceWindowService = maintenanceWindowServiceMock,
            connectivityChecker = connectivityCheckerMock,
        )

        fun pendingFailureCountOf(monitorId: Long): Long? = dslContext
            .select(PENDING_FAILURE.FAILURE_COUNT)
            .from(PENDING_FAILURE)
            .where(PENDING_FAILURE.MONITOR_ID.eq(monitorId))
            .fetchOne(PENDING_FAILURE.FAILURE_COUNT)

        fun missedHeartbeatsOf(monitorId: Long) = dslContext
            .selectFrom(PUSH_HEARTBEAT_LOG)
            .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
            .fetch()
            .onEach { log -> log.type shouldBe PushHeartbeatType.MISSED }

        // Simulating the passing of time by moving the monitor's last heartbeat and its already recorded failures
        // backwards, since both of them are taken into account when the next countable heartbeat is calculated
        fun elapse(monitor: PushMonitorRecord, seconds: Long) {
            pushMonitorRepository.findById(monitor.id, null)?.lastHeartbeat?.let { lastHeartbeat ->
                pushMonitorRepository.updateLastHeartbeat(
                    clientSecret = monitor.clientSecret,
                    timestamp = lastHeartbeat.minusSeconds(seconds),
                )
            }
            dslContext.selectFrom(PENDING_FAILURE)
                .where(PENDING_FAILURE.MONITOR_ID.eq(monitor.id))
                .fetchOne()
                ?.let { pendingFailure ->
                    dslContext.update(PENDING_FAILURE)
                        .set(PENDING_FAILURE.UPDATED_AT, pendingFailure.updatedAt.minusSeconds(seconds))
                        .where(PENDING_FAILURE.MONITOR_ID.eq(monitor.id))
                        .execute()
                }
            dslContext.selectFrom(PUSH_HEARTBEAT_LOG)
                .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitor.id))
                .fetch()
                .forEach { log -> log.setCreatedAt(log.createdAt.minusSeconds(seconds)).store() }
        }

        given("the HeartbeatChecker logic") {

            `when`("the checker is called") {

                fun mockPendingFailure(monitorId: Long, failureCount: Long) {
                    every { mockPendingFailureRepo.createOrIncrement(monitorId, any()) } returns
                        PendingFailureRecord().apply {
                            this.monitorId = monitorId
                            this.failureCount = failureCount
                        }
                }

                val testSubscriber = TestSubscriber<PushUptimeMonitorEvent>()
                dispatcher.subscribeToPushMonitorEvents { it.forwardToSubscriber(testSubscriber) }
                val mockMonitorList = listOf(
                    PushMonitorRecord().apply {
                        id = 1
                        setName("monitor-1")
                        failureCountThreshold = 1
                        heartbeatHistoryEnabled = true
                    },
                    PushMonitorRecord().apply {
                        id = 2
                        setName("monitor-2")
                        failureCountThreshold = 1
                        heartbeatHistoryEnabled = false
                    },
                    PushMonitorRecord().apply {
                        id = 3
                        setName("monitor-3")
                        failureCountThreshold = 2
                        heartbeatHistoryEnabled = false
                    },
                    // Its missed heartbeat doesn't reach the threshold, but it's recorded anyway
                    PushMonitorRecord().apply {
                        id = 4
                        setName("monitor-4")
                        failureCountThreshold = 2
                        heartbeatHistoryEnabled = true
                    },
                )
                val mockUptimeEventRecord = PushUptimeEventRecord().apply { id = 12 }

                every { monitorRepoMock.fetchWithMissedHeartbeats(any()) } returns mockMonitorList

                every { uptimeEventRepoMock.getPreviousEventByMonitorId(1, any()) } returns mockUptimeEventRecord

                every { uptimeEventRepoMock.getPreviousEventByMonitorId(2, any()) } returns null

                every { uptimeEventRepoMock.getPreviousEventByMonitorId(3, any()) } returns mockUptimeEventRecord
                mockPendingFailure(3, 2)
                every { mockPendingFailureRepo.deleteByMonitorId(3, any()) } returns 1

                every { uptimeEventRepoMock.getPreviousEventByMonitorId(4, any()) } returns null
                mockPendingFailure(4, 1)

                heartbeatChecker.checkHeartbeats()

                then("it should dispatch a down event for every monitor that has a missed heartbeat") {

                    val events = testSubscriber.awaitCount(3).values()
                    events.forAll { event ->
                        event.shouldBeInstanceOf<PushMonitorDownEvent>()
                        event.error shouldBe Messages.missedHeartbeat()
                        event.isManual shouldBe false
                    }
                    events.forOne { firstEvent ->
                        firstEvent.monitor shouldBe mockMonitorList[0]
                        firstEvent.previousEvent shouldBe mockUptimeEventRecord
                    }

                    events.forOne { secondEvent ->
                        secondEvent.monitor shouldBe mockMonitorList[1]
                        secondEvent.previousEvent shouldBe null
                    }

                    events.forOne { thirdEvent ->
                        thirdEvent.monitor shouldBe mockMonitorList[2]
                        thirdEvent.previousEvent shouldBe mockUptimeEventRecord
                    }

                    verify(exactly = 3) {
                        // As a part of the transaction of the check
                        mockDbEventHandler.handleUptimeMonitorEvent(any<PushMonitorDownEvent>(), isNull(inverse = true))
                    }
                }

                then("it should record the missed heartbeats of the monitors with a heartbeat history only") {
                    verify(exactly = 1) {
                        mockHeartbeatLogRepo.insertMissedIfSilent(mockMonitorList[0], isNull(inverse = true))
                        mockHeartbeatLogRepo.insertMissedIfSilent(mockMonitorList[3], isNull(inverse = true))
                    }
                    verify(exactly = 2) { mockHeartbeatLogRepo.insertMissedIfSilent(any(), any()) }
                }
            }

            `when`("a monitor with a heartbeat history stays down") {
                val monitor = createPushMonitor(
                    pushMonitorRepository,
                    enabled = true,
                    heartbeatInterval = 10,
                    lastHeartbeat = getCurrentTimestamp().minusSeconds(11),
                    heartbeatHistoryEnabled = true,
                )

                then("it should record a single missed heartbeat for every interval without any heartbeat") {
                    // Simulating the scheduled checks that keep finding the monitor while it's down
                    repeat(3) { checkerWithRealRepos.checkHeartbeats() }
                    missedHeartbeatsOf(monitor.id) shouldHaveSize 1

                    elapse(monitor, 9)
                    repeat(3) { checkerWithRealRepos.checkHeartbeats() }
                    missedHeartbeatsOf(monitor.id) shouldHaveSize 1

                    elapse(monitor, 1)
                    repeat(3) { checkerWithRealRepos.checkHeartbeats() }
                    missedHeartbeatsOf(monitor.id) shouldHaveSize 2
                }
            }

            `when`("a monitor with a heartbeat history and a failure count threshold misses its heartbeats") {
                val monitor = createPushMonitor(
                    pushMonitorRepository,
                    enabled = true,
                    heartbeatInterval = 10,
                    failureCountThreshold = 3,
                    lastHeartbeat = getCurrentTimestamp().minusSeconds(11),
                    heartbeatHistoryEnabled = true,
                )

                // Simulating the scheduled checks that are running way more frequently than the heartbeat interval
                fun simulateChecksOfWindow() = repeat(3) { checkerWithRealEventHandling.checkHeartbeats() }

                then("it should record every counted missed heartbeat once, then one for every interval while down") {
                    simulateChecksOfWindow()
                    pendingFailureCountOf(monitor.id) shouldBe 1L
                    missedHeartbeatsOf(monitor.id) shouldHaveSize 1

                    elapse(monitor, 10)
                    simulateChecksOfWindow()
                    pendingFailureCountOf(monitor.id) shouldBe 2L
                    missedHeartbeatsOf(monitor.id) shouldHaveSize 2

                    elapse(monitor, 10)
                    simulateChecksOfWindow()
                    pendingFailureCountOf(monitor.id).shouldBeNull()
                    pushUptimeEventRepository.fetchByMonitorId(monitor.id).single().status shouldBe UptimeStatus.DOWN
                    missedHeartbeatsOf(monitor.id) shouldHaveSize 3

                    // Down: the monitor is found by every check from now on, but only a whole interval adds a row
                    elapse(monitor, 9)
                    simulateChecksOfWindow()
                    missedHeartbeatsOf(monitor.id) shouldHaveSize 3

                    elapse(monitor, 1)
                    simulateChecksOfWindow()
                    missedHeartbeatsOf(monitor.id) shouldHaveSize 4
                }
            }

            `when`("a monitor without a heartbeat history misses its heartbeat") {
                val monitor = createPushMonitor(
                    pushMonitorRepository,
                    enabled = true,
                    heartbeatInterval = 10,
                    lastHeartbeat = getCurrentTimestamp().minusSeconds(11),
                )

                then("it should not record anything") {
                    checkerWithRealRepos.checkHeartbeats()

                    missedHeartbeatsOf(monitor.id).shouldBeEmpty()
                }
            }

            `when`("a monitor with a failure count threshold misses its heartbeats") {
                val testSubscriber = TestSubscriber<PushUptimeMonitorEvent>()
                dispatcher.subscribeToPushMonitorEvents { it.forwardToSubscriber(testSubscriber) }

                val monitor = createPushMonitor(
                    pushMonitorRepository,
                    enabled = true,
                    heartbeatInterval = 3,
                    failureCountThreshold = 3,
                    lastHeartbeat = getCurrentTimestamp().minusSeconds(4),
                )

                // Simulating the scheduled checks that are running way more frequently than the heartbeat interval
                fun simulateChecksOfWindow() = repeat(3) { checkerWithRealRepos.checkHeartbeats() }

                then("it should count every missed heartbeat only once and go down after the threshold") {
                    simulateChecksOfWindow()
                    pendingFailureCountOf(monitor.id) shouldBe 1L
                    testSubscriber.values().shouldBeEmpty()

                    elapse(monitor, 4)
                    simulateChecksOfWindow()
                    pendingFailureCountOf(monitor.id) shouldBe 2L
                    testSubscriber.values().shouldBeEmpty()

                    elapse(monitor, 4)
                    checkerWithRealRepos.checkHeartbeats()

                    val events = testSubscriber.awaitCount(1).values()
                    events.single().shouldBeInstanceOf<PushMonitorDownEvent>().monitor.id shouldBe monitor.id
                    pendingFailureCountOf(monitor.id).shouldBeNull()
                }
            }

            `when`("a monitor with a failure count threshold has a long overdue heartbeat") {
                val testSubscriber = TestSubscriber<PushUptimeMonitorEvent>()
                dispatcher.subscribeToPushMonitorEvents { it.forwardToSubscriber(testSubscriber) }

                // The state Kuvasz is in after a maintenance window of the monitor, or after a restart of its own:
                // every heartbeat deadline that is derived from the last heartbeat is already behind us
                val monitor = createPushMonitor(
                    pushMonitorRepository,
                    enabled = true,
                    heartbeatInterval = 3,
                    failureCountThreshold = 3,
                    lastHeartbeat = getCurrentTimestamp().minusSeconds(60),
                )

                then("it should not burn through its threshold, but count a single failure only") {
                    repeat(5) { checkerWithRealRepos.checkHeartbeats() }

                    pendingFailureCountOf(monitor.id) shouldBe 1L
                    testSubscriber.values().shouldBeEmpty()

                    // The next missed heartbeat is only countable a whole heartbeat interval later
                    elapse(monitor, 4)
                    repeat(5) { checkerWithRealRepos.checkHeartbeats() }

                    pendingFailureCountOf(monitor.id) shouldBe 2L
                    testSubscriber.values().shouldBeEmpty()
                }
            }

            `when`("one of the monitors with a missed heartbeat is under maintenance") {
                val testSubscriber = TestSubscriber<PushUptimeMonitorEvent>()
                dispatcher.subscribeToPushMonitorEvents { it.forwardToSubscriber(testSubscriber) }

                // Categorized on purpose: the checker has to hand the monitor's own category to the lookup, since a
                // window may cover it through that instead of listing it explicitly
                val maintainedMonitor = PushMonitorRecord().apply {
                    id = 10
                    setName("maintained")
                    // `WithCategory` exposes it as a val, so the record's own setter is the way in
                    setCategory("Payments")
                    failureCountThreshold = 1
                    heartbeatHistoryEnabled = true
                }
                val normalMonitor = PushMonitorRecord().apply {
                    id = 11
                    setName("normal")
                    failureCountThreshold = 1
                    heartbeatHistoryEnabled = true
                }
                every { monitorRepoMock.fetchWithMissedHeartbeats(any()) } returns listOf(
                    maintainedMonitor,
                    normalMonitor
                )
                every { uptimeEventRepoMock.getPreviousEventByMonitorId(any(), any()) } returns null
                every {
                    maintenanceWindowServiceMock.isUnderMaintenance(maintainedMonitor.monitorId(), "Payments")
                } returns true

                heartbeatChecker.checkHeartbeats()

                then("it should skip the maintained monitor and only dispatch a down event for the other one") {
                    val events = testSubscriber.awaitCount(1).values()
                    events.size shouldBe 1
                    events.single().monitor shouldBe normalMonitor
                    verify(exactly = 0) {
                        mockDbEventHandler.handleUptimeMonitorEvent(
                            match<PushMonitorDownEvent> { it.monitor == maintainedMonitor },
                            any(),
                        )
                        mockHeartbeatLogRepo.insertMissedIfSilent(maintainedMonitor, any())
                    }
                    verify(exactly = 1) { mockHeartbeatLogRepo.insertMissedIfSilent(normalMonitor, any()) }
                }
            }

            `when`("Kuvasz has no outbound connectivity while a heartbeat is missed") {
                val testSubscriber = TestSubscriber<PushUptimeMonitorEvent>()
                dispatcher.subscribeToPushMonitorEvents { it.forwardToSubscriber(testSubscriber) }

                val suppressedMonitor = PushMonitorRecord().apply {
                    id = 20
                    setName("suppressed")
                    failureCountThreshold = 1
                    heartbeatHistoryEnabled = true
                }
                // A monitor that opted out of the connectivity check, e.g. because its client is on the LAN
                val optedOutMonitor = PushMonitorRecord().apply {
                    id = 21
                    setName("opted-out")
                    failureCountThreshold = 1
                    ignoreConnectivityCheck = true
                    heartbeatHistoryEnabled = true
                }
                every { monitorRepoMock.fetchWithMissedHeartbeats(any()) } returns listOf(
                    suppressedMonitor,
                    optedOutMonitor,
                )
                every { uptimeEventRepoMock.getPreviousEventByMonitorId(any(), any()) } returns null
                every { connectivityCheckerMock.isCheckSuppressedFor(suppressedMonitor) } returns true
                every { connectivityCheckerMock.isCheckSuppressedFor(optedOutMonitor) } returns false

                heartbeatChecker.checkHeartbeats()

                then("only the monitor that opted out of the connectivity check is marked as down") {
                    val events = testSubscriber.awaitCount(1).values()
                    events.size shouldBe 1
                    events.single().monitor shouldBe optedOutMonitor
                    verify(exactly = 0) {
                        mockDbEventHandler.handleUptimeMonitorEvent(
                            match<PushMonitorDownEvent> { it.monitor == suppressedMonitor },
                            any(),
                        )
                        mockHeartbeatLogRepo.insertMissedIfSilent(suppressedMonitor, any())
                    }
                    verify(exactly = 1) { mockHeartbeatLogRepo.insertMissedIfSilent(optedOutMonitor, any()) }
                }
            }
        }
    }
}
