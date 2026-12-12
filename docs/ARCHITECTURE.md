# System Architecture — LUT Camera & Color Grading

Designed around a **GPU-first and deterministic runtime**: 3D LUT (`.cube`) color grading executes on device GPUs (*Metal* on iOS and *OpenGL ES 3.0+* on Android) with no LLM calls in the runtime loop.

## Media Pipeline

1. **3D LUT Parsing & Validation (`CubeLutParser`)**: Parses `LUT_3D_SIZE`, `DOMAIN_MIN`/`DOMAIN_MAX`, and sequential RGB triplets (`R` fastest -> `G` -> `B`, `size^3` entries).
2. **3D LUT Shaders (`Metal` & `GLSL ES 3.0`)**: Uses half-texel mapping (`scale = (N - 1) / N`, `offset = 0.5 / N`) and blends original and graded RGB using `intensity` (`0.0..1.0`).
3. **Gallery Photo Path (`MetalLutEngine.apply` / `PhotoLutProcessor.applyTrilinear`)**: Applies the LUT and displays a draggable before/after split view.
4. **Live Camera Path (`LiveCameraManager` / `CameraXLiveLutView`)**: Streams camera frames to Metal (`AVCaptureSession` `32BGRA` -> `CVMetalTextureCache` -> `MTKView`) or OpenGL ES 3.0 (`CameraX` `Preview` -> `SurfaceTexture` `GL_TEXTURE_EXTERNAL_OES` -> `GLSurfaceView`).
5. **Video Export Path (`VideoLutExporter`)**: Normalizes `90°`/`270°` rotation dimensions, grades video frames, and exports `.mp4` files.

---

## Ringkasan Bahasa Indonesia

Arsitektur aplikasi memakai pendekatan **GPU-first & deterministic runtime**: pemrosesan 3D LUT (`.cube`) berjalan di GPU perangkat (*Metal* di iOS dan *OpenGL ES 3.0+* di Android) melalui *parser* `.cube`, *shader half-texel mapping*, alur foto galeri + *split view*, *live camera*, dan *video exporter* dengan normalisasi rotasi `90°`/`270°`.
