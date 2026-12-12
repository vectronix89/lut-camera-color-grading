# Release & Device Testing Checklist (`v0.2.0`)

- [ ] Run `./scripts/bundle_assets.sh` and `python3 scripts/validate_luts.py`.
- [ ] Run `XCTest` and **Run (`Cmd + R`)** `LutCameraIOS` in Xcode (`iOS 16.0+`).
- [ ] Run `JUnit` tests and **Run (`Shift + F10`)** `LutCameraAndroid` in Android Studio (`minSdk = 29`).
- [ ] Verify `Original`, `Eterna Cinema`, `Classic Chrome`, `Load .cube`, before/after split view, live camera, and `.mp4` video export.

---

## Ringkasan Bahasa Indonesia

- [ ] Jalankan `./scripts/bundle_assets.sh` dan `python3 scripts/validate_luts.py`.
- [ ] Jalankan `XCTest` dan **Run (`Cmd + R`)** `LutCameraIOS` di Xcode (`iOS 16.0+`).
- [ ] Jalankan tes `JUnit` dan **Run (`Shift + F10`)** `LutCameraAndroid` di Android Studio (`minSdk = 29`).
- [ ] Uji `Original`, `Eterna Cinema`, `Classic Chrome`, `Load .cube`, *before/after split view*, *live camera*, dan *export* video `.mp4`.
