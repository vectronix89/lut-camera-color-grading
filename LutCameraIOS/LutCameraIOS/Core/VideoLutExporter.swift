import AVFoundation
import CoreImage
import Foundation
import ImageIO
import Metal
import Photos
import simd
import UIKit

enum VideoExportResolution: String, CaseIterable, Identifiable {
    case res720p
    case res1080p
    case res2K
    case res4K
    case res8K

    var id: String { rawValue }

    var label: String {
        switch self {
        case .res720p: return "720p"
        case .res1080p: return "1080p"
        case .res2K: return "2K (1440p)"
        case .res4K: return "4K (2160p)"
        case .res8K: return "8K (4320p)"
        }
    }

    var shortSide: Int {
        switch self {
        case .res720p: return 720
        case .res1080p: return 1080
        case .res2K: return 1440
        case .res4K: return 2160
        case .res8K: return 4320
        }
    }

    var bitRate: Int {
        switch self {
        case .res720p: return 5_000_000
        case .res1080p: return 10_000_000
        case .res2K: return 20_000_000
        case .res4K: return 45_000_000
        case .res8K: return 95_000_000
        }
    }
}

enum VideoExportError: LocalizedError {
    case unreadableTrack
    case writerSetupFailed(String)
    case exportFailed(String)
    case emptyOutput

    var errorDescription: String? {
        switch self {
        case .unreadableTrack:
            return "Track video tidak dapat dibaca."
        case .writerSetupFailed(let reason):
            return "Gagal menyiapkan AVAssetWriter: \(reason)"
        case .exportFailed(let reason):
            return "Ekspor video gagal: \(reason)"
        case .emptyOutput:
            return "File hasil ekspor tidak valid atau kosong."
        }
    }
}

enum VideoLutExporter {
    /// Normalizes rotation metadata (0, 90, 180, 270 deg) and swaps width/height for 90/270 deg.
    static func normalizedRenderDimensions(for transform: CGAffineTransform, naturalSize: CGSize) -> CGSize {
        let angleRad = atan2(transform.b, transform.a)
        var angleDeg = Int((angleRad * 180.0 / .pi).rounded()) % 360
        if angleDeg < 0 { angleDeg += 360 }

        let rawW: CGFloat
        let rawH: CGFloat
        if angleDeg == 90 || angleDeg == 270 {
            rawW = max(2, naturalSize.height)
            rawH = max(2, naturalSize.width)
        } else {
            rawW = max(2, naturalSize.width)
            rawH = max(2, naturalSize.height)
        }
        return CGSize(width: rawW, height: rawH)
    }

    /// Computes even target dimensions preserving aspect ratio with the shorter side matched to the selected resolution.
    static func targetDimensions(
        baseWidth: Int,
        baseHeight: Int,
        resolution: VideoExportResolution
    ) -> (width: Int, height: Int) {
        let w = max(baseWidth, 2)
        let h = max(baseHeight, 2)
        let targetShort = max(resolution.shortSide, 2)

        let scaledW: Int
        let scaledH: Int
        if w <= h {
            let ratio = Double(targetShort) / Double(w)
            scaledW = targetShort
            scaledH = max(Int((Double(h) * ratio).rounded()), 2)
        } else {
            let ratio = Double(targetShort) / Double(h)
            scaledW = max(Int((Double(w) * ratio).rounded()), 2)
            scaledH = targetShort
        }

        let evenW = max((scaledW / 2) * 2, 2)
        let evenH = max((scaledH / 2) * 2, 2)
        return (evenW, evenH)
    }

    /// Maps an AVAssetTrack preferredTransform (top-down UIKit coords) to CoreImage EXIF orientation.
    static func exifOrientation(for transform: CGAffineTransform) -> CGImagePropertyOrientation {
        let det = transform.a * transform.d - transform.b * transform.c
        let isMirrored = det < 0
        let angleRad = atan2(transform.b, transform.a)
        var angleDeg = Int((angleRad * 180.0 / .pi).rounded()) % 360
        if angleDeg < 0 { angleDeg += 360 }

        if isMirrored {
            switch angleDeg {
            case 90: return .rightMirrored
            case 180: return .downMirrored
            case 270: return .leftMirrored
            default: return .upMirrored
            }
        } else {
            switch angleDeg {
            case 90: return .right
            case 180: return .down
            case 270: return .left
            default: return .up
            }
        }
    }

