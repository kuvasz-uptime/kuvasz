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
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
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
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.IcmpMonitorUpEvent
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
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import io.micronaut.http.HttpStatus

private const val DOCKER_ERROR = "The container exited (137)"

class DiscordTextFormatterTest : BehaviorSpec(
    {
        val formatter = DiscordTextFormatter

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
                        "✅ **Your monitor \"test_monitor\" (https://test.url) is UP (200)**\n*Latency: 300ms*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("the URL is sensitive") {
                val sensitiveMonitor = monitor.copy().apply { setSensitiveUrl(true) }
                val event = HttpMonitorUpEvent(sensitiveMonitor, HttpStatus.OK, 300, null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ **Your monitor \"test_monitor\" (MASKED URL) is UP (200)**\n*Latency: 300ms*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a MonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = HttpUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = HttpMonitorUpEvent(monitor, HttpStatus.OK, 300, previousEvent)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ **Your monitor \"test_monitor\" (https://test.url) is UP (200)**\n*Latency: 300ms*"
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
                        "✅ **Your monitor \"test_monitor\" (https://test.url) is UP (200)**\n*Latency: 300ms*\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a MonitorDownEvent without a previousEvent") {
                val event = HttpMonitorDownEvent(monitor, HttpStatus.BAD_REQUEST, Exception("uptime error"), null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "🚨 **Your monitor \"test_monitor\" (https://test.url) is DOWN (400)**\n" +
                            "*Reason: 400 Bad Request: uptime error*"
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
                        "🚨 **Your monitor \"test_monitor\" (https://test.url) is DOWN (400)**\n" +
                            "*Reason: 400 Bad Request: uptime error*"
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
                        "🚨 **Your monitor \"test_monitor\" (https://test.url) is DOWN (400)**\n" +
                            "*Reason: 400 Bad Request: uptime error*\n" +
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
                        "✅ **Your monitor \"test_icmp_monitor\" is UP**\n*Avg. latency: 300 ms*\nPacket loss: 0%"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an IcmpMonitorUpEvent with null latency") {
                val event = IcmpMonitorUpEvent(icmpMonitor, null, null, 0)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ **Your monitor \"test_icmp_monitor\" is UP**\nPacket loss: 0%"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an IcmpMonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = IcmpUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = IcmpMonitorUpEvent(icmpMonitor, previousEvent, 300, 0)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ **Your monitor \"test_icmp_monitor\" is UP**\n*Avg. latency: 300 ms*\nPacket loss: 0%"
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
                        "✅ **Your monitor \"test_icmp_monitor\" is UP**\n*Avg. latency: 300 ms*\nPacket loss: 0%\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an IcmpMonitorDownEvent without a previousEvent") {
                val event = IcmpMonitorDownEvent(icmpMonitor, "icmp error", null, 100)

                then("it should return the correct message") {
                    val expectedMessage =
                        "🚨 **Your monitor \"test_icmp_monitor\" is DOWN**\n*Reason: icmp error*\nPacket loss: 100%"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an IcmpMonitorDownEvent with a previousEvent with the same status") {
                val previousEvent = IcmpUptimeEventRecord().setStatus(UptimeStatus.DOWN)
                val event = IcmpMonitorDownEvent(icmpMonitor, "icmp error", previousEvent, 100)

                then("it should return the correct message") {
                    val expectedMessage =
                        "🚨 **Your monitor \"test_icmp_monitor\" is DOWN**\n*Reason: icmp error*\nPacket loss: 100%"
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
                        "🚨 **Your monitor \"test_icmp_monitor\" is DOWN**\n" +
                            "*Reason: icmp error*\nPacket loss: 100%\n" +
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
                        "✅ **Your monitor \"test_tcp_monitor\" is UP**\n*Connect latency: 300 ms*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a TcpMonitorUpEvent with null latency") {
                val event = TcpMonitorUpEvent(tcpMonitor, null, null)

                then("it should return the correct message") {
                    val expectedMessage = "✅ **Your monitor \"test_tcp_monitor\" is UP**"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a TcpMonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = TcpUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = TcpMonitorUpEvent(tcpMonitor, previousEvent, 300)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ **Your monitor \"test_tcp_monitor\" is UP**\n*Connect latency: 300 ms*"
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
                        "✅ **Your monitor \"test_tcp_monitor\" is UP**\n*Connect latency: 300 ms*\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a TcpMonitorDownEvent without a previousEvent") {
                val event = TcpMonitorDownEvent(tcpMonitor, "tcp error", null)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 **Your monitor \"test_tcp_monitor\" is DOWN**\n*Reason: tcp error*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a TcpMonitorDownEvent with a previousEvent with the same status") {
                val previousEvent = TcpUptimeEventRecord().setStatus(UptimeStatus.DOWN)
                val event = TcpMonitorDownEvent(tcpMonitor, "tcp error", previousEvent)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 **Your monitor \"test_tcp_monitor\" is DOWN**\n*Reason: tcp error*"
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
                        "🚨 **Your monitor \"test_tcp_monitor\" is DOWN**\n" +
                            "*Reason: tcp error*\nWas up for $expectedDurationString"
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
                    val expectedMessage = "✅ **Your monitor \"test_docker_monitor\" is UP**"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DockerMonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = DockerUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = DockerMonitorUpEvent(dockerMonitor, previousEvent, 300)

                then("it should return the correct message") {
                    val expectedMessage = "✅ **Your monitor \"test_docker_monitor\" is UP**"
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
                    val expectedMessage = "✅ **Your monitor \"test_docker_monitor\" is UP**\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DockerMonitorDownEvent without a previousEvent") {
                val event = DockerMonitorDownEvent(dockerMonitor, DOCKER_ERROR, null)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 **Your monitor \"test_docker_monitor\" is DOWN**\n" +
                        "*Reason: The container exited (137)*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DockerMonitorDownEvent with a previousEvent with the same status") {
                val previousEvent = DockerUptimeEventRecord().setStatus(UptimeStatus.DOWN)
                val event = DockerMonitorDownEvent(dockerMonitor, DOCKER_ERROR, previousEvent)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 **Your monitor \"test_docker_monitor\" is DOWN**\n" +
                        "*Reason: The container exited (137)*"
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
                    val expectedMessage = "🚨 **Your monitor \"test_docker_monitor\" is DOWN**\n" +
                        "*Reason: The container exited (137)*\n" +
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
                        "✅ **Your monitor \"test_dns_monitor\" is UP**\n*Resolution latency: 300 ms*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DnsMonitorUpEvent with null latency") {
                val event = DnsMonitorUpEvent(dnsMonitor, null, null)

                then("it should return the correct message") {
                    val expectedMessage = "✅ **Your monitor \"test_dns_monitor\" is UP**"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DnsMonitorUpEvent with a previousEvent with the same status") {
                val previousEvent = DnsUptimeEventRecord().setStatus(UptimeStatus.UP)
                val event = DnsMonitorUpEvent(dnsMonitor, previousEvent, 300)

                then("it should return the correct message") {
                    val expectedMessage =
                        "✅ **Your monitor \"test_dns_monitor\" is UP**\n*Resolution latency: 300 ms*"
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
                        "✅ **Your monitor \"test_dns_monitor\" is UP**\n*Resolution latency: 300 ms*\n" +
                            "Was down for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DnsMonitorDownEvent without a previousEvent") {
                val event = DnsMonitorDownEvent(dnsMonitor, "dns error", null)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 **Your monitor \"test_dns_monitor\" is DOWN**\n*Reason: dns error*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets a DnsMonitorDownEvent with a previousEvent with the same status") {
                val previousEvent = DnsUptimeEventRecord().setStatus(UptimeStatus.DOWN)
                val event = DnsMonitorDownEvent(dnsMonitor, "dns error", previousEvent)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 **Your monitor \"test_dns_monitor\" is DOWN**\n*Reason: dns error*"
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
                        "🚨 **Your monitor \"test_dns_monitor\" is DOWN**\n" +
                            "*Reason: dns error*\nWas up for $expectedDurationString"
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
                        "ℹ️ **DNS records changed for monitor \"drift_monitor\"**\nA: \\[1.1.1.1] → \\[2.2.2.2]"
                }
            }

            `when`("a record looks like a mention or a link") {
                val event = DnsRecordsChangedEvent(
                    monitor = monitor,
                    previousRecords = mapOf(DnsRecordType.TXT to listOf("v1")),
                    currentRecords = mapOf(DnsRecordType.TXT to listOf("@everyone [login](https://evil.example)")),
                )

                then("it should neither mention anyone, nor become a link") {
                    formatter.toFormattedMessage(event).lines()[1] shouldBe
                        "TXT: \\[v1] → \\[@\u200Beveryone \\[login](https://evil.example)]"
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
                        "⚠️ **The container of monitor \"restart_monitor\" has been restarted**\n" +
                            "Restarts since the last check: 3 (total: 5)"
                }
            }
        }

        given("toFormattedMessage(event: SSLMonitorEvent)") {

            `when`("it gets an SSLValidEvent without a previousEvent") {
                val event = SSLValidEvent(monitor, generateCertificateInfo(), null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "\uD83D\uDD12️ **Your site \"test_monitor\" (https://test.url) has a VALID certificate**"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLValidEvent with a previousEvent with the same status") {
                val previousEvent = SslEventRecord().setStatus(SslStatus.VALID)
                val event = SSLValidEvent(monitor, generateCertificateInfo(), previousEvent)

                then("it should return the correct message") {
                    val expectedMessage =
                        "\uD83D\uDD12️ **Your site \"test_monitor\" (https://test.url) has a VALID certificate**"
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
                        "\uD83D\uDD12️ **Your site \"test_monitor\" (https://test.url) has a VALID certificate**\n" +
                            "Was INVALID for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLInvalidEvent without a previousEvent") {
                val event = SSLInvalidEvent(monitor, SSLValidationError("ssl error"), null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "🚨 **Your site \"test_monitor\" (https://test.url) has an INVALID " +
                            "certificate**\n*Reason: ssl error*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLInvalidEvent with a previousEvent with the same status") {
                val previousEvent = SslEventRecord().setStatus(SslStatus.INVALID)
                val event = SSLInvalidEvent(monitor, SSLValidationError("ssl error"), previousEvent)

                then("it should return the correct message") {
                    val expectedMessage = "🚨 **Your site \"test_monitor\" (https://test.url) has an INVALID " +
                        "certificate**\n*Reason: ssl error*"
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
                        "🚨 **Your site \"test_monitor\" (https://test.url) has an INVALID certificate**\n" +
                            "*Reason: ssl error*\nWas VALID for $expectedDurationString"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }

            `when`("it gets an SSLWillExpireEvent") {
                val event = SSLWillExpireEvent(monitor, generateCertificateInfo(), null)

                then("it should return the correct message") {
                    val expectedMessage =
                        "⚠️ **Your SSL certificate for \"test_monitor\" will expire soon**\n" +
                            "*Expiry date: ${event.certInfo.validTo}*"
                    formatter.toFormattedMessage(event) shouldBe expectedMessage
                }
            }
        }

        given("a reason that comes from outside") {
            val pushMonitor = PushMonitorRecord().setId(6666L).setName("test_push_monitor")
            fun reasonLineOf(reason: String) =
                formatter.toFormattedMessage(PushMonitorDownEvent(pushMonitor, reason, null)).lines()[1]

            listOf(
                "backup failed" to "backup failed",
                "**bold** __x__ ~~y~~ ||z|| `code`" to
                    "\\*\\*bold\\*\\* \\_\\_x\\_\\_ \\~\\~y\\~\\~ \\|\\|z\\|\\| \\`code\\`",
                "[docs](https://evil.example)" to "\\[docs](https://evil.example)",
                "@everyone <@123> <#456>" to "@\u200Beveryone \\<@\u200B123> \\<#456>",
                "C:\\backup" to "C:\\\\backup",
                "see https://ci.example/nightly_backup_1 for *more*" to
                    "see https://ci.example/nightly_backup_1 for \\*more\\*",
                "@ops https://git.example/@ops/my_job" to "@\u200Bops https://git.example/%40ops/my_job",
            ).forEach { (reason, expected) ->
                `when`("it is: $reason") {
                    then("it should be shown as it is, without any markdown or mention") {
                        reasonLineOf(reason) shouldBe "*Reason: $expected*"
                    }
                }
            }

            `when`("it is an SSL error") {
                val event = SSLInvalidEvent(monitor, SSLValidationError("@everyone"), null)

                then("it should be escaped too") {
                    formatter.toFormattedMessage(event).lines()[1] shouldBe "*Reason: @\u200Beveryone*"
                }
            }

            `when`("it would be too long after the escaping") {
                then("it should be cut, without escaping the end of the italic text") {
                    val reasonLine = reasonLineOf("*".repeat(1000))
                    // The extra character makes the cut fall between a backslash and the character it escapes
                    val oddReasonLine = reasonLineOf("a" + "*".repeat(1000))

                    listOf(reasonLine, oddReasonLine).forEach { line ->
                        line.length shouldBeLessThanOrEqual 1503
                        line shouldEndWith "\\*…*"
                    }
                }
            }
        }

        given("escape(input: String)") {

            `when`("it gets any text") {
                then("it should keep it as it is") {
                    formatter.escape("**latency** < 200ms & > 100ms") shouldBe "**latency** < 200ms & > 100ms"
                }
            }
        }
    }
)
