---
description: "Create public or private status pages with your own logo and title, and show the uptime and the incidents of your services to your users."
tags:
  - Status pages
  - Incidents
---

Status pages are one of the key features of a proper monitoring system. They help you **communicate the status of your services** to your customers or internal teams, and can also be used to display historical uptime and incident information.

!!! info "An example status page"
    You can see a live demo of the publicly available, default status page created with Kuvasz at the demo site under [**https://demo.kuvasz-uptime.dev/status**](https://demo.kuvasz-uptime.dev/status).

![Status pages](../images/ui/status_page_list.webp)

## What can be configured? <!-- md:config ../management/status-pages.md -->

There are two types of status pages available: the **default, built-in one, that contains every enabled monitor automatically** (as long as you have [100 enabled monitors or fewer](../management/status-pages.md#the-default-status-page)). The other type is a **custom status page**, which allows you to select the monitors you would like to display.
Both types support the following features:

- **Public or private access**: You can choose to make your status page public, or make it available only to authenticated users.
- **Custom logo and favicon**: You can reference your own logo and favicon to match your branding.
- **Custom title**: You can set your own title for your status page. The custom status pages have their own URL too (a "slug"), while the default one is always available under `/status`.
- **Historical statistics** from the last 30 days (or less, if the [**event data retention**](../setup/configuration.md#event-data-retention) is shorter than that):
    - uptime percentage
    - average response time (a.k.a. "latency") if recorded
    - the incidents of every day, with their time span and the total downtime of the day. Only the **latest 20 incidents** of each monitor are listed, so a monitor that goes up and down all the time doesn't make the page too big. The number of incidents and the downtime still count every one of them, and the tooltip of a day lists its latest 5 incidents, then tells how many more there were.
- **Public incident notes**: the [**notes**](incidents.md#incident-notes) you mark as public are shown with their incidents, so your users can follow what's going on. Everything else about the incidents (e.g. the errors of the checks, the private notes, or the notified integrations) stays private. The incidents of SSL certificates are never shown on status pages.
- **Maintenance windows**: the [**maintenance windows**](maintenance-windows.md) that are active right now can be shown on the page, so your users know that the downtime is planned. See [how it works](../management/status-pages.md#maintenance-windows).
- **Server-side caching**: To improve performance, status pages are cached on the server-side. You can configure the cache duration to balance between performance and data freshness.
- **Monitor categories**: If you assign a [category](../management/http-monitors.md#category) to your monitors (e.g. a product or service name), the status page groups them into one section per category, each with its own aggregated status.
- **Display names**: If you give a [display name](../management/http-monitors.md#display-name) to a monitor, the status page shows that instead of the name of the monitor, so you can show a friendlier name to your users without changing the monitor.

!!!tip 

    You can **choose how you would like to manage** your status pages: via the _Web UI_, the _REST API_, or with a _YAML configuration_ file. For more information, please refer to the [**Status pages management**](../management/status-pages.md) section of the documentation.

![Status page configuration](../images/ui/create_status_page.webp){ loading=lazy }
