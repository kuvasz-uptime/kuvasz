package com.kuvaszuptime.kuvasz.uitest.pages.common

import com.microsoft.playwright.Locator
import com.microsoft.playwright.Page

// The single delete modal of a page, which is filled by the delete button that opens it.
class DeleteModalView(page: Page) : ModalView(page) {

    // Every delete modal of the page, whether it's open or not
    val allOnPage: Locator get() = page.locator(".modal:has([data-testid=delete-question])")

    // The delete modals inside a table, where their own backdrop would cover them on iOS/iPadOS
    val insideTables: Locator get() = page.locator("table .modal, .table-responsive .modal")

    // The "Are you sure?" above the question, which isn't shown for an item that can't be deleted
    val heading: Locator get() = modal.locator(".modal-body h3")

    val question: Locator get() = modal.getByTestId("delete-question")

    val confirmButton: Locator get() = modal.getByTestId("delete-confirm-button")

    fun confirm() {
        confirmButton.click()
    }
}
