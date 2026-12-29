import SolarIcons
import SwiftUI
import UIKit

struct PhotoGradingView: View {
    @ObservedObject var lutController: StudioLutController
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @State private var originalImage: UIImage?
    @State private var gradedImage: UIImage?
    @State private var isCalibrationSample: Bool = false
    @State private var splitRatio: CGFloat = 0.5
    @State private var isPickerPresented: Bool = false
    @State private var isRendering: Bool = false
    @State private var isSaving: Bool = false
    @State private var saveTriggerCount: Int = 0
    @State private var status: StudioStatus = StudioStatus(tone: .info, message: "Pilih gambar dari Galeri untuk memulai grading.")
    @State private var renderTask: Task<Void, Never>?

    @State private var showResultAlert: Bool = false
    @State private var resultSucceeded: Bool = false
    @State private var resultMessage: String = ""

    var body: some View {
        GeometryReader { geo in
            let isWideLayout = horizontalSizeClass == .regular || geo.size.width > geo.size.height
            ZStack {
                DarkroomTheme.bgCanvas.ignoresSafeArea()

                ScrollView {
                    Group {
                        if isWideLayout {
                            HStack(alignment: .top, spacing: 18) {
                                monitorSection(height: max(300, geo.size.height - 64))
                                    .frame(maxWidth: .infinity)
                                controlsColumn
                                    .frame(width: min(380, geo.size.width * 0.44))
                            }
                        } else {
                            VStack(spacing: 14) {
                                monitorSection(height: min(max(geo.size.height * 0.46, 280), 440))
                                controlsColumn
                            }
                        }
                    }
                    .padding(16)
                }
            }
        }
        .navigationTitle("Grading Gambar")
        .navigationBarTitleDisplayMode(.inline)
        .onDisappear {
            renderTask?.cancel()
        }
        .sheet(isPresented: $isPickerPresented) {
            StudioMediaPickerSheet(filter: .images) { result in
                isPickerPresented = false
                handlePickedImage(result)
            }
        }
        .alert(resultSucceeded ? "Gambar Tersimpan" : "Proses Gagal", isPresented: $showResultAlert) {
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
        if let originalImage, let gradedImage {
            BeforeAfterMonitor(
                beforeImage: originalImage,
                afterImage: gradedImage,
                splitRatio: $splitRatio,
                isRendering: isRendering
            )
            .frame(height: height)
        } else {
            VStack(spacing: 14) {
                StudioIcon(icon: .galleryLinear, size: 38, color: DarkroomTheme.accentAmber, strokeWidth: 1.6)

                VStack(spacing: 4) {
                    Text("Belum Ada Gambar Dimuat")
                        .font(.headline)
                        .foregroundStyle(DarkroomTheme.textPrimary)
                    Text("Muat foto dari Galeri untuk melihat pratinjau perbandingan 3D LUT sebelum dan sesudah.")
                        .font(.footnote)
                        .foregroundStyle(DarkroomTheme.textSecondary)
                        .multilineTextAlignment(.center)
                }

                Button {
                    isPickerPresented = true
                } label: {
                    HStack(spacing: 8) {
                        StudioIcon(icon: .galleryAddLinear, size: 18, color: DarkroomTheme.accentInk, strokeWidth: 1.8)
                        Text("Pilih Gambar dari Galeri")
                            .font(.subheadline.weight(.semibold))
                    }
                    .foregroundStyle(DarkroomTheme.accentInk)
                    .padding(.horizontal, 18)
                    .frame(minHeight: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.accentAmber)
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                }

                Button("Gunakan Kartu Warna Uji") {
                    loadCalibrationSample()
                }
                .font(.footnote.weight(.medium))
                .foregroundStyle(DarkroomTheme.textSecondary)
                .frame(minHeight: DarkroomTheme.minTapHeight)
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

    // MARK: - Controls

    private var controlsColumn: some View {
        VStack(spacing: 14) {
            DarkroomStatusStrip(status: status)

            // Source media row
            HStack(spacing: 10) {
                Button {
                    isPickerPresented = true
                } label: {
                    HStack(spacing: 8) {
                        StudioIcon(icon: .galleryLinear, size: 18, color: DarkroomTheme.textPrimary, strokeWidth: 1.7)
                        Text(originalImage == nil ? "Muat Gambar" : "Ganti Gambar")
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
                .disabled(isSaving)

                if let originalImage {
                    VStack(alignment: .trailing, spacing: 2) {
                        Text(isCalibrationSample ? "Kartu Uji" : "Dimensi")
                            .font(.caption2)
                            .foregroundStyle(DarkroomTheme.textSecondary)
                        Text("\(Int(originalImage.size.width))x\(Int(originalImage.size.height))")
                            .font(.caption.monospacedDigit().weight(.semibold))
                            .foregroundStyle(DarkroomTheme.textPrimary)
                    }
                    .padding(.horizontal, 12)
                    .frame(minHeight: DarkroomTheme.minTapHeight)
                    .background(DarkroomTheme.bgSurface)
                    .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius))
                    .overlay(
                        RoundedRectangle(cornerRadius: DarkroomTheme.chipRadius)
                            .stroke(DarkroomTheme.borderSubtle, lineWidth: 1)
                    )
                }
            }

            LutControlDeck(
                lutController: lutController,
                isDisabled: isSaving
            ) { newStatus in
                if let newStatus {
                    status = newStatus
                    if newStatus.tone == .error {
                        resultSucceeded = false
                        resultMessage = newStatus.message
                        showResultAlert = true
                    }
                }
                renderCurrentImage()
            }

            // Primary Save button
            Button {
                saveTriggerCount += 1
                saveGradedImage()
            } label: {
                HStack(spacing: 8) {
                    if isSaving {
                        ProgressView()
                            .tint(DarkroomTheme.accentInk)
                    } else {
                        AnimatedDownloadIcon(triggerCount: saveTriggerCount, size: 20, color: DarkroomTheme.accentInk)
                    }
                    Text(isSaving ? "Menyimpan ke Galeri..." : "Simpan Gambar ke Galeri")
                        .font(.body.weight(.semibold))
                }
                .foregroundStyle(DarkroomTheme.accentInk)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(DarkroomTheme.accentAmber)
                .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius))
                .opacity((gradedImage == nil || isSaving) ? 0.5 : 1.0)
            }
            .disabled(gradedImage == nil || isSaving)
        }
    }

    // MARK: - Logic

    private func loadCalibrationSample() {
        let sample = StudioMediaHelpers.makeCalibrationImage()
        isCalibrationSample = true
        originalImage = sample
        gradedImage = sample
        status = StudioStatus(tone: .info, message: "Kartu warna uji dimuat (\(Int(sample.size.width))x\(Int(sample.size.height))).")
        renderCurrentImage()
    }

    private func handlePickedImage(_ result: Result<StudioPickedMedia, Error>) {
        switch result {
        case .success(.image(let image)):
            let scaled = StudioMediaHelpers.scaleDownIfNeeded(image, maxDimension: 2048)
            isCalibrationSample = false
            originalImage = scaled
            gradedImage = scaled
            status = StudioStatus(tone: .info, message: "Gambar dimuat (\(Int(scaled.size.width))x\(Int(scaled.size.height))).")
            renderCurrentImage()
        case .success(.video):
            break
        case .failure(let error):
            if (error as? StudioPickerError) == .cancelled { return }
            status = StudioStatus(tone: .error, message: "Gagal memuat gambar: \(error.localizedDescription)")
        }
    }

    private func renderCurrentImage() {
        renderTask?.cancel()
        guard let src = originalImage else { return }

        if lutController.selection.isOriginal || lutController.activeLutTexture == nil || lutController.intensity <= 0.0001 {
            gradedImage = src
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
                gradedImage = processed
                isRendering = false
            }
        }
    }

    private func saveGradedImage() {
        guard let imageToSave = gradedImage else { return }
        isSaving = true
        status = StudioStatus(tone: .loading, message: "Menyimpan gambar ke Galeri...")

        StudioMediaHelpers.saveImageToPhotos(imageToSave) { success, message in
            isSaving = false
            resultSucceeded = success
            resultMessage = message
            status = StudioStatus(tone: success ? .success : .error, message: message)
            showResultAlert = true
        }
    }
}
