# Release Notes — v0.2.1

- **Presets & 3D LUTs:** Bundled `Eterna Cinema` (`eterna_sample_33.cube`) and `Classic Chrome` (`classic_chrome_33.cube`) plus external `.cube` import with `DOMAIN_MIN`/`DOMAIN_MAX`, UTF-8 BOM, and inline comment support.
- **iOS (`LutCameraIOS`):**
  - Fixed Metal shader UV sampling (`texCoord` interpolation), added aspect-fill live camera Metal preview, cached `CIContext` & fallback 3D texture, and added live camera snapshot capture.
  - Added unified photo/video picker (`PHPickerViewController`), live video before/after preview with `Start`/`Play`/`Pause`/`End` + timeline scrubber, multi-resolution `.mp4` export (`720p`, `1080p`, `2K`, `4K`, `8K`) with EXIF rotation normalization & audio passthrough, progress bar (`0%–100%`), and Photos result dialog.
  - Wired `LutCameraIOSTests` target into the Xcode project/scheme and CI build-for-testing.
- **Android (`LutCameraAndroid`):** Unified photo/video loader, live video timeline preview, multi-resolution `720p`–`8K` export with `MediaCodec.getInputImage` YUV stride fix, progress bar, error surfacing, and gallery result dialog.

---

## Catatan Rilis (Bahasa Indonesia)

- **Preset & 3D LUT:** Preset bawaan `Eterna Cinema` (`eterna_sample_33.cube`) dan `Classic Chrome` (`classic_chrome_33.cube`) serta impor `.cube` eksternal dengan dukungan `DOMAIN_MIN`/`DOMAIN_MAX`, UTF-8 BOM, dan komentar *inline*.
- **iOS (`LutCameraIOS`):**
  - Perbaikan UV sampling shader Metal (`texCoord`), *aspect-fill* pada pratinjau *live camera*, caching `CIContext` & tekstur 3D fallback, serta ambil & simpan foto langsung dari *live camera*.
  - Menu pilih foto/video (`PHPickerViewController`), pratinjau video *before/after* dengan kontrol *timeline* (`Start`/`Play`/`Pause`/`End` + *scrubber*), ekspor video `.mp4` multi-resolusi (`720p`–`8K`) dengan normalisasi rotasi EXIF & *audio passthrough*, progress bar `0%–100%`, serta dialog buka Photos.
  - Target unit test `LutCameraIOSTests` terhubung ke proyek/scheme Xcode dan CI.
- **Android (`LutCameraAndroid`):** Menu pilih gambar/video, pratinjau *timeline* video langsung, ekspor multi-resolusi `720p`–`8K` dengan perbaikan YUV stride `MediaCodec.getInputImage`, progress bar, pelaporan error, dan dialog buka Gallery.
