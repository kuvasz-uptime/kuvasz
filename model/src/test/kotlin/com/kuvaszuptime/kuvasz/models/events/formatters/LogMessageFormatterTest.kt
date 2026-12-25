package com.kuvaszuptime.kuvasz.models.events.formatters

import com.kuvaszuptime.kuvasz.jooq.enums.SslStatus
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.records.DnsMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DnsUptimeEventRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DockerMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DockerUptimeEventRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.IcmpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.IcmpUptimeEventRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.MaintenanceWindowRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushUptimeEventRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.SslEventRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.TcpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.TcpUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.events.DnsMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.DnsMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.DnsRecordsChangedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerContainerRestartedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.DockerMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.HttpRedirectEvent
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowEndEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowStartEvent
import com.kuvaszuptime.kuvasz.models.events.PushMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.PushMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.SSLInvalidEvent
import com.kuvaszuptime.kuvasz.models.events.SSLValidEvent
import com.kuvaszuptime.kuvasz.models.events.SSLWillExpireEvent
import com.kuvaszuptime.kuvasz.models.events.TcpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.TcpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordType
import com.kuvaszuptime.kuvasz.models.monitor.ssl.CertificateInfo
import com.kuvaszuptime.kuvasz.models.monitor.ssl.SSLValidationError
import com.kuvaszuptime.kuvasz.util.diffToDuration
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import com.kuvaszuptime.kuvasz.util.toDurationString
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.micronaut.http.HttpStatus
import java.net.URI
import java.time.OffsetDateTime

private const val DOCKER_ERROR = "The container exited (137)"

