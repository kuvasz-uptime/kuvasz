package com.kuvaszuptime.kuvasz.uitest

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.uitest.pages.common.DetailsReadOnlyView
import com.kuvaszuptime.kuvasz.uitest.pages.common.ListReadOnlyView
import com.kuvaszuptime.kuvasz.uitest.pages.common.UpsertModalReadOnlyView
import com.kuvaszuptime.kuvasz.uitest.pages.http.HttpMonitorFormModal
import com.kuvaszuptime.kuvasz.uitest.pages.tcp.TcpMonitorFormModal
import com.kuvaszuptime.kuvasz.uitest.pages.settings.SettingsBackupPage
import com.microsoft.playwright.Page
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.kotest.matchers.string.shouldEndWith
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import java.util.regex.Pattern

/**
 * Verifies that monitors, status pages and maintenance windows configured via YAML are read-only in the UI: the app
 * imports them at startup and flips that type into read-only mode (no create/edit/delete)
 */
@MicronautTest(environments = [PlaywrightSupport.UI_TEST_ENV, "ui-test-readonly"])
class ReadOnlyConfigUiTest : UiTestSpec() {

    override val resetDatabaseAfterEachTest = false

    init {
        "YAML-configured HTTP monitors are read-only on the list, detail page and config modal" {
            val page = newPage()
            val list = ListReadOnlyView(page, "/http-monitors")
            list.navigate()
            assertListIsReadOnly(list, "yaml-http-monitor")

            // The monitor is on a read-only status page as well, which must not make any difference in read-only mode
            assertConfigIsReadOnly(
                page,
                list,
                "yaml-http-monitor",
                "name" to "yaml-http-monitor",
                "url" to "https://example.com",
            )
            // The proxy is a TomSelect, not one of the plain inputs the shared assertion covers
            page.keyboard().press("Escape")
            list.navigate()
            list.openConfigurationModal("yaml-http-monitor")
            with(HttpMonitorFormModal(page).expandRequestSettings()) {
                assertThat(selectedProxy).hasText("corporate-egress")
                assertThat(proxySelect).isDisabled()
            }
        }

        "YAML-configured push monitors are read-only on the list, detail page and config modal" {
            val page = newPage()
            val list = ListReadOnlyView(page, "/push-monitors")
            list.navigate()
            assertListIsReadOnly(list, "yaml-push-monitor")

            // Its display name comes from the YAML too, so it can't be changed in the UI either
            assertConfigIsReadOnly(
                page,
                list,
                "yaml-push-monitor",
                "name" to "yaml-push-monitor",
                "displayName" to "YAML push label",
                "heartbeatInterval" to "300",
                shownName = "YAML push label",
            )
        }

        "YAML-configured ICMP monitors are read-only on the list, detail page and config modal" {
            val page = newPage()
            val list = ListReadOnlyView(page, "/icmp-monitors")
            list.navigate()
            assertListIsReadOnly(list, "yaml-icmp-monitor")

            assertConfigIsReadOnly(
                page,
                list,
                "yaml-icmp-monitor",
                "name" to "yaml-icmp-monitor",
                "host" to "{{ metaValues.host }}",
            )
            // The meta values are listed, but they can't be changed
            with(UpsertModalReadOnlyView(page)) {
                openMetaValues()
                assertThat(metaValueRows).hasCount(2)
                assertThat(metaValueRow("team")).containsText("core")
                assertThat(metaValueRow("team").getByTestId("remove-key-value-button-metaValues")).isDisabled()
                assertThat(newMetaValueKeyInput).isDisabled()
                assertThat(newMetaValueValueInput).isDisabled()
                assertThat(addMetaValueButton).isDisabled()
            }
            // The heading shows the host that is checked
            assertThat(page.locator("#icmp-monitor-detail-heading")).containsText("127.0.0.1")
        }

        "YAML-configured TCP monitors are read-only on the list, detail page and config modal" {
            val page = newPage()
            val list = ListReadOnlyView(page, "/tcp-monitors")
            list.navigate()
            assertListIsReadOnly(list, "yaml-tcp-monitor")

            assertConfigIsReadOnly(
                page,
                list,
                "yaml-tcp-monitor",
                "name" to "yaml-tcp-monitor",
                "host" to "127.0.0.1",
                "port" to "8080",
            )
            // The proxy is a TomSelect, not one of the plain inputs the shared assertion covers
            page.keyboard().press("Escape")
            list.navigate()
            list.openConfigurationModal("yaml-tcp-monitor")
            with(TcpMonitorFormModal(page)) {
                assertThat(selectedProxy).hasText("office-network")
                assertThat(proxySelect).isDisabled()
            }
        }

        // Only the name is asserted as a field: the two type specific ones are TomSelects rather than inputs, and
        // their disabled state is covered by the Docker form specs
        "YAML-configured Docker monitors are read-only on the list, detail page and config modal" {
            val page = newPage()
            val list = ListReadOnlyView(page, "/docker-monitors")
            list.navigate()
            assertListIsReadOnly(list, "yaml-docker-monitor")

            assertConfigIsReadOnly(
                page,
                list,
                "yaml-docker-monitor",
                "name" to "yaml-docker-monitor",
            )
        }

        "YAML-configured DNS monitors are read-only on the list, detail page and config modal" {
            val page = newPage()
            val list = ListReadOnlyView(page, "/dns-monitors")
            list.navigate()
            assertListIsReadOnly(list, "yaml-dns-monitor")

            assertConfigIsReadOnly(
                page,
                list,
                "yaml-dns-monitor",
                "name" to "yaml-dns-monitor",
                "host" to "example.com",
                "resolverPort" to "53",
            )
        }

        "YAML-configured status pages are read-only on the list, detail page and config modal" {
            val page = newPage()
            val list = ListReadOnlyView(page, "/status-pages")
            list.navigate()
            assertListIsReadOnly(list, "YAML Status Page")

            assertConfigIsReadOnly(
                page,
                list,
                "YAML Status Page",
                "title" to "YAML Status Page",
                "slug" to "yaml-status-page",
            )
        }

        "YAML-configured maintenance windows are read-only on the list, detail page and config modal" {
            val page = newPage()
            val list = ListReadOnlyView(page, "/maintenance-windows")
            list.navigate()
            assertListIsReadOnly(list, "yaml-maintenance-window")

            assertConfigIsReadOnly(
                page,
                list,
                "yaml-maintenance-window",
                "name" to "yaml-maintenance-window",
                "cron" to "0 2 * * *",
                "duration" to "PT1H",
            )
        }

        "the backup dropdown disables the status page and maintenance window import items when read-only" {
            val page = newPage()
            val settings = SettingsBackupPage(page)
            settings.navigate()
            settings.openBackupMenu()

            val disabled = Pattern.compile(".*\\bdisabled\\b.*")
            assertThat(settings.importStatusPagesItem).hasClass(disabled)
            assertThat(settings.importStatusPagesItem.getByTestId("read-only-badge")).isVisible()
            assertThat(settings.importMaintenanceWindowsItem).hasClass(disabled)
            assertThat(settings.importMaintenanceWindowsItem.getByTestId("read-only-badge")).isVisible()
            assertThat(settings.importMonitorsItem).hasClass(disabled)
            assertThat(settings.importMonitorsItem.getByTestId("read-only-badge")).isVisible()
        }
    }

