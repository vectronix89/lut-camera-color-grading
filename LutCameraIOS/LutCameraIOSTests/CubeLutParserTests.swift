import CoreGraphics
import ImageIO
import Metal
import UIKit
import XCTest
@testable import LutCameraIOS

final class CubeLutParserTests: XCTestCase {
    func testParseValid2x2x2Cube() throws {
        let sample = """
        TITLE "Identity 2x2x2"
        LUT_3D_SIZE 2
        DOMAIN_MIN 0.0 0.0 0.0
        DOMAIN_MAX 1.0 1.0 1.0
        0.0 0.0 0.0
        1.0 0.0 0.0
        0.0 1.0 0.0
        1.0 1.0 0.0
        0.0 0.0 1.0
        1.0 0.0 1.0
        0.0 1.0 1.0
        1.0 1.0 1.0
        """
        let parsed = try CubeLutParser.parse(text: sample)
        XCTAssertEqual(parsed.size, 2)
        XCTAssertEqual(parsed.rgbaValues.count, 32)
    }

    func testParseCubeWithBomAndInlineComments() throws {
        let sample = "\u{FEFF}" + """
        TITLE "Custom Film" # inline header comment
        LUT_3D_SIZE 2 # size
        LUT_3D_INPUT_RANGE 0.0 1.0
        0.0 0.0 0.0 # black
        1.0 0.0 0.0
        0.0 1.0 0.0
        1.0 1.0 0.0
        0.0 0.0 1.0
        1.0 0.0 1.0
        0.0 1.0 1.0
        1.0 1.0 1.0 # white
        """
        let parsed = try CubeLutParser.parse(text: sample)
        XCTAssertEqual(parsed.title, "Custom Film")
        XCTAssertEqual(parsed.size, 2)
        XCTAssertEqual(parsed.rgbaValues.count, 32)
    }

    func testNormalizedRenderDimensionsSwapsFor90And270Deg() {
        let natural = CGSize(width: 1920, height: 1080)
        let rot90 = CGAffineTransform(rotationAngle: .pi / 2)
        let rot270 = CGAffineTransform(rotationAngle: 3 * .pi / 2)
        let rot0 = CGAffineTransform.identity

        let out90 = VideoLutExporter.normalizedRenderDimensions(for: rot90, naturalSize: natural)
        let out270 = VideoLutExporter.normalizedRenderDimensions(for: rot270, naturalSize: natural)
        let out0 = VideoLutExporter.normalizedRenderDimensions(for: rot0, naturalSize: natural)

        XCTAssertEqual(Int(out90.width), 1080)
        XCTAssertEqual(Int(out90.height), 1920)
        XCTAssertEqual(Int(out270.width), 1080)
        XCTAssertEqual(Int(out270.height), 1920)
        XCTAssertEqual(Int(out0.width), 1920)
        XCTAssertEqual(Int(out0.height), 1080)
    }

    func testTargetDimensionsForAllResolutions() {
        let landscape720 = VideoLutExporter.targetDimensions(baseWidth: 1920, baseHeight: 1080, resolution: .res720p)
        XCTAssertEqual(landscape720.width, 1280)
        XCTAssertEqual(landscape720.height, 720)

        let portrait1080 = VideoLutExporter.targetDimensions(baseWidth: 1080, baseHeight: 1920, resolution: .res1080p)
        XCTAssertEqual(portrait1080.width, 1080)
        XCTAssertEqual(portrait1080.height, 1920)

        let landscape4k = VideoLutExporter.targetDimensions(baseWidth: 1920, baseHeight: 1080, resolution: .res4K)
        XCTAssertEqual(landscape4k.width, 3840)
        XCTAssertEqual(landscape4k.height, 2160)

        for res in VideoExportResolution.allCases {
            let dims = VideoLutExporter.targetDimensions(baseWidth: 1081, baseHeight: 1921, resolution: res)
            XCTAssertEqual(dims.width % 2, 0)
            XCTAssertEqual(dims.height % 2, 0)
            XCTAssertGreaterThanOrEqual(dims.width, 2)
            XCTAssertGreaterThanOrEqual(dims.height, 2)
        }
    }

