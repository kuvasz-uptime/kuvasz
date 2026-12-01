package com.kuvaszuptime.kuvasz.models.dto.monitor.push

import com.kuvaszuptime.kuvasz.jooq.enums.PushHeartbeatType
import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema
import java.time.OffsetDateTime

@Introspected
data class PushHeartbeatDto(
    @param:Schema(description = PushMonitorDocs.HEARTBEAT_ID, required = true)
    val id: Long,
    @param:Schema(description = PushMonitorDocs.HEARTBEAT_TYPE, required = true)
    val type: PushHeartbeatType,
    @param:Schema(description = PushMonitorDocs.HEARTBEAT_ERROR, required = true, nullable = true)
    val error: String?,
    @param:Schema(description = PushMonitorDocs.HEARTBEAT_CREATED_AT, required = true)
    val createdAt: OffsetDateTime,
)
