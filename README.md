# LUT Camera & Color Grading (iOS & Android)

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)
[![CI](https://github.com/vectronix89/lut-camera-color-grading/actions/workflows/ci-lut-validation.yml/badge.svg)](https://github.com/vectronix89/lut-camera-color-grading/actions/workflows/ci-lut-validation.yml)
[![CodeQL](https://github.com/vectronix89/lut-camera-color-grading/actions/workflows/codeql.yml/badge.svg)](https://github.com/vectronix89/lut-camera-color-grading/actions/workflows/codeql.yml)

GPU-first 3D LUT (`.cube`) and color preset camera & grading studio for photos and video (*live camera* & *gallery*) on **iOS** (`iOS 16.0+`, SwiftUI + Metal + AVFoundation) and **Android** (`minSdk = 29`, Jetpack Compose + OpenGL ES 3.0+ + CameraX + MediaCodec/MediaMuxer).

## Features (4-Screen Darkroom Studio)

- **Landing Hub:** 3 studio entry actions (**Live Camera**, **Gambar**, **Video**) with active 3D LUT readout and adaptive portrait/landscape layout.
- **Fullscreen Live Camera:** Edge-to-edge live 3D LUT viewfinder in portrait and landscape with **Photo**, **Video**, **Capture toggle**, and **Gear** drawer (`720p - 8K`, bundled/local `.cube` LUTs, intensity).
- **Photo Grading:** Before/After split monitor, bundled and local `.cube` LUT support, intensity control, and fast 94% JPEG saving to Gallery/Photos.
- **Video Grading:** Before/After split monitor, **Start / Play-Pause / End** transport controls, draggable duration timeline with tabular timecode, `720p - 8K` `.mp4` export, and progress tracking.

## Quick Start

1. **iOS (Xcode 16+ / macOS):** Open `LutCameraIOS/LutCameraIOS.xcodeproj`, select target `LutCameraIOS`, assign your Development Team under *Signing & Capabilities*, and press **Run (`Cmd + R`)** on a simulator or physical iPhone (`iOS 16.0+`).
2. **Android (Android Studio Ladybug+):** Select **File -> Open** and open `LutCameraAndroid/`. Wait for Gradle sync, select an emulator or device (`Android 10 / API 29+`), and press **Run (`Shift + F10`)**.

## Documentation & Release Notes

- [Design System (`DESIGN.md`)](DESIGN.md)
- [Release Notes (`RELEASE_NOTES.md`)](RELEASE_NOTES.md)
- [iOS Project Guide (`LutCameraIOS/README.md`)](LutCameraIOS/README.md)
- [Android Project Guide (`LutCameraAndroid/README.md`)](LutCameraAndroid/README.md)
- [System Architecture (`docs/ARCHITECTURE.md`)](docs/ARCHITECTURE.md)
- [iOS & Android Setup (`docs/IOS_ANDROID_SETUP.md`)](docs/IOS_ANDROID_SETUP.md)
- [Release Checklist (`docs/RELEASE_CHECKLIST.md`)](docs/RELEASE_CHECKLIST.md)
- [IPA, APK & Firebase App Distribution (`docs/FIREBASE_DISTRIBUTION.md`)](docs/FIREBASE_DISTRIBUTION.md)

## Open Source, License & Security

- **License:** Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party attributions (including Solar Icons by 480 Design under CC BY 4.0 via `godwin159/icons-d2`).
- **Security:** See [SECURITY.md](SECURITY.md) for vulnerability reporting and on-device security practices. Automated CodeQL scanning and Dependabot updates are configured in `.github/`.
- **Contributing:** See [CONTRIBUTING.md](CONTRIBUTING.md) and [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).

---

## Ringkasan Bahasa Indonesia

Aplikasi *color grading* berbasis **3D LUT (`.cube`)** real-time untuk kamera, gambar, dan video di **iOS** (`iOS 16.0+`, SwiftUI + Metal + AVFoundation) dan **Android** (`minSdk = 29`, Jetpack Compose + OpenGL ES 3.0+ + CameraX + MediaCodec/MediaMuxer). Proyek ini bersifat *open source* di bawah lisensi **Apache-2.0**. Buka `LutCameraIOS/LutCameraIOS.xcodeproj` di Xcode atau folder `LutCameraAndroid/` di Android Studio untuk menjalankan aplikasi.
