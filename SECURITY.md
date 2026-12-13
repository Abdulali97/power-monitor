# Security and privacy

## Report a problem privately

Use GitHub’s **Security → Report a vulnerability** option if it is available on [this repository](https://github.com/Abdulali97/power-monitor/security). If you cannot use that option, open an issue asking [the maintainer](https://github.com/Abdulali97) for a private contact method. Leave the details out of the public issue.

Include the affected version, Android version, connection mode and a minimal reproduction with simulated data when possible. Remove real network addresses, codes, tokens, serial numbers, keys, logs and customer data. Please allow time for a fix before sharing details publicly. Current development targets the latest code on `main`.

## What stays on the phone

Voltstead stores measurements, raw power frames and events in the app’s private Room database. It has no cloud account or analytics service. Android backups are disabled. The database relies on Android’s app sandbox and device security. Use a screen lock. Exported files are outside the app’s protection and may be synced by your chosen file provider.

Sharing starts off. Once enabled, the app remembers the setting and may resume serving on another private Wi-Fi network. Turn it off before moving to a network you do not trust. A private IP address alone cannot establish trust. Never forward the gateway port through your router.

The HTTPS page, assets and API specification can load before pairing. Telemetry needs a bearer token. A viewer can see historical readings across sources, including imported data. Developer sessions require local confirmation and allow additional logged diagnostics, including reconnecting the USB transport. The compiled command list excludes UPS controls.

## If a code or device is lost

1. In **Settings → Local dashboard**, revoke all sessions and turn off sharing. Revoke developer access as well if it was enabled.
2. Verify the displayed certificate fingerprint in person before pairing again. A reinstall or a new Keystore key can change it.
3. Sign out on the CLI with `tools/upsctl logout`. If the phone is unreachable, remove the local session file described in [the API guide](docs/api.md#ubuntu-client). Removing a local file cannot revoke another copy of a token.
4. Review where you saved CSV files, diagnostics and screenshots. Keep release keys separate from the phone’s HTTPS identity and follow the [signing guide](docs/release.md).

The gateway is intended for a network you control. Monitoring can miss events during a power loss or disconnection. Keep the UPS’s own alarms and independent protections in place.
