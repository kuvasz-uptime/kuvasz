package com.kuvaszuptime.kuvasz.ui.fragments.monitor.push

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.pagination.ListDefaults
import com.kuvaszuptime.kuvasz.ui.CSSClass.*
import com.kuvaszuptime.kuvasz.ui.components.*
import com.kuvaszuptime.kuvasz.ui.fragments.monitor.*
import com.kuvaszuptime.kuvasz.ui.utils.*
import com.kuvaszuptime.kuvasz.util.UIDefaults
import com.kuvaszuptime.kuvasz.util.formatAsSimpleInterval
import kotlinx.html.*
import kotlinx.html.stream.*
import java.time.Duration
import java.time.OffsetDateTime

private const val PERIOD_PARAM = "period"

class PushHeartbeatListFilters internal constructor(params: QueryParams) : ListFilters {

    val period: DefaultedChoiceFilter<Duration> = heartbeatPeriodFilter(params)

    val from: DateTimeFilter = dateTimeFilter(params, "from", Messages.metricsFromLabel())

    val to: DateTimeFilter = dateTimeFilter(params, "to", Messages.metricsToLabel())

    val type: ChoiceFilter<PushHeartbeatType> = choiceFilter(
        params,
        "type",
        Messages.type(),
        anyLabel = Messages.allHeartbeatTypes(),
        options = enumOptions(PushHeartbeatType.entries) { it.label },
    )

    // The range to show instead of the period, if both of its ends are given, and its start is the earlier one
    val range: Pair<OffsetDateTime, OffsetDateTime>? = from.value?.let { start ->
        to.value?.takeIf { start.isBefore(it) }?.let { end -> start to end }
    }

    override val all: List<ListFilter> = listOf(period, from, to, type)
}

private fun heartbeatPeriodFilter(params: QueryParams): DefaultedChoiceFilter<Duration> {
    val requested = params(PERIOD_PARAM).firstOrNull()?.let { runCatching { Duration.parse(it) }.getOrNull() }
    val options = UIDefaults.METRICS_PERIOD_SELECTOR_OPTIONS.map {
        FilterOption(it, queryValue = it.toString(), label = it.formatAsSimpleInterval())
    }
    val default = options.first { it.value == Duration.ofDays(UIDefaults.MONITOR_METRICS_PERIOD_DAYS) }
    return DefaultedChoiceFilter(
        param = PERIOD_PARAM,
        label = Messages.periodLabel(),
        options = options,
        default = default,
        selected = options.firstOrNull { it.value == requested } ?: default,
    )
}

internal val PushHeartbeatType.label: String
    get() = when (this) {
        PushHeartbeatType.HEARTBEAT -> Messages.heartbeatTypeHeartbeat()
        PushHeartbeatType.FAILURE -> Messages.heartbeatTypeFailure()
        PushHeartbeatType.MISSED -> Messages.heartbeatTypeMissed()
        PushHeartbeatType.PAUSED -> Messages.heartbeatTypePaused()
        PushHeartbeatType.RESUMED -> Messages.heartbeatTypeResumed()
    }

typealias PushHeartbeatListQuery = ListQuery<PushHeartbeatSortField, PushHeartbeatListFilters>

fun pushHeartbeatListQuery(params: QueryParams, monitorId: Long): PushHeartbeatListQuery = ListQuery.parse(
    params = { name ->
        when (name) {
            ListQuery.PAGE_PARAM, ListQuery.SIZE_PARAM -> params(name)
            else -> emptyList()
        }
    },
    path = "${MonitorTypeUiConfig.PUSH.listPath}/$monitorId",
    filters = PushHeartbeatListFilters(params),
    sortFields = emptyList(),
    defaultSorting = ListDefaults.HEARTBEAT_SORTING,
)

internal fun pushHeartbeatListFragmentPath(monitorId: Long): String =
    "${MonitorTypeUiConfig.PUSH.listPath}/fragments/heartbeats/$monitorId"

fun renderPushHeartbeats(heartbeats: PagedResult<PushHeartbeatDto>, query: PushHeartbeatListQuery): String =
    buildString {
        appendHTML().div {
            // The page shown, which is the last one if the requested page is past the end, see listQuery in kuvasz.js
            attributes["data-list-page"] = "${heartbeats.page}"
            heartbeatList(heartbeats, query)
        }
    }

private fun FlowContent.heartbeatList(heartbeats: PagedResult<PushHeartbeatDto>, query: PushHeartbeatListQuery) {
    div {
        classes(COL_12)
        div {
            classes(CARD)
            if (heartbeats.result.isNotEmpty()) {
                div {
                    classes(TABLE_RESPONSIVE)
                    table {
                        classes(TABLE, TABLE_SM, TABLE_VCENTER, CARD_TABLE)
                        testId("heartbeat-table")
                        thead {
                            tr {
                                th {
                                    classes(PX_3)
                                    +Messages.heartbeatTime()
                                }
                                th {
                                    classes(PX_3)
                                    +Messages.type()
                                }
                                th {
                                    classes(PX_3)
                                    +Messages.heartbeatError()
                                }
                            }
                        }
                        tbody {
                            heartbeats.result.forEach { heartbeat ->
                                tr {
                                    testId("heartbeat-row")
                                    td {
                                        classes(TEXT_NOWRAP, PX_3)
                                        +heartbeat.createdAt.toDateTimeString()
                                    }
                                    td {
                                        classes(TEXT_NOWRAP, PX_3)
                                        heartbeatTypeBadge(heartbeat.type)
                                    }
                                    td {
                                        classes(TEXT_WRAP, TEXT_BREAK, PX_3)
                                        +heartbeat.error.orEmpty()
                                    }
                                }
                            }
                        }
                    }
                }
                listPagination(heartbeats, query)
            } else {
                div {
                    classes(CARD_BODY)
                    p {
                        classes(TEXT_SECONDARY, TEXT_CENTER)
                        testId("no-heartbeats")
                        +Messages.noHeartbeatsInPeriod()
                    }
                }
            }
        }
    }
}

private fun FlowContent.heartbeatTypeBadge(type: PushHeartbeatType) {
    span {
        classes(
            BADGE,
            when (type) {
                PushHeartbeatType.HEARTBEAT -> BG_GREEN_LT
                PushHeartbeatType.FAILURE -> BG_RED_LT
                PushHeartbeatType.MISSED -> BG_ORANGE_LT
                PushHeartbeatType.PAUSED -> BG_SECONDARY_LT
                PushHeartbeatType.RESUMED -> BG_BLUE_LT
            },
        )
        +type.label
    }
}
