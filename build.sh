#!/usr/bin/env bash
set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

if [ -f "keystore.properties" ] || [ -n "${TOLV_KEYSTORE_PATH:-}" ]; then
    echo "=== Signing: release keystore (keystore.properties / env vars) ==="
else
    echo "=== Signing: debug fallback (no keystore.properties or TOLV_KEYSTORE_PATH set) ==="
fi

echo "=== 1. Building Native Jetpack Compose Release APK with Gradle ==="
./gradlew assembleRelease

echo "=== 2. Copying to bin/tolv.apk ==="
mkdir -p bin
cp app/build/outputs/apk/release/app-release.apk bin/tolv.apk

echo "=== Build Complete: bin/tolv.apk ==="
if [ "$1" == "--install" ] || [ "$1" == "-i" ]; then
    DEVICE=$(adb devices | grep -E '[[:space:]]+device$' | head -n 1 | sed -E 's/[[:space:]]+device$//')
    if [ -n "$DEVICE" ]; then
        echo "=== Installing to ADB Device ($DEVICE) ==="
        adb -s "$DEVICE" install -r bin/tolv.apk
    else
        echo "=== No active ADB device found ==="
    fi
fi
