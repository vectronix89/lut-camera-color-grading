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
}
