package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.GPUBuffer
import com.jlj.kmp.wgpu.GPUBufferDescriptor
import com.jlj.kmp.wgpu.GPUCanvasContext
import com.jlj.kmp.wgpu.GPUCommandBuffer
import com.jlj.kmp.wgpu.GPUCommandEncoder
import com.jlj.kmp.wgpu.GPUExtent3D
import com.jlj.kmp.wgpu.GPUMapMode
import com.jlj.kmp.wgpu.GPUPrimitiveState
import com.jlj.kmp.wgpu.GPUQuerySet
import com.jlj.kmp.wgpu.GPURenderPassEncoder
import com.jlj.kmp.wgpu.GPUSampler
import com.jlj.kmp.wgpu.GPUSamplerDescriptor
import com.jlj.kmp.wgpu.GPUShaderModule
import com.jlj.kmp.wgpu.GPUTexture
import com.jlj.kmp.wgpu.GPUTextureDescriptor
import com.jlj.kmp.wgpu.GPUTextureView
import com.jlj.kmp.wgpu.GPUTextureViewDescriptor
import com.jlj.kmp.wgpu.GPUBindGroup
import com.jlj.kmp.wgpu.GPUBindGroupLayout
import com.jlj.kmp.wgpu.GPUPipelineLayout
import com.jlj.kmp.wgpu.GPURenderPipeline
import com.jlj.kmp.wgpu.textureCopyBytesPerRow

/**
 * Engine-internal 0.8-shaped GPU facade over the 0.9 standard interface (ADR 0012 downstream migration).
 * Not a public API; `Renderer` / `Engine` keep their historical call shapes while all calls go through
 * `com.jlj.kmp.wgpu` standard objects. Delete or reshape when the engine internals are rewritten.
 */

object BufferUsage {
    const val MAP_READ: Int = 1
    const val MAP_WRITE: Int = 2
    const val COPY_SRC: Int = 4
    const val COPY_DST: Int = 8
    const val INDEX: Int = 0x10
    const val VERTEX: Int = 0x20
    const val UNIFORM: Int = 0x40
    const val STORAGE: Int = 0x80
    const val QUERY_RESOLVE: Int = 0x200
}

object TextureUsage {
    const val COPY_SRC: Int = 0x01
    const val COPY_DST: Int = 0x02
    const val TEXTURE_BINDING: Int = 0x04
    const val RENDER_ATTACHMENT: Int = 0x10
}

object TextureFormat {
    const val RGBA8_UNORM: Int = 0
    const val RGBA8_UNORM_SRGB: Int = 1
    const val DEPTH24_PLUS: Int = 2
    const val BGRA8_UNORM: Int = 3
    const val BGRA8_UNORM_SRGB: Int = 4
    const val RGBA16_FLOAT: Int = 5
    const val DEPTH32_FLOAT: Int = 6
    const val RG11B10_UFLOAT: Int = 7
}

object VertexStepMode {
    const val VERTEX: Int = 0
    const val INSTANCE: Int = 1
}

object ShaderStage {
    const val VERTEX: Int = 0x1
    const val FRAGMENT: Int = 0x2
    const val COMPUTE: Int = 0x4
}

object FilterMode {
    const val NEAREST: Int = 0
    const val LINEAR: Int = 1
}

object AddressMode {
    const val CLAMP_TO_EDGE: Int = 0
    const val REPEAT: Int = 1
    const val MIRROR_REPEAT: Int = 2
}

object CompareFunction {
    const val NONE: Int = 0
    const val NEVER: Int = 1
    const val LESS: Int = 2
    const val EQUAL: Int = 3
    const val LESS_EQUAL: Int = 4
    const val GREATER: Int = 5
    const val NOT_EQUAL: Int = 6
    const val GREATER_EQUAL: Int = 7
    const val ALWAYS: Int = 8
}

object TextureSampleType {
    const val FLOAT: Int = 0
    const val DEPTH: Int = 1
    const val UNFILTERABLE_FLOAT: Int = 2
}

object TextureViewDimension {
    const val D2: Int = 0
    const val CUBE: Int = 1
    const val D2_ARRAY: Int = 2
}

