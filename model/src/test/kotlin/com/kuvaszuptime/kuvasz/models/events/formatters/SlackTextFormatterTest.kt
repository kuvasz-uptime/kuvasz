package com.kuvaszuptime.kuvasz.models.events.formatters

import com.kuvaszuptime.kuvasz.jooq.enums.InvestigationStatus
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
import com.kuvaszuptime.kuvasz.jooq.tables.records.SslEventRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.TcpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.TcpUptimeEventRecord
import com.kuvaszuptime.kuvasz.models.IncidentType
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentNoteDto
import com.kuvaszuptime.kuvasz.models.events.DnsMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.DnsMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.DnsRecordsChangedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerContainerRestartedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.DockerMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.IncidentNoteCreatedEvent
import com.kuvaszuptime.kuvasz.models.events.IncidentNoteUpdatedEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowEndEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowStartEvent
import com.kuvaszuptime.kuvasz.models.events.PushMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.SSLInvalidEvent
import com.kuvaszuptime.kuvasz.models.events.SSLValidEvent
import com.kuvaszuptime.kuvasz.models.events.SSLWillExpireEvent
import com.kuvaszuptime.kuvasz.models.events.TcpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.TcpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordType
import com.kuvaszuptime.kuvasz.models.monitor.ssl.SSLValidationError
import com.kuvaszuptime.kuvasz.util.diffToDuration
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import com.kuvaszuptime.kuvasz.util.toDurationString
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.micronaut.http.HttpStatus
import java.time.OffsetDateTime
import java.time.ZoneOffset

private const val DOCKER_ERROR = "The container exited (137)"

