package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.GPU
import com.jlj.kmp.wgpu.GPUAddressMode
import com.jlj.kmp.wgpu.GPUBindGroupDescriptor
import com.jlj.kmp.wgpu.GPUBindGroupEntry
import com.jlj.kmp.wgpu.GPUBindGroupLayoutDescriptor
import com.jlj.kmp.wgpu.GPUBindGroupLayoutEntry
import com.jlj.kmp.wgpu.GPUBufferBinding
import com.jlj.kmp.wgpu.GPUBufferBindingLayout
import com.jlj.kmp.wgpu.GPUBufferBindingType
import com.jlj.kmp.wgpu.GPUBufferDescriptor
import com.jlj.kmp.wgpu.GPUCanvasAlphaMode
import com.jlj.kmp.wgpu.GPUCanvasConfiguration
import com.jlj.kmp.wgpu.GPUCanvasContext
import com.jlj.kmp.wgpu.GPUColor
import com.jlj.kmp.wgpu.GPUColorTargetState
import com.jlj.kmp.wgpu.GPUCommandEncoder
import com.jlj.kmp.wgpu.GPUCompareFunction
import com.jlj.kmp.wgpu.GPUCullMode
import com.jlj.kmp.wgpu.GPUDevice
import com.jlj.kmp.wgpu.GPUDepthStencilState
import com.jlj.kmp.wgpu.GPUExtent3D
import com.jlj.kmp.wgpu.GPUFilterMode
import com.jlj.kmp.wgpu.GPUFragmentState
import com.jlj.kmp.wgpu.GPUIndexFormat
import com.jlj.kmp.wgpu.GPULoadOp
import com.jlj.kmp.wgpu.GPUMipmapFilterMode
import com.jlj.kmp.wgpu.GPUOrigin3D
import com.jlj.kmp.wgpu.GPUPipelineLayoutDescriptor
import com.jlj.kmp.wgpu.GPUPrimitiveState
import com.jlj.kmp.wgpu.GPUQuerySetDescriptor
import com.jlj.kmp.wgpu.GPUQueryType
import com.jlj.kmp.wgpu.GPURenderPassColorAttachment
import com.jlj.kmp.wgpu.GPURenderPassDepthStencilAttachment
import com.jlj.kmp.wgpu.GPURenderPassDescriptor
import com.jlj.kmp.wgpu.GPURenderPassEncoder
import com.jlj.kmp.wgpu.GPURenderPipelineDescriptor
import com.jlj.kmp.wgpu.GPUSamplerBindingLayout
import com.jlj.kmp.wgpu.GPUSamplerBindingType
import com.jlj.kmp.wgpu.GPUSamplerDescriptor
import com.jlj.kmp.wgpu.GPUShaderModuleDescriptor
import com.jlj.kmp.wgpu.GPUStoreOp
import com.jlj.kmp.wgpu.GPUTexelCopyBufferInfo
import com.jlj.kmp.wgpu.GPUTexelCopyBufferLayout
import com.jlj.kmp.wgpu.GPUTexelCopyTextureInfo
import com.jlj.kmp.wgpu.GPUTextureBindingLayout
import com.jlj.kmp.wgpu.GPUTextureDescriptor
import com.jlj.kmp.wgpu.GPUTextureDimension
import com.jlj.kmp.wgpu.GPUTextureFormat
import com.jlj.kmp.wgpu.GPUTextureSampleType
import com.jlj.kmp.wgpu.GPUTextureUsage
import com.jlj.kmp.wgpu.GPUTextureViewDimension
import com.jlj.kmp.wgpu.GPUVertexAttribute
import com.jlj.kmp.wgpu.GPUVertexBufferLayout
import com.jlj.kmp.wgpu.GPUVertexFormat
import com.jlj.kmp.wgpu.GPUVertexState
import com.jlj.kmp.wgpu.GPUVertexStepMode
import com.jlj.kmp.wgpu.GpuException
import com.jlj.kmp.wgpu.preferredFormat
import com.jlj.kmp.wgpu.timestampPeriodNs
import com.jlj.kmp.wgpu.resizeCanvas
import com.jlj.kmp.wgpu.textureCopyBytesPerRow

