import Photos
import PhotosUI
import SolarIcons
import SwiftUI
import UIKit
import UniformTypeIdentifiers

// MARK: - Status Strip (Non-Color-Only Semantic Feedback)

struct DarkroomStatusStrip: View {
    let status: StudioStatus

    private var solarIcon: SolarIcon {
        switch status.tone {
        case .info: return .infoCircleLinear
        case .loading: return .infoCircleLinear
        case .success: return .checkCircleLinear
        case .error: return .dangerTriangleLinear
        }
    }

    private var accentColor: Color {
        switch status.tone {
        case .info: return DarkroomTheme.textSecondary
        case .loading: return DarkroomTheme.accentAmber
        case .success: return DarkroomTheme.successGreen
        case .error: return DarkroomTheme.errorRed
        }
    }

    var body: some View {
        HStack(spacing: 8) {
            if status.tone == .loading {
                ProgressView()
                    .tint(DarkroomTheme.accentAmber)
                    .scaleEffect(0.85)
            } else {
                StudioIcon(icon: solarIcon, size: 18, color: accentColor, strokeWidth: 1.7)
            }
            Text(status.message)
                .font(.footnote)
                .foregroundStyle(status.tone == .error ? DarkroomTheme.errorRed : DarkroomTheme.textSecondary)
                .lineLimit(2)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(DarkroomTheme.bgSurface)
        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
        .overlay(
            RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                .stroke(status.tone == .error ? DarkroomTheme.errorRed.opacity(0.65) : DarkroomTheme.borderSubtle, lineWidth: 1)
        )
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Before / After Monitor Canvas (Accessible + 44pt Thumb Handle)

struct BeforeAfterMonitor: View {
    let beforeImage: UIImage
    let afterImage: UIImage
    @Binding var splitRatio: CGFloat
    var isRendering: Bool = false

    var body: some View {
        GeometryReader { geo in
            let clampedRatio = min(max(splitRatio, 0.05), 0.95)
            let dividerX = geo.size.width * clampedRatio

            ZStack(alignment: .leading) {
                Color.black

                Image(uiImage: afterImage)
                    .resizable()
                    .scaledToFit()
                    .frame(width: geo.size.width, height: geo.size.height)

                Image(uiImage: beforeImage)
                    .resizable()
                    .scaledToFit()
                    .frame(width: geo.size.width, height: geo.size.height)
                    .mask(
                        HStack(spacing: 0) {
                            Rectangle().frame(width: max(0, dividerX))
                            Spacer(minLength: 0)
                        }
                    )

                // Hairline divider
                Rectangle()
                    .fill(DarkroomTheme.textPrimary)
                    .frame(width: 2, height: geo.size.height)
                    .offset(x: dividerX - 1)
                    .shadow(color: Color.black.opacity(0.65), radius: 2)

                // 44pt tactile grab handle
                ZStack {
                    Circle()
                        .fill(DarkroomTheme.bgCanvas.opacity(0.92))
                        .frame(width: 34, height: 34)
                        .overlay(
                            Circle()
                                .stroke(DarkroomTheme.accentAmber, lineWidth: 1.5)
                        )
                        .shadow(color: Color.black.opacity(0.55), radius: 4, y: 1)
                    HStack(spacing: 0) {
                        StudioIcon(icon: .altArrowLeftLinear, size: 13, color: DarkroomTheme.textPrimary, strokeWidth: 2.0)
                        StudioIcon(icon: .altArrowRightLinear, size: 13, color: DarkroomTheme.textPrimary, strokeWidth: 2.0)
                    }
                }
                .frame(width: DarkroomTheme.minTapHeight, height: DarkroomTheme.minTapHeight)
                .position(x: dividerX, y: geo.size.height * 0.5)
                .accessibilityHidden(true)

                // High-contrast scrim labels for Before / After
                VStack {
                    HStack {
                        monitorScrimTag("Sebelum")
                        Spacer()
                        if isRendering {
                            HStack(spacing: 6) {
                                ProgressView()
                                    .tint(DarkroomTheme.accentAmber)
                                    .scaleEffect(0.75)
                                Text("Merender")
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(DarkroomTheme.textPrimary)
                            }
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(DarkroomTheme.bgCanvas.opacity(0.84))
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                        }
                        Spacer()
                        monitorScrimTag("Sesudah")
                    }
                    .padding(10)
                    Spacer()
                }
            }
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        let next = min(max(value.location.x / max(geo.size.width, 1), 0.05), 0.95)
                        splitRatio = next
                    }
            )
        }
        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius))
        .overlay(
            RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius)
                .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
        )
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Monitor perbandingan Sebelum dan Sesudah LUT")
        .accessibilityValue("\(Int((splitRatio * 100).rounded())) persen area Sebelum")
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment:
                splitRatio = min(splitRatio + 0.1, 0.95)
            case .decrement:
                splitRatio = max(splitRatio - 0.1, 0.05)
            @unknown default:
                break
            }
        }
    }

    private func monitorScrimTag(_ label: String) -> some View {
        Text(label)
            .font(.caption2.weight(.semibold))
            .foregroundStyle(DarkroomTheme.textPrimary)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(DarkroomTheme.bgCanvas.opacity(0.84))
            .clipShape(RoundedRectangle(cornerRadius: 6))
    }
}

