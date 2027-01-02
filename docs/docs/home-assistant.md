---
description: "Use the official Home Assistant integration of Kuvasz to see your uptime monitors as devices, build dashboards and create automations."
tags:
  - Home Assistant
  - Guide
---

!!! tip "TL;DR"
    
    You can find the installation instructions for the Home Assistant integration here: [**kuvasz-uptime/ku-hass**](https://github.com/kuvasz-uptime/ku-hass#installation)

_Kuvasz Uptime_ has an official [_Home Assistant_](https://www.home-assistant.io/) integration that allows you to easily integrate your monitors into your smart home setup, create custom dashboards, and automate actions based on the status of your services.

The integration is currently distributed as a **custom HACS repository**, but the plan is to submit it to the default HACS repository and eventually to the official _Home Assistant_ integration registry. In the meantime, you can **find the installation instructions here**: [**kuvasz-uptime/ku-hass**](https://github.com/kuvasz-uptime/ku-hass#installation).

By setting up the integration, each monitor from your _Kuvasz_ instance becomes a device in _Home Assistant_, with sensors reflecting its current status and statistics. You can also **pause and resume monitors** directly from Home Assistant using the provided switches in case you didn't set up your monitors via YAML configs.

!!! info "Compatibility"

    The **minimum supported** version of Kuvasz is **3.2.0**.

For further details, please **consult the project's own README**.

!!! tip "Don't want to install an integration?"

    You can also read the data of your monitors with the built-in _RESTful_ integration of _Home Assistant_, see the [**recipe**](management/examples.md#home-assistant-restful-integration).
