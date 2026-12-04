package com.kuvaszuptime.kuvasz.ui.fragments.monitor

import com.kuvaszuptime.kuvasz.AppGlobals
import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDetailsDto
import com.kuvaszuptime.kuvasz.ui.components.*
import kotlinx.html.*

internal fun HTMLTag.monitorDeleteModalOpener(
    monitor: MonitorDetailsDto,
    editabilityState: AppGlobals.EditabilityState,
) {
    val isDeleteDisabled = monitor.statusPages.isNotEmpty() && editabilityState.areStatusPagesReadOnly()
    deleteModalOpener(
        id = monitor.id,
        question = if (isDeleteDisabled) {
            Messages.monitorCannotBeDeleted()
        } else {
            Messages.monitorDeleteQuestion(monitor.nameWithUniqueName)
        },
        isDeleteDisabled = isDeleteDisabled,
    )
}
