# How Voltstead gets a reading

Open the dashboard in three browsers and the UPS still sees one poller. The phone runs the monitor, stores history and serves the dashboard. Both the Android UI and the web API read the monitor’s latest snapshot.

```mermaid
flowchart TD
    UPS[FARBER UPS] <--> USB[Android USB host]
    USB <-->|Transport| M[Monitor.run]
    Sim[Simulation or Replay] <-->|Transport| M
    Service[Android foreground service] -->|starts| M
    M --> S[Latest snapshot]
    M -->|samples and events| R[(Room / SQLite)]
    S --> UI[Compose UI]
    R --> UI
    R --> API[HTTPS gateway and API]
    S --> API
    API --> Browser[Web dashboard]
    API --> CLI[upsctl]
```

There are two Gradle modules. [`app`][app] depends on [`core`][core]. Hosts implement [`Transport`][transport] to exchange one command and reply at a time, and [`History`][history] to store and retrieve data. The [React and TypeScript dashboard][web] builds with Vite. [Gradle][gradle] bundles its static files in the APK so the phone can serve them offline.

## Follow one sample

The [battery capture][capture] has **229.9 V** at the output and **0.7 A** of current. Here’s how those numbers reach the screen.

1. [`MonitorService`][service] starts one session for the selected source. A mutex keeps a replacement session from opening the device while the old worker is closing it. Android checks the USB grant before starting the connected-device foreground service.
2. [`Usb`][usb] claims interface 0, checks interrupt IN endpoint `0x81` and drains old reports. [`Monitor.run`][monitor] checks the protocol with `QPI` and model with `QMD` before scheduling telemetry. Several devices share the same USB IDs.
3. When `QGS` is due, `Command.frame()` produces an eight-byte report. [`Framer`][protocol] assembles incoming packets up to the carriage return. In the same file, `parse()` validates the fields and returns a timestamped `Reading`. Multiplying the two reported values gives **160.93 VA** of apparent power. The parser labels that field as derived. If either input is missing, the result is unavailable.
4. `Monitor.publish()` builds a [`Point`][history], updates the [`Snapshot`][state] and writes the sample through [`RoomHistory`][storage]. A battery transition creates an event. When mains returns, the event can include the observed duration. A gap in monitoring makes the exact transition time uncertain.
5. [Compose][compose] reads `monitor.snapshot()` directly. [`Api`][api] sends redacted snapshots to paired clients. The [browser][client] reads server-sent events from `/api/v1/events` and falls back to polling `/api/v1/all` if streaming fails.

To trace a different value, try `SCENARIO=RESTORATION make simulate`. Open `https://127.0.0.1:9443`, compare the certificate fingerprint with the terminal output and enter the viewer code. The simulator starts on battery and restores mains after ten seconds. If you miss the transition, look in History. Compare the two event timestamps with the status bits in [`Simulator.exchange()`][transport].

## When something goes wrong

**Slow or missing replies.** Due polls take priority over startup reads and queued diagnostics. [`Intervals`][state] adjusts the cadence for slow replies. On a timeout, invalid frame or disconnect, the worker marks cached data stale, closes the transport and backs off before checking identity again. After a failed `QGS`, the worker tries a legacy `Q1` reading after identification. The routine `Q1` cross-check does not replace a good `QGS` sample.

**A fresh page with old values.** The power sample, battery estimate and warning bitmap update at different intervals. Check `stale`, `staleCommands` and each reading’s timestamp. A working browser connection only tells you the gateway is reachable.

**Storage problems.** A write failure sets `health.storageError`. Live readings can continue even when history has gaps. Reads are scoped to USB, Simulation, Replay or Termux. The importer opens a temporary copy read-only and retains the original timestamp in seconds to deduplicate repeat imports. Retention prunes older live samples and events, leaving imported samples intact.

## Sharing and diagnostics

[Android networking][network] provides a private Wi-Fi or loopback address and a Keystore-backed TLS identity. Sharing starts off. Once enabled, the service [checks its own HTTPS page][probe] before displaying the URL. That test runs on the phone, so a router can still block access from another device.

[`Gateway`][gateway] handles TLS, request bounds, origin checks and static assets. [`Access`][access] holds one-use codes and sessions in memory. Viewer access lasts up to eight hours. Developer access requires confirmation on the phone and expires 15 minutes after activation, even if the browser pairs later. See [pairing and the API contract](api.md).

Try `fixture QGS` in the [console][console] to parse a recorded reply without touching the transport. `ups.query QGS` queues a read on the active source. The worker checks authorization again before running it. A successful live query follows the usual publish path and can add a sample to history.

## Running without Android

The [desktop simulator][desktop] runs the worker and gateway in a JVM process. It uses generated or replayed replies, a test SQLite adapter and a development certificate on loopback. It has no physical USB driver.

A [future Linux host](roadmap.md) could reuse the parser, monitor, API and dashboard. Start with a bounded `Transport` and test disconnects and re-identification. A deployable service would also need durable storage with migrations, restricted USB permissions, a protected TLS key and a local way for the owner to approve and revoke access. Keep the simulator’s test credentials and developer shortcut out of that service.

[app]: ../app/src/main/kotlin/power/android
[core]: ../core/src/main/kotlin/power
[web]: ../web/src
[gradle]: ../app/build.gradle.kts
[transport]: ../core/src/main/kotlin/power/Transport.kt
[history]: ../core/src/main/kotlin/power/History.kt
[capture]: ../fixtures/discovery.json
[service]: ../app/src/main/kotlin/power/android/Service.kt
[usb]: ../app/src/main/kotlin/power/android/Usb.kt
[monitor]: ../core/src/main/kotlin/power/Monitor.kt
[protocol]: ../core/src/main/kotlin/power/Protocol.kt
[state]: ../core/src/main/kotlin/power/State.kt
[storage]: ../app/src/main/kotlin/power/android/Storage.kt
[compose]: ../app/src/main/kotlin/power/android/MainActivity.kt
[api]: ../core/src/main/kotlin/power/Api.kt
[client]: ../web/src/api.ts
[network]: ../app/src/main/kotlin/power/android/Network.kt
[probe]: ../core/src/main/kotlin/power/Probe.kt
[gateway]: ../core/src/main/kotlin/power/Gateway.kt
[access]: ../core/src/main/kotlin/power/Access.kt
[console]: ../core/src/main/kotlin/power/Console.kt
[desktop]: ../core/src/test/kotlin/power/Simulate.kt
