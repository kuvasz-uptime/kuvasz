package com.kuvaszuptime.kuvasz.ui.components

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.ui.*
import com.kuvaszuptime.kuvasz.ui.CSSClass.*
import com.kuvaszuptime.kuvasz.ui.icons.*
import com.kuvaszuptime.kuvasz.ui.utils.*
import kotlinx.html.*

// A page has a single delete modal, so it can have the same ID on every page
private const val DELETE_MODAL_ID = "delete-modal"

/**
 * The delete modal of a page, rendered once, and filled by the delete button that opens it, see [deleteModalOpener].
 * On a list page every row has such a button, and the modal is rendered outside the list: inside the list it would
 * also be inside its `.table-responsive`, which is a stacking context on iOS/iPadOS WebKit (because of its
 * `-webkit-overflow-scrolling: touch`), so the backdrop of the modal would cover the modal itself, swallowing every
 * tap. [api] is the name of the JS API object of the deleted entity, [onDeleted] is the JS function called once the
 * item is deleted, see the deleteModal Alpine.js component in kuvasz.js.
 */
private fun FlowContent.deleteModal(api: String, onDeleted: String) {
    div {
        id = DELETE_MODAL_ID
        tabIndex = "-1"
        classes(MODAL, MODAL_BLUR, ROUNDED, BG_SURFACE_BACKDROP)
        role = "dialog"
        xData("deleteModal($api, $onDeleted)")
        // Bootstrap passes the button that opens the modal as the related target of the event
        xOn("show-bs-modal.dot", "fillFrom(\$event.relatedTarget)")
        div {
            role = "document"
            classes(MODAL_DIALOG, MODAL_DIALOG_CENTERED, MODAL_SM)
            div {
                classes(MODAL_CONTENT)
                button {
                    type = ButtonType.button
                    classes(BTN_CLOSE)
                    modalCloser()
                    ariaLabel(Messages.close())
                }
                div {
                    classes(MODAL_STATUS, BG_DANGER)
                }
                div {
                    classes(MODAL_BODY, TEXT_CENTER, PY_4)
                    h3 {
                        xShow("!isDeleteDisabled")
                        +Messages.areYouSure()
                    }
                    div {
                        classes(TEXT_SECONDARY)
                        testId("delete-question")
                        xText("question")
                    }
                }
                div {
                    classes(MODAL_FOOTER)
                    div {
                        classes(W_100)
                        div {
                            classes(ROW)
                            div {
                                classes(CSSClass.COL)
                                modalCancelButton(extraClasses = setOf(W_100)) {
                                    testId("modal-dismiss-button")
                                }
                            }
                            div {
                                classes(CSSClass.COL)
                                xShow("!isDeleteDisabled")
                                button {
                                    type = ButtonType.button
                                    testId("delete-confirm-button")
                                    classes(BTN, BTN_DANGER, W_100)
                                    modalCloser()
                                    xOnClick("deleteItem()")
                                    icon(Icon.TRASH)
                                    +Messages.delete()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The [deleteModal] of a list page, which refreshes the list with the JS function named [refreshList]. */
internal fun FlowContent.listDeleteModal(api: String, refreshList: String) {
    deleteModal(api = api, onDeleted = refreshList)
}

/** The [deleteModal] of a details page, which leaves the page of the deleted item for the list at [listPath]. */
internal fun FlowContent.detailsDeleteModal(api: String, listPath: String) {
    deleteModal(api = api, onDeleted = "redirectTo('$listPath')")
}

/** Makes the button open the [deleteModal] of the page, filled with the given item. */
internal fun HTMLTag.deleteModalOpener(id: Long, question: String, isDeleteDisabled: Boolean = false) {
    modalOpener(DELETE_MODAL_ID)
    attributes["data-delete-id"] = id.toString()
    attributes["data-delete-question"] = question
    if (isDeleteDisabled) {
        attributes["data-delete-disabled"] = "true"
    }
}
