# Contributing to Voltstead

You can work on the dashboard, parser, history and API without owning a UPS. Follow the [build guide](docs/build.md) and try `make simulate` first. The [architecture guide](docs/architecture.md) traces a real capture from the USB cable to the chart.

## Before you start

For a bug report, include the app version, source, steps to reproduce and what you expected to see. For a dashboard issue, add the browser and whether you used private Wi-Fi or ADB. A short report that says “I saw this in Replay but couldn’t reproduce it in Simulation” is especially helpful.

For a new feature or hardware profile, [open an issue](https://github.com/Abdulali97/power-monitor/issues/new/choose) with the problem you want to solve. Check the [roadmap](docs/roadmap.md) for ideas already under discussion. Small fixes and documentation corrections are welcome as pull requests.

Keep pairing codes, tokens, keys, serial numbers, private addresses, databases and logs out of issues and commits. Use Simulation for screenshots. For a security concern, follow the [security policy](SECURITY.md).

## What changes need extra care?

- **USB and protocol.** Only `Monitor.run` owns the transport. Queue diagnostics behind due polls. After a bad frame, timeout or disconnect, close the connection and check identity again. Keep the interface, endpoint, PI01 and WPHVT1K0L checks even when the USB IDs match.
- **Commands.** Adding an entry to [`Command`](core/src/main/kotlin/power/Protocol.kt) can make the worker send it at startup. Every addition needs review, evidence of a read-only operation and tests against sanitized captures. Keep the allowlist in code. Leave `QFS` out until there is a genuine fault capture. Scans, arbitrary command input, UPS control, self-tests, calibration writes, shell access and executable uploads are out of scope.
- **Measurements.** Preserve missing values as null. Keep the legacy 920 VA estimate separate from the 1000 VA rating. Output voltage × current gives VA. Live watts require more than the rated power factor. Treat `QBV` charge and runtime as unreliable and the group count as unverified. See the [hardware notes](docs/hardware.md).
- **Access.** Sharing is opt-in over HTTPS. Keep telemetry authenticated and developer access separately approved, expiring and revocable. The gateway keeps session secrets in memory. Persistent credentials belong in Android Keystore or the CLI’s private session file.

## Testing a change

After setup, run the checks that cover your change. For a full pass, stop any running simulator so port 9443 is free.

```sh
make build test lint
make e2e
```

| If you changed | Include in the pull request |
| --- | --- |
| Parser or worker | A regression test in [CoreTest](core/src/test/kotlin/power/CoreTest.kt) covering the expected result and a failure case |
| API or gateway | Updated [OpenAPI](web/public/openapi.json), [API guide](docs/api.md) and tests for both authorized and denied requests |
| Room schema | The exported [schema](app/schemas), a migration and a [reopen test](app/src/test/kotlin/power/android/AndroidTest.kt) with existing data |
| UI | Screenshots at the affected sizes and a check of loading, empty and stale states. [Playwright](web/e2e) exercises desktop and mobile browser layouts |

Branch from `main` and keep each pull request focused. Tell reviewers what changed, how you tested it and what remains unverified. Distinguish simulation, replay and physical hardware checks. If you have the device, the [phone checklist](docs/hardware.md#phone-checklist) is a good starting point. Leave critical loads alone.
