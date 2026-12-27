# IPA, APK & Firebase App Distribution Guide — v0.2.0

This guide covers building release **iOS `.ipa`** and **Android `.apk`** artifacts and distributing private builds through **Firebase App Distribution**, either locally on macOS/Linux or remotely from an Android phone via **GitHub Actions** (`.github/workflows/release-firebase.yml`).

## 1. Triggering Cloud Builds from Your Phone (GitHub Actions)
- Separate workflow files so iOS and Android can be released independently:
  - **iOS only:** `.github/workflows/release-ios.yml` — triggers on tag `ios-v*` (e.g., `ios-v0.2.1`), unified tag `v*`, or manual **Actions -> Release iOS (IPA & Firebase) -> Run workflow** (with optional `release_tag` such as `v0.2.1` to attach directly without building Android).
  - **Android only:** `.github/workflows/release-android.yml` — triggers on tag `android-v*` (e.g., `android-v0.2.1`), unified tag `v*`, or manual **Actions -> Release Android (APK & Firebase) -> Run workflow**.
- Configure repository **Settings -> Secrets and variables -> Actions**:
  - `FIREBASE_ANDROID_APP_ID`: Firebase Android App ID
  - `FIREBASE_IOS_APP_ID`: Firebase iOS App ID (default fallback read from `LutCameraIOS/LutCameraIOS/GoogleService-Info.plist`: `1:1072990121363:ios:ee9fd96e1bf56939b64c66`, bundle ID `com.vectronix89.lutcamera`)
  - `FIREBASE_SERVICE_ACCOUNT_JSON`: Service account JSON with Firebase App Distribution Admin role
  - Optional Android release signing: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`
  - Required for signed `.ipa` export: `IOS_P12_BASE64`, `IOS_P12_PASSWORD`, `IOS_PROVISIONING_PROFILE_BASE64` (without Apple signing secrets, the workflow still verifies the iOS build on `macos-latest` with `CODE_SIGNING_ALLOWED=NO`).

## 2. Local CLI Scripts (macOS / Linux)
- **iOS `.ipa`:** `LutCameraIOS/ExportOptions.plist` + `scripts/build_ios_ipa.sh`
- **Android `.apk`:** `scripts/build_android_apk.sh`
- **Firebase CLI upload:** `scripts/distribute_firebase.sh`

---

## Ringkasan Bahasa Indonesia

Karena perangkat MacBook belum tersedia, Anda dapat memicu *build* **`.apk` Android** dan **`.ipa` iOS** serta distribusi privat ke **Firebase App Distribution** langsung dari HP melalui *workflow* **`.github/workflows/release-firebase.yml`** (cukup *push* tag `v0.2.0` dari Termux atau jalankan *workflow_dispatch* di GitHub). Tambahkan *Secrets* Firebase (`FIREBASE_ANDROID_APP_ID`, `FIREBASE_IOS_APP_ID`, `FIREBASE_SERVICE_ACCOUNT_JSON`) dan *signing* Apple (`IOS_P12_BASE64`, `IOS_P12_PASSWORD`, `IOS_PROVISIONING_PROFILE_BASE64`) di pengaturan repositori GitHub.
