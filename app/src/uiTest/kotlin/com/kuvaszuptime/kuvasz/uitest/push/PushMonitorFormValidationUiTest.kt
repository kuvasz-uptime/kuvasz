package com.kuvaszuptime.kuvasz.uitest.push

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.dto.Validation
import com.kuvaszuptime.kuvasz.uitest.PlaywrightSupport
import com.kuvaszuptime.kuvasz.uitest.UiTestSpec
import com.kuvaszuptime.kuvasz.uitest.pages.common.toasts
import com.kuvaszuptime.kuvasz.uitest.pages.push.PushMonitorFormModal
import com.kuvaszuptime.kuvasz.uitest.pages.push.PushMonitorListPage
import com.kuvaszuptime.kuvasz.uitest.shouldAcceptAfterFixing
import com.kuvaszuptime.kuvasz.uitest.shouldRejectWith
import com.microsoft.playwright.Page
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.kotest.matchers.shouldBe
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import java.util.regex.Pattern

// Exercises the Alpine.js validation in the push monitor create modal.
@MicronautTest(environments = [PlaywrightSupport.UI_TEST_ENV])
class PushMonitorFormValidationUiTest : UiTestSpec() {
    init {
        "a missing name is flagged when trying to save" {
            val modal = openCreateModal()

            modal.save()
            modal shouldRejectWith Messages.errorNameRequired()
        }

        "an out-of-range heartbeat interval is flagged and blocks saving" {
            val modal = openCreateModal()

            modal.setName("Push Validation").setHeartbeatInterval("5")
            modal shouldRejectWith Messages.errorHeartbeatIntervalInvalid()

            modal.setHeartbeatInterval("30")
            modal shouldAcceptAfterFixing Messages.errorHeartbeatIntervalInvalid()
        }

        "the client secret is auto-populated with a valid value but stays overwritable" {
            val modal = openCreateModal()

            // On open the field is pre-filled with a generated secret that already satisfies the length rule. The
            // secret is generated when Alpine initializes the form, which can lag behind the modal on a slow machine,
            // so the value is awaited instead of being read once.
            assertThat(modal.clientSecretInput)
                .hasValue(Pattern.compile(".{${Validation.MIN_CLIENT_SECRET_LENGTH},}"))

            // The user can replace it with their own value, which the form keeps.
            val customSecret = "a".repeat(Validation.MIN_CLIENT_SECRET_LENGTH)
            modal.setClientSecret(customSecret)
            assertThat(modal.clientSecretInput).hasValue(customSecret)
        }

        "the copy button copies the heartbeat URL and confirms it with a toast" {
            val page = newPage()
            page.context().grantPermissions(CLIPBOARD_PERMISSIONS)
            val modal = openCreateModal(page)

            val heartbeatUrl = modal.copyHeartbeatUrlOfCustomSecret()

            page shouldConfirmCopyOf heartbeatUrl
            page.evaluate("navigator.clipboard.readText()") shouldBe heartbeatUrl
        }

        "the copy confirmation shows up in the window even when the page under the modal is scrolled" {
            val page = newPage()
            page.context().grantPermissions(CLIPBOARD_PERMISSIONS)
            page.setViewportSize(PlaywrightSupport.VIEWPORT_WIDTH, SHORT_VIEWPORT_HEIGHT)
            val modal = openCreateModal(page)
            page.evaluate("window.scrollTo({top: document.documentElement.scrollHeight, behavior: 'instant'})")

            modal.copyHeartbeatUrlOfCustomSecret()

            // Scrolled by more than a window, so the first screen, where the toasts used to be, is out of view
            page.evaluate("window.scrollY > window.innerHeight") shouldBe true
            assertThat(page.toasts).isInViewport()
        }

        "the copy button falls back to the copy command where the browser has no Clipboard API, e.g. on plain HTTP" {
            val page = newPage()
            page.context().grantPermissions(CLIPBOARD_PERMISSIONS)
            // The test server is on localhost, a secure context, so the API is hidden from the page. The test keeps it,
            // to read back what the fallback copied.
            page.addInitScript(
                """
                (() => {
                    const clipboard = navigator.clipboard;
                    Object.defineProperty(Navigator.prototype, 'clipboard', {get: () => undefined, configurable: true});
                    window.readClipboardInTest = () => clipboard.readText();
                })();
                """.trimIndent()
            )
            val modal = openCreateModal(page)
            page.evaluate("navigator.clipboard === undefined") shouldBe true

            val heartbeatUrl = modal.copyHeartbeatUrlOfCustomSecret()

            page shouldConfirmCopyOf heartbeatUrl
            page.evaluate("window.readClipboardInTest()") shouldBe heartbeatUrl
            // The temporary text area of the fallback is gone, and the focus is back on the button
            assertThat(modal.copyHeartbeatUrlButton.locator("xpath=../textarea")).hasCount(0)
            assertThat(modal.copyHeartbeatUrlButton).isFocused()
        }
    }

    private fun openCreateModal(page: Page = newPage()): PushMonitorFormModal {
        val list = PushMonitorListPage(page)
        list.navigate()
        return list.openCreateModal()
    }

    private fun PushMonitorFormModal.copyHeartbeatUrlOfCustomSecret(): String {
        val secret = "s".repeat(Validation.MIN_CLIENT_SECRET_LENGTH)
        setClientSecret(secret).copyHeartbeatUrl()
        return "$baseUrl/api/v2/push-monitors/heartbeats/$secret"
    }

    private infix fun Page.shouldConfirmCopyOf(heartbeatUrl: String) {
        assertThat(toasts).hasCount(1)
        assertThat(toasts.locator(".toast-header")).containsText(Messages.heartbeatUrlCopied())
        assertThat(toasts.locator(".toast-body")).hasText(heartbeatUrl)
    }

    private companion object {
        val CLIPBOARD_PERMISSIONS = listOf("clipboard-read", "clipboard-write")

        // Less than half of the height of the push monitor list, so it can be scrolled by more than a window
        const val SHORT_VIEWPORT_HEIGHT = 250
    }
}
