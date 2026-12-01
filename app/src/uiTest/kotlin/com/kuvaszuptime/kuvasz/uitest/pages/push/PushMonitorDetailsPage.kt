package com.kuvaszuptime.kuvasz.uitest.pages.push

import com.kuvaszuptime.kuvasz.uitest.pages.common.PagedListView
import com.kuvaszuptime.kuvasz.uitest.pages.common.byRole
import com.microsoft.playwright.Locator
import com.microsoft.playwright.Page
import com.microsoft.playwright.options.AriaRole

// A push monitor's detail page at `/push-monitors/{id}`: uptime block + incidents, and the heartbeat history if on.
private const val HEARTBEAT_CHART_ID = "push-monitor-details-heartbeat-chart"
private const val HEARTBEAT_LIST_ID = "push-monitor-details-heartbeats"

class PushMonitorDetailsPage(private val page: Page) {

    fun heading(name: String): Locator = page.byRole(AriaRole.HEADING, name)

    val uptimeSection: Locator get() = page.getByTestId("uptime-block-title")

    // The maintenance indicator (a tool icon) rendered in the header while the monitor is under maintenance.
    val maintenanceIndicator: Locator get() = page.locator("#push-monitor-detail-heading .icon-tabler-tool")

    val content: Locator get() = page.locator("#push-monitor-details-content")

    // The heading of the heartbeat history, which is the only metrics block of a push monitor
    val heartbeatHistoryTitle: Locator get() = page.getByTestId("metrics-block-title")

    // The chart itself, not the icons of its legend, which are SVGs too
    val heartbeatChartSvg: Locator get() = page.locator("#$HEARTBEAT_CHART_ID svg.apexcharts-svg")

    // The line of the longest gaps between the signals
    val heartbeatGapLine: Locator
        get() = page.locator("#$HEARTBEAT_CHART_ID .apexcharts-line-series path.apexcharts-line")

    // The dots of the failures and the missed heartbeats on the chart, and the tooltip of the hovered one
    val signalDots: Locator get() = page.locator("#$HEARTBEAT_CHART_ID .apexcharts-point-annotation-marker")
    val signalDotTooltip: Locator get() = page.locator(".apexcharts-annotation-tooltip")

    // The labels of the lines of the heartbeat interval and the deadline, e.g. "Heartbeat interval: 10m"
    val referenceLineLabels: Locator get() = page.locator("#$HEARTBEAT_CHART_ID .apexcharts-yaxis-annotations text")

    // The shaded times when the monitor was disabled, and their labels
    val pauseBands: Locator get() = page.locator("#$HEARTBEAT_CHART_ID .apexcharts-annotation-rect")
    val pauseBandLabels: Locator get() = page.locator("#$HEARTBEAT_CHART_ID .apexcharts-xaxis-annotation-label")

    // The period selector of the chart, and the pickers of the start and the end of a custom range
    val metricsPeriodSelector: Locator get() = page.getByTestId("metrics-period-selector")
    val metricsRangeFrom: Locator get() = page.getByTestId("metrics-range-from")
    val metricsRangeTo: Locator get() = page.getByTestId("metrics-range-to")

    // The switch that turns the periodic refresh of the history on and off
    val autoRefreshToggle: Locator get() = page.locator("input[name=autoRefreshToggle]")

    // The list of the heartbeats below the chart
    val heartbeatList: PagedListView get() = PagedListView(page, HEARTBEAT_LIST_ID)
    val heartbeatRows: Locator get() = page.locator("#$HEARTBEAT_LIST_ID").getByTestId("heartbeat-row")
    val noHeartbeats: Locator get() = page.locator("#$HEARTBEAT_LIST_ID").getByTestId("no-heartbeats")

    val configureButton: Locator get() = page.getByTestId("configure-button")

    // The heading refreshes itself in place, so its id must stay unique on the page
    val headingElements: Locator get() = page.locator("#push-monitor-detail-heading")

    // Swapped out-of-band by every heading refresh
    val uptimeSummary: Locator get() = page.locator("#push-monitor-details-uptime-summary")

    // The badge in the header showing the monitor's category, if it has one
    val categoryBadge: Locator get() = page.getByTestId("monitor-category-badge")

    val uniqueNameBadge: Locator get() = page.getByTestId("monitor-unique-name-badge")

    // The pause/resume control in the header: shows a pause icon while running, a play icon once paused.
    val toggleButton: Locator get() = page.getByTestId("toggle-monitor-button")
    val pauseControl: Locator get() = toggleButton.locator(".icon-tabler-player-pause")
    val resumeControl: Locator get() = toggleButton.locator(".icon-tabler-player-play")

    fun typeRangeEnd(picker: Locator, value: String) {
        picker.fill(value)
        picker.dispatchEvent("change")
    }

    fun navigate(monitorId: Long) {
        page.navigate("/push-monitors/$monitorId")
    }

    fun openConfigureModal(): PushMonitorFormModal {
        configureButton.click()
        return PushMonitorFormModal(page)
    }
}
