---
description: "Every setting of the HTTP and SSL monitors of Kuvasz: requests, proxies, expected status codes, keywords, headers and certificates."
tags:
  - HTTP
  - SSL
  - Monitors
  - Reference
---

!!! tip "Before you start..."

    Make sure that you **carefully read the** [**common documentation**](managing-monitors/index.md) about managing the monitors!

## Management methods

=== "Web UI (recommended)"

    If you navigate to the Web UI of _Kuvasz_, you can create a new monitor on the **Dashboard**, or on the **HTTP & SSL monitors** page, by clicking the "+ New Monitor" button in the page header.

    ![Creating a monitor](../images/ui/create_monitor.webp)

=== "YAML (advanced)"

    ```yaml title="YAML monitor reference"
    http-monitors:
    - name: "My Monitor" # (1)!
      display-name: "Shown name" # (26)!
      category: "Core services" # (22)!
      meta-values: # (27)!
        environment: "production"
      url: "https://kuvasz-uptime.dev" # (2)!
      sensitive-url: false # (21)!
      uptime-check-interval: 60 # (3)!
      enabled: true # (4)!
      ssl-check-enabled: false # (5)!
      latency-history-enabled: true # (6)!
      request-method: "GET" # (7)!
      follow-redirects: true # (8)!
      cross-origin-header-propagation: false # (23)!
      force-no-cache: true # (9)!
      ssl-expiry-threshold: 30 # (10)!
      failure-count-threshold: 1 # (20)!
      ignore-connectivity-check: false # (24)!
      proxy: "corporate-egress" # (25)!
      expected-status-codes: # (12)!
        - 200
        - 201
        - 303
      expected-keyword: "Kuvasz" # (13)!
      expected-keyword-case-sensitive: false # (14)!
      expected-keyword-negated: false # (15)!
      response-time-threshold-millis: 500 # (16)!
      request-headers: # (17)!
        Host: "example.com"
      expected-headers: # (18)!
        Content-Type: "application/json"
      request-body: "{\"key\":\"value\"}" # (19)!
      integrations: # (11)!
        - "email:my-email-integration"
    # ... other monitors
    ```

    1. **Name**: The name of the monitor, which must be unique.
    2. **URL**: The URL of the monitor, which is the endpoint that will be monitored.
    3. **Uptime check interval**: The interval in seconds at which the uptime checks will be performed. The **minimum value is 5 seconds**.
    4. **Enabled**: Whether the monitor is enabled or not. If it's disabled, it won't be checked, and no events will be recorded for it.
    5. **SSL check enabled**: Whether the SSL check is enabled or not. If it's disabled, the monitor won't check the SSL certificate.
    6. **Latency history enabled**: Whether the latency history is enabled or not. If it's disabled, the monitor won't record latency history.
    7. **Request method**: The HTTP method to use for the uptime checks (e.g. GET, HEAD, etc.). Defaults to GET.
    8. **Follow redirects**: Whether the monitor should follow redirects or not. Defaults to true.
    9. **Force no cache**: Whether the monitor should send a `Cache-Control: no-cache` header with the request. Defaults to true.
    10. **SSL expiry threshold**: The number of days before the SSL certificate expires that the monitor should alert about it. Defaults to 30 days.
    11. **Integrations**: A list of integrations to assign to the monitor. The format is `"{integration-type}:{integration-name}"`, where `integration-type` is the type of the integration (e.g. `email`, `slack`, etc.), and `integration-name` is the name of the integration as defined in the `integrations` section of your YAML file. Example: `email:my-email-integration`.
    12. **Expected status codes**: A list of expected HTTP status codes that the monitor should accept as valid responses. Defaults to any `2xx` status, see [supported codes](#expected-status-codes).
    13. **Expected keyword**: A keyword that the monitor should look for in the response body. If the keyword is not found, the monitor will alert you about it.
    14. **Expected keyword case sensitive**: Whether the keyword matching should be case-sensitive or not. Defaults to false.
    15. **Expected keyword negated**: Whether the keyword matching should be negated or not. If set to true, the monitor will alert you if the keyword is found in the response body. Defaults to false.
    16. **Response time threshold**: The maximum response time in milliseconds that the monitor should accept. If the response time is higher than this value, the monitor will alert you about it. Maximum is 30 seconds (30000 ms), default is `null` which means that there is no response time threshold.
    17. **Request headers**: A map of request headers to send with the request. This is useful if you need to set specific headers for the request, like `Host`, `Authorization`, etc.
    18. **Expected headers**: A map of expected response headers that the monitor should check for in the response.
    19. **Request body**: The JSON request body to send with the request.
    20. **Failure count threshold**: The number of consecutive failures that should occur before the monitor is considered down. Defaults to 1.
    21. **Sensitive URL**: Whether the URL of the monitor is considered sensitive or not. If it's set to `true`, the URL will be masked in the metrics, logs and notifications/integrations.
    22. **Category**: An optional, free-form category to group the monitor on the status pages (e.g. a product or service name).
    23. **Cross-origin header propagation**: Whether the custom request headers should be sent to a redirect target whose origin (scheme, host and port) differs from the origin of the monitored URL. Defaults to false.
    24. **Ignore connectivity check**: Whether the monitor should keep being checked even while _Kuvasz_ considers its own outbound connectivity lost. Defaults to false.
    25. **Proxy**: The name of a [proxy](proxies.md) defined in the `proxies` section of your YAML file, that the uptime and the SSL checks of the monitor are routed through. Defaults to `null`, which means a direct connection.
    26. **Display name**: An optional name that is shown instead of the name, e.g. on the status pages and in the notifications. It doesn't have to be unique, and you can change it without losing the history of the monitor.
    27. **Meta values**: Your own values for the monitor (e.g. its customer or environment), which its URL and the values of its request headers can use, e.g. `{{ metaValues.environment }}`, and so can the templates of your webhooks. Keys can only contain letters, digits and underscores. Defaults to empty.

=== "API (expert)"

    This section won't go into details about the API or about exact API calls, since it's **well documented and must be self-explanatory**. You can find more information about the available endpoints and their usage in the [**API documentation**](https://api-docs.kuvasz-uptime.dev).

    However, here are **a few of the most important** endpoints:

    - `GET /api/v3/http-monitors` – List the HTTP monitors, page by page
    - `GET /api/v2/http-monitors/{id}` – Get a specific HTTP monitor by its ID
    - `POST /api/v2/http-monitors` – Create a new HTTP monitor
    - `PATCH /api/v2/http-monitors/{id}` – Update an existing HTTP monitor
    - `DELETE /api/v2/http-monitors/{id}` – Delete an HTTP monitor

## Basic settings

### Name

<!-- md:flag required -->
<!-- md:type string -->
<!-- md:yaml_prop `name` -->

The name of the monitor, which **must be unique** across all HTTP monitors.

!!! warning "Renaming a monitor in the YAML file"

    If you manage your monitors in the YAML file, _Kuvasz_ recognizes a monitor by its name when it starts. So a monitor with a new name is a **new monitor**: the one with the old name is deleted, together with its **whole history** (events, incidents, latency data). If you only want to change how the monitor is shown, use the [display name](#display-name) instead.

### Display name

<!-- md:version 4.8.0 -->
<!-- md:type string -->
<!-- md:yaml_prop `display-name` -->

An optional name that is shown **instead of the name** wherever people see the monitor: on the _Web UI_, on the [status pages](../features/status-pages.md) and in the [notifications](../features/notifications.md). Unlike the name, it doesn't have to be unique, and you can change it at any time without losing anything. The default is `null`, which means that the name is shown.

This is the way to rename a monitor that you manage in the YAML file: change its display name and keep its name, so the monitor keeps its history. The _Web UI_ still shows the name next to the display name, because the YAML file, the status pages and the maintenance windows refer to the monitor by its name.

### Category

<!-- md:version 4.4.0 -->
<!-- md:type string -->
<!-- md:yaml_prop `category` -->

An optional, free-form category (up to 100 characters), e.g. the name of a product or a service, that is used to group the monitor on the [status pages](../features/status-pages.md). Monitors that share the same category are displayed together in a dedicated section there, with an aggregated status per category. The default is `null`, which means that the monitor is not categorized.

A category is more than a label: a [**status page**](status-pages.md#categories) and a [**maintenance window**](maintenance-windows.md#categories) can select their monitors by it, so tagging a monitor is enough to put it on the right page and into the right maintenance window.

On the _Web UI_ the field offers the categories that are already in use, so you can pick an existing one instead of re-typing it. Typing a category that doesn't exist yet creates it right there.

### Meta values

<!-- md:version 4.10.0 -->
<!-- md:default empty -->
<!-- md:type map -->
<!-- md:yaml_prop `meta-values` -->

Your own values for the monitor, e.g. its customer, its environment, or the host it checks. Its URL and the values of its request headers can use them in a template, e.g. `url: "https://{{ metaValues.host }}/health"`, and so can the [templates of your webhooks](integrations.md#meta-values-of-the-monitor). The default is empty.

A key must start with a letter or an underscore, and can only contain letters, digits and underscores, while a value can't contain line breaks. They aren't handled as secrets, so everyone who can read the monitor can see them. Check the [**common documentation**](managing-monitors/index.md#meta-values) for the details.

### URL

<!-- md:flag required -->
<!-- md:type string -->
<!-- md:yaml_prop `url` -->

The URL of the monitor, which is **the endpoint that will be monitored**. It can be an HTTP or HTTPS URL.

Since [4.10.0](../changelog.md#4.10.0), it can also be a template that uses the [**meta values**](#meta-values) of the monitor, e.g. `https://{{ metaValues.host }}/health`. Its result must be an HTTP or HTTPS URL too, and it's used everywhere the URL is: for the uptime checks, the [SSL checks](#ssl-check-enabled), and to decide which [redirects](#cross-origin-header-propagation) are on the same origin. See [when a template is checked](managing-monitors/index.md#when-a-template-is-checked).

### Sensitive URL

<!-- md:version 3.6.0 -->
<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `sensitive-url` -->

Whether the URL of the monitor is considered sensitive or not. If it's set to `true`, the URL will be **masked in the metrics, logs and notifications/integrations** to prevent accidental exposure of sensitive information like tokens, API keys, etc.

### Uptime check interval

<!-- md:flag required -->
<!-- md:type number -->
<!-- md:yaml_prop `uptime-check-interval` -->

The interval **in seconds** at which the uptime checks will be performed. The **minimum value is 5 seconds**.

!!! tip

    If you would like to use a low uptime check interval with possibly slow targets, you might take a look at the global [read timeout setting](../setup/configuration.md#http-check-timeout) to make sure that the slow response times won't defer your consecutive checks.

### Enabled

<!-- md:default `true` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `enabled` -->

Whether the monitor is enabled or not. If it's disabled, it won't be checked, and **no events will be recorded** for it. Also disables SSL checks, because it **toggles the whole monitor**.

### Latency history enabled

<!-- md:version 2.0.0 -->
<!-- md:default `true` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `latency-history-enabled` -->

Whether the latency history is enabled or not. If it's disabled, the monitor **won't record the measured latency**. If you disable it on a monitor that has already recorded latency history, the **existing history will be deleted**.

### Ignore connectivity check

<!-- md:version 4.5.0 -->
<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `ignore-connectivity-check` -->

Whether the monitor should be checked **even while the** [**connectivity check**](../features/connectivity-check.md) **considers _Kuvasz_ to be disconnected**. Defaults to false, which means the monitor is suspended together with all the others during an outage.

Enable it for monitors that **don't depend on the outbound connectivity** of _Kuvasz_ at all — a service on the same LAN, in the same cluster, or on the very same host. Those keep working during an internet outage, so suspending them would only **hide a real failure** from you.

!!!info

    This flag has **no effect at all** when the [connectivity check](../setup/configuration.md#connectivity-check) is disabled, which is the default. You can set it freely regardless, so it's already in place if you decide to turn the feature on later.

!!!tip "Monitors checked through a proxy"

    The connectivity check never goes through a [proxy](proxies.md), so it's usually a good idea to enable this flag for the monitors that are checked through one. See [**Proxies and the connectivity check**](proxies.md#proxies-and-the-connectivity-check) for the details.

## Request settings

### Request method

<!-- md:version 2.0.0 -->
<!-- md:default `GET` -->
<!-- md:type enum -->
<!-- md:yaml_prop `request-method` -->

The **HTTP method** to use for the uptime checks.

!!!info "Supported methods"

    The supported methods are:

    - `GET`, `HEAD` - since [2.0.0](../changelog.md#2.0.0)
    - `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS` - since [2.5.0](../changelog.md#2.5.0)

!!!warning "Consequences of certain methods"

    - If you use the `HEAD` method, the response body will be empty, so the [**expected keyword check**](#expected-keyword) will always fail.
    - If you would like to send a [**request body**](#request-body), you must use the `POST`, `PUT`, or `PATCH` methods.

### Proxy <!-- md:config proxies.md -->

<!-- md:version 4.5.0 -->
<!-- md:default empty -->
<!-- md:type string -->
<!-- md:yaml_prop `proxy` -->

The **name of a** [**proxy**](proxies.md) that both the **uptime** and the **SSL checks** of the monitor are routed through, as defined in the `proxies` section of your configuration file. Leave it empty to check the monitor over a **direct connection**, which is the default.

The proxy resolves the host of the URL, so a target that only resolves behind the proxy can be monitored too, and every hop of a [redirect chain](#follow-redirects) goes through the same proxy. A newly set proxy **must be configured**, and if it's removed from the configuration later, the monitor is kept, but its checks fail until the proxy is added back, or the monitor is pointed to another one. See [**Referencing proxies from monitors**](proxies.md#referencing-proxies-from-monitors) for the details.

!!! warning "Plain HTTP targets"

    Plain `http://` URLs are tunneled through the proxy with `CONNECT` as well, which some proxies (e.g. _Squid_ with its default configuration) only allow towards port 443. See the [**limitations**](proxies.md#limitations).

### Follow redirects

<!-- md:version 2.0.0 -->
<!-- md:default `true` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `follow-redirects` -->

Whether the monitor **should follow redirects** or not. If it's disabled, the monitor will **not follow HTTP redirects** (`3xx` responses) and will only check the initial URL. Multiple redirects will be followed, and the final response will be checked, however if a redirect loop is detected, the monitor will fail and alert you about it.

The number of redirects followed in a single check is capped by the global [HTTP check max redirects](../setup/configuration.md#http-check-max-redirects) setting (10 by default), so a chain that never repeats a URL cannot go on indefinitely.

A **relative** `Location` header is resolved against the URL of the hop that returned it, following [RFC 9110](https://www.rfc-editor.org/rfc/rfc9110#field.location) — not against the monitor's own URL.

Your [**custom request headers**](#request-headers) are only sent to a redirect target on a different origin if [**cross-origin header propagation**](#cross-origin-header-propagation) is enabled.

#### Cookies along the redirect chain

The **cookies set by the responses** of a check (via `Set-Cookie` headers) are sent back on the **later hops of the same redirect chain**, like a browser would do it. Some sites (typically behind a CDN) redirect a client without a cookie to the **very same URL**, setting e.g. a session cookie on the way, and only serve the actual page to the requests that send it back.

- If a redirect points to an **already visited URL**, but the request would send **different cookies** than the previous request to the same URL did (e.g. because a hop of the chain set a cookie in the meantime), it's **not treated as a redirect loop**, and the URL is requested once more with the new cookies. This is tolerated **only once per check**, a second revisit is reported as a redirect loop.
- The cookies are only sent back to the **origin (scheme, host and port) that set them**, even if they have a `Domain` attribute, the same way as your [**custom request headers**](#cross-origin-header-propagation) are kept on the origin of the monitored URL. So a cookie set on `https://example.com` is never sent to `http://example.com` (in cleartext), to `https://example.com:8443`, or to `https://www.example.com`, and a cookie set over plain `http` can't override the ones of the `https` origin either.
- Their `Path` and `Secure` attributes, and the `__Secure-` and `__Host-` name prefixes are respected like in browsers, and the expired cookies (e.g. `Max-Age=0`) are removed.
- The cookies are **never kept between the checks**, every check starts without any.
- If your [**custom request headers**](#request-headers) contain a `Cookie` header, the cookies set by the server are merged into it, and the server's value wins if a cookie with the same name is in both. Your other cookies are sent as you configured them.

### Cross-origin header propagation

<!-- md:version 4.4.0 -->
<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `cross-origin-header-propagation` -->

Whether the [**custom request headers**](#request-headers) should be sent along when a [**redirect**](#follow-redirects) leads to an origin that **differs from the origin of the monitored URL**. Your request headers might contain secrets (e.g. an `Authorization` header or an API key), so by default they're **only sent to the origin of the monitored URL**, and they're withheld from every hop of the redirect chain that points to a different origin.

- The **origin** consists of the **scheme**, the **host** (compared case-insensitively) and the **port**, where a missing port means the default port of the scheme: a redirect from `https://example.com` to `https://example.com:443/login` keeps the headers, while a redirect to `http://example.com`, `https://example.com:8443` or `https://www.example.com` doesn't.
- Every hop is compared with the **monitored URL**, not with the previous hop, so the headers are sent again if the chain leads back to the origin of the monitored URL.
- The [**default headers**](#request-headers) added by _Kuvasz_ and the [**request body**](#request-body) are sent regardless of this setting.

Enable it only if the target of the redirect really needs your custom headers, and you trust every host the monitored URL might redirect to.

!!! info "Existing monitors"

    Monitors that were created before [4.4.0](../changelog.md#4.4.0) have this option **disabled** as well, just like the new ones. If any of them relies on sending its custom headers to a different origin (e.g. it's redirected from `http` to `https`, or to another domain), you have to enable it explicitly.

### Force no-cache header

<!-- md:version 2.0.0 -->
<!-- md:default `true` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `force-no-cache` -->

Whether the monitor should send a `Cache-Control: no-cache` header with the request. This is useful to ensure that the **response is not cached by the server** or any intermediate proxies, and you always get an up-to-date response.

### Request headers

<!-- md:version 2.5.0 -->
<!-- md:type map -->
<!-- md:yaml_prop `request-headers` -->

A set of request headers to send with the request. This is useful if you need to set **specific headers for the request**, like `Host`, `Authorization`, etc. The headers will be sent as-is, without any parsing (unless a value is a [template](#templates-in-the-values)), the only requirement is that the keys must be valid HTTP header names as defined by RFC 9110 (see the ABNF grammar for a token, Sections 5.1 and 5.6.2): they must contain at least one character, and only letters, digits and these symbols:

```
! # $ % & ' * + - . ^ _ ` | ~
```
!!! info "Default headers"

    _Kuvasz_ will automatically add the following headers to every request:

    - `User-Agent`: `Kuvasz Uptime Checker/2 https://github.com/kuvasz-uptime/kuvasz`
    - `Accept`: `*/*`
    - `Accept-Encoding`: `gzip, deflate, br` (only if there is no [keyword matcher](#expected-keyword) defined)
    - `Host`: the host part of the URL being monitored
    - `Cache-Control`: `no-cache` (if the [**force no-cache header**](#force-no-cache-header) option is enabled)

    If you define any of these headers along your custom request headers, they **will be overridden** by your values!

!!! warning "Redirects to other origins"

    If [**following redirects**](#follow-redirects) is enabled, your custom request headers are **not sent to a redirect target on a different origin**, unless [**cross-origin header propagation**](#cross-origin-header-propagation) is enabled.

#### Templates in the values

<!-- md:version 4.10.0 -->

The value of a header (but not its name) can be a template that uses the [**meta values**](#meta-values) of the monitor, e.g. `X-Tenant: "{{ metaValues.tenant }}"`. Its result **can't contain line breaks**. See [when a template is checked](managing-monitors/index.md#when-a-template-is-checked).

A value is read as a template if it contains `{{`, `{%` or `{#`. Other braces are kept as they are, so e.g. a JSON value like `{"tenant": "acme"}` is sent without any change. If a value needs one of these character pairs as it is, wrap it in a `{% verbatim %}` tag:

```yaml
request-headers:
  X-Filter: "{% verbatim %}{{ not-a-template }}{% endverbatim %}" # Sent as "{{ not-a-template }}"
```

!!! info "Headers that were saved before 4.10.0"

    If the value of a header already contained `{{`, `{%` or `{#` before [4.10.0](../changelog.md#4.10.0), it's read as a template now. As long as you don't change the header or the meta values of the monitor, it can still be saved (and _Kuvasz_ still starts with it in your _YAML_ file), but if it isn't a valid template, the checks of the monitor fail, and tell you which header is wrong. Use the `{% verbatim %}` tag above to fix it.

### Request body

<!-- md:version 2.5.0 -->
<!-- md:type string -->
<!-- md:yaml_prop `request-body` -->

The JSON request body to send with the request. This is useful if you need to **send a specific payload with the request**. The body will be sent as-is, without any sanitization, trimming or parsing, the only requirement is that it must be a valid JSON string.

**Supported request methods**: `POST`, `PUT` and `PATCH`

!!!info

    If you use one of the supported request methods and you don't provide a request body, an **empty JSON object** (`{}`) will be sent as the request body by default.

## Evaluation settings

### Expected status codes

<!-- md:version 2.4.0 -->
<!-- md:default `every 2xx code` -->
<!-- md:type list -->
<!-- md:yaml_prop `expected-status-codes` -->

A list of **expected HTTP status codes** that the monitor should accept as valid responses. If the response status code is not in this list, the monitor will alert you about it. Defaults to any `2xx` status code.

If the monitor [**follows redirects**](#follow-redirects), this is checked on **every step** of the redirects, not only on the final response. By default, the redirects are accepted too. But if you set your own list, **add the status codes of the redirects** to it as well (e.g. `301`), otherwise the monitor goes DOWN at the first redirect.

??? info "Supported status codes"

    **Informational**:

    - `100` Continue
    - `101` Switching Protocols
    - `102` Processing
    - `103` Early Hints

    **Success**:

    - `200` Ok
    - `201` Created
    - `202` Accepted
    - `203` Non-Authoritative Information
    - `204` No Content
    - `205` Reset Content
    - `206` Partial Content
    - `207` Multi Status
    - `208` Already Imported
    - `226` IM Used

    **Redirection**:

    - `300` Multiple Choices
    - `301` Moved Permanently
    - `302` Found
    - `303` See Other
    - `304` Not Modified
    - `305` Use Proxy
    - `306` Switch Proxy
    - `307` Temporary Redirect
    - `308` Permanent Redirect

    **Client Error**:

    - `400` Bad Request
    - `401` Unauthorized
    - `402` Payment Required
    - `403` Forbidden
    - `404` Not Found
    - `405` Method Not Allowed
    - `406` Not Acceptable
    - `407` Proxy Authentication Required
    - `408` Request Timeout
    - `409` Conflict
    - `410` Gone
    - `411` Length Required
    - `412` Precondition Failed
    - `413` Request Entity Too Large
    - `414` Request-URI Too Long
    - `415` Unsupported Media Type
    - `416` Requested Range Not Satisfiable
    - `417` Expectation Failed
    - `418` I am a teapot (RFC 7168)
    - `420` Enhance your calm (Twitter)
    - `421` Misdirected Request (RFC 7540)
    - `422` Unprocessable Entity (WebDAV; RFC 4918)
    - `423` Locked (WebDAV; RFC 4918)
    - `424` Failed Dependency (WebDAV; RFC 4918)
    - `425` Too Early (RFC 8470)
    - `426` Upgrade Required (RFC 7231)
    - `428` Precondition Required (RFC 6585)
    - `429` Too Many Requests (RFC 6585)
    - `431` Request Header Fields Too Large (RFC 6585)
    - `444` No Response
    - `450` Blocked by Windows Parental Controls (Microsoft)
    - `451` Unavailable For Legal Reasons (RFC 7725)
    - `494` Request Header Too Large

!!! warning "Redirects"

    If the monitor is set to follow redirects, **every intermediate request's status code** will be checked against this list. 

    Therefore if you want to allow redirects, and you would also like to explicitly specify the expected status codes, you have to **add the right `3xx` status codes to this list** as well, otherwise the monitor will alert you about the redirect responses.

    For example: you have a monitor that checks a URL that redirects to another URL with a `307 Temporary Redirect`, and the final request is expected to return a `204 No Content` response. In this case you need to do the following:

    - enable the [**following redirects**](#follow-redirects) option
    - add `307` and `204` to the `expected-status-codes` list

### Expected keyword

<!-- md:version 2.4.0 -->
<!-- md:type string -->
<!-- md:yaml_prop `expected-keyword` -->

A keyword that the monitor should look for in the response body. If the **keyword is not found**, the monitor will alert you about it. This is useful to ensure that the response contains the expected content. You can use **JSON strings** as well, for example `{"status":"ok"}` to match a JSON response, but keep in mind, that _Kuvasz_ will check the response as is, without parsing it, so the keyword **must match exactly**.

!!! warning "HEAD requests"

    If the monitor is set to use the `HEAD` request method, the response body will be empty, so this check will always fail. In this case, you should either use the `GET` method, or disable this check.

### Expected keyword case sensitivity

<!-- md:version 2.4.0 -->
<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `expected-keyword-case-sensitive` -->

Whether the keyword matching should be **case-sensitive** or not. If it's set to `true`, the monitor will be considered healthy only if the keyword matches exactly, including the case. If it's set to `false`, the monitor will be considered healthy if the keyword is found in the response body, regardless of the case.

### Expected keyword negation

<!-- md:version 2.4.0 -->
<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `expected-keyword-negated` -->

A.k.a. _"reverse matching"_. If this is set to `true`, the monitor will alert you if the keyword is found in the response body, instead of alerting you if it's not found. This is useful if you want to ensure that a specific keyword is **not present** in the response body.

### Response time threshold

<!-- md:version 2.4.0 -->
<!-- md:type number -->
<!-- md:yaml_prop `response-time-threshold-millis` -->

The maximum response time in **milliseconds** that the monitor should accept. If the response time is higher than this value, the monitor will alert you about it. This is useful to ensure that your services are performing well and responding within an acceptable time frame. The maximum value is 30 seconds (30000 ms), and the default is `null`, which means that there is no response time threshold.

!!! warning
    
    Keep in mind that there is **another configuration option** that could **interfere with the monitor's response time threshold**, the global [read timeout setting](../setup/configuration.md#http-check-timeout). If the global value is lower than the monitor's response time threshold, then the global one will be effective.

### Expected headers

<!-- md:version 2.5.0 -->
<!-- md:type map -->
<!-- md:yaml_prop `expected-headers` -->

A set of expected response headers that the monitor should check for in the response. If any of the **expected headers are missing or have different values**, the monitor will alert you about it. The header names will be checked in a case-insensitive manner, but the values will be checked as-is, without any parsing, trimming or normalization. The keys must be valid HTTP header names as defined by RFC 9110 (see the ABNF grammar for a token, Sections 5.1 and 5.6.2): they must contain at least one character, and only letters, digits and these symbols:

```
! # $ % & ' * + - . ^ _ ` | ~
```

### Failure count threshold

<!-- md:version 3.5.0 -->
<!-- md:default `1` -->
<!-- md:type number -->
<!-- md:yaml_prop `failure-count-threshold` -->

The number of **consecutive failures** that should occur before the monitor is considered down. Defaults to 1, which means that the monitor will be considered down after the first failure. If you set it to a higher value, for example 3, the monitor will be considered down only after 3 consecutive failures, which can help to reduce false positives in case of temporary network issues or other transient problems.

## SSL check settings

### SSL check enabled

<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `ssl-check-enabled` -->

Whether the SSL check is enabled or not. If it's disabled, the monitor **won't check the SSL certificate**. Only enable it for `https://` URLs: for an `http://` URL, the certificate is always reported as **invalid**.

The check has to finish within **30 seconds**, otherwise the certificate is reported as **invalid** too, with the reason `There was no response in time`.

### SSL expiry threshold

<!-- md:version 2.0.0 -->
<!-- md:default `30` -->
<!-- md:type number -->
<!-- md:yaml_prop `ssl-expiry-threshold` -->

The **number of days before the SSL certificate expires** that the monitor should alert about it. The **minimum value is 0**, which means that you **don't get a warning in advance**, only an alert when the certificate has already expired.

!!!tip "Using Let's Encrypt?"

    If you're using _Let's Encrypt_ certificates, you can set this to a lower value, like 20 days, because most of the automated renewal tools **will renew the certificate** at least **30 days before** the expiry date, so you will be notified only if something goes wrong with the automated renewal process.

!!!tip "Using your own certificate authority?"

    _Kuvasz_ reports these certificates as invalid, until you [**add your root certificate**](examples.md#providing-a-custom-root-certificate-for-ssl-checks).

## Integrations <!-- md:config ../management/integrations.md -->

<!-- md:version 2.0.0 -->
<!-- md:default empty -->
<!-- md:type list -->
<!-- md:yaml_prop `integrations` -->

A list of **integrations to assign** to the monitor. 

If you're using YAML, or the API, the format is `"{type}:{name}"`, where `type` is the alias of the integration (e.g. `email`, `slack`, etc.), and `name` is the name of the integration as defined in the [**`integrations` section of your YAML file**](../management/integrations.md). Example: `email:my-email-integration`.

!!!tip
    
    You can add/keep **disabled integrations in the list**, but they will not be used for the monitor. This is useful if you want to enable them later without modifying the monitor's configuration.

    **Global integrations** can be explicitly added too, which is handy if you're about to **make them non-global later**, but you want to make sure that they will be assigned to certain monitors even after the change.

## Common operations

### Toggling a monitor

You can **enable or disable a monitor** at any time, which will toggle the whole monitor, including the SSL checks. This is useful if you want to temporarily stop monitoring a specific endpoint without deleting it.

Disabled monitors **won't be counted in the cumulated metrics**, like uptime ratio.

=== "Web UI (recommended)"

    Look for the **toggle switches** with the :material-pause: sign.

=== "YAML (advanced)"

    Set the `enabled` field to `true` or `false` in your YAML file.

    ```yaml hl_lines="5"
    http-monitors:
    - name: "My Monitor"
      url: "https://kuvasz-uptime.dev"
      uptime-check-interval: 60
      enabled: false
    ```

=== "API (expert)"

    Use the `PATCH /api/v2/http-monitors/{id}` endpoint to update the `enabled` field of the monitor.

### Deleting a monitor

If you delete a monitor, it will be **removed** from the database, and **all of its recorded events and metrics** (i.e. latency history, uptime checks, etc.) will be deleted as well. This is a **destructive operation**, so make sure you really want to delete the monitor.

=== "Web UI (recommended)"

    Look for the **delete button** with the :material-trash-can: sign next to the monitor you want to delete.

=== "YAML (advanced)"

    **Remove the monitor from your YAML** file, and then restart _Kuvasz_ to apply the changes.

=== "API (expert)"

    Use the `DELETE /api/v2/http-monitors/{id}` endpoint to delete the monitor by its ID.

### Modifying the assigned integrations

=== "Web UI (recommended)"

    You can modify the assigned integrations of a monitor by clicking on the **configure button** with the :material-cog: sign on the **monitor's detail page** (look for the _Integrations_ block), where you can add or remove integrations as needed.

=== "YAML (advanced)"

    Modify the `integrations` property of your affected monitor, by adding or removing list items, and then restart _Kuvasz_ to apply the changes.

    ```yaml hl_lines="5"
    http-monitors:
    - name: "My Monitor"
      url: "https://kuvasz-uptime.dev"
      uptime-check-interval: 60
      integrations:
        - "email:my-email-integration"
        - "slack:my-slack-integration"
    ```

=== "API (expert)"

    Use the `PATCH /api/v2/http-monitors/{id}` endpoint to update the `integrations` field of the monitor. You can add or remove integrations as needed.

    ```json
    {
      "integrations": [
        "email:my-email-integration",
        "slack:my-slack-integration"
      ]
    }
    ```
