# Ubuntu build, install and update

## Build prerequisites

Use a JDK 17 installation with `java`, `javac` and `keytool` on PATH, Node 22.13+ or 24, npm, Python 3, Make and the official Android SDK command-line tools. Set `ANDROID_HOME` to your SDK directory and add `$ANDROID_HOME/cmdline-tools/latest/bin` and `$ANDROID_HOME/platform-tools` to PATH. Review the SDK licenses with `sdkmanager --licenses`. SDK platform 35, build tools 35.0.0 and platform tools are required. ADB from current platform tools supports wireless pairing.

```bash
git clone --branch dev/android-gateway https://github.com/Abdulali97/power-monitor.git
cd power-monitor
make setup
make build test lint
(cd web && npx playwright install --with-deps chromium firefox)
make e2e
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. CI also uploads a debug APK and test reports. The Gradle Wrapper checks the distribution SHA-256. The first build downloads dependencies. Dashboard changes are included automatically when you rebuild.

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

## Keep history across updates

The package is `com.abdulali.powermonitor`. Increase `versionCode` monotonically and use semantic `versionName` values in `app/build.gradle.kts`. `make install` uses `adb install -r`. Android preserves private data for updates with the same package and signing identity. Never uninstall to resolve a key mismatch without first exporting history. Rebuild with the original key. Automatic downgrade and silent installation are unsupported.

**Important for CI** — A new Actions runner generates its own debug key. These APKs are for evaluation. Use one persistent key from the first long-lived installation. A local debug key also needs to be preserved. To set up a persistent release key, run this once on your trusted workstation and store an encrypted backup separately.

```bash
keytool -genkeypair -storetype JKS -keystore /secure/location/power.jks \
  -alias power -keyalg RSA -keysize 3072 -validity 10000
export PM_KEYSTORE=/secure/location/power.jks PM_KEY_ALIAS=power
read -rsp 'Store password ' PM_STORE_PASSWORD && echo
read -rsp 'Key password ' PM_KEY_PASSWORD && echo
export PM_STORE_PASSWORD PM_KEY_PASSWORD
make release
make install APK=app/build/outputs/apk/release/app-release.apk
unset PM_KEY_PASSWORD PM_STORE_PASSWORD PM_KEY_ALIAS PM_KEYSTORE
```

For CI use protected Actions secrets `PM_KEYSTORE_BASE64` (the single-line base64 representation of the JKS), `PM_KEY_ALIAS`, `PM_STORE_PASSWORD` and `PM_KEY_PASSWORD`. Base64 is an encoding. Keep it private. Only a manual run of the reviewed workflow on main uses these secrets, after the PR is merged. Routine branch builds do not receive the key. Never use a production release key to sign an untrusted or debuggable build.

## Data transfer

Use Settings → Transfer history to select a consistent, closed copy of the original Termux `telemetry.sqlite3`. For a running SQLite writer, make a snapshot with SQLite’s `.backup` first. The importer copies up to 256 MiB to private cache, opens it read-only, checks the table and reads `samples(ts REAL PRIMARY KEY, payload TEXT)`. It accepts raw Q1 or the decoded legacy fields. Invalid rows are skipped. The original fractional seconds are retained in `originalTs` and used for idempotency. Imports remain separate from live retention. Select **Termux → All** in History. CSV/JSON exports are for analysis and do not restore Android private data.
