# IDE Setup Guide — Xcode & Android Studio

## 1. Xcode (`LutCameraIOS`)
- Open `LutCameraIOS/LutCameraIOS.xcodeproj`.
- Deployment target is `iOS 16.0`.
- `Info.plist` includes `NSCameraUsageDescription`, `NSPhotoLibraryAddUsageDescription`, and `NSPhotoLibraryUsageDescription`.
- Bundled LUTs (`eterna_sample_33.cube` and `classic_chrome_33.cube`) are included from `Resources/SampleLuts/`.

## 2. Android Studio (`LutCameraAndroid`)
- Open `LutCameraAndroid/` in Android Studio.
- Configured with `minSdk = 29`, `compileSdk = 35`, `targetSdk = 35`, Java 17, Kotlin `2.0.21`, Compose compiler plugin, and CameraX `1.4.1`.
- Bundled LUTs (`eterna_sample_33.cube` and `classic_chrome_33.cube`) are placed in `app/src/main/res/raw/`.

---

## Ringkasan Bahasa Indonesia

Buka `LutCameraIOS/LutCameraIOS.xcodeproj` di Xcode (`iOS 16.0+`) dan folder `LutCameraAndroid/` di Android Studio (`minSdk = 29`, `compileSdk = 35`, Kotlin `2.0.21`, CameraX `1.4.1`). File LUT sampel tersedia di `Resources/SampleLuts/` (iOS) dan `app/src/main/res/raw/` (Android).