// MARK: - Reusable LUT Control Deck

struct LutControlDeck: View {
    @ObservedObject var lutController: StudioLutController
    var isDisabled: Bool = false
    var onLutChanged: (StudioStatus?) -> Void

    @State private var isImportingCube = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .firstTextBaseline) {
                Text("Profil 3D LUT")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(DarkroomTheme.textPrimary)
                Spacer()
                Text(lutController.readoutSummary)
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(DarkroomTheme.textSecondary)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    lutChip(
                        title: "Asli",
                        isSelected: lutController.selection == .original
                    ) {
                        lutController.selectOriginal()
                        onLutChanged(StudioStatus(tone: .info, message: "Menampilkan warna asli tanpa LUT."))
                    }

                    lutChip(
                        title: "Eterna Cinema",
                        isSelected: lutController.selection == .eterna
                    ) {
                        let status = lutController.loadEterna()
                        onLutChanged(status)
                    }

                    lutChip(
                        title: "Classic Chrome",
                        isSelected: lutController.selection == .classicChrome
                    ) {
                        let status = lutController.loadClassicChrome()
                        onLutChanged(status)
                    }

                    if case .custom(let customName) = lutController.selection {
                        lutChip(
                            title: customName,
                            isSelected: true
                        ) {
                            onLutChanged(nil)
                        }
                    }

                    Button {
                        isImportingCube = true
                    } label: {
                        HStack(spacing: 6) {
                            StudioIcon(icon: .addFolderLinear, size: 17, color: DarkroomTheme.accentAmber, strokeWidth: 1.7)
                            Text("Muat .cube")
                                .font(.subheadline.weight(.medium))
                        }
                        .foregroundStyle(DarkroomTheme.accentAmber)
                        .padding(.horizontal, 14)
                        .frame(minHeight: DarkroomTheme.minTapHeight)
                        .background(DarkroomTheme.bgRaised)
                        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                        .overlay(
                            RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                                .stroke(DarkroomTheme.accentAmber, lineWidth: 1)
                        )
                    }
                    .disabled(isDisabled)
                    .accessibilityLabel("Muat file LUT .cube dari penyimpanan lokal")
                }
            }

            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("Intensitas LUT")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(DarkroomTheme.textPrimary)
                    Spacer()
                    Text("\(Int((lutController.intensity * 100).rounded()))%")
                        .font(.subheadline.monospacedDigit().weight(.semibold))
                        .foregroundStyle(DarkroomTheme.accentAmber)
                }

                Slider(value: $lutController.intensity, in: 0.0...1.0, step: 0.01)
                    .tint(DarkroomTheme.accentAmber)
                    .disabled(isDisabled || lutController.selection.isOriginal)
                    .accessibilityLabel("Intensitas LUT")
                    .accessibilityValue("\(Int((lutController.intensity * 100).rounded())) persen")
                    .onChange(of: lutController.intensity) { _ in
                        onLutChanged(nil)
                    }
            }
        }
        .padding(14)
        .background(DarkroomTheme.bgSurface)
        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius))
        .overlay(
            RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius)
                .stroke(DarkroomTheme.borderSubtle, lineWidth: 1)
        )
        .fileImporter(
            isPresented: $isImportingCube,
            allowedContentTypes: StudioLutController.cubeAllowedTypes,
            allowsMultipleSelection: false
        ) { result in
            switch result {
            case .success(let urls):
                guard let url = urls.first else { return }
                let status = lutController.loadCustomCube(url: url)
                onLutChanged(status)
            case .failure(let error):
                onLutChanged(StudioStatus(tone: .error, message: "Gagal memilih file .cube: \(error.localizedDescription)"))
            }
        }
    }

    private func lutChip(title: String, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if isSelected {
                    StudioIcon(icon: .checkLinear, size: 14, color: DarkroomTheme.accentInk, strokeWidth: 2.2)
                }
                Text(title)
                    .font(.subheadline.weight(isSelected ? .semibold : .medium))
                    .lineLimit(1)
            }
            .foregroundStyle(isSelected ? DarkroomTheme.accentInk : DarkroomTheme.textPrimary)
            .padding(.horizontal, 14)
            .frame(minHeight: DarkroomTheme.minTapHeight)
            .background(isSelected ? DarkroomTheme.accentAmber : DarkroomTheme.bgRaised)
            .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
            .overlay(
                RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                    .stroke(isSelected ? DarkroomTheme.accentAmber : DarkroomTheme.borderStrong, lineWidth: 1)
            )
        }
        .disabled(isDisabled)
        .accessibilityAddTraits(isSelected ? [.isSelected] : [])
    }
}