/** 0.9-shaped engine-internal device facade (see GpuCompatTypes.kt). */
class Device internal constructor(internal val gpu: GPUDevice) {
    val queue: Queue = Queue(this)

    val backendId: String get() = gpu.adapterInfo.backend

    fun destroy() {
        runCatching { gpu.destroy() }
    }

    fun timestampPeriodNs(): Float = gpu.timestampPeriodNs.toFloat().takeIf { it > 0f } ?: 1f

    fun createBuffer(sizeBytes: Long, usage: Int): Buffer =
        Buffer(gpu.createBuffer(GPUBufferDescriptor(size = sizeBytes, usage = usage)), sizeBytes)

    fun createTexture(descriptor: TextureDescriptor): Texture {
        val fmt = gpuFormat(descriptor.format)
        val tex = gpu.createTexture(
            GPUTextureDescriptor(
                label = "",
                size = GPUExtent3D(descriptor.width, descriptor.height, descriptor.depthOrArrayLayers),
                mipLevelCount = descriptor.mipLevelCount,
                sampleCount = 1,
                dimension = GPUTextureDimension.D2D,
                format = fmt,
                usage = descriptor.usage,
                textureBindingViewDimension = when (descriptor.viewDimension) {
                    TextureViewDimension.CUBE -> GPUTextureViewDimension.CUBE
                    TextureViewDimension.D2_ARRAY -> GPUTextureViewDimension.D2D_ARRAY
                    else -> null
                },
            ),
        )
        return Texture(
            tex,
            descriptor.width,
            descriptor.height,
            descriptor.format,
            descriptor.mipLevelCount,
            descriptor.depthOrArrayLayers,
            descriptor.viewDimension,
        )
    }

    fun createSampler(descriptor: SamplerDescriptor = SamplerDescriptor()): Sampler {
        val cmp = if (descriptor.compare == CompareFunction.NONE) null else gpuCompare(descriptor.compare)
        return Sampler(
            gpu.createSampler(
                GPUSamplerDescriptor(
                    label = "",
                    addressModeU = gpuAddress(descriptor.addressModeU),
                    addressModeV = gpuAddress(descriptor.addressModeV),
                    addressModeW = gpuAddress(descriptor.addressModeW),
                    magFilter = gpuFilter(descriptor.magFilter),
                    minFilter = gpuFilter(descriptor.minFilter),
                    mipmapFilter = if (descriptor.mipmapFilter == FilterMode.LINEAR) GPUMipmapFilterMode.LINEAR else GPUMipmapFilterMode.NEAREST,
                    lodMinClamp = descriptor.lodMinClamp,
                    lodMaxClamp = descriptor.lodMaxClamp,
                    compare = cmp,
                    maxAnisotropy = 1,
                ),
            ),
        )
    }

    fun createShaderModule(wgsl: String): ShaderModule =
        ShaderModule(gpu.createShaderModule(GPUShaderModuleDescriptor(code = wgsl)))

