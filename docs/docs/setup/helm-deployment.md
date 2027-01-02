---
description: "Deploy Kuvasz to Kubernetes with its official Helm chart: database, Ingress or Gateway API, secrets, OIDC and upgrades."
tags:
  - Deployment
  - Kubernetes
  - Guide
---

# Deploy Kuvasz via Helm Chart

[![Artifact Hub](https://img.shields.io/endpoint?url=https://artifacthub.io/badge/repository/kuvasz-uptime)](https://artifacthub.io/packages/helm/kuvasz-uptime/kuvasz-uptime)

Kuvasz provides an official Helm chart for deploying to Kubernetes clusters. This guide will walk you through the deployment process.

## Prerequisites

- A running Kubernetes cluster
- [Helm](https://helm.sh/docs/intro/install/) 3.8.0 or newer (Helm 4.x works too) installed. The chart is published to an OCI registry, and older Helm versions can't install charts from there
- `kubectl` configured to access your cluster

## Quick start

### 1. Choose a version { #1-add-the-official-helm-repository }

The official Helm chart is published to GitHub's OCI registry, so you **don't need to add a Helm repository**. You only need to choose a version, and use it in the place of `<VERSION>` in the commands below (e.g. `4.12.0`). You can find the available versions on [Artifact Hub](https://artifacthub.io/packages/helm/kuvasz-uptime/kuvasz-uptime), or on the [GitHub releases page](https://github.com/kuvasz-uptime/kuvasz/releases).

### 2. Create a values file

Create a file called `values.yaml` to customize your deployment. Here's a minimal example:

```yaml
# Database configuration
postgresql:
  enabled: true
  auth:
    username: kuvasz-uptime
    password: "YourSuperSecretDbPassword"  # Change this!
    database: kuvasz-uptime

# Authentication configuration
auth:
  adminUser: "YourSuperSecretUsername"      # Change this!
  adminPassword: "YourSuperSecretPassword"  # Change this!
  # Optional API keys. Leave empty to disable API-key access.
  adminApiKey: ""
  adminMcpApiKey: ""

# Ingress configuration (optional)
ingress:
  enabled: false
  # Uncomment and configure if you want to expose Kuvasz externally
  # className: "nginx"
  # hosts:
  #   - host: kuvasz-uptime.example.com
  #     paths:
  #       - path: /
  #         pathType: Prefix
```

!!! note "Credential Requirements"
    - `adminPassword` must be at least 12 characters and must not be equal to `adminUser`
    - `adminApiKey` and `adminMcpApiKey` are optional; when set, they must be at least 16 characters

### 3. Install the chart

Install Kuvasz using your custom values:

```bash
helm install kuvasz-uptime oci://ghcr.io/kuvasz-uptime/kuvasz-uptime \
  --version <VERSION> \
  --values values.yaml \
  --namespace kuvasz-uptime \
  --create-namespace
```

### 4. Verify the installation

Check that all pods are running:

```bash
kubectl get pods -n kuvasz-uptime
```

You should see the Kuvasz application pod and PostgreSQL pod (if enabled) in a `Running` state.

### 5. Access Kuvasz

By default, Kuvasz is exposed via a ClusterIP service. To access it locally, you can use port-forwarding:

```bash
kubectl port-forward -n kuvasz-uptime svc/kuvasz-uptime 8080:8080
```

Then open your browser to [http://localhost:8080](http://localhost:8080).

## Configuration options

### Using an external PostgreSQL database

If you already have a PostgreSQL database, you can disable the bundled PostgreSQL and configure an external connection:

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
  # existingSecret: "my-secret"
  # existingSecretPasswordKey: "password"
```

!!! tip "The bundled database or your own one?"

    The bundled database is a single _PostgreSQL_ instance, which is enough for many setups, and it [**upgrades itself**](#upgrading-the-bundled-postgresql) to a new major version of _PostgreSQL_. However, it has **no backups**, no replicas and no way to restore it to an earlier point in time. If you rely on _Kuvasz_ in production, consider a database that handles these for you: a managed one from your cloud provider, or one created by a _PostgreSQL_ operator in your cluster, like [**CloudNativePG**](https://cloudnative-pg.io/). Then connect _Kuvasz_ to it as shown above.

### Persistent storage

By default, the chart creates PersistentVolumeClaims for the PostgreSQL database. You can customize the storage:

```yaml
postgresql:
  enabled: true
  persistence:
    enabled: true
    storageClass: "your-storage-class"
    size: 10Gi
```

If you set `postgresql.persistence.enabled` to `false`, the database keeps its data in a temporary (`emptyDir`) volume instead, so it's **lost** every time the pod of the database is deleted or moved to another node. Only do this for testing.

### Resource limits

Configure resource requests and limits for Kuvasz. The values below are enough for **up to 1,000 monitors**. If you have more, give _Kuvasz_ more memory, and make its heap bigger with the `JAVA_TOOL_OPTIONS` environment variable (through `extraEnv`), as described in the [**hardware requirements**](sizing.md#the-memory-setting):

```yaml
resources:
  limits:
    cpu: 1000m
    memory: 768Mi
  requests:
    cpu: 100m
    memory: 768Mi
```

The memory request is the same as the limit on purpose: this way Kubernetes starts _Kuvasz_ only on a node that has enough free memory for it. The default values of the chart request less (`256Mi`), so set it yourself.

The bundled database can use up to `512Mi` of memory and 1 CPU by default, which is enough for **up to 1,500 monitors**. If you have more, give it `1Gi`:

```yaml
postgresql:
  resources:
    limits:
      cpu: 1000m
      memory: 1Gi
    requests:
      cpu: 250m
      memory: 1Gi
```

The volume of the database is `8Gi` by default. With a lot of monitors or a long history, you may need [**more disk space**](sizing.md#disk-space-for-the-db), so set its [size](#persistent-storage) before the first install.

### Ingress configuration

To expose Kuvasz externally with an Ingress controller:

```yaml
ingress:
  enabled: true
  className: "nginx"
  annotations:
    cert-manager.io/cluster-issuer: "letsencrypt-prod"
  hosts:
    - host: kuvasz-uptime.example.com
      paths:
        - path: /
          pathType: Prefix
  tls:
    - secretName: kuvasz-uptime-tls
      hosts:
        - kuvasz-uptime.example.com
```

### Gateway API HTTPRoute

You can expose Kuvasz with a Gateway API `HTTPRoute` instead of, or alongside, an Ingress. The chart creates the `HTTPRoute`; the target `Gateway` must already exist in the cluster:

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
    - kuvasz-uptime.example.com
  matches:
    - path:
        type: PathPrefix
        value: /
```

Always set your own `httpRoute.hostnames`, because the default one is `kuvasz.local`. If `httpRoute.parentRefs` is empty, the route attaches to a Gateway named `gateway` in the release namespace. `httpRoute.filters`, `httpRoute.timeouts`, and `httpRoute.extraRules` are rendered directly into the `HTTPRoute` spec for advanced Gateway API use cases.

_Kubernetes_ fills in some fields of the `HTTPRoute` if they are not set. For example, it adds `group` and `kind` to every Gateway in `parentRefs` and to every backend in `backendRefs`, `weight` to every backend, `type` to every path and header match, and `statusCode` to every redirect. The chart sets these fields for the default Gateway and for the backend it creates, but it uses your own `httpRoute.parentRefs`, `httpRoute.matches`, `httpRoute.filters` and `httpRoute.extraRules` as they are. If you use a tool that compares the chart with what is running in the cluster (like _Argo CD_), set these fields in your own values too, as in the example above. Otherwise, the tool keeps reporting the route as out of sync. For the same reason, don't leave `httpRoute.matches` empty: _Kubernetes_ adds a match for every path (`/`) in that case.

#### Additional HTTPRoutes

Sometimes one route is not enough. For example, you may want to expose _Kuvasz_ on two Gateways: an internal one that serves everything, and a public one that serves **only a status page**. The Gateways and the hostnames are set for the whole route, so every rule of a route works on every Gateway it is attached to. That's why the chart can create more routes with `extraHttpRoutes`.

Each item of `extraHttpRoutes` takes the same keys as `httpRoute` (except `enabled`), and gets its own default rule that sends the requests to the Service of the chart. The route is named `<fullname>-<name>`, so the names have to be unique. The items don't inherit anything from `httpRoute`, and the chart creates them even if `httpRoute.enabled` is `false`. To turn off a route, remove its item: the chart stops with an error if an item has an `enabled` key, so a route you wanted to turn off is never created by mistake.

!!! warning "Always set `matches`"

    The items don't inherit the default `matches` of `httpRoute` either. If an item has no `matches`, its default rule matches **every path**, so the whole app (the dashboard, the API and `/mcp` too) is reachable through that route.

The example below serves a public status page at the root of `status.example.com`, and nothing else:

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

- The default rule serves the stylesheets, scripts and icons of the page under `/public`.
- The extra rule sends `/` to the status page with the `my-status` slug. The address bar still shows `/`, and the page refreshes itself through this address too.
- Every other path (the dashboard, the API, `/mcp`, etc.) matches no rule, so the Gateway answers with `404`, and the request never reaches _Kuvasz_.
- Only the default rule sends the requests to the Service of the chart automatically, so the extra rule has to name the Service and its port itself. `fullnameOverride` keeps this name stable (`kuvasz` in the example), and the port has to be the same as `service.port` (`8080` by default). If you change `service.port`, change the port in the extra rule too, otherwise only the assets of the page keep working.

If you want to serve status pages on more hostnames, create one route for each of them, because each hostname has to send `/` to a different page.

!!! warning "List the paths you want to expose"

    Don't try to hide some paths (for example `/mcp`) with a rule that redirects or blocks them, and let everything else through. Some Gateways pass on paths like `//mcp` or `/mcp%2F` as they are, so these skip your rule, but _Kuvasz_ still treats them as `/mcp`. A list of the allowed paths, like in the example above, is much safer: a path that is not on the list doesn't reach _Kuvasz_ at all.

The note above about the fields that _Kubernetes_ fills in is true for these routes too.

### Security context

The chart runs _Kuvasz_ as a **non-root user and group** (`1000:1000`), **without any capabilities**, and with a **read-only root filesystem** by default. The only place _Kuvasz_ writes to is `/tmp` (the temporary files of the [YAML](../management/examples.md#backup-restore-with-yaml) and [CSV](../features/incidents.md#exporting-incidents) exports), which the chart always mounts as an `emptyDir` volume, so you don't need to add one yourself.

```yaml title="values.yaml (defaults)"
podSecurityContext:
  fsGroup: 1000

securityContext:
  runAsNonRoot: true
  runAsUser: 1000
  runAsGroup: 1000
  capabilities:
    drop:
    - ALL
  readOnlyRootFilesystem: true
  allowPrivilegeEscalation: false
```

!!! warning "ICMP monitors on older container runtimes"

    [ICMP monitors](../management/icmp-monitors.md) rely on **unprivileged ICMP sockets**, which are only allowed for the groups covered by the `net.ipv4.ping_group_range` kernel parameter. _containerd_ 2.x allows them for every group by default, but older runtimes (e.g. _containerd_ 1.x) might not, and your ICMP monitors will be **DOWN** with a `ping: permission denied (are you root?)` error. In that case, set the parameter for the pod (it's a [safe sysctl](https://kubernetes.io/docs/tasks/administer-cluster/sysctl-cluster/), so it's allowed by default):

    ```yaml title="values.yaml"
    podSecurityContext:
      fsGroup: 1000
      sysctls:
        - name: net.ipv4.ping_group_range
          value: "0 2147483647"
    ```

If you'd like to monitor the containers of your nodes through their **Docker socket**, the group owning the socket has to be added to the pod as well, see the [**related recipe**](../management/docker-hosts.md#local-daemon-on-kubernetes-helm).

### Configuring Kuvasz

You can provide a custom [YAML configuration](configuration.md) by including it in your values file:

```yaml
config:
  raw: |
    integrations:
      slack:
        - name: team-notifications
          webhook-url: 'https://hooks.slack.com/services/XXX/YYY/ZZZ'
          global: true
    
    http-monitors:
      - name: example-monitor
        url: https://example.com
        uptime-check-interval: 60
```

#### Keeping your secrets in a Kubernetes Secret

The chart stores `config.raw` in a **ConfigMap**, which isn't meant for sensitive values like webhook URLs or tokens. You can keep these in a separate file that comes from a **Secret**, and leave the rest of your configuration in `config.raw`. _Kuvasz_ merges the two files on startup.

First, put the sensitive part of your configuration into its own file:

```yaml title="kuvasz-secrets.yml (don't commit it)"
integrations:
  slack:
    - name: team-notifications
      webhook-url: 'https://hooks.slack.com/services/XXX/YYY/ZZZ'
      global: true
```

Then create a Secret from it:

```bash
kubectl create secret generic kuvasz-config-secrets -n kuvasz-uptime --from-file kuvasz-secrets.yml
```

And add the following to your values file:

```yaml title="values.yaml"
extraVolumes:
  - name: config-secrets
    secret:
      secretName: kuvasz-config-secrets

extraVolumeMounts:
  - name: config-secrets
    mountPath: /config/kuvasz-secrets.yml
    subPath: kuvasz-secrets.yml # (1)!
    readOnly: true

extraEnv:
  - name: MICRONAUT_CONFIG_FILES
    value: "/config/kuvasz.yml,/config/kuvasz-secrets.yml" # (2)!
```

1. The key of the file in your Secret (with `--from-file`, it's the name of the file you created it from)
2. The first one is the chart's own file, built from `config.raw`

!!! warning "Keep each list in one file only"

    Don't split the same list (e.g. `integrations.slack`) between `config.raw` and your Secret, because its items would overwrite each other. See [**things to keep in mind**](../management/examples.md#things-to-keep-in-mind) for the details.

You need to **restart the deployment** after changing your Secret.

#### Using your own ConfigMap

If you'd rather keep your configuration separate from your values file, you can manage it in **your own ConfigMap**, mount it into the container with `extraVolumes` and `extraVolumeMounts`, and point _Kuvasz_ to it with the `MICRONAUT_CONFIG_FILES` environment variable.

First, create the ConfigMap from your local `kuvasz.yml`:

```bash
kubectl create configmap kuvasz-custom-config -n kuvasz-uptime --from-file kuvasz.yml
```

Then add the following to your values file:

```yaml title="values.yaml"
extraVolumes:
  - name: custom-config
    configMap:
      name: kuvasz-custom-config

extraVolumeMounts:
  - name: custom-config
    mountPath: /config/kuvasz-custom.yml # (1)!
    subPath: kuvasz.yml # (2)!
    readOnly: true

extraEnv:
  - name: MICRONAUT_CONFIG_FILES
    value: "/config/kuvasz-custom.yml"
```

1. Must **not** be `/config/kuvasz.yml`, see the warning below
2. The key of the file in your ConfigMap (with `--from-file`, it's the name of the file you created it from)

!!! warning "Use a different file name than `kuvasz.yml`"

    The chart **always mounts its own configuration** (the one built from `config.raw`) to `/config/kuvasz.yml`, so your file has to be mounted to **a different path** (e.g. `/config/kuvasz-custom.yml`). Kubernetes doesn't allow two volume mounts with the same path, so the pod **won't be created** if you mount your ConfigMap to `/config/kuvasz.yml`.

    Setting `MICRONAUT_CONFIG_FILES` replaces the default config file location of the image, so the chart's own `/config/kuvasz.yml` (and therefore `config.raw`) **won't be loaded anymore**. Keep your whole configuration in your own ConfigMap.

Since _Kuvasz_ reads its configuration on startup only, you need to **restart the deployment** after changing your ConfigMap (the chart can only detect the changes of `config.raw` automatically):

```bash
kubectl create configmap kuvasz-custom-config -n kuvasz-uptime --from-file kuvasz.yml \
  --dry-run=client -o yaml | kubectl apply -f -
kubectl rollout restart deployment -n kuvasz-uptime kuvasz-uptime
```

### Admin credentials

The chart stores the admin username and password in a Secret, named `<release-name>-kuvasz-uptime-admin` by default. The name is different if the release name already contains `kuvasz-uptime` (then it's `<release-name>-admin`), or if you set `nameOverride` or `fullnameOverride`. `helm status <release-name>` prints the commands to read the credentials with the exact name of your Secret. With the default name, you can read the values with:

```bash
kubectl get secret -n <namespace> <release-name>-kuvasz-uptime-admin -o jsonpath='{.data.admin-user}' | base64 -d
kubectl get secret -n <namespace> <release-name>-kuvasz-uptime-admin -o jsonpath='{.data.admin-password}' | base64 -d
```

If you leave `auth.adminUser` or `auth.adminPassword` empty, the chart creates a random value for it, but only if the Secret doesn't have one yet. When you upgrade, the chart reads the Secret from the cluster and keeps these values. So they don't change, and the pod doesn't restart because of them (except once, on the first upgrade after a fresh install). This also means that:

- if you remove a value that you set before (e.g. `auth.adminPassword`), the chart keeps the old value, and doesn't create a random one,
- `helm uninstall` doesn't delete the Secret, so if you install the chart again with the same release name, it uses the old values.

If you want new random values, delete the Secret (`kubectl delete secret -n <namespace> <release-name>-kuvasz-uptime-admin`), then run `helm upgrade` (or `helm install`) again.

Tools that create the manifests with `helm template` (like _Argo CD_) can't read the Secret from the cluster, so they create new random values every time. If you use such a tool, set `auth.adminUser` and `auth.adminPassword` yourself, or create the Secret yourself and set `externalAdminSecret: true`.

#### Using your own Secret

If you set `externalAdminSecret: true`, the chart doesn't create this Secret, so you have to create it yourself **with the same name**, before you install the chart. It can have these keys:

| Key                  | Required                                                                                                                  |
|----------------------|---------------------------------------------------------------------------------------------------------------------------|
| `admin-user`         | yes                                                                                                                       |
| `admin-password`     | yes                                                                                                                       |
| `admin-api-key`      | only if you use the REST API                                                                                              |
| `admin-mcp-api-key`  | only if you use the MCP server                                                                                            |
| `oidc-client-secret` | only if you use [OIDC](#oidc-authentication), and its client secret is not in another Secret (`auth.oidc.existingSecret`) |

!!! warning "The API keys need one more step"

    The chart only passes the API keys of your Secret to _Kuvasz_ if `auth.adminApiKey` and `auth.adminMcpApiKey` are **not empty** in your values. Set them to any text that is at least 16 characters long, e.g. `taken-from-my-secret`. _Kuvasz_ uses the keys of your Secret, not this text.

### OIDC authentication

You can configure OpenID Connect instead of the built-in username/password login form:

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

When OIDC is enabled, `auth.adminUser` and `auth.adminPassword` are ignored. `auth.adminApiKey` remains independent and can still be used for REST API access.

Supported `auth.oidc.authorizationServer` values are `AUTH0`, `COGNITO`, `KEYCLOAK`, `MICROSOFT`, `OKTA`, and `ORACLE_CLOUD`.

For production, prefer using an existing Kubernetes Secret for the OIDC client secret:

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

To upgrade to a new version of Kuvasz:

```bash
helm upgrade kuvasz-uptime oci://ghcr.io/kuvasz-uptime/kuvasz-uptime \
  --version <NEW_VERSION> \
  --values values.yaml \
  --namespace kuvasz-uptime
```

### Upgrading the bundled PostgreSQL

The bundled database uses the [`pgautoupgrade`](https://github.com/pgautoupgrade/docker-pgautoupgrade) image. It's the official _PostgreSQL_ image, with one extra: when it starts with a **newer major version** of _PostgreSQL_, it upgrades your existing data automatically. So to upgrade, change only the number in `postgresql.image.tag` (e.g. from `19-trixie` to `20-trixie`), and run `helm upgrade`. When a new version of the chart comes with a newer default tag, `helm upgrade` does the same for you, if you didn't set the tag yourself.

Make a **backup** of your database (e.g. a snapshot of its volume) before you do it. The first start of the database takes longer than usual, because it upgrades the data. The chart gives it up to 30 minutes before _Kubernetes_ restarts it, so don't stop it in the meantime.

!!! warning "Upgrading from the `18-alpine` image"

    This only affects you if you use the **bundled database** of the chart (`postgresql.enabled: true`, the default). With an external database, the chart doesn't deploy any database, so nothing changes.

    Earlier versions of the chart used the `pgautoupgrade/pgautoupgrade:18-alpine` image. If you didn't set `postgresql.image.tag` yourself, upgrading the chart **upgrades your database from 18 to 19** on its own, so make a backup first. If you set the tag yourself, change it to `19-trixie`. **Only do this together with an upgrade to a new major version** (e.g. from 18 to 19), and never change only `alpine` to `trixie` (or back) on the same major version. The two image types sort text differently, so the indexes of the database have to be rebuilt, and the upgrade to a new major version does it for you.

!!! info "Running the database with another user"

    The upgrade only works if the database runs as the `postgres` user **of the image**: `999` in the `trixie` images, which the chart uses by default (and `70` in the `alpine` ones). If you've changed `postgresql.securityContext` to another user, the database pod keeps restarting after the upgrade, and its logs show the `failed switching to 'postgres': operation not permitted` error. Your data is **not** changed in this case. Don't just change the user in your values file though: if the new user can't read the old files, the database doesn't upgrade them, but **starts a new, empty database** next to them instead. Give the files to the new user first, as shown below. To fix it, stop _Kuvasz_ and the database:

    ```bash
    kubectl -n kuvasz-uptime scale deployment kuvasz-uptime --replicas=0
    kubectl -n kuvasz-uptime scale statefulset kuvasz-uptime-postgresql --replicas=0
    ```

    Then give the files of the database to the user `999`, with a temporary pod that mounts the volume of the database. This pod runs as `root`, so your cluster has to allow it in the namespace. If you use a different release name, change `kuvasz-uptime` in the name of the volume (`data-<RELEASE_NAME>-postgresql-0`) as well:

    ```bash
    kubectl -n kuvasz-uptime run pg-chown --rm -i --restart=Never --image=alpine --overrides='{
      "spec": {
        "containers": [{
          "name": "pg-chown",
          "image": "alpine",
          "command": ["chown", "-R", "999:999", "/var/lib/postgresql"],
          "volumeMounts": [{"name": "data", "mountPath": "/var/lib/postgresql"}]
        }],
        "volumes": [{"name": "data", "persistentVolumeClaim": {"claimName": "data-kuvasz-uptime-postgresql-0"}}]
      }
    }'
    ```

    Finally, remove your own `postgresql.securityContext` from your values file (or set `runAsUser`, `runAsGroup` and `fsGroup` to `999`), and run `helm upgrade`, which starts _Kuvasz_ and the database again.

#### Using the official PostgreSQL image

Instead of `pgautoupgrade`, the bundled database can use the **official** _PostgreSQL_ image too. Check the [**comparison of the two images**](installation.md#choosing-the-database-image) first: the most important difference is that the official image **can't upgrade your data** to a new major version of _PostgreSQL_. You have to do it by hand, otherwise the database doesn't start after you change the tag to a new major version.

```yaml title="values.yaml"
postgresql:
  image:
    repository: postgres
    tag: "19-trixie"
```

The default user of the chart (`999`) is the `postgres` user of this image too, so you don't have to change anything else. You can switch between `pgautoupgrade/pgautoupgrade:19-trixie` and `postgres:19-trixie` at any time (in both directions), because they use the same major version, and they keep the data in the same place. Since you set the tag yourself, the newer versions of the chart won't change it.

## Uninstalling

To remove Kuvasz from your cluster:

```bash
helm uninstall kuvasz-uptime --namespace kuvasz-uptime
```

!!! warning "Your data is kept"

    This doesn't delete the PersistentVolumeClaims, so the data of the bundled database stays in your cluster. To delete it too, run the command below. It deletes **every PersistentVolumeClaim of the namespace**, so only use it if nothing else runs there:

    ```bash
    kubectl delete pvc -n kuvasz-uptime --all
    ```

    The Secret with the password of the database (`<release-name>-postgresql`) is kept too. If you install the chart again with the same release name, it uses the **same password**, so _Kuvasz_ can open your old data. If you delete this Secret, delete the data as well, because the database doesn't accept a new password.

    The chart can only do this from version 4.12.1. With an older version, or with a tool that uses `helm template` (like _Argo CD_), **set `postgresql.auth.password` yourself** already at the first install, otherwise it gets a new random value, and _Kuvasz_ can't start with the old data.

## Configuration reference

For a complete list of all available configuration options, you can inspect the chart's values:

```bash
helm show values oci://ghcr.io/kuvasz-uptime/kuvasz-uptime --version <VERSION>
```

You can also browse them on [Artifact Hub](https://artifacthub.io/packages/helm/kuvasz-uptime/kuvasz-uptime), with a short description of each option.

Helm checks your values before every install and upgrade, and stops with an error if one of them is wrong, so nothing changes in your cluster. The most common mistakes are:

- a switch in quotes: use `enabled: false`, not `enabled: "false"`,
- an annotation or a label without quotes: use `kubernetes.io/tls-acme: "true"`, not `kubernetes.io/tls-acme: true`,
- a password or an API key that contains only digits, without quotes: use `adminPassword: "123456789012"`,
- an empty value of the wrong kind: use `tolerations: []` for a list, not `tolerations: {}`.

Options that the chart doesn't know are ignored, so check the spelling if an option seems to have no effect.

## Verifying the signature of the chart

The chart is signed from version 4.10.1, so you can check that it was really published by the release workflow of _Kuvasz_, and nobody changed it since then. This is optional, and you need [Cosign](https://docs.sigstore.dev/cosign/system_config/installation/) 3 or newer for it:

```bash
cosign verify ghcr.io/kuvasz-uptime/kuvasz-uptime:<VERSION> \
  --certificate-identity-regexp '^https://github\.com/kuvasz-uptime/kuvasz/\.github/workflows/helm(-manual)?\.yml@' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com
```

If the signature is valid, the command prints its details. Otherwise, it stops with an error.

## Troubleshooting

### Checking logs

```bash
kubectl logs -n kuvasz-uptime deployment/kuvasz-uptime -f
```

### Database connection issues

If your Kuvasz instance can't connect to the database, verify:

1. PostgreSQL pod is running: `kubectl get pods -n kuvasz-uptime`
2. Database credentials are correct in your values file
3. Network policies allow communication between pods

### Health check

Check if Kuvasz is healthy using the health endpoint:

```bash
kubectl exec -n kuvasz-uptime deployment/kuvasz-uptime -- wget -q -O- http://localhost:8080/api/v2/health
```

## Additional resources

- [Helm Documentation](https://helm.sh/docs/)
- [Kubernetes Documentation](https://kubernetes.io/docs/)
