# Release Notes — v0.2.0

- **Presets & 3D LUTs:** Added `Classic Chrome` (`classic_chrome_33.cube` + `classic-chrome.preset.json`) alongside `Eterna Cinema` (`eterna_sample_33.cube` + `eterna-cinema.preset.json`) and external `.cube` import.
- **iOS (`LutCameraIOS`):** Real-time `AVCaptureSession` (`32BGRA`) + `MTKView` Metal 3D LUT preview, `AVAssetReader`/`AVAssetWriter` `.mp4` video export with `90°`/`270°` rotation dimension normalization, before/after split view, and `XCTest` coverage.
- **Android (`LutCameraAndroid`):** `CameraX` + `SurfaceTexture` (`GL_TEXTURE_EXTERNAL_OES`) + `GLSurfaceView` (`sampler3D`) live preview, `MediaMetadataRetriever` + `MediaCodec` + `MediaMuxer` `.mp4` export with `90°`/`270°` dimension handling, and `JUnit` coverage.

---

## Catatan Rilis (Bahasa Indonesia)

- **Preset & 3D LUT:** Menambahkan `Classic Chrome` (`classic_chrome_33.cube` + `classic-chrome.preset.json`) berdampingan dengan `Eterna Cinema` (`eterna_sample_33.cube` + `eterna-cinema.preset.json`) serta impor file `.cube` eksternal.
- **iOS (`LutCameraIOS`):** Pratinjau *live camera* `AVCaptureSession` (`32BGRA`) + `MTKView` Metal 3D LUT, ekspor video `.mp4` via `AVAssetReader`/`AVAssetWriter` dengan normalisasi dimensi rotasi `90°`/`270°`, tampilan *before/after split view*, serta *unit test* `XCTest`.
- **Android (`LutCameraAndroid`):** Pratinjau *live camera* `CameraX` + `SurfaceTexture` (`GL_TEXTURE_EXTERNAL_OES`) + `GLSurfaceView` (`sampler3D`), ekspor video `.mp4` via `MediaMetadataRetriever` + `MediaCodec` + `MediaMuxer` dengan penyesuaian dimensi rotasi `90°`/`270°`, serta *unit test* `JUnit`.