    fun createBindGroupLayout(entries: List<BindGroupLayoutEntry>): BindGroupLayout {
        val gpuEntries = entries.map { e ->
            when (val res = e.resource) {
                is BindGroupLayoutResource.Buffer -> GPUBindGroupLayoutEntry(
                    binding = e.binding,
                    visibility = e.visibility,
                    buffer = GPUBufferBindingLayout(
                        type = when (res.type) {
                            BufferBindingType.STORAGE_READ_ONLY -> GPUBufferBindingType.READ_ONLY_STORAGE
                            BufferBindingType.STORAGE_READ_WRITE -> GPUBufferBindingType.STORAGE
                            else -> GPUBufferBindingType.UNIFORM
                        },
                        hasDynamicOffset = res.hasDynamicOffset,
                        minBindingSize = res.minBindingSize,
                    ),
                )
                is BindGroupLayoutResource.Texture -> GPUBindGroupLayoutEntry(
                    binding = e.binding,
                    visibility = e.visibility,
                    texture = GPUTextureBindingLayout(
                        sampleType = when (res.sampleType) {
                            TextureSampleType.DEPTH -> GPUTextureSampleType.DEPTH
                            TextureSampleType.UNFILTERABLE_FLOAT -> GPUTextureSampleType.UNFILTERABLE_FLOAT
                            else -> GPUTextureSampleType.FLOAT
                        },
                        viewDimension = gpuViewDimension(res.viewDimension),
                        multisampled = res.multisampled,
                    ),
                )
                is BindGroupLayoutResource.Sampler -> GPUBindGroupLayoutEntry(
                    binding = e.binding,
                    visibility = e.visibility,
                    sampler = GPUSamplerBindingLayout(
                        type = when (res.type) {
                            SamplerBindingType.NON_FILTERING -> GPUSamplerBindingType.NON_FILTERING
                            SamplerBindingType.COMPARISON -> GPUSamplerBindingType.COMPARISON
                            else -> GPUSamplerBindingType.FILTERING
                        },
                    ),
                )
            }
        }
        return BindGroupLayout(gpu.createBindGroupLayout(GPUBindGroupLayoutDescriptor(entries = gpuEntries)))
    }

    fun createPipelineLayout(layouts: List<BindGroupLayout> = emptyList()): PipelineLayout =
        PipelineLayout(gpu.createPipelineLayout(GPUPipelineLayoutDescriptor(bindGroupLayouts = layouts.map { it.gpu })))

    fun createBindGroup(layout: BindGroupLayout, entries: List<BindGroupEntry>): BindGroup {
        val gpuEntries = entries.map { e ->
            val resource: com.jlj.kmp.wgpu.GPUBindingResource = when {
                e.buffer != null -> GPUBufferBinding(
                    buffer = e.buffer.gpu,
                    offset = e.offset,
                    size = if (e.size > 0L) e.size else null,
                )
                e.textureView != null -> e.textureView.gpu
                e.sampler != null -> e.sampler.gpu
                else -> throw GpuException("createBindGroup 失败: 绑定 ${e.binding} 缺少资源（buffer/texture/sampler 三选一）")
            }
            GPUBindGroupEntry(binding = e.binding, resource = resource)
        }
        return BindGroup(gpu.createBindGroup(GPUBindGroupDescriptor(layout = layout.gpu, entries = gpuEntries)))
    }

    fun createRenderPipeline(
        layout: PipelineLayout?,
        vertexModule: ShaderModule,
        fragmentModule: ShaderModule,
        colorFormat: Int,
        vertexBuffers: List<VertexBufferLayout>,
        vertexEntryPoint: String = "vs_main",
        fragmentEntryPoint: String = "fs_main",
        depthStencil: DepthStencilState? = null,
    ): RenderPipeline {
        val layouts = vertexBuffers.map { vb ->
            GPUVertexBufferLayout(
                arrayStride = vb.arrayStride,
                stepMode = if (vb.stepMode == VertexStepMode.INSTANCE) GPUVertexStepMode.INSTANCE else GPUVertexStepMode.VERTEX,
                attributes = vb.attributes.map { a ->
                    GPUVertexAttribute(
                        format = gpuVertexFormat(a.format),
                        offset = a.offset,
                        shaderLocation = a.shaderLocation,
                    )
                },
            )
        }
        val depth = depthStencil?.let {
            GPUDepthStencilState(
                format = gpuFormat(it.format),
                depthWriteEnabled = it.depthWriteEnabled,
                depthCompare = gpuCompare(it.depthCompare),
            )
        }
        val desc = GPURenderPipelineDescriptor(
            label = "kmp-scene3d-pipeline",
            layout = layout?.gpu,
            vertex = GPUVertexState(module = vertexModule.gpu, entryPoint = vertexEntryPoint, buffers = layouts),
            primitive = GPUPrimitiveState(cullMode = GPUCullMode.NONE),
            depthStencil = depth,
            fragment = GPUFragmentState(
                module = fragmentModule.gpu,
                entryPoint = fragmentEntryPoint,
                targets = listOf(GPUColorTargetState(format = gpuFormat(colorFormat))),
            ),
        )
        return RenderPipeline(gpu.createRenderPipeline(desc))
    }

