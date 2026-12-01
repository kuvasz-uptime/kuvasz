package com.kuvaszuptime.kuvasz.controllers.monitor

import com.kuvaszuptime.kuvasz.OpenApiSecuritySchemes
import com.kuvaszuptime.kuvasz.OpenApiTags
import com.kuvaszuptime.kuvasz.controllers.API_V3_PREFIX
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.models.dto.event.EventSortField
import com.kuvaszuptime.kuvasz.models.dto.event.PushUptimeEventDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.PushMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatSortField
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.dto.pagination.SortOrder
import com.kuvaszuptime.kuvasz.models.monitor.CategoryFilter
import com.kuvaszuptime.kuvasz.models.pagination.ListDefaults
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.models.pagination.Sorting
import com.kuvaszuptime.kuvasz.services.check.push.PushMonitorActions
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Controller
import io.micronaut.scheduling.TaskExecutors
import io.micronaut.scheduling.annotation.ExecuteOn
import io.micronaut.validation.Validated
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import io.swagger.v3.oas.annotations.tags.Tag
import java.time.Duration
import java.time.OffsetDateTime

@Controller("${API_V3_PREFIX}/push-monitors", produces = [MediaType.APPLICATION_JSON])
@Validated
@Tag(name = OpenApiTags.PUSH_MONITORS)
@SecurityRequirements(
    SecurityRequirement(name = OpenApiSecuritySchemes.API_KEY),
    SecurityRequirement(name = OpenApiSecuritySchemes.BEARER_AUTH)
)
class PushMonitorV3Controller(
    private val monitorActions: PushMonitorActions,
) : PushMonitorV3Operations {

    @ApiResponses(
        ApiResponse(
            responseCode = "200",
            description = "Successful query",
        )
    )
    @ExecuteOn(TaskExecutors.BLOCKING)
    override fun getMonitorsPage(
        enabled: Boolean?,
        uptimeStatus: List<UptimeStatus>?,
        category: String?,
        name: String?,
        page: Int,
        size: Int,
        sortedBy: PushMonitorSortField?,
        sortOrder: SortOrder?,
    ): PagedResult<PushMonitorDetailsDto> =
        monitorActions.getMonitorsPage(
            enabled = enabled,
            uptimeStatus = uptimeStatus.orEmpty(),
            categoryFilter = CategoryFilter.fromQueryParam(category),
            name = name,
            sorting = Sorting.of(sortedBy, sortOrder, default = ListDefaults.PUSH_MONITOR_SORTING),
            pageRequest = PageRequest(page, size),
        )

    @ApiResponses(
        ApiResponse(
            responseCode = "200",
            description = "Successful query",
        ),
        ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = [Content(schema = Schema(implementation = ServiceError::class))]
        )
    )
    @ExecuteOn(TaskExecutors.BLOCKING)
    override fun getUptimeEventsPage(
        monitorId: Long,
        page: Int,
        size: Int,
        sortedBy: EventSortField?,
        sortOrder: SortOrder?,
    ): PagedResult<PushUptimeEventDto> =
        monitorActions.getUptimeEventsPage(
            monitorId = monitorId,
            sorting = Sorting.of(sortedBy, sortOrder, default = ListDefaults.EVENT_SORTING),
            pageRequest = PageRequest(page, size),
        )

    @ApiResponses(
        ApiResponse(
            responseCode = "200",
            description = "Successful query",
        ),
        ApiResponse(
            responseCode = "400",
            description = "Bad request",
            content = [Content(schema = Schema(implementation = ServiceError::class))]
        ),
        ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = [Content(schema = Schema(implementation = ServiceError::class))]
        )
    )
    @ExecuteOn(TaskExecutors.BLOCKING)
    override fun getHeartbeatsPage(
        monitorId: Long,
        period: Duration?,
        from: OffsetDateTime?,
        to: OffsetDateTime?,
        type: PushHeartbeatType?,
        page: Int,
        size: Int,
        sortedBy: PushHeartbeatSortField?,
        sortOrder: SortOrder?,
    ): PagedResult<PushHeartbeatDto> =
        monitorActions.getHeartbeatsPage(
            monitorId = monitorId,
            period = period,
            from = from,
            to = to,
            type = type,
            sorting = Sorting.of(sortedBy, sortOrder, default = ListDefaults.HEARTBEAT_SORTING),
            pageRequest = PageRequest(page, size),
        )
}
