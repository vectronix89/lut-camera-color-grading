#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_DIR="$REPO_ROOT/LutCameraAndroid"
OUT_DIR="$REPO_ROOT/build/android"

mkdir -p "$OUT_DIR"

cd "$ANDROID_DIR"
gradle assembleRelease

APK_FILE="$(find "$ANDROID_DIR/app/build/outputs/apk/release" -name "*.apk" | head -n 1)"
if [ -n "${APK_FILE:-}" ]; then
  cp "$APK_FILE" "$OUT_DIR/LutCameraAndroid-release.apk"
  echo "Exported APK: $OUT_DIR/LutCameraAndroid-release.apk"
fi

if [ -n "${FIREBASE_ANDROID_APP_ID:-}" ] && [ -f "$OUT_DIR/LutCameraAndroid-release.apk" ] && command -v firebase >/dev/null 2>&1; then
  firebase appdistribution:distribute "$OUT_DIR/LutCameraAndroid-release.apk"     --app "$FIREBASE_ANDROID_APP_ID"     --release-notes-file "$REPO_ROOT/RELEASE_NOTES.md"     ${FIREBASE_TEST_GROUPS:+--groups "$FIREBASE_TEST_GROUPS"}
fi
