import AVFoundation
import SolarIcons
import SwiftUI

struct LiveCameraStudioView: View {
    @ObservedObject var lutController: StudioLutController
    @StateObject private var cameraManager = LiveCameraManager()
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var captureMode: CameraCaptureMode = .photo
    @State private var isConfigVisible: Bool = false
    @State private var isSaving: Bool = false
    @State private var flipSpinCount: Int = 0
    @State private var showShutterFlash: Bool = false
    @State private var status: StudioStatus? = nil

    @State private var showResultAlert: Bool = false
    @State private var resultSucceeded: Bool = false
    @State private var resultMessage: String = ""

    var body: some View {
        GeometryReader { geo in
            let isLandscape = geo.size.width > geo.size.height

            ZStack {
                // Fullscreen edge-to-edge Metal Live Camera canvas
                fullscreenViewfinder
                    .ignoresSafeArea()

                if showShutterFlash {
                    Color.white.opacity(0.35)
                        .ignoresSafeArea()
                        .allowsHitTesting(false)
                }

                // Foreground HUD & adaptive Portrait / Landscape controls
                if isLandscape {
                    landscapeOverlay(size: geo.size)
                } else {
                    portraitOverlay(size: geo.size)
                }
            }
        }
        .background(Color.black.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .statusBarHidden(false)
        .onAppear {
            UIDevice.current.beginGeneratingDeviceOrientationNotifications()
            syncLutToCamera()
            cameraManager.requestAndStart()
        }
        .onDisappear {
            UIDevice.current.endGeneratingDeviceOrientationNotifications()
            cameraManager.stop()
        }
        .onReceive(NotificationCenter.default.publisher(for: UIDevice.orientationDidChangeNotification)) { _ in
            cameraManager.updateVideoOrientation(for: UIDevice.current.orientation)
        }
        .onChange(of: cameraManager.cameraState) { newState in
            switch newState {
            case .idle, .running:
                if status?.tone == .loading { status = nil }
            case .loading:
                status = StudioStatus(tone: .loading, message: "Menyiapkan sensor kamera...")
            case .permissionDenied:
                status = StudioStatus(tone: .error, message: "Izin kamera ditolak. Aktifkan di Pengaturan.")
            case .unavailable(let reason):
                status = StudioStatus(tone: .error, message: reason)
            }
        }
        .alert(resultSucceeded ? "Tersimpan ke Galeri" : "Gagal Menyimpan", isPresented: $showResultAlert) {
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

    // MARK: - Fullscreen Viewfinder

    @ViewBuilder
    private var fullscreenViewfinder: some View {
        ZStack {
            Color.black

            switch cameraManager.cameraState {
            case .running:
                LiveCameraMetalPreview(
                    engine: lutController.engine,
                    lutTexture: lutController.selection.isOriginal ? nil : lutController.activeLutTexture,
                    lutSize: lutController.activeLutSize,
                    intensity: Float(lutController.intensity),
                    domainMin: lutController.activeDomainMin,
                    domainMax: lutController.activeDomainMax,
                    cameraManager: cameraManager
                )
            case .loading, .idle:
                VStack(spacing: 12) {
                    ProgressView()
                        .tint(DarkroomTheme.accentAmber)
                    Text("Menghubungkan kamera...")
                        .font(.subheadline)
                        .foregroundStyle(DarkroomTheme.textSecondary)
                }
                .padding(24)
            case .permissionDenied:
                VStack(spacing: 14) {
                    StudioIcon(icon: .cameraOffLinear, size: 38, color: DarkroomTheme.errorRed)
                    Text("Akses Kamera Ditolak")
                        .font(.headline)
                        .foregroundStyle(DarkroomTheme.textPrimary)
                    Text("Izinkan akses kamera di Pengaturan agar pratinjau 3D LUT dan pengambilan gambar dapat berjalan.")
                        .font(.footnote)
                        .foregroundStyle(DarkroomTheme.textSecondary)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: 320)
                    Button("Buka Pengaturan") {
                        StudioMediaHelpers.openAppSettings()
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(DarkroomTheme.accentInk)
                    .padding(.horizontal, 20)
                    .frame(minHeight: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.accentAmber)
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                }
                .padding(24)
            case .unavailable(let reason):
                VStack(spacing: 12) {
                    StudioIcon(icon: .videocameraOffLinear, size: 38, color: DarkroomTheme.accentAmber)
                    Text("Kamera Tidak Tersedia")
                        .font(.headline)
                        .foregroundStyle(DarkroomTheme.textPrimary)
                    Text(reason)
                        .font(.footnote)
                        .foregroundStyle(DarkroomTheme.textSecondary)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: 340)
                }
                .padding(24)
            }
        }
    }

    // MARK: - Portrait Fullscreen Overlay

    private func portraitOverlay(size: CGSize) -> some View {
        VStack(spacing: 0) {
            topHudBar
                .padding(.horizontal, 16)
                .padding(.top, 8)

            if let status {
                DarkroomStatusStrip(status: status)
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
            }

            Spacer(minLength: 12)

            if isConfigVisible {
                configurationDrawer(maxHeight: min(size.height * 0.46, 360))
                    .padding(.horizontal, 14)
                    .padding(.bottom, 12)
                    .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            }

            portraitControlDock
                .padding(.horizontal, 16)
                .padding(.bottom, 12)
        }
    }

    // MARK: - Landscape Fullscreen Overlay

    private func landscapeOverlay(size: CGSize) -> some View {
        HStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 10) {
                topHudBar
                    .padding(.top, 8)

                if let status {
                    DarkroomStatusStrip(status: status)
                        .frame(maxWidth: 380)
                }

                Spacer()

                if isConfigVisible {
                    configurationDrawer(maxHeight: min(size.height * 0.68, 320))
                        .frame(maxWidth: min(size.width * 0.56, 420))
                        .transition(reduceMotion ? .opacity : .move(edge: .trailing).combined(with: .opacity))
                }
            }
            .padding(.leading, 16)
            .padding(.bottom, 12)

            Spacer(minLength: 12)

            landscapeControlRail
                .padding(.trailing, 14)
                .padding(.vertical, 12)
        }
    }

