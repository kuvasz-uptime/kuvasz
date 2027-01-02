---
description: "Monitor your SSL/TLS certificates with Kuvasz, and get a notification before they expire, or when they become invalid."
tags:
  - SSL
  - Monitors
---

Monitoring your SSL/TLS certificates is crucial to ensure that your services **remain secure and operational**. This feature allows you to **monitor the expiration dates** of your certificates and receive alerts when they are nearing expiration.

## How does it work?

Kuvasz checks your SSL/TLS certificates **every day and notifies** you before they expire. You can configure the notification channels on a per-monitor basis, and you can also **set the days before expiration** when you want to be notified.

- The SSL check is a part of the [**HTTP monitors**](http-monitoring.md), so you don't need a separate monitor for it. It's **turned off by default**, and you can turn it on for each monitor.
- It works for `https://` URLs only.
- You are also notified if a certificate is **invalid**, e.g. because it has already expired, or it belongs to another domain. When the certificate is valid again, you get a notification about that too.
- If your services use certificates from your own certificate authority, _Kuvasz_ reports them as invalid, until you [**add your root certificate**](../management/examples.md#providing-a-custom-root-certificate-for-ssl-checks).

## Configuration <!-- md:config ../management/http-monitors.md -->

Please refer to the [**SSL check settings**](../management/http-monitors.md#ssl-check-settings) of the HTTP monitors for more information on how to configure SSL monitoring.
