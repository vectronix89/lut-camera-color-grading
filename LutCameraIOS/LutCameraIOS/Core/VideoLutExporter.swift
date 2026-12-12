import AVFoundation
import CoreImage
import Foundation
import Metal
import Photos
import UIKit

enum VideoExportError: LocalizedError {
    case unreadableTrack
    case writerSetupFailed(String)
    case exportFailed(String)

    var errorDescription: String? {
        switch self {
        case .unreadableTrack:
            return "Track video tidak dapat dibaca."
        case .writerSetupFailed(let reason):
            return "Gagal menyiapkan AVAssetWriter: \(reason)"
        case .exportFailed(let reason):
            return "Ekspor video gagal: \(reason)"
        }
    }
}

enum VideoLutExporter {
    /// Normalizes rotation metadata (0, 90, 180, 270 deg) and swaps width/height for 90/270 deg.
    static func normalizedRenderDimensions(for transform: CGAffineTransform, naturalSize: CGSize) -> CGSize {
        let angleRad = atan2(transform.b, transform.a)
        var angleDeg = Int((angleRad * 180.0 / .pi).rounded()) % 360
        if angleDeg < 0 { angleDeg += 360 }

        if angleDeg == 90 || angleDeg == 270 {
            return CGSize(width: max(1, naturalSize.height), height: max(1, naturalSize.width))
        }
        return CGSize(width: max(1, naturalSize.width), height: max(1, naturalSize.height))
    }

