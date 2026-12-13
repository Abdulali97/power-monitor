# Changelog

## 0.2.0 · 2026-12-13

- Power Monitor is now **Voltstead**. The release package ID stays the same. Voltstead Dev uses its own application ID for side-by-side testing.
- Dashboard setup now includes the complete HTTPS address, a copy button, certificate guidance and specific instructions for ADB tunnels. Opening a link from a separate app can load the public pairing page while cross-site API calls stay blocked.
- Clearer source labels, notification settings, stale readings and history filters on Android. Browser sessions now explain expiry, connection problems, export errors and developer-only access.
- History retries a dropped request after two seconds. A longer disconnect falls back to the regular refresh interval.
- Android access deadlines include time spent asleep. A full session list gives the user a recovery path.
- Added an adaptive icon, an illustrated tour, build and release instructions, an architecture walkthrough and verified APK checksums.
- Updated the web toolchain to Vite 8, TypeScript 7 and Vitest 5. Grouped related dependency changes so the React plugin and Vite can upgrade together.

## 0.1.1

- Check the HTTPS listener before displaying the address. Retry with a Keystore EC certificate if the RSA handshake fails.

## 0.1.0

- Initial FARBER WPHVT1K0L support, Android USB monitoring, simulation and replay, local history, HTTPS dashboard, API and read-only diagnostics.
