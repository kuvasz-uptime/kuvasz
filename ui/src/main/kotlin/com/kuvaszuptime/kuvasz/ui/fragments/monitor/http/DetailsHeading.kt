package com.kuvaszuptime.kuvasz.ui.fragments.monitor.http

import com.kuvaszuptime.kuvasz.models.dto.monitor.HttpMonitorDetailsDto
import com.kuvaszuptime.kuvasz.ui.*
import com.kuvaszuptime.kuvasz.ui.CSSClass.*
import com.kuvaszuptime.kuvasz.ui.components.*
import com.kuvaszuptime.kuvasz.ui.fragments.monitor.*
import com.kuvaszuptime.kuvasz.ui.icons.*
import com.kuvaszuptime.kuvasz.ui.utils.*
import kotlinx.html.*
import kotlinx.html.stream.*

fun renderHttpMonitorDetailsHeading(monitor: HttpMonitorDetailsDto, configuredProxies: List<String>): String =
    buildString { appendHTML().div { httpMonitorDetailsHeading(monitor, configuredProxies) } }

internal fun FlowContent.httpMonitorDetailsHeading(monitor: HttpMonitorDetailsDto, configuredProxies: List<String>) =
    monitorDetailsHeading(MonitorTypeUiConfig.HTTP, monitor) {
        a(href = "#http-monitor-details-ssl-summary") {
            classes(LIST_INLINE_ITEM, ALIGN_MIDDLE, TEXT_WRAP, TEXT_BREAK)
            sslStatusOfMonitor(monitor, withTooltip = false)
        }
        val resolvedUrl = monitor.resolvedUrl
        if (resolvedUrl != null) {
            li {
                classes(LIST_INLINE_ITEM, ALIGN_MIDDLE)
                a(href = resolvedUrl) {
                    targetBlank()
                    classes(LINK_SECONDARY)
                    inlineStatusBadge(
                        text = resolvedUrl.abbreviate(MONITOR_TARGET_MAX_LENGTH),
                        icon = Icon.EXTERNAL_LINK,
                        color = Color.DEFAULT,
                    )
                }
            }
        } else {
            monitorTargetBadge(monitor.url.abbreviate(MONITOR_TARGET_MAX_LENGTH), Icon.EXTERNAL_LINK)
        }
        monitor.proxy?.let { proxy -> listItemProxyBadge(proxy, configuredProxies) }
    }
