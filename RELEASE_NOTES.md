# Release Notes (android-v0.2.3)

- **Android Darkroom / Cinema UI Redesign (`LutCameraAndroid`):**
  - 4-screen Jetpack Compose darkroom studio architecture matching iOS parity: Landing Hub (3 icon actions: Live Camera, Gambar, Video), fullscreen portrait & landscape Live Camera with Photo/Video/Capture toggle/Gear controls and floating `720p - 8K` + LUT configuration drawer, Photo Grading with Before/After split monitor, and Video Grading with Start/Play-Pause/End transport controls, draggable duration timeline, and `.mp4` export.
  - Integrated 26 official `godwin159/icons-d2` (`SolarIcons` Linear & Bold) Vector Drawables with reduced-motion-aware micro-animations (gear rotation, camera flip spin, download nudge).
  - WCAG AA verified darkroom palette (`DESIGN.md`) with edge-to-edge dark system bars and tabular numeric readouts.
- **Android Performance, CameraX & `.cube` LUT Upgrades:**
  - Upgraded `CubeLutParser` to zero-regex fast-path parsing with async `Dispatchers.IO` loading (eliminates cold-start GC/ANR) plus Windows-1252/UTF-16/inline-comment/metadata/`DOMAIN_MIN`/`DOMAIN_MAX` support.
  - Upgraded `CameraXLiveLutView` to hardware-filterable `GL_RGB8` 3D LUT textures, `RENDERMODE_WHEN_DIRTY`, upright portrait/landscape orientation, front/back camera switching, direct OpenGL framebuffer photo capture, and live LUT `.mp4` video recording.
  - Zero-allocation trilinear `PhotoLutProcessor` + throttled `VideoLutExporter` progress updates and 94% JPEG Gallery saving.
- **Android CI & Tooling:** Added `android-build-and-test` job (`testDebugUnitTest` & `assembleDebug`) to CI and bundled Gradle wrapper (`gradlew`) for reproducible local Android Studio builds.

---

## Catatan Rilis (Bahasa Indonesia)

- **Redesign UI Darkroom / Cinema Android (`LutCameraAndroid`):**
  - Arsitektur 4 halaman Jetpack Compose setara iOS: Beranda (3 tombol ikon: Live Camera, Gambar, Video), Live Camera fullscreen portrait & landscape dengan 4 tombol (Foto, Video, Capture toggle, dan Gear untuk show/hide menu konfigurasi `720p - 8K` + LUT), Grading Gambar dengan monitor Sebelum/Sesudah, serta Grading Video dengan kontrol Awal/Putar-Jeda/Akhir, timeline durasi geser, dan ekspor `.mp4`.
  - Menggunakan 26 ikon VectorDrawable resmi `godwin159/icons-d2` (`SolarIcons`) beserta animasi mikro yang menghormati pengaturan animasi sistem.
  - Palet warna darkroom terverifikasi kontras WCAG AA (`DESIGN.md`) dengan status bar/nav bar gelap edge-to-edge dan angka tabular.
- **Optimasi Performa, Live Camera & Parser `.cube` Android:**
  - Parser `CubeLutParser` bebas-regex dengan pemuatan asinkron di `Dispatchers.IO` (menghilangkan ANR dan lonjakan GC saat membuka aplikasi), mendukung encoding Windows-1252/UTF-16, komentar `#`, metadata komersial, dan `DOMAIN_MIN`/`DOMAIN_MAX`.
  - `CameraXLiveLutView` memakai tekstur 3D LUT `GL_RGB8`, `RENDERMODE_WHEN_DIRTY`, orientasi tegak portrait/landscape, ganti kamera depan/belakang, capture foto langsung dari framebuffer OpenGL, dan rekam video LUT langsung ke Galeri.
  - Optimasi trilinear bebas-alokasi pada `PhotoLutProcessor`, kompresi JPEG 94%, dan update progres `VideoLutExporter`.
- **CI & Tooling Android:** Penambahan job `android-build-and-test` pada GitHub Actions dan Gradle wrapper (`gradlew`) untuk build lokal Android Studio.