    static func exportVideo(
        sourceURL: URL,
        engine: MetalLutEngine?,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        domainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0),
        domainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1),
        resolution: VideoExportResolution = .res1080p,
        progressHandler: @escaping (Float) -> Void,
        completion: @escaping (Result<URL, Error>) -> Void
    ) {
        Task.detached(priority: .userInitiated) {
            let asset = AVURLAsset(url: sourceURL)
            guard let videoTrack = try? await asset.loadTracks(withMediaType: .video).first else {
                await MainActor.run { completion(.failure(VideoExportError.unreadableTrack)) }
                return
            }

            let preferredTransform = (try? await videoTrack.load(.preferredTransform)) ?? .identity
            let naturalSize = (try? await videoTrack.load(.naturalSize)) ?? CGSize(width: 1280, height: 720)
            let assetDuration = (try? await asset.load(.duration)) ?? .zero
            let audioTrack = try? await asset.loadTracks(withMediaType: .audio).first

            runExportPipeline(
                asset: asset,
                videoTrack: videoTrack,
                audioTrack: audioTrack,
                preferredTransform: preferredTransform,
                naturalSize: naturalSize,
                assetDuration: assetDuration,
                engine: engine,
                lutTexture: lutTexture,
                lutSize: lutSize,
                intensity: intensity,
                domainMin: domainMin,
                domainMax: domainMax,
                resolution: resolution,
                progressHandler: progressHandler,
                completion: completion
            )
        }
    }

    private static func runExportPipeline(
        asset: AVURLAsset,
        videoTrack: AVAssetTrack,
        audioTrack: AVAssetTrack?,
        preferredTransform: CGAffineTransform,
        naturalSize: CGSize,
        assetDuration: CMTime,
        engine: MetalLutEngine?,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        domainMin: SIMD3<Float>,
        domainMax: SIMD3<Float>,
        resolution: VideoExportResolution,
        progressHandler: @escaping (Float) -> Void,
        completion: @escaping (Result<URL, Error>) -> Void
    ) {
        DispatchQueue.global(qos: .userInitiated).async {
            let normalizedSize = normalizedRenderDimensions(
                for: preferredTransform,
                naturalSize: naturalSize
            )
            let target = targetDimensions(
                baseWidth: Int(normalizedSize.width.rounded()),
                baseHeight: Int(normalizedSize.height.rounded()),
                resolution: resolution
            )
            let outWidth = target.width
            let outHeight = target.height
            let orientation = exifOrientation(for: preferredTransform)

            let outputURL = FileManager.default.temporaryDirectory
                .appendingPathComponent("LUT_\(resolution.rawValue)_\(UUID().uuidString).mp4")
            try? FileManager.default.removeItem(at: outputURL)

            guard let reader = try? AVAssetReader(asset: asset) else {
                DispatchQueue.main.async {
                    completion(.failure(VideoExportError.writerSetupFailed("AVAssetReader init gagal")))
                }
                return
            }

            let readerOutputSettings: [String: Any] = [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                kCVPixelBufferMetalCompatibilityKey as String: true
            ]
            let readerVideoOutput = AVAssetReaderTrackOutput(track: videoTrack, outputSettings: readerOutputSettings)
            readerVideoOutput.alwaysCopiesSampleData = false
            guard reader.canAdd(readerVideoOutput) else {
                DispatchQueue.main.async {
                    completion(.failure(VideoExportError.writerSetupFailed("Video reader output tidak didukung")))
                }
                return
            }
            reader.add(readerVideoOutput)

            guard let writer = try? AVAssetWriter(outputURL: outputURL, fileType: .mp4) else {
                DispatchQueue.main.async {
                    completion(.failure(VideoExportError.writerSetupFailed("AVAssetWriter init gagal")))
                }
                return
            }

            let codecType: AVVideoCodecType = (max(outWidth, outHeight) > 4096) ? .hevc : .h264
            var compressionProps: [String: Any] = [
                AVVideoAverageBitRateKey: resolution.bitRate,
                AVVideoAllowFrameReorderingKey: false
            ]
            if codecType == .h264 {
                compressionProps[AVVideoProfileLevelKey] = AVVideoProfileLevelH264HighAutoLevel
            }
            let writerVideoSettings: [String: Any] = [
                AVVideoCodecKey: codecType,
                AVVideoWidthKey: outWidth,
                AVVideoHeightKey: outHeight,
                AVVideoCompressionPropertiesKey: compressionProps
            ]
            let writerVideoInput = AVAssetWriterInput(mediaType: .video, outputSettings: writerVideoSettings)
            writerVideoInput.expectsMediaDataInRealTime = false

            let adaptorAttributes: [String: Any] = [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                kCVPixelBufferWidthKey as String: outWidth,
                kCVPixelBufferHeightKey as String: outHeight,
                kCVPixelBufferMetalCompatibilityKey as String: true
            ]
            let adaptor = AVAssetWriterInputPixelBufferAdaptor(
                assetWriterInput: writerVideoInput,
                sourcePixelBufferAttributes: adaptorAttributes
            )
            guard writer.canAdd(writerVideoInput) else {
                DispatchQueue.main.async {
                    completion(.failure(VideoExportError.writerSetupFailed("Resolusi \(resolution.label) tidak didukung encoder perangkat")))
                }
                return
            }
            writer.add(writerVideoInput)

            // Optional audio passthrough
            var readerAudioOutput: AVAssetReaderTrackOutput?
            var writerAudioInput: AVAssetWriterInput?
            if let audioTrack {
                let audioOut = AVAssetReaderTrackOutput(track: audioTrack, outputSettings: nil)
                audioOut.alwaysCopiesSampleData = false
                let audioIn = AVAssetWriterInput(mediaType: .audio, outputSettings: nil)
                audioIn.expectsMediaDataInRealTime = false
                if reader.canAdd(audioOut) && writer.canAdd(audioIn) {
                    reader.add(audioOut)
                    writer.add(audioIn)
                    readerAudioOutput = audioOut
                    writerAudioInput = audioIn
                }
            }

            guard reader.startReading() else {
                DispatchQueue.main.async {
                    completion(.failure(VideoExportError.exportFailed(reader.error?.localizedDescription ?? "Reader gagal mulai")))
                }
                return
            }
            guard writer.startWriting() else {
                reader.cancelReading()
                DispatchQueue.main.async {
                    completion(.failure(VideoExportError.writerSetupFailed(writer.error?.localizedDescription ?? "Writer gagal mulai")))
                }
                return
            }
            writer.startSession(atSourceTime: .zero)

            let durationSeconds = max(CMTimeGetSeconds(assetDuration), 0.001)
            let fallbackCIContext = engine == nil ? CIContext() : nil
            let colorSpace = CGColorSpaceCreateDeviceRGB()
            var textureCache: CVMetalTextureCache?
            if let device = engine?.device {
                CVMetalTextureCacheCreate(kCFAllocatorDefault, nil, device, nil, &textureCache)
            }

            let group = DispatchGroup()
            let videoQueue = DispatchQueue(label: "com.vectronix89.lutcamera.export.video")
            let audioQueue = DispatchQueue(label: "com.vectronix89.lutcamera.export.audio")

            var videoFinished = false
            var frameCount = 0
            var lastReportedPercent = -1
            group.enter()
            writerVideoInput.requestMediaDataWhenReady(on: videoQueue) {
                while writerVideoInput.isReadyForMoreMediaData && !videoFinished {
                    if writer.status == .failed || writer.status == .cancelled || reader.status == .failed {
                        videoFinished = true
                        writerVideoInput.markAsFinished()
                        group.leave()
                        return
                    }

                    guard let sampleBuffer = readerVideoOutput.copyNextSampleBuffer() else {
                        videoFinished = true
                        writerVideoInput.markAsFinished()
                        group.leave()
                        return
                    }

                    autoreleasepool {
                        let pts = CMSampleBufferGetPresentationTimeStamp(sampleBuffer)
                        if let srcPB = CMSampleBufferGetImageBuffer(sampleBuffer),
                           let dstPB = makePixelBuffer(from: adaptor.pixelBufferPool, width: outWidth, height: outHeight) {
                            let ok = renderFrameToPixelBuffer(
                                sourcePixelBuffer: srcPB,
                                destPixelBuffer: dstPB,
                                outWidth: outWidth,
                                outHeight: outHeight,
                                orientation: orientation,
                                engine: engine,
                                fallbackCIContext: fallbackCIContext,
                                colorSpace: colorSpace,
                                textureCache: textureCache,
                                lutTexture: lutTexture,
                                lutSize: lutSize,
                                intensity: intensity,
                                domainMin: domainMin,
                                domainMax: domainMax
                            )
                            if ok {
                                adaptor.append(dstPB, withPresentationTime: pts)
                            }
                        }

                        frameCount += 1
                        if frameCount % 30 == 0, let cache = textureCache {
                            CVMetalTextureCacheFlush(cache, 0)
                        }

                        let pct = min(max(Float(CMTimeGetSeconds(pts) / durationSeconds), 0.0), 0.99)
                        let wholePct = Int(pct * 100)
                        if wholePct != lastReportedPercent {
                            lastReportedPercent = wholePct
                            DispatchQueue.main.async { progressHandler(pct) }
                        }
                    }
                }
            }

            if let audioOut = readerAudioOutput, let audioIn = writerAudioInput {
                var audioFinished = false
                group.enter()
                audioIn.requestMediaDataWhenReady(on: audioQueue) {
                    while audioIn.isReadyForMoreMediaData && !audioFinished {
                        if writer.status == .failed || writer.status == .cancelled || reader.status == .failed {
                            audioFinished = true
                            audioIn.markAsFinished()
                            group.leave()
                            return
                        }
                        if let audioSample = audioOut.copyNextSampleBuffer() {
                            if !audioIn.append(audioSample) {
                                audioFinished = true
                                audioIn.markAsFinished()
                                group.leave()
                                return
                            }
                        } else {
                            audioFinished = true
                            audioIn.markAsFinished()
                            group.leave()
                            return
                        }
                    }
                }
            }

            group.notify(queue: DispatchQueue.global(qos: .userInitiated)) {
                if reader.status == .reading {
                    reader.cancelReading()
                }

                writer.finishWriting {
                    DispatchQueue.main.async {
                        if writer.status == .completed {
                            let attrs = try? FileManager.default.attributesOfItem(atPath: outputURL.path)
                            let fileSize = (attrs?[.size] as? NSNumber)?.int64Value ?? 0
                            if FileManager.default.fileExists(atPath: outputURL.path) && fileSize > 0 {
                                progressHandler(1.0)
                                completion(.success(outputURL))
                            } else {
                                try? FileManager.default.removeItem(at: outputURL)
                                completion(.failure(VideoExportError.emptyOutput))
                            }
                        } else {
                            try? FileManager.default.removeItem(at: outputURL)
                            completion(.failure(VideoExportError.exportFailed(
                                writer.error?.localizedDescription ?? reader.error?.localizedDescription ?? "Unknown"
                            )))
                        }
                    }
                }
            }
        }
    }

    private static func makePixelBuffer(from pool: CVPixelBufferPool?, width: Int, height: Int) -> CVPixelBuffer? {
        var pb: CVPixelBuffer?
        if let pool {
            CVPixelBufferPoolCreatePixelBuffer(kCFAllocatorDefault, pool, &pb)
        }
        if pb == nil {
            let attrs: [String: Any] = [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                kCVPixelBufferWidthKey as String: width,
                kCVPixelBufferHeightKey as String: height,
                kCVPixelBufferMetalCompatibilityKey as String: true
            ]
            CVPixelBufferCreate(kCFAllocatorDefault, width, height, kCVPixelFormatType_32BGRA, attrs as CFDictionary, &pb)
        }
        return pb
    }

    private static func renderFrameToPixelBuffer(
        sourcePixelBuffer: CVPixelBuffer,
        destPixelBuffer: CVPixelBuffer,
        outWidth: Int,
        outHeight: Int,
        orientation: CGImagePropertyOrientation,
        engine: MetalLutEngine?,
        fallbackCIContext: CIContext?,
        colorSpace: CGColorSpace,
        textureCache: CVMetalTextureCache?,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        domainMin: SIMD3<Float>,
        domainMax: SIMD3<Float>
    ) -> Bool {
        let srcW = CVPixelBufferGetWidth(sourcePixelBuffer)
        let srcH = CVPixelBufferGetHeight(sourcePixelBuffer)

        // Fast zero-copy 1-pass Metal GPU path (grading + orientation + scaling directly into destPixelBuffer)
        if let engine, let cache = textureCache {
            var cvSrc: CVMetalTexture?
            var cvDst: CVMetalTexture?
            let srcOK = CVMetalTextureCacheCreateTextureFromImage(
                kCFAllocatorDefault, cache, sourcePixelBuffer, nil, .bgra8Unorm, srcW, srcH, 0, &cvSrc
            ) == kCVReturnSuccess
            let dstOK = CVMetalTextureCacheCreateTextureFromImage(
                kCFAllocatorDefault, cache, destPixelBuffer, nil, .bgra8Unorm, outWidth, outHeight, 0, &cvDst
            ) == kCVReturnSuccess

            if srcOK, dstOK,
               let cvSrc, let cvDst,
               let srcTex = CVMetalTextureGetTexture(cvSrc),
               let dstTex = CVMetalTextureGetTexture(cvDst) {
                engine.renderToTexture(
                    sourceTexture: srcTex,
                    lutTexture: lutTexture,
                    lutSize: lutSize,
                    intensity: intensity,
                    domainMin: domainMin,
                    domainMax: domainMax,
                    orientation: orientation,
                    destinationTexture: dstTex
                )
                return true
            }
        }

        // CoreImage fallback only when Metal is unavailable
        let ciContext = fallbackCIContext ?? engine?.ciContext ?? CIContext()
        let baseImage = CIImage(cvPixelBuffer: sourcePixelBuffer)
        let oriented = baseImage.oriented(orientation)
        let ext = oriented.extent
        guard ext.width > 0 && ext.height > 0 else { return false }

        let scaleX = CGFloat(outWidth) / ext.width
        let scaleY = CGFloat(outHeight) / ext.height
        let normalized = oriented
            .transformed(by: CGAffineTransform(translationX: -ext.origin.x, y: -ext.origin.y))
            .transformed(by: CGAffineTransform(scaleX: scaleX, y: scaleY))

        let bounds = CGRect(x: 0, y: 0, width: outWidth, height: outHeight)
        ciContext.render(normalized, to: destPixelBuffer, bounds: bounds, colorSpace: colorSpace)
        return true
    }

    static func saveVideoToLibrary(
        fileURL: URL,
        deleteTempFileAfterSave: Bool = true,
        completion: @escaping (Bool, String?) -> Void
    ) {
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
            guard status == .authorized || status == .limited else {
                if deleteTempFileAfterSave {
                    try? FileManager.default.removeItem(at: fileURL)
                }
                DispatchQueue.main.async { completion(false, "Izin simpan video ditolak di Settings.") }
                return
            }
            PHPhotoLibrary.shared().performChanges({
                let request = PHAssetCreationRequest.forAsset()
                let options = PHAssetResourceCreationOptions()
                options.shouldMoveFile = deleteTempFileAfterSave
                request.addResource(with: .video, fileURL: fileURL, options: options)
            }) { success, error in
                if deleteTempFileAfterSave && FileManager.default.fileExists(atPath: fileURL.path) {
                    try? FileManager.default.removeItem(at: fileURL)
                }
                DispatchQueue.main.async {
                    completion(success, error?.localizedDescription)
                }
            }
        }
    }
}
