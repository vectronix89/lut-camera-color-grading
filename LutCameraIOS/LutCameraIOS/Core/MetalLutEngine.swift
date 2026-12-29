import CoreImage
import CoreVideo
import Foundation
import ImageIO
import Metal
import MetalKit
import simd
import UIKit

final class MetalLutEngine {
    struct LutUniforms {
        var intensity: Float
        var lutSize: Float
        var uvScale: SIMD2<Float>
        var uvOffset: SIMD2<Float>
        var orientationMode: UInt32 = 0
        var _pad0: UInt32 = 0
        var domainMin: SIMD4<Float>
        var domainMax: SIMD4<Float>
    }

    let device: MTLDevice
    let commandQueue: MTLCommandQueue
    let ciContext: CIContext
    private let pipelineState: MTLRenderPipelineState
    private let textureLoader: MTKTextureLoader
    private let fallback3DTexture: MTLTexture

    // Lightweight single-entry source texture cache for instant intensity slider & re-grading
    private let cacheLock = NSLock()
    private var cachedSourceImageId: ObjectIdentifier?
    private var cachedSourceTexture: MTLTexture?

    init?() {
        guard let device = MTLCreateSystemDefaultDevice(),
              let queue = device.makeCommandQueue(),
              let library = device.makeDefaultLibrary(),
              let vertexFunc = library.makeFunction(name: "lutVertexShader"),
              let fragmentFunc = library.makeFunction(name: "lutFragmentShader") else {
            return nil
        }

        let descriptor = MTLRenderPipelineDescriptor()
        descriptor.vertexFunction = vertexFunc
        descriptor.fragmentFunction = fragmentFunc
        descriptor.colorAttachments[0].pixelFormat = .bgra8Unorm

        guard let pipeline = try? device.makeRenderPipelineState(descriptor: descriptor),
              let fallback = Self.createFallback3DTexture(device: device) else {
            return nil
        }

        self.device = device
        self.commandQueue = queue
        self.ciContext = CIContext(mtlDevice: device)
        self.pipelineState = pipeline
        self.textureLoader = MTKTextureLoader(device: device)
        self.fallback3DTexture = fallback
    }

    func makeLutTexture(from lut: CubeLutData) -> MTLTexture? {
        let size = lut.size
        let desc = MTLTextureDescriptor()
        desc.textureType = .type3D
        desc.pixelFormat = .rgba16Float
        desc.width = size
        desc.height = size
        desc.depth = size
        desc.storageMode = .shared
        desc.usage = [.shaderRead]

        guard let texture = device.makeTexture(descriptor: desc) else { return nil }
        let halfValues = lut.rgbaValues.map { Self.floatToHalfBits($0) }
        let bytesPerRow = size * 4 * MemoryLayout<UInt16>.stride
        let bytesPerImage = bytesPerRow * size

        halfValues.withUnsafeBytes { rawPtr in
            guard let base = rawPtr.baseAddress else { return }
            texture.replace(
                region: MTLRegionMake3D(0, 0, 0, size, size, size),
                mipmapLevel: 0,
                slice: 0,
                withBytes: base,
                bytesPerRow: bytesPerRow,
                bytesPerImage: bytesPerImage
            )
        }
        return texture
    }

    static func orientationMode(for orientation: CGImagePropertyOrientation) -> UInt32 {
        switch orientation {
        case .up: return 0
        case .right: return 1
        case .down: return 2
        case .left: return 3
        case .upMirrored: return 4
        case .rightMirrored: return 5
        case .downMirrored: return 6
        case .leftMirrored: return 7
        }
    }

