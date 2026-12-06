package com.kuvaszuptime.kuvasz.uitest.pages.http

import com.kuvaszuptime.kuvasz.uitest.pages.common.DeleteModalView
import com.kuvaszuptime.kuvasz.uitest.pages.common.byRole
import com.microsoft.playwright.Locator
import com.microsoft.playwright.Page
import com.microsoft.playwright.options.AriaRole

// An HTTP monitor's detail page at `/http-monitors/{id}` (uptime/latency/SSL blocks + the latency chart).
class HttpMonitorDetailsPage(private val page: Page) {

    fun heading(name: String): Locator = page.byRole(AriaRole.HEADING, name)

    val configureButton: Locator get() = page.getByTestId("configure-button")

    // The heading refreshes itself in place, so its id must stay unique on the page
    val headingElements: Locator get() = page.locator("#http-monitor-detail-heading")

    // The link to the monitored URL, which is only there if the URL could be resolved into a valid one
    val targetLink: Locator get() = headingElements.locator("a[target='_blank']")

    // Swapped out-of-band by every heading refresh
    val uptimeSummary: Locator get() = page.locator("#http-monitor-details-uptime-summary")

    // The badge in the header showing the monitor's category, if it has one
    val categoryBadge: Locator get() = page.getByTestId("monitor-category-badge")

    val uniqueNameBadge: Locator get() = page.getByTestId("monitor-unique-name-badge")

    // The proxy the monitor is checked through, or the warning about one that is not configured anymore.
    val proxyBadge: Locator get() = page.locator("#http-monitor-detail-heading").getByTestId("proxy-badge")

    // The pause/resume control in the header: shows a pause icon while running, a play icon once paused.
    val toggleButton: Locator get() = page.getByTestId("toggle-monitor-button")
    val pauseControl: Locator get() = toggleButton.locator(".icon-tabler-player-pause")
    val resumeControl: Locator get() = toggleButton.locator(".icon-tabler-player-play")

    val uptimeSection: Locator get() = page.getByTestId("uptime-block-title")
    val metricsSection: Locator get() = page.getByTestId("metrics-block-title")
    val sslSection: Locator get() = page.getByTestId("ssl-block-title")

    // The maintenance indicator (a tool icon) rendered in the header while the monitor is under maintenance.
    val maintenanceIndicator: Locator get() = page.locator("#http-monitor-detail-heading .icon-tabler-tool")

    // The ApexCharts container; once rendered it holds an `<svg>`.
    val latencyChartSvg: Locator get() = page.locator("#monitor-details-latency-chart svg")

    // The markers of the incidents' starts and ends on the chart, and the tooltip shown when one of them is hovered
    val incidentMarkers: Locator get() =
        page.locator("#monitor-details-latency-chart .apexcharts-point-annotation-marker")
    val incidentMarkerTooltip: Locator get() = page.locator(".apexcharts-annotation-tooltip")

    // The period selector of the metrics, and the pickers of the start and the end of a custom range
    val metricsPeriodSelector: Locator get() = page.getByTestId("metrics-period-selector")
    val metricsRangeFrom: Locator get() = page.getByTestId("metrics-range-from")
    val metricsRangeTo: Locator get() = page.getByTestId("metrics-range-to")

    fun navigate(monitorId: Long) {
        page.navigate("/http-monitors/$monitorId")
    }

    fun openConfigureModal(): HttpMonitorFormModal {
        configureButton.click()
        return HttpMonitorFormModal(page)
    }

    fun openDeleteModal(): DeleteModalView {
        page.getByTestId("delete-button").click()
        return DeleteModalView(page)
    }
}
