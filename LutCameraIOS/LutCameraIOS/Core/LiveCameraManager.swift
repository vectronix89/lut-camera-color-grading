import AVFoundation
import CoreImage
import CoreVideo
import Foundation
import Metal
import MetalKit
import simd
import SwiftUI
import UIKit

enum CameraSessionState: Equatable {
    case idle
    case loading
    case running
    case permissionDenied
    case unavailable(String)
}

enum CameraCaptureMode: String, CaseIterable, Identifiable {
    case photo
    case video

    var id: String { rawValue }

    var label: String {
        switch self {
        case .photo: return "Foto"
        case .video: return "Video"
        }
    }
}

final class LiveCameraManager: NSObject, ObservableObject {
    @Published var isRunning = false
    @Published var permissionDenied = false
    @Published var cameraState: CameraSessionState = .idle
    @Published var statusText = "Kamera siap diinisialisasi"
    @Published var cameraPosition: AVCaptureDevice.Position = .back
    @Published var selectedResolution: VideoExportResolution = .res1080p
    @Published var activeCaptureLabel: String = "1080p"
    @Published var supportedCameraResolutions: Set<VideoExportResolution> = [.res720p, .res1080p]
    @Published var isRecording = false
    @Published var recordingDuration: TimeInterval = 0

    let session = AVCaptureSession()
    private let sessionQueue = DispatchQueue(label: "com.vectronix89.lutcamera.session")
    private let videoOutputQueue = DispatchQueue(label: "com.vectronix89.lutcamera.videoOutput")
    private let audioOutputQueue = DispatchQueue(label: "com.vectronix89.lutcamera.audioOutput")
    private let videoDataOutput = AVCaptureVideoDataOutput()
    private let audioDataOutput = AVCaptureAudioDataOutput()

    private let snapshotLock = NSLock()
    private var latestPixelBuffer: CVPixelBuffer?

