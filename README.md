![Kuvasz](docs/docs/images/kuvasz-banner.webp)

[![GitHub sponsors](https://img.shields.io/github/sponsors/adamkobor?logo=githubsponsors&color=pink)](https://github.com/sponsors/adamkobor)
[![Docker Pulls](https://img.shields.io/docker/pulls/kuvaszmonitoring/kuvasz)](https://hub.docker.com/r/kuvaszmonitoring/kuvasz)
[![Artifact Hub](https://img.shields.io/endpoint?url=https://artifacthub.io/badge/repository/kuvasz-uptime)](https://artifacthub.io/packages/helm/kuvasz-uptime/kuvasz-uptime)
[![CI](https://github.com/kuvasz-uptime/kuvasz/actions/workflows/main.yml/badge.svg)](https://github.com/kuvasz-uptime/kuvasz/actions/workflows/main.yml)
[![codecov](https://codecov.io/gh/kuvasz-uptime/kuvasz/branch/main/graph/badge.svg?token=67X0CD3CGY)](https://codecov.io/gh/kuvasz-uptime/kuvasz)
[![Quality gate status](https://sonarcloud.io/api/project_badges/measure?project=kuvasz-uptime_kuvasz&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=kuvasz-uptime_kuvasz)
[![Reliability Rating](https://sonarcloud.io/api/project_badges/measure?project=kuvasz-uptime_kuvasz&metric=reliability_rating)](https://sonarcloud.io/summary/new_code?id=kuvasz-uptime_kuvasz)
[![FOSSA Status](https://app.fossa.com/api/projects/git%2Bgithub.com%2Fkuvasz-uptime%2Fkuvasz.svg?type=shield)](https://app.fossa.com/projects/git%2Bgithub.com%2Fkuvasz-uptime%2Fkuvasz?ref=badge_shield)

---

**Kuvasz** [ˈkuvɒs] is an open-source, self-hosted uptime & SSL monitoring service with [**status pages**](https://demo.kuvasz-uptime.dev/status), designed to help you keep track of your websites and services. It provides a modern, user-friendly interface, a powerful REST API + MCP server, maintenance windows and supports multiple notification channels like email, Discord, Slack (via a webhook or a bot), Telegram, Microsoft Teams, Apprise, Pushover, PagerDuty and custom webhooks.

![Kuvasz](docs/docs/images/ui/dashboard.webp)

## [📖 Documentation](https://kuvasz-uptime.dev)

## 🛝 Live demo

You can try out _Kuvasz_ on the dedicated demo instance under [https://demo.kuvasz-uptime.dev](https://demo.kuvasz-uptime.dev)

Use the following credentials to log in:

- **Username**: `demo`
- **Password**: `secureDemoPassword`

## [🔮 Roadmap](https://github.com/orgs/kuvasz-uptime/projects/2/views/1)

## ⚡️  Quick start guide

If you want to get started quickly, please refer to the [**Deployment guide**](https://kuvasz-uptime.dev/setup/installation/) in the documentation.

## ✨ Features

- **HTTP(S) monitoring**: Monitor the availability and performance of your websites and services by sending HTTP(S) requests.
- **SSL certification monitoring**: Automatically check the SSL certificates of your monitored services to ensure they are valid and not expired.
- **Heartbeat (push) monitoring**: Monitor your cron jobs, backups, and other scheduled tasks in a push-based manner, getting alerted when an expected heartbeat doesn't arrive in time.
- **Ping (ICMP) monitoring**: Check the reachability and latency of any host by sending ICMP echo requests (pings) to it.
- **TCP port monitoring**: Check whether any TCP service — databases, SMTP, SSH, message brokers, and more — accepts connections, and track connect latency.
- **DNS monitoring**: Check that a name resolves, assert on the returned records (`A`, `MX`, `TXT`, `NS`, and more) with exact, substring or regex matchers, verify the response code, and optionally get notified when the resolved records change behind your back.
- **Docker monitoring**: Check whether your containers are actually running and healthy - including their healthchecks, exit codes and OOM kills - through the Docker daemon, locally or remotely (TLS and mutual TLS included), and optionally track their CPU and memory usage.
- **Checks through proxies**: Route the checks of selected HTTP and TCP monitors through an HTTP or SOCKS5 proxy (with or without authentication), e.g. a corporate egress proxy, or a SOCKS5 proxy into a private network.
- **Notifications on a per-monitor basis**: Configure different notification channels for each monitor, allowing you to tailor alerts to your specific needs.
- **Status pages**: Create public or private status pages to keep your users or your own team informed about the status of your services.
- **Sleek UI**: Kuvasz has a modern, responsive, and user-friendly interface that makes it easy to manage your monitors.
- **Full-fledged REST API**: Manage your monitors, check their status, and more through a powerful API.
- **Metrics exporters**: Export your metrics to _OpenTelemetry_ and _Prometheus_ for better observability and integration with your existing monitoring stack.
- **Home Assistant integration**: With the official [Home Assistant integration](https://github.com/kuvasz-uptime/ku-hass) you can easily integrate your monitors into your smart home setup, create custom dashboards, and automate actions based on the status of your services.
- **MCP server**: The MCP server allows you to leverage the capabilities of _Kuvasz_ via **AI assistants**, enabling you to query monitor status, view incidents, and create or toggle monitors **through natural language**.
- **Maintenance windows**: Schedule planned downtime so Kuvasz pauses the affected checks and suppresses false alerts — manually, on a recurring cron schedule, or as a one-off event.
- More to come: Take a look at our [**Roadmap**](https://github.com/orgs/kuvasz-uptime/projects/2/views/1)

## 🚀  Kuvasz vs. UptimeRobot

|                                      |    Kuvasz     | UptimeRobot Free | UptimeRobot Solo |
|--------------------------------------|:-------------:|:----------------:|:----------------:|
| Price                                |     Free      |       Free       |    €108/year     |
| Monitoring interval                  | **5 seconds** |    5 minutes     |    60 seconds    |
| Monitors limit                       | **unlimited** |        50        |        10        |
| Location-specific monitoring         |     ✅\*      |        ❌        |        ✅        |
| Translations                         |      ✅       |        ❌        |        ❌        |
| Custom data retention                |      ✅       |     3 months     |    12 months     |
| REST API                             |      ✅       |        ✅        |        ✅        |
| OIDC                                 |      ✅       |        ❌        |        ❌        |
| Prometheus & OpenTelemetry exporters |      ✅       |        ❌        |        ❌        |
| Backups & YAML configuration         |      ✅       |        ❌        |        ❌        |
| Status pages                         |      ✅       |      only 1      |      only 3      |
| Maintenance windows                  |      ✅       |        ❌        |        ✅        |
| **HTTPs monitoring**                 |               |                  |                  |
| Keyword matching                     |      ✅       |        ✅        |        ✅        |
| Header matching                      |      ✅       |        ❌        |        ❌        |
| Slow response alerts                 |      ✅       |        ❌        |        ✅        |
| Custom HTTP methods                  |      ✅       |  ❌ (HEAD only)  |        ✅        |
| Custom status matcher                |      ✅       |        ❌        |        ✅        |
| Custom headers                       |      ✅       |        ❌        |        ✅        |
| Custom request body                  |      ✅       |        ❌        |        ✅        |
| **SSL monitoring**                   |      ✅       |        ❌        |        ✅        |
| **Heartbeat (push) monitoring**      |      ✅       |        ❌        |        ✅        |
| **Ping (ICMP) monitoring**           |      ✅       |        ✅        |        ✅        |
| **TCP monitoring**                   |      ✅       |        ✅        |        ✅        |
| **DNS monitoring**                   |      ✅       |        ❌        |        ✅        |
| **Docker container monitoring**      |      ✅       |        ❌        |        ❌        |
| **Domain expiration monitoring**     |      ❌       |        ❌        |        ✅        |
| **Notifications**                    |               |                  |                  |
| Email                                |      ✅       |        ✅        |        ✅        |
| Discord                              |      ✅       |        ✅        |        ✅        |
| Slack                                |      ✅       |        ❌        |        ✅        |
| Telegram                             |      ✅       |        ❌        |        ✅        |
| MS Teams                             |      ✅       |        ❌        |        ✅        |
| Apprise                              |      ✅       |        ❌        |        ❌        |
| Pushover                             |      ✅       |        ✅        |        ✅        |
| PagerDuty                            |      ✅       |        ❌        |        ❌        |
| Webhook                              |      ✅       |        ❌        |        ❌        |
| SMS / Voice call                     |     ✅\**     |        ❌        |  10 incl./month  |
| Google Chat                          |     ✅\**     |        ✅        |        ✅        |
| Mattermost                           |     ✅\**     |        ❌        |        ✅        |
| Signal                               |     ✅\**     |        ❌        |        ❌        |

✅ Supported | ❌ Not supported

- \* You can deploy _Kuvasz_ to multiple locations and monitor your services from those locations, but it does not support location-specific monitoring out of the box.
- \** via [custom webhooks](https://kuvasz-uptime.dev/management/integrations/#webhooks)

The data of UptimeRobot is from its [pricing page](https://uptimerobot.com/pricing/), checked in January 2027. The price of Solo is for 10 monitors, with yearly billing.

### Where does the name come from?

Kuvasz (pronounce as [ˈkuvɒs]) is an ancient hungarian breed of livestock & guard dog. You can read more about them on [Wikipedia](https://en.wikipedia.org/wiki/Kuvasz).

## 📣  Don't miss out on the latest updates!

First and foremost, if you want to **stay up-to-date with the latest news**, features, and updates about _Kuvasz_, please consider:

- starring the project on [**GitHub**](https://github.com/kuvasz-uptime/kuvasz) and on [**Docker Hub**](https://hub.docker.com/r/kuvaszmonitoring/kuvasz)
- following us on [**X**](https://x.com/KuvaszUptime)
- following us on [**Mastodon**](https://techhub.social/@KuvaszUptime)

## ☕️ Do you like it?

While _Kuvasz_ is free and open-source, it still **requires a lot of time and effort** to maintain and develop. If you like it, please consider supporting the project by **donating** via Ko-fi:

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/L4L31DH59D)

... or by [**sponsoring the project on GitHub**](https://github.com/sponsors/adamkobor/)
