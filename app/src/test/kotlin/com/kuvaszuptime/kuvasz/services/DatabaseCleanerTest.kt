package com.kuvaszuptime.kuvasz.services

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.Tables.HTTP_LATENCY_LOG
import com.kuvaszuptime.kuvasz.jooq.Tables.PUSH_HEARTBEAT_LOG
import com.kuvaszuptime.kuvasz.jooq.enums.IntegrationThreadSubject
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpLatencyLogRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.IntegrationThreadRecord
import com.kuvaszuptime.kuvasz.mocks.createDnsMetricsLogRecord
import com.kuvaszuptime.kuvasz.mocks.createDnsMonitor
import com.kuvaszuptime.kuvasz.mocks.createDnsUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createIcmpMetricsLogRecord
import com.kuvaszuptime.kuvasz.mocks.createIcmpMonitor
import com.kuvaszuptime.kuvasz.mocks.createIcmpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.mocks.createPushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createPushUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createSSLEventRecord
import com.kuvaszuptime.kuvasz.mocks.createTcpMetricsLogRecord
import com.kuvaszuptime.kuvasz.mocks.createTcpMonitor
import com.kuvaszuptime.kuvasz.mocks.createTcpUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationType
import com.kuvaszuptime.kuvasz.repositories.DnsMetricsLogRepository
import com.kuvaszuptime.kuvasz.repositories.DnsMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.DnsUptimeEventRepository
import com.kuvaszuptime.kuvasz.repositories.HttpLatencyLogRepository
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.HttpUptimeEventRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpMetricsLogRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.IcmpUptimeEventRepository
import com.kuvaszuptime.kuvasz.repositories.IntegrationThreadRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.PushUptimeEventRepository
import com.kuvaszuptime.kuvasz.repositories.SSLEventRepository
import com.kuvaszuptime.kuvasz.repositories.TcpMetricsLogRepository
import com.kuvaszuptime.kuvasz.repositories.TcpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.TcpUptimeEventRepository
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micronaut.context.annotation.Property
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import java.time.OffsetDateTime

