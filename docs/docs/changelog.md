---
description: "Every release of Kuvasz, the open-source uptime monitor, with its new features, improvements, bug fixes and security fixes."
---

!!! question "Make your voice heard!"

    There is a **short questionnaire about Kuvasz** in general, which you can fill out anonymously. It takes only a few minutes, and your feedback is highly appreciated as it helps me to focus on the most important features and improvements in the future. You can find it [**here**](https://forms.gle/Lb1q6CmW8eUgVbNr9).

    _Thanks, Adam_

## 4.12.2 <small>2027-01-02</small> { id="4.12.2" data-toc-label="4.12.2" }

### Fixes

- **SSL checks of hosts with an underscore**: if the host of a URL contained e.g. an underscore, the SSL check tried to connect to the machine of _Kuvasz_ instead. The certificate is reported as invalid now, because the host name can't be resolved.

### Security

- **Slow sites can't block the other checks anymore**: a few monitored sites that answered the [**SSL check**](management/http-monitors.md#ssl-check-enabled) extremely slowly could stop the checks of every monitor, without any alert. Thanks to [**@Cosmess**](https://github.com/Cosmess) for the report!

## 4.12.1 <small>2027-01-01</small> { id="4.12.1" data-toc-label="4.12.1" }

### Fixes

- **Reinstalling the Helm chart with its bundled database**: if you didn't set `postgresql.auth.password`, _Kuvasz_ couldn't open its old data after you uninstalled the chart and installed it again. It works now ([**details**](setup/helm-deployment.md#uninstalling)).

## 4.12.0 <small>2026-12-31</small> { id="4.12.0" data-toc-label="4.12.0" }

### Improvements

- **The notifications tell why a monitor is DOWN**: _Slack_, _Discord_, _Telegram_, _Microsoft Teams_, _Pushover_, _Apprise_ and _PagerDuty_ show the reason now too, including the error message that a [**push monitor**](management/push-monitors.md#failure) gets from your job. So far, only the emails, the webhooks and the logs had it ([#641](https://github.com/kuvasz-uptime/kuvasz/issues/641)).
- **Easier to understand reasons**: the most common errors have a short, translated text now, e.g. `The connection was refused`. If you search for the old texts in your webhooks or logs, check the [**upgrade notes**](upgrade-notes.md#the-texts-of-the-errors-have-changed).

### Fixes

- **Webhook examples in the documentation**: the examples used `escape(strategy="js")`, which creates an invalid _JSON_ payload if the message contains e.g. an apostrophe or an accented letter. If you copied one of them, replace it with `escape(strategy="json")` ([**examples**](management/integrations.md#webhook-examples)).
- **Clear errors from the MCP server**: if an AI assistant referenced a monitor or an integration in a wrong format, it only got a `message must not be empty` error. It gets the real reason now, and the tools describe the expected format too ([**details**](features/mcp-server.md#maintenance-windows)).

### Security

- **Sensitive URLs in the logs and the notifications**: if an HTTP monitor with a [**sensitive URL**](management/http-monitors.md#sensitive-url) was redirected, the target of the redirect could show up in the logs, or, if it was malformed, in the incidents and the notifications too. It's hidden now.
- **Sensitive URLs in the errors**: the host of a [**sensitive URL**](management/http-monitors.md#sensitive-url) could also show up in the reason of a DOWN monitor or an invalid certificate, e.g. if the connection failed. The reason never contains it now.
- **Changed DNS records on Discord and Microsoft Teams**: a [**changed DNS record**](management/dns-monitors.md#drift-detection) that contains e.g. `@everyone` can't notify a whole _Discord_ channel anymore, and it can't show up as a misleading link either.
- **The Docker image is signed**: you can check that the image was really published by _Kuvasz_ ([**details**](setup/installation.md#verifying-the-signature-of-the-image)).

## 4.11.1 <small>2026-12-22</small> { id="4.11.1" data-toc-label="4.11.1" }

### Fixes

- **Copying the heartbeat URL of a push monitor**: the copy button of the push monitor form didn't work when _Kuvasz_ was opened over plain HTTP. It works now, and a notification confirms the copy, or shows the URL to copy by hand if the browser refuses it.

### Security

- **Updated dependencies**: some dependencies are updated to versions that fix known vulnerabilities.

## 4.11.0 <small>2026-12-19</small> { id="4.11.0" data-toc-label="4.11.0" }

### 🛡️ Closing the gaps

_Kuvasz_ has always been built with security in mind, so this release aims to close only a few edge cases and small gaps, and there are some new optional settings too.

You don't need to change anything, unless you embed the _Web UI_ in another website. In that case, check the [**upgrade notes**](upgrade-notes.md#upgrade-to-v4110) first.

### Security

- **Protection against cross-site requests**: a low-severity edge case that only affected the _YAML_ import: another website could make the browser of a logged in user send an import to _Kuvasz_. Such requests are rejected now. Nothing needs to be configured, and API clients are not affected.
- **Protection against clickjacking**: other websites can't embed the _Web UI_ in a frame anymore. The public status pages can still be embedded anywhere ([**upgrade notes**](upgrade-notes.md#the-web-ui-cant-be-embedded-in-other-websites)).
- **Fewer details in the errors**: the API doesn't show the details of database errors anymore. The message has an error ID instead, which helps to find the details in the logs.
- **Logging failed authentications**: failed logins and wrong API keys can be logged, so tools like fail2ban can block an address after too many attempts ([**details**](setup/configuration.md#logging-failed-authentications)).
- **Unused technical endpoints are turned off**: a few endpoints of the framework that _Kuvasz_ doesn't use can't be reached anymore, not even with the API key ([**upgrade notes**](upgrade-notes.md#unused-technical-endpoints-are-turned-off)).
- **HTTP Basic authentication is turned off**: the API and the _Web UI_ no longer accept the admin username and password in an `Authorization: Basic ...` header. It was never documented, the API key and the login form work as before ([**upgrade notes**](upgrade-notes.md#http-basic-authentication-is-turned-off)).
- **Read-only mode for the MCP server**: AI assistants can be limited to reading your data, so a text from a monitored system can't make them change or delete anything in _Kuvasz_ ([**details**](features/mcp-server.md#texts-from-the-monitored-systems)).
- **Fewer vulnerabilities in the Docker image**: the image gets the latest security fixes of _Alpine Linux_ at each release, and it no longer contains fonts and tools that _Kuvasz_ doesn't use.

## 4.10.1 <small>2026-12-17</small> { id="4.10.1" data-toc-label="4.10.1" }

### Improvements

- **The Helm chart is on Artifact Hub**: you can find the [**official chart**](https://artifacthub.io/packages/helm/kuvasz-uptime/kuvasz-uptime) on _Artifact Hub_ now, with its documentation, its versions, and the description of its options.
- **The Helm chart checks your values**: _Helm_ stops with a clear error before an install or an upgrade if one of your values has a wrong type, or isn't one of the possible options. Before, such a mistake could go unnoticed, e.g. `auth.enabled: "false"` (with quotes) left the authentication turned on. If you have a value like this, the upgrade stops until you fix it, and nothing changes in your cluster in the meantime. Options that the chart doesn't know are still ignored. Check the [**Helm deployment guide**](setup/helm-deployment.md#configuration-reference) for the most common mistakes.

- **Easier to read Web UI**: _Tabler UI_ has been bumped to **1.8.4**, which makes the gray texts (e.g. the headers of the tables, the badges and the help texts under the fields) easier to read, and shows more clearly which element you're on when you move around with the keyboard.

### Security

- **Signed Helm chart**: every new version of the chart is signed with _Cosign_, so you can [**check**](setup/helm-deployment.md#verifying-the-signature-of-the-chart) that it was really published by the release workflow of _Kuvasz_.

### Fixes

- **An option of the Helm chart that could never work was removed**: the chart suggested setting `image.platform` on ARM-based systems, but _Kubernetes_ doesn't have such a setting for a container. You don't need it: the image supports both `amd64` and `arm64`, and _Kubernetes_ downloads the right one on its own. If you still have it in your values, it's ignored.
- **Some templates failed on empty texts**: the `first` and `last` filters stopped a template with an error if their text was empty, e.g. the monitor name in the notification of a maintenance window, or a meta value without a value. Such a webhook wasn't sent, and such a monitor couldn't be saved. They give an empty text now.

## 4.10.0 <small>2026-12-10</small> { id="4.10.0" data-toc-label="4.10.0" }

### Features

- **Heartbeat history for push monitors**: a push monitor can keep a [**history of its heartbeats**](features/push-monitoring.md#heartbeat-history) now. When you turn it on (it's off by default), _Kuvasz_ stores every heartbeat and failure it receives, with the error message of the failures, every missed heartbeat, and when the monitor was disabled and enabled again. The monitor's page shows them in a list, and on a chart of how long after the previous signal each one arrived, compared with the heartbeat interval and the grace period, for the period or the range you choose. So you can see whether your job ran on time, ran late, failed, or didn't run at all, and whether its interval and grace period are right. The history is kept for as long as the [metrics data](setup/configuration.md#latency-data-retention) (7 days by default). You can also get it from the API (`GET /api/v3/push-monitors/{id}/heartbeats`) and from the MCP server (`list-push-monitor-heartbeats`).
- **Meta values for the monitors**: every monitor can have its own [**meta values**](management/managing-monitors/index.md#meta-values) now, i.e. keys with values, e.g. the customer it belongs to, its environment, or the host it checks. You can set them on the _Web UI_, in your _YAML_ file (`meta-values`), with the API and with the MCP server (`metaValues`). They can be used in two places:
    - In the **templates of your webhooks**, as `{{ ctx.metaValues.customer }}`, so one webhook can send e.g. the customer of each monitor along with its notifications. A missing key renders as an empty text, and the default message of the webhooks doesn't contain the meta values, so nothing is sent that you didn't ask for ([#559](https://github.com/kuvasz-uptime/kuvasz/issues/559)).
    - In the **target of the monitor**: the URL and the values of the request headers of an HTTP monitor, the host of an ICMP, TCP or DNS monitor, and the container of a Docker monitor can be a template now, e.g. `url: "https://{{ metaValues.host }}/health"`. This way, many monitors in your _YAML_ file can share the same settings with an anchor, and only differ in their host, which wasn't possible so far, as YAML can't change a part of a text ([#550](https://github.com/kuvasz-uptime/kuvasz/issues/550)). The templates are checked when you save the monitor, so e.g. a typo in a key is reported right away, and the details page, the API and the MCP server show the result. Check the [**common documentation**](management/managing-monitors/index.md#same-settings-different-hosts) for an example.

     If the value of a request header already contained `{{`, `{%` or `{#`, it's read as a template now, check the [**upgrade notes**](upgrade-notes.md#upgrade-to-v4100) for what to do.

- **Exporting the incidents as CSV**: the _Incidents_ page has an _Export_ button now, which downloads **every incident that matches the filters**, with the details of their monitors, e.g. its ID, its name and its target (the URL, the host or the container it checks, but never a [sensitive URL](management/http-monitors.md#sensitive-url)). You can get the same file from the API (`GET /api/v3/incidents/export/csv`). Check the [**documentation**](features/incidents.md#exporting-incidents) for the columns of the file ([#596](https://github.com/kuvasz-uptime/kuvasz/issues/596)).
- **New filters for the incidents**: on the _Incidents_ page, you can choose a **custom range** between two dates instead of a period, the same way as on the charts, and you can also list the incidents of the **disabled monitors**, which were only shown so far if you filtered for the ID of the monitor. Both of them are available in the v3 API too (`from` and `to`, `includeDisabled`). Check the [**documentation**](features/incidents.md#incident-list) for all the filters.
- **Checking the delegation of a domain**: a DNS monitor can read the **AUTHORITY** and **ADDITIONAL** sections of the answers too, not only the ANSWER section, if you turn on [**include all sections**](management/dns-monitors.md#include-all-sections) (`include-all-sections` in your _YAML_ file, `includeAllSections` in the API and the MCP server). This way you can ask a nameserver of the parent zone, e.g. `e.gtld-servers.net` for a `.com` domain, whether it sends your domain to the right nameservers (the `NS` records), with the right addresses (the glue records). It's off by default, and the existing monitors work the same way as before ([#614](https://github.com/kuvasz-uptime/kuvasz/issues/614)).

### Improvements

- **Simpler monitor ID filter**: the monitor ID filter of the _Incidents_ page is a simple text field now, without the buttons that changed the ID one by one.

### Security

- **Stricter rules for hosts and containers**: the host of an ICMP, TCP or DNS monitor, and the container of a Docker monitor **can't be empty, start with a hyphen (`-`), or contain spaces or control characters** now. Such a value could never be a valid target, and a host starting with `-` could even be read as an option by the `ping` command, which also gets a `--` before the host now, so the host is never read as an option. The existing monitors keep working: a value that was saved before is only checked again when you change it (or the meta values, if it's a template), and the checks of the monitor report it if it can't be used.

### Fixes

- **IPv6 addresses written the short way didn't match**: an `EXACT` matcher of a DNS monitor on an `AAAA` record only matched if every group of the address was written out (`2001:db8:0:0:0:0:0:1`), so the short form that `dig` prints (`2001:db8::1`) never matched. Both forms match now.
- **A sensitive URL could show up in the notifications**: a few URLs were accepted, but couldn't be used for the checks, e.g. one with a `%` that isn't followed by two hexadecimal digits (like `?discount=50%off`, instead of `50%25off`). Every check of such a monitor failed with an error that contained the **whole URL**, even if it was marked as [sensitive](management/http-monitors.md#sensitive-url), and this error was sent in the notifications. Such a URL is rejected now when you save the monitor. If you already have one, nothing breaks when you upgrade, but its checks fail with an error that doesn't contain the URL, until you fix it.
- **Abandoned header changes came back on the Web UI**: if you added or removed a request header or an expected header in the form of an HTTP monitor, and closed the form without saving, the changes showed up again the next time you opened the form, until you reloaded the page. The form starts from the saved headers now.
- **Deleting from a list didn't work on iPhones and iPads**: on iOS and iPadOS, in every browser, the "Are you sure?" dialog of deleting a monitor, a status page or a maintenance window from its list froze the page. None of its buttons did anything, and the only way out was to reload the page. The dialog works on these devices now ([#607](https://github.com/kuvasz-uptime/kuvasz/issues/607)).
- **An old incident of a disabled monitor was listed in every period**: if a monitor was disabled during an incident, the incident was never resolved, so when you filtered for the ID of the monitor, it was listed even if the chosen period started long after the monitor was disabled. Such an incident counts as open until its last update now.
- **A YAML backup could be outdated**: if you downloaded the YAML backup of your monitors, status pages or maintenance windows twice within a minute, your browser could give you the first file again, without the changes you made in the meantime. Every download contains the current state now.
- **The YAML backups left temporary files behind**: every time you downloaded a YAML backup, a copy of it stayed in the `/tmp` folder of _Kuvasz_. These files are deleted now as soon as the backup is downloaded.

## 4.9.0 <small>2026-11-29</small> { id="4.9.0" data-toc-label="4.9.0" }

!!! warning "Only for the Helm chart with its bundled database"

    The change of the _PostgreSQL_ version below **only affects you if you use the Helm chart with the database it deploys** (`postgresql.enabled: true`, the default). In that case, upgrading the chart **upgrades your database from PostgreSQL 18 to 19** on its own, so **make a backup** (e.g. a snapshot of its volume) before you do it. Check the [**Helm deployment guide**](setup/helm-deployment.md#upgrading-the-bundled-postgresql) for the details.

    If you use _Docker Compose_, or your own _PostgreSQL_ (with _Docker Compose_ or with the Helm chart), **nothing changes for you**, and you don't have to do anything. If you use the bundled database of _Docker Compose_, you can still get the same upgrade **for free**, see below.

### Improvements

- **PostgreSQL 19 in the Helm chart** (only with its bundled database): the bundled database of the chart uses the `pgautoupgrade/pgautoupgrade:19-trixie` image now, instead of `18-alpine`. When you upgrade the chart, the database upgrades your existing data to the new version on its own. You don't have to do anything else, and the database keeps running as a non-root user. The image is now based on _Debian_, instead of _Alpine_, because the `postgres` user of this image has the same ID (`999`) as the user the chart runs the database with. The automatic upgrades only work with this user, so this way, the **later major versions** of _PostgreSQL_ will only need a new image tag too. Since the two image types sort text differently, the upgrade rebuilds the indexes of the database, and the monitors are sorted a little bit differently on the database level (e.g. lowercase and uppercase names are mixed now). The _Web UI_ already sorted them this way, so you won't see a difference there. If you've set `postgresql.image.tag` yourself, or you run `helm upgrade` with `--reuse-values`, the old image is kept, so change the tag to `19-trixie` to get the new version. Only change it together with the upgrade to a new major version (from 18 to 19), and never switch between `alpine` and `trixie` on the same major version. If you've set your own user in `postgresql.securityContext`, the upgrade won't work with it, check the [**Helm deployment guide**](setup/helm-deployment.md#upgrading-the-bundled-postgresql) for the fix. With an external database (`postgresql.enabled: false`), the chart doesn't deploy any database, so nothing changes.
- **Safer database upgrades in the Helm chart** (only with its bundled database): the bundled database has a startup probe now, which gives the upgrade to a new major version of _PostgreSQL_ up to 30 minutes. Before, _Kubernetes_ could restart the database in the middle of a long upgrade, and an interrupted upgrade doesn't let the database start until its half-finished data is removed by hand.
- **PostgreSQL 19 in the Docker Compose example** (only for new installations): the [**Docker Compose file**](setup/installation.md#2-docker-compose-file) and the install script use the `pgautoupgrade/pgautoupgrade:19-trixie` image now, the same one as the Helm chart. Your existing installation **isn't affected** at all, as your own copy of the file doesn't change, and you don't have to do anything. However, you can get the **same automatic upgrade for free**: change the image of the `kuvasz-db` service in your `docker-compose.yml` from `pgautoupgrade/pgautoupgrade:18-alpine` to `pgautoupgrade/pgautoupgrade:19-trixie`, and run `docker compose up -d`. Your data is upgraded to _PostgreSQL_ 19 when the database starts, and its indexes are rebuilt. Make a **backup** first, and if you've added a `user:` to the service, don't change it in the same step. Check the [**related guide**](setup/installation.md#upgrading-the-database) for the details. The file also comes with the settings to run the database as a **non-root user**, and with the **official PostgreSQL image** as an alternative, both commented out. Check the [**comparison of the two images**](setup/installation.md#choosing-the-database-image) to see which one fits you better (it applies to the Helm chart too).
- **A non-root database with the install script**: if you choose to run _Kuvasz_ as a non-root user in the [**install script**](setup/installation.md#interactive-install-script), the bundled database runs as a non-root user too (`999:999`, the `postgres` user of its image, which its automatic upgrades need), without any capabilities.

### Fixes

- **The bundled database of the Helm chart didn't start without persistence**: if you set `postgresql.persistence.enabled` to `false`, _Kubernetes_ couldn't create the pod of the database, because the volume of its data was missing. The chart uses a temporary (`emptyDir`) volume for it now, so the database starts, but it loses its data every time its pod is deleted. Check the [**Helm deployment guide**](setup/helm-deployment.md#persistent-storage) for the details.

## 4.8.1 <small>2026-11-21</small> { id="4.8.1" data-toc-label="4.8.1" }

### Security

- **Security fixes from the base image**: the Docker image is built on the latest version of its base image now, which contains the latest security fixes.

### Improvements

- **Dependency updates**: the third-party dependencies are updated to their latest versions, including Micronaut 5.2.7 and jOOQ 3.21.10.

## 4.8.0 <small>2026-11-16</small> { id="4.8.0" data-toc-label="4.8.0" }

### Features

- **Display names for the monitors**: every monitor can have an optional [`display-name`](management/http-monitors.md#display-name) now, which is shown **instead of its name** on the _Web UI_, on the status pages and in the notifications. Unlike the name, it doesn't have to be unique, and you can change it at any time. This is especially useful if you manage your monitors in a _YAML_ file: so far, the only way to change how a monitor was shown was to rename it, but a renamed monitor is a new one, so the old one was deleted with its **whole history**. Now you can keep the name, and change only the display name. The _Web UI_ still shows the name next to the display name, because the _YAML_ file, the status pages and the maintenance windows refer to the monitor by its name. The display name is also available in the API (`displayName`) and in the backups, the search by name finds it too, and the webhooks get a new `monitorLabel` field, which holds the display name, or the name if the monitor has no display name ([#590](https://github.com/kuvasz-uptime/kuvasz/issues/590)).
- **Sender name for the email integration**: an email integration can have a [`from-name`](management/integrations.md#from-name) now, which is shown as the **display name of the sender** in the "From" field of the notifications. If you don't set it, nothing changes: the address is used as the name, as before. The name is also returned by the API (`fromName`) and shown on the Integrations page.
- **More HTTPRoutes in the Helm chart**: the chart can create more Gateway API routes with `extraHttpRoutes`, besides the one in `httpRoute`. This way, you can expose _Kuvasz_ on more Gateways with different rules. For example, it can serve everything on an internal Gateway, and **only a status page** on a public one. Check the [**Helm deployment guide**](setup/helm-deployment.md#additional-httproutes) for an example ([#589](https://github.com/kuvasz-uptime/kuvasz/issues/589)).

### Fixes

- **The HTTPRoute of the Helm chart was always out of sync in Argo CD**: _Kubernetes_ fills in the `group` and `kind` fields of the route's backend and Gateway, even if they are not set. The chart didn't set them, so tools that compare the chart with what is actually running in the cluster (like _Argo CD_) always saw a difference. The chart sets these fields now for the backend, and for the default Gateway (used when `httpRoute.parentRefs` is empty). Nothing changes in your cluster. If you set your own values for the route, like `httpRoute.parentRefs` or `httpRoute.extraRules`, check the [**Helm deployment guide**](setup/helm-deployment.md#gateway-api-httproute) for the fields to add to them ([#587](https://github.com/kuvasz-uptime/kuvasz/issues/587)).
- **The Helm chart changed the admin password on every upgrade**: if you didn't set `auth.adminUser` or `auth.adminPassword`, the chart created new random values for them every time you ran `helm upgrade`. So the credentials you got after the install stopped working, and the pod restarted on every upgrade. Now the chart creates them only once, and keeps them on upgrades. If you use a tool that creates the manifests with `helm template` (like _Argo CD_), the chart can't read the existing values, so set them yourself, or use your own Secret. Check the [**Helm deployment guide**](setup/helm-deployment.md#admin-credentials) for the details ([#588](https://github.com/kuvasz-uptime/kuvasz/issues/588)).
- **The minimum Helm version was wrong in the documentation**: the [**Helm deployment guide**](setup/helm-deployment.md#prerequisites) said that you need Helm 4, and the README of the chart said Helm 3.2.0. The chart is published to an OCI registry, and Helm can install charts from there without extra settings only from version 3.8.0. So the minimum version is **Helm 3.8.0** now in both places, and Helm 4 works too.

## 4.7.0 <small>2026-11-06</small> { id="4.7.0" data-toc-label="4.7.0" }

### Features

- **More than one recipient for an email integration**: the [`to-address`](management/integrations.md#to-address) of an email integration can have **several addresses** now, either as a list in your _YAML_ file, or as one value with the addresses separated by commas (handy for environment variables). By default, every recipient gets an email of their own, so they don't see each other's addresses, and one wrong address doesn't stop the others from getting the email. If you'd rather like to send one email with every recipient in its "To" field, disable the new [`separate-emails`](management/integrations.md#separate-emails) option. Your existing email integrations keep working without any change. In the API response of the integrations, the new `toAddresses` field lists the recipients, and `separateEmails` shows how they get the emails. The `toAddress` field is deprecated: it still works, and it contains every recipient, separated by commas.

### Fixes

- **Sending emails without encryption was not possible**: the documentation said that the `SMTP` [**transport strategy**](setup/configuration.md#transport-strategy) sends emails without encryption, but it actually switches to an encrypted connection (STARTTLS) whenever the mail server offers it. So, if your mail server offered encryption with a self-signed certificate, or with one from your own certificate authority, _Kuvasz_ did not trust it, and failed to start. If you want to send emails **without encryption**, even if the server offers it (e.g. on a local network), use the new `SMTP_PLAIN` transport strategy. The `SMTP` one works as before, and its documentation is fixed too ([#577](https://github.com/kuvasz-uptime/kuvasz/issues/577)).

## 4.6.0 <small>2026-10-25</small> { id="4.6.0" data-toc-label="4.6.0" }

### 🚀 To Infinity and Beyond!

![Monitors, Woody!](https://i.imgflip.com/b3t531.jpg)

This release brings **significant performance improvements**. For the average user (with a few hundred monitors), _Kuvasz_ was already blazingly fast, but there were a few warning signs, especially around the UX. Leaving out pagination and proper filtering from the UI and the API was a deliberate decision at the beginning, to keep everything as simple as possible. However, being fast and usable with 100 monitors doesn't mean that it also works with 5,000.

This time, _Kuvasz_ (and the PostgreSQL database under it) was benchmarked under really heavy load (the benchmark is publicly available in the repository) to make sure that it can handle enterprise-grade volumes too. The result is a proper [**sizing guide**](setup/sizing.md), which also summarizes the findings of these initial benchmarks and how they were run.

From now on, it doesn't matter whether you have 5 or 5,000 monitors: everything will be as snappy as possible. And a hint: _Kuvasz_ won't be hungry either. With **up to 1,000 monitors, the default setup works without any problem**, and if you'd like to run 5,000 monitors, 1.5 GB of memory dedicated to it is more than enough!

!!!warning "Watch out for the changes!"

    There are no breaking changes in this release, but a few API endpoints got deprecated, and a few things behave a little bit different than before. Make sure that you [**read the documentation**](upgrade-notes.md#upgrade-to-v460) before you upgrade!

### Features

- **Pagination & filters for almost everything, almost everywhere**: on the **Web UI**, the lists of the monitors, the status pages, the maintenance windows and the incidents show **25 items per page** by default (10, 50 or 100 if you prefer), so they stay quick with thousands of items too. You can **search** them by name, **filter** them (e.g. the monitors by category, by whether they are enabled or paused, and by their status, the incidents by their type and period), and **sort** them by clicking the column headers. The filters, the order and the page are part of the address of the page, so a filtered list can be bookmarked or shared. The incident lists on the details pages of the monitors are paged too, and they link to the incidents page, filtered by the monitor.

![Filters and pagination](images/changelog/filters_and_pagination.webp)

In the **API**, the new `/api/v3` endpoints return the monitors of every type, their uptime and SSL events, the incidents (of every type, or of one type only), the status pages and the maintenance windows page by page, and can **sort** them (e.g. by name, status or date, in both orders) and **search** them by name. The full lists of `/api/v2` keep working as before, but they are deprecated, so please switch to the `/api/v3` ones. The [MCP server's](features/mcp-server.md) list tools return one page at a time too (25 items by default), so a large installation no longer fills the assistant's context with every monitor at once.

- **Any time range on the charts of the monitors**: on the details pages of the monitors, the charts and the numbers above them (e.g. the average and the highest response time) can show any time range now, not only the periods of the period selector (the last 24 hours is still the default). Pick the start and the end of the range with the date pickers, or **select a part of a chart with the mouse** to zoom in to it. Picking a period again goes back to it. The numbers above the charts are always calculated from every check of the range. The period selector of the charts got shorter periods too: the **last 5, 15 and 30 minutes**.

### Improvements

- **Virtual thread scheduling is always on**: the scheduled checks run on [**virtual threads**](setup/sizing.md#good-to-know) for everyone now, so the `USE_VIRTUAL_THREAD_SCHEDULING` (`app-config.use-virtual-thread-scheduling`) setting is not needed anymore, and it's ignored if it's still set. The `virtualThreadSchedulingEnabled` field of the settings API response is deprecated and always `true`, and it is removed from the MCP settings tool and the **Settings** page.

- **Charts that stay fast with a lot of history**: a chart shows at most about 1,000 points, however long the period or the range is, and however often the monitor is checked. The checks of a period are grouped into equal time slots, and a point is the **average** of its slot, with a band around it from the **lowest** to the **highest** reading, so a short spike stays visible on a long period too.

- **Faster monitor details pages, status pages and daily cleanup with a lot of history**: the tables that keep the response times and the other metrics of every check got better indexes. With about 1,000 monitors and a month of history, the details page of an HTTP monitor loaded about **4 times faster** in our tests, the ones of the TCP, ICMP, DNS and Docker monitors about **20 times faster**, and the nightly cleanup of the HTTP history went from almost 4 seconds to a quarter of a second. With 5,000 monitors and a month of history, the 30-day averages of 25 monitors on a status page took about **0.2 seconds instead of up to 6 seconds**, and the 30-day statistics of a single HTTP monitor about **15 milliseconds instead of 3 seconds**.

- **Dashboard and status pages that stay fast with a lot of history**: the uptime figures of the dashboard, the statistics of the monitors and the uptime history of the status pages are now added up by the database. Before, _Kuvasz_ loaded every uptime event of the period into its memory first. With 5,000 monitors and a month of history, a few people looking at the 30-day dashboard at the same time could fill the memory of _Kuvasz_ and stop it from checking the monitors. The figures themselves are exactly the same as before.

- **Faster restarts with a startup cache in the Docker image**: the image now contains a cache, which is made while the image is built, by starting _Kuvasz_ and opening its pages. With it, _Kuvasz_ starts about **twice as fast**: with 1,500 monitors, about **10 seconds instead of 21** with 1 CPU, and about **40 seconds instead of 72** with half a CPU in our tests.

- **Lighter status page and maintenance window pages with a lot of monitors**: the forms of the status pages and the maintenance windows load the list of the monitors when you open them. The monitor and category pickers of the forms show the first 100 matches, and tell you when there are more. Type to find the rest: the search still covers every monitor and category.

- **Cookies are kept along the redirect chain**: when an HTTP monitor [follows redirects](management/http-monitors.md#follow-redirects), the cookies set by the responses of a check are sent back on the later hops of the same chain, like a browser would. Some sites (typically behind a CDN like _Cloudflare_) redirect a client without a cookie to the **very same URL** (or back to it through another one), setting e.g. a session cookie on the way, which was detected as a **redirect loop** so far. Such a revisit is followed **once more** with the new cookies now, instead of failing the check ([#546](https://github.com/kuvasz-uptime/kuvasz/issues/546)). The cookies are only sent back to the origin (scheme, host and port) that set them, and they're never kept between the checks.

### Fixes

- **OIDC login recovers when the provider was down at startup**: if the OIDC provider could not be reached while _Kuvasz_ was starting (e.g. both were restarted together, and the provider came up later), the OIDC login stayed broken until _Kuvasz_ was restarted too. Now it recovers by itself as soon as the provider becomes reachable, without a restart.

## 4.5.0 <small>2026-10-14</small> { id="4.5.0" data-toc-label="4.5.0" }

### Features

**🐳 Docker monitoring**

[**Docker monitors**](features/docker-monitoring.md) ask the **Docker daemon itself** whether a container is running and healthy, so they catch what a port check misses: crash loops, OOM kills, paused containers, failing healthchecks, and containers without any port at all. The errors tell you **what actually happened**, e.g. _"The container exited (137) after it was OOM killed"_, and the **image** of the container is recorded with every incident. The [**restart count**](features/docker-monitoring.md#restarts) is recorded as well, and you can [**get alerted**](management/docker-monitors.md#restart-alerts-enabled) when it goes up. With [**metrics history**](management/docker-monitors.md#metrics-history-enabled) enabled, the **CPU and memory usage** of the container is charted too.

![Chart with Docker metrics](images/features/docker_resources_chart.webp){ width="550" loading=lazy }

The daemons are configured as named [**Docker hosts**](management/docker-hosts.md) in your configuration file: the **local socket**, a **socket proxy**, or a **remote daemon** over TCP with **(mutual) TLS**, from **Engine 19.03** onwards (see the [**compatibility matrix**](features/docker-monitoring.md#compatibility)).

Docker monitors are fully integrated across _Kuvasz_: they're manageable via the [**Web UI, REST API, or YAML**](management/docker-monitors.md), participate in **incidents**, **uptime stats**, **status pages**, **maintenance windows**, **notifications**, the [**metrics**](management/metrics-exporters.md#docker-uptime-status) exporter, **YAML import/restore**, and are exposed to AI assistants through the [**MCP server**](features/mcp-server.md#docker-monitors).

---

**🤖 Slack Bot integration**

The new [**Slack Bot**](management/integrations.md#slack-bot) integration posts the notifications to a Slack channel **as a Slack app**, instead of an incoming webhook. It keeps **every incident and maintenance in a [thread](management/integrations.md#slack-bot-threads) of its own**, so a flapping monitor doesn't flood the channel anymore: the first message of the thread always shows the **current state with its color** (e.g. it turns green once the incident is resolved), and the bot can also [**react**](management/integrations.md#trigger-reaction) to it. The [**notes**](features/incidents.md#incident-notes) of the incidents are posted into their threads too ([**public ones only**](management/integrations.md#incident-notes) by default). The messages are **color-coded** by the severity of the event, and if Slack refuses one (e.g. because of a missing scope, or the bot not being in the channel), the error tells you how to fix it. It supports the usual [**global**](management/integrations.md#global) and [**excluded events**](management/integrations.md#excluded-events) settings, and it can be [**tested**](management/integrations.md#testing-integrations) right from the UI.

---

**🔀 Checking monitors through proxies**

[**HTTP**](management/http-monitors.md#proxy) and [**TCP monitors**](management/tcp-monitors.md#proxy) can be checked through an outbound **HTTP** or **SOCKS5** [**proxy**](management/proxies.md) now (with or without authentication), e.g. a **corporate egress proxy**, or a SOCKS5 proxy into a **private network** (like `ssh -D` through a bastion host).

!!! tip "Using the connectivity check?"

    Its probe never goes through a proxy, so make sure to read [**Proxies and the connectivity check**](management/proxies.md#proxies-and-the-connectivity-check) before enabling both.

---

**📝 Incident notes, details with a timeline, and incidents on the status pages**

Every incident has its own [**details page**](features/incidents.md#incident-details) now, with a **timeline** of its story: its start, the **integrations that were notified** about it (and about its resolution), its resolution, and the [**notes**](features/incidents.md#incident-notes) you add to it. A note has a status (_Investigating_, _Identified_ or _Resolved_), a plain text content, an optional custom time, and it can be marked as **public**. Notes are manageable via the **Web UI**, the **REST API** and the [**MCP server**](features/mcp-server.md).

![Admin incident timeline](images/changelog/admin-incident-timeline.webp){ width="550" loading=lazy }
![Public incident timeline](images/changelog/public-incident-timeline.webp){ width="550" loading=lazy }

The status pages got a lot more talkative too: the **active** and the **recently resolved incidents** are listed right below the overall status, with their **public notes**, every monitor card counts its incidents and lists them on click, and hovering a day tells its **downtime** and the time span of its incidents. Everything else about the incidents (e.g. the errors of the checks, or the private notes) stays private. The pages **refresh themselves in place** instead of reloading the whole page.

![Public incident timeline](images/changelog/status-page-incidents.webp){ width="550" loading=lazy }
![Public incident timeline](images/changelog/statuspage-tracker-details.webp){ width="350" loading=lazy }

---

**🖥️ A fully redesigned dashboard** 

![New dashboard](images/ui/dashboard_full.webp){ loading=lazy }

Instead of repeating the same set of stat cards for every monitor type in a boring way, the brand new dashboard gives you a single overview of **all of your monitors** now: a **verdict** in the header about what needs your attention, the key figures (**uptime**, **incidents**, **downtime** and **mean time to resolve**), an **uptime timeline** per monitor type, the **recent incidents** (both ongoing and resolved), the **certificates** that need your attention, the **active and upcoming maintenance windows**, and the **least reliable monitors** of the period. The period it covers can be picked with a **period selector** (from the last hour up to the last 30 days).

---

**🔌 Connectivity check**

When the host running _Kuvasz_ loses its own outbound network access — an ISP blip, a router reboot, a restarted _Docker_ network, a flapping VPN — every monitor fails at the very same moment, and you get an incident storm, a matching recovery storm and permanently polluted uptime percentages, all because of something that has nothing to do with the services you monitor.

The new [**connectivity check**](features/connectivity-check.md) periodically dials a few well-known endpoints, and while **none of them** can be reached, it **suspends every check _Kuvasz_ initiates on its own** — no checks, no events, no alerts — exactly the way a [**maintenance window**](features/maintenance-windows.md) does.

!!! warning "It's disabled by default"

    _Kuvasz_ is often run on **egress-filtered or LAN-only networks**, where the default targets can never be reached, and enabling the feature there would make it **silently stop monitoring everything**. Turn it on deliberately with [`ENABLE_CONNECTIVITY_CHECK`](setup/configuration.md#connectivity-check), and adjust the [**targets**](setup/configuration.md#connectivity-check-targets) if your network filters outbound traffic.

### Improvements

- **Interactive install script**: on _Linux_ and _macOS_, the new [**install script**](setup/installation.md#interactive-install-script) sets up the _Docker Compose_ stack for you: it asks for the credentials, the database, the timezone, the authentication mode, the API keys, the MCP server, and whether to run as non-root or mount the Docker socket, then writes the files and starts _Kuvasz_. No more default secrets left in the compose file by accident.
- **Connecting to PostgreSQL through its unix socket**: if [`DATABASE_HOST`](setup/configuration.md#connecting-through-a-unix-socket) points to the **directory of the socket** (e.g. `/var/run/postgresql`), _Kuvasz_ connects through it instead of TCP, just like `psql` does. So when your database runs on the same host, you can mount its socket into the container and don't need to expose _PostgreSQL_ on the network at all.
- **Virtual thread scheduling** (experimental, disabled by default): the scheduled checks can run on [**virtual threads**](setup/sizing.md#good-to-know) now, so a lot of unreachable TCP, DNS or Docker targets waiting for their timeout can't delay the checks of your other monitors anymore.
- **UI refresh**: Tabler UI has been bumped to **1.6.x**, which brings sharper focus indicators and a lot of small visual improvements, while keeping the familiar color scheme. If you'd like a different one, you can pick a **gray palette** and an **accent color** on the **Settings** page now: your choice is saved in your browser (just like the dark/light mode). The public status pages aren't affected by it, but each of them can get its own [**gray palette**](management/status-pages.md#gray-palette_1) instead (the default one [included](management/status-pages.md#gray-palette)). The start of a **one-off maintenance window** is picked with a proper **date and time picker** now (it can still be typed in, as `YYYY-MM-DD HH:mm`, or with seconds, as `YYYY-MM-DD HH:mm:ss`, which the picker itself can't select).
- **A more locked-down Helm chart**: the chart runs _Kuvasz_ with a **non-root group** too (`1000:1000`, instead of `1000:0`), and with a **read-only root filesystem** by default. Since the only place _Kuvasz_ writes to is `/tmp`, the chart always mounts an `emptyDir` volume there. If you've added your own `/tmp` volume via `extraVolumes` and `extraVolumeMounts`, **remove it before upgrading**, otherwise _Kubernetes_ rejects the deployment because of the duplicate mount. See the [**security context**](setup/helm-deployment.md#security-context) of the chart for the details, including a fix for **ICMP monitors on older container runtimes**.
- **Lower memory usage on the database side**: _Kuvasz_ keeps only **2 idle database connections** open instead of 10, which saves **a few megabytes of memory** on your _PostgreSQL_ server while there's nothing to do. The pool still grows (up to 10 connections) when it's needed.
- **More aliases in the YAML configuration**: if you share common settings between your monitors with **anchors and merge keys** (e.g. `<<: *http-monitor-defaults`), more than 50 references to them made _Kuvasz_ fail to start with a `Number of aliases for non-scalar nodes exceeds the specified max=50` error. The limit can be raised now with the new [`YAML_MAX_ALIASES`](setup/configuration.md#yaml-max-aliases) environment variable (**50** by default).

### Fixes

- **Shutting down could hang while monitors were failing**: on shutdown, _Kuvasz_ waited for **every** running check to finish, while the checks of the other monitor types kept starting new ones, and the finished ones even re-scheduled themselves. With enough slow or unreachable targets, it never stopped on its own, and _Docker_ (or whatever runs it) had to kill it. Now no new check starts once the shutdown begins, and the running ones get **at most 5 seconds** to finish.
- **Markup in the Slack and Telegram notifications**: the names of the monitors and maintenance windows, their URLs and descriptions, the reasons of the invalid certificates, and the changed DNS records are **escaped** now, so they're shown **as they are**. Before, a `<`, `>` or `&` in them could garble the message, make _Telegram_ reject it altogether (e.g. a monitor called `API <prod>`), or even turn a DNS record into a **link** or a **mention** (e.g. `<!channel>`) in _Slack_.

### Docs

- Added a recipe about [**reaching a proxy over TLS with a stunnel sidecar**](management/proxies.md#reaching-a-proxy-over-tls-with-a-stunnel-sidecar), since _Kuvasz_ can't talk TLS to a proxy itself.
- Added a new recipe about [**running Kuvasz as a non-root user**](management/examples.md#running-kuvasz-as-a-non-root-user) (optionally without any capabilities, and with a read-only root filesystem), including the things to look out for with **ICMP** and **Docker** monitors. The [**Docker Compose example**](setup/installation.md#2-docker-compose-file) comes with the related settings too, commented out.

## 4.4.0 <small>2026-09-15</small> { id="4.4.0" data-toc-label="4.4.0" }

### Features

**🗂️ Monitor categories**

![Categorized status pages](images/features/statuspage_categories.webp){ loading=lazy }

Every monitor can have an optional, free-form [**category**](management/http-monitors.md#category) now — a product, a service, a team, whatever you group by. It doesn't just label them, it **selects** them:

- [**Status pages**](management/status-pages.md#categories) can be defined by category instead of listing their monitors, so a page follows your monitors as you tag and re-tag them. Categorized monitors are rendered in one section per category, each with a card showing its aggregated status and a breakdown of its monitors. [**"Display categories"**](management/status-pages.md#display-categories_1) turns that grouping off if you'd rather not reveal it publicly.
- [**Maintenance windows**](management/maintenance-windows.md#categories) can cover a whole category, so you put an entire product into maintenance without enumerating what is in it.

Both selectors are **additive** with the explicit monitor list, and a category no monitor belongs to yet is kept as you configured it.

The monitor lists themselves can be **filtered by category** too, on the Web UI and through the REST API alike.

---

**📈 Metrics charts**

The **metrics** on the monitor details pages got some love as well:

- The **incidents** that started or got resolved in the displayed time range are **marked on the charts**.

![Incidents on the charts](images/features/new_charts.webp){ loading=lazy }

- The metrics can be displayed for a **selectable period**, from the last hour up to the last 30 days (the last day by default).
- The latency and the packet loss of **ICMP monitors** are drawn on a **single chart**, each of them with an axis of its own.

![Merged charts of ICMP monitors](images/features/new_icmp_charts.webp){ loading=lazy }

---

**✏️ Editing monitors, status pages and maintenance windows from their lists (status pages and maintenance windows are also clonable from now on!)**

Every row of the monitor, status page and maintenance window lists got a :material-cog-outline: **configure** button, which opens the settings of the given entity without leaving the list, and saving them brings you back to the very same list. Going through a bunch of them one after the other doesn't take a detour to their details pages anymore.

Just like monitors, **status pages** and **maintenance windows** can be :material-content-copy: **cloned** from their lists as well.

### Improvements

Tabler UI has been bumped to 1.5.x which brings a lot of small visual improvements.

### Security

- **Custom request headers were sent to every origin a redirect pointed to**: an HTTP monitor that follows redirects attached its [**request headers**](management/http-monitors.md#request-headers) to **every hop** of the redirect chain, so a secret in them - an `Authorization` header or an API key, for example - reached whatever origin the monitored URL (or any later hop) redirected to, even over plain HTTP. From now on, the custom request headers are **only sent to the origin (scheme, host and port) of the monitored URL**, and they're withheld from every hop on a different origin. The default headers added by _Kuvasz_ and the request body are not affected. If a monitor really needs its headers on another origin, the new [**cross-origin header propagation**](management/http-monitors.md#cross-origin-header-propagation) option restores the previous behavior. It's available on the Web UI, through the REST API, over MCP and in the YAML config (`cross-origin-header-propagation`) as well.

!!! warning "Check your monitors that are redirected to another origin"

    The option is **disabled for every monitor**, including the already existing ones, the ones defined in the YAML config and the ones restored from an older backup. If a monitor relies on sending its custom headers to a different origin (e.g. it's redirected from `http` to `https`, or to another domain), it may **go DOWN after the upgrade**. Enable the option on it explicitly to restore the previous behavior.

## 4.3.2 <small>2026-09-04</small> { id="4.3.2" data-toc-label="4.3.2" }

### Fixes

- **Importing monitors left the exported metrics describing the state before the import**: after a [**YAML import**](management/examples.md#backup-restore-with-yaml), the [**exported metrics**](management/metrics-exporters.md) still reported the monitors as they were beforehand. A monitor **deleted** by the import kept being exported forever, frozen at its last known value; a **renamed** one kept its old `name` and `target` labels, and picked up a **second series** under its new name as soon as it was checked again; and a monitor the import **disabled** - or turned the SSL check off on - went on being exported, even though a disabled monitor never is otherwise. Only a restart cleaned this up. The exported metrics now follow an import immediately.
- **Status pages could keep showing an outdated set of monitors**: the cached [**status page**](management/status-pages.md) data wasn't dropped when the monitors behind it changed - neither on a YAML import, nor when a monitor was created, edited or deleted on the UI, through the API or over MCP. A page could serve a monitor set that didn't exist any more, or leave out one that had just been added, until its cache expired on its own. Every one of these changes now invalidates it right away.
- **Turning the latency or the metrics history off in an import kept the already recorded logs**: doing the very same thing on the UI or through the API deletes them, because they aren't reachable any more once the history is off. An import left them behind in the database instead, and they reappeared the moment the history was turned back on. They are now dropped either way.
- **Importing a push monitor kept its recorded failures even when its failure counting changed**: the same problem the previous release fixed for the UI and the API. The failures recorded so far were counted against the monitor's **previous settings**, so once an import changed its **heartbeat interval**, its **grace period** or its [**failure count threshold**](management/push-monitors.md#failure-count-threshold), they weren't comparable to the new ones any more. An import now clears them too, exactly like an edit does.

## 4.3.1 <small>2026-08-31</small> { id="4.3.1" data-toc-label="4.3.1" }

### Fixes

- **Push monitors burned through their failure count threshold in seconds**: a missed heartbeat was counted as a **new failure on every check**, and since _Kuvasz_ evaluates the push monitors **every 5 seconds**, a [**failure count threshold**](management/push-monitors.md#failure-count-threshold) higher than 1 only delayed the alert by a few seconds, instead of tolerating as many missed heartbeats as it was set to. From now on **every missed heartbeat counts only once**.
- **Push monitors could go down right after a maintenance window or a restart**: the deadline of the next countable missed heartbeat was calculated from the **last heartbeat** only, so whenever that heartbeat was already long overdue - after a [**maintenance window**](management/maintenance-windows.md) of the monitor, after a restart or a longer downtime of _Kuvasz_ itself, or after a monitor was paused for a while - the checks credited **all the heartbeats missed in the meantime at once**, burning through the whole [**failure count threshold**](management/push-monitors.md#failure-count-threshold) within seconds. A missed heartbeat is now counted **at most once per heartbeat interval**, no matter how far behind the last heartbeat is.
- **Changing the failure counting of a push monitor resets its pending failures**: the failures recorded so far were counted against the monitor's **previous settings**, so they weren't comparable to the updated ones - lowering the [**failure count threshold**](management/push-monitors.md#failure-count-threshold) below the number of already recorded failures even left behind a counter that nothing consumed any more, delaying the detection of the next outage. Updating the **heartbeat interval**, the **grace period** or the **failure count threshold** of a monitor now clears them, and its failure counting starts from scratch. Every other setting (its name or integrations, for example) leaves the already recorded failures intact, so editing a monitor during an outage doesn't delay its alert.

## 4.3.0 <small>2026-08-31</small> { id="4.3.0" data-toc-label="4.3.0" }

### Features

**Three new integrations** joined the family, so you can reach more places without hand-crafting a webhook payload for them:

- [**Microsoft Teams**](management/integrations.md#microsoft-teams) posts **Adaptive Cards** to a channel or a chat, color-coded by the severity of the event. It's built on the **Workflows** app, so it isn't affected by the retirement of the _Microsoft 365 (Office 365) Connectors_.
- [**Apprise**](management/integrations.md#apprise) hands your notifications to a self-hosted [**Apprise API**](https://github.com/caronc/apprise-api) instance, which forwards them to **80+ services** at once — _ntfy_, _Gotify_, _Matrix_, SMS providers and many more — so you don't have to wire them up one by one.
- [**Pushover**](management/integrations.md#pushover) sends **push notifications** to your phone, tablet and desktop, and can escalate an outage to its **emergency priority**, which repeats until someone acknowledges it.

All three behave like every other integration: they can be **global** or assigned to specific monitors and maintenance windows, their events can be filtered with `excluded-events`, and they're testable right from the UI, the REST API and the MCP server. If you were reaching any of them through a custom webhook until now, you can drop the payload template and replace the whole setup with a handful of properties.

### Security

- **Relative redirects were resolved against the wrong hop** ([GHSA-jq3w-22qh-gf8w](https://github.com/kuvasz-uptime/kuvasz/security/advisories/GHSA-jq3w-22qh-gf8w)): when an HTTP monitor followed a chain of redirects, a **relative** `Location` header was always resolved against the **monitor's own URL** instead of the URL of the hop that actually returned it. A chain like `https://a.example → https://b.example/deep/path → Location: /next` was followed to `https://a.example/next` rather than `https://b.example/next`. Besides checking a completely different resource than the one the hop pointed at, this let an intermediate hop steer the check to an **arbitrary path on the monitored origin** - with the monitor's own request method, body and custom headers attached - even when that origin is only reachable from _Kuvasz_ itself. Relative locations now follow [RFC 9110](https://www.rfc-editor.org/rfc/rfc9110#field.location) and are resolved against the hop that returned them. Reported by [@CaptBoykin](https://github.com/CaptBoykin).

### Enhancements

- **Redirect chains are capped**: the new [`app-config.http-check-max-redirects`](setup/configuration.md#http-check-max-redirects) property (**10** by default) limits how many redirects a single HTTP check follows. Redirect loop detection only recognizes a repeated URL, so a chain where every hop is different was previously followed without an upper bound. Exceeding the limit now marks the monitor DOWN with a dedicated error.

## 4.2.0 <small>2026-08-10</small> { id="4.2.0" data-toc-label="4.2.0" }

### Features

**TCP** and **DNS monitors** are here!

- You can now create [**TCP monitors**](features/tcp-monitoring.md) that check whether a **TCP service is accepting connections** — a database, an SMTP or SSH server, a message broker, a game server, or any other `host:port` endpoint — by periodically opening a TCP connection to it. For each check _Kuvasz_ measures **reachability** and **connect latency**, and marks the monitor as DOWN (notifying you through your configured channels) if the connection can't be established within the configured **timeout** or, when set, exceeds the optional **latency threshold**.

- [**DNS monitors**](features/dns-monitoring.md) arrived as well! They check whether a name resolves, and you can assert on the records it resolves to. A monitor holds a list of **record matchers** (`A`, `AAAA`, `CNAME`, `MX`, `NS`, `TXT`, `SOA`, `SRV`, `CAA`, `PTR`) matched as `EXACT`, `CONTAINS` or `REGEX`, can expect a specific **response code** (so _"this name must **not** resolve"_ checks work too), and can query a custom nameserver over `UDP` or `TCP`. On top of that, an opt-in **drift detection** notifies you when the resolved records change, without flipping the monitor to DOWN. See the [**Managing DNS monitors**](management/dns-monitors.md) section for further details.

![DNS assertions](images/features/dns_monitor_settings.webp){ loading=lazy }

Both new types are fully integrated across _Kuvasz_: they're manageable via the [**Web UI, REST API, or YAML**](management/managing-monitors/index.md), participate in **incidents**, **uptime & latency stats**, **notifications** (including generic webhook templating), the **metrics** exporter, **YAML import/restore**, and are exposed to AI assistants through the [**MCP server**](features/mcp-server.md).

### Enhancements

- **The UI got a facelift**:
    - the **dashboard** was cleaned up and its stat cards now use **conditional colors**, so a glance is enough to tell whether everything is fine. 
    - the **columns of the monitor lists** were streamlined with consistent sizing.
    - fixed the positioning of the **loading spinners** on the UI.

- **Nicer empty states** everywhere: the dashboard, the monitor lists, the incidents, the integrations, the maintenance windows and the status pages all have a proper empty state now.
- The **Settings page was revamped**: the read-only flags of your resources moved to their own **_"Editability"_** card, and the **SMTP** settings got a dedicated card as well, instead of being the only entry under the old integration settings.
- **Faster status page details**: the uptime statistics of the status pages (and of the `GET /api/v2/status-pages/{statusPageId}/details` endpoint) are calculated with **batched queries** now, instead of querying the uptime events of every monitor one by one. The bigger your status page is, the more noticeable it is.

### Fixes

- **ICMP latest-latency metric**: the `icmp-latest-latency` exporter now also updates when a monitor goes DOWN due to **partial packet loss** while some replies still arrived, instead of freezing on the last successful check. The exported gauge now stays consistent with the recorded latency history in this degraded state.
- **Case-insensitive sorting across the UI**: monitors, maintenance windows, status pages and integrations were sorted by their name in a case-sensitive way, which pushed every lowercase name after the uppercase ones. They are ordered **case-insensitively** from now on.

### Docs

- **Documented the SMTP related environment variables** (`SMTP_CONFIG_HOST`, `SMTP_CONFIG_PORT`, and the rest): the [**SMTP configuration**](setup/configuration.md#smtp) doesn't have to be provided via YAML, it can be set through environment variables as well.
- Added a new recipe about [**keeping secrets out of your configuration file**](management/examples.md#keeping-secrets-out-of-your-configuration-file), covering both the `${VARIABLE_NAME}` placeholders (with default values) inside the YAML, and splitting your configuration into multiple files via `MICRONAUT_CONFIG_FILES`, so your secrets can come from a _Docker_ secret.

## 4.1.0 <small>2026-07-14</small> { id="4.1.0" data-toc-label="4.1.0" }

### Features

The long-awaited **maintenance window support** is finally here! 🎉

![Maintenance windows](images/maintenance/maintenance_list.webp){ loading=lazy }

- You can now schedule [**planned downtime**](features/maintenance-windows.md) so _Kuvasz_ pauses the affected checks and suppresses false alerts while you do scheduled work. A window can be **manual** (toggled on and off by hand), **recurring** (a `cron` expression + `duration`), or a **one-off** (a `start` timestamp + `duration`), and can be scoped to specific monitors or made global. Assigned integrations receive dedicated **start and end notifications**, and windows can optionally be shown on your status pages. Manageable via the [**Web UI, REST API, or YAML**](management/maintenance-windows.md), and exposed to AI assistants through the [**MCP server**](features/mcp-server.md).

- **YAML import/restore** is now available for your whole configuration: on top of monitors, you can restore **maintenance windows** and **status pages** from exported YAML backups, both through the Web UI and the REST API. This makes it easy to migrate or recover an entire _Kuvasz_ setup. To try it out, head to the _"Settings"_ page and click the _"Backup & Restore"_ button! Thanks for the monitor imports to [**@visorcraft**](https://github.com/visorcraft)!

![Kuvasz backup & restore UI](images/features/monitor-imports.webp){ loading=lazy }

- **Clonable monitors**: you can now duplicate an existing monitor straight from the Web UI, so creating similar checks no longer means filling out the whole form from scratch.

### Enhancements

- **Helm chart**: removed the hard-coded default image tags so the image tag correctly falls back to the chart version. Also, the chart now supports setting up OIDC authentication and its current state also reflects the latest changes related to API keys. See the [**Helm deployment guide**](setup/helm-deployment.md) for more details. Thanks for the contribution to [**@leofvo**](https://github.com/leofvo)!
- A few custom [**Glance widget examples**](management/examples.md#glance-custom-widgets) were added to the documentation. 
- Added a **proper robots.txt** that prevents search engine from indexing anything but the public status pages (e.g. the login page of Kuvasz won't be indexed anymore in case you publicly expose your instance).
- The actual and the latest version of _Kuvasz_ is **not leaked on the login** page anymore, by hiding the version update badge for non-authenticated users.

## 4.1.0-rc <small>2026-07-09</small> { id="4.1.0-rc" data-toc-label="4.1.0-rc" }

### Features

- **YAML import/restore** is now available for your whole configuration: on top of monitors, you can restore **maintenance windows** and **status pages** from exported YAML backups, both through the Web UI and the REST API. This makes it easy to migrate or recover an entire _Kuvasz_ setup. To try it out, head to the _"Settings"_ page and click the _"Backup & Restore"_ button! Thanks for the monitor imports to [**@visorcraft**](https://github.com/visorcraft)!

- **Clonable monitors**: you can now duplicate an existing monitor straight from the Web UI, so creating similar checks no longer means filling out the whole form from scratch.

### Enhancements

- Helm chart: removed the hard-coded default image tags so the image tag correctly falls back to the chart version. Thanks for the contribution to [**@leofvo**](https://github.com/leofvo)!
- The notification about a maintenance window's end doesn't contain the window's description anymore, because it doesn't really make sense to include it in there.

## 4.1.0-beta <small>2026-07-04</small> { id="4.1.0-beta" data-toc-label="4.1.0-beta" }

### Features

The long-awaited **maintenance window support** is finally here! 🎉

- You can now schedule [**planned downtime**](features/maintenance-windows.md) so _Kuvasz_ pauses the affected checks and suppresses false alerts while you do scheduled work. A window can be **manual** (toggled on and off by hand), **recurring** (a `cron` expression + `duration`), or a **one-off** (a `start` timestamp + `duration`), and can be scoped to specific monitors or made global. Assigned integrations receive dedicated **start and end notifications**, and windows can optionally be shown on your status pages. Manageable via the [**Web UI, REST API, or YAML**](management/maintenance-windows.md), and exposed to AI assistants through the [**MCP server**](features/mcp-server.md).

- Thanks to [**@leofvo**](https://github.com/leofvo), the Helm chart now supports setting up OIDC authentication and its current state also reflects the latest changes related to API keys. See the [**Helm deployment guide**](setup/helm-deployment.md) for more details.

Under the hood a lot of stuff was refactored (especially around notifications and status pages) to make this possible, and while the regression tests are extensive, it's still a huge change, so **a beta release seemed like a better fit**. Please give it a try and report any issues you find, so we can make the final 4.1.0 release as stable as possible!

## 4.0.1 <small>2026-06-17</small> { id="4.0.1" data-toc-label="4.0.1" }

### Fixes

- **Push monitors no longer deleted on startup when a status page YAML config is present**: a copy-paste bug caused the app to treat a non-empty status page YAML config as if push monitors were also configured via YAML. This triggered an import of an empty push monitor list on startup, deleting every externally (API/UI) managed push monitor.

## 4.0.0 <small>2026-06-16</small> { id="4.0.0" data-toc-label="4.0.0" }

### Features

- **Built-in MCP server** (experimental): _Kuvasz_ now ships with a [**Model Context Protocol server**](features/mcp-server.md) that exposes your monitors and incidents as tools AI assistants can call directly. Enabled via the `ENABLE_MCP_SERVER` environment variable (disabled by default), the server is available at `/mcp`. Supported tools cover listing, inspecting, creating, deleting and toggling your monitors, as well as querying incidents, status pages, the configured integrations, and other configs. Compatible with practically every MCP client via the `mcp-remote` bridge.
- **OIDC authentication**: as an alternative to the built-in username/password login, you can now authenticate the web UI against any [**OpenID Connect provider**](setup/configuration.md#oidc-authentication-optional) (Keycloak, Auth0, Okta, etc.). When enabled, the login page offers an OIDC login button, the form-based login is disabled, and the `ADMIN_USER` / `ADMIN_PASSWORD` credentials are no longer needed.
- **Optional & separated API keys**: API key authentication is now fully **optional** — if you don't configure a key, key-based access is simply disabled and the REST API stays reachable only via a web UI / OIDC session. The [REST API](setup/configuration.md#api-key) and the [MCP server](setup/configuration.md#mcp-api-key) are now protected by **two separate keys**, so you can grant, rotate, or revoke MCP access independently from REST API access.

### Chore

- The project has been upgraded to use Micronaut 5 and Kotlin 2.4.0 under the hood

## 3.11.0 <small>2026-05-30</small> { id="3.11.0" data-toc-label="3.11.0" }

### Features

- **Webhook URLs are templatized** now, so you can include dynamic values in the URL as well, based on the context of the event that triggered the webhook. For further details, please refer to the [**documentation**](management/integrations.md#url).
- The [**HTTP method**](management/integrations.md#http-method) used for a given webhook can be configured now as well, so you are not limited to sending `POST` requests, but you can choose the most appropriate method (GET, POST, PUT or PATCH) for your use case.

### Documentation

- [**Documented the integration**](management/integrations.md#webhook-examples) with the following external notification services:
    - Signal
    - Twilio SMS
    - Pushover
    - Home Assistant webhooks
    - Google Chat
    - Apprise
    - Mattermost
    - Rocket.chat

## 3.10.0 <small>2026-05-23</small> { id="3.10.0" data-toc-label="3.10.0" }

### Features

- Added **Ping (ICMP) monitoring**: you can now create ICMP monitors to check the reachability and latency of any host by sending ICMP echo requests to it. Configurable parameters include the number of packets per check, the per-ping timeout, and the packet loss threshold that triggers a DOWN event. See the [**Managing ICMP monitors**](management/icmp-monitors.md) section for further details.
- Published a separate, [**dedicated Home Assistant integration**](home-assistant.md), named [**ku-hass**](https://github.com/kuvasz-uptime/ku-hass#installation) that makes the integration with HA easier than ever.

### Improvements

- Monitor lists are periodically updated on the UI, there is no need to manually refresh the pages to see the latest status updates

### Fixes

- Fixed a UI bug that made the tooltips "burn in" in case a tooltip was visible during a data update

## 3.9.0 <small>2026-05-08</small> { id="3.9.0" data-toc-label="3.9.0" }

### Features

- Added a **new property called `monitorDetailsUrl`** to the [webhook messages](management/integrations.md#webhooks) (also available in the webhook templates as `ctx.monitorDetailsUrl`), which is a relative URL to the affected monitor's details page on the UI. This allows you to easily include a direct link to the monitor's details page in your webhook notifications, so you or your team can quickly access more information about the incident and take necessary actions.
- The webhook [**request headers**](management/integrations.md#request-headers) **can be templated** from now on, so you can include dynamic values in the headers as well, based on the context of the event that triggered the webhook.

### Fixes

- Fixed a bug in the webhook templating logic that caused templates fail to render in case the `ctx.monitorUrn` variable was referenced inside.

### Docs

- Added a [**dedicated section**](management/integrations.md#webhook-examples) **of webhook examples** for 3rd party services (with [ntfy](https://ntfy.sh/) included).

## 3.8.0 <small>2026-05-07</small> { id="3.8.0" data-toc-label="3.8.0" }

By adding the **webhooks support**, this release introduces a huge step towards making _Kuvasz_ more extensible and integrable with other systems. Webhooks allow you to send real-time notifications about monitor status changes to any 3rd party service, or even to your own custom-built solutions, without the need for a built-in integration.

### Features

- **Webhooks** are in da house! 🎉 With the (optional) custom template support, and the ability to include your own headers, the number of use-cases you can cover with webhooks is pretty much endless. You can set them up just like any other integration, for further details, please refer to the [**documentation**](management/integrations.md#webhooks).
- It's now possible to **exclude certain events from an integration's triggering conditions**, by using the new `excluded-events` attribute of the [**integration configuration**](management/integrations.md#excluded-events). 
- Added a **new endpoint to the API** under `GET /api/v2/status-pages/{statusPageId}/details` where you can get the same **details of a status page as on the UI**, including the monitors' incident stats, so you can build your own custom status pages or integrate the details into your existing system. In case you want to get the details of a public status page, you don't even have to be authenticated, in order to be able to build publicly available status pages on your own. For further details, please refer to the [**API documentation**](https://api-docs.kuvasz-uptime.dev/#operation/getStatusPageDetails).

## 3.7.1 <small>2026-04-23</small> { id="3.7.1" data-toc-label="3.7.1" }

### Fixes

- Reverted the base image change from 3.7.0, because it caused incompatibility issues with older CPUs that don't support `x86-64-v3`

## 3.7.0 <small>2026-04-22</small> { id="3.7.0" data-toc-label="3.7.0" }

### Features

- Added support to optionally **use external admin credentials in the Helm chart**. Thanks for the contribution to [**@hercherf**](https://github.com/hercherf)!

### Chore

- Bumped dependencies to their latest versions and changed the base image to `eclipse-temurin:25-jre-ubi10-minimal` which also results in a few security fixes

## 3.6.0 <small>2026-04-02</small> { id="3.6.0" data-toc-label="3.6.0" }

### Features

- Added an option to **flag certain HTTP monitors with a sensitive/secret URL**, so the URL can be redacted in the metrics, logs and integrations/notifications related to these monitors, to prevent leaking sensitive information. See the [**Sensitive URL**](management/http-monitors.md#sensitive-url) configuration option for more details.
- The **navigation bar is sticky now**, so you can easily navigate through the UI even on long pages without the need to scroll back to the top.

### Fixes

- Fixed a few minor UI glitches regarding the custom fonts, and navbar states.

## 3.5.1 <small>2026-02-17</small> { id="3.5.1" data-toc-label="3.5.1" }

### Fixes

- Fixed a bug that caused silent alerts on monitors with a higher (>1) `failure-count-threshold` value, and marked them as `DOWN` immediately after the first failure, instead of waiting for the configured number of consecutive failures to occur

## 3.5.0 <small>2026-02-15</small> { id="3.5.0" data-toc-label="3.5.0" }

### Features

- Added a new attribute to the monitors (both HTTP and push) called `failure-count-threshold`, which allows you to configure the number of consecutive failures that should occur before the monitor is considered down. This can help to reduce false positives in case of temporary network issues or other transient problems.

## 3.4.0 <small>2026-01-11</small> { id="3.4.0" data-toc-label="3.4.0" }

!!! warning

    The previously deprecated `v1` endpoints are not available anymore on the API. Please refer to the [upgrade notes](upgrade-notes.md#upgrade-from-v2xx-to-v3xx) for further details.

### Features

- Added a [**configurable read timeout for HTTP monitors**](setup/configuration.md#http-check-timeout)

## 3.3.0 <small>2025-12-11</small> { id="3.3.0" data-toc-label="3.3.0" }

### Features

- An official **Helm chart** is available now to deploy _Kuvasz_ on Kubernetes clusters easily. See the [**Helm deployment guide**](setup/helm-deployment.md) for more details. Thanks for the contribution to [**@leofvo**](https://github.com/leofvo)!
- **Dark mode is the default** theme now on the UI, if you didn't change it manually before.

### Chore

- Bumped dependencies to their latest versions

## 3.2.4 <small>2025-10-30</small> { id="3.2.4" data-toc-label="3.2.4" }

### Fixes

- Fixed a bug that was introduced in 3.2.3 and caused push monitors to stuck in DOWN mode.

## 3.2.3 <small>2025-10-30</small> { id="3.2.3" data-toc-label="3.2.3" }

### Fixes

- Fixed a bug that caused to create conflicting uptime event records in the database in case of a rare race condition between consecutive uptime checks of the same monitor. The fix also takes care of repairing the corrupted state of these monitors upon the next check.

## 3.2.2 <small>2025-10-23</small> { id="3.2.2" data-toc-label="3.2.2" }

### Fixes

- Fixed a memory leak that caused instable memory usage, and changed the base image to `eclipse-temurin:21-jre-ubi9-minimal`. Due to the base image change, if you're **using your own certificates**, attached to the container, you'll need to **update your volume mapping accordingly**. (See _"Providing a custom root certificate for SSL checks"_ in the documentation for more details)

## 3.2.1 <small>2025-10-23</small> { id="3.2.1" data-toc-label="3.2.1" }

### Fixes

- Reverted the large-header handling change from 3.2.0 that causes stability issues due to the higher usage of memory.

## 3.2.0 <small>2025-10-23</small> { id="3.2.0" data-toc-label="3.2.0" }

### New features

- [**Push monitors**](features/push-monitoring.md): Also known as _cron_ or _heartbeat_ monitors. You can create monitors to watch your services or scheduled jobs that are not accessible via HTTP, but you still want to keep an eye on them.

![Creating a push monitor](images/ui/create_push_monitor.webp){ loading=lazy }

### Improvements

- The HTTP checks' request and expected **headers' names are less restrictive**, and also RFC 9110 compliant. Thanks to [**@LosDrakakos**](https://github.com/LosDrakakos) for the contribution!
- **Large headers** (> 8192 bytes) are handled more gracefully, and they don't end up in false positive uptime errors anymore.
- Documentation: added [**unofficial deployment guides**](setup/installation.md#unofficial-guides)
- Monitors are completely [**deletable via `YAML`**](management/managing-monitors/index.md#__tabbed_1_2) (previously it wasn't possible to distinguish between omitted and empty monitors in the YAML config).

### Fixes

- SSL checks are using now a logic that is not bound to HTTP requests, so it's possible to check the certificate of endpoints, that are not accessible via HTTP.

## 3.1.0 <small>2025-09-23</small> { id="3.1.0" data-toc-label="3.1.0" }

### New features

- [**Status pages**](features/status-pages.md): You can create public and also private, brandable status pages for your monitors, to keep your customers or your own team informed about the status of your services. See the [**Managing status pages**](management/status-pages.md) section for more details regarding the configuration options.

### Improvements

- [**Integration names**](management/integrations.md#name) can be totally **arbitrary** now, the previous restriction of containing only alphanumeric characters, hyphens and underscores has been lifted.
- **Added recipes & examples**:
    - How to [**use a reverse proxy**](management/examples.md#exposing-status-pages-on-subdomains-behind-a-reverse-proxy) for the status pages
    - How to [**backup and restore your monitors and status pages**](management/examples.md#backup-restore-with-yaml)
    - How to [**include your custom/private certificates**](management/examples.md#providing-a-custom-root-certificate-for-ssl-checks) in the Docker image, to be able to monitor endpoints with such certs
- The API docs are having a [**dedicated site**](https://api-docs.kuvasz-uptime.dev) now to make them easier to find and browse. 

## 3.0.2 <small>2025-08-31</small> { id="3.0.2" data-toc-label="3.0.2" }

### Fixes

- Fixed a bug where the historical HTTP uptime stats could contain incorrect values in case a paused monitor's ongoing incident was updated before the requested time range of stats
- Fixed a bug where the monitor-specific incidents were not returned in case of a paused monitor

## 3.0.1 <small>2025-08-31</small> { id="3.0.1" data-toc-label="3.0.1" }

### Breaking changes

This is a major release that paths the way for **new monitor types** in the future, by handling the already existing HTTP monitors in a more explicit way. There are a few breaking changes in there, so please **refer to the** [**Upgrade notes**](upgrade-notes.md#upgrade-from-v2xx-to-v3xx) for more details. 
Don't be afraid, the upgrade process is straightforward and well-documented, and if you follow the steps, everything should go smoothly.

### New features

- **Integrations** have their own section on the UI now, and they are also exposed under a new API endpoint (`GET /api/v2/integrations`). Furthermore, [**you can test them**](management/integrations.md#testing-integrations) directly from the UI, or via the API to make sure that they are working as expected, before you would enable them or assign them to monitors.
- **Update notifications**: you can now [**get notified about new releases**](setup/installation.md#keeping-kuvasz-up-to-date) of _Kuvasz_ on the UI and through the API on `GET /api/v2/settings`. This way, it's easier to stay up-to-date with the latest features and improvements.
- **Monitor-level metrics**: the uptime ratio, incident count and total downtime metrics are now available on a per-monitor basis (both on the UI & via the v2 [API](https://api-docs.kuvasz-uptime.dev)), not just as cumulated metrics across all monitors.

![Kuvasz monitor-level metrics UI](images/features/monitor-metrics.webp){ loading=lazy }

- **Incidents**: there is a brand new section on the UI, and a dedicated endpoint under `GET /api/v2/incidents` to see/fetch **all your incidents in one single place**, where you can also filter them by a monitor, or by a time range.

### Fixes

- Clear the expected status code select's search value after selecting an option (by [WasixXD](https://github.com/WasixXD))
- Fix the background color of the active option inside the expected status codes select

## 2.5.1 <small>2025-08-23</small> { id="2.5.1" data-toc-label="2.5.1" }

### Fixes

- Fixed a bug where the historical uptime stats could contain misleading values in case of prolonging incidents that overlap with the requested time range of stats.

## 2.5.0 <small>2025-08-22</small> { id="2.5.0" data-toc-label="2.5.0" }

### New features

- **Custom request headers**: you can now specify custom headers to be sent with the HTTP requests, allowing for more flexible and tailored monitoring setups. See the [**HTTP monitors > Request headers**](management/http-monitors.md#request-headers) section for more details.
- **Custom request body**: you can send your own JSON body to the monitored HTTP endpoint, which can be useful for testing APIs that require a specific payload. See the [**HTTP monitors > Request body**](management/http-monitors.md#request-body) section for more details.
- **Expected headers**: this is a brand new evaluation option that allows you to specify expected headers in the HTTP response. If the response does not contain the expected headers, the monitor will be marked as `DOWN`. You can find more details in the [**HTTP monitors > Expected headers**](management/http-monitors.md#expected-headers) section.
- **New HTTP request methods**: `POST`, `PUT`, `PATCH`, `DELETE` and `OPTIONS` are now supported in addition to the existing `GET` and `HEAD`. This allows you to monitor endpoints that require different HTTP methods, such as APIs that expect a `POST` request with a specific payload. See the [**HTTP monitors > Request method**](management/http-monitors.md#request-method) section for more details.
- **Revamped UI for creating and editing HTTP monitors**: the UI of the existing modal has been slightly redesigned to make it easier and more convenient to configure HTTP monitors with the new features. The fresh look is hopefully more intuitive and user-friendlier by having a **better structure**.

![Kuvasz HTTP monitor creation modal](images/features/new_monitor_modal.webp){ loading=lazy }

## 2.4.0 <small>2025-08-15</small> { id="2.4.0" data-toc-label="2.4.0" }

### New features

- **New HTTP response evaluation options**: you can now configure your HTTP monitors to:
    - accept only [**specific HTTP status codes**](management/http-monitors.md#expected-status-codes) as valid responses
    - check for a [**keyword in the response body**](management/http-monitors.md#expected-keyword), and you can make the check optionally [**case-sensitive**](management/http-monitors.md#expected-keyword-case-sensitivity), or also [**reversed**](management/http-monitors.md#expected-keyword-negation) to check for the absence of the keyword
    - **[check the response time](management/http-monitors.md#response-time-threshold)** against a **threshold** (in milliseconds) to ensure that the response is not only valid but also fast enough

![Kuvasz evaluation settings](images/features/kuvasz_new_matchers.webp){ loading=lazy }

- **More details** are persisted **about the errors** that occur during the HTTP uptime checks
- Added **French** translation, thanks to [**@waazaa-fr**](https://github.com/waazaa-fr)!
- Added **Polish** translation, thanks to [**@nkkfs**](https://github.com/nkkfs)!
- Made the **URL on details page clickable**, so you can easily open the target URL in a new tab

### Improvements

- **Re-worked the logic of the HTTP uptime check configuration & evaluation** to make it easier to introduce new configuration & evaluation options in the future
- [**@by-su**](https://github.com/by-su) **improved the validation messages** around the admin authentication configuration, and also extended the docs to clarify the usage of it, thanks for that!
- **Other validation messages** have been improved as well, to make them more user-friendly if something goes wrong during the bootstrapping of _Kuvasz_ or during an API request.
- **Client-related HTTP response errors are not retried** anymore, only the server-related ones. This means practically that 4xx responses will be evaluated as-is without retrying them, while 5xx responses will be retried up to 3 times with an exponential backoff strategy.

### Fixes

- Translated the "...[REDACTED]" string to make it internationalization friendly
- **Fixed the latency measurement logic** to not include the time spent on retrying failing HTTP requests
- **Fixed the following CVEs** by upgrading 3rd party dependencies:
    - [CVE-2025-49146](https://nvd.nist.gov/vuln/detail/CVE-2025-49146)
    - [CVE-2025-53864](https://nvd.nist.gov/vuln/detail/CVE-2025-53864)

## 2.3.1 <small>2025-07-25</small> { id="2.3.1" data-toc-label="2.3.1" }

### Fixes

- Make sure that no deadlocks can occur during the uptime checks by introducing an expiry for every single lock as a fail-safe fallback mechanism
- UI: Align the cards on the settings page better, by not having gaps between them

### Chore

- Dependencies: bumped i18n4k to 0.11.0

## 2.3.0 <small>2025-07-19</small> { id="2.3.0" data-toc-label="2.3.0" }

### Features

- **Discord integration**: Added support for sending notifications to Discord channels via webhooks. Configure Discord integrations in your YAML file and receive real-time alerts about monitor status changes directly in your Discord server.

## 2.2.0 <small>2025-07-17</small> { id="2.2.0" data-toc-label="2.2.0" }

### Features

- **Metrics exporter settings** are exposed both on the API (under `GET /api/v1/settings`) and on the UI, so you can easily get an overview of the effective configuration.
- A **live demo** is available at [**demo.kuvasz-uptime.dev**](https://demo.kuvasz-uptime.dev) where you can try out the latest features of _Kuvasz_ without setting up your own instance. Further details, credentials [**here**](demo.md).

### Fixes

- Fixed the glitch on the UI regarding read-only mode in case the underlying logic was initialized before YAML monitors were loaded. This caused the UI to not show the read-only mode correctly, even though the backend was working as expected.

## 2.1.0 <small>2025-07-11</small> { id="2.1.0" data-toc-label="2.1.0" }

### Features

- **Metrics exporters**: Added support for exporting metrics to _OpenTelemetry_ and _Prometheus_. See the [**Metrics exporters**](management/metrics-exporters.md) section for more details. With this feature, you easily integrate _Kuvasz_ with your existing observability stack. Currently exposed metrics are:
    - Uptime status
    - Latest latency
    - SSL status
    - SSL expiry date
- **Bearer token authentication**: Added support for [**Bearer token authentication on the API**](features/api.md#authentication), along with the existing API key authentication. This allows you to use the same authentication mechanism as other modern APIs, making it easier to integrate with your existing systems.

## 2.0.0 <small>2025-07-02</small> { id="2.0.0" data-toc-label="2.0.0" }

### Breaking changes

- **Native image build logic has been removed**: Native images will not be supported in the future due to their higher level of unpredictability, and the achieved performance gain/resource saving in exchange is not so significant.
- **PostgreSQL 12+** is the minimum supported DB version.
- **The HTTP communication log has been removed**, because it was an unnecessary overhead in the network pipeline, and a built-in solution is also available now.
- **Authentication** has been fully reworked, read the [**Authentication**](setup/configuration.md#authentication) section for more details.
- The **latency data** (avg, p95, p99) of the monitors are not returned under `MonitorDetailsDto`, because a new endpoint is introduced for metrics like this under `/api/v1/monitors/{monitorId}/stats`
- (might be breaking, but not necessarily): SSL validation now takes **intermediate certs** into account
- The `DELETE /monitors/{monitorId}/pagerduty-integration-key` and `PUT /monitors/{monitorId}/pagerduty-integration-key` endpoints are gone, because the PATCH endpoint is now flexible enough to support both use-cases.

### Features

- **New Monitor attributes** (every default value also applies for the existing monitors):
    * `requestMethod`: `GET` or `HEAD`. The latter is generally faster, but be aware that certain targets might not support it (default `GET`)
    * `latencyHistoryEnabled`: `true` or `false`. If set to `false` latency will be not logged or returned in the monitors' metrics -> Better for a snappier experience on a slow machine (default `true`)
    * `forceNoCache`: `true` or `false`. If set to `true`, a `Cache-Control: no-cache` header will be sent with the request (default `true`)
    * `followRedirects`: `true` or `false`. If set to `true`, Kuvasz will follow redirects during uptime checks, and the last, non-redirected URL will be evaluated (default `true`)
    * `sslExpiryThreshold`: The number of days before the SSL certificate expires when a notification should be sent.
- **Option to disable authentication** (useful in a home-lab, for example) via `ENABLE_AUTH`. `true` or `false`, default `true`
- **Optimization of the check scheduling logic**: the first uptime check will be scheduled randomly between 1 second and the configured interval of the monitor to prevent hitting the HTTP client with a lot of requests right after the startup.
- **Optimization of the uptime checker**:
    * Made the error handling more robust by handling exceptions that come from invalid response format (e.g. invalid status code)
    * Increased the client's read timeout to 30s
    * Added support for non-absolute redirect URLs (a redirect location of `/path/something-else` on `https://example.com` will be resolved as `https://example.com/path/something-else`
    * Detect and avoid redirect loops
- **Improvement of the `DOWN` event's error formatting** both for showing and saving it. Non-visible/printable characters, and long response errors are now sanitised and might be redacted. If the uptime check fails with a standard HTTP status code and a standard error response, then the HTTP status and its name will be the error's "label" (e.g. `403 Forbidden`)
- Initial (i.e. **if there is no previous state for a given monitor**) UP & VALID states of uptime & SSL checks are not sent to RTC & SMTP event handlers to prevent sending irrelevant notifications upon the first startup
- The **latency metrics** calculation logic **has been optimized** to handle large datasets efficiently
- ✨A brand-new **Web UI** has been introduced, which is more modern, responsive, and user-friendly
- Monitors are configurable via a **YAML file** besides the UI and the API ("_infrastructure as code_" way)
- Exposed `nextUptimeCheck` and `nextSSLCheck` on the API
- Made `sslValidUntil` persisted on the SSL events, and exposed it on the API
- `sslExpiryThreshold` is configurable now on a per monitor basis
- Uptime & latency data retention are separately configurable now
- Made the whole project translatable (the only language set up is English, as of now, but future translations are already super-easy)
- Monitor filtering on the API was greatly improved with new filters: `enabled: Boolean?`, `sslCheckEnabeld: Boolean?`, `uptimeStatus: UptimeStatus[]?` and `sslStatus: SSLStatus[]?`
- App and integration settings are exposed now both on the UI and on the API (under `GET /api/v1/settings`)
- Added more latency metrics to `GET /api/v1/monitors/{monitorId}/stats`: min, max and p90
- The integration setup has been completely reworked, making it smarter and more flexible. From now on, you can set up **multiple integrations per type** (Slack, E-mail, etc.) in your YAML config. Then you can make them global (that is in effect for all your monitors without further configuration), or **you can assign them on a per monitor basis**.

### Chore
- Simplified and streamlined the things around jOOQ
- Simplified the logging configuration by moving it to Micronaut's own config file
- Changed the base image to `liberica-runtime-container:jre-17` and reduced the compressed image size by ~23%
- Build `arm64` images too
- Bumped the 3rd party dependencies to their latest versions
- Use Java 21
- Switched to a multi-module project layout (should have done it at the beginning 🤦 )
- Switched to kover from JaCoCo

The **full changelog** is available on [**GitHub**](https://github.com/kuvasz-uptime/kuvasz/releases/tag/2.0.0)
