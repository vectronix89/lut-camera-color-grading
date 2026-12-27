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
    case unsupported1DLutOnly(Int)
    case missingSize
    case invalidSize(Int)
    case invalidRow(line: Int, content: String)
    case entryCountMismatch(expected: Int, actual: Int)
    case unreadableEncoding

    var errorDescription: String? {
        switch self {
        case .emptyFile:
            return "File .cube kosong."
        case .unsupported1DLutOnly(let size):
            return "File ini adalah 1D LUT (LUT_1D_SIZE \(size)). Aplikasi membutuhkan 3D LUT (.cube)."
        case .missingSize:
            return "Header LUT_3D_SIZE tidak ditemukan pada file .cube."
        case .invalidSize(let size):
            return "Ukuran LUT_3D_SIZE tidak valid: \(size)."
        case .invalidRow(let line, let content):
            return "Baris \(line) tidak valid: \(content)"
        case .entryCountMismatch(let expected, let actual):
            return "Jumlah data RGB tidak cocok (ekspektasi \(expected), ditemukan \(actual))."
        case .unreadableEncoding:
            return "Encoding teks file .cube tidak dapat dibaca."
        }
    }
}

enum CubeLutParser {
    static func parse(url: URL) throws -> CubeLutData {
        let accessed = url.startAccessingSecurityScopedResource()
        defer {
            if accessed { url.stopAccessingSecurityScopedResource() }
        }
        let data = try Data(contentsOf: url)
        let text = try decodeText(from: data)
        let fallbackTitle = url.deletingPathExtension().lastPathComponent
        let parsed = try parse(text: text)
        if parsed.title == "Custom 3D LUT" && !fallbackTitle.isEmpty {
            return CubeLutData(
                title: fallbackTitle,
                size: parsed.size,
                domainMin: parsed.domainMin,
                domainMax: parsed.domainMax,
                rgbaValues: parsed.rgbaValues
            )
        }
        return parsed
    }

    private static func decodeText(from data: Data) throws -> String {
        if data.count >= 2 {
            let b0 = data[data.startIndex]
            let b1 = data[data.index(after: data.startIndex)]
            if b0 == 0xFF && b1 == 0xFE, let decoded = String(data: data, encoding: .utf16LittleEndian) {
                return decoded
            }
            if b0 == 0xFE && b1 == 0xFF, let decoded = String(data: data, encoding: .utf16BigEndian) {
                return decoded
            }
        }
        let encodings: [String.Encoding] = [
            .utf8,
            .windowsCP1252,
            .isoLatin1,
            .macOSRoman
        ]
        for encoding in encodings {
            if let decoded = String(data: data, encoding: encoding) {
                return decoded
            }
        }
        throw CubeLutError.unreadableEncoding
    }

    static func parse(text: String) throws -> CubeLutData {
        let cleanedText = text.hasPrefix("\u{FEFF}") ? String(text.dropFirst()) : text
        let rawLines = cleanedText.components(separatedBy: .newlines)
        guard !rawLines.isEmpty else { throw CubeLutError.emptyFile }

        var title = "Custom 3D LUT"
        var lutSize: Int?
        var lut1DSize: Int?
        var domainMin = SIMD3<Float>(0, 0, 0)
        var domainMax = SIMD3<Float>(1, 1, 1)
        var rgba: [Float] = []

        for (index, rawLine) in rawLines.enumerated() {
            let withoutComment = rawLine.split(separator: "#", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init) ?? rawLine
            let line = withoutComment.trimmingCharacters(in: .whitespacesAndNewlines)
            if line.isEmpty { continue }

            let upper = line.uppercased()

            if upper.hasPrefix("TITLE") {
                let rest = String(line.dropFirst(5))
                    .trimmingCharacters(in: CharacterSet(charactersIn: " \t\"'"))
                if !rest.isEmpty { title = rest }
                continue
            }

            if upper.hasPrefix("LUT_3D_SIZE") {
                let parts = line.split(whereSeparator: \.isWhitespace)
                guard parts.count >= 2, let parsedSize = Int(parts[1]), parsedSize >= 2 else {
                    throw CubeLutError.invalidRow(line: index + 1, content: line)
                }
                lutSize = parsedSize
                rgba.reserveCapacity(parsedSize * parsedSize * parsedSize * 4)
                continue
            }

            if upper.hasPrefix("LUT_1D_SIZE") {
                let parts = line.split(whereSeparator: \.isWhitespace)
                if parts.count >= 2, let parsed1D = Int(parts[1]), parsed1D >= 2 {
                    lut1DSize = parsed1D
                }
                continue
            }

            if upper.hasPrefix("DOMAIN_MIN") {
                let parts = line.split(whereSeparator: \.isWhitespace)
                if parts.count >= 4,
                   let x = Float(parts[1]), let y = Float(parts[2]), let z = Float(parts[3]) {
                    domainMin = SIMD3<Float>(x, y, z)
                }
                continue
            }

            if upper.hasPrefix("DOMAIN_MAX") {
                let parts = line.split(whereSeparator: \.isWhitespace)
                if parts.count >= 4,
                   let x = Float(parts[1]), let y = Float(parts[2]), let z = Float(parts[3]) {
                    domainMax = SIMD3<Float>(x, y, z)
                }
                continue
            }

            let parts = line.split(whereSeparator: \.isWhitespace)
            guard let firstToken = parts.first else { continue }

            // Skip non-numeric metadata keywords (e.g. CREATED_BY, COPYRIGHT, LUT_3D_INPUT_RANGE, etc.)
            if Float(firstToken) == nil {
                continue
            }

            guard parts.count >= 3,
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

        guard let size = lutSize else {
            if let size1D = lut1DSize {
                throw CubeLutError.unsupported1DLutOnly(size1D)
            }
            throw CubeLutError.missingSize
        }

        let expected = size * size * size
        let actual = rgba.count / 4
        if actual == expected {
            return CubeLutData(
                title: title,
                size: size,
                domainMin: domainMin,
                domainMax: domainMax,
                rgbaValues: rgba
            )
        }

        // Handle combined 1D shaper + 3D LUT files where 1D entries precede 3D entries
        if let size1D = lut1DSize, actual == size1D + expected {
            let trimmed = Array(rgba.dropFirst(size1D * 4))
            return CubeLutData(
                title: title,
                size: size,
                domainMin: domainMin,
                domainMax: domainMax,
                rgbaValues: trimmed
            )
        }

        throw CubeLutError.entryCountMismatch(expected: expected, actual: actual)
    }
}
