import Photos
import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

struct LutGradingView: View {
    @State private var selectedItem: PhotosPickerItem?
    @State private var selectedVideoItem: PhotosPickerItem?
    @State private var originalImage: UIImage = LutGradingView.makeSampleGradientImage()
    @State private var gradedImage: UIImage = LutGradingView.makeSampleGradientImage()

    @State private var activePresetName: String = "Eterna Cinema"
    @State private var intensity: Double = 0.85
    @State private var splitRatio: CGFloat = 0.5
    @State private var statusMessage: String = "Memuat preset Eterna Cinema..."
    @State private var isImportingCube: Bool = false
    @State private var isLiveCameraMode: Bool = false
    @State private var isExportingVideo: Bool = false
    @State private var exportProgress: Float = 0.0

    @State private var engine = MetalLutEngine()
    @StateObject private var cameraManager = LiveCameraManager()
    @State private var activeLutTexture: MTLTexture?
    @State private var activeLutSize: Int = 33

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    if isLiveCameraMode {
                        LiveCameraMetalPreview(
                            engine: engine,
                            lutTexture: activePresetName == "Original" ? nil : activeLutTexture,
                            lutSize: activeLutSize,
                            intensity: Float(intensity),
                            cameraManager: cameraManager
                        )
                        .frame(height: 320)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16)
                                .stroke(Color.secondary.opacity(0.25), lineWidth: 1)
                        )
                    } else {
                        BeforeAfterSplitCanvas(
                            beforeImage: originalImage,
                            afterImage: gradedImage,
                            splitRatio: $splitRatio
                        )
                        .frame(height: 320)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16)
                                .stroke(Color.secondary.opacity(0.25), lineWidth: 1)
                        )
                    }

                    HStack {
                        Toggle("Live Camera (Metal)", isOn: $isLiveCameraMode)
                            .onChange(of: isLiveCameraMode) { enabled in
                                if enabled {
                                    cameraManager.requestAndStart()
                                } else {
                                    cameraManager.stop()
                                    renderCurrentImage()
                                }
                            }
                    }

                    Text(statusMessage)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, alignment: .leading)

                    if isExportingVideo {
                        VStack(alignment: .leading, spacing: 4) {
                            ProgressView(value: Double(exportProgress))
                            Text(String(format: "Mengekspor video... %.0f%%", exportProgress * 100))
                                .font(.caption.monospacedDigit())
                        }
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("LUT Intensity")
                                .font(.subheadline.weight(.medium))
                            Spacer()
                            Text(String(format: "%.0f%%", intensity * 100))
                                .font(.subheadline.monospacedDigit())
                        }
                        Slider(value: $intensity, in: 0.0...1.0, step: 0.01)
                            .onChange(of: intensity) { _ in
                                renderCurrentImage()
                            }
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            Button("Original") {
                                activePresetName = "Original"
                                activeLutTexture = nil
                                renderCurrentImage()
                                statusMessage = "Menampilkan gambar asli (tanpa LUT)."
                            }
                            .buttonStyle(.bordered)
                            .tint(activePresetName == "Original" ? .accentColor : .secondary)

                            Button("Eterna Cinema") {
                                loadBundledEterna()
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(activePresetName == "Eterna Cinema" ? .accentColor : .gray)

                            Button("Classic Chrome") {
                                loadBundledClassicChrome()
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(activePresetName == "Classic Chrome" ? .accentColor : .gray)

                            Button {
                                isImportingCube = true
                            } label: {
                                Label("Load .cube", systemImage: "doc.badge.plus")
                            }
                            .buttonStyle(.bordered)
                        }
                    }

                    HStack(spacing: 12) {
                        PhotosPicker(selection: $selectedItem, matching: .images) {
                            Label("Pilih Foto", systemImage: "photo.on.rectangle")
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.bordered)

                        Button {
                            saveGradedPhotoToLibrary()
                        } label: {
                            Label("Simpan Foto", systemImage: "square.and.arrow.down")
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                    }

                    PhotosPicker(selection: $selectedVideoItem, matching: .videos) {
                        Label("Export Video (.mp4)", systemImage: "film.stack")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .disabled(isExportingVideo)
                }
                .padding()
            }
            .navigationTitle("LUT Color Grading")
            .onAppear {
                loadBundledEterna()
            }
            .onDisappear {
                cameraManager.stop()
            }
            .onChange(of: selectedItem) { newItem in
                guard let newItem else { return }
                Task {
                    if let data = try? await newItem.loadTransferable(type: Data.self),
                       let loaded = UIImage(data: data) {
                        isLiveCameraMode = false
                        cameraManager.stop()
                        originalImage = loaded
                        renderCurrentImage()
                        statusMessage = "Foto galeri dimuat (\(Int(loaded.size.width))x\(Int(loaded.size.height)))."
                    }
                }
            }
            .onChange(of: selectedVideoItem) { newVideo in
                guard let newVideo else { return }
                Task {
                    do {
                        if let picked = try await newVideo.loadTransferable(type: PickedVideoMovie.self) {
                            exportVideoWithLut(sourceURL: picked.url)
                        }
                    } catch {
                        statusMessage = "Gagal memuat video: \(error.localizedDescription)"
                    }
                }
            }
            .fileImporter(
                isPresented: $isImportingCube,
                allowedContentTypes: [UTType(filenameExtension: "cube") ?? .data],
                allowsMultipleSelection: false
            ) { result in
                switch result {
                case .success(let urls):
                    guard let url = urls.first else { return }
                    loadExternalCube(url: url)
                case .failure(let error):
                    statusMessage = "Gagal memilih file .cube: \(error.localizedDescription)"
                }
            }
        }
    }

    private func exportVideoWithLut(sourceURL: URL) {
        isExportingVideo = true
        exportProgress = 0.0
        statusMessage = "Memproses video dengan 3D LUT..."

        let lutTex = activePresetName == "Original" ? nil : activeLutTexture
        VideoLutExporter.exportVideo(
            sourceURL: sourceURL,
            engine: engine,
            lutTexture: lutTex,
            lutSize: activeLutSize,
            intensity: Float(intensity),
            progressHandler: { pct in
                exportProgress = pct
            },
            completion: { result in
                switch result {
                case .success(let exportedURL):
                    VideoLutExporter.saveVideoToLibrary(fileURL: exportedURL) { saved, errMsg in
                        isExportingVideo = false
                        if saved {
                            statusMessage = "Video hasil LUT tersimpan ke Photos."
                        } else {
                            statusMessage = "Video selesai di-render tetapi gagal simpan ke Photos: \(errMsg ?? "-")"
                        }
                    }
                case .failure(let err):
                    isExportingVideo = false
                    statusMessage = "Export video gagal: \(err.localizedDescription)"
                }
            }
        )
    }

    private func loadBundledClassicChrome() {
        guard let url = BundledLutProvider.classicChromeCubeURL() else {
            statusMessage = "Resource classic_chrome_33.cube tidak ditemukan di bundle."
            return
        }
        do {
            let parsed = try CubeLutParser.parse(url: url)
            activePresetName = "Classic Chrome"
            intensity = 0.80
            activeLutSize = parsed.size
            activeLutTexture = engine?.makeLutTexture(from: parsed)
            renderCurrentImage()
            statusMessage = "Preset aktif: \(parsed.title) (\(parsed.size)^3)"
        } catch {
            statusMessage = "Error LUT: \(error.localizedDescription)"
        }
    }

    private func loadBundledEterna() {
        guard let url = BundledLutProvider.eternaCubeURL() else {
            statusMessage = "Resource eterna_sample_33.cube tidak ditemukan di bundle."
            return
        }
        do {
            let parsed = try CubeLutParser.parse(url: url)
            activePresetName = "Eterna Cinema"
            activeLutSize = parsed.size
            activeLutTexture = engine?.makeLutTexture(from: parsed)
            renderCurrentImage()
            statusMessage = "Preset aktif: \(parsed.title) (\(parsed.size)^3)"
        } catch {
            statusMessage = "Error LUT: \(error.localizedDescription)"
        }
    }

    private func loadExternalCube(url: URL) {
        do {
            let parsed = try CubeLutParser.parse(url: url)
            activePresetName = parsed.title
            activeLutSize = parsed.size
            activeLutTexture = engine?.makeLutTexture(from: parsed)
            renderCurrentImage()
            statusMessage = "Loaded .cube: \(parsed.title) (\(parsed.size)^3)"
        } catch {
            statusMessage = "Gagal memuat .cube: \(error.localizedDescription)"
        }
    }

    private func renderCurrentImage() {
        if activePresetName == "Original" || activeLutTexture == nil {
            gradedImage = originalImage
            return
        }
        gradedImage = engine?.apply(
            lutTexture: activeLutTexture,
            lutSize: activeLutSize,
            intensity: Float(intensity),
            to: originalImage
        ) ?? originalImage
    }

    private func saveGradedPhotoToLibrary() {
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
            guard status == .authorized || status == .limited else {
                DispatchQueue.main.async {
                    statusMessage = "Izin simpan foto ditolak di Settings."
                }
                return
            }
            PHPhotoLibrary.shared().performChanges({
                PHAssetChangeRequest.creationRequestForAsset(from: gradedImage)
            }) { success, error in
                DispatchQueue.main.async {
                    if success {
                        statusMessage = "Foto hasil grading berhasil disimpan ke Photos."
                    } else {
                        statusMessage = "Gagal menyimpan foto: \(error?.localizedDescription ?? "Unknown error")"
                    }
                }
            }
        }
    }

    private static func makeSampleGradientImage() -> UIImage {
        let size = CGSize(width: 900, height: 600)
        let renderer = UIGraphicsImageRenderer(size: size)
        return renderer.image { ctx in
            let colors = [
                UIColor(red: 0.12, green: 0.22, blue: 0.34, alpha: 1).cgColor,
                UIColor(red: 0.86, green: 0.56, blue: 0.38, alpha: 1).cgColor,
                UIColor(red: 0.96, green: 0.88, blue: 0.76, alpha: 1).cgColor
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
        }
    }
}

private struct PickedVideoMovie: Transferable {
    let url: URL
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { movie in
            SentTransferredFile(movie.url)
        } importing: { received in
            let copyURL = FileManager.default.temporaryDirectory
                .appendingPathComponent("Picked_\(UUID().uuidString)_\(received.file.lastPathComponent)")
            try? FileManager.default.removeItem(at: copyURL)
            try FileManager.default.copyItem(at: received.file, to: copyURL)
            return Self(url: copyURL)
        }
    }
}

private struct BeforeAfterSplitCanvas: View {
    let beforeImage: UIImage
    let afterImage: UIImage
    @Binding var splitRatio: CGFloat

    var body: some View {
        GeometryReader { geo in
            let dividerX = geo.size.width * splitRatio
            ZStack(alignment: .leading) {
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

                Rectangle()
                    .fill(Color.white)
                    .frame(width: 2, height: geo.size.height)
                    .offset(x: dividerX - 1)
                    .shadow(radius: 2)
            }
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        let clamped = min(max(value.location.x / max(geo.size.width, 1), 0.0), 1.0)
                        splitRatio = clamped
                    }
            )
        }
    }
}
