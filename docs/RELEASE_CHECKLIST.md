# Release & Device Testing Checklist (`v0.1.0`)

- [ ] Jalankan `./scripts/bundle_assets.sh` dan `python3 scripts/validate_luts.py`.
- [ ] Build & Run `LutCameraIOS` di Xcode (`iOS 16.0+`).
- [ ] Build & Run `LutCameraAndroid` di Android Studio (`minSdk = 29`).
- [ ] Uji preset `Original`, `Eterna Cinema`, *Load `.cube`*, *Before/After Split View*, *Live Camera*, dan *Video Export*.
