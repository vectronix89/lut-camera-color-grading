# Release & Device Testing Checklist (`v0.1.0`)

## 1. Validasi Otomatis & Kebersihan Repositori

- [ ] Jalankan `./scripts/bundle_assets.sh` untuk memastikan `eterna_sample_33.cube` terpasang di `assets/luts/`, `LutCameraIOS/Resources/SampleLuts/`, dan `LutCameraAndroid/app/src/main/res/raw/`.
- [ ] Jalankan `python3 scripts/validate_luts.py` dan pastikan tidak ada kesalahan skema JSON maupun jumlah baris `LUT_3D_SIZE^3`.
- [ ] Jalankan `./scripts/prepush_check.sh` dan pastikan seluruh *unit test* (`XCTest` & `JUnit`) lulus.
- [ ] Pastikan tidak ada panggilan API LLM di *runtime* aplikasi, serta tidak ada kunci API (`FREE_LLM_API_KEY`) atau file *cache* sementara yang ikut ter-*commit*.

## 2. Pengujian Perangkat Fisik — iOS (`iOS 16.0+`)

- [ ] Izin kamera (`NSCameraUsageDescription`) dan simpan galeri (`NSPhotoLibraryAddUsageDescription`) berfungsi.
- [ ] *Chip* `Original`, `Eterna Cinema` (`Bundle.main`), dan `Load .cube` berfungsi dengan penanganan error yang jelas.
- [ ] `BeforeAfterSplitView` mulus digeser dan **Simpan Foto** menyimpan hasil ke *Photo Library*.
- [ ] `LiveMetalCameraPreview` berjalan lancar di 30–60 FPS dan tombol *flip* kamera menukar kamera depan/belakang.
- [ ] Klip vertikal (`9:16`) dan horizontal (`16:9`) ter-*export* dengan rotasi benar, audio sinkron, dan file sementara dibersihkan.

## 3. Pengujian Perangkat Fisik — Android (`minSdk = 29`)

- [ ] `CameraPermissionGate` meminta izin `CAMERA` dengan *rationale* dan opsi *App Settings*, sementara mode galeri tetap berjalan tanpa izin kamera.
- [ ] *Chip* `Original`, `Eterna Cinema` (`R.raw.eterna_sample_33`), dan `Load .cube` (`OpenDocument`) berfungsi.
- [ ] `BeforeAfterSplitView` mulus digeser dan **Simpan Foto** menyimpan ke `Pictures/LutCamera` via `MediaStore`.
- [ ] `CameraXLiveLutView` merender `sampler3D` LUT secara mulus dan tombol *flip* kamera berfungsi.
- [ ] `VideoLutExporter` merotasi *frame* `90°`/`180°`/`270°` sesuai orientasi asli, menampilkan *progress bar*, dan menyimpan ke `Movies/LutCamera`.
