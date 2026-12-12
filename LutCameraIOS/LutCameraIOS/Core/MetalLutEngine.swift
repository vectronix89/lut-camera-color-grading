import CoreImage
import Foundation
import Metal
import MetalKit
import UIKit

final class MetalLutEngine {
    struct LutUniforms {
        var intensity: Float
        var lutSize: Float
    }

    let device: MTLDevice
    let commandQueue: MTLCommandQueue
    private let pipelineState: MTLRenderPipelineState
    private let textureLoader: MTKTextureLoader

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

        guard let pipeline = try? device.makeRenderPipelineState(descriptor: descriptor) else {
            return nil
        }

        self.device = device
        self.commandQueue = queue
        self.pipelineState = pipeline
        self.textureLoader = MTKTextureLoader(device: device)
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
            lutSize: Float(lutSize)
        )

        encoder.setRenderPipelineState(pipelineState)
        encoder.setFragmentTexture(sourceTexture, index: 0)
        encoder.setFragmentTexture(lutTexture ?? makeFallback3DTexture(), index: 1)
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

        var uniforms = LutUniforms(
            intensity: lutTexture == nil ? 0.0 : intensity,
            lutSize: Float(lutSize)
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
        encoder.setFragmentTexture(lutTexture ?? makeFallback3DTexture(), index: 1)
        encoder.setFragmentBytes(&uniforms, length: MemoryLayout<LutUniforms>.stride, index: 0)
        encoder.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
        encoder.endEncoding()

        cmdBuffer.present(drawable)
        cmdBuffer.commit()
    }

    func apply(lutTexture: MTLTexture?, lutSize: Int, intensity: Float, to image: UIImage) -> UIImage? {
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
            destinationTexture: outTexture
        )

        guard let ciImage = CIImage(mtlTexture: outTexture, options: [.colorSpace: CGColorSpaceCreateDeviceRGB()]) else {
            return image
        }
        let flipped = ciImage.transformed(by: CGAffineTransform(scaleX: 1, y: -1)
            .translatedBy(x: 0, y: -CGFloat(outTexture.height)))
        let context = CIContext(mtlDevice: device)
        guard let outputCG = context.createCGImage(flipped, from: flipped.extent) else {
            return image
        }
        return UIImage(cgImage: outputCG, scale: normalizedImage.scale, orientation: .up)
    }

    private func makeFallback3DTexture() -> MTLTexture? {
        let desc = MTLTextureDescriptor()
        desc.textureType = .type3D
        desc.pixelFormat = .rgba32Float
        desc.width = 2
        desc.height = 2
        desc.depth = 2
        desc.usage = [.shaderRead]
        return device.makeTexture(descriptor: desc)
    }
}

private extension UIImage {
    func normalizedOrientation() -> UIImage {
        if imageOrientation == .up { return self }
        UIGraphicsBeginImageContextWithOptions(size, false, scale)
        draw(in: CGRect(origin: .zero, size: size))
        let normalized = UIGraphicsGetImageFromCurrentImageContext()
        UIGraphicsEndImageContext()
        return normalized ?? self
    }
}
