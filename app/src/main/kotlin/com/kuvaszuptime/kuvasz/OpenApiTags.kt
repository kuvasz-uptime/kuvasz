package com.kuvaszuptime.kuvasz

object OpenApiTags {
    const val HTTP_MONITORS = "HTTP monitors"
    const val ICMP_MONITORS = "ICMP monitors"
    const val TCP_MONITORS = "TCP monitors"
    const val DNS_MONITORS = "DNS monitors"
    const val DOCKER_HOSTS = "Docker hosts"
    const val DOCKER_MONITORS = "Docker monitors"
    const val INCIDENTS = "Incidents"
    const val INTEGRATIONS = "Integrations"
    const val MANAGEMENT = "Management"
    const val MAINTENANCE_WINDOWS = "Maintenance windows"
    const val MONITORS = "Monitors"
    const val PROXIES = "Proxies"
    const val PUSH_MONITORS = "Push monitors"
    const val SETTINGS = "Settings"
    const val STATUS_PAGES = "Status pages"
}

object OpenApiSecuritySchemes {
    const val API_KEY = "apiKey"
    const val BEARER_AUTH = "bearerAuth"
}
