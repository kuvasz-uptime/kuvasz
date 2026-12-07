package com.kuvaszuptime.kuvasz.controllers.monitor

import com.kuvaszuptime.kuvasz.OpenApiSecuritySchemes
import com.kuvaszuptime.kuvasz.OpenApiTags
import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.config.DnsMonitorConfig
import com.kuvaszuptime.kuvasz.config.HttpMonitorConfig
import com.kuvaszuptime.kuvasz.config.IcmpMonitorConfig
import com.kuvaszuptime.kuvasz.config.PushMonitorConfig
import com.kuvaszuptime.kuvasz.config.DockerMonitorConfig
import com.kuvaszuptime.kuvasz.config.TcpMonitorConfig
import com.kuvaszuptime.kuvasz.controllers.API_V2_PREFIX
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.models.dto.importing.DnsMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.HttpMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.IcmpMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.MonitorImportDto
import com.kuvaszuptime.kuvasz.models.dto.importing.MonitorImportResultDto
import com.kuvaszuptime.kuvasz.models.dto.importing.PushMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.DockerMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.importing.TcpMonitorImportAdapter
import com.kuvaszuptime.kuvasz.models.dto.monitor.dns.DnsMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.http.HttpMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.icmp.IcmpMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.docker.DockerMonitorExportDto
import com.kuvaszuptime.kuvasz.models.dto.monitor.tcp.TcpMonitorExportDto
import com.kuvaszuptime.kuvasz.models.monitor.dns.DnsMonitorCreator
import com.kuvaszuptime.kuvasz.models.monitor.http.HttpMonitorCreator
import com.kuvaszuptime.kuvasz.models.monitor.icmp.IcmpMonitorCreator
import com.kuvaszuptime.kuvasz.models.monitor.push.PushMonitorCreator
import com.kuvaszuptime.kuvasz.models.monitor.docker.DockerMonitorCreator
import com.kuvaszuptime.kuvasz.models.monitor.tcp.TcpMonitorCreator
import com.kuvaszuptime.kuvasz.services.check.dns.DnsMonitorActions
import com.kuvaszuptime.kuvasz.services.check.http.HttpMonitorActions
import com.kuvaszuptime.kuvasz.services.check.icmp.IcmpMonitorActions
import com.kuvaszuptime.kuvasz.services.check.push.PushMonitorActions
import com.kuvaszuptime.kuvasz.services.check.docker.DockerMonitorActions
import com.kuvaszuptime.kuvasz.services.check.tcp.TcpMonitorActions
import com.kuvaszuptime.kuvasz.services.export.ExportHandler
import com.kuvaszuptime.kuvasz.services.monitor.MonitorImporter
import com.kuvaszuptime.kuvasz.validation.validated
import io.micronaut.http.HttpResponse
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Part
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.QueryValue
import io.micronaut.http.multipart.CompletedFileUpload
import io.micronaut.scheduling.TaskExecutors
import io.micronaut.scheduling.annotation.ExecuteOn
import io.micronaut.validation.Validated
import io.micronaut.validation.validator.Validator
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.ValidationException
import tools.jackson.core.JacksonException
import tools.jackson.dataformat.yaml.YAMLMapper
import tools.jackson.module.kotlin.readValue
import java.io.InputStream

