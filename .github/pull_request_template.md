## Summary
Briefly describe what this pull request changes and why.

## Platform Touched
- [ ] `LutCameraIOS` (Swift / SwiftUI / Metal)
- [ ] `LutCameraAndroid` (Kotlin / Jetpack Compose / OpenGL ES 3.0)
- [ ] Shared LUT assets / scripts / docs / CI

## Verification Checklist
- [ ] Validated LUT assets (`python3 scripts/validate_luts.py`)
- [ ] Ran Android unit tests & debug build (`cd LutCameraAndroid && ./gradlew testDebugUnitTest assembleDebug`) if Android changed
- [ ] Ran iOS Simulator build/tests (`xcodebuild`) if iOS changed
- [ ] Confirmed UI changes follow `DESIGN.md` (WCAG AA contrast, 44pt/44dp touch targets, `godwin159/icons-d2` icons, portrait & landscape support)
- [ ] Verified no secrets, signing keys, `GoogleService-Info.plist`, or proprietary `.cube` files are included
