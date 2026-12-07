package com.kuvaszuptime.kuvasz.models.monitor

import com.kuvaszuptime.kuvasz.jooq.tables.records.DnsMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.DockerMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.IcmpMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.PushMonitorRecord
import com.kuvaszuptime.kuvasz.jooq.tables.records.TcpMonitorRecord
import com.kuvaszuptime.kuvasz.models.monitor.dns.resolvedHost
import com.kuvaszuptime.kuvasz.models.monitor.docker.resolvedContainer
import com.kuvaszuptime.kuvasz.models.monitor.http.resolvedRequestHeaders
import com.kuvaszuptime.kuvasz.models.monitor.http.resolvedUrl
import com.kuvaszuptime.kuvasz.models.monitor.http.resolvedUrlOrNull
import com.kuvaszuptime.kuvasz.models.monitor.http.safeDisplayUrl
import com.kuvaszuptime.kuvasz.models.monitor.http.toJsonNode
import com.kuvaszuptime.kuvasz.models.monitor.icmp.resolvedHost
import com.kuvaszuptime.kuvasz.models.monitor.tcp.resolvedHost
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class MonitorTargetsTest : BehaviorSpec({

    val secret = "s3cr3t"

    fun httpMonitor(url: String, metaValues: Map<String, String> = emptyMap(), sensitiveUrl: Boolean = false) =
        HttpMonitorRecord()
            .setName("http-monitor")
            .setUrl(url)
            .setSensitiveUrl(sensitiveUrl)
            .setRequestHeaders(emptyMap<String, String>().toJsonNode())
            .setMetaValues(metaValues.toJsonNode())

    fun icmpMonitor(host: String, metaValues: Map<String, String> = emptyMap()) =
        IcmpMonitorRecord().setName("icmp-monitor").setHost(host).setMetaValues(metaValues.toJsonNode())

    fun shouldBeInvalidTarget(field: String, monitorName: String, reason: String, resolve: () -> Any) =
        shouldThrow<InvalidMonitorTargetException> { resolve() }.apply {
            message shouldContain "The $field of the monitor [$monitorName] is invalid: $reason"
            message shouldNotContain secret
        }

    given("the URL of an HTTP monitor") {
        then("a template should be resolved over the meta values") {
            httpMonitor("https://{{ metaValues.host }}/health", mapOf("host" to "example.com"))
                .resolvedUrl() shouldBe "https://example.com/health"
        }

        then("a template that references a missing meta value should be rejected") {
            shouldBeInvalidTarget("url", "http-monitor", "it references `host`") {
                httpMonitor("https://{{ metaValues.host }}/$secret").resolvedUrl()
            }
        }

        then("a template that doesn't resolve to an HTTP(S) URL should be rejected") {
            listOf("ftp://{{ metaValues.host }}", "{{ metaValues.host }}", "javascript:{{ metaValues.host }}")
                .forEach { url ->
                    shouldBeInvalidTarget("url", "http-monitor", "it doesn't resolve to a valid HTTP(S) URL") {
                        httpMonitor(url, mapOf("host" to secret)).resolvedUrl()
                    }
                }
        }

        then("a template that resolves to a URL that can't be parsed should be rejected") {
            shouldBeInvalidTarget("url", "http-monitor", "it doesn't resolve to a valid HTTP(S) URL") {
                httpMonitor("https://example.com/?q={{ metaValues.q }}", mapOf("q" to "50%off-$secret")).resolvedUrl()
            }
        }

        then("a plain URL should be used as it is, as it is validated on input") {
            httpMonitor("https://example.com/path.").resolvedUrl() shouldBe "https://example.com/path."
        }

        then("a plain URL that was saved before it had to be parsable should be rejected without its value") {
            shouldBeInvalidTarget("url", "http-monitor", "it isn't a valid HTTP(S) URL") {
                httpMonitor("https://example.com/?q=50%off-$secret").resolvedUrl()
            }
        }

        then("the URL for the places that must not fail, e.g. a link, should only be a valid one") {
            resolvedUrlOrNull("https://{{ metaValues.host }}", mapOf("host" to "example.com")) shouldBe
                "https://example.com"
            resolvedUrlOrNull("{{ metaValues.url }}", mapOf("url" to "javascript:alert(1)")).shouldBeNull()
            resolvedUrlOrNull("https://{{ metaValues.missing }}", emptyMap()).shouldBeNull()
            resolvedUrlOrNull("https://example.com/path.", emptyMap()) shouldBe "https://example.com/path."
            resolvedUrlOrNull("https://example.com/?q={{ metaValues.q }}", mapOf("q" to "50%off")).shouldBeNull()
            resolvedUrlOrNull("https://example.com/?q=50%off", emptyMap()).shouldBeNull()
        }

        then("the display URL should be resolved, masked if it's sensitive, and fall back to the template") {
            httpMonitor("https://{{ metaValues.host }}", mapOf("host" to "example.com"))
                .safeDisplayUrl shouldBe "https://example.com"
            httpMonitor("https://{{ metaValues.host }}", mapOf("host" to secret), sensitiveUrl = true)
                .safeDisplayUrl shouldNotContain secret
            httpMonitor("https://{{ metaValues.host }}").safeDisplayUrl shouldBe "https://{{ metaValues.host }}"
        }
    }

    given("the request headers of an HTTP monitor") {
        then("their values should be resolved over the meta values, but not their names") {
            httpMonitor("https://example.com", mapOf("tenant" to "acme"))
                .setRequestHeaders(
                    mapOf("X-Tenant" to "{{ metaValues.tenant }}", "X-{{ metaValues.tenant }}" to "plain").toJsonNode()
                )
                .resolvedRequestHeaders() shouldContainExactly mapOf(
                "X-Tenant" to "acme",
                "X-{{ metaValues.tenant }}" to "plain",
            )
        }

        then("a value with braces that are not template delimiters should be sent as it is") {
            httpMonitor("https://example.com")
                .setRequestHeaders(mapOf("X-Payload" to "{\"tenant\": \"acme\"}").toJsonNode())
                .resolvedRequestHeaders() shouldContainExactly mapOf("X-Payload" to "{\"tenant\": \"acme\"}")
        }

        then("a value that references a missing meta value should be rejected") {
            shouldBeInvalidTarget("request header [X-Tenant]", "http-monitor", "it references `tenant`") {
                httpMonitor("https://example.com")
                    .setRequestHeaders(mapOf("X-Tenant" to "{{ metaValues.tenant }}").toJsonNode())
                    .resolvedRequestHeaders()
            }
        }

        then("a template that renders a line break should be rejected") {
            shouldBeInvalidTarget("request header [X-Tenant]", "http-monitor", "it must not contain line breaks") {
                httpMonitor("https://example.com", mapOf("token" to secret))
                    .setRequestHeaders(
                        mapOf("X-Tenant" to "acme\r\nX-Injected: {{ metaValues.token }}").toJsonNode()
                    )
                    .resolvedRequestHeaders()
            }
        }

        then("a plain value should be sent as it is") {
            httpMonitor("https://example.com")
                .setRequestHeaders(mapOf("X-Tenant" to "acme\nnext").toJsonNode())
                .resolvedRequestHeaders() shouldContainExactly mapOf("X-Tenant" to "acme\nnext")
        }
    }

    given("the host-like targets of the monitors") {
        then("a template should be resolved over the meta values") {
            val metaValues = mapOf("host" to "example.com", "env" to "prod").toJsonNode()
            IcmpMonitorRecord().setName("icmp").setHost("{{ metaValues.host }}").setMetaValues(metaValues)
                .resolvedHost() shouldBe "example.com"
            TcpMonitorRecord().setName("tcp").setHost("db.{{ metaValues.host }}").setMetaValues(metaValues)
                .resolvedHost() shouldBe "db.example.com"
            DnsMonitorRecord().setName("dns").setHost("{{ metaValues.env }}.{{ metaValues.host }}")
                .setMetaValues(metaValues)
                .resolvedHost() shouldBe "prod.example.com"
            DockerMonitorRecord().setName("docker").setContainer("app-{{ metaValues.env }}").setMetaValues(metaValues)
                .resolvedContainer() shouldBe "app-prod"
        }

        then("a value that could be taken as an option or split up should be rejected, typed or resolved") {
            listOf("-f", "a b", "a\tb", "a\nb", "", " example.com").forEach { host ->
                shouldBeInvalidTarget("host", "icmp-monitor", "it must not be empty, start with a hyphen") {
                    icmpMonitor(host).resolvedHost()
                }
                shouldBeInvalidTarget("host", "icmp-monitor", "it must not be empty, start with a hyphen") {
                    icmpMonitor("{{ metaValues.host }}", mapOf("host" to host)).resolvedHost()
                }
            }
            shouldBeInvalidTarget("container", "docker", "it must not be empty, start with a hyphen") {
                DockerMonitorRecord().setName("docker").setContainer("--privileged")
                    .setMetaValues(emptyMap<String, String>().toJsonNode())
                    .resolvedContainer()
            }
        }

        then("only a value that can render differently than before should be checked before it's saved") {
            val template = "{{ metaValues.host }}"
            val previous = icmpMonitor(template, mapOf("host" to "a.example.com"))
            val sameMetaValues = icmpMonitor(template, mapOf("host" to "a.example.com"))
            val otherMetaValues = icmpMonitor(template, mapOf("host" to "b.example.com"))

            sameMetaValues.needsTargetValidationOnSave("-new", null, null) shouldBe true
            sameMetaValues.needsTargetValidationOnSave("-other", previous, "-legacy") shouldBe true
            sameMetaValues.needsTargetValidationOnSave("-legacy", previous, "-legacy") shouldBe false
            otherMetaValues.needsTargetValidationOnSave("-legacy", previous, "-legacy") shouldBe false
            sameMetaValues.needsTargetValidationOnSave(template, previous, template) shouldBe false
            otherMetaValues.needsTargetValidationOnSave(template, previous, template) shouldBe true
        }

        then("the display value should be resolved, and fall back to the template") {
            icmpMonitor("{{ metaValues.host }}", mapOf("host" to "example.com"))
                .let { it.displayTarget(it.host) } shouldBe "example.com"
            icmpMonitor("{{ metaValues.host }}").let { it.displayTarget(it.host) } shouldBe "{{ metaValues.host }}"
        }
    }

    given("the target label of the monitors") {
        val metaValues = mapOf("host" to "example.com", "env" to "prod")

        then("it should name what the monitor is watching, resolved over the meta values") {
            httpMonitor("https://{{ metaValues.host }}/health", metaValues)
                .targetLabel() shouldBe "https://example.com/health"
            icmpMonitor("{{ metaValues.host }}", metaValues).targetLabel() shouldBe "example.com"
            TcpMonitorRecord().setName("tcp").setHost("db.{{ metaValues.host }}").setPort(5432)
                .setMetaValues(metaValues.toJsonNode())
                .targetLabel() shouldBe "db.example.com:5432"
            DnsMonitorRecord().setName("dns").setHost("{{ metaValues.env }}.{{ metaValues.host }}")
                .setMetaValues(metaValues.toJsonNode())
                .targetLabel() shouldBe "prod.example.com"
            DockerMonitorRecord().setName("docker").setDockerHost("local").setContainer("app-{{ metaValues.env }}")
                .setMetaValues(metaValues.toJsonNode())
                .targetLabel() shouldBe "local/app-prod"
        }

        then("a sensitive URL should be masked") {
            httpMonitor("https://example.com/$secret", sensitiveUrl = true).targetLabel() shouldBe "MASKED URL"
        }

        then("a template that can't be resolved should be shown as it is") {
            icmpMonitor("{{ metaValues.host }}").targetLabel() shouldBe "{{ metaValues.host }}"
        }

        then("a push monitor should have none") {
            PushMonitorRecord().setName("push").targetLabel().shouldBeNull()
        }
    }
})
