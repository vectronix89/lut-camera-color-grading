# LutCameraIOS (Xcode / SwiftUI / Metal) — v0.2.0

iOS color grading application targeting `iOS 16.0+` built with SwiftUI, Metal (`MTLTexture` 3D LUT + `LutShaders.metal`), `AVFoundation` live camera preview (`LiveCameraManager`), and `AVAssetReader`/`AVAssetWriter` video export (`VideoLutExporter`).

## Key Files

- `LutCameraIOS.xcodeproj/project.pbxproj`: Xcode project and resource configuration.
- `LutCameraIOS/Core/CubeLutParser.swift`: `.cube` 3D LUT parser and validator.
- `LutCameraIOS/Core/MetalLutEngine.swift`: Metal 3D texture creation, photo grading, and texture/drawable rendering.
- `LutCameraIOS/Core/LiveCameraManager.swift`: `AVCaptureSession` capture and `MTKView` Metal preview.
- `LutCameraIOS/Core/VideoLutExporter.swift`: Video frame grading, `90°`/`270°` dimension normalization, and Photos export.
- `LutCameraIOS/Views/LutGradingView.swift`: Split view, intensity slider, `Original` / `Eterna Cinema` / `Classic Chrome` / `Load .cube`, photo save, and video export UI.
- `LutCameraIOSTests/CubeLutParserTests.swift`: Unit tests for LUT parsing and rotation dimension normalization.

---

## Ringkasan Bahasa Indonesia

Aplikasi *color grading* iOS untuk `iOS 16.0+` berbasis SwiftUI, Metal (`MTLTexture` 3D LUT + `LutShaders.metal`), pratinjau kamera langsung `AVFoundation` (`LiveCameraManager`), dan ekspor video `AVAssetReader`/`AVAssetWriter` (`VideoLutExporter`). Mencakup *parsing* `.cube`, *before/after split view*, pilihan *preset* `Original` / `Eterna Cinema` / `Classic Chrome` / *Load `.cube`*, simpan foto, ekspor video, dan *unit test* `XCTest`.
