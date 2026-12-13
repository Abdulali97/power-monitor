<p align="center">
  <img src="web/public/icon.svg" width="84" alt="">
</p>

<h1 align="center">Voltstead</h1>
<p align="center"><strong>See what your UPS did while you were away.</strong></p>
<p align="center">
  <a href="https://github.com/Abdulali97/power-monitor/actions/workflows/android.yml"><img src="https://github.com/Abdulali97/power-monitor/actions/workflows/android.yml/badge.svg?branch=main" alt="Android and browser tests"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-67e6a4" alt="MIT license"></a>
  <img src="https://img.shields.io/badge/Android-10%2B-67e6a4" alt="Android 10 or newer">
</p>

Voltstead turns an Android phone into a **read-only monitor for the FARBER WPHVT1K0L online UPS**. Plug the UPS into the phone over USB OTG. The phone records voltage, load, battery readings and power cuts. You can check them on the phone or open a private HTTPS dashboard from another device.

Built for the home office, a small server rack, or anyone who has come back to a beeping UPS and wondered when the power went out. Everything runs locally. There’s no account, subscription or cloud service.

<p align="center">
  <a href="https://github.com/Abdulali97/power-monitor/releases/latest"><strong>Download the APK</strong></a> ·
  <a href="docs/getting-started.md"><strong>Set up your phone</strong></a> ·
  <a href="docs/tour.md"><strong>See all screens</strong></a> ·
  <a href="docs/build.md"><strong>Build the APK</strong></a> ·
  <a href="docs/architecture.md"><strong>Explore the code</strong></a>
</p>

[![Voltstead desktop dashboard showing simulated grid input, UPS output, load, battery voltage and recent history](docs/screenshots/desktop-overview.png)](docs/tour.md)

## Will it work with my setup?

The first supported profile comes from a **FARBER 1 kVA / 800 W** unit speaking **Voltronic PI01**. Check the model on your UPS before buying an adapter. Several different UPS models share these USB identifiers.

| Part | Reference hardware and identifiers |
| --- | --- |
| UPS | FARBER **WPHVT1K0L** online UPS, 1000 VA, rated power factor 0.8, 230 V / 50 Hz |
| USB | `0665:5161` (VID `0x0665`, PID `0x5161`), interface 0, interrupt IN `0x81` |
| Firmware | `00678.14`, reported build date 2019-11-28, protocol `PI01` |
| Serial query | `QID` returned `0000000000000000000`. This is a placeholder. Use the model and firmware to find a match. |
| Battery bank | Two ASWAR 12 V 18 Ah batteries in series, 24 V, 432 Wh nominal on the reference unit |
| Phone | Android 10 or newer with USB host support and an OTG data cable. The reference setup uses a Xiaomi 12 Lite running Android 14. |
| Dashboard | A current desktop or mobile browser on the same trusted network. Chromium and Firefox are covered by automated tests. |

**Other UPS models** need their own validation. Voltstead checks the protocol and model before polling. If you have a related unit, [request a hardware profile](https://github.com/Abdulali97/power-monitor/issues/new/choose) with the model, firmware and USB IDs. Keep your individual serial number private.

**No Android phone?** You can [try the dashboard on a computer](docs/build.md#try-it-without-a-phone) with simulated data or recorded replies. Direct USB monitoring on a Linux PC, Raspberry Pi or NAS is a [proposed next step](docs/roadmap.md).

## Try it in five minutes

1. **Install.** Open the [latest release](https://github.com/Abdulali97/power-monitor/releases/latest), download the signed Voltstead APK under **Assets** and open it on Android. If you previously installed Power Monitor, [check the update notes](docs/release.md#updating-an-installed-phone) before changing anything.
2. **Watch a power cut without unplugging anything.** With the UPS disconnected, open **Settings → Simulation → Restoration**. Watch the overview switch from battery to mains after ten seconds, then open History.
3. **Connect the UPS.** Plug the USB data cable into the phone, tap **Connect USB** and approve Android’s prompt. Look for **USB** at the top. Enable notifications for outage alerts.
4. **Open on a computer.** Choose **Settings → Local dashboard → Private Wi-Fi**, then enable the HTTPS gateway. Use **Copy HTTPS address** or scan the QR code. Keep **`https://` and the port**. Compare the certificate fingerprint with the phone before entering the one-use code.

[First connection and troubleshooting](docs/getting-started.md) · [Ubuntu and ADB](docs/ubuntu.md) · [Hardware checklist](docs/hardware.md#phone-checklist)

## What you can see

<p align="center">
  <a href="docs/screenshots/android-overview.png"><img width="30%" src="docs/screenshots/android-overview.png" alt="Android overview on mains"></a>
  <a href="docs/screenshots/android-outage.png"><img width="30%" src="docs/screenshots/android-outage.png" alt="Android low battery warning in light mode"></a>
  <a href="docs/screenshots/android-history.png"><img width="30%" src="docs/screenshots/android-history.png" alt="Android history chart and outage events"></a>
</p>

All screenshots use simulated data. [Browse the full Android, desktop and mobile browser tour →](docs/tour.md)

- **Live power flow.** Follow the path from the grid or battery to your load. Check input and output voltage, current, frequency, temperature and apparent power.
- **Outage history.** See when the UPS switched to battery and when mains returned. Compare time ranges, review warnings and export CSV or JSON.
- **Battery trends.** Track bank voltage through an outage and recovery. Treat firmware charge and runtime as rough estimates. This model can report implausible values.
- **Private access.** Share only when needed over Wi-Fi or an ADB tunnel. Revoke access from the phone. The dashboard’s charts, icons and fonts are in the APK.
- **Diagnostics and integrations.** Inspect parsed readings, query the [local API](docs/api.md), or use [`upsctl`](tools/upsctl). A separate 15-minute developer session unlocks a limited set of logged diagnostics.
- **Separate data sources.** Try 14 simulation scenarios, replay real captures or import an older Termux database. Each source keeps its own history.

Voltstead observes the UPS. It cannot turn it off, change its settings or shut down your servers. Check for stale readings and gaps before drawing conclusions about an outage. [Measurement limits and protocol evidence](docs/hardware.md)

## How it fits together

A Kotlin worker talks to one UPS. The Android app uses Jetpack Compose, a foreground service and Room over SQLite. A small HTTPS server delivers the React, TypeScript and ECharts dashboard and streams snapshots to paired browsers. Opening another tab doesn’t create another USB poller.

| I want to… | Start here |
| --- | --- |
| Run the simulator, change the UI or build from source | [Build and test](docs/build.md) |
| Follow a reading from the USB cable to a chart | [Architecture and data flow](docs/architecture.md) |
| Read data from a script | [Pairing and API guide](docs/api.md) · [OpenAPI 3.1](web/public/openapi.json) |
| Make a signed APK and update without losing history | [Release guide](docs/release.md) |
| Suggest a feature, report a bug or add hardware | [Roadmap](docs/roadmap.md) · [Contributing](CONTRIBUTING.md) · [Issues](https://github.com/Abdulali97/power-monitor/issues/new/choose) |
| Report a security concern | [Security and privacy](SECURITY.md) |

[MIT license](LICENSE) · [Changelog](CHANGELOG.md) · Independent project with no manufacturer affiliation.