    fun createQuerySet(type: Int, count: Int): QuerySet =
        QuerySet(
            gpu.createQuerySet(
                GPUQuerySetDescriptor(
                    type = if (type == QueryType.TIMESTAMP) GPUQueryType.TIMESTAMP else GPUQueryType.OCCLUSION,
                    count = count,
                ),
            ),
            type,
            count,
        )

    fun resolveQuerySet(querySet: QuerySet, firstQuery: Int, queryCount: Int, destination: Buffer) {
        val enc = gpu.createCommandEncoder()
        enc.resolveQuerySet(querySet.gpu, firstQuery, queryCount, destination.gpu, 0L)
        gpu.queue.submit(enc.finish())
    }

    fun createCommandEncoder(): CommandEncoder = CommandEncoder(this, gpu.createCommandEncoder())

    fun writeBuffer(buffer: Buffer, offset: Long, data: ByteArray) = queue.writeBuffer(buffer, offset, data)

    fun writeTexture(
        destination: TexelCopyTextureInfo,
        data: ByteArray,
        dataLayout: TexelCopyBufferLayout,
        size: Extent3D,
    ) = queue.writeTexture(destination, data, dataLayout, size)
}

class Queue internal constructor(private val device: Device) {
    fun submit(commandBuffer: CommandBuffer) {
        device.gpu.queue.submit(commandBuffer.gpu)
    }

    fun writeBuffer(buffer: Buffer, offset: Long, data: ByteArray) {
        if (!buffer.isAlive) throw IllegalStateException("Buffer destroyed")
        if (offset < 0L || offset + data.size > buffer.size) throw IllegalArgumentException("writeBuffer out of range")
        device.gpu.queue.writeBuffer(buffer.gpu, offset, data)
    }

    fun writeTexture(
        destination: TexelCopyTextureInfo,
        data: ByteArray,
        dataLayout: TexelCopyBufferLayout,
        size: Extent3D,
    ) {
        if (size.width < 1 || size.height < 1 || size.depthOrArrayLayers < 1) {
            throw IllegalArgumentException("bad writeTexture size")
        }
        val bpr = dataLayout.bytesPerRow ?: textureCopyBytesPerRow(size.width)
        if (bpr <= 0 || bpr % 256 != 0) {
            throw IllegalArgumentException("bytesPerRow must be a positive multiple of 256 (got $bpr)")
        }
        val rpi = dataLayout.rowsPerImage ?: size.height
        device.gpu.queue.writeTexture(
            GPUTexelCopyTextureInfo(
                texture = destination.texture.gpu,
                mipLevel = destination.mipLevel,
                origin = GPUOrigin3D(destination.originX, destination.originY, destination.originZ),
            ),
            data,
            GPUTexelCopyBufferLayout(offset = dataLayout.offset, bytesPerRow = bpr, rowsPerImage = rpi),
            GPUExtent3D(size.width, size.height, size.depthOrArrayLayers),
        )
    }
}

