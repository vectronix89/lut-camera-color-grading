# LUT Camera & Color Grading (iOS & Android) — v0.2.0

GPU-first 3D LUT (`.cube`) and color preset camera & grading app for photos and video (*live camera* & *gallery*) on **iOS** (`iOS 16.0+`, SwiftUI + Metal + AVFoundation) and **Android** (`minSdk = 29`, Jetpack Compose + OpenGL ES 3.0+ + CameraX + MediaCodec/MediaMuxer).

Aplikasi *color grading* berbasis **3D LUT (`.cube`)** dan **preset warna** untuk foto dan video (*live camera* & *gallery*) di **iOS** (`iOS 16.0+`, SwiftUI + Metal + AVFoundation) dan **Android** (`minSdk = 29`, Jetpack Compose + OpenGL ES 3.0+ + CameraX + MediaCodec/MediaMuxer).

---

## Quick Start / Cara Membuka di IDE

### English
1. **iOS (Xcode 15+ / macOS):** Open `LutCameraIOS/LutCameraIOS.xcodeproj`, select target `LutCameraIOS`, assign your Development Team under *Signing & Capabilities*, and press **Run (`Cmd + R`)** on a simulator or physical iPhone (`iOS 16.0+`).
2. **Android (Android Studio Ladybug / Koala+):** Select **File -> Open** and open `LutCameraAndroid/`. Wait for Gradle sync, select an emulator or device (`Android 10 / API 29+`), and press **Run (`Shift + F10`)**.

### Bahasa Indonesia
1. **iOS (Xcode 15+ / macOS):** Buka `LutCameraIOS/LutCameraIOS.xcodeproj`, pilih target `LutCameraIOS`, atur *Signing & Capabilities* ke Development Team Anda, lalu tekan **Run (`Cmd + R`)** di simulator atau iPhone fisik (`iOS 16.0+`).
2. **Android (Android Studio Ladybug / Koala+):** Pilih **File -> Open** lalu arahkan ke folder `LutCameraAndroid/`. Tunggu sinkronisasi Gradle selesai, pilih emulator atau perangkat fisik (`Android 10 / API 29+`), lalu tekan **Run (`Shift + F10`)**.

---

## Documentation & Release Notes / Dokumentasi & Catatan Rilis

- [Release Notes `v0.2.0` (`RELEASE_NOTES.md`)](RELEASE_NOTES.md)
- [iOS Project Guide (`LutCameraIOS/README.md`)](LutCameraIOS/README.md)
- [Android Project Guide (`LutCameraAndroid/README.md`)](LutCameraAndroid/README.md)
- [System Architecture (`docs/ARCHITECTURE.md`)](docs/ARCHITECTURE.md)
- [iOS & Android Setup (`docs/IOS_ANDROID_SETUP.md`)](docs/IOS_ANDROID_SETUP.md)
- [Release Checklist (`docs/RELEASE_CHECKLIST.md`)](docs/RELEASE_CHECKLIST.md)
