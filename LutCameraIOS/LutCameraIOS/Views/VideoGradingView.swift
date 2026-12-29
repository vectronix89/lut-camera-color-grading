import AVFoundation
import SolarIcons
import SwiftUI
import UIKit

struct VideoGradingView: View {
    @ObservedObject var lutController: StudioLutController
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @State private var selectedVideoURL: URL?
    @State private var videoFilename: String = ""
    @State private var videoDurationSeconds: Double = 0.0
    @State private var currentTimeSeconds: Double = 0.0
    @State private var isPlaying: Bool = false

    @State private var originalFrame: UIImage?
    @State private var gradedFrame: UIImage?
    @State private var splitRatio: CGFloat = 0.5
    @State private var isRendering: Bool = false

    @State private var selectedResolution: VideoExportResolution = .res1080p
    @State private var isPickerPresented: Bool = false
    @State private var isExporting: Bool = false
    @State private var exportProgress: Float = 0.0
    @State private var exportTriggerCount: Int = 0
    @State private var status: StudioStatus = StudioStatus(tone: .info, message: "Pilih video dari Galeri untuk memulai grading.")

    @State private var showResultAlert: Bool = false
    @State private var resultSucceeded: Bool = false
    @State private var resultMessage: String = ""

    @State private var playbackTask: Task<Void, Never>?
    @State private var scrubTask: Task<Void, Never>?
    @State private var renderTask: Task<Void, Never>?

    var body: some View {
        GeometryReader { geo in
            let isWideLayout = horizontalSizeClass == .regular || geo.size.width > geo.size.height
            ZStack {
                DarkroomTheme.bgCanvas.ignoresSafeArea()

                ScrollView {
                    Group {
                        if isWideLayout {
                            HStack(alignment: .top, spacing: 18) {
                                VStack(spacing: 12) {
                                    monitorSection(height: max(260, geo.size.height - 190))
                                    if selectedVideoURL != nil {
                                        timelinePanel
                                    }
                                }
                                .frame(maxWidth: .infinity)

                                controlsColumn
                                    .frame(width: min(380, geo.size.width * 0.44))
                            }
                        } else {
                            VStack(spacing: 14) {
                                monitorSection(height: min(max(geo.size.height * 0.40, 260), 400))
                                if selectedVideoURL != nil {
                                    timelinePanel
                                }
                                controlsColumn
                            }
                        }
                    }
                    .padding(16)
                }
            }
        }
        .navigationTitle("Grading Video")
        .navigationBarTitleDisplayMode(.inline)
        .onDisappear {
            stopPlayback()
            scrubTask?.cancel()
            renderTask?.cancel()
            cleanupPickedVideoFile()
        }
        .sheet(isPresented: $isPickerPresented) {
            StudioMediaPickerSheet(filter: .videos) { result in
                isPickerPresented = false
                handlePickedVideo(result)
            }
        }
        .alert(resultSucceeded ? "Video Tersimpan" : "Ekspor Gagal", isPresented: $showResultAlert) {
            if resultSucceeded {
                Button("Buka Photos") {
                    StudioMediaHelpers.openPhotosApp()
                }
            }
            Button("Tutup", role: .cancel) {}
        } message: {
            Text(resultMessage)
        }
    }

    // MARK: - Monitor

