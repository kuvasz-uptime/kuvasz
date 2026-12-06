package com.kuvaszuptime.kuvasz.models.monitor

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class MonitorTemplatesTest : BehaviorSpec({

    val secret = "s3cr3t-value"
    val metaValues = mapOf("host" to "example.com", "port" to "8443", "token" to secret)

    fun shouldBeRejected(template: String, expectedReason: String): MonitorTemplateException =
        shouldThrow<MonitorTemplateException> { MonitorTemplates.render(template, metaValues) }.apply {
            message shouldContain expectedReason
            message shouldNotContain template
            message shouldNotContain secret
        }

    given("a value without any template syntax") {
        then("it should be returned as it is, even if it would not parse") {
            MonitorTemplates.render("https://example.com/a?b=c&d=e", emptyMap()) shouldBe
                "https://example.com/a?b=c&d=e"
            MonitorTemplates.isTemplate("https://example.com") shouldBe false
            MonitorTemplates.isTemplate("https://{{ metaValues.host }}") shouldBe true
        }
    }

    given("a template over the meta values") {
        then("the meta values should be filled in without any escaping") {
            val url = "https://{{ metaValues.host }}:{{ metaValues.port }}/a?b=1&c=2"
            MonitorTemplates.render(url, metaValues) shouldBe
                "https://example.com:8443/a?b=1&c=2"
            MonitorTemplates.render("{{ metaValues['host'] }}", mapOf("host" to "<a&b>")) shouldBe "<a&b>"
        }

        then("braces that are not template delimiters should be kept, as existing values can have them") {
            listOf("{\"key\": 1, \"nested\": {\"a\": [1, 2]}}", "Bearer {token}", "}{", "a { b } c").forEach { value ->
                MonitorTemplates.render(value, metaValues) shouldBe value
            }
        }

        then("a meta value that looks like a template should be printed literally") {
            MonitorTemplates.render("{{ metaValues.nested }}", mapOf("nested" to "{{ metaValues.host }}")) shouldBe
                "{{ metaValues.host }}"
        }

        then("filters, functions, tests and operators should be usable in general") {
            MonitorTemplates.render("{{ metaValues.missing | default('fallback') }}", metaValues) shouldBe "fallback"
            MonitorTemplates.render("{{ metaValues.host | upper | urlencode }}", metaValues) shouldBe "EXAMPLE.COM"
            MonitorTemplates.render("{{ 'a b' | urlencode }}", metaValues) shouldBe "a+b"
            MonitorTemplates.render("{{ metaValues.host | base64encode }}", metaValues) shouldBe "ZXhhbXBsZS5jb20="
            MonitorTemplates.render("{{ metaValues.host ~ '-' ~ metaValues.port }}", metaValues) shouldBe
                "example.com-8443"
            MonitorTemplates.render("{{ 2 * 3 + 1 }}", metaValues) shouldBe "7"
            MonitorTemplates.render("{{ max(1, 2) }}", metaValues) shouldBe "2"
            MonitorTemplates.render("{{ metaValues.host is empty ? 'none' : 'some' }}", metaValues) shouldBe "some"
            MonitorTemplates.render("{{ metaValues.host contains 'ample' }}", metaValues) shouldBe "true"
        }
    }

    given("a template that can't be rendered") {
        then("a missing meta value should be named") {
            shouldBeRejected("https://{{ metaValues.missing }}/$secret", "references `missing`")
            shouldBeRejected("{{ metaValues.missing }}", "which is not one of its meta values")
            shouldBeRejected("{{ metaValues [ 'missing' ] }}", "references `missing`")
            shouldBeRejected("{{ metaValues[\"missing\"] }}", "references `missing`")
        }

        then("an unknown variable should be named, and pointed to the meta values") {
            shouldBeRejected("{{ unknownVariable }}", "references `unknownVariable`, which is not defined")
            shouldBeRejected(
                "{{ metavalues.host }}",
                "references `metavalues`, which is not defined, only `metaValues` is",
            )
        }

        then("a missing key that the template doesn't contain should not be named, as it can be a meta value") {
            listOf(
                "{{ metaValues[metaValues.token] }}",
                "{{ metaValues[metaValues.token ~ ''] }}",
                "{{ metaValues['mis' ~ 'sing'] }}",
                "{{ metaValues.host }}{{ metaValues[metaValues.port] }}",
            ).forEach { shouldBeRejected(it, "it references a key that is not one of its meta values") }
        }

        then("a key read from a null should not be named either, as it can be a meta value") {
            listOf(
                "{{ null[metaValues.token] }}",
                "{{ (metaValues.host is empty ? 'a' : null)[metaValues.token] }}",
            ).forEach { shouldBeRejected(it, "it references something that is not defined") }
        }

        then("a syntax error should be reported with its line") {
            shouldBeRejected("first line\n{{ metaValues.host ", "invalid at line 2")
        }

        then("an operation on operands of the wrong type should be rejected") {
            shouldBeRejected("{{ min('a', 1) }}", "could not be rendered")
            shouldBeRejected("{{ metaValues.host | abbreviate('x') }}", "could not be rendered")
            shouldBeRejected("{{ 1 / 0 }}", "could not be rendered")
            shouldBeRejected("{{ 99999999999999999999 * 2 }}", "could not be rendered")
        }

        then("a too deeply nested expression or an endless recursion should be rejected") {
            shouldBeRejected("{{ ${"(".repeat(20_000)}1${")".repeat(20_000)} }}", "nested too deeply")
            shouldBeRejected("{% macro m() %}{{ m() }}{% endmacro %}{{ m() }}", "recurses")
        }

        then("renderOrNull should return null instead of throwing") {
            MonitorTemplates.renderOrNull("{{ metaValues.missing }}", metaValues).shouldBeNull()
            MonitorTemplates.renderOrNull("{{ metaValues.host }}", metaValues) shouldBe "example.com"
        }
    }

    given("a template that uses the rest of what Pebble offers") {
        then("tags, ranges, every filter and function, and the methods of the values should work") {
            MonitorTemplates.render("{% for i in range(1, 3) %}{{ i }}{% endfor %}", metaValues) shouldBe "123"
            MonitorTemplates.render("{% for i in 1..2 %}{{ i }}{% endfor %}", metaValues) shouldBe "12"
            MonitorTemplates.render(
                "{% set x = metaValues.host %}{% if x is not empty %}{{ x }}{% endif %}",
                metaValues,
            ) shouldBe "example.com"
            MonitorTemplates.render(
                "{% macro sub(name, host) %}{{ name }}.{{ host }}{% endmacro %}{{ sub('api', metaValues.host) }}",
                metaValues,
            ) shouldBe "api.example.com"
            MonitorTemplates.render("{{ '%05d' | format(42) }}", metaValues) shouldBe "00042"
            MonitorTemplates.render("{{ metaValues.host | replace({'example': 'test'}) }}", metaValues) shouldBe
                "test.com"
            MonitorTemplates.render("{{ metaValues.host | split('m') | join('-') }}", metaValues) shouldBe
                "exa-ple.co"
            MonitorTemplates.render("{{ metaValues.host.substring(0, 7) }}", metaValues) shouldBe "example"
        }

        then("the methods that reach into the JVM should still be rejected") {
            listOf(
                "{{ metaValues.host.getClass() }}",
                "{{ metaValues.host.class.forName('java.lang.Runtime') }}",
                "{{ metaValues.getClass().getClassLoader() }}",
            ).forEach { shouldBeRejected(it, "could not be rendered") }
        }
    }
})
