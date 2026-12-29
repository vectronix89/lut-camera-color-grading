# Release Notes (v0.2.2)

- **iOS Darkroom / Cinema UI Redesign (`LutCameraIOS`):**
  - 4-screen darkroom studio navigation: Landing Hub (3 icon actions: Live Camera, Gambar, Video), fullscreen portrait & landscape Live Camera with Photo/Video/Capture/Gear controls and floating configuration drawer, Photo Grading, and Video Grading with transport controls and draggable duration timeline.
  - Integrated `godwin159/icons-d2` (`SolarIcons`) vector icons with reduced-motion-safe micro-animations across all screens.
  - Verified WCAG AA darkroom color system documented in `DESIGN.md`.
- **iOS Save & Export Performance Optimizations:**
  - Replaced 2-pass CoreImage video frame export/recording with a 1-pass zero-copy Metal GPU pipeline (3D LUT grading + EXIF rotation + scaling directly from source `CVPixelBuffer` to destination `CVPixelBuffer`), disabled B-frame reordering, and switched PhotoKit video saving to instant `shouldMoveFile`.
  - Switched photo saving to background 94% JPEG compression via `PHAssetCreationRequest.addResource` and direct `CVPixelBuffer` Metal grading for Live Camera snapshots, plus source texture caching in `MetalLutEngine`.
- **iOS Firebase & Commercial `.cube` Fixes:**
  - Connected `FirebaseCore` + `GoogleService-Info.plist` (`com.vectronix89.lutcamera`), switched 3D LUT textures to `.rgba16Float` with direct `CGContext`/BGRA8 I/O, and added Windows-1252/UTF-16/metadata support for commercial `.cube` files.
- **CI / Release Pipelines:** Split release workflows into independent `release-ios.yml` (`ios-v*`, `v*`) and `release-android.yml` (`android-v*`, `v*`) targeting `macos-15`.

---

## Catatan Rilis (Bahasa Indonesia)

- **Redesign UI Darkroom / Cinema iOS (`LutCameraIOS`):**
  - Arsitektur 4 halaman: Beranda (3 tombol ikon: Live Camera, Gambar, Video), Live Camera fullscreen portrait & landscape dengan 4 tombol (Foto, Video, Capture toggle, dan Gear untuk show/hide menu konfigurasi `720p - 8K` + LUT), Grading Gambar, serta Grading Video dengan kontrol Awal/Putar-Jeda/Akhir dan timeline yang bisa digeser sesuai durasi.
  - Menggunakan ikon `godwin159/icons-d2` (`SolarIcons`) beserta animasi mikro terarah (gear turn, camera flip spin, download nudge) yang menghormati Reduce Motion.
  - Sistem warna darkroom terverifikasi kontras WCAG AA terdokumentasi di `DESIGN.md`.
- **Optimasi Kecepatan Simpan & Ekspor iOS:**
  - Ekspor & rekam video beralih ke 1-pass zero-copy Metal GPU (grading 3D LUT + rotasi EXIF + scaling langsung ke `destPixelBuffer` tanpa CoreImage), menonaktifkan B-frame reordering, dan simpan video Photos memakai `shouldMoveFile` tanpa copy ulang.
  - Simpan foto memakai kompresi JPEG 94% di background thread lewat `PHAssetCreationRequest.addResource`, capture Live Camera langsung dari `CVPixelBuffer`, dan cache tekstur sumber pada `MetalLutEngine`.
- **Firebase iOS & Kompatibilitas `.cube` Komersial:**
  - Integrasi `FirebaseCore` + `GoogleService-Info.plist` (`com.vectronix89.lutcamera`), tekstur 3D LUT `.rgba16Float`, serta parser `.cube` yang mendukung encoding non-UTF-8 dan metadata tambahan.
- **CI / Release Workflow:** Pemisahan workflow rilis independen `release-ios.yml` dan `release-android.yml`.