class SurfaceDevice internal constructor(
    internal val device: Device,
    val backendId: String,
) {
    val queue: Queue get() = device.queue
    fun destroy() = device.destroy()
    fun timestampPeriodNs(): Float = device.timestampPeriodNs()
    fun createBuffer(sizeBytes: Long, usage: Int): Buffer = device.createBuffer(sizeBytes, usage)
    fun createTexture(descriptor: TextureDescriptor): Texture = device.createTexture(descriptor)
    fun createSampler(descriptor: SamplerDescriptor = SamplerDescriptor()): Sampler = device.createSampler(descriptor)
    fun createShaderModule(wgsl: String): ShaderModule = device.createShaderModule(wgsl)
    fun createBindGroupLayout(entries: List<BindGroupLayoutEntry>): BindGroupLayout = device.createBindGroupLayout(entries)
    fun createPipelineLayout(layouts: List<BindGroupLayout> = emptyList()): PipelineLayout = device.createPipelineLayout(layouts)
    fun createBindGroup(layout: BindGroupLayout, entries: List<BindGroupEntry>): BindGroup = device.createBindGroup(layout, entries)
    fun createRenderPipeline(
        layout: PipelineLayout?,
        vertexModule: ShaderModule,
        fragmentModule: ShaderModule,
        colorFormat: Int,
        vertexBuffers: List<VertexBufferLayout>,
        vertexEntryPoint: String = "vs_main",
        fragmentEntryPoint: String = "fs_main",
        depthStencil: DepthStencilState? = null,
    ): RenderPipeline = device.createRenderPipeline(
        layout, vertexModule, fragmentModule, colorFormat, vertexBuffers, vertexEntryPoint, fragmentEntryPoint, depthStencil,
    )
    fun createQuerySet(type: Int, count: Int): QuerySet = device.createQuerySet(type, count)
    fun resolveQuerySet(querySet: QuerySet, firstQuery: Int, queryCount: Int, destination: Buffer) =
        device.resolveQuerySet(querySet, firstQuery, queryCount, destination)
    fun createCommandEncoder(): CommandEncoder = device.createCommandEncoder()
    fun writeBuffer(buffer: Buffer, offset: Long, data: ByteArray) = device.writeBuffer(buffer, offset, data)
    fun writeTexture(
        destination: TexelCopyTextureInfo,
        data: ByteArray,
        dataLayout: TexelCopyBufferLayout,
        size: Extent3D,
    ) = device.writeTexture(destination, data, dataLayout, size)
}

