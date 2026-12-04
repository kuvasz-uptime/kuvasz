package com.kuvaszuptime.kuvasz.uitest.maintenance

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createMaintenanceWindow
import com.kuvaszuptime.kuvasz.models.monitor.http.monitorId
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.uitest.PlaywrightSupport
import com.kuvaszuptime.kuvasz.uitest.UiTestSpec
import com.kuvaszuptime.kuvasz.uitest.pages.maintenance.MaintenanceWindowDetailsPage
import com.kuvaszuptime.kuvasz.uitest.pages.maintenance.MaintenanceWindowListPage
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.kotest.matchers.shouldBe
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import java.util.regex.Pattern

@MicronautTest(environments = [PlaywrightSupport.UI_TEST_ENV])
class MaintenanceWindowDetailsUiTest(private val httpMonitorRepository: HttpMonitorRepository) : UiTestSpec() {
    init {
        "a maintenance window can be disabled from its detail page" {
            val window = createMaintenanceWindow(dslContext, name = "Detail Toggle Window", enabled = true)

            val page = newPage()
            val details = MaintenanceWindowDetailsPage(page)
            details.navigate(window.id)
            // An enabled manual window is currently active (green dot).
            assertThat(details.statusIndicator("status-green")).isVisible()

            details.toggleButton.click()
            // After disabling, the live heading refreshes to the paused (cyan) state.
            assertThat(details.statusIndicator("status-cyan")).isVisible()
            assertThat(details.headingElements).hasCount(1)
        }

        "a maintenance window can be deleted from its detail page, which leads back to the list" {
            createMaintenanceWindow(dslContext, name = "Kept Window")
            val window = createMaintenanceWindow(dslContext, name = "Doomed Window")

            val page = newPage()
            val details = MaintenanceWindowDetailsPage(page)
            details.navigate(window.id)

            val deleteModal = details.openDeleteModal()
            assertThat(deleteModal.question).hasText(Messages.maintenanceWindowDeleteQuestion("Doomed Window"))
            deleteModal.confirm()

            assertThat(page).hasURL(Pattern.compile(".*/maintenance-windows(\\?.*)?$"))
            val list = MaintenanceWindowListPage(page)
            assertThat(list.rowByName("Kept Window")).isVisible()
            assertThat(list.rowByName("Doomed Window")).hasCount(0)
        }

        "a global window shows the all-monitors badge in the affected-monitors row" {
            val window = createMaintenanceWindow(dslContext, name = "Global Window", global = true)

            val page = newPage()
            val details = MaintenanceWindowDetailsPage(page)
            details.navigate(window.id)
            assertThat(details.detailRow(Messages.maintenanceWindowAffectedMonitors()))
                .containsText(Messages.maintenanceWindowGlobalScope())
        }

        "a monitor-scoped window links to each affected monitor's detail page" {
            val first = createHttpMonitor(httpMonitorRepository, monitorName = "First Monitor")
            val second = createHttpMonitor(httpMonitorRepository, monitorName = "Second Monitor")
            val window = createMaintenanceWindow(
                dslContext,
                name = "Scoped Window",
                global = false,
                monitors = listOf(first.monitorId(), second.monitorId()),
            )

            val page = newPage()
            val details = MaintenanceWindowDetailsPage(page)
            details.navigate(window.id)
            // Each affected monitor is a badge linking to that monitor's detail page.
            val affectedMonitors = details.detailRow(Messages.maintenanceWindowAffectedMonitors())
            assertThat(affectedMonitors.locator("a[href='/http-monitors/${first.id}']"))
                .containsText(first.monitorId().toString())
            assertThat(affectedMonitors.locator("a[href='/http-monitors/${second.id}']"))
                .containsText(second.monitorId().toString())
        }

        "the affected-monitor badges are sorted by monitor, regardless of the name's casing" {
            val names = listOf("Charlie", "bravo", "Delta", "alpha")
            val monitors = names.map { createHttpMonitor(httpMonitorRepository, monitorName = it) }
            val window = createMaintenanceWindow(
                dslContext,
                name = "Sorted Badges Window",
                monitors = monitors.map { it.monitorId() },
            )

            val page = newPage()
            val details = MaintenanceWindowDetailsPage(page)
            details.navigate(window.id)

            details.badgeTextsOf(Messages.maintenanceWindowAffectedMonitors()) shouldBe
                listOf("http:alpha", "http:bravo", "http:Charlie", "http:Delta")
        }

        "a global window shows the all-monitors badge in the affected-categories row too" {
            val window = createMaintenanceWindow(
                dslContext,
                name = "Global Window",
                global = true,
                categories = listOf("Ignored"),
            )

            val page = newPage()
            val details = MaintenanceWindowDetailsPage(page)
            details.navigate(window.id)
            assertThat(details.detailRow(Messages.maintenanceWindowAffectedCategories()))
                .containsText(Messages.maintenanceWindowGlobalScope())
        }

        "the affected-category badges are sorted, regardless of the casing" {
            val window = createMaintenanceWindow(
                dslContext,
                name = "Sorted Categories Window",
                categories = listOf("Charlie", "bravo", "Delta", "alpha"),
            )

            val page = newPage()
            val details = MaintenanceWindowDetailsPage(page)
            details.navigate(window.id)

            details.badgeTextsOf(Messages.maintenanceWindowAffectedCategories()) shouldBe
                listOf("alpha", "bravo", "Charlie", "Delta")
        }
    }
}
