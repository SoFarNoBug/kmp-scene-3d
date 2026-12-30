package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.BindGroup
import com.jlj.kmp.wgpu.BindGroupEntry
import com.jlj.kmp.wgpu.BindGroupLayout
import com.jlj.kmp.wgpu.BindGroupLayoutEntry
import com.jlj.kmp.wgpu.BindGroupLayoutResource
import com.jlj.kmp.wgpu.Buffer
import com.jlj.kmp.wgpu.BufferBindingType
import com.jlj.kmp.wgpu.BufferUsage
import com.jlj.kmp.wgpu.CompareFunction
import com.jlj.kmp.wgpu.DepthStencilState
import com.jlj.kmp.wgpu.Device
import com.jlj.kmp.wgpu.Extent3D
import com.jlj.kmp.wgpu.FilterMode
import com.jlj.kmp.wgpu.IndexFormat
import com.jlj.kmp.wgpu.LoadOp
import com.jlj.kmp.wgpu.PipelineLayout
import com.jlj.kmp.wgpu.RenderPipeline
import com.jlj.kmp.wgpu.Sampler
import com.jlj.kmp.wgpu.SamplerDescriptor
import com.jlj.kmp.wgpu.ShaderModule
import com.jlj.kmp.wgpu.ShaderStage
import com.jlj.kmp.wgpu.SurfaceDevice
import com.jlj.kmp.wgpu.TexelCopyBufferLayout
import com.jlj.kmp.wgpu.TexelCopyTextureInfo
import com.jlj.kmp.wgpu.Texture
import com.jlj.kmp.wgpu.TextureDescriptor
import com.jlj.kmp.wgpu.TextureFormat
import com.jlj.kmp.wgpu.TextureUsage
import com.jlj.kmp.wgpu.TextureView
import com.jlj.kmp.wgpu.VertexAttribute
import com.jlj.kmp.wgpu.VertexBufferLayout
import com.jlj.kmp.wgpu.VertexFormat
import com.jlj.kmp.wgpu.createBindGroup
import com.jlj.kmp.wgpu.createBindGroupLayout
import com.jlj.kmp.wgpu.createBuffer
import com.jlj.kmp.wgpu.createCommandEncoder
import com.jlj.kmp.wgpu.createPipelineLayout
import com.jlj.kmp.wgpu.createRenderPipeline
import com.jlj.kmp.wgpu.createSampler
import com.jlj.kmp.wgpu.createShaderModule
import com.jlj.kmp.wgpu.createTexture
import com.jlj.kmp.wgpu.surface.GpuSurface
import com.jlj.kmp.wgpu.surface.createCommandEncoder
import com.jlj.kmp.wgpu.surface.queue
import com.jlj.kmp.wgpu.textureCopyBytesPerRow
import com.jlj.kmp.wgpu.writeBuffer
import com.jlj.kmp.wgpu.writeTexture

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 经 kmp-wgpu 细 API 提交 Scene + Camera。
 * ADR 0006：跨帧 GPU 缓存（正式路径禁止每帧 create/destroy mesh/pipeline）。
 */
