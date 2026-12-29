# IPA, APK & Firebase App Distribution Guide

This guide covers building release **iOS `.ipa`** and **Android `.apk`** artifacts and distributing private builds through **Firebase App Distribution**, either locally on macOS/Linux or via **GitHub Actions**.

## 1. Triggering Cloud Builds (GitHub Actions)
- Separate workflow files so iOS and Android can be released independently:
  - **iOS only:** `.github/workflows/release-ios.yml` (triggers on tag `ios-v*`, unified tag `v*`, or manual **Actions -> Release iOS (IPA & Firebase) -> Run workflow**).
  - **Android only:** `.github/workflows/release-android.yml` (triggers on tag `android-v*`, unified tag `v*`, or manual **Actions -> Release Android (APK & Firebase) -> Run workflow**).
- Configure repository **Settings -> Secrets and variables -> Actions**:
  - `FIREBASE_ANDROID_APP_ID`: Firebase Android App ID
  - `FIREBASE_IOS_APP_ID`: Firebase iOS App ID
  - `FIREBASE_IOS_PLIST_BASE64`: Optional base64-encoded `GoogleService-Info.plist` decoded into `LutCameraIOS/LutCameraIOS/GoogleService-Info.plist` during iOS release builds (local development uses the gitignored plist copied from `GoogleService-Info.plist.example`)
  - `FIREBASE_SERVICE_ACCOUNT_JSON`: Service account JSON with Firebase App Distribution Admin role
  - Optional Android release signing: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`
  - Required for signed `.ipa` export: `IOS_P12_BASE64`, `IOS_P12_PASSWORD`, `IOS_PROVISIONING_PROFILE_BASE64` (without Apple signing secrets, the workflow still builds an unsigned Release device `.ipa` and simulator `.app.zip` on `macos-15`).

## 2. Local CLI Scripts (macOS / Linux)
- **iOS `.ipa`:** Copy `LutCameraIOS/LutCameraIOS/GoogleService-Info.plist.example` to `GoogleService-Info.plist` (optional), then use `LutCameraIOS/ExportOptions.plist` + `scripts/build_ios_ipa.sh`
- **Android `.apk`:** `scripts/build_android_apk.sh`
- **Firebase CLI upload:** `scripts/distribute_firebase.sh`

---

## Ringkasan Bahasa Indonesia

Workflow rilis dipisah menjadi **`.github/workflows/release-ios.yml`** (tag `ios-v*` / `v*`) dan **`.github/workflows/release-android.yml`** (tag `android-v*` / `v*`). File `GoogleService-Info.plist` tidak disimpan di git demi keamanan open source; untuk build iOS dengan Firebase di CI, tambahkan secret `FIREBASE_IOS_PLIST_BASE64` (`base64 -i LutCameraIOS/LutCameraIOS/GoogleService-Info.plist | pbcopy`), sedangkan untuk build lokal cukup simpan file plist di `LutCameraIOS/LutCameraIOS/GoogleService-Info.plist` (otomatis ter-ignore oleh git).
