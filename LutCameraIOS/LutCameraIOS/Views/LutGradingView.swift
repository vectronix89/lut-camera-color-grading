import AVFoundation
import Photos
import PhotosUI
import simd
import SwiftUI
import UniformTypeIdentifiers

private enum ActiveMediaPicker: Identifiable {
    case image
    case video

    var id: Int { hashValue }
}

struct LutGradingView: View {
    @State private var originalImage: UIImage = LutGradingView.makeSampleGradientImage()
    @State private var gradedImage: UIImage = LutGradingView.makeSampleGradientImage()

    // LUT state
    @State private var activePresetName: String = "Eterna Cinema"
    @State private var isOriginalSelected: Bool = false
    @State private var intensity: Double = 0.85
    @State private var splitRatio: CGFloat = 0.5
    @State private var statusMessage: String = "Memuat preset Eterna Cinema..."
    @State private var isImportingCube: Bool = false

    // Live camera state
    @State private var isLiveCameraMode: Bool = false

    // Media & video timeline state
    @State private var activeMediaPicker: ActiveMediaPicker?
    @State private var isVideoMode: Bool = false
    @State private var selectedVideoURL: URL?
    @State private var videoDurationSeconds: Double = 0.0
    @State private var isVideoPlaying: Bool = false
    @State private var timelineProgress: Double = 0.0

    // Export resolution, progress & result dialog state
    @State private var selectedResolution: VideoExportResolution = .res1080p
    @State private var isExporting: Bool = false
    @State private var exportProgress: Float = 0.0
    @State private var showResultAlert: Bool = false
    @State private var resultSucceeded: Bool = false
    @State private var resultMessage: String = ""

