---
title: Third-party projects
description: "Unofficial projects of the community for Kuvasz, e.g. KuvaFleet, which creates monitors for your Docker containers automatically."
tags:
  - API
  - Docker
---

# Third-party projects

These projects are made by members of the community, and they work together with _Kuvasz_ through its [**API**](../features/api.md).

!!! warning "Not official projects"

    The projects below are **created and maintained by other people**, and we don't check or support them. Read their documentation before you use them, and report their problems in their own repositories. They need an [**API key**](configuration.md#api-key), which allows them to **change or delete** anything that you can manage with the API.

## KuvaFleet

[**OtterBoops/KuvaFleet**](https://github.com/OtterBoops/KuvaFleet) finds your _Docker_ containers, and creates a [**Docker monitor**](../management/docker-monitors.md) for each of them automatically, so you don't have to add them one by one.

- It notices when you start a new container, and deletes its own monitor when you remove the container. It doesn't touch the monitors that you created yourself.
- It uses the name of the _Docker Compose_ project as the [category](../management/docker-monitors.md#category) of the monitors.
- You can leave out containers, or change the settings of their monitors with labels.

**What you need to know:**

- Your [**Docker host**](../management/docker-hosts.md) has to be configured in _Kuvasz_ first.
- It needs access to the _Docker_ socket, so read the [**security considerations**](../management/docker-hosts.md#security-considerations) first.
- It doesn't work if your Docker monitors are in your _YAML_ file, because they are read-only for the API.

## Have you made something for Kuvasz?

We'd be happy to add it to this page! Please [**open an issue**](https://github.com/kuvasz-uptime/kuvasz/issues/new/choose), or send a pull request.