class LogMessageFormatterTest : BehaviorSpec({

    val formatter = LogMessageFormatter

    val httpMonitor = HttpMonitorRecord()
        .setId(1111)
        .setName("test_monitor")
        .setUrl("https://test.url")
        .setSensitiveUrl(false)

    given("toFormattedMessage(event: UptimeMonitorEvent) - HTTP") {

        `when`("it gets a MonitorUpEvent without a previousEvent") {
            val event = HttpMonitorUpEvent(httpMonitor, HttpStatus.OK, 300, null)

            then("it should return the correct message") {
                val expectedMessage =
                    "✅ Your monitor \"test_monitor\" (https://test.url) is UP (200). Latency: 300ms"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("the URL is sensitive") {
            val sensitiveMonitor = httpMonitor.copy().apply { setSensitiveUrl(true) }
            val event = HttpMonitorUpEvent(sensitiveMonitor, HttpStatus.OK, 300, null)

            then("it should return the correct message") {
                val expectedMessage =
                    "✅ Your monitor \"test_monitor\" (MASKED URL) is UP (200). Latency: 300ms"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorUpEvent with a previousEvent with the same status") {
            val previousEvent = HttpUptimeEventRecord().setStatus(UptimeStatus.UP)
            val event = HttpMonitorUpEvent(httpMonitor, HttpStatus.OK, 300, previousEvent)

            then("it should return the correct message") {
                val expectedMessage =
                    "✅ Your monitor \"test_monitor\" (https://test.url) is UP (200). Latency: 300ms"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorUpEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = HttpUptimeEventRecord().setStatus(UptimeStatus.DOWN).setStartedAt(previousStartedAt)
            val event = HttpMonitorUpEvent(httpMonitor, HttpStatus.OK, 300, previousEvent)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "✅ Your monitor \"test_monitor\" (https://test.url) is UP (200). Latency: 300ms. " +
                        "Was down for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorDownEvent without a response status") {
            val event = HttpMonitorDownEvent(httpMonitor, null, Exception("uptime error"), null)

            then("it should use the error message as a reason") {
                val expectedMessage =
                    "🚨 Your monitor \"test_monitor\" (https://test.url) is DOWN. Reason: uptime error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorDownEvent without a previousEvent") {
            val event = HttpMonitorDownEvent(httpMonitor, HttpStatus.BAD_REQUEST, Exception("uptime error"), null)

            then("it should return the correct message") {
                val expectedMessage =
                    "🚨 Your monitor \"test_monitor\" (https://test.url) is DOWN (400). Reason: 400 Bad Request: " +
                        "uptime error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorDownEvent with a previousEvent with the same status") {
            val previousEvent = HttpUptimeEventRecord().setStatus(UptimeStatus.DOWN)
            val event = HttpMonitorDownEvent(
                httpMonitor,
                HttpStatus.BAD_REQUEST,
                Exception("uptime error"),
                previousEvent
            )

            then("it should return the correct message") {
                val expectedMessage =
                    "🚨 Your monitor \"test_monitor\" (https://test.url) is DOWN (400). Reason: 400 Bad Request: " +
                        "uptime error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorDownEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = HttpUptimeEventRecord().setStatus(UptimeStatus.UP).setStartedAt(previousStartedAt)
            val event = HttpMonitorDownEvent(
                httpMonitor,
                HttpStatus.BAD_REQUEST,
                Exception("uptime error"),
                previousEvent
            )

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "🚨 Your monitor \"test_monitor\" (https://test.url) is DOWN (400). Reason: 400 Bad Request: " +
                        "uptime error. Was up for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }
    }

    given("toFormattedMessage(event: RedirectEvent)") {

        `when`("it gets a RedirectEvent") {
            val event = HttpRedirectEvent(httpMonitor, URI("https://irrelevant.com"))

            then("it should return the correct message") {
                val expectedMessage = "ℹ️ Request to \"test_monitor\" (https://test.url) has been redirected " +
                    "to https://irrelevant.com"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a RedirectEvent of a monitor with a sensitive URL") {
            val sensitiveMonitor = HttpMonitorRecord().apply {
                id = 1111
                setName("sensitive_monitor")
                url = "http://test.url?token=secret"
                sensitiveUrl = true
            }
            val event = HttpRedirectEvent(sensitiveMonitor, URI("https://test.url?token=secret"))

            then("it should mask the redirect location too") {
                formatter.toFormattedMessage(event) shouldBe
                    "ℹ️ Request to \"sensitive_monitor\" (MASKED URL) has been redirected to MASKED URL"
            }
        }
    }

    given("toFormattedMessage(event: UptimeMonitorEvent) - Push") {

        val pushMonitor = PushMonitorRecord().apply {
            id = 222
            setName("test_push_monitor")
        }

        `when`("it gets a MonitorUpEvent without a previousEvent") {
            val event = PushMonitorUpEvent(pushMonitor, null)

            then("it should return the correct message") {
                val expectedMessage = "✅ Your monitor \"test_push_monitor\" is UP"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorUpEvent with a previousEvent with the same status") {
            val previousEvent = PushUptimeEventRecord().setStatus(UptimeStatus.UP)
            val event = PushMonitorUpEvent(pushMonitor, previousEvent)

            then("it should return the correct message") {
                val expectedMessage = "✅ Your monitor \"test_push_monitor\" is UP"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorUpEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = PushUptimeEventRecord().setStatus(UptimeStatus.DOWN).setStartedAt(previousStartedAt)
            val event = PushMonitorUpEvent(pushMonitor, previousEvent)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "✅ Your monitor \"test_push_monitor\" is UP. Was down for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorDownEvent without a response status") {
            val event = PushMonitorDownEvent(pushMonitor, "uptime error", null)

            then("it should use the error message as a reason") {
                val expectedMessage =
                    "🚨 Your monitor \"test_push_monitor\" is DOWN. Reason: uptime error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorDownEvent without a previousEvent") {
            val event = PushMonitorDownEvent(pushMonitor, "uptime error", null)

            then("it should return the correct message") {
                val expectedMessage = "🚨 Your monitor \"test_push_monitor\" is DOWN. Reason: uptime error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorDownEvent with a previousEvent with the same status") {
            val previousEvent = PushUptimeEventRecord().setStatus(UptimeStatus.DOWN)
            val event = PushMonitorDownEvent(pushMonitor, "uptime error", previousEvent)

            then("it should return the correct message") {
                val expectedMessage = "🚨 Your monitor \"test_push_monitor\" is DOWN. Reason: uptime error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a MonitorDownEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = PushUptimeEventRecord().setStatus(UptimeStatus.UP).setStartedAt(previousStartedAt)
            val event = PushMonitorDownEvent(pushMonitor, "uptime error", previousEvent)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "🚨 Your monitor \"test_push_monitor\" is DOWN. Reason: uptime error. " +
                        "Was up for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }
    }

    given("toFormattedMessage(event: UptimeMonitorEvent) - ICMP") {

        val icmpMonitor = IcmpMonitorRecord()
            .setId(3333L)
            .setName("test_icmp_monitor")
            .setHost("example.com")

        `when`("it gets an IcmpMonitorUpEvent without a previousEvent") {
            val event = IcmpMonitorUpEvent(icmpMonitor, null, 300, 0)

            then("it should return the correct message") {
                val expectedMessage =
                    "✅ Your monitor \"test_icmp_monitor\" is UP. Avg. latency: 300 ms. Packet loss: 0%"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an IcmpMonitorUpEvent with null latency") {
            val event = IcmpMonitorUpEvent(icmpMonitor, null, null, 50)

            then("it should return the correct message") {
                val expectedMessage =
                    "✅ Your monitor \"test_icmp_monitor\" is UP. Packet loss: 50%"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an IcmpMonitorUpEvent with a previousEvent with the same status") {
            val previousEvent = IcmpUptimeEventRecord().setStatus(UptimeStatus.UP)
            val event = IcmpMonitorUpEvent(icmpMonitor, previousEvent, 300, 0)

            then("it should return the correct message") {
                val expectedMessage =
                    "✅ Your monitor \"test_icmp_monitor\" is UP. Avg. latency: 300 ms. Packet loss: 0%"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an IcmpMonitorUpEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = IcmpUptimeEventRecord().setStatus(UptimeStatus.DOWN).setStartedAt(previousStartedAt)
            val event = IcmpMonitorUpEvent(icmpMonitor, previousEvent, 300, 0)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "✅ Your monitor \"test_icmp_monitor\" is UP. Avg. latency: 300 ms. Packet loss: 0%. " +
                        "Was down for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an IcmpMonitorDownEvent without a previousEvent") {
            val event = IcmpMonitorDownEvent(icmpMonitor, "icmp error", null, 100)

            then("it should return the correct message") {
                val expectedMessage =
                    "🚨 Your monitor \"test_icmp_monitor\" is DOWN. Reason: icmp error. Packet loss: 100%"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an IcmpMonitorDownEvent with a previousEvent with the same status") {
            val previousEvent = IcmpUptimeEventRecord().setStatus(UptimeStatus.DOWN)
            val event = IcmpMonitorDownEvent(icmpMonitor, "icmp error", previousEvent, 100)

            then("it should return the correct message") {
                val expectedMessage =
                    "🚨 Your monitor \"test_icmp_monitor\" is DOWN. Reason: icmp error. Packet loss: 100%"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an IcmpMonitorDownEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = IcmpUptimeEventRecord().setStatus(UptimeStatus.UP).setStartedAt(previousStartedAt)
            val event = IcmpMonitorDownEvent(icmpMonitor, "icmp error", previousEvent, 100)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "🚨 Your monitor \"test_icmp_monitor\" is DOWN. Reason: icmp error. Packet loss: 100%. " +
                        "Was up for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }
    }

    given("toFormattedMessage(event: UptimeMonitorEvent) - TCP") {

        val tcpMonitor = TcpMonitorRecord()
            .setId(4444L)
            .setName("test_tcp_monitor")
            .setHost("example.com")

        `when`("it gets a TcpMonitorUpEvent without a previousEvent") {
            val event = TcpMonitorUpEvent(tcpMonitor, null, 300)

            then("it should return the correct message") {
                val expectedMessage = "✅ Your monitor \"test_tcp_monitor\" is UP. Connect latency: 300 ms"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a TcpMonitorUpEvent with null latency") {
            val event = TcpMonitorUpEvent(tcpMonitor, null, null)

            then("it should return the correct message") {
                val expectedMessage = "✅ Your monitor \"test_tcp_monitor\" is UP"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a TcpMonitorUpEvent with a previousEvent with the same status") {
            val previousEvent = TcpUptimeEventRecord().setStatus(UptimeStatus.UP)
            val event = TcpMonitorUpEvent(tcpMonitor, previousEvent, 300)

            then("it should return the correct message") {
                val expectedMessage = "✅ Your monitor \"test_tcp_monitor\" is UP. Connect latency: 300 ms"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a TcpMonitorUpEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = TcpUptimeEventRecord().setStatus(UptimeStatus.DOWN).setStartedAt(previousStartedAt)
            val event = TcpMonitorUpEvent(tcpMonitor, previousEvent, 300)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "✅ Your monitor \"test_tcp_monitor\" is UP. Connect latency: 300 ms. " +
                        "Was down for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a TcpMonitorDownEvent without a previousEvent") {
            val event = TcpMonitorDownEvent(tcpMonitor, "tcp error", null)

            then("it should return the correct message") {
                val expectedMessage = "🚨 Your monitor \"test_tcp_monitor\" is DOWN. Reason: tcp error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a TcpMonitorDownEvent with a previousEvent with the same status") {
            val previousEvent = TcpUptimeEventRecord().setStatus(UptimeStatus.DOWN)
            val event = TcpMonitorDownEvent(tcpMonitor, "tcp error", previousEvent)

            then("it should return the correct message") {
                val expectedMessage = "🚨 Your monitor \"test_tcp_monitor\" is DOWN. Reason: tcp error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a TcpMonitorDownEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = TcpUptimeEventRecord().setStatus(UptimeStatus.UP).setStartedAt(previousStartedAt)
            val event = TcpMonitorDownEvent(tcpMonitor, "tcp error", previousEvent)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "🚨 Your monitor \"test_tcp_monitor\" is DOWN. Reason: tcp error. " +
                        "Was up for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }
    }

    given("toFormattedMessage(event: UptimeMonitorEvent) - Docker") {

        val dockerMonitor = DockerMonitorRecord()
            .setId(5555L)
            .setName("test_docker_monitor")
            .setDockerHost("vps-1")
            .setContainer("my-app")

        // The latency of a Docker check times the daemon, not the container, so unlike every other type it is
        // deliberately left out of the message
        `when`("it gets a DockerMonitorUpEvent without a previousEvent") {
            val event = DockerMonitorUpEvent(dockerMonitor, null, 300)

            then("it should return the correct message, without the API latency") {
                val expectedMessage = "✅ Your monitor \"test_docker_monitor\" is UP"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DockerMonitorUpEvent with a previousEvent with the same status") {
            val previousEvent = DockerUptimeEventRecord().setStatus(UptimeStatus.UP)
            val event = DockerMonitorUpEvent(dockerMonitor, previousEvent, 300)

            then("it should return the correct message") {
                val expectedMessage = "✅ Your monitor \"test_docker_monitor\" is UP"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DockerMonitorUpEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent =
                DockerUptimeEventRecord().setStatus(UptimeStatus.DOWN).setStartedAt(previousStartedAt)
            val event = DockerMonitorUpEvent(dockerMonitor, previousEvent, 300)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage = "✅ Your monitor \"test_docker_monitor\" is UP. " +
                    "Was down for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DockerMonitorDownEvent without a previousEvent") {
            val event = DockerMonitorDownEvent(dockerMonitor, DOCKER_ERROR, null)

            then("it should return the correct message") {
                val expectedMessage = "🚨 Your monitor \"test_docker_monitor\" is DOWN. Reason: $DOCKER_ERROR"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DockerMonitorDownEvent with a previousEvent with the same status") {
            val previousEvent = DockerUptimeEventRecord().setStatus(UptimeStatus.DOWN)
            val event = DockerMonitorDownEvent(dockerMonitor, DOCKER_ERROR, previousEvent)

            then("it should return the correct message") {
                val expectedMessage = "🚨 Your monitor \"test_docker_monitor\" is DOWN. Reason: $DOCKER_ERROR"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DockerMonitorDownEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent =
                DockerUptimeEventRecord().setStatus(UptimeStatus.UP).setStartedAt(previousStartedAt)
            val event = DockerMonitorDownEvent(dockerMonitor, DOCKER_ERROR, previousEvent)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage = "🚨 Your monitor \"test_docker_monitor\" is DOWN. Reason: $DOCKER_ERROR. " +
                    "Was up for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }
    }

    given("toFormattedMessage(event: UptimeMonitorEvent) - DNS") {

        val dnsMonitor = DnsMonitorRecord()
            .setId(4444L)
            .setName("test_dns_monitor")
            .setHost("example.com")

        `when`("it gets a DnsMonitorUpEvent without a previousEvent") {
            val event = DnsMonitorUpEvent(dnsMonitor, null, 300)

            then("it should return the correct message") {
                val expectedMessage = "✅ Your monitor \"test_dns_monitor\" is UP. Resolution latency: 300 ms"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DnsMonitorUpEvent with null latency") {
            val event = DnsMonitorUpEvent(dnsMonitor, null, null)

            then("it should return the correct message") {
                val expectedMessage = "✅ Your monitor \"test_dns_monitor\" is UP"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DnsMonitorUpEvent with a previousEvent with the same status") {
            val previousEvent = DnsUptimeEventRecord().setStatus(UptimeStatus.UP)
            val event = DnsMonitorUpEvent(dnsMonitor, previousEvent, 300)

            then("it should return the correct message") {
                val expectedMessage = "✅ Your monitor \"test_dns_monitor\" is UP. Resolution latency: 300 ms"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DnsMonitorUpEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = DnsUptimeEventRecord().setStatus(UptimeStatus.DOWN).setStartedAt(previousStartedAt)
            val event = DnsMonitorUpEvent(dnsMonitor, previousEvent, 300)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "✅ Your monitor \"test_dns_monitor\" is UP. Resolution latency: 300 ms. " +
                        "Was down for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DnsMonitorDownEvent without a previousEvent") {
            val event = DnsMonitorDownEvent(dnsMonitor, "dns error", null)

            then("it should return the correct message") {
                val expectedMessage = "🚨 Your monitor \"test_dns_monitor\" is DOWN. Reason: dns error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DnsMonitorDownEvent with a previousEvent with the same status") {
            val previousEvent = DnsUptimeEventRecord().setStatus(UptimeStatus.DOWN)
            val event = DnsMonitorDownEvent(dnsMonitor, "dns error", previousEvent)

            then("it should return the correct message") {
                val expectedMessage = "🚨 Your monitor \"test_dns_monitor\" is DOWN. Reason: dns error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets a DnsMonitorDownEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = DnsUptimeEventRecord().setStatus(UptimeStatus.UP).setStartedAt(previousStartedAt)
            val event = DnsMonitorDownEvent(dnsMonitor, "dns error", previousEvent)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "🚨 Your monitor \"test_dns_monitor\" is DOWN. Reason: dns error. " +
                        "Was up for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }
    }

    given("toFormattedMessage(event: DnsRecordsChangedEvent)") {
        val monitor = DnsMonitorRecord().setId(5555L).setName("drift_monitor")

        `when`("it gets a DnsRecordsChangedEvent") {
            val event = DnsRecordsChangedEvent(
                monitor = monitor,
                previousRecords = mapOf(DnsRecordType.A to listOf("1.1.1.1")),
                currentRecords = mapOf(DnsRecordType.A to listOf("2.2.2.2")),
            )

            then("it should return the correct message") {
                formatter.toFormattedMessage(event) shouldBe
                    "ℹ️ DNS records changed for monitor \"drift_monitor\". A: [1.1.1.1] → [2.2.2.2]"
            }
        }
    }

    given("toFormattedMessage(event: DockerContainerRestartedEvent)") {
        `when`("it gets a DockerContainerRestartedEvent") {
            val event = DockerContainerRestartedEvent(
                monitor = DockerMonitorRecord().setId(7777L).setName("restart_monitor"),
                previousRestartCount = 2,
                currentRestartCount = 5,
            )

            then("it should return the correct message") {
                formatter.toFormattedMessage(event) shouldBe
                    "⚠️ The container of monitor \"restart_monitor\" has been restarted. " +
                        "Restarts since the last check: 3 (total: 5)"
            }
        }
    }

    given("toFormattedMessage(event: SSLMonitorEvent)") {

        `when`("it gets an SSLValidEvent without a previousEvent") {
            val event = SSLValidEvent(httpMonitor, generateCertificateInfo(), null)

            then("it should return the correct message") {
                val expectedMessage =
                    "\uD83D\uDD12️ Your site \"test_monitor\" (https://test.url) has a VALID certificate"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an SSLValidEvent with a previousEvent with the same status") {
            val previousEvent = SslEventRecord().setStatus(SslStatus.VALID)
            val event = SSLValidEvent(httpMonitor, generateCertificateInfo(), previousEvent)

            then("it should return the correct message") {
                val expectedMessage =
                    "\uD83D\uDD12️ Your site \"test_monitor\" (https://test.url) has a VALID certificate"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an SSLValidEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = SslEventRecord().setStatus(SslStatus.INVALID).setStartedAt(previousStartedAt)
            val event = SSLValidEvent(httpMonitor, generateCertificateInfo(), previousEvent)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "\uD83D\uDD12️ Your site \"test_monitor\" (https://test.url) has a VALID certificate. " +
                        "Was INVALID for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an SSLInvalidEvent without a previousEvent") {
            val event = SSLInvalidEvent(httpMonitor, SSLValidationError("ssl error"), null)

            then("it should return the correct message") {
                val expectedMessage =
                    "🚨 Your site \"test_monitor\" (https://test.url) has an INVALID certificate. Reason: ssl error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an SSLInvalidEvent with a previousEvent with the same status") {
            val previousEvent = SslEventRecord().setStatus(SslStatus.INVALID)
            val event = SSLInvalidEvent(httpMonitor, SSLValidationError("ssl error"), previousEvent)

            then("it should return the correct message") {
                val expectedMessage =
                    "🚨 Your site \"test_monitor\" (https://test.url) has an INVALID certificate. Reason: ssl error"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an SSLInvalidEvent with a previousEvent with different status") {
            val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
            val previousEvent = SslEventRecord().setStatus(SslStatus.VALID).setStartedAt(previousStartedAt)
            val event = SSLInvalidEvent(httpMonitor, SSLValidationError("ssl error"), previousEvent)

            then("it should return the correct message") {
                val expectedDurationString =
                    previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                val expectedMessage =
                    "🚨 Your site \"test_monitor\" (https://test.url) has an INVALID certificate. " +
                        "Reason: ssl error. Was VALID for $expectedDurationString"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }

        `when`("it gets an SSLWillExpireEvent") {
            val event = SSLWillExpireEvent(httpMonitor, generateCertificateInfo(), null)

            then("it should return the correct message") {
                val expectedMessage =
                    "⚠️ Your SSL certificate for \"test_monitor\" will expire soon. " +
                        "Expiry date: ${event.certInfo.validTo}"
                formatter.toFormattedMessage(event) shouldBe expectedMessage
            }
        }
    }

    given("toFormattedMaintenanceMessage(event: MaintenanceWindowEvent)") {
        val window = MaintenanceWindowRecord()
            .setId(7)
            .setName("test_window")
            .setEnabled(true)

        `when`("it gets a start event with a description") {
            val event = MaintenanceWindowStartEvent(window.copy().apply { setDescription("DB upgrade") })

            then("it should join the summary and description with a dot separator") {
                formatter.toFormattedMessage(event) shouldBe
                    "🔧 Maintenance \"test_window\" has started. DB upgrade"
            }
        }

        `when`("it gets an end event without a description") {
            val event = MaintenanceWindowEndEvent(window)

            then("it should return only the summary") {
                formatter.toFormattedMessage(event) shouldBe
                    "✅ Maintenance \"test_window\" has ended"
            }
        }

        `when`("it gets an end event with a description") {
            val event = MaintenanceWindowEndEvent(window.copy().apply { setDescription("DB upgrade") })

            then("it should return only the summary, omitting the description") {
                formatter.toFormattedMessage(event) shouldBe
                    "✅ Maintenance \"test_window\" has ended"
            }
        }
    }
})

fun generateCertificateInfo(validTo: OffsetDateTime = getCurrentTimestamp().plusDays(60)) =
    CertificateInfo(validTo)