    static func exportVideo(
        sourceURL: URL,
        engine: MetalLutEngine?,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        progressHandler: @escaping (Float) -> Void,
        completion: @escaping (Result<URL, Error>) -> Void
    ) {
        DispatchQueue.global(qos: .userInitiated).async {
            let asset = AVAsset(url: sourceURL)
            guard let videoTrack = asset.tracks(withMediaType: .video).first else {
                DispatchQueue.main.async { completion(.failure(VideoExportError.unreadableTrack)) }
                return
            }

            let outputSize = normalizedRenderDimensions(
                for: videoTrack.preferredTransform,
                naturalSize: videoTrack.naturalSize
            )
            let outWidth = Int(outputSize.width)
            let outHeight = Int(outputSize.height)

            let outputURL = FileManager.default.temporaryDirectory
                .appendingPathComponent("LUT_Export_\(UUID().uuidString).mp4")
            try? FileManager.default.removeItem(at: outputURL)

            guard let reader = try? AVAssetReader(asset: asset) else {
                DispatchQueue.main.async { completion(.failure(VideoExportError.writerSetupFailed("AVAssetReader init gagal"))) }
                return
            }

            let readerOutputSettings: [String: Any] = [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                kCVPixelBufferMetalCompatibilityKey as String: true
            ]
            let readerOutput = AVAssetReaderTrackOutput(track: videoTrack, outputSettings: readerOutputSettings)
            readerOutput.alwaysCopiesSampleData = false
            reader.add(readerOutput)

            guard let writer = try? AVAssetWriter(outputURL: outputURL, fileType: .mp4) else {
                DispatchQueue.main.async { completion(.failure(VideoExportError.writerSetupFailed("AVAssetWriter init gagal"))) }
                return
            }

            let writerInputSettings: [String: Any] = [
                AVVideoCodecKey: AVVideoCodecType.h264,
                AVVideoWidthKey: outWidth,
                AVVideoHeightKey: outHeight
            ]
            let writerInput = AVAssetWriterInput(mediaType: .video, outputSettings: writerInputSettings)
            writerInput.expectsMediaDataInRealTime = false

            let adaptorAttributes: [String: Any] = [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                kCVPixelBufferWidthKey as String: outWidth,
                kCVPixelBufferHeightKey as String: outHeight,
                kCVPixelBufferMetalCompatibilityKey as String: true
            ]
            let adaptor = AVAssetWriterInputPixelBufferAdaptor(
                assetWriterInput: writerInput,
                sourcePixelBufferAttributes: adaptorAttributes
            )
            writer.add(writerInput)

            reader.startReading()
            writer.startWriting()
            writer.startSession(atSourceTime: .zero)

            let durationSeconds = max(CMTimeGetSeconds(asset.duration), 0.001)
            var textureCache: CVMetalTextureCache?
            if let device = engine?.device {
                CVMetalTextureCacheCreate(kCFAllocatorDefault, nil, device, nil, &textureCache)
            }

            while reader.status == .reading {
                if writer.status == .failed || writer.status == .cancelled { break }
                guard writerInput.isReadyForMoreMediaData else {
                    Thread.sleep(forTimeInterval: 0.005)
                    continue
                }
                guard let sampleBuffer = readerOutput.copyNextSampleBuffer() else { break }
                let pts = CMSampleBufferGetPresentationTimeStamp(sampleBuffer)

                if let srcPB = CMSampleBufferGetImageBuffer(sampleBuffer),
                   let dstPB = makePixelBuffer(from: adaptor.pixelBufferPool, width: outWidth, height: outHeight) {
                    let gradedOK = renderFrameToPixelBuffer(
                        sourcePixelBuffer: srcPB,
                        destPixelBuffer: dstPB,
                        transform: videoTrack.preferredTransform,
                        engine: engine,
                        textureCache: textureCache,
                        lutTexture: lutTexture,
                        lutSize: lutSize,
                        intensity: intensity
                    )
                    if gradedOK {
                        adaptor.append(dstPB, withPresentationTime: pts)
                    } else {
                        adaptor.append(srcPB, withPresentationTime: pts)
                    }
                }

                let pct = min(max(Float(CMTimeGetSeconds(pts) / durationSeconds), 0.0), 1.0)
                DispatchQueue.main.async { progressHandler(pct) }
            }

            reader.cancelReading()
            writerInput.markAsFinished()
            writer.finishWriting {
                DispatchQueue.main.async {
                    if writer.status == .completed {
                        progressHandler(1.0)
                        completion(.success(outputURL))
                    } else {
                        completion(.failure(VideoExportError.exportFailed(writer.error?.localizedDescription ?? "Unknown")))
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
        transform: CGAffineTransform,
        engine: MetalLutEngine?,
        textureCache: CVMetalTextureCache?,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float
    ) -> Bool {
        guard let engine, let cache = textureCache else { return false }
        let w = CVPixelBufferGetWidth(sourcePixelBuffer)
        let h = CVPixelBufferGetHeight(sourcePixelBuffer)

        var cvSrc: CVMetalTexture?
        guard CVMetalTextureCacheCreateTextureFromImage(
            kCFAllocatorDefault, cache, sourcePixelBuffer, nil, .bgra8Unorm, w, h, 0, &cvSrc
        ) == kCVReturnSuccess, let cvSrc, let srcTex = CVMetalTextureGetTexture(cvSrc) else {
            return false
        }

        let dstW = CVPixelBufferGetWidth(destPixelBuffer)
        let dstH = CVPixelBufferGetHeight(destPixelBuffer)
        let outDesc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .bgra8Unorm,
            width: dstW,
            height: dstH,
            mipmapped: false
        )
        outDesc.usage = [.renderTarget, .shaderRead]
        guard let gradedTex = engine.device.makeTexture(descriptor: outDesc) else { return false }

        engine.renderToTexture(
            sourceTexture: srcTex,
            lutTexture: lutTexture,
            lutSize: lutSize,
            intensity: intensity,
            destinationTexture: gradedTex
        )

        let ciContext = CIContext(mtlDevice: engine.device)
        let ciImage = CIImage(mtlTexture: gradedTex, options: [.colorSpace: CGColorSpaceCreateDeviceRGB()])
        guard let image = ciImage else { return false }
        let oriented = image.transformed(by: transform)
        ciContext.render(oriented, to: destPixelBuffer)
        return true
    }

    static func saveVideoToLibrary(fileURL: URL, completion: @escaping (Bool, String?) -> Void) {
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
            guard status == .authorized || status == .limited else {
                DispatchQueue.main.async { completion(false, "Izin simpan video ditolak.") }
                return
            }
            PHPhotoLibrary.shared().performChanges({
                PHAssetChangeRequest.creationRequestForAssetFromVideo(atFileURL: fileURL)
            }) { success, error in
                DispatchQueue.main.async {
                    completion(success, error?.localizedDescription)
                }
            }
        }
    }
}