    // Real-time LUT video recording state (protected by recordingLock)
    private let recordingLock = NSLock()
    private var assetWriter: AVAssetWriter?
    private var videoWriterInput: AVAssetWriterInput?
    private var audioWriterInput: AVAssetWriterInput?
    private var pixelBufferAdaptor: AVAssetWriterInputPixelBufferAdaptor?
    private var recordingOutputURL: URL?
    private var recordingSessionStarted = false
    private var recordingStartTime: CMTime = .invalid
    private var recordingEngine: MetalLutEngine?
    private var recordingTextureCache: CVMetalTextureCache?
    private var recordingOutWidth: Int = 1080
    private var recordingOutHeight: Int = 1920
    private var recordingLutTexture: MTLTexture?
    private var recordingLutSize: Int = 33
    private var recordingIntensity: Float = 0.85
    private var recordingDomainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0)
    private var recordingDomainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1)

    var onSampleBuffer: ((CMSampleBuffer) -> Void)?

    func updateLiveLut(
        texture: MTLTexture?,
        size: Int,
        intensity: Float,
        domainMin: SIMD3<Float>,
        domainMax: SIMD3<Float>
    ) {
        recordingLock.lock()
        recordingLutTexture = texture
        recordingLutSize = size
        recordingIntensity = intensity
        recordingDomainMin = domainMin
        recordingDomainMax = domainMax
        recordingLock.unlock()
    }

    func requestAndStart() {
        DispatchQueue.main.async {
            self.cameraState = .loading
            self.statusText = "Menyiapkan kamera..."
        }

        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            configureAndStart()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { [weak self] granted in
                DispatchQueue.main.async {
                    if granted {
                        self?.configureAndStart()
                    } else {
                        self?.permissionDenied = true
                        self?.cameraState = .permissionDenied
                        self?.statusText = "Izin kamera ditolak. Aktifkan di Pengaturan."
                    }
                }
            }
        case .denied, .restricted:
            DispatchQueue.main.async {
                self.permissionDenied = true
                self.cameraState = .permissionDenied
                self.statusText = "Izin kamera dibatasi. Buka Pengaturan untuk mengizinkan."
            }
        @unknown default:
            break
        }
    }

    func switchCamera() {
        guard !isRecording else { return }
        let next: AVCaptureDevice.Position = (cameraPosition == .back) ? .front : .back
        cameraPosition = next
        configureAndStart()
    }

    func setResolution(_ resolution: VideoExportResolution) {
        guard !isRecording else { return }
        selectedResolution = resolution
        if isRunning {
            configureAndStart()
        }
    }

    func updateVideoOrientation(for orientation: UIDeviceOrientation) {
        guard !isRecording else { return }
        let angle: CGFloat
        let legacyOrientation: AVCaptureVideoOrientation
        switch orientation {
        case .landscapeLeft:
            angle = 0
            legacyOrientation = .landscapeRight
        case .landscapeRight:
            angle = 180
            legacyOrientation = .landscapeLeft
        case .portraitUpsideDown:
            angle = 270
            legacyOrientation = .portraitUpsideDown
        case .portrait:
            angle = 90
            legacyOrientation = .portrait
        default:
            return
        }

        let position = cameraPosition
        sessionQueue.async { [weak self] in
            guard let self, let connection = self.videoDataOutput.connection(with: .video) else { return }
            if #available(iOS 17.0, *) {
                if connection.isVideoRotationAngleSupported(angle) {
                    connection.videoRotationAngle = angle
                }
            } else if connection.isVideoOrientationSupported {
                connection.videoOrientation = legacyOrientation
            }
            if position == .front && connection.isVideoMirroringSupported {
                connection.isVideoMirrored = true
            }
        }
    }

    func stop() {
        if isRecording {
            stopRecording { _ in }
        }
        sessionQueue.async { [weak self] in
            guard let self else { return }
            if self.session.isRunning {
                self.session.stopRunning()
            }
            self.snapshotLock.lock()
            self.latestPixelBuffer = nil
            self.snapshotLock.unlock()
            DispatchQueue.main.async {
                self.isRunning = false
                if self.cameraState == .running || self.cameraState == .loading {
                    self.cameraState = .idle
                }
                self.statusText = "Live camera dihentikan."
            }
        }
    }

    func captureLatestPixelBuffer() -> CVPixelBuffer? {
        snapshotLock.lock()
        let pb = latestPixelBuffer
        snapshotLock.unlock()
        return pb
    }

    func captureSnapshotImage(ciContext: CIContext?) -> UIImage? {
        snapshotLock.lock()
        let pb = latestPixelBuffer
        snapshotLock.unlock()
        guard let pb else { return nil }

        let ciImage = CIImage(cvPixelBuffer: pb)
        let context = ciContext ?? CIContext()
        guard let cgImage = context.createCGImage(ciImage, from: ciImage.extent) else {
            return nil
        }
        return UIImage(cgImage: cgImage, scale: 1.0, orientation: .up)
    }

    func startRecording(
        engine: MetalLutEngine?,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        domainMin: SIMD3<Float>,
        domainMax: SIMD3<Float>,
        resolution: VideoExportResolution
    ) -> String? {
        guard isRunning else {
            return "Kamera belum aktif."
        }
        snapshotLock.lock()
        let currentPB = latestPixelBuffer
        snapshotLock.unlock()

        let baseW = currentPB.map { CVPixelBufferGetWidth($0) } ?? 1080
        let baseH = currentPB.map { CVPixelBufferGetHeight($0) } ?? 1920
        let target = VideoLutExporter.targetDimensions(baseWidth: baseW, baseHeight: baseH, resolution: resolution)
        let outW = target.width
        let outH = target.height

        let outputURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("LiveLUT_\(resolution.rawValue)_\(UUID().uuidString).mp4")
        try? FileManager.default.removeItem(at: outputURL)

        guard let writer = try? AVAssetWriter(outputURL: outputURL, fileType: .mp4) else {
            return "Gagal membuat perekam video."
        }

        let codecType: AVVideoCodecType = (max(outW, outH) > 4096) ? .hevc : .h264
        var compressionProps: [String: Any] = [
            AVVideoAverageBitRateKey: resolution.bitRate,
            AVVideoAllowFrameReorderingKey: false
        ]
        if codecType == .h264 {
            compressionProps[AVVideoProfileLevelKey] = AVVideoProfileLevelH264HighAutoLevel
        }
        let videoSettings: [String: Any] = [
            AVVideoCodecKey: codecType,
            AVVideoWidthKey: outW,
            AVVideoHeightKey: outH,
            AVVideoCompressionPropertiesKey: compressionProps
        ]
        let vInput = AVAssetWriterInput(mediaType: .video, outputSettings: videoSettings)
        vInput.expectsMediaDataInRealTime = true

        let adaptorAttrs: [String: Any] = [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: outW,
            kCVPixelBufferHeightKey as String: outH,
            kCVPixelBufferMetalCompatibilityKey as String: true
        ]
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(
            assetWriterInput: vInput,
            sourcePixelBufferAttributes: adaptorAttrs
        )
        guard writer.canAdd(vInput) else {
            return "Resolusi \(resolution.label) tidak didukung encoder perangkat ini."
        }
        writer.add(vInput)

        var aInput: AVAssetWriterInput?
        if AVCaptureDevice.authorizationStatus(for: .audio) == .authorized {
            let audioSettings: [String: Any] = [
                AVFormatIDKey: kAudioFormatMPEG4AAC,
                AVNumberOfChannelsKey: 1,
                AVSampleRateKey: 44100,
                AVEncoderBitRateKey: 128_000
            ]
            let candidate = AVAssetWriterInput(mediaType: .audio, outputSettings: audioSettings)
            candidate.expectsMediaDataInRealTime = true
            if writer.canAdd(candidate) {
                writer.add(candidate)
                aInput = candidate
            }
        }

        guard writer.startWriting() else {
            return writer.error?.localizedDescription ?? "Gagal memulai perekaman."
        }

        var cache: CVMetalTextureCache?
        if let device = engine?.device {
            CVMetalTextureCacheCreate(kCFAllocatorDefault, nil, device, nil, &cache)
        }

        recordingLock.lock()
        assetWriter = writer
        videoWriterInput = vInput
        audioWriterInput = aInput
        pixelBufferAdaptor = adaptor
        recordingOutputURL = outputURL
        recordingSessionStarted = false
        recordingStartTime = .invalid
        recordingEngine = engine
        recordingTextureCache = cache
        recordingOutWidth = outW
        recordingOutHeight = outH
        recordingLutTexture = lutTexture
        recordingLutSize = lutSize
        recordingIntensity = intensity
        recordingDomainMin = domainMin
        recordingDomainMax = domainMax
        recordingLock.unlock()

        DispatchQueue.main.async {
            self.isRecording = true
            self.recordingDuration = 0
            self.statusText = "Merekam video \(resolution.label) dengan 3D LUT..."
        }
        return nil
    }

    func stopRecording(completion: @escaping (Result<URL, Error>) -> Void) {
        recordingLock.lock()
        guard let writer = assetWriter, let outputURL = recordingOutputURL else {
            recordingLock.unlock()
            DispatchQueue.main.async {
                self.isRecording = false
                completion(.failure(VideoExportError.exportFailed("Tidak ada sesi rekaman aktif.")))
            }
            return
        }
        let vInput = videoWriterInput
        let aInput = audioWriterInput
        let started = recordingSessionStarted
        assetWriter = nil
        videoWriterInput = nil
        audioWriterInput = nil
        pixelBufferAdaptor = nil
        recordingOutputURL = nil
        recordingSessionStarted = false
        recordingStartTime = .invalid
        recordingLock.unlock()

        DispatchQueue.main.async {
            self.isRecording = false
            self.statusText = "Menyelesaikan file video..."
        }

        guard started else {
            writer.cancelWriting()
            try? FileManager.default.removeItem(at: outputURL)
            DispatchQueue.main.async {
                completion(.failure(VideoExportError.emptyOutput))
            }
            return
        }

        vInput?.markAsFinished()
        aInput?.markAsFinished()
        writer.finishWriting {
            DispatchQueue.main.async {
                if writer.status == .completed {
                    let attrs = try? FileManager.default.attributesOfItem(atPath: outputURL.path)
                    let size = (attrs?[.size] as? NSNumber)?.int64Value ?? 0
                    if size > 0 {
                        completion(.success(outputURL))
                    } else {
                        try? FileManager.default.removeItem(at: outputURL)
                        completion(.failure(VideoExportError.emptyOutput))
                    }
                } else {
                    try? FileManager.default.removeItem(at: outputURL)
                    completion(.failure(VideoExportError.exportFailed(writer.error?.localizedDescription ?? "Unknown")))
                }
            }
        }
    }

    private func configureAndStart() {
        let targetPosition = cameraPosition
        let targetResolution = selectedResolution

        sessionQueue.async { [weak self] in
            guard let self else { return }
            self.session.beginConfiguration()

            self.session.inputs.forEach { self.session.removeInput($0) }
            self.session.outputs.forEach { self.session.removeOutput($0) }

            let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: targetPosition)
                ?? AVCaptureDevice.default(for: .video)

            guard let device,
                  let input = try? AVCaptureDeviceInput(device: device),
                  self.session.canAddInput(input) else {
                self.session.commitConfiguration()
                DispatchQueue.main.async {
                    self.isRunning = false
                    self.cameraState = .unavailable("Kamera perangkat tidak tersedia di lingkungan ini (mis. iOS Simulator). Gunakan iPhone fisik untuk Live Camera.")
                    self.statusText = "Kamera fisik tidak tersedia."
                }
                return
            }
            self.session.addInput(input)

            let supported = Self.detectSupportedResolutions(for: device)
            let appliedLabel = self.applyBestPreset(for: targetResolution, device: device)

            if AVCaptureDevice.authorizationStatus(for: .audio) == .authorized,
               let mic = AVCaptureDevice.default(for: .audio),
               let micInput = try? AVCaptureDeviceInput(device: mic),
               self.session.canAddInput(micInput) {
                self.session.addInput(micInput)
                self.audioDataOutput.setSampleBufferDelegate(self, queue: self.audioOutputQueue)
                if self.session.canAddOutput(self.audioDataOutput) {
                    self.session.addOutput(self.audioDataOutput)
                }
            }

            self.videoDataOutput.alwaysDiscardsLateVideoFrames = true
            self.videoDataOutput.videoSettings = [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA
            ]
            self.videoDataOutput.setSampleBufferDelegate(self, queue: self.videoOutputQueue)

            if self.session.canAddOutput(self.videoDataOutput) {
                self.session.addOutput(self.videoDataOutput)
                self.applyCurrentOrientation(to: self.videoDataOutput.connection(with: .video), position: targetPosition)
            }

            self.session.commitConfiguration()

            if !self.session.isRunning {
                self.session.startRunning()
            }

            DispatchQueue.main.async {
                self.supportedCameraResolutions = supported
                self.activeCaptureLabel = appliedLabel
                self.isRunning = true
                self.cameraState = .running
                self.statusText = "Kamera aktif (\(appliedLabel))"
            }
        }
    }

    private func applyCurrentOrientation(to connection: AVCaptureConnection?, position: AVCaptureDevice.Position) {
        guard let connection else { return }
        let deviceOrientation = UIDevice.current.orientation
        let angle: CGFloat
        let legacyOrientation: AVCaptureVideoOrientation
        switch deviceOrientation {
        case .landscapeLeft:
            angle = 0
            legacyOrientation = .landscapeRight
        case .landscapeRight:
            angle = 180
            legacyOrientation = .landscapeLeft
        case .portraitUpsideDown:
            angle = 270
            legacyOrientation = .portraitUpsideDown
        default:
            angle = 90
            legacyOrientation = .portrait
        }

        if #available(iOS 17.0, *) {
            if connection.isVideoRotationAngleSupported(angle) {
                connection.videoRotationAngle = angle
            }
        } else if connection.isVideoOrientationSupported {
            connection.videoOrientation = legacyOrientation
        }
        if position == .front && connection.isVideoMirroringSupported {
            connection.isVideoMirrored = true
        }
    }

    private static func detectSupportedResolutions(for device: AVCaptureDevice) -> Set<VideoExportResolution> {
        var maxShortSide = 720
        for format in device.formats {
            let dims = CMVideoFormatDescriptionGetDimensions(format.formatDescription)
            let shortSide = Int(min(dims.width, dims.height))
            if shortSide > maxShortSide {
                maxShortSide = shortSide
            }
        }
        var supported: Set<VideoExportResolution> = []
        for res in VideoExportResolution.allCases {
            if maxShortSide >= res.shortSide {
                supported.insert(res)
            }
        }
        if supported.isEmpty {
            supported.insert(.res720p)
        }
        return supported
    }

    private func applyBestPreset(for resolution: VideoExportResolution, device: AVCaptureDevice) -> String {
        switch resolution {
        case .res720p:
            if session.canSetSessionPreset(.hd1280x720) {
                session.sessionPreset = .hd1280x720
                return "720p"
            }
        case .res1080p:
            if session.canSetSessionPreset(.hd1920x1080) {
                session.sessionPreset = .hd1920x1080
                return "1080p"
            }
        case .res2K, .res4K, .res8K:
            if session.canSetSessionPreset(.hd4K3840x2160) {
                session.sessionPreset = .hd4K3840x2160
                return resolution == .res8K ? "4K sensor -> 8K output" : resolution.label
            }
            if session.canSetSessionPreset(.hd1920x1080) {
                session.sessionPreset = .hd1920x1080
                return "1080p sensor -> \(resolution.label)"
            }
        }
        if session.canSetSessionPreset(.hd1280x720) {
            session.sessionPreset = .hd1280x720
            return "720p"
        }
        return "Auto"
    }

    private func appendRecordingVideoFrame(_ sampleBuffer: CMSampleBuffer) {
        recordingLock.lock()
        guard let writer = assetWriter,
              let vInput = videoWriterInput,
              let adaptor = pixelBufferAdaptor else {
            recordingLock.unlock()
            return
        }
        let engine = recordingEngine
        let cache = recordingTextureCache
        let outW = recordingOutWidth
        let outH = recordingOutHeight
        let lutTex = recordingLutTexture
        let lutSize = recordingLutSize
        let intensity = recordingIntensity
        let dMin = recordingDomainMin
        let dMax = recordingDomainMax
        let sessionStarted = recordingSessionStarted
        let startTime = recordingStartTime
        recordingLock.unlock()

        guard writer.status == .writing, vInput.isReadyForMoreMediaData else { return }
        guard let srcPB = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        let pts = CMSampleBufferGetPresentationTimeStamp(sampleBuffer)

        if !sessionStarted {
            writer.startSession(atSourceTime: pts)
            recordingLock.lock()
            recordingSessionStarted = true
            recordingStartTime = pts
            recordingLock.unlock()
        }

        autoreleasepool {
            var dstPB: CVPixelBuffer?
            if let pool = adaptor.pixelBufferPool {
                CVPixelBufferPoolCreatePixelBuffer(kCFAllocatorDefault, pool, &dstPB)
            }
            guard let destPB = dstPB else { return }

            let srcW = CVPixelBufferGetWidth(srcPB)
            let srcH = CVPixelBufferGetHeight(srcPB)
            var renderedOnGPU = false

            // Fast zero-copy 1-pass Metal GPU render directly into destPB
            if let engine, let cache {
                var cvSrc: CVMetalTexture?
                var cvDst: CVMetalTexture?
                let srcOK = CVMetalTextureCacheCreateTextureFromImage(
                    kCFAllocatorDefault, cache, srcPB, nil, .bgra8Unorm, srcW, srcH, 0, &cvSrc
                ) == kCVReturnSuccess
                let dstOK = CVMetalTextureCacheCreateTextureFromImage(
                    kCFAllocatorDefault, cache, destPB, nil, .bgra8Unorm, outW, outH, 0, &cvDst
                ) == kCVReturnSuccess
                if srcOK, dstOK,
                   let cvSrc, let cvDst,
                   let srcTex = CVMetalTextureGetTexture(cvSrc),
                   let dstTex = CVMetalTextureGetTexture(cvDst) {
                    engine.renderToTexture(
                        sourceTexture: srcTex,
                        lutTexture: lutTex,
                        lutSize: lutSize,
                        intensity: intensity,
                        domainMin: dMin,
                        domainMax: dMax,
                        destinationTexture: dstTex
                    )
                    renderedOnGPU = true
                }
            }

            if !renderedOnGPU {
                let colorSpace = CGColorSpaceCreateDeviceRGB()
                let ciContext = engine?.ciContext ?? CIContext()
                let baseImage = CIImage(cvPixelBuffer: srcPB)
                let ext = baseImage.extent
                if ext.width > 0 && ext.height > 0 {
                    let scaleX = CGFloat(outW) / ext.width
                    let scaleY = CGFloat(outH) / ext.height
                    let scaled = baseImage
                        .transformed(by: CGAffineTransform(translationX: -ext.origin.x, y: -ext.origin.y))
                        .transformed(by: CGAffineTransform(scaleX: scaleX, y: scaleY))
                    ciContext.render(scaled, to: destPB, bounds: CGRect(x: 0, y: 0, width: outW, height: outH), colorSpace: colorSpace)
                }
            }

            adaptor.append(destPB, withPresentationTime: pts)
            let baseStart = startTime.isValid ? startTime : pts
            let elapsed = max(0, CMTimeGetSeconds(CMTimeSubtract(pts, baseStart)))
            DispatchQueue.main.async {
                self.recordingDuration = elapsed
            }
        }
    }

    private func appendRecordingAudioSample(_ sampleBuffer: CMSampleBuffer) {
        recordingLock.lock()
        guard recordingSessionStarted,
              let writer = assetWriter,
              writer.status == .writing,
              let aInput = audioWriterInput,
              aInput.isReadyForMoreMediaData else {
            recordingLock.unlock()
            return
        }
        recordingLock.unlock()
        aInput.append(sampleBuffer)
    }
}

