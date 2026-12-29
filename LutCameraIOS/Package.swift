// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "LutCameraIOS",
    platforms: [.iOS(.v16)],
    products: [
        .library(name: "LutCameraIOSCore", targets: ["LutCameraIOSCore"])
    ],
    targets: [
        .target(
            name: "LutCameraIOSCore",
            path: "LutCameraIOS",
            exclude: ["Info.plist", "GoogleService-Info.plist", "GoogleService-Info.plist.example", "Resources/SampleLuts"],
            resources: [
                .copy("Resources/SampleLuts/eterna_sample_33.cube"),
                .copy("Resources/SampleLuts/classic_chrome_33.cube")
            ]
        )
    ]
)
