#!/usr/bin/env bash
# Sign only an already-built release APK. No Gradle, npm or web scripts run here.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to the SDK root}"
: "${PM_KEYSTORE:?Set PM_KEYSTORE to an absolute keystore path}"
: "${PM_KEY_ALIAS:?Set PM_KEY_ALIAS}"
: "${PM_STORE_PASSWORD:?Missing PM_STORE_PASSWORD}"
: "${PM_KEY_PASSWORD:?Missing PM_KEY_PASSWORD}"
tools="$ANDROID_HOME/build-tools/35.0.0"
cd app/build/outputs/apk/release
"$tools/zipalign" -c 4 app-release-unsigned.apk
"$tools/apksigner" sign --ks "$PM_KEYSTORE" --ks-key-alias "$PM_KEY_ALIAS" \
  --ks-pass env:PM_STORE_PASSWORD --key-pass env:PM_KEY_PASSWORD \
  --v4-signing-enabled false --out app-release.apk app-release-unsigned.apk
"$tools/apksigner" verify --verbose --print-certs app-release.apk
sha256sum app-release.apk > app-release.apk.sha256
cat app-release.apk.sha256