// MARK: - Shared Media Picker Sheet (iOS 16+ PHPickerViewController)

enum StudioPickedMedia {
    case image(UIImage)
    case video(URL)
}

enum StudioPickerError: LocalizedError {
    case cancelled
    case unreadable

    var errorDescription: String? {
        switch self {
        case .cancelled:
            return "Pemilihan media dibatalkan."
        case .unreadable:
            return "Media yang dipilih tidak dapat dibaca."
        }
    }
}

struct StudioMediaPickerSheet: UIViewControllerRepresentable {
    let filter: PHPickerFilter
    let onComplete: (Result<StudioPickedMedia, Error>) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(filter: filter, onComplete: onComplete)
    }

    func makeUIViewController(context: Context) -> PHPickerViewController {
        var config = PHPickerConfiguration(photoLibrary: .shared())
        config.selectionLimit = 1
        config.filter = filter
        config.preferredAssetRepresentationMode = .current
        let picker = PHPickerViewController(configuration: config)
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_ uiViewController: PHPickerViewController, context: Context) {}

    final class Coordinator: NSObject, PHPickerViewControllerDelegate {
        let filter: PHPickerFilter
        let onComplete: (Result<StudioPickedMedia, Error>) -> Void

        init(filter: PHPickerFilter, onComplete: @escaping (Result<StudioPickedMedia, Error>) -> Void) {
            self.filter = filter
            self.onComplete = onComplete
        }

        func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
            guard let provider = results.first?.itemProvider else {
                DispatchQueue.main.async {
                    self.onComplete(.failure(StudioPickerError.cancelled))
                }
                return
            }

            if filter == .videos || provider.hasItemConformingToTypeIdentifier(UTType.movie.identifier) {
                provider.loadFileRepresentation(forTypeIdentifier: UTType.movie.identifier) { url, error in
                    if let error {
                        DispatchQueue.main.async { self.onComplete(.failure(error)) }
                        return
                    }
                    guard let url else {
                        DispatchQueue.main.async { self.onComplete(.failure(StudioPickerError.unreadable)) }
                        return
                    }
                    let copyURL = FileManager.default.temporaryDirectory
                        .appendingPathComponent("Picked_\(UUID().uuidString)_\(url.lastPathComponent)")
                    do {
                        try? FileManager.default.removeItem(at: copyURL)
                        try FileManager.default.copyItem(at: url, to: copyURL)
                        DispatchQueue.main.async {
                            self.onComplete(.success(.video(copyURL)))
                        }
                    } catch {
                        DispatchQueue.main.async { self.onComplete(.failure(error)) }
                    }
                }
            } else if provider.canLoadObject(ofClass: UIImage.self) {
                provider.loadObject(ofClass: UIImage.self) { object, error in
                    if let error {
                        DispatchQueue.main.async { self.onComplete(.failure(error)) }
                        return
                    }
                    if let image = object as? UIImage {
                        DispatchQueue.main.async { self.onComplete(.success(.image(image))) }
                    } else {
                        DispatchQueue.main.async { self.onComplete(.failure(StudioPickerError.unreadable)) }
                    }
                }
            } else {
                DispatchQueue.main.async {
                    self.onComplete(.failure(StudioPickerError.unreadable))
                }
            }
        }
    }
}

// MARK: - Media & System Helpers

