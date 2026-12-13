# Make a signed Android release

The most important part of releasing Voltstead is keeping the signing identity. Android checks it on every update. If you lose the key, users may have to remove the app and lose local history to install a replacement.

| Build | Android application ID | Intended use |
| --- | --- | --- |
| Voltstead Dev | `com.abdulali.powermonitor.debug` | Test installs. Separate storage, permissions and certificate. |
| Voltstead | `com.abdulali.powermonitor` | Long-lived installation signed with your persistent key. |

## Verify a downloaded APK

Download the APK and checksum from [GitHub Releases](https://github.com/Abdulali97/power-monitor/releases). Keep both in the same directory. On a workstation with Android build tools, run the following commands, adjusting the version for your file.

```bash
sha256sum -c Voltstead-0.2.0.apk.sha256
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose --print-certs Voltstead-0.2.0.apk
```

The official Android signing certificate for 0.2.0 has the following SHA-256 fingerprint.

```text
CF:AA:0C:80:07:5B:CC:38:16:D8:62:B7:7F:F4:22:DE:21:0C:D3:8C:11:A2:2A:8E:A3:91:BF:F4:82:B8:01:C5
```

When comparing with `apksigner`, ignore case and colons. A checksum catches a damaged download. A trusted certificate fingerprint lets you check who signed it. Self-built apps have a different signer.

## Prepare a build

1. Start from a reviewed revision of `main`. Follow [the build guide](build.md) and run `make build test lint`, `make e2e` and `./gradlew :app:lintRelease`.
2. When cutting a new version, increase `versionCode` and set `versionName` in [app/build.gradle.kts](../app/build.gradle.kts). Keep the web package version, lockfile and [changelog](../CHANGELOG.md) in sync. The HTTP API has its own version.
3. Reuse the existing release key for updates. For a **first release only**, generate a key outside the checkout. Keep a separate encrypted backup of the keystore, alias and passwords.

```bash
umask 077
mkdir -p "$HOME/.keys"
keytool -genkeypair -storetype JKS -keystore "$HOME/.keys/voltstead.jks" \
  -alias voltstead -keyalg RSA -keysize 3072 -validity 10000
```

## Sign locally

Use a trusted machine. The subshell below keeps the exported variables out of the parent shell. Enter the same password twice if you chose to reuse the store password for the key.

```bash
(
  set -e
  export PM_KEYSTORE="$HOME/.keys/voltstead.jks" PM_KEY_ALIAS=voltstead
  read -rsp 'Keystore password ' PM_STORE_PASSWORD && echo
  read -rsp 'Key password ' PM_KEY_PASSWORD && echo
  export PM_STORE_PASSWORD PM_KEY_PASSWORD
  make release
)
cd app/build/outputs/apk/release
sha256sum -c app-release.apk.sha256
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose --print-certs app-release.apk
```

`make release` assembles an unsigned APK without passing signing variables to Gradle. [The signing script](../scripts/sign-apk.sh) checks ZIP alignment, signs with Android’s `apksigner`, verifies the result and writes a SHA-256 checksum. Compare the signing certificate’s SHA-256 digest with your trusted previous release. This signing certificate is separate from the HTTPS certificate the phone creates for the dashboard.

## Sign through GitHub Actions

Local signing keeps the private key on your workstation. If you choose CI signing, restrict who can edit or dispatch workflows and protect `main`. Only use a repository whose workflows and maintainers you trust with the key.

1. In **Settings → Secrets and variables → Actions**, configure `PM_KEYSTORE_BASE64`, `PM_KEY_ALIAS`, `PM_STORE_PASSWORD` and `PM_KEY_PASSWORD`. Use a single-line base64 encoding of the JKS for the first value. Base64 is reversible. Keep it out of issues, logs and commits.
2. Under **Actions → Voltstead CI → Run workflow**, select **main** and check **Build a signed release APK from main**. Pushes and pull requests use the debug path. Only the manual signing step gets the secrets.
3. Download `voltstead-release`. Verify both the checksum and signer as above. A successful job creates an artifact. Publishing a GitHub Release is a separate decision.

## Updating an installed phone

Export important history first. From the repository root, use `make install APK=app/build/outputs/apk/release/app-release.apk`. Android keeps private data when the package, signing identity and version are compatible. Confirm your history, source, USB permissions and dashboard connection after updating.

**Coming from Power Monitor 0.1.x?** The release package ID is unchanged. A previous debug installation may use a different key. A fresh Actions runner also creates a new debug key. If Android reports a signature conflict, keep the original installation while you export history and locate the original key. **Voltstead Dev** installs alongside the old package. Stop the older monitor before claiming the USB device or the same HTTPS port. CSV and JSON are analysis exports. They cannot restore the entire app database.

## Before publishing

- [ ] Check the [device checklist](hardware.md#phone-checklist), including a same-key upgrade, USB reconnect, screen-off monitoring and Wi-Fi pairing. Record the phone and UPS firmware tested.
- [ ] Confirm release signing, package ID and version. Verify the bundled dashboard with `python3 scripts/check-apk.py app/build/outputs/apk/release/app-release.apk`.
- [ ] Tag the tested commit as `vX.Y.Z`. Name the file `Voltstead-X.Y.Z.apk` and regenerate the checksum with the published name. Include both files, the signer fingerprint, update notes and known limitations with the GitHub Release.
- [ ] Keep debug and unsigned APKs, keystores, simulator logs and private telemetry out of the release.