extension LiveCameraManager: AVCaptureVideoDataOutputSampleBufferDelegate, AVCaptureAudioDataOutputSampleBufferDelegate {
    func captureOutput(
        _ output: AVCaptureOutput,
        didOutput sampleBuffer: CMSampleBuffer,
        from connection: AVCaptureConnection
    ) {
        if output === audioDataOutput {
            appendRecordingAudioSample(sampleBuffer)
            return
        }

        if let pb = CMSampleBufferGetImageBuffer(sampleBuffer) {
            snapshotLock.lock()
            latestPixelBuffer = pb
            snapshotLock.unlock()
        }
        appendRecordingVideoFrame(sampleBuffer)
        onSampleBuffer?(sampleBuffer)
    }
}

struct LiveCameraMetalPreview: UIViewRepresentable {
    let engine: MetalLutEngine?
    let lutTexture: MTLTexture?
    let lutSize: Int
    let intensity: Float
    let domainMin: SIMD3<Float>
    let domainMax: SIMD3<Float>
    let cameraManager: LiveCameraManager

    func makeCoordinator() -> Coordinator {
        Coordinator(engine: engine)
    }

    func makeUIView(context: Context) -> MTKView {
        let view = MTKView()
        view.device = engine?.device
        view.framebufferOnly = false
        view.colorPixelFormat = .bgra8Unorm
        view.enableSetNeedsDisplay = false
        view.isPaused = false
        view.preferredFramesPerSecond = 30
        view.delegate = context.coordinator

        context.coordinator.lutTexture = lutTexture
        context.coordinator.lutSize = lutSize
        context.coordinator.intensity = intensity
        context.coordinator.domainMin = domainMin
        context.coordinator.domainMax = domainMax

        cameraManager.onSampleBuffer = { [weak coordinator = context.coordinator] buffer in
            coordinator?.updateFrame(sampleBuffer: buffer)
        }
        return view
    }

