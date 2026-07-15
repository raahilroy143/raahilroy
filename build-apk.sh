#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
#
# build-apk.sh — build the NativTerm debug APK on your machine.
#
# Requirements:
#   • JDK 17
#   • Android SDK with: platforms;android-34, build-tools;34.0.0, platform-tools
#   • NDK 26.3.11579264  (set ANDROID_NDK_HOME / ANDROID_HOME)
#   • Gradle (or use the wrapper: `gradle wrapper --gradle-version 8.9`)
#
# The script fetches the full Termux bootstrap for every ABI, then assembles
# the debug APK. Result: app/build/outputs/apk/debug/app-debug.apk
set -euo pipefail

cd "$(dirname "$0")"

echo ">> Fetching bootstrap (full Termux userland)…"
./make-bootstrap.sh --fetch

GRADLE_BIN="./gradlew"
if [ ! -x "$GRADLE_BIN" ]; then
    if command -v gradle >/dev/null 2>&1; then GRADLE_BIN="gradle"
    else echo "gradle not found — run: gradle wrapper --gradle-version 8.9"; exit 1; fi
fi

echo ">> Building debug APK…"
"$GRADLE_BIN" assembleDebug

echo
echo "APK ready: app/build/outputs/apk/debug/app-debug.apk"
