import AVFoundation
import CoreImage
import CoreVideo
import Foundation
import Metal
import MetalKit
import simd
import SwiftUI
import UIKit

final class LiveCameraManager: NSObject, ObservableObject {
    @Published var isRunning = false
    @Published var permissionDenied = false
    @Published var statusText = "Kamera siap diinisialisasi"

    let session = AVCaptureSession()
    private let sessionQueue = DispatchQueue(label: "com.vectronix89.lutcamera.session")
    private let videoOutputQueue = DispatchQueue(label: "com.vectronix89.lutcamera.videoOutput")
    private let videoDataOutput = AVCaptureVideoDataOutput()
    private let snapshotLock = NSLock()
    private var latestPixelBuffer: CVPixelBuffer?

    var onSampleBuffer: ((CMSampleBuffer) -> Void)?

    func requestAndStart() {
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
                        self?.statusText = "Izin kamera ditolak. Aktifkan di Settings."
                    }
                }
            }
        case .denied, .restricted:
            DispatchQueue.main.async {
                self.permissionDenied = true
                self.statusText = "Izin kamera dibatasi. Buka Settings untuk mengizinkan."
            }
        @unknown default:
            break
        }
    }

    func stop() {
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
                self.statusText = "Live camera dihentikan."
            }
        }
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

    private func configureAndStart() {
        sessionQueue.async { [weak self] in
            guard let self else { return }
            self.session.beginConfiguration()
            self.session.sessionPreset = .hd1280x720

            self.session.inputs.forEach { self.session.removeInput($0) }
            self.session.outputs.forEach { self.session.removeOutput($0) }

            guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back),
                  let input = try? AVCaptureDeviceInput(device: device),
                  self.session.canAddInput(input) else {
                DispatchQueue.main.async {
                    self.statusText = "Perangkat kamera belakang tidak tersedia."
                }
                self.session.commitConfiguration()
                return
            }
            self.session.addInput(input)

            self.videoDataOutput.alwaysDiscardsLateVideoFrames = true
            self.videoDataOutput.videoSettings = [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA
            ]
            self.videoDataOutput.setSampleBufferDelegate(self, queue: self.videoOutputQueue)

            if self.session.canAddOutput(self.videoDataOutput) {
                self.session.addOutput(self.videoDataOutput)
                if let connection = self.videoDataOutput.connection(with: .video) {
                    if #available(iOS 17.0, *) {
                        if connection.isVideoRotationAngleSupported(90) {
                            connection.videoRotationAngle = 90
                        }
                    } else if connection.isVideoOrientationSupported {
                        connection.videoOrientation = .portrait
                    }
                }
            }

            self.session.commitConfiguration()

            if !self.session.isRunning {
                self.session.startRunning()
            }

            DispatchQueue.main.async {
                self.isRunning = true
                self.statusText = "Live Camera aktif (720p BGRA -> Metal 3D LUT)."
            }
        }
    }
}

extension LiveCameraManager: AVCaptureVideoDataOutputSampleBufferDelegate {
    func captureOutput(
        _ output: AVCaptureOutput,
        didOutput sampleBuffer: CMSampleBuffer,
        from connection: AVCaptureConnection
    ) {
        if let pb = CMSampleBufferGetImageBuffer(sampleBuffer) {
            snapshotLock.lock()
            latestPixelBuffer = pb
            snapshotLock.unlock()
        }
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
