package com.kuvaszuptime.kuvasz.controllers.incident

import com.kuvaszuptime.kuvasz.OpenApiSecuritySchemes
import com.kuvaszuptime.kuvasz.OpenApiTags
import com.kuvaszuptime.kuvasz.controllers.API_V3_PREFIX
import com.kuvaszuptime.kuvasz.models.IncidentType
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentDto
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.dto.pagination.SortOrder
import com.kuvaszuptime.kuvasz.models.pagination.ListDefaults
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.models.pagination.Sorting
import com.kuvaszuptime.kuvasz.repositories.IncidentListFilter
import com.kuvaszuptime.kuvasz.repositories.IncidentRepository
import com.kuvaszuptime.kuvasz.repositories.periodStart
import com.kuvaszuptime.kuvasz.services.export.CsvExportService
import com.kuvaszuptime.kuvasz.services.export.ExportHandler
import com.kuvaszuptime.kuvasz.services.monitor.historyPeriodOf
import io.micronaut.http.HttpResponse
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Produces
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
import java.io.InputStream
import java.time.Duration
import java.time.OffsetDateTime

@Controller("${API_V3_PREFIX}/incidents", produces = [MediaType.APPLICATION_JSON])
@Validated
@Tag(name = OpenApiTags.INCIDENTS)
@SecurityRequirements(
    SecurityRequirement(name = OpenApiSecuritySchemes.API_KEY),
    SecurityRequirement(name = OpenApiSecuritySchemes.BEARER_AUTH)
)
class IncidentV3Controller(
    private val incidentRepository: IncidentRepository,
    private val csvExportService: CsvExportService,
    private val exportHandler: ExportHandler,
) : IncidentV3Operations {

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
    )
    @ExecuteOn(TaskExecutors.BLOCKING)
    override fun getIncidentsPage(
        monitorId: Long?,
        period: Duration?,
        from: OffsetDateTime?,
        to: OffsetDateTime?,
        includeResolved: Boolean?,
        includeDisabled: Boolean?,
        name: String?,
        page: Int,
        size: Int,
        sortedBy: IncidentSortField?,
        sortOrder: SortOrder?,
    ): PagedResult<IncidentDto> =
        incidentRepository.getIncidentsPage(
            filter = filterOf(monitorId, period, from, to, includeResolved, includeDisabled, null, name),
            sorting = Sorting.of(sortedBy, sortOrder, default = ListDefaults.INCIDENT_SORTING),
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
    )
    @ExecuteOn(TaskExecutors.BLOCKING)
    override fun getIncidentsOfTypePage(
        incidentType: IncidentType,
        monitorId: Long?,
        period: Duration?,
        from: OffsetDateTime?,
        to: OffsetDateTime?,
        includeResolved: Boolean?,
        includeDisabled: Boolean?,
        name: String?,
        page: Int,
        size: Int,
        sortedBy: IncidentSortField?,
        sortOrder: SortOrder?,
    ): PagedResult<IncidentDto> =
        incidentRepository.getIncidentsPage(
            filter = filterOf(monitorId, period, from, to, includeResolved, includeDisabled, incidentType, name),
            sorting = Sorting.of(sortedBy, sortOrder, default = ListDefaults.INCIDENT_SORTING),
            pageRequest = PageRequest(page, size),
        )

    @ApiResponses(
        ApiResponse(
            responseCode = "200",
            description = "Successful query",
            content = [Content(mediaType = MediaType.TEXT_CSV, schema = Schema(type = "string"))],
        ),
        ApiResponse(
            responseCode = "400",
            description = "Bad request",
            content = [
                Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = ServiceError::class))
            ]
        ),
    )
    @Produces(ExportHandler.TEXT_CSV_UTF8)
    @ExecuteOn(TaskExecutors.BLOCKING)
    override fun getCsvIncidentsExport(
        monitorId: Long?,
        period: Duration?,
        from: OffsetDateTime?,
        to: OffsetDateTime?,
        includeResolved: Boolean?,
        includeDisabled: Boolean?,
        type: IncidentType?,
        name: String?,
        sortedBy: IncidentSortField?,
        sortOrder: SortOrder?,
    ): HttpResponse<InputStream> {
        val filter = filterOf(monitorId, period, from, to, includeResolved, includeDisabled, type, name)
        val sorting = Sorting.of(sortedBy, sortOrder, default = ListDefaults.INCIDENT_SORTING)

        return exportHandler.createCsvDownloadFrom(EXPORT_FILE_NAME_PREFIX) { output ->
            csvExportService.writeIncidents(filter, sorting, output)
        }
    }

    /**
     * Without [from] and [to], the incidents of the [period] (or of the default one) until now. With either of them,
     * a valid range has to be given, without a [period].
     */
    private fun filterOf(
        monitorId: Long?,
        period: Duration?,
        from: OffsetDateTime?,
        to: OffsetDateTime?,
        includeResolved: Boolean?,
        includeDisabled: Boolean?,
        type: IncidentType?,
        name: String?,
    ): IncidentListFilter {
        val range = if (from == null && to == null) null else historyPeriodOf(period, from, to)
        return IncidentListFilter(
            monitorId = monitorId,
            from = range?.from ?: periodStart(period ?: ListDefaults.INCIDENT_PERIOD),
            to = range?.to,
            includeResolved = includeResolved ?: ListDefaults.INCIDENT_INCLUDE_RESOLVED,
            includeDisabled = includeDisabled ?: ListDefaults.INCIDENT_INCLUDE_DISABLED,
            type = type,
            name = name,
        )
    }

    companion object {
        private const val EXPORT_FILE_NAME_PREFIX = "kuvasz-incidents-export-"
    }
}