object QueryType {
    const val OCCLUSION: Int = 0
    const val TIMESTAMP: Int = 1
}

object SamplerBindingType {
    const val FILTERING: Int = 0
    const val NON_FILTERING: Int = 1
    const val COMPARISON: Int = 2
}

object BufferBindingType {
    const val STORAGE_READ_ONLY: Int = 0
    const val STORAGE_READ_WRITE: Int = 1
    const val UNIFORM: Int = 2
}

object LoadOp {
    const val CLEAR: Int = 0
    const val LOAD: Int = 1
}

object IndexFormat {
    const val UINT16: Int = 0
    const val UINT32: Int = 1
}

object VertexFormat {
    const val FLOAT32: Int = 0
    const val FLOAT32X2: Int = 1
    const val FLOAT32X3: Int = 2
    const val FLOAT32X4: Int = 3
}

class DepthStencilState(
    val format: Int = TextureFormat.DEPTH24_PLUS,
    val depthCompare: Int = CompareFunction.LESS,
    val depthWriteEnabled: Boolean = true,
)

class Extent3D(
    val width: Int,
    val height: Int = 1,
    val depthOrArrayLayers: Int = 1,
)

class TextureDescriptor(
    val width: Int,
    val height: Int,
    val format: Int,
    val usage: Int,
    val mipLevelCount: Int = 1,
    val depthOrArrayLayers: Int = 1,
    val viewDimension: Int = TextureViewDimension.D2,
)

class TextureViewDescriptor(
    val baseMipLevel: Int = 0,
    val mipLevelCount: Int? = null,
    val baseArrayLayer: Int = 0,
    val arrayLayerCount: Int? = null,
    val dimension: Int = TextureViewDimension.D2,
)

class SamplerDescriptor(
    val magFilter: Int = FilterMode.NEAREST,
    val minFilter: Int = FilterMode.NEAREST,
    val mipmapFilter: Int = FilterMode.NEAREST,
    val addressModeU: Int = AddressMode.CLAMP_TO_EDGE,
    val addressModeV: Int = AddressMode.CLAMP_TO_EDGE,
    val addressModeW: Int = AddressMode.CLAMP_TO_EDGE,
    val lodMinClamp: Float = 0f,
    val lodMaxClamp: Float = 32f,
    val compare: Int = CompareFunction.NONE,
)

class TexelCopyTextureInfo(
    val texture: Texture,
    val mipLevel: Int = 0,
    val originX: Int = 0,
    val originY: Int = 0,
    val originZ: Int = 0,
)

class TexelCopyBufferInfo(
    val buffer: Buffer,
    val offset: Long = 0L,
    val bytesPerRow: Int? = null,
    val rowsPerImage: Int? = null,
)

class TexelCopyBufferLayout(
    val offset: Long = 0L,
    val bytesPerRow: Int? = null,
    val rowsPerImage: Int? = null,
)

sealed class BindGroupLayoutResource {
    class Buffer(
        val type: Int,
        val hasDynamicOffset: Boolean = false,
        val minBindingSize: Long = 0L,
    ) : BindGroupLayoutResource()

    class Texture(
        val sampleType: Int = TextureSampleType.FLOAT,
        val viewDimension: Int = TextureViewDimension.D2,
        val multisampled: Boolean = false,
    ) : BindGroupLayoutResource()

    class Sampler(
        val type: Int = SamplerBindingType.FILTERING,
    ) : BindGroupLayoutResource()
}

class BindGroupLayoutEntry(
    val binding: Int,
    val visibility: Int,
    val resource: BindGroupLayoutResource,
)

class BindGroupEntry private constructor(
    val binding: Int,
    val buffer: Buffer?,
    val offset: Long,
    val size: Long,
    val textureView: TextureView?,
    val sampler: Sampler?,
) {
    companion object {
        fun buffer(binding: Int, buffer: Buffer, offset: Long = 0L, size: Long = 0L): BindGroupEntry =
            BindGroupEntry(binding, buffer, offset, size, null, null)

        fun texture(binding: Int, view: TextureView): BindGroupEntry =
            BindGroupEntry(binding, null, 0L, 0L, view, null)

        fun sampler(binding: Int, sampler: Sampler): BindGroupEntry =
            BindGroupEntry(binding, null, 0L, 0L, null, sampler)
    }
}

