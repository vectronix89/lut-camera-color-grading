import CoreGraphics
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
}
