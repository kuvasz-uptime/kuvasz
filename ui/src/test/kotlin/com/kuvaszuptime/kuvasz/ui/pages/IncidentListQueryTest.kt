package com.kuvaszuptime.kuvasz.ui.pages

import com.kuvaszuptime.kuvasz.models.IncidentType
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.SortOrder
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.models.pagination.Sorting
import com.kuvaszuptime.kuvasz.ui.components.*
import com.kuvaszuptime.kuvasz.util.UIDefaults
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.time.Duration
import java.time.OffsetDateTime

private fun paramsOf(vararg params: Pair<String, String>): QueryParams =
    { name -> params.filter { it.first == name }.map { it.second } }

class IncidentListQueryTest : BehaviorSpec({

    given("the state of the incident list") {

        `when`("there are no parameters") {
            val query = incidentListQuery(paramsOf())

            then("it lists the incidents of the last 7 days, the resolved ones too, the latest started first") {
                query.filters.periodOrRange.period.value shouldBe Duration.ofDays(7)
                query.filters.periodOrRange.range.shouldBeNull()
                query.filters.includeResolved.value shouldBe true
                query.filters.includeDisabled.value shouldBe false
                query.filters.type.value.shouldBeNull()
                query.filters.monitorId.value.shouldBeNull()
                query.sorting shouldBe Sorting(IncidentSortField.STARTED_AT, SortOrder.DESC)
                query.url shouldBe "/incidents"
                query.activeFilterCount shouldBe 0
            }
        }

        `when`("the period is given in another form of the same length") {
            val query = incidentListQuery(paramsOf("period" to "P30D"))

            then("it's matched by its length, and put into the URL the way the list uses it") {
                query.filters.periodOrRange.period.value shouldBe Duration.ofDays(30)
                query.url shouldBe "/incidents?period=PT720H"
            }
        }

        `when`("the period is not one of the offered ones") {
            val query = incidentListQuery(paramsOf("period" to "P2D"))

            then("it's kept, and offered among the others, in the order of their length") {
                query.filters.periodOrRange.period.value shouldBe Duration.ofDays(2)
                query.url shouldBe "/incidents?period=PT48H"
                query.filters.periodOrRange.period.options.map { it.value } shouldBe listOf(
                    Duration.ofHours(1),
                    Duration.ofHours(6),
                    Duration.ofHours(12),
                    Duration.ofDays(1),
                    Duration.ofDays(2),
                    Duration.ofDays(7),
                    Duration.ofDays(30),
                )
            }
        }

        `when`("the period is not a positive one, or not a period at all") {

            then("it's the default one, and only the usual periods are offered") {
                listOf("PT0S", "-P2D", "foo").forEach { period ->
                    val filter = incidentListQuery(paramsOf("period" to period)).filters.periodOrRange.period
                    filter.value shouldBe Duration.ofDays(7)
                    filter.options.map { it.value } shouldBe UIDefaults.PERIOD_SELECTOR_OPTIONS
                }
            }
        }

        `when`("a range is given instead of the period") {
            val query = incidentListQuery(paramsOf("from" to "2026-11-30T10:00:00Z", "to" to "2026-11-30T12:00:59.999Z"))

            then("it's the range of the list, put into the URL, and counted as a single filter") {
                query.filters.periodOrRange.range shouldBe
                    (OffsetDateTime.parse("2026-11-30T10:00:00Z") to OffsetDateTime.parse("2026-11-30T12:00:59.999Z"))
                query.url shouldBe "/incidents?from=2026-11-30T10%3A00Z&to=2026-11-30T12%3A00%3A59.999Z"
                query.activeFilterCount shouldBe 1
            }
        }

        `when`("a range is not complete, or its start is not the earlier end") {

            then("there is no range, so the period is listed, and the range is not counted as a filter") {
                listOf(
                    paramsOf("from" to "2026-11-30T10:00:00Z"),
                    paramsOf("to" to "2026-11-30T10:00:00Z"),
                    paramsOf("from" to "2026-11-30T12:00:00Z", "to" to "2026-11-30T10:00:00Z"),
                    paramsOf("from" to "yesterday", "to" to "2026-11-30T10:00:00Z"),
                ).forEach { params ->
                    val query = incidentListQuery(params)
                    query.filters.periodOrRange.range.shouldBeNull()
                    query.filters.periodOrRange.period.value shouldBe Duration.ofDays(7)
                    query.activeFilterCount shouldBe 0
                }
            }
        }

        `when`("both a period and a range are given") {
            val query = incidentListQuery(
                paramsOf("period" to "PT1H", "from" to "2026-11-30T10:00:00Z", "to" to "2026-11-30T12:00:00Z"),
            )

            then("the range is the one of the list, and they count as a single filter") {
                query.filters.periodOrRange.range.shouldNotBeNull()
                query.activeFilterCount shouldBe 1
            }
        }

        `when`("the incidents of the disabled monitors are asked for") {
            val query = incidentListQuery(paramsOf("includeDisabled" to "TRUE"))

            then("they are included, and it's put into the URL") {
                query.filters.includeDisabled.value shouldBe true
                query.url shouldBe "/incidents?includeDisabled=true"
                query.activeFilterCount shouldBe 1
            }
        }

        `when`("the type is given in any case") {
            val query = incidentListQuery(paramsOf("type" to "DOCKER"))

            then("it's put into the URL in lowercase, the way the URLs of the incidents have it") {
                query.filters.type.value shouldBe IncidentType.DOCKER
                query.url shouldBe "/incidents?type=docker"
            }
        }

        `when`("every filter is set") {
            val query = incidentListQuery(
                paramsOf(
                    "monitorId" to "5",
                    "includeDisabled" to "true",
                    "includeResolved" to "false",
                    "to" to "2026-11-30T12:00:00Z",
                    "from" to "2026-11-30T10:00:00Z",
                    "type" to "ssl",
                    "name" to "api",
                ),
            )

            then("they are put into the URL in the order they are shown") {
                query.url shouldBe "/incidents?name=api&type=ssl&from=2026-11-30T10%3A00Z&to=2026-11-30T12%3A00Z" +
                    "&includeResolved=false&includeDisabled=true&monitorId=5"
                query.activeFilterCount shouldBe 6
            }
        }
    }

    given("the URL of the export of the incident list") {
        val from = "from" to "2026-11-30T10:00:00Z"
        val to = "to" to "2026-11-30T12:00:00Z"
        val rangeParams = "from=2026-11-30T10%3A00Z&to=2026-11-30T12%3A00Z"

        fun exportUrlOf(vararg params: Pair<String, String>) =
            incidentListQuery(paramsOf(*params)).exportUrl("/export")

        then("it has either the period or the range, whichever the list is filtered by") {
            exportUrlOf("period" to "P30D") shouldBe "/export?period=PT720H"
            exportUrlOf(from, to) shouldBe "/export?$rangeParams"
            exportUrlOf("period" to "P30D", from, to) shouldBe "/export?$rangeParams"
        }

        then("an invalid range is left out of it") {
            exportUrlOf(from) shouldBe "/export"
            exportUrlOf("period" to "P30D", to) shouldBe "/export?period=PT720H"
            exportUrlOf("from" to to.second, "to" to from.second) shouldBe "/export"
        }

        then("every other filter is kept") {
            exportUrlOf(
                "name" to "api",
                "type" to "ssl",
                from,
                to,
                "includeResolved" to "false",
                "includeDisabled" to "true",
                "monitorId" to "5",
            ) shouldBe "/export?name=api&type=ssl&$rangeParams&includeResolved=false&includeDisabled=true&monitorId=5"
        }
    }

    given("the state of the incident list on the details page of a monitor") {
        val query = monitorIncidentListQuery(
            paramsOf("page" to "2", "size" to "10", "type" to "push", "name" to "foo", "sortedBy" to "MONITOR_NAME"),
            IncidentType.HTTP,
            monitorId = 42,
        )

        `when`("it's parsed") {

            then("only its page and its size come from the parameters, the monitor and the type are its own") {
                query.pageRequest shouldBe PageRequest(2, 10)
                query.filters.type.value shouldBe IncidentType.HTTP
                query.filters.monitorId.value shouldBe 42
                query.filters.name.value.shouldBeNull()
                query.sorting shouldBe Sorting(IncidentSortField.STARTED_AT, SortOrder.DESC)
            }

            then("its links lead to the incidents page, filtered the same way") {
                query.url shouldBe "/incidents?type=http&monitorId=42&page=2&size=10"
                query.pageUrl(1) shouldBe "/incidents?type=http&monitorId=42&size=10"
            }
        }
    }
})
