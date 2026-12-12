# Panduan Setup Proyek — iOS & Android

## 1. iOS (`LutCameraIOS` — Target Minimum `iOS 16.0`)

1. **Deployment Target:** Set `IPHONEOS_DEPLOYMENT_TARGET = 16.0` pada target aplikasi di Xcode.
2. **Info.plist Keys:**
   - `NSCameraUsageDescription`: alasan akses kamera untuk *live LUT preview*.
   - `NSPhotoLibraryAddUsageDescription`: alasan menyimpan foto dan video hasil *grading* ke *Photo Library*.
3. **Bundle Resource `.cube`:**
   - Pastikan `eterna_sample_33.cube` di `LutCameraIOS/Resources/SampleLuts/` tercakup dalam **Target Membership** aplikasi `LutCameraIOS`.

## 2. Android (`LutCameraAndroid` — `minSdk = 29`)

1. **Gradle & SDK:**
   - `minSdk = 29` (Android 10), `compileSdk = 35`, `targetSdk = 35`.
   - Aktifkan `Jetpack Compose` dan dependensi `CameraX`.
2. **AndroidManifest.xml:**
   - `<uses-permission android:name="android.permission.CAMERA" />`
   - `<uses-feature android:glEsVersion="0x00030000" android:required="true" />` untuk memastikan dukungan `OpenGL ES 3.0` (`sampler3D`).
   - `<uses-feature android:name="android.hardware.camera.any" android:required="false" />`.
3. **Resource & Penyimpanan:**
   - File `eterna_sample_33.cube` berada di `app/src/main/res/raw/eterna_sample_33.cube`.
   - Penyimpanan foto dan video hasil *export* memakai `MediaStore` (`IS_PENDING`) tanpa memerlukan `WRITE_EXTERNAL_STORAGE`.

## 3. Bundling & Validasi Aset Lokal

```bash
chmod +x scripts/bundle_assets.sh scripts/prepush_check.sh
./scripts/bundle_assets.sh
./scripts/prepush_check.sh
```
