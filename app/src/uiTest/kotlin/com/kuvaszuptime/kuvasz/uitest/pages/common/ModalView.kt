package com.kuvaszuptime.kuvasz.uitest.pages.common

import com.microsoft.playwright.Locator
import com.microsoft.playwright.Page
import com.microsoft.playwright.TimeoutError
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import com.microsoft.playwright.options.WaitForSelectorState
import java.util.regex.Pattern

// Base for page objects scoped to the currently-open (`.modal.show`) modal dialog.
abstract class ModalView(protected val page: Page) {

    protected val modal: Locator get() = page.locator(".modal.show")

    // The title of an upsert modal. It holds both the server-rendered title and the one of an entity opened from a list
    // row, so only the one actually shown counts.
    val title: Locator get() = modal.locator(".modal-title > span:visible")

    val saveButton: Locator get() = modal.getByTestId("modal-save-button")

    val dismissButton: Locator get() = modal.getByTestId("modal-dismiss-button")

    // The form-level error the server reported for a save the client-side validation let through.
    val formError: Locator get() = modal.getByTestId("modal-form-error")

    // Closes the modal without saving and waits for it to disappear, so a subsequent re-open sees a settled UI.
    fun dismiss() {
        dismissButton.click()
        page.locator(".modal.show").waitFor(Locator.WaitForOptions().setState(WaitForSelectorState.DETACHED))
    }

    // Expands the accordion with the given element ID, unless it's open already. Bootstrap only sets `show` once the
    // expansion ends, and a click on a field that is still moving misses.
    fun openAccordion(id: String) {
        val panel = modal.locator("#$id")
        if (panel.evaluate("panel => panel.classList.contains('show')") != true) {
            modal.getByTestId("accordion-toggle-$id").click()
            assertThat(panel).hasClass(Pattern.compile(".*\\bshow\\b.*"))
        }
    }

    // The icon in the header of the accordion, which is shown while a field inside it is invalid
    fun accordionErrorIcon(id: String): Locator = modal.getByTestId("accordion-error-$id")

    // Waits for the accordion with the given element ID to be settled in its closed state
    fun assertAccordionClosed(id: String) {
        assertThat(modal.locator("#$id")).not().hasClass(Pattern.compile(".*\\b(show|collapsing)\\b.*"))
    }

    // The Alpine.js client-side validation message carrying [message] (shown only while the field is invalid).
    fun validationError(message: String): Locator =
        modal.locator(".invalid-feedback").filter(Locator.FilterOptions().setHasText(message))

    // The main multi-select TomSelect of this modal: the accepted status codes on the HTTP monitor form, the
    // monitors on the status page and maintenance window ones. Pinned by its own wrapper, because those two forms
    // carry a second multi-select for the categories, see [categoriesField].
    private val multiSelectField: Locator get() = modal.getByTestId("multi-select")

    // The selected chips of the (single) TomSelect multi-select in this modal.
    val selectedOptions: Locator get() = multiSelectField.locator(".ts-control .item")

    // The options the opened dropdown of the monitor multi-select shows
    val shownMonitorOptions: Locator get() = multiSelectField.locator(".ts-dropdown .option")

    // The hint telling that the dropdown of the monitor multi-select doesn't show every match
    val monitorSearchHint: Locator get() = multiSelectField.getByTestId("select-search-hint")

    /**
     * Opens the dropdown of the monitor multi-select and reads the monitors it offers, as `type:name`, in the order
     * the app lists them. The value is read instead of the label, because the label is the type badge and the name.
     */
    val offeredMonitors: List<String>
        get() {
            multiSelectField.locator(".ts-control").click()
            shownMonitorOptions.first().waitFor()
            val values = shownMonitorOptions.evaluateAll("options => options.map(option => option.dataset.value)")
            return (values as List<*>).map { it as String }
        }

