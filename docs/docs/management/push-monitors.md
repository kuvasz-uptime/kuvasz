---
description: "Every setting of the push monitors of Kuvasz, and how to send heartbeats and failures from your cron jobs and scripts."
tags:
  - Push
  - Monitors
  - Reference
---

!!! tip "Before you start..."

    Make sure that you **carefully read the** [**common documentation**](managing-monitors/index.md) about managing the monitors!

## Management methods

=== "Web UI (recommended)"

    If you navigate to the Web UI of _Kuvasz_, you can create a new monitor on the **Dashboard**, or on the **Push monitors** page, by clicking the "+ New Monitor" button in the page header.

    ![Creating a monitor](../images/ui/create_push_monitor.webp)

=== "YAML (advanced)"

    ```yaml title="YAML monitor reference"
    push-monitors:
    - name: "My Push Monitor" # (1)!
      display-name: "Shown name" # (10)!
      category: "Core services" # (8)!
      meta-values: # (12)!
        environment: "production"
      heartbeat-interval: 10 # (2)!
      grace-period: 2 # (3)!
      failure-count-threshold: 3 # (7)!
      ignore-connectivity-check: false # (9)!
      heartbeat-history-enabled: true # (11)!
      client-secret: "d6d5a85c-82c0-4bea-9926-c3eed32de32a" # (4)!
      enabled: true # (5)!
      integrations: # (6)!
        - "slack:devops_channel"
    # ... other monitors
    ```

      1. **Name**: The name of the monitor, which must be unique.
      2. **Heartbeat interval**: The interval in seconds at which the monitor expects to receive heartbeats. Minimum 10 seconds.
      3. **Grace period**: The grace period in seconds after the heartbeat interval during which a missed heartbeat will not mark the monitor as DOWN.
      4. **Client secret**: The unique client secret, used to identify & authenticate heartbeats.
      5. **Enabled**: Whether the monitor is enabled or not. If it's disabled, it won't be checked, and **no events will be recorded** for it.
      6. **Integrations**: A list of integrations to assign to the monitor. The format is `"{integration-type}:{integration-name}"`, where `integration-type` is the type of the integration (e.g. `email`, `slack`, etc.), and `integration-name` is the name of the integration as defined in the `integrations` section of your YAML file. Example: `email:my-email-integration`.
      7. **Failure count threshold**: The number of consecutive failures that should occur before the monitor is considered down. Defaults to 1.
      8. **Category**: An optional, free-form category to group the monitor on the status pages (e.g. a product or service name).
      9. **Ignore connectivity check**: Whether the monitor should keep being checked even while _Kuvasz_ considers its own outbound connectivity lost. Defaults to false.
      10. **Display name**: An optional name that is shown instead of the name, e.g. on the status pages and in the notifications. It doesn't have to be unique, and you can change it without losing the history of the monitor.
      11. **Heartbeat history**: Whether every received heartbeat and failure, and every missed heartbeat is stored, so you can see them on the monitor's page. Defaults to false.
      12. **Meta values**: Your own values for the monitor (e.g. its customer or environment), which the templates of your webhooks can use, e.g. `{{ ctx.metaValues.environment }}`. Keys can only contain letters, digits and underscores. Defaults to empty.

