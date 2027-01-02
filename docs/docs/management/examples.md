---
description: "Recipes for Kuvasz: reverse proxies, secrets, non-root containers, custom certificates, backups, Homepage and Glance widgets."
tags:
  - Configuration
  - Deployment
  - Home Assistant
  - Guide
---

These are ready-made recipes that you can copy and change to your needs:

- **Configuration**: a [full YAML example](#full-yaml-example-app-config-monitors-integrations), and how to [keep your secrets out of it](#keeping-secrets-out-of-your-configuration-file)
- **Deployment**: [reverse proxy](#running-kuvasz-behind-a-reverse-proxy) and [status pages on subdomains](#exposing-status-pages-on-subdomains-behind-a-reverse-proxy), [non-root user](#running-kuvasz-as-a-non-root-user), [custom root certificate](#providing-a-custom-root-certificate-for-ssl-checks)
- **Operations**: [backup and restore](#backup-restore-with-yaml), [trace logging](#enable-trace-logging-of-http-requestsresponses)
- **Dashboards**: [Homepage](#homepage-integration), [Glance](#glance-custom-widgets), [Home Assistant](#home-assistant-restful-integration)

## Configuration

### Full YAML example (app-config + monitors + integrations)

This is just a full example of a _YAML_ configuration file, which you can use as a **starting point** for your own configuration. You can copy and paste it into your own configuration file, and then modify it to suit your needs, but always make sure that **you read the corresponding documentation** sections for each feature or integration you want to use.

!!! warning

    Be aware that if you define your monitors or your status pages via _YAML_, you **cannot use the Web UI** to modify them, you can only view them there!

```yaml
micronaut.security.enabled: true
micronaut.security.token.generator.access-token.expiration: 86400 # 24 hours
micronaut.mcp.server.enabled: true # the MCP server is turned off by default
admin-auth:
  username: YourSuperSecretUsername
  password: YourSuperSecretPassword
  api-key: ThisShouldBeVeryVerySecureToo
  mcp-api-key: ThisShouldBeVeryVerySecureToo
app-config:
  event-data-retention-days: 365
  latency-data-retention-days: 7
  log-event-handler: true
  log-failed-authentications: false
  language: en
  check-updates: true
  http-check-timeout-seconds: 30
  http-check-max-redirects: 10
  incident-notes-enabled: true
  mcp-read-only: false
  connectivity-check:
    enabled: false
---
smtp-config:
  host: 'your.smtp.server'
  port: 465
  transport-strategy: SMTP_TLS
  username: YourSMTPUsername
  password: YourSMTPPassword
---
integrations:
  pagerduty:
    - name: pd_global
      integration-key: YourOwnIntegrationKey
      global: true
      enabled: true
  slack:
    - name: slack_default
      webhook-url: 'https://hooks.slack.com/services/T00000000/B00000000/XXXXXXXXXXXXXXXX'
  discord:
    - name: discord
      webhook-url: https://discord.com/api/webhooks/XXXXXXX/YYYYYYYYY
  email:
    - name: email_implicitly_enabled
      from-address: noreply@kuvasz-uptime.dev
      to-address: your@email.address
  telegram:
    - name: telegram_disabled
      api-token: 'YourToken'
      chat-id: '-1232642423121'
      enabled: false
  webhook:
    - name: webhook_templated
      url: https://any-other-http.service/webhooks
      http-method: POST # optional, defaults to POST; PUT, PATCH and GET are also supported
      excluded-events:
        - PUSH_UP
        - HTTP_UP
        - SSL_WILL_EXPIRE
      request-headers:
        Accept: '*/*'
        Authorization: Bearer your-webhook-secret-token
        X-Custom-Header: "This can be a template as well: {{ ctx.type }}"
      payload-template: |
        {
          "monitorName": "{{ctx.monitorName}}",
          "type": "{{ctx.type}}"
        }
---
docker-hosts:
  - name: "local"
    url: "unix:///var/run/docker.sock"
  - name: "homelab"
    url: "tcp://192.168.1.108:2376"
    tls:
      ca: "/certs/homelab/ca.pem"
      cert: "/certs/homelab/cert.pem"
      key: "/certs/homelab/key.pem"
---
proxies:
  - name: "corporate-egress"
    url: "http://10.0.0.10:3128"
    username: "kuvasz"
    password: "${EGRESS_PROXY_PASSWORD}"
  - name: "office-network"
    url: "socks5://bastion-tunnel:1080"
---
http-monitors:
  - name: "full configuration example"
    display-name: "My website"
    category: "Websites"
    meta-values:
      environment: "production"
    url: "https://akobor.me"
    sensitive-url: false
    uptime-check-interval: 30
    enabled: true
    ssl-check-enabled: false
    request-method: "POST"
    latency-history-enabled: true
    follow-redirects: true
    cross-origin-header-propagation: false
    force-no-cache: true
    ssl-expiry-threshold: 30
    failure-count-threshold: 2
    integrations:
      - "telegram:telegram_disabled"
      - "slack:slack_default"
    expected-status-codes:
      - 200
      - 201
      - 303
    expected-keyword: "akobor"
    expected-keyword-case-sensitive: true
    expected-keyword-negated: false
    response-time-threshold-millis: 500
    request-headers:
      Host: "example.com"
    expected-headers:
      Content-Type: "application/json"
    request-body: "{\"key\":\"value\"}"
  - name: "minimal configuration example"
    url: "https://kuvasz-uptime.dev"
    uptime-check-interval: 5
  - name: "Intranet through the egress proxy"
    url: "https://intranet.corp.local"
    uptime-check-interval: 60
    ssl-check-enabled: true
    proxy: "corporate-egress"
    ignore-connectivity-check: true
push-monitors:
  - name: "My Push Monitor"
    heartbeat-interval: 10
    grace-period: 2
    failure-count-threshold: 3
    heartbeat-history-enabled: true
    client-secret: "d6d5a85c-82c0-4bea-9926-c3eed32de32b"
    enabled: true
    integrations: [ ]
  - name: "Another Push Monitor"
    heartbeat-interval: 86400
    grace-period: 3600
    client-secret: "7b2d5cb1-41bd-4067-9732-c79dbbf45286"
    enabled: false
    integrations:
      - "slack:slack_default"
icmp-monitors:
  - name: "My ICMP Monitor"
    host: "example.com"
    uptime-check-interval: 60
    packet-count: 3
    timeout-seconds: 5
    packet-loss-threshold: 100
    failure-count-threshold: 1
    enabled: true
    metrics-history-enabled: true
    integrations:
      - "slack:slack_default"
  - name: "Local router"
    host: "192.168.1.1"
    uptime-check-interval: 30
    enabled: true
tcp-monitors:
  - name: "My TCP Monitor"
    host: "example.com"
    port: 5432
    uptime-check-interval: 60
    timeout-ms: 5000
    latency-threshold-ms: 1000
    failure-count-threshold: 1
    enabled: true
    metrics-history-enabled: true
    integrations:
      - "slack:slack_default"
  - name: "SMTP server"
    host: "192.168.1.10"
    port: 25
    uptime-check-interval: 30
    enabled: true
  - name: "Office database through SOCKS5"
    host: "db.office.local"
    port: 5432
    uptime-check-interval: 60
    proxy: "office-network"
    ignore-connectivity-check: true
dns-monitors:
  - name: "My DNS Monitor"
    host: "example.com"
    uptime-check-interval: 60
    resolver-host: "1.1.1.1"
    resolver-port: 53
    transport: "UDP"
    record-matchers:
      - record-type: "A"
        match-type: "EXACT"
        value: "93.184.216.34"
      - record-type: "TXT"
        match-type: "CONTAINS"
        value: "v=spf1"
    expected-response-code: "NOERROR"
    include-all-sections: false
    drift-detection-enabled: true
    drift-record-types:
      - "NS"
      - "MX"
    timeout-ms: 5000
    latency-threshold-ms: 1000
    failure-count-threshold: 1
    enabled: true
    metrics-history-enabled: true
    integrations:
      - "slack:slack_default"
  - name: "Decommissioned host must not resolve"
    host: "old.example.com"
    uptime-check-interval: 300
    expected-response-code: "NXDOMAIN"
    enabled: true
docker-monitors:
  - name: "My Docker Monitor"
    docker-host: "local"
    container: "my-app"
    uptime-check-interval: 60
    timeout-ms: 5000
    failure-count-threshold: 1
    enabled: true
    metrics-history-enabled: true
    restart-alert-enabled: true
    ignore-connectivity-check: true
    integrations:
      - "slack:slack_default"
  - name: "Home Assistant"
    docker-host: "homelab"
    container: "homeassistant"
    uptime-check-interval: 30
maintenance-windows:
  - name: "Nightly DB maintenance"
    description: "Recurring nightly database maintenance"
    enabled: true
    global: false
    show-on-status-pages: true
    cron: "0 2 * * *"
    duration: "PT1H"
    monitors:
      - "http:full configuration example"
      - "icmp:My ICMP Monitor"
      - "tcp:My TCP Monitor"
      - "dns:My DNS Monitor"
      - "docker:My Docker Monitor"
    integrations:
      - "slack:slack_default"
  - name: "Datacenter migration"
    description: "One-off, all monitors are paused during the migration"
    start: "2030-08-01T22:00:00Z"
    duration: "PT2H"
    global: true
  - name: "Maintenance of the websites"
    description: "Every monitor with the given category"
    cron: "0 3 * * 7"
    duration: "PT30M"
    categories:
      - "Websites"
---
default-status-page:
  public: true
  title: "Status - Kuvasz Uptime"
  custom-logo-url: "https://example.com/logo.png"
  custom-favicon-url: "https://example.com/favicon.png"
  display-categories: true
  theme-base: GRAY
status-pages:
  - title: "Example Status Page"
    slug: "example-status"
    public: true
    custom-logo-url: "https://example.com/logo.png"
    custom-favicon-url: "https://example.com/favicon.png"
    monitors:
      - "http:full configuration example"
      - "http:minimal configuration example"
      - "push:My Push Monitor"
      - "icmp:My ICMP Monitor"
      - "tcp:My TCP Monitor"
      - "dns:My DNS Monitor"
      - "docker:My Docker Monitor"
  - title: "Status of the websites"
    slug: "websites"
    public: false
    display-categories: false
    theme-base: GRAY
    categories:
      - "Websites"
```

### Keeping secrets out of your configuration file

Your `kuvasz.yml` is a good candidate for **version control**, but it's also the place where quite a lot of **sensitive data** tends to end up: webhook URLs, _PagerDuty_ integration keys, SMTP credentials, your OIDC client secret, and so on.

There are two built-in mechanisms to keep those out of the file you commit, and **you can freely combine them**.

#### Referencing environment variables from the YAML

**Any** value in your _YAML_ configuration can reference an environment variable with the `${VARIABLE_NAME}` syntax. This works everywhere, not only for the settings that have a dedicated environment variable, so it's a good fit for [integrations](integrations.md), which can be configured **only via the YAML file**.

```yaml title="kuvasz.yml"
integrations:
  slack:
    - name: alerts
      webhook-url: ${SLACK_WEBHOOK_URL}
  pagerduty:
    - name: oncall
      integration-key: ${PAGERDUTY_INTEGRATION_KEY}
smtp-config:
  host: 'smtp.your-domain.com'
  port: ${SMTP_PORT:`465`} # (1)!
  username: 'kuvasz@your-domain.com'
  password: ${SMTP_PASSWORD}
```

1.  With the `${VARIABLE_NAME:`fallback`}` syntax you can provide a **default value** that is used when the variable isn't set. Placeholders are resolved **before** the value is converted to its target type, so they work for numbers and booleans too, even if you quote them.

The variables themselves can then come from wherever your orchestrator takes them, e.g. from an `.env` file that is **not** committed:

```yaml title="docker-compose.yml"
services:
  kuvasz:
    # ...
    env_file:
      - ./kuvasz.env # (1)!
```

1.  Keep this file out of your repository (e.g. by adding it to your `.gitignore`).

!!! warning "Missing variables are fatal"

    If a referenced variable is **not set** and you didn't provide a default for it, _Kuvasz_ **refuses to start**. This is intentional: it's much better to fail fast than to silently run with a half-configured integration.

Keep in mind that environment variables are **readable for anyone who has access to your Docker daemon** (e.g. via `docker inspect`). If you'd like your secrets to live on the disk only, take a look at the next option.

#### Splitting your configuration into multiple files

The official _Docker_ image presets the `MICRONAUT_CONFIG_FILES` environment variable to `/config/kuvasz.yml`, which is why that's the path where your configuration file **should be mounted** by default. However, you can **override this variable from the outside** with a **comma-separated list of files**, and _Kuvasz_ will load and merge all of them.

This lets you keep your regular configuration in a file you're happy to commit, and your secrets in a separate one that is provided as a [_Docker_ secret](https://docs.docker.com/compose/how-tos/use-secrets/):

```yaml title="docker-compose.yml" hl_lines="7 10 11 12 13 14"
services:
  kuvasz:
    image: kuvaszmonitoring/kuvasz:latest
    # ...
    environment:
      # ...
      MICRONAUT_CONFIG_FILES: /config/kuvasz.yml,/run/secrets/kuvasz-secrets.yml # (1)!
    volumes:
      - ./kuvasz.yml:/config/kuvasz.yml
    secrets:
      - kuvasz-secrets.yml # (2)!
secrets:
  kuvasz-secrets.yml: # (3)!
    file: ./kuvasz-secrets.yml
```

1.  The order matters: if the very same setting is present in more than one file, **the last one wins**.
2.  _Docker_ mounts it into the container as `/run/secrets/kuvasz-secrets.yml`.
3.  The **name of the secret** determines the file name inside the container, so it has to end with `.yml` (or `.yaml`), see the note about the extension below.

```yaml title="kuvasz.yml (committed)"
app-config:
  event-data-retention-days: 365
http-monitors:
  - name: my_website
    url: https://your-domain.com
    uptime-check-interval: 60
    integrations:
      - 'slack:alerts' # (1)!
```

1.  Referencing an integration that is defined in the **other** file works perfectly fine, the two files are merged before anything is validated.

```yaml title="kuvasz-secrets.yml (not committed)"
integrations:
  slack:
    - name: alerts
      webhook-url: 'https://hooks.slack.com/services/T00000000/B00000000/XXXXXXXXXXXXXXXX'
  pagerduty:
    - name: oncall
      integration-key: YourOwnIntegrationKey
```

!!! tip

    Make sure that the file is readable inside the container, otherwise _Kuvasz_ won't start!

    This approach isn't tied to _Docker_ secrets at all: any **additional file that is readable inside the container** works, no matter whether it comes from a plain bind mount, an encrypted volume, a _Kubernetes_ `Secret` mounted as a file, or a secret manager that renders it to the disk.

#### Things to keep in mind

- **Every file in the list must exist**, otherwise _Kuvasz_ won't start (`Failed to read configuration file: ...`). The image ships an empty placeholder at `/config/kuvasz.yml`, so keeping that entry in the list is safe even if you don't mount anything there.
- **The extension matters**: every file must end with `.yml` or `.yaml`, otherwise the startup fails with an `Unsupported properties file format` error. This is especially important for _Docker_ secrets, where the file name is derived from the name of the secret.
- **Later files win** over the earlier ones for the settings that are present in more than one of them. The _YAML_ files also win over the environment variables of the same settings (e.g. `datasources.default.password` over `DATABASE_PASSWORD`), with a few exceptions, see [setting an option in both places](../setup/configuration.md#setting-an-option-in-both-places).
- **Never split the very same list across multiple files!** Lists (e.g. `integrations.slack`, `http-monitors`, `status-pages`) are merged **by their position**, so if `integrations.slack` is present in two files, the entries of the last one will overwrite the entries of the first one **one by one**, and the extra entries of the first file are dropped entirely. A given list should always live in **exactly one** file, but different lists (even under the same parent key, like `integrations.slack` and `integrations.pagerduty`) can be spread across different files without any problem.

## Deployment

### Running Kuvasz behind a reverse proxy

If you put _Kuvasz_ behind a reverse proxy (e.g. _Nginx_, _Caddy_, _Traefik_, etc.), especially one that terminates TLS, _Kuvasz_ has to know the **original host and scheme** the browser used, because it builds certain absolute URLs on the server side, from the headers of the incoming request. The most notable ones are the **redirect URI** and the **post-logout redirect URI** that are sent to your provider during the [OIDC](../setup/configuration.md#oidc-authentication-optional) login and logout flows. If these are resolved incorrectly (e.g. `http://...` instead of `https://...`), providers that strictly match the registered redirect URI (e.g. _Authentik_) will reject the login with a _"Redirect URI Error"_.

!!! warning "Forwarding `Host` and `X-Forwarded-Proto` is not enough on its own"
    By default, the original scheme (`X-Forwarded-Proto`) is **only taken into account if the original host is forwarded too**, either via `X-Forwarded-Host`, or via the standard `Forwarded` header. The widespread _Nginx_ setup that only forwards `Host` and `X-Forwarded-Proto` will make _Kuvasz_ fall back to the scheme of the proxy → _Kuvasz_ connection, which is usually plain `http`.

To get a proper host resolution, **do one of the following**:

#### Option 1: Forward the original host via `X-Forwarded-Host`

Make your reverse proxy send the `X-Forwarded-Host` header (or the standard `Forwarded` header, with both the `host` and `proto` parameters) along with `X-Forwarded-Proto`. _Caddy_ and _Traefik_ do this by default, but _Nginx_ needs a few extra lines:

=== "Caddy"

    ```text title="Caddyfile"
    kuvasz.your-domain.com {
        reverse_proxy YOUR_KUVASZ_HOST:8080
    }
    ```

=== "Nginx"

    ```nginx
    server {
        listen 443 ssl;
        server_name kuvasz.your-domain.com;
        ssl_certificate /etc/nginx/certs/your-domain.com.crt;
        ssl_certificate_key /etc/nginx/certs/your-domain.com.key;

        location / {
            proxy_set_header Host $host;
            proxy_set_header X-Forwarded-Host $host;
            proxy_set_header X-Forwarded-Proto $scheme;
            proxy_pass http://YOUR_KUVASZ_HOST:8080;
        }
    }
    ```

=== "Traefik"

    ```yaml title="docker-compose.yml"
    services:
      kuvasz:
        # ...
        labels:
          - "traefik.enable=true"
          - "traefik.http.routers.kuvasz.rule=Host(`kuvasz.your-domain.com`)"
          - "traefik.http.routers.kuvasz.entrypoints=websecure" # (1)!
          - "traefik.http.routers.kuvasz.tls=true"
          - "traefik.http.services.kuvasz.loadbalancer.server.port=8080"
    ```

    1.  The name of the HTTPS entry point in your own _Traefik_ configuration.

#### Option 2: Tell Kuvasz which headers to use

If you can't (or don't want to) change your reverse proxy's configuration, you can explicitly tell _Kuvasz_ which headers carry the original scheme and host:

=== "YAML"

    ```yaml
    micronaut:
      server:
        host-resolution:
          protocol-header: X-Forwarded-Proto
          host-header: Host
    ```

=== "ENV"

    ```bash
    MICRONAUT_SERVER_HOST_RESOLUTION_PROTOCOL_HEADER=X-Forwarded-Proto
    MICRONAUT_SERVER_HOST_RESOLUTION_HOST_HEADER=Host
    ```

!!! note
    Once these are set, **only the configured headers are used** for the host resolution, the `X-Forwarded-Host` and `Forwarded` headers are ignored.

!!! tip
    If you only open _Kuvasz_ over HTTPS, it's recommended to make the [**session cookie secure**](../setup/configuration.md#secure-session-cookie) too.

#### Verifying the result

Open your browser's developer tools, click the **"Login (OIDC)"** button on the login page, and check the `redirect_uri` parameter in the `Location` header of the `/oauth/login/oidc` response. It should start with the same `https://your-kuvasz-host` you're using in the browser, and it should be **exactly the same** as the one you registered at your OIDC provider.

#### Exposing status pages on subdomains behind a reverse proxy

You can show your status pages on their own subdomain (e.g. `status.your-domain.com`), without exposing anything else of _Kuvasz_ there. The reverse proxy has to do two things:

- send the requests of `/public` to _Kuvasz_ **as they are**, because the styles, the scripts and the images of the page are there,
- add `/status` to the beginning of **every other path**, because this is where the status pages are.

=== "Caddy"

    ```text title="Caddyfile"
    status.your-domain.com {
        rewrite /public/* {uri}
        rewrite * /status{uri}
        reverse_proxy YOUR_KUVASZ_HOST:8080
    }
    ```

=== "Nginx"

    ```nginx
    server {
        listen 443 ssl;
        server_name status.your-domain.com;
        ssl_certificate /etc/nginx/certs/your-domain.com.crt;
        ssl_certificate_key /etc/nginx/certs/your-domain.com.key;

        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-Host $host;
        proxy_set_header X-Forwarded-Proto $scheme;

        location /public/ {
            proxy_pass http://YOUR_KUVASZ_HOST:8080;
        }

        location / {
            proxy_pass http://YOUR_KUVASZ_HOST:8080/status/; # (1)!
        }
    }
    ```

    1.  Don't leave out the `/` from the end, otherwise the custom status pages don't work.

=== "Traefik"

    ```yaml title="docker-compose.yml"
    services:
      kuvasz:
        # ...
        labels:
          - "traefik.enable=true"
          # The status pages
          - "traefik.http.routers.kuvasz-status.rule=Host(`status.your-domain.com`)"
          - "traefik.http.routers.kuvasz-status.entrypoints=websecure" # (1)!
          - "traefik.http.routers.kuvasz-status.tls=true"
          - "traefik.http.routers.kuvasz-status.middlewares=kuvasz-status-prefix"
          - "traefik.http.middlewares.kuvasz-status-prefix.addprefix.prefix=/status"
          # The styles, the scripts and the images
          - "traefik.http.routers.kuvasz-status-assets.rule=Host(`status.your-domain.com`) && PathPrefix(`/public/`)" # (2)!
          - "traefik.http.routers.kuvasz-status-assets.entrypoints=websecure"
          - "traefik.http.routers.kuvasz-status-assets.tls=true"
          - "traefik.http.services.kuvasz.loadbalancer.server.port=8080"
    ```

    1.  The name of the HTTPS entry point in your own _Traefik_ configuration.
    2.  Don't leave out the `/` from the end, otherwise the custom status pages whose slug starts with `public` don't work.

With these examples, `status.your-domain.com` shows the [default status page](status-pages.md#the-default-status-page), and `status.your-domain.com/your-custom-status-page` shows the [custom one](status-pages.md#custom-status-pages) with the `your-custom-status-page` slug. Only the **public** status pages can be opened this way.

!!! note "Refreshing the status pages"
    The status pages refresh themselves in place every minute, by requesting the very same URL they were opened on, so no extra rule is needed for that. The refresh is told apart from a full page load by its `HX-Request` header, so make sure that your proxy forwards the request headers (the examples above do), and if it caches the responses, that it honors their `Vary: HX-Request` header.

### Running Kuvasz as a non-root user

The official _Docker_ image runs as `root` by default, but _Kuvasz_ doesn't need any privileges: it listens on port `8080` (no need to bind a privileged port), it logs to the standard output, and the only place it writes to is `/tmp` (the temporary files of the [YAML](#backup-restore-with-yaml) and [CSV](../features/incidents.md#exporting-incidents) exports). So you can run it with **any user and group ID**, and the IDs don't even have to exist inside the image.

If you'd like to harden your container even further, you can drop every _Linux_ capability and make the root filesystem read-only as well:

```yaml title="docker-compose.yml" hl_lines="4-12"
services:
  kuvasz:
    image: kuvaszmonitoring/kuvasz:latest
    user: "1000:1000" # (1)!
    cap_drop: # (2)!
      - ALL
    security_opt:
      - no-new-privileges:true
    read_only: true # (3)!
    tmpfs:
      - /tmp
    # ...
    volumes:
      - ./kuvasz.yml:/config/kuvasz.yml:ro # (4)!
```

1.  Any `UID:GID` pair works, pick the one that suits your host the best.
2.  _Kuvasz_ doesn't need any capabilities, not even for the [ICMP monitors](icmp-monitors.md) (see the details below).
3.  Optional. If you make the root filesystem read-only, `/tmp` has to stay writable (e.g. with a `tmpfs` mount like above), otherwise the YAML exports (_Settings > Backup & Restore_) and the CSV export of the incidents fail with an `Internal Server Error`, and `Read-only file system` in the logs.
4.  The configuration file has to be **readable by the user** you've chosen (e.g. `chmod 644 kuvasz.yml`), otherwise _Kuvasz_ won't start.

!!! tip "Kubernetes (Helm)"

    The [**official Helm chart**](../setup/helm-deployment.md) already does all of this out of the box: it runs _Kuvasz_ as `1000:1000`, without any capabilities, with a read-only root filesystem and a writable `/tmp`. See its [**security context**](../setup/helm-deployment.md#security-context) for the details.

#### Things to keep in mind

- **Every file you mount** has to be readable by the chosen user, not just your `kuvasz.yml`: the [additional configuration files and secrets](#splitting-your-configuration-into-multiple-files), the [custom `cacerts`](#providing-a-custom-root-certificate-for-ssl-checks), the [TLS certificates of your Docker hosts](docker-hosts.md#tls), etc.
- **ICMP monitors** use the `ping` command of the image, which falls back to **unprivileged ICMP sockets** when it's not run by `root`. These are only allowed for the groups covered by the `net.ipv4.ping_group_range` kernel parameter, which _Docker_ sets to **every group** (`0 2147483647`) for the containers by default, so it works out of the box. However, if you run the container with `network_mode: host`, the value of the **host** is used, and if it doesn't cover your group, your ICMP monitors will be **DOWN** with a `ping: permission denied (are you root?)` error. In that case, extend the range on the host (e.g. `sysctl -w net.ipv4.ping_group_range="0 2147483647"`, and persist it under `/etc/sysctl.d/`), or don't use the host network. Adding the `NET_RAW` capability to the container **won't help**, because the capabilities aren't passed to the processes of a non-root user.
- **Docker monitors** using the **local socket** (`unix:///var/run/docker.sock`) need access to the socket, which belongs to the `docker` group of the host (or to `root` on _Docker Desktop_), so its ID has to be added with `group_add` (see the [**example**](docker-hosts.md#local-daemon-with-docker-compose)). Otherwise, your monitors will be **DOWN** with a `The Docker host "local" cannot be reached: Permission denied` error. Using a [**socket proxy**](docker-hosts.md#behind-a-socket-proxy) instead avoids the problem entirely.
- If you [connect to _PostgreSQL_ through its **unix socket**](../setup/configuration.md#connecting-through-a-unix-socket), the chosen user needs access to the socket file too, which the default permissions of _PostgreSQL_ usually allow.

### Providing a custom root certificate for SSL checks

If you want to use a **custom root certificate** for SSL checks (e.g. if you're using a self-signed certificate, or a private CA), you can provide it by modifying the _Java Keystore_ (JKS) in use, to add your custom root certificate to it.

The advantage of this approach is, that you only need to do the following steps when:

- you have a new cert, or you would like to update the existing custom one
- we change the base image of the _Docker_ build (should not happen in the near future)

Otherwise you can just use your own "patched" `cacerts` for every new version of Kuvasz.

#### Preparing the custom `cacerts` file

```shell
# 1. Pull the current image
docker pull kuvaszmonitoring/kuvasz:latest
# 2. Copy the "original" cacerts to a local file
docker run --rm --entrypoint cat kuvaszmonitoring/kuvasz:latest /opt/java/openjdk/lib/security/cacerts > cacerts
# 3. This is the tricky step: we attach back the current folder where the cacerts, and also the custom certificate should exist and we add the custom certificate to the keystore
docker run --rm --entrypoint sh -v "$(pwd)":/tmp/certs kuvaszmonitoring/kuvasz:latest -c 'cd /tmp/certs && keytool -keystore cacerts -storepass changeit -noprompt -trustcacerts -importcert -alias your-custom-alias -file your-custom-cert.crt'
```

Watch out for `your-custom-alias` and `your-custom-cert.crt` in the example, these are the moving parts, depending on your own preferences.

#### Attaching the modified `cacerts` to Kuvasz

This is easier, and quite straightforward, you just need to mount another volume with your `cacerts` file from the steps above:

```yaml
# ...
volumes:
  - /path/to/your/patched/cacerts:/opt/java/openjdk/lib/security/cacerts:ro
# ...
```
Make sure that you completely re-create your container after these changes!

## Operations

### Backup & Restore with YAML

If you manage your monitors, status pages and maintenance windows on the Web UI or with the API, you can save them to _YAML_ files. This is useful as a backup, or if you want to move them to another instance, or to your _YAML_ configuration file.

!!! warning "What is not in the backup"

    These files only contain the settings. The history (incidents, response times, etc.) is in your database, so **back up your database** too if it's important to you. Your integrations are not in these files either, because they are in your configuration file already.

#### Creating a backup

On the **Web UI**, go to _Settings > Backup & Restore_, and download a file for each of them. You can do the same with the **API**:

```bash
curl -H "X-API-KEY: YourApiKey" -o monitors.yml "http://your.kuvasz.host/api/v2/monitors/export/yaml"
curl -H "X-API-KEY: YourApiKey" -o status-pages.yml "http://your.kuvasz.host/api/v2/status-pages/export/yaml"
curl -H "X-API-KEY: YourApiKey" -o maintenance-windows.yml "http://your.kuvasz.host/api/v2/maintenance-windows/export/yaml"
```

#### Restoring a backup

You can import the files at the same place on the **Web UI**, or with the [**API**](https://api-docs.kuvasz-uptime.dev). Do it in this order:

1. Add your **integrations, proxies and Docker hosts** to the configuration file of the instance, if they are not there yet, and restart it. If a monitor uses a proxy or a Docker host that doesn't exist, the import is rejected. Missing integrations are only skipped.
2. Import the **monitors**.
3. Import the **status pages** and the **maintenance windows**, because they refer to the monitors.

!!! danger "An import can delete things"

    Everything that is **not in the backup is deleted**, e.g. a status page that you created after the backup. Turn on **Simulate only (dry run)** first, to see what would change. You can find the exact rules at the [monitors](managing-monitors/index.md#management-methods-good-to-know), the [status pages](status-pages.md#management-methods) and the [maintenance windows](maintenance-windows.md#management-methods), on their _YAML_ tabs.

#### Moving to a YAML configuration

If you'd like to manage everything in your _YAML_ configuration file from now on, copy the content of the files into it, and restart _Kuvasz_. After that, you **can't change them** on the Web UI or with the API.

If you change your mind, remove these sections from your configuration file, and restart _Kuvasz_ again. Everything is kept, and you can use the Web UI and the API as before.

### Enable trace logging of HTTP requests/responses

If you want to **debug one of your monitors**, you can enable trace logging of HTTP requests and responses. This will log all the requests and responses made by _Kuvasz_ to your monitors. All you need to do is to add the following configuration to your _YAML_ configuration file:

```yaml
logger:
  levels:
    io.micronaut.http.client: TRACE # (1)!
```

1. You can also use `DEBUG`, but it won't log the request and response bodies, only the headers and status codes.

## Dashboards

### Homepage integration

[Homepage](https://gethomepage.dev/) is a really nice open-source tool to create a personal dashboard with links, widgets, and more. You can integrate Kuvasz into your homepage dashboard by using their [custom API widget](https://gethomepage.dev/widgets/services/customapi/).

The examples below don't necessarily map all the possible fields, but they give you a good starting point to create your own widgets.

#### Global HTTP stats

![global HTTP stats on homepage](../images/examples/homepage-global-stats.webp){ loading=lazy }

??? example "Expand for example configuration"
    ```yaml
    - Global HTTP stats:
        id: kuvasz-http-stats
        icon: sh-kuvasz
        widget:
          type: customapi
          display: list
          url: https://demo.kuvasz-uptime.dev/api/v2/http-monitors/stats
          refreshInterval: 300
          headers:
             X-Api-Key: KuvaszDemoAPIKey
          mappings:
            - label: Total
              field: actual.uptimeStats.total
            - label: Up
              field: actual.uptimeStats.up
            - label: Down
              field: actual.uptimeStats.down
            - label: Paused
              field: actual.uptimeStats.paused
            - label: Pending
              field: actual.uptimeStats.inProgress
            - label: Last incident
              field: actual.uptimeStats.lastIncident
              format: date
              locale: en
              dateStyle: long
              timeStyle: long
            - label: Incidents (last 7 days)
              field: history.uptimeStats.incidents
            - label: Affected monitors (last 7 days)
              field: history.uptimeStats.affectedMonitors
            - label: Uptime ratio (last 7 days)
              field: history.uptimeStats.uptimeRatio
              format: float
              scale: 100
              suffix: '%'
            - label: Total downtime (last 7 days)
              field: history.uptimeStats.totalDowntimeSeconds
              format: duration
            - label: SSL Valid
              field: actual.sslStats.valid
            - label: SSL Invalid
              field: actual.sslStats.invalid
            - label: SSL Expiring
              field: actual.sslStats.willExpire
    ```

#### Individual monitor stats

![individual monitor stats on homepage](../images/examples/homepage-monitor-stats.webp){ loading=lazy }

??? example "Expand for example configuration"
    ```yaml
    - kuvasz-uptime.dev stats:
        id: kuvasz-uptime-http-stats
        icon: sh-kuvasz
        widget:
          type: customapi
          display: list
          url: https://demo.kuvasz-uptime.dev/api/v2/http-monitors/38/stats
          refreshInterval: 300
          headers:
            X-Api-Key: KuvaszDemoAPIKey
          mappings:
            - label: Average latency
              field: latencyStats.averageLatencyInMs
              format: number
              suffix: ms
            - label: P95 latency
              field: latencyStats.p95LatencyInMs
              format: number
              suffix: ms
    
            - label: Incidents (last 7 days)
              field: uptimeHistory.incidents
            - label: Uptime ratio (last 7 days)
              field: uptimeHistory.uptimeRatio
              format: float
              scale: 100
              suffix: '%'
            - label: Total downtime (last 7 days)
              field: uptimeHistory.totalDowntimeSeconds
              format: duration
    ```

#### Individual monitor details

![individual monitor details on homepage](../images/examples/homepage-monitor-details.webp){ loading=lazy }

??? example "Expand for example configuration"
    ```yaml
    - kuvasz-uptime.dev details:
        id: kuvasz-uptime-http-details
        icon: sh-kuvasz
        widget:
          type: customapi
          display: list
          url: https://demo.kuvasz-uptime.dev/api/v2/http-monitors/38
          refreshInterval: 300
          headers:
            X-Api-Key: KuvaszDemoAPIKey
          mappings:
            - label: Name
              field: name
            - label: Status
              field: uptimeStatus
              remap:
                - value: UP
                  to: 🟢
                - value: DOWN
                  to: 🔴
                - any: true
                  to: 🟡
            - label: Status started
              field: uptimeStatusStartedAt
              format: relativeDate
              locale: en
              style: long
            - label: Last check
              field: lastUptimeCheck
              format: relativeDate
              locale: en
              style: long
            - label: Next check
              field: nextUptimeCheck
              format: relativeDate
              locale: en
              style: long
            - label: SSL status
              field: sslStatus
              remap:
                - value: VALID
                  to: 🔒
                - value: INVALID
                  to: 🔓
                - value: WILL_EXPIRE
                  to: 🕣
                - any: true
                  to: 🟡
            - label: Last SSL check
              field: lastSSLCheck
              format: relativeDate
              locale: en
              style: long
    ```

#### Overview with a clickable list of monitors

![dynamic list of monitors on homepage](../images/examples/homepage-monitor-list.webp){ loading=lazy }

??? example "Expand for example configuration"
    ```yaml
    - Monitors:
        id: kuvasz-uptime-http-dynamic-list
        icon: sh-kuvasz
        widget:
          type: customapi
          display: dynamic-list
          url: https://demo.kuvasz-uptime.dev/api/v3/http-monitors?enabled=true&size=10000
          refreshInterval: 300
          headers:
            X-Api-Key: KuvaszDemoAPIKey
          mappings:
            items: result
            name: name
            label: uptimeStatus
            limit: 5
            format: text
            remap:
              - value: UP
                to: 🟢
              - value: DOWN
                to: 🔴
              - any: true
                to: 🟡
            target: https://demo.kuvasz-uptime.dev/http-monitors/{id}
    ```

### Glance custom widgets

[Glance](https://github.com/glanceapp/glance) is a self-hosted dashboard that lets you put all your feeds, widgets and services on a single page. You can integrate _Kuvasz_ into your Glance dashboard using its [`custom-api` widget](https://github.com/glanceapp/glance/blob/main/docs/custom-api.md).

!!! tip

    If you have the [authentication disabled](../setup/configuration.md#toggling-authentication), you can skip the `api-key` option and the `X-Api-Key` header in the templates.

Across all the widgets it's better to set your host and API key via environment variables (e.g. `KUVASZ_HOST` and `KUVASZ_API_KEY`), so you don't have to repeat them in every widget.

#### Global stats

This widget can be used for both HTTP and push monitor stats, depending on the configuration. It shows the total count, the up and down monitors, the number of incidents, the affected monitors and the uptime ratio over a given period.

![Kuvasz stats widget on Glance](../images/examples/kuvasz-glance-http-stats-preview.webp){ loading=lazy }

**Options**

* `base-url`: your Kuvasz host (mandatory)
* `api-key`: your API key for Kuvasz (optional if you disabled authentication)
* `monitor-type`: `http`, `push`, `icmp`, `tcp`, `dns` or `docker` (mandatory)
* `period`: an ISO-8601 period string for the cumulative stats (incidents, affected monitors, uptime ratio), e.g. `PT24H` or `P7D`. The widget default is 24 hours (`PT24H`).

??? example "Expand for example configuration"
    ```yaml
    - type: custom-api
      title: Kuvasz HTTP stats
      cache: 5m
      options:
        base-url: ${KUVASZ_HOST}
        api-key: ${KUVASZ_API_KEY}
        period: P7D
        monitor-type: http
      template: |
        {{/* Required config options */}}
        {{ $baseURL := .Options.StringOr "base-url" "" }}
        {{ $monitorType := .Options.StringOr "monitor-type" "" }}
    
        {{/* Optional config options */}}
        {{ $apiKey := .Options.StringOr "api-key" "" }}
        {{ $period := .Options.StringOr "period" "PT24H" }}
    
        {{ $stats := newRequest (print $baseURL "/api/v2/" $monitorType "-monitors/stats/?period=" $period )
          | withHeader "X-Api-Key" $apiKey
          | getResponse }}
        {{ $uptimeValue := mul 100 ($stats.JSON.Float "history.uptimeStats.uptimeRatio") }}
    
        <div class="widget-small-content-bounds">
          <div style="display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 10px; text-align: center;">
            <div>
              <p class="size-h3 color-highlight">{{ $stats.JSON.Int "actual.uptimeStats.total" }}</p>
              <p class="size-h6">TOTAL</p>
            </div>
            <div>
              <p class="size-h3 color-highlight">{{ $stats.JSON.Int "actual.uptimeStats.up" }}</p>
              <p class="size-h6">UP</p>
            </div>
            <div>
              <p class="size-h3 color-highlight">{{ $stats.JSON.Int "actual.uptimeStats.down" }}</p>
              <p class="size-h6">DOWN</p>
            </div>
          </div>
          <div style="display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 10px; text-align: center;">
            <div>
              <p class="size-h3 color-highlight">{{ $stats.JSON.Int "history.uptimeStats.incidents" }}</p>
              <p class="size-h6">INCIDENTS</p>
            </div>
            <div>
              <p class="size-h3 color-highlight">{{ $stats.JSON.Int "history.uptimeStats.affectedMonitors" }}</p>
              <p class="size-h6">AFFECTED</p>
            </div>
            <div>
              <p class="size-h3 color-highlight">{{ printf "%.2f" $uptimeValue }}%</p>
              <p class="size-h6">UPTIME</p>
            </div>
          </div>
        </div>
    ```

#### HTTP, ICMP, TCP, DNS and Docker monitors

A single widget for the HTTP, ICMP, TCP, DNS and Docker monitors, since they only differ in what they show about each monitor. It lists the monitors of the configured type with their target, uptime ratio, type-specific metrics (configurable) and state. You can also set up custom icons, URLs, or decide which monitors to show. Add it once per monitor type you'd like to display.

=== "Full style"

    ![Kuvasz HTTP monitors widget (full style) on Glance](../images/examples/kuvasz-glance-preview.webp){ loading=lazy }

=== "Compact style"

    ![Kuvasz HTTP monitors widget (compact style) on Glance](../images/examples/kuvasz-glance-http-compact-preview.webp){ loading=lazy }

| Monitor type | Target                                           | Metrics                             |
|--------------|--------------------------------------------------|-------------------------------------|
| `http`       |                                                  | latency                             |
| `icmp`       | the host                                         | latency, and optionally packet loss |
| `tcp`        | `host:port`                                      | connect latency                     |
| `dns`        | the queried name                                 | resolution latency                  |
| `docker`     | `host/container`, and the image of the container | CPU and memory usage                |

The metrics (except the uptime ratio) are only available when metrics history is enabled on the given monitor (see the [HTTP](http-monitors.md), [ICMP](icmp-monitors.md), [TCP](tcp-monitors.md), [DNS](dns-monitors.md) and [Docker](docker-monitors.md#metrics-history-enabled) monitors).

**Options**

* `base-url`: your Kuvasz host (mandatory)
* `api-key`: your API key for Kuvasz (optional if you disabled authentication)
* `monitor-type`: `http`, `icmp`, `tcp`, `dns` or `docker` (mandatory)
* `style`: either `full` or `compact`. The full version can have custom icons and displays every metric, while the compact variant only shows 1 metric and doesn't support custom icons. Default is `full`.
* `period`: an ISO-8601 period string for the cumulative stats, e.g. `PT24H` or `P7D`. The widget default is 24 hours (`PT24H`).
* `show-metrics`: whether to load and display metrics at all. Be aware that showing metrics for a lot of monitors could slow down your dashboard, since the metrics need to be fetched on a per-monitor basis.
* `compact-metric`: the metric to show in the compact variant, default is `uptime`. Besides `uptime`, it can be `latency` (`http`, `icmp`, `tcp` and `dns`), `packet-loss` (`icmp`), or `cpu` and `memory` (`docker`)
* `latency-metric`: the latency metric to show (`http`, `icmp`, `tcp` and `dns`), one of `average`, `min`, `max`, `p90`, `p95`, `p99`, default is `average`
* `show-packet-loss`: whether to display the packet loss metric next to the latency in the full variant (`icmp` only), default is `false`
* `packet-loss-metric`: the packet loss metric to show (`icmp` only), one of `average`, `min`, `max`, `p90`, `p95`, `p99`, default is `average`
* `resource-metric`: the CPU and memory usage metric to show (`docker` only), one of `average`, `min`, `max`, default is `average`
* `show-failing-only`: if `true`, only the failing (down) monitors will be shown
* `show-configured-only`: if `true`, only the explicitly configured monitors will be shown (see below)

**Explicit monitor configs**

Under `options` you can configure your monitors by their name, adding custom icons or overwriting their links (by default the _Kuvasz_ monitor detail page is used as the link). To use a custom icon, use the monitor's name as the property key with any of the following:

* Simple Icons with the `si:` prefix
* Dashboard icons with `di:`
* Material Design Icons with `mdi:`
* Self-hosted icons with `sh:`
* or a plain, direct URL to an image

```yaml
'cnn.com': si:cnn # using Simple Icons
'cnn.com-url': https://cnn.com # overwriting the monitor's link on the dashboard
```

When `show-configured-only` is `true`, only the monitors that have a custom icon or a custom URL will be shown.

??? example "Expand for example configuration"
    ```yaml
    - type: custom-api
      title: HTTP monitors
      cache: 5m
      options:
        base-url: ${KUVASZ_HOST}
        api-key: ${KUVASZ_API_KEY}
        monitor-type: http
        style: full
        period: P1D
        show-metrics: true
        compact-metric: latency
        latency-metric: p95
        show-failing-only: false
        show-configured-only: true
        'cnn.com': si:cnn
        'cnn.com-url': https://cnn.com
        'google.de': si:google
        'DOWN monitor example-url': https://example.com
      template: |
        {{/* Required config options */}}
        {{ $baseURL := .Options.StringOr "base-url" "" }}
        {{ $monitorType := .Options.StringOr "monitor-type" "" }}
    
        {{/* Optional config options */}}
        {{ $apiKey := .Options.StringOr "api-key" "" }}
        {{ $period := .Options.StringOr "period" "PT24H" }}
        {{ $style := .Options.StringOr "style" "full" }}
        {{ $showMetrics := .Options.BoolOr "show-metrics" false }}
        {{ $compactMetric := .Options.StringOr "compact-metric" "uptime" }}
        {{ $latencyMetric := .Options.StringOr "latency-metric" "average" }}
        {{ $showPacketLoss := .Options.BoolOr "show-packet-loss" false }}
        {{ $packetLossMetric := .Options.StringOr "packet-loss-metric" "average" }}
        {{ $resourceMetric := .Options.StringOr "resource-metric" "average" }}
        {{ $showFailingOnly := .Options.BoolOr "show-failing-only" false }}
        {{ $showOnlyConfigured := .Options.BoolOr "show-configured-only" false }}
    
        {{ $monitors := newRequest (print $baseURL "/api/v3/" $monitorType "-monitors?enabled=true&size=10000")
          | withHeader "X-Api-Key" $apiKey
          | getResponse }}
    
        {{ $options := .Options }}
        {{ $isCompact := eq $style "compact" }}
        {{ $statusIconClass := "monitor-site-status-icon" }}
        {{ if $isCompact }} {{ $statusIconClass = "monitor-site-status-icon-compact" }} {{ end }}
        {{ $displayedItems := 0 }}
    
        <ul class="dynamic-columns {{ if $isCompact }}list-gap-8{{ else }}list-gap-20 list-with-separator{{ end }}">
        {{ range $i, $monitor := $monitors.JSON.Array "result" }}
            {{ $name := $monitor.String "name" }}
            {{ $key := $monitor.String "id" }}
            {{ $icon := $options.StringOr $name "" }}
            {{ $linkUrlOption := $options.StringOr (concat $name "-url") "" }}
            {{ $linkUrl := $options.StringOr (concat $name "-url") (concat $baseURL "/" $monitorType "-monitors/" $key) }}
            {{ $status := $monitor.String "uptimeStatus" }}
            {{ $isUp := eq $status "UP" }}
            {{ $isDown := eq $status "DOWN" }}
    
            {{ if and $showFailingOnly (not $isDown) }} {{ continue }} {{ end }}
            {{ if and $showOnlyConfigured (eq $linkUrlOption "") (eq $icon "") }} {{ continue }} {{ end }}
            {{ $displayedItems = add $displayedItems 1 }}
    
            {{/* What is monitored, if the type has anything worth showing */}}
            {{ $target := "" }}
            {{ if eq $monitorType "tcp" }}
              {{ $target = concat ($monitor.String "host") ":" ($monitor.String "port") }}
            {{ else if eq $monitorType "docker" }}
              {{ $target = concat ($monitor.String "dockerHost") "/" ($monitor.String "container") }}
            {{ else if ne $monitorType "http" }}
              {{ $target = $monitor.String "host" }}
            {{ end }}
            {{ $image := $monitor.String "image" }}
    
            {{/* The metrics, formatted once for both styles; the ones a type doesn't have stay empty */}}
            {{ $uptime := "" }}
            {{ $latency := "" }}
            {{ $packetLoss := "" }}
            {{ $cpu := "" }}
            {{ $memory := "" }}
            {{ if $showMetrics }}
              {{ $stats := newRequest (print $baseURL "/api/v2/" $monitorType "-monitors/" $key "/stats/?period=" $period )
                  | withHeader "X-Api-Key" $apiKey
                  | getResponse }}
              {{ $uptime = printf "%.2f%%" (mul 100 ($stats.JSON.Float "uptimeHistory.uptimeRatio")) }}
              {{ if $stats.JSON.Exists "latencyStats.averageLatencyInMs" }}
                {{ $latency = printf "%dms" ($stats.JSON.Int (printf "latencyStats.%sLatencyInMs" $latencyMetric)) }}
              {{ end }}
              {{ if $stats.JSON.Exists "packetLossStats.averagePacketLossPercentage" }}
                {{ $packetLoss = printf "%d%% loss" ($stats.JSON.Int (printf "packetLossStats.%sPacketLossPercentage" $packetLossMetric)) }}
              {{ end }}
              {{ if $stats.JSON.Exists "cpuStats.averageCpuUsagePercentage" }}
                {{ $cpu = printf "%.1f%% CPU" ($stats.JSON.Float (printf "cpuStats.%sCpuUsagePercentage" $resourceMetric)) }}
              {{ end }}
              {{ if $stats.JSON.Exists "memoryStats.averageMemoryUsageBytes" }}
                {{ $memory = printf "%.0f MiB" (div ($stats.JSON.Float (printf "memoryStats.%sMemoryUsageBytes" $resourceMetric)) 1048576) }}
              {{ end }}
            {{ end }}
    
            {{ if $isCompact }}
              {{ $compactValue := $uptime }}
              {{ if eq $compactMetric "latency" }} {{ $compactValue = $latency }}
              {{ else if eq $compactMetric "packet-loss" }} {{ $compactValue = $packetLoss }}
              {{ else if eq $compactMetric "cpu" }} {{ $compactValue = $cpu }}
              {{ else if eq $compactMetric "memory" }} {{ $compactValue = $memory }}
              {{ end }}
    
              <div class="flex items-center gap-12">
                <a class="size-title-dynamic color-highlight text-truncate block grow" href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">{{ $name }}</a>
                {{ if $compactValue }}
                  <a href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer"><div>{{ $compactValue }}</div></a>
                {{ end }}
            {{ else }}
              {{ $iconUrl := "" }}
              {{ if $icon }}
                {{ $iconPrefix := findMatch "^(si|di|mdi|sh):" $icon }}
                {{ $iconBase := replaceMatches "^(si|di|mdi|sh):" "" $icon }}
    
                {{ $iconExt := findMatch "\\.[a-z]+$" $iconBase }}
                {{ $iconExt := replaceMatches "\\." "" $iconExt }}
                {{ $iconBase = replaceMatches "\\.[a-z]+$" "" $iconBase }}
                {{ if eq $iconExt "" }} {{ $iconExt = "svg" }} {{ end }}
    
                {{ if eq $iconPrefix "si:" }}
                  {{ $iconUrl = concat "https://cdn.jsdelivr.net/npm/simple-icons@latest/icons/" $iconBase ".svg" }}
                {{ else if eq $iconPrefix "di:" }}
                  {{ $iconUrl = concat "https://cdn.jsdelivr.net/gh/homarr-labs/dashboard-icons/" $iconExt "/" $iconBase "." $iconExt }}
                {{ else if eq $iconPrefix "mdi:" }}
                  {{ $iconUrl = concat "https://cdn.jsdelivr.net/npm/@mdi/svg@latest/svg/" $iconBase ".svg" }}
                {{ else if eq $iconPrefix "sh:" }}
                  {{ $iconUrl = concat "https://cdn.jsdelivr.net/gh/selfhst/icons@main/png/" $iconBase ".png" }}
                {{ else }}
                  {{ $iconUrl = $icon }}
                {{ end }}
              {{ end }}
    
              <div class="monitor-site flex items-center gap-15">
                {{ if $iconUrl }}
                  <a href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">
                    <img class="monitor-site-icon" src="{{ $iconUrl | safeURL }}" alt="" loading="lazy">
                  </a>
                {{ end }}
                <div class="grow min-width-0">
                  <a class="size-h3 color-highlight text-truncate block" href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">{{ $name }}</a>
                  <ul class="list-horizontal-text">
                    {{ if $target }} <li class="color-subdue">{{ $target }}</li> {{ end }}
                    {{ if $image }} <li class="color-subdue">{{ $image }}</li> {{ end }}
                    {{ if $uptime }} <li class="{{ if $isDown }}color-negative{{ end }}">{{ $uptime }}</li> {{ end }}
                    {{ if $latency }} <li>{{ $latency }}</li> {{ end }}
                    {{ if and $showPacketLoss $packetLoss }} <li>{{ $packetLoss }}</li> {{ end }}
                    {{ if $cpu }} <li>{{ $cpu }}</li> {{ end }}
                    {{ if $memory }} <li>{{ $memory }}</li> {{ end }}
                  </ul>
                </div>
            {{ end }}
    
              {{ if $isUp }}
                <div class="{{ $statusIconClass }}">
                  <a href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">
                    <svg fill="var(--color-positive)" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20">
                      <path fill-rule="evenodd" d="M10 18a8 8 0 1 0 0-16 8 8 0 0 0 0 16Zm3.857-9.809a.75.75 0 0 0-1.214-.882l-3.483 4.79-1.88-1.88a.75.75 0 1 0-1.06 1.061l2.5 2.5a.75.75 0 0 0 1.137-.089l4-5.5Z" clip-rule="evenodd" />
                    </svg>
                  </a>
                </div>
              {{ else if $isDown }}
                <div class="{{ $statusIconClass }}" title="{{ $monitor.String "uptimeError" }}">
                  <a href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">
                    <svg fill="var(--color-negative)" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20">
                      <path fill-rule="evenodd" d="M8.485 2.495c.673-1.167 2.357-1.167 3.03 0l6.28 10.875c.673 1.167-.17 2.625-1.516 2.625H3.72c-1.347 0-2.189-1.458-1.515-2.625L8.485 2.495ZM10 5a.75.75 0 0 1 .75.75v3.5a.75.75 0 0 1-1.5 0v-3.5A.75.75 0 0 1 10 5Zm0 9a1 1 0 1 0 0-2 1 1 0 0 0 0 2Z" clip-rule="evenodd" />
                    </svg>
                  </a>
                </div>
              {{ else }}
                <div class="{{ $statusIconClass }}" title="Not checked yet">
                  <a href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">
                    <svg fill="var(--color-text-subdue)" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20">
                      <path fill-rule="evenodd" d="M10 18a8 8 0 1 0 0-16 8 8 0 0 0 0 16ZM7 9.25a.75.75 0 0 0 0 1.5h6a.75.75 0 0 0 0-1.5H7Z" clip-rule="evenodd" />
                    </svg>
                  </a>
                </div>
              {{ end }}
            </div>
        {{ end }}
        </ul>
    
        {{ if eq $displayedItems 0 }}
          <div class="flex items-center justify-center gap-10 padding-block-5">
            <p>All monitors are up</p>
            <svg class="shrink-0" style="width: 1.7rem;" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="var(--color-positive)">
              <path fill-rule="evenodd" d="M2.25 12c0-5.385 4.365-9.75 9.75-9.75s9.75 4.365 9.75 9.75-4.365 9.75-9.75 9.75S2.25 17.385 2.25 12Zm13.36-1.814a.75.75 0 1 0-1.22-.872l-3.236 4.53L9.53 12.22a.75.75 0 0 0-1.06 1.06l2.25 2.25a.75.75 0 0 0 1.14-.094l3.75-5.25Z" clip-rule="evenodd" />
            </svg>
          </div>
        {{ end }}
    ```

#### Push monitors

Very similar to the [compact style](#http-icmp-tcp-dns-and-docker-monitors) of the widget above, but only the uptime ratio is shown, since latency is not relevant here.

![Kuvasz push monitors widget on Glance](../images/examples/kuvasz-glance-push-preview.webp){ loading=lazy }

**Options**

* `base-url`: your Kuvasz host (mandatory)
* `api-key`: your API key for Kuvasz (optional if you disabled authentication)
* `period`: an ISO-8601 period string for the cumulative stats, e.g. `PT24H` or `P7D`. The widget default is 24 hours (`PT24H`).
* `show-uptime`: whether to load and display the uptime ratio. Be aware that showing it for a lot of monitors could slow down your dashboard, since it's fetched on a per-monitor basis.
* `show-failing-only`: if `true`, only the failing (down) monitors will be shown
* `show-configured-only`: if `true`, only the explicitly configured monitors will be shown (see below)

**Explicit monitor configs**

Under `options` you can configure your monitors by their name, explicitly enabling them, or overwriting their links (by default the _Kuvasz_ monitor detail page is used as the link).

```yaml
'a failing job': true # explicitly adding the monitor to the displayed list
'a failing job-url': https://your-own-url.com # overwriting the link for it
```

When `show-configured-only` is `true`, only the monitors that have an explicit configuration entry (either for the visibility or for the URL) will be shown.

??? example "Expand for example configuration"
    ```yaml
    - type: custom-api
      title: Push monitors
      cache: 5m
      options:
        base-url: ${KUVASZ_HOST}
        api-key: ${KUVASZ_API_KEY}
        period: P1D
        show-uptime: true
        show-failing-only: false
        show-configured-only: false
        'a failing job': true
        'a failing job-url': https://your-own-url.com
      template: |
        {{/* Required config options */}}
        {{ $baseURL := .Options.StringOr "base-url" "" }}
    
        {{/* Optional config options */}}
        {{ $apiKey := .Options.StringOr "api-key" "" }}
        {{ $period := .Options.StringOr "period" "PT24H" }}
        {{ $showUptime := .Options.BoolOr "show-uptime" false }}
        {{ $showFailingOnly := .Options.BoolOr "show-failing-only" false }}
        {{ $showOnlyConfigured := .Options.BoolOr "show-configured-only" false }}
    
        {{ $monitors := newRequest (print $baseURL "/api/v3/push-monitors?enabled=true&size=10000")
          | withHeader "X-Api-Key" $apiKey
          | getResponse }}
    
        {{ $options := .Options }}
        {{ $displayedItems := 0 }}
    
        <ul class="dynamic-columns list-gap-8 ">
        {{ range $i, $monitor := $monitors.JSON.Array "result" }}
            {{ $name := $monitor.String "name" }}
            {{ $key := $monitor.String "id" }}
            {{ $isConfigured := $options.BoolOr $name false }}
            {{ $linkUrlOption := $options.StringOr (concat $name "-url") "" }}
            {{ $linkUrl := $options.StringOr (concat $name "-url") (concat $baseURL "/push-monitors/" $key) }}
            {{ $status := $monitor.String "uptimeStatus" }}
            {{ $isUp := eq $status "UP" }}
            {{ $isDown := eq $status "DOWN" }}
    
            {{ if and $showFailingOnly (not $isDown) }} {{ continue }} {{ end }}
            {{ if and $showOnlyConfigured (eq $linkUrlOption "") (not $isConfigured) }} {{ continue }} {{ end }}
            {{ $displayedItems = add $displayedItems 1 }}
    
            {{ $stats := "" }}
            {{ $uptimeValue := "" }}
    
            {{ if $showUptime }}
              {{ $stats = newRequest (print $baseURL "/api/v2/push-monitors/" $key "/stats/?period=" $period )
                  | withHeader "X-Api-Key" $apiKey
                  | getResponse }}
              {{ $uptimeValue = mul 100 ($stats.JSON.Float "uptimeHistory.uptimeRatio") }}
            {{ end }}
    
            <div class="flex items-center gap-12">
              <a class="size-title-dynamic color-highlight text-truncate block grow" href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">{{ $name }}</a>
              {{ if $showUptime }}
                <a href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">
                  <div>{{ printf "%.2f" $uptimeValue }}%</div>
                </a>
              {{ end }}
    
              {{ if $isUp }}
                <div class="monitor-site-status-icon-compact">
                  <a href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">
                      <svg fill="var(--color-positive)" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20">
                        <path fill-rule="evenodd" d="M10 18a8 8 0 1 0 0-16 8 8 0 0 0 0 16Zm3.857-9.809a.75.75 0 0 0-1.214-.882l-3.483 4.79-1.88-1.88a.75.75 0 1 0-1.06 1.061l2.5 2.5a.75.75 0 0 0 1.137-.089l4-5.5Z" clip-rule="evenodd" />
                      </svg>
                  </a>
                </div>
              {{ else if $isDown }}
                <div class="monitor-site-status-icon-compact" title="{{ $monitor.String "uptimeError" }}">
                  <a href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">
                      <svg fill="var(--color-negative)" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20">
                        <path fill-rule="evenodd" d="M8.485 2.495c.673-1.167 2.357-1.167 3.03 0l6.28 10.875c.673 1.167-.17 2.625-1.516 2.625H3.72c-1.347 0-2.189-1.458-1.515-2.625L8.485 2.495ZM10 5a.75.75 0 0 1 .75.75v3.5a.75.75 0 0 1-1.5 0v-3.5A.75.75 0 0 1 10 5Zm0 9a1 1 0 1 0 0-2 1 1 0 0 0 0 2Z" clip-rule="evenodd" />
                      </svg>
                  </a>
                </div>
              {{ else }}
                <div class="monitor-site-status-icon-compact" title="Not checked yet">
                  <a href="{{ $linkUrl | safeURL }}" target="_blank" rel="noreferrer">
                      <svg fill="var(--color-text-subdue)" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20">
                        <path fill-rule="evenodd" d="M10 18a8 8 0 1 0 0-16 8 8 0 0 0 0 16ZM7 9.25a.75.75 0 0 0 0 1.5h6a.75.75 0 0 0 0-1.5H7Z" clip-rule="evenodd" />
                      </svg>
                  </a>
                </div>
              {{ end }}
            </div>
          {{ end }}
        </ul>
    
        {{ if eq $displayedItems 0 }}
          <div class="flex items-center justify-center gap-10 padding-block-5">
            <p>All sites are online</p>
            <svg class="shrink-0" style="width: 1.7rem;" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="var(--color-positive)">
              <path fill-rule="evenodd" d="M2.25 12c0-5.385 4.365-9.75 9.75-9.75s9.75 4.365 9.75 9.75-4.365 9.75-9.75 9.75S2.25 17.385 2.25 12Zm13.36-1.814a.75.75 0 1 0-1.22-.872l-3.236 4.53L9.53 12.22a.75.75 0 0 0-1.06 1.06l2.25 2.25a.75.75 0 0 0 1.14-.094l3.75-5.25Z" clip-rule="evenodd" />
            </svg>
          </div>
        {{ end }}
    ```

### Home Assistant RESTful integration

!!! warning

    While the methods described below still work, there is a [dedicated integration](../home-assistant.md) for _Kuvasz_, which is the recommended way to integrate your monitors with Home Assistant, as it provides a better user experience, more features, and it's easier to set up and maintain.

_Kuvasz_ can be easily **integrated with Home Assistant** using the [_RESTful_](https://www.home-assistant.io/integrations/rest/) integration by using its [API](../features/api.md). This allows you to create sensors for your most precious monitors and use them in your **automations, scripts**, or just to visualize the status of your monitors. You can even **build your own custom dashboard** with the data from your monitors!

!!! tip

    If you have the [authentication disabled](../setup/configuration.md#toggling-authentication), you can skip setting up your API key as a secret and you can also omit the `X-API-KEY` header in your requests.

#### Define your secret in Home Assistant

```yaml title="secrets.yaml"
kuvasz_api_key: "ThisShouldBeVeryVerySecure"
```

#### Sensor with JSON attributes

```yaml title="configuration.yaml"
sensor:
  - name: "kuvasz docs metrics"
    unique_id: metrics_kuvasz_docs
    platform: rest
    verify_ssl: false
    scan_interval: 60
    resource: http://kuvasz.home/api/v2/http-monitors/107
    headers:
      X-API-KEY: !secret kuvasz_api_key
    value_template: "OK"
    json_attributes:
      - id
      - name
      - url
      - uptimeCheckInterval
      - enabled
      - sslCheckEnabled
      - createdAt
      - updatedAt
      - uptimeStatus
      - uptimeStatusStartedAt
      - lastUptimeCheck
      - nextUptimeCheck
      - sslStatus
      - sslStatusStartedAt
      - lastSSLCheck
      - nextSSLCheck
      - uptimeError
      - sslError
      - requestMethod
      - latencyHistoryEnabled
      - forceNoCache
      - followRedirects
      - crossOriginHeaderPropagation
      - sslExpiryThreshold
      - failureCountThreshold
      - sslValidUntil
      - integrations
      - effectiveIntegrations
```

**Result:**

![HA JSON attributes](../images/examples/ha_json_attributes.webp){ loading=lazy }

#### Binary sensor for uptime as `connectivity`

```yaml
binary_sensor:
  - name: "kuvasz docs uptime status"
    unique_id: uptime_kuvasz_docs
    platform: rest
    verify_ssl: false
    scan_interval: 60
    resource: http://kuvasz.home/api/v2/http-monitors/107
    headers:
      X-API-KEY: !secret kuvasz_api_key
    device_class: connectivity
    value_template: >
      {% set status = value_json.uptimeStatus %}
      {{ status == 'UP' }}
    availability: >
      {{ value_json.uptimeStatus is not none }}
```

**Result:**

![HA connectivity](../images/examples/ha_connectivity.webp){ loading=lazy }
