# Install on Android from Ubuntu

Start with a [local build](build.md) or an extracted [Actions artifact](https://github.com/Abdulali97/power-monitor/actions/workflows/android.yml). Install the Android SDK platform tools for ADB. Android 11 and newer support wireless pairing. With Android 10, enable USB debugging, connect a data cable, confirm the computer on the phone and start at `adb devices -l`.

## Pair once, reconnect as needed

Enable developer options on the phone by repeatedly tapping the OS version in About phone. Under Additional settings → Developer options, enable **Wireless debugging**. Put the phone and Ubuntu computer on the same private Wi-Fi. Tap **Pair device with pairing code**. Use the address and **pairing port** from that dialog, then the separate **connection port** from the main Wireless debugging page.

```bash
make pair PHONE=192.168.1.12:37123
# Enter the code interactively, then use the connection port
make connect PHONE=192.168.1.12:40281
adb devices -l
make install
# For an extracted Actions artifact instead
make install APK=/path/to/app-debug.apk
make logs
```

Replace both example ports and the address. Use `ANDROID_SERIAL` for multiple devices. Xiaomi may ask you to allow installation or debugging. Confirm prompts directly on the phone. If the connection drops, check the new Wi-Fi address and port and run `make connect` again. Pair again only if Android forgot the workstation. Disable debugging when finished. [Android wireless debugging guide](https://developer.android.com/tools/adb#wireless-11).

**ADB only** binds the gateway to the phone’s loopback. Set the app port to 9443 and use `make forward`, then open `https://127.0.0.1:9443` on Ubuntu. Recheck the phone’s certificate fingerprint and pair normally. Stop the desktop simulator first. Use `adb forward --remove tcp:9443` to remove the forward. The private Wi-Fi option binds the displayed Wi-Fi IP directly and works without ADB.

Use `make logs` with Voltstead Dev or `make logs PACKAGE=com.abdulali.powermonitor` for a release. For a non-default port use `make forward PORT=9444` and open the matching HTTPS URL. The [release guide](release.md) explains Android signing keys and how to keep history across updates.

## Data transfer

Use Settings → Transfer history to select a consistent, closed copy of the original Termux `telemetry.sqlite3`. For a running SQLite writer, make a snapshot with SQLite’s `.backup` first. The importer copies up to 256 MiB to private cache, opens it read-only, checks the table and reads `samples(ts REAL PRIMARY KEY, payload TEXT)`. It accepts raw Q1 or the decoded legacy fields. Invalid rows are skipped. The original fractional seconds are retained in `originalTs` and used for idempotency. Imports remain separate from live retention. Select **Termux → All** in History. CSV/JSON exports are for analysis and do not restore Android private data.
