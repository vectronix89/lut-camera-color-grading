# LutCameraIOS (Xcode / SwiftUI / Metal) — v0.2.1

iOS color grading application targeting `iOS 16.0+` built with SwiftUI, Metal (`MTLTexture` 3D LUT + `LutShaders.metal`), `AVFoundation` live camera preview (`LiveCameraManager`), and `AVAssetReader`/`AVAssetWriter` multi-resolution video export (`VideoLutExporter`).

## Key Files

- `LutCameraIOS.xcodeproj/project.pbxproj`: Xcode project and resource configuration.
- `LutCameraIOS/Core/CubeLutParser.swift`: `.cube` 3D LUT parser and validator (supports `DOMAIN_MIN`/`DOMAIN_MAX`, BOM, and inline comments).
- `LutCameraIOS/Core/MetalLutEngine.swift`: Metal 3D texture creation, cached `CIContext`, aspect-fill drawable rendering, and GPU photo/frame grading.
- `LutCameraIOS/Core/LiveCameraManager.swift`: `AVCaptureSession` capture, snapshot capture, and `MTKView` Metal preview.
- `LutCameraIOS/Core/VideoLutExporter.swift`: Multi-resolution (`720p`–`8K`) Metal video grading, EXIF rotation normalization, audio passthrough, output verification, and Photos export.
- `LutCameraIOS/Views/LutGradingView.swift`: Split view, live video preview & timeline controls (`Start`/`Play`/`Pause`/`End` + scrubber), intensity slider, `Original` / `Eterna Cinema` / `Classic Chrome` / `Load .cube`, resolution selector, progress bar, and Photos result dialog.
- `LutCameraIOSTests/CubeLutParserTests.swift`: Unit tests for LUT parsing, multi-resolution target sizing, EXIF orientation mapping, and aspect-fill UV math.

---

## Ringkasan Bahasa Indonesia

Aplikasi *color grading* iOS untuk `iOS 16.0+` berbasis SwiftUI, Metal (`MTLTexture` 3D LUT + `LutShaders.metal`), pratinjau kamera langsung `AVFoundation` (`LiveCameraManager`), dan ekspor video multi-resolusi `720p`–`8K` dengan *audio passthrough* (`VideoLutExporter`). Mencakup *parsing* `.cube`, *before/after split view*, pratinjau & kontrol *timeline* video langsung, pilihan *preset* `Original` / `Eterna Cinema` / `Classic Chrome` / *Load `.cube`*, simpan foto/video, dialog buka Photos, dan *unit test* `XCTest`.
