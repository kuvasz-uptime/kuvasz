package com.kuvaszuptime.kuvasz.models.dto.monitor

object MonitorDocs {
    const val ID = "Unique identifier of the monitor"
    const val NAME = "Unique name for the monitor, e.g., 'My Server Monitor'"
    const val DISPLAY_NAME =
        "Optional name of the monitor that is shown instead of its unique name, e.g. on the status pages and in " +
            "the notifications. Unlike the name, it doesn't have to be unique, and it can be changed without " +
            "losing anything, even if the monitor is managed through the YAML config"
    const val UPTIME_CHECK_INTERVAL = "The interval in seconds at which the monitor will be checked"
    const val FAILURE_COUNT_THRESHOLD = "The threshold for consecutive failures before the monitor is marked as DOWN"
    const val ENABLED = "Whether the monitor is enabled. If false, the monitor will not perform checks."
    const val INTEGRATIONS =
        "List of integrations explicitly assigned to the monitor, e.g. \"email:my-email-notification\""
    const val EFFECTIVE_INTEGRATIONS =
        "List of integrations that are effective for the monitor, including global integrations"
    const val CREATED_AT = "The creation timestamp of the monitor"
    const val UPDATED_AT = "The last updated timestamp of the monitor"
    const val UPTIME_STATUS =
        "The current uptime status of the monitor. If it's null, no check has completed yet."
    const val UPTIME_STATUS_STARTED_AT = "The timestamp when the uptime status was last changed"
    const val LAST_UPTIME_CHECK = "The timestamp when the last uptime check was performed"
    const val NEXT_UPTIME_CHECK = "The timestamp when the next uptime check is scheduled"
    const val UPTIME_ERROR = "The error message if the last uptime check failed"
    const val STATUS_PAGES = "List of slugs of the status pages the monitor is explicitly assigned to"
    const val MAINTENANCE_WINDOWS =
        "List of enabled maintenance windows affecting the monitor, including their current activity status"
    const val UNDER_MAINTENANCE =
        "Whether the monitor is currently affected by an active maintenance window"
    const val CATEGORY =
        "Optional, free-form category of the monitor (e.g. a product or service name), used to group monitors " +
            "on the status pages"
    const val CATEGORY_FILTER =
        "Narrows the result to one monitor category. An empty value selects the monitors that have no category at " +
            "all, omitting the parameter selects every monitor."
    const val IGNORE_CONNECTIVITY_CHECK =
        "Whether the monitor should keep being checked even when Kuvasz believes that it has no outbound " +
            "connectivity. Useful for monitors that target the local network, since those don't depend on it at all."
    const val META_VALUES =
        "Arbitrary key-value pairs of the monitor, e.g. an environment or a customer identifier. They can be " +
            "used in the target of the monitor (e.g. `https://{{ metaValues.host }}/health`) and in the templates of " +
            "the webhook integrations. Keys must start with a letter or an underscore and contain only letters, " +
            "digits and underscores. Don't store secrets in them, because they are visible to everyone who can read " +
            "the monitor"
    const val RESOLVED_HOST =
        "The host with the meta values of the monitor filled in, or null if it can't be rendered"
}
