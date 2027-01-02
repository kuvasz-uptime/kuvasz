---
description: "Monitor cron jobs, backups and scheduled tasks with heartbeats. Kuvasz alerts you if a job fails, or doesn't report in time."
tags:
  - Push
  - Monitors
---

Push (or also known as "cron" or "heartbeat") monitoring allows you to monitor your services by sending HTTP requests to _Kuvasz_ periodically. This is useful to monitor backups, or any other service that is not possible to monitor by sending an HTTP request to it. 

![Creating a push monitor](../images/ui/create_push_monitor.webp)

## How does it work?

You can set up your push monitors by specifying the following:

- a **heartbeat interval** which determines how often a heartbeat is expected to be sent from your service to _Kuvasz_
- a **grace period** which determines how long a heartbeat can be missed before an alert is triggered
- a unique and secure **client secret** that identifies your monitor and which will be used in the requests when your services signal a heartbeat or an explicit failure

The heartbeat interval and grace period are both **specified in seconds**.

You can also set these, but they are optional:

- a **failure count threshold**: how many heartbeats have to be missed, or how many failures have to be signaled in a row, before the monitor is DOWN
- the [**heartbeat history**](#heartbeat-history), which is turned off by default
- a category, a display name, and your own [meta values](../management/managing-monitors/index.md#meta-values)

_Kuvasz_ will then check every push monitor every 5 seconds to see if a heartbeat has been missed. Only **monitors with an already received heartbeat will be evaluated**, since otherwise it would be impossible to determine if the next heartbeat was missed or not.

You can find more details in the [**Managing push monitors**](../management/push-monitors.md) section of the documentation.

### Example

If you specify a heartbeat interval of 60 seconds and a grace period of 10 seconds, and the first (or previous) heartbeat **was received at** `17:50:10`, then the next heartbeat **is expected until** `17:51:20` (60 + 10 seconds after the previous heartbeat).

!!!info "Sending heartbeats / signaling failures"

    You can send heartbeats or even signal explicit failures by sending a `POST` or `GET` request to the right endpoints using your client secret. More details can be found [**here**](../management/push-monitors.md#sending-heartbeats-signaling-failures).

## Heartbeat history

<!-- md:version 4.10.0 -->

If you turn on the [**heartbeat history**](../management/push-monitors.md#heartbeat-history) of a monitor, _Kuvasz_ stores every heartbeat and failure it receives, and every missed heartbeat. You can see them on the monitor's page, so you can tell whether your job ran on time, ran late, failed, or didn't run at all:

- a **chart** shows how long after the previous signal each heartbeat and failure arrived. The times when the monitor was disabled are shaded, as nothing is recorded then.
- a **list** below the chart shows each of them with its time, and the error message of the failures. You can filter it by type.

You can choose the period of both of them, just like on the charts of the other monitors: one of the predefined periods (e.g. the last 24 hours or the last 7 days), or a range between two dates. You can also select a part of the chart with your mouse to zoom into it.

## Configuration <!-- md:config ../management/push-monitors.md -->

Please refer to the [**Managing push monitors**](../management/push-monitors.md) section of the documentation for more information on how to configure push monitoring.
