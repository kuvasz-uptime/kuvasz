package com.kuvaszuptime.kuvasz.mcp

import com.kuvaszuptime.kuvasz.controllers.monitor.CheckPushMonitorsWritable
import com.kuvaszuptime.kuvasz.mcp.ToolNames.GET_APP_SETTINGS
import com.kuvaszuptime.kuvasz.mcp.ToolNames.LIST_INTEGRATIONS
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.mcp.schemas.DeleteResultSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushHeartbeatListSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushHeartbeatSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorCreatorSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorDetailsSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorListSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorStatsSchema
import com.kuvaszuptime.kuvasz.mcp.schemas.PushMonitorSummarySchema
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorDto
import com.kuvaszuptime.kuvasz.models.pagination.ListDefaults
import com.kuvaszuptime.kuvasz.services.check.push.PushMonitorActions
import com.kuvaszuptime.kuvasz.validation.throwIfNotEmpty
import io.micronaut.mcp.annotations.Tool
import io.micronaut.mcp.annotations.ToolArg
import io.micronaut.validation.validator.Validator
import jakarta.inject.Singleton

@Singleton
@CheckMcpWritable
class PushMonitorTools(
    private val pushMonitorActions: PushMonitorActions,
    private val validator: Validator,
) {

    @Tool(
        name = ToolNames.LIST_PUSH_MONITORS,
        description = "Lists the push (heartbeat) monitors configured in Kuvasz with their current uptime status, " +
            "sorted by their name by default." +
            ListToolArgs.PAGINATION_NOTE + UntrustedText.TOOL_NOTE,
        annotations = Tool.ToolAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true)
    )
    fun listPushMonitors(
        @ToolArg(description = ListToolArgs.MONITOR_NAME) name: String? = null,
        @ToolArg(description = ListToolArgs.PAGE) page: Int? = null,
        @ToolArg(description = ListToolArgs.SIZE) size: Int? = null,
        @ToolArg(description = ListToolArgs.SORTED_BY) sortedBy: String? = null,
        @ToolArg(description = ListToolArgs.SORT_ORDER) sortOrder: String? = null,
    ): PushMonitorListSchema {
        val monitors = pushMonitorActions.getMonitorsPage(
            enabled = null,
            uptimeStatus = emptyList(),
            categoryFilter = null,
            name = name,
            sorting = sortingOf(sortedBy, sortOrder, default = ListDefaults.PUSH_MONITOR_SORTING),
            pageRequest = pageRequestOf(page, size),
        )
        return PushMonitorListSchema(
            monitors = monitors.result.map { PushMonitorSummarySchema.fromDto(it) },
            page = monitors.page,
            size = monitors.size,
            totalCount = monitors.totalCount,
            totalPages = monitors.totalPages,
        )
    }

    @Tool(
        name = ToolNames.GET_PUSH_MONITOR_DETAILS,
        description = "Get detailed information about a specific push (heartbeat) monitor by its ID." +
            UntrustedText.TOOL_NOTE,
        annotations = Tool.ToolAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true)
    )
    fun getPushMonitorDetails(
        @ToolArg(description = "The numeric ID of the push monitor") monitorId: Long,
    ): PushMonitorDetailsSchema =
        PushMonitorDetailsSchema.fromDto(pushMonitorActions.getMonitorDetails(monitorId))

    @Tool(
        name = ToolNames.CREATE_PUSH_MONITOR,
        description = "Creates a new push (heartbeat) monitor. 'name', 'heartbeatInterval', and 'clientSecret'" +
            " are required; all other fields use sensible defaults." +
            "Refer to the docs for the default values: https://kuvasz-uptime.dev/management/push-monitors/." +
            "The available integrations can be found via the $LIST_INTEGRATIONS tool." +
            "This tool will work only if 'arePushMonitorsReadOnly' from the $GET_APP_SETTINGS tool " +
            "call is 'false', otherwise it will return with an error.",
        annotations = Tool.ToolAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = false)
    )
    @CheckPushMonitorsWritable
    fun createPushMonitor(input: PushMonitorCreatorSchema): PushMonitorSchema {
        val creatorDto = input.toDto()
        validator.validate(creatorDto).throwIfNotEmpty()
        return PushMonitorSchema.fromDto(PushMonitorDto.fromMonitorRecord(pushMonitorActions.createMonitor(creatorDto)))
    }

    @Tool(
        name = ToolNames.GET_PUSH_MONITOR_STATS,
        description = "Get uptime statistics for a specific push (heartbeat) monitor.",
        annotations = Tool.ToolAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = false)
    )
    fun getPushMonitorStats(
        @ToolArg(description = "The numeric ID of the push monitor") monitorId: Long,
        @ToolArg(description = "ISO 8601 look-back window, e.g. 'P1D' or 'PT12H'. Defaults to P1D.")
        period: String? = null,
    ): PushMonitorStatsSchema {
        val stats = pushMonitorActions.getMonitorStats(
            monitorId = monitorId,
            period = period.asDuration() ?: DEFAULT_STATS_PERIOD,
        )
        return PushMonitorStatsSchema.fromDto(stats)
    }

    @Tool(
        name = ToolNames.LIST_PUSH_MONITOR_HEARTBEATS,
        description = "Lists the recorded heartbeats, failures and missed heartbeats of a push (heartbeat) monitor, " +
            "the newest first by default. They show whether a job ran on time, ran late, failed (with its error), " +
            "or didn't run at all. Only the monitors with 'heartbeatHistoryEnabled' record them, and only for as " +
            "long as the latency data retention ('latencyDataRetentionDays' from the $GET_APP_SETTINGS tool). " +
            "Defaults to the last 24 hours." + ListToolArgs.PAGINATION_NOTE +
            UntrustedText.TOOL_NOTE,
        annotations = Tool.ToolAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = false)
    )
    fun listPushMonitorHeartbeats(
        @ToolArg(description = "The numeric ID of the push monitor") monitorId: Long,
        @ToolArg(description = "ISO 8601 duration look-back window, e.g. 'PT24H' or 'P7D'. Use it instead of " +
            "'from' and 'to'. Defaults to PT24H if none of them is given.")
        period: String? = null,
        @ToolArg(description = "The start of a range (inclusive) as an ISO 8601 date-time with an offset, e.g. " +
            "'2026-11-30T08:00:00Z'. Give it together with 'to', instead of 'period'.")
        from: String? = null,
        @ToolArg(description = "The end of a range (inclusive) as an ISO 8601 date-time with an offset, later than " +
            "'from'. Give it together with 'from', instead of 'period'.")
        to: String? = null,
        @ToolArg(description = "Filter by the type of the heartbeats, one of: 'HEARTBEAT', 'FAILURE', 'MISSED', " +
            "'PAUSED' (the monitor was disabled, nothing else is recorded until it's enabled again), 'RESUMED' (it " +
            "was enabled again). " +
            "Omit for every type.")
        type: String? = null,
        @ToolArg(description = ListToolArgs.PAGE) page: Int? = null,
        @ToolArg(description = ListToolArgs.SIZE) size: Int? = null,
        @ToolArg(description = ListToolArgs.SORTED_BY) sortedBy: String? = null,
        @ToolArg(description = ListToolArgs.SORT_ORDER) sortOrder: String? = null,
    ): PushHeartbeatListSchema {
        val heartbeats = pushMonitorActions.getHeartbeatsPage(
            monitorId = monitorId,
            period = period.asDuration(),
            from = from.asOffsetDateTime(),
            to = to.asOffsetDateTime(),
            type = type?.ifBlank { null }?.toEnumArg<PushHeartbeatType>("type"),
            sorting = sortingOf(sortedBy, sortOrder, default = ListDefaults.HEARTBEAT_SORTING),
            pageRequest = pageRequestOf(page, size),
        )
        return PushHeartbeatListSchema(
            heartbeats = heartbeats.result.map { PushHeartbeatSchema.fromDto(it) },
            page = heartbeats.page,
            size = heartbeats.size,
            totalCount = heartbeats.totalCount,
            totalPages = heartbeats.totalPages,
        )
    }

    @Tool(
        name = ToolNames.TOGGLE_PUSH_MONITOR,
        description = "Enables or disables a push (heartbeat) monitor." +
            "This tool will work only if 'arePushMonitorsReadOnly' from the $GET_APP_SETTINGS tool " +
            "call is 'false', otherwise it will return with an error.",
        annotations = Tool.ToolAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = true)
    )
    @CheckPushMonitorsWritable
    fun togglePushMonitor(
        @ToolArg(description = "The numeric ID of the push monitor") monitorId: Long,
        @ToolArg(description = "Set to true to enable the monitor, false to disable it") enabled: Boolean,
    ) = PushMonitorSchema.fromDto(
        PushMonitorDto.fromMonitorRecord(
            pushMonitorActions.updateMonitor(monitorId, monitorToggleUpdate(enabled))
        )
    )

    @Tool(
        name = ToolNames.DELETE_PUSH_MONITOR,
        description = "Permanently deletes a push (heartbeat) monitor by its ID, " +
            "including all its history and events. " +
            "This tool will work only if 'arePushMonitorsReadOnly' from the $GET_APP_SETTINGS tool " +
            "call is 'false', otherwise it will return with an error. " +
            "It will also fail if the monitor is referenced by a read-only status page.",
        annotations = Tool.ToolAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true)
    )
    @CheckPushMonitorsWritable
    fun deletePushMonitor(
        @ToolArg(description = "The numeric ID of the push monitor") monitorId: Long,
    ): DeleteResultSchema {
        pushMonitorActions.deleteMonitorById(monitorId)
        return DeleteResultSchema(deleted = true, id = monitorId)
    }
}
