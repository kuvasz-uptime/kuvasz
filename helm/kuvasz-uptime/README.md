# Kuvasz Helm Chart

This Helm chart deploys [Kuvasz](https://kuvasz-uptime.dev) - an open-source uptime monitoring solution on a Kubernetes cluster.

## Prerequisites

- Kubernetes 1.19+
- Helm 3.8.0+ or Helm 4.x (the chart is published to an OCI registry, which older Helm versions can't install from)
- PostgreSQL 14+ (can be deployed as part of this chart or use external)

## Installation

### Quick Start

```bash
# Install with default values
helm install my-kuvasz oci://ghcr.io/kuvasz-uptime/kuvasz-uptime --version <VERSION>

# Or install with custom values
helm install my-kuvasz oci://ghcr.io/kuvasz-uptime/kuvasz-uptime --version <VERSION> -f my-values.yaml
```

### Using External Database

If you have an existing PostgreSQL database:

```yaml
postgresql:
  enabled: false

externalDatabase:
  host: "postgres.example.com"
  port: 5432
  database: "kuvasz"
  user: "kuvasz"
  password: "your-password"
  # Or use existing secret:
  # existingSecret: "my-postgres-secret"
  # existingSecretPasswordKey: "password"
```

### Using Internal Database

The chart can deploy PostgreSQL as a simple StatefulSet using the official PostgreSQL image:

```yaml
postgresql:
  enabled: true
  image:
    repository: pgautoupgrade/pgautoupgrade
    tag: "19-trixie"
  auth:
    username: kuvasz
    password: ""  # Will be auto-generated if empty
    database: kuvasz
  persistence:
    enabled: true
    size: 8Gi
    storageClass: ""  # Uses default storage class if empty
```

### Verifying the signature

The chart is signed with [Cosign](https://docs.sigstore.dev/cosign/system_config/installation/) from version 4.10.1. You can check that a version was really published by the release workflow of Kuvasz:

```bash
cosign verify ghcr.io/kuvasz-uptime/kuvasz-uptime:<VERSION> \
  --certificate-identity-regexp '^https://github\.com/kuvasz-uptime/kuvasz/\.github/workflows/helm(-manual)?\.yml@' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com
```

## Configuration

Helm checks your values before every install and upgrade, and stops with an error if one of them has a wrong type (e.g. `"false"` instead of `false`).

The following table lists the most important parameters and their default values:

| Parameter                                      | Description                                                                                                              | Default                   |
|------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------|---------------------------|
| `image.repository`                             | Image repository                                                                                                         | `kuvaszmonitoring/kuvasz` |
| `image.tag`                                    | Image tag (defaults to the chart's `appVersion`)                                                                         | `""`                      |
| `image.pullPolicy`                             | Image pull policy                                                                                                        | `IfNotPresent`            |
| `service.type`                                 | Service type                                                                                                             | `ClusterIP`               |
| `service.port`                                 | Service port                                                                                                             | `8080`                    |
| `ingress.enabled`                              | Enable ingress                                                                                                           | `false`                   |
| `httpRoute.enabled`                            | Enable Gateway API HTTPRoute                                                                                             | `false`                   |
| `httpRoute.parentRefs`                         | Gateway parent references. Defaults to a Gateway named `gateway` in the release namespace                                | `[]`                      |
| `httpRoute.hostnames`                          | Hostnames matching the HTTPRoute. Always set your own                                                                    | `[kuvasz.local]`          |
| `httpRoute.matches`                            | Match rules applied to the default service backend                                                                       | See `values.yaml`         |
| `httpRoute.filters`                            | HTTPRoute filters for request/response manipulation                                                                      | `[]`                      |
| `httpRoute.timeouts`                           | HTTPRoute timeout configuration                                                                                          | `{}`                      |
| `httpRoute.extraRules`                         | Additional HTTPRoute rules to append                                                                                     | `[]`                      |
| `extraHttpRoutes`                              | Additional HTTPRoutes, named `<fullname>-<name>`. Same keys as `httpRoute` (except `enabled`), nothing is inherited      | `[]`                      |
| `auth.enabled`                                 | Enable authentication                                                                                                    | `true`                    |
| `auth.adminUser`                               | Admin username (auto-generated if empty, ignored when OIDC is enabled)                                                   | `""`                      |
| `auth.adminPassword`                           | Admin password (auto-generated if empty, ignored when OIDC is enabled)                                                   | `""`                      |
| `auth.adminApiKey`                             | Optional REST API key. Leave empty to disable REST API key access                                                        | `""`                      |
| `auth.adminMcpApiKey`                          | Optional MCP server API key. Leave empty to disable MCP API key access                                                   | `""`                      |
| `auth.oidc.enabled`                            | Enable OIDC login                                                                                                        | `false`                   |
| `auth.oidc.issuer`                             | OIDC issuer URL                                                                                                          | `""`                      |
| `auth.oidc.clientId`                           | OIDC client ID                                                                                                           | `""`                      |
| `auth.oidc.clientSecret`                       | OIDC client secret, stored in the admin Secret                                                                           | `""`                      |
| `auth.oidc.existingSecret`                     | Existing Secret containing the OIDC client secret                                                                        | `""`                      |
| `auth.oidc.existingSecretClientSecretKey`      | Key in the OIDC existing Secret                                                                                          | `oidc-client-secret`      |
| `auth.oidc.authorizationServer`                | Optional provider hint. Supported values: `AUTH0`, `COGNITO`, `KEYCLOAK`, `MICROSOFT`, `OKTA`, `ORACLE_CLOUD`            | `""`                      |
| `auth.oidc.endSessionEnabled`                  | Log out from the OIDC provider when logging out of Kuvasz                                                                | `true`                    |
| `auth.oidc.allowedEmails`                      | Email allowlist for OIDC users. Empty allows any authenticated OIDC user                                                 | `[]`                      |
| `auth.oidc.requireVerifiedEmail`               | Require `email_verified=true` when `allowedEmails` is configured                                                         | `true`                    |
| `postgresql.enabled`                           | Deploy PostgreSQL                                                                                                        | `true`                    |
| `postgresql.resources`                         | Resource limits/requests of the database, enough for [1,500 monitors](https://kuvasz-uptime.dev/setup/sizing/)           | See `values.yaml`         |
| `externalDatabase`                             | External database configuration, check out `values.yaml` in case you would like to use your existing PostgreSQL instance |                           |
| `timezone`                                     | Timezone                                                                                                                 | `UTC`                     |
| `resources`                                    | Resource limits/requests                                                                                                 | See `values.yaml`         |
| `securityContext`                              | Container security context. Runs as `1000:1000` without capabilities, with a read-only root filesystem                   | See `values.yaml`         |
| `podSecurityContext`                           | Pod security context (e.g. `supplementalGroups`, `sysctls`)                                                              | `fsGroup: 1000`           |
| `extraVolumes`                                 | Extra volumes. A `tmp` volume (`emptyDir`, mounted to `/tmp`) is always added by the chart                               | `[]`                      |
| `extraVolumeMounts`                            | Extra volume mounts of the Kuvasz container                                                                              | `[]`                      |

## Database Options

### Option 1: Internal Database (Default)

The chart will deploy a PostgreSQL StatefulSet:

```yaml
postgresql:
  enabled: true
  auth:
    username: kuvasz
    password: ""  # Auto-generated if not provided
    database: kuvasz
```

### Option 2: External Database

Use your existing PostgreSQL instance:

```yaml
postgresql:
  enabled: false

externalDatabase:
  host: "your-postgres-host"
  port: 5432
  database: "kuvasz-uptime"
  user: "kuvasz-uptime"
  password: "your-password"
  # Or reference existing secret:
  existingSecret: "my-secret"
  existingSecretPasswordKey: "password"
```

## Configuration File

You can provide a `kuvasz.yml` configuration file via the `config.raw` value:

```yaml
config:
  raw: |
    integrations:
      slack:
        - name: my-slack
          webhook-url: 'https://hooks.slack.com/services/...'
          global: true
    # ...
```

If you'd rather manage the configuration in your own ConfigMap, mount it via `extraVolumes` and `extraVolumeMounts` to a path **other than `/config/kuvasz.yml`** (which is always used by the chart's own ConfigMap), and point `MICRONAUT_CONFIG_FILES` to it via `extraEnv`. See the [documentation](https://kuvasz-uptime.dev/setup/helm-deployment/#using-your-own-configmap) for a complete example.

## Gateway API HTTPRoute

The chart can expose Kuvasz through a Gateway API `HTTPRoute` instead of, or alongside, an Ingress. The chart creates the `HTTPRoute`; the target `Gateway` must already exist in the cluster.

```yaml
httpRoute:
  enabled: true
  parentRefs:
    - group: gateway.networking.k8s.io
      kind: Gateway
      name: gateway
      namespace: gateway-system
      sectionName: https
  hostnames:
    - kuvasz.example.com
  matches:
    - path:
        type: PathPrefix
        value: /
```

If `httpRoute.parentRefs` is empty, the route attaches to a Gateway named `gateway` in the release namespace. `httpRoute.filters`, `httpRoute.timeouts`, and `httpRoute.extraRules` are rendered directly into the `HTTPRoute` spec for advanced Gateway API use cases.

_Kubernetes_ fills in some fields of the `HTTPRoute` if they are not set. For example, it adds `group` and `kind` to every Gateway in `parentRefs` and to every backend in `backendRefs`, `weight` to every backend, `type` to every path and header match, and `statusCode` to every redirect. The chart sets these fields for the default Gateway and for the backend it creates, but it uses your own `httpRoute.parentRefs`, `httpRoute.matches`, `httpRoute.filters` and `httpRoute.extraRules` as they are. If you use a tool that compares the chart with what is running in the cluster (like _Argo CD_), set these fields in your own values too, as in the example above. Otherwise, the tool keeps reporting the route as out of sync. For the same reason, don't leave `httpRoute.matches` empty: _Kubernetes_ adds a match for every path (`/`) in that case.

### Additional HTTPRoutes

The Gateways and the hostnames are set for the whole route, so one route can't serve everything on an internal Gateway and only a status page on a public one. `extraHttpRoutes` creates more routes for cases like this. Each item takes the same keys as `httpRoute` (except `enabled`), gets its own default rule that sends the requests to the Service of the chart, and is named `<fullname>-<name>` (so the names have to be unique). The items don't inherit anything from `httpRoute`, and the chart creates them even if `httpRoute.enabled` is `false`. To turn off a route, remove its item: the chart stops with an error if an item has an `enabled` key. Always set `matches`: without it, the default rule matches every path, so the whole app is reachable through the route.

A public status page at the root of `status.example.com`, with nothing else exposed:

```yaml
fullnameOverride: kuvasz
extraHttpRoutes:
  - name: public
    parentRefs:
      - group: gateway.networking.k8s.io
        kind: Gateway
        name: external
        namespace: gateway
    hostnames:
      - status.example.com
    matches:
      - path:
          type: PathPrefix
          value: /public
    extraRules:
      - matches:
          - path:
              type: Exact
              value: /
        filters:
          - type: URLRewrite
            urlRewrite:
              path:
                type: ReplaceFullPath
                replaceFullPath: /status/my-status
        backendRefs:
          - group: ""
            kind: Service
            name: kuvasz
            port: 8080
            weight: 1
```

The default rule serves the assets of the page under `/public`, `/` shows the status page, and the Gateway answers every other path with `404`. The extra rule has to name the Service and its port itself, so `fullnameOverride` keeps that name stable, and the port has to be the same as `service.port`. List the paths you want to expose, instead of blocking some of them (like `/mcp`): some Gateways pass on paths like `//mcp` as they are, so they would skip a blocking rule, while a path that is not on the list doesn't reach Kuvasz at all. See the [documentation](https://kuvasz-uptime.dev/setup/helm-deployment/#additional-httproutes) for more details.

## Authentication

By default, authentication is enabled. You can disable it:

```yaml
auth:
  enabled: false
```

If enabled, credentials are stored in a Kubernetes Secret, named `<release-name>-kuvasz-uptime-admin` by default. The name is different if the release name already contains `kuvasz-uptime` (then it's `<release-name>-admin`), or if you set `nameOverride` or `fullnameOverride`. `helm status <release-name>` prints the commands to read the credentials with the exact name of your Secret. With the default name, you can retrieve the username and password:

```bash
kubectl get secret <release-name>-kuvasz-uptime-admin -o jsonpath='{.data.admin-user}' | base64 -d
kubectl get secret <release-name>-kuvasz-uptime-admin -o jsonpath='{.data.admin-password}' | base64 -d
```

If you leave `auth.adminUser` or `auth.adminPassword` empty, the chart creates a random value for it, but only if the Secret doesn't have one yet. When you upgrade, the chart reads the Secret from the cluster and keeps these values. So they don't change, and the pod doesn't restart because of them (except once, on the first upgrade after a fresh install). This also means that:

- if you remove a value that you set before (e.g. `auth.adminPassword`), the chart keeps the old value, and doesn't create a random one,
- `helm uninstall` doesn't delete the Secret, so if you install the chart again with the same release name, it uses the old values.

If you want new random values, delete the Secret (`kubectl delete secret <release-name>-kuvasz-uptime-admin`), then run `helm upgrade` (or `helm install`) again.

Tools that create the manifests with `helm template` (like _Argo CD_) can't read the Secret from the cluster, so they create new random values every time. If you use such a tool, set `auth.adminUser` and `auth.adminPassword` yourself, or create the Secret yourself and set `externalAdminSecret: true`.

REST API key and MCP API key authentication are disabled by default. To enable them, configure `auth.adminApiKey` and/or `auth.adminMcpApiKey`:

```yaml
auth:
  adminApiKey: "ThisShouldBeVeryVerySecureToo"
  adminMcpApiKey: "ThisShouldBeVeryVerySecureToo"
```

You can retrieve configured API keys from the admin Secret:

```bash
kubectl get secret <release-name>-kuvasz-uptime-admin -o jsonpath='{.data.admin-api-key}' | base64 -d
kubectl get secret <release-name>-kuvasz-uptime-admin -o jsonpath='{.data.admin-mcp-api-key}' | base64 -d
```

If you want to manage the admin secret externally (e.g. sealed secrets) you can disable the autogeneration with:
```yaml
externalAdminSecret: true
```

### OIDC authentication

OIDC can be used instead of the built-in username/password login form:

```yaml
auth:
  enabled: true
  oidc:
    enabled: true
    issuer: "https://keycloak.example.com/realms/kuvasz"
    clientId: "kuvasz"
    clientSecret: "your-client-secret"
    authorizationServer: "KEYCLOAK"
    allowedEmails:
      - admin@example.com
    requireVerifiedEmail: true
```

When OIDC is enabled, `auth.adminUser` and `auth.adminPassword` are ignored by the application. `auth.adminApiKey` remains independent and can still be used for REST API access.

Supported `auth.oidc.authorizationServer` values are `AUTH0`, `COGNITO`, `KEYCLOAK`, `MICROSOFT`, `OKTA`, and `ORACLE_CLOUD`.

For production, prefer storing the OIDC client secret in an existing Kubernetes Secret:

```yaml
auth:
  oidc:
    enabled: true
    issuer: "https://keycloak.example.com/realms/kuvasz"
    clientId: "kuvasz"
    existingSecret: "kuvasz-oidc"
    existingSecretClientSecretKey: "client-secret"
```

When `externalAdminSecret=true`, `auth.oidc.clientSecret` cannot be used because the chart does not create or update the admin Secret. In that mode, either put an `oidc-client-secret` key in the external admin Secret or use `auth.oidc.existingSecret`.

## Upgrading

```bash
helm upgrade my-kuvasz oci://ghcr.io/kuvasz-uptime/kuvasz-uptime \
  --version <NEW_VERSION> \
  --values values.yaml \
  --namespace kuvasz-uptime
```

## Uninstalling

```bash
helm uninstall my-kuvasz
```

The data of the bundled database and the Secret with its password (`<release-name>-postgresql`) are kept. If you install the chart again with the same release name, it uses them again. If you delete the Secret, delete the PersistentVolumeClaim as well, because the database doesn't accept a new password.

Tools that create the manifests with `helm template` (like _Argo CD_) can't read the Secret from the cluster, so set `postgresql.auth.password` yourself if you use one.

## License

[AGPL-3.0](https://github.com/kuvasz-uptime/kuvasz/blob/main/LICENSE)
