package com.kuvaszuptime.kuvasz.models.dto.pagination

object PaginationDocs {
    const val PAGE = "The number of the page to return, starting from 1. A page after the last one returns no items."
    const val SIZE = "The number of items on a page"
    const val SORT_ORDER = "The order of the sorting, ASC if it's not given"
    const val MONITOR_NAME_FILTER =
        "Returns only the monitors whose name or display name contains this text, without regard to the case of the " +
            "letters"
    const val MONITOR_SORTED_BY =
        "The field to sort the monitors by, NAME if it's not given. NAME sorts by the display name of the monitors, " +
            "or by their name if they have no display name. Monitors with the same value are sorted by their ID. A " +
            "monitor that has no value for the field yet (e.g. no UPTIME_STATUS before its first check) comes " +
            "last, whatever the order is."
    const val EVENT_SORTED_BY =
        "The field to sort the events by. Without sortedBy and sortOrder, the newest events come first " +
            "(STARTED_AT, DESC). Events with the same value are sorted by their ID. When sorted by ENDED_AT, the " +
            "ongoing events (which haven't ended yet) come last, whatever the order is."
    const val HEARTBEAT_SORTED_BY =
        "The field to sort the heartbeats by. Without sortedBy and sortOrder, the newest heartbeats come first " +
            "(CREATED_AT, DESC). TYPE sorts in the order HEARTBEAT, FAILURE, MISSED, PAUSED, RESUMED. " +
            "Heartbeats with the same value are sorted by their ID."
    const val HEARTBEAT_TYPE_FILTER = "Returns only the heartbeats of this type"
    const val HISTORY_PERIOD =
        "An ISO-8601 Duration string, e.g. PT24H: returns the items of this long period until now. Use it instead " +
            "of from and to. If none of them is given, it's PT24H."
    const val HISTORY_FROM = "The start of a range (inclusive), as an ISO-8601 date-time. It has to be given " +
        "together with to, instead of period."
    const val HISTORY_TO = "The end of a range (inclusive), as an ISO-8601 date-time, later than from. It has to be " +
        "given together with from, instead of period."
    const val INCIDENT_SORTED_BY =
        "The field to sort the incidents by. Without sortedBy and sortOrder, the latest started incidents come " +
            "first (STARTED_AT, DESC). ID is the ID of the event of the incident. MONITOR_NAME sorts by the display " +
            "name of the monitors, or by their name if they have no display name. Incidents with the same value are " +
            "sorted by their type and the ID of their event. When sorted by ENDED_AT, the ongoing incidents (which " +
            "haven't ended yet) come last, whatever the order is."
    const val INCIDENT_PERIOD =
        "An ISO-8601 Duration string, e.g. P7D: returns the incidents that were open at any time of this long period " +
            "until now. Use it instead of from and to. If none of them is given, it's P7D."
    const val INCIDENT_FROM = "The start of a range (inclusive), as an ISO-8601 date-time: returns the incidents " +
        "that were open at any time of the range. It has to be given together with to, instead of period."
    const val INCIDENT_INCLUDE_DISABLED =
        "If true, the incidents of the disabled monitors are returned too, default false. The SSL incidents of a " +
            "monitor with a disabled SSL check count as the ones of a disabled monitor. A monitor given by its ID " +
            "(monitorId) is never left out for being disabled."
    const val INCIDENT_TYPE_FILTER = "Returns only the incidents of this type"
    const val INCIDENT_NAME_FILTER =
        "Returns only the incidents whose monitor's name or display name contains this text, without regard to the " +
            "case of the letters"
    const val STATUS_PAGE_SORTED_BY =
        "The field to sort the status pages by, TITLE if it's not given. Status pages with the same value are sorted " +
            "by their ID."
    const val STATUS_PAGE_NAME_FILTER =
        "Returns only the status pages whose title contains this text, without regard to the case of the letters"
    const val MAINTENANCE_WINDOW_SORTED_BY =
        "The field to sort the maintenance windows by, NAME if it's not given. Maintenance windows with the same " +
            "value are sorted by their ID. When sorted by START, the windows without a fixed start (the manual and " +
            "the recurring ones) come last, whatever the order is."
    const val MAINTENANCE_WINDOW_NAME_FILTER =
        "Returns only the maintenance windows whose name contains this text, without regard to the case of the letters"
}
