---
description: "Every setting of Kuvasz, as YAML and as environment variables: authentication, OIDC, database, SMTP, data retention, language and more."
tags:
  - Configuration
  - Reference
---

_Kuvasz_ can be configured in two ways: via a **_YAML_ configuration file, or via environment variables**, and the two can be **freely combined**. Practically every option on this page is available in both formats, and the examples below show both wherever that's the case.

The notable exceptions are the **structured, list-based settings** - [integrations](../management/integrations.md), [Docker hosts](../management/docker-hosts.md), [proxies](../management/proxies.md), and the monitors, [status pages](../management/status-pages.md) or [maintenance windows](../management/maintenance-windows.md) you define in your configuration - which can only be expressed in _YAML_.

!!! info

    The _YAML_ configuration file **should be mounted as a volume** in the _Docker_ container under `/config/kuvasz.yml`.

    === "Docker Compose"

        ```yaml
        services:
          kuvasz:
            # ...
            volumes:
              - /path/to/your/kuvasz.yml:/config/kuvasz.yml
        ```

    If you modify your configuration (via _YAML_ or _ENV_, it doesn't matter), you need to restart the _Kuvasz_ container for the changes to take effect. If you changed an **environment variable**, a simple restart is not enough, because the container keeps the old value. Run `docker compose up -d` instead, which **re-creates the container** with the new one.

!!! tip "Handling secrets"

    If you'd like to keep your credentials, webhook URLs and other sensitive settings out of your _YAML_ configuration file, take a look at the [**Keeping secrets out of your configuration file**](../management/examples.md#keeping-secrets-out-of-your-configuration-file) recipe.

## Setting an option in both places

Set each option **in one place only**. If an option is set both in your _YAML_ file and through its environment variable, **the value in the _YAML_ file wins**, and the environment variable is ignored. For example:

- if your _YAML_ file contains `admin-auth.username`, the `ADMIN_USER` environment variable has no effect
- if your _YAML_ file contains `datasources.default.username` or `datasources.default.password`, the `DATABASE_USER` or `DATABASE_PASSWORD` environment variable has no effect
- if your _YAML_ file contains `datasources.default.url`, the `DATABASE_HOST`, `DATABASE_PORT` and `DATABASE_NAME` environment variables have no effect, because they are only used to build that URL

The exceptions are the environment variables whose name is **the _YAML_ key itself**, in capital letters, with underscores instead of dots and dashes, e.g. `SMTP_CONFIG_HOST` for `smtp-config.host`, or `MICRONAUT_SECURITY_TOKEN_JWT_SIGNATURES_SECRET_GENERATOR_SECRET` for the [JWT signing secret](#jwt-signing-secret). These **always win** over the _YAML_ file. This is useful if you want to make sure that a value can't be changed from the _YAML_ file, e.g. when the database and the admin credentials are managed by your deployment tool:

```bash
DATASOURCES_DEFAULT_URL=jdbc:postgresql://localhost:5432/postgres
DATASOURCES_DEFAULT_USERNAME=change_me
DATASOURCES_DEFAULT_PASSWORD=change_me
ADMIN_AUTH_USERNAME=YourSuperSecretUsername
ADMIN_AUTH_PASSWORD=YourSuperSecretPassword
```

You can also read any environment variable of your own in your _YAML_ file, e.g. `password: ${MY_DB_PASSWORD}`. The value it gets counts as a value of the _YAML_ file, so the rules above apply to it as well.

## Authentication

### Toggling authentication

<!-- md:version 2.0.0 -->
<!-- md:default `true` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    micronaut.security.enabled: true
    ```

=== "ENV"

    ```bash
    ENABLE_AUTH=true
    ```

If it's set to `false`, the authentication will be completely disabled, and you can access the web UI or the API without any credentials.

!!! warning "Disabling authentication"
    If you disable authentication, **anyone can access your Kuvasz instance** (assuming that it's exposed), so make sure to secure it by other means, like a firewall or a reverse proxy with authentication.

    If you're running it locally, or on your private network, it might be fine, but be aware of the risks.

### Authentication max age

<!-- md:version 2.0.0 -->
<!-- md:default `86400` -->
<!-- md:type `number` -->

=== "YAML"

    ```yaml
    micronaut.security.token.generator.access-token.expiration: 86400
    ```

=== "ENV"

    ```bash
    AUTH_MAX_AGE=86400
    ```

The **maximum age of the authentication token** in seconds, default is 24 hours (86400 seconds). After this time, the admin user will need to log in again on the web UI.

### Secure session cookie

<!-- md:default `false` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    micronaut.security.token.cookie.cookie-secure: true
    ```

=== "ENV"

    ```bash
    MICRONAUT_SECURITY_TOKEN_COOKIE_COOKIE_SECURE=true
    ```

If you **always open _Kuvasz_ over HTTPS**, it's recommended to set it to `true`. Your browser will only send the session cookie over HTTPS then, so nobody can steal it from an unencrypted connection.

Don't turn it on if you also open _Kuvasz_ over plain HTTP, because you **won't be able to log in** there.

### JWT signing secret

<!-- md:default _a random value generated on each startup_ -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    micronaut.security.token.jwt.signatures.secret.generator.secret: YOUR_RANDOM_SECRET
    ```

=== "ENV"

    ```bash
    MICRONAUT_SECURITY_TOKEN_JWT_SIGNATURES_SECRET_GENERATOR_SECRET=YOUR_RANDOM_SECRET
    ```

The secret used to **sign the JWT** that backs the web UI session. By default _Kuvasz_ generates a **new random secret on every startup**, which means that the **sessions don't survive a restart** - every logged in user has to log in again after _Kuvasz_ is restarted.

If you want sessions to survive restarts, you can set a fixed one. Create your own with this command, and use its output in place of `YOUR_RANDOM_SECRET`:

```shell
openssl rand -base64 48
```

!!! warning "Keep it secret, keep it strong"
    Anyone who knows this secret can forge valid sessions. Use a **long, random** value, and never one that you found in an example. It has to be at least 32 characters (256 bits) long, otherwise **nobody can log in**. Keep it out of version control, and rotate it if you suspect it leaked (rotating invalidates all existing sessions, forcing a re-login).

### Credentials

!!! note "When are the admin credentials required?"
    The admin username and password are only used by the built-in username/password login form. They are **required when authentication is enabled and [OIDC](#oidc-authentication-optional) is _not_ configured**. When OIDC is enabled, the form-based login is disabled, so you don't need to set `ADMIN_USER` / `ADMIN_PASSWORD` at all.

#### Admin username

<!-- md:required_if auth enabled & OIDC not configured -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    admin-auth.username: YourSuperSecretUsername
    ```

=== "ENV"

    ```bash
    ADMIN_USER=YourSuperSecretUsername
    ```

The username for the admin user, **can't be empty, and can't be the same as the password**. It's case-sensitive when you log in.

#### Admin password

<!-- md:required_if auth enabled & OIDC not configured -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    admin-auth.password: YourSuperSecretPassword 
    ```

=== "ENV"

    ```bash
    ADMIN_PASSWORD=YourSuperSecretPassword
    ```

The password for the admin user, **minimum 12 characters long, can't be the same as the username** (not even with different upper and lower case letters).

#### API key

<!-- md:version 2.0.0 -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    admin-auth.api-key: ThisShouldBeVeryVerySecureToo
    ```

=== "ENV"

    ```bash
    ADMIN_API_KEY=ThisShouldBeVeryVerySecureToo
    ```

The API key for the [REST API](../features/api.md). It's **optional**: if you don't set it (or leave it blank), API key-based authentication is simply **disabled**, and the REST API can only be accessed when authenticated through the web UI / OIDC login. When it's set, it must be **at least 16 characters long**, otherwise the application won't start.

!!! note
    This key grants access to the REST API only. The [MCP server](../features/mcp-server.md) is protected by a separate [MCP API key](#mcp-api-key).

#### MCP API key

<!-- md:version 4.0.0 -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    admin-auth.mcp-api-key: ThisShouldBeVeryVerySecureToo
    ```

=== "ENV"

    ```bash
    ADMIN_MCP_API_KEY=ThisShouldBeVeryVerySecureToo
    ```

The API key dedicated to the [MCP server](../features/mcp-server.md) (the `/mcp` endpoint). It's **optional**: if you don't set it (or leave it blank), the MCP endpoint cannot be accessed via API key authentication at all. When it's set, it must be **at least 16 characters long**, otherwise the application won't start.

This key is **separate** from the [REST API key](#api-key) on purpose: the `/mcp` endpoint can **only** be accessed with this key, and the REST API key (or a web UI / OIDC session) does **not** grant access to it. This lets you hand out MCP access independently from REST API access, and revoke either one without affecting the other.

### Logging failed authentications

<!-- md:version 4.11.0 -->
<!-- md:default `false` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    app-config.log-failed-authentications: true
    ```

=== "ENV"

    ```bash
    ENABLE_FAILED_AUTHENTICATION_LOGGING=true
    ```

_Kuvasz_ doesn't limit how many times someone can try to log in or guess the [API key](#api-key). If you turn this on, it logs every failed attempt with the address it came from, so tools like [fail2ban](https://github.com/fail2ban/fail2ban) can block an address after too many failed attempts. It's off by default, because without such a tool, someone who keeps trying would only fill up your logs.

**Example**: `Failed authentication attempt from [203.0.113.7], no forwarded-for header (POST [/auth/login])`

A fail2ban rule for this line:

```ini
failregex = FailedAuthenticationLogger - Failed authentication attempt from \[<HOST>\]
```

Always match the address right after `Failed authentication attempt from`, like the rule above does. The rest of the line contains values sent by the client, so a looser rule could be tricked into blocking an address that has nothing to do with the attempt.

!!! warning "Running behind a reverse proxy"
    If _Kuvasz_ runs behind a reverse proxy, the address in the log is always the **proxy's**, even if the line says `no forwarded-for header`. If your proxy sets the `X-Forwarded-For` or `Forwarded` header, the line also shows the forwarded addresses, e.g. `from [10.0.0.2], forwarded for: [203.0.113.7]`. Don't block addresses based on the forwarded ones, because anyone can fake them: limit the login attempts in the proxy instead.

### OIDC authentication (optional)

As an alternative to the built-in username/password form, you can configure an OpenID Connect (OIDC) provider. When OIDC is enabled, the login page will display a **"Login (OIDC)"** button instead of the username/password form, and the username/password form-based login will be disabled. The API key authentication continues to work regardless.

!!! tip
    Once OIDC is enabled, the **Settings** page (and the `/settings` endpoint of the [REST API](../features/api.md)) shows the effective OIDC configuration — the issuer, client ID, the exact redirect (callback) URL, the valid post logout redirect URI, and the web origin to register with your provider. The client secret is never exposed.

    When OIDC is enabled, the `ADMIN_USER` and `ADMIN_PASSWORD` properties are **no longer needed** (and are ignored), since the built-in username/password login is disabled. If you still want API key-based programmatic access to the REST API, configure `ADMIN_API_KEY` — it works independently of the chosen interactive login method.

!!! warning "Running behind a reverse proxy"
    The redirect URI _Kuvasz_ sends to your provider during the login (and the post-logout redirect URI) is built **on the server side**, from the headers of the incoming request, while the Settings page displays them based on the address in your browser. If a reverse proxy terminates TLS in front of _Kuvasz_ and the original host and scheme aren't resolved properly, the two can differ: _Kuvasz_ will send `http://...` instead of `https://...`, and providers that strictly match the registered redirect URI (e.g. _Authentik_) will reject the login with a _"Redirect URI Error"_.

    Forwarding only the `Host` and `X-Forwarded-Proto` headers is **not enough** by default. Check out the [**Running Kuvasz behind a reverse proxy**](../management/examples.md#running-kuvasz-behind-a-reverse-proxy) recipe for the required setup.

#### Enable OIDC

<!-- md:version 4.0.0 -->
<!-- md:default `false` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    micronaut.security.oauth2.clients.oidc.enabled: true
    ```

=== "ENV"

    ```bash
    ENABLE_OIDC=true
    ```

When OIDC is enabled, you **must also provide** the issuer, client ID, and client secret below, otherwise the application won't start.

#### OIDC issuer

<!-- md:version 4.0.0 -->
<!-- md:required_if OIDC enabled -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    micronaut.security.oauth2.clients.oidc.openid.issuer: https://your-oidc-provider/
    ```

=== "ENV"

    ```bash
    OIDC_ISSUER=https://your-oidc-provider/
    ```

The issuer URL of your OIDC provider. _Kuvasz_ uses it to discover the provider's endpoints via its `/.well-known/openid-configuration` document.

#### OIDC client ID

<!-- md:version 4.0.0 -->
<!-- md:required_if OIDC enabled -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    micronaut.security.oauth2.clients.oidc.client-id: your-client-id
    ```

=== "ENV"

    ```bash
    OIDC_CLIENT_ID=your-client-id
    ```

#### OIDC client secret

<!-- md:version 4.0.0 -->
<!-- md:required_if OIDC enabled -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    micronaut.security.oauth2.clients.oidc.client-secret: your-client-secret
    ```

=== "ENV"

    ```bash
    OIDC_CLIENT_SECRET=your-client-secret
    ```

#### OIDC authorization server

<!-- md:version 4.0.0 -->
<!-- md:default _auto-detected from the issuer URL_ -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    micronaut.security.oauth2.clients.oidc.authorization-server: keycloak
    ```

=== "ENV"

    ```bash
    OIDC_AUTH_SERVER=keycloak
    ```

Identifies the type of your OIDC provider. For most cloud providers _Kuvasz_ infers this automatically from the issuer URL, but in general **it's recommended to explicitly provide it**. 

The value is **case-insensitive**, and the supported providers are:

| Value          | Provider             |
|----------------|----------------------|
| `AUTH0`        | Auth0                |
| `COGNITO`      | AWS Cognito          |
| `KEYCLOAK`     | Keycloak             |
| `MICROSOFT`    | Microsoft (Entra ID) |
| `OKTA`         | Okta                 |
| `ORACLE_CLOUD` | Oracle Cloud (IDCS)  |

#### OIDC end-session

<!-- md:version 4.0.0 -->
<!-- md:default `true` -->
<!-- md:type `boolean` -->

When OIDC is enabled, signing out from the web UI also logs you out at the OIDC provider. This behavior is **enabled by default** whenever OIDC is on. If you want to opt out and only clear the local _Kuvasz_ session on logout, **disable the end-session support:**

=== "YAML"

    ```yaml
    micronaut.security.oauth2.clients.oidc.openid.end-session.enabled: false
    ```

=== "ENV"

    ```bash
    ENABLE_OIDC_END_SESSION=false
    ```

!!! warning "Register the post-logout redirect URI"
    Most providers require the post-logout redirect URI to be explicitly registered on the client. For example, in _Keycloak_ add `https://<your-kuvasz-host>/*` (or the exact `https://<your-kuvasz-host>/auth/logout` URL) to the client's **Valid post logout redirect URIs**. Otherwise the provider will reject the redirect back to _Kuvasz_ after logout.

#### OIDC email allowlist

<!-- md:version 4.0.0 -->
<!-- md:default _empty (every authenticated user is allowed)_ -->
<!-- md:type `string` -->

By default **any user your OIDC provider successfully authenticates is allowed to sign in** and is granted full access. If your provider serves a broader audience than the people who should access _Kuvasz_ (e.g. a shared corporate IdP or a public provider), restrict access with an **allowlist of email addresses**:

!!! warning "Restrict access when no allowlist is configured"
    Without an email allowlist, **every user the OIDC provider can authenticate gets full access to _Kuvasz_** — including the REST API. If your provider is shared with other applications, backed by a public sign-up, or otherwise authenticates more people than should be able to administer _Kuvasz_, this effectively hands them admin rights.

    If you choose not to configure an allowlist, it's **strongly recommended to use a dedicated, restricted OAuth client** instead — one that only the intended users can obtain tokens for (for example, by limiting the client to a specific group/role assignment in your provider). Otherwise, configure the allowlist below.

=== "YAML"

    ```yaml
    admin-auth.oidc.allowed-emails:
      - alice@example.com
      - bob@example.com
    ```

=== "ENV"

    ```bash
    OIDC_ALLOWED_EMAILS=alice@example.com,bob@example.com
    ```

When set, only users whose email matches one of the listed addresses are allowed in; everyone else is rejected at login. Matching is **case-insensitive** and surrounding whitespace is ignored. Provide the list as a **comma-separated** value when using the environment variable.

!!! note
    The allowlist relies on the `email` claim, so make sure your provider returns it (it's part of the standard `email` scope, which _Kuvasz_ requests by default).

##### Require verified email

<!-- md:version 4.0.0 -->
<!-- md:default `true` -->
<!-- md:type `boolean` -->

When the allowlist is in use, an email is only accepted if the provider also reports it as **verified** (the `email_verified` claim). This prevents a user with an unverified — and potentially spoofed — email from satisfying the allowlist. If your provider doesn't supply `email_verified` (or you intentionally want to skip the check), disable it:

=== "YAML"

    ```yaml
    admin-auth.oidc.require-verified-email: false
    ```

=== "ENV"

    ```bash
    OIDC_REQUIRE_VERIFIED_EMAIL=false
    ```

This setting only has an effect when the [email allowlist](#oidc-email-allowlist) is configured.

## Database

_Kuvasz_ uses a _PostgreSQL_ database to store its data. You can use an existing _PostgreSQL_ instance, and point _Kuvasz_ to a separate database in it, the only thing you should watch out for is that **the database user has the necessary permissions** to create schemas and tables.

The environment variables below are the **recommended way** to point _Kuvasz_ to your database. If you'd rather keep everything in your _YAML_ file, you can set the underlying `datasources.default.*` properties directly instead - the **host, port and database name** are combined into a single JDBC `url` there. The environment variables below are **ignored** for every property you set this way (see [setting an option in both places](#setting-an-option-in-both-places)):

```yaml title="kuvasz.yml"
datasources:
  default:
    url: jdbc:postgresql://localhost:5432/postgres
    username: change_me
    password: change_me
```

!!! info

    The **minimum, tested version of _PostgreSQL_ is 14**, `alpine` distributions are supported.

### Host

<!-- md:default `localhost` -->
<!-- md:type `string` -->

=== "ENV"

    ```bash
    DATABASE_HOST=localhost
    ```

A hostname or IP address of the database server, or the **directory of its unix domain socket** (see [below](#connecting-through-a-unix-socket)).

#### Connecting through a unix socket

<!-- md:version 4.5.0 -->

If your _PostgreSQL_ runs on the same machine, you can connect to it through its unix domain socket instead of TCP, so you don't need to expose it on the network at all. Just like with `libpq` (e.g. `psql`), a `DATABASE_HOST` starting with a `/` is treated as the directory of the socket, and the socket file in it is picked by `DATABASE_PORT` (e.g. `.s.PGSQL.5432`).

When running _Kuvasz_ in _Docker_, mount the socket's directory into the container:

```yaml title="docker-compose.yml"
services:
  kuvasz:
    image: kuvaszmonitoring/kuvasz:latest
    environment:
      DATABASE_HOST: /var/run/postgresql
      DATABASE_NAME: kuvasz
      DATABASE_USER: change_me
      DATABASE_PASSWORD: change_me
    volumes:
      - /var/run/postgresql:/var/run/postgresql
```

!!! warning "Authentication"

    Connections through the socket are matched by the `local` lines of your `pg_hba.conf`. Many distributions default to `peer` authentication there, which compares the database user to the operating system user of the connecting process, and that **won't match** the user inside the container. Make sure that the user _Kuvasz_ connects with can authenticate with a password there, e.g.:

    ```
    local   kuvasz   change_me   scram-sha-256
    ```

    The user inside the container also needs access to the socket file, which the default permissions of _PostgreSQL_ usually allow.

If you configure the `datasources.default.url` in your _YAML_ file instead, you can point it to the socket by setting the connection properties below, while the host and port in the URL are ignored:

```yaml title="kuvasz.yml"
datasources:
  default:
    url: jdbc:postgresql://localhost:5432/kuvasz
    data-source-properties:
      socketFactory: com.kuvaszuptime.kuvasz.database.PostgresUnixSocketFactory
      socketFactoryArg: /var/run/postgresql/.s.PGSQL.5432
```

### Port

<!-- md:default `5432` -->
<!-- md:type `number` -->

=== "ENV"

    ```bash
    DATABASE_PORT=5432
    ```

### Database name

<!-- md:default `postgres` -->
<!-- md:type `string` -->

=== "ENV"

    ```bash
    DATABASE_NAME=postgres
    ```

The name of the database to connect to. _Kuvasz_ will create a schema called `kuvasz` in the database, and will use it to store all the data it needs.

### User

<!-- md:flag required -->
<!-- md:type `string` -->

=== "ENV"

    ```bash
    DATABASE_USER=change_me
    ```

The username to connect to the database. The user **must have the necessary permissions** to create schemas and tables.

### Password

<!-- md:flag required -->
<!-- md:type `string` -->

=== "ENV"

    ```bash
    DATABASE_PASSWORD=change_me
    ```

The password of the user above.

## SMTP

!!! tip

    Using an SMTP server is **optional**, it's only needed if you want to use the [**email integration**](../features/notifications.md#email) to send notifications about events.

    Be aware that if you configure SMTP at all, then you'll **need to provide all the required** properties of it, otherwise _Kuvasz_ won't start.

### Host

<!-- md:version 2.0.0 -->
<!-- md:required_if `smtp-config` is present -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    smtp-config.host: 'your.smtp.server'
    ```

=== "ENV"

    ```bash
    SMTP_CONFIG_HOST=your.smtp.server
    ```

The **hostname or IP address** of the SMTP server you want to use for sending emails.

### Port

<!-- md:version 2.0.0 -->
<!-- md:required_if `smtp-config` is present -->
<!-- md:type `number` -->

=== "YAML"

    ```yaml
    smtp-config.port: 465
    ```

=== "ENV"

    ```bash
    SMTP_CONFIG_PORT=465
    ```

The **port** of the SMTP server you want to use for sending emails.

### Username

<!-- md:version 2.0.0 -->
<!-- md:default `null` -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    smtp-config.username: YourSMTPUsername
    ```

=== "ENV"

    ```bash
    SMTP_CONFIG_USERNAME=YourSMTPUsername
    ```

The **username** to authenticate with the SMTP server. If your SMTP server doesn't require authentication, you can omit specifying this property, or set it explicitly to `null`.

### Password

<!-- md:version 2.0.0 -->
<!-- md:default `null` -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    smtp-config.password: YourSMTPPassword
    ```

=== "ENV"

    ```bash
    SMTP_CONFIG_PASSWORD=YourSMTPPassword
    ```

The **password** to authenticate with the SMTP server. If your SMTP server doesn't require authentication, you can omit specifying this property, or set it explicitly to `null`.

### Transport strategy

<!-- md:version 2.0.0 -->
<!-- md:default `SMTP_TLS` -->
<!-- md:type enum: `SMTP_TLS`, `SMTPS`, `SMTP`, `SMTP_PLAIN` -->

=== "YAML"

    ```yaml
    smtp-config.transport-strategy: SMTP_TLS
    ```

=== "ENV"

    ```bash
    SMTP_CONFIG_TRANSPORT_STRATEGY=SMTP_TLS
    ```

The **transport strategy** to use for sending emails:

- `SMTP_TLS` (default): starts without encryption, then always switches to an encrypted connection (STARTTLS). If the server does not support this, sending fails.
- `SMTPS`: the connection is encrypted from the start (implicit SSL/TLS).
- `SMTP`: starts without encryption, and switches to an encrypted connection (STARTTLS) only if the server offers it. If the server does not offer it, emails are sent without encryption.
- `SMTP_PLAIN` (since 4.7.0): never uses encryption, even if the server offers it.

In all modes except `SMTP_PLAIN`, the server's certificate has to be trusted by Kuvasz. If your mail server uses a self-signed certificate or one from your own certificate authority, and it offers STARTTLS, `SMTP` fails to connect. In that case, use `SMTP_PLAIN` if sending emails without encryption is fine for you (e.g. on a local network).

## Miscellaneous

### Timezone

<!-- md:default `UTC` -->
<!-- md:type `string` -->

=== "ENV"

    ```bash
    TZ=UTC
    ```

The timezone to use for the application. It's recommended to set it to your **local timezone**.

### Event data retention

<!-- md:version 2.0.0 -->
<!-- md:default `365` -->
<!-- md:type `number` -->

=== "YAML"

    ```yaml
    app-config.event-data-retention-days: 365
    ```

=== "ENV"

    ```bash
    EVENT_DATA_RETENTION_DAYS=365
    ```

The number of days to keep the finished events in the database. After this time, finished uptime & SSL **events will be cleaned up** to spare space in the database. The **minimum is 1 day**.

!!! note

    The [**incident notes**](../features/incidents.md#incident-notes) are deleted together with their incidents. Also, if the retention is **shorter than 30 days**, the [**status pages**](../features/status-pages.md) show the history of the last that many days only, instead of 30, as there would be no data for the rest of them.

### Latency data retention

<!-- md:version 2.0.0 -->
<!-- md:default `7` -->
<!-- md:type `number` -->

=== "YAML"

    ```yaml
    app-config.latency-data-retention-days: 7
    ```

=== "ENV"

    ```bash
    LATENCY_DATA_RETENTION_DAYS=7
    ```

The number of days to keep the latency and other metrics related data in the database. After this time, **latency & metrics data will be cleaned up** to spare space in the database. The **minimum is 1 day**.

The same setting decides how long the [**heartbeat history**](../management/push-monitors.md#heartbeat-history) of the push monitors is kept.

A longer history needs more disk, and with thousands of monitors, more CPU and memory for the database too. See [keeping the history for longer](sizing.md#keeping-the-history-for-longer).

### Event logging

<!-- md:default `true` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    app-config.log-event-handler: true
    ```

=== "ENV"

    ```bash
    ENABLE_LOG_EVENT_HANDLER=true
    ```

Toggles the log based event handler, which **writes the uptime & SSL events** coming from monitors (i.e. UP/DOWN/redirect/etc.) **to the STDOUT** of the container.

**Examples**:

- `✅ Your monitor "test_up" (https://test.com) is UP (200). Latency was: 1826ms.`
- `🚨 Your monitor "test_down" (https://test2.com) is DOWN. Reason: The connection was refused`
- `ℹ Request to "test_redirected" (https://redirected.com) has been redirected to https://new-location.com`
- `🔒️ Your site "test_good_ssl" (https://good-ssl.com) has a VALID certificate`
- `🚨 Your site "test_bad_ssl" (https://expired.badssl.com/) has an INVALID certificate. Reason: The certificate has expired`

### Language

<!-- md:version 2.0.0 -->
<!-- md:default `en` -->
<!-- md:type `string` -->

=== "YAML"

    ```yaml
    app-config.language: en
    ```

=== "ENV"

    ```bash
    APP_LANGUAGE=en
    ```

The language to use. If you would like to translate _Kuvasz_ to your desired language, check out the [**Localization**](../localization.md) section for more details.

!!! info "Currently supported languages"

    - English (`en`)
    - French (`fr`)
    - Polish (`pl`)

### MCP server

<!-- md:version 4.0.0 -->
<!-- md:default `false` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    micronaut.mcp.server.enabled: true
    ```

=== "ENV"

    ```bash
    ENABLE_MCP_SERVER=true
    ```

Enables the built-in [**MCP server**](../features/mcp-server.md), which exposes your monitors, incidents, configuration, etc. as tools that AI assistants can call. The server is available at `/mcp` once enabled and is protected by a dedicated [MCP API key](#mcp-api-key), separate from the REST API key.

### MCP read-only mode

<!-- md:version 4.11.0 -->
<!-- md:default `false` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    app-config.mcp-read-only: true
    ```

=== "ENV"

    ```bash
    ENABLE_MCP_READ_ONLY_MODE=true
    ```

If it's enabled, AI assistants can only **read** your data through the [**MCP server**](../features/mcp-server.md): every tool that would create, change, toggle or delete something returns an error. It protects you against texts from the monitored systems that try to make your assistant change something ([**details**](../features/mcp-server.md#texts-from-the-monitored-systems)). The REST API and the _Web UI_ are not affected.

### Check for updates

<!-- md:version 3.0.1 -->
<!-- md:default `true` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    app-config.check-updates: true
    ```

=== "ENV"

    ```bash
    ENABLE_CHECK_UPDATES=true
    ```

Toggles the automatic check for new versions of _Kuvasz_. If it's enabled, the application will **check for new releases in the background**, and if a new version is available, it will show a notification on the UI and populate the relevant information through the API too.

### Incident notes

<!-- md:version 4.5.0 -->
<!-- md:default `true` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    app-config.incident-notes-enabled: true
    ```

=== "ENV"

    ```bash
    ENABLE_INCIDENT_NOTES=true
    ```

Toggles whether [**incident notes**](../features/incidents.md#incident-notes) can be **created, updated or deleted**. If it's disabled, the corresponding API endpoints return a `405 Method Not Allowed`, and the MCP tools return an error. The existing notes are **still displayed** everywhere (including the public notes on the status pages), so it's useful for publicly accessible instances where you don't want anyone to record anything, e.g. a demo instance.

### HTTP check timeout

<!-- md:version 3.4.0 -->
<!-- md:default `30` -->
<!-- md:type `number` -->

=== "YAML"

    ```yaml
    app-config.http-check-timeout-seconds: 30
    ```

=== "ENV"

    ```bash
    HTTP_CHECK_TIMEOUT_SECONDS=30
    ```

The **global read timeout limit** for HTTP monitors (the default and the maximum value are both 30 seconds). Useful if you would like to use a relatively low [response time threshold](../management/http-monitors.md#response-time-threshold) or [uptime check interval](../management/http-monitors.md#uptime-check-interval) on your monitors, and you want to **make sure that consecutive checks don't wait for slow responses**. For example, if you use a low uptime check interval on all of your monitors (like 10 seconds), then it makes sense to also set a global timeout lower than the default, otherwise the checks won't really happen every 10 seconds because the HTTP client will wait more than that until it eventually fails.

### HTTP check max redirects

<!-- md:version 4.3.0 -->
<!-- md:default `10` -->
<!-- md:type `number` -->

=== "YAML"

    ```yaml
    app-config.http-check-max-redirects: 10
    ```

=== "ENV"

    ```bash
    HTTP_CHECK_MAX_REDIRECTS=10
    ```

The **maximum number of redirects** an HTTP monitor with [follow redirects](../management/http-monitors.md#follow-redirects) enabled will follow in a single check. When a chain is longer than this, the check **stops and the monitor goes DOWN** with a `The redirect chain was longer than the allowed maximum of N redirect(s)` error.

_Kuvasz_ also detects [redirect loops](../management/http-monitors.md#follow-redirects), but a loop is only recognized when the very same URL is visited twice. A chain where every hop is a **different** URL is not a loop, so this limit is what keeps such a chain from going on indefinitely. Setting it to `0` means that **no redirect is followed at all**, but it does not silently turn the feature off: a monitor with [follow redirects](../management/http-monitors.md#follow-redirects) enabled goes **DOWN** on the very first `3xx` response, and its alerts fire accordingly.

### Connectivity check

<!-- md:version 4.5.0 -->
<!-- md:default `false` -->
<!-- md:type `boolean` -->

=== "YAML"

    ```yaml
    app-config.connectivity-check.enabled: true
    ```

=== "ENV"

    ```bash
    ENABLE_CONNECTIVITY_CHECK=true
    ```

Enables the [**connectivity check**](../features/connectivity-check.md), which **suspends every check _Kuvasz_ initiates on its own** while the host it runs on has no outbound network access, so a local network outage doesn't mark all of your monitors DOWN at once.

!!!warning

    Do **not** enable it without adjusting the [targets](#connectivity-check-targets) if your network **filters outbound traffic**, or if _Kuvasz_ only has access to your LAN. If none of the targets can ever be reached, _Kuvasz_ will consider itself permanently disconnected and **stop monitoring everything**.

### Connectivity check targets

<!-- md:version 4.5.0 -->
<!-- md:default `1.1.1.1:53,8.8.8.8:53` -->
<!-- md:type `list` -->

=== "YAML"

    ```yaml
    app-config.connectivity-check.targets:
      - "1.1.1.1:53"
      - "8.8.8.8:53"
    ```

=== "ENV"

    ```bash
    CONNECTIVITY_CHECK_TARGETS=1.1.1.1:53,8.8.8.8:53
    ```

The endpoints that are dialed to decide whether _Kuvasz_ has outbound connectivity. Every entry must be in a `host:port` format, where `host` is a hostname or an IP address, and `port` is between 1 and 65535.

The targets are dialed one by one and **the first one that accepts the connection wins**, so a single reachable target is enough. Listing **at least two, on different providers** is therefore strongly recommended, otherwise a single unavailable endpoint would suspend your monitoring.

Any TCP endpoint is a valid target, not only DNS servers, so on an isolated network you can just as well point it at your own gateway, or at any internal host that is **always** reachable while your network is healthy.

The targets are **always dialed directly**, never through a [proxy](../management/proxies.md). If your monitors reach the internet through proxies, take a look at [**Proxies and the connectivity check**](../management/proxies.md#proxies-and-the-connectivity-check).

### Connectivity check interval

<!-- md:version 4.5.0 -->
<!-- md:default `60` -->
<!-- md:type `number` -->

=== "YAML"

    ```yaml
    app-config.connectivity-check.interval-seconds: 60
    ```

=== "ENV"

    ```bash
    CONNECTIVITY_CHECK_INTERVAL_SECONDS=60
    ```

How often the connectivity is probed, in seconds. The **minimum value is 5 seconds**, and the interval is measured between the **starts** of consecutive probes. A probe is skipped if the previous one is still in progress, so the probes can never pile up.

### Connectivity check timeout

<!-- md:version 4.5.0 -->
<!-- md:default `5` -->
<!-- md:type `number` -->

=== "YAML"

    ```yaml
    app-config.connectivity-check.timeout-seconds: 5
    ```

=== "ENV"

    ```bash
    CONNECTIVITY_CHECK_TIMEOUT_SECONDS=5
    ```

The timeout of a **single dial**, in seconds. The **minimum value is 1 second**.

Keep in mind that this is a per-target limit, and that a failing probe is [retried twice before it's accepted](../features/connectivity-check.md#how-does-it-work), so a whole probe can take up to `3 × targets × timeout + 2s` while the connectivity is lost. With many targets and a generous timeout that can add up: the **startup** of _Kuvasz_ is also delayed by up to `targets × timeout` when it boots into an outage, because the connectivity state is primed before the monitors are scheduled.

### YAML max aliases

<!-- md:version 4.5.0 -->
<!-- md:default `50` -->
<!-- md:type `number` -->

=== "ENV"

    ```bash
    YAML_MAX_ALIASES=50
    ```

The **maximum number of aliases** (e.g. `*defaults`) to collections that a YAML configuration file passed via `MICRONAUT_CONFIG_FILES` can contain. It's useful if you share common settings between your monitors with **anchors and merge keys**, because with more than 50 monitors referring to the same anchor, _Kuvasz_ fails to start:

```yaml
http-monitor-defaults: &http-monitor-defaults
  uptime-check-interval: 180
  ssl-check-enabled: true
  ssl-expiry-threshold: 20
http-monitors:
  - name: "My first monitor"
    url: "https://example.com"
    <<: *http-monitor-defaults
  - name: "My second monitor"
    url: "https://example.org"
    <<: *http-monitor-defaults
```

The limit applies to **each file** separately. It can only be set as an environment variable, because it's needed before the configuration files are processed.

!!! warning

    The limit protects against YAML files that use a lot of **nested aliases** to blow up into a structure that exhausts the memory of _Kuvasz_ during startup. As long as your configuration files are only writable by **trusted parties**, it's safe to raise it, but keep it close to what your files actually need.

## Full configuration example

You can find the full configuration example below, which you can use as a starting point for your own configuration. It contains every option of this page, and the options of these pages:

- [**Metrics exporters**](../management/metrics-exporters.md)
- [**The default status page**](../management/status-pages.md#the-default-status-page) and the [**cache of the status pages**](../management/status-pages.md#caching)

The settings that are lists (integrations, monitors, custom status pages, maintenance windows, Docker hosts and proxies) are in [**another example**](../management/examples.md#full-yaml-example-app-config-monitors-integrations).

=== "YAML"

    ```yaml
    micronaut:
      security:
        enabled: true
        token:
          generator.access-token.expiration: 86400 # 24 hours
          # jwt.signatures.secret.generator.secret: YOUR_RANDOM_SECRET # only if the sessions should survive a restart
          # cookie.cookie-secure: true # only if you always open Kuvasz over HTTPS
        oauth2:
          clients:
            oidc:
              enabled: true
              client-id: your-client-id
              client-secret: your-client-secret
              authorization-server: keycloak
              openid:
                issuer: https://your-oidc-provider/
                end-session.enabled: true
      mcp.server.enabled: false
      caches:
        default-status-page:
          expire-after-write: PT5M
        status-pages:
          expire-after-write: PT5M
          maximum-size: 20
      metrics:
        enabled: true
        export:
          otlp:
            enabled: true
            url: https://example.host:4318/v1/metrics
            headers: 'Authorization=Bearer Your-collectors-API-token,key2=value'
            step: PT1M
          prometheus:
            enabled: true
            descriptions: true
    ---
    metrics-exports:
      http-uptime-status: true
      http-latest-latency: true
      ssl-status: true
      ssl-expiry: true
      push-uptime-status: true
      icmp-uptime-status: true
      icmp-latest-latency: true
      icmp-latest-packet-loss: true
      tcp-uptime-status: true
      tcp-latest-latency: true
      dns-uptime-status: true
      dns-latest-latency: true
      docker-uptime-status: true
      docker-latest-latency: true
      docker-latest-cpu-usage: true
      docker-latest-memory-usage: true
      docker-latest-restart-count: true
    ---
    admin-auth:
      username: YourSuperSecretUsername
      password: YourSuperSecretPassword
      api-key: ThisShouldBeVeryVerySecureToo
      mcp-api-key: ThisShouldBeVeryVerySecureToo
      oidc:
        allowed-emails:
          - alice@example.com
          - bob@example.com
        require-verified-email: true
    ---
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
        targets:
          - "1.1.1.1:53"
          - "8.8.8.8:53"
        interval-seconds: 60
        timeout-seconds: 5
    ---
    smtp-config:
      host: 'your.smtp.server'
      port: 465
      transport-strategy: SMTP_TLS
      username: YourSMTPUsername
      password: YourSMTPPassword
    ---
    default-status-page:
      public: false
      title: "System status"
      custom-logo-url: "https://example.com/logo.png"
      custom-favicon-url: "https://example.com/favicon.png"
      display-categories: true
      theme-base: GRAY
    ---
    # It's recommended to set the database with the DATABASE_* environment variables. If you set it here too,
    # Kuvasz ignores those variables.
    # datasources:
    #   default:
    #     url: jdbc:postgresql://localhost:5432/postgres
    #     username: change_me
    #     password: change_me
    ```

    The timezone (`TZ`) and the limit of the YAML aliases (`YAML_MAX_ALIASES`) can only be set as environment variables.

=== "ENV"

    ```bash
    ENABLE_AUTH=true
    AUTH_MAX_AGE=86400 # 24 hours
    # MICRONAUT_SECURITY_TOKEN_JWT_SIGNATURES_SECRET_GENERATOR_SECRET=YOUR_RANDOM_SECRET # only if the sessions should survive a restart
    # MICRONAUT_SECURITY_TOKEN_COOKIE_COOKIE_SECURE=true # only if you always open Kuvasz over HTTPS
    ENABLE_FAILED_AUTHENTICATION_LOGGING=false
    ADMIN_USER=YourSuperSecretUsername
    ADMIN_PASSWORD=YourSuperSecretPassword
    ADMIN_API_KEY=ThisShouldBeVeryVerySecureToo
    ADMIN_MCP_API_KEY=ThisShouldBeVeryVerySecureToo
    ENABLE_OIDC=true
    OIDC_ISSUER=https://your-oidc-provider/
    OIDC_CLIENT_ID=your-client-id
    OIDC_CLIENT_SECRET=your-client-secret
    OIDC_AUTH_SERVER=keycloak
    ENABLE_OIDC_END_SESSION=true
    OIDC_ALLOWED_EMAILS=alice@example.com,bob@example.com
    OIDC_REQUIRE_VERIFIED_EMAIL=true
    DATABASE_HOST=localhost
    DATABASE_PORT=5432
    DATABASE_NAME=postgres
    DATABASE_USER=change_me
    DATABASE_PASSWORD=change_me
    EVENT_DATA_RETENTION_DAYS=365
    LATENCY_DATA_RETENTION_DAYS=7
    ENABLE_LOG_EVENT_HANDLER=true
    APP_LANGUAGE=en
    ENABLE_CHECK_UPDATES=true
    HTTP_CHECK_TIMEOUT_SECONDS=30
    HTTP_CHECK_MAX_REDIRECTS=10
    ENABLE_INCIDENT_NOTES=true
    ENABLE_CONNECTIVITY_CHECK=false
    CONNECTIVITY_CHECK_TARGETS=1.1.1.1:53,8.8.8.8:53
    CONNECTIVITY_CHECK_INTERVAL_SECONDS=60
    CONNECTIVITY_CHECK_TIMEOUT_SECONDS=5
    YAML_MAX_ALIASES=50
    ENABLE_MCP_SERVER=false
    ENABLE_MCP_READ_ONLY_MODE=false
    TZ=UTC
    ENABLE_METRICS_EXPORT=true
    ENABLE_OTLP_EXPORT=true
    OTLP_EXPORT_URL=https://example.host:4318/v1/metrics
    OTLP_EXPORT_HEADERS='Authorization=Bearer Your-collectors-API-token,key2=value'
    OTLP_EXPORT_STEP=PT1M
    ENABLE_PROMETHEUS_EXPORT=true
    ENABLE_PROMETHEUS_DESCRIPTIONS=true
    # Enable the individual metrics
    ENABLE_HTTP_UPTIME_STATUS_EXPORT=true
    ENABLE_HTTP_LATEST_LATENCY_EXPORT=true
    ENABLE_SSL_STATUS_EXPORT=true
    ENABLE_SSL_EXPIRY_EXPORT=true
    ENABLE_PUSH_UPTIME_STATUS_EXPORT=true
    ENABLE_ICMP_UPTIME_STATUS_EXPORT=true
    ENABLE_ICMP_LATEST_LATENCY_EXPORT=true
    ENABLE_ICMP_LATEST_PACKET_LOSS_EXPORT=true
    ENABLE_TCP_UPTIME_STATUS_EXPORT=true
    ENABLE_TCP_LATEST_LATENCY_EXPORT=true
    ENABLE_DNS_UPTIME_STATUS_EXPORT=true
    ENABLE_DNS_LATEST_LATENCY_EXPORT=true
    ENABLE_DOCKER_UPTIME_STATUS_EXPORT=true
    ENABLE_DOCKER_LATEST_LATENCY_EXPORT=true
    ENABLE_DOCKER_LATEST_CPU_USAGE_EXPORT=true
    ENABLE_DOCKER_LATEST_MEMORY_USAGE_EXPORT=true
    ENABLE_DOCKER_LATEST_RESTART_COUNT_EXPORT=true
    # SMTP is optional, only needed for the email integration
    SMTP_CONFIG_HOST=your.smtp.server
    SMTP_CONFIG_PORT=465
    SMTP_CONFIG_TRANSPORT_STRATEGY=SMTP_TLS
    SMTP_CONFIG_USERNAME=YourSMTPUsername
    SMTP_CONFIG_PASSWORD=YourSMTPPassword
    # Default status page
    PUBLISH_DEFAULT_STATUS_PAGE=false
    DEFAULT_STATUS_PAGE_TITLE="System status"
    DEFAULT_STATUS_PAGE_LOGO_URL=https://example.com/logo.png
    DEFAULT_STATUS_PAGE_FAVICON_URL=https://example.com/favicon.png
    DEFAULT_STATUS_PAGE_DISPLAY_CATEGORIES=true
    DEFAULT_STATUS_PAGE_THEME_BASE=GRAY
    # Cache of the status pages
    DEFAULT_STATUS_PAGE_CACHE_EXPIRES_AFTER=PT5M
    STATUS_PAGE_CACHE_EXPIRES_AFTER=PT5M
    STATUS_PAGE_CACHE_MAX_SIZE=20
    ```
