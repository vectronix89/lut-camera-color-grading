# LUT Camera & Color Grading (iOS & Android)

Aplikasi *color grading* berbasis **3D LUT (`.cube`)** dan **preset warna** untuk **foto dan video** (baik *live camera* maupun *gallery*) di **iOS** (`iOS 16.0+`, SwiftUI + Metal + AVFoundation) dan **Android** (`minSdk = 29`, Jetpack Compose + OpenGL ES 3.0+ + CameraX + MediaCodec/MediaMuxer).

## Dokumentasi Lengkap

- [Arsitektur Sistem (`docs/ARCHITECTURE.md`)](docs/ARCHITECTURE.md)
- [Panduan Setup iOS & Android (`docs/IOS_ANDROID_SETUP.md`)](docs/IOS_ANDROID_SETUP.md)
- [Checklist Pengujian & Rilis v0.1.0 (`docs/RELEASE_CHECKLIST.md`)](docs/RELEASE_CHECKLIST.md)

## Menjalankan Validasi & Bundling Lokal

```bash
chmod +x scripts/bundle_assets.sh scripts/prepush_check.sh
./scripts/bundle_assets.sh
python3 scripts/validate_luts.py
```
