---
title: Managing status pages
description: "Configure the default and the custom status pages of Kuvasz on the web interface, in YAML or with the API, including their caching."
tags:
  - Status pages
  - Reference
---

## Management methods

=== "Web UI (recommended)"

    If you navigate to the Web UI of _Kuvasz_, you can create a new status page on the **Status pages** page, by clicking the "+ New status page" button in the page header.

    ![Creating a status page](../images/ui/create_status_page.webp)

=== "YAML (advanced)"

    ```yaml title="YAML status page reference"
    # Default status page configuration
    default-status-page: # (1)!
      public: true
      title: "Status - Kuvasz Uptime"
      custom-logo-url: "https://example.com/logo.png"
      custom-favicon-url: "https://example.com/favicon.png"
      theme-base: "SLATE"
    status-pages: # (2)!
      - title: "Example Status Page" # (3)!
        slug: "example-status" # (4)!
        public: true # (5)!
        custom-logo-url: "https://example.com/logo.png" # (6)!
        custom-favicon-url: "https://example.com/favicon.png" # (7)!
        monitors: # (8)!
          - "http:My monitor 1"
          - "http:My monitor 2"
          - "push:My backup 1"
          - "icmp:My ICMP Monitor"
          - "tcp:My TCP Monitor"
          - "dns:My DNS Monitor"
          - "docker:My Docker Monitor"
        categories: # (9)!
          - "Payments"
        display-categories: true # (10)!
        theme-base: "SLATE" # (11)!
      # ... other status pages
    ```

    1. The default status page has a special section in the YAML configuration, since you can only have one default status page. Also, it's only configurable from YAML, you can't create or modify it from the Web UI or through the API.
    2. The `status-pages` section contains a list of custom status pages.
    3. The `title` field is the title of the status page, it will be displayed in the browser tab and also on the page itself.
    4. The `slug` field is the URL slug of the status page, it will be used to access the page.
    5. The `public` field determines whether the status page is public or private.
    6. The `custom-logo-url` field is the URL of the custom logo to be displayed on the status page.
    7. The `custom-favicon-url` field is the URL of the custom favicon to be used for the status page.
    8. The `monitors` field is a list of monitors to be displayed on the status page. You can reference monitors by their type and name, in the format `<type>:<name>`, e.g., `http:My HTTP Monitor`, `push:My backup 1`, `icmp:My ICMP Monitor`, `tcp:My TCP Monitor`, `dns:My DNS Monitor`, `docker:My Docker Monitor`.
    9. The `categories` field is a list of monitor categories. Every monitor belonging to one of them is displayed on the page, in addition to the ones listed under `monitors`.
    10. The `display-categories` field decides whether the monitors are shown grouped into their categories. It only affects the rendering, not which monitors the page contains.
    11. The `theme-base` field is the gray palette of the page, one of `GRAY`, `SLATE`, `ZINC`, `NEUTRAL`, `STONE`, `VIOLET`, `MIDNIGHT`, `FROST`, `OCEAN`, `SAGE`, `MOCHA` or `ROSE`. It's `GRAY` when it's not set.

    !!!info "Consequences of describing your status pages as YAML"

        Be aware that if you define your status pages via _YAML_, you **cannot use the UI, or the API** to modify them, you can only view them there (read-only operations are permitted)!
    
        In this case _Kuvasz_ reads your YAML file on startup, compares the pages in there with the existing ones in the database, and uses the YAML file as the source of truth. 
    
        The same applies if you **used the UI or the API before** to manage your status pages, and you decide to switch to YAML: unless your YAML definition matches the existing status pages by their **slug**, existing status pages **could be deleted or modified**.

    **Restoring from a YAML backup**

    You can export your status pages from the UI under **Settings → Backup & Restore → Export status pages (YAML)**, or via `GET /api/v2/status-pages/export/yaml`. To restore that backup later, use **Settings → Backup & Restore → Import status pages (YAML)** or the `POST /api/v2/status-pages/import/yaml` API endpoint.

    !!!warning "Restoring a backup is destructive"

        The import reconciles your status pages: pages with the same **slug** will be **updated** with the values from the backup, pages that exist in the database but are **not in the backup** will be **deleted**, and pages in the backup that do not exist will be **created**.

        - Referenced monitors that no longer exist are **skipped** (with a warning) instead of failing the import, so import your monitors **before** your status pages when restoring everything. A reference that is **malformed** (not in the `<type>:<name>` format) is a different case and **fails** the whole import, so you can catch typos instead of silently dropping them.
        - Referenced **categories are always restored as they are**, even the ones no monitor belongs to at the moment, so the order in which you import your monitors and your status pages does not matter for them.
        - An **empty backup** (no `status-pages`, or an empty list) is treated as a **no-op**: it will **not** delete your existing status pages, guarding against accidentally uploading a truncated or wrong file. To remove the last status page, use the regular delete operation instead.
        - The import **does not** switch the status pages to read-only mode; you can keep managing them through the UI and API afterwards.
        - If your status pages are currently managed via YAML (read-only mode), the import is **disabled**: the endpoint returns **HTTP 405** and the dropdown item is greyed out. Manage them through your YAML configuration instead.

        Before importing, you can enable **Simulate only (dry run)** in the UI or pass `dryRun=true` to the API. This runs the import without persisting anything and reports exactly which status pages would be imported, which would be deleted, and which referenced monitors would be skipped, so you can review everything before committing to the import.

    **What happens if you add one or more status pages to your YAML file?**

    - If there is a status page in the database that is not in the YAML file, **it will be deleted**.
    - If there is a status page in the YAML file that is not in the database, **it will be created** and added to the database.
    - If there is a status page in both the YAML file and the database, and they have the same **slug**, the status page in the database **will be updated** with the values from the YAML file.

    **What happens if you provide an empty array for the status pages in the YAML file?**

    ```yaml
    status-pages: []
    ```

    In this case all status pages in the database **will be deleted**.

    **What happens if you remove the relevant properties from the YAML file?**

    By that we mean that your YAML file **doesn't contain the relevant property key** (i.e. `status-pages`), or it is **not explicitly set to an empty array** (see the example below).

    ```yaml
    # Watch out for the missing property value here. 
    # This is considered as a missing configuration, 
    # entries in the database will not be touched, 
    # external write to the status pages are allowed.
    status-pages:
    ```

    In this case all status pages in the database **will be kept** (i.e. the ones that were created before via YAML). This is especially useful if you want to **restore your status pages from your exported YAML backup**, but you want to manage them on the UI in the future.

    !!!danger "Changing a status page's slug"

        The status pages are identified by their slug, so you can change the title at any time. But **if you change the slug** of an existing status page in the YAML file, it will be treated as a new one, and the old one will be deleted.

