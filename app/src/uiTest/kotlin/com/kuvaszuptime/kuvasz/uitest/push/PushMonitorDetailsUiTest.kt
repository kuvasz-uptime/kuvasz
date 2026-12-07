package com.kuvaszuptime.kuvasz.uitest.push

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.Tables.PUSH_MONITOR
import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.mocks.createPushHeartbeatLogRecord
import com.kuvaszuptime.kuvasz.mocks.createPushMonitor
import com.kuvaszuptime.kuvasz.models.MonitorType
import com.kuvaszuptime.kuvasz.models.monitor.MonitorID
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.repositories.PushMonitorRepository
import com.kuvaszuptime.kuvasz.uitest.PlaywrightSupport
import com.kuvaszuptime.kuvasz.uitest.UiTestSpec
import com.kuvaszuptime.kuvasz.uitest.pages.common.typeRangeEnd
import com.kuvaszuptime.kuvasz.uitest.pages.push.PushMonitorDetailsPage
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import com.microsoft.playwright.Locator
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest

@MicronautTest(environments = [PlaywrightSupport.UI_TEST_ENV])
class PushMonitorDetailsUiTest(private val pushMonitorRepository: PushMonitorRepository) : UiTestSpec() {
    init {
        "a seeded push monitor's detail page renders the heading and uptime block" {
            val monitor = createPushMonitor(pushMonitorRepository, monitorName = "Push Detail Monitor")

            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.heading(monitor.name)).isVisible()
            assertThat(details.uptimeSection).isVisible()
            assertThat(details.content).isVisible()
        }

        "the monitor can be paused and resumed from its detail page" {
            val monitor = createPushMonitor(pushMonitorRepository, monitorName = "Push Detail Toggle Monitor")

            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.pauseControl).isVisible()

            details.toggleButton.click()
            assertThat(details.resumeControl).isVisible()
            // The paused state arrives via the heading's refresh, which must not nest the heading
            assertThat(details.uptimeSummary).containsText(Messages.monitorIsPaused())
            assertThat(details.headingElements).hasCount(1)

