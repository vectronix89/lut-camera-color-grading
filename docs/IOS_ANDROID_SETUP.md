# Panduan Setup Proyek — Xcode & Android Studio

## 1. Xcode (`LutCameraIOS`)
- Buka `LutCameraIOS/LutCameraIOS.xcodeproj`.
- `IPHONEOS_DEPLOYMENT_TARGET = 16.0`.
- `Info.plist` sudah memuat `NSCameraUsageDescription` dan `NSPhotoLibraryAddUsageDescription`.
- Resource `eterna_sample_33.cube` otomatis ikut ter-bundle dari `Resources/SampleLuts/`.

## 2. Android Studio (`LutCameraAndroid`)
- Buka folder `LutCameraAndroid/` di Android Studio.
- `minSdk = 29`, `compileSdk = 35`, `targetSdk = 35`, Java 17, Kotlin 2.0.21 + Compose Compiler plugin.
- Resource `eterna_sample_33.cube` tersedia di `app/src/main/res/raw/eterna_sample_33.cube`.
