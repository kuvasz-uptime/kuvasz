package com.kuvaszuptime.kuvasz.ui.pages

import com.kuvaszuptime.kuvasz.AppGlobals
import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.dto.docker.DockerHostAuthMethod
import com.kuvaszuptime.kuvasz.models.dto.docker.DockerHostDto
import com.kuvaszuptime.kuvasz.models.dto.proxy.ProxyDto
import com.kuvaszuptime.kuvasz.models.dto.settings.SettingsDto
import com.kuvaszuptime.kuvasz.models.settings.ConnectivityState
import com.kuvaszuptime.kuvasz.models.theme.ThemeOption
import com.kuvaszuptime.kuvasz.models.theme.ThemePrimary
import com.kuvaszuptime.kuvasz.ui.*
import com.kuvaszuptime.kuvasz.ui.CSSClass.*
import com.kuvaszuptime.kuvasz.ui.components.*
import com.kuvaszuptime.kuvasz.ui.fragments.maintenance.*
import com.kuvaszuptime.kuvasz.ui.fragments.monitor.*
import com.kuvaszuptime.kuvasz.ui.fragments.statuspage.*
import com.kuvaszuptime.kuvasz.ui.icons.*
import com.kuvaszuptime.kuvasz.ui.utils.*
import com.kuvaszuptime.kuvasz.util.timeAgo
import kotlinx.html.*

private const val MONITOR_IMPORT_MODAL_ID = "monitor-import-modal"
private const val STATUS_PAGE_IMPORT_MODAL_ID = "status-page-import-modal"
private const val MAINTENANCE_WINDOW_IMPORT_MODAL_ID = "maintenance-window-import-modal"
private const val OIDC_CALLBACK_URL_ID = "oidc-callback-url"
private const val OIDC_POST_LOGOUT_REDIRECT_URI_ID = "oidc-post-logout-redirect-uri"
private const val OIDC_WEB_ORIGIN_ID = "oidc-web-origin"
private const val OIDC_POST_LOGOUT_REDIRECT_PATH = "/auth/logout"
private const val OIDC_CALLBACK_PATH = "/oauth/callback/oidc"