            details.toggleButton.click()
            assertThat(details.pauseControl).isVisible()
        }

        "a monitor under an active maintenance window shows the maintenance indicator in its heading" {
            val monitor = createPushMonitor(pushMonitorRepository, monitorName = "Maintained Push Detail Monitor")
            createMaintenanceWindow(
                dslContext,
                name = "Push detail maintenance",
                enabled = true,
                monitors = listOf(MonitorID(MonitorType.PUSH, monitor.name)),
            )

            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.maintenanceIndicator).isVisible()
        }

        "the heartbeat history is not shown while it's turned off" {
            val monitor = createPushMonitor(pushMonitorRepository, monitorName = "Push Without History")

            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.uptimeSection).isVisible()
            assertThat(details.heartbeatHistoryTitle).hasCount(0)
            assertThat(details.heartbeatChartSvg).hasCount(0)
        }

        "the heartbeat history shows the heartbeats of the last day on a chart, and in a list, the newest first" {
            val monitor = createPushMonitor(
                pushMonitorRepository,
                monitorName = "Push With History",
                heartbeatInterval = HEARTBEAT_INTERVAL_SECONDS,
                gracePeriod = GRACE_PERIOD_SECONDS,
                heartbeatHistoryEnabled = true,
            )
            val now = getCurrentTimestamp()
            createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = now.minusMinutes(HEARTBEAT_MINUTES_AGO))
            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                type = PushHeartbeatType.FAILURE,
                error = "pg_dump failed",
                createdAt = now.minusMinutes(FAILURE_MINUTES_AGO),
            )
            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                type = PushHeartbeatType.MISSED,
                createdAt = now.minusMinutes(MISSED_MINUTES_AGO),
            )
            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                type = PushHeartbeatType.RESUMED,
                createdAt = now.minusMinutes(RESUMED_MINUTES_AGO),
            )
            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                createdAt = now.minusDays(OUTSIDE_THE_LAST_DAY_DAYS_AGO),
            )

            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.heartbeatHistoryTitle).hasText(Messages.heartbeatHistory())
            assertThat(details.metricsPeriodSelector).hasValue(DEFAULT_PERIOD)
            assertThat(details.heartbeatChartSvg).isVisible()
            assertThat(details.heartbeatGapLine.first()).isAttached()
            assertThat(details.referenceLineLabels).hasText(
                arrayOf("${Messages.chartHeartbeatInterval()}: 10m", "${Messages.chartHeartbeatDeadline()}: 12m"),
            )
            // The oldest first: the missed heartbeat, then the failure, the resume has no dot
            assertThat(details.signalDots).hasCount(2)
            details.signalDots.first().hover()
            assertThat(details.signalDotTooltip).containsText("${Messages.chartMissedHeartbeats()}: 1")
            details.signalDots.last().hover()
            assertThat(details.signalDotTooltip).containsText("${Messages.chartFailures()}: 1")

            assertThat(details.heartbeatRows).hasCount(HEARTBEATS_OF_THE_LAST_DAY)
            assertThat(details.heartbeatRows.nth(0)).containsText(Messages.heartbeatTypeHeartbeat())
            assertThat(details.heartbeatRows.nth(1)).containsText(Messages.heartbeatTypeFailure())
            assertThat(details.heartbeatRows.nth(1)).containsText("pg_dump failed")
            assertThat(details.heartbeatRows.nth(2)).containsText(Messages.heartbeatTypeMissed())
            assertThat(details.heartbeatRows.last()).containsText(Messages.heartbeatTypeResumed())
        }

        "a period without any heartbeat is shown as one without data, on the chart and in the list" {
            val monitor = createPushMonitor(
                pushMonitorRepository,
                monitorName = "Push History Without Data",
                heartbeatHistoryEnabled = true,
            )

            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.heartbeatChartSvg).containsText(Messages.latencyChartNoData())
            assertThat(details.heartbeatGapLine).hasCount(0)
            assertThat(details.referenceLineLabels).hasCount(0)
            assertThat(details.noHeartbeats).isVisible()
        }

        "a period without any gap between the signals still shows their dots, each with its own tooltip" {
            val monitor = createPushMonitor(
                pushMonitorRepository,
                monitorName = "Push History Without Gaps",
                heartbeatHistoryEnabled = true,
            )
            val now = getCurrentTimestamp()
            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                type = PushHeartbeatType.MISSED,
                createdAt = now.minusHours(FIRST_DOT_HOURS_AGO),
            )
            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                type = PushHeartbeatType.FAILURE,
                createdAt = now.minusHours(SECOND_DOT_HOURS_AGO),
            )
            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                type = PushHeartbeatType.MISSED,
                createdAt = now.minusHours(THIRD_DOT_HOURS_AGO),
            )

            // Hours apart, so the tooltip of a dot doesn't cover the next one
            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)

            assertThat(details.signalDots).hasCount(DOTS_WITHOUT_GAPS)
            assertThat(details.heartbeatGapLine).hasCount(0)
            assertThat(details.heartbeatChartSvg).not().containsText(Messages.latencyChartNoData())
            // Each dot shows its own tooltip, the one of the previously hovered dot doesn't stick
            details.signalDots.nth(0).hover()
            assertThat(details.signalDotTooltip).containsText("${Messages.chartMissedHeartbeats()}: 1")
            details.signalDots.nth(1).hover()
            assertThat(details.signalDotTooltip).containsText("${Messages.chartFailures()}: 1")
            details.signalDots.nth(2).hover()
            assertThat(details.signalDotTooltip).containsText("${Messages.chartMissedHeartbeats()}: 1")
        }

        "the times when the monitor was disabled are shaded on the chart, and listed with its heartbeats" {
            val monitor = createPushMonitor(
                pushMonitorRepository,
                monitorName = "Push History With Pauses",
                heartbeatHistoryEnabled = true,
            )
            val now = getCurrentTimestamp()
            listOf(
                PushHeartbeatType.HEARTBEAT to FIRST_PAUSE_STARTED_HOURS_AGO + 1,
                PushHeartbeatType.PAUSED to FIRST_PAUSE_STARTED_HOURS_AGO,
                PushHeartbeatType.RESUMED to FIRST_PAUSE_ENDED_HOURS_AGO,
                PushHeartbeatType.HEARTBEAT to FIRST_PAUSE_ENDED_HOURS_AGO - 1,
                PushHeartbeatType.PAUSED to OPEN_PAUSE_STARTED_HOURS_AGO,
            ).forEach { (type, hoursAgo) ->
                createPushHeartbeatLogRecord(dslContext, monitor.id, type = type, createdAt = now.minusHours(hoursAgo))
            }

            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)

            // The second one is still going on, so it lasts until now
            assertThat(details.pauseBands).hasCount(2)
            assertThat(details.pauseBandLabels).hasText(
                arrayOf(Messages.heartbeatTypePaused(), Messages.heartbeatTypePaused()),
            )
            assertThat(details.heartbeatRows.first()).containsText(Messages.heartbeatTypePaused())
            val resumedRows = details.heartbeatRows.filter(
                Locator.FilterOptions().setHasText(Messages.heartbeatTypeResumed()),
            )
            assertThat(resumedRows).hasCount(1)
        }

        "the list is refreshed together with the chart, when the auto-refresh is on" {
            val monitor = createPushMonitor(
                pushMonitorRepository,
                monitorName = "Push History Auto-refresh",
                heartbeatHistoryEnabled = true,
            )
            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                createdAt = getCurrentTimestamp().minusMinutes(HEARTBEAT_MINUTES_AGO),
            )

            val page = newPage()
            page.clock().install()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)
            assertThat(details.heartbeatRows).hasCount(1)
            details.autoRefreshToggle.check()

            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                type = PushHeartbeatType.FAILURE,
                error = "arrived since the page was opened",
            )
            page.clock().runFor(AUTO_REFRESH_INTERVAL_MILLIS)

            assertThat(details.heartbeatRows).hasCount(2)
            assertThat(details.heartbeatRows.first()).containsText("arrived since the page was opened")
        }

        "the lines of the heartbeat interval and the deadline follow the settings of the monitor" {
            val monitor = createPushMonitor(
                pushMonitorRepository,
                monitorName = "Push History Settings",
                heartbeatInterval = HEARTBEAT_INTERVAL_SECONDS,
                gracePeriod = GRACE_PERIOD_SECONDS,
                heartbeatHistoryEnabled = true,
            )
            val now = getCurrentTimestamp()
            createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = now.minusMinutes(FAILURE_MINUTES_AGO))
            createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = now.minusMinutes(HEARTBEAT_MINUTES_AGO))

            val page = newPage()
            page.clock().install()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)
            assertThat(details.referenceLineLabels.first()).hasText("${Messages.chartHeartbeatInterval()}: 10m")
            details.autoRefreshToggle.check()

            dslContext.update(PUSH_MONITOR)
                .set(PUSH_MONITOR.HEARTBEAT_INTERVAL, CHANGED_HEARTBEAT_INTERVAL_SECONDS)
                .set(PUSH_MONITOR.GRACE_PERIOD, CHANGED_GRACE_PERIOD_SECONDS)
                .where(PUSH_MONITOR.ID.eq(monitor.id))
                .execute()
            page.clock().runFor(AUTO_REFRESH_INTERVAL_MILLIS)

            assertThat(details.referenceLineLabels).hasText(
                arrayOf("${Messages.chartHeartbeatInterval()}: 1h", "${Messages.chartHeartbeatDeadline()}: 1h 5m"),
            )
        }

        "the list follows the period and the range of the chart" {
            val monitor = createPushMonitor(
                pushMonitorRepository,
                monitorName = "Push History Period",
                heartbeatHistoryEnabled = true,
            )
            val now = getCurrentTimestamp()
            createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = now.minusMinutes(HEARTBEAT_MINUTES_AGO))
            createPushHeartbeatLogRecord(
                dslContext,
                monitor.id,
                createdAt = now.minusDays(OUTSIDE_THE_LAST_DAY_DAYS_AGO),
            )

            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)
            assertThat(details.heartbeatRows).hasCount(1)
            val listUrl = "/push-monitors/fragments/heartbeats/${monitor.id}"

            page.waitForRequest({ listUrl in it.url() && "period=$SEVEN_DAYS_PERIOD" in it.url() }) {
                details.metricsPeriodSelector.selectOption(SEVEN_DAYS_PERIOD)
            }
            assertThat(details.heartbeatRows).hasCount(2)

            // A range far in the past has nothing in it
            page.waitForRequest({ listUrl in it.url() && "from=" in it.url() && "&to=" in it.url() }) {
                details.metricsRangeFrom.typeRangeEnd("2024-01-05 10:30")
                details.metricsRangeTo.typeRangeEnd("2024-01-06 08:00")
            }
            assertThat(details.noHeartbeats).isVisible()
        }

        "the list can be filtered by type, and paged in place" {
            val monitor = createPushMonitor(
                pushMonitorRepository,
                monitorName = "Push History Paging",
                heartbeatHistoryEnabled = true,
            )
            val now = getCurrentTimestamp()
            repeat(HEARTBEAT_COUNT) { index ->
                createPushHeartbeatLogRecord(dslContext, monitor.id, createdAt = now.minusMinutes(index + 1L))
            }
            repeat(FAILURE_COUNT) { index ->
                createPushHeartbeatLogRecord(
                    dslContext,
                    monitor.id,
                    type = PushHeartbeatType.FAILURE,
                    createdAt = now.minusMinutes(index + 1L).minusSeconds(FAILURE_OFFSET_SECONDS),
                )
            }

            val page = newPage()
            val details = PushMonitorDetailsPage(page)
            details.navigate(monitor.id)
            assertThat(details.heartbeatRows).hasCount(PageRequest.DEFAULT_SIZE)

            details.heartbeatList.pageLink(2).click()
            assertThat(details.heartbeatRows).hasCount(HEARTBEAT_COUNT + FAILURE_COUNT - PageRequest.DEFAULT_SIZE)

            details.heartbeatList.choose("type", Messages.heartbeatTypeFailure())
            assertThat(details.heartbeatRows).hasCount(FAILURE_COUNT)
            val heartbeatRows = details.heartbeatRows.filter(
                Locator.FilterOptions().setHasText(Messages.heartbeatTypeHeartbeat()),
            )
            assertThat(heartbeatRows).hasCount(0)
        }
    }

    companion object {
        private const val DEFAULT_PERIOD = "PT24H"
        private const val SEVEN_DAYS_PERIOD = "PT168H"
        private const val HEARTBEAT_COUNT = 30
        private const val FAILURE_COUNT = 2
        private const val HEARTBEAT_MINUTES_AGO = 5L
        private const val FAILURE_MINUTES_AGO = 10L
        private const val MISSED_MINUTES_AGO = 20L
        private const val RESUMED_MINUTES_AGO = 30L
        private const val OUTSIDE_THE_LAST_DAY_DAYS_AGO = 2L
        private const val HEARTBEATS_OF_THE_LAST_DAY = 4
        private const val HEARTBEAT_INTERVAL_SECONDS = 600L
        private const val GRACE_PERIOD_SECONDS = 120L
        private const val CHANGED_HEARTBEAT_INTERVAL_SECONDS = 3600L
        private const val CHANGED_GRACE_PERIOD_SECONDS = 300L
        private const val FIRST_DOT_HOURS_AGO = 12L
        private const val SECOND_DOT_HOURS_AGO = 8L
        private const val THIRD_DOT_HOURS_AGO = 4L
        private const val DOTS_WITHOUT_GAPS = 3
        private const val FIRST_PAUSE_STARTED_HOURS_AGO = 12L
        private const val FIRST_PAUSE_ENDED_HOURS_AGO = 8L
        private const val OPEN_PAUSE_STARTED_HOURS_AGO = 2L

        // The history is refreshed every 30 seconds while its auto-refresh is on
        private const val AUTO_REFRESH_INTERVAL_MILLIS = 30_000L

        // Between the heartbeats, so the failures don't share their times
        private const val FAILURE_OFFSET_SECONDS = 30L
    }
}