class CommandEncoder internal constructor(
    @Suppress("unused") private val compat: Device,
    private val gpu: GPUCommandEncoder,
) {
    private var finished = false

    fun beginRenderPass(
        view: TextureView,
        loadOp: Int = LoadOp.CLEAR,
        clearR: Float = 0f,
        clearG: Float = 0f,
        clearB: Float = 0f,
        clearA: Float = 1f,
        depthStencilView: TextureView? = null,
        depthLoadOp: Int = LoadOp.CLEAR,
        clearDepth: Float = 1f,
    ): RenderPassEncoder {
        check(!finished) { "encoder finished" }
        val color = GPURenderPassColorAttachment(
            view = view.gpu,
            clearValue = if (loadOp == LoadOp.CLEAR) {
                GPUColor(clearR.toDouble(), clearG.toDouble(), clearB.toDouble(), clearA.toDouble())
            } else {
                null
            },
            loadOp = if (loadOp == LoadOp.CLEAR) GPULoadOp.CLEAR else GPULoadOp.LOAD,
            storeOp = GPUStoreOp.STORE,
        )
        val depth = depthStencilView?.let {
            GPURenderPassDepthStencilAttachment(
                view = it.gpu,
                depthClearValue = clearDepth,
                depthLoadOp = if (depthLoadOp == LoadOp.CLEAR) GPULoadOp.CLEAR else GPULoadOp.LOAD,
                depthStoreOp = GPUStoreOp.STORE,
            )
        }
        val pass: GPURenderPassEncoder = gpu.beginRenderPass(
            GPURenderPassDescriptor(colorAttachments = listOf(color), depthStencilAttachment = depth),
        )
        return RenderPassEncoder(pass)
    }

    fun copyBufferToBuffer(source: Buffer, destination: Buffer, size: Long) {
        copyBufferToBuffer(source, 0L, destination, 0L, size)
    }

    fun copyBufferToBuffer(
        source: Buffer,
        sourceOffset: Long,
        destination: Buffer,
        destinationOffset: Long,
        size: Long? = null,
    ) {
        check(!finished) { "encoder finished" }
        gpu.copyBufferToBuffer(source.gpu, sourceOffset, destination.gpu, destinationOffset, size)
    }

    fun copyTextureToBuffer(source: TexelCopyTextureInfo, destination: TexelCopyBufferInfo, copySize: Extent3D) {
        check(!finished) { "encoder finished" }
        gpu.copyTextureToBuffer(
            GPUTexelCopyTextureInfo(
                texture = source.texture.gpu,
                mipLevel = source.mipLevel,
                origin = GPUOrigin3D(source.originX, source.originY, source.originZ),
            ),
            GPUTexelCopyBufferInfo(
                offset = destination.offset,
                bytesPerRow = destination.bytesPerRow ?: textureCopyBytesPerRow(copySize.width),
                rowsPerImage = destination.rowsPerImage ?: copySize.height,
                buffer = destination.buffer.gpu,
            ),
            GPUExtent3D(copySize.width, copySize.height, copySize.depthOrArrayLayers),
        )
    }

    fun copyBufferToTexture(source: TexelCopyBufferInfo, destination: TexelCopyTextureInfo, copySize: Extent3D) {
        check(!finished) { "encoder finished" }
        gpu.copyBufferToTexture(
            GPUTexelCopyBufferInfo(
                offset = source.offset,
                bytesPerRow = source.bytesPerRow ?: textureCopyBytesPerRow(copySize.width),
                rowsPerImage = source.rowsPerImage ?: copySize.height,
                buffer = source.buffer.gpu,
            ),
            GPUTexelCopyTextureInfo(
                texture = destination.texture.gpu,
                mipLevel = destination.mipLevel,
                origin = GPUOrigin3D(destination.originX, destination.originY, destination.originZ),
            ),
            GPUExtent3D(copySize.width, copySize.height, copySize.depthOrArrayLayers),
        )
    }

    fun copyTextureToTexture(source: TexelCopyTextureInfo, destination: TexelCopyTextureInfo, copySize: Extent3D) {
        check(!finished) { "encoder finished" }
        gpu.copyTextureToTexture(
            GPUTexelCopyTextureInfo(
                texture = source.texture.gpu,
                mipLevel = source.mipLevel,
                origin = GPUOrigin3D(source.originX, source.originY, source.originZ),
            ),
            GPUTexelCopyTextureInfo(
                texture = destination.texture.gpu,
                mipLevel = destination.mipLevel,
                origin = GPUOrigin3D(destination.originX, destination.originY, destination.originZ),
            ),
            GPUExtent3D(copySize.width, copySize.height, copySize.depthOrArrayLayers),
        )
    }

    /** 0.9 IDL has no `CommandEncoder.writeTimestamp`; the engine falls back to NaN GPU ms. */
    fun writeTimestamp(querySet: QuerySet, queryIndex: Int) {
        throw GpuException("CommandEncoder.writeTimestamp 失败: 0.9 IDL 无该操作（请用 Pass 的 timestampWrites 或忽略 GPU 计时）")
    }

    fun finish(): CommandBuffer {
        check(!finished) { "encoder already finished" }
        finished = true
        return CommandBuffer(gpu.finish())
    }
}

class RenderPassEncoder internal constructor(private val gpu: GPURenderPassEncoder) {
    private var ended = false

    fun setPipeline(pipeline: RenderPipeline) {
        check(!ended)
        gpu.setPipeline(pipeline.gpu)
    }

