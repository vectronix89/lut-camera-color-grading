# Security Policy

## Supported Versions

Security fixes are actively provided for the latest `0.2.x` releases on both iOS (`LutCameraIOS`) and Android (`LutCameraAndroid`).

| Version | Supported |
| :--- | :--- |
| `0.2.x` | Yes |
| `< 0.2.0` | No |

## Reporting a Vulnerability

Please **do not** report security vulnerabilities through public GitHub Issues.

Instead, report vulnerabilities privately via GitHub Security Advisories:
- https://github.com/vectronix89/lut-camera-color-grading/security/advisories/new

Include as much detail as possible (affected platform/version, reproduction steps, impact, and suggested fix if known). We aim to acknowledge reports within 72 hours and provide status updates as fixes are prepared.

## Security Architecture Notes

- **On-Device Processing:** All 3D LUT parsing, live camera rendering (Metal / OpenGL ES 3.0), photo grading, and video exporting run locally on the device. User media is never uploaded to external servers.
- **CI/CD Secrets:** Release signing certificates, Android keystores, and Firebase service accounts are stored strictly in GitHub Actions Secrets and never committed to source control.
- **Firebase Client Config (`GoogleService-Info.plist`):** Per Google's Firebase security model, client API keys in `GoogleService-Info.plist` identify the Firebase project rather than granting administrative privileges. If you fork this repository for your own distribution, replace `LutCameraIOS/LutCameraIOS/GoogleService-Info.plist` with your own Firebase project file and restrict API keys by iOS Bundle ID in Google Cloud Console.
