import Foundation
import Metal
import simd
import SwiftUI
import UniformTypeIdentifiers

enum DarkroomTheme {
    // Verified WCAG AA darkroom surfaces (see DESIGN.md)
    static let bgCanvas = Color(hex: 0x0E0F12)
    static let bgSurface = Color(hex: 0x17191E)
    static let bgRaised = Color(hex: 0x22252D)

    // Non-text interactive border (>= 3.92:1 on all darkroom surfaces)
    static let borderStrong = Color(hex: 0x788194)
    static let borderSubtle = Color(hex: 0x353A46)

    // Text hierarchy (>= 7.53:1 on all darkroom surfaces)
    static let textPrimary = Color(hex: 0xF3F4F6)
    static let textSecondary = Color(hex: 0xB0B6C3)

    // Deliberate cinema amber accent (8.60:1 on #0E0F12; #0E0F12 ink on amber is 8.60:1)
    static let accentAmber = Color(hex: 0xE5A03B)
    static let accentInk = Color(hex: 0x0E0F12)

    // Semantic feedback
    static let recordRed = Color(hex: 0xC81E1E)
    static let errorRed = Color(hex: 0xF87171)
    static let successGreen = Color(hex: 0x34D399)

    // Deliberate radius hierarchy (R-11)
    static let viewportRadius: CGFloat = 16
    static let cardRadius: CGFloat = 12
    static let chipRadius: CGFloat = 8

    // Minimum tap target height (R-03)
    static let minTapHeight: CGFloat = 44
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}

enum StatusTone: Equatable {
    case info
    case loading
    case success
    case error
}

struct StudioStatus: Equatable {
    let tone: StatusTone
    let message: String
}

enum ActiveLutSelection: Equatable {
    case original
    case eterna
    case classicChrome
    case custom(String)

    var displayTitle: String {
        switch self {
        case .original: return "Asli"
        case .eterna: return "Eterna Cinema"
        case .classicChrome: return "Classic Chrome"
        case .custom(let name): return name
        }
    }

    var isOriginal: Bool {
        if case .original = self { return true }
        return false
    }
}

final class StudioLutController: ObservableObject {
    @Published var selection: ActiveLutSelection = .eterna
    @Published var intensity: Double = 0.85
    @Published var activeLutSize: Int = 33
    @Published var activeDomainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0)
    @Published var activeDomainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1)
    @Published var activeLutTexture: MTLTexture?
    @Published var lastError: String?

    let engine: MetalLutEngine?

    static var cubeAllowedTypes: [UTType] {
        var types: [UTType] = []
        if let cube = UTType(filenameExtension: "cube") {
            types.append(cube)
        }
        types.append(.data)
        types.append(.plainText)
        return types
    }

    init(engine: MetalLutEngine? = MetalLutEngine()) {
        self.engine = engine
        loadEterna()
    }

    var readoutSummary: String {
        if selection.isOriginal || activeLutTexture == nil {
            return "Asli (tanpa LUT)"
        }
        let pct = Int((intensity * 100).rounded())
        return "\(selection.displayTitle) (\(activeLutSize)^3, \(pct)%)"
    }

    func selectOriginal() {
        selection = .original
        activeLutTexture = nil
        activeDomainMin = SIMD3<Float>(0, 0, 0)
        activeDomainMax = SIMD3<Float>(1, 1, 1)
        lastError = nil
    }

    @discardableResult
    func loadEterna() -> StudioStatus {
        guard let url = BundledLutProvider.eternaCubeURL() else {
            let msg = "File preset eterna_sample_33.cube tidak ditemukan."
            lastError = msg
            return StudioStatus(tone: .error, message: msg)
        }
        return loadBundled(url: url, selection: .eterna, defaultIntensity: nil)
    }

    @discardableResult
    func loadClassicChrome() -> StudioStatus {
        guard let url = BundledLutProvider.classicChromeCubeURL() else {
            let msg = "File preset classic_chrome_33.cube tidak ditemukan."
            lastError = msg
            return StudioStatus(tone: .error, message: msg)
        }
        return loadBundled(url: url, selection: .classicChrome, defaultIntensity: 0.80)
    }

    @discardableResult
    func loadCustomCube(url: URL) -> StudioStatus {
        do {
            let parsed = try CubeLutParser.parse(url: url)
            guard let tex = engine?.makeLutTexture(from: parsed) else {
                let msg = "Gagal membuat tekstur Metal 3D LUT (\(parsed.size)^3)."
                lastError = msg
                return StudioStatus(tone: .error, message: msg)
            }
            selection = .custom(parsed.title)
            activeLutSize = parsed.size
            activeDomainMin = parsed.domainMin
            activeDomainMax = parsed.domainMax
            activeLutTexture = tex
            if intensity < 0.05 {
                intensity = 0.85
            }
            lastError = nil
            return StudioStatus(tone: .success, message: "LUT lokal aktif: \(parsed.title) (\(parsed.size)^3)")
        } catch {
            let msg = "Gagal memuat file .cube: \(error.localizedDescription)"
            lastError = msg
            return StudioStatus(tone: .error, message: msg)
        }
    }

    func applyToImage(_ image: UIImage) -> UIImage {
        if selection.isOriginal || activeLutTexture == nil || intensity <= 0.0001 {
            return image
        }
        return engine?.apply(
            lutTexture: activeLutTexture,
            lutSize: activeLutSize,
            intensity: Float(intensity),
            domainMin: activeDomainMin,
            domainMax: activeDomainMax,
            to: image
        ) ?? image
    }

    private func loadBundled(
        url: URL,
        selection targetSelection: ActiveLutSelection,
        defaultIntensity: Double?
    ) -> StudioStatus {
        do {
            let parsed = try CubeLutParser.parse(url: url)
            guard let tex = engine?.makeLutTexture(from: parsed) else {
                let msg = "Mesin Metal belum siap memuat tekstur LUT."
                lastError = msg
                return StudioStatus(tone: .error, message: msg)
            }
            selection = targetSelection
            if let defaultIntensity {
                intensity = defaultIntensity
            }
            activeLutSize = parsed.size
            activeDomainMin = parsed.domainMin
            activeDomainMax = parsed.domainMax
            activeLutTexture = tex
            lastError = nil
            return StudioStatus(tone: .info, message: "Preset aktif: \(targetSelection.displayTitle) (\(parsed.size)^3)")
        } catch {
            let msg = "Gagal memuat preset LUT: \(error.localizedDescription)"
            lastError = msg
            return StudioStatus(tone: .error, message: msg)
        }
    }
}