=== "API (expert)"

    This section won't go into details about the API or about exact API calls, since it's **well documented and must be self-explanatory**. You can find more information about the available endpoints and their usage in the [**API documentation**](https://api-docs.kuvasz-uptime.dev).

    However, here are **a few of the most important** endpoints:

    - `GET /api/v3/status-pages` – List the status pages, page by page
    - `GET /api/v2/status-pages/{id}` – Get a specific status page by its ID
    - `POST /api/v2/status-pages` – Create a new status page
    - `PATCH /api/v2/status-pages/{id}` – Update an existing status page
    - `DELETE /api/v2/status-pages/{id}` – Delete a status page by its ID

## The default status page

The default status page is a special, built-in status page that **automatically includes all enabled monitors**. It cannot be deleted or created manually, but you can unpublish it (i.e. make it private) if you don't want to use it.

!!! warning "Up to 100 monitors"

    The default status page is only available as long as you have **100 enabled monitors or fewer**. A page with more monitors than that would be too slow to load and too long to read. Above 100, the default status page can't be opened at all, not even if it's public or you're logged in: `/status` and `/api/v2/status-pages/0/details` answer with _404 Not Found_, and the list of the status pages on the Web UI shows it as unavailable. Create [custom status pages](#custom-status-pages) with the monitors or the categories that you want to show instead. The limit can't be changed.

### Title

<!-- md:version 3.1.0 -->
<!-- md:default `System status` -->
<!-- md:type string -->
<!-- md:yaml_prop `title` -->

=== "YAML"

    ```yaml hl_lines="3"
    default-status-page:
      # ...
      title: "Your desired title"
      # ...
    ```

=== "ENV"

    ```bash
    DEFAULT_STATUS_PAGE_TITLE=Your desired title
    ```

The **visible title** of the default status page, it will be displayed in the browser tab and also on the page itself.

### Public access

<!-- md:version 3.1.0 -->
<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `public` -->

=== "YAML"

    ```yaml hl_lines="3"
    default-status-page:
      # ...
      public: false
      # ...
    ```

=== "ENV"

    ```bash
    PUBLISH_DEFAULT_STATUS_PAGE=false
    ```

Determines whether the default status page is **publicly accessible** or not. If set to `false`, only authenticated users will be able to access it. With more than 100 enabled monitors, the default status page is [not available](#the-default-status-page) at all, whatever this setting is.

### Custom logo URL

<!-- md:version 3.1.0 -->
<!-- md:type string -->
<!-- md:yaml_prop `custom-logo-url` -->

=== "YAML"

    ```yaml hl_lines="3"
    default-status-page:
      # ...
      custom-logo-url: "https://example.com/logo.png"
      # ...
    ```

=== "ENV"

    ```bash
    DEFAULT_STATUS_PAGE_LOGO_URL=https://example.com/logo.png
    ```

The URL of the **custom logo** to be displayed on the default status page, next to the title. If not set, the default _Kuvasz_ logo will be used.

### Custom favicon URL

<!-- md:version 3.1.0 -->
<!-- md:type string -->
<!-- md:yaml_prop `custom-favicon-url` -->

=== "YAML"

    ```yaml hl_lines="3"
    default-status-page:
      # ...
      custom-favicon-url: "https://example.com/favicon.png"
      # ...
    ```

=== "ENV"

    ```bash
    DEFAULT_STATUS_PAGE_FAVICON_URL=https://example.com/favicon.png
    ```

The URL of the **custom favicon** to be used for the default status page. If not set, the default _Kuvasz_ favicon will be used.

### Display categories

<!-- md:version 4.4.0 -->
<!-- md:default `true` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `display-categories` -->

=== "YAML"

    ```yaml hl_lines="3"
    default-status-page:
      # ...
      display-categories: false
      # ...
    ```

=== "ENV"

    ```bash
    DEFAULT_STATUS_PAGE_DISPLAY_CATEGORIES=false
    ```

Whether the default status page **displays its monitors grouped into their categories**. Turning it off shows a single, ungrouped list instead. It only affects the rendering, see the [same setting](#display-categories_1) of the custom status pages for the details.

### Gray palette

<!-- md:version 4.5.0 -->
<!-- md:default `GRAY` -->
<!-- md:type enum: `GRAY`, `SLATE`, `ZINC`, `NEUTRAL`, `STONE`, `VIOLET`, `MIDNIGHT`, `FROST`, `OCEAN`, `SAGE`, `MOCHA`, `ROSE` -->
<!-- md:yaml_prop `theme-base` -->

=== "YAML"

    ```yaml hl_lines="3"
    default-status-page:
      # ...
      theme-base: "SLATE"
      # ...
    ```

=== "ENV"

    ```bash
    DEFAULT_STATUS_PAGE_THEME_BASE=SLATE
    ```

The **gray palette** of the default status page, see the [same setting](#gray-palette_1) of the custom status pages for the possible values.

## Custom status pages

You can create **multiple custom status pages**, each with its own configuration and set of monitors. Custom status pages can be created, modified, and deleted via the _Web UI_, the _REST API_, or by defining them in the _YAML_ configuration file.

### Title

<!-- md:version 3.1.0 -->
<!-- md:flag required -->
<!-- md:type string -->
<!-- md:yaml_prop `title` -->

The **visible title** of the custom status page, it will be displayed in the browser tab and also on the page itself.

### Slug

<!-- md:version 3.1.0 -->
<!-- md:flag required -->
<!-- md:type string -->
<!-- md:yaml_prop `slug` -->

The **URL slug** of the custom status page, it will be used to access the page. The full URL will be in the format: `http(s)://<your-domain-or-ip>/status/<slug>`. The slug **must be unique** among all status pages and can contain only lowercase letters, numbers, hyphens (`-`), and underscores (`_`), maximum length is 50 characters.

### Public access

<!-- md:version 3.1.0 -->
<!-- md:default `false` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `public` -->

Whether the custom status page is **publicly accessible** or not. If set to `false`, only authenticated users will be able to access it.

### Custom logo URL

<!-- md:version 3.1.0 -->
<!-- md:type string -->
<!-- md:yaml_prop `custom-logo-url` -->

The URL of the **custom logo** to be displayed on the custom status page, next to the title. If not set, the default _Kuvasz_ logo will be used.

### Custom favicon URL

<!-- md:version 3.1.0 -->
<!-- md:type string -->
<!-- md:yaml_prop `custom-favicon-url` -->

The URL of the **custom favicon** to be used for the custom status page. If not set, the default _Kuvasz_ favicon will be used.

### Monitors

<!-- md:version 3.1.0 -->
<!-- md:default empty -->
<!-- md:type list -->
<!-- md:yaml_prop `monitors` -->

A list of **monitors to assign** to the status page. It can be combined with [**Categories**](#categories) below, in which case the page shows both.

If you're using YAML, or the API, the format is `"{type}:{name}"`, where `type` is the alias of the monitor's type, and `name` is the name of the monitor. The supported types are `http`, `push`, `icmp`, `tcp`, `dns` and `docker`. Example: `http:My HTTP Monitor`, `push:My backup 1`, `icmp:My ICMP Monitor`, `tcp:My TCP Monitor`, `dns:My DNS Monitor`, `docker:My Docker Monitor`.

!!!tip

    You can add/keep **disabled monitors in the list**, but they will not be visible on the status page. This is useful if you want to enable them later without modifying the status page's configuration.

### Categories

<!-- md:version 4.4.0 -->
<!-- md:default empty -->
<!-- md:type list -->
<!-- md:yaml_prop `categories` -->

A list of [**monitor categories**](http-monitors.md#category) to assign to the status page. Every monitor belonging to one of them is displayed, so you can describe a page once and let it follow your monitors as you add, re-tag or remove them.

The two selectors are **additive**: the page shows the monitors listed under [**Monitors**](#monitors) **plus** every monitor of the categories listed here. A monitor picked up by both ways is displayed only once.

```yaml title="A page combining the two selectors"
status-pages:
  - title: "Platform"
    slug: "platform"
    monitors:
      - "http:Landing page" # (1)!
    categories:
      - "Payments" # (2)!
      - "Search"
```

1. A single, uncategorized monitor, pinned to the page explicitly.
2. Every monitor of the _Payments_ and _Search_ categories, whichever they happen to be at the moment.

!!!tip "Categories that are not in use"

    A category that **no monitor belongs to** is perfectly valid: it is kept as you configured it and simply adds nothing to the page for now. As soon as you tag a monitor with it, that monitor shows up. This means you can prepare a page before its monitors exist, and that emptying a category does not silently rewrite your configuration.

### Display categories

<!-- md:version 4.4.0 -->
<!-- md:default `true` -->
<!-- md:type boolean -->
<!-- md:yaml_prop `display-categories` -->

Whether the page **displays its monitors grouped into their categories**, each group with its own aggregated status. Turn it off to show a **single, ungrouped list** instead.

This is a **display-only switch**. It changes nothing about which monitors the page contains or how their statuses are calculated: the [**categories**](#categories) still select monitors, monitors keep the categories they inherit, and the per-category statuses are still returned by the API and the MCP server. It only decides what the visitors of the page get to see.

It is useful when you group your monitors for your own sake — to select them onto pages and into maintenance windows — but you'd rather not reveal that internal structure publicly.

### Gray palette

<!-- md:version 4.5.0 -->
<!-- md:default `GRAY` -->
<!-- md:type enum: `GRAY`, `SLATE`, `ZINC`, `NEUTRAL`, `STONE`, `VIOLET`, `MIDNIGHT`, `FROST`, `OCEAN`, `SAGE`, `MOCHA`, `ROSE` -->
<!-- md:yaml_prop `theme-base` -->

The **gray palette** of the page: the tint of its backgrounds, borders and secondary texts, in both the dark and the light mode. The possible values are `GRAY` (blue-tinted, the default), `SLATE`, `ZINC`, `NEUTRAL` and `STONE`, and the more tinted `VIOLET` (purple), `MIDNIGHT` (navy), `FROST` (blue-teal), `OCEAN` (teal), `SAGE` (green), `MOCHA` (brown) and `ROSE` (pink). The tint of the latter ones is the strongest in the dark mode. The pages that were created before this setting existed got the default one.

A status page always uses its own palette: the appearance preferences you pick on the _Settings_ page of the Web UI only style the Web UI itself, in your own browser.

!!! tip "Using your own domain"

    If you want to use an address like `status.your-domain.com` for your status pages, see the [**recipe with a reverse proxy**](examples.md#exposing-status-pages-on-subdomains-behind-a-reverse-proxy).

## Maintenance windows

<!-- md:version 4.1.0 -->

A status page shows a [**maintenance window**](maintenance-windows.md) under _Ongoing maintenance_, with its name, its description and its time, if all of these are true:

- the window is **active right now**,
- it affects at least one monitor of the page,
- its [**Show on status pages**](maintenance-windows.md#show-on-status-pages) setting is turned on. It's off by default.

The monitors in maintenance are marked on the page in any case, even if the window itself is hidden.

The windows that **start in the next 24 hours** are not shown on the page, but you can get them from the API: they are in the `upcomingMaintenanceWindows` field of the details of the status page (`GET /api/v2/status-pages/{id}/details`).

!!! tip "Not there yet?"

    The status pages are [cached](#caching), so it can take a few minutes (5 by default) until a maintenance window appears on the page, or disappears from it.

## Caching

<!-- md:version 3.1.0 -->

!!! info 
    
    The cache of the status pages is only configurable via _YAML_ or through _environment variables_.

Every status page is **cached on the server-side** by default, to improve performance and reduce server load. The default configuration should be sufficient for most use cases, but if you want to fine-tune it, you can do so by modifying the following settings.

### Configuration reference and default values

=== "YAML"

    ```yaml
    micronaut:
      caches:
        default-status-page:
          expire-after-write: PT5M # (1)!
        status-pages:
          expire-after-write: PT5M # (2)!
          maximum-size: 20 # (3)!
    ```

    1. The lifetime of the cache for the **default status page** in ISO-8601 duration format. Default is `PT5M` (5 minutes).
    2. The lifetime of the cache for **custom status pages** in ISO-8601 duration format. Default is `PT5M` (5 minutes).
    3. The maximum number of custom status pages to be cached. Default is `20`, which should be sufficient for most use cases. If you have more than 20 custom status pages, you can increase this value, but keep in mind that it might have a negative impact on overall performance.

=== "ENV"

    ```bash
    DEFAULT_STATUS_PAGE_CACHE_EXPIRES_AFTER=PT5M # (1)!
    STATUS_PAGE_CACHE_EXPIRES_AFTER=PT5M # (2)!
    STATUS_PAGE_CACHE_MAX_SIZE=20 # (3)!
    ```

    1. The lifetime of the cache for the **default status page** in ISO-8601 duration format. Default is `PT5M` (5 minutes).
    2. The lifetime of the cache for **custom status pages** in ISO-8601 duration format. Default is `PT5M` (5 minutes).
    3. The maximum number of custom status pages to be cached. Default is `20`, which should be sufficient for most use cases. If you have more than 20 custom status pages, you can increase this value, but keep in mind that it might have a negative impact on overall performance.
