# Arsitektur Sistem — LUT Camera & Color Grading

Aplikasi ini dirancang dengan prinsip **GPU-first & deterministic runtime**: seluruh pemrosesan warna 3D LUT (`.cube`) berjalan langsung di GPU perangkat (*Metal* di iOS dan *OpenGL ES 3.0+* di Android) tanpa panggilan LLM di *runtime loop*.

## 1. Alur Data & Pemrosesan Media

1. **Parsing & Validasi 3D LUT (`CubeLutParser`)**
   - Membaca header `LUT_3D_SIZE`, `DOMAIN_MIN` / `DOMAIN_MAX`, dan triplet RGB berurutan `R` tercepat -> `G` -> `B` (`size^3` baris).
2. **Shader 3D LUT (`Metal` & `GLSL ES 3.0`)**
   - Menggunakan *half-texel mapping* (`scale = (N - 1) / N`, `offset = 0.5 / N`) agar tepi *cube* tidak terpotong.
   - Mencampur warna asli dan hasil LUT memakai `intensity` (`0.0..1.0`) secara *real-time*.
3. **Jalur Foto Galeri (`ImageLutProcessor` / `PhotoLutProcessor`)**
   - Merender LUT pada gambar penuh di GPU dan menampilkannya dengan `BeforeAfterSplitView`.
4. **Jalur Live Camera (`LiveCameraManager` / `CameraXLiveLutView`)**
   - iOS: `AVCaptureSession` (`32BGRA`) -> `CVMetalTextureCache` -> `MTKView`.
   - Android: `CameraX` `Preview` -> `SurfaceTexture` (`GL_TEXTURE_EXTERNAL_OES`) -> `GLSurfaceView` (`sampler3D`).
5. **Jalur Video Export (`VideoGalleryExporter` / `VideoLutExporter`)**
   - Menangani rotasi metadata (`0°`, `90°`, `180°`, `270°`) serta menukar dimensi lebar/tinggi bila rotasi `90°` atau `270°`.