    func testExifOrientationMappingForVideoTransforms() {
        XCTAssertEqual(VideoLutExporter.exifOrientation(for: .identity), .up)
        XCTAssertEqual(VideoLutExporter.exifOrientation(for: CGAffineTransform(rotationAngle: .pi / 2)), .right)
        XCTAssertEqual(VideoLutExporter.exifOrientation(for: CGAffineTransform(rotationAngle: .pi)), .down)
        XCTAssertEqual(VideoLutExporter.exifOrientation(for: CGAffineTransform(rotationAngle: 3 * .pi / 2)), .left)
    }

    func testAspectFillUVTransformPreservesAspect() {
        let (scale, offset) = MetalLutEngine.aspectFillUVTransform(
            sourceWidth: 720,
            sourceHeight: 1280,
            targetWidth: 1000,
            targetHeight: 1000
        )
        XCTAssertEqual(scale.x, 1.0, accuracy: 0.0001)
        XCTAssertEqual(scale.y, 720.0 / 1280.0, accuracy: 0.0001)
        XCTAssertEqual(offset.x, 0.0, accuracy: 0.0001)
        XCTAssertEqual(offset.y, (1.0 - 720.0 / 1280.0) * 0.5, accuracy: 0.0001)
    }

    func testOptionalFirebaseGoogleServiceInfoMatchesBundleIdWhenPresent() throws {
        XCTAssertEqual(Bundle.main.bundleIdentifier, "com.vectronix89.lutcamera")
        guard let plistURL = Bundle.main.url(forResource: "GoogleService-Info", withExtension: "plist") else {
            throw XCTSkip("GoogleService-Info.plist is gitignored in open-source clones; skipping Firebase plist validation.")
        }
        let data = try Data(contentsOf: plistURL)
        let raw = try PropertyListSerialization.propertyList(from: data, format: nil)
        let dict = try XCTUnwrap(raw as? [String: Any])
        XCTAssertEqual(dict["BUNDLE_ID"] as? String, Bundle.main.bundleIdentifier)
        XCTAssertFalse((dict["PROJECT_ID"] as? String ?? "").isEmpty)
        XCTAssertFalse((dict["GOOGLE_APP_ID"] as? String ?? "").isEmpty)
    }

    func testParseCommercialCubeWithMetadataAndNonUtf8Encoding() throws {
        let sample = """
        # Presetpro © 2026
        CREATED_BY "PresetPro"
        TITLE "Presetpro - 4K Cinematic"
        LUT_3D_SIZE 2
        DOMAIN_MIN 0.0 0.0 0.0
        DOMAIN_MAX 1.0 1.0 1.0
        1.0 0.0 0.0
        0.0 0.0 0.0
        1.0 1.0 0.0
        0.0 1.0 0.0
        1.0 0.0 1.0
        0.0 0.0 1.0
        1.0 1.0 1.0
        0.0 1.0 1.0
        """
        let tempURL = FileManager.default.temporaryDirectory.appendingPathComponent("Presetpro_Test.cube")
        let latin1Data = try XCTUnwrap(sample.data(using: .windowsCP1252))
        try latin1Data.write(to: tempURL)
        defer { try? FileManager.default.removeItem(at: tempURL) }

        let parsed = try CubeLutParser.parse(url: tempURL)
        XCTAssertEqual(parsed.title, "Presetpro - 4K Cinematic")
        XCTAssertEqual(parsed.size, 2)
        XCTAssertEqual(parsed.rgbaValues.count, 32)
    }

