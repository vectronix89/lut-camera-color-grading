# LUT Camera & Color Grading (iOS & Android)

Aplikasi *color grading* berbasis **3D LUT (`.cube`)** dan **preset warna** untuk **foto dan video** (*live camera* & *gallery*) di **iOS** (`iOS 16.0+`, SwiftUI + Metal + AVFoundation) dan **Android** (`minSdk = 29`, Jetpack Compose + OpenGL ES 3.0+ + CameraX + MediaCodec/MediaMuxer).

## Cara Membuka di Xcode & Android Studio

1. **iOS (Xcode 15+ / macOS):**
   - Buka `LutCameraIOS/LutCameraIOS.xcodeproj` (atau buka folder `LutCameraIOS/` sebagai Swift Package / Xcode project).
   - Pilih target `LutCameraIOS`, set *Signing & Capabilities* ke Development Team Anda, lalu tekan **Run (`Cmd + R`)** di simulator atau iPhone fisik (`iOS 16.0+`).
2. **Android (Android Studio Ladybug / Koala+):**
   - Pilih **File -> Open** dan arahkan ke folder `LutCameraAndroid/`.
   - Tunggu Gradle sinkronisasi otomatis, pilih emulator atau perangkat fisik (`Android 10 / API 29+`), lalu tekan **Run (`Shift + F10`)**.

## Dokumentasi Lengkap

- [Arsitektur Sistem (`docs/ARCHITECTURE.md`)](docs/ARCHITECTURE.md)
- [Panduan Setup iOS & Android (`docs/IOS_ANDROID_SETUP.md`)](docs/IOS_ANDROID_SETUP.md)
- [Checklist Pengujian & Rilis v0.1.0 (`docs/RELEASE_CHECKLIST.md`)](docs/RELEASE_CHECKLIST.md)
