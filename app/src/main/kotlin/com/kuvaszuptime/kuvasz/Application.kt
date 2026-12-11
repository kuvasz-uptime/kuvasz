@file:Suppress("MaxLineLength")

package com.kuvaszuptime.kuvasz

import com.kuvaszuptime.kuvasz.models.handlers.webhook.GenericWebhookMessage
import com.kuvaszuptime.kuvasz.security.api.HeaderApiKeyReader
import com.kuvaszuptime.kuvasz.util.AppInfo
import io.micronaut.openapi.annotation.OpenAPIExtraSchema
import io.micronaut.runtime.Micronaut.build
import io.swagger.v3.oas.annotations.ExternalDocumentation
import io.swagger.v3.oas.annotations.OpenAPIDefinition
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType
import io.swagger.v3.oas.annotations.extensions.Extension
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty
import io.swagger.v3.oas.annotations.info.Contact
import io.swagger.v3.oas.annotations.info.Info
import io.swagger.v3.oas.annotations.info.License
import io.swagger.v3.oas.annotations.security.SecurityScheme
import io.swagger.v3.oas.annotations.security.SecuritySchemes
import io.swagger.v3.oas.annotations.tags.Tag

private const val DOCS_URL = "https://kuvasz-uptime.dev"

private const val API_DESCRIPTION =
    "Kuvasz Uptime is an open-source, self-hostable uptime monitoring and status page service. " +
        "This page describes its REST API.\n\n" +
        "## Authentication\n\n" +
        "Unless you turned authentication off, every request needs the API key of your instance, except these:\n\n" +
        "- `GET /api/v2/health`\n" +
        "- the push heartbeat endpoints (`/api/v2/push-monitors/heartbeats/{clientSecret}`): the client secret " +
        "of the monitor in their URL authenticates them, so your scripts and cron jobs don't need the API key\n" +
        "- `GET /api/v2/status-pages/{statusPageId}/details` of public status pages\n\n" +
        "Send the API key in one of these two ways:\n\n" +
        "- in the `X-API-KEY` header, e.g. `X-API-KEY: YourApiKey`\n" +
        "- as a Bearer token, e.g. `Authorization: Bearer YourApiKey`\n\n" +
        "The MCP server has an API key of its own, see the [MCP server]($DOCS_URL/features/mcp-server/) page.\n\n" +
        "## Pages\n\n" +
        "The lists of the `/api/v3` endpoints come page by page. Choose the page with `page` (the first one is 1) " +
        "and its size with `size`. Every response tells the total number of items and pages.\n\n" +
        "The lists of the `/api/v2` endpoints return everything at once. They are deprecated, " +
        "please use the `/api/v3` endpoints instead.\n\n" +
        "## Webhooks\n\n" +
        "The payload that a webhook integration sends by default is described in the **Webhooks** section. " +
        "You can replace it with your own template, see the [webhook docs]($DOCS_URL/management/integrations/#webhooks)."

@OpenAPIDefinition(
    info = Info(
        title = AppInfo.NAME,
        version = "latest",
        description = API_DESCRIPTION,
        contact = Contact(name = "Official Documentation", url = DOCS_URL),
        license = License(name = "AGPL-3.0", url = "https://github.com/kuvasz-uptime/kuvasz/blob/main/LICENSE"),
        extensions = [
            Extension(
                name = "x-logo",
                properties = [
                    ExtensionProperty(
                        name = "url",
                        value = "https://github.com/kuvasz-uptime/kuvasz/raw/main/docs/docs/images/kuvasz-banner-light.webp",
                    ),
                    ExtensionProperty(name = "altText", value = "Kuvasz Uptime"),
                ],
            ),
        ]
    ),
    externalDocs = ExternalDocumentation(description = "Kuvasz Uptime documentation", url = DOCS_URL),
    tags = [
        Tag(
            name = OpenApiTags.MONITORS,
            description = "Operations that cover the monitors of every type at once.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/management/managing-monitors/"),
        ),
        Tag(
            name = OpenApiTags.HTTP_MONITORS,
            description = "Monitors that send HTTP(S) requests to a URL and check the response. " +
                "They can check the SSL certificate of the site too.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/http-monitoring/"),
        ),
        Tag(
            name = OpenApiTags.PUSH_MONITORS,
            description = "Monitors that wait for your services, scripts or cron jobs to report in. " +
                "If a report (a heartbeat) doesn't arrive in time, the monitor goes down.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/push-monitoring/"),
        ),
        Tag(
            name = OpenApiTags.ICMP_MONITORS,
            description = "Monitors that ping a host.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/icmp-monitoring/"),
        ),
        Tag(
            name = OpenApiTags.TCP_MONITORS,
            description = "Monitors that check if a port of a host accepts TCP connections.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/tcp-monitoring/"),
        ),
        Tag(
            name = OpenApiTags.DNS_MONITORS,
            description = "Monitors that look up the DNS records of a domain and compare them with the expected values.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/dns-monitoring/"),
        ),
        Tag(
            name = OpenApiTags.DOCKER_MONITORS,
            description = "Monitors that check if a container is running on one of your Docker hosts.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/docker-monitoring/"),
        ),
        Tag(
            name = OpenApiTags.INCIDENTS,
            description = "The problems the monitors found, for example a site that went down, " +
                "or an SSL certificate that is about to expire. Notes can be added to them.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/incidents/"),
        ),
        Tag(
            name = OpenApiTags.INTEGRATIONS,
            description = "The channels that send the notifications, like email, Slack or webhooks. " +
                "They are set up in the configuration file, so the API can list and test them, but not change them.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/notifications/"),
        ),
        Tag(
            name = OpenApiTags.DOCKER_HOSTS,
            description = "The Docker hosts that the Docker monitors can use. " +
                "They are set up in the configuration file, so the API can only list them.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/management/docker-hosts/"),
        ),
        Tag(
            name = OpenApiTags.PROXIES,
            description = "The proxies that HTTP and TCP monitors can send their checks through. " +
                "They are set up in the configuration file, so the API can only list them.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/management/proxies/"),
        ),
        Tag(
            name = OpenApiTags.MAINTENANCE_WINDOWS,
            description = "Planned downtime. While a maintenance window is active, " +
                "the affected checks are paused and they don't send false alerts.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/maintenance-windows/"),
        ),
        Tag(
            name = OpenApiTags.STATUS_PAGES,
            description = "Pages that show the status of the chosen monitors to your users.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/features/status-pages/"),
        ),
        Tag(
            name = OpenApiTags.SETTINGS,
            description = "The current settings of your instance.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/setup/configuration/"),
        ),
        Tag(
            name = OpenApiTags.MANAGEMENT,
            description = "The health check and the Prometheus metrics of your instance.",
            externalDocs = ExternalDocumentation(url = "$DOCS_URL/management/metrics-exporters/"),
        ),
    ]
)
@SecuritySchemes(
    SecurityScheme(
        name = OpenApiSecuritySchemes.API_KEY,
        type = SecuritySchemeType.APIKEY,
        paramName = HeaderApiKeyReader.API_KEY_HEADER_NAME,
        `in` = SecuritySchemeIn.HEADER
    ),
    SecurityScheme(
        name = OpenApiSecuritySchemes.BEARER_AUTH,
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
    )
)
@OpenAPIExtraSchema(
    classes = [GenericWebhookMessage::class],
)
@Suppress("SpreadOperator")
object Application {
    @JvmStatic
    fun main(args: Array<String>) {
        build()
            .args(*args)
            .packages("com.kuvaszuptime.kuvasz")
            .banner(false)
            .start()
    }
}
