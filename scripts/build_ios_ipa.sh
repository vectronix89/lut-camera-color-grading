#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
IOS_DIR="$REPO_ROOT/LutCameraIOS"
BUILD_DIR="$REPO_ROOT/build/ios"
ARCHIVE_PATH="$BUILD_DIR/LutCameraIOS.xcarchive"
EXPORT_PATH="$BUILD_DIR/ipa"
EXPORT_PLIST="$IOS_DIR/ExportOptions.plist"

mkdir -p "$BUILD_DIR" "$EXPORT_PATH"

xcodebuild   -project "$IOS_DIR/LutCameraIOS.xcodeproj"   -scheme "LutCameraIOS"   -configuration Release   -sdk iphoneos   -archivePath "$ARCHIVE_PATH"   archive

xcodebuild   -exportArchive   -archivePath "$ARCHIVE_PATH"   -exportPath "$EXPORT_PATH"   -exportOptionsPlist "$EXPORT_PLIST"

IPA_FILE="$(find "$EXPORT_PATH" -name "*.ipa" | head -n 1)"
echo "Exported IPA: ${IPA_FILE:-not found}"

if [ -n "${FIREBASE_IOS_APP_ID:-}" ] && [ -n "${IPA_FILE:-}" ] && command -v firebase >/dev/null 2>&1; then
  firebase appdistribution:distribute "$IPA_FILE"     --app "$FIREBASE_IOS_APP_ID"     --release-notes-file "$REPO_ROOT/RELEASE_NOTES.md"     ${FIREBASE_TEST_GROUPS:+--groups "$FIREBASE_TEST_GROUPS"}
fi
