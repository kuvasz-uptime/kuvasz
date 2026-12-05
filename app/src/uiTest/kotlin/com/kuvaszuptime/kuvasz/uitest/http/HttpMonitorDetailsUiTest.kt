package com.kuvaszuptime.kuvasz.uitest.http

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createHttpUptimeEventRecord
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.uitest.PlaywrightSupport
import com.kuvaszuptime.kuvasz.uitest.UiTestSpec
import com.kuvaszuptime.kuvasz.uitest.pages.http.HttpMonitorDetailsPage
import com.kuvaszuptime.kuvasz.uitest.pages.http.HttpMonitorListPage
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import java.util.regex.Pattern

@MicronautTest(environments = [PlaywrightSupport.UI_TEST_ENV])
class HttpMonitorDetailsUiTest(private val httpMonitorRepository: HttpMonitorRepository) : UiTestSpec() {
    init {
        "the heading links the URL only if it resolves into a valid one, and shows the template otherwise" {
            val resolvable = createHttpMonitor(
                httpMonitorRepository,
                monitorName = "Templated URL",
                url = "https://{{ metaValues.host }}/health",
                metaValues = mapOf("host" to "example.com"),
            )
            // Stored directly, as the API rejects both of them
            val unresolvable = createHttpMonitor(
                httpMonitorRepository,
                monitorName = "Unresolvable URL",
                url = "https://{{ metaValues.missing }}/health",
            )
            val notAUrl = createHttpMonitor(
                httpMonitorRepository,
                monitorName = "Template Of A Script",
                url = "{{ metaValues.url }}",
                metaValues = mapOf("url" to "javascript:alert(1)"),
            )

            val page = newPage()
            val details = HttpMonitorDetailsPage(page)
            details.navigate(resolvable.id)
            assertThat(details.targetLink).hasAttribute("href", "https://example.com/health")
            assertThat(details.targetLink).containsText("https://example.com/health")

            listOf(unresolvable, notAUrl).forEach { monitor ->
                details.navigate(monitor.id)
                assertThat(details.headingElements).containsText(monitor.url)
                assertThat(details.targetLink).hasCount(0)
            }
        }

        "a seeded monitor's detail page renders the uptime, metrics and SSL blocks and the latency chart" {
            val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "Detail Page Monitor")

            val page = newPage()
            val details = HttpMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.heading(monitor.name)).isVisible()
            assertThat(details.uptimeSection).isVisible()
            assertThat(details.metricsSection).isVisible()
            assertThat(details.sslSection).isVisible()
            // ApexCharts renders an <svg> even with no data (its no-data state).
            assertThat(details.latencyChartSvg).isVisible()
            assertThat(details.metricsPeriodSelector).hasValue("PT24H")
            assertThat(details.metricsRangeFrom).isEmpty()
            assertThat(details.metricsRangeTo).isEmpty()
        }

        "an ongoing incident is marked on the latency chart, even without any latency logs in the period" {
            // An HTTP monitor only logs the latency of its successful checks, so there are no logs while it's down
            val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "Down Detail Monitor")
            createHttpUptimeEventRecord(
                dslContext,
                monitorId = monitor.id,
                status = UptimeStatus.DOWN,
                startedAt = getCurrentTimestamp().minusHours(INCIDENT_STARTED_HOURS_AGO),
                endedAt = null,
                error = "Connection refused",
            )

            val page = newPage()
            val details = HttpMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.incidentMarkers).hasCount(1)
            details.incidentMarkers.first().hover()
            assertThat(details.incidentMarkerTooltip).containsText("Connection refused")
        }

        "the monitor can be paused and resumed from its detail page" {
            val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "Detail Toggle Monitor")

            val page = newPage()
            val details = HttpMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.pauseControl).isVisible()

            details.toggleButton.click()
            assertThat(details.resumeControl).isVisible()
            // The paused state arrives via the heading's refresh, which must not nest the heading
            assertThat(details.uptimeSummary).containsText(Messages.monitorIsPaused())
            assertThat(details.headingElements).hasCount(1)

            details.toggleButton.click()
            assertThat(details.pauseControl).isVisible()
        }

        "the monitor can be deleted from its detail page, which leads back to the list" {
            createHttpMonitor(httpMonitorRepository, monitorName = "Kept Monitor")
            val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "Doomed Monitor")

            val page = newPage()
            val details = HttpMonitorDetailsPage(page)
            details.navigate(monitor.id)

            val deleteModal = details.openDeleteModal()
            assertThat(deleteModal.question).hasText(Messages.monitorDeleteQuestion(monitor.name))
            deleteModal.confirm()

            assertThat(page).hasURL(Pattern.compile(".*/http-monitors(\\?.*)?$"))
            val list = HttpMonitorListPage(page)
            assertThat(list.rowByName("Kept Monitor")).isVisible()
            assertThat(list.rowByName("Doomed Monitor")).hasCount(0)
        }

        "the heading flags a proxy that is not configured anymore" {
            val monitor = createHttpMonitor(
                httpMonitorRepository,
                monitorName = "Dangling Proxy",
                proxy = "removed-proxy",
            )

            val page = newPage()
            val details = HttpMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.proxyBadge).containsText(Messages.proxyNotConfiguredBadge())
        }

        "a monitor under an active maintenance window shows the maintenance indicator in its heading" {
            val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "Maintained Detail Monitor")
            createMaintenanceWindow(
                dslContext,
                name = "HTTP detail maintenance",
                enabled = true,
                monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name)),
            )

            val page = newPage()
            val details = HttpMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.maintenanceIndicator).isVisible()
        }
    }

    companion object {
        private const val INCIDENT_STARTED_HOURS_AGO = 3L
    }
}