    // MARK: - Top Telemetry HUD

    private var topHudBar: some View {
        HStack(spacing: 10) {
            Button {
                dismiss()
            } label: {
                StudioIcon(icon: .altArrowLeftLinear, size: 22, color: DarkroomTheme.textPrimary)
                    .frame(width: DarkroomTheme.minTapHeight, height: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.bgCanvas.opacity(0.82))
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                    .overlay(
                        RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                            .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
                    )
            }
            .disabled(cameraManager.isRecording)
            .accessibilityLabel("Kembali ke beranda")

            if cameraManager.isRecording {
                HStack(spacing: 8) {
                    Circle()
                        .fill(DarkroomTheme.recordRed)
                        .frame(width: 9, height: 9)
                    Text("REC \(StudioMediaHelpers.formatTime(cameraManager.recordingDuration))")
                        .font(.subheadline.monospacedDigit().weight(.bold))
                        .foregroundStyle(DarkroomTheme.textPrimary)
                }
                .padding(.horizontal, 12)
                .frame(height: DarkroomTheme.minTapHeight)
                .background(DarkroomTheme.bgCanvas.opacity(0.86))
                .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                .overlay(
                    RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                        .stroke(DarkroomTheme.recordRed, lineWidth: 1.25)
                )
            } else {
                HStack(spacing: 8) {
                    Text(lutController.selection.displayTitle)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(DarkroomTheme.textPrimary)
                        .lineLimit(1)
                    Text(cameraManager.selectedResolution.label)
                        .font(.caption.monospacedDigit().weight(.semibold))
                        .foregroundStyle(DarkroomTheme.accentAmber)
                }
                .padding(.horizontal, 12)
                .frame(height: DarkroomTheme.minTapHeight)
                .background(DarkroomTheme.bgCanvas.opacity(0.82))
                .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                .overlay(
                    RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                        .stroke(DarkroomTheme.borderSubtle, lineWidth: 1)
                )
            }

            Spacer(minLength: 0)

            Button {
                flipSpinCount += 1
                cameraManager.switchCamera()
            } label: {
                AnimatedCameraRotateIcon(spinCount: flipSpinCount, size: 22, color: DarkroomTheme.textPrimary)
                    .frame(width: DarkroomTheme.minTapHeight, height: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.bgCanvas.opacity(0.82))
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                    .overlay(
                        RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                            .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
                    )
            }
            .disabled(cameraManager.isRecording || !cameraManager.isRunning)
            .accessibilityLabel("Ganti kamera depan atau belakang")
        }
    }

