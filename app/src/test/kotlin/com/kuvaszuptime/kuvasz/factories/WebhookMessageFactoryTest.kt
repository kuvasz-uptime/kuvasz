package com.kuvaszuptime.kuvasz.factories

import com.kuvaszuptime.kuvasz.jooq.tables.records.DnsMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DockerMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.MaintenanceWindowRecord
import com.kuvaszuptime.kuvasz.models.events.DnsRecordsChangedEvent
import com.kuvaszuptime.kuvasz.models.events.DockerContainerRestartedEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorUpEvent
import com.kuvaszuptime.kuvasz.models.events.MaintenanceWindowStartEvent
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationEventType
import com.kuvaszuptime.kuvasz.models.handlers.webhook.WebhookMetaValues
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsRecordType
import com.kuvaszuptime.kuvasz.models.monitor.http.toJsonNode
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.micronaut.http.HttpStatus
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import tools.jackson.module.kotlin.jacksonObjectMapper

@MicronautTest(startApplication = false, environments = ["full-integrations-setup"])
class WebhookMessageFactoryTest(private val factory: WebhookMessageFactory) : ShouldSpec({

    context("fromMonitorEvent with custom template") {

        should("render the correct output if template is valid") {
            @Suppress("MaxLineLength")
            val template =
                """{"id": "{{ctx.monitorUrn}}","status": {% if ctx.type == 'HTTP_UP' %}"OK"{% else %}"{{ctx.type}}"{% endif %}}"""

            val resultFromUpEvent = factory.fromEvent(
                event = HttpMonitorUpEvent(
                    monitor = HttpMonitorRecord().apply {
                        id = 23423
                        setName("something")
                        sensitiveUrl = false
                        url = "https://irrelevant"
                    },
                    status = HttpStatus.OK,
                    latency = 123,
                    previousEvent = null,
                ),
                literalTemplate = template,
            )
            val resultFromDownMonitor = factory.fromEvent(
                event = HttpMonitorDownEvent(
                    monitor = HttpMonitorRecord().apply {
                        id = 23423
                        setName("something")
                        sensitiveUrl = false
                        url = "https://irrelevant"
                    },
                    status = HttpStatus.INTERNAL_SERVER_ERROR,
                    error = Exception(),
                    previousEvent = null,
                ),
                literalTemplate = template,
            )

            resultFromUpEvent shouldBe """{"id": "http:something","status": "OK"}"""
            resultFromDownMonitor shouldBe """{"id": "http:something","status": "HTTP_DOWN"}"""
        }

        should("escape special characters according to the provided strategy") {
            @Suppress("MaxLineLength")
            val jsEscapedTemplate =
                """{{ ctx.eventDetails | escape(strategy="js") }}"""
            val defaultEscapedTemplate =
                """{{ ctx.eventDetails }}"""
            val testEvent = HttpMonitorUpEvent(
                monitor = HttpMonitorRecord().apply {
                    id = 23423
                    setName("something")
                    sensitiveUrl = false
                    url = "https://irrelevant"
                },
                status = HttpStatus.OK,
                latency = 123,
                previousEvent = null,
            )

            val defaultResult = factory.fromEvent(testEvent, defaultEscapedTemplate)
            val jsEscapedResult = factory.fromEvent(testEvent, jsEscapedTemplate)

            defaultResult shouldContain "Your monitor &quot;something&quot;"
            jsEscapedResult shouldContain """Your monitor \"something\""""
        }

        should("render a valid JSON with the json strategy, whatever the texts contain") {
            val name = """L'été "prod" C:\temp </script>"""
            val event = HttpMonitorUpEvent(
                monitor = HttpMonitorRecord().apply {
                    id = 23423
                    setName(name)
                    sensitiveUrl = false
                    url = "https://irrelevant"
                },
                status = HttpStatus.OK,
                latency = 123,
                previousEvent = null,
            )

            val result = factory.fromEvent(event, """{"name": "{{ ctx.monitorName | escape(strategy="json") }}"}""")

            jacksonObjectMapper().readTree(result)["name"].asString() shouldBe name
        }
    }

    context("method access in templates") {

        val event = HttpMonitorUpEvent(
            monitor = HttpMonitorRecord().apply {
                id = 23423
                setName("payments")
                setDisplayName("Payments API")
                sensitiveUrl = false
                url = "https://irrelevant"
            },
            status = HttpStatus.OK,
            latency = 123,
            previousEvent = null,
        )

        should("allow reading every field of the context") {
            val template = listOf(
                "monitorId",
                "monitorUrn",
                "monitorName",
                "monitorLabel",
                "monitorDetailsUrl",
                "type",
            ).joinToString("|") { "{{ ctx.$it }}" }

            factory.fromEvent(event, template) shouldBe
                "23423|http:payments|payments|Payments API|/http-monitors/23423|HTTP_UP"
            factory.fromEvent(event, "{{ ctx.timestamp > 0 }}") shouldBe "true"
            factory.fromEvent(event, "{{ ctx.eventDetails | raw }}") shouldContain "Your monitor \"Payments API\""
        }

        should("allow calling methods on the values of the context's fields") {
            val template =
                "{{ ctx.monitorName.length }}|{{ ctx.monitorLabel.toUpperCase() }}|" +
                    "{{ ctx.monitorId.toString() }}|{{ ctx.type.name }}|{{ ctx.type.ordinal }}"

            factory.fromEvent(event, template) shouldBe
                "8|PAYMENTS API|23423|HTTP_UP|${IntegrationEventType.HTTP_UP.ordinal}"
        }

        should("deny calling methods that are not allowed") {
            val exception = shouldThrowAny {
                factory.fromEvent(event, "{{ ctx.getClass() }}")
            }

            exception.message shouldContain "access to public final native java.lang.Class java.lang.Object.getClass()"
        }
    }

    context("the name of the monitor") {

        should("expose the shown name of the monitor next to its unique name") {
            val event = HttpMonitorUpEvent(
                monitor = HttpMonitorRecord().apply {
                    id = 23423
                    setName("payments")
                    setDisplayName("Payments API")
                    sensitiveUrl = false
                    url = "https://irrelevant"
                },
                status = HttpStatus.OK,
                latency = 123,
                previousEvent = null,
            )

            factory.fromEvent(event, "{{ ctx.monitorName }} | {{ ctx.monitorLabel }}") shouldBe
                "payments | Payments API"
        }

        should("leave both of them blank for a maintenance event, which is not about a single monitor") {
            val window = MaintenanceWindowRecord().setId(99).setName("test_window").setEnabled(true)

            with(factory.fromEvent(MaintenanceWindowStartEvent(window))) {
                monitorName shouldBe ""
                monitorLabel shouldBe ""
            }
        }
    }

    context("the meta values of the monitor") {

        val event = HttpMonitorUpEvent(
            monitor = HttpMonitorRecord().apply {
                id = 23423
                setName("payments")
                sensitiveUrl = false
                url = "https://irrelevant"
                metaValues = mapOf("customer" to "acme", "team" to "<payments & billing>").toJsonNode()
            },
            status = HttpStatus.OK,
            latency = 123,
            previousEvent = null,
        )

        should("be available in the templates") {
            factory.fromEvent(event, "{{ ctx.metaValues.customer }}|{{ ctx.metaValues['customer'] }}") shouldBe
                "acme|acme"
        }

        should("be escaped like every other value of the context") {
            factory.fromEvent(event, "{{ ctx.metaValues.team }}") shouldBe "&lt;payments &amp; billing&gt;"
            factory.fromEvent(event, "{{ ctx.metaValues.team | raw }}") shouldBe "<payments & billing>"
        }

        should("render a missing one as an empty string, so a default can be given for it") {
            factory.fromEvent(event, "[{{ ctx.metaValues.missing }}]") shouldBe "[]"
            factory.fromEvent(event, "{{ ctx.metaValues.missing | default('n/a') }}") shouldBe "n/a"
            factory.fromEvent(event, "{% if ctx.metaValues.missing is empty %}none{% endif %}") shouldBe "none"
        }

        should("not tell a missing one from an empty one, except by its emptiness, as the docs say") {
            factory.fromEvent(event, "{{ ctx.metaValues contains 'missing' }}") shouldBe "true"
            factory.fromEvent(event, "{{ ctx.metaValues.missing is defined }}") shouldBe "true"
            factory.fromEvent(event, "{{ ctx.metaValues.missing is not empty }}") shouldBe "false"
            factory.fromEvent(event, "{{ ctx.metaValues.customer is not empty }}") shouldBe "true"
        }

        should("be encodable for a URL") {
            factory.fromEvent(event, "?team={{ ctx.metaValues.team | urlencode }}") shouldBe
                "?team=%3Cpayments+%26+billing%3E"
        }

        should("be iterable") {
            factory.fromEvent(event, "{% for entry in ctx.metaValues %}{{ entry.key }};{% endfor %}") shouldBe
                "customer;team;"
        }

        should("be empty for a maintenance event, which is not about a single monitor") {
            val window = MaintenanceWindowRecord().setId(99).setName("test_window").setEnabled(true)

            factory.fromEvent(MaintenanceWindowStartEvent(window), "[{{ ctx.metaValues.customer }}]") shouldBe "[]"
            factory.fromEvent(MaintenanceWindowStartEvent(window)).metaValues shouldBe WebhookMetaValues(emptyMap())
        }
    }

    context("fromEvent with the events that are not uptime or SSL changes") {

        should("render a DNS drift event with the DNS monitor's identity and the changed records") {
            val message = factory.fromEvent(
                DnsRecordsChangedEvent(
                    monitor = DnsMonitorRecord().setId(5555).setName("my-dns"),
                    previousRecords = mapOf(DnsRecordType.A to listOf("1.1.1.1")),
                    currentRecords = mapOf(DnsRecordType.A to listOf("2.2.2.2")),
                )
            )

            message.type shouldBe IntegrationEventType.DNS_RECORDS_CHANGED
            message.monitorId shouldBe 5555
            message.monitorUrn shouldBe "dns:my-dns"
            message.monitorName shouldBe "my-dns"
            // Without a display name, the name is shown
            message.monitorLabel shouldBe "my-dns"
            message.monitorDetailsUrl shouldBe "/dns-monitors/5555"
            message.eventDetails shouldBe "DNS records changed for monitor \"my-dns\"\nA: [1.1.1.1] → [2.2.2.2]"
        }

        should("render a container restart event with the Docker monitor's identity and the restart counts") {
            val message = factory.fromEvent(
                DockerContainerRestartedEvent(
                    monitor = DockerMonitorRecord().setId(7777).setName("my-app"),
                    previousRestartCount = 2,
                    currentRestartCount = 5,
                )
            )

            message.type shouldBe IntegrationEventType.DOCKER_CONTAINER_RESTARTED
            message.monitorId shouldBe 7777
            message.monitorUrn shouldBe "docker:my-app"
            message.monitorName shouldBe "my-app"
            message.monitorDetailsUrl shouldBe "/docker-monitors/7777"
            message.eventDetails shouldBe
                "The container of monitor \"my-app\" has been restarted\nRestarts since the last check: 3 (total: 5)"
        }
    }

    should("throw if template is invalid") {
        val template = """{"request_id": "342342","status": {% if ctx.type == 'UP' endif %}}"""

        shouldThrowAny {
            factory.fromEvent(
                event = HttpMonitorUpEvent(
                    monitor = HttpMonitorRecord().apply {
                        id = 23423
                        setName("something")
                        sensitiveUrl = false
                        url = "https://irrelevant"
                    },
                    status = HttpStatus.OK,
                    latency = 123,
                    previousEvent = null,
                ),
                literalTemplate = template,
            )
        }
    }

    should("throw if template references a non-existent object") {
        @Suppress("MaxLineLength")
        val template = """{"status": {% if context.type == 'HTTP_UP' %}"OK"{% else %}"{{ctx.type}}"{% endif %}}"""

        shouldThrowAny {
            factory.fromEvent(
                event = HttpMonitorUpEvent(
                    monitor = HttpMonitorRecord().apply {
                        id = 23423
                        setName("something")
                        sensitiveUrl = false
                        url = "https://irrelevant"
                    },
                    status = HttpStatus.OK,
                    latency = 123,
                    previousEvent = null,
                ),
                literalTemplate = template,
            )
        }
    }
})