    // Opens the entity's detail page, checks the read-only header, then opens the view-only "Configuration" modal.
    private fun openConfigModalFrom(
        page: Page,
        list: ListReadOnlyView,
        name: String,
        shownName: String,
    ): UpsertModalReadOnlyView {
        list.openDetails(name, shownName)
        val details = DetailsReadOnlyView(page)
        assertThat(details.configurationButton).isVisible()
        assertThat(details.configureButton).hasCount(0)
        return details.openConfigurationModal()
    }

    /**
     * The configuration of an entity is shown read-only both from its row on the list, without leaving it, and from its
     * details page, and the two show exactly the same [fields].
     */
    private fun assertConfigIsReadOnly(
        page: Page,
        list: ListReadOnlyView,
        name: String,
        vararg fields: Pair<String, String>,
        // The display name of the monitor, if it has one, which the list shows instead of its name
        shownName: String = name,
    ) {
        // The title names the monitor by its name too, as display names don't have to be unique
        val title = if (shownName == name) name else "$shownName ($name)"
        val fromList = list.openConfigurationModal(name)
        assertModalIsReadOnly(fromList, title, fields)
        fromList.dismiss()
        page.url() shouldEndWith list.listPath
        assertThat(list.row(name)).isVisible()

        assertModalIsReadOnly(openConfigModalFrom(page, list, name, shownName), title, fields)
    }

    private fun assertModalIsReadOnly(
        modal: UpsertModalReadOnlyView,
        titleName: String,
        fields: Array<out Pair<String, String>>,
    ) {
        assertThat(modal.title).hasText(Messages.configurationOf(titleName))
        fields.forEach { (propName, expectedValue) -> assertReadOnlyField(modal, propName, expectedValue) }
        assertCannotBeSaved(modal)
    }

    // Read-only badge present, no "add" button, and the row carries no toggle/clone/delete actions, only the view-only
    // configuration button.
    private fun assertListIsReadOnly(list: ListReadOnlyView, name: String) {
        assertThat(list.readOnlyBadge).isVisible()
        assertThat(list.addButton).hasCount(0)
        assertThat(list.row(name)).isVisible()
        assertThat(list.actionButtonsIn(name)).hasCount(1)
        assertThat(list.configurationButtonIn(name)).isVisible()
    }

    private fun assertReadOnlyField(modal: UpsertModalReadOnlyView, propName: String, expectedValue: String) {
        with(assertThat(modal.field(propName))) {
            hasValue(expectedValue)
            isDisabled()
        }
    }

    // Saving is not possible — only "Close" is offered.
    private fun assertCannotBeSaved(modal: UpsertModalReadOnlyView) {
        assertThat(modal.saveButton).hasCount(0)
        assertThat(modal.dismissButton).isVisible()
    }
}