@Controller("${API_V2_PREFIX}/monitors", produces = [MediaType.APPLICATION_JSON])
@Validated
@Tag(name = OpenApiTags.MONITORS)
@SecurityRequirements(
    SecurityRequirement(name = OpenApiSecuritySchemes.API_KEY),
    SecurityRequirement(name = OpenApiSecuritySchemes.BEARER_AUTH)
)
class MonitorController(
    private val httpMonitorActions: HttpMonitorActions,
    private val pushMonitorActions: PushMonitorActions,
    private val icmpMonitorActions: IcmpMonitorActions,
    private val tcpMonitorActions: TcpMonitorActions,
    private val dockerMonitorActions: DockerMonitorActions,
    private val dnsMonitorActions: DnsMonitorActions,
    private val exportHandler: ExportHandler,
    private val monitorImporter: MonitorImporter,
    private val yamlMapper: YAMLMapper,
    private val validator: Validator,
    private val appConfig: AppConfig,
) : MonitorOperations {

    @ApiResponses(
        ApiResponse(
            responseCode = "200",
            description = "Successful query",
            content = [Content(mediaType = MediaType.APPLICATION_YAML)],
        )
    )
    @Produces(MediaType.APPLICATION_YAML)
    @ExecuteOn(TaskExecutors.BLOCKING)
    override fun getYamlMonitorsExport(): HttpResponse<InputStream> {
        val export = mapOf(
            HttpMonitorConfig.CONFIG_PREFIX
                to httpMonitorActions.getHttpMonitorsExport().map { HttpMonitorExportDto.fromMonitorRecord(it) },
            PushMonitorConfig.CONFIG_PREFIX
                to pushMonitorActions.getPushMonitorsExport().map { PushMonitorExportDto.fromMonitorRecord(it) },
            IcmpMonitorConfig.CONFIG_PREFIX
                to icmpMonitorActions.getIcmpMonitorsExport().map { IcmpMonitorExportDto.fromMonitorRecord(it) },
            TcpMonitorConfig.CONFIG_PREFIX
                to tcpMonitorActions.getTcpMonitorsExport().map { TcpMonitorExportDto.fromMonitorRecord(it) },
            DockerMonitorConfig.CONFIG_PREFIX
                to dockerMonitorActions.getDockerMonitorsExport()
                    .map { DockerMonitorExportDto.fromMonitorRecord(it) },
            DnsMonitorConfig.CONFIG_PREFIX
                to dnsMonitorActions.getDnsMonitorsExport().map { DnsMonitorExportDto.fromMonitorRecord(it) },
        )

        return exportHandler.createYamlDownloadFrom(fileNamePrefix = EXPORT_FILE_NAME_PREFIX, content = export)
    }

    @ApiResponses(
        ApiResponse(
            responseCode = "200",
            description = "Successful import or dry-run preview",
            content = [Content(schema = Schema(implementation = MonitorImportResultDto::class))]
        ),
        ApiResponse(
            responseCode = "400",
            description = "Bad request",
            content = [Content(schema = Schema(implementation = ServiceError::class))]
        )
    )
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @ExecuteOn(TaskExecutors.BLOCKING)
    override fun importYamlMonitors(
        @Part file: CompletedFileUpload,
        @QueryValue(defaultValue = "false") dryRun: Boolean,
    ): MonitorImportResultDto {
        val importDto = try {
            yamlMapper.readValue<MonitorImportDto?>(file.bytes)
        } catch (e: JacksonException) {
            throw ValidationException("Failed to parse the uploaded YAML file: ${e.message}", e)
        } ?: MonitorImportDto()
        val httpMonitors: List<HttpMonitorCreator> = importDto.httpMonitors
            ?.takeUnless { appConfig.isHttpMonitorExternalWriteDisabled() }
            ?.map { validator.validated(HttpMonitorImportAdapter(it)) }
            .orEmpty()
        val pushMonitors: List<PushMonitorCreator> = importDto.pushMonitors
            ?.takeUnless { appConfig.isPushMonitorExternalWriteDisabled() }
            ?.map { validator.validated(PushMonitorImportAdapter(it)) }
            .orEmpty()
        val icmpMonitors: List<IcmpMonitorCreator> = importDto.icmpMonitors
            ?.takeUnless { appConfig.isIcmpMonitorExternalWriteDisabled() }
            ?.map { validator.validated(IcmpMonitorImportAdapter(it)) }
            .orEmpty()
        val tcpMonitors: List<TcpMonitorCreator> = importDto.tcpMonitors
            ?.takeUnless { appConfig.isTcpMonitorExternalWriteDisabled() }
            ?.map { validator.validated(TcpMonitorImportAdapter(it)) }
            .orEmpty()
        val dnsMonitors: List<DnsMonitorCreator> = importDto.dnsMonitors
            ?.takeUnless { appConfig.isDnsMonitorExternalWriteDisabled() }
            ?.map { validator.validated(DnsMonitorImportAdapter(it)) }
            .orEmpty()
        val dockerMonitors: List<DockerMonitorCreator> = importDto.dockerMonitors
            ?.takeUnless { appConfig.isDockerMonitorExternalWriteDisabled() }
            ?.map { validator.validated(DockerMonitorImportAdapter(it)) }
            .orEmpty()

        val perTypeResults = monitorImporter.batchImportMonitors(
            httpMonitors,
            pushMonitors,
            icmpMonitors,
            tcpMonitors,
            dnsMonitors,
            dockerMonitors,
            dryRun,
        )

        return MonitorImportResultDto(
            dryRun = dryRun,
            perTypeResults = perTypeResults,
        )
    }

    companion object {
        private const val EXPORT_FILE_NAME_PREFIX = "kuvasz-monitors-export-"
    }
}
