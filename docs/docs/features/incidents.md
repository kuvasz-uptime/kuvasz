---
description: "See every outage of your monitors in one place, add notes to them, filter them, and export them to a CSV file."
tags:
  - Incidents
---

# Incidents

An **incident** is every period while a monitor was **down** (or, for HTTP monitors, while its **SSL certificate was invalid**). _Kuvasz_ opens an incident when the monitor goes down, and resolves it as soon as the monitor is healthy again. You can list the incidents of every monitor on the _Incidents_ page of the Web UI, on the details page of a monitor, or via the [**API**](api.md).

## Incident list

The _Incidents_ page of the Web UI shows the incidents of the **last 7 days**, the latest started one first. You can narrow them down with the **filters** above the list:

- **Monitor**: a part of the name, or of the display name of the monitor.
- **Type**: e.g. only the HTTP, or only the SSL incidents.
- **Period**: the incidents of a period until now, e.g. the last 30 days, or of a **custom range** between two dates (since _Kuvasz_ 4.10.0). An incident is listed if it was open **at any time** of the period or the range, even if it started earlier, or ended later.
- **Include resolved incidents**: turn it off to see only the ongoing ones.
- **Include disabled monitors** (since _Kuvasz_ 4.10.0): turn it on to see the incidents of the disabled monitors too, with a _Disabled_ badge. This also includes the SSL incidents of the monitors with a disabled SSL check. If a monitor was disabled during an incident, the incident counts as open until its last update.
- **Monitor ID**: the incidents of a single monitor, even if it's disabled.

The filters, the sorting and the page are part of the URL, so you can bookmark or share what you see. The same filters are available via the [**API**](api.md) as well (`GET /api/v3/incidents`).

### Exporting incidents

<!-- md:version 4.10.0 -->

You can download the incidents as a **CSV file** with the _Export_ button of the _Incidents_ page. The file contains **every incident that matches the filters**, not only the ones on the current page, in the same order as the list.

The export is also available via the [**API**](api.md), with the same parameters as the list (except the ones of the paging), and an optional `type`:

```shell
curl -H "X-API-KEY: YourApiKey" -o incidents.csv \
  "https://your.kuvasz.host/api/v3/incidents/export/csv?type=HTTP&from=2026-12-01T00:00:00Z&to=2026-12-08T00:00:00Z"
```

The file has the following columns:

| Column                 | Description                                                                                                                  |
|------------------------|------------------------------------------------------------------------------------------------------------------------------|
| `incident_type`        | `HTTP`, `SSL`, `PUSH`, `ICMP`, `TCP`, `DNS` or `DOCKER`                                                                      |
| `event_id`             | The ID of the incident, unique within its type                                                                               |
| `status`               | `ONGOING` or `RESOLVED`                                                                                                      |
| `monitor_id`           | The ID of the monitor, unique within its type                                                                                |
| `monitor_name`         | The name of the monitor                                                                                                      |
| `monitor_display_name` | The display name of the monitor, empty if it doesn't have one                                                                |
| `monitor_enabled`      | `true`, or `false` if the monitor (or the SSL check, for an SSL incident) is disabled                                        |
| `target`               | What the monitor checks, see below                                                                                           |
| `started_at`           | When the incident started, in UTC, e.g. `2026-12-07T10:15:30Z`                                                               |
| `ended_at`             | When the incident was resolved, in UTC, empty if it's still ongoing                                                          |
| `duration_seconds`     | How long the incident lasted. An ongoing one lasts until the export, or until its last update, if the monitor is disabled    |
| `details`              | The error of the incident                                                                                                    |

The `target` depends on the type of the monitor. It's the current one, even if it was different at the time of the incident:

- **HTTP** and **SSL**: the URL. If it's marked as [**sensitive**](../management/http-monitors.md#sensitive-url), only `MASKED URL` is written there.
- **ICMP** and **DNS**: the host.
- **TCP**: the host and the port, e.g. `db.example.com:5432`.
- **Docker**: the Docker host and the container, e.g. `local/my-app`.
- **Push**: always empty.

!!! info "Texts that look like a formula"

    Spreadsheet applications run a text as a formula if it starts with e.g. `=` or `+`, which could be abused, as the error of an incident can contain the response of a server. To prevent this, _Kuvasz_ puts an apostrophe (`'`) before every `=`, `+`, `-` or `@` that is at the beginning of a text, or comes right after a semicolon, a tab or a line break.

!!! tip "Opening the file"

    - **In Excel**: if every row ends up in a single column, your Excel expects semicolons instead of commas (this depends on your regional settings). In this case, import the file with _Data_ → _From Text/CSV_, and choose the comma as the delimiter.
    - **In a script**: the file is UTF-8, and it starts with a byte order mark (BOM), which Excel needs to show the accented letters correctly. If your script doesn't skip it, it becomes part of the name of the first column. In Python, for example, open the file with `encoding="utf-8-sig"`.

## Incident details

Every incident has its own **details page**, which tells the story of the incident on a timeline:

1. **When it started**, and what the error was.
2. Which **integrations were notified** about it.
3. The **notes** you've added to the incident (see below).
4. **When it was resolved**, if it was resolved already, and how long it lasted.
5. Which **integrations were notified** about the resolution.

!!! info "Notified integrations"

    _Kuvasz_ records the integrations every notification was sent to at the time it was sent: the integrations assigned to the monitor, plus the [**global**](notifications.md) ones, except the ones that are disabled or [**exclude**](../management/integrations.md#excluded-events) the given event. Changing the integrations later doesn't rewrite the history of the past incidents. The incidents that were opened before upgrading to 4.5.0 have no recorded integrations.

The details of an incident are available via the [**API**](api.md) and the [**MCP server**](mcp-server.md#incidents) as well. An incident is identified by its **type** (e.g. `HTTP`, `SSL`, `DOCKER`) and its **event ID**, both of which are returned by the incident lists.

## Incident notes

You can add any number of **notes** to an incident to keep track of the investigation, e.g. what you've found out so far, and what you've done to fix it. Notes can be added, edited, and deleted at any time from the details page of the incident, or via the [**API**](api.md). AI assistants can add and delete them through the [**MCP server**](mcp-server.md#incidents).

A note has the following properties:

- **Status**: the state of the investigation the note describes, one of `INVESTIGATING`, `IDENTIFIED`, or `RESOLVED`. It's independent of the state of the incident itself, which is always decided by the checks of the monitor.
- **Content**: free-form plain text.
- **Timestamp** (optional): overrides the creation date of the note wherever it's displayed, and orders the notes of the incident. Useful when you add a note after the fact, e.g. to record when the root cause was actually identified. Without a timestamp, the notes are ordered by their creation date, and editing a note never changes its position.
- **Public**: whether the note is shown on the [**status pages**](status-pages.md) that contain the monitor, so your users can follow what's going on. Notes are **private by default**. The incidents of SSL certificates are never displayed on status pages, so their notes are always private, effectively.

!!! tip "Turning off the notes"

    If you don't want anyone to add, change or delete notes, e.g. on a public demo instance, you can [**turn them off**](../setup/configuration.md#incident-notes). The existing notes are still shown.

!!! tip "Notes in Slack"

    The [**Slack Bot**](../management/integrations.md#slack-bot-threads) integration posts the notes into the Slack
    thread of their incident, so the investigation can be followed right where the alert arrived. By default, only
    the public notes, but it can [post every note](../management/integrations.md#incident-notes), or none of them.

!!! warning "Retention"

    The notes are part of their incidents, so they're deleted together with them, i.e. when the [**event data retention**](../setup/configuration.md#event-data-retention) period is over, or when the monitor is deleted.
