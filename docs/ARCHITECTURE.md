# Arsitektur Sistem — LUT Camera & Color Grading

Aplikasi ini dirancang dengan prinsip **GPU-first & deterministic runtime**: seluruh pemrosesan warna 3D LUT (`.cube`) berjalan langsung di GPU perangkat (*Metal* di iOS dan *OpenGL ES 3.0+* di Android) tanpa melibatkan panggilan LLM di *runtime loop*.

## 1. Alur Data & Pemrosesan Media

1. **Parsing & Validasi 3D LUT (`CubeLutParser`)**
   - Membaca header `LUT_3D_SIZE`, `DOMAIN_MIN` / `DOMAIN_MAX`, dan triplet RGB berurutan `R` tercepat -> `G` -> `B` (`size^3` baris).
   - Divalidasi lewat *unit test* (`XCTest` & `JUnit`) serta skrip `scripts/validate_luts.py`.
2. **Shader 3D LUT (`Metal` & `GLSL ES 3.0`)**
   - Menggunakan *half-texel mapping* (`scale = (N - 1) / N`, `offset = 0.5 / N`) agar tepi *cube* tidak terpotong (*edge clamping* akurat).
   - Mencampur warna asli dan hasil LUT memakai `intensity` (`0.0..1.0`) sebagai *uniform* ringan tanpa mengunggah ulang tekstur 3D saat slider digeser.
3. **Jalur Foto Galeri (`ImageLutProcessor` / `PhotoLutProcessor`)**
   - Menerapkan LUT pada gambar penuh (`UIImage` / `Bitmap`) dan menampilkannya bersama `BeforeAfterSplitView`.
4. **Jalur Live Camera (`LiveCameraMetalController` / `CameraXLiveLutView`)**
   - iOS: `AVCaptureSession` (`32BGRA`) -> `CVMetalTextureCache` -> `MTKView` (`lutFragmentShader`).
   - Android: `CameraX` `Preview` -> `SurfaceTexture` (`GL_TEXTURE_EXTERNAL_OES`) -> `GLSurfaceView` (`sampler3D`).
5. **Jalur Video Export (`VideoGalleryExporter` / `VideoLutExporter`)**
   - Menangani rotasi metadata (`0°`, `90°`, `180°`, `270°`) serta menukar dimensi lebar/tinggi bila rotasi `90°` atau `270°`.
   - Menyelaraskan *color space* (*Rec.709* / *sRGB* / *Display P3* sesuai konfigurasi *encoder* dan sumber) agar hasil simpan konsisten dengan *preview*.

## 2. Peran Tooling Saat Pengembangan (`dev-time`)

- **Claude:** Perancangan modul, *shader*, *pipeline* kamera/video, *test*, dan dokumentasi.
- **FreeLLMAPI:** Pembuatan draf parameter JSON *preset* (`scripts/generate_preset.py`), selalu divalidasi dan di-sanitize oleh skrip lokal sebelum dijadikan `.cube`.
- **Runtime Aplikasi:** Sepenuhnya lokal/offline di perangkat pengguna.