    func updateUIView(_ uiView: MTKView, context: Context) {
        context.coordinator.lutTexture = lutTexture
        context.coordinator.lutSize = lutSize
        context.coordinator.intensity = intensity
        context.coordinator.domainMin = domainMin
        context.coordinator.domainMax = domainMax
    }

    final class Coordinator: NSObject, MTKViewDelegate {
        private let engine: MetalLutEngine?
        private var textureCache: CVMetalTextureCache?
        private var latestPixelBuffer: CVPixelBuffer?
        private let frameLock = NSLock()

        var lutTexture: MTLTexture?
        var lutSize: Int = 33
        var intensity: Float = 0.85
        var domainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0)
        var domainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1)

        init(engine: MetalLutEngine?) {
            self.engine = engine
            super.init()
            if let device = engine?.device {
                CVMetalTextureCacheCreate(kCFAllocatorDefault, nil, device, nil, &textureCache)
            }
        }

        func updateFrame(sampleBuffer: CMSampleBuffer) {
            guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
            frameLock.lock()
            latestPixelBuffer = pixelBuffer
            frameLock.unlock()
        }

        func mtkView(_ view: MTKView, drawableSizeWillChange size: CGSize) {}

        func draw(in view: MTKView) {
            guard let engine,
                  let drawable = view.currentDrawable,
                  let cache = textureCache else { return }

            frameLock.lock()
            let pixelBuffer = latestPixelBuffer
            frameLock.unlock()

            guard let pb = pixelBuffer else { return }
            let width = CVPixelBufferGetWidth(pb)
            let height = CVPixelBufferGetHeight(pb)

            var cvMetalTexture: CVMetalTexture?
            let status = CVMetalTextureCacheCreateTextureFromImage(
                kCFAllocatorDefault,
                cache,
                pb,
                nil,
                .bgra8Unorm,
                width,
                height,
                0,
                &cvMetalTexture
            )
            guard status == kCVReturnSuccess,
                  let metalTexRef = cvMetalTexture,
                  let sourceTexture = CVMetalTextureGetTexture(metalTexRef) else {
                return
            }

            engine.renderToDrawable(
                sourceTexture: sourceTexture,
                lutTexture: lutTexture,
                lutSize: lutSize,
                intensity: intensity,
                domainMin: domainMin,
                domainMax: domainMax,
                drawable: drawable,
                viewSize: view.drawableSize
            )
        }
    }
}
