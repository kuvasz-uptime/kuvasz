package com.kuvaszuptime.kuvasz.ui.fragments.monitor.push

import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushHeartbeatSortField
import com.kuvaszuptime.kuvasz.models.dto.pagination.SortOrder
import com.kuvaszuptime.kuvasz.models.pagination.Sorting
import com.kuvaszuptime.kuvasz.ui.components.*
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.time.Duration
import java.time.OffsetDateTime

private const val MONITOR_ID = 42L

private fun paramsOf(vararg params: Pair<String, String>): QueryParams =
    { name -> params.filter { it.first == name }.map { it.second } }

private fun queryOf(vararg params: Pair<String, String>) = pushHeartbeatListQuery(paramsOf(*params), MONITOR_ID)

class PushHeartbeatListQueryTest : BehaviorSpec({

    given("the state of the heartbeats on the details page of a push monitor") {

        `when`("there are no parameters") {
            val query = queryOf()

            then("it shows every type of the last 24 hours, the newest first, linking to the details page") {
                query.filters.periodOrRange.period.value shouldBe Duration.ofDays(1)
                query.filters.periodOrRange.range.shouldBeNull()
                query.filters.type.value.shouldBeNull()
                query.sorting shouldBe Sorting(PushHeartbeatSortField.CREATED_AT, SortOrder.DESC)
                query.url shouldBe "/push-monitors/$MONITOR_ID"
                pushHeartbeatListFragmentPath(MONITOR_ID) shouldBe "/push-monitors/fragments/heartbeats/$MONITOR_ID"
            }
        }

        `when`("the period of the chart is given in another form of the same length") {
            val query = queryOf("period" to "P7D")

            then("it's matched by its length") {
                query.filters.periodOrRange.period.value shouldBe Duration.ofDays(7)
            }
        }

        `when`("the period is not one of the periods of the chart") {

            then("it's the default one") {
                listOf("P2D", "PT0S", "nope").forEach { period ->
                    queryOf("period" to period).filters.periodOrRange.period.value shouldBe Duration.ofDays(1)
                }
            }
        }

        `when`("both ends of a range are given, the start being the earlier one") {
            val query = queryOf("from" to "2026-11-30T10:00:00Z", "to" to "2026-11-30T12:00:00Z", "period" to "PT1H")

            then("the range is shown instead of the period") {
                query.filters.periodOrRange.range shouldBe
                    (OffsetDateTime.parse("2026-11-30T10:00:00Z") to OffsetDateTime.parse("2026-11-30T12:00:00Z"))
            }
        }

        `when`("a range is not complete, or its start is not the earlier end") {

            then("there is no range, so the period is shown") {
                listOf(
                    queryOf("from" to "2026-11-30T10:00:00Z"),
                    queryOf("to" to "2026-11-30T10:00:00Z"),
                    queryOf("from" to "2026-11-30T12:00:00Z", "to" to "2026-11-30T10:00:00Z"),
                    queryOf("from" to "2026-11-30T10:00:00Z", "to" to "2026-11-30T10:00:00Z"),
                    queryOf("from" to "yesterday", "to" to "2026-11-30T10:00:00Z"),
                ).forEach { query ->
                    query.filters.periodOrRange.range.shouldBeNull()
                }
            }
        }

        `when`("a type is given, in any case") {

            then("it's set, an unknown one is not") {
                queryOf("type" to "missed").filters.type.value shouldBe PushHeartbeatType.MISSED
                queryOf("type" to "nope").filters.type.value.shouldBeNull()
            }
        }

        `when`("a sorting is given") {
            val query = queryOf("sortedBy" to "TYPE", "sortOrder" to "ASC")

            then("it's ignored, the newest are always the first") {
                query.sorting shouldBe Sorting(PushHeartbeatSortField.CREATED_AT, SortOrder.DESC)
            }
        }

        `when`("a page and its size are given") {
            val query = queryOf("page" to "3", "size" to "50")

            then("they are taken") {
                query.pageRequest.page shouldBe 3
                query.pageRequest.size shouldBe 50
            }
        }
    }

    given("the labels of the heartbeat types") {

        then("every type has its own") {
            PushHeartbeatType.entries.map { it.label }.toSet().size shouldBe PushHeartbeatType.entries.size
        }
    }
})