    fun setBindGroup(index: Int, group: BindGroup) {
        check(!ended)
        gpu.setBindGroup(index, group.gpu)
    }

    fun setVertexBuffer(slot: Int, buffer: Buffer, offset: Long = 0L) {
        check(!ended)
        gpu.setVertexBuffer(slot, buffer.gpu, offset)
    }

    fun setIndexBuffer(buffer: Buffer, indexFormat: Int, offset: Long = 0L) {
        check(!ended)
        gpu.setIndexBuffer(
            buffer.gpu,
            if (indexFormat == IndexFormat.UINT16) GPUIndexFormat.UINT16 else GPUIndexFormat.UINT32,
            offset,
        )
    }

    fun draw(vertexCount: Int, instanceCount: Int = 1, firstVertex: Int = 0, firstInstance: Int = 0) {
        check(!ended)
        gpu.draw(vertexCount, instanceCount, firstVertex, firstInstance)
    }

    fun drawIndexed(
        indexCount: Int,
        instanceCount: Int = 1,
        firstIndex: Int = 0,
        baseVertex: Int = 0,
        firstInstance: Int = 0,
    ) {
        check(!ended)
        gpu.drawIndexed(indexCount, instanceCount, firstIndex, baseVertex, firstInstance)
    }

    fun end() {
        check(!ended)
        ended = true
        gpu.end()
    }
}

class SurfaceConfiguration(val width: Int, val height: Int)

class SurfaceTexture internal constructor(internal val gpu: com.jlj.kmp.wgpu.GPUTexture) {
    fun createView(): TextureView = TextureView(gpu.createView())
}

class GpuSurface internal constructor(
    val surfaceDevice: SurfaceDevice,
    private val canvas: GPUCanvasContext,
    private val format: GPUTextureFormat,
) {
    var width: Int = canvas.width
        private set
    var height: Int = canvas.height
        private set
    val configuration: SurfaceConfiguration get() = SurfaceConfiguration(width, height)

    fun preferredFormat(): Int = oldFormatCode(format)

    fun getCurrentTexture(): SurfaceTexture = SurfaceTexture(canvas.getCurrentTexture())

    fun present(frame: SurfaceTexture) {
        canvas.present()
    }

    fun configure(width: Int, height: Int) {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        if (w != canvas.width || h != canvas.height) canvas.resizeCanvas(w, h)
        canvas.configure(
            GPUCanvasConfiguration(
                device = surfaceDevice.device.gpu,
                format = format,
                usage = GPUTextureUsage.RENDER_ATTACHMENT,
                alphaMode = GPUCanvasAlphaMode.OPAQUE,
            ),
        )
        this.width = w
        this.height = h
    }

    fun resetDriveMode() {}

    fun destroy() {
        runCatching { canvas.unconfigure() }
        surfaceDevice.destroy()
    }
}

/** Creates the engine-internal compat device from the 0.9 standard API. */
internal suspend fun createCompatDevice(): Device? {
    val adapter = GPU.requestAdapter() ?: return null
    return Device(adapter.requestDevice())
}

/** Builds an [EngineSurface] from a 0.9 canvas context (platform entry). */
internal suspend fun createEngineSurface(canvas: GPUCanvasContext): EngineSurface? {
    val device = createCompatDevice() ?: return null
    val fmt = canvas.preferredFormat(device.gpu)
    val sd = SurfaceDevice(device, device.backendId)
    val surface = GpuSurface(sd, canvas, fmt)
    surface.configure(canvas.width, canvas.height)
    return EngineSurface(surface)
}