    @ViewBuilder
    private func monitorSection(height: CGFloat) -> some View {
        if let originalFrame, let gradedFrame {
            BeforeAfterMonitor(
                beforeImage: originalFrame,
                afterImage: gradedFrame,
                splitRatio: $splitRatio,
                isRendering: isRendering
            )
            .frame(height: height)
        } else if selectedVideoURL != nil {
            VStack(spacing: 10) {
                ProgressView()
                    .tint(DarkroomTheme.accentAmber)
                Text("Memuat frame video...")
                    .font(.subheadline)
                    .foregroundStyle(DarkroomTheme.textSecondary)
            }
            .frame(maxWidth: .infinity)
            .frame(height: height)
            .background(DarkroomTheme.bgSurface)
            .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius))
            .overlay(
                RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius)
                    .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
            )
        } else {
            VStack(spacing: 14) {
                StudioIcon(icon: .videoLibraryLinear, size: 38, color: DarkroomTheme.accentAmber, strokeWidth: 1.6)

                VStack(spacing: 4) {
                    Text("Belum Ada Video Dimuat")
                        .font(.headline)
                        .foregroundStyle(DarkroomTheme.textPrimary)
                    Text("Muat video dari Galeri untuk memutar pratinjau LUT, menggeser timeline, dan mengekspor file .mp4.")
                        .font(.footnote)
                        .foregroundStyle(DarkroomTheme.textSecondary)
                        .multilineTextAlignment(.center)
                }

                Button {
                    isPickerPresented = true
                } label: {
                    HStack(spacing: 8) {
                        StudioIcon(icon: .videocameraAddLinear, size: 18, color: DarkroomTheme.accentInk, strokeWidth: 1.8)
                        Text("Pilih Video dari Galeri")
                            .font(.subheadline.weight(.semibold))
                    }
                    .foregroundStyle(DarkroomTheme.accentInk)
                    .padding(.horizontal, 18)
                    .frame(minHeight: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.accentAmber)
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                }
            }
            .padding(24)
            .frame(maxWidth: .infinity)
            .frame(height: height)
            .background(DarkroomTheme.bgSurface)
            .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius))
            .overlay(
                RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius)
                    .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
            )
        }
    }

    // MARK: - Transport & Draggable Duration Timeline

    private var timelinePanel: some View {
        let maxDuration = max(videoDurationSeconds, 0.01)

        return VStack(spacing: 12) {
            HStack(spacing: 10) {
                Button {
                    stopPlayback()
                    currentTimeSeconds = 0.0
                    extractFrame(at: 0.0, highQuality: true)
                } label: {
                    HStack(spacing: 6) {
                        StudioIcon(icon: .skipPreviousLinear, size: 17, color: DarkroomTheme.textPrimary, strokeWidth: 1.8)
                        Text("Awal")
                            .font(.subheadline.weight(.medium))
                    }
                    .foregroundStyle(DarkroomTheme.textPrimary)
                    .frame(maxWidth: .infinity, minHeight: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.bgRaised)
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                    .overlay(
                        RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                            .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
                    )
                }
                .disabled(isExporting)
                .accessibilityLabel("Mulai dari awal video")

                Button {
                    if isPlaying {
                        stopPlayback()
                        extractFrame(at: currentTimeSeconds, highQuality: true)
                    } else {
                        if currentTimeSeconds >= maxDuration - 0.05 {
                            currentTimeSeconds = 0.0
                        }
                        startPlayback()
                    }
                } label: {
                    HStack(spacing: 6) {
                        StudioIcon(icon: isPlaying ? .pauseBold : .playBold, size: 17, color: DarkroomTheme.accentInk)
                        Text(isPlaying ? "Jeda" : "Putar")
                            .font(.subheadline.weight(.semibold))
                    }
                    .foregroundStyle(DarkroomTheme.accentInk)
                    .frame(maxWidth: .infinity, minHeight: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.accentAmber)
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                }
                .disabled(isExporting || videoDurationSeconds <= 0)
                .accessibilityLabel(isPlaying ? "Jeda pemutaran video" : "Putar pratinjau video")

                Button {
                    stopPlayback()
                    currentTimeSeconds = maxDuration
                    extractFrame(at: maxDuration, highQuality: true)
                } label: {
                    HStack(spacing: 6) {
                        Text("Akhir")
                            .font(.subheadline.weight(.medium))
                        StudioIcon(icon: .skipNextLinear, size: 17, color: DarkroomTheme.textPrimary, strokeWidth: 1.8)
                    }
                    .foregroundStyle(DarkroomTheme.textPrimary)
                    .frame(maxWidth: .infinity, minHeight: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.bgRaised)
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                    .overlay(
                        RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                            .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
                    )
                }
                .disabled(isExporting)
                .accessibilityLabel("Lompat ke akhir video")
            }

            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("Timeline Video")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(DarkroomTheme.textSecondary)
                    Spacer()
                    Text("\(StudioMediaHelpers.formatTime(currentTimeSeconds)) / \(StudioMediaHelpers.formatTime(videoDurationSeconds))")
                        .font(.caption.monospacedDigit().weight(.semibold))
                        .foregroundStyle(DarkroomTheme.textPrimary)
                }

                Slider(
                    value: $currentTimeSeconds,
                    in: 0.0...maxDuration
                ) { editing in
                    if editing && isPlaying {
                        stopPlayback()
                    }
                    if !editing {
                        extractFrame(at: currentTimeSeconds, highQuality: true)
                    }
                }
                .tint(DarkroomTheme.accentAmber)
                .disabled(isExporting || videoDurationSeconds <= 0)
                .accessibilityLabel("Timeline durasi video")
                .accessibilityValue("\(StudioMediaHelpers.formatTime(currentTimeSeconds)) dari \(StudioMediaHelpers.formatTime(videoDurationSeconds))")
                .onChange(of: currentTimeSeconds) { newSec in
                    if !isPlaying {
                        scheduleScrub(to: newSec)
                    }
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
    }

    // MARK: - Controls

    private var controlsColumn: some View {
        VStack(spacing: 14) {
            DarkroomStatusStrip(status: status)

            // Video source & resolution bar
            HStack(spacing: 10) {
                Button {
                    isPickerPresented = true
                } label: {
                    HStack(spacing: 8) {
                        StudioIcon(icon: .videocameraLinear, size: 18, color: DarkroomTheme.textPrimary, strokeWidth: 1.7)
                        Text(selectedVideoURL == nil ? "Muat Video" : "Ganti Video")
                            .font(.subheadline.weight(.semibold))
                    }
                    .foregroundStyle(DarkroomTheme.textPrimary)
                    .frame(maxWidth: .infinity, minHeight: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.bgRaised)
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                    .overlay(
                        RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                            .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
                    )
                }
                .disabled(isExporting)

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
                    HStack(spacing: 6) {
                        Text(selectedResolution.label)
                            .font(.subheadline.monospacedDigit().weight(.semibold))
                            .foregroundStyle(DarkroomTheme.textPrimary)
                        StudioIcon(icon: .altArrowDownLinear, size: 14, color: DarkroomTheme.textSecondary, strokeWidth: 1.8)
                    }
                    .padding(.horizontal, 12)
                    .frame(minHeight: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.bgRaised)
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                    .overlay(
                        RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                            .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
                    )
                }
                .disabled(isExporting)
                .accessibilityLabel("Resolusi ekspor video \(selectedResolution.label)")
            }

            LutControlDeck(
                lutController: lutController,
                isDisabled: isExporting
            ) { newStatus in
                if let newStatus {
                    status = newStatus
                    if newStatus.tone == .error {
                        resultSucceeded = false
                        resultMessage = newStatus.message
                        showResultAlert = true
                    }
                }
                renderCurrentFrame()
            }

            // Export Progress
            if isExporting || exportProgress > 0 {
                let pct = Int(min(max(exportProgress, 0), 1) * 100)
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text("Progres Ekspor (\(selectedResolution.label))")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(DarkroomTheme.textSecondary)
                        Spacer()
                        Text("\(pct)%")
                            .font(.caption.monospacedDigit().weight(.semibold))
                            .foregroundStyle(DarkroomTheme.accentAmber)
                    }
                    ProgressView(value: Double(min(max(exportProgress, 0), 1)))
                        .tint(DarkroomTheme.accentAmber)
                }
                .padding(12)
                .background(DarkroomTheme.bgSurface)
                .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                .overlay(
                    RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                        .stroke(DarkroomTheme.borderSubtle, lineWidth: 1)
                )
            }

            // Primary Export CTA
            Button {
                exportTriggerCount += 1
                exportVideo()
            } label: {
                HStack(spacing: 8) {
                    if isExporting {
                        ProgressView()
                            .tint(DarkroomTheme.accentInk)
                    } else {
                        AnimatedDownloadIcon(triggerCount: exportTriggerCount, size: 20, color: DarkroomTheme.accentInk)
                    }
                    Text(isExporting ? "Mengekspor Video..." : "Simpan Video (.mp4) ke Galeri")
                        .font(.body.weight(.semibold))
                }
                .foregroundStyle(DarkroomTheme.accentInk)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(DarkroomTheme.accentAmber)
                .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius))
                .opacity((selectedVideoURL == nil || isExporting) ? 0.5 : 1.0)
            }
            .disabled(selectedVideoURL == nil || isExporting)
        }
    }

    // MARK: - Video Loading, Playback & Scrubbing

    private func handlePickedVideo(_ result: Result<StudioPickedMedia, Error>) {
        switch result {
        case .success(.video(let url)):
            stopPlayback()
            scrubTask?.cancel()
            renderTask?.cancel()
            cleanupPickedVideoFile()

            selectedVideoURL = url
            videoFilename = url.lastPathComponent
            currentTimeSeconds = 0.0
            exportProgress = 0.0
            isExporting = false
            originalFrame = nil
            gradedFrame = nil
            status = StudioStatus(tone: .loading, message: "Memuat metadata video...")

            let asset = AVURLAsset(url: url)
            Task {
                let loadedDuration = (try? await asset.load(.duration)) ?? .zero
                let seconds = CMTimeGetSeconds(loadedDuration)
                await MainActor.run {
                    videoDurationSeconds = seconds.isFinite && seconds > 0 ? seconds : 0.0
                    status = StudioStatus(
                        tone: .info,
                        message: "Video dimuat (\(StudioMediaHelpers.formatTime(videoDurationSeconds))). Siap digrading."
                    )
                    extractFrame(at: 0.0, highQuality: true)
                }
            }
        case .success(.image):
            break
        case .failure(let error):
            if (error as? StudioPickerError) == .cancelled { return }
            status = StudioStatus(tone: .error, message: "Gagal memuat video: \(error.localizedDescription)")
        }
    }

    private func startPlayback() {
        guard let url = selectedVideoURL, videoDurationSeconds > 0 else { return }
        stopPlayback()
        isPlaying = true

        let duration = videoDurationSeconds
        let currentEngine = lutController.engine

        playbackTask = Task {
            let asset = AVURLAsset(url: url)
            let generator = AVAssetImageGenerator(asset: asset)
            generator.appliesPreferredTrackTransform = true
            generator.maximumSize = CGSize(width: 720, height: 720)
            generator.requestedTimeToleranceBefore = CMTime(seconds: 0.08, preferredTimescale: 600)
            generator.requestedTimeToleranceAfter = CMTime(seconds: 0.08, preferredTimescale: 600)

            var sec = await MainActor.run { currentTimeSeconds }
            var lastTick = CFAbsoluteTimeGetCurrent()

            while !Task.isCancelled {
                let active = await MainActor.run { isPlaying }
                if !active { break }

                let now = CFAbsoluteTimeGetCurrent()
                let delta = min(max(now - lastTick, 0.016), 0.25)
                lastTick = now
                sec += delta

                let reachedEnd = sec >= duration
                if reachedEnd {
                    sec = duration
                }

                let time = CMTime(seconds: sec, preferredTimescale: 600)
                let frameImage: UIImage? = await Task.detached(priority: .userInitiated) {
                    guard let cg = try? generator.copyCGImage(at: time, actualTime: nil) else { return nil }
                    return UIImage(cgImage: cg)
                }.value

                if Task.isCancelled { break }

                let snap = await MainActor.run {
                    (
                        isOriginal: lutController.selection.isOriginal,
                        tex: lutController.activeLutTexture,
                        size: lutController.activeLutSize,
                        amount: Float(lutController.intensity),
                        dMin: lutController.activeDomainMin,
                        dMax: lutController.activeDomainMax
                    )
                }

                if let frame = frameImage {
                    let graded: UIImage = await Task.detached(priority: .userInitiated) {
                        if snap.isOriginal || snap.tex == nil || snap.amount <= 0.0001 {
                            return frame
                        }
                        return currentEngine?.apply(
                            lutTexture: snap.tex,
                            lutSize: snap.size,
                            intensity: snap.amount,
                            domainMin: snap.dMin,
                            domainMax: snap.dMax,
                            to: frame
                        ) ?? frame
                    }.value

                    await MainActor.run {
                        originalFrame = frame
                        gradedFrame = graded
                        currentTimeSeconds = sec
                        if reachedEnd {
                            isPlaying = false
                        }
                    }
                } else if reachedEnd {
                    await MainActor.run {
                        currentTimeSeconds = duration
                        isPlaying = false
                    }
                }

                if reachedEnd { break }
                try? await Task.sleep(nanoseconds: 16_000_000)
            }
        }
    }

    private func stopPlayback() {
        isPlaying = false
        playbackTask?.cancel()
        playbackTask = nil
    }

    private func scheduleScrub(to seconds: Double) {
        scrubTask?.cancel()
        scrubTask = Task {
            try? await Task.sleep(nanoseconds: 35_000_000)
            if Task.isCancelled { return }
            await MainActor.run {
                extractFrame(at: seconds, highQuality: false)
            }
        }
    }

    private func extractFrame(at seconds: Double, highQuality: Bool) {
        guard let url = selectedVideoURL else { return }
        let clamped = min(max(seconds, 0.0), max(videoDurationSeconds, 0.0))
        let maxDim: CGFloat = highQuality ? 1280 : 720

        scrubTask?.cancel()
        isRendering = true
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
                let time = CMTime(seconds: clamped, preferredTimescale: 600)
                guard let cg = try? generator.copyCGImage(at: time, actualTime: nil) else { return nil }
                return UIImage(cgImage: cg)
            }.value

            if Task.isCancelled { return }
            await MainActor.run {
                if let frame = extracted {
                    originalFrame = frame
                    renderCurrentFrame()
                } else {
                    isRendering = false
                }
            }
        }
    }

    private func renderCurrentFrame() {
        renderTask?.cancel()
        guard let src = originalFrame else {
            isRendering = false
            return
        }

        if lutController.selection.isOriginal || lutController.activeLutTexture == nil || lutController.intensity <= 0.0001 {
            gradedFrame = src
            isRendering = false
            return
        }

        let engine = lutController.engine
        let tex = lutController.activeLutTexture
        let size = lutController.activeLutSize
        let amount = Float(lutController.intensity)
        let dMin = lutController.activeDomainMin
        let dMax = lutController.activeDomainMax

        isRendering = true
        renderTask = Task {
            let processed: UIImage = await Task.detached(priority: .userInitiated) {
                engine?.apply(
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
                gradedFrame = processed
                isRendering = false
            }
        }
    }

    private func exportVideo() {
        guard let sourceURL = selectedVideoURL, !isExporting else { return }
        stopPlayback()
        isExporting = true
        exportProgress = 0.0
        let resolution = selectedResolution
        status = StudioStatus(tone: .loading, message: "Mengekspor video (\(resolution.label)) dengan 3D LUT...")

        let lutTex = lutController.selection.isOriginal ? nil : lutController.activeLutTexture
        VideoLutExporter.exportVideo(
            sourceURL: sourceURL,
            engine: lutController.engine,
            lutTexture: lutTex,
            lutSize: lutController.activeLutSize,
            intensity: Float(lutController.intensity),
            domainMin: lutController.activeDomainMin,
            domainMax: lutController.activeDomainMax,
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
                            resultMessage = "Video (\(resolution.label)) berhasil disimpan ke Galeri."
                            status = StudioStatus(tone: .success, message: resultMessage)
                        } else {
                            exportProgress = 0.0
                            resultSucceeded = false
                            resultMessage = "Video selesai dirender tetapi gagal disimpan ke Galeri: \(errMsg ?? "Kesalahan tidak diketahui")"
                            status = StudioStatus(tone: .error, message: resultMessage)
                        }
                        showResultAlert = true
                    }
                case .failure(let error):
                    isExporting = false
                    exportProgress = 0.0
                    resultSucceeded = false
                    resultMessage = "Ekspor video (\(resolution.label)) gagal: \(error.localizedDescription)"
                    status = StudioStatus(tone: .error, message: resultMessage)
                    showResultAlert = true
                }
            }
        )
    }

    private func cleanupPickedVideoFile() {
        if let oldURL = selectedVideoURL {
            try? FileManager.default.removeItem(at: oldURL)
            selectedVideoURL = nil
        }
    }
}
