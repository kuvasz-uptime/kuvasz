package com.kuvaszuptime.kuvasz.uitest.pages.http

import com.kuvaszuptime.kuvasz.uitest.pages.common.ModalView
import com.microsoft.playwright.Locator
import com.microsoft.playwright.Page

/**
 * The Alpine.js-driven create/update modal for HTTP monitors. Works for both the "create" modal (list/dashboard) and
 * the "update" modal (detail page), since [ModalView] scopes to whichever dialog is open.
 */
class HttpMonitorFormModal(page: Page) : ModalView(page) {

    val nameInput: Locator get() = modal.locator("#http-name-input")
    val displayNameInput: Locator get() = modal.locator("#http-displayName-input")
    val urlInput: Locator get() = modal.locator("#http-url-input")
    val uptimeCheckIntervalInput: Locator get() = modal.locator("#http-uptimeCheckInterval-input")
    val crossOriginHeaderPropagationToggle: Locator
        get() = modal.locator("input[name='crossOriginHeaderPropagation']")

    /** Picks a proxy from the dropdown. Request settings have to be expanded first. */
    fun setProxy(value: String): HttpMonitorFormModal {
        pickFromDropdown(proxyField, value)
        return this
    }

    fun clearProxy(): HttpMonitorFormModal {
        clearProxyField()
        return this
    }

    fun setName(value: String): HttpMonitorFormModal {
        nameInput.fill(value)
        return this
    }

    fun setDisplayName(value: String): HttpMonitorFormModal {
        displayNameInput.fill(value)
        return this
    }

    fun setCategory(value: String): HttpMonitorFormModal {
        fillCategory(value)
        return this
    }

    fun setUrl(value: String): HttpMonitorFormModal {
        urlInput.fill(value)
        return this
    }

    fun setUptimeCheckInterval(value: String): HttpMonitorFormModal {
        uptimeCheckIntervalInput.fill(value)
        return this
    }

    fun save() {
        saveButton.click()
    }

    fun expandRequestSettings(): HttpMonitorFormModal {
        openAccordion("http-monitor-request-settings")
        return this
    }

    fun expandEvaluationSettings(): HttpMonitorFormModal {
        openAccordion("http-monitor-evaluation-settings")
        return this
    }

    // Custom request-headers component
    val newRequestHeaderKeyInput: Locator get() = modal.locator("#http-newRequestHeaderKey-input")
    val newRequestHeaderValueInput: Locator get() = modal.locator("#http-newRequestHeaderValue-input")
    val addRequestHeaderButton: Locator get() = modal.getByTestId("add-key-value-button-requestHeaders")

    fun setNewRequestHeaderKey(value: String): HttpMonitorFormModal {
        newRequestHeaderKeyInput.fill(value)
        return this
    }

    fun setNewRequestHeader(key: String, value: String): HttpMonitorFormModal {
        newRequestHeaderKeyInput.fill(key)
        newRequestHeaderValueInput.fill(value)
        return this
    }

    fun addRequestHeader() {
        addRequestHeaderButton.click()
    }

    fun requestHeaderRow(key: String): Locator =
        modal.getByTestId("key-value-row-requestHeaders").filter(Locator.FilterOptions().setHasText(key))

    fun removeRequestHeader(key: String) {
        requestHeaderRow(key).getByTestId("remove-key-value-button-requestHeaders").click()
    }

    val requestHeaderRows: Locator get() = modal.getByTestId("key-value-row-requestHeaders")

    // Custom expected-headers component
    fun addExpectedHeader(key: String, value: String) {
        modal.locator("#http-newExpectedHeaderKey-input").fill(key)
        modal.locator("#http-newExpectedHeaderValue-input").fill(value)
        modal.getByTestId("add-key-value-button-expectedHeaders").click()
    }

    val expectedHeaderRows: Locator get() = modal.getByTestId("key-value-row-expectedHeaders")
}
