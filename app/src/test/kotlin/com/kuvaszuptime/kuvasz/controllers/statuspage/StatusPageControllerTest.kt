package com.kuvaszuptime.kuvasz.controllers.statuspage

import com.kuvaszuptime.kuvasz.jooq.tables.StatusPage.STATUS_PAGE
import com.kuvaszuptime.kuvasz.models.theme.ThemeBase
import org.jooq.impl.DSL
import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.config.DefaultStatusPageConfig
import com.kuvaszuptime.kuvasz.jooq.enums.InvestigationStatus
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.dto.StatusPageValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.Validation
import com.kuvaszuptime.kuvasz.models.dto.importing.StatusPageImportResultDto
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentStatus
import com.kuvaszuptime.kuvasz.models.dto.statuspage.CategoryStatusDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusHistoryDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageCreateDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageDataDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageDefaults
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageExportDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageHttpMonitorDetailsDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageIncidentDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageIncidentNoteDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageMaintenanceWindowDto
import com.kuvaszuptime.kuvasz.models.dto.statuspage.StatusPageUpdateDto
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.statuspage.SystemStatus
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.repositories.StatusPageRepository
import com.kuvaszuptime.kuvasz.services.statuspage.StatusPageDataActions
import com.kuvaszuptime.kuvasz.testutils.shouldBe
import com.kuvaszuptime.kuvasz.util.getBodyAs
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.inspectors.forOne
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSingleElement
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.date.shouldBeAfter
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.micronaut.context.annotation.Property
import io.micronaut.core.util.StringUtils
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.http.client.multipart.MultipartBody
import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.kotest5.MicronautKotest5Extension.getMock
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.delay
import kotlinx.coroutines.reactive.awaitFirst
import tools.jackson.databind.node.JsonNodeFactory
import tools.jackson.dataformat.yaml.YAMLMapper
import tools.jackson.module.kotlin.convertValue
import tools.jackson.module.kotlin.jacksonObjectMapper
import kotlin.time.Duration.Companion.milliseconds
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@MicronautTest
@Property(name = "default-status-page.public", value = StringUtils.TRUE)
class StatusPageControllerTest(
    @param:Client("/") private val client: HttpClient,
    private val httpMonitorRepository: HttpMonitorRepository,
    private val pushMonitorRepository: PushMonitorRepository,
    private val statusPageClient: StatusPageClient,
    private val statusPageRepository: StatusPageRepository,
    private val statusPageDataActions: StatusPageDataActions,
    private val defaultStatusPageConfig: DefaultStatusPageConfig,
    private val yamlMapper: YAMLMapper,
) : DatabaseBehaviorSpec() {

    private val mapper = jacksonObjectMapper()

    init {
        given("StatusPageController's importYamlStatusPages() endpoint") {

            `when`("a valid backup is imported as a dry-run") {
                createHttpMonitor(httpMonitorRepository, monitorName = "imported-monitor")
                val existing = createStatusPage(dslContext, slug = "existing-page")
                val yaml = buildStatusPageYaml(
                    exportDto(slug = "imported", monitors = setOf(MonitorID(MonitorType.HTTP_SSL, "imported-monitor")))
                )

                val response = client.exchange(
                    HttpRequest.POST("/api/v2/status-pages/import/yaml?dryRun=true", multipartOf(yaml))
                        .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                        .accept(MediaType.APPLICATION_JSON_TYPE),
                    StatusPageImportResultDto::class.java,
                ).awaitFirst()

                then("it returns the preview and does not change the database") {
                    response.status shouldBe HttpStatus.OK
                    val body = response.body().shouldNotBeNull()
                    body.dryRun shouldBe true
                    body.receivedCnt shouldBe 1
                    body.imported shouldContainExactly listOf("Title")
                    body.deleted shouldContainExactly listOf("Status Page")
                    statusPageRepository.findById(existing.id).shouldNotBeNull()
                    statusPageRepository.findBySlug("imported").shouldBeNull()
                }
            }

            `when`("a valid backup is imported for real") {
                val existing = createStatusPage(dslContext, slug = "existing-page")
                val yaml = buildStatusPageYaml(exportDto(slug = "imported"))

                val response = client.exchange(
                    HttpRequest.POST("/api/v2/status-pages/import/yaml?dryRun=false", multipartOf(yaml))
                        .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                        .accept(MediaType.APPLICATION_JSON_TYPE),
                    StatusPageImportResultDto::class.java,
                ).awaitFirst()

                then("the backup is persisted and the pages not in it are deleted") {
                    response.status shouldBe HttpStatus.OK
                    response.body().shouldNotBeNull().dryRun shouldBe false
                    statusPageRepository.findById(existing.id).shouldBeNull()
                    statusPageRepository.findBySlug("imported").shouldNotBeNull()
                }
            }

            `when`("a backup exported before the categories existed is imported") {
                val yaml = """
                    status-pages:
                      - title: Legacy
                        slug: legacy
                        custom-logo-url: null
                        custom-favicon-url: null
                        public: true
                        monitors: []
                """.trimIndent().toByteArray()

                val response = client.exchange(
                    HttpRequest.POST("/api/v2/status-pages/import/yaml?dryRun=false", multipartOf(yaml))
                        .contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                        .accept(MediaType.APPLICATION_JSON_TYPE),
                    StatusPageImportResultDto::class.java,
                ).awaitFirst()

                then("the missing fields fall back to their defaults") {
                    response.status shouldBe HttpStatus.OK
                    val persisted = statusPageRepository.findBySlug("legacy").shouldNotBeNull()
                    persisted.categories.toList().shouldBeEmpty()
                    persisted.displayCategories shouldBe StatusPageDefaults.DISPLAY_CATEGORIES
                    persisted.themeBase shouldBe ThemeBase.DEFAULT
                }
            }

            `when`("the uploaded file is not valid YAML") {
                then("it returns a 400 with a ServiceError") {
                    val ex = shouldThrow<HttpClientResponseException> {
                        client.exchange(
                            HttpRequest.POST(
                                "/api/v2/status-pages/import/yaml",
                                multipartOf("not: valid: [".toByteArray()),
                            ).contentType(MediaType.MULTIPART_FORM_DATA_TYPE)
                                .accept(MediaType.APPLICATION_JSON_TYPE),
                            StatusPageImportResultDto::class.java,
                        ).awaitFirst()
                    }
                    ex.status shouldBe HttpStatus.BAD_REQUEST
                }
            }
        }

        given("StatusPageController's getStatusPagesExport() endpoint") {

            `when`("there are status pages in the database") {
                val monitor = createHttpMonitor(
                    httpMonitorRepository,
                    monitorName = "irrelevant",
                )
                val monitor2 = createHttpMonitor(
                    httpMonitorRepository,
                    monitorName = "irrelevant2",
                )
                val monitor3 = createPushMonitor(
                    pushMonitorRepository,
                    monitorName = "irrelevant3"
                )
                val statusPage1 = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    customLogoUrl = "https://example.com/logo.png",
                    customFaviconUrl = "https://example.com/favicon.png",
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name),
                        MonitorID(MonitorType.HTTP_SSL, monitor2.name),
                    ),
                    categories = listOf("Payments", "Search"),
                    displayCategories = false,
                    themeBase = ThemeBase.SLATE,
                )
                val statusPage2 = createStatusPage(
                    dslContext,
                    title = "Status Page 2",
                    slug = "status-page-2",
                    monitors = emptyList(),
                )
                val statusPage3 = createStatusPage(
                    dslContext,
                    title = "Status Page 3",
                    slug = "status-page-3",
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name),
                        MonitorID(MonitorType.PUSH, monitor3.name),
                    ),
                )

                val request =
                    HttpRequest.GET<Any>("/api/v2/status-pages/export/yaml").accept(MediaType.APPLICATION_YAML)

                then("it should export them in YAML format") {
                    val response = client.exchange(request).awaitFirst()
                    val responseBody = response.getBody(ByteArray::class.java).get()

                    response.status shouldBe HttpStatus.OK
                    with(response.headers[HttpHeaders.CONTENT_DISPOSITION]) {
                        this shouldContain "attachment;"
                        this shouldContain Regex("filename=\"kuvasz-status-pages-export-\\d+\\.yml\"")
                    }
                    response.headers[HttpHeaders.CONTENT_TYPE] shouldBe MediaType.APPLICATION_YAML
                    response.headers[HttpHeaders.CACHE_CONTROL] shouldBe "no-store"

                    val exportedPagesRaw = yamlMapper.readTree(responseBody)["status-pages"].shouldNotBeNull()
                    val parsedPages =
                        yamlMapper.convertValue<List<StatusPageExportDto>>(exportedPagesRaw).shouldNotBeEmpty()

                    parsedPages.size shouldBe 3
                    parsedPages.forOne { page1 ->
                        page1.title shouldBe statusPage1.title
                        page1.slug shouldBe statusPage1.slug
                        page1.public shouldBe statusPage1.public
                        page1.customLogoUrl shouldBe statusPage1.customLogoUrl
                        page1.customFaviconUrl shouldBe statusPage1.customFaviconUrl
                        page1.monitors.shouldContainExactlyInAnyOrder(
                            listOf(
                                MonitorID(MonitorType.HTTP_SSL, monitor.name),
                                MonitorID(MonitorType.HTTP_SSL, monitor2.name),
                            )
                        )
                        page1.categories shouldContainExactlyInAnyOrder listOf("Payments", "Search")
                        page1.displayCategories shouldBe false
                        page1.themeBase shouldBe ThemeBase.SLATE
                    }
                    parsedPages.forOne { page2 ->
                        page2.title shouldBe statusPage2.title
                        page2.slug shouldBe statusPage2.slug
                        page2.customLogoUrl shouldBe statusPage2.customLogoUrl
                        page2.customFaviconUrl shouldBe statusPage2.customFaviconUrl
                        page2.public shouldBe statusPage2.public
                        page2.monitors.shouldBeEmpty()
                        page2.categories.shouldBeEmpty()
                        page2.themeBase shouldBe ThemeBase.DEFAULT
                    }
                    parsedPages.forOne { page3 ->
                        page3.title shouldBe statusPage3.title
                        page3.slug shouldBe statusPage3.slug
                        page3.customLogoUrl shouldBe statusPage3.customLogoUrl
                        page3.customFaviconUrl shouldBe statusPage3.customFaviconUrl
                        page3.public shouldBe statusPage3.public
                        page3.monitors shouldContainExactlyInAnyOrder listOf(
                            MonitorID(MonitorType.HTTP_SSL, monitor.name),
                            MonitorID(MonitorType.PUSH, monitor3.name),
                        )
                    }
                }
            }

            `when`("there are no status pages in the database") {

                val request = HttpRequest
                    .GET<Any>("/api/v2/status-pages/export/yaml")
                    .accept(MediaType.APPLICATION_YAML)

                then("it should export an empty status pages list in YAML format") {
                    val response = client.exchange(request).awaitFirst()
                    val responseBody = response.getBodyAs<ByteArray>()

                    response.status shouldBe HttpStatus.OK
                    val exportedPagesRaw = yamlMapper.readTree(responseBody)["status-pages"].shouldNotBeNull()
                    yamlMapper.convertValue<List<StatusPageExportDto>>(exportedPagesRaw).shouldBeEmpty()
                }
            }
        }

        given("StatusPageController's getStatusPages() endpoint") {
            `when`("there are statusPages in the database") {
                val httpMonitor = createHttpMonitor(httpMonitorRepository)
                val pushMonitor = createPushMonitor(pushMonitorRepository)
                val page = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    customLogoUrl = "https://example.com/logo.png",
                    customFaviconUrl = "https://example.com/favicon.png",
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, httpMonitor.name),
                        MonitorID(MonitorType.PUSH, pushMonitor.name),
                    ),
                )
                val page2 = createStatusPage(
                    dslContext,
                    public = false,
                    title = "Status Page 2",
                    slug = "status-page-2",
                )

                val response = statusPageClient.getStatusPages(public = null)

                then("it should return them") {
                    response shouldHaveSize 2
                    response.forOne { firstPage ->
                        firstPage.id shouldBe page.id
                        firstPage.title shouldBe page.title
                        firstPage.slug shouldBe page.slug
                        firstPage.customLogoUrl shouldBe page.customLogoUrl
                        firstPage.customFaviconUrl shouldBe page.customFaviconUrl
                        firstPage.public shouldBe page.public
                        firstPage.monitors shouldContainExactlyInAnyOrder listOf(
                            MonitorID(MonitorType.HTTP_SSL, httpMonitor.name),
                            MonitorID(MonitorType.PUSH, pushMonitor.name),
                        )
                    }
                    response.forOne { secondPage ->
                        secondPage.id shouldBe page2.id
                        secondPage.title shouldBe page2.title
                        secondPage.slug shouldBe page2.slug
                        secondPage.customLogoUrl shouldBe page2.customLogoUrl
                        secondPage.customFaviconUrl shouldBe page2.customFaviconUrl
                        secondPage.public shouldBe page2.public
                        secondPage.monitors.shouldBeEmpty()
                    }
                }
            }

            `when`("public parameter is set to true") {
                val publicPage = createStatusPage(
                    dslContext,
                    public = true,
                    title = "Public Page",
                    slug = "public-page",
                )
                createStatusPage(dslContext, public = false, title = "Private Page", slug = "private-page")

                val response = statusPageClient.getStatusPages(public = true)

                then("it should return only the public status pages") {
                    response shouldHaveSize 1
                    val responseItem = response.first()
                    responseItem.id shouldBe publicPage.id
                    responseItem.title shouldBe publicPage.title
                    responseItem.slug shouldBe publicPage.slug
                    responseItem.public shouldBe publicPage.public
                    responseItem.monitors.shouldBeEmpty()
                }
            }

            `when`("public parameter is set to false") {
                createStatusPage(
                    dslContext,
                    public = true,
                    title = "Public Page",
                    slug = "public-page",
                )
                val disabledPage = createStatusPage(
                    dslContext,
                    public = false,
                    title = "Disabled Page",
                    slug = "disabled-page"
                )

                val response = statusPageClient.getStatusPages(public = false)

                then("it should return only the disabled status pages") {
                    response shouldHaveSize 1
                    val responseItem = response.first()
                    responseItem.id shouldBe disabledPage.id
                    responseItem.title shouldBe disabledPage.title
                    responseItem.slug shouldBe disabledPage.slug
                    responseItem.public shouldBe disabledPage.public
                    responseItem.monitors.shouldBeEmpty()
                }
            }

            `when`("there isn't any status page in the database") {
                val response = statusPageClient.getStatusPages(public = null)

                then("it should return an empty list") {
                    response.shouldBeEmpty()
                }
            }
        }

        given("StatusPageController's getStatusPage() endpoint") {
            `when`("there is a status page with the given ID in the database") {
                val httpMonitor = createHttpMonitor(httpMonitorRepository)
                val pushMonitor = createPushMonitor(pushMonitorRepository)
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, httpMonitor.name),
                        MonitorID(MonitorType.PUSH, pushMonitor.name),
                    ),
                )

                val response = statusPageClient.getStatusPage(statusPageId = statusPage.id)

                then("it should return it") {
                    response.id shouldBe statusPage.id
                    response.title shouldBe statusPage.title
                    response.slug shouldBe statusPage.slug
                    response.public shouldBe statusPage.public
                    response.monitors shouldContainExactlyInAnyOrder listOf(
                        MonitorID(MonitorType.HTTP_SSL, httpMonitor.name),
                        MonitorID(MonitorType.PUSH, pushMonitor.name),
                    )
                }
            }

            `when`("the page has a gray palette stored that is not known anymore") {
                val statusPage = createStatusPage(dslContext, themeBase = ThemeBase.SLATE)
                // What a removed theme option leaves behind in the DB
                dslContext.update(STATUS_PAGE)
                    .set(DSL.field(STATUS_PAGE.THEME_BASE.name, String::class.java), "REMOVED")
                    .where(STATUS_PAGE.ID.eq(statusPage.id))
                    .execute()

                val response = statusPageClient.getStatusPage(statusPageId = statusPage.id)

                then("it should be read as the default one") {
                    response.themeBase shouldBe ThemeBase.DEFAULT
                }
            }

            `when`("there is no status page with the given ID in the database") {
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/status-pages/1232132432").awaitFirst()
                }
                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("StatusPageController's getStatusPageDetails() endpoint") {
            `when`("there is a status page with the given ID in the database") {
                val httpMonitor = createHttpMonitor(httpMonitorRepository)
                val pushMonitor = createPushMonitor(pushMonitorRepository)
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    public = true,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, httpMonitor.name),
                        MonitorID(MonitorType.PUSH, pushMonitor.name),
                    ),
                )

                val dataMock = getMock(statusPageDataActions)
                val mockDataResponse = StatusPageDataDto(
                    title = statusPage.title,
                    customLogoUrl = statusPage.customLogoUrl,
                    customFaviconUrl = statusPage.customFaviconUrl,
                    systemStatus = SystemStatus.PARTIAL_OUTAGE,
                    generatedAt = getCurrentTimestamp(),
                    monitors = listOf(
                        StatusPageHttpMonitorDetailsDto(
                            name = "irrelevant",
                            displayName = null,
                            lastCheck = getCurrentTimestamp().minusMinutes(5),
                            uptimeRatio = 0.97,
                            uptimeStatus = UptimeStatus.UP,
                            incidentCount = 0,
                            uptimeStatusHistory = listOf(
                                StatusHistoryDto(
                                    date = getCurrentTimestamp().toLocalDate(),
                                    outageCnt = 1,
                                    downtimeSeconds = 600,
                                    incidents = listOf(
                                        StatusPageIncidentDto(
                                            id = 42,
                                            // UTC, like the timestamps coming back from the API
                                            startedAt = utcNow().minusMinutes(10),
                                            endedAt = null,
                                            status = IncidentStatus.ONGOING,
                                            notes = listOf(
                                                StatusPageIncidentNoteDto(
                                                    status = InvestigationStatus.IDENTIFIED,
                                                    content = "We know what's wrong",
                                                    timestamp = utcNow().minusMinutes(5),
                                                )
                                            ),
                                        )
                                    ),
                                )
                            ),
                            averageLatencyInMs = 123,
                            category = "Mock category",
                        )
                    ),
                    categoryStatus = listOf(
                        CategoryStatusDto("Mock category", SystemStatus.OPERATIONAL),
                        CategoryStatusDto(null, SystemStatus.PENDING),
                    ),
                    displayCategories = false,
                    themeBase = ThemeBase.ZINC,
                    historyDays = 14,
                    activeMaintenanceWindows = listOf(
                        StatusPageMaintenanceWindowDto(
                            name = "Ongoing maintenance",
                            description = "Some work",
                            start = null,
                            end = null,
                        )
                    ),
                    upcomingMaintenanceWindows = listOf(
                        StatusPageMaintenanceWindowDto(
                            name = "Upcoming maintenance",
                            description = null,
                            start = getCurrentTimestamp().plusHours(2),
                            end = getCurrentTimestamp().plusHours(3),
                        )
                    ),
                )
                every { dataMock.getCachedStatusPageData(statusPage.id) } returns mockDataResponse

                val response = statusPageClient.getStatusPageDetails(statusPageId = statusPage.id)

                then("it should return it") {
                    response.id shouldBe statusPage.id
                    response.title shouldBe statusPage.title
                    response.slug shouldBe statusPage.slug
                    response.public shouldBe statusPage.public
                    response.customLogoUrl shouldBe statusPage.customLogoUrl
                    response.customFaviconUrl shouldBe statusPage.customFaviconUrl
                    response.monitors.forOne { monitorDetails ->
                        mockDataResponse.monitors.single().let { mockDetails ->
                            monitorDetails.uptimeStatus shouldBe mockDetails.uptimeStatus
                            monitorDetails.uptimeRatio shouldBe mockDetails.uptimeRatio
                            monitorDetails.uptimeStatusHistory shouldBe mockDetails.uptimeStatusHistory
                            monitorDetails.name shouldBe mockDetails.name
                            monitorDetails.type shouldBe mockDetails.type
                            monitorDetails.lastCheck shouldBe mockDetails.lastCheck.shouldNotBeNull()
                            monitorDetails.category shouldBe mockDetails.category
                        }
                    }
                    response.categoryStatus shouldBe mockDataResponse.categoryStatus
                    // Display-only: the per-category statuses are returned even when the page does not render them
                    response.displayCategories shouldBe false
                    response.themeBase shouldBe ThemeBase.ZINC
                    response.historyDays shouldBe 14

                    response.systemStatus shouldBe mockDataResponse.systemStatus
                    response.generatedAt shouldBe mockDataResponse.generatedAt
                    response.activeMaintenanceWindows.forOne { window ->
                        val expected = mockDataResponse.activeMaintenanceWindows.single()
                        window.name shouldBe expected.name
                        window.description shouldBe expected.description
                        window.start shouldBe expected.start
                        window.end shouldBe expected.end
                    }
                    // The incidents of the history are public, so they carry nothing but their span and their notes
                    client.retrieve("/api/v2/status-pages/${statusPage.id}/details").awaitFirst().let { json ->
                        json shouldContain "\"incidents\":[{\"id\":42,"
                        json shouldContain "\"downtimeSeconds\":600"
                        json shouldContain "We know what's wrong"
                        json shouldNotContain "\"details\""
                        json shouldNotContain "\"error\""
                    }
                    response.upcomingMaintenanceWindows.forOne { window ->
                        val expected = mockDataResponse.upcomingMaintenanceWindows.single()
                        window.name shouldBe expected.name
                        window.description shouldBe expected.description
                        window.start.shouldNotBeNull() shouldBe expected.start.shouldNotBeNull()
                        window.end.shouldNotBeNull() shouldBe expected.end.shouldNotBeNull()
                    }
                }
            }

            `when`("the default status page is requested") {
                val dataMock = getMock(statusPageDataActions)
                val mockDataResponse = StatusPageDataDto(
                    title = defaultStatusPageConfig.title,
                    customLogoUrl = defaultStatusPageConfig.customLogoUrl,
                    customFaviconUrl = defaultStatusPageConfig.customFaviconUrl,
                    systemStatus = SystemStatus.PARTIAL_OUTAGE,
                    generatedAt = getCurrentTimestamp(),
                    monitors = listOf(
                        StatusPageHttpMonitorDetailsDto(
                            name = "irrelevant",
                            displayName = null,
                            lastCheck = getCurrentTimestamp().minusMinutes(5),
                            uptimeRatio = 0.97,
                            uptimeStatus = UptimeStatus.UP,
                            incidentCount = 0,
                            uptimeStatusHistory = emptyList(),
                            averageLatencyInMs = 123,
                            category = "Mock category",
                        )
                    ),
                    categoryStatus = listOf(
                        CategoryStatusDto("Mock category", SystemStatus.OPERATIONAL),
                        CategoryStatusDto(null, SystemStatus.PENDING),
                    ),
                    displayCategories = false,
                    themeBase = ThemeBase.ZINC,
                    historyDays = 7,
                    activeMaintenanceWindows = listOf(
                        StatusPageMaintenanceWindowDto(
                            name = "Ongoing maintenance",
                            description = "Some work",
                            start = null,
                            end = null,
                        )
                    ),
                    upcomingMaintenanceWindows = listOf(
                        StatusPageMaintenanceWindowDto(
                            name = "Upcoming maintenance",
                            description = null,
                            start = getCurrentTimestamp().plusHours(2),
                            end = getCurrentTimestamp().plusHours(3),
                        )
                    ),
                )
                every { dataMock.isDefaultStatusPageAvailable() } returns true
                every { dataMock.getCachedDefaultStatusPageData() } returns mockDataResponse

                val response = statusPageClient.getStatusPageDetails(statusPageId = 0)

                then("it should return it") {
                    response.id shouldBe 0
                    response.title shouldBe defaultStatusPageConfig.title
                    response.slug shouldBe null
                    response.public shouldBe defaultStatusPageConfig.public
                    response.customLogoUrl shouldBe defaultStatusPageConfig.customLogoUrl
                    response.customFaviconUrl shouldBe defaultStatusPageConfig.customFaviconUrl
                    response.monitors.forOne { monitorDetails ->
                        mockDataResponse.monitors.single().let { mockDetails ->
                            monitorDetails.uptimeStatus shouldBe mockDetails.uptimeStatus
                            monitorDetails.uptimeRatio shouldBe mockDetails.uptimeRatio
                            monitorDetails.uptimeStatusHistory shouldBe mockDetails.uptimeStatusHistory
                            monitorDetails.name shouldBe mockDetails.name
                            monitorDetails.type shouldBe mockDetails.type
                            monitorDetails.lastCheck shouldBe mockDetails.lastCheck.shouldNotBeNull()
                            monitorDetails.category shouldBe mockDetails.category
                        }
                    }
                    response.categoryStatus shouldBe mockDataResponse.categoryStatus
                    response.displayCategories shouldBe false
                    response.themeBase shouldBe ThemeBase.ZINC
                    response.historyDays shouldBe 7

                    response.systemStatus shouldBe mockDataResponse.systemStatus
                    response.generatedAt shouldBe mockDataResponse.generatedAt
                    response.activeMaintenanceWindows.forOne { window ->
                        val expected = mockDataResponse.activeMaintenanceWindows.single()
                        window.name shouldBe expected.name
                        window.description shouldBe expected.description
                        window.start shouldBe expected.start
                        window.end shouldBe expected.end
                    }
                    response.upcomingMaintenanceWindows.forOne { window ->
                        val expected = mockDataResponse.upcomingMaintenanceWindows.single()
                        window.name shouldBe expected.name
                        window.description shouldBe expected.description
                        window.start.shouldNotBeNull() shouldBe expected.start.shouldNotBeNull()
                        window.end.shouldNotBeNull() shouldBe expected.end.shouldNotBeNull()
                    }
                }
            }

            `when`("the default status page is requested, but there are too many enabled monitors") {
                val dataMock = getMock(statusPageDataActions)
                every { dataMock.isDefaultStatusPageAvailable() } returns false

                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/status-pages/0/details", String::class.java).awaitFirst()
                }

                then("it should return a 404 without serving the cached page") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                    response.response.getBody(String::class.java).get() shouldContain
                        "more than ${StatusPageDefaults.DEFAULT_PAGE_MAX_MONITORS} enabled monitors"
                    verify(exactly = 0) { dataMock.getCachedDefaultStatusPageData() }
                }
            }

            `when`("there is no status page with the given ID in the database") {
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/status-pages/1232132432/details").awaitFirst()
                }
                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("StatusPageController's createStatusPage() endpoint") {

            `when`("it is called with a valid DTO - default parameters") {
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "status-page-1",
                    customLogoUrl = "https://example.com/logo.png",
                    customFaviconUrl = "https://example.com/favicon.png",
                )
                val createdMonitor = statusPageClient.createStatuspage(pageToCreate)

                then("it should create a status page with the right default parameters") {

                    val pageInDb = statusPageRepository.findById(createdMonitor.id).shouldNotBeNull()
                    pageInDb.title shouldBe "Status Page 1"
                    pageInDb.title shouldBe createdMonitor.title
                    pageInDb.slug shouldBe "status-page-1"
                    pageInDb.slug shouldBe createdMonitor.slug
                    pageInDb.customLogoUrl shouldBe "https://example.com/logo.png"
                    pageInDb.customLogoUrl shouldBe createdMonitor.customLogoUrl
                    pageInDb.customFaviconUrl shouldBe "https://example.com/favicon.png"
                    pageInDb.customFaviconUrl shouldBe createdMonitor.customFaviconUrl
                    pageInDb.public shouldBe false
                    pageInDb.public shouldBe createdMonitor.public
                    pageInDb.createdAt shouldBe createdMonitor.createdAt
                    pageInDb.updatedAt shouldBe pageInDb.createdAt
                    pageInDb.monitors.shouldBeEmpty()
                    pageInDb.categories.shouldBeEmpty()
                    pageInDb.displayCategories shouldBe true
                    pageInDb.themeBase shouldBe ThemeBase.DEFAULT
                    createdMonitor.themeBase shouldBe ThemeBase.DEFAULT
                }
            }

            `when`("it is called with a valid DTO - explicit parameters") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val monitor2 = createHttpMonitor(httpMonitorRepository)
                val monitor3 = createPushMonitor(pushMonitorRepository)
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "status-page-1",
                    public = false,
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name).toString(),
                        MonitorID(MonitorType.HTTP_SSL, monitor2.name).toString(),
                        MonitorID(MonitorType.PUSH, monitor3.name).toString(),
                    ),
                    // Deliberately messy: the references are normalized the same way as a monitor's own category
                    categories = listOf("  Payments  ", "Search", "Payments", "   "),
                )
                val createdPage = statusPageClient.createStatuspage(pageToCreate)

                then("it should create a status page with the given parameters") {
                    val pageInDb = statusPageRepository.findById(createdPage.id).shouldNotBeNull()
                    pageInDb.title shouldBe "Status Page 1"
                    pageInDb.title shouldBe createdPage.title
                    pageInDb.slug shouldBe "status-page-1"
                    pageInDb.slug shouldBe createdPage.slug
                    pageInDb.public shouldBe false
                    pageInDb.public shouldBe createdPage.public
                    pageInDb.createdAt shouldBe createdPage.createdAt
                    pageInDb.updatedAt shouldBe pageInDb.createdAt
                    pageInDb.monitors shouldContainExactly arrayOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name),
                        MonitorID(MonitorType.HTTP_SSL, monitor2.name),
                        MonitorID(MonitorType.PUSH, monitor3.name),
                    )
                    pageInDb.categories shouldContainExactlyInAnyOrder arrayOf("Payments", "Search")
                    createdPage.categories shouldContainExactlyInAnyOrder setOf("Payments", "Search")
                }
            }

            `when`("it is called with a gray palette") {
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "status-page-1",
                    themeBase = ThemeBase.STONE,
                )
                val createdPage = statusPageClient.createStatuspage(pageToCreate)

                then("it should be persisted") {
                    val pageInDb = statusPageRepository.findById(createdPage.id).shouldNotBeNull()
                    pageInDb.themeBase shouldBe ThemeBase.STONE
                    createdPage.themeBase shouldBe ThemeBase.STONE
                }
            }

            `when`("it is called with an unknown gray palette") {
                val body = mapOf(
                    "title" to "Status Page 1",
                    "slug" to "status-page-1",
                    "themeBase" to "PLAID",
                )

                then("it should return a 400 without creating the page") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        client.exchange(HttpRequest.POST("/api/v2/status-pages", body)).awaitFirst()
                    }
                    exception.status shouldBe HttpStatus.BAD_REQUEST
                    statusPageRepository.findBySlug("status-page-1").shouldBeNull()
                }
            }

            `when`("it is called with the category display turned off") {
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "status-page-1",
                    categories = listOf("Payments"),
                    displayCategories = false,
                )
                val createdPage = statusPageClient.createStatuspage(pageToCreate)

                then("the flag is persisted while the categories are kept as selectors") {
                    val pageInDb = statusPageRepository.findById(createdPage.id).shouldNotBeNull()
                    pageInDb.displayCategories shouldBe false
                    pageInDb.categories shouldContainExactly arrayOf("Payments")
                    createdPage.displayCategories shouldBe false
                }
            }

            `when`("it is called with a category that is not in use by any monitor") {
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "status-page-1",
                    categories = listOf("Nobody uses me"),
                )
                val createdPage = statusPageClient.createStatuspage(pageToCreate)

                then("it should be kept, in contrast to a non-existing monitor reference") {
                    val pageInDb = statusPageRepository.findById(createdPage.id).shouldNotBeNull()
                    pageInDb.categories shouldContainExactly arrayOf("Nobody uses me")
                }
            }

            `when`("it is called with a category that is longer than the limit") {
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "status-page-1",
                    categories = listOf("a".repeat(Validation.MAX_CATEGORY_LENGTH + 1)),
                )

                then("it should return a 400") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        statusPageClient.createStatuspage(pageToCreate)
                    }
                    exception.status shouldBe HttpStatus.BAD_REQUEST
                }
            }

            `when`("there is already a status page with the same slug") {
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "status-page-1",
                )
                statusPageClient.createStatuspage(pageToCreate)

                val response = shouldThrow<HttpClientResponseException> {
                    statusPageClient.createStatuspage(pageToCreate.copy(title = "Status Page 2"))
                }

                then("it should return a 409") {
                    response.status shouldBe HttpStatus.CONFLICT
                    response.message shouldContain "There is already a status page with the given slug"
                }
            }

            `when`("it is called with an invalid property") {
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "Invalid Slug",
                )

                val response = shouldThrow<HttpClientResponseException> {
                    statusPageClient.createStatuspage(pageToCreate)
                }

                then("the DTO should be validated, response should be a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain StatusPageValidationMessages.SLUG_PATTERN
                }
            }

            `when`("it is called with an invalid monitor ID") {
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "status-page-1",
                    monitors = listOf("invalid-monitor-id")
                )

                val response = shouldThrow<HttpClientResponseException> {
                    statusPageClient.createStatuspage(pageToCreate)
                }

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        "Invalid monitor ID format: invalid-monitor-id. Expected format is 'type:name'"
                }
            }

            `when`("it is called with a non-existing monitor") {
                val monitor = createHttpMonitor(httpMonitorRepository)
                val pageToCreate = StatusPageCreateDto(
                    title = "Status Page 1",
                    slug = "status-page-1",
                    monitors = listOf(
                        "http:non-existing-monitor",
                        "http:${monitor.name}"
                    )
                )

                val response = statusPageClient.createStatuspage(pageToCreate)

                then("it should filter it out and persist the existing one") {
                    response.monitors shouldHaveSingleElement MonitorID(MonitorType.HTTP_SSL, monitor.name)
                }
            }
        }

        given("StatusPageController's deleteStatusPage() endpoint") {

            `when`("it is called with an existing status page ID") {

                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                )

                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/status-pages/${statusPage.id}")
                val response = client.exchange(deleteRequest).awaitFirst()
                val pageInDb = statusPageRepository.findById(statusPage.id)

                then("it should delete the status page") {
                    response.status shouldBe HttpStatus.NO_CONTENT
                    pageInDb shouldBe null
                }
            }

            `when`("it is called with a non existing status page ID") {

                val deleteRequest = HttpRequest.DELETE<Any>("/api/v2/status-pages/1232132432")
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(deleteRequest).awaitFirst()
                }

                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("StatusPageController's updateStatusPage() endpoint") {

            `when`("it is called with an existing status page ID and a valid DTO to update all of the values") {
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    customLogoUrl = "https://example.com/logo.png",
                    customFaviconUrl = "https://example.com/favicon.png",
                )
                val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "monitor1")
                val monitor2 = createHttpMonitor(httpMonitorRepository, monitorName = "monitor2")
                val monitor3 = createPushMonitor(pushMonitorRepository, monitorName = "monitor3")
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::public.name, false)
                    .put(StatusPageUpdateDto::title.name, "Updated Status Page")
                    .put(StatusPageUpdateDto::slug.name, "updated-status-page")
                    .put(StatusPageUpdateDto::customLogoUrl.name, "https://example.com/logo2.png")
                    .put(StatusPageUpdateDto::customFaviconUrl.name, "https://example.com/favicon2.png")
                    .set(
                        StatusPageUpdateDto::monitors.name,
                        mapper
                            .createArrayNode()
                            .add("http:${monitor.name}")
                            .add("http:${monitor2.name}")
                            .add("push:${monitor3.name}")
                    )
                    .set(
                        StatusPageUpdateDto::categories.name,
                        mapper.createArrayNode().add("Payments").add("Search")
                    )

                delay(1000.milliseconds) // Ensure that updatedAt will be different than createdAt
                statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should update the status page") {

                    statusPageInDb.title shouldBe "Updated Status Page"
                    statusPageInDb.slug shouldBe "updated-status-page"
                    statusPageInDb.customLogoUrl shouldBe "https://example.com/logo2.png"
                    statusPageInDb.customFaviconUrl shouldBe "https://example.com/favicon2.png"
                    statusPageInDb.public shouldBe false
                    statusPageInDb.createdAt shouldBe statusPage.createdAt
                    statusPageInDb.updatedAt shouldBeAfter statusPage.createdAt
                    statusPageInDb.monitors shouldContainExactlyInAnyOrder arrayOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name),
                        MonitorID(MonitorType.HTTP_SSL, monitor2.name),
                        MonitorID(MonitorType.PUSH, monitor3.name),
                    )
                    statusPageInDb.categories shouldContainExactlyInAnyOrder arrayOf("Payments", "Search")
                }
            }

            `when`("it is called to remove all the referenced monitors") {

                val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "monitor1")
                val monitor2 = createPushMonitor(pushMonitorRepository, monitorName = "monitor2")
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name),
                        MonitorID(MonitorType.PUSH, monitor2.name),
                    )
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        StatusPageUpdateDto::monitors.name,
                        mapper.createArrayNode()
                    )

                val updatedPage = statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should update the status page and remove the monitors from it") {
                    updatedPage.monitors.shouldBeEmpty()
                    statusPageInDb.monitors.shouldBeEmpty()
                }
            }

            `when`("monitors are omitted in the update") {

                val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "monitor1")
                val monitor2 = createPushMonitor(pushMonitorRepository, monitorName = "monitor2")
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    monitors = listOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name),
                        MonitorID(MonitorType.PUSH, monitor2.name),
                    )
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::public.name, false)

                val updatedPage = statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("the monitors should remain unchanged") {
                    updatedPage.public shouldBe false
                    updatedPage.monitors shouldContainExactlyInAnyOrder setOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name),
                        MonitorID(MonitorType.PUSH, monitor2.name),
                    )
                    statusPageInDb.public shouldBe updatedPage.public
                    statusPageInDb.monitors shouldContainExactlyInAnyOrder arrayOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name),
                        MonitorID(MonitorType.PUSH, monitor2.name),
                    )
                }
            }

            `when`("it is called to remove all the referenced categories") {

                val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "monitor1")
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    monitors = listOf(MonitorID(MonitorType.HTTP_SSL, monitor.name)),
                    categories = listOf("Payments", "Search"),
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(StatusPageUpdateDto::categories.name, mapper.createArrayNode())

                val updatedPage = statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("the categories should be removed, while the omitted monitors are left alone") {
                    updatedPage.categories.shouldBeEmpty()
                    statusPageInDb.categories.shouldBeEmpty()
                    statusPageInDb.monitors shouldContainExactly arrayOf(
                        MonitorID(MonitorType.HTTP_SSL, monitor.name)
                    )
                }
            }

            `when`("categories are omitted in the update") {

                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    categories = listOf("Payments"),
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::public.name, false)

                val updatedPage = statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("the categories should remain unchanged") {
                    updatedPage.categories shouldContainExactly setOf("Payments")
                    statusPageInDb.categories shouldContainExactly arrayOf("Payments")
                }
            }

            `when`("it is called with a category that is not in use by any monitor") {

                val statusPage = createStatusPage(dslContext, title = "Status Page 1", slug = "status-page-1")
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        StatusPageUpdateDto::categories.name,
                        mapper.createArrayNode().add("Nobody uses me")
                    )

                val updatedPage = statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should be kept, in contrast to a non-existing monitor reference") {
                    updatedPage.categories shouldContainExactly setOf("Nobody uses me")
                    statusPageInDb.categories shouldContainExactly arrayOf("Nobody uses me")
                }
            }

            `when`("the category display is turned off via a partial update") {
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    categories = listOf("Payments"),
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::displayCategories.name, false)

                val updatedPage = statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("only the rendering changes, the category selectors are left alone") {
                    updatedPage.displayCategories shouldBe false
                    statusPageInDb.displayCategories shouldBe false
                    statusPageInDb.categories shouldContainExactly arrayOf("Payments")
                }
            }

            `when`("the gray palette is set via a partial update") {
                val statusPage = createStatusPage(dslContext, title = "Status Page 1", slug = "status-page-1")
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::themeBase.name, ThemeBase.SLATE.name)

                val updatedPage = statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should be persisted") {
                    updatedPage.themeBase shouldBe ThemeBase.SLATE
                    statusPageInDb.themeBase shouldBe ThemeBase.SLATE
                }
            }

            `when`("it is called with an explicit null on the gray palette") {
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    themeBase = ThemeBase.SLATE,
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .putNull(StatusPageUpdateDto::themeBase.name)

                then("it should return a 400 and leave the page untouched, the palette is not nullable") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        statusPageClient.updateStatusPage(statusPage.id, updateDto)
                    }
                    exception.status shouldBe HttpStatus.BAD_REQUEST
                    statusPageRepository.findById(statusPage.id).shouldNotBeNull()
                        .themeBase shouldBe ThemeBase.SLATE
                }
            }

            `when`("it is called with an unknown gray palette") {
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                    themeBase = ThemeBase.SLATE,
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::themeBase.name, "PLAID")

                then("it should return a 400 and leave the page untouched") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        statusPageClient.updateStatusPage(statusPage.id, updateDto)
                    }
                    exception.status shouldBe HttpStatus.BAD_REQUEST
                    statusPageRepository.findById(statusPage.id).shouldNotBeNull()
                        .themeBase shouldBe ThemeBase.SLATE
                }
            }

            `when`("it is called with an explicit null on the category display flag") {
                val statusPage = createStatusPage(dslContext, title = "Status Page 1", slug = "status-page-1")
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .putNull(StatusPageUpdateDto::displayCategories.name)

                then("it should return a 400, the flag is not nullable") {
                    val exception = shouldThrow<HttpClientResponseException> {
                        statusPageClient.updateStatusPage(statusPage.id, updateDto)
                    }
                    exception.status shouldBe HttpStatus.BAD_REQUEST
                }
            }

            `when`("it is called with an existing page ID but there is another page with the given slug") {

                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                )
                val anotherStatusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 2",
                    slug = "status-page-2",
                )

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::slug.name, anotherStatusPage.slug)

                val response = shouldThrow<HttpClientResponseException> {
                    statusPageClient.updateStatusPage(statusPage.id, updateDto)
                }
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should return a 409") {
                    response.status shouldBe HttpStatus.CONFLICT
                    statusPageInDb.slug shouldBe statusPage.slug
                }
            }

            `when`("it is called with a blank title") {
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::title.name, "   ")
                val response = shouldThrow<HttpClientResponseException> {
                    statusPageClient.updateStatusPage(statusPage.id, updateDto)
                }
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain
                        "Validation failed: title: Status page title must not be blank"
                    statusPageInDb.title shouldBe statusPage.title
                }
            }

            `when`("it is called with a null on a property that is non-nullable") {
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .putNull(StatusPageUpdateDto::public.name)
                val response = shouldThrow<HttpClientResponseException> {
                    statusPageClient.updateStatusPage(statusPage.id, updateDto)
                }
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain "Validation failed: public: must not be null"
                    statusPageInDb.public shouldBe statusPage.public
                }
            }

            `when`("it is called with an invalid slug") {

                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::slug.name, "Invalid Slug")
                val response = shouldThrow<HttpClientResponseException> {
                    statusPageClient.updateStatusPage(statusPage.id, updateDto)
                }
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain StatusPageValidationMessages.SLUG_PATTERN
                    statusPageInDb.slug shouldBe statusPage.slug
                }
            }

            `when`("it is called with a non existing status page ID") {

                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::title.name, "Updated Status Page")
                val updateRequest = HttpRequest.PATCH(
                    "/api/v2/status-pages/123123124",
                    updateDto
                )

                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }

                then("it should return a 404") {
                    response.status shouldBe HttpStatus.NOT_FOUND
                }
            }

            `when`("it is called with an invalid monitor ID") {

                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        StatusPageUpdateDto::monitors.name,
                        mapper.createArrayNode().add("invalid-monitor-id")
                    )
                val updateRequest = HttpRequest.PATCH(
                    "/api/v2/status-pages/${statusPage.id}",
                    updateDto
                )
                val response = shouldThrow<HttpClientResponseException> {
                    client.exchange(updateRequest).awaitFirst()
                }
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should return a 400") {
                    response.status shouldBe HttpStatus.BAD_REQUEST
                    response.message shouldContain "Invalid JSON"
                    statusPageInDb.monitors.shouldBeEmpty()
                }
            }

            `when`("it is called with a non-existing monitor") {
                val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "monitor1")
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        StatusPageUpdateDto::monitors.name,
                        mapper
                            .createArrayNode()
                            .add("http:non-existing-monitor")
                            .add("http:${monitor.name}")
                    )
                val response = statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should ignore the non-existing monitor") {
                    val expectedMonitorId = MonitorID(MonitorType.HTTP_SSL, monitor.name)
                    response.monitors shouldHaveSingleElement expectedMonitorId
                    statusPageInDb.monitors shouldHaveSingleElement expectedMonitorId
                }
            }

            `when`("it is called with a monitor that exists but with a different type") {
                val monitor = createHttpMonitor(httpMonitorRepository, monitorName = "monitor1")
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .set(
                        StatusPageUpdateDto::monitors.name,
                        mapper
                            .createArrayNode()
                            .add("push:${monitor.name}")
                    )
                val response = statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("it should ignore the wrongly-referenced monitor") {
                    response.monitors.shouldBeEmpty()
                    statusPageInDb.monitors.shouldBeEmpty()
                }
            }

            `when`("it is called to update a non-updatable field") {
                val statusPage = createStatusPage(
                    dslContext,
                    title = "Status Page 1",
                    slug = "status-page-1",
                )
                val updateDto = JsonNodeFactory.instance.objectNode()
                    .put(StatusPageUpdateDto::title.name, "Updated Status Page")
                    .put("createdAt", "2024-01-01T00:00:00Z")

                statusPageClient.updateStatusPage(statusPage.id, updateDto)
                val statusPageInDb = statusPageRepository.findById(statusPage.id).shouldNotBeNull()

                then("the non-updatable field should be ignored") {
                    statusPageInDb.title shouldBe "Updated Status Page"
                    statusPageInDb.createdAt shouldBe statusPage.createdAt
                }
            }
        }
    }

    private fun exportDto(
        slug: String,
        title: String = "Title",
        monitors: Set<MonitorID> = emptySet(),
        categories: Set<String> = emptySet(),
        displayCategories: Boolean = true,
    ) = StatusPageExportDto(
        title = title,
        slug = slug,
        customLogoUrl = null,
        customFaviconUrl = null,
        public = true,
        monitors = monitors,
        categories = categories,
        displayCategories = displayCategories,
    )

    private fun buildStatusPageYaml(vararg statusPages: StatusPageExportDto): ByteArray =
        yamlMapper.writeValueAsBytes(mapOf("status-pages" to statusPages.toList()))

    private fun multipartOf(content: ByteArray): MultipartBody =
        MultipartBody.builder()
            .addPart("file", "content.yml", MediaType.APPLICATION_YAML_TYPE, content)
            .build()

    @MockBean(StatusPageDataActions::class)
    fun mockStatusPageDataActions(): StatusPageDataActions = mockk()
}

private fun utcNow() = getCurrentTimestamp().withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS)
