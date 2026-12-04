package com.kuvaszuptime.kuvasz.metrics.http

import com.kuvaszuptime.kuvasz.metrics.HttpExporterTest
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorDownEvent
import com.kuvaszuptime.kuvasz.models.events.HttpMonitorUpEvent
import com.kuvaszuptime.kuvasz.testAppContext
import io.kotest.inspectors.forNone
import io.kotest.inspectors.forOne
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.micronaut.http.HttpStatus
import tools.jackson.databind.node.JsonNodeFactory

class HttpUptimeStatusExporterTest : HttpExporterTest("enabled-metrics-uptime-status") {

    init {
        given("an enabled status exporter") {

            `when`("the exporter is initialized") {
                appContext = testAppContext()

                val enabledMonitorWithStatus = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-enabled",
                    url = "https://test.enabled",
                    enabled = true,
                )
                // Enabled monitor without status
                createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-enabled-no-status",
                    url = "https://test.enabled.no-status",
                    enabled = true,
                )
                val disabledMonitorWithStatus = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-disabled",
                    url = "https://test.disabled",
                    enabled = false,
                )
                httpUptimeEventRepository().insertFromMonitorEvent(
                    HttpMonitorUpEvent(
                        enabledMonitorWithStatus,
                        status = HttpStatus.OK,
                        latency = 20,
                        previousEvent = null,
                    )
                )
                httpUptimeEventRepository().insertFromMonitorEvent(
                    HttpMonitorUpEvent(
                        disabledMonitorWithStatus,
                        status = HttpStatus.OK,
                        latency = 10,
                        previousEvent = null,
                    )
                )

                restartAppContextWithMetrics()

                val registeredMeters = meterRegistry().meters

