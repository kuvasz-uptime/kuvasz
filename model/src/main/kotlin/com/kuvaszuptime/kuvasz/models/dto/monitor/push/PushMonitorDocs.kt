package com.kuvaszuptime.kuvasz.models.dto.monitor.push

object PushMonitorDocs {
    const val HEARTBEAT_INTERVAL = "The interval in seconds at which the monitor expects to receive heartbeats"
    const val GRACE_PERIOD = "The grace period in seconds after the heartbeat interval during which a missed " +
        "heartbeat will not mark the monitor as DOWN"
    const val CLIENT_SECRET = "The unique client secret used to identify & authenticate heartbeats"
    const val LAST_HEARTBEAT = "The timestamp of the last successful heartbeat"
    const val NEXT_EXPECTED_HEARTBEAT = "The timestamp until which the next heartbeat is expected"
    const val MONITORS_405_REASON =
        "Push monitors are in read-only mode, because they are loaded from a YAML config file"
    const val HEARTBEAT_HISTORY_ENABLED = "Whether every received heartbeat and failure signal, and every missed " +
        "heartbeat is stored in the heartbeat history of the monitor"
    const val HEARTBEAT_ID = "The unique identifier of the recorded heartbeat"
    const val HEARTBEAT_TYPE = "HEARTBEAT for a received heartbeat, FAILURE for a received failure signal, " +
        "MISSED for a heartbeat interval in which nothing was received, PAUSED for the monitor being disabled, and " +
        "RESUMED for it being enabled again, as nothing else is recorded while it's disabled"
    const val HEARTBEAT_ERROR = "The error of a FAILURE, null otherwise"
    const val HEARTBEAT_CREATED_AT = "When the heartbeat or the failure was received, when the missed heartbeat " +
        "was detected, or when the monitor was disabled or enabled again"
    const val EXPLICIT_FAILURE_MESSAGE = "The optional, explicit error that is signaled manually for a push monitor"
}
