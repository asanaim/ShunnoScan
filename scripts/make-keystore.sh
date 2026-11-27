#!/usr/bin/env bash
# Creates a release signing key outside the repository. Keep the file and passwords private and
# backed up: an Android app can only be updated with the key it was first signed with.
set -euo pipefail
OUT="${1:-$HOME/.android-keys/shunno-scan-release.jks}"
mkdir -p "$(dirname "$OUT")"
if [ -e "$OUT" ]; then echo "Refusing to overwrite $OUT" >&2; exit 1; fi
keytool -genkeypair -v -keystore "$OUT" -alias shunnoscan -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Sayed Naim, O=Shunno Scan, C=BD"
echo "Created $OUT. Next: copy keystore.properties.example to keystore.properties and fill it in."
