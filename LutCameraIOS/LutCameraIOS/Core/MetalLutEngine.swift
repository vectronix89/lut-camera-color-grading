import CoreImage
import Foundation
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
        var _pad0: SIMD2<Float> = .zero
        var domainMin: SIMD4<Float>
        var domainMax: SIMD4<Float>
    }

    let device: MTLDevice
    let commandQueue: MTLCommandQueue
    let ciContext: CIContext
    private let pipelineState: MTLRenderPipelineState
    private let textureLoader: MTKTextureLoader
    private let fallback3DTexture: MTLTexture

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
        desc.pixelFormat = .rgba32Float
        desc.width = size
        desc.height = size
        desc.depth = size
        desc.usage = [.shaderRead]

        guard let texture = device.makeTexture(descriptor: desc) else { return nil }
        let bytesPerRow = size * 4 * MemoryLayout<Float>.stride
        let bytesPerImage = bytesPerRow * size

        lut.rgbaValues.withUnsafeBytes { rawPtr in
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

    func renderToTexture(
        sourceTexture: MTLTexture,
        lutTexture: MTLTexture?,
        lutSize: Int,
        intensity: Float,
        domainMin: SIMD3<Float> = SIMD3<Float>(0, 0, 0),
        domainMax: SIMD3<Float> = SIMD3<Float>(1, 1, 1),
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
        guard let cgImage = normalizedImage.cgImage else { return image }

        let options: [MTKTextureLoader.Option: Any] = [
            .SRGB: false,
            .textureUsage: NSNumber(value: MTLTextureUsage.shaderRead.rawValue)
        ]
        guard let srcTexture = try? textureLoader.newTexture(cgImage: cgImage, options: options) else {
            return image
        }

        let outDesc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .bgra8Unorm,
            width: srcTexture.width,
            height: srcTexture.height,
            mipmapped: false
        )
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

        guard let ciImage = CIImage(mtlTexture: outTexture, options: [.colorSpace: CGColorSpaceCreateDeviceRGB()]) else {
            return image
        }
        let flipped = ciImage.transformed(by: CGAffineTransform(scaleX: 1, y: -1)
            .translatedBy(x: 0, y: -CGFloat(outTexture.height)))
        guard let outputCG = ciContext.createCGImage(flipped, from: flipped.extent) else {
            return image
        }
        return UIImage(cgImage: outputCG, scale: normalizedImage.scale, orientation: .up)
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
        desc.pixelFormat = .rgba32Float
        desc.width = 2
        desc.height = 2
        desc.depth = 2
        desc.usage = [.shaderRead]
        guard let texture = device.makeTexture(descriptor: desc) else { return nil }
        let identity: [Float] = [
            0, 0, 0, 1,  1, 0, 0, 1,
            0, 1, 0, 1,  1, 1, 0, 1,
            0, 0, 1, 1,  1, 0, 1, 1,
            0, 1, 1, 1,  1, 1, 1, 1
        ]
        let bytesPerRow = 2 * 4 * MemoryLayout<Float>.stride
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
