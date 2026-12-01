package com.kuvaszuptime.kuvasz.controllers.monitor

import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.models.dto.event.EventSortField
import com.kuvaszuptime.kuvasz.models.dto.event.PushUptimeEventDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDocs
import com.kuvaszuptime.kuvasz.models.dto.monitor.PushMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatSortField
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.dto.pagination.PaginationDocs
import com.kuvaszuptime.kuvasz.models.dto.pagination.SortOrder
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.QueryValue
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Min
import java.time.Duration
import java.time.OffsetDateTime

interface PushMonitorV3Operations {

    @Operation(summary = "Get the monitors with their details, page by page")
    @Get("/")
    fun getMonitorsPage(
        @QueryValue
        @Parameter(required = false)
        enabled: Boolean?,
        @QueryValue
        @Parameter(required = false)
        uptimeStatus: List<UptimeStatus>?,
        @QueryValue
        @Parameter(required = false, description = MonitorDocs.CATEGORY_FILTER)
        category: String?,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.MONITOR_NAME_FILTER)
        name: String?,
        @QueryValue(defaultValue = PageRequest.DEFAULT_PAGE_PARAM)
        @Parameter(required = false, description = PaginationDocs.PAGE)
        @Min(1)
        page: Int,
        @QueryValue(defaultValue = PageRequest.DEFAULT_SIZE_PARAM)
        @Parameter(required = false, description = PaginationDocs.SIZE)
        @Min(1)
        size: Int,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.MONITOR_SORTED_BY)
        sortedBy: PushMonitorSortField?,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.SORT_ORDER)
        sortOrder: SortOrder?,
    ): PagedResult<PushMonitorDetailsDto>

    @Operation(summary = "Get the uptime events of the given monitor, page by page")
    @Get("/{monitorId}/uptime-events")
    fun getUptimeEventsPage(
        monitorId: Long,
        @QueryValue(defaultValue = PageRequest.DEFAULT_PAGE_PARAM)
        @Parameter(required = false, description = PaginationDocs.PAGE)
        @Min(1)
        page: Int,
        @QueryValue(defaultValue = PageRequest.DEFAULT_SIZE_PARAM)
        @Parameter(required = false, description = PaginationDocs.SIZE)
        @Min(1)
        size: Int,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.EVENT_SORTED_BY)
        sortedBy: EventSortField?,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.SORT_ORDER)
        sortOrder: SortOrder?,
    ): PagedResult<PushUptimeEventDto>

    @Operation(
        summary = "Get the recorded heartbeats, failures and missed heartbeats of the given monitor, page by page",
        description = "Only the monitors with an enabled heartbeat history record them",
    )
    @Get("/{monitorId}/heartbeats")
    fun getHeartbeatsPage(
        monitorId: Long,
        @QueryValue
        @Parameter(
            required = false,
            schema = Schema(implementation = Duration::class, description = PaginationDocs.HISTORY_PERIOD),
        )
        period: Duration?,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.HISTORY_FROM)
        from: OffsetDateTime?,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.HISTORY_TO)
        to: OffsetDateTime?,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.HEARTBEAT_TYPE_FILTER)
        type: PushHeartbeatType?,
        @QueryValue(defaultValue = PageRequest.DEFAULT_PAGE_PARAM)
        @Parameter(required = false, description = PaginationDocs.PAGE)
        @Min(1)
        page: Int,
        @QueryValue(defaultValue = PageRequest.DEFAULT_SIZE_PARAM)
        @Parameter(required = false, description = PaginationDocs.SIZE)
        @Min(1)
        size: Int,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.HEARTBEAT_SORTED_BY)
        sortedBy: PushHeartbeatSortField?,
        @QueryValue
        @Parameter(required = false, description = PaginationDocs.SORT_ORDER)
        sortOrder: SortOrder?,
    ): PagedResult<PushHeartbeatDto>
}
