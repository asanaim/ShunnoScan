#!/usr/bin/env bash
# Downloads the two bundled Tesseract models (tessdata_fast, pinned commit) and verifies SHA-256.
# The same commit and hashes are pinned in app/src/main/java/com/shunnoscan/app/core/OcrScript.kt.
set -euo pipefail
COMMIT=87416418657359cb625c412a48b6e1d6d41c29bd
DIR="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/assets/tessdata"
mkdir -p "$DIR"
fetch() {
  local name="$1" sha="$2" out="$DIR/$1"
  if [ -f "$out" ] && echo "$sha  $out" | sha256sum -c --status; then echo "ok   $name"; return; fi
  curl -fsSL --retry 3 -o "$out.tmp" "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$COMMIT/$name"
  echo "$sha  $out.tmp" | sha256sum -c --status || { rm -f "$out.tmp"; echo "checksum mismatch: $name" >&2; exit 1; }
  mv "$out.tmp" "$out"
  echo "got  $name"
}
fetch eng.traineddata 7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2
fetch ben.traineddata 31163084c279aaebd376216f0c3d5c17ad4b5fee8db49dae79c20000b5de5964
