package com.kuvaszuptime.kuvasz.controllers.statuspage

import com.kuvaszuptime.kuvasz.models.dto.importing.StatusPageImportResultDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageCreateDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageUpdateDto
import io.micronaut.http.HttpResponse
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Delete
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Part
import io.micronaut.http.annotation.Patch
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.QueryValue
import io.micronaut.http.multipart.CompletedFileUpload
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.parameters.RequestBody
import tools.jackson.databind.node.ObjectNode
import java.io.InputStream

interface StatusPageOperations {

    @Operation(
        summary = "Get all status pages",
        description = "Deprecated: use GET /api/v3/status-pages instead, which returns them page by page",
        deprecated = true,
    )
    @Get("/")
    fun getStatusPages(
        // Named explicitly: "public" is a Java keyword, so kapt renames the parameter (e.g. to "p0_1658771764")
        // in the Java stubs that Micronaut reads the parameter names from
        @QueryValue("public")
        @Parameter(required = false)
        public: Boolean?,
    ): List<StatusPageDto>

    @Operation(summary = "Get a status page")
    @Get("/{statusPageId}")
    fun getStatusPage(statusPageId: Long): StatusPageDto

    @Operation(
        summary = "Get a status page's details",
        description = "Use \"0\" as an ID to get the default status page's details. " +
            "The requests that are targeting public status pages doesn't need to be authenticated!"
    )
    @Get("/{statusPageId}/details")
    fun getStatusPageDetails(statusPageId: Long): StatusPageDetailsDto

    @Operation(summary = "Create a status page")
    @Post("/")
    fun createStatuspage(@Body statusPage: StatusPageCreateDto): StatusPageDto

    @Operation(summary = "Delete a status page by ID")
    @Delete("/{statusPageId}")
    fun deleteStatusPage(statusPageId: Long)

    @Operation(
        summary = "Update a status page by ID",
        description = "Updates the status page with the given ID. Only fields that are present in the request body " +
            "will be updated. Fields not present in the request body will remain unchanged.",
        requestBody = RequestBody(content = [Content(schema = Schema(implementation = StatusPageUpdateDto::class))])
    )
    @Patch("/{statusPageId}")
    fun updateStatusPage(statusPageId: Long, @Body updates: ObjectNode): StatusPageDto

    @Operation(summary = "Download the export of all status pages in YAML format")
    @Get("/export/yaml")
    fun getYamlStatusPagesExport(): HttpResponse<InputStream>

    @Operation(
        summary = "Import status pages from a YAML backup file",
        description = "Upload a YAML status page backup. Existing status pages with the same slug will be updated, " +
            "and status pages not present in the backup will be deleted. Use dryRun=true to preview the outcome " +
            "without making any changes.",
    )
    @Post("/import/yaml", consumes = [MediaType.MULTIPART_FORM_DATA])
    fun importYamlStatusPages(
        @Part file: CompletedFileUpload,
        @QueryValue(defaultValue = "false") dryRun: Boolean,
    ): StatusPageImportResultDto
}