enum StudioMediaHelpers {
    static func formatTime(_ seconds: Double) -> String {
        guard seconds.isFinite && seconds >= 0 else { return "0:00" }
        let total = Int(seconds.rounded())
        let mins = total / 60
        let secs = total % 60
        return String(format: "%d:%02d", mins, secs)
    }

    static func scaleDownIfNeeded(_ image: UIImage, maxDimension: CGFloat) -> UIImage {
        let maxSide = max(image.size.width, image.size.height)
        guard maxSide > maxDimension else { return image }
        let scale = maxDimension / maxSide
        let newSize = CGSize(
            width: max(1, (image.size.width * scale).rounded()),
            height: max(1, (image.size.height * scale).rounded())
        )
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1.0
        let renderer = UIGraphicsImageRenderer(size: newSize, format: format)
        return renderer.image { _ in
            image.draw(in: CGRect(origin: .zero, size: newSize))
        }
    }

    static func saveImageToPhotos(_ image: UIImage, completion: @escaping (Bool, String) -> Void) {
        DispatchQueue.global(qos: .userInitiated).async {
            guard let jpegData = image.jpegData(compressionQuality: 0.94) else {
                DispatchQueue.main.async {
                    completion(false, "Gagal mengompresi gambar ke JPEG.")
                }
                return
            }

            PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
                guard status == .authorized || status == .limited else {
                    DispatchQueue.main.async {
                        completion(false, "Izin simpan galeri ditolak. Aktifkan di Pengaturan.")
                    }
                    return
                }
                PHPhotoLibrary.shared().performChanges({
                    let request = PHAssetCreationRequest.forAsset()
                    let options = PHAssetResourceCreationOptions()
                    options.uniformTypeIdentifier = UTType.jpeg.identifier
                    request.addResource(with: .photo, data: jpegData, options: options)
                }) { success, error in
                    DispatchQueue.main.async {
                        if success {
                            completion(true, "Gambar hasil LUT berhasil disimpan ke Galeri.")
                        } else {
                            completion(false, "Gagal menyimpan gambar: \(error?.localizedDescription ?? "Kesalahan tidak diketahui")")
                        }
                    }
                }
            }
        }
    }

    static func openPhotosApp() {
        if let url = URL(string: "photos-redirect://") {
            UIApplication.shared.open(url)
        }
    }

    static func openAppSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) {
            UIApplication.shared.open(url)
        }
    }

    /// Honest color calibration card for testing LUTs before loading a gallery photo.
    static func makeCalibrationImage() -> UIImage {
        let size = CGSize(width: 960, height: 640)
        let renderer = UIGraphicsImageRenderer(size: size)
        return renderer.image { ctx in
            let colors = [
                UIColor(red: 0.11, green: 0.21, blue: 0.34, alpha: 1).cgColor,
                UIColor(red: 0.78, green: 0.50, blue: 0.34, alpha: 1).cgColor,
                UIColor(red: 0.94, green: 0.86, blue: 0.75, alpha: 1).cgColor
            ]
            let space = CGColorSpaceCreateDeviceRGB()
            if let gradient = CGGradient(colorsSpace: space, colors: colors as CFArray, locations: [0.0, 0.55, 1.0]) {
                ctx.cgContext.drawLinearGradient(
                    gradient,
                    start: .zero,
                    end: CGPoint(x: size.width, y: size.height),
                    options: []
                )
            }
            // Add neutral grayscale & skin/primary reference swatches at bottom edge
            let swatches: [UIColor] = [
                UIColor(white: 0.12, alpha: 1),
                UIColor(white: 0.36, alpha: 1),
                UIColor(white: 0.64, alpha: 1),
                UIColor(white: 0.88, alpha: 1),
                UIColor(red: 0.78, green: 0.56, blue: 0.44, alpha: 1),
                UIColor(red: 0.26, green: 0.48, blue: 0.62, alpha: 1),
                UIColor(red: 0.32, green: 0.56, blue: 0.38, alpha: 1),
                UIColor(red: 0.76, green: 0.28, blue: 0.24, alpha: 1)
            ]
            let swatchW = size.width / CGFloat(swatches.count)
            let swatchH: CGFloat = 72
            for (idx, color) in swatches.enumerated() {
                color.setFill()
                ctx.fill(CGRect(x: CGFloat(idx) * swatchW, y: size.height - swatchH, width: swatchW, height: swatchH))
            }
        }
    }
}
