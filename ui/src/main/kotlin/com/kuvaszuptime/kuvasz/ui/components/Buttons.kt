package com.kuvaszuptime.kuvasz.ui.components

import com.iodesystems.htmx.Htmx.Companion.hx
import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.ui.*
import com.kuvaszuptime.kuvasz.ui.CSSClass.*
import com.kuvaszuptime.kuvasz.ui.icons.*
import com.kuvaszuptime.kuvasz.ui.utils.*
import kotlinx.html.*

internal fun FlowContent.compactIconButton(
    icon: Icon,
    classes: Set<CSSClass> = emptySet(),
    onClick: String? = null,
    content: HTMLTag.() -> Unit = {},
) {
    compactIconButton(classes = classes, onClick = onClick) {
        content()
        icon(icon)
    }
}

internal fun FlowContent.compactIconButton(
    classes: Set<CSSClass> = emptySet(),
    onClick: String? = null,
    content: HTMLTag.() -> Unit = {}
) {
    button {
        classes(setOf(BTN, BTN_ICON) + classes)
        onClick?.let { this.onClick = it }
        content()
    }
}

internal fun FlowContent.buttonWithIcon(
    icon: Icon,
    label: String,
    classes: Set<CSSClass> = emptySet(),
    content: HTMLTag.() -> Unit = {}
) {
    button {
        classes(classes + BTN)
        content()
        icon(icon)
        +label
    }
}

internal fun FlowContent.csvExportButton(id: String, href: String, outOfBand: Boolean) {
    a(href = href) {
        this.id = id
        classes(BTN)
        testId("csv-export-button")
        ariaLabel(Messages.exportCsv())
        if (outOfBand) hx { swapOob() }
        span {
            classes(FILE_ICON)
            attributes["data-type"] = "csv"
            attributes["aria-hidden"] = "true"
        }
        span {
            classes(D_NONE, D_MD_BLOCK, MS_2)
            +Messages.exportCsv()
        }
    }
}
