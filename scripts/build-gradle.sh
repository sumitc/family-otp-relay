#!/usr/bin/env bash
# Build, test, sign and verify the Improm APK with Gradle.
# Output: dist/Improm-<versionName>.apk
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

while IFS='=' read -r key value; do
  case "$key" in
    versionName) NAME="$value" ;;
    versionCode) CODE="$value" ;;
  esac
done < "$ROOT/VERSION"
: "${NAME:?VERSION missing versionName}"
: "${CODE:?VERSION missing versionCode}"

mkdir -p dist
./gradlew --console=plain :app:testReleaseUnitTest :app:assembleRelease

APK="app/build/outputs/apk/release/app-release.apk"
[[ -f "$APK" ]] || { echo "Gradle did not produce $APK" >&2; exit 1; }

OUT="dist/Improm-${NAME}.apk"
cp "$APK" "$OUT"
python3 "$ROOT/scripts/verify-apk.py" "$OUT" "$NAME" "$CODE"
echo "APK ready: $OUT (versionName $NAME, versionCode $CODE)"
shasum -a 256 "$OUT"
