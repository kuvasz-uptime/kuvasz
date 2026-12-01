package com.kuvaszuptime.kuvasz.ui.fragments.monitor.push

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.dto.monitor.PushMonitorDetailsDto
import com.kuvaszuptime.kuvasz.ui.CSSClass.*
import com.kuvaszuptime.kuvasz.ui.components.*
import com.kuvaszuptime.kuvasz.ui.fragments.monitor.*
import com.kuvaszuptime.kuvasz.ui.utils.*
import kotlinx.html.*

private const val HEARTBEAT_CHART_ID = "push-monitor-details-heartbeat-chart"
private const val HEARTBEAT_LIST_ID = "push-monitor-details-heartbeats"
private const val TYPE_FILTER_WIDTH_STYLE = "width: 12.0rem;"

// Heartbeats arrive whenever the client sends them, not at the interval of a check, so the history is refreshed as
// often as the charts can be
private const val HEARTBEAT_HISTORY_REFRESH_SECONDS = 30

internal fun FlowContent.pushHeartbeatHistoryBlock(monitor: PushMonitorDetailsDto) =
    monitorMetricsBlock(
        typeUiConfig = MonitorTypeUiConfig.PUSH,
        monitorId = monitor.id,
        isMonitorEnabled = monitor.enabled,
        uptimeCheckInterval = HEARTBEAT_HISTORY_REFRESH_SECONDS,
        title = Messages.heartbeatHistory(),
    ) {
        metricsChartCard(chartElementId = HEARTBEAT_CHART_ID, title = Messages.timeBetweenSignals())
        heartbeatList(monitor.id)
    }

private fun FlowContent.heartbeatList(monitorId: Long) {
    val query = pushHeartbeatListQuery(params = { emptyList() }, monitorId)
    div {
        xData("pushHeartbeatList(${query.alpineState()})")
        xOn("metrics-auto-refreshed.window", "reload()")
        div {
            classes(D_FLEX, FLEX_WRAP, ALIGN_ITEMS_CENTER, GAP_2, MB_3)
            h3 {
                classes(MB_0, ME_AUTO)
                +Messages.receivedHeartbeats()
            }
            div {
                style = TYPE_FILTER_WIDTH_STYLE
                choiceFilterSelect(query.filters.type, cssClasses = setOf(FORM_SELECT_SM))
            }
        }
        pagedList(
            query = query,
            listElementId = HEARTBEAT_LIST_ID,
            fragmentPath = pushHeartbeatListFragmentPath(monitorId),
            refreshEvent = null,
            refreshInterval = null,
            listClasses = setOf(ROW, ROW_CARDS, MB_3),
        )
    }
}
