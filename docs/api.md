# Local gateway and API v1

## Pair safely

1. In the Android app start a source. Open Settings → Local dashboard, choose Private Wi-Fi or ADB only, and enable the gateway. The default port is 9443. The QR code contains the URL only.
2. Open the exact HTTPS address. Android creates a self-signed RSA certificate with a non-exportable Android Keystore key. Browser warnings about self-signing and the IP name are expected. Inspect the presented certificate from the browser’s security panel or certificate viewer. Compare **all** SHA-256 digits to the phone before accepting a site-specific exception or typing any code. If they differ, stop. Do not disable browser certificate checks globally or install a system-wide CA. If the browser cannot show the fingerprint, use the pinned CLI or the paired ADB tunnel.
3. Enter the one-use viewer code displayed on the phone. It rotates after five minutes or successful use. The viewer session lasts up to eight hours. Tokens stay in browser memory. Reloading requires pairing again.
4. For developer commands, use Device → Developer console → Enable for 15 minutes. Confirm the phone’s screen lock and pair with the separate developer code. This session can read telemetry and perform bounded, logged information queries. Revoking developer access invalidates developer tokens. Settings → Revoke all sessions clears both roles. Stopping, changing source or rebinding also invalidates sessions.

Use a private network you control. The gateway uses TLS 1.2 or newer and an exact IP and port Host check. It rejects mismatched Origin and cross-site requests, uses bearer headers, sets no auth cookies, and emits no permissive CORS headers. The HTTP subset accepts one request per connection with at most 8 KiB of header text and a 4 KiB body. Chunked request bodies and multipart uploads are disabled. Twelve concurrent clients and five streams are allowed. Limits include 180 API calls per IP per minute, eight pairing attempts per IP per minute and 24 developer POSTs per minute across the gateway.

## Ubuntu client

Python 3.9+ needs only its standard library. Run `tools/upsctl` directly or install a user-local copy.

```bash
install -Dm755 tools/upsctl "$HOME/.local/bin/upsctl"
upsctl pair https://192.168.1.12:9443 'SHA256_FROM_PHONE'
upsctl status
upsctl battery
upsctl history > readings.json
# Pair again using a developer code for these operations
upsctl query QGS
upsctl query QBV
upsctl snapshot
upsctl logs
upsctl execute fixture QTPR
upsctl export > diagnostics.json
upsctl logout
```

Use the complete hexadecimal fingerprint with or without colons. Enter the code at the hidden prompt. The CLI pins the certificate on every connection before sending secrets. It stores the latest session in `$XDG_CONFIG_HOME/power-monitor/session.json` (default `~/.config/power-monitor/session.json`) with mode 0600. The CLI does not disable system TLS settings. Keep telemetry exports private.

## HTTP contract

[Machine-readable OpenAPI 3.1](../web/public/openapi.json) is also served at `/openapi.json`. Use the browser’s API explorer to inspect JSON. Paths below are relative to `/api/v1`.

| Operation | Behavior |
| --- | --- |
| POST pair | Send JSON `{"code":"…"}` to receive a token, developer flag and expiration |
| POST logout | Send `{}` with the current bearer token |
| GET all, status, device, health | Latest redacted cache, operating mode, reference profile, communication health |
| GET power, battery, temperatures, configuration, alarms, capabilities | Electrical sample, QBV estimates, QTPR sensors, raw settings, active warning labels and discovery results |
| GET history, statistics, outages | Stored points, aggregates and battery/restoration events |
| GET events | Authenticated SSE with a snapshot every two seconds. Reconnect on close. Browser falls back to polling |
| GET logs, diagnostics | Developer-only redacted audit/events and diagnostic bundle |
| POST developer/query | `{"command":"QGS","repeat":2}` |
| POST developer/execute | `{"commands":["usb.stats","fixture QGS","monitor.refresh"]}` or `{"command":"help"}` |
| POST developer/snapshot | `{}` returns the cached state |

Use `Authorization: Bearer <token>` and POST `Content-Type: application/json`. Normal JSON responses contain `source`, `timestamp` and `data`, or `error` on failure. For historical requests, the envelope source identifies the active monitor and the row source identifies the selected history. SSE emits bare snapshots. A diagnostic response contains an array of structured operation results. Check the individual `error` fields even on HTTP 200. At most four operations can run per request. A query can repeat up to three times. Each queued read has a seven-second limit, and a batch has fifteen seconds. A timeout cannot interrupt a USB transfer already in progress.

Times use Unix milliseconds except legacy `originalTs` in seconds. `history?source=USB&since=0&limit=300` returns newest first. For older pages pass the last `ts` as exclusive `before`. Limits are 1–2000. Use `format=csv` for CSV or `series=1` to select the most recent row in each interval in ascending order from `since` to now. `statistics?metric=bankV&source=USB&since=0` aggregates all matching samples. Supported fields are `inputV`, `outputV`, `outputA`, `loadPct`, `bankV`, `temperatureC` and `apparentVA`. Check `stale`, `staleCommands`, timestamps and per-field quality on the full snapshot before interpreting values. A missing value is null.

## Browser reports ERR_EMPTY_RESPONSE

Use **Open dashboard** on the phone first. The server accepts HTTPS only. Entering just an IP and port can make a browser try plain HTTP. Check the certificate fingerprint before entering any code. The phone checks its own HTTPS listener and page before showing Online on phone. If the RSA handshake fails, the next attempt uses an Android Keystore P-256 signing key. Recheck the displayed fingerprint after a key change.

For a previously installed CI build, download the separate **power-monitor-dashboard-check** artifact. It installs as **Power Monitor Check** with independent data and a separate certificate. Leave the original app installed. Disable its gateway or use another port such as 9444 in Check. Test with Simulation first. No USB access is necessary. The regular power-monitor-debug artifact retains the original package name.