class SlackTextFormatterTest : BehaviorSpec(
    {
        val formatter = SlackTextFormatter

        val monitor = HttpMonitorRecord()
            .setId(1111)
            .setName("test_monitor")
            .setUrl("https://test.url")
            .setSensitiveUrl(false)

        given("toFormattedMessage(event: UptimeMonitorEvent)") {

            `when`("it gets a MonitorUpEvent without a previousEvent") {
                val event = HttpMonitorUpEvent(monitor, HttpStatus.OK, 300, null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ *Your monitor \"test_monitor\" (https://test.url) is UP (200)*\n_Latency: 300ms_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("the URL is sensitive") {
                val sensitiveMonitor = monitor.copy().apply { setSensitiveUrl(true) }
                val event = HttpMonitorUpEvent(sensitiveMonitor, HttpStatus.OK, 300, null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ *Your monitor \"test_monitor\" (MASKED URL) is UP (200)*\n_Latency: 300ms_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("the name or the URL of the monitor has characters that Slack would interpret as markup") {
                val markupMonitor = monitor.copy().apply {
                    setName("API <!channel>")
                    setUrl("https://test.url/health?a=1&b=<2>")
                }
                val event = HttpMonitorUpEvent(markupMonitor, HttpStatus.OK, 300, null)

                then("it should escape them") {
                    val expectedMessage =
                        "✅ *Your monitor \"API &lt;!channel&gt;\" (https://test.url/health?a=1&amp;b=&lt;2&gt;) " +
                            "is UP (200)*\n_Latency: 300ms_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a MonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = HttpUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = HttpMonitorUpEvent(monitor, HttpStatus.OK, 300, previousEvent)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ *Your monitor \"test_monitor\" (https://test.url) is UP (200)*\n_Latency: 300ms_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a MonitorUpEvent with a previousEvent with different status") {
                val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
                val previousEvent = HttpUptimeEventRecord().setStatus(UptimeStatus.DOWN).setStartedAt(previousStartedAt)
                val event = HttpMonitorUpEvent(monitor, HttpStatus.OK, 300, previousEvent)

                then("it should return the correct message") {
                    val expectedDurationString =
                        previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                    val expectedMessage =
                        "✅ *Your monitor \"test_monitor\" (https://test.url) is UP (200)*\n_Latency: 300ms_\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a MonitorDownEvent without a previousEvent") {
                val event = HttpMonitorDownEvent(monitor, HttpStatus.BAD_REQUEST, Exception("uptime error"), null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "🚨 *Your monitor \"test_monitor\" (https://test.url) is DOWN (400)*\n" +
                            "_Reason: 400 Bad Request: uptime error_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a MonitorDownEvent with a previousEvent with the same status") {
                val previousEvent = HttpUptimeEventRecord().setStatus(UptimeStatus.DOWN)
                val event = HttpMonitorDownEvent(
                    monitor,
                    HttpStatus.BAD_REQUEST,
                    Exception("uptime error"),
                    previousEvent
                )

                then("it should return the correct message") {
                    val expectedMessage =
                        "🚨 *Your monitor \"test_monitor\" (https://test.url) is DOWN (400)*\n" +
                            "_Reason: 400 Bad Request: uptime error_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a MonitorDownEvent with a previousEvent with different status") {
                val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
                val previousEvent = HttpUptimeEventRecord().setStatus(UptimeStatus.UP).setStartedAt(previousStartedAt)
                val event = HttpMonitorDownEvent(
                    monitor,
                    HttpStatus.BAD_REQUEST,
                    Exception("uptime error"),
                    previousEvent
                )

                then("it should return the correct message") {
                    val expectedDurationString =
                        previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                    val expectedMessage =
                        "🚨 *Your monitor \"test_monitor\" (https://test.url) is DOWN (400)*\n" +
                            "_Reason: 400 Bad Request: uptime error_\n" +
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
                        "✅ *Your monitor \"test_icmp_monitor\" is UP*\n_Avg. latency: 300 ms_\nPacket loss: 0%"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an IcmpMonitorUpEvent with null latency") {
                val event = IcmpMonitorUpEvent(icmpMonitor, null, null, 0)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ *Your monitor \"test_icmp_monitor\" is UP*\nPacket loss: 0%"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an IcmpMonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = IcmpUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = IcmpMonitorUpEvent(icmpMonitor, previousEvent, 300, 0)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ *Your monitor \"test_icmp_monitor\" is UP*\n_Avg. latency: 300 ms_\nPacket loss: 0%"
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
                        "✅ *Your monitor \"test_icmp_monitor\" is UP*\n_Avg. latency: 300 ms_\nPacket loss: 0%\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an IcmpMonitorDownEvent without a previousEvent") {
                val event = IcmpMonitorDownEvent(icmpMonitor, "icmp error", null, 100)

                then("it should return the correct message") {
                    val expectedMessage =
                        "🚨 *Your monitor \"test_icmp_monitor\" is DOWN*\n_Reason: icmp error_\nPacket loss: 100%"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an IcmpMonitorDownEvent with a previousEvent with the same status") {
                val previousEvent = IcmpUptimeEventRecord().setStatus(UptimeStatus.DOWN)
                val event = IcmpMonitorDownEvent(icmpMonitor, "icmp error", previousEvent, 100)

                then("it should return the correct message") {
                    val expectedMessage =
                        "🚨 *Your monitor \"test_icmp_monitor\" is DOWN*\n_Reason: icmp error_\nPacket loss: 100%"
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
                        "🚨 *Your monitor \"test_icmp_monitor\" is DOWN*\n_Reason: icmp error_\nPacket loss: 100%\n" +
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
                    val expectedMessage =
                        "✅ *Your monitor \"test_tcp_monitor\" is UP*\n_Connect latency: 300 ms_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a TcpMonitorUpEvent with null latency") {
                val event = TcpMonitorUpEvent(tcpMonitor, null, null)

                then("it should return the correct message") {
                    val expectedMessage = "✅ *Your monitor \"test_tcp_monitor\" is UP*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a TcpMonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = TcpUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = TcpMonitorUpEvent(tcpMonitor, previousEvent, 300)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ *Your monitor \"test_tcp_monitor\" is UP*\n_Connect latency: 300 ms_"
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
                        "✅ *Your monitor \"test_tcp_monitor\" is UP*\n_Connect latency: 300 ms_\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a TcpMonitorDownEvent without a previousEvent") {
                val event = TcpMonitorDownEvent(tcpMonitor, "tcp error", null)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 *Your monitor \"test_tcp_monitor\" is DOWN*\n_Reason: tcp error_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a TcpMonitorDownEvent with a previousEvent with the same status") {
                val previousEvent = TcpUptimeEventRecord().setStatus(UptimeStatus.DOWN)
                val event = TcpMonitorDownEvent(tcpMonitor, "tcp error", previousEvent)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 *Your monitor \"test_tcp_monitor\" is DOWN*\n_Reason: tcp error_"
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
                        "🚨 *Your monitor \"test_tcp_monitor\" is DOWN*\n" +
                            "_Reason: tcp error_\nWas up for $expectedDurationString"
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
                    val expectedMessage = "✅ *Your monitor \"test_docker_monitor\" is UP*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DockerMonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = DockerUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = DockerMonitorUpEvent(dockerMonitor, previousEvent, 300)

                then("it should return the correct message") {
                    val expectedMessage = "✅ *Your monitor \"test_docker_monitor\" is UP*"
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
                    val expectedMessage = "✅ *Your monitor \"test_docker_monitor\" is UP*\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DockerMonitorDownEvent without a previousEvent") {
                val event = DockerMonitorDownEvent(dockerMonitor, DOCKER_ERROR, null)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 *Your monitor \"test_docker_monitor\" is DOWN*\n" +
                        "_Reason: The container exited (137)_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DockerMonitorDownEvent with a previousEvent with the same status") {
                val previousEvent = DockerUptimeEventRecord().setStatus(UptimeStatus.DOWN)
                val event = DockerMonitorDownEvent(dockerMonitor, DOCKER_ERROR, previousEvent)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 *Your monitor \"test_docker_monitor\" is DOWN*\n" +
                        "_Reason: The container exited (137)_"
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
                    val expectedMessage = "🚨 *Your monitor \"test_docker_monitor\" is DOWN*\n" +
                        "_Reason: The container exited (137)_\n" +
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
                    val expectedMessage =
                        "✅ *Your monitor \"test_dns_monitor\" is UP*\n_Resolution latency: 300 ms_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DnsMonitorUpEvent with null latency") {
                val event = DnsMonitorUpEvent(dnsMonitor, null, null)

                then("it should return the correct message") {
                    val expectedMessage = "✅ *Your monitor \"test_dns_monitor\" is UP*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DnsMonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = DnsUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = DnsMonitorUpEvent(dnsMonitor, previousEvent, 300)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ *Your monitor \"test_dns_monitor\" is UP*\n_Resolution latency: 300 ms_"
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
                        "✅ *Your monitor \"test_dns_monitor\" is UP*\n_Resolution latency: 300 ms_\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DnsMonitorDownEvent without a previousEvent") {
                val event = DnsMonitorDownEvent(dnsMonitor, "dns error", null)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 *Your monitor \"test_dns_monitor\" is DOWN*\n_Reason: dns error_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DnsMonitorDownEvent with a previousEvent with the same status") {
                val previousEvent = DnsUptimeEventRecord().setStatus(UptimeStatus.DOWN)
                val event = DnsMonitorDownEvent(dnsMonitor, "dns error", previousEvent)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 *Your monitor \"test_dns_monitor\" is DOWN*\n_Reason: dns error_"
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
                        "🚨 *Your monitor \"test_dns_monitor\" is DOWN*\n" +
                            "_Reason: dns error_\nWas up for $expectedDurationString"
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
                        "ℹ️ *DNS records changed for monitor \"drift_monitor\"*\nA: [1.1.1.1] → [2.2.2.2]"
                }
            }

            `when`("the records have characters that Slack would interpret as markup") {
                val event = DnsRecordsChangedEvent(
                    monitor = monitor,
                    previousRecords = mapOf(DnsRecordType.TXT to listOf("v=spf1 -all")),
                    currentRecords = mapOf(DnsRecordType.TXT to listOf("<https://evil.example|Reset your password>")),
                )

                then("it should escape them, so that a record can't turn into a link or a mention") {
                    formatter.toFormattedMessage(event) shouldBe
                        "ℹ️ *DNS records changed for monitor \"drift_monitor\"*\n" +
                        "TXT: [v=spf1 -all] → [&lt;https://evil.example|Reset your password&gt;]"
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
                        "⚠️ *The container of monitor \"restart_monitor\" has been restarted*\n" +
                            "Restarts since the last check: 3 (total: 5)"
                }
            }
        }

        given("toFormattedMessage(event: SSLMonitorEvent)") {

            `when`("it gets an SSLValidEvent without a previousEvent") {
                val event = SSLValidEvent(monitor, generateCertificateInfo(), null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "\uD83D\uDD12️ *Your site \"test_monitor\" (https://test.url) has a VALID certificate*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLValidEvent with a previousEvent with the same status") {
                val previousEvent = SslEventRecord().setStatus(SslStatus.VALID)
                val event = SSLValidEvent(monitor, generateCertificateInfo(), previousEvent)

                then("it should return the correct message") {
                    val expectedMessage =
                        "\uD83D\uDD12️ *Your site \"test_monitor\" (https://test.url) has a VALID certificate*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLValidEvent with a previousEvent with different status") {
                val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
                val previousEvent = SslEventRecord().setStatus(SslStatus.INVALID).setStartedAt(previousStartedAt)
                val event = SSLValidEvent(monitor, generateCertificateInfo(), previousEvent)

                then("it should return the correct message") {
                    val expectedDurationString =
                        previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                    val expectedMessage =
                        "\uD83D\uDD12️ *Your site \"test_monitor\" (https://test.url) has a VALID certificate*\n" +
                            "Was INVALID for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLInvalidEvent without a previousEvent") {
                val event = SSLInvalidEvent(monitor, SSLValidationError("ssl error"), null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "🚨 *Your site \"test_monitor\" (https://test.url) has an INVALID " +
                            "certificate*\n_Reason: ssl error_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLInvalidEvent with an error that has characters Slack would interpret as markup") {
                val event = SSLInvalidEvent(monitor, SSLValidationError("No name matching <a&b.example>"), null)

                then("it should escape them") {
                    val expectedMessage =
                        "🚨 *Your site \"test_monitor\" (https://test.url) has an INVALID " +
                            "certificate*\n_Reason: No name matching &lt;a&amp;b.example&gt;_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLInvalidEvent with a previousEvent with the same status") {
                val previousEvent = SslEventRecord().setStatus(SslStatus.INVALID)
                val event = SSLInvalidEvent(monitor, SSLValidationError("ssl error"), previousEvent)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 *Your site \"test_monitor\" (https://test.url) has an INVALID " +
                        "certificate*\n_Reason: ssl error_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLInvalidEvent with a previousEvent with different status") {
                val previousStartedAt = getCurrentTimestamp().minusMinutes(30)
                val previousEvent = SslEventRecord().setStatus(SslStatus.VALID).setStartedAt(previousStartedAt)
                val event = SSLInvalidEvent(monitor, SSLValidationError("ssl error"), previousEvent)

                then("it should return the correct message") {
                    val expectedDurationString =
                        previousEvent.startedAt.diffToDuration(event.dispatchedAt).toDurationString()
                    val expectedMessage =
                        "🚨 *Your site \"test_monitor\" (https://test.url) has an INVALID certificate*\n" +
                            "_Reason: ssl error_\nWas VALID for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLWillExpireEvent") {
                val event = SSLWillExpireEvent(monitor, generateCertificateInfo(), null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "⚠️ *Your SSL certificate for \"test_monitor\" will expire soon*\n" +
                            "_Expiry date: ${event.certInfo.validTo}_"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }
        }

        given("toFormattedMaintenanceMessage(event: MaintenanceWindowEvent)") {

            val window = MaintenanceWindowRecord()
                .setId(99)
                .setName("test_window")
                .setEnabled(true)

            `when`("it gets a start event with a description") {
                val event = MaintenanceWindowStartEvent(window.copy().apply { setDescription("Scheduled DB upgrade") })

                then("it should return the correctly formatted, bolded message with an italic description") {
                    formatter.toFormattedMessage(event) shouldBe
                        "🔧 *Maintenance \"test_window\" has started*\n_Scheduled DB upgrade_"
                }
            }

            `when`("it gets a start event without a description") {
                val event = MaintenanceWindowStartEvent(window)

                then("it should omit the description line") {
                    formatter.toFormattedMessage(event) shouldBe
                        "🔧 *Maintenance \"test_window\" has started*"
                }
            }

            `when`("its name or description has characters that Slack would interpret as markup") {
                val event = MaintenanceWindowStartEvent(
                    window.copy().apply {
                        setName("DB <primary>")
                        setDescription("<!here> upgrade & restart")
                    }
                )

                then("it should escape them") {
                    formatter.toFormattedMessage(event) shouldBe
                        "🔧 *Maintenance \"DB &lt;primary&gt;\" has started*\n_&lt;!here&gt; upgrade &amp; restart_"
                }
            }

            `when`("it gets an end event") {
                val event = MaintenanceWindowEndEvent(window)

                then("it should return the correctly formatted end message") {
                    formatter.toFormattedMessage(event) shouldBe
                        "✅ *Maintenance \"test_window\" has ended*"
                }
            }

            `when`("it gets an end event with a description") {
                val event = MaintenanceWindowEndEvent(window.copy().apply { setDescription("Scheduled DB upgrade") })

                then("it should omit the description line") {
                    formatter.toFormattedMessage(event) shouldBe
                        "✅ *Maintenance \"test_window\" has ended*"
                }
            }
        }

        given("toFormattedMessage(event: IncidentNoteEvent)") {
            val note = IncidentNoteDto(
                id = 1,
                incidentType = IncidentType.HTTP,
                eventId = 2,
                status = InvestigationStatus.IDENTIFIED,
                content = "The database is down\nRestarting it",
                timestamp = null,
                public = false,
                createdAt = getCurrentTimestamp(),
                updatedAt = getCurrentTimestamp(),
            )

            `when`("it gets a created note with a custom time") {
                val noteTime = OffsetDateTime.of(2026, 10, 12, 10, 15, 0, 0, ZoneOffset.UTC)
                val event = IncidentNoteCreatedEvent(note.copy(timestamp = noteTime))

                then("it should return the headline with the status, the time, and the content") {
                    formatter.toFormattedMessage(event) shouldBe
                        "📝 *Incident note* · _Identified_\n_Time: 2026-10-12T10:15Z_\n" +
                        "The database is down\nRestarting it"
                }
            }

            `when`("it gets an updated note without a custom time") {
                val event = IncidentNoteUpdatedEvent(note.copy(status = InvestigationStatus.RESOLVED))

                then("it should tell that the note has been updated, without a time") {
                    formatter.toFormattedMessage(event) shouldBe
                        "📝 *Incident note updated* · _Resolved_\nThe database is down\nRestarting it"
                }
            }

            `when`("it gets a note with a very long content") {
                val event = IncidentNoteCreatedEvent(note.copy(content = "a".repeat(1500)))

                then("it should truncate the content, so that the message fits the limits of the integrations") {
                    formatter.toFormattedMessage(event) shouldBe
                        "📝 *Incident note* · _Identified_\n" + "a".repeat(1000) + "... [REDACTED]"
                }
            }

            `when`("it gets a note with characters that Slack would interpret as markup") {
                val event = IncidentNoteCreatedEvent(note.copy(content = "<!channel> latency < 200ms & > 100ms"))

                then("it should escape them, so that the note neither mentions anyone, nor gets garbled") {
                    formatter.toFormattedMessage(event) shouldBe
                        "📝 *Incident note* · _Identified_\n&lt;!channel&gt; latency &lt; 200ms &amp; &gt; 100ms"
                }
            }
        }

        given("a reason that comes from outside") {
            `when`("it has characters that Slack would interpret as markup") {
                val event = PushMonitorDownEvent(
                    PushMonitorRecord().setId(6666L).setName("test_push_monitor"),
                    "<!channel> & <b>x</b>",
                    null
                )

                then("it should escape them") {
                    formatter.toFormattedMessage(event).lines()[1] shouldBe
                        "_Reason: &lt;!channel&gt; &amp; &lt;b&gt;x&lt;/b&gt;_"
                }
            }
        }

        given("escape(input: String)") {

            `when`("it gets a text with the control characters of Slack") {
                then("it should escape them, so that the text is shown as it is, even if it looks escaped already") {
                    formatter.escape("<https://example.com|link> &amp; <@U123>") shouldBe
                        "&lt;https://example.com|link&gt; &amp;amp; &lt;@U123&gt;"
                }
            }
        }

        given("strikethroughHeadline(message: String)") {

            `when`("the message has several lines") {
                then("it should strike through only the first one") {
                    val message = "🚨 *Your monitor is DOWN*\n_Reason: Boom_\nWas UP for 1h"

                    formatter.strikethroughHeadline(message) shouldBe
                        "~🚨 *Your monitor is DOWN*~\n_Reason: Boom_\nWas UP for 1h"
                }
            }

            `when`("the message has a single line") {
                then("it should strike through the whole message") {
                    formatter.strikethroughHeadline("🔧 *Maintenance has started*") shouldBe
                        "~🔧 *Maintenance has started*~"
                }
            }
        }
    }
)
