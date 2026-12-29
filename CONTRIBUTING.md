# Contributing to LUT Camera & Color Grading

Thank you for your interest in contributing to **LUT Camera & Color Grading**!

## Development Setup

- **iOS (`LutCameraIOS`):** Xcode 16+ on macOS (`iOS 16.0+`). Open `LutCameraIOS/LutCameraIOS.xcodeproj`.
- **Android (`LutCameraAndroid`):** Android Studio Ladybug+ with JDK 17+ (`minSdk = 29`, `compileSdk = 35`). Open `LutCameraAndroid/`.
- **LUT & Asset Validation:** Python 3.12+ (`python3 scripts/validate_luts.py`).

## Before Opening a Pull Request

1. **Validate LUT assets:**
   ```bash
   python3 scripts/validate_luts.py
   ```
2. **Run Android unit tests & debug build (if touching `LutCameraAndroid`):**
   ```bash
   cd LutCameraAndroid && ./gradlew testDebugUnitTest assembleDebug
   ```
3. **Run iOS tests (if touching `LutCameraIOS` on macOS):**
   ```bash
   xcodebuild -project LutCameraIOS/LutCameraIOS.xcodeproj -scheme LutCameraIOS -sdk iphonesimulator CODE_SIGNING_ALLOWED=NO test
   ```
4. **Keep UI consistent with `DESIGN.md`:** Maintain WCAG AA contrast, 44pt/44dp minimum tap targets, responsive portrait/landscape layouts, and `godwin159/icons-d2` (`SolarIcons`) iconography.
5. **Do not commit secrets or proprietary LUTs:** Never commit signing keystores (`.jks`, `.keystore`), Apple certificates (`.p12`), provisioning profiles (`.mobileprovision`), service account JSON files, or third-party commercial `.cube` LUT files.

## License & Contributions

By submitting a pull request, you agree that your contributions will be licensed under the repository's [Apache License 2.0](LICENSE).