=== "API (expert)"

    This section won't go into details about the API or about exact API calls, since it's **well documented and must be self-explanatory**. You can find more information about the available endpoints and their usage in the [**API documentation**](https://api-docs.kuvasz-uptime.dev).

    However, here are **a few of the most important** endpoints:

    - `GET /api/v3/push-monitors` – List the push monitors, page by page
    - `GET /api/v2/push-monitors/{id}` – Get a specific push monitor by its ID
    - `POST /api/v2/push-monitors` – Create a new push monitor
    - `PATCH /api/v2/push-monitors/{id}` – Update an existing push monitor
    - `DELETE /api/v2/push-monitors/{id}` – Delete a push monitor
    - `GET /api/v3/push-monitors/{id}/heartbeats` – Get the [heartbeat history](#heartbeat-history) of a push monitor, page by page

## Settings

### Name

<!-- md:version 3.2.0 -->
<!-- md:flag required -->
<!-- md:type string -->
<!-- md:yaml_prop `name` -->

The name of the monitor, which **must be unique** across all push monitors.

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

Your own values for the monitor, e.g. its customer or its environment. A push monitor doesn't have a target, so they can only be used in the [templates of your webhooks](integrations.md#meta-values-of-the-monitor), e.g. to send the customer of the monitor along with its notifications. The default is empty.

A key must start with a letter or an underscore, and can only contain letters, digits and underscores, while a value can't contain line breaks. They aren't handled as secrets, so everyone who can read the monitor can see them. Check the [**common documentation**](managing-monitors/index.md#meta-values) for the details.

### Enabled

<!-- md:version 3.2.0 -->
<!-- md:default `true` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `enabled` -->

Whether the monitor is enabled or not. If it's disabled, it won't be checked, and **no events will be recorded** for it.

### Heartbeat interval

<!-- md:version 3.2.0 -->
<!-- md:flag required -->
<!-- md:type number -->
<!-- md:yaml_prop `heartbeat-interval` -->

The interval in seconds at which the monitor expects to receive heartbeats. The **minimum is 10 seconds**.

### Grace period

<!-- md:version 3.2.0 -->
<!-- md:default `0` -->
<!-- md:type number -->
<!-- md:yaml_prop `grace-period` -->

The grace **period in seconds after the heartbeat interval** during which a missed heartbeat will not mark the monitor as DOWN.

### Failure count threshold

<!-- md:version 3.5.0 -->
<!-- md:default `1` -->
<!-- md:type number -->
<!-- md:yaml_prop `failure-count-threshold` -->

The number of **consecutive failures** that should occur before the monitor is considered down. Defaults to 1, which means that the monitor will be considered down after the first failure. If you set it to a higher value, for example 3, the monitor will be considered down only after 3 consecutive failures, which can help to reduce false positives in case of temporary network issues or other transient problems.

For push monitors a failure means a **missed heartbeat**, which is counted **at most once per heartbeat interval**, even if the last heartbeat was received a long time ago. So with a threshold of 3 the monitor goes down roughly after three heartbeat intervals of silence, regardless of how often _Kuvasz_ evaluates it in the meantime.

The already recorded failures of a monitor are **reset** when a heartbeat arrives, and also when its **heartbeat interval**, **grace period** or **failure count threshold** is updated, since they were counted against the previous values of those settings. Changing anything else on the monitor keeps them.

### Heartbeat history

<!-- md:version 4.10.0 -->
<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `heartbeat-history-enabled` -->

Whether _Kuvasz_ should keep a **history of the heartbeats** of the monitor. It's turned off by default. When it's on, you can see on the monitor's page when each heartbeat and each failure arrived, so you can tell whether your job ran on time, ran late, failed, or didn't run at all. It also helps you to check whether the heartbeat interval and the grace period are set right.

These are stored, while the monitor is enabled:

- every **heartbeat** that arrives,
- every **failure** that arrives, with its error message. This includes the failures that don't make the monitor DOWN yet, because the [failure count threshold](#failure-count-threshold) isn't reached.
- every **missed heartbeat**: one for each heartbeat interval in which nothing arrived. Nothing is stored for the time when the monitor is in a [maintenance window](maintenance-windows.md), or when _Kuvasz_ has no [outbound connectivity](../features/connectivity-check.md), because the monitor isn't checked then.
- when the monitor is **disabled** (_monitoring paused_) and when it's **enabled again** (_monitoring resumed_). Nothing else is stored while a monitor is disabled, so its chart shades this time, and the time until its next heartbeat is measured from when it was enabled again, not from the last heartbeat before it was disabled.

The history is kept for as many days as the [**metrics retention**](../setup/configuration.md#latency-data-retention) is set to (7 days by default). The only exception is the start of a pause that is still going on, or that ended within this time: it's kept until the pause ends before this time, so the chart always shows the whole pause. If you turn the setting off, the **already stored history of the monitor is deleted**.

Besides the monitor's page, you can get the history from the API too (`GET /api/v3/push-monitors/{id}/heartbeats`), and from the [**MCP server**](../features/mcp-server.md) (`list-push-monitor-heartbeats`).

### Client secret

<!-- md:version 3.2.0 -->
<!-- md:flag required -->
<!-- md:type string -->
<!-- md:yaml_prop `client-secret` -->

The **unique** client secret, used to identify & authenticate heartbeats. Needs to be **at least 36 characters long**. 

### Integrations <!-- md:config ../management/integrations.md -->

<!-- md:version 3.2.0 -->
<!-- md:default empty -->
<!-- md:type list -->
<!-- md:yaml_prop `integrations` -->

A list of **integrations to assign** to the monitor. 

If you're using YAML, or the API, the format is `"{type}:{name}"`, where `type` is the alias of the integration (e.g. `email`, `slack`, etc.), and `name` is the name of the integration as defined in the [**`integrations` section of your YAML file**](../management/integrations.md). Example: `email:my-email-integration`.

!!!tip
    
    You can add/keep **disabled integrations in the list**, but they will not be used for the monitor. This is useful if you want to enable them later without modifying the monitor's configuration.

    **Global integrations** can be explicitly added too, which is handy if you're about to **make them non-global later**, but you want to make sure that they will be assigned to certain monitors even after the change.

### Ignore connectivity check

<!-- md:version 4.5.0 -->
<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `ignore-connectivity-check` -->

Whether the monitor should be checked **even while the** [**connectivity check**](../features/connectivity-check.md) **considers _Kuvasz_ to be disconnected**. Defaults to false, which means the monitor is suspended together with all the others during an outage.

Enable it for monitors that **don't depend on the outbound connectivity** of _Kuvasz_ at all — a service on the same LAN, in the same cluster, or on the very same host. Those keep working during an internet outage, so suspending them would only **hide a real failure** from you.

!!!info

    This flag has **no effect at all** when the [connectivity check](../setup/configuration.md#connectivity-check) is disabled, which is the default. You can set it freely regardless, so it's already in place if you decide to turn the feature on later.

## Sending heartbeats / signaling failures

You need to **fire HTTP requests** against your _Kuvasz_ instance in order to **send a heartbeat** and you can optionally **signal a failure** of your monitor too. 

Heartbeats will make your monitors "UP", and manual failures will make them "DOWN" immediately, or once their [failure count threshold](#failure-count-threshold) is reached (besides the automatic background checks of course that will mark it as "DOWN" anyway if a heartbeat hasn't been received for the configured period).

These endpoints are not protected by any authentication mechanism, the client secret is not just an identifier for the monitor, but also something that implicitly authenticates the request.

### Heartbeat

You can use either a `POST` or a `GET` request on `/api/v2/push-monitors/heartbeats/{clientSecret}` where `clientSecret` is the one that you set on your monitor. The request body on `POST` is not parsed, so you can omit it.

```bash
curl '[YOUR_HOST]/api/v2/push-monitors/heartbeats/[CLIENT_SECRET]'
```

### Failure

Just like for the heartbeats, you can also use either a `POST` or a `GET` request on `/api/v2/push-monitors/heartbeats/{clientSecret}/failure`. There are two differences:

- sending failures is not necessary, monitors with missed heartbeats will be marked as "DOWN" automatically
- the POST request's **body can contain an optional `error` field** in case you would like to provide more details about the failure (e.g. the cause of the failure that is only known by the client).

```bash
curl '[YOUR_HOST]/api/v2/push-monitors/heartbeats/[CLIENT_SECRET]/failure' \
--header 'Content-Type: application/json' \
--data '{
    "error": "failed to execute pgdump"
}'
```

If the failure makes the monitor DOWN, your error message is shown in the **notifications** and in the incident, so you can see right away what went wrong. It can be up to 255 characters long, the rest is cut off. Don't put passwords or other secrets in it.

!!!tip

    You can also find these details in the [**API documentation**](https://api-docs.kuvasz-uptime.dev).

## Common operations

### Toggling a monitor

You can **enable or disable a monitor** at any time, which is useful if you want to temporarily stop monitoring a specific service without deleting it.

Disabled monitors **won't be counted in the cumulated metrics**, like uptime ratio.

=== "Web UI (recommended)"

    Look for the **toggle switches** with the :material-pause: sign.

=== "YAML (advanced)"

    Set the `enabled` field to `true` or `false` in your YAML file.

    ```yaml hl_lines="6"
    push-monitors:
    - name: "My Push Monitor"
      heartbeat-interval: 10
      grace-period: 2
      client-secret: "d6d5a85c-82c0-4bea-9926-c3eed32de32a"
      enabled: false
      integrations:
        - "slack:devops_channel"
        - "slack:general_channel"
    ```

=== "API (expert)"

    Use the `PATCH /api/v2/push-monitors/{id}` endpoint to update the `enabled` field of the monitor.

### Deleting a monitor

If you delete a monitor, it will be **removed** from the database, and **all of its recorded events and metrics** (i.e. uptime checks, etc.) will be deleted as well. This is a **destructive operation**, so make sure you really want to delete the monitor.

=== "Web UI (recommended)"

    Look for the **delete button** with the :material-trash-can: sign next to the monitor you want to delete.

=== "YAML (advanced)"

    **Remove the monitor from your YAML** file, and then restart _Kuvasz_ to apply the changes.

=== "API (expert)"

    Use the `DELETE /api/v2/push-monitors/{id}` endpoint to delete the monitor by its ID.

### Modifying the assigned integrations

=== "Web UI (recommended)"

    You can modify the assigned integrations of a monitor by clicking on the **configure button** with the :material-cog: sign on the **monitor's detail page** (look for the _Integrations_ block), where you can add or remove integrations as needed.

=== "YAML (advanced)"

    Modify the `integrations` property of your affected monitor, by adding or removing list items, and then restart _Kuvasz_ to apply the changes.

    ```yaml hl_lines="7"
    push-monitors:
    - name: "My Push Monitor"
      heartbeat-interval: 10
      grace-period: 2
      client-secret: "d6d5a85c-82c0-4bea-9926-c3eed32de32a"
      enabled: true
      integrations:
        - "slack:devops_channel"
        - "slack:general_channel"
    ```

=== "API (expert)"

    Use the `PATCH /api/v2/push-monitors/{id}` endpoint to update the `integrations` field of the monitor. You can add or remove integrations as needed.

    ```json
    {
      "integrations": [
        "email:my-email-integration",
        "slack:my-slack-integration"
      ]
    }
    ```
