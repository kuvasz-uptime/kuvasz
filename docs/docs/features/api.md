---
title: REST API
description: "Manage your monitors and read their status with the REST API of Kuvasz: authentication, API documentation and an example request."
tags:
  - API
---

_Kuvasz_ provides a fully-fledged REST API to **manage your monitors, check their status, and more**. The API is designed to be easy to use and flexible, allowing you to integrate it into your existing systems or build your own UI on top of it.

## Authentication

Unless you [completely disabled authentication](../setup/configuration.md#authentication), you need to authenticate every API call using your pre-configured API key. There are two exceptions: the health check endpoint (`GET /api/v2/health`), and the endpoints that receive the [heartbeats and failures of the push monitors](../management/push-monitors.md), which use the client secret of the monitor.

!!! info "API key usage"

    The API key should be passed in either in the **`X-API-KEY`** header of every request, or as a standard **Bearer token** in the `Authorization` header (e.g. `Authorization: Bearer YourSecureApiKey`).

    **The _Bearer_ token authentication is available from version 2.1.0 onwards.**

## API versions

The API has two versions, and you can use **both of them at the same time**, with the same API key:

| Version   | What it's for                                                                                                                                                                |
|-----------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `/api/v3` | The **lists**: monitors, their uptime and SSL events, incidents, status pages and maintenance windows, the heartbeats of a push monitor, and the CSV export of the incidents |
| `/api/v2` | **Everything else**: e.g. reading, creating, changing or deleting one monitor, the statistics, the integrations, the settings, and the YAML backups                          |

The lists of `/api/v2` still work, but they are **deprecated**. They return everything at once, which can be slow if you have a lot of data, so use the ones of `/api/v3` instead.

### Lists, page by page

<!-- md:version 4.6.0 -->

The lists of `/api/v3` return **one page** at a time. You can choose the page with two query parameters:

- `page`: the number of the page, the first one is `1` (this is the default)
- `size`: the number of items on a page, `25` by default. It has no upper limit, so you can get everything at once with a large number, e.g. `size=10000`.

```bash title="cURL"
curl -X GET "http://your.kuvasz.host/api/v3/http-monitors?page=1&size=50" \
  -H "X-API-KEY: ThisShouldBeVeryVerySecureToo"
```

The items are in the `result` field of the response, next to the details of the page:

```json title="Response"
{
  "result": [],
  "page": 1,
  "size": 50,
  "totalCount": 0,
  "totalPages": 0
}
```

Most of the lists can be filtered and sorted too, see the [**API documentation**](https://api-docs.kuvasz-uptime.dev) for the parameters of each one.

## API documentation

There is an OpenAPI-compliant [**API documentation**](https://api-docs.kuvasz-uptime.dev) which you can use to explore the available endpoints, their parameters, and responses.

## Example request

```bash title="cURL"
curl -X GET "http://your.kuvasz.host/api/v2/http-monitors/107" \
  -H "X-API-KEY: ThisShouldBeVeryVerySecureToo"
```

```json title="Response"
{
  "id": 107,
  "name": "kuvasz docs",
  "displayName": "Kuvasz documentation",
  "url": "https://kuvasz-uptime.dev",
  "sensitiveUrl": false,
  "uptimeCheckInterval": 300,
  "enabled": true,
  "sslCheckEnabled": true,
  "createdAt": "2025-06-29T10:01:25.416294+02:00",
  "updatedAt": "2025-06-29T10:57:56.470142+02:00",
  "uptimeStatus": "UP",
  "uptimeStatusStartedAt": "2025-06-29T10:01:29.618775+02:00",
  "lastUptimeCheck": "2025-06-29T11:25:58.880898+02:00",
  "nextUptimeCheck": "2025-06-29T11:30:58.884+02:00",
  "sslStatus": "VALID",
  "sslStatusStartedAt": "2025-06-29T10:02:30.473866+02:00",
  "lastSSLCheck": "2025-06-29T10:59:03.527202+02:00",
  "nextSSLCheck": "2025-06-30T10:59:03.532+02:00",
  "uptimeError": null,
  "sslError": null,
  "requestMethod": "GET",
  "latencyHistoryEnabled": true,
  "forceNoCache": true,
  "followRedirects": true,
  "crossOriginHeaderPropagation": false,
  "proxy": null,
  "sslExpiryThreshold": 7,
  "failureCountThreshold": 2,
  "sslValidUntil": "2025-08-10T10:54:01+02:00",
  "integrations": [
    "telegram:telegram_test"
  ],
  "effectiveIntegrations": [
    {
      "id": "email:email_test",
      "type": "EMAIL",
      "name": "email_test",
      "enabled": true,
      "global": true,
      "excludedEvents": []
    },
    {
      "id": "slack:slack_global",
      "type": "SLACK",
      "name": "slack_global",
      "enabled": true,
      "global": true,
      "excludedEvents": []
    },
    {
      "id": "discord:discord",
      "type": "DISCORD",
      "name": "discord",
      "enabled": true,
      "global": false,
      "excludedEvents": []
    },
    {
      "id": "telegram:telegram_test",
      "type": "TELEGRAM",
      "name": "telegram_test",
      "enabled": true,
      "global": false,
      "excludedEvents": []
    },
    {
      "id": "pagerduty:pd-test",
      "type": "PAGERDUTY",
      "name": "pd-test",
      "enabled": true,
      "global": true,
      "excludedEvents": []
    }
  ],
  "expectedStatusCodes": [200, 201, 303],
  "responseTimeThresholdMillis": 500,
  "expectedKeyword": "Kuvasz",
  "expectedKeywordCaseSensitive": true,
  "expectedKeywordNegated": false,
  "requestHeaders": {
    "Authorization": "Bearer jklfjkds8fdshlkfds"
  },
  "expectedHeaders": {
    "Access-Control-Max-Age": "30"
  },
  "requestBody": "{\"key\": \"value\"}",
  "statusPages": [],
  "maintenanceWindows": [],
  "inMaintenance": false,
  "category": "Documentation",
  "ignoreConnectivityCheck": false,
  "metaValues": {
    "environment": "production"
  },
  "resolvedUrl": "https://kuvasz-uptime.dev"
}
```