    func testMetalLutEngineActuallyGradesImagePixelsOnSimulator() throws {
        let engine = try XCTUnwrap(MetalLutEngine())
        // 2x2x2 LUT that swaps Red -> Blue and maps pure red (1,0,0) -> pure blue (0,0,1)
        let swapLutText = """
        TITLE "SwapRB"
        LUT_3D_SIZE 2
        0.0 0.0 0.0
        0.0 0.0 1.0
        0.0 1.0 0.0
        0.0 1.0 1.0
        1.0 0.0 0.0
        1.0 0.0 1.0
        1.0 1.0 0.0
        1.0 1.0 1.0
        """
        let parsed = try CubeLutParser.parse(text: swapLutText)
        let tex = try XCTUnwrap(engine.makeLutTexture(from: parsed))

        // Create a solid red UIImage via UIGraphicsImageRenderer (same path as app UI)
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: 16, height: 16))
        let redImage = renderer.image { ctx in
            UIColor(red: 1.0, green: 0.0, blue: 0.0, alpha: 1.0).setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 16, height: 16))
        }

        let graded = try XCTUnwrap(engine.apply(
            lutTexture: tex,
            lutSize: parsed.size,
            intensity: 1.0,
            domainMin: parsed.domainMin,
            domainMax: parsed.domainMax,
            to: redImage
        ))

        let cg = try XCTUnwrap(graded.cgImage)
        var pixel = [UInt8](repeating: 0, count: 4)
        let ctx = try XCTUnwrap(CGContext(
            data: &pixel,
            width: 1,
            height: 1,
            bitsPerComponent: 8,
            bytesPerRow: 4,
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGBitmapInfo.byteOrder32Big.rawValue | CGImageAlphaInfo.premultipliedLast.rawValue
        ))
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: 1, height: 1))

        // Pure red input (255, 0, 0) must become pure blue output (0, 0, 255) — proves GPU grading + RGB channel order!
        XCTAssertLessThan(pixel[0], 15, "Red channel should be near 0, got \(pixel[0])")
        XCTAssertLessThan(pixel[1], 15, "Green channel should be near 0, got \(pixel[1])")
        XCTAssertGreaterThan(pixel[2], 240, "Blue channel should be near 255, got \(pixel[2])")
    }

    func testMetalOnePassOrientationRotation90CW() throws {
        let engine = try XCTUnwrap(MetalLutEngine())
        // 4x2 landscape source: left half Red (255,0,0), right half Green (0,255,0)
        let srcDesc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .rgba8Unorm,
            width: 4,
            height: 2,
            mipmapped: false
        )
        srcDesc.storageMode = .shared
        srcDesc.usage = [.shaderRead]
        let srcTex = try XCTUnwrap(engine.device.makeTexture(descriptor: srcDesc))

        var srcPixels = [UInt8](repeating: 0, count: 4 * 2 * 4)
        for y in 0..<2 {
            for x in 0..<4 {
                let idx = (y * 4 + x) * 4
                if x < 2 {
                    srcPixels[idx] = 255; srcPixels[idx + 1] = 0; srcPixels[idx + 2] = 0; srcPixels[idx + 3] = 255
                } else {
                    srcPixels[idx] = 0; srcPixels[idx + 1] = 255; srcPixels[idx + 2] = 0; srcPixels[idx + 3] = 255
                }
            }
        }
        srcTex.replace(region: MTLRegionMake2D(0, 0, 4, 2), mipmapLevel: 0, withBytes: srcPixels, bytesPerRow: 4 * 4)

        // Rotated 90 deg CW (.right) into 2x4 portrait output: top half must be Red, bottom half must be Green
        let dstDesc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .bgra8Unorm,
            width: 2,
            height: 4,
            mipmapped: false
        )
        dstDesc.storageMode = .shared
        dstDesc.usage = [.renderTarget, .shaderRead]
        let dstTex = try XCTUnwrap(engine.device.makeTexture(descriptor: dstDesc))

        engine.renderToTexture(
            sourceTexture: srcTex,
            lutTexture: nil,
            lutSize: 0,
            intensity: 0,
            orientation: .right,
            destinationTexture: dstTex
        )

        var outBGRA = [UInt8](repeating: 0, count: 2 * 4 * 4)
        dstTex.getBytes(&outBGRA, bytesPerRow: 2 * 4, from: MTLRegionMake2D(0, 0, 2, 4), mipmapLevel: 0)

        // Top row (y=0, x=0): BGRA -> B=0, G=0, R=255
        XCTAssertGreaterThan(outBGRA[2], 240, "Top half after 90 CW should be Red")
        XCTAssertLessThan(outBGRA[1], 15, "Top half green channel should be near 0")
        // Bottom row (y=3, x=0): BGRA -> B=0, G=255, R=0
        let bottomIdx = (3 * 2 + 0) * 4
        XCTAssertGreaterThan(outBGRA[bottomIdx + 1], 240, "Bottom half after 90 CW should be Green")
        XCTAssertLessThan(outBGRA[bottomIdx + 2], 15, "Bottom half red channel should be near 0")
    }
}