    // Types [text] into the monitor multi-select, and waits until the dropdown shows what matches it
    fun searchMonitors(text: String) {
        multiSelectField.locator(".ts-control").click()
        multiSelectField.locator(".ts-control input").fill(text)
        val select = multiSelectField.locator("select").elementHandle()
        page.waitForFunction("select => !select.tomselect.refreshTimeout", select)
    }

    // The hint of the indicator that marks a field as a template over the meta values, or null if it isn't one. A
    // TomSelect points the label of its select to its own input.
    fun templateHint(inputId: String): String? =
        tooltipOf(
            modal.locator("label[for='$inputId'], label[for='$inputId-ts-control']")
                .locator("[data-testid='template-indicator']")
        )

    // The same, for the values of an editable map, e.g. the request headers, whose value column has the indicator
    fun keyValueTemplateHint(xModelName: String): String? =
        tooltipOf(modal.locator("[data-testid='key-value-table-$xModelName'] th [data-testid='template-indicator']"))

    // Bootstrap moves the title of an element to another attribute once its tooltip is set up
    private fun tooltipOf(locator: Locator): String? =
        if (locator.count() == 0) {
            null
        } else {
            locator.evaluate("el => el.getAttribute('data-bs-original-title') ?? el.getAttribute('title')") as String?
        }

    // The accordion of the meta values every monitor form has, whose id is prefixed with the type of the monitor
    private val metaValuesAccordionToggle: Locator
        get() = modal.locator("[data-testid^='accordion-toggle-'][data-testid$='-monitor-meta-values']")

    fun openMetaValues() {
        val toggleTestId = checkNotNull(metaValuesAccordionToggle.getAttribute("data-testid"))
        openAccordion(toggleTestId.removePrefix("accordion-toggle-"))
    }

    val newMetaValueKeyInput: Locator get() = modal.locator("[id$='-newMetaValueKey-input']")
    val newMetaValueValueInput: Locator get() = modal.locator("[id$='-newMetaValueValue-input']")
    val addMetaValueButton: Locator get() = modal.getByTestId("add-key-value-button-metaValues")
    val metaValueRows: Locator get() = modal.getByTestId("key-value-row-metaValues")

    fun setNewMetaValue(key: String, value: String) {
        openMetaValues()
        newMetaValueKeyInput.fill(key)
        newMetaValueValueInput.fill(value)
    }

    fun addMetaValue(key: String, value: String) {
        setNewMetaValue(key, value)
        addMetaValueButton.click()
    }

    fun metaValueRow(key: String): Locator = metaValueRows.filter(Locator.FilterOptions().setHasText(key))

    fun removeMetaValue(key: String) {
        openMetaValues()
        metaValueRow(key).getByTestId("remove-key-value-button-metaValues").click()
    }

    // The checkboxes of the integrations accordion, which stays collapsed (but rendered) until it is opened.
    val integrationCheckboxes: Locator get() = modal.getByTestId("integration-checkbox")

    val integrationCheckboxNames: List<String> get() = integrationCheckboxes.allTextContents().map { it.trim() }

    // The category field of the monitor forms. It's scoped by its own wrapper, because a form can carry more than
    // one TomSelect: the HTTP one also has the accepted status codes.
    protected val categoryField: Locator get() = modal.getByTestId("category-select")

    // The selected category, as the chip TomSelect renders for it.
    val selectedCategory: Locator get() = categoryField.locator(".ts-control .item")

    // The categories the field offers once its dropdown is open, in the order the app lists them.
    val offeredCategories: List<String> get() = openedDropdownOptionsOf(categoryField)

    // Picks [value] in the category field, creating it when no existing category matches. An empty [value] clears
    // the selection through the clear button of the widget.
    protected fun fillCategory(value: String) {
        if (value.isEmpty()) {
            categoryField.locator(".clear-button").click()
            return
        }
        typeAndCommit(categoryField, value)
    }

