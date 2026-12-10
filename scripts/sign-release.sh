#!/bin/sh
# Signs the release APK so it upgrades installs of BOTH old signing keys:
# key A (1.3, 1.5) and key B (1.4, 1.6+), via APK key rotation (lineage A -> B).
# Keys and lineage live outside the repo in $SPOTUI_SIGNING (default ~/.spotui-signing).
# Usage: ./gradlew :app:assembleRelease && scripts/sign-release.sh
set -e
K="${SPOTUI_SIGNING:-$HOME/.spotui-signing}"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
# Robust versionName extraction: any `versionName = "x"` line, tolerating spaces
# around `=` and single quotes; empty result aborts instead of producing
# "spotui-.apk".
GRADLE_FILE=app/build.gradle.kts
VERSION=$(sed -n 's/.*versionName[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' "$GRADLE_FILE" | head -1)
if [ -z "$VERSION" ]; then
  VERSION=$(sed -n "s/.*versionName[[:space:]]*=[[:space:]]*'\([^']*\)'.*/\1/p" "$GRADLE_FILE" | head -1)
fi
if [ -z "$VERSION" ]; then
  echo "sign-release.sh: could not read versionName from $GRADLE_FILE" >&2
  exit 1
fi
IN=app/build/outputs/apk/release/app-release.apk
OUT="release/spotui-$VERSION.apk"
mkdir -p release
# Expected certificate SHA-256 prefixes (overridable for key rotation).
CERT_A="${SPOTUI_CERT_A_SHA256:-a91b5a4a3bf3}"
CERT_B="${SPOTUI_CERT_B_SHA256:-62857c6ecd83}"
"$BT/apksigner" sign \
  --ks "$K/keyA.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android \
  --next-signer --ks "$K/keyB.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android \
  --lineage "$K/lineage-A-to-B.bin" --rotation-min-sdk-version 28 \
  --out "$OUT" "$IN"
# Android 8 must see key A, Android 9+ key B with the lineage; fail loudly otherwise.
"$BT/apksigner" verify --print-certs --max-sdk-version 27 "$OUT" | grep -q "$CERT_A"
"$BT/apksigner" verify --print-certs --min-sdk-version 28 "$OUT" | grep -q "$CERT_B"
echo "Signed $OUT"
