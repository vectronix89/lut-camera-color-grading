#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

if ! command -v firebase >/dev/null 2>&1; then
  echo "Firebase CLI ('firebase') not found. Install via: npm install -g firebase-tools && firebase login"
  exit 1
fi

IPA_FILE="$(find "$REPO_ROOT/build/ios/ipa" -name "*.ipa" 2>/dev/null | head -n 1 || true)"
APK_FILE="$REPO_ROOT/build/android/LutCameraAndroid-release.apk"

if [ -n "$IPA_FILE" ] && [ -n "${FIREBASE_IOS_APP_ID:-}" ]; then
  echo "Distributing iOS IPA to Firebase App Distribution..."
  firebase appdistribution:distribute "$IPA_FILE"     --app "$FIREBASE_IOS_APP_ID"     --release-notes-file "$REPO_ROOT/RELEASE_NOTES.md"     ${FIREBASE_TEST_GROUPS:+--groups "$FIREBASE_TEST_GROUPS"}
fi

if [ -f "$APK_FILE" ] && [ -n "${FIREBASE_ANDROID_APP_ID:-}" ]; then
  echo "Distributing Android APK to Firebase App Distribution..."
  firebase appdistribution:distribute "$APK_FILE"     --app "$FIREBASE_ANDROID_APP_ID"     --release-notes-file "$REPO_ROOT/RELEASE_NOTES.md"     ${FIREBASE_TEST_GROUPS:+--groups "$FIREBASE_TEST_GROUPS"}
fi