    // MARK: - 4 Primary Controls: Photo, Video, Capture (Toggle), Gear (Show/Hide Config)

    private var portraitControlDock: some View {
        HStack(spacing: 12) {
            modeButton(mode: .photo)
            modeButton(mode: .video)
            Spacer(minLength: 4)
            captureToggleButton
            Spacer(minLength: 4)
            gearToggleButton
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(DarkroomTheme.bgCanvas.opacity(0.86))
        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius))
        .overlay(
            RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius)
                .stroke(DarkroomTheme.borderSubtle, lineWidth: 1)
        )
    }

    private var landscapeControlRail: some View {
        VStack(spacing: 12) {
            gearToggleButton
            Spacer(minLength: 4)
            captureToggleButton
            Spacer(minLength: 4)
            modeButton(mode: .photo)
            modeButton(mode: .video)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 14)
        .background(DarkroomTheme.bgCanvas.opacity(0.86))
        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius))
        .overlay(
            RoundedRectangle(cornerRadius: DarkroomTheme.viewportRadius)
                .stroke(DarkroomTheme.borderSubtle, lineWidth: 1)
        )
    }

    private func modeButton(mode: CameraCaptureMode) -> some View {
        let isSelected = captureMode == mode
        let icon: SolarIcon = mode == .photo
            ? (isSelected ? .cameraBold : .cameraLinear)
            : (isSelected ? .videocameraBold : .videocameraLinear)

        return Button {
            guard !cameraManager.isRecording else { return }
            if reduceMotion {
                captureMode = mode
            } else {
                withAnimation(.easeInOut(duration: 0.16)) {
                    captureMode = mode
                }
            }
        } label: {
            VStack(spacing: 4) {
                StudioIcon(
                    icon: icon,
                    size: 22,
                    color: isSelected ? DarkroomTheme.accentInk : DarkroomTheme.textPrimary
                )
                Text(mode.label)
                    .font(.caption2.weight(isSelected ? .bold : .medium))
                    .foregroundStyle(isSelected ? DarkroomTheme.accentInk : DarkroomTheme.textPrimary)
            }
            .frame(minWidth: 56, minHeight: 52)
            .padding(.horizontal, 6)
            .background(isSelected ? DarkroomTheme.accentAmber : DarkroomTheme.bgRaised)
            .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
            .overlay(
                RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                    .stroke(isSelected ? DarkroomTheme.accentAmber : DarkroomTheme.borderStrong, lineWidth: 1)
            )
        }
        .disabled(cameraManager.isRecording || isSaving)
        .accessibilityLabel("Mode \(mode.label)")
        .accessibilityAddTraits(isSelected ? [.isSelected] : [])
    }

    private var captureToggleButton: some View {
        let isVideo = captureMode == .video
        let isRec = cameraManager.isRecording

        return Button {
            if isVideo {
                toggleVideoRecording()
            } else {
                captureAndSavePhoto()
            }
        } label: {
            ZStack {
                Circle()
                    .stroke(isRec ? DarkroomTheme.recordRed : DarkroomTheme.textPrimary, lineWidth: 3)
                    .frame(width: 68, height: 68)

                if isSaving {
                    Circle()
                        .fill(DarkroomTheme.bgRaised)
                        .frame(width: 54, height: 54)
                    ProgressView()
                        .tint(DarkroomTheme.accentAmber)
                } else if isVideo {
                    if isRec {
                        RoundedRectangle(cornerRadius: 8)
                            .fill(DarkroomTheme.recordRed)
                            .frame(width: 32, height: 32)
                    } else {
                        Circle()
                            .fill(DarkroomTheme.recordRed)
                            .frame(width: 54, height: 54)
                        StudioIcon(icon: .videocameraRecordBold, size: 22, color: .white)
                    }
                } else {
                    Circle()
                        .fill(DarkroomTheme.accentAmber)
                        .frame(width: 54, height: 54)
                    StudioIcon(icon: .cameraBold, size: 22, color: DarkroomTheme.accentInk)
                }
            }
            .frame(width: 72, height: 72)
            .opacity((!cameraManager.isRunning || isSaving) ? 0.5 : 1.0)
        }
        .disabled(!cameraManager.isRunning || isSaving)
        .accessibilityLabel(
            isVideo
                ? (isRec ? "Hentikan rekaman dan simpan video" : "Mulai rekam video dengan LUT")
                : "Ambil dan simpan foto dengan LUT"
        )
    }

    private var gearToggleButton: some View {
        Button {
            if reduceMotion {
                isConfigVisible.toggle()
            } else {
                withAnimation(.easeInOut(duration: 0.22)) {
                    isConfigVisible.toggle()
                }
            }
        } label: {
            VStack(spacing: 4) {
                AnimatedGearIcon(
                    isOpen: isConfigVisible,
                    size: 22,
                    color: isConfigVisible ? DarkroomTheme.accentInk : DarkroomTheme.textPrimary
                )
                Text("Atur")
                    .font(.caption2.weight(isConfigVisible ? .bold : .medium))
                    .foregroundStyle(isConfigVisible ? DarkroomTheme.accentInk : DarkroomTheme.textPrimary)
            }
            .frame(minWidth: 56, minHeight: 52)
            .padding(.horizontal, 6)
            .background(isConfigVisible ? DarkroomTheme.accentAmber : DarkroomTheme.bgRaised)
            .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
            .overlay(
                RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                    .stroke(isConfigVisible ? DarkroomTheme.accentAmber : DarkroomTheme.borderStrong, lineWidth: 1)
            )
        }
        .accessibilityLabel(isConfigVisible ? "Tutup menu konfigurasi kamera" : "Buka menu konfigurasi kamera")
        .accessibilityAddTraits(isConfigVisible ? [.isSelected] : [])
    }

    // MARK: - Push/Pop Floating Configuration Drawer

    private func configurationDrawer(maxHeight: CGFloat) -> some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Text("Konfigurasi Kamera & LUT")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(DarkroomTheme.textPrimary)
                    Spacer()
                    Button {
                        if reduceMotion {
                            isConfigVisible = false
                        } else {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                isConfigVisible = false
                            }
                        }
                    } label: {
                        Text("Selesai")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(DarkroomTheme.accentAmber)
                            .padding(.horizontal, 10)
                            .frame(minHeight: 34)
                    }
                }

                // Resolution selector (720p - 8K)
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("Resolusi (\(captureMode.label))")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(DarkroomTheme.textSecondary)
                        Spacer()
                        Text(cameraManager.selectedResolution.label)
                            .font(.caption.monospacedDigit().weight(.semibold))
                            .foregroundStyle(DarkroomTheme.accentAmber)
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(VideoExportResolution.allCases) { res in
                                let selected = cameraManager.selectedResolution == res
                                let native = cameraManager.supportedCameraResolutions.contains(res)
                                Button {
                                    cameraManager.setResolution(res)
                                    status = StudioStatus(
                                        tone: .info,
                                        message: native
                                            ? "Resolusi kamera diatur ke \(res.label)."
                                            : "Sensor hingga batas perangkat; output diatur ke \(res.label)."
                                    )
                                } label: {
                                    Text(res.label)
                                        .font(.caption.monospacedDigit().weight(selected ? .semibold : .medium))
                                        .foregroundStyle(selected ? DarkroomTheme.accentInk : DarkroomTheme.textPrimary)
                                        .padding(.horizontal, 12)
                                        .frame(minHeight: DarkroomTheme.minTapHeight)
                                        .background(selected ? DarkroomTheme.accentAmber : DarkroomTheme.bgRaised)
                                        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                                        .overlay(
                                            RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                                                .stroke(selected ? DarkroomTheme.accentAmber : DarkroomTheme.borderStrong, lineWidth: 1)
                                        )
                                }
                                .disabled(cameraManager.isRecording || isSaving)
                                .accessibilityAddTraits(selected ? [.isSelected] : [])
                            }
                        }
                    }
                }

                LutControlDeck(
                    lutController: lutController,
                    isDisabled: isSaving
                ) { newStatus in
                    syncLutToCamera()
                    if let newStatus {
                        status = newStatus
                    }
                }
            }
            .padding(14)
        }
        .frame(maxHeight: maxHeight)
        .background(DarkroomTheme.bgCanvas.opacity(0.94))
        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius))
        .overlay(
            RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius)
                .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
        )
    }

    // MARK: - Actions

    private func syncLutToCamera() {
        cameraManager.updateLiveLut(
            texture: lutController.selection.isOriginal ? nil : lutController.activeLutTexture,
            size: lutController.activeLutSize,
            intensity: Float(lutController.intensity),
            domainMin: lutController.activeDomainMin,
            domainMax: lutController.activeDomainMax
        )
    }

    private func captureAndSavePhoto() {
        guard let pixelBuffer = cameraManager.captureLatestPixelBuffer() else {
            status = StudioStatus(tone: .error, message: "Frame kamera belum tersedia.")
            return
        }

        if !reduceMotion {
            showShutterFlash = true
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) {
                showShutterFlash = false
            }
        }

        isSaving = true
        status = StudioStatus(tone: .loading, message: "Menyimpan foto ke Galeri...")

        let manager = cameraManager
        let engine = lutController.engine
        let lutTex = lutController.selection.isOriginal ? nil : lutController.activeLutTexture
        let lutSize = lutController.activeLutSize
        let intensity = Float(lutController.intensity)
        let dMin = lutController.activeDomainMin
        let dMax = lutController.activeDomainMax

        Task.detached(priority: .userInitiated) {
            let graded = engine?.applyToPixelBuffer(
                pixelBuffer,
                lutTexture: lutTex,
                lutSize: lutSize,
                intensity: intensity,
                domainMin: dMin,
                domainMax: dMax
            ) ?? manager.captureSnapshotImage(ciContext: engine?.ciContext)

            guard let finalImage = graded else {
                await MainActor.run {
                    isSaving = false
                    status = StudioStatus(tone: .error, message: "Gagal memproses frame kamera.")
                }
                return
            }

            await MainActor.run {
                StudioMediaHelpers.saveImageToPhotos(finalImage) { success, message in
                    isSaving = false
                    resultSucceeded = success
                    resultMessage = message
                    status = StudioStatus(tone: success ? .success : .error, message: message)
                    showResultAlert = true
                }
            }
        }
    }

    private func toggleVideoRecording() {
        if cameraManager.isRecording {
            isSaving = true
            status = StudioStatus(tone: .loading, message: "Menyimpan rekaman video LUT ke Galeri...")
            cameraManager.stopRecording { result in
                switch result {
                case .success(let videoURL):
                    VideoLutExporter.saveVideoToLibrary(fileURL: videoURL, deleteTempFileAfterSave: true) { saved, errMsg in
                        isSaving = false
                        if saved {
                            resultSucceeded = true
                            resultMessage = "Rekaman video (\(cameraManager.selectedResolution.label)) dengan LUT berhasil disimpan ke Galeri."
                            status = StudioStatus(tone: .success, message: resultMessage)
                        } else {
                            resultSucceeded = false
                            resultMessage = "Gagal menyimpan video ke Galeri: \(errMsg ?? "Kesalahan tidak diketahui")"
                            status = StudioStatus(tone: .error, message: resultMessage)
                        }
                        showResultAlert = true
                    }
                case .failure(let error):
                    isSaving = false
                    resultSucceeded = false
                    resultMessage = "Rekaman video gagal: \(error.localizedDescription)"
                    status = StudioStatus(tone: .error, message: resultMessage)
                    showResultAlert = true
                }
            }
        } else {
            isConfigVisible = false
            syncLutToCamera()
            if let errorMessage = cameraManager.startRecording(
                engine: lutController.engine,
                lutTexture: lutController.selection.isOriginal ? nil : lutController.activeLutTexture,
                lutSize: lutController.activeLutSize,
                intensity: Float(lutController.intensity),
                domainMin: lutController.activeDomainMin,
                domainMax: lutController.activeDomainMax,
                resolution: cameraManager.selectedResolution
            ) {
                status = StudioStatus(tone: .error, message: errorMessage)
            } else {
                status = nil
            }
        }
    }
}
