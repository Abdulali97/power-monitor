# Power Monitor

Use an Android phone as a read-only Wi-Fi gateway for the FARBER WPHVT1K0L online UPS. The app runs offline. It includes a native Compose interface, Room history, a local HTTPS dashboard, a versioned API and a time-limited diagnostic console.

![Power Monitor running against simulated readings](docs/screenshots/desktop.png)

## Start here

1. Download **power-monitor-debug** from a successful [Actions run](https://github.com/Abdulali97/power-monitor/actions/workflows/android.yml) and extract the APK, or build with `make setup && make build`. The target phone runs Android 14. Minimum Android version is 10.
2. Install using the [Ubuntu instructions](docs/ubuntu.md). The first launch starts clearly labeled **Simulation**. Settings also offers **Replay** of the discovery captures. Simulation, Replay, USB and Termux histories are separate.
3. Allow notifications in Settings. Use **Connect USB** for the physical UPS and approve Android’s USB prompt. Only one matching device should be connected. Follow the [hardware checklist](docs/hardware.md#phone-checklist) before relying on readings.
4. To share locally, open **Settings → Local dashboard**, select **Private Wi-Fi** or **ADB only**, and enable HTTPS. Sharing starts off. Scan the URL QR code or enter the displayed address. Verify the certificate before pairing. [Pairing and API guide](docs/api.md) · [OpenAPI](web/public/openapi.json).
5. Use **Stop monitoring** or the notification’s Stop action to end the foreground service. A force stop or reboot requires reopening the app.

## Development

The `app` Android module owns the USB host, foreground service, Room, Keystore, SAF and UI. The `core` JVM library owns PI01 parsing, polling, simulation, API, authorization and TLS serving. The web build is an APK asset directory. No Node, Python or Termux runtime is needed on the phone.

| Target | Purpose |
| --- | --- |
| `make setup` | Install locked web dependencies, SDK packages when sdkmanager is available, and the checked Gradle distribution |
| `make build` | Assemble a signed debug APK including the web build |
| `make test` | Run JUnit, Robolectric including SQLite migration and Compose rendering, and Vitest |
| `make lint` | Run Android lint and TypeScript |
| `make simulate` | Serve the bundled dashboard locally at https://127.0.0.1:9443 |
| `make web-dev` | Local HTTPS live reload with the simulator already running |
| `make e2e` | Start a dedicated simulator and test both Chromium and Firefox on port 9443 |
| `make install`, `make logs`, `make diagnostics` | Use ADB or the paired CLI |
| `make release` | Build with a persistent signing key supplied via the environment |

Try `PM_DEV=1 SCENARIO=RESTORATION make simulate` for a local diagnostic session or `REPLAY=1 make simulate` for recorded battery and mains readings. The test runner prints fresh one-use codes to its local terminal. Leave port 9443 free before starting a separate end-to-end run.

[Android screenshot](docs/screenshots/android.png) · [Mobile browser](docs/screenshots/mobile.png) · [Known limits](docs/hardware.md#limits) · [Development rules](AGENTS.md)

**Validation scope** — The screenshots show simulation. The Android view was rendered with Robolectric at API 34. The physical USB path, Xiaomi power management, Keystore TLS and real Wi-Fi behavior need an on-device check. This version provides no shutdown integration or UPS control.
