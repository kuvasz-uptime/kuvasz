package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.tables.PushHeartbeatLog.PUSH_HEARTBEAT_LOG
import com.kuvaszuptime.kuvasz.mocks.createPushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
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
