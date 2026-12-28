package com.kuvaszuptime.kuvasz.uitest.pages.push

import com.kuvaszuptime.kuvasz.uitest.pages.common.ModalView
import com.microsoft.playwright.Locator
import com.microsoft.playwright.Page

// The Alpine.js-driven create/update modal for push monitors (the client secret is auto-generated on open).
class PushMonitorFormModal(page: Page) : ModalView(page) {

    val nameInput: Locator get() = modal.locator("#push-name-input")
    val displayNameInput: Locator get() = modal.locator("#push-displayName-input")
    val heartbeatIntervalInput: Locator get() = modal.locator("#push-heartbeatInterval-input")

    val clientSecretInput: Locator get() = modal.locator("input[x-model='clientSecret']")

    val heartbeatHistoryToggle: Locator get() = modal.locator("input[name='heartbeatHistoryEnabled']")

    val copyHeartbeatUrlButton: Locator get() = modal.getByTestId("copy-heartbeat-url-button")

    fun setName(value: String): PushMonitorFormModal {
        nameInput.fill(value)
        return this
    }

    fun setDisplayName(value: String): PushMonitorFormModal {
        displayNameInput.fill(value)
        return this
    }

    fun setCategory(value: String): PushMonitorFormModal {
        fillCategory(value)
        return this
    }

    fun setHeartbeatInterval(value: String): PushMonitorFormModal {
        heartbeatIntervalInput.fill(value)
        return this
    }

    fun setClientSecret(value: String): PushMonitorFormModal {
        clientSecretInput.fill(value)
        return this
    }

    fun copyHeartbeatUrl(): PushMonitorFormModal {
        copyHeartbeatUrlButton.click()
        return this
    }

    fun enableHeartbeatHistory(): PushMonitorFormModal {
        heartbeatHistoryToggle.check()
        return this
    }

    fun save() {
        saveButton.click()
    }
}