                then("it should register one meter for the enabled monitor with status") {

                    val expectedMeter = registeredMeters.single()
                    expectedMeter.id.name shouldBe "kuvasz.http.uptime.status"
                    expectedMeter shouldHaveNameTag enabledMonitorWithStatus.name
                    expectedMeter shouldHaveTargetTag enabledMonitorWithStatus.url
                    expectedMeter shouldHaveValue 1.0
                }
            }

            `when`("there are new events for existing monitors after initialization") {
                appContext = testAppContext()

                val enabledMonitorWithStatus = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-enabled",
                    url = "https://test.enabled",
                    enabled = true,
                )
                val enabledMonitorWithoutStatus = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-enabled-no-status",
                    url = "https://test.enabled.no-status",
                    enabled = true,
                )
                val disabledMonitorWithStatus = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-disabled",
                    url = "https://test.disabled",
                    enabled = false,
                )

                val firstMonitorPreviousEvent = httpUptimeEventRepository().insertFromMonitorEvent(
                    HttpMonitorUpEvent(
                        enabledMonitorWithStatus,
                        status = HttpStatus.OK,
                        latency = 20,
                        previousEvent = null,
                    )
                )
                httpUptimeEventRepository().insertFromMonitorEvent(
                    HttpMonitorUpEvent(
                        disabledMonitorWithStatus,
                        status = HttpStatus.OK,
                        latency = 10,
                        previousEvent = null,
                    )
                )

                restartAppContextWithMetrics()

                // Simulating the events
                eventDispatcher().dispatch(
                    HttpMonitorDownEvent(
                        enabledMonitorWithStatus,
                        status = HttpStatus.SERVICE_UNAVAILABLE,
                        previousEvent = firstMonitorPreviousEvent,
                        error = Exception("irrelevant")
                    )
                )
                eventDispatcher().dispatch(
                    HttpMonitorUpEvent(
                        enabledMonitorWithoutStatus,
                        status = HttpStatus.OK,
                        latency = 25,
                        previousEvent = null
                    )
                )

                val registeredMeters = meterRegistry().meters

                then("it should register a new meter and update the existing one") {

                    registeredMeters shouldHaveSize 2

                    // The meter for the enabled monitor with status should be updated
                    registeredMeters.forOne { withPreviousStatus ->
                        withPreviousStatus shouldHaveNameTag enabledMonitorWithStatus.name
                        withPreviousStatus shouldHaveValue 0.0 // The status is down, so the value should be 0
                    }
                    // The meter for the enabled monitor without status should be created
                    registeredMeters.forOne { withoutPreviousStatus ->
                        withoutPreviousStatus shouldHaveNameTag enabledMonitorWithoutStatus.name
                        withoutPreviousStatus shouldHaveValue 1.0 // The status is up, so the value should be 1
                    }
                }
            }

            `when`("monitors are updated/deleted after initialization") {

                appContext = testAppContext()

                val enabledMonitorWithStatus = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-enabled",
                    url = "https://test.enabled",
                    enabled = true,
                )
                val anotherEnabledMonitorWithStatus = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-enabled-other",
                    url = "https://test.enabled.other",
                    enabled = true,
                    sensitiveUrl = true,
                )
                val yetAnotherEnabledMonitorWithStatus = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "yet-another-enabled",
                    url = "https://yet.another.enabled",
                    enabled = true,
                )
                val disabledMonitorWithStatus = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-disabled",
                    url = "https://test.disabled",
                    enabled = false,
                )

                httpUptimeEventRepository().insertFromMonitorEvent(
                    HttpMonitorUpEvent(
                        enabledMonitorWithStatus,
                        status = HttpStatus.OK,
                        latency = 20,
                        previousEvent = null,
                    )
                )
                httpUptimeEventRepository().insertFromMonitorEvent(
                    HttpMonitorUpEvent(
                        anotherEnabledMonitorWithStatus,
                        status = HttpStatus.OK,
                        latency = 30,
                        previousEvent = null,
                    )
                )
                httpUptimeEventRepository().insertFromMonitorEvent(
                    HttpMonitorUpEvent(
                        yetAnotherEnabledMonitorWithStatus,
                        status = HttpStatus.OK,
                        latency = 25,
                        previousEvent = null,
                    )
                )
                httpUptimeEventRepository().insertFromMonitorEvent(
                    HttpMonitorUpEvent(
                        disabledMonitorWithStatus,
                        status = HttpStatus.OK,
                        latency = 10,
                        previousEvent = null,
                    )
                )

                restartAppContextWithMetrics()

                meterRegistry().meters shouldHaveSize 3

                // Simulating the events
                httpMonitorActions().updateMonitor(enabledMonitorWithStatus.id, monitorDisableUpdate)
                httpMonitorActions().updateMonitor(anotherEnabledMonitorWithStatus.id, monitorNameUpdate)
                httpMonitorActions().updateMonitor(disabledMonitorWithStatus.id, monitorEnableUpdate)
                httpMonitorActions().deleteMonitorById(yetAnotherEnabledMonitorWithStatus.id)

                val registeredMeters = meterRegistry().meters

                then("it should delete/recreate the meters of them") {

                    registeredMeters shouldHaveSize 2

                    // The meter for the disabled monitor should be removed
                    registeredMeters.forNone { it shouldHaveNameTag enabledMonitorWithStatus.name }
                    // The deleted monitor's meter should not exist
                    registeredMeters.forNone { it shouldHaveNameTag yetAnotherEnabledMonitorWithStatus.name }
                    // The meter for the enabled monitor should be updated with the new name
                    registeredMeters.forOne { updatedMonitor ->
                        updatedMonitor shouldHaveNameTag "new-name"
                        updatedMonitor shouldHaveValue 1.0
                        updatedMonitor shouldHaveTargetTag "MASKED URL"
                    }
                    // The meter for the newly enabled monitor should be created
                    registeredMeters.forOne { newlyEnabledMonitor ->
                        newlyEnabledMonitor shouldHaveNameTag disabledMonitorWithStatus.name
                        newlyEnabledMonitor shouldHaveValue 1.0
                    }
                }
            }

            `when`("the URLs of the monitors are templates over their meta values") {

                appContext = testAppContext()

                val templatedMonitor = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "templated",
                    url = "https://{{ metaValues.host }}/health",
                    metaValues = mapOf("host" to "old.example.com"),
                    enabled = true,
                )
                val sensitiveTemplatedMonitor = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "templated-sensitive",
                    url = "https://{{ metaValues.host }}/health",
                    metaValues = mapOf("host" to "secret.example.com"),
                    sensitiveUrl = true,
                    enabled = true,
                )
                val unresolvableMonitor = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "unresolvable",
                    url = "https://{{ metaValues.missing }}/health",
                    enabled = true,
                )
                listOf(templatedMonitor, sensitiveTemplatedMonitor, unresolvableMonitor).forEach { monitor ->
                    httpUptimeEventRepository().insertFromMonitorEvent(
                        HttpMonitorUpEvent(monitor, status = HttpStatus.OK, latency = 20, previousEvent = null)
                    )
                }

                restartAppContextWithMetrics()

                val metersAtStart = meterRegistry().meters

                httpMonitorActions().updateMonitor(
                    templatedMonitor.id,
                    JsonNodeFactory.instance.objectNode().apply {
                        putObject("metaValues").put("host", "new.example.com")
                    },
                )

                val metersAfterUpdate = meterRegistry().meters

                then("their target should be the resolved URL, masked if sensitive, or the template if unresolvable") {
                    metersAtStart.single { it.id.getTag("name") == templatedMonitor.name } shouldHaveTargetTag
                        "https://old.example.com/health"
                    metersAtStart.single { it.id.getTag("name") == sensitiveTemplatedMonitor.name } shouldHaveTargetTag
                        "MASKED URL"
                    metersAtStart.single { it.id.getTag("name") == unresolvableMonitor.name } shouldHaveTargetTag
                        "https://{{ metaValues.missing }}/health"
                }

                then("the target should follow a change of only the meta values") {
                    metersAfterUpdate.single { it.id.getTag("name") == templatedMonitor.name } shouldHaveTargetTag
                        "https://new.example.com/health"
                }
            }

            `when`("monitors are imported from a YAML backup after initialization") {

                appContext = testAppContext()

                val monitorToKeep = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-to-keep",
                    url = "https://test.to-keep",
                    enabled = true,
                )
                val monitorToDelete = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-to-delete",
                    url = "https://test.to-delete",
                    enabled = true,
                )
                val monitorToRename = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-to-rename",
                    url = "https://test.to-rename",
                    enabled = true,
                )
                val monitorToDisable = createHttpMonitor(
                    httpMonitorRepository(),
                    monitorName = "test-to-disable",
                    url = "https://test.to-disable",
                    enabled = true,
                )
                listOf(monitorToKeep, monitorToDelete, monitorToRename, monitorToDisable).forEach { monitor ->
                    httpUptimeEventRepository().insertFromMonitorEvent(
                        HttpMonitorUpEvent(monitor, status = HttpStatus.OK, latency = 20, previousEvent = null)
                    )
                }

                restartAppContextWithMetrics()

                meterRegistry().meters shouldHaveSize 4

                monitorImporter().batchImportMonitors(
                    httpMonitorConfigs = listOf(
                        httpImportAdapter(monitorToKeep.name, url = monitorToKeep.url),
                        httpImportAdapter("renamed", url = monitorToRename.url),
                        httpImportAdapter(monitorToDisable.name, url = monitorToDisable.url, enabled = false),
                    ),
                    pushMonitorConfigs = emptyList(),
                    icmpMonitorConfigs = emptyList(),
                    tcpMonitorConfigs = emptyList(),
                    dnsMonitorConfigs = emptyList(),
                    dockerMonitorConfigs = emptyList(),
                    dryRun = false,
                )

                val registeredMeters = meterRegistry().meters

                then("it should not leave any stale meter behind, without a restart") {

                    // Only the untouched monitor keeps its meter, the freshly inserted one has no status yet
                    registeredMeters shouldHaveSize 1
                    registeredMeters.single() shouldHaveNameTag monitorToKeep.name
                    registeredMeters.single() shouldHaveValue 1.0

                    // The deleted, the renamed and the disabled monitors' meters are all gone
                    registeredMeters.forNone { it shouldHaveNameTag monitorToDelete.name }
                    registeredMeters.forNone { it shouldHaveNameTag monitorToRename.name }
                    registeredMeters.forNone { it shouldHaveNameTag monitorToDisable.name }
                }
            }
        }
    }
}