class VertexAttribute(
    val shaderLocation: Int,
    val format: Int,
    val offset: Long,
)

class VertexBufferLayout(
    val arrayStride: Long,
    val attributes: List<VertexAttribute>,
    val stepMode: Int = VertexStepMode.VERTEX,
)

/** Native-only blocking bridge for legacy sync readback; JS throws. */
internal expect fun <T> gpuRunBlocking(block: suspend () -> T): T

class Buffer internal constructor(internal val gpu: GPUBuffer, val size: Long) {
    private var alive: Boolean = true
    val isAlive: Boolean get() = alive

    fun destroy() {
        if (!alive) return
        alive = false
        runCatching { gpu.destroy() }
    }

    /** Offscreen sync readback: bridges to [GPUBuffer.mapAsync] (native only; H5 throws). */
    fun mapRead(): ByteArray {
        if (!alive) throw IllegalStateException("Buffer destroyed")
        return gpuRunBlocking {
            gpu.mapAsync(GPUMapMode.READ)
            val bytes = gpu.getMappedRange()
            gpu.unmap()
            bytes
        }
    }

    suspend fun mapReadSuspend(): ByteArray {
        if (!alive) throw IllegalStateException("Buffer destroyed")
        gpu.mapAsync(GPUMapMode.READ)
        val bytes = gpu.getMappedRange()
        gpu.unmap()
        return bytes
    }
}

class Texture internal constructor(
    internal val gpu: GPUTexture,
    val width: Int,
    val height: Int,
    val format: Int,
    val mipLevelCount: Int,
    internal val depthLayers: Int,
    internal val defaultViewDimension: Int,
) {
    private var alive: Boolean = true

    fun createView(descriptor: TextureViewDescriptor? = null): TextureView {
        val dim = when (descriptor?.dimension ?: defaultViewDimension) {
            TextureViewDimension.CUBE -> com.jlj.kmp.wgpu.GPUTextureViewDimension.CUBE
            TextureViewDimension.D2_ARRAY -> com.jlj.kmp.wgpu.GPUTextureViewDimension.D2D_ARRAY
            else -> com.jlj.kmp.wgpu.GPUTextureViewDimension.D2D
        }
        val desc = GPUTextureViewDescriptor(
            label = "",
            dimension = dim,
            baseMipLevel = descriptor?.baseMipLevel ?: 0,
            mipLevelCount = descriptor?.mipLevelCount,
            baseArrayLayer = descriptor?.baseArrayLayer ?: 0,
            arrayLayerCount = descriptor?.arrayLayerCount,
        )
        return TextureView(gpu.createView(desc))
    }

    fun destroy() {
        if (!alive) return
        alive = false
        runCatching { gpu.destroy() }
    }
}

class TextureView internal constructor(internal val gpu: GPUTextureView) {
    /** Views are owned by textures in the 0.9 runtime; destroy is a no-op. */
    fun destroy() {}
}

class Sampler internal constructor(internal val gpu: GPUSampler) {
    fun destroy() {}
}

class ShaderModule internal constructor(internal val gpu: GPUShaderModule) {
    fun destroy() {}
}

class BindGroupLayout internal constructor(internal val gpu: GPUBindGroupLayout) {
    fun destroy() {}
}

class PipelineLayout internal constructor(internal val gpu: GPUPipelineLayout) {
    fun destroy() {}
}

class BindGroup internal constructor(internal val gpu: GPUBindGroup) {
    fun destroy() {}
}

class RenderPipeline internal constructor(internal val gpu: GPURenderPipeline) {
    fun destroy() {}
}

class QuerySet internal constructor(
    internal val gpu: GPUQuerySet,
    val type: Int,
    val count: Int,
) {
    fun destroy() {
        runCatching { gpu.destroy() }
    }
}

class CommandBuffer internal constructor(internal val gpu: GPUCommandBuffer)
