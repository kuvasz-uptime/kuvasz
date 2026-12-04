package com.kuvaszuptime.kuvasz.uitest

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.mocks.createHttpMonitor
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.models.monitor.http.monitorId
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.uitest.pages.http.HttpMonitorDetailsPage
import com.kuvaszuptime.kuvasz.uitest.pages.http.HttpMonitorListPage
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest

/**
 * While the status pages come from the YAML config, the monitors can still be edited, but the ones on a status page
 * can't be deleted, because that would change the status page.
 */
@MicronautTest(environments = [PlaywrightSupport.UI_TEST_ENV, "ui-test-readonly-status-pages"])
class ReadOnlyStatusPagesUiTest(private val httpMonitorRepository: HttpMonitorRepository) : UiTestSpec() {
    init {
        "the shared delete modal of the list doesn't offer deleting a monitor on a status page" {
            val locked = createHttpMonitor(httpMonitorRepository, monitorName = "Locked Monitor")
            createHttpMonitor(httpMonitorRepository, monitorName = "Free Monitor")
            createStatusPage(dslContext, title = "YAML Page", monitors = listOf(locked.monitorId()))

            val page = newPage()
            val list = HttpMonitorListPage(page)
            list.navigate()

            val lockedModal = list.openDeleteModal("Locked Monitor")
            assertThat(lockedModal.question).hasText(Messages.monitorCannotBeDeleted())
            assertThat(lockedModal.heading).isHidden()
            assertThat(lockedModal.confirmButton).isHidden()
            lockedModal.dismiss()

            // Opened by a monitor that isn't on a status page, the same modal offers deleting it again
            val freeModal = list.openDeleteModal("Free Monitor")
            assertThat(freeModal.question).hasText(Messages.monitorDeleteQuestion("Free Monitor"))
            assertThat(freeModal.heading).isVisible()
            assertThat(freeModal.confirmButton).isVisible()
        }

        "the delete modal of the detail page doesn't offer deleting a monitor on a status page" {
            val locked = createHttpMonitor(httpMonitorRepository, monitorName = "Locked Monitor")
            createStatusPage(dslContext, title = "YAML Page", monitors = listOf(locked.monitorId()))

            val page = newPage()
            val details = HttpMonitorDetailsPage(page)
            details.navigate(locked.id)

            val deleteModal = details.openDeleteModal()
            assertThat(deleteModal.question).hasText(Messages.monitorCannotBeDeleted())
            assertThat(deleteModal.heading).isHidden()
            assertThat(deleteModal.confirmButton).isHidden()
        }
    }
}