@MicronautTest(startApplication = false)
@Property(name = "app-config.event-data-retention-days", value = "7")
@Property(name = "app-config.latency-data-retention-days", value = "5")
class DatabaseCleanerTest(
    private val httpUptimeEventRepository: HttpUptimeEventRepository,
    private val pushUptimeEventRepository: PushUptimeEventRepository,
    private val icmpUptimeEventRepository: IcmpUptimeEventRepository,
    private val tcpUptimeEventRepository: TcpUptimeEventRepository,
    private val dnsUptimeEventRepository: DnsUptimeEventRepository,
    private val latencyLogRepository: HttpLatencyLogRepository,
    private val icmpMetricsLogRepository: IcmpMetricsLogRepository,
    private val tcpMetricsLogRepository: TcpMetricsLogRepository,
    private val dnsMetricsLogRepository: DnsMetricsLogRepository,
    private val httpMonitorRepository: HttpMonitorRepository,
    private val pushMonitorRepository: PushMonitorRepository,
    private val icmpMonitorRepository: IcmpMonitorRepository,
    private val tcpMonitorRepository: TcpMonitorRepository,
    private val dnsMonitorRepository: DnsMonitorRepository,
    private val sslEventRepository: SSLEventRepository,
    private val databaseCleaner: DatabaseCleaner,
    private val integrationThreadRepository: IntegrationThreadRepository,
) : DatabaseBehaviorSpec() {
    init {

        given("a DatabaseCleaner service") {
            `when`("there is an HTTP_UPTIME_EVENT record with an end date greater than retention limit") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(1),
                    endedAt = getCurrentTimestamp()
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    val uptimeEventRecords = httpUptimeEventRepository.fetchByMonitorId(monitor.id)
                    uptimeEventRecords shouldHaveSize 1
                }
            }

            `when`("there is an HTTP_UPTIME_EVENT record without an end date") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = null
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    val uptimeEventRecords = httpUptimeEventRepository.fetchByMonitorId(monitor.id)
                    uptimeEventRecords shouldHaveSize 1
                }
            }

            `when`("there is an HTTP_UPTIME_EVENT record with an end date less than retention limit") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = getCurrentTimestamp().minusDays(8)
                )
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    val uptimeEventRecords = httpUptimeEventRepository.fetchByMonitorId(monitor.id)
                    uptimeEventRecords shouldHaveSize 0
                }
            }

            `when`("there is a PUSH_UPTIME_EVENT record with an end date greater than retention limit") {
                val monitor = createPushMonitor(pushMonitorRepository)
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(1),
                    endedAt = getCurrentTimestamp()
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    val uptimeEventRecords = pushUptimeEventRepository.fetchByMonitorId(monitor.id)
                    uptimeEventRecords shouldHaveSize 1
                }
            }

            `when`("there is a PUSH_UPTIME_EVENT record without an end date") {
                val monitor = createPushMonitor(pushMonitorRepository)
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = null
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    val uptimeEventRecords = pushUptimeEventRepository.fetchByMonitorId(monitor.id)
                    uptimeEventRecords shouldHaveSize 1
                }
            }

            `when`("there is a PUSH_UPTIME_EVENT record with an end date less than retention limit") {
                val monitor = createPushMonitor(pushMonitorRepository)
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = getCurrentTimestamp().minusDays(8)
                )
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    val uptimeEventRecords = pushUptimeEventRepository.fetchByMonitorId(monitor.id)
                    uptimeEventRecords shouldHaveSize 0
                }
            }

            `when`("there is a LATENCY_LOG record with a creation date greater than retention limit") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                insertLatencyLogRecord(monitor.id, getCurrentTimestamp())
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    latencyLogRepository.fetchLatestByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is a LATENCY_LOG record with a creation date less than retention limit") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                insertLatencyLogRecord(monitor.id, getCurrentTimestamp().minusDays(6))
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    latencyLogRepository.fetchLatestByMonitorId(monitor.id).shouldBeEmpty()
                }
            }

            `when`("there is a PUSH_HEARTBEAT_LOG record with a creation date greater than retention limit") {
                val monitor = createPushMonitor(pushMonitorRepository)
                createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = getCurrentTimestamp().minusDays(4))
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    dslContext.fetchCount(PUSH_HEARTBEAT_LOG, PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitor.id)) shouldBe 1
                }
            }

            // Older than the latency data retention, but not older than the event data retention
            `when`("there is a PUSH_HEARTBEAT_LOG record with a creation date less than retention limit") {
                val monitor = createPushMonitor(pushMonitorRepository)
                createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = getCurrentTimestamp().minusDays(6))
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    dslContext.fetchCount(PUSH_HEARTBEAT_LOG, PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitor.id)) shouldBe 0
                }
            }

            `when`("there are pauses of push monitors before the retention limit") {
                fun monitorWith(vararg logs: Pair<PushHeartbeatType, Long>) =
                    createPushMonitor(pushMonitorRepository, heartbeatHistoryEnabled = true).also { monitor ->
                        logs.forEach { (type, daysAgo) ->
                            createPushHeartbeatLogRecord(
                                dslContext,
                                monitor.id,
                                type = type,
                                createdAt = getCurrentTimestamp().minusDays(daysAgo),
                            )
                        }
                    }

                val endedBeforeTheLimit = monitorWith(
                    PushHeartbeatType.HEARTBEAT to 12,
                    PushHeartbeatType.PAUSED to 11,
                    PushHeartbeatType.RESUMED to 8,
                    PushHeartbeatType.HEARTBEAT to 7,
                )
                val endedAfterTheLimit = monitorWith(
                    PushHeartbeatType.HEARTBEAT to 12,
                    PushHeartbeatType.PAUSED to 11,
                    PushHeartbeatType.RESUMED to 2,
                    PushHeartbeatType.HEARTBEAT to 1,
                )
                val stillPaused = monitorWith(
                    PushHeartbeatType.PAUSED to 20,
                    PushHeartbeatType.RESUMED to 15,
                    PushHeartbeatType.MISSED to 14,
                    PushHeartbeatType.PAUSED to 10,
                )
                // The resume of another monitor doesn't end the pause of this one
                val pausedNextToAnother = monitorWith(PushHeartbeatType.PAUSED to 10)
                monitorWith(PushHeartbeatType.PAUSED to 12, PushHeartbeatType.RESUMED to 8)

                databaseCleaner.cleanObsoleteData()

                then("only the pauses that ended before the limit are deleted, the others keep their start") {
                    fun typesOf(monitorId: Long) = dslContext
                        .select(PUSH_HEARTBEAT_LOG.TYPE)
                        .from(PUSH_HEARTBEAT_LOG)
                        .where(PUSH_HEARTBEAT_LOG.MONITOR_ID.eq(monitorId))
                        .orderBy(PUSH_HEARTBEAT_LOG.CREATED_AT)
                        .fetch(PUSH_HEARTBEAT_LOG.TYPE)

                    typesOf(endedBeforeTheLimit.id) shouldBe emptyList()
                    typesOf(endedAfterTheLimit.id) shouldContainExactly listOf(
                        PushHeartbeatType.PAUSED,
                        PushHeartbeatType.RESUMED,
                        PushHeartbeatType.HEARTBEAT,
                    )
                    typesOf(stillPaused.id) shouldContainExactly listOf(PushHeartbeatType.PAUSED)
                    typesOf(pausedNextToAnother.id) shouldContainExactly listOf(PushHeartbeatType.PAUSED)
                }
            }

            `when`("there is an SSL_EVENT record with an end date greater than retention limit") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                createSSLEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(1),
                    endedAt = getCurrentTimestamp()
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    val sslEventRecords = sslEventRepository.fetchByMonitorId(monitor.id)
                    sslEventRecords shouldHaveSize 1
                }
            }

            `when`("there is an SSL_EVENT record without an end date") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                createSSLEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = null
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    val sslEventRecords = sslEventRepository.fetchByMonitorId(monitor.id)
                    sslEventRecords shouldHaveSize 1
                }
            }

            `when`("there is an SSL_EVENT record with an end date less than retention limit") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                createSSLEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = getCurrentTimestamp().minusDays(8)
                )
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    val sslEventRecords = sslEventRepository.fetchByMonitorId(monitor.id)
                    sslEventRecords shouldHaveSize 0
                }
            }

            `when`("there is an ICMP_UPTIME_EVENT record with an end date greater than retention limit") {
                val monitor = createIcmpMonitor(icmpMonitorRepository)
                createIcmpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(1),
                    endedAt = getCurrentTimestamp()
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    icmpUptimeEventRepository.fetchByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is an ICMP_UPTIME_EVENT record without an end date") {
                val monitor = createIcmpMonitor(icmpMonitorRepository)
                createIcmpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = null
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    icmpUptimeEventRepository.fetchByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is an ICMP_UPTIME_EVENT record with an end date less than retention limit") {
                val monitor = createIcmpMonitor(icmpMonitorRepository)
                createIcmpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = getCurrentTimestamp().minusDays(8)
                )
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    icmpUptimeEventRepository.fetchByMonitorId(monitor.id) shouldHaveSize 0
                }
            }

            `when`("there is an ICMP_METRICS_LOG record with a creation date greater than retention limit") {
                val monitor = createIcmpMonitor(icmpMonitorRepository)
                createIcmpMetricsLogRecord(dslContext, monitorId = monitor.id, createdAt = getCurrentTimestamp())
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    icmpMetricsLogRepository.fetchLatestByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is an ICMP_METRICS_LOG record with a creation date less than retention limit") {
                val monitor = createIcmpMonitor(icmpMonitorRepository)
                createIcmpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    createdAt = getCurrentTimestamp().minusDays(6)
                )
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    icmpMetricsLogRepository.fetchLatestByMonitorId(monitor.id).shouldBeEmpty()
                }
            }

            `when`("there is a TCP_UPTIME_EVENT record with an end date greater than retention limit") {
                val monitor = createTcpMonitor(tcpMonitorRepository)
                createTcpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(1),
                    endedAt = getCurrentTimestamp()
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    tcpUptimeEventRepository.fetchByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is a TCP_UPTIME_EVENT record without an end date") {
                val monitor = createTcpMonitor(tcpMonitorRepository)
                createTcpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = null
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    tcpUptimeEventRepository.fetchByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is a TCP_UPTIME_EVENT record with an end date less than retention limit") {
                val monitor = createTcpMonitor(tcpMonitorRepository)
                createTcpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = getCurrentTimestamp().minusDays(8)
                )
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    tcpUptimeEventRepository.fetchByMonitorId(monitor.id) shouldHaveSize 0
                }
            }

            `when`("there is a TCP_METRICS_LOG record with a creation date greater than retention limit") {
                val monitor = createTcpMonitor(tcpMonitorRepository)
                createTcpMetricsLogRecord(dslContext, monitorId = monitor.id, createdAt = getCurrentTimestamp())
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    tcpMetricsLogRepository.fetchLatestByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is a TCP_METRICS_LOG record with a creation date less than retention limit") {
                val monitor = createTcpMonitor(tcpMonitorRepository)
                createTcpMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    createdAt = getCurrentTimestamp().minusDays(6)
                )
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    tcpMetricsLogRepository.fetchLatestByMonitorId(monitor.id).shouldBeEmpty()
                }
            }

            `when`("there is a DNS_UPTIME_EVENT record with an end date greater than retention limit") {
                val monitor = createDnsMonitor(dnsMonitorRepository)
                createDnsUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(1),
                    endedAt = getCurrentTimestamp()
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    dnsUptimeEventRepository.fetchByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is a DNS_UPTIME_EVENT record without an end date") {
                val monitor = createDnsMonitor(dnsMonitorRepository)
                createDnsUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = null
                )
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    dnsUptimeEventRepository.fetchByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is a DNS_UPTIME_EVENT record with an end date less than retention limit") {
                val monitor = createDnsMonitor(dnsMonitorRepository)
                createDnsUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = getCurrentTimestamp().minusDays(20),
                    endedAt = getCurrentTimestamp().minusDays(8)
                )
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    dnsUptimeEventRepository.fetchByMonitorId(monitor.id) shouldHaveSize 0
                }
            }

            `when`("there is a DNS_METRICS_LOG record with a creation date greater than retention limit") {
                val monitor = createDnsMonitor(dnsMonitorRepository)
                createDnsMetricsLogRecord(dslContext, monitorId = monitor.id, createdAt = getCurrentTimestamp())
                databaseCleaner.cleanObsoleteData()

                then("it should not delete it") {
                    dnsMetricsLogRepository.fetchLatestByMonitorId(monitor.id) shouldHaveSize 1
                }
            }

            `when`("there is a DNS_METRICS_LOG record with a creation date less than retention limit") {
                val monitor = createDnsMonitor(dnsMonitorRepository)
                createDnsMetricsLogRecord(
                    dslContext,
                    monitorId = monitor.id,
                    createdAt = getCurrentTimestamp().minusDays(6)
                )
                databaseCleaner.cleanObsoleteData()

                then("it should delete it") {
                    dnsMetricsLogRepository.fetchLatestByMonitorId(monitor.id).shouldBeEmpty()
                }
            }
        }

        given("a DatabaseCleaner service - the threads of the maintenance windows") {
            `when`("there are threads of active, inactive and deleted maintenance windows") {
                val integrationId = IntegrationID(IntegrationType.SLACK_BOT, "ops")
                fun thread(subjectType: IntegrationThreadSubject, subjectId: Long) = IntegrationThreadRecord()
                    .setIntegrationId(integrationId)
                    .setSubjectType(subjectType)
                    .setSubjectId(subjectId)
                    .setTs("1700000000.000100")
                    .setRootText("*Root*")

                // A manual window is active as long as it is enabled
                val activeWindow = createMaintenanceWindow(dslContext, enabled = true)
                val inactiveWindow = createMaintenanceWindow(dslContext, enabled = false)
                val deletedWindowId = activeWindow.id + inactiveWindow.id
                listOf(activeWindow.id, inactiveWindow.id, deletedWindowId).forEach { windowId ->
                    integrationThreadRepository.upsert(thread(IntegrationThreadSubject.MAINTENANCE, windowId))
                }
                integrationThreadRepository.upsert(thread(IntegrationThreadSubject.HTTP, inactiveWindow.id))

                databaseCleaner.cleanObsoleteData()

                then("it should delete only the threads of the windows that are not active right now") {
                    integrationThreadRepository
                        .find(integrationId, IntegrationThreadSubject.MAINTENANCE, activeWindow.id)
                        .shouldNotBeNull()
                    integrationThreadRepository
                        .find(integrationId, IntegrationThreadSubject.MAINTENANCE, inactiveWindow.id)
                        .shouldBeNull()
                    integrationThreadRepository
                        .find(integrationId, IntegrationThreadSubject.MAINTENANCE, deletedWindowId)
                        .shouldBeNull()
                    integrationThreadRepository.find(integrationId, IntegrationThreadSubject.HTTP, inactiveWindow.id)
                        .shouldNotBeNull()
                }
            }
        }
    }

    private fun insertLatencyLogRecord(monitorId: Long, createdAt: OffsetDateTime) = dslContext
        .insertInto(HTTP_LATENCY_LOG)
        .set(
            HttpLatencyLogRecord()
                .setMonitorId(monitorId)
                .setLatency(1000)
                .setCreatedAt(createdAt)
        )
        .execute()
}
