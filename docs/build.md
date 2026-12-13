# Build and test Voltstead

The commands below use Bash on Ubuntu. The phone needs only the APK. The dashboard is built on your workstation and ships inside it.

## Tools

- JDK 17 with `java`, `javac` and `keytool`. Use the checked-in Gradle wrapper.
- Node.js 22.13+ or 24 and npm. The lockfile lives in `web/`.
- Git, GNU Make, Python 3.9+ and the [Android SDK command-line tools](https://developer.android.com/studio#command-tools). Set `ANDROID_HOME` to the SDK directory.
- Android SDK platform 35, build tools 35.0.0 and platform tools. If you manage these in Android Studio, select the same versions there.

```bash
git clone https://github.com/Abdulali97/power-monitor.git
cd power-monitor
export ANDROID_HOME="$HOME/Android/Sdk"  # Adjust for your SDK location
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
sdkmanager --licenses
make setup
make build
```

The first build downloads dependencies. `make setup` installs the SDK packages when `sdkmanager` is on PATH, runs `npm ci` and verifies that Gradle starts. If you use Android Studio, run setup first and open the project root. Make sure the IDE can find `npm` and uses JDK 17.

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. [Install it with ADB](ubuntu.md) or transfer it to the phone. For distribution, [build and verify a release](release.md).

## Try it without a phone

After setup, run `make simulate`. Open **https://127.0.0.1:9443**, compare the fingerprint with the one in your terminal and use the viewer code printed there. Only the local computer can connect. Keep that terminal private. Stop the simulator with Ctrl+C before using port 9443 for a tunnel or browser tests.

| Command | What to try |
| --- | --- |
| `SCENARIO=LOW_BATTERY make simulate` | Check the warning bell and battery path |
| `SCENARIO=RESTORATION make simulate` | Look in History for a ten-second outage |
| `REPLAY=1 make simulate` | Alternate between recorded replies every 30 seconds |
| `PM_DEV=1 make simulate` | Pair with a separate developer code and try `fixture QGS` |
| `make web-dev` | With a simulator already running, open the Vite HTTPS URL printed by this second terminal for live reload |

The simulator runs the real JVM monitor and gateway with a test transport. It keeps its development certificate and SQLite history under `build/`. The development key has a known password. Use this setup only on loopback. [How it works](architecture.md)

## Check your changes

```bash
make build test lint
(cd web && npx playwright install --with-deps chromium firefox)
make e2e
python3 scripts/check-apk.py app/build/outputs/apk/debug/app-debug.apk
```

- **Core tests** exercise framing, parsing, scheduling, stale data, access expiry and the TLS gateway. The Android tests use Robolectric with API 34 to exercise the foreground service, migration, import and Compose navigation.
- **Web tests** use Vitest. Playwright pairs Chromium and Firefox with the simulator, changes viewport size, checks live updates, tests both roles and signs out.
- **Reports** appear in `app/build/reports/` and `core/build/reports/`. The browser checks write PNGs in `build/`. Keep `build/simulation.log` private because it includes one-use codes.
- **Screenshots** are reproducible with `make screenshots` after installing Chromium through Playwright. Browse `app/build/reports/screens/` and `build/screens/`. Review the images before copying them into `docs/screenshots/`. The browser tour seeds an isolated in-memory history.

Run [the hardware checklist](hardware.md#phone-checklist) on a real phone before distributing a build. The automated suite cannot exercise the physical USB cable or a vendor’s background restrictions.


## Updating dependencies

The [Gradle version catalog](../gradle/libs.versions.toml) keeps the Android, JVM, serialization and Compose plugins on one Kotlin version. The Room compiler and runtime also share a version. Check compatibility with the Gradle wrapper, Android Gradle plugin, SDK and KSP before updating the group. The current toolchain uses SDK 35 and Gradle 8.11.1. Moving to Compose BOM 2026.12.00 requires SDK 37 and Android Gradle plugin 9.1 or newer. Kotlin 2.5 requires at least Gradle 8.14. Treat these as a coordinated migration and repeat the phone checks before shipping it.

Keep Vite and its React plugin together. Regenerate `web/package-lock.json` with npm and verify a clean `npm ci`. If a peer range conflicts, choose compatible versions. Run the production web build as well as unit tests. The Android server only serves the bundled assets.