private fun gpuFormat(code: Int): GPUTextureFormat = when (code) {
    TextureFormat.RGBA8_UNORM -> GPUTextureFormat.RGBA8UNORM
    TextureFormat.RGBA8_UNORM_SRGB -> GPUTextureFormat.RGBA8UNORM_SRGB
    TextureFormat.DEPTH24_PLUS -> GPUTextureFormat.DEPTH24PLUS
    TextureFormat.BGRA8_UNORM -> GPUTextureFormat.BGRA8UNORM
    TextureFormat.BGRA8_UNORM_SRGB -> GPUTextureFormat.BGRA8UNORM_SRGB
    TextureFormat.RGBA16_FLOAT -> GPUTextureFormat.RGBA16FLOAT
    TextureFormat.DEPTH32_FLOAT -> GPUTextureFormat.DEPTH32FLOAT
    TextureFormat.RG11B10_UFLOAT -> GPUTextureFormat.RG11B10UFLOAT
    else -> GPUTextureFormat.RGBA8UNORM
}

private fun oldFormatCode(f: GPUTextureFormat): Int = when (f) {
    GPUTextureFormat.RGBA8UNORM -> TextureFormat.RGBA8_UNORM
    GPUTextureFormat.RGBA8UNORM_SRGB -> TextureFormat.RGBA8_UNORM_SRGB
    GPUTextureFormat.DEPTH24PLUS -> TextureFormat.DEPTH24_PLUS
    GPUTextureFormat.BGRA8UNORM -> TextureFormat.BGRA8_UNORM
    GPUTextureFormat.BGRA8UNORM_SRGB -> TextureFormat.BGRA8_UNORM_SRGB
    GPUTextureFormat.RGBA16FLOAT -> TextureFormat.RGBA16_FLOAT
    GPUTextureFormat.DEPTH32FLOAT -> TextureFormat.DEPTH32_FLOAT
    GPUTextureFormat.RG11B10UFLOAT -> TextureFormat.RG11B10_UFLOAT
    else -> TextureFormat.RGBA8_UNORM
}

private fun gpuCompare(c: Int): GPUCompareFunction = when (c) {
    CompareFunction.NEVER -> GPUCompareFunction.NEVER
    CompareFunction.LESS -> GPUCompareFunction.LESS
    CompareFunction.EQUAL -> GPUCompareFunction.EQUAL
    CompareFunction.LESS_EQUAL -> GPUCompareFunction.LESS_EQUAL
    CompareFunction.GREATER -> GPUCompareFunction.GREATER
    CompareFunction.NOT_EQUAL -> GPUCompareFunction.NOT_EQUAL
    CompareFunction.GREATER_EQUAL -> GPUCompareFunction.GREATER_EQUAL
    CompareFunction.ALWAYS -> GPUCompareFunction.ALWAYS
    CompareFunction.NONE -> GPUCompareFunction.ALWAYS
    else -> GPUCompareFunction.LESS
}

private fun gpuFilter(f: Int): GPUFilterMode = if (f == FilterMode.LINEAR) GPUFilterMode.LINEAR else GPUFilterMode.NEAREST

private fun gpuAddress(a: Int): GPUAddressMode = when (a) {
    AddressMode.REPEAT -> GPUAddressMode.REPEAT
    AddressMode.MIRROR_REPEAT -> GPUAddressMode.MIRROR_REPEAT
    else -> GPUAddressMode.CLAMP_TO_EDGE
}

private fun gpuViewDimension(d: Int): GPUTextureViewDimension = when (d) {
    TextureViewDimension.CUBE -> GPUTextureViewDimension.CUBE
    TextureViewDimension.D2_ARRAY -> GPUTextureViewDimension.D2D_ARRAY
    else -> GPUTextureViewDimension.D2D
}

private fun gpuVertexFormat(f: Int): GPUVertexFormat = when (f) {
    VertexFormat.FLOAT32 -> GPUVertexFormat.FLOAT32
    VertexFormat.FLOAT32X2 -> GPUVertexFormat.FLOAT32X2
    VertexFormat.FLOAT32X3 -> GPUVertexFormat.FLOAT32X3
    VertexFormat.FLOAT32X4 -> GPUVertexFormat.FLOAT32X4
    else -> GPUVertexFormat.FLOAT32X4
}
