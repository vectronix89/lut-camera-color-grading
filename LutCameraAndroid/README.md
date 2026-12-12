# LutCameraAndroid (Android Studio / Compose / OpenGL ES 3.0) — v0.2.0

## English
Android color grading application targeting `minSdk = 29` (`compileSdk = 35`, `targetSdk = 35`) built with Jetpack Compose, OpenGL ES 3.0+ (`GlShaders`), `CameraX` (`CameraXLiveLutView`), trilinear 3D LUT photo processing (`PhotoLutProcessor`), and `MediaCodec`/`MediaMuxer` video export (`VideoLutExporter`).

### Key Files
- `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`: Gradle, Kotlin `2.0.21`, Compose, and CameraX `1.4.1` setup.
- `app/src/main/java/com/vectronix89/lutcamera/lut/CubeLutParser.kt`: `.cube` 3D LUT parser into native `FloatBuffer`.
- `app/src/main/java/com/vectronix89/lutcamera/rendering/gl/GlShaders.kt`: GLSL ES 3.0 vertex and 2D/OES 3D LUT fragment shaders.
- `app/src/main/java/com/vectronix89/lutcamera/rendering/PhotoLutProcessor.kt`: Trilinear 3D LUT interpolation for still bitmaps.
- `app/src/main/java/com/vectronix89/lutcamera/rendering/CameraXLiveLutView.kt`: `CameraX` preview + `GLSurfaceView` 3D LUT rendering.
- `app/src/main/java/com/vectronix89/lutcamera/rendering/VideoLutExporter.kt`: Video export with `90°`/`270°` rotation dimension normalization and `Movies/LutCamera` output.
- `app/src/main/java/com/vectronix89/lutcamera/ui/screens/LutGradingScreen.kt`: Split view, intensity slider, presets (`Original`, `Eterna Cinema`, `Classic Chrome`), `.cube` picker, photo save, and video export UI.
- `app/src/test/java/com/vectronix89/lutcamera/CubeLutParserTest.kt`: Unit tests for LUT parsing, rotation dimensions, and photo processor.

---

## Bahasa Indonesia
Aplikasi *color grading* Android untuk `minSdk = 29` (`compileSdk = 35`, `targetSdk = 35`) berbasis Jetpack Compose, OpenGL ES 3.0+ (`GlShaders`), `CameraX` (`CameraXLiveLutView`), pemrosesan foto *trilinear 3D LUT* (`PhotoLutProcessor`), dan ekspor video `MediaCodec`/`MediaMuxer` (`VideoLutExporter`).

### File Utama
- `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`: Konfigurasi Gradle, Kotlin `2.0.21`, Compose, dan CameraX `1.4.1`.
- `app/src/main/java/com/vectronix89/lutcamera/lut/CubeLutParser.kt`: Parser file `.cube` 3D LUT ke `FloatBuffer`.
- `app/src/main/java/com/vectronix89/lutcamera/rendering/gl/GlShaders.kt`: *Vertex shader* serta *fragment shader* 2D dan OES 3D LUT GLSL ES 3.0.
- `app/src/main/java/com/vectronix89/lutcamera/rendering/PhotoLutProcessor.kt`: Interpolasi *trilinear 3D LUT* untuk bitmap foto.
- `app/src/main/java/com/vectronix89/lutcamera/rendering/CameraXLiveLutView.kt`: Pratinjau `CameraX` + *render* 3D LUT pada `GLSurfaceView`.
- `app/src/main/java/com/vectronix89/lutcamera/rendering/VideoLutExporter.kt`: Ekspor video dengan normalisasi dimensi rotasi `90°`/`270°` dan penyimpanan ke `Movies/LutCamera`.
- `app/src/main/java/com/vectronix89/lutcamera/ui/screens/LutGradingScreen.kt`: Antarmuka *split view*, *slider* intensitas, *preset* (`Original`, `Eterna Cinema`, `Classic Chrome`), pemilih `.cube`, simpan foto, dan ekspor video.
- `app/src/test/java/com/vectronix89/lutcamera/CubeLutParserTest.kt`: *Unit test* untuk *parsing* LUT, dimensi rotasi, dan pemroses foto.
