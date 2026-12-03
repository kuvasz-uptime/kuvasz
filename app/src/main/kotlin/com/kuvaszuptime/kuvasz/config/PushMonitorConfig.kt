package com.kuvaszuptime.kuvasz.config

import com.kuvaszuptime.kuvasz.models.dto.monitor.MonitorDefaults
import com.kuvaszuptime.kuvasz.models.dto.monitor.push.PushMonitorDefaults
import com.kuvaszuptime.kuvasz.models.monitor.push.PushMonitorCreator
import io.micronaut.context.annotation.EachProperty
import io.micronaut.core.annotation.Introspected
import io.micronaut.core.bind.annotation.Bindable

@EachProperty(PushMonitorConfig.CONFIG_PREFIX, list = true)
@Introspected
@Suppress("ComplexInterface")
interface PushMonitorConfig : PushMonitorCreator, MonitorConfig {

    companion object {
        const val CONFIG_PREFIX = "push-monitors"
    }

    override val name: String
    override val displayName: String?
    override val clientSecret: String
    override val heartbeatInterval: Long

    @get:Bindable(defaultValue = PushMonitorDefaults.GRACE_PERIOD_SECONDS.toString())
    override val gracePeriod: Long

    @get:Bindable(defaultValue = PushMonitorDefaults.MONITOR_ENABLED.toString())
    override val enabled: Boolean

    override val integrations: List<String>?

    @get:Bindable(defaultValue = PushMonitorDefaults.FAILURE_COUNT_THRESHOLD.toString())
    override val failureCountThreshold: Long

    override val category: String?

    @get:Bindable(defaultValue = MonitorDefaults.IGNORE_CONNECTIVITY_CHECK.toString())
    override val ignoreConnectivityCheck: Boolean

    override val metaValues: Map<String, String>?

    @get:Bindable(defaultValue = PushMonitorDefaults.HEARTBEAT_HISTORY_ENABLED.toString())
    override val heartbeatHistoryEnabled: Boolean
}
