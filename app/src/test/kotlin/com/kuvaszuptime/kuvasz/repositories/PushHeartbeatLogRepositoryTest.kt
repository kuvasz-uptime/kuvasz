package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.tables.PushHeartbeatLog.PUSH_HEARTBEAT_LOG
import com.kuvaszuptime.kuvasz.mocks.createPushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.models.pagination.ListDefaults
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.testutils.SqlRecorder
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest

@MicronautTest(startApplication = false)
class PushHeartbeatLogRepositoryTest(
    pushMonitorRepository: PushMonitorRepository,
    pushHeartbeatLogRepository: PushHeartbeatLogRepository,
) : DatabaseBehaviorSpec() {
    init {

        fun logsOf(monitorId: Long) = dslContext
            .selectFrom(PUSH_HEARTBEAT_LOG)
            .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
            .orderBy(PUSH_HEARTBEAT_LOG.CREATED_AT)
            .fetch()

        given("the insertMissedIfSilent() method") {

            `when`("nothing was recorded for the monitor yet") {
                val monitor = createPushMonitor(pushMonitorRepository, heartbeatInterval = 60)

                val inserted = pushHeartbeatLogRepository.insertMissedIfSilent(monitor)

                then("it should record a missed heartbeat without an error") {
                    inserted shouldBe true
                    val log = logsOf(monitor.id).single()
                    log.type shouldBe PushHeartbeatType.MISSED
                    log.error.shouldBeNull()
                }
            }

            `when`("something was recorded for the monitor within its heartbeat interval") {
                val monitor = createPushMonitor(pushMonitorRepository, heartbeatInterval = 60)
                createPushHeartbeatLogRecord(
                    dslContext,
                    monitor.id,
                    type = PushHeartbeatType.FAILURE,
                    createdAt = getCurrentTimestamp().minusSeconds(59),
                )

                val inserted = pushHeartbeatLogRepository.insertMissedIfSilent(monitor)

                then("it should not record anything") {
                    inserted shouldBe false
                    logsOf(monitor.id) shouldHaveSize 1
                }
            }

            `when`("a missed heartbeat was already recorded for the monitor within its heartbeat interval") {
                val monitor = createPushMonitor(pushMonitorRepository, heartbeatInterval = 60)
                createPushHeartbeatLogRecord(
                    dslContext,
                    monitor.id,
                    type = PushHeartbeatType.MISSED,
                    createdAt = getCurrentTimestamp().minusSeconds(30),
                )

                val inserted = pushHeartbeatLogRepository.insertMissedIfSilent(monitor)

                then("it should not record another one") {
                    inserted shouldBe false
                    logsOf(monitor.id) shouldHaveSize 1
                }
            }

            `when`("the monitor was only paused and resumed within its heartbeat interval") {
                val monitor = createPushMonitor(pushMonitorRepository, heartbeatInterval = 60)
                val markers = listOf(PushHeartbeatType.PAUSED to 50L, PushHeartbeatType.RESUMED to 10L)
                markers.forEach { (type, secondsAgo) ->
                    createPushHeartbeatLogRecord(
                        dslContext,
                        monitor.id,
                        type = type,
                        createdAt = getCurrentTimestamp().minusSeconds(secondsAgo),
                    )
                }

                val inserted = pushHeartbeatLogRepository.insertMissedIfSilent(monitor)

                then("it should record a missed heartbeat, as a pause or a resume is not a sign of the monitor") {
                    inserted shouldBe true
                    logsOf(monitor.id).map { it.type } shouldBe listOf(
                        PushHeartbeatType.PAUSED,
                        PushHeartbeatType.RESUMED,
                        PushHeartbeatType.MISSED,
                    )
                }
            }

            `when`("the last record of the monitor is exactly one heartbeat interval old") {
                val monitor = createPushMonitor(pushMonitorRepository, heartbeatInterval = 60)
                createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = getCurrentTimestamp().minusSeconds(60))

                val inserted = pushHeartbeatLogRepository.insertMissedIfSilent(monitor)

                then("it should record a missed heartbeat") {
                    inserted shouldBe true
                    logsOf(monitor.id).map { it.type } shouldBe
                        listOf(PushHeartbeatType.HEARTBEAT, PushHeartbeatType.MISSED)
                }
            }

            `when`("only another monitor has a recent record") {
                val monitor = createPushMonitor(pushMonitorRepository, heartbeatInterval = 60)
                val otherMonitor = createPushMonitor(pushMonitorRepository, heartbeatInterval = 60)
                createPushHeartbeatLogRecord(dslContext, otherMonitor.id)

                val inserted = pushHeartbeatLogRepository.insertMissedIfSilent(monitor)

                then("it should record a missed heartbeat for the monitor") {
                    inserted shouldBe true
                    logsOf(monitor.id) shouldHaveSize 1
                }
            }
        }

        given("the getLogsPage() method") {

            fun fetchPage(
                recorder: SqlRecorder,
                monitorId: Long,
                page: Int,
                size: Int,
                type: PushHeartbeatType? = null,
            ) = PushHeartbeatLogRepository(recorder.dsl).getLogsPage(
                monitorId = monitorId,
                from = getCurrentTimestamp().minusDays(1),
                to = null,
                type = type,
                sorting = ListDefaults.HEARTBEAT_SORTING,
                pageRequest = PageRequest(page, size),
            )

            `when`("the page is full, while there are heartbeats of other monitors, periods and types too") {
                val monitor = createPushMonitor(pushMonitorRepository)
                val otherMonitor = createPushMonitor(pushMonitorRepository)
                repeat(3) { createPushHeartbeatLogRecord(dslContext, monitor.id, type = PushHeartbeatType.FAILURE) }
                createPushHeartbeatLogRecord(dslContext, monitor.id, type = PushHeartbeatType.HEARTBEAT)
                createPushHeartbeatLogRecord(
                    dslContext,
                    monitor.id,
                    type = PushHeartbeatType.FAILURE,
                    createdAt = getCurrentTimestamp().minusDays(2),
                )
                createPushHeartbeatLogRecord(dslContext, otherMonitor.id, type = PushHeartbeatType.FAILURE)

                val recorder = SqlRecorder(dslContext)
                val page = fetchPage(recorder, monitor.id, page = 1, size = 2, type = PushHeartbeatType.FAILURE)

                then("it should count only the heartbeats that match every filter of the page") {
                    page.result shouldHaveSize 2
                    page.totalCount shouldBe 3
                    page.totalPages shouldBe 2
                    recorder.countStatements shouldHaveSize 1
                }
            }

            `when`("the page is not full") {
                val monitor = createPushMonitor(pushMonitorRepository)
                repeat(3) { createPushHeartbeatLogRecord(dslContext, monitor.id) }

                val recorder = SqlRecorder(dslContext)
                val page = fetchPage(recorder, monitor.id, page = 1, size = 5)

                then("it should tell the total from the page itself, without counting") {
                    page.totalCount shouldBe 3
                    recorder.countStatements.shouldBeEmpty()
                }
            }

            `when`("the page is after the last one") {
                val monitor = createPushMonitor(pushMonitorRepository)
                repeat(3) { createPushHeartbeatLogRecord(dslContext, monitor.id) }

                val recorder = SqlRecorder(dslContext)
                val page = fetchPage(recorder, monitor.id, page = 3, size = 2)

                then("it should count the heartbeats, since an empty page can't tell") {
                    page.result.shouldBeEmpty()
                    page.totalCount shouldBe 3
                    recorder.countStatements shouldHaveSize 1
                }
            }
        }

        given("the deleteAllByMonitorId() method") {

            `when`("there are records of more monitors") {
                val monitor = createPushMonitor(pushMonitorRepository)
                val otherMonitor = createPushMonitor(pushMonitorRepository)
                createPushHeartbeatLogRecord(dslContext, monitor.id)
                createPushHeartbeatLogRecord(dslContext, monitor.id, type = PushHeartbeatType.MISSED)
                createPushHeartbeatLogRecord(dslContext, otherMonitor.id)

                val deleted = pushHeartbeatLogRepository.deleteAllByMonitorId(monitor.id)

                then("it should delete the records of the given monitor only") {
                    deleted shouldBe 2
                    logsOf(monitor.id).shouldBeEmpty()
                    logsOf(otherMonitor.id) shouldHaveSize 1
                }
            }
        }
    }
}
