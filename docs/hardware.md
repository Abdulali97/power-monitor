# FARBER PI01 compatibility and validation

## Evidence

The original [50-command capture](../fixtures/discovery.json) contains the discovery run on battery, a final mains snapshot, the recovery check and a separate status check. [Additional examples](../fixtures/extra.json) retain the second battery estimate, the shorter warning string and a rejected reply. The supplied `ups_pi01.py` and `ups_all.py` informed framing, interface claiming, Q1 parsing and identity validation. The `farber_monitor.py` sample structure informed the importer. No external probe, password or Termux server is packaged.

The [Voltronic Power document portal](https://voltronicpower.com/en-US/Support/SearchDocuments) requires sign-in for documents. An authoritative FARBER-specific PI01 manual was unavailable. Field meanings were cross-checked with the [NUT protocol notes](https://networkupstools.org/protocols/voltronic.html), [Megatec notes](https://networkupstools.org/protocols/megatec.html) and [nutdrv_qx driver documentation](https://networkupstools.org/docs/man/nutdrv_qx.html). NUT describes its decoding as unofficial. This project independently implements the parser without including NUT GPL source.

| Group | Information and treatment |
| --- | --- |
| QPI, I, QMD, QVFW, Q5, QID | PI01, WPHVT1K0L, firmware 00678.14, date 2019-11-28. The zero serial is unusable. Redact QID when exporting |
| QMD, F, QRI | 1000 VA at rated PF 0.8 gives an 800 W rating. F gives a distinct 230 V × 4 A ≈ 920 VA legacy estimate |
| QGS | Input and output voltage/frequency, output amps, load, battery bank, temperature and status. Multiply reported output V by A for VA only. Two possible bus readings and the missing extra field stay unverified |
| Q1 | Legacy cross-check and fallback. Online battery voltage may be per cell. A 12-cell bank conversion is labeled estimated. No current or live VA derived from utilization |
| QBV, QBCO | Two physical ASWAR 12 V 18 Ah units in series total 24 V and 432 Wh nominal. Five reported groups have uncertain meaning. Firmware charge and minutes are unreliable. Keep protection thresholds raw |
| QMOD, QWS, QTPR | Mode, warning bitmap and up to four temperatures. Preserve the 58-bit text sample and 64-bit recorded bitmap. A missing probe remains null |
| QFLAG, QLDL, QBYV, QBYF, QHE, QFRE, QV, QVB, QVC | Raw flags, extremes, limits, voltage and calibration replies. Never apply writes. Related commands with identical wire formats cannot be distinguished by shape alone |

These 24 information formats pass capture validation. The remaining 24 NAKs, QBUSN timeout and skipped QFS are excluded from the wire enum. Timeouts do not establish incompatibility. A valid shape does not verify the meaning of every field. See the Device screen for all 50 results.

## Lifecycle and architecture

The monitor uses a single bounded queue. QGS is due every 2 seconds, QMOD and QWS every 5, QBV every 10, QTPR every 15, Q1 every 60 and QFLAG every 300. Settings allow up to ten times the base interval. A latency floor slows polling on slow links. Other configuration is read on startup or refresh. USB requires VID/PID 0665:5161, interface 0, a descriptor-verified interrupt IN endpoint 0x81 and an exclusive forced claim. The worker sends 0x21/0x09/0x0200 with index zero and a zero-padded 8-byte ASCII report ending in CR. Each interrupt read is queued via UsbRequest. Timeout, overflow or malformed data closes the session. Stale reports are drained before repeating the QPI and QMD checks. QGS failure schedules a Q1 fallback after resynchronization.

The connected-device foreground service checks Android USB permission before starting. [Android lists a USB grant as a qualifying prerequisite](https://developer.android.com/develop/background-work/services/fgs/service-types#connected-device). The manifest-only lint check cannot see the grant. Simulation and replay use the declared special-use foreground type on API 34+. Monitoring is user-controlled with sticky restart where Android permits it. HTTPS uses the platform’s maintained JSSE sockets and Android Keystore. Ktor CIO 3.1.3 explicitly rejects HTTPS server connectors. A small bounded HTTP/1.1 handler supports only the routes and static assets required here. The desktop harness uses the same handler. No HTTP fallback, UPnP, mDNS or internet service is needed.

## Phone checklist

- [ ] Install on the Xiaomi 12 Lite, open Simulation, grant notification permission and confirm readings change. Exercise outage, recovery, low battery, malformed replies, timeout and disconnect. Inspect History after stopping and reopening.
- [ ] Start Replay. Confirm the displayed source remains Replay and changes between the recorded battery and mains snapshots.
- [ ] Close all other probes. Enable OTG if needed. Connect the UPS and choose USB. Deny access once, confirm the error and retry. Verify interface, interrupt endpoint, PI01, QMD and firmware in Device and Developer.
- [ ] Compare raw QGS, Q1, QBV, QMOD and QWS with the UPS panel. Confirm missing probes, unreliable zero-load readings and the two separate VA ratings. Avoid drawing conclusions about battery health or live watts.
- [ ] Unplug and reattach the USB data cable. Verify stale status, permission renewal, reconnection and the absence of simulated readings in USB history. Check that no repeated diagnostic request can block due polls.
- [ ] On private Wi-Fi, verify certificate fingerprints, pair two browsers and the CLI, check updates, revoke access, change Wi-Fi, and confirm the URL and sessions change. Verify ADB-only mode from Ubuntu.
- [ ] In Xiaomi battery settings choose unrestricted operation for Power Monitor if appropriate. Lock the screen, check sample gaps and notification delivery after 15 minutes and again after several hours. Try the bounded wake-lock option only if needed. Monitor phone charge while using OTG.
- [ ] Check a naturally occurring battery transition or an approved maintenance window with noncritical loads. Compare outage and restoration times, warning notifications and retained data. Keep a manual recovery plan.
- [ ] Test one same-key APK update with a backup export. Confirm the database remains available. Restart manually after reboot.

## Limits

Physical USB timing, OTG power, the phone’s Keystore TLS handshake, vendor battery policies and actual outages remain unverified in cloud tests. The OS can revoke permission, suspend Wi-Fi, terminate the process or disable OTG. A data gap can obscure an outage or its exact duration. The app reports observed transitions. Input/output excursions outside 230 V ±10% and temperatures from 60 °C are application warnings. They do not modify the UPS.

QGS and fallback Q1 samples persist with raw frames. Other commands retain their latest raw reply and timestamp in the active cache, with redaction on export. Audit and connection events share retention. The web dashboard exports up to 2,000 rows per request. Use the native exporter or paginate for longer runs. All data is local. There is no automatic shutdown, control API, arbitrary shell, automatic boot start or silent updater.