class Renderer(
    var colorFormat: Int = TextureFormat.RGBA8_UNORM,
) {
    var lastDrawCalls: Int = 0
        internal set
    var lastTriangleApprox: Int = 0
        internal set

    private var pipelineCache: PipelineBundle? = null
    private val meshCache = HashMap<Mesh, MeshGpu>()
    private val textureCache = HashMap<TextureKey, TexGpu>()
    private var sharedSampler: Sampler? = null
    private var defaultWhite: TexGpu? = null
    private var defaultNormal: TexGpu? = null
    private var frameBuf: Buffer? = null
    private var frameBg: BindGroup? = null
    private var cacheOwner: Any? = null
    /** 跨 draw 复用的 model/material UBO（ADR 0006 dirty/复用）。 */
    private val modelUniformPool = ArrayList<UniformSlot>()
    private val materialUniformPool = ArrayList<UniformSlot>()

    private var depthW: Int = 0
    private var depthH: Int = 0
    private var depthTex: Texture? = null
    private var depthView: TextureView? = null

    fun destroyGpuCache() {
        runCatching { frameBg?.destroy() }
        runCatching { frameBuf?.destroy() }
        frameBg = null
        frameBuf = null
        destroyUniformPool(modelUniformPool)
        destroyUniformPool(materialUniformPool)
        for (m in meshCache.values) m.destroy()
        meshCache.clear()
        for (t in textureCache.values) t.destroy()
        textureCache.clear()
        runCatching { defaultWhite?.destroy() }
        runCatching { defaultNormal?.destroy() }
        defaultWhite = null
        defaultNormal = null
        runCatching { sharedSampler?.destroy() }
        sharedSampler = null
        runCatching { pipelineCache?.destroy() }
        pipelineCache = null
        runCatching { depthView?.destroy() }
        runCatching { depthTex?.destroy() }
        depthView = null
        depthTex = null
        depthW = 0
        depthH = 0
        cacheOwner = null
    }

    private fun destroyUniformPool(pool: ArrayList<UniformSlot>) {
        for (s in pool) {
            runCatching { s.bg?.destroy() }
            runCatching { s.buf.destroy() }
        }
        pool.clear()
    }

    fun renderToSurface(
        scene: Scene,
        camera: PerspectiveCamera,
        surface: EngineSurface,
        clearR: Float = 0.05f,
        clearG: Float = 0.05f,
        clearB: Float = 0.08f,
        clearA: Float = 1f,
    ) {
        renderToGpuSurface(scene, camera, surface.gpu, clearR, clearG, clearB, clearA)
    }

    internal fun renderToGpuSurface(
        scene: Scene,
        camera: PerspectiveCamera,
        surface: GpuSurface,
        clearR: Float = 0.05f,
        clearG: Float = 0.05f,
        clearB: Float = 0.08f,
        clearA: Float = 1f,
    ) {
        val width = surface.configuration.width
        val height = surface.configuration.height
        require(width > 0 && height > 0) { "bad surface size" }
        val sd = surface.surfaceDevice
        ensureOwner(sd)
        val colorFormat = when (val fmt = surface.preferredFormat()) {
            TextureFormat.RGBA8_UNORM_SRGB -> TextureFormat.RGBA8_UNORM_SRGB
            TextureFormat.BGRA8_UNORM -> TextureFormat.BGRA8_UNORM
            TextureFormat.BGRA8_UNORM_SRGB -> TextureFormat.BGRA8_UNORM_SRGB
            TextureFormat.RGBA8_UNORM -> TextureFormat.RGBA8_UNORM
            else -> fmt
        }
        this.colorFormat = colorFormat
        val pipe = ensurePipelinePresent(sd, colorFormat, withDepth = true)
        ensureDepth(sd, width, height)
        val frame = surface.getCurrentTexture()
        val colorView = frame.createView()
        try {
            drawScene(
                scene = scene,
                camera = camera,
                width = width,
                height = height,
                colorView = colorView,
                depthView = depthView,
                pipe = pipe,
                writeBuffer = { buf, data -> sd.writeBuffer(buf, 0L, data) },
                writeTexture = { tex, pixels, w, h, originY ->
                    sd.writeTexture(
                        TexelCopyTextureInfo(tex, originY = originY),
                        pixels,
                        TexelCopyBufferLayout(bytesPerRow = textureCopyBytesPerRow(w)),
                        Extent3D(w, h, 1),
                    )
                },
                createBuffer = { size, usage -> sd.createBuffer(size, usage) },
                createTexture = { w, h, usage, format ->
                    sd.createTexture(
                        TextureDescriptor(w, h, format, usage),
                    )
                },
                createSampler = { sd.createSampler(SamplerDescriptor(FilterMode.LINEAR, FilterMode.LINEAR)) },
                createBindGroup = { layout, entries -> sd.createBindGroup(layout, entries) },
                encodeAndSubmit = { record ->
                    val enc = sd.createCommandEncoder()
                    record(enc)
                    sd.queue.submit(enc.finish())
                },
                clearR = clearR,
                clearG = clearG,
                clearB = clearB,
                clearA = clearA,
            )
        } finally {
            runCatching { colorView.destroy() }
        }
        // Fine Present：submit 后必须 present，否则下一帧 getCurrentTexture 失败（画布卡首帧）。
        surface.present(frame)
    }

    internal fun renderInternal(
        scene: Scene,
        camera: PerspectiveCamera,
        device: Device,
        colorView: TextureView,
        depthView: TextureView?,
        width: Int,
        height: Int,
        clearR: Float = 0.05f,
        clearG: Float = 0.05f,
        clearB: Float = 0.08f,
        clearA: Float = 1f,
    ) {
        ensureOwner(device)
        val pipe = ensurePipelineDevice(device, colorFormat, withDepth = depthView != null)
        drawScene(
            scene = scene,
            camera = camera,
            width = width,
            height = height,
            colorView = colorView,
            depthView = depthView,
            pipe = pipe,
            writeBuffer = { buf, data -> device.queue.writeBuffer(buf, 0L, data) },
            writeTexture = { tex, pixels, w, h, originY ->
                device.queue.writeTexture(
                    TexelCopyTextureInfo(tex, originY = originY),
                    pixels,
                    TexelCopyBufferLayout(bytesPerRow = textureCopyBytesPerRow(w)),
                    Extent3D(w, h, 1),
                )
            },
            createBuffer = { size, usage -> device.createBuffer(size, usage) },
            createTexture = { w, h, usage, format ->
                device.createTexture(
                    TextureDescriptor(w, h, format, usage),
                )
            },
            createSampler = { device.createSampler(SamplerDescriptor(FilterMode.LINEAR, FilterMode.LINEAR)) },
            createBindGroup = { layout, entries -> device.createBindGroup(layout, entries) },
            encodeAndSubmit = { record ->
                val enc = device.createCommandEncoder()
                record(enc)
                device.queue.submit(enc.finish())
            },
            clearR = clearR,
            clearG = clearG,
            clearB = clearB,
            clearA = clearA,
        )
    }

    fun renderClear(
        surface: EngineSurface,
        clearR: Float = 0.05f,
        clearG: Float = 0.05f,
        clearB: Float = 0.08f,
        clearA: Float = 1f,
    ) {
        val gpu = surface.gpu
        val frame = gpu.getCurrentTexture()
        val view = frame.createView()
        try {
            val enc = gpu.surfaceDevice.createCommandEncoder()
            val pass = enc.beginRenderPass(view, LoadOp.CLEAR, clearR, clearG, clearB, clearA)
            pass.end()
            gpu.surfaceDevice.queue.submit(enc.finish())
        } finally {
            runCatching { view.destroy() }
        }
        gpu.present(frame)
        lastDrawCalls = 0
        lastTriangleApprox = 0
    }

    private fun ensureOwner(owner: Any) {
        if (cacheOwner !== owner) {
            destroyGpuCache()
            cacheOwner = owner
        }
    }

    private fun ensureDepth(sd: SurfaceDevice, w: Int, h: Int) {
        if (depthTex != null && depthW == w && depthH == h) return
        runCatching { depthView?.destroy() }
        runCatching { depthTex?.destroy() }
        depthTex = sd.createTexture(
            TextureDescriptor(w, h, TextureFormat.DEPTH24_PLUS, TextureUsage.RENDER_ATTACHMENT),
        )
        depthView = depthTex!!.createView()
        depthW = w
        depthH = h
    }

    private fun ensurePipelinePresent(sd: SurfaceDevice, format: Int, withDepth: Boolean): PipelineBundle {
        val cached = pipelineCache
        if (cached != null && cached.colorFormat == format && cached.withDepth == withDepth) return cached
        runCatching { cached?.destroy() }
        // layout 已废，清 UBO 池（否则 BindGroup 绑旧 layout）
        destroyUniformPool(modelUniformPool)
        destroyUniformPool(materialUniformPool)
        runCatching { frameBg?.destroy() }
        runCatching { frameBuf?.destroy() }
        frameBg = null
        frameBuf = null
        val vs = sd.createShaderModule(PbrShaders.VERTEX_WGSL)
        val fs = sd.createShaderModule(PbrShaders.FRAGMENT_WGSL)
        val layouts = createLayouts { entries -> sd.createBindGroupLayout(entries) }
        val pl = sd.createPipelineLayout(listOf(layouts.frame, layouts.model, layouts.material))
        val depth = if (withDepth) {
            DepthStencilState(TextureFormat.DEPTH24_PLUS, CompareFunction.LESS, true)
        } else {
            null
        }
        val pipeline = sd.createRenderPipeline(
            pl, vs, fs, format, VERTEX_LAYOUTS, depthStencil = depth,
        )
        val bundle = PipelineBundle(format, withDepth, vs, fs, layouts, pl, pipeline)
        pipelineCache = bundle
        return bundle
    }

    private fun ensurePipelineDevice(device: Device, format: Int, withDepth: Boolean): PipelineBundle {
        val cached = pipelineCache
        if (cached != null && cached.colorFormat == format && cached.withDepth == withDepth) return cached
        runCatching { cached?.destroy() }
        destroyUniformPool(modelUniformPool)
        destroyUniformPool(materialUniformPool)
        runCatching { frameBg?.destroy() }
        runCatching { frameBuf?.destroy() }
        frameBg = null
        frameBuf = null
        val vs = device.createShaderModule(PbrShaders.VERTEX_WGSL)
        val fs = device.createShaderModule(PbrShaders.FRAGMENT_WGSL)
        val layouts = createLayouts { entries -> device.createBindGroupLayout(entries) }
        val pl = device.createPipelineLayout(listOf(layouts.frame, layouts.model, layouts.material))
        val depth = if (withDepth) {
            DepthStencilState(TextureFormat.DEPTH24_PLUS, CompareFunction.LESS, true)
        } else {
            null
        }
        val pipeline = device.createRenderPipeline(
            pl, vs, fs, format, VERTEX_LAYOUTS, depthStencil = depth,
        )
        val bundle = PipelineBundle(format, withDepth, vs, fs, layouts, pl, pipeline)
        pipelineCache = bundle
        return bundle
    }

    private fun createLayouts(create: (List<BindGroupLayoutEntry>) -> BindGroupLayout): Layouts {
        val frame = create(
            listOf(
                BindGroupLayoutEntry(
                    0,
                    ShaderStage.VERTEX or ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Buffer(
                        BufferBindingType.UNIFORM,
                        minBindingSize = FRAME_UNIFORM_SIZE,
                    ),
                ),
            ),
        )
        val model = create(
            listOf(
                BindGroupLayoutEntry(
                    0,
                    ShaderStage.VERTEX,
                    BindGroupLayoutResource.Buffer(
                        BufferBindingType.UNIFORM,
                        minBindingSize = MODEL_UNIFORM_SIZE,
                    ),
                ),
            ),
        )
        val material = create(
            listOf(
                BindGroupLayoutEntry(
                    0,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Buffer(
                        BufferBindingType.UNIFORM,
                        minBindingSize = MATERIAL_UNIFORM_SIZE,
                    ),
                ),
                BindGroupLayoutEntry(1, ShaderStage.FRAGMENT, BindGroupLayoutResource.Texture()),
                BindGroupLayoutEntry(2, ShaderStage.FRAGMENT, BindGroupLayoutResource.Sampler()),
                BindGroupLayoutEntry(3, ShaderStage.FRAGMENT, BindGroupLayoutResource.Texture()),
                BindGroupLayoutEntry(4, ShaderStage.FRAGMENT, BindGroupLayoutResource.Sampler()),
            ),
        )
        return Layouts(frame, model, material)
    }

    private fun drawScene(
        scene: Scene,
        camera: PerspectiveCamera,
        width: Int,
        height: Int,
        colorView: TextureView,
        depthView: TextureView?,
        pipe: PipelineBundle,
        writeBuffer: (Buffer, ByteArray) -> Unit,
        /** (tex, pixels, width, height, originY) — H5 wasm 大图须按行分块写。 */
        writeTexture: (Texture, ByteArray, Int, Int, Int) -> Unit,
        createBuffer: (Long, Int) -> Buffer,
        /** (w, h, usage, format) — baseColor 用 UNORM，法线用 UNORM。 */
        createTexture: (Int, Int, Int, Int) -> Texture,
        createSampler: () -> Sampler,
        createBindGroup: (BindGroupLayout, List<BindGroupEntry>) -> BindGroup,
        encodeAndSubmit: ((com.jlj.kmp.wgpu.CommandEncoder) -> Unit) -> Unit,
        clearR: Float,
        clearG: Float,
        clearB: Float,
        clearA: Float,
    ) {
        val aspect = width.toFloat() / height.toFloat()
        val viewProj = camera.viewProjectionMatrix(aspect)
        val frameBytes = packFrameUniform(viewProj, camera.position, scene)
        if (frameBuf == null || frameBuf!!.size < FRAME_UNIFORM_SIZE) {
            runCatching { frameBg?.destroy() }
            runCatching { frameBuf?.destroy() }
            frameBuf = createBuffer(FRAME_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
            frameBg = createBindGroup(
                pipe.layouts.frame,
                listOf(BindGroupEntry.buffer(0, frameBuf!!, 0L, FRAME_UNIFORM_SIZE)),
            )
        }
        writeBuffer(frameBuf!!, frameBytes)

        if (sharedSampler == null) sharedSampler = createSampler()
        if (defaultWhite == null) {
            // 与 Holm ModelPass 一致：baseColor/白贴图用 UNORM（surface 多为非 sRGB）
            defaultWhite = uploadRgba(
                WHITE_1X1, 1, 1, TextureFormat.RGBA8_UNORM,
                createBuffer, createTexture, writeTexture, writeBuffer,
            )
        }
        if (defaultNormal == null) {
            defaultNormal = uploadRgba(
                FLAT_NORMAL_1X1, 1, 1, TextureFormat.RGBA8_UNORM,
                createBuffer, createTexture, writeTexture, writeBuffer,
            )
        }

        data class Draw(
            val meshGpu: MeshGpu,
            val modelBg: BindGroup,
            val materialBg: BindGroup,
            val indexCount: Int,
        )

        val draws = ArrayList<Draw>()
        val defaultMat = PhysicallyBasedMaterial()
        var drawIndex = 0
        scene.forEachRenderable { node, world ->
            val mesh = node.mesh ?: return@forEachRenderable
            val mat = node.material ?: defaultMat
            val meshGpu = meshCache.getOrPut(mesh) {
                uploadMesh(mesh, createBuffer, writeBuffer)
            }
            val modelSlot = acquireModelSlot(
                drawIndex, pipe.layouts.model, createBuffer, createBindGroup,
            )
            writeBuffer(modelSlot.buf, packModelUniform(world))
            val baseTex = resolveTexture(
                mat.baseColorTextureBytes, mat.baseColorTextureWidth, mat.baseColorTextureHeight,
                defaultWhite!!, TextureFormat.RGBA8_UNORM,
                createBuffer, createTexture, writeTexture, writeBuffer,
            )
            val nrmTex = resolveTexture(
                mat.normalTextureBytes, mat.normalTextureWidth, mat.normalTextureHeight,
                defaultNormal!!, TextureFormat.RGBA8_UNORM,
                createBuffer, createTexture, writeTexture, writeBuffer,
            )
            val materialSlot = acquireMaterialSlot(
                drawIndex, pipe.layouts.material, baseTex, nrmTex,
                createBuffer, createBindGroup,
            )
            writeBuffer(materialSlot.buf, packMaterialUniform(mat))
            draws.add(Draw(meshGpu, modelSlot.bg!!, materialSlot.bg!!, mesh.indexCount))
            drawIndex++
        }

        encodeAndSubmit { enc ->
            val pass = enc.beginRenderPass(
                colorView,
                LoadOp.CLEAR,
                clearR, clearG, clearB, clearA,
                depthStencilView = depthView,
                clearDepth = 1f,
            )
            pass.setPipeline(pipe.pipeline)
            pass.setBindGroup(0, frameBg!!)
            for (d in draws) {
                pass.setBindGroup(1, d.modelBg)
                pass.setBindGroup(2, d.materialBg)
                pass.setVertexBuffer(0, d.meshGpu.vb)
                pass.setIndexBuffer(d.meshGpu.ib, IndexFormat.UINT32)
                pass.drawIndexed(d.indexCount)
            }
            pass.end()
        }

        var tris = 0
        for (d in draws) tris += d.indexCount / 3
        lastDrawCalls = draws.size
        lastTriangleApprox = tris
    }

    private fun acquireModelSlot(
        index: Int,
        layout: BindGroupLayout,
        createBuffer: (Long, Int) -> Buffer,
        createBindGroup: (BindGroupLayout, List<BindGroupEntry>) -> BindGroup,
    ): UniformSlot {
        if (index < modelUniformPool.size) {
            val slot = modelUniformPool[index]
            if (slot.bg == null) {
                slot.bg = createBindGroup(
                    layout,
                    listOf(BindGroupEntry.buffer(0, slot.buf, 0L, MODEL_UNIFORM_SIZE)),
                )
            }
            return slot
        }
        val buf = createBuffer(MODEL_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        val bg = createBindGroup(
            layout,
            listOf(BindGroupEntry.buffer(0, buf, 0L, MODEL_UNIFORM_SIZE)),
        )
        return UniformSlot(buf, bg).also { modelUniformPool.add(it) }
    }

    private fun acquireMaterialSlot(
        index: Int,
        layout: BindGroupLayout,
        baseTex: TexGpu,
        nrmTex: TexGpu,
        createBuffer: (Long, Int) -> Buffer,
        createBindGroup: (BindGroupLayout, List<BindGroupEntry>) -> BindGroup,
    ): UniformSlot {
        val slot = if (index < materialUniformPool.size) {
            materialUniformPool[index]
        } else {
            val buf = createBuffer(MATERIAL_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
            UniformSlot(buf, null).also { materialUniformPool.add(it) }
        }
        if (slot.baseTex !== baseTex || slot.nrmTex !== nrmTex || slot.bg == null) {
            runCatching { slot.bg?.destroy() }
            slot.bg = createBindGroup(
                layout,
                listOf(
                    BindGroupEntry.buffer(0, slot.buf, 0L, MATERIAL_UNIFORM_SIZE),
                    BindGroupEntry.texture(1, baseTex.view),
                    BindGroupEntry.sampler(2, sharedSampler!!),
                    BindGroupEntry.texture(3, nrmTex.view),
                    BindGroupEntry.sampler(4, sharedSampler!!),
                ),
            )
            slot.baseTex = baseTex
            slot.nrmTex = nrmTex
        }
        return slot
    }

    private fun resolveTexture(
        bytes: ByteArray?,
        w: Int,
        h: Int,
        fallback: TexGpu,
        format: Int,
        createBuffer: (Long, Int) -> Buffer,
        createTexture: (Int, Int, Int, Int) -> Texture,
        writeTexture: (Texture, ByteArray, Int, Int, Int) -> Unit,
        writeBuffer: (Buffer, ByteArray) -> Unit,
    ): TexGpu {
        if (bytes == null || w < 1 || h < 1) return fallback
        val key = TextureKey(bytes, w, h, format)
        return textureCache.getOrPut(key) {
            uploadRgba(bytes, w, h, format, createBuffer, createTexture, writeTexture, writeBuffer)
        }
    }

    private fun uploadMesh(
        mesh: Mesh,
        createBuffer: (Long, Int) -> Buffer,
        writeBuffer: (Buffer, ByteArray) -> Unit,
    ): MeshGpu {
        val vert = floatsToLeBytes(mesh.vertexInterleaved)
        val idx = intsToLeBytes(mesh.indices)
        val vb = createBuffer(vert.size.toLong().coerceAtLeast(4L), BufferUsage.VERTEX or BufferUsage.COPY_DST)
        val ib = createBuffer(idx.size.toLong().coerceAtLeast(4L), BufferUsage.INDEX or BufferUsage.COPY_DST)
        writeBuffer(vb, vert)
        writeBuffer(ib, idx)
        return MeshGpu(vb, ib)
    }

    private fun uploadRgba(
        pixelsIn: ByteArray,
        widthIn: Int,
        heightIn: Int,
        format: Int,
        createBuffer: (Long, Int) -> Buffer,
        createTexture: (Int, Int, Int, Int) -> Texture,
        writeTexture: (Texture, ByteArray, Int, Int, Int) -> Unit,
        writeBuffer: (Buffer, ByteArray) -> Unit,
    ): TexGpu {
        // H5 wasm writeTexture 经线性内存拷贝；4096² RGBA≈64MB 易失败 → 黑贴图。
        // 先钳到 2048，再按行分块写（单块 ≤4MB）。
        val fitted = fitTextureRgba(pixelsIn, widthIn, heightIn, MAX_TEXTURE_DIM)
        val w = fitted.width
        val h = fitted.height
        val pixels = fitted.rgba
        val bpr = textureCopyBytesPerRow(w)
        val packed = if (pixels.size >= bpr * h && bpr == w * 4) {
            pixels
        } else {
            val out = ByteArray(bpr * h)
            val row = w * 4
            for (y in 0 until h) {
                val src = y * row
                val dst = y * bpr
                pixels.copyInto(out, dst, src, (src + row).coerceAtMost(pixels.size))
            }
            out
        }
        val tex = createTexture(w, h, TextureUsage.TEXTURE_BINDING or TextureUsage.COPY_DST, format)
        val maxChunkBytes = 4 * 1024 * 1024
        val maxRows = (maxChunkBytes / bpr).coerceAtLeast(1)
        var y = 0
        while (y < h) {
            val rows = (h - y).coerceAtMost(maxRows)
            val start = y * bpr
            val end = (y + rows) * bpr
            val chunk = packed.copyOfRange(start, end)
            writeTexture(tex, chunk, w, rows, y)
            y += rows
        }
        return TexGpu(tex, tex.createView())
    }

    private data class FittedRgba(val rgba: ByteArray, val width: Int, val height: Int)

    /** 最近邻缩小，避免超大图打爆 H5 wasm 贴图上传。 */
    private fun fitTextureRgba(pixels: ByteArray, w: Int, h: Int, maxDim: Int): FittedRgba {
        if (w <= maxDim && h <= maxDim) return FittedRgba(pixels, w, h)
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        val nw = maxOf(1, (w * scale).toInt())
        val nh = maxOf(1, (h * scale).toInt())
        val out = ByteArray(nw * nh * 4)
        for (y in 0 until nh) {
            val sy = (y * h) / nh
            for (x in 0 until nw) {
                val sx = (x * w) / nw
                val si = (sy * w + sx) * 4
                val di = (y * nw + x) * 4
                if (si + 3 < pixels.size) {
                    out[di] = pixels[si]
                    out[di + 1] = pixels[si + 1]
                    out[di + 2] = pixels[si + 2]
                    out[di + 3] = pixels[si + 3]
                } else {
                    out[di + 3] = 0xff.toByte()
                }
            }
        }
        return FittedRgba(out, nw, nh)
    }

    companion object {
        /** H5/wgpu 稳妥上限；超出则 CPU 缩小后再上传。 */
        const val MAX_TEXTURE_DIM: Int = 2048
        val FRAME_UNIFORM_SIZE: Long = (16 + 4 + 4 + PbrShaders.MAX_LIGHTS * 3 * 4) * 4L
        const val MODEL_UNIFORM_SIZE: Long = 128L
        const val MATERIAL_UNIFORM_SIZE: Long = 32L

        private val VERTEX_LAYOUTS = listOf(
            VertexBufferLayout(
                arrayStride = Mesh.STRIDE_BYTES,
                attributes = listOf(
                    VertexAttribute(0, VertexFormat.FLOAT32X3, 0),
                    VertexAttribute(1, VertexFormat.FLOAT32X3, 12),
                    VertexAttribute(2, VertexFormat.FLOAT32X2, 24),
                    VertexAttribute(3, VertexFormat.FLOAT32X4, 32),
                ),
            ),
        )

        private val WHITE_1X1 = byteArrayOf(
            0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(),
        )
        private val FLAT_NORMAL_1X1 = byteArrayOf(
            0x80.toByte(), 0x80.toByte(), 0xff.toByte(), 0xff.toByte(),
        )
    }
}

/** 按 [bytes] 引用相等（非内容）作键；KMP 安全，避免 System.identityHashCode。 */
private class TextureKey(val bytes: ByteArray, val w: Int, val h: Int, val format: Int) {
    override fun equals(other: Any?): Boolean =
        other is TextureKey &&
            bytes === other.bytes &&
            w == other.w &&
            h == other.h &&
            format == other.format

    override fun hashCode(): Int = ((w * 31 + h) * 31 + format) + bytes.size
}

private class UniformSlot(
    val buf: Buffer,
    var bg: BindGroup?,
    var baseTex: TexGpu? = null,
    var nrmTex: TexGpu? = null,
)

private class MeshGpu(val vb: Buffer, val ib: Buffer) {
    fun destroy() {
        runCatching { vb.destroy() }
        runCatching { ib.destroy() }
    }
}

private class TexGpu(val texture: Texture, val view: TextureView) {
    fun destroy() {
        runCatching { view.destroy() }
        runCatching { texture.destroy() }
    }
}

private class Layouts(
    val frame: BindGroupLayout,
    val model: BindGroupLayout,
    val material: BindGroupLayout,
) {
    fun destroy() {
        runCatching { material.destroy() }
        runCatching { model.destroy() }
        runCatching { frame.destroy() }
    }
}

private class PipelineBundle(
    val colorFormat: Int,
    val withDepth: Boolean,
    val vs: ShaderModule,
    val fs: ShaderModule,
    val layouts: Layouts,
    val pipelineLayout: PipelineLayout,
    val pipeline: RenderPipeline,
) {
    fun destroy() {
        runCatching { pipeline.destroy() }
        runCatching { pipelineLayout.destroy() }
        layouts.destroy()
        runCatching { fs.destroy() }
        runCatching { vs.destroy() }
    }
}

private fun packFrameUniform(viewProj: Mat4, cameraPos: Vec3, scene: Scene): ByteArray {
    val max = scene.maxLights.coerceIn(1, PbrShaders.MAX_LIGHTS)
    val floats = 16 + 4 + 4 + PbrShaders.MAX_LIGHTS * 3 * 4
    val f = FloatArray(floats)
    for (i in 0 until 16) f[i] = viewProj.m[i]
    f[16] = cameraPos.x; f[17] = cameraPos.y; f[18] = cameraPos.z; f[19] = scene.ambient
    f[20] = scene.environment.color.x
    f[21] = scene.environment.color.y
    f[22] = scene.environment.color.z

    var slot = 0
    val base = 24
    fun writeDir(l: DirectionalLight) {
        if (slot >= max) return
        val o = base + slot * 12
        val d = l.direction.normalized()
        f[o] = d.x; f[o + 1] = d.y; f[o + 2] = d.z; f[o + 3] = 0f
        f[o + 4] = l.color.x; f[o + 5] = l.color.y; f[o + 6] = l.color.z; f[o + 7] = l.intensity
        f[o + 8] = 0f; f[o + 9] = 0f; f[o + 10] = 0f; f[o + 11] = 0f
        slot++
    }
    fun writePoint(l: PointLight) {
        if (slot >= max) return
        val o = base + slot * 12
        f[o] = l.position.x; f[o + 1] = l.position.y; f[o + 2] = l.position.z; f[o + 3] = 1f
        f[o + 4] = l.color.x; f[o + 5] = l.color.y; f[o + 6] = l.color.z; f[o + 7] = l.intensity
        f[o + 8] = if (l.range > 0f) l.range else 1e6f
        f[o + 9] = 0f; f[o + 10] = 0f; f[o + 11] = 0f
        slot++
    }
    for (l in scene.directionalLights) writeDir(l)
    for (l in scene.pointLights) writePoint(l)
    if (slot == 0) writeDir(DirectionalLight())
    f[23] = slot.toFloat()
    return floatsToLeBytes(f)
}

private fun packModelUniform(world: Mat4): ByteArray {
    val f = FloatArray(32)
    for (i in 0 until 16) f[i] = world.m[i]
    val n = world.normalMatrix()
    for (i in 0 until 16) f[16 + i] = n.m[i]
    return floatsToLeBytes(f)
}

private fun packMaterialUniform(mat: PhysicallyBasedMaterial): ByteArray {
    val f = FloatArray(8)
    f[0] = mat.baseColorFactor[0]
    f[1] = mat.baseColorFactor[1]
    f[2] = mat.baseColorFactor[2]
    f[3] = mat.baseColorFactor[3]
    f[4] = mat.metallic
    f[5] = mat.roughness
    f[6] = if (
        mat.normalTextureBytes != null &&
        mat.normalTextureWidth > 0 &&
        mat.normalTextureHeight > 0
    ) {
        1f
    } else {
        0f
    }
    f[7] = if (mat.doubleSided) 1f else 0f
    return floatsToLeBytes(f)
}

internal fun floatsToLeBytes(src: FloatArray): ByteArray {
    val out = ByteArray(src.size * 4)
    for (i in src.indices) {
        writeLeU32(out, i * 4, src[i].toRawBits())
    }
    return out
}

internal fun intsToLeBytes(src: IntArray): ByteArray {
    val out = ByteArray(src.size * 4)
    for (i in src.indices) {
        writeLeU32(out, i * 4, src[i])
    }
    return out
}

private fun writeLeU32(out: ByteArray, at: Int, v: Int) {
    out[at] = (v and 0xff).toByte()
    out[at + 1] = ((v ushr 8) and 0xff).toByte()
    out[at + 2] = ((v ushr 16) and 0xff).toByte()
    out[at + 3] = ((v ushr 24) and 0xff).toByte()
}
