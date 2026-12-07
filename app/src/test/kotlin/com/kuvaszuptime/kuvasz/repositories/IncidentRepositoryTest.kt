package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.jooq.enums.SslStatus
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mocks.createDnsMonitor
import com.kuvaszuptime.kuvasz.mocks.createDnsUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createDockerMonitor
import com.kuvaszuptime.kuvasz.mocks.createDockerUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createIcmpMonitor
import com.kuvaszuptime.kuvasz.mocks.createIcmpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createPushUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createSSLEventRecord
import com.kuvaszuptime.kuvasz.mocks.createTcpMonitor
import com.kuvaszuptime.kuvasz.mocks.createTcpUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.IncidentType
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentDto
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentStatus
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationType
import com.kuvaszuptime.kuvasz.models.pagination.ListDefaults
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.testutils.shouldBe
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.inspectors.forAll
import io.kotest.inspectors.forOne
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.jooq.impl.DSL

@MicronautTest(startApplication = false)
class IncidentRepositoryTest(
    httpMonitorRepository: HttpMonitorRepository,
    pushMonitorRepository: PushMonitorRepository,
    icmpMonitorRepository: IcmpMonitorRepository,
    tcpMonitorRepository: TcpMonitorRepository,
    dnsMonitorRepository: DnsMonitorRepository,
    dockerMonitorRepository: DockerMonitorRepository,
    incidentRepository: IncidentRepository
) : DatabaseBehaviorSpec() {
    init {

        given("the getIncidents() method") {

            `when`("it is called without explicit parameters") {

                then("it should return the right incidents") {

                    val httpMonitor1 = createHttpMonitor(httpMonitorRepository)
                    val httpMonitor2 = createHttpMonitor(httpMonitorRepository)
                    val pushMonitor1 = createPushMonitor(pushMonitorRepository)
                    val pushMonitor2 = createPushMonitor(pushMonitorRepository)
                    val icmpMonitor1 = createIcmpMonitor(icmpMonitorRepository)
                    val icmpMonitor2 = createIcmpMonitor(icmpMonitorRepository)

                    // Should be ignored, it's not an incident
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = UptimeStatus.UP,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                    )
                    createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor1.id,
                        status = UptimeStatus.UP,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                    )
                    // Should be ignored, it's not an incident
                    createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = SslStatus.VALID,
                        startedAt = getCurrentTimestamp().minusDays(90),
                        endedAt = getCurrentTimestamp().minusDays(1),
                    )
                    // Should be ignored, it's not an incident
                    createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = SslStatus.WILL_EXPIRE,
                        startedAt = getCurrentTimestamp().minusDays(20),
                        endedAt = getCurrentTimestamp().minusDays(10),
                    )
                    // Should be ignored, it's not an incident
                    createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor1.id,
                        status = UptimeStatus.UP,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                    )
                    val openDownHttpMonitor1 = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    val resolvedDownHttpMonitor1 = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownPushMonitor1 = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    val resolvedDownPushMonitor1 = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openInvalidMonitor1 = createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(4),
                        endedAt = null,
                    )
                    val resolvedInvalidMonitor1 = createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(10),
                        endedAt = getCurrentTimestamp().minusDays(5),
                    )

                    val openDownHttpMonitor2 = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownHttpMonitor2 = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownPushMonitor2 = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownPushMonitor2 = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )

                    val openInvalidMonitor2 = createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(4),
                        endedAt = null,
                        error = "something"
                    )
                    val resolvedInvalidMonitor2 = createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(10),
                        endedAt = getCurrentTimestamp().minusDays(5),
                    )

                    val openDownIcmpMonitor1 = createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    val resolvedDownIcmpMonitor1 = createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownIcmpMonitor2 = createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownIcmpMonitor2 = createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )

                    val tcpMonitor1 = createTcpMonitor(tcpMonitorRepository)
                    val tcpMonitor2 = createTcpMonitor(tcpMonitorRepository)
                    val openDownTcpMonitor1 = createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    val resolvedDownTcpMonitor1 = createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownTcpMonitor2 = createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownTcpMonitor2 = createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )

                    val dnsMonitor1 = createDnsMonitor(dnsMonitorRepository)
                    val dnsMonitor2 = createDnsMonitor(dnsMonitorRepository)
                    val openDownDnsMonitor1 = createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    val resolvedDownDnsMonitor1 = createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownDnsMonitor2 = createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownDnsMonitor2 = createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )

                    val incidentsWithResolved = incidentRepository.getIncidents(includeResolved = true)
                    incidentsWithResolved shouldHaveSize 24

                    incidentsWithResolved.forOne { resolvedHttpMonitor2 ->
                        resolvedHttpMonitor2.monitorId shouldBe resolvedDownHttpMonitor2.monitorId
                        resolvedHttpMonitor2.monitorName shouldBe httpMonitor2.name
                        resolvedHttpMonitor2.isMonitorEnabled shouldBe httpMonitor2.enabled
                        resolvedHttpMonitor2.status shouldBe IncidentStatus.RESOLVED
                        resolvedHttpMonitor2.startedAt shouldBe resolvedDownHttpMonitor2.startedAt
                        resolvedHttpMonitor2.endedAt shouldBe resolvedDownHttpMonitor2.endedAt.shouldNotBeNull()
                        resolvedHttpMonitor2.updatedAt shouldBe resolvedDownHttpMonitor2.updatedAt
                        resolvedHttpMonitor2.incidentType shouldBe IncidentType.HTTP
                        resolvedHttpMonitor2.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedHttpMonitor1 ->
                        resolvedHttpMonitor1.monitorId shouldBe resolvedDownHttpMonitor1.monitorId
                        resolvedHttpMonitor1.monitorName shouldBe httpMonitor1.name
                        resolvedHttpMonitor1.isMonitorEnabled shouldBe httpMonitor1.enabled
                        resolvedHttpMonitor1.status shouldBe IncidentStatus.RESOLVED
                        resolvedHttpMonitor1.startedAt shouldBe resolvedDownHttpMonitor1.startedAt
                        resolvedHttpMonitor1.endedAt shouldBe resolvedDownHttpMonitor1.endedAt.shouldNotBeNull()
                        resolvedHttpMonitor1.updatedAt shouldBe resolvedDownHttpMonitor1.updatedAt
                        resolvedHttpMonitor1.incidentType shouldBe IncidentType.HTTP
                        resolvedHttpMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { openHttpMonitor2 ->
                        openHttpMonitor2.monitorId shouldBe openDownHttpMonitor2.monitorId
                        openHttpMonitor2.monitorName shouldBe httpMonitor2.name
                        openHttpMonitor2.isMonitorEnabled shouldBe httpMonitor2.enabled
                        openHttpMonitor2.status shouldBe IncidentStatus.ONGOING
                        openHttpMonitor2.startedAt shouldBe openDownHttpMonitor2.startedAt
                        openHttpMonitor2.endedAt shouldBe null
                        openHttpMonitor2.updatedAt shouldBe openDownHttpMonitor2.updatedAt
                        openHttpMonitor2.incidentType shouldBe IncidentType.HTTP
                        openHttpMonitor2.details shouldBe openDownHttpMonitor2.error
                    }

                    incidentsWithResolved.forOne { openHttpMonitor1 ->
                        openHttpMonitor1.monitorId shouldBe openDownHttpMonitor1.monitorId
                        openHttpMonitor1.monitorName shouldBe httpMonitor1.name
                        openHttpMonitor1.isMonitorEnabled shouldBe httpMonitor1.enabled
                        openHttpMonitor1.status shouldBe IncidentStatus.ONGOING
                        openHttpMonitor1.startedAt shouldBe openDownHttpMonitor1.startedAt
                        openHttpMonitor1.endedAt shouldBe null
                        openHttpMonitor1.updatedAt shouldBe openDownHttpMonitor1.updatedAt
                        openHttpMonitor1.incidentType shouldBe IncidentType.HTTP
                        openHttpMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedPushMonitor2 ->
                        resolvedPushMonitor2.monitorId shouldBe resolvedDownPushMonitor2.monitorId
                        resolvedPushMonitor2.monitorName shouldBe pushMonitor2.name
                        resolvedPushMonitor2.isMonitorEnabled shouldBe pushMonitor2.enabled
                        resolvedPushMonitor2.status shouldBe IncidentStatus.RESOLVED
                        resolvedPushMonitor2.startedAt shouldBe resolvedDownPushMonitor2.startedAt
                        resolvedPushMonitor2.endedAt shouldBe resolvedDownPushMonitor2.endedAt.shouldNotBeNull()
                        resolvedPushMonitor2.updatedAt shouldBe resolvedDownPushMonitor2.updatedAt
                        resolvedPushMonitor2.incidentType shouldBe IncidentType.PUSH
                        resolvedPushMonitor2.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedPushMonitor1 ->
                        resolvedPushMonitor1.monitorId shouldBe resolvedDownPushMonitor1.monitorId
                        resolvedPushMonitor1.monitorName shouldBe pushMonitor1.name
                        resolvedPushMonitor1.isMonitorEnabled shouldBe pushMonitor1.enabled
                        resolvedPushMonitor1.status shouldBe IncidentStatus.RESOLVED
                        resolvedPushMonitor1.startedAt shouldBe resolvedDownPushMonitor1.startedAt
                        resolvedPushMonitor1.endedAt shouldBe resolvedDownPushMonitor1.endedAt.shouldNotBeNull()
                        resolvedPushMonitor1.updatedAt shouldBe resolvedDownPushMonitor1.updatedAt
                        resolvedPushMonitor1.incidentType shouldBe IncidentType.PUSH
                        resolvedPushMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { openPushMonitor2 ->
                        openPushMonitor2.monitorId shouldBe openDownPushMonitor2.monitorId
                        openPushMonitor2.monitorName shouldBe pushMonitor2.name
                        openPushMonitor2.isMonitorEnabled shouldBe pushMonitor2.enabled
                        openPushMonitor2.status shouldBe IncidentStatus.ONGOING
                        openPushMonitor2.startedAt shouldBe openDownPushMonitor2.startedAt
                        openPushMonitor2.endedAt shouldBe null
                        openPushMonitor2.updatedAt shouldBe openDownPushMonitor2.updatedAt
                        openPushMonitor2.incidentType shouldBe IncidentType.PUSH
                        openPushMonitor2.details shouldBe openDownPushMonitor2.error
                    }

                    incidentsWithResolved.forOne { openPushMonitor1 ->
                        openPushMonitor1.monitorId shouldBe openDownPushMonitor1.monitorId
                        openPushMonitor1.monitorName shouldBe pushMonitor1.name
                        openPushMonitor1.isMonitorEnabled shouldBe pushMonitor1.enabled
                        openPushMonitor1.status shouldBe IncidentStatus.ONGOING
                        openPushMonitor1.startedAt shouldBe openDownPushMonitor1.startedAt
                        openPushMonitor1.endedAt shouldBe null
                        openPushMonitor1.updatedAt shouldBe openDownPushMonitor1.updatedAt
                        openPushMonitor1.incidentType shouldBe IncidentType.PUSH
                        openPushMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { openInvalidSSLMonitor1 ->
                        openInvalidSSLMonitor1.monitorId shouldBe openInvalidMonitor1.monitorId
                        openInvalidSSLMonitor1.monitorName shouldBe httpMonitor1.name
                        openInvalidSSLMonitor1.isMonitorEnabled shouldBe httpMonitor1.enabled
                        openInvalidSSLMonitor1.status shouldBe IncidentStatus.ONGOING
                        openInvalidSSLMonitor1.startedAt shouldBe openInvalidMonitor1.startedAt
                        openInvalidSSLMonitor1.endedAt shouldBe null
                        openInvalidSSLMonitor1.updatedAt shouldBe openInvalidMonitor1.updatedAt
                        openInvalidSSLMonitor1.incidentType shouldBe IncidentType.SSL
                        openInvalidSSLMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { openInvalidSSLMonitor2 ->
                        openInvalidSSLMonitor2.monitorId shouldBe openInvalidMonitor2.monitorId
                        openInvalidSSLMonitor2.monitorName shouldBe httpMonitor2.name
                        openInvalidSSLMonitor2.isMonitorEnabled shouldBe httpMonitor2.enabled
                        openInvalidSSLMonitor2.status shouldBe IncidentStatus.ONGOING
                        openInvalidSSLMonitor2.startedAt shouldBe openInvalidMonitor2.startedAt
                        openInvalidSSLMonitor2.endedAt shouldBe null
                        openInvalidSSLMonitor2.updatedAt shouldBe openInvalidMonitor2.updatedAt
                        openInvalidSSLMonitor2.incidentType shouldBe IncidentType.SSL
                        openInvalidSSLMonitor2.details shouldBe "something"
                    }

                    incidentsWithResolved.forOne { resolvedInvalidSSLMonitor1 ->
                        resolvedInvalidSSLMonitor1.monitorId shouldBe resolvedInvalidMonitor1.monitorId
                        resolvedInvalidSSLMonitor1.monitorName shouldBe httpMonitor1.name
                        resolvedInvalidSSLMonitor1.isMonitorEnabled shouldBe httpMonitor1.enabled
                        resolvedInvalidSSLMonitor1.status shouldBe IncidentStatus.RESOLVED
                        resolvedInvalidSSLMonitor1.startedAt shouldBe resolvedInvalidMonitor1.startedAt
                        resolvedInvalidSSLMonitor1.endedAt shouldBe resolvedInvalidMonitor1.endedAt
                        resolvedInvalidSSLMonitor1.updatedAt shouldBe resolvedInvalidMonitor1.updatedAt
                        resolvedInvalidSSLMonitor1.incidentType shouldBe IncidentType.SSL
                        resolvedInvalidSSLMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedInvalidSSLMonitor2 ->
                        resolvedInvalidSSLMonitor2.monitorId shouldBe resolvedInvalidMonitor2.monitorId
                        resolvedInvalidSSLMonitor2.monitorName shouldBe httpMonitor2.name
                        resolvedInvalidSSLMonitor2.isMonitorEnabled shouldBe httpMonitor2.enabled
                        resolvedInvalidSSLMonitor2.status shouldBe IncidentStatus.RESOLVED
                        resolvedInvalidSSLMonitor2.startedAt shouldBe resolvedInvalidMonitor2.startedAt
                        resolvedInvalidSSLMonitor2.endedAt shouldBe resolvedInvalidMonitor2.endedAt
                        resolvedInvalidSSLMonitor2.updatedAt shouldBe resolvedInvalidMonitor2.updatedAt
                        resolvedInvalidSSLMonitor2.incidentType shouldBe IncidentType.SSL
                        resolvedInvalidSSLMonitor2.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedIcmpMonitor2 ->
                        resolvedIcmpMonitor2.monitorId shouldBe resolvedDownIcmpMonitor2.monitorId
                        resolvedIcmpMonitor2.monitorName shouldBe icmpMonitor2.name
                        resolvedIcmpMonitor2.isMonitorEnabled shouldBe icmpMonitor2.enabled
                        resolvedIcmpMonitor2.status shouldBe IncidentStatus.RESOLVED
                        resolvedIcmpMonitor2.startedAt shouldBe resolvedDownIcmpMonitor2.startedAt
                        resolvedIcmpMonitor2.endedAt shouldBe resolvedDownIcmpMonitor2.endedAt.shouldNotBeNull()
                        resolvedIcmpMonitor2.updatedAt shouldBe resolvedDownIcmpMonitor2.updatedAt
                        resolvedIcmpMonitor2.incidentType shouldBe IncidentType.ICMP
                        resolvedIcmpMonitor2.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedIcmpMonitor1 ->
                        resolvedIcmpMonitor1.monitorId shouldBe resolvedDownIcmpMonitor1.monitorId
                        resolvedIcmpMonitor1.monitorName shouldBe icmpMonitor1.name
                        resolvedIcmpMonitor1.isMonitorEnabled shouldBe icmpMonitor1.enabled
                        resolvedIcmpMonitor1.status shouldBe IncidentStatus.RESOLVED
                        resolvedIcmpMonitor1.startedAt shouldBe resolvedDownIcmpMonitor1.startedAt
                        resolvedIcmpMonitor1.endedAt shouldBe resolvedDownIcmpMonitor1.endedAt.shouldNotBeNull()
                        resolvedIcmpMonitor1.updatedAt shouldBe resolvedDownIcmpMonitor1.updatedAt
                        resolvedIcmpMonitor1.incidentType shouldBe IncidentType.ICMP
                        resolvedIcmpMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { openIcmpMonitor2 ->
                        openIcmpMonitor2.monitorId shouldBe openDownIcmpMonitor2.monitorId
                        openIcmpMonitor2.monitorName shouldBe icmpMonitor2.name
                        openIcmpMonitor2.isMonitorEnabled shouldBe icmpMonitor2.enabled
                        openIcmpMonitor2.status shouldBe IncidentStatus.ONGOING
                        openIcmpMonitor2.startedAt shouldBe openDownIcmpMonitor2.startedAt
                        openIcmpMonitor2.endedAt shouldBe null
                        openIcmpMonitor2.updatedAt shouldBe openDownIcmpMonitor2.updatedAt
                        openIcmpMonitor2.incidentType shouldBe IncidentType.ICMP
                        openIcmpMonitor2.details shouldBe openDownIcmpMonitor2.error
                    }

                    incidentsWithResolved.forOne { openIcmpMonitor1 ->
                        openIcmpMonitor1.monitorId shouldBe openDownIcmpMonitor1.monitorId
                        openIcmpMonitor1.monitorName shouldBe icmpMonitor1.name
                        openIcmpMonitor1.isMonitorEnabled shouldBe icmpMonitor1.enabled
                        openIcmpMonitor1.status shouldBe IncidentStatus.ONGOING
                        openIcmpMonitor1.startedAt shouldBe openDownIcmpMonitor1.startedAt
                        openIcmpMonitor1.endedAt shouldBe null
                        openIcmpMonitor1.updatedAt shouldBe openDownIcmpMonitor1.updatedAt
                        openIcmpMonitor1.incidentType shouldBe IncidentType.ICMP
                        openIcmpMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedTcpMonitor2 ->
                        resolvedTcpMonitor2.monitorId shouldBe resolvedDownTcpMonitor2.monitorId
                        resolvedTcpMonitor2.monitorName shouldBe tcpMonitor2.name
                        resolvedTcpMonitor2.isMonitorEnabled shouldBe tcpMonitor2.enabled
                        resolvedTcpMonitor2.status shouldBe IncidentStatus.RESOLVED
                        resolvedTcpMonitor2.startedAt shouldBe resolvedDownTcpMonitor2.startedAt
                        resolvedTcpMonitor2.endedAt shouldBe resolvedDownTcpMonitor2.endedAt.shouldNotBeNull()
                        resolvedTcpMonitor2.updatedAt shouldBe resolvedDownTcpMonitor2.updatedAt
                        resolvedTcpMonitor2.incidentType shouldBe IncidentType.TCP
                        resolvedTcpMonitor2.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedTcpMonitor1 ->
                        resolvedTcpMonitor1.monitorId shouldBe resolvedDownTcpMonitor1.monitorId
                        resolvedTcpMonitor1.monitorName shouldBe tcpMonitor1.name
                        resolvedTcpMonitor1.isMonitorEnabled shouldBe tcpMonitor1.enabled
                        resolvedTcpMonitor1.status shouldBe IncidentStatus.RESOLVED
                        resolvedTcpMonitor1.startedAt shouldBe resolvedDownTcpMonitor1.startedAt
                        resolvedTcpMonitor1.endedAt shouldBe resolvedDownTcpMonitor1.endedAt.shouldNotBeNull()
                        resolvedTcpMonitor1.updatedAt shouldBe resolvedDownTcpMonitor1.updatedAt
                        resolvedTcpMonitor1.incidentType shouldBe IncidentType.TCP
                        resolvedTcpMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { openTcpMonitor2 ->
                        openTcpMonitor2.monitorId shouldBe openDownTcpMonitor2.monitorId
                        openTcpMonitor2.monitorName shouldBe tcpMonitor2.name
                        openTcpMonitor2.isMonitorEnabled shouldBe tcpMonitor2.enabled
                        openTcpMonitor2.status shouldBe IncidentStatus.ONGOING
                        openTcpMonitor2.startedAt shouldBe openDownTcpMonitor2.startedAt
                        openTcpMonitor2.endedAt shouldBe null
                        openTcpMonitor2.updatedAt shouldBe openDownTcpMonitor2.updatedAt
                        openTcpMonitor2.incidentType shouldBe IncidentType.TCP
                        openTcpMonitor2.details shouldBe openDownTcpMonitor2.error
                    }

                    incidentsWithResolved.forOne { openTcpMonitor1 ->
                        openTcpMonitor1.monitorId shouldBe openDownTcpMonitor1.monitorId
                        openTcpMonitor1.monitorName shouldBe tcpMonitor1.name
                        openTcpMonitor1.isMonitorEnabled shouldBe tcpMonitor1.enabled
                        openTcpMonitor1.status shouldBe IncidentStatus.ONGOING
                        openTcpMonitor1.startedAt shouldBe openDownTcpMonitor1.startedAt
                        openTcpMonitor1.endedAt shouldBe null
                        openTcpMonitor1.updatedAt shouldBe openDownTcpMonitor1.updatedAt
                        openTcpMonitor1.incidentType shouldBe IncidentType.TCP
                        openTcpMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedDnsMonitor2 ->
                        resolvedDnsMonitor2.monitorId shouldBe resolvedDownDnsMonitor2.monitorId
                        resolvedDnsMonitor2.monitorName shouldBe dnsMonitor2.name
                        resolvedDnsMonitor2.isMonitorEnabled shouldBe dnsMonitor2.enabled
                        resolvedDnsMonitor2.status shouldBe IncidentStatus.RESOLVED
                        resolvedDnsMonitor2.startedAt shouldBe resolvedDownDnsMonitor2.startedAt
                        resolvedDnsMonitor2.endedAt shouldBe resolvedDownDnsMonitor2.endedAt.shouldNotBeNull()
                        resolvedDnsMonitor2.updatedAt shouldBe resolvedDownDnsMonitor2.updatedAt
                        resolvedDnsMonitor2.incidentType shouldBe IncidentType.DNS
                        resolvedDnsMonitor2.details shouldBe null
                    }

                    incidentsWithResolved.forOne { resolvedDnsMonitor1 ->
                        resolvedDnsMonitor1.monitorId shouldBe resolvedDownDnsMonitor1.monitorId
                        resolvedDnsMonitor1.monitorName shouldBe dnsMonitor1.name
                        resolvedDnsMonitor1.isMonitorEnabled shouldBe dnsMonitor1.enabled
                        resolvedDnsMonitor1.status shouldBe IncidentStatus.RESOLVED
                        resolvedDnsMonitor1.startedAt shouldBe resolvedDownDnsMonitor1.startedAt
                        resolvedDnsMonitor1.endedAt shouldBe resolvedDownDnsMonitor1.endedAt.shouldNotBeNull()
                        resolvedDnsMonitor1.updatedAt shouldBe resolvedDownDnsMonitor1.updatedAt
                        resolvedDnsMonitor1.incidentType shouldBe IncidentType.DNS
                        resolvedDnsMonitor1.details shouldBe null
                    }

                    incidentsWithResolved.forOne { openDnsMonitor2 ->
                        openDnsMonitor2.monitorId shouldBe openDownDnsMonitor2.monitorId
                        openDnsMonitor2.monitorName shouldBe dnsMonitor2.name
                        openDnsMonitor2.isMonitorEnabled shouldBe dnsMonitor2.enabled
                        openDnsMonitor2.status shouldBe IncidentStatus.ONGOING
                        openDnsMonitor2.startedAt shouldBe openDownDnsMonitor2.startedAt
                        openDnsMonitor2.endedAt shouldBe null
                        openDnsMonitor2.updatedAt shouldBe openDownDnsMonitor2.updatedAt
                        openDnsMonitor2.incidentType shouldBe IncidentType.DNS
                        openDnsMonitor2.details shouldBe openDownDnsMonitor2.error
                    }

                    incidentsWithResolved.forOne { openDnsMonitor1 ->
                        openDnsMonitor1.monitorId shouldBe openDownDnsMonitor1.monitorId
                        openDnsMonitor1.monitorName shouldBe dnsMonitor1.name
                        openDnsMonitor1.isMonitorEnabled shouldBe dnsMonitor1.enabled
                        openDnsMonitor1.status shouldBe IncidentStatus.ONGOING
                        openDnsMonitor1.startedAt shouldBe openDownDnsMonitor1.startedAt
                        openDnsMonitor1.endedAt shouldBe null
                        openDnsMonitor1.updatedAt shouldBe openDownDnsMonitor1.updatedAt
                        openDnsMonitor1.incidentType shouldBe IncidentType.DNS
                        openDnsMonitor1.details shouldBe null
                    }

                    val incidentsWithoutResolved = incidentRepository.getIncidents(includeResolved = false)
                    incidentsWithoutResolved shouldHaveSize 12

                    incidentsWithoutResolved.forOne { openHttpMonitor2 ->
                        openHttpMonitor2.monitorId shouldBe openDownHttpMonitor2.monitorId
                        openHttpMonitor2.monitorName shouldBe httpMonitor2.name
                        openHttpMonitor2.isMonitorEnabled shouldBe httpMonitor2.enabled
                        openHttpMonitor2.status shouldBe IncidentStatus.ONGOING
                        openHttpMonitor2.startedAt shouldBe openDownHttpMonitor2.startedAt
                        openHttpMonitor2.endedAt shouldBe null
                        openHttpMonitor2.updatedAt shouldBe openDownHttpMonitor2.updatedAt
                        openHttpMonitor2.incidentType shouldBe IncidentType.HTTP
                        openHttpMonitor2.details shouldBe openDownHttpMonitor2.error
                    }

                    incidentsWithoutResolved.forOne { openHttpMonitor1 ->
                        openHttpMonitor1.monitorId shouldBe openDownHttpMonitor1.monitorId
                        openHttpMonitor1.monitorName shouldBe httpMonitor1.name
                        openHttpMonitor1.isMonitorEnabled shouldBe httpMonitor1.enabled
                        openHttpMonitor1.status shouldBe IncidentStatus.ONGOING
                        openHttpMonitor1.startedAt shouldBe openDownHttpMonitor1.startedAt
                        openHttpMonitor1.endedAt shouldBe null
                        openHttpMonitor1.updatedAt shouldBe openDownHttpMonitor1.updatedAt
                        openHttpMonitor1.incidentType shouldBe IncidentType.HTTP
                        openHttpMonitor1.details shouldBe null
                    }

                    incidentsWithoutResolved.forOne { openPushMonitor2 ->
                        openPushMonitor2.monitorId shouldBe openDownPushMonitor2.monitorId
                        openPushMonitor2.monitorName shouldBe pushMonitor2.name
                        openPushMonitor2.isMonitorEnabled shouldBe pushMonitor2.enabled
                        openPushMonitor2.status shouldBe IncidentStatus.ONGOING
                        openPushMonitor2.startedAt shouldBe openDownPushMonitor2.startedAt
                        openPushMonitor2.endedAt shouldBe null
                        openPushMonitor2.updatedAt shouldBe openDownPushMonitor2.updatedAt
                        openPushMonitor2.incidentType shouldBe IncidentType.PUSH
                        openPushMonitor2.details shouldBe openDownPushMonitor2.error
                    }

                    incidentsWithoutResolved.forOne { openPushMonitor1 ->
                        openPushMonitor1.monitorId shouldBe openDownPushMonitor1.monitorId
                        openPushMonitor1.monitorName shouldBe pushMonitor1.name
                        openPushMonitor1.isMonitorEnabled shouldBe pushMonitor1.enabled
                        openPushMonitor1.status shouldBe IncidentStatus.ONGOING
                        openPushMonitor1.startedAt shouldBe openDownPushMonitor1.startedAt
                        openPushMonitor1.endedAt shouldBe null
                        openPushMonitor1.updatedAt shouldBe openDownPushMonitor1.updatedAt
                        openPushMonitor1.incidentType shouldBe IncidentType.PUSH
                        openPushMonitor1.details shouldBe null
                    }

                    incidentsWithoutResolved.forOne { openInvalidSSLMonitor1 ->
                        openInvalidSSLMonitor1.monitorId shouldBe openInvalidMonitor1.monitorId
                        openInvalidSSLMonitor1.monitorName shouldBe httpMonitor1.name
                        openInvalidSSLMonitor1.isMonitorEnabled shouldBe httpMonitor1.enabled
                        openInvalidSSLMonitor1.status shouldBe IncidentStatus.ONGOING
                        openInvalidSSLMonitor1.startedAt shouldBe openInvalidMonitor1.startedAt
                        openInvalidSSLMonitor1.endedAt shouldBe null
                        openInvalidSSLMonitor1.updatedAt shouldBe openInvalidMonitor1.updatedAt
                        openInvalidSSLMonitor1.incidentType shouldBe IncidentType.SSL
                        openInvalidSSLMonitor1.details shouldBe null
                    }

                    incidentsWithoutResolved.forOne { openInvalidSSLMonitor2 ->
                        openInvalidSSLMonitor2.monitorId shouldBe openInvalidMonitor2.monitorId
                        openInvalidSSLMonitor2.monitorName shouldBe httpMonitor2.name
                        openInvalidSSLMonitor2.isMonitorEnabled shouldBe httpMonitor2.enabled
                        openInvalidSSLMonitor2.status shouldBe IncidentStatus.ONGOING
                        openInvalidSSLMonitor2.startedAt shouldBe openInvalidMonitor2.startedAt
                        openInvalidSSLMonitor2.endedAt shouldBe null
                        openInvalidSSLMonitor2.updatedAt shouldBe openInvalidMonitor2.updatedAt
                        openInvalidSSLMonitor2.incidentType shouldBe IncidentType.SSL
                        openInvalidSSLMonitor2.details shouldBe "something"
                    }

                    incidentsWithoutResolved.forOne { openIcmpMonitor2 ->
                        openIcmpMonitor2.monitorId shouldBe openDownIcmpMonitor2.monitorId
                        openIcmpMonitor2.monitorName shouldBe icmpMonitor2.name
                        openIcmpMonitor2.isMonitorEnabled shouldBe icmpMonitor2.enabled
                        openIcmpMonitor2.status shouldBe IncidentStatus.ONGOING
                        openIcmpMonitor2.startedAt shouldBe openDownIcmpMonitor2.startedAt
                        openIcmpMonitor2.endedAt shouldBe null
                        openIcmpMonitor2.updatedAt shouldBe openDownIcmpMonitor2.updatedAt
                        openIcmpMonitor2.incidentType shouldBe IncidentType.ICMP
                        openIcmpMonitor2.details shouldBe openDownIcmpMonitor2.error
                    }

                    incidentsWithoutResolved.forOne { openIcmpMonitor1 ->
                        openIcmpMonitor1.monitorId shouldBe openDownIcmpMonitor1.monitorId
                        openIcmpMonitor1.monitorName shouldBe icmpMonitor1.name
                        openIcmpMonitor1.isMonitorEnabled shouldBe icmpMonitor1.enabled
                        openIcmpMonitor1.status shouldBe IncidentStatus.ONGOING
                        openIcmpMonitor1.startedAt shouldBe openDownIcmpMonitor1.startedAt
                        openIcmpMonitor1.endedAt shouldBe null
                        openIcmpMonitor1.updatedAt shouldBe openDownIcmpMonitor1.updatedAt
                        openIcmpMonitor1.incidentType shouldBe IncidentType.ICMP
                        openIcmpMonitor1.details shouldBe null
                    }

                    incidentsWithoutResolved.forOne { openTcpMonitor2 ->
                        openTcpMonitor2.monitorId shouldBe openDownTcpMonitor2.monitorId
                        openTcpMonitor2.monitorName shouldBe tcpMonitor2.name
                        openTcpMonitor2.isMonitorEnabled shouldBe tcpMonitor2.enabled
                        openTcpMonitor2.status shouldBe IncidentStatus.ONGOING
                        openTcpMonitor2.startedAt shouldBe openDownTcpMonitor2.startedAt
                        openTcpMonitor2.endedAt shouldBe null
                        openTcpMonitor2.updatedAt shouldBe openDownTcpMonitor2.updatedAt
                        openTcpMonitor2.incidentType shouldBe IncidentType.TCP
                        openTcpMonitor2.details shouldBe openDownTcpMonitor2.error
                    }

                    incidentsWithoutResolved.forOne { openTcpMonitor1 ->
                        openTcpMonitor1.monitorId shouldBe openDownTcpMonitor1.monitorId
                        openTcpMonitor1.monitorName shouldBe tcpMonitor1.name
                        openTcpMonitor1.isMonitorEnabled shouldBe tcpMonitor1.enabled
                        openTcpMonitor1.status shouldBe IncidentStatus.ONGOING
                        openTcpMonitor1.startedAt shouldBe openDownTcpMonitor1.startedAt
                        openTcpMonitor1.endedAt shouldBe null
                        openTcpMonitor1.updatedAt shouldBe openDownTcpMonitor1.updatedAt
                        openTcpMonitor1.incidentType shouldBe IncidentType.TCP
                        openTcpMonitor1.details shouldBe null
                    }

                    incidentsWithoutResolved.forOne { openDnsMonitor2 ->
                        openDnsMonitor2.monitorId shouldBe openDownDnsMonitor2.monitorId
                        openDnsMonitor2.monitorName shouldBe dnsMonitor2.name
                        openDnsMonitor2.isMonitorEnabled shouldBe dnsMonitor2.enabled
                        openDnsMonitor2.status shouldBe IncidentStatus.ONGOING
                        openDnsMonitor2.startedAt shouldBe openDownDnsMonitor2.startedAt
                        openDnsMonitor2.endedAt shouldBe null
                        openDnsMonitor2.updatedAt shouldBe openDownDnsMonitor2.updatedAt
                        openDnsMonitor2.incidentType shouldBe IncidentType.DNS
                        openDnsMonitor2.details shouldBe openDownDnsMonitor2.error
                    }

                    incidentsWithoutResolved.forOne { openDnsMonitor1 ->
                        openDnsMonitor1.monitorId shouldBe openDownDnsMonitor1.monitorId
                        openDnsMonitor1.monitorName shouldBe dnsMonitor1.name
                        openDnsMonitor1.isMonitorEnabled shouldBe dnsMonitor1.enabled
                        openDnsMonitor1.status shouldBe IncidentStatus.ONGOING
                        openDnsMonitor1.startedAt shouldBe openDownDnsMonitor1.startedAt
                        openDnsMonitor1.endedAt shouldBe null
                        openDnsMonitor1.updatedAt shouldBe openDownDnsMonitor1.updatedAt
                        openDnsMonitor1.incidentType shouldBe IncidentType.DNS
                        openDnsMonitor1.details shouldBe null
                    }
                }
            }

            `when`("it is called with an explicit period") {

                then("it should ignore the incidents out of that period") {

                    val httpMonitor1 = createHttpMonitor(httpMonitorRepository)
                    val httpMonitor2 = createHttpMonitor(httpMonitorRepository)
                    val pushMonitor1 = createPushMonitor(pushMonitorRepository)
                    val pushMonitor2 = createPushMonitor(pushMonitorRepository)
                    val icmpMonitor1 = createIcmpMonitor(icmpMonitorRepository)
                    val icmpMonitor2 = createIcmpMonitor(icmpMonitorRepository)

                    val openDownHttpMonitor1 = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownPushMonitor1 = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openInvalidMonitor1 = createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(4),
                        endedAt = null,
                    )
                    createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(10),
                        endedAt = getCurrentTimestamp().minusDays(5),
                    )

                    val openDownHttpMonitor2 = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownHttpMonitor2 = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(1),
                        endedAt = getCurrentTimestamp().minusHours(4),
                    )

                    val openDownPushMonitor2 = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownPushMonitor2 = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(1),
                        endedAt = getCurrentTimestamp().minusHours(4),
                    )

                    val openInvalidMonitor2 = createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(4),
                        endedAt = null,
                        error = "something"
                    )
                    createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(10),
                        endedAt = getCurrentTimestamp().minusDays(5),
                    )

                    val openDownIcmpMonitor1 = createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownIcmpMonitor2 = createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownIcmpMonitor2 = createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(1),
                        endedAt = getCurrentTimestamp().minusHours(4),
                    )

                    val tcpMonitor1 = createTcpMonitor(tcpMonitorRepository)
                    val tcpMonitor2 = createTcpMonitor(tcpMonitorRepository)
                    val openDownTcpMonitor1 = createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownTcpMonitor2 = createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownTcpMonitor2 = createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(1),
                        endedAt = getCurrentTimestamp().minusHours(4),
                    )

                    val dnsMonitor1 = createDnsMonitor(dnsMonitorRepository)
                    val dnsMonitor2 = createDnsMonitor(dnsMonitorRepository)
                    val openDownDnsMonitor1 = createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownDnsMonitor2 = createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    val resolvedDownDnsMonitor2 = createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(1),
                        endedAt = getCurrentTimestamp().minusHours(4),
                    )

                    val incidentsInTheLast2Days = incidentRepository.getIncidents(
                        period = Duration.ofDays(2),
                        includeResolved = true,
                    )
                    incidentsInTheLast2Days shouldHaveSize 17

                    incidentsInTheLast2Days.forOne { resolvedHttpMonitor2 ->
                        resolvedHttpMonitor2.monitorId shouldBe resolvedDownHttpMonitor2.monitorId
                        resolvedHttpMonitor2.incidentType shouldBe IncidentType.HTTP
                        resolvedHttpMonitor2.startedAt shouldBe resolvedDownHttpMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openHttpMonitor2 ->
                        openHttpMonitor2.monitorId shouldBe openDownHttpMonitor2.monitorId
                        openHttpMonitor2.incidentType shouldBe IncidentType.HTTP
                        openHttpMonitor2.startedAt shouldBe openDownHttpMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openHttpMonitor1 ->
                        openHttpMonitor1.monitorId shouldBe openDownHttpMonitor1.monitorId
                        openHttpMonitor1.incidentType shouldBe IncidentType.HTTP
                        openHttpMonitor1.startedAt shouldBe openDownHttpMonitor1.startedAt
                    }

                    incidentsInTheLast2Days.forOne { resolvedPushMonitor2 ->
                        resolvedPushMonitor2.monitorId shouldBe resolvedDownPushMonitor2.monitorId
                        resolvedPushMonitor2.incidentType shouldBe IncidentType.PUSH
                        resolvedPushMonitor2.startedAt shouldBe resolvedDownPushMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openPushMonitor2 ->
                        openPushMonitor2.monitorId shouldBe openDownPushMonitor2.monitorId
                        openPushMonitor2.incidentType shouldBe IncidentType.PUSH
                        openPushMonitor2.startedAt shouldBe openDownPushMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openPushMonitor1 ->
                        openPushMonitor1.monitorId shouldBe openDownPushMonitor1.monitorId
                        openPushMonitor1.incidentType shouldBe IncidentType.PUSH
                        openPushMonitor1.startedAt shouldBe openDownPushMonitor1.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openInvalidSSLMonitor1 ->
                        openInvalidSSLMonitor1.monitorId shouldBe openInvalidMonitor1.monitorId
                        openInvalidSSLMonitor1.incidentType shouldBe IncidentType.SSL
                        openInvalidSSLMonitor1.startedAt shouldBe openInvalidMonitor1.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openInvalidSSLMonitor2 ->
                        openInvalidSSLMonitor2.monitorId shouldBe openInvalidMonitor2.monitorId
                        openInvalidSSLMonitor2.incidentType shouldBe IncidentType.SSL
                        openInvalidSSLMonitor2.startedAt shouldBe openInvalidMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { resolvedIcmpMonitor2 ->
                        resolvedIcmpMonitor2.monitorId shouldBe resolvedDownIcmpMonitor2.monitorId
                        resolvedIcmpMonitor2.incidentType shouldBe IncidentType.ICMP
                        resolvedIcmpMonitor2.startedAt shouldBe resolvedDownIcmpMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openIcmpMonitor2 ->
                        openIcmpMonitor2.monitorId shouldBe openDownIcmpMonitor2.monitorId
                        openIcmpMonitor2.incidentType shouldBe IncidentType.ICMP
                        openIcmpMonitor2.startedAt shouldBe openDownIcmpMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openIcmpMonitor1 ->
                        openIcmpMonitor1.monitorId shouldBe openDownIcmpMonitor1.monitorId
                        openIcmpMonitor1.incidentType shouldBe IncidentType.ICMP
                        openIcmpMonitor1.startedAt shouldBe openDownIcmpMonitor1.startedAt
                    }

                    incidentsInTheLast2Days.forOne { resolvedTcpMonitor2 ->
                        resolvedTcpMonitor2.monitorId shouldBe resolvedDownTcpMonitor2.monitorId
                        resolvedTcpMonitor2.incidentType shouldBe IncidentType.TCP
                        resolvedTcpMonitor2.startedAt shouldBe resolvedDownTcpMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openTcpMonitor2 ->
                        openTcpMonitor2.monitorId shouldBe openDownTcpMonitor2.monitorId
                        openTcpMonitor2.incidentType shouldBe IncidentType.TCP
                        openTcpMonitor2.startedAt shouldBe openDownTcpMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openTcpMonitor1 ->
                        openTcpMonitor1.monitorId shouldBe openDownTcpMonitor1.monitorId
                        openTcpMonitor1.incidentType shouldBe IncidentType.TCP
                        openTcpMonitor1.startedAt shouldBe openDownTcpMonitor1.startedAt
                    }

                    incidentsInTheLast2Days.forOne { resolvedDnsMonitor2 ->
                        resolvedDnsMonitor2.monitorId shouldBe resolvedDownDnsMonitor2.monitorId
                        resolvedDnsMonitor2.incidentType shouldBe IncidentType.DNS
                        resolvedDnsMonitor2.startedAt shouldBe resolvedDownDnsMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openDnsMonitor2 ->
                        openDnsMonitor2.monitorId shouldBe openDownDnsMonitor2.monitorId
                        openDnsMonitor2.incidentType shouldBe IncidentType.DNS
                        openDnsMonitor2.startedAt shouldBe openDownDnsMonitor2.startedAt
                    }

                    incidentsInTheLast2Days.forOne { openDnsMonitor1 ->
                        openDnsMonitor1.monitorId shouldBe openDownDnsMonitor1.monitorId
                        openDnsMonitor1.incidentType shouldBe IncidentType.DNS
                        openDnsMonitor1.startedAt shouldBe openDownDnsMonitor1.startedAt
                    }
                }
            }

            `when`("it is called with an explicit monitorId") {

                then("it should return the incident of that monitor only") {

                    val httpMonitor1 = createHttpMonitor(httpMonitorRepository)
                    val httpMonitor2 = createHttpMonitor(httpMonitorRepository, enabled = false)
                    val pushMonitor1 = createPushMonitor(pushMonitorRepository)
                    val pushMonitor2 = createPushMonitor(pushMonitorRepository, enabled = false)
                    val icmpMonitor1 = createIcmpMonitor(icmpMonitorRepository)
                    val icmpMonitor2 = createIcmpMonitor(icmpMonitorRepository, enabled = false)
                    val tcpMonitor1 = createTcpMonitor(tcpMonitorRepository)
                    val tcpMonitor2 = createTcpMonitor(tcpMonitorRepository, enabled = false)

                    val dnsMonitor1 = createDnsMonitor(dnsMonitorRepository)
                    val dnsMonitor2 = createDnsMonitor(dnsMonitorRepository, enabled = false)

                    val openDownHttpMonitor1 = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openInvalidMonitor1 = createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(4),
                        endedAt = null,
                    )
                    createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor1.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(10),
                        endedAt = getCurrentTimestamp().minusDays(5),
                    )

                    val openDownPushMonitor1 = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )

                    val openDownHttpMonitor2 = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openInvalidMonitor2 = createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(4),
                        endedAt = null,
                        error = "something"
                    )
                    createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor2.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusDays(10),
                        endedAt = getCurrentTimestamp().minusDays(5),
                    )

                    val openDownPushMonitor2 = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pushMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )

                    val openDownIcmpMonitor1 = createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownIcmpMonitor2 = createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    createIcmpUptimeEventRecord(
                        dslContext,
                        monitorId = icmpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )

                    val openDownTcpMonitor1 = createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownTcpMonitor2 = createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )

                    val openDownDnsMonitor1 = createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                    )
                    createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor1.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )
                    val openDownDnsMonitor2 = createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(3),
                        endedAt = null,
                        error = "sh#t happened"
                    )
                    createDnsUptimeEventRecord(
                        dslContext,
                        monitorId = dnsMonitor2.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusDays(6),
                        endedAt = getCurrentTimestamp().minusDays(4),
                    )

                    val incidentsOfHttpMonitor1 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = httpMonitor1.id,
                    )
                    incidentsOfHttpMonitor1 shouldHaveSize 2

                    incidentsOfHttpMonitor1.forOne { openMonitor1 ->
                        openMonitor1.monitorId shouldBe openDownHttpMonitor1.monitorId
                        openMonitor1.status shouldBe IncidentStatus.ONGOING
                        openMonitor1.incidentType shouldBe IncidentType.HTTP
                    }

                    incidentsOfHttpMonitor1.forOne { openInvalidSSLMonitor1 ->
                        openInvalidSSLMonitor1.monitorId shouldBe openInvalidMonitor1.monitorId
                        openInvalidSSLMonitor1.status shouldBe IncidentStatus.ONGOING
                        openInvalidSSLMonitor1.incidentType shouldBe IncidentType.SSL
                    }

                    val incidentsOfPushMonitor1 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = pushMonitor1.id,
                    )
                    incidentsOfPushMonitor1 shouldHaveSize 1

                    incidentsOfPushMonitor1.forOne { openMonitor1 ->
                        openMonitor1.monitorId shouldBe openDownPushMonitor1.monitorId
                        openMonitor1.status shouldBe IncidentStatus.ONGOING
                        openMonitor1.incidentType shouldBe IncidentType.PUSH
                    }

                    // Should return events for the disabled monitor as well
                    val incidentsOfHttpMonitor2 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = httpMonitor2.id,
                    )

                    incidentsOfHttpMonitor2 shouldHaveSize 2

                    incidentsOfHttpMonitor2.forOne { openMonitor2 ->
                        openMonitor2.monitorId shouldBe openDownHttpMonitor2.monitorId
                        openMonitor2.status shouldBe IncidentStatus.ONGOING
                        openMonitor2.incidentType shouldBe IncidentType.HTTP
                    }

                    incidentsOfHttpMonitor2.forOne { openInvalidSSLMonitor2 ->
                        openInvalidSSLMonitor2.monitorId shouldBe openInvalidMonitor2.monitorId
                        openInvalidSSLMonitor2.status shouldBe IncidentStatus.ONGOING
                        openInvalidSSLMonitor2.incidentType shouldBe IncidentType.SSL
                    }

                    val incidentsOfPushMonitor2 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = pushMonitor2.id,
                    )

                    incidentsOfPushMonitor2 shouldHaveSize 1

                    incidentsOfPushMonitor2.forOne { openMonitor2 ->
                        openMonitor2.monitorId shouldBe openDownPushMonitor2.monitorId
                        openMonitor2.status shouldBe IncidentStatus.ONGOING
                        openMonitor2.incidentType shouldBe IncidentType.PUSH
                    }

                    val incidentsOfIcmpMonitor1 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = icmpMonitor1.id,
                    )
                    incidentsOfIcmpMonitor1 shouldHaveSize 1

                    incidentsOfIcmpMonitor1.forOne { openMonitor1 ->
                        openMonitor1.monitorId shouldBe openDownIcmpMonitor1.monitorId
                        openMonitor1.status shouldBe IncidentStatus.ONGOING
                        openMonitor1.incidentType shouldBe IncidentType.ICMP
                    }

                    // Should return events for the disabled monitor as well
                    val incidentsOfIcmpMonitor2 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = icmpMonitor2.id,
                    )

                    incidentsOfIcmpMonitor2 shouldHaveSize 1

                    incidentsOfIcmpMonitor2.forOne { openMonitor2 ->
                        openMonitor2.monitorId shouldBe openDownIcmpMonitor2.monitorId
                        openMonitor2.status shouldBe IncidentStatus.ONGOING
                        openMonitor2.incidentType shouldBe IncidentType.ICMP
                    }

                    val incidentsOfTcpMonitor1 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = tcpMonitor1.id,
                    )
                    incidentsOfTcpMonitor1 shouldHaveSize 1

                    incidentsOfTcpMonitor1.forOne { openMonitor1 ->
                        openMonitor1.monitorId shouldBe openDownTcpMonitor1.monitorId
                        openMonitor1.status shouldBe IncidentStatus.ONGOING
                        openMonitor1.incidentType shouldBe IncidentType.TCP
                    }

                    // Should return events for the disabled monitor as well
                    val incidentsOfTcpMonitor2 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = tcpMonitor2.id,
                    )

                    incidentsOfTcpMonitor2 shouldHaveSize 1

                    incidentsOfTcpMonitor2.forOne { openMonitor2 ->
                        openMonitor2.monitorId shouldBe openDownTcpMonitor2.monitorId
                        openMonitor2.status shouldBe IncidentStatus.ONGOING
                        openMonitor2.incidentType shouldBe IncidentType.TCP
                    }

                    val incidentsOfDnsMonitor1 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = dnsMonitor1.id,
                    )
                    incidentsOfDnsMonitor1 shouldHaveSize 1

                    incidentsOfDnsMonitor1.forOne { openMonitor1 ->
                        openMonitor1.monitorId shouldBe openDownDnsMonitor1.monitorId
                        openMonitor1.status shouldBe IncidentStatus.ONGOING
                        openMonitor1.incidentType shouldBe IncidentType.DNS
                    }

                    // Should return events for the disabled monitor as well
                    val incidentsOfDnsMonitor2 = incidentRepository.getIncidents(
                        includeResolved = false,
                        monitorId = dnsMonitor2.id,
                    )

                    incidentsOfDnsMonitor2 shouldHaveSize 1

                    incidentsOfDnsMonitor2.forOne { openMonitor2 ->
                        openMonitor2.monitorId shouldBe openDownDnsMonitor2.monitorId
                        openMonitor2.status shouldBe IncidentStatus.ONGOING
                        openMonitor2.incidentType shouldBe IncidentType.DNS
                    }
                }
            }
        }

        given("the incidents of a Docker monitor") {

            `when`("the image of the container is known") {

                then("it should be appended to the error as a detail") {
                    val monitor = createDockerMonitor(dockerMonitorRepository)
                    createDockerUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                        error = "The container exited (137)",
                        image = "nginx:1.27",
                    )

                    incidentRepository.getIncidents(monitorId = monitor.id, includeResolved = true)
                        .shouldHaveSize(1)
                        .first()
                        .details shouldBe "The container exited (137) · Image: nginx:1.27"
                }
            }

            `when`("the image of the container is unknown") {

                then("the details should be the error alone") {
                    val monitor = createDockerMonitor(dockerMonitorRepository)
                    createDockerUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                        error = "The Docker host \"local\" cannot be reached: connection refused",
                    )

                    incidentRepository.getIncidents(monitorId = monitor.id, includeResolved = true)
                        .shouldHaveSize(1)
                        .first()
                        .details shouldBe "The Docker host \"local\" cannot be reached: connection refused"
                }
            }
        }

        given("the getIncidentsOfMonitorBetween() method") {

            `when`("the monitor has incidents before, during and after the period") {
                val monitor = createHttpMonitor(httpMonitorRepository, enabled = false)
                val otherMonitor = createHttpMonitor(httpMonitorRepository)
                val now = getCurrentTimestamp()
                val from = now.minusHours(10)
                val to = now.minusHours(2)
                fun incident(startedAt: OffsetDateTime, endedAt: OffsetDateTime?, error: String) =
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = startedAt,
                        endedAt = endedAt,
                        error = error,
                    )
                incident(now.minusHours(14), now.minusHours(12), "resolved before the period")
                incident(now.minusHours(1), null, "started after the period")
                incident(now.minusHours(11), now.minusHours(9), "ended in the period")
                incident(now.minusHours(5), now.minusHours(4), "within the period")
                incident(now.minusHours(3), null, "ongoing since the period")
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    status = UptimeStatus.UP,
                    startedAt = now.minusHours(9),
                    endedAt = now.minusHours(5),
                )
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = otherMonitor.id,
                    status = UptimeStatus.DOWN,
                    startedAt = now.minusHours(5),
                    endedAt = null,
                )

                then("only the incidents of the monitor open during the period are returned, the earliest first") {
                    incidentRepository.getIncidentsOfMonitorBetween(IncidentType.HTTP, monitor.id, from, to)
                        .map { it.details } shouldBe listOf(
                        "ended in the period",
                        "within the period",
                        "ongoing since the period",
                    )
                }

                then("without the end of the period, the ones started since then are returned too") {
                    incidentRepository.getIncidentsOfMonitorBetween(IncidentType.HTTP, monitor.id, from, null)
                        .map { it.details } shouldBe listOf(
                        "ended in the period",
                        "within the period",
                        "ongoing since the period",
                        "started after the period",
                    )
                }
            }
        }

        given("the getLatestResolvedIncidents() method") {

            `when`("there are incidents of different types, states and monitors") {

                then("it should return the latest ones resolved in the period, but only as many as requested") {
                    val now = getCurrentTimestamp()
                    val httpMonitor = createHttpMonitor(httpMonitorRepository, monitorName = "HTTP")
                    val tcpMonitor = createTcpMonitor(tcpMonitorRepository, monitorName = "TCP")
                    val pausedMonitor = createPushMonitor(pushMonitorRepository, enabled = false)
                    // Resolved in the period, in this order
                    createSSLEventRecord(
                        dslContext,
                        monitorId = httpMonitor.id,
                        status = SslStatus.INVALID,
                        startedAt = now.minusHours(10),
                        endedAt = now.minusHours(1),
                    )
                    createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusHours(3),
                        endedAt = now.minusHours(2),
                    )
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusHours(5),
                        endedAt = now.minusHours(4),
                    )
                    // Left out, as it's the oldest one over the limit
                    createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusHours(7),
                        endedAt = now.minusHours(6),
                    )
                    // Left out, as it's still ongoing
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = httpMonitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusMinutes(30),
                        endedAt = null,
                    )
                    // Left out, as it was resolved before the period
                    createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = tcpMonitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusDays(3),
                        endedAt = now.minusDays(2),
                    )
                    // Left out, as the monitor is paused, just like from the rest of the incidents
                    createPushUptimeEventRecord(
                        dslContext,
                        monitorId = pausedMonitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusMinutes(50),
                        endedAt = now.minusMinutes(40),
                    )

                    val incidents = incidentRepository.getLatestResolvedIncidents(Duration.ofDays(1), limit = 3)

                    incidents.map { it.incidentType to it.monitorName } shouldBe listOf(
                        IncidentType.SSL to "HTTP",
                        IncidentType.TCP to "TCP",
                        IncidentType.HTTP to "HTTP",
                    )
                    incidents.forAll { it.status shouldBe IncidentStatus.RESOLVED }
                }
            }

            `when`("a type has more incidents resolved in the period than the limit") {

                then("every type should be cut to its latest ones, and the whole list to the latest ones of all") {
                    val now = getCurrentTimestamp()
                    // The first type of the union, so a limit applied to the wrong part of the query would show up
                    val httpMonitor = createHttpMonitor(httpMonitorRepository, monitorName = "HTTP")
                    // The last uptime type of the union
                    val dockerMonitor = createDockerMonitor(dockerMonitorRepository, monitorName = "Docker")
                    // Not in the order they were resolved, so the order of the rows can't help
                    listOf(3L, 1L, 5L, 2L).forEach { endedHoursAgo ->
                        createHttpUptimeEventRecord(
                            dslContext,
                            monitorId = httpMonitor.id,
                            status = UptimeStatus.DOWN,
                            startedAt = now.minusHours(endedHoursAgo).minusMinutes(10),
                            endedAt = now.minusHours(endedHoursAgo),
                        )
                    }
                    createDockerUptimeEventRecord(
                        dslContext,
                        monitorId = dockerMonitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusMinutes(100),
                        endedAt = now.minusMinutes(90),
                    )

                    val incidents = incidentRepository.getLatestResolvedIncidents(Duration.ofDays(1), limit = 3)

                    incidents shouldHaveSize 3
                    incidents[0].incidentType shouldBe IncidentType.HTTP
                    incidents[0].endedAt shouldBe now.minusHours(1)
                    incidents[1].incidentType shouldBe IncidentType.DOCKER
                    incidents[1].endedAt shouldBe now.minusMinutes(90)
                    incidents[2].incidentType shouldBe IncidentType.HTTP
                    incidents[2].endedAt shouldBe now.minusHours(2)
                }
            }

            `when`("the SSL incidents are left out") {

                then("only the uptime incidents should be returned, both by it and by getIncidents()") {
                    val now = getCurrentTimestamp()
                    val monitor = createHttpMonitor(httpMonitorRepository)
                    listOf(null, now.minusHours(1)).forEach { endedAt ->
                        createHttpUptimeEventRecord(
                            dslContext,
                            monitorId = monitor.id,
                            status = UptimeStatus.DOWN,
                            startedAt = now.minusHours(2),
                            endedAt = endedAt,
                        )
                        createSSLEventRecord(
                            dslContext,
                            monitorId = monitor.id,
                            status = SslStatus.INVALID,
                            startedAt = now.minusHours(2),
                            endedAt = endedAt,
                        )
                    }

                    incidentRepository
                        .getLatestResolvedIncidents(Duration.ofDays(1), limit = 3, includeSslIncidents = false)
                        .map { it.incidentType to it.status } shouldBe
                        listOf(IncidentType.HTTP to IncidentStatus.RESOLVED)
                    incidentRepository
                        .getIncidents(includeResolved = false, includeSslIncidents = false)
                        .map { it.incidentType to it.status } shouldBe
                        listOf(IncidentType.HTTP to IncidentStatus.ONGOING)
                    // Both of them are included by default
                    incidentRepository.getIncidents(includeResolved = true) shouldHaveSize 4
                }
            }

            `when`("there isn't any resolved incident") {

                then("it should return an empty list") {
                    incidentRepository.getLatestResolvedIncidents(Duration.ofDays(1), limit = 3).shouldBeEmpty()
                }
            }
        }

        given("the eventId of the incidents") {

            `when`("there are uptime and SSL incidents of a monitor") {

                then("each incident should carry the ID of its own event") {
                    val monitor = createHttpMonitor(httpMonitorRepository)
                    val uptimeEvent = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                    )
                    val sslEvent = createSSLEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                    )

                    incidentRepository.getIncidents(monitorId = monitor.id, includeResolved = true)
                        .associate { it.incidentType to it.eventId } shouldBe mapOf(
                        IncidentType.HTTP to uptimeEvent.id,
                        IncidentType.SSL to sslEvent.id,
                    )
                }
            }
        }

        given("the getIncident() method") {

            `when`("the event is an ongoing uptime incident") {

                then("it should be returned, the same way as the lists return it") {
                    val monitor = createHttpMonitor(httpMonitorRepository)
                    val event = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                        error = "Connection refused",
                    )

                    val incident = incidentRepository.getIncident(IncidentType.HTTP, event.id).shouldNotBeNull()

                    incident shouldBe incidentRepository.getIncidents(monitorId = monitor.id, includeResolved = true)
                        .single()
                    incident.status shouldBe IncidentStatus.ONGOING
                    incident.details shouldBe "Connection refused"
                }
            }

            `when`("the event is a resolved SSL incident of a monitor that has its SSL check disabled") {

                then("it should be returned regardless of the monitor's state") {
                    val monitor = createHttpMonitor(httpMonitorRepository, sslCheckEnabled = false)
                    val event = createSSLEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = SslStatus.INVALID,
                        startedAt = getCurrentTimestamp().minusHours(1),
                        endedAt = getCurrentTimestamp(),
                        error = "Certificate expired",
                    )

                    val incident = incidentRepository.getIncident(IncidentType.SSL, event.id).shouldNotBeNull()

                    incident.incidentType shouldBe IncidentType.SSL
                    incident.eventId shouldBe event.id
                    incident.status shouldBe IncidentStatus.RESOLVED
                    incident.isMonitorEnabled shouldBe false
                }
            }

            `when`("the event is an incident of a disabled monitor") {

                then("it should be returned") {
                    val monitor = createPushMonitor(pushMonitorRepository, enabled = false)
                    val event = createPushUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                    )

                    incidentRepository.getIncident(IncidentType.PUSH, event.id)
                        .shouldNotBeNull()
                        .isMonitorEnabled shouldBe false
                }
            }

            `when`("the event is an incident of a Docker monitor") {

                then("its details should contain the image, like in the lists") {
                    val monitor = createDockerMonitor(dockerMonitorRepository)
                    val event = createDockerUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                        error = "The container exited (137)",
                        image = "nginx:1.27",
                    )

                    incidentRepository.getIncident(IncidentType.DOCKER, event.id)
                        .shouldNotBeNull()
                        .details shouldBe "The container exited (137) · Image: nginx:1.27"
                }
            }

            `when`("there is an incident of every type") {

                then("each of them should be found by its own type and event ID, with its monitor's display name") {
                    val now = getCurrentTimestamp()
                    val httpMonitorId = createHttpMonitor(httpMonitorRepository, displayName = "HTTP monitor").id
                    val eventIds = mapOf(
                        IncidentType.HTTP to createHttpUptimeEventRecord(
                            dslContext,
                            monitorId = httpMonitorId,
                            status = UptimeStatus.DOWN,
                            startedAt = now,
                            endedAt = null,
                        ).id,
                        IncidentType.SSL to createSSLEventRecord(
                            dslContext,
                            monitorId = httpMonitorId,
                            status = SslStatus.INVALID,
                            startedAt = now,
                            endedAt = null,
                        ).id,
                        IncidentType.PUSH to createPushUptimeEventRecord(
                            dslContext,
                            monitorId = createPushMonitor(pushMonitorRepository, displayName = "Push monitor").id,
                            status = UptimeStatus.DOWN,
                            startedAt = now,
                            endedAt = null,
                        ).id,
                        IncidentType.ICMP to createIcmpUptimeEventRecord(
                            dslContext,
                            monitorId = createIcmpMonitor(icmpMonitorRepository, displayName = "ICMP monitor").id,
                            status = UptimeStatus.DOWN,
                            startedAt = now,
                            endedAt = null,
                        ).id,
                        IncidentType.TCP to createTcpUptimeEventRecord(
                            dslContext,
                            monitorId = createTcpMonitor(tcpMonitorRepository, displayName = "TCP monitor").id,
                            status = UptimeStatus.DOWN,
                            startedAt = now,
                            endedAt = null,
                        ).id,
                        IncidentType.DNS to createDnsUptimeEventRecord(
                            dslContext,
                            monitorId = createDnsMonitor(dnsMonitorRepository, displayName = "DNS monitor").id,
                            status = UptimeStatus.DOWN,
                            startedAt = now,
                            endedAt = null,
                        ).id,
                        IncidentType.DOCKER to createDockerUptimeEventRecord(
                            dslContext,
                            monitorId = createDockerMonitor(dockerMonitorRepository, displayName = "Docker monitor").id,
                            status = UptimeStatus.DOWN,
                            startedAt = now,
                            endedAt = null,
                        ).id,
                    )

                    // Every type is selected separately, so each of them must pick its own monitor's display name
                    val expectedDisplayNames = mapOf(
                        IncidentType.HTTP to "HTTP monitor",
                        IncidentType.SSL to "HTTP monitor",
                        IncidentType.PUSH to "Push monitor",
                        IncidentType.ICMP to "ICMP monitor",
                        IncidentType.TCP to "TCP monitor",
                        IncidentType.DNS to "DNS monitor",
                        IncidentType.DOCKER to "Docker monitor",
                    )

                    eventIds.keys shouldBe IncidentType.entries.toSet()
                    eventIds.forEach { (type, eventId) ->
                        incidentRepository.getIncident(type, eventId).shouldNotBeNull().let { incident ->
                            incident.incidentType shouldBe type
                            incident.eventId shouldBe eventId
                            incident.monitorDisplayName shouldBe expectedDisplayNames.getValue(type)
                        }
                    }
                }
            }

            `when`("the event is not an incident") {

                then("nothing should be returned") {
                    val monitor = createHttpMonitor(httpMonitorRepository)
                    val upEvent = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.UP,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                    )
                    val validSslEvent = createSSLEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = SslStatus.VALID,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                    )

                    incidentRepository.getIncident(IncidentType.HTTP, upEvent.id).shouldBeNull()
                    incidentRepository.getIncident(IncidentType.SSL, validSslEvent.id).shouldBeNull()
                }
            }

            `when`("the event ID belongs to another type of event") {

                then("nothing should be returned") {
                    val monitor = createHttpMonitor(httpMonitorRepository)
                    val event = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                    )

                    incidentRepository.getIncident(IncidentType.TCP, event.id).shouldBeNull()
                    incidentRepository.getIncident(IncidentType.HTTP, event.id + 1).shouldBeNull()
                }
            }
        }

        given("the getNotifiedIntegrations() method") {
            val opening = listOf(IntegrationID(IntegrationType.SLACK, "a"), IntegrationID(IntegrationType.EMAIL, "b"))
            val resolving = listOf(IntegrationID(IntegrationType.PAGERDUTY, "c"))

            `when`("the incident is still ongoing") {

                then("only the integrations notified about its start should be returned") {
                    val monitor = createHttpMonitor(httpMonitorRepository)
                    val event = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp(),
                        endedAt = null,
                        integrations = opening.toTypedArray(),
                    )
                    val incident = incidentRepository.getIncident(IncidentType.HTTP, event.id).shouldNotBeNull()

                    incidentRepository.getNotifiedIntegrations(incident) shouldBe NotifiedIntegrations(
                        started = opening,
                        resolved = null,
                    )
                }
            }

            `when`("the incident was resolved by an UP event") {

                then("the integrations of the UP event should be returned as the resolving ones") {
                    val now = getCurrentTimestamp()
                    val monitor = createHttpMonitor(httpMonitorRepository)
                    val otherMonitor = createHttpMonitor(httpMonitorRepository)
                    val event = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusHours(1),
                        endedAt = now,
                        integrations = opening.toTypedArray(),
                    )
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.UP,
                        startedAt = now,
                        endedAt = null,
                        integrations = resolving.toTypedArray(),
                    )
                    // Another monitor's event that started at the very same time shouldn't be picked up
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = otherMonitor.id,
                        status = UptimeStatus.UP,
                        startedAt = now,
                        endedAt = null,
                        integrations = arrayOf(IntegrationID(IntegrationType.DISCORD, "other")),
                    )
                    val incident = incidentRepository.getIncident(IncidentType.HTTP, event.id).shouldNotBeNull()

                    incidentRepository.getNotifiedIntegrations(incident) shouldBe NotifiedIntegrations(
                        started = opening,
                        resolved = resolving,
                    )
                }
            }

            `when`("an SSL incident was resolved by a WILL_EXPIRE event") {

                then("the integrations of the WILL_EXPIRE event should be returned as the resolving ones") {
                    val now = getCurrentTimestamp()
                    val monitor = createHttpMonitor(httpMonitorRepository)
                    val event = createSSLEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = SslStatus.INVALID,
                        startedAt = now.minusHours(1),
                        endedAt = now,
                        integrations = opening.toTypedArray(),
                    )
                    createSSLEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = SslStatus.WILL_EXPIRE,
                        startedAt = now,
                        endedAt = null,
                        integrations = resolving.toTypedArray(),
                    )
                    val incident = incidentRepository.getIncident(IncidentType.SSL, event.id).shouldNotBeNull()

                    incidentRepository.getNotifiedIntegrations(incident) shouldBe NotifiedIntegrations(
                        started = opening,
                        resolved = resolving,
                    )
                }
            }

            `when`("the incident was resolved, but the event that ended it can't be found") {

                then("the resolving integrations should be empty, but not null") {
                    val monitor = createHttpMonitor(httpMonitorRepository)
                    val event = createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = monitor.id,
                        status = UptimeStatus.DOWN,
                        startedAt = getCurrentTimestamp().minusHours(1),
                        endedAt = getCurrentTimestamp(),
                    )
                    val incident = incidentRepository.getIncident(IncidentType.HTTP, event.id).shouldNotBeNull()

                    incidentRepository.getNotifiedIntegrations(incident) shouldBe NotifiedIntegrations(
                        started = emptyList(),
                        resolved = emptyList(),
                    )
                }
            }
        }

        given("the type filter of the getIncidents() method") {

            fun createIncidents(): Long {
                val now = getCurrentTimestamp()
                val httpMonitor = createHttpMonitor(httpMonitorRepository)
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = httpMonitor.id,
                    status = UptimeStatus.DOWN,
                    startedAt = now,
                    endedAt = null,
                )
                createSSLEventRecord(
                    dslContext,
                    monitorId = httpMonitor.id,
                    status = SslStatus.INVALID,
                    startedAt = now,
                    endedAt = null,
                )
                createDockerUptimeEventRecord(
                    dslContext,
                    monitorId = createDockerMonitor(dockerMonitorRepository).id,
                    status = UptimeStatus.DOWN,
                    startedAt = now,
                    endedAt = null,
                )
                return httpMonitor.id
            }

            `when`("only some of the types are requested") {

                then("only the incidents of those types should be returned") {
                    createIncidents()

                    incidentRepository.getIncidents(includeResolved = true, types = setOf(IncidentType.DOCKER))
                        .map { it.incidentType } shouldBe listOf(IncidentType.DOCKER)
                    incidentRepository.getIncidents(includeResolved = true, types = setOf(IncidentType.SSL))
                        .map { it.incidentType } shouldBe listOf(IncidentType.SSL)
                    incidentRepository
                        .getIncidents(includeResolved = true, types = setOf(IncidentType.HTTP, IncidentType.DOCKER))
                        .map { it.incidentType }
                        .toSet() shouldBe setOf(IncidentType.HTTP, IncidentType.DOCKER)
                }
            }

            `when`("the types are filtered together with a monitor") {

                then("both of the filters should apply") {
                    val httpMonitorId = createIncidents()

                    incidentRepository
                        .getIncidents(
                            monitorId = httpMonitorId,
                            includeResolved = true,
                            types = setOf(IncidentType.SSL),
                        )
                        .map { it.incidentType to it.monitorId } shouldBe listOf(IncidentType.SSL to httpMonitorId)
                }
            }

            `when`("only SSL incidents are requested, but the SSL incidents are left out") {

                then("nothing should be returned") {
                    createIncidents()

                    incidentRepository.getIncidents(
                        includeResolved = true,
                        includeSslIncidents = false,
                        types = setOf(IncidentType.SSL),
                    ).shouldBeEmpty()
                }
            }

            `when`("no types are requested at all") {

                then("nothing should be returned") {
                    createIncidents()

                    incidentRepository.getIncidents(includeResolved = true, types = emptySet()).shouldBeEmpty()
                }
            }
        }
        given("the getIncidentsPage() and fetchIncidentsInBatches() methods") {

            fun listFilter(includeDisabled: Boolean = false, type: IncidentType? = null, name: String? = null) =
                IncidentListFilter(
                    monitorId = null,
                    from = getCurrentTimestamp().minusDays(7),
                    to = null,
                    includeResolved = true,
                    includeDisabled = includeDisabled,
                    type = type,
                    name = name,
                )

            fun allIncidents(filter: IncidentListFilter): List<IncidentDto> = buildList {
                incidentRepository
                    .fetchIncidentsInBatches(filter, ListDefaults.INCIDENT_SORTING, batchSize = 4) { batch, _ ->
                        addAll(batch)
                    }
            }

            `when`("there are more incidents than a page can hold") {
                val now = getCurrentTimestamp()
                val alpha = createHttpMonitor(httpMonitorRepository, monitorName = "alpha")
                val bravo = createTcpMonitor(tcpMonitorRepository, monitorName = "bravo")
                (1L..3L).forEach { hours ->
                    createHttpUptimeEventRecord(
                        dslContext,
                        monitorId = alpha.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusHours(hours * 2),
                        endedAt = now.minusHours(hours * 2 - 1),
                    )
                    createTcpUptimeEventRecord(
                        dslContext,
                        monitorId = bravo.id,
                        status = UptimeStatus.DOWN,
                        startedAt = now.minusHours(hours * 2 + 1),
                        endedAt = now.minusHours(hours * 2),
                    )
                }
                val sorting = ListDefaults.INCIDENT_SORTING

                then("every incident should be returned, in the order of the pages") {
                    val all = allIncidents(listFilter())
                    val walked = (1..3).flatMap { page ->
                        incidentRepository.getIncidentsPage(listFilter(), sorting, PageRequest(page, 2)).result
                    }

                    all shouldHaveSize 6
                    all shouldBe walked
                    all.map { it.startedAt } shouldBe all.map { it.startedAt }.sortedDescending()
                }

                then("only a single batch of them should be fetched at a time") {
                    // The query of the cursors has one too, but without a name
                    val namedCursor = DSL.field("name", String::class.java).ne("")
                    val sizesAndOpenCursors = buildList {
                        incidentRepository.fetchIncidentsInBatches(listFilter(), sorting, batchSize = 4) { batch, ctx ->
                            add(batch.size to ctx.fetchCount(DSL.table("pg_cursors"), namedCursor))
                        }
                    }

                    sizesAndOpenCursors.map { it.first } shouldBe listOf(4, 2)
                    // The rest of them are still in the database at the first batch
                    sizesAndOpenCursors.first().second shouldBe 1
                }

                then("the filters should be applied") {
                    allIncidents(listFilter(name = "ALP"))
                        .map { it.monitorName }
                        .toSet() shouldBe setOf("alpha")
                    allIncidents(listFilter(type = IncidentType.TCP))
                        .map { it.incidentType }
                        .toSet() shouldBe setOf(IncidentType.TCP)
                    allIncidents(listFilter().copy(includeResolved = false))
                        .shouldBeEmpty()
                }
            }

            `when`("there are incidents of disabled monitors of every type") {
                val now = getCurrentTimestamp()
                val httpMonitor = createHttpMonitor(httpMonitorRepository, enabled = false)
                val sslCheckDisabled = createHttpMonitor(httpMonitorRepository, sslCheckEnabled = false)
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = httpMonitor.id,
                    status = UptimeStatus.DOWN,
                    startedAt = now,
                    endedAt = null,
                )
                listOf(httpMonitor.id, sslCheckDisabled.id).forEach { monitorId ->
                    createSSLEventRecord(
                        dslContext,
                        monitorId = monitorId,
                        status = SslStatus.INVALID,
                        startedAt = now,
                        endedAt = null,
                    )
                }
                createPushUptimeEventRecord(
                    dslContext,
                    monitorId = createPushMonitor(pushMonitorRepository, enabled = false).id,
                    status = UptimeStatus.DOWN,
                    startedAt = now,
                    endedAt = null,
                )
                createIcmpUptimeEventRecord(
                    dslContext,
                    monitorId = createIcmpMonitor(icmpMonitorRepository, enabled = false).id,
                    status = UptimeStatus.DOWN,
                    startedAt = now,
                    endedAt = null,
                )
                createTcpUptimeEventRecord(
                    dslContext,
                    monitorId = createTcpMonitor(tcpMonitorRepository, enabled = false).id,
                    status = UptimeStatus.DOWN,
                    startedAt = now,
                    endedAt = null,
                )
                createDnsUptimeEventRecord(
                    dslContext,
                    monitorId = createDnsMonitor(dnsMonitorRepository, enabled = false).id,
                    status = UptimeStatus.DOWN,
                    startedAt = now,
                    endedAt = null,
                )
                createDockerUptimeEventRecord(
                    dslContext,
                    monitorId = createDockerMonitor(dockerMonitorRepository, enabled = false).id,
                    status = UptimeStatus.DOWN,
                    startedAt = now,
                    endedAt = null,
                )
                val sorting = ListDefaults.INCIDENT_SORTING

                then("they should be left out by default") {
                    allIncidents(listFilter()).shouldBeEmpty()
                    incidentRepository.getIncidentsPage(listFilter(), sorting, PageRequest(1, 10)).totalCount shouldBe 0
                    incidentRepository.getIncidents(includeResolved = true).shouldBeEmpty()
                }

                then("they should be returned if they are asked for, with their monitors marked as disabled") {
                    val incidents = allIncidents(listFilter(includeDisabled = true))

                    incidents.map { it.incidentType } shouldContainExactlyInAnyOrder
                        IncidentType.entries + IncidentType.SSL
                    incidents.forAll { it.isMonitorEnabled shouldBe false }
                    incidents.filter { it.incidentType == IncidentType.SSL }.map { it.monitorId }.toSet() shouldBe
                        setOf(httpMonitor.id, sslCheckDisabled.id)
                    incidentRepository
                        .getIncidentsPage(listFilter(includeDisabled = true), sorting, PageRequest(1, 10))
                        .totalCount shouldBe 8
                }
            }

            `when`("a monitor was disabled during its incident") {
                val now = getCurrentTimestamp()
                val disabled = createHttpMonitor(httpMonitorRepository, enabled = false)
                val sslCheckDisabled = createHttpMonitor(httpMonitorRepository, sslCheckEnabled = false)
                val ofDisabled = createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = disabled.id,
                    status = UptimeStatus.DOWN,
                    startedAt = now.minusDays(30),
                    updatedAt = now.minusDays(20),
                    endedAt = null,
                )
                val ofSslCheckDisabled = createSSLEventRecord(
                    dslContext,
                    monitorId = sslCheckDisabled.id,
                    status = SslStatus.INVALID,
                    startedAt = now.minusDays(30),
                    updatedAt = now.minusDays(20),
                    endedAt = null,
                )
                val ofEnabled = createTcpUptimeEventRecord(
                    dslContext,
                    monitorId = createTcpMonitor(tcpMonitorRepository).id,
                    status = UptimeStatus.DOWN,
                    startedAt = now.minusDays(30),
                    updatedAt = now.minusDays(20),
                    endedAt = null,
                )
                val expectedOfEnabled = IncidentType.TCP to ofEnabled.id
                val expectedOfDisabled =
                    listOf(IncidentType.HTTP to ofDisabled.id, IncidentType.SSL to ofSslCheckDisabled.id)
                val filter = listFilter(includeDisabled = true)

                fun identitiesOf(filter: IncidentListFilter) =
                    allIncidents(filter).map { it.incidentType to it.eventId }

                then("it should not be listed in the periods after its last update") {
                    identitiesOf(filter) shouldBe listOf(expectedOfEnabled)
                    identitiesOf(filter.copy(from = now.minusDays(19))) shouldBe listOf(expectedOfEnabled)
                    identitiesOf(filter.copy(includeResolved = false)) shouldBe listOf(expectedOfEnabled)
                    identitiesOf(filter.copy(monitorId = disabled.id, type = IncidentType.HTTP)).shouldBeEmpty()
                    incidentRepository
                        .getIncidentsPage(filter, ListDefaults.INCIDENT_SORTING, PageRequest(1, 10))
                        .totalCount shouldBe 1
                }

                then("it should be listed in the periods until its last update") {
                    identitiesOf(filter.copy(from = now.minusDays(21))) shouldContainExactlyInAnyOrder
                        expectedOfDisabled + expectedOfEnabled
                    identitiesOf(filter.copy(from = now.minusDays(25), to = now.minusDays(22)))
                        .shouldContainExactlyInAnyOrder(expectedOfDisabled + expectedOfEnabled)
                }
            }
        }

        given("the findEventIdStartedAt() method") {

            // More precise than the microseconds Postgres stores, like the timestamps of the dispatched events
            val startedAt = OffsetDateTime.of(2026, 10, 12, 10, 0, 0, 123_456_789, ZoneOffset.UTC)

            `when`("an uptime event of the monitor started at the given time") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val otherMonitor = createHttpMonitor(httpMonitorRepository)
                val event = createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    status = UptimeStatus.DOWN,
                    startedAt = startedAt,
                    endedAt = startedAt.plusMinutes(1),
                )
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    startedAt = startedAt.plusMinutes(1),
                    endedAt = null,
                )
                createHttpUptimeEventRecord(
                    dslContext,
                    monitorId = otherMonitor.id,
                    status = UptimeStatus.DOWN,
                    startedAt = startedAt,
                    endedAt = null,
                )

                then("it should return the ID of that event, even if the timestamp has a nanosecond precision") {
                    incidentRepository.findEventIdStartedAt(IncidentType.HTTP, monitor.id, startedAt) shouldBe
                        event.id
                }

                then("it should not return anything for another time, or for another type") {
                    incidentRepository.findEventIdStartedAt(IncidentType.HTTP, monitor.id, startedAt.plusSeconds(1))
                        .shouldBeNull()
                    incidentRepository.findEventIdStartedAt(IncidentType.PUSH, monitor.id, startedAt).shouldBeNull()
                }
            }

            `when`("an SSL event of the monitor started at the given time, which is not an incident") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val event = createSSLEventRecord(
                    dslContext,
                    monitorId = monitor.id,
                    status = SslStatus.WILL_EXPIRE,
                    startedAt = startedAt,
                    endedAt = null,
                )

                then("it should return the ID of that event") {
                    incidentRepository.findEventIdStartedAt(IncidentType.SSL, monitor.id, startedAt) shouldBe event.id
                }
            }
        }
    }
}
