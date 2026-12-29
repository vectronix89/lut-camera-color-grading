# Third-Party Notices & Attributions

This project is licensed under the [Apache License 2.0](LICENSE) and incorporates the following open-source libraries and visual assets:

| Component | Source | License | Usage |
| :--- | :--- | :--- | :--- |
| **Solar Icons** | 480 Design via [godwin159/icons-d2](https://github.com/godwin159/icons-d2) | CC BY 4.0 (artwork) / MIT (package) | UI icons in `LutCameraIOS` (SwiftPM `SolarIcons`) and `LutCameraAndroid` (`res/drawable/solar_*.xml`) |
| **AndroidX, Jetpack Compose & CameraX** | Google Android Open Source Project | Apache-2.0 | Android UI, lifecycle, and live camera capture |
| **Firebase iOS SDK** | [firebase/firebase-ios-sdk](https://github.com/firebase/firebase-ios-sdk) | Apache-2.0 | Optional Firebase initialization on iOS |
| **Gradle Wrapper** | Gradle Inc. | Apache-2.0 | Local and CI Android builds (`LutCameraAndroid/gradlew`) |

## Sample 3D LUTs

The bundled sample LUT files (`assets/luts/eterna_sample_33.cube` and `assets/luts/classic_chrome_33.cube`) are original procedurally generated 3D color tables produced by `scripts/generate_eterna_cube.py` and `scripts/generate_classic_chrome_cube.py`. No proprietary or commercial `.cube` files are distributed in this repository.