fun renderSettings(
    globals: AppGlobals,
    settings: SettingsDto,
    dockerHosts: List<DockerHostDto>,
    proxies: List<ProxyDto>,
) =
    withLayout(
        globals,
        title = Messages.settings(),
        pageTitle = { settingsPageHeader(globals.editabilityState) }
    ) {
        div {
            classes(ROW)
            div {
                classes(COL_12)
                p {
                    classes(TEXT_SECONDARY)
                    unsafeText(Messages.settingsDisclaimer)
                }
            }
        }

        div {
            classes(ROW, ROW_CARDS)
            enableMasonry()
            // Appearance, which is a preference of the browser, unlike the rest of the settings
            settingsCard(
                title = Messages.appearanceSettings(),
                icon = Icon.PALETTE,
                id = "appearance-settings",
                description = Messages.appearanceSettingsDescription(),
            ) {
                div {
                    xData("appearanceSettings('${ThemePrimary.DEFAULT.value}')")
                    themeBasePicker(
                        ThemePickerBinding(
                            xModelName = "base",
                            radioValue = ThemeOption::value,
                            xOnChange = "setThemeOption('base', \$event.target.value)",
                        )
                    )
                    themePrimaryPicker(
                        ThemePickerBinding(
                            xModelName = "primary",
                            radioValue = ThemeOption::value,
                            xOnChange = "setThemeOption('primary', \$event.target.value)",
                        )
                    )
                }
            }
            // App settings
            settingsCard(
                title = Messages.applicationSettings(),
                icon = Icon.SETTINGS,
            ) {
                div {
                    classes(DIVIDE_Y)
                    settingsLabel(label = Messages.appVersion(), value = settings.app.version) {
                        // Showing the update icon if a new version is available
                        inlineVersionUpdateBadge(globals.versionInfo())
                    }
                    settingsToggle(label = Messages.updateChecks(), checked = settings.app.updateChecksEnabled)
                    settingsLabel(label = Messages.language(), value = settings.app.language)
                    settingsLabel(
                        label = Messages.eventDataRetention(),
                        value = Messages.xDays(settings.app.eventDataRetentionDays.toString())
                    )
                    settingsLabel(
                        label = Messages.metricsDataRetention(),
                        value = Messages.xDays(settings.app.latencyDataRetentionDays.toString())
                    )
                    settingsLabel(
                        label = Messages.httpCheckTimeout(),
                        value = Messages.xSeconds(settings.app.httpCheckTimeoutSeconds.toString())
                    )
                    settingsLabel(
                        label = Messages.httpCheckMaxRedirects(),
                        value = settings.app.httpCheckMaxRedirects.toString()
                    )
                    settingsToggle(label = Messages.eventLogging(), checked = settings.app.eventLoggingEnabled)
                }
            }
            // Editability
            settingsCard(
                title = Messages.editabilitySettings(),
                icon = Icon.EDIT,
            ) {
                div {
                    classes(DIVIDE_Y)
                    settingsToggle(
                        label = Messages.httpMonitorsReadOnlyMode(),
                        checked = settings.app.editabilityState.areHttpMonitorsReadOnly
                    )
                    settingsToggle(
                        label = Messages.pushMonitorsReadOnlyMode(),
                        checked = settings.app.editabilityState.arePushMonitorsReadOnly
                    )
                    settingsToggle(
                        label = Messages.icmpMonitorsReadOnlyMode(),
                        checked = settings.app.editabilityState.areIcmpMonitorsReadOnly
                    )
                    settingsToggle(
                        label = Messages.tcpMonitorsReadOnlyMode(),
                        checked = settings.app.editabilityState.areTcpMonitorsReadOnly
                    )
                    settingsToggle(
                        label = Messages.dnsMonitorsReadOnlyMode(),
                        checked = settings.app.editabilityState.areDnsMonitorsReadOnly
                    )
                    settingsToggle(
                        label = Messages.dockerMonitorsReadOnlyMode(),
                        checked = settings.app.editabilityState.areDockerMonitorsReadOnly
                    )
                    settingsToggle(
                        label = Messages.statusPagesReadOnlyMode(),
                        checked = settings.app.editabilityState.areStatusPagesReadOnly
                    )
                    settingsToggle(
                        label = Messages.maintenanceWindowsReadOnlyMode(),
                        checked = settings.app.editabilityState.areMaintenanceWindowsReadOnly
                    )
                }
            }
            // Authentication settings
            settingsCard(
                title = Messages.authenticationSettings(),
                icon = Icon.LOCK_CLOSED,
            ) {
                div {
                    classes(DIVIDE_Y)
                    settingsToggle(label = Messages.authentication(), checked = settings.authentication.enabled)
                    settingsLabel(
                        label = Messages.authenticationMaxAge(),
                        value = Messages.xSeconds(settings.authentication.accessTokenMaxAge.toString())
                    )
                    settingsToggle(
                        label = Messages.apiKeyAuthentication(),
                        checked = globals.isApiKeyAuthEnabled,
                    )
                    settingsToggle(
                        label = Messages.failedAuthenticationLogging(),
                        checked = settings.authentication.failedAttemptLoggingEnabled,
                    )
                    // OIDC provider, shown only when OIDC authentication is enabled
                    settings.authentication.oidc?.let { oidc ->
                        div {
                            div {
                                classes(FORM_LABEL)
                                icon(Icon.LOCK_COG)
                                span {
                                    classes(MS_2)
                                    +Messages.oidcProvider()
                                }
                            }
                            div {
                                classes(MT_3)
                                multiSettingsLabel(label = Messages.oidcIssuer(), value = oidc.issuer)
                                multiSettingsLabel(label = Messages.oidcClientId(), value = oidc.clientId)
                            }
                        }
                    }
                    // Details needed to set up the OIDC provider on its side
                    div {
                        div {
                            classes(FORM_LABEL)
                            icon(Icon.INFO_CIRCLE)
                            span {
                                classes(MS_2)
                                +Messages.oidcProviderSetup()
                            }
                        }
                        div {
                            classes(MT_3)
                            p {
                                classes(TEXT_SECONDARY)
                                +Messages.oidcSetupHint()
                            }
                            oidcSetupUrl(
                                label = Messages.oidcCallbackUrl(),
                                elementId = OIDC_CALLBACK_URL_ID,
                                path = OIDC_CALLBACK_PATH,
                            )
                            oidcSetupUrl(
                                label = Messages.oidcPostLogoutRedirectUri(),
                                elementId = OIDC_POST_LOGOUT_REDIRECT_URI_ID,
                                path = OIDC_POST_LOGOUT_REDIRECT_PATH,
                            )
                            oidcSetupUrl(
                                label = Messages.oidcWebOrigins(),
                                elementId = OIDC_WEB_ORIGIN_ID,
                                path = "",
                            )
                        }
                    }
                }
            }
            // Integration settings
            settingsCard(
                title = Messages.smtpSettings(),
                icon = Icon.ENVELOPE,
            ) {
                div {
                    classes(DIVIDE_Y)
                    // SMTP settings
                    div {
                        div {
                            classes(MT_3)
                            settings.smtp?.let { smtpConfig ->
                                multiSettingsLabel(
                                    label = Messages.smtpHost(),
                                    value = smtpConfig.host
                                )
                                multiSettingsLabel(
                                    label = Messages.smtpPort(),
                                    value = smtpConfig.port.toString()
                                )
                                multiSettingsLabel(
                                    label = Messages.smtpTransportStrategy(),
                                    value = smtpConfig.transportStrategy
                                )
                            } ?: span {
                                classes(TEXT_SECONDARY)
                                +Messages.notConfigured()
                            }
                        }
                    }
                }
            }
            // MCP server settings
            settingsCard(
                title = Messages.mcpServerSettings(),
                icon = Icon.AI,
            ) {
                div {
                    classes(DIVIDE_Y)
                    settingsToggle(label = Messages.enabled(), checked = settings.mcpServer.enabled)
                    settingsToggle(label = Messages.mcpReadOnlyMode(), checked = settings.mcpServer.readOnly)
                }
            }
            // Connectivity check
            settingsCard(
                title = Messages.connectivityCheckSettings(),
                icon = Icon.NETWORK,
                id = "connectivity-check-settings",
            ) {
                div {
                    classes(DIVIDE_Y)
                    testId("connectivity-check-settings")
                    val connectivityCheck = settings.connectivityCheck
                    // Its absence is what "disabled" means, so there is nothing else to show then
                    settingsToggle(label = Messages.enabled(), checked = connectivityCheck != null)
                    connectivityCheck?.let { config ->
                        settingsLabel(
                            label = Messages.connectivityCheckState(),
                            value = config.state.label(),
                        )
                        settingsLabel(
                            label = Messages.connectivityCheckTargets(),
                            value = config.targets.joinToString(", "),
                        )
                        settingsLabel(
                            label = Messages.connectivityCheckInterval(),
                            value = Messages.xSeconds(config.intervalSeconds.toString()),
                        )
                        settingsLabel(
                            label = Messages.connectivityCheckTimeout(),
                            value = Messages.xSeconds(config.timeoutSeconds.toString()),
                        )
                        config.lastCheckedAt?.let { lastCheckedAt ->
                            settingsLabel(
                                label = Messages.connectivityCheckLastCheckedAt(),
                                value = lastCheckedAt.timeAgo(),
                            )
                        }
                        config.downSince?.let {
                            settingsLabel(label = Messages.connectivityCheckDownSince(), value = it.timeAgo())
                        }
                        config.lastError?.let {
                            settingsLabel(label = Messages.connectivityCheckLastError(), value = it)
                        }
                    }
                }
            }
            // Docker hosts
            settingsCard(
                title = Messages.dockerHostsSettings(),
                icon = Icon.BRAND_DOCKER,
            ) {
                div {
                    classes(DIVIDE_Y)
                    testId("docker-hosts-settings")
                    if (dockerHosts.isEmpty()) {
                        span {
                            classes(TEXT_SECONDARY)
                            +Messages.notConfigured()
                        }
                    }
                    dockerHosts.forEach { dockerHostSettingsRow(it) }
                }
            }
            // Proxies
            settingsCard(
                title = Messages.proxiesSettings(),
                icon = Icon.ROUTE_SQUARE,
            ) {
                div {
                    classes(DIVIDE_Y)
                    testId("proxies-settings")
                    if (proxies.isEmpty()) {
                        span {
                            classes(TEXT_SECONDARY)
                            +Messages.notConfigured()
                        }
                    }
                    proxies.forEach { proxySettingsRow(it) }
                }
            }
            // Exporter settings
            settingsCard(
                title = Messages.exporterSettings(),
                icon = Icon.PACKAGE_EXPORT,
            ) {
                div {
                    classes(DIVIDE_Y)
                    // Global
                    settingsToggle(label = Messages.enabled(), checked = settings.metricsExport.exportEnabled)
                    // Separate meters export settings
                    div {
                        div {
                            classes(FORM_LABEL)
                            icon(Icon.CLIPBOARD_DATA)
                            span {
                                classes(MS_2)
                                +Messages.meters()
                            }
                        }
                        div {
                            classes(MT_3)
                            settings.metricsExport.meters.let { metersConfig ->
                                div {
                                    classes(MT_3)
                                    multiSettingsToggle(
                                        label = Messages.httpUptimeStatus(),
                                        checked = metersConfig.httpUptimeStatus,
                                    )
                                    multiSettingsToggle(
                                        label = Messages.httpLatestLatency(),
                                        checked = metersConfig.httpLatestLatency,
                                    )
                                    multiSettingsToggle(label = Messages.sslStatus(), checked = metersConfig.sslStatus)
                                    multiSettingsToggle(label = Messages.sslExpiry(), checked = metersConfig.sslExpiry)
                                    multiSettingsToggle(
                                        label = Messages.pushUptimeStatus(),
                                        checked = metersConfig.pushUptimeStatus
                                    )
                                    multiSettingsToggle(
                                        label = Messages.icmpUptimeStatus(),
                                        checked = metersConfig.icmpUptimeStatus
                                    )
                                    multiSettingsToggle(
                                        label = Messages.icmpLatestLatency(),
                                        checked = metersConfig.icmpLatestLatency
                                    )
                                    multiSettingsToggle(
                                        label = Messages.icmpLatestPacketLoss(),
                                        checked = metersConfig.icmpLatestPacketLoss
                                    )
                                    multiSettingsToggle(
                                        label = Messages.tcpUptimeStatus(),
                                        checked = metersConfig.tcpUptimeStatus
                                    )
                                    multiSettingsToggle(
                                        label = Messages.tcpLatestLatency(),
                                        checked = metersConfig.tcpLatestLatency
                                    )
                                    multiSettingsToggle(
                                        label = Messages.dnsUptimeStatus(),
                                        checked = metersConfig.dnsUptimeStatus
                                    )
                                    multiSettingsToggle(
                                        label = Messages.dnsLatestLatency(),
                                        checked = metersConfig.dnsLatestLatency
                                    )
                                    multiSettingsToggle(
                                        label = Messages.dockerUptimeStatus(),
                                        checked = metersConfig.dockerUptimeStatus
                                    )
                                    multiSettingsToggle(
                                        label = Messages.dockerLatestLatency(),
                                        checked = metersConfig.dockerLatestLatency
                                    )
                                    multiSettingsToggle(
                                        label = Messages.dockerLatestCpuUsage(),
                                        checked = metersConfig.dockerLatestCpuUsage
                                    )
                                    multiSettingsToggle(
                                        label = Messages.dockerLatestMemoryUsage(),
                                        checked = metersConfig.dockerLatestMemoryUsage
                                    )
                                    multiSettingsToggle(
                                        label = Messages.dockerLatestRestartCount(),
                                        checked = metersConfig.dockerLatestRestartCount
                                    )
                                }
                            }
                        }
                    }
                    // Prometheus
                    div {
                        div {
                            classes(FORM_LABEL)
                            icon(Icon.PACKAGE_EXPORT)
                            span {
                                classes(MS_2)
                                +"Prometheus"
                            }
                        }
                        div {
                            classes(MT_3)
                            settings.metricsExport.exporters.prometheus.let { prometheusConfig ->
                                div {
                                    classes(MT_3)
                                    multiSettingsToggle(
                                        label = Messages.enabled(),
                                        checked = prometheusConfig.enabled,
                                    )
                                    multiSettingsToggle(
                                        label = Messages.prometheusDescriptions(),
                                        checked = prometheusConfig.descriptions,
                                    )
                                }
                            }
                        }
                    }
                    // OpenTelemetry
                    div {
                        div {
                            classes(FORM_LABEL)
                            icon(Icon.PACKAGE_EXPORT)
                            span {
                                classes(MS_2)
                                +"OpenTelemetry"
                            }
                        }
                        div {
                            classes(MT_3)
                            settings.metricsExport.exporters.openTelemetry.let { otlpConfig ->
                                div {
                                    classes(MT_3)
                                    multiSettingsToggle(
                                        label = Messages.enabled(),
                                        checked = otlpConfig.enabled,
                                    )
                                    multiSettingsLabel(
                                        label = Messages.otlpUrl(),
                                        value = otlpConfig.url,
                                    )
                                    multiSettingsLabel(
                                        label = Messages.otlpStep(),
                                        value = otlpConfig.step,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!globals.editabilityState.areAllMonitorsReadOnly()) {
            monitorImportModal(
                MONITOR_IMPORT_MODAL_ID,
                labelsJson = mapOf(
                    "previewButton" to Messages.monitorImportPreviewButton(),
                    "importButton" to Messages.monitorImportImportButton(),
                    "fileRequired" to Messages.monitorImportFileRequired(),
                    "importFailed" to Messages.monitorImportFailed(),
                    "perTypeLabel" to Messages.monitorImportResultPerType(),
                    "typeHttpLabel" to Messages.monitorImportResultTypeHttp(),
                    "typePushLabel" to Messages.monitorImportResultTypePush(),
                    "typeIcmpLabel" to Messages.monitorImportResultTypeIcmp(),
                    "typeTcpLabel" to Messages.monitorImportResultTypeTcp(),
                    "typeDockerLabel" to Messages.monitorImportResultTypeDocker(),
                    "typeDnsLabel" to Messages.monitorImportResultTypeDns(),
                    "countReceivedLabel" to Messages.monitorImportResultCountReceived(),
                    "countImportedLabel" to Messages.monitorImportResultCountImported(),
                    "countDeletedLabel" to Messages.monitorImportResultCountDeleted(),
                ).asJsonString()
            )
        }

        if (!globals.editabilityState.areStatusPagesReadOnly()) {
            statusPageImportModal(
                STATUS_PAGE_IMPORT_MODAL_ID,
                labelsJson = mapOf(
                    "previewButton" to Messages.statusPageImportPreviewButton(),
                    "importButton" to Messages.statusPageImportImportButton(),
                    "fileRequired" to Messages.statusPageImportFileRequired(),
                    "importFailed" to Messages.statusPageImportFailed(),
                    "countReceivedLabel" to Messages.statusPageImportResultCountReceived(),
                    "countImportedLabel" to Messages.statusPageImportResultCountImported(),
                    "countDeletedLabel" to Messages.statusPageImportResultCountDeleted(),
                ).asJsonString()
            )
        }

        if (!globals.editabilityState.areMaintenanceWindowsReadOnly()) {
            maintenanceWindowImportModal(
                MAINTENANCE_WINDOW_IMPORT_MODAL_ID,
                labelsJson = mapOf(
                    "previewButton" to Messages.maintenanceWindowImportPreviewButton(),
                    "importButton" to Messages.maintenanceWindowImportImportButton(),
                    "fileRequired" to Messages.maintenanceWindowImportFileRequired(),
                    "importFailed" to Messages.maintenanceWindowImportFailed(),
                    "countReceivedLabel" to Messages.maintenanceWindowImportResultCountReceived(),
                    "countImportedLabel" to Messages.maintenanceWindowImportResultCountImported(),
                    "countDeletedLabel" to Messages.maintenanceWindowImportResultCountDeleted(),
                ).asJsonString()
            )
        }
    }

/*
* The externally visible host is not reliably known on the server, so the
* absolute URLs are assembled on the client side
*/
private fun FlowContent.oidcSetupUrl(
    label: String,
    elementId: String,
    path: String,
) {
    div {
        classes(FORM_LABEL, MT_3)
        +label
    }
    code {
        id = elementId
        +path
    }
    script {
        unsafe {
            +("document.getElementById('$elementId').textContent = window.location.origin + '$path';")
        }
    }
}

private fun FlowContent.settingsCard(
    title: String,
    icon: Icon,
    id: String? = null,
    description: String? = null,
    content: FlowContent.() -> Unit,
) {
    div {
        id?.let { this.id = id }
        classes(COL_12, COL_MD_6)
        div {
            classes(CARD)
            div {
                classes(CARD_STAMP)
                div {
                    classes(CARD_STAMP_ICON)
                    icon(icon)
                }
            }
            div {
                classes(CARD_BODY)
                div {
                    classes(CARD_TITLE, D_FLEX, ALIGN_ITEMS_CENTER)
                    +title
                    description?.let { tooltipText ->
                        span {
                            classes(MS_2, D_FLEX)
                            tooltip(title = tooltipText, location = TooltipLocation.RIGHT)
                            icon(Icon.INFO_CIRCLE)
                        }
                    }
                }
                content()
            }
        }
    }
}

private fun FlowContent.settingsToggle(
    label: String,
    checked: Boolean,
    multi: Boolean = false,
) {
    div {
        label {
            val effectiveClasses = mutableSetOf(ROW).addIf(multi, MB_2)
            classes(effectiveClasses)
            span {
                classes(CSSClass.COL)
                +label
            }
            span {
                classes(COL_AUTO)
                label {
                    classes(FORM_CHECK, FORM_CHECK_SINGLE, FORM_SWITCH)
                    input {
                        classes(FORM_CHECK_INPUT)
                        type = InputType.checkBox
                        this.checked = checked
                        disabled = true
                    }
                }
            }
        }
    }
}

private fun FlowContent.settingsLabel(
    label: String,
    value: String,
    multi: Boolean = false,
    extraContent: (SPAN.() -> Unit)? = null,
) {
    div {
        label {
            val effectiveClasses = mutableSetOf(ROW).addIf(multi, MB_2)
            classes(effectiveClasses)
            span {
                classes(CSSClass.COL)
                +label
            }
            span {
                classes(COL_AUTO)
                +value
                extraContent?.let { it() }
            }
        }
    }
}

private fun FlowContent.multiSettingsToggle(label: String, checked: Boolean) =
    settingsToggle(label, checked, multi = true)

private fun FlowContent.multiSettingsLabel(label: String, value: String) =
    settingsLabel(label, value, multi = true)

private fun HtmlBlockTag.settingsPageHeader(editabilityState: AppGlobals.EditabilityState) {
    div {
        classes(CONTAINER_XL)
        div {
            classes(ROW, G_2, ALIGN_ITEMS_CENTER)
            div {
                classes(CSSClass.COL)
                div {
                    classes(ROW, ALIGN_ITEMS_CENTER)
                    div {
                        classes(CSSClass.COL)
                        div {
                            classes(PAGE_PRETITLE)
                            +Messages.overview()
                        }
                        h2 {
                            classes(PAGE_TITLE)
                            +Messages.settings()
                        }
                    }
                    div {
                        classes(COL_AUTO, MS_AUTO)
                        div {
                            classes(BTN_LIST)
                            div {
                                classes(DROPDOWN)
                                a(href = "#") {
                                    classes(BTN, DROPDOWN_TOGGLE)
                                    dropdownToggler()
                                    icon(Icon.FLOPPY)
                                    +Messages.backupAndRestore()
                                }
                                div {
                                    classes(DROPDOWN_MENU)
                                    exportDropdownItem(
                                        href = "/api/v2/monitors/export/yaml",
                                        label = Messages.downloadMonitorBackup(),
                                        testId = "export-monitors-item",
                                    )
                                    importDropdownItem(
                                        readOnly = editabilityState.areAllMonitorsReadOnly(),
                                        modalId = MONITOR_IMPORT_MODAL_ID,
                                        label = Messages.importMonitorBackup(),
                                        testId = "import-monitors-item",
                                    )
                                    div { classes(DROPDOWN_DIVIDER) }
                                    exportDropdownItem(
                                        href = "/api/v2/status-pages/export/yaml",
                                        label = Messages.downloadStatusPageBackup(),
                                        testId = "export-status-pages-item",
                                    )
                                    importDropdownItem(
                                        readOnly = editabilityState.areStatusPagesReadOnly(),
                                        modalId = STATUS_PAGE_IMPORT_MODAL_ID,
                                        label = Messages.importStatusPageBackup(),
                                        testId = "import-status-pages-item",
                                    )
                                    div { classes(DROPDOWN_DIVIDER) }
                                    exportDropdownItem(
                                        href = "/api/v2/maintenance-windows/export/yaml",
                                        label = Messages.downloadMaintenanceWindowBackup(),
                                        testId = "export-maintenance-windows-item",
                                    )
                                    importDropdownItem(
                                        readOnly = editabilityState.areMaintenanceWindowsReadOnly(),
                                        modalId = MAINTENANCE_WINDOW_IMPORT_MODAL_ID,
                                        label = Messages.importMaintenanceWindowBackup(),
                                        testId = "import-maintenance-windows-item",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun FlowContent.exportDropdownItem(href: String, label: String, testId: String) {
    a(href = href) {
        classes(DROPDOWN_ITEM)
        attributes["download"] = "true"
        testId(testId)
        icon(Icon.DOWNLOAD)
        +label
    }
}

private fun FlowContent.importDropdownItem(
    readOnly: Boolean,
    modalId: String,
    label: String,
    testId: String,
) {
    a(href = "#") {
        testId(testId)
        if (readOnly) {
            attributes["aria-disabled"] = "true"
        } else {
            modalOpener(modalId)
        }
        classes(mutableSetOf(DROPDOWN_ITEM).addIf(readOnly, DISABLED))
        icon(Icon.UPLOAD)
        +label
        if (readOnly) {
            readOnlyBadge()
        }
    }
}


private fun FlowContent.dockerHostSettingsRow(host: DockerHostDto) {
    div {
        testId("docker-host-settings-row")
        settingsLabel(label = host.name, value = host.authMethod.label(), multi = true) {
            span {
                classes(BADGE, MS_2)
                testId("docker-host-api-version")
                host.apiVersion?.let { +Messages.dockerHostApiVersion(it) } ?: run {
                    tooltip(Messages.dockerHostApiVersionUnknownTooltip())
                    +Messages.dockerHostApiVersionUnknown()
                }
            }
        }
    }
}

private fun FlowContent.proxySettingsRow(proxy: ProxyDto) {
    div {
        testId("proxy-settings-row")
        settingsLabel(label = proxy.name, value = "${proxy.host}:${proxy.port}", multi = true) {
            span {
                classes(BADGE, MS_2)
                testId("proxy-type")
                +proxy.type.name
            }
            if (proxy.authenticated) {
                span {
                    classes(BADGE, MS_2)
                    testId("proxy-authenticated")
                    +Messages.proxyAuthenticated()
                }
            }
        }
    }
}

private fun DockerHostAuthMethod.label(): String = when (this) {
    DockerHostAuthMethod.UNIX_SOCKET -> Messages.dockerHostAuthUnixSocket()
    DockerHostAuthMethod.NONE -> Messages.dockerHostAuthNone()
    DockerHostAuthMethod.TLS -> Messages.dockerHostAuthTls()
    DockerHostAuthMethod.MUTUAL_TLS -> Messages.dockerHostAuthMutualTls()
}

private fun ConnectivityState.label(): String = when (this) {
    ConnectivityState.UP -> Messages.connectivityStateUp()
    ConnectivityState.DOWN -> Messages.connectivityStateDown()
    ConnectivityState.UNKNOWN -> Messages.connectivityStateUnknown()
}