    func renderToTexture(
        sourceTexture: MTLTexture,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        domainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0),
        domainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1),
        orientation: CGImagePropertyOrientation = .up,
        destinationTexture: MTLTexture
    ) {
        let passDesc = MTLRenderPassDescriptor()
        passDesc.colorAttachments[0].texture = destinationTexture
        passDesc.colorAttachments[0].loadAction = .dontCare
        passDesc.colorAttachments[0].storeAction = .store

        guard let cmdBuffer = commandQueue.makeCommandBuffer(),
              let encoder = cmdBuffer.makeRenderCommandEncoder(descriptor: passDesc) else {
            return
        }

        var uniforms = LutUniforms(
            intensity: lutTexture == nil ? 0.0 : intensity,
            lutSize: Float(lutSize),
            uvScale: SIMD2<Float>(1, 1),
            uvOffset: SIMD2<Float>(0, 0),
            orientationMode: Self.orientationMode(for: orientation),
            domainMin: SIMD4<Float>(domainMin, 0),
            domainMax: SIMD4<Float>(domainMax, 0)
        )

        encoder.setViewport(MTLViewport(
            originX: 0,
            originY: 0,
            width: Double(max(destinationTexture.width, 1)),
            height: Double(max(destinationTexture.height, 1)),
            znear: 0,
            zfar: 1
        ))
        encoder.setRenderPipelineState(pipelineState)
        encoder.setFragmentTexture(sourceTexture, index: 0)
        encoder.setFragmentTexture(lutTexture ?? fallback3DTexture, index: 1)
        encoder.setFragmentBytes(&uniforms, length: MemoryLayout<LutUniforms>.stride, index: 0)
        encoder.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
        encoder.endEncoding()

        cmdBuffer.commit()
        cmdBuffer.waitUntilCompleted()
    }

    /// Direct 1-pass GPU grading from a CVPixelBuffer to a UIImage (no intermediate CIContext or CGContext upload).
    func applyToPixelBuffer(
        _ pixelBuffer: CVPixelBuffer,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        domainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0),
        domainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1)
    ) -> UIImage? {
        let width = CVPixelBufferGetWidth(pixelBuffer)
        let height = CVPixelBufferGetHeight(pixelBuffer)
        guard width > 0, height > 0 else { return nil }

        var cache: CVMetalTextureCache?
        guard CVMetalTextureCacheCreate(kCFAllocatorDefault, nil, device, nil, &cache) == kCVReturnSuccess,
              let cache else { return nil }

        var cvSrc: CVMetalTexture?
        guard CVMetalTextureCacheCreateTextureFromImage(
            kCFAllocatorDefault, cache, pixelBuffer, nil, .bgra8Unorm, width, height, 0, &cvSrc
        ) == kCVReturnSuccess, let cvSrc, let srcTex = CVMetalTextureGetTexture(cvSrc) else {
            return nil
        }

        let outDesc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .bgra8Unorm,
            width: width,
            height: height,
            mipmapped: false
        )
        outDesc.storageMode = .shared
        outDesc.usage = [.renderTarget, .shaderRead]
        guard let outTex = device.makeTexture(descriptor: outDesc) else { return nil }

        renderToTexture(
            sourceTexture: srcTex,
            lutTexture: lutTexture,
            lutSize: lutSize,
            intensity: intensity,
            domainMin: domainMin,
            domainMax: domainMax,
            destinationTexture: outTex
        )
        return makeUIImage(fromBGRA8Texture: outTex, scale: 1.0)
    }

    func renderToDrawable(
        sourceTexture: MTLTexture,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        domainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0),
        domainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1),
        drawable: CAMetalDrawable,
        viewSize: CGSize
    ) {
        let passDesc = MTLRenderPassDescriptor()
        passDesc.colorAttachments[0].texture = drawable.texture
        passDesc.colorAttachments[0].loadAction = .clear
        passDesc.colorAttachments[0].clearColor = MTLClearColor(red: 0, green: 0, blue: 0, alpha: 1)
        passDesc.colorAttachments[0].storeAction = .store

        guard let cmdBuffer = commandQueue.makeCommandBuffer(),
              let encoder = cmdBuffer.makeRenderCommandEncoder(descriptor: passDesc) else {
            return
        }

        let (uvScale, uvOffset) = Self.aspectFillUVTransform(
            sourceWidth: CGFloat(max(sourceTexture.width, 1)),
            sourceHeight: CGFloat(max(sourceTexture.height, 1)),
            targetWidth: max(viewSize.width, 1),
            targetHeight: max(viewSize.height, 1)
        )

        var uniforms = LutUniforms(
            intensity: lutTexture == nil ? 0.0 : intensity,
            lutSize: Float(lutSize),
            uvScale: uvScale,
            uvOffset: uvOffset,
            domainMin: SIMD4<Float>(domainMin, 0),
            domainMax: SIMD4<Float>(domainMax, 0)
        )

        encoder.setViewport(MTLViewport(
            originX: 0,
            originY: 0,
            width: Double(max(viewSize.width, 1)),
            height: Double(max(viewSize.height, 1)),
            znear: 0,
            zfar: 1
        ))
        encoder.setRenderPipelineState(pipelineState)
        encoder.setFragmentTexture(sourceTexture, index: 0)
        encoder.setFragmentTexture(lutTexture ?? fallback3DTexture, index: 1)
        encoder.setFragmentBytes(&uniforms, length: MemoryLayout<LutUniforms>.stride, index: 0)
        encoder.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
        encoder.endEncoding()

        cmdBuffer.present(drawable)
        cmdBuffer.commit()
    }

    func apply(
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        domainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0),
        domainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1),
        to image: UIImage
    ) -> UIImage? {
        if lutTexture == nil || intensity <= 0.0001 {
            return image
        }
        let normalizedImage = image.normalizedOrientation()
        guard let cgImage = normalizedImage.cgImage,
              let srcTexture = cachedOrMakeSourceTexture(from: cgImage) else {
            return image
        }

        let outDesc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .bgra8Unorm,
            width: srcTexture.width,
            height: srcTexture.height,
            mipmapped: false
        )
        outDesc.storageMode = .shared
        outDesc.usage = [.renderTarget, .shaderRead]
        guard let outTexture = device.makeTexture(descriptor: outDesc) else { return image }

        renderToTexture(
            sourceTexture: srcTexture,
            lutTexture: lutTexture,
            lutSize: lutSize,
            intensity: intensity,
            domainMin: domainMin,
            domainMax: domainMax,
            destinationTexture: outTexture
        )

        return makeUIImage(fromBGRA8Texture: outTexture, scale: normalizedImage.scale) ?? image
    }

    private func cachedOrMakeSourceTexture(from cgImage: CGImage) -> MTLTexture? {
        let key = ObjectIdentifier(cgImage)
        cacheLock.lock()
        if cachedSourceImageId == key, let cached = cachedSourceTexture {
            cacheLock.unlock()
            return cached
        }
        cacheLock.unlock()

        guard let created = makeSourceTexture(from: cgImage) else { return nil }
        cacheLock.lock()
        cachedSourceImageId = key
        cachedSourceTexture = created
        cacheLock.unlock()
        return created
    }

    private func makeSourceTexture(from cgImage: CGImage) -> MTLTexture? {
        let width = cgImage.width
        let height = cgImage.height
        guard width > 0, height > 0 else { return nil }

        let bytesPerRow = width * 4
        var rgbaBytes = [UInt8](repeating: 0, count: bytesPerRow * height)
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        let bitmapInfo = CGBitmapInfo.byteOrder32Big.rawValue | CGImageAlphaInfo.premultipliedLast.rawValue

        guard let context = CGContext(
            data: &rgbaBytes,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: bytesPerRow,
            space: colorSpace,
            bitmapInfo: bitmapInfo
        ) else {
            return nil
        }

        context.draw(cgImage, in: CGRect(x: 0, y: 0, width: width, height: height))

        let desc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .rgba8Unorm,
            width: width,
            height: height,
            mipmapped: false
        )
        desc.storageMode = .shared
        desc.usage = [.shaderRead]
        guard let texture = device.makeTexture(descriptor: desc) else { return nil }

        rgbaBytes.withUnsafeBytes { rawPtr in
            guard let base = rawPtr.baseAddress else { return }
            texture.replace(
                region: MTLRegionMake2D(0, 0, width, height),
                mipmapLevel: 0,
                withBytes: base,
                bytesPerRow: bytesPerRow
            )
        }
        return texture
    }

    private func makeUIImage(fromBGRA8Texture texture: MTLTexture, scale: CGFloat) -> UIImage? {
        let width = texture.width
        let height = texture.height
        guard width > 0, height > 0 else { return nil }

        let bytesPerRow = width * 4
        var bgraBytes = [UInt8](repeating: 0, count: bytesPerRow * height)
        texture.getBytes(
            &bgraBytes,
            bytesPerRow: bytesPerRow,
            from: MTLRegionMake2D(0, 0, width, height),
            mipmapLevel: 0
        )

        let data = Data(bgraBytes)
        guard let provider = CGDataProvider(data: data as CFData) else { return nil }
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        let bitmapInfo = CGBitmapInfo(
            rawValue: CGBitmapInfo.byteOrder32Little.rawValue | CGImageAlphaInfo.premultipliedFirst.rawValue
        )
        guard let outputCG = CGImage(
            width: width,
            height: height,
            bitsPerComponent: 8,
            bitsPerPixel: 32,
            bytesPerRow: bytesPerRow,
            space: colorSpace,
            bitmapInfo: bitmapInfo,
            provider: provider,
            decode: nil,
            shouldInterpolate: true,
            intent: .defaultIntent
        ) else {
            return nil
        }
        return UIImage(cgImage: outputCG, scale: scale, orientation: .up)
    }

    static func floatToHalfBits(_ value: Float) -> UInt16 {
        #if arch(arm64)
        return Float16(value).bitPattern
        #else
        let bits = value.bitPattern
        let sign = UInt16((bits >> 16) & 0x8000)
        let exp = Int((bits >> 23) & 0xFF) - 127 + 15
        let mantissa = bits & 0x007FFFFF
        if exp <= 0 {
            if exp < -10 { return sign }
            let m = (mantissa | 0x00800000) >> UInt32(1 - exp)
            return sign | UInt16((m + 0x00001000) >> 13)
        } else if exp >= 31 {
            return sign | 0x7C00
        }
        return sign | UInt16(exp << 10) | UInt16((mantissa + 0x00001000) >> 13)
        #endif
    }

    static func aspectFillUVTransform(
        sourceWidth: CGFloat,
        sourceHeight: CGFloat,
        targetWidth: CGFloat,
        targetHeight: CGFloat
    ) -> (SIMD2<Float>, SIMD2<Float>) {
        let srcAspect = max(sourceWidth, 1) / max(sourceHeight, 1)
        let dstAspect = max(targetWidth, 1) / max(targetHeight, 1)

        if srcAspect > dstAspect {
            let scaleX = Float(dstAspect / srcAspect)
            return (SIMD2<Float>(scaleX, 1.0), SIMD2<Float>((1.0 - scaleX) * 0.5, 0.0))
        } else {
            let scaleY = Float(srcAspect / dstAspect)
            return (SIMD2<Float>(1.0, scaleY), SIMD2<Float>(0.0, (1.0 - scaleY) * 0.5))
        }
    }

    private static func createFallback3DTexture(device: MTLDevice) -> MTLTexture? {
        let desc = MTLTextureDescriptor()
        desc.textureType = .type3D
        desc.pixelFormat = .rgba16Float
        desc.width = 2
        desc.height = 2
        desc.depth = 2
        desc.storageMode = .shared
        desc.usage = [.shaderRead]
        guard let texture = device.makeTexture(descriptor: desc) else { return nil }
        let identity: [UInt16] = [
            0, 0, 0, 1,  1, 0, 0, 1,
            0, 1, 0, 1,  1, 1, 0, 1,
            0, 0, 1, 1,  1, 0, 1, 1,
            0, 1, 1, 1,  1, 1, 1, 1
        ].map { floatToHalfBits(Float($0)) }
        let bytesPerRow = 2 * 4 * MemoryLayout<UInt16>.stride
        let bytesPerImage = bytesPerRow * 2
        identity.withUnsafeBytes { rawPtr in
            guard let base = rawPtr.baseAddress else { return }
            texture.replace(
                region: MTLRegionMake3D(0, 0, 0, 2, 2, 2),
                mipmapLevel: 0,
                slice: 0,
                withBytes: base,
                bytesPerRow: bytesPerRow,
                bytesPerImage: bytesPerImage
            )
        }
        return texture
    }
}

private extension UIImage {
    func normalizedOrientation() -> UIImage {
        if imageOrientation == .up { return self }
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = scale
        let renderer = UIGraphicsImageRenderer(size: size, format: format)
        return renderer.image { _ in
            draw(in: CGRect(origin: .zero, size: size))
        }
    }
}
