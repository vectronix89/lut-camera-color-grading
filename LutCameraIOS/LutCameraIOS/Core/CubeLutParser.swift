import Foundation
import simd

struct CubeLutData: Sendable {
    let title: String
    let size: Int
    let domainMin: SIMD3<Float>
    let domainMax: SIMD3<Float>
    /// RGBA16Float or RGBA8Unorm linear buffer laid out with R fastest, then G, then B.
    let rgbaValues: [Float]
}

enum CubeLutError: LocalizedError {
    case emptyFile
    case missingSize
    case invalidSize(Int)
    case invalidRow(line: Int, content: String)
    case entryCountMismatch(expected: Int, actual: Int)

    var errorDescription: String? {
        switch self {
        case .emptyFile:
            return "File .cube kosong."
        case .missingSize:
            return "Header LUT_3D_SIZE tidak ditemukan pada file .cube."
        case .invalidSize(let size):
            return "Ukuran LUT_3D_SIZE tidak valid: \(size)."
        case .invalidRow(let line, let content):
            return "Baris \(line) tidak valid: \(content)"
        case .entryCountMismatch(let expected, let actual):
            return "Jumlah data RGB tidak cocok (ekspektasi \(expected), ditemukan \(actual))."
        }
    }
}

enum CubeLutParser {
    static func parse(url: URL) throws -> CubeLutData {
        let accessed = url.startAccessingSecurityScopedResource()
        defer {
            if accessed { url.stopAccessingSecurityScopedResource() }
        }
        let text = try String(contentsOf: url, encoding: .utf8)
        return try parse(text: text)
    }

    static func parse(text: String) throws -> CubeLutData {
        let cleanedText = text.hasPrefix("\u{FEFF}") ? String(text.dropFirst()) : text
        let rawLines = cleanedText.components(separatedBy: .newlines)
        guard !rawLines.isEmpty else { throw CubeLutError.emptyFile }

        var title = "Custom 3D LUT"
        var lutSize: Int?
        var domainMin = SIMD3<Float>(0, 0, 0)
        var domainMax = SIMD3<Float>(1, 1, 1)
        var rgba: [Float] = []

        for (index, rawLine) in rawLines.enumerated() {
            let withoutComment = rawLine.split(separator: "#", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init) ?? rawLine
            let line = withoutComment.trimmingCharacters(in: .whitespacesAndNewlines)
            if line.isEmpty { continue }

            if line.hasPrefix("TITLE") {
                title = line
                    .replacingOccurrences(of: "TITLE", with: "")
                    .trimmingCharacters(in: CharacterSet(charactersIn: " \""))
                if title.isEmpty { title = "Custom 3D LUT" }
                continue
            }

            if line.hasPrefix("LUT_3D_SIZE") {
                let parts = line.split(whereSeparator: \.isWhitespace)
                guard parts.count == 2, let parsedSize = Int(parts[1]), parsedSize >= 2 else {
                    throw CubeLutError.invalidRow(line: index + 1, content: line)
                }
                lutSize = parsedSize
                rgba.reserveCapacity(parsedSize * parsedSize * parsedSize * 4)
                continue
            }

            if line.hasPrefix("DOMAIN_MIN") {
                let parts = line.split(whereSeparator: \.isWhitespace)
                if parts.count == 4,
                   let x = Float(parts[1]), let y = Float(parts[2]), let z = Float(parts[3]) {
                    domainMin = SIMD3<Float>(x, y, z)
                }
                continue
            }

            if line.hasPrefix("DOMAIN_MAX") {
                let parts = line.split(whereSeparator: \.isWhitespace)
                if parts.count == 4,
                   let x = Float(parts[1]), let y = Float(parts[2]), let z = Float(parts[3]) {
                    domainMax = SIMD3<Float>(x, y, z)
                }
                continue
            }

            if line.hasPrefix("LUT_3D_INPUT_RANGE") || line.hasPrefix("LUT_1D_INPUT_RANGE") {
                continue
            }

            let parts = line.split(whereSeparator: \.isWhitespace)
            guard parts.count == 3,
                  let r = Float(parts[0]),
                  let g = Float(parts[1]),
                  let b = Float(parts[2]) else {
                throw CubeLutError.invalidRow(line: index + 1, content: line)
            }
            rgba.append(min(max(r, 0), 1))
            rgba.append(min(max(g, 0), 1))
            rgba.append(min(max(b, 0), 1))
            rgba.append(1.0)
        }

        guard let size = lutSize else { throw CubeLutError.missingSize }
        let expected = size * size * size
        let actual = rgba.count / 4
        guard actual == expected else {
            throw CubeLutError.entryCountMismatch(expected: expected, actual: actual)
        }

        return CubeLutData(
            title: title,
            size: size,
            domainMin: domainMin,
            domainMax: domainMax,
            rgbaValues: rgba
        )
    }
}
