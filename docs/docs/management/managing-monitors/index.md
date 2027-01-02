---
description: "Create and manage monitors on the web interface, in YAML or with the API, restore backups, and reuse settings with meta values."
tags:
  - Monitors
  - API
  - Guide
---

# Managing monitors

There are three ways to manage your monitors in _Kuvasz_: through the **Web UI**, using a **YAML configuration file**, or via the **REST API**. Each method has its own advantages, and you can choose the one that best fits your workflow.

!!!note "Key concepts for all methods"

    - The **name of the monitor must be unique** per monitor type, otherwise the creation/update will fail. If you want to update an existing monitor, you can use the same name, of course.
    - A monitor can also have an optional **display name**, which is shown instead of its name, e.g. on the status pages and in the notifications. It doesn't have to be unique, and you can change it at any time without losing anything.
    - The UI and the API are in **read-only mode** for every **monitor type** that you define via _YAML_. For example, if only your HTTP monitors are in your YAML file, you can still manage your push monitors on the UI and with the API.
    - A monitor can have its own [**meta values**](#meta-values) (e.g. a customer, an environment or a host), which you can use in its URL, host or container, and in the templates of your webhooks.

## Management methods - good to know

=== "Web UI (recommended)"

    The Web UI should be intuitive and user-friendly enough to make it straightforward to create, edit, and manage your monitors. You can access the UI by **navigating to the root of your _Kuvasz_ instance** (e.g. `http://0.0.0.0:8080` if you're running it with the default port setup).

=== "YAML (advanced)"

    !!!info "Consequences of describing your monitors as YAML"

        Be aware that if you define the monitors of a type via _YAML_, you **cannot use the UI, or the API** to modify them, you can only view them there (read-only operations are permitted)!
    
        In this case _Kuvasz_ reads your YAML file on startup, compares the monitors in there with the existing ones in the database, and uses the YAML file as the source of truth. 
    
        The same applies if you **used the UI or the API before** to manage your monitors, and you decide to switch to YAML: unless your YAML definition matches the existing monitors by their name, existing monitors **could be deleted or modified**.

    **Restoring from a YAML backup**

    You can export your monitors from the UI under **Settings → Backup & Restore → Export monitors (YAML)**, or via `GET /api/v2/monitors/export/yaml`. To restore that backup later, use **Settings → Backup & Restore → Import monitors (YAML)** or the `POST /api/v2/monitors/import/yaml` API endpoint.

    See the [**step-by-step guide**](../examples.md#backup-restore-with-yaml) if you want to back up and restore your status pages and maintenance windows too.

    !!!warning "Restoring a backup is destructive"

        The import reconciles **per monitor type that is present in the backup with at least one entry**:

        - For each monitor type that has at least one entry in the backup, monitors with the same name will be **updated** with the values from the backup, monitors that exist in the database but are **not in the backup** will be **deleted**, and monitors in the backup that do not exist will be **created**.
        - Monitor types that are **missing from the backup entirely** (no key, or no entries) are **left untouched**. To delete every monitor of a given type, use the YAML bootstrap config with an explicit empty array (`http-monitors: []`) for that type instead.
        - The import **does not** switch the monitors to read-only mode; you can keep managing them through the UI and API afterwards.
        - Monitor types currently managed via YAML (read-only mode) are **silently skipped** during the import. The remaining writable types are still imported as usual.
        - Referenced integrations that are **not configured** are **skipped** (with a warning) instead of failing the import, so the monitor is still imported without the missing integration. Configure your integrations **before** restoring your monitors to keep every reference intact.
        - Referenced [proxies](../proxies.md) and [Docker hosts](../docker-hosts.md) **have to be configured**, otherwise the whole import **fails**.

        Before importing, you can enable **Simulate only (dry run)** in the UI or pass `dryRun=true` to the API. This runs the import without persisting anything and reports exactly which monitors would be imported, which would be deleted, and which referenced integrations would be skipped, so you can review everything before committing to the import.

    **What happens if you add one or more monitors to your YAML file?**

    - If there is a monitor in the database that is not in the YAML file, **it will be deleted**.
    - If there is a monitor in the YAML file that is not in the database, **it will be created** and added to the database.
    - If there is a monitor in both the YAML file and the database, and they have the same name, the monitor in the database **will be updated** with the values from the YAML file.

    **What happens if you provide an empty array for a monitor type in the YAML file?**

    ```yaml
    http-monitors: []
    # or
    push-monitors: []
    # or
    icmp-monitors: []
    # or
    tcp-monitors: []
    # or
    dns-monitors: []
    # or
    docker-monitors: []
    ```

    In this case all monitors of that type in the database **will be deleted**.

    **What happens if you remove the relevant properties from the YAML file?**

    By that we mean that your YAML file **doesn't contain the relevant property keys** (i.e. `push-monitors`, `http-monitors`, `icmp-monitors`, `tcp-monitors`, `dns-monitors`, `docker-monitors`, etc.), or they are **not explicitly set to an empty array** (see the example below).

    ```yaml
    # Watch out for the missing property values here. 
    # This is considered as a missing configuration, 
    # entries in the database will not be touched, 
    # external write to the monitors are allowed.
    http-monitors:
    # or
    push-monitors:
    # or
    icmp-monitors:
    # or
    tcp-monitors:
    # or
    dns-monitors:
    # or
    docker-monitors:
    ```

    In this case all monitors in the database **will be kept** (i.e. the ones that were created before via YAML). This is especially useful if you want to **restore your monitors from your exported YAML backup**, but you want to manage them on the UI in the future.

    !!!danger "Changing a monitor's name"

        **If you change the name** of an existing monitor in the YAML file, it will be treated as a new monitor, and the old one will be deleted. This also means that all of your previously recorded events and metrics (i.e. latency history, uptime checks, etc.) **will be lost for that monitor**.

        If you only want to change how the monitor is shown, set its `display-name` instead, and keep its name. This way the monitor keeps its history (see the display name of [HTTP](../http-monitors.md#display-name), [push](../push-monitors.md#display-name), [ICMP](../icmp-monitors.md#display-name), [TCP](../tcp-monitors.md#display-name), [DNS](../dns-monitors.md#display-name) and [Docker](../docker-monitors.md#display-name) monitors).

=== "API (expert)"
 
    It might be beneficial to use the REST API of _Kuvasz_ if you would like to **build a low-level integration**.

    This section won't go into details about the API or about exact API calls, since it's **well documented and must be self-explanatory**. You can find more information about the available endpoints and their usage in the [**API documentation**](https://api-docs.kuvasz-uptime.dev).

## Meta values

<!-- md:version 4.10.0 -->

Every monitor can have its **own values**: a list of keys, each with a value, e.g. the customer the monitor belongs to, its environment, or the host it checks. You can set them on the _Web UI_ (in the "Meta values" section of the monitor's form), in your _YAML_ file (`meta-values`), with the API and with the [MCP server](../../features/mcp-server.md) (`metaValues`). They can be used in two places:

- in the **target of the monitor**, e.g. in its URL, so the same settings can check a different host per monitor (see [below](#using-meta-values-in-the-target-of-a-monitor)),
- in the **templates of your [webhooks](../integrations.md#meta-values-of-the-monitor)**, e.g. to send the customer of the monitor along with its notifications.

```yaml title="Meta values in YAML"
http-monitors:
  - name: "Acme API"
    url: "https://{{ metaValues.host }}/health"
    uptime-check-interval: 60
    meta-values:
      host: "api.acme.example.com"
      customer: "Acme"
      environment: "production"
```

The rules of the meta values:

- A **key** must start with a letter or an underscore, and can only contain letters, digits and underscores (e.g. `customer`, `customer_id` or `customerId`, but not `customer-id`). Uppercase and lowercase letters are different, so `env` and `Env` are two different keys.
- A **value** is text, and it can be empty. It **can't contain line breaks** or other control characters, because it can end up in an HTTP header.
- There is no limit on how many meta values a monitor can have, or how long they can be.
- If you update a monitor with the API, the meta values you send **replace all the existing ones** (the same way as the request headers), so always send the whole list.

!!! tip "Quote the values in your YAML file"

    Put the values between quotes, e.g. `version: "1.10"`. Without the quotes, YAML can read a value as a number, so `1.10` would become `1.1`. A key without any value (e.g. `customer:`) is **left out**, so write `customer: ""` for an empty value.

### Using meta values in the target of a monitor

The following fields can contain a **template** that uses the meta values of the monitor:

| Monitor type | Fields                                                                                                                          |
|--------------|---------------------------------------------------------------------------------------------------------------------------------|
| HTTP         | [URL](../http-monitors.md#url), and the values of the [request headers](../http-monitors.md#request-headers) (not their names) |
| ICMP         | [Host](../icmp-monitors.md#host)                                                                                                |
| TCP          | [Host](../tcp-monitors.md#host)                                                                                                 |
| DNS          | [Host](../dns-monitors.md#host)                                                                                                 |
| Docker       | [Container](../docker-monitors.md#container)                                                                                    |

On the _Web UI_, these fields are marked with a small grey `{}` badge, which shows how to use the meta values when you point at it. Other fields (e.g. the request body, the proxy, the Docker host or the resolver of a DNS monitor) are used as they are. Push monitors don't have a target, so their meta values can only be used in the webhooks.

A meta value is written as `{{ metaValues.key }}`, or as `{{ metaValues['key'] }}`, for example:

```yaml
url: "https://{{ metaValues.host }}:{{ metaValues.port }}/health"
```

The templates use the same [**Pebble**](https://pebbletemplates.io/wiki/guide/basic-usage/) engine as the [webhook templates](../integrations.md#header-payload-templates), so you can use everything it offers, e.g. filters, conditions or default values:

```yaml
url: "https://{{ metaValues.host | lower }}/search?q={{ metaValues.query | urlencode }}"
host: "{{ metaValues.environment == 'production' ? 'db.example.com' : 'db.staging.example.com' }}"
container: "app-{{ metaValues.environment | default('dev') }}"
```

Just like in the webhook templates, only the **common methods** of the values can be called (e.g. `{{ metaValues.host.substring(0, 7) }}`), the ones that would reach into the internals of _Kuvasz_ are blocked. The meta values are always used as **plain text**: a meta value that looks like a template (e.g. `{{ metaValues.other }}`) isn't rendered again, and nothing is escaped, so a `&` stays a `&`.

!!! warning "Quote the templates in your YAML file"

    In YAML, a value that starts with `{` means something else, so a template at the beginning of a value must be quoted: `host: "{{ metaValues.host }}"`, not `host: {{ metaValues.host }}`.

#### When a template is checked

A template is checked **when you save the monitor** (on the _Web UI_, with the API, with the MCP server, when you restore a backup, and when _Kuvasz_ reads your _YAML_ file at startup). The monitor is only saved if:

- every meta value the template uses **exists** (e.g. a typo in a key, like `{{ metaValues.hots }}`, is an error, use `| default('...')` if a value is optional),
- the template itself is **valid**,
- the result is valid for its field: the URL of an HTTP monitor must be an `http://` or `https://` URL, a request header must not contain line breaks, and a host or a container must not be empty, start with a hyphen (`-`), or contain spaces or control characters.

If something is wrong, the _Web UI_, the API and the MCP server reject the change, and _Kuvasz_ doesn't start with such a _YAML_ file. The error tells which field of which monitor is wrong, and why (e.g. which key is missing), but it **never shows the value** of the field or of the meta values, as they can contain e.g. a token.

A field that **renders the same as before** (it hasn't changed, and if it's a template, the meta values haven't changed either) isn't checked again when you save the monitor. This way, a monitor that was saved before these rules existed doesn't stop _Kuvasz_ from starting, and you can still change its other settings. If such a field can't be used, its checks fail with the reason, and when you change the field or the meta values, it's checked again.

#### Where you see the result

- The **details page** of the monitor on the _Web UI_ shows the result (e.g. the URL with the host filled in), while its form shows the template, so you can edit it.
- The details of the monitor in the API and in the MCP server contain the template as you typed it, and the result too: `resolvedUrl` (HTTP), `resolvedHost` (ICMP, TCP, DNS) or `resolvedContainer` (Docker).
- When the logs, the metrics or the notifications mention the target, they show the result. A [sensitive URL](../http-monitors.md#sensitive-url) is still masked.
- The lists of the monitors are sorted by the template, not by the result.

### Same settings, different hosts

Your _YAML_ file can reuse the same settings for many monitors with **anchors and merge keys** (`<<: *name`). However, YAML can't change a part of a text, so before the meta values, you couldn't reuse a URL with only its host changed. Now you can put the template into the shared settings, and give every monitor its own host:

```yaml title="kuvasz.yml"
health-check-defaults: &health-check # (1)!
  url: "https://{{ metaValues.host }}/health"
  uptime-check-interval: 60
  ssl-check-enabled: true
  request-headers:
    X-Environment: "{{ metaValues.environment }}"
production-meta-values: &production # (2)!
  environment: "production"
  customer: "Acme"
http-monitors:
  - name: "Acme API (node 1)"
    <<: *health-check
    meta-values:
      <<: *production # (3)!
      host: "node-1.acme.example.com"
  - name: "Acme API (node 2)"
    <<: *health-check
    meta-values:
      <<: *production
      host: "node-2.acme.example.com"
```

1.  The settings that every monitor shares, with the template of the URL and of a request header.
2.  The meta values that every monitor shares.
3.  A merge key only works on the level where you put it: if `meta-values` was in the shared settings, the monitor's own `meta-values` would **replace** the whole list, not add to it. So merge the shared meta values inside `meta-values`, as here.

With a lot of monitors, you might need to raise the [`YAML_MAX_ALIASES`](../../setup/configuration.md#yaml-max-aliases) setting, as more than 50 references (`*name`) in a file make _Kuvasz_ fail to start by default.

### Meta values are not handled as secrets

!!! warning "Keep it in mind if you put a secret into a meta value"

    _Kuvasz_ handles the meta values as **plain text**, not as secrets. Everyone and everything that can read the monitor can see them: the _Web UI_, the API, the MCP server, and the backups. Unlike the URL, they are **not masked** by the [sensitive URL](../http-monitors.md#sensitive-url) option.

    This is also true if you set a meta value from an environment variable in your _YAML_ file (e.g. `token: ${API_TOKEN}`): _Kuvasz_ fills in the value when it starts, and stores it as plain text, like any other meta value.

    The meta values are **never shown on the status pages**, and they are only sent to a webhook if its template uses them.

## Available monitor types

<div class="grid cards" markdown>

-   :earth_africa:{ .lg .card-header-icon } __HTTP & SSL monitors__

    ---

    With flexible configuration, adjustable intervals, headers, keyword matching, expected response status codes, response time checks and more.

    [:octicons-arrow-right-24: HTTP & SSL monitors](../http-monitors.md)

-   :heartbeat:{ .lg .card-header-icon } __Push (a.k.a. "cron") monitors__

    ---

    Monitor your services that are not accessible via HTTP, for example backups, cron jobs, etc.

    [:octicons-arrow-right-24: Push monitors](../push-monitors.md)

-   :ping_pong:{ .lg .card-header-icon } __Ping (ICMP) monitors__

    ---

    Check the reachability and latency of any host by sending ICMP echo requests (pings) to it.

    [:octicons-arrow-right-24: ICMP monitors](../icmp-monitors.md)

-   :material-network-pos:{ .lg .card-header-icon } __TCP monitors__

    ---

    Check whether any TCP service accepts connections, and track connect latency.

    [:octicons-arrow-right-24: TCP monitors](../tcp-monitors.md)

-   :material-dns:{ .lg .card-header-icon } __DNS monitors__

    ---

    Check that a name resolves to the right records, and get notified when the answer changes.

    [:octicons-arrow-right-24: DNS monitors](../dns-monitors.md)

-   :material-docker:{ .lg .card-header-icon } __Docker monitors__

    ---

    Check whether your containers are running and healthy, and track their CPU and memory usage.

    [:octicons-arrow-right-24: Docker monitors](../docker-monitors.md)
