---
title: Installation with Docker Compose
description: "Install Kuvasz with Docker Compose, with the interactive install script or on TrueNAS, and keep it and its PostgreSQL database up to date."
tags:
  - Deployment
  - Guide
---

# Deployment

_Kuvasz_ is distributed as a [**Docker image**](https://hub.docker.com/r/kuvaszmonitoring/kuvasz), which makes it easy to deploy and run on any system that supports _Docker_.

This guide will walk you through the deployment process.

!!! info "PostgreSQL"

    _Kuvasz_ relies on a _PostgreSQL_ database to store its data, but **if you don't have one** set up already,
    you can use the provided _Docker compose_ file to easily set up a _PostgreSQL_ instance alongside _Kuvasz_.
    The Helm chart also provides a basic database setup, if you don't want to bring your own PostgreSQL instance (be aware that it might not be a good fit for a production setup).

    The **minimum, tested version of _PostgreSQL_ is 14**, `alpine` distributions are supported.

!!! tip "How much memory and CPU does _Kuvasz_ need?"

    With the default settings, _Kuvasz_ needs **768 MB of memory** and **1 CPU** for up to 1,000 monitors (fewer monitors would most probably fit well under 512 MB, but 768 MB is a safe limit here). If you have more monitors, see the [**hardware requirements**](sizing.md).

## Choose Your Deployment Method

Kuvasz can be deployed in several ways depending on your infrastructure:

- [**Interactive install script**](#interactive-install-script) - The fastest way to get a secure Docker Compose setup on Linux or macOS
- [**Docker Compose**](#quick-start-with-docker-compose) - Recommended for quick start and simple deployments
- [**Helm Chart**](helm-deployment.md) - Recommended for Kubernetes clusters
- [**Other deployment methods**](#other-deployment-methods) - TrueNAS, guides of the community, and one-click deployment

## Interactive install script

If you're on **Linux** or **macOS**, and you have [**Docker**](https://docs.docker.com/engine/install/) & [**Docker Compose**](https://docs.docker.com/compose/install/) installed, the install script sets up the same _Docker Compose_ stack as the [**manual guide**](#quick-start-with-docker-compose) below, but it asks for your credentials and settings first, so you don't have to edit any file by hand:

```shell
curl -fsSL https://raw.githubusercontent.com/kuvasz-uptime/kuvasz/refs/heads/main/docker-examples/install.sh | bash
```

??? tip "Prefer to look into the script before running it?"

    ```shell
    curl -fsSL https://raw.githubusercontent.com/kuvasz-uptime/kuvasz/refs/heads/main/docker-examples/install.sh -o install.sh
    less install.sh
    bash install.sh
    ```

After a summary of your answers, the script writes the `docker-compose.yml` & `kuvasz.yml` files, starts the stack, and prints the **location of the files**. They're regular files, just like the ones in the manual guide, so you can edit them later the same way (e.g. to set up your [**integrations**](../management/integrations.md)), then restart the stack to apply the changes.

!!! info

    The script **never overwrites** an existing _Docker Compose_ file (it stops instead), and keeps your existing `kuvasz.yml` untouched. If the database volume of a **previous installation** in the same directory still exists, it warns you: _PostgreSQL_ keeps the data, and the user & password the volume was created with, so you have to enter the same credentials again (or remove the volume first). On _Windows_, follow the [**manual guide**](#quick-start-with-docker-compose) below.

## Quick start with Docker Compose

??? tip "TL;DR - A very quick start"

    1. Make sure you have [**Docker**](https://docs.docker.com/engine/install/) & [**Docker Compose**](https://docs.docker.com/compose/install/) installed.
    2. Run the following commands in your terminal
        
        === "UNIX"

            ```shell
            mkdir kuvasz-uptime && cd kuvasz-uptime
            touch kuvasz.yml
            curl -L https://raw.githubusercontent.com/kuvasz-uptime/kuvasz/refs/heads/main/docker-examples/docker-compose.yml -o docker-compose.yml
            # At this point you might want to change your docker-compose.yml and/or your
            # kuvasz.yml files to change the default configuration, especially the 
            # credentials and secrets in there  
            docker compose up -d
            ```
        
        
        === "PowerShell"
        
            ```powershell
            mkdir kuvasz-uptime; cd kuvasz-uptime
            New-Item kuvasz.yml -ItemType File
            Invoke-WebRequest -Uri "https://raw.githubusercontent.com/kuvasz-uptime/kuvasz/refs/heads/main/docker-examples/docker-compose.yml" -OutFile "docker-compose.yml"
            # At this point you might want to change your docker-compose.yml and/or your
            # kuvasz.yml files to change the default configuration, especially the 
            # credentials and secrets in there  
            docker compose up -d
            ```

    3. Go to [`http://0.0.0.0:8080`](http://0.0.0.0:8080), provide `YourSuperSecretUsername` and `YourSuperSecretPassword` as credentials, click "Sign in".
    4. Look around and make sure that you **change the** [**default values**](#2-docker-compose-file) of secrets and credentials in the `docker-compose.yml` file ASAP! Setting your **timezone** might be also necessary if you are not located in UTC. 
    5. Read the [**Configuration reference**](configuration.md) & the [**Integration setup guide**](../management/integrations.md).

### 1. Configuration file

Create a file called `kuvasz.yml` somewhere on your machine, where you will create your Docker Compose file too in the next step.

For the sake of simplicity, **you can start with an empty file** and we'll go through the available configuration
options later in the process, or you can take a look at the **[Configuration](configuration.md)** section of the
documentation right now to see how you can set up integrations, app-level settings, or even your monitors there.

### 2. Docker Compose file

Create a file called `docker-compose.yml` in the same directory where you created the `kuvasz.yml` file in the previous step, and add the following content to it. Please **make sure to change the credentials** (see the comments below) to secure ones!

```yaml title="docker-compose.yml"
--8<-- "docker-examples/docker-compose.yml"
```

!!! important "Credential requirements & disabling authentication"

    In case you didn't set up an OIDC provider, you need to set your admin user and password:

    - `ADMIN_USER` must **not be empty**. It can be anything else, and it's **case-sensitive** when you log in.
    - `ADMIN_PASSWORD` must be at least **12 characters** and must **not be equal** to `ADMIN_USER`, not even with different upper and lower case letters.
    - `ADMIN_API_KEY` is optional. If not provided, then API-key based authentication will be simply disabled. In case you provide one, it must be at least **16 characters**.
    - `ADMIN_MCP_API_KEY` is optional and only needed if you use the [MCP server](../features/mcp-server.md). It's a **separate** key from `ADMIN_API_KEY` and grants access to the `/mcp` endpoint only. In case you provide one, it must be at least **16 characters**.

    See the [Configuration page](configuration.md#credentials) for the details.

    If you would like to completely **disable authentication**, you should set the `ENABLE_AUTH` environment variable to `false` and then you can just simply omit every authentication related configuration.

!!! tip "Running as a non-root user"

    The image runs as `root` by default, but _Kuvasz_ doesn't need any privileges, so you can run it as a **non-root user** as well, by uncommenting the related lines in the file above. Check out the [**related recipe**](../management/examples.md#running-kuvasz-as-a-non-root-user) for the details, and for a few things to keep in mind (e.g. file permissions, ICMP & Docker monitors).

### 3. Starting the stack

Run the following command in the same directory where you created all the files mentioned above:

```bash
docker compose up -d
```

If you've done everything correctly, you should be able to access the
web UI of _Kuvasz_ at
[`http://0.0.0.0:8080`](http://0.0.0.0:8080) (or the port you specified).

!!! tip

    If you run _Kuvasz_ on a **remote server**, you should **replace** `0.0.0.0` with the server's IP address or your custom domain name.

If you didn't disable authentication, you should see the login page, where you can log in with the credentials you specified. Otherwise, you should be redirected to the dashboard of _Kuvasz_.

## Other deployment methods

If you use another container orchestration system (e.g. _Kubernetes without Helm_, _Docker Swarm_, etc.), you can still use the same image and the same configuration options. Just make sure to set the environment variables and mount the configuration file as shown in the Docker Compose example above.

### TrueNAS

_Kuvasz_ is available in the **community apps** of _TrueNAS_, together with its own _PostgreSQL_ database. Search for [**Kuvasz Uptime**](https://apps.truenas.com/catalog/kuvasz-uptime_community/) on the _Discover Apps_ screen of your _TrueNAS_, set at least the admin password and the database password, and install it.

- **Integrations and other settings**: edit the `kuvasz.yml` file in the _Configuration Storage_ of the app, then restart the app. You can also add [**environment variables**](configuration.md) in the settings of the app.
- **Docker monitors**: turn on _Mount Docker Socket_ to monitor the containers on your _TrueNAS_. The app adds it to _Kuvasz_ as the `tn-local` [**Docker host**](../management/docker-hosts.md). Read the [**security considerations**](../management/docker-hosts.md#security-considerations) before you turn it on.

### Unofficial guides

!!!warning

    The guides linked below are **created and maintained by community members** and are **not official documentation**. They may contain opinions, inaccuracies, or outdated information. Use them at your own discretion.
    
    For official information, please **always refer to the project’s documentation** or source code.

- [How to install Kuvasz on your Synology NAS](https://mariushosting.com/how-to-install-kuvasz-on-your-synology-nas/)
- [Install Kuvasz via Docker (French)](https://belginux.com/installer-kuvasz-avec-docker/)
- [Install Kuvasz on Debian 12 (Spanish)](https://voidnull.es/instalacion-de-kuvasz-uptime-en-debian-12/)

Looking for tools that work together with _Kuvasz_? See the [**third-party projects**](third-party-projects.md).

### One-click deployment options

!!! warning

    The one-click deployment options below are **provided by third parties** and are **not official deployment methods**. They may have limitations, costs, or specific requirements, and they may install an **older version** of _Kuvasz_, so check the version after the installation. Use them at your own discretion.

- [**Cloudzy**](https://cloudzy.com/marketplace/kuvasz-uptime/) - a virtual server with _Kuvasz_ installed on it, in the location of your choice
- [**Railway**](https://railway.com/deploy/kuvasz) - _Kuvasz_ with its own _PostgreSQL_ database, made by a member of the community

## After a successful start

### Setting up integrations (a.k.a "Notifications") <!-- md:config ../management/integrations.md -->

Setting up integrations is as simple as adding a few lines to your _YAML_ configuration. You can find the available options in the
[**Integrations setup**](../management/integrations.md) section of the documentation.

Setting up _Slack_ as a global notification channel for all of your monitors, for example, would look like this:

```yaml
integrations:
  slack:
    - name: use_your_desired_name
      webhook-url: 'https://hooks.slack.com/services/T00000000/B00000000/XXXXXXXXXXXXXXXX'
      global: true # (1)!
```

1.  If you set `global: true`, this integration will be used for all monitors by default, even if they don't have a specific integration assigned to them.

!!! tip

    If you modify your configuration (via _YAML_ or _ENV_, it doesn't matter), you need to restart the _Kuvasz_ container for the changes to take effect. If you changed an **environment variable**, a simple restart is not enough, because the container keeps the old value. Run `docker compose up -d` instead, which **re-creates the container** with the new one.

### Creating your first monitor <!-- md:config ../management/managing-monitors/index.md -->

You have 3 options to [**manage your monitors**](../management/managing-monitors/index.md):

- using the **Web UI**, which is probably the most user-friendly way
- using the **REST API**, which is more suitable for automation and integration with other systems
- using the **YAML configuration**, which is useful if you would like to handle your configuration as code

!!! tip "You don't have to choose only one"

    Using _YAML_ is **not all or nothing**. You can decide it for each type of monitor, for the status pages and for the maintenance windows separately. For example, you can keep your HTTP monitors in your _YAML_ file, and manage your push monitors and your status pages on the Web UI. Only the things that are in your _YAML_ file are read-only on the Web UI and the API.

## Keeping _Kuvasz_ up-to-date

To update _Kuvasz_ to the latest version, you just need to **bump the version of your image** and restart your container, if no other instructions were provided in the release notes.
Furthermore, to make it easier to get notified about new releases, the UI will show a notification if a new version is available. 

!!!question "Not using the Web UI?"

    If you don't use the Web UI, you can also check for new releases on GitHub, or directly on the [API](https://api-docs.kuvasz-uptime.dev) of _Kuvasz_, under `GET /api/v2/settings`. You'll find the version related information in the response under the `versionInfo` key.

### Upgrading the database

The [Docker Compose file](#2-docker-compose-file) above uses the [`pgautoupgrade`](https://github.com/pgautoupgrade/docker-pgautoupgrade) image for the database. It's the official _PostgreSQL_ image, with one extra: when you start it with a **newer major version** of _PostgreSQL_, it upgrades your existing data automatically. So to upgrade, change only the number in the tag of the `kuvasz-db` image (e.g. from `19-trixie` to `20-trixie`), and run `docker compose up -d`. You get the minor and patch updates (e.g. 19.1) without any change, by pulling the image again (`docker compose pull`).

Make a **backup** of your data before you do it, and don't stop the database while the upgrade is running. The first start takes longer than usual, and _Kuvasz_ waits until the database is ready.

??? tip "Using an older Docker Compose file with `18-alpine`?"

    Earlier versions of this guide used the `pgautoupgrade/pgautoupgrade:18-alpine` image. Your installation **isn't affected** by the newer image in this guide: your own `docker-compose.yml` doesn't change, so nothing happens until you change the image yourself. You can keep it, or move to the image above by changing it to `pgautoupgrade/pgautoupgrade:19-trixie`. **Only do this together with an upgrade to a new major version** (e.g. from 18 to 19), and never change only `alpine` to `trixie` (or back) on the same major version. The two image types sort text differently, so the indexes of the database have to be rebuilt, and the upgrade to a new major version does it for you.

??? warning "Running the database as a non-root user"

    If you've added a `user:` to the `kuvasz-db` service, the upgrade only works if it's the `postgres` user **of the image**: `999:999` in the `trixie` images (and `70:70` in the `alpine` ones). The [**install script**](#interactive-install-script) sets this user for you, if you choose to run _Kuvasz_ as a non-root user. The only exception is when it reuses the database volume of a previous installation: then the database keeps running as `root`.

    **Never change the user in the same step as the image.** If the database has run as `root` so far, upgrade it first, and only set the user **after** the upgrade has finished, because then its files belong to it already. If the new user can't read the old files, the database doesn't upgrade them, but **starts a new, empty database** next to them instead. In this case, _Kuvasz_ starts too, but without any of your monitors and history. Your data is still there though (in the `18` folder of the volume), see below how to get it back.

    If you've run the database with another user so far (e.g. `1000:1000`), the database won't start after the upgrade, and its logs will show the `failed switching to 'postgres': operation not permitted` error. Your data is **not** changed in this case. To fix it, give the files of the database to the user of the image, and run the database with it:

    ```bash
    docker compose down
    docker compose run --rm --user root --cap-add CHOWN --cap-add DAC_OVERRIDE --cap-add FOWNER \
      --entrypoint chown kuvasz-db -R 999:999 /var/lib/postgresql
    ```

    The `--cap-add` flags are needed if you've also uncommented the `cap_drop` lines of the service, because without them, not even `root` can change the owner of the files. Then set `user: "999:999"` on the `kuvasz-db` service, and start the stack again with `docker compose up -d`. The later upgrades will work out of the box, as long as you keep this user.

??? tip "Got an empty database after the upgrade?"

    If you've changed the user and the image in the same step, and _Kuvasz_ started without your data, stop the stack, and remove the **new, empty** database (the folder of the new major version, e.g. `19`), but keep the old one:

    ```bash
    docker compose down
    docker compose run --rm --user root --cap-add CHOWN --cap-add DAC_OVERRIDE --cap-add FOWNER \
      --entrypoint rm kuvasz-db -rf /var/lib/postgresql/19
    ```

    Then remove the `user:` from the `kuvasz-db` service, and start the stack with `docker compose up -d`, so the database upgrades your old data as `root`. When it's done, set the user, and start the stack again.

### Choosing the database image

We recommend the `pgautoupgrade` image, because the upgrades need no extra work with it, but you can use the **official** _PostgreSQL_ image too.

??? info "Comparison of the two images"

    Instead of `pgautoupgrade`, you can use the **official** _PostgreSQL_ image (`postgres:19-trixie`) too, the _Docker Compose_ file above has a commented line for it. Both work with _Kuvasz_ the same way, the difference is how you upgrade to a new major version of _PostgreSQL_:

    |                                 | `pgautoupgrade/pgautoupgrade:19-trixie`                                                                    | `postgres:19-trixie`                                                                                                                                                  |
    |---------------------------------|------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------|
    | **Upgrade to a new major version** | Change the number in the tag, and your data is upgraded **automatically** when the database starts.      | You have to upgrade your data **by hand** (e.g. with `pg_dump` and a restore). If you only change the tag, the database **doesn't start**, until you upgrade the data. |
    | **Minor and patch updates**     | Pull the image again. It's rebuilt every week, so you get the latest fixes under the same tag.              | Pull the image again.                                                                                                                                          |
    | **Size**                        | Bigger (about 100 MB more to download), because it contains the older versions of _PostgreSQL_ too, which are needed for the upgrades. | Smaller.                                                                                                                                                       |
    | **Maintained by**               | A community project, based on the official image.                                                          | The _PostgreSQL_ and _Docker_ communities, as a [Docker Official Image](https://hub.docker.com/_/postgres).                                    |
    | **Database user**               | Runs as `root` (the database itself uses the user `999` in this case too), or as `999:999` (see above). The upgrades don't work with any other user.                   | Runs with any user.                                                                                                                                            |

    You can switch between `pgautoupgrade/pgautoupgrade:19-trixie` and `postgres:19-trixie` at any time (in both directions), because they use the same major version, and they keep the data in the same place. Don't switch to an `alpine` image (e.g. `postgres:19-alpine`) this way though: it sorts text differently, so the indexes of the database would have to be rebuilt. For the same reason, always use the `-trixie` tags, instead of `19` or `19-debian`: these move to the next _Debian_ release later, which can sort text differently too, without an upgrade to a new major version that would rebuild the indexes.

## Readiness/health probes

If you run _Kuvasz_ in a container orchestration system, you can use the `GET /api/v2/health` endpoint as a readiness probe to check if the application is UP and running. The endpoint **doesn't need authentication**, and returns a simple JSON response with the status of the application.

```json
{
  "status": "UP"
}
```

!!! tip

    Besides the response body, the HTTP status code will also indicate the health of the application: **non 2xx status codes** indicate that the application is **not healthy**.

## Verifying the signature of the image

The Docker image is signed from version 4.12.0, so you can check that it was really published by the release workflow of _Kuvasz_, and nobody changed it since then. This is optional, and you need [Cosign](https://docs.sigstore.dev/cosign/system_config/installation/) 3 or newer for it:

```bash
cosign verify kuvaszmonitoring/kuvasz:<VERSION> \
  --certificate-identity-regexp '^https://github\.com/kuvasz-uptime/kuvasz/\.github/workflows/docker\.yml@' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com
```

If the signature is valid, the command prints its details. Otherwise, it stops with an error.
