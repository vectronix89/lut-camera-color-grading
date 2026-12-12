# LutCameraIOS (Xcode / SwiftUI / Metal) — v0.2.0

## English
iOS color grading application targeting `iOS 16.0+` built with SwiftUI, Metal (`MTLTexture` 3D LUT + `LutShaders.metal`), `AVFoundation` live camera preview (`LiveCameraManager`), and `AVAssetReader`/`AVAssetWriter` video export (`VideoLutExporter`).

### Key Files
- `LutCameraIOS.xcodeproj/project.pbxproj`: Xcode project and resource configuration.
- `LutCameraIOS/Core/CubeLutParser.swift`: `.cube` 3D LUT parser and validator.
- `LutCameraIOS/Core/MetalLutEngine.swift`: Metal 3D texture creation, photo grading, and texture/drawable rendering.
- `LutCameraIOS/Core/LiveCameraManager.swift`: `AVCaptureSession` capture and `MTKView` Metal preview.
- `LutCameraIOS/Core/VideoLutExporter.swift`: Video frame grading, `90°`/`270°` dimension normalization, and Photos export.
- `LutCameraIOS/Views/LutGradingView.swift`: Split view, intensity slider, `Original` / `Eterna Cinema` / `Classic Chrome` / `Load .cube`, photo save, and video export UI.
- `LutCameraIOSTests/CubeLutParserTests.swift`: Unit tests for LUT parsing and rotation dimension normalization.

---

## Bahasa Indonesia
Aplikasi *color grading* iOS untuk `iOS 16.0+` berbasis SwiftUI, Metal (`MTLTexture` 3D LUT + `LutShaders.metal`), pratinjau kamera langsung `AVFoundation` (`LiveCameraManager`), dan ekspor video `AVAssetReader`/`AVAssetWriter` (`VideoLutExporter`).

### File Utama
- `LutCameraIOS.xcodeproj/project.pbxproj`: Konfigurasi proyek Xcode dan *resource bundle*.
- `LutCameraIOS/Core/CubeLutParser.swift`: Parser dan validator file `.cube` 3D LUT.
- `LutCameraIOS/Core/MetalLutEngine.swift`: Pembuatan tekstur 3D Metal, *grading* foto, serta *render* ke tekstur/drawable.
- `LutCameraIOS/Core/LiveCameraManager.swift`: Sesi tangkapan `AVCaptureSession` dan pratinjau Metal di `MTKView`.
- `LutCameraIOS/Core/VideoLutExporter.swift`: *Grading* frame video, normalisasi dimensi rotasi `90°`/`270°`, dan penyimpanan ke Photos.
- `LutCameraIOS/Views/LutGradingView.swift`: Antarmuka *split view*, *slider* intensitas, tombol `Original` / `Eterna Cinema` / `Classic Chrome` / `Load .cube`, simpan foto, dan ekspor video.
- `LutCameraIOSTests/CubeLutParserTests.swift`: *Unit test* untuk *parsing* LUT dan normalisasi dimensi rotasi.
