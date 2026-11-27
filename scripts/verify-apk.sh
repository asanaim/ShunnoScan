#!/usr/bin/env bash
# Prints the package, SDK levels, permissions and signing certificate of an APK.
set -euo pipefail
APK="${1:?usage: scripts/verify-apk.sh path/to/app.apk}"
BT="$(ls -d "${ANDROID_HOME:?set ANDROID_HOME}"/build-tools/* | sort -V | tail -1)"
"$BT/aapt2" dump badging "$APK" | grep -E "^package|sdkVersion|targetSdkVersion|uses-permission"
"$BT/apksigner" verify --print-certs "$APK" || echo "APK is not signed"
ls -l "$APK"