    // Tasks & rendering engine
    @State private var engine = MetalLutEngine()
    @StateObject private var cameraManager = LiveCameraManager()
    @State private var activeLutTexture: MTLTexture?
    @State private var activeLutSize: Int = 33
    @State private var activeDomainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0)
    @State private var activeDomainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1)
    @State private var renderTask: Task<Void, Never>?
    @State private var playbackTask: Task<Void, Never>?
    @State private var scrubTask: Task<Void, Never>?

    private static var cubeAllowedTypes: [UTType] {
        var types: [UTType] = []
        if let cube = UTType(filenameExtension: "cube") {
            types.append(cube)
        }
        types.append(.data)
        types.append(.plainText)
        return types
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    previewSection

                    Text(statusMessage)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, alignment: .leading)

                    Toggle("Live Camera (Metal)", isOn: $isLiveCameraMode)
                        .onChange(of: isLiveCameraMode) { enabled in
                            if enabled {
                                stopVideoPlayback()
                                cameraManager.requestAndStart()
                                statusMessage = cameraManager.statusText
                            } else {
                                cameraManager.stop()
                                renderCurrentImage()
                            }
                        }

                    if isVideoMode && !isLiveCameraMode {
                        videoTimelineControls
                    }

                    intensityControls
                    presetButtons
                    mediaLoaderMenu
                    cubeImporterButton
                    resolutionMenu
                    primaryExportButton

                    if isExporting || exportProgress > 0 {
                        exportProgressSection
                    }
                }
                .padding()
            }
            .navigationTitle("LUT Color Grading")
            .onAppear {
                if activeLutTexture == nil && activePresetName == "Eterna Cinema" {
                    loadBundledEterna()
                }
            }
            .onDisappear {
                stopVideoPlayback()
                renderTask?.cancel()
                scrubTask?.cancel()
                cameraManager.stop()
            }
            .sheet(item: $activeMediaPicker) { picker in
                switch picker {
                case .image:
                    PHMediaPickerSheet(filter: .images) { result in
                        activeMediaPicker = nil
                        handlePickedImage(result)
                    }
                case .video:
                    PHMediaPickerSheet(filter: .videos) { result in
                        activeMediaPicker = nil
                        handlePickedVideo(result)
                    }
                }
            }
            .fileImporter(
                isPresented: $isImportingCube,
                allowedContentTypes: Self.cubeAllowedTypes,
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
            .alert(resultSucceeded ? "File Berhasil Dibuat" : "Export Gagal", isPresented: $showResultAlert) {
                if resultSucceeded {
                    Button("Buka Photos") {
                        openPhotosApp()
                    }
                }
                Button("Close", role: .cancel) {}
            } message: {
                Text(resultMessage)
            }
        }
    }

    // MARK: - Subviews

    @ViewBuilder
    private var previewSection: some View {
        if isLiveCameraMode {
            LiveCameraMetalPreview(
                engine: engine,
                lutTexture: isOriginalSelected ? nil : activeLutTexture,
                lutSize: activeLutSize,
                intensity: Float(intensity),
                domainMin: activeDomainMin,
                domainMax: activeDomainMax,
                cameraManager: cameraManager
            )
            .frame(height: 340)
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
            .frame(height: 340)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            .overlay(
                RoundedRectangle(cornerRadius: 16)
                    .stroke(Color.secondary.opacity(0.25), lineWidth: 1)
            )
        }
    }

    private var videoTimelineControls: some View {
        VStack(spacing: 8) {
            HStack(spacing: 10) {
                Button("Start") {
                    stopVideoPlayback()
                    timelineProgress = 0.0
                    extractAndRenderVideoFrame(at: 0.0, highQuality: true)
                }
                .buttonStyle(.bordered)
                .frame(maxWidth: .infinity)

                Button(isVideoPlaying ? "Pause" : "Play") {
                    if isVideoPlaying {
                        stopVideoPlayback()
                        extractAndRenderVideoFrame(at: timelineProgress, highQuality: true)
                    } else {
                        if timelineProgress >= 0.995 {
                            timelineProgress = 0.0
                        }
                        startVideoPlayback()
                    }
                }
                .buttonStyle(.borderedProminent)
                .frame(maxWidth: .infinity)

                Button("End") {
                    stopVideoPlayback()
                    timelineProgress = 1.0
                    extractAndRenderVideoFrame(at: 1.0, highQuality: true)
                }
                .buttonStyle(.bordered)
                .frame(maxWidth: .infinity)
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(String(format: "Timeline Video: %.0f%%", timelineProgress * 100))
                        .font(.caption.monospacedDigit())
                    Spacer()
                    Text("\(Self.formatTime(videoDurationSeconds * timelineProgress)) / \(Self.formatTime(videoDurationSeconds))")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
                Slider(value: $timelineProgress, in: 0.0...1.0) { editing in
                    if editing && isVideoPlaying {
                        stopVideoPlayback()
                    }
                    if !editing {
                        extractAndRenderVideoFrame(at: timelineProgress, highQuality: true)
                    }
                }
                .onChange(of: timelineProgress) { newProgress in
                    if !isVideoPlaying {
                        scheduleScrubFrame(at: newProgress)
                    }
                }
            }
        }
    }

    private var intensityControls: some View {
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
                    if !isLiveCameraMode {
                        renderCurrentImage()
                    }
                }
        }
    }

    private var presetButtons: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                Button("Original") {
                    isOriginalSelected = true
                    activePresetName = "Original"
                    activeLutTexture = nil
                    activeDomainMin = SIMD3<Float>(0, 0, 0)
                    activeDomainMax = SIMD3<Float>(1, 1, 1)
                    renderCurrentImage()
                    statusMessage = "Menampilkan gambar asli (tanpa LUT)."
                }
                .buttonStyle(.bordered)
                .tint(isOriginalSelected ? .accentColor : .secondary)

                Button("Eterna Cinema") {
                    loadBundledEterna()
                }
                .buttonStyle(.borderedProminent)
                .tint(!isOriginalSelected && activePresetName == "Eterna Cinema" ? .accentColor : .gray)

                Button("Classic Chrome") {
                    loadBundledClassicChrome()
                }
                .buttonStyle(.borderedProminent)
                .tint(!isOriginalSelected && activePresetName == "Classic Chrome" ? .accentColor : .gray)

                if !isOriginalSelected
                    && activePresetName != "Eterna Cinema"
                    && activePresetName != "Classic Chrome" {
                    Text("Custom: \(activePresetName)")
                        .font(.caption.weight(.medium))
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(Color.accentColor.opacity(0.15))
                        .clipShape(Capsule())
                }
            }
        }
    }

    private var mediaLoaderMenu: some View {
        Menu {
            Button {
                activeMediaPicker = .image
            } label: {
                Label("Load Gambar", systemImage: "photo.on.rectangle")
            }

            Button {
                activeMediaPicker = .video
            } label: {
                Label("Load Video", systemImage: "film")
            }
        } label: {
            Label(
                isVideoMode ? "Load Gambar / Video (Aktif: Video)" : "Load Gambar / Video (Aktif: Gambar)",
                systemImage: isVideoMode ? "film.stack" : "photo.on.rectangle.angled"
            )
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.bordered)
        .disabled(isExporting)
    }

    private var cubeImporterButton: some View {
        Button {
            isImportingCube = true
        } label: {
            Label("Load .cube (Custom 3D LUT)", systemImage: "doc.badge.plus")
                .frame(maxWidth: .infinity)
        }
        .buttonStyle(.bordered)
        .disabled(isExporting)
    }

    private var resolutionMenu: some View {
        Menu {
            ForEach(VideoExportResolution.allCases) { res in
                Button {
                    selectedResolution = res
                } label: {
                    if res == selectedResolution {
                        Label(res.label, systemImage: "checkmark")
                    } else {
                        Text(res.label)
                    }
                }
            }
        } label: {
            Label("Resolusi Export: \(selectedResolution.label)", systemImage: "slider.horizontal.3")
                .frame(maxWidth: .infinity)
        }
        .buttonStyle(.bordered)
        .disabled(isExporting)
    }

    private var primaryExportButton: some View {
        Button {
            performExport()
        } label: {
            if isLiveCameraMode {
                Label("Ambil & Simpan Foto", systemImage: "camera.shutter.button")
                    .frame(maxWidth: .infinity)
            } else if isVideoMode {
                Label("Simpan / Export Video (.mp4)", systemImage: "square.and.arrow.down.on.square")
                    .frame(maxWidth: .infinity)
            } else {
                Label("Simpan / Export Gambar", systemImage: "square.and.arrow.down")
                    .frame(maxWidth: .infinity)
            }
        }
        .buttonStyle(.borderedProminent)
        .disabled(isExporting)
    }

    private var exportProgressSection: some View {
        let pct = Int(min(max(exportProgress, 0), 1) * 100)
        return VStack(alignment: .leading, spacing: 4) {
            Text("Progress Export: \(pct)%")
                .font(.caption.monospacedDigit().weight(.medium))
            ProgressView(value: Double(min(max(exportProgress, 0), 1)))
        }
    }

    // MARK: - Media Picking

    private func handlePickedImage(_ result: Result<PickedMediaItem, Error>) {
        switch result {
        case .success(.image(let image)):
            stopVideoPlayback()
            cleanupPickedVideoFile()
            isLiveCameraMode = false
            cameraManager.stop()
            isVideoMode = false
            timelineProgress = 0.0
            videoDurationSeconds = 0.0
            resetExportState()

            let scaled = Self.scaleDownIfNeeded(image, maxDimension: 2048)
            originalImage = scaled
            gradedImage = scaled
            statusMessage = "Gambar dimuat (\(Int(scaled.size.width))x\(Int(scaled.size.height)))."
            renderCurrentImage()
        case .success(.video):
            break
        case .failure(let error):
            statusMessage = "Gagal memuat gambar: \(error.localizedDescription)"
        }
    }

    private func handlePickedVideo(_ result: Result<PickedMediaItem, Error>) {
        switch result {
        case .success(.video(let url)):
            stopVideoPlayback()
            cleanupPickedVideoFile()
            isLiveCameraMode = false
            cameraManager.stop()
            selectedVideoURL = url
            isVideoMode = true
            timelineProgress = 0.0
            resetExportState()

            let asset = AVURLAsset(url: url)
            statusMessage = "Memuat metadata video: \(url.lastPathComponent)..."
            Task {
                let loadedDuration = (try? await asset.load(.duration)) ?? .zero
                let seconds = CMTimeGetSeconds(loadedDuration)
                await MainActor.run {
                    videoDurationSeconds = seconds.isFinite && seconds > 0 ? seconds : 0.0
                    statusMessage = "Video dimuat: \(url.lastPathComponent) (\(Self.formatTime(videoDurationSeconds)))"
                    extractAndRenderVideoFrame(at: 0.0, highQuality: true)
                }
            }
        case .success(.image):
            break
        case .failure(let error):
            statusMessage = "Gagal memuat video: \(error.localizedDescription)"
        }
    }

    private func resetExportState() {
        isExporting = false
        exportProgress = 0.0
        showResultAlert = false
        resultMessage = ""
    }

    private func cleanupPickedVideoFile() {
        if let oldURL = selectedVideoURL {
            try? FileManager.default.removeItem(at: oldURL)
            selectedVideoURL = nil
        }
    }

    // MARK: - Video Preview Playback & Scrubbing

    private func startVideoPlayback() {
        guard let url = selectedVideoURL, videoDurationSeconds > 0 else { return }
        stopVideoPlayback()
        isVideoPlaying = true

        let duration = videoDurationSeconds
        let currentEngine = engine

        playbackTask = Task {
            let asset = AVURLAsset(url: url)
            let generator = AVAssetImageGenerator(asset: asset)
            generator.appliesPreferredTrackTransform = true
            generator.maximumSize = CGSize(width: 720, height: 720)
            generator.requestedTimeToleranceBefore = CMTime(seconds: 0.08, preferredTimescale: 600)
            generator.requestedTimeToleranceAfter = CMTime(seconds: 0.08, preferredTimescale: 600)

            var currentSec = await MainActor.run { timelineProgress * duration }
            var lastTick = CFAbsoluteTimeGetCurrent()

            while !Task.isCancelled {
                let stillPlaying = await MainActor.run { isVideoPlaying && isVideoMode && !isLiveCameraMode }
                if !stillPlaying { break }

                let now = CFAbsoluteTimeGetCurrent()
                let delta = min(max(now - lastTick, 0.016), 0.25)
                lastTick = now
                currentSec += delta

                let reachedEnd = currentSec >= duration
                if reachedEnd {
                    currentSec = duration
                }

                let time = CMTime(seconds: currentSec, preferredTimescale: 600)
                let frameImage: UIImage? = await Task.detached(priority: .userInitiated) {
                    guard let cg = try? generator.copyCGImage(at: time, actualTime: nil) else { return nil }
                    return UIImage(cgImage: cg)
                }.value

                if Task.isCancelled { break }

                let snapshot = await MainActor.run {
                    (
                        isOriginal: isOriginalSelected,
                        tex: activeLutTexture,
                        size: activeLutSize,
                        amount: Float(intensity),
                        dMin: activeDomainMin,
                        dMax: activeDomainMax
                    )
                }

                if let frame = frameImage {
                    let graded: UIImage = await Task.detached(priority: .userInitiated) {
                        if snapshot.isOriginal || snapshot.tex == nil || snapshot.amount <= 0.0001 {
                            return frame
                        }
                        return currentEngine?.apply(
                            lutTexture: snapshot.tex,
                            lutSize: snapshot.size,
                            intensity: snapshot.amount,
                            domainMin: snapshot.dMin,
                            domainMax: snapshot.dMax,
                            to: frame
                        ) ?? frame
                    }.value

                    await MainActor.run {
                        originalImage = frame
                        gradedImage = graded
                        timelineProgress = min(max(currentSec / max(duration, 0.001), 0.0), 1.0)
                        if reachedEnd {
                            isVideoPlaying = false
                        }
                    }
                } else if reachedEnd {
                    await MainActor.run {
                        timelineProgress = 1.0
                        isVideoPlaying = false
                    }
                }

                if reachedEnd { break }
                try? await Task.sleep(nanoseconds: 16_000_000)
            }
        }
    }

    private func stopVideoPlayback() {
        isVideoPlaying = false
        playbackTask?.cancel()
        playbackTask = nil
    }

    private func scheduleScrubFrame(at progress: Double) {
        scrubTask?.cancel()
        scrubTask = Task {
            try? await Task.sleep(nanoseconds: 35_000_000)
            if Task.isCancelled { return }
            await MainActor.run {
                extractAndRenderVideoFrame(at: progress, highQuality: false)
            }
        }
    }

    private func extractAndRenderVideoFrame(at progress: Double, highQuality: Bool) {
        guard let url = selectedVideoURL else { return }
        let clamped = min(max(progress, 0.0), 1.0)
        let targetSec = videoDurationSeconds * clamped
        let maxDim: CGFloat = highQuality ? 1280 : 720

        scrubTask?.cancel()
        scrubTask = Task {
            let extracted: UIImage? = await Task.detached(priority: .userInitiated) {
                let asset = AVURLAsset(url: url)
                let generator = AVAssetImageGenerator(asset: asset)
                generator.appliesPreferredTrackTransform = true
                generator.maximumSize = CGSize(width: maxDim, height: maxDim)
                let tolerance = highQuality
                    ? CMTime.zero
                    : CMTime(seconds: 0.06, preferredTimescale: 600)
                generator.requestedTimeToleranceBefore = tolerance
                generator.requestedTimeToleranceAfter = tolerance
                let time = CMTime(seconds: targetSec, preferredTimescale: 600)
                guard let cg = try? generator.copyCGImage(at: time, actualTime: nil) else { return nil }
                return UIImage(cgImage: cg)
            }.value

            if Task.isCancelled { return }
            if let frame = extracted {
                await MainActor.run {
                    originalImage = frame
                    renderCurrentImage()
                }
            }
        }
    }

    // MARK: - Export & Save

    private func performExport() {
        guard !isExporting else { return }
        stopVideoPlayback()

        if isLiveCameraMode {
            captureAndSaveLiveCameraPhoto()
        } else if isVideoMode, let videoURL = selectedVideoURL {
            exportVideoWithLut(sourceURL: videoURL)
        } else {
            saveGradedPhotoToLibrary(image: gradedImage)
        }
    }

    private func exportVideoWithLut(sourceURL: URL) {
        isExporting = true
        exportProgress = 0.0
        let resolution = selectedResolution
        statusMessage = "Mengekspor video (\(resolution.label)) dengan 3D LUT..."

        let lutTex = isOriginalSelected ? nil : activeLutTexture
        VideoLutExporter.exportVideo(
            sourceURL: sourceURL,
            engine: engine,
            lutTexture: lutTex,
            lutSize: activeLutSize,
            intensity: Float(intensity),
            domainMin: activeDomainMin,
            domainMax: activeDomainMax,
            resolution: resolution,
            progressHandler: { pct in
                exportProgress = pct
            },
            completion: { result in
                switch result {
                case .success(let exportedURL):
                    VideoLutExporter.saveVideoToLibrary(fileURL: exportedURL, deleteTempFileAfterSave: true) { saved, errMsg in
                        isExporting = false
                        if saved {
                            exportProgress = 1.0
                            resultSucceeded = true
                            resultMessage = "Video (\(resolution.label)) berhasil disimpan ke Photos."
                        } else {
                            exportProgress = 0.0
                            resultSucceeded = false
                            resultMessage = "Video selesai di-render tetapi gagal simpan ke Photos: \(errMsg ?? "-")"
                        }
                        statusMessage = resultMessage
                        showResultAlert = true
                    }
                case .failure(let err):
                    isExporting = false
                    exportProgress = 0.0
                    resultSucceeded = false
                    resultMessage = "Gagal export video (\(resolution.label)): \(err.localizedDescription)"
                    statusMessage = resultMessage
                    showResultAlert = true
                }
            }
        )
    }

    private func captureAndSaveLiveCameraPhoto() {
        guard let rawSnapshot = cameraManager.captureSnapshotImage(ciContext: engine?.ciContext) else {
            resultSucceeded = false
            resultMessage = "Frame kamera belum tersedia. Pastikan Live Camera aktif."
            statusMessage = resultMessage
            showResultAlert = true
            return
        }

        let finalImage: UIImage
        if isOriginalSelected || activeLutTexture == nil {
            finalImage = rawSnapshot
        } else {
            finalImage = engine?.apply(
                lutTexture: activeLutTexture,
                lutSize: activeLutSize,
                intensity: Float(intensity),
                domainMin: activeDomainMin,
                domainMax: activeDomainMax,
                to: rawSnapshot
            ) ?? rawSnapshot
        }
        saveGradedPhotoToLibrary(image: finalImage)
    }

    private func saveGradedPhotoToLibrary(image: UIImage) {
        isExporting = true
        exportProgress = 0.25
        statusMessage = "Menyimpan foto hasil grading ke Photos..."

        PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
            guard status == .authorized || status == .limited else {
                DispatchQueue.main.async {
                    isExporting = false
                    exportProgress = 0.0
                    resultSucceeded = false
                    resultMessage = "Izin simpan foto ditolak di Settings."
                    statusMessage = resultMessage
                    showResultAlert = true
                }
                return
            }
            PHPhotoLibrary.shared().performChanges({
                PHAssetChangeRequest.creationRequestForAsset(from: image)
            }) { success, error in
                DispatchQueue.main.async {
                    isExporting = false
                    if success {
                        exportProgress = 1.0
                        resultSucceeded = true
                        resultMessage = "Foto hasil grading berhasil disimpan ke Photos."
                    } else {
                        exportProgress = 0.0
                        resultSucceeded = false
                        resultMessage = "Gagal menyimpan foto: \(error?.localizedDescription ?? "Unknown error")"
                    }
                    statusMessage = resultMessage
                    showResultAlert = true
                }
            }
        }
    }

    private func openPhotosApp() {
        if let url = URL(string: "photos-redirect://") {
            UIApplication.shared.open(url)
        }
    }

    // MARK: - LUT Loading & Rendering

    private func loadBundledClassicChrome() {
        guard let url = BundledLutProvider.classicChromeCubeURL() else {
            statusMessage = "Resource classic_chrome_33.cube tidak ditemukan di bundle."
            return
        }
        do {
            let parsed = try CubeLutParser.parse(url: url)
            isOriginalSelected = false
            activePresetName = "Classic Chrome"
            intensity = 0.80
            activeLutSize = parsed.size
            activeDomainMin = parsed.domainMin
            activeDomainMax = parsed.domainMax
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
            isOriginalSelected = false
            activePresetName = "Eterna Cinema"
            activeLutSize = parsed.size
            activeDomainMin = parsed.domainMin
            activeDomainMax = parsed.domainMax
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
            guard let tex = engine?.makeLutTexture(from: parsed) else {
                statusMessage = "Gagal membuat tekstur Metal 3D LUT (\(parsed.size)^3)."
                resultSucceeded = false
                resultMessage = statusMessage
                showResultAlert = true
                return
            }
            isOriginalSelected = false
            activePresetName = parsed.title
            activeLutSize = parsed.size
            activeDomainMin = parsed.domainMin
            activeDomainMax = parsed.domainMax
            activeLutTexture = tex
            if intensity < 0.05 {
                intensity = 0.85
            }
            renderCurrentImage()
            statusMessage = "Loaded .cube: \(parsed.title) (\(parsed.size)^3)"
        } catch {
            statusMessage = "Gagal memuat .cube: \(error.localizedDescription)"
            resultSucceeded = false
            resultMessage = statusMessage
            showResultAlert = true
        }
    }

    private func renderCurrentImage() {
        renderTask?.cancel()
        if isOriginalSelected || activeLutTexture == nil || intensity <= 0.0001 {
            gradedImage = originalImage
            return
        }
        let src = originalImage
        let tex = activeLutTexture
        let size = activeLutSize
        let amount = Float(intensity)
        let dMin = activeDomainMin
        let dMax = activeDomainMax
        let currentEngine = engine

        renderTask = Task {
            let processed: UIImage = await Task.detached(priority: .userInitiated) {
                currentEngine?.apply(
                    lutTexture: tex,
                    lutSize: size,
                    intensity: amount,
                    domainMin: dMin,
                    domainMax: dMax,
                    to: src
                ) ?? src
            }.value
            if Task.isCancelled { return }
            await MainActor.run {
                gradedImage = processed
            }
        }
    }

    // MARK: - Helpers

    private static func formatTime(_ seconds: Double) -> String {
        guard seconds.isFinite && seconds >= 0 else { return "0:00" }
        let total = Int(seconds.rounded())
        let mins = total / 60
        let secs = total % 60
        return String(format: "%d:%02d", mins, secs)
    }

    private static func scaleDownIfNeeded(_ image: UIImage, maxDimension: CGFloat) -> UIImage {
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

// MARK: - iOS 16+ PHPicker Sheet (Supports Both Images & Large Videos Safely)

private enum PickedMediaItem {
    case image(UIImage)
    case video(URL)
}

private enum PickedMediaError: LocalizedError {
    case cancelled
    case unreadableMedia

    var errorDescription: String? {
        switch self {
        case .cancelled:
            return "Pemilihan media dibatalkan."
        case .unreadableMedia:
            return "Media yang dipilih tidak dapat dibaca."
        }
    }
}

private struct PHMediaPickerSheet: UIViewControllerRepresentable {
    let filter: PHPickerFilter
    let onComplete: (Result<PickedMediaItem, Error>) -> Void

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
        let onComplete: (Result<PickedMediaItem, Error>) -> Void

        init(filter: PHPickerFilter, onComplete: @escaping (Result<PickedMediaItem, Error>) -> Void) {
            self.filter = filter
            self.onComplete = onComplete
        }

        func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
            guard let provider = results.first?.itemProvider else {
                DispatchQueue.main.async {
                    self.onComplete(.failure(PickedMediaError.cancelled))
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
                        DispatchQueue.main.async { self.onComplete(.failure(PickedMediaError.unreadableMedia)) }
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
                        DispatchQueue.main.async { self.onComplete(.failure(PickedMediaError.unreadableMedia)) }
                    }
                }
            } else {
                DispatchQueue.main.async {
                    self.onComplete(.failure(PickedMediaError.unreadableMedia))
                }
            }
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
                        let clamped = min(max(value.location.x / max(geo.size.width, 1), 0.05), 0.95)
                        splitRatio = clamped
                    }
            )
        }
    }
}