    /**
     * Types [value] into a TomSelect field and commits it with Enter, which takes the highlighted row: the matching
     * option, or the "add new" one when there is none. TomSelect only re-filters the dropdown after its refresh
     * throttle (300ms), so Enter is held back until that refresh has run and the highlighted row reflects [value]:
     * pressed earlier, it takes whichever row was highlighted before, and the refresh still pending after the commit
     * re-opens this dropdown later, taking the focus away from whichever field is being used by then.
     */
    protected fun typeAndCommit(field: Locator, value: String) {
        field.locator(".ts-control").click()
        val textbox = field.locator(".ts-control input")
        textbox.fill(value)
        page.waitForFunction("select => !select.tomselect.refreshTimeout", field.locator("select").elementHandle())
        field.locator(".ts-dropdown .active").filter(Locator.FilterOptions().setHasText(value)).waitFor()
        textbox.press("Enter")
    }

    // The proxy field of the HTTP and TCP monitor forms
    protected val proxyField: Locator get() = modal.getByTestId("proxy-select")

    // The picked proxy, as the chip TomSelect renders for it. There is none for a direct connection.
    val selectedProxy: Locator get() = proxyField.locator(".ts-control .item")

    // The select TomSelect hides, which still tells whether the field is disabled.
    val proxySelect: Locator get() = proxyField.locator("select")

    // Switches the monitor to a direct connection, through the clear button of the widget.
    protected fun clearProxyField() {
        proxyField.locator(".clear-button").click()
    }

    /**
     * Picks an existing option by clicking it, the way a person does. A field that takes no new values has no
     * "add new" row for a keypress to fall back on, and committing the typed text with Enter only works
     * while TomSelect happens to have the matching row highlighted.
     */
    protected fun pickFromDropdown(field: Locator, value: String) {
        val option = field.locator(".ts-dropdown .option")
            .filter(Locator.FilterOptions().setHasText(value))
            .first()
        // TomSelect focuses on a timer, so on a slow machine another field can take the focus back and close this one
        repeat(OPEN_ATTEMPTS) { attempt ->
            field.locator(".ts-control").click()
            try {
                option.click(Locator.ClickOptions().setTimeout(OPTION_TIMEOUT_MS))
                return
            } catch (ex: TimeoutError) {
                if (attempt == OPEN_ATTEMPTS - 1) throw ex
            }
        }
    }

    // Opens the modal's TomSelect dropdown and picks the option matching [optionText].
    fun selectOption(optionText: String) {
        multiSelectField.locator(".ts-control").click()
        multiSelectField.locator(".ts-dropdown .option")
            .filter(Locator.FilterOptions().setHasText(optionText))
            .first()
            .click()
    }

    // The category multi-select of the status page and maintenance window forms, which selects whole categories of
    // monitors in addition to the ones picked one by one.
    protected val categoriesField: Locator get() = modal.getByTestId("categories-select")

    // The selected categories, as the chips TomSelect renders for them.
    val selectedCategories: Locator get() = categoriesField.locator(".ts-control .item")

    // The categories the field offers once its dropdown is open, in the order the app lists them.
    val offeredSelectableCategories: List<String> get() = openedDropdownOptionsOf(categoriesField)

    /**
     * Opens the dropdown of a category field and reads the options it offers. The first option is awaited, because
     * the options are fetched from the internal endpoint when the modal opens: reading them right after the click
     * would race the response. `allTextContents()` does not auto-wait on its own.
     */
    private fun openedDropdownOptionsOf(field: Locator): List<String> {
        field.locator(".ts-control").click()
        val options = field.locator(".ts-dropdown .option")
        options.first().waitFor()
        return options.allTextContents().map { it.trim() }
    }

    // Adds [category] to the selection, creating it when no existing category matches.
    fun selectCategory(category: String) {
        typeAndCommit(categoriesField, category)
    }

    // Clears every selected category through the clear button of the widget.
    fun clearCategories() {
        categoriesField.locator(".clear-button").click()
    }

    private companion object {
        const val OPEN_ATTEMPTS = 3
        const val OPTION_TIMEOUT_MS = 5000.0
    }
}
