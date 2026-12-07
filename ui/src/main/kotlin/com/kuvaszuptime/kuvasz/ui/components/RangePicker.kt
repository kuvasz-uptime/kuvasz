package com.kuvaszuptime.kuvasz.ui.components

import com.kuvaszuptime.kuvasz.ui.*
import com.kuvaszuptime.kuvasz.ui.CSSClass.*
import com.kuvaszuptime.kuvasz.ui.icons.*
import com.kuvaszuptime.kuvasz.ui.utils.*
import kotlinx.html.*

/**
 * A picker of one end of a custom range. It's a nested Alpine.js component of the one that holds the draft of the
 * range, see `rangePicker` and `rangeDraft` in kuvasz.js.
 */
internal fun FlowContent.rangePicker(
    end: RangeEnd,
    inputId: String,
    cssClasses: Set<CSSClass> = emptySet(),
    style: String? = null,
) {
    div {
        classes(setOf(INPUT_GROUP, FLEX_NOWRAP) + cssClasses)
        style?.let { this.style = it }
        xData("rangePicker('${end.param}')")
        label {
            classes(INPUT_GROUP_TEXT)
            htmlFor = inputId
            icon(end.icon)
        }
        input(type = InputType.text) {
            classes(FORM_CONTROL)
            id = inputId
            name = inputId
            testId(inputId)
            placeholder = "YYYY-MM-DD HH:mm"
            ariaLabel(end.label)
            autoComplete = "off"
            dataBsToggle("datepicker")
            xInit("initRangePicker(\$el)")
            xBindValue("formatDateTimeValue(pickedDate, pickedTime)")
            xBindClass("{'is-invalid': rangeErrors.${end.param} || rangeErrors.range}")
            xOnChange("onDateTimeTyped(\$event.target.value)")
        }
    }
}
