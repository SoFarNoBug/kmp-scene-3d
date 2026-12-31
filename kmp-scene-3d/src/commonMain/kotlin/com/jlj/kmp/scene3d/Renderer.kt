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
import com.jlj.kmp.wgpu.QuerySet
import com.jlj.kmp.wgpu.QueryType
import com.jlj.kmp.wgpu.RenderPipeline
import com.jlj.kmp.wgpu.Sampler
import com.jlj.kmp.wgpu.SamplerBindingType
import com.jlj.kmp.wgpu.SamplerDescriptor
import com.jlj.kmp.wgpu.ShaderModule
import com.jlj.kmp.wgpu.ShaderStage
import com.jlj.kmp.wgpu.SurfaceDevice
import com.jlj.kmp.wgpu.TexelCopyBufferLayout
import com.jlj.kmp.wgpu.TexelCopyTextureInfo
import com.jlj.kmp.wgpu.Texture
import com.jlj.kmp.wgpu.TextureDescriptor
import com.jlj.kmp.wgpu.TextureFormat
import com.jlj.kmp.wgpu.TextureSampleType
import com.jlj.kmp.wgpu.TextureUsage
import com.jlj.kmp.wgpu.TextureView
import com.jlj.kmp.wgpu.TextureViewDescriptor
import com.jlj.kmp.wgpu.TextureViewDimension
import com.jlj.kmp.wgpu.VertexAttribute
import com.jlj.kmp.wgpu.VertexBufferLayout
import com.jlj.kmp.wgpu.VertexFormat
import com.jlj.kmp.wgpu.createBindGroup
import com.jlj.kmp.wgpu.createBindGroupLayout
import com.jlj.kmp.wgpu.createBuffer
import com.jlj.kmp.wgpu.createCommandEncoder
import com.jlj.kmp.wgpu.createPipelineLayout
import com.jlj.kmp.wgpu.createQuerySet
import com.jlj.kmp.wgpu.createRenderPipeline
import com.jlj.kmp.wgpu.createSampler
import com.jlj.kmp.wgpu.createShaderModule
import com.jlj.kmp.wgpu.createTexture
import com.jlj.kmp.wgpu.resolveQuerySet
import com.jlj.kmp.wgpu.surface.GpuSurface
import com.jlj.kmp.wgpu.surface.createCommandEncoder
import com.jlj.kmp.wgpu.surface.queue
import com.jlj.kmp.wgpu.textureCopyBytesPerRow
import com.jlj.kmp.wgpu.timestampPeriodNs
import com.jlj.kmp.wgpu.writeBuffer
import com.jlj.kmp.wgpu.writeTexture
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 经 kmp-wgpu 细 API 提交 Scene + Camera。
 * ADR 0006：跨帧 GPU 缓存（正式路径禁止每帧 create/destroy mesh/pipeline）。
 * 阴影上限：1× 方向光 CSM + 最多 1× 聚光 2D + 最多 1× 点光 cube。
 */
class Renderer(
    var colorFormat: Int = TextureFormat.RGBA8_UNORM,
) {
    var lastDrawCalls: Int = 0
        internal set
    var lastTriangleApprox: Int = 0
        internal set
    /** GPU 耗时（毫秒）；Query 不可用时为 NaN（ADR 0007）。 */
    var lastGpuMs: Float = Float.NaN
        internal set
    /** 动态分辨率内部缩放（由 Engine 写入）。 */
    var renderScale: Float = 1f

    /**
     * GLES Present（`wgpu-m0-gl`）安全模式：跳过 HDR 中间缓冲与实时影图。
     * Mali 等驱动上 RGBA16F / DEPTH32F array + compare 常黑屏或半屏。
     */
    private var glSafeMode: Boolean = false

    private var pipelineCache: PipelineBundle? = null
    private val meshCache = HashMap<Mesh, MeshGpu>()
    private val textureCache = HashMap<TextureKey, TexGpu>()
    private var sharedSampler: Sampler? = null
    private var defaultWhite: TexGpu? = null
    private var defaultNormal: TexGpu? = null
    private var defaultBlack: TexGpu? = null
    private var frameBuf: Buffer? = null
    private var frameBg: BindGroup? = null
    private var cacheOwner: Any? = null
    /** 跨 draw 复用的 model/material UBO（ADR 0006 dirty/复用）。 */
    private val modelUniformPool = ArrayList<UniformSlot>()
    private val materialUniformPool = ArrayList<UniformSlot>()
    /** 非蒙皮共用；避免每 draw 一份 64×mat4 UBO（S1 36 在 GLES 上易打爆/黑屏）。 */
    private var sharedIdentityJointBuf: Buffer? = null

    private var depthW: Int = 0
    private var depthH: Int = 0
    private var depthTex: Texture? = null
    private var depthView: TextureView? = null

    private var shadowMapSize: Int = 0
    private var shadowCascadeCount: Int = 0
    private var shadowDepthTex: Texture? = null
    private var shadowDepthArrayView: TextureView? = null
    private var shadowLayerViews: Array<TextureView?> = emptyArray()
    private var shadowDummyColor: Texture? = null
    private var shadowDummyColorView: TextureView? = null
    private var shadowCompareSampler: Sampler? = null
    private var shadowUbo: Buffer? = null
    private var shadowLightVpBufs: Array<Buffer?> = emptyArray()
    private var shadowLightVpBgs: Array<BindGroup?> = emptyArray()
    private var shadowPipeline: ShadowPipelineBundle? = null

    /** 聚光 2D 影；关闭时用 1×1 dummy。 */
    private var spotShadowActive: Boolean = false
    private var spotShadowTex: Texture? = null
    private var spotShadowView: TextureView? = null
    private var spotLightVpBuf: Buffer? = null
    private var spotLightVpBg: BindGroup? = null

    /** 点光 cube 影（6 面）；关闭时用 1×1×6 dummy cube。 */
    private var pointShadowActive: Boolean = false
    private var pointShadowTex: Texture? = null
    private var pointShadowCubeView: TextureView? = null
    private var pointShadowFaceViews: Array<TextureView?> = emptyArray()
    private var pointFaceVpBufs: Array<Buffer?> = emptyArray()
    private var pointFaceVpBgs: Array<BindGroup?> = emptyArray()

    /** IBL specular cube + filtering sampler（group0 binding 4–5）。 */
    private var envCubeTex: Texture? = null
    private var envCubeView: TextureView? = null
    private var envCubeSampler: Sampler? = null
    private var envCubeFacesKey: Array<ByteArray>? = null
    private var envCubeSize: Int = 0
    /** procedural studio cube 缓存（避免每帧新建 Array 导致重复上传）。 */
    private var proceduralEnvFaces: Array<ByteArray>? = null
    private var proceduralEnvSize: Int = 0

    private var hdrW: Int = 0
    private var hdrH: Int = 0
    private var hdrTex: Texture? = null
    private var hdrView: TextureView? = null
    private var hdrDepthTex: Texture? = null
    private var hdrDepthView: TextureView? = null
    private var postPipeline: PostPipelineBundle? = null
    private var postUbo: Buffer? = null
    private var postBg: BindGroup? = null
    private var postSampler: Sampler? = null

    /** TIMESTAMP_QUERY：2 slot QuerySet + resolve/staging（ADR 0007）。 */
    private var gpuQuerySet: QuerySet? = null
    private var gpuResolveBuf: Buffer? = null
    private var gpuStagingBuf: Buffer? = null
    private var gpuQueryUnavailable: Boolean = false

    fun destroyGpuCache() {
        runCatching { frameBg?.destroy() }
        runCatching { frameBuf?.destroy() }
        frameBg = null
        frameBuf = null
        destroyUniformPool(modelUniformPool)
        destroyUniformPool(materialUniformPool)
        runCatching { sharedIdentityJointBuf?.destroy() }
        sharedIdentityJointBuf = null
        for (m in meshCache.values) m.destroy()
        meshCache.clear()
        for (t in textureCache.values) t.destroy()
        textureCache.clear()
        runCatching { defaultWhite?.destroy() }
        runCatching { defaultNormal?.destroy() }
        runCatching { defaultBlack?.destroy() }
        defaultWhite = null
        defaultNormal = null
        defaultBlack = null
        runCatching { sharedSampler?.destroy() }
        sharedSampler = null
        destroyEnvCubeResources()
        destroyShadowResources()
        destroyHdrResources()
        destroyGpuQueryResources()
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

    private fun destroyGpuQueryResources() {
        runCatching { gpuQuerySet?.destroy() }
        runCatching { gpuResolveBuf?.destroy() }
        runCatching { gpuStagingBuf?.destroy() }
        gpuQuerySet = null
        gpuResolveBuf = null
        gpuStagingBuf = null
        gpuQueryUnavailable = false
    }

    private fun ensureGpuQueryResources(
        createBuffer: (Long, Int) -> Buffer,
        createQuerySet: (Int, Int) -> QuerySet,
    ) {
        if (gpuQueryUnavailable || gpuQuerySet != null) return
        val created = runCatching {
            val qs = createQuerySet(QueryType.TIMESTAMP, 2)
            val resolve = createBuffer(
                16L,
                BufferUsage.QUERY_RESOLVE or BufferUsage.COPY_SRC,
            )
            val staging = createBuffer(
                16L,
                BufferUsage.MAP_READ or BufferUsage.COPY_DST,
            )
            Triple(qs, resolve, staging)
        }.getOrNull()
        if (created == null) {
            gpuQueryUnavailable = true
            return
        }
        gpuQuerySet = created.first
        gpuResolveBuf = created.second
        gpuStagingBuf = created.third
    }

    private fun readGpuMsAfterSubmit(
        qs: QuerySet,
        resolveBuf: Buffer,
        stagingBuf: Buffer,
        resolveQuerySet: (QuerySet, Int, Int, Buffer) -> Unit,
        timestampPeriodNs: Float,
        encodeAndSubmit: ((com.jlj.kmp.wgpu.CommandEncoder) -> Unit) -> Unit,
    ): Float {
        val ok = runCatching {
            resolveQuerySet(qs, 0, 2, resolveBuf)
            encodeAndSubmit { enc ->
                enc.copyBufferToBuffer(resolveBuf, stagingBuf, 16L)
            }
            val bytes = stagingBuf.mapRead()
            if (bytes.size < 16) return@runCatching Float.NaN
            val t0 = readLeU64(bytes, 0)
            val t1 = readLeU64(bytes, 8)
            if (t1 <= t0) return@runCatching Float.NaN
            val period = if (timestampPeriodNs > 0f) timestampPeriodNs else 1f
            val ms = (t1 - t0).toDouble() * period.toDouble() / 1_000_000.0
            if (ms.isFinite() && ms > 0.0) ms.toFloat() else Float.NaN
        }.getOrElse { Float.NaN }
        return ok
    }

    private fun readLeU64(bytes: ByteArray, offset: Int): Long {
        var v = 0L
        for (i in 0 until 8) {
            v = v or ((bytes[offset + i].toLong() and 0xffL) shl (i * 8))
        }
        return v
    }

    private fun destroyHdrResources() {
        runCatching { postBg?.destroy() }
        runCatching { postUbo?.destroy() }
        runCatching { postSampler?.destroy() }
        runCatching { postPipeline?.destroy() }
        runCatching { hdrView?.destroy() }
        runCatching { hdrTex?.destroy() }
        runCatching { hdrDepthView?.destroy() }
        runCatching { hdrDepthTex?.destroy() }
        postBg = null
        postUbo = null
        postSampler = null
        postPipeline = null
        hdrView = null
        hdrTex = null
        hdrDepthView = null
        hdrDepthTex = null
        hdrW = 0
        hdrH = 0
    }

    private fun destroyEnvCubeResources() {
        runCatching { envCubeView?.destroy() }
        runCatching { envCubeTex?.destroy() }
        runCatching { envCubeSampler?.destroy() }
        envCubeView = null
        envCubeTex = null
        envCubeSampler = null
        envCubeFacesKey = null
        envCubeSize = 0
        proceduralEnvFaces = null
        proceduralEnvSize = 0
    }

    private fun destroyShadowResources() {
        for (bg in shadowLightVpBgs) runCatching { bg?.destroy() }
        for (buf in shadowLightVpBufs) runCatching { buf?.destroy() }
        shadowLightVpBgs = emptyArray()
        shadowLightVpBufs = emptyArray()
        runCatching { spotLightVpBg?.destroy() }
        runCatching { spotLightVpBuf?.destroy() }
        spotLightVpBg = null
        spotLightVpBuf = null
        runCatching { spotShadowView?.destroy() }
        runCatching { spotShadowTex?.destroy() }
        spotShadowView = null
        spotShadowTex = null
        spotShadowActive = false
        for (bg in pointFaceVpBgs) runCatching { bg?.destroy() }
        for (buf in pointFaceVpBufs) runCatching { buf?.destroy() }
        pointFaceVpBgs = emptyArray()
        pointFaceVpBufs = emptyArray()
        for (v in pointShadowFaceViews) runCatching { v?.destroy() }
        pointShadowFaceViews = emptyArray()
        runCatching { pointShadowCubeView?.destroy() }
        runCatching { pointShadowTex?.destroy() }
        pointShadowCubeView = null
        pointShadowTex = null
        pointShadowActive = false
        runCatching { shadowUbo?.destroy() }
        runCatching { shadowCompareSampler?.destroy() }
        for (v in shadowLayerViews) runCatching { v?.destroy() }
        shadowLayerViews = emptyArray()
        runCatching { shadowDepthArrayView?.destroy() }
        runCatching { shadowDepthTex?.destroy() }
        runCatching { shadowDummyColorView?.destroy() }
        runCatching { shadowDummyColor?.destroy() }
        runCatching { shadowPipeline?.destroy() }
        shadowUbo = null
        shadowCompareSampler = null
        shadowDepthArrayView = null
        shadowDepthTex = null
        shadowDummyColorView = null
        shadowDummyColor = null
        shadowPipeline = null
        shadowMapSize = 0
        shadowCascadeCount = 0
    }

    private fun destroyUniformPool(pool: ArrayList<UniformSlot>) {
        val sharedJoints = sharedIdentityJointBuf
        for (s in pool) {
            runCatching { s.bg?.destroy() }
            runCatching { s.buf.destroy() }
            // 非蒙皮槽位的 jointBuf 可能指向共享 identity，勿在此 destroy。
            if (s.jointBuf != null && s.jointBuf !== sharedJoints) {
                runCatching { s.jointBuf?.destroy() }
            }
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
        // `wgpu-m0-gl` / 含 gl 的 backend；避免漏检时仍走 HDR+compare 黑屏。
        glSafeMode = sd.backendId.contains("gl", ignoreCase = true)
        // GL：禁止降分辨率触发 HDR；直接 LDR 全分辨率出屏。
        val scale = if (glSafeMode) 1f else renderScale.coerceIn(0.25f, 1f)
        val useHdr = !glSafeMode && (scene.postProcess.enabled || scale < 0.999f)
        val drawW = if (useHdr) maxOf(1, (width * scale).toInt()) else width
        val drawH = if (useHdr) maxOf(1, (height * scale).toInt()) else height
        val sceneFormat = if (useHdr) TextureFormat.RGBA16_FLOAT else colorFormat
        val pipe = ensurePipelinePresent(sd, sceneFormat, withDepth = true, glSafe = glSafeMode)
        if (useHdr) {
            ensureHdrTargets(sd, drawW, drawH)
            ensurePostPipeline(sd, colorFormat)
        } else {
            ensureDepth(sd, width, height)
        }
        val frame = surface.getCurrentTexture()
        val colorView = frame.createView()
        try {
            val sceneColor = if (useHdr) hdrView!! else colorView
            val sceneDepth = if (useHdr) hdrDepthView else depthView
            drawScene(
                scene = scene,
                camera = camera,
                width = drawW,
                height = drawH,
                colorView = sceneColor,
                depthView = sceneDepth,
                pipe = pipe,
                writeBuffer = { buf, data -> sd.writeBuffer(buf, 0L, data) },
                writeTexture = { tex, pixels, w, h, originY, originZ ->
                    sd.writeTexture(
                        TexelCopyTextureInfo(tex, originY = originY, originZ = originZ),
                        pixels,
                        TexelCopyBufferLayout(bytesPerRow = textureCopyBytesPerRow(w)),
                        Extent3D(w, h, 1),
                    )
                },
                createBuffer = { size, usage -> sd.createBuffer(size, usage) },
                createTexture = { desc -> sd.createTexture(desc) },
                createSampler = { desc -> sd.createSampler(desc) },
                createBindGroup = { layout, entries -> sd.createBindGroup(layout, entries) },
                createBindGroupLayout = { entries -> sd.createBindGroupLayout(entries) },
                createShader = { src -> sd.createShaderModule(src) },
                createPipelineLayout = { layouts -> sd.createPipelineLayout(layouts) },
                createRenderPipeline = { pl, vs, fs, fmt, layouts, depth ->
                    sd.createRenderPipeline(pl, vs, fs, fmt, layouts, depthStencil = depth)
                },
                createQuerySet = { type, count -> sd.createQuerySet(type, count) },
                resolveQuerySet = { qs, first, count, dest ->
                    sd.resolveQuerySet(qs, first, count, dest)
                },
                timestampPeriodNs = sd.timestampPeriodNs(),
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
            if (useHdr) {
                blitHdrToSurface(sd, scene.postProcess, colorView, camera.exposureEv)
            }
        } finally {
            runCatching { colorView.destroy() }
        }
        // Fine Present：submit 后必须 present，否则下一帧取纹理失败（画面卡在首帧）。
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
            writeTexture = { tex, pixels, w, h, originY, originZ ->
                device.queue.writeTexture(
                    TexelCopyTextureInfo(tex, originY = originY, originZ = originZ),
                    pixels,
                    TexelCopyBufferLayout(bytesPerRow = textureCopyBytesPerRow(w)),
                    Extent3D(w, h, 1),
                )
            },
            createBuffer = { size, usage -> device.createBuffer(size, usage) },
            createTexture = { desc -> device.createTexture(desc) },
            createSampler = { desc -> device.createSampler(desc) },
            createBindGroup = { layout, entries -> device.createBindGroup(layout, entries) },
            createBindGroupLayout = { entries -> device.createBindGroupLayout(entries) },
            createShader = { src -> device.createShaderModule(src) },
            createPipelineLayout = { layouts -> device.createPipelineLayout(layouts) },
            createRenderPipeline = { pl, vs, fs, fmt, layouts, depth ->
                device.createRenderPipeline(pl, vs, fs, fmt, layouts, depthStencil = depth)
            },
            createQuerySet = { type, count -> device.createQuerySet(type, count) },
            resolveQuerySet = { qs, first, count, dest ->
                device.resolveQuerySet(qs, first, count, dest)
            },
            timestampPeriodNs = device.timestampPeriodNs(),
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

    private fun ensureHdrTargets(sd: SurfaceDevice, w: Int, h: Int) {
        if (hdrTex != null && hdrW == w && hdrH == h) return
        runCatching { hdrView?.destroy() }
        runCatching { hdrTex?.destroy() }
        runCatching { hdrDepthView?.destroy() }
        runCatching { hdrDepthTex?.destroy() }
        runCatching { postBg?.destroy() }
        postBg = null
        hdrTex = sd.createTexture(
            TextureDescriptor(
                w, h, TextureFormat.RGBA16_FLOAT,
                TextureUsage.RENDER_ATTACHMENT or TextureUsage.TEXTURE_BINDING,
            ),
        )
        hdrView = hdrTex!!.createView()
        hdrDepthTex = sd.createTexture(
            TextureDescriptor(w, h, TextureFormat.DEPTH24_PLUS, TextureUsage.RENDER_ATTACHMENT),
        )
        hdrDepthView = hdrDepthTex!!.createView()
        hdrW = w
        hdrH = h
    }

    private fun ensurePostPipeline(sd: SurfaceDevice, surfaceFormat: Int) {
        val cached = postPipeline
        if (cached != null && cached.colorFormat == surfaceFormat) return
        runCatching { cached?.destroy() }
        runCatching { postBg?.destroy() }
        postBg = null
        val vs = sd.createShaderModule(PostProcessShaders.VERTEX_WGSL)
        val fs = sd.createShaderModule(PostProcessShaders.FRAGMENT_WGSL)
        val layout = sd.createBindGroupLayout(
            listOf(
                BindGroupLayoutEntry(0, ShaderStage.FRAGMENT, BindGroupLayoutResource.Texture()),
                BindGroupLayoutEntry(1, ShaderStage.FRAGMENT, BindGroupLayoutResource.Sampler()),
                BindGroupLayoutEntry(
                    2,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Buffer(
                        BufferBindingType.UNIFORM,
                        minBindingSize = POST_UNIFORM_SIZE,
                    ),
                ),
            ),
        )
        val pl = sd.createPipelineLayout(listOf(layout))
        val pipeline = sd.createRenderPipeline(pl, vs, fs, surfaceFormat, emptyList())
        postPipeline = PostPipelineBundle(surfaceFormat, vs, fs, layout, pl, pipeline)
        if (postUbo == null) {
            postUbo = sd.createBuffer(POST_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        }
        if (postSampler == null) {
            postSampler = sd.createSampler(SamplerDescriptor(FilterMode.LINEAR, FilterMode.LINEAR))
        }
    }

    private fun blitHdrToSurface(
        sd: SurfaceDevice,
        settings: PostProcessSettings,
        surfaceView: TextureView,
        cameraEv: Float,
    ) {
        val pipe = postPipeline ?: return
        val hdr = hdrView ?: return
        val ubo = postUbo ?: return
        val samp = postSampler ?: return
        val tone = when (settings.toneMap) {
            ToneMap.NONE -> 0f
            ToneMap.ACES -> 1f
            ToneMap.PBR_NEUTRAL -> 2f
        }
        val exposure = settings.exposure - cameraEv
        val bytes = floatsToLeBytes(
            floatArrayOf(exposure, settings.contrast, settings.saturation, tone),
        )
        sd.writeBuffer(ubo, 0L, bytes)
        runCatching { postBg?.destroy() }
        postBg = sd.createBindGroup(
            pipe.layout,
            listOf(
                BindGroupEntry.texture(0, hdr),
                BindGroupEntry.sampler(1, samp),
                BindGroupEntry.buffer(2, ubo, 0L, POST_UNIFORM_SIZE),
            ),
        )
        val enc = sd.createCommandEncoder()
        val pass = enc.beginRenderPass(surfaceView, LoadOp.CLEAR, 0f, 0f, 0f, 1f)
        pass.setPipeline(pipe.pipeline)
        pass.setBindGroup(0, postBg!!)
        pass.draw(3)
        pass.end()
        sd.queue.submit(enc.finish())
    }

    private fun ensurePipelinePresent(
        sd: SurfaceDevice,
        format: Int,
        withDepth: Boolean,
        glSafe: Boolean,
    ): PipelineBundle {
        val cached = pipelineCache
        if (cached != null &&
            cached.colorFormat == format &&
            cached.withDepth == withDepth &&
            cached.glSafe == glSafe
        ) {
            return cached
        }
        runCatching { cached?.destroy() }
        // layout 已废，清 UBO 池（否则 BindGroup 绑旧 layout）
        destroyUniformPool(modelUniformPool)
        destroyUniformPool(materialUniformPool)
        runCatching { frameBg?.destroy() }
        runCatching { frameBuf?.destroy() }
        frameBg = null
        frameBuf = null
        val vs = sd.createShaderModule(PbrShaders.VERTEX_WGSL)
        val skinnedVs = sd.createShaderModule(PbrShaders.VERTEX_SKINNED_WGSL)
        val fsWgsl = if (glSafe) PbrShaders.FRAGMENT_WGSL_GL_SAFE else PbrShaders.FRAGMENT_WGSL
        val fs = sd.createShaderModule(fsWgsl)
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
        val skinnedPipeline = sd.createRenderPipeline(
            pl, skinnedVs, fs, format, VERTEX_LAYOUTS_SKINNED, depthStencil = depth,
        )
        val bundle = PipelineBundle(
            format, withDepth, glSafe, vs, skinnedVs, fs, layouts, pl, pipeline, skinnedPipeline,
        )
        pipelineCache = bundle
        return bundle
    }

    private fun ensurePipelineDevice(device: Device, format: Int, withDepth: Boolean): PipelineBundle {
        val cached = pipelineCache
        if (cached != null &&
            cached.colorFormat == format &&
            cached.withDepth == withDepth &&
            !cached.glSafe
        ) {
            return cached
        }
        runCatching { cached?.destroy() }
        destroyUniformPool(modelUniformPool)
        destroyUniformPool(materialUniformPool)
        runCatching { frameBg?.destroy() }
        runCatching { frameBuf?.destroy() }
        frameBg = null
        frameBuf = null
        val vs = device.createShaderModule(PbrShaders.VERTEX_WGSL)
        val skinnedVs = device.createShaderModule(PbrShaders.VERTEX_SKINNED_WGSL)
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
        val skinnedPipeline = device.createRenderPipeline(
            pl, skinnedVs, fs, format, VERTEX_LAYOUTS_SKINNED, depthStencil = depth,
        )
        val bundle = PipelineBundle(
            format, withDepth, glSafe = false, vs, skinnedVs, fs, layouts, pl, pipeline, skinnedPipeline,
        )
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
                BindGroupLayoutEntry(
                    1,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Buffer(
                        BufferBindingType.UNIFORM,
                        minBindingSize = SHADOW_UNIFORM_SIZE,
                    ),
                ),
                BindGroupLayoutEntry(
                    2,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Texture(
                        sampleType = TextureSampleType.DEPTH,
                        viewDimension = TextureViewDimension.D2_ARRAY,
                    ),
                ),
                BindGroupLayoutEntry(
                    3,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Sampler(type = SamplerBindingType.COMPARISON),
                ),
                BindGroupLayoutEntry(
                    4,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Texture(
                        sampleType = TextureSampleType.FLOAT,
                        viewDimension = TextureViewDimension.CUBE,
                    ),
                ),
                BindGroupLayoutEntry(
                    5,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Sampler(type = SamplerBindingType.FILTERING),
                ),
                BindGroupLayoutEntry(
                    6,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Texture(
                        sampleType = TextureSampleType.DEPTH,
                        viewDimension = TextureViewDimension.D2,
                    ),
                ),
                BindGroupLayoutEntry(
                    7,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Sampler(type = SamplerBindingType.COMPARISON),
                ),
                BindGroupLayoutEntry(
                    8,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Texture(
                        sampleType = TextureSampleType.DEPTH,
                        viewDimension = TextureViewDimension.CUBE,
                    ),
                ),
                BindGroupLayoutEntry(
                    9,
                    ShaderStage.FRAGMENT,
                    BindGroupLayoutResource.Sampler(type = SamplerBindingType.COMPARISON),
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
                BindGroupLayoutEntry(
                    1,
                    ShaderStage.VERTEX,
                    BindGroupLayoutResource.Buffer(
                        BufferBindingType.UNIFORM,
                        minBindingSize = JOINT_UNIFORM_SIZE,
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
                BindGroupLayoutEntry(5, ShaderStage.FRAGMENT, BindGroupLayoutResource.Texture()),
                BindGroupLayoutEntry(6, ShaderStage.FRAGMENT, BindGroupLayoutResource.Sampler()),
                BindGroupLayoutEntry(7, ShaderStage.FRAGMENT, BindGroupLayoutResource.Texture()),
                BindGroupLayoutEntry(8, ShaderStage.FRAGMENT, BindGroupLayoutResource.Sampler()),
                BindGroupLayoutEntry(9, ShaderStage.FRAGMENT, BindGroupLayoutResource.Texture()),
                BindGroupLayoutEntry(10, ShaderStage.FRAGMENT, BindGroupLayoutResource.Sampler()),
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
        /** (tex, pixels, width, height, originY, originZ) — H5 wasm 大图须按行分块写；cube 面用 originZ。 */
        writeTexture: (Texture, ByteArray, Int, Int, Int, Int) -> Unit,
        createBuffer: (Long, Int) -> Buffer,
        createTexture: (TextureDescriptor) -> Texture,
        createSampler: (SamplerDescriptor) -> Sampler,
        createBindGroup: (BindGroupLayout, List<BindGroupEntry>) -> BindGroup,
        createBindGroupLayout: (List<BindGroupLayoutEntry>) -> BindGroupLayout,
        createShader: (String) -> ShaderModule,
        createPipelineLayout: (List<BindGroupLayout>) -> PipelineLayout,
        createRenderPipeline: (
            PipelineLayout,
            ShaderModule,
            ShaderModule,
            Int,
            List<VertexBufferLayout>,
            DepthStencilState?,
        ) -> RenderPipeline,
        createQuerySet: (Int, Int) -> QuerySet,
        resolveQuerySet: (QuerySet, Int, Int, Buffer) -> Unit,
        timestampPeriodNs: Float,
        encodeAndSubmit: ((com.jlj.kmp.wgpu.CommandEncoder) -> Unit) -> Unit,
        clearR: Float,
        clearG: Float,
        clearB: Float,
        clearA: Float,
    ) {
        val aspect = width.toFloat() / height.toFloat()
        val viewProj = camera.viewProjectionMatrix(aspect)
        if (sharedSampler == null) {
            sharedSampler = createSampler(SamplerDescriptor(FilterMode.LINEAR, FilterMode.LINEAR))
        }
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

        if (defaultBlack == null) {
            defaultBlack = uploadRgba(
                BLACK_1X1, 1, 1, TextureFormat.RGBA8_UNORM,
                createBuffer, createTexture, writeTexture, writeBuffer,
            )
        }

        ensureEnvCube(
            scene.environment,
            createTexture, createSampler, writeTexture,
        )

        // draw 前刷新蒙皮关节矩阵（按场景根 walk）
        for (root in scene.nodes) {
            updateSkinsUnderRoot(root, root)
        }

        val shadowCast = if (glSafeMode) null else resolveShadowCaster(scene)
        val spotCast = if (glSafeMode) null else resolveSpotShadowCaster(scene)
        val pointCast = if (glSafeMode) null else resolvePointShadowCaster(scene)
        val cascadeCount = scene.shadowSettings.cascadeCount.coerceIn(2, ShadowCascades.MAX_CASCADES)
        val mapSize = scene.shadowSettings.mapSize.coerceIn(256, 4096)
        val shadowOn = shadowCast != null
        val spotOn = spotCast != null
        val pointOn = pointCast != null
        // GL：仅 1×1 dummy 影图，避免 DEPTH32F array/cube compare 黑屏。
        ensureShadowResources(
            mapSize = if (glSafeMode || (!shadowOn && !spotOn && !pointOn)) 1 else mapSize,
            cascadeCount = if (glSafeMode) 2 else cascadeCount,
            spotOn = spotOn,
            pointOn = pointOn,
            modelLayout = pipe.layouts.model,
            createBuffer = createBuffer,
            createTexture = createTexture,
            createSampler = createSampler,
            createBindGroup = createBindGroup,
            createShader = createShader,
            createPipelineLayout = createPipelineLayout,
            createRenderPipeline = createRenderPipeline,
            createBindGroupLayout = createBindGroupLayout,
        )
        val cascadeMats = if (shadowCast != null) {
            ShadowCascades.directionalViewProjs(
                shadowCast.direction,
                camera.position,
                cascadeCount,
            )
        } else {
            Array(cascadeCount) { Mat4.identity() }
        }
        val spotVp = if (spotCast != null) {
            spotLightViewProj(spotCast)
        } else {
            Mat4.identity()
        }
        val pointNear = POINT_SHADOW_NEAR
        val pointFar = if (pointCast != null) {
            val r = pointCast.range
            if (r > pointNear) r else 50f
        } else {
            50f
        }
        val pointFaceVps = if (pointCast != null) {
            pointLightCubeViewProjs(pointCast.position, pointNear, pointFar)
        } else {
            Array(6) { Mat4.identity() }
        }
        val shadowBytes = packShadowUniform(
            enabled = shadowOn,
            cascadeCount = cascadeCount,
            pcfRadius = scene.shadowSettings.pcfRadius,
            lightVps = cascadeMats,
            maxRange = 24f,
            spotOn = spotOn,
            pointOn = pointOn,
            spotVp = spotVp,
            pointNear = pointNear,
            pointFar = pointFar,
        )
        if (shadowUbo == null || shadowUbo!!.size < SHADOW_UNIFORM_SIZE) {
            runCatching { shadowUbo?.destroy() }
            shadowUbo = createBuffer(SHADOW_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        }
        writeBuffer(shadowUbo!!, shadowBytes)

        // IBL / shadow 视图可能重建 → 每帧重建 frameBg（layout 稳定，代价可接受）
        if (frameBuf == null || frameBuf!!.size < FRAME_UNIFORM_SIZE) {
            runCatching { frameBuf?.destroy() }
            frameBuf = createBuffer(FRAME_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        }
        runCatching { frameBg?.destroy() }
        frameBg = createBindGroup(
            pipe.layouts.frame,
            listOf(
                BindGroupEntry.buffer(0, frameBuf!!, 0L, FRAME_UNIFORM_SIZE),
                BindGroupEntry.buffer(1, shadowUbo!!, 0L, SHADOW_UNIFORM_SIZE),
                BindGroupEntry.texture(2, shadowDepthArrayView!!),
                BindGroupEntry.sampler(3, shadowCompareSampler!!),
                BindGroupEntry.texture(4, envCubeView!!),
                BindGroupEntry.sampler(5, envCubeSampler!!),
                BindGroupEntry.texture(6, spotShadowView!!),
                BindGroupEntry.sampler(7, shadowCompareSampler!!),
                BindGroupEntry.texture(8, pointShadowCubeView!!),
                BindGroupEntry.sampler(9, shadowCompareSampler!!),
            ),
        )
        val packedFrame = packFrameUniform(
            viewProj, camera, scene,
            spotShadowLight = spotCast,
            pointShadowLight = pointCast,
        )
        writeBuffer(frameBuf!!, packedFrame)

        data class Draw(
            val meshGpu: MeshGpu,
            val modelBg: BindGroup,
            val materialBg: BindGroup,
            val indexCount: Int,
            val alphaMode: AlphaMode,
            val sortKey: Float,
            val skinned: Boolean,
        )

        val draws = ArrayList<Draw>()
        val defaultMat = PhysicallyBasedMaterial()
        var drawIndex = 0
        val cam = camera.position
        scene.forEachRenderable { node, world ->
            if (scene.frustumCulling && !FrustumCuller.isVisible(camera, world)) {
                return@forEachRenderable
            }
            val wx = world.m[12]
            val wy = world.m[13]
            val wz = world.m[14]
            val dx0 = wx - cam.x
            val dy0 = wy - cam.y
            val dz0 = wz - cam.z
            val dist = kotlin.math.sqrt(dx0 * dx0 + dy0 * dy0 + dz0 * dz0)
            val mesh = node.meshLod?.select(dist) ?: node.mesh ?: return@forEachRenderable
            val mat = node.material ?: defaultMat
            val meshGpu = meshCache.getOrPut(mesh) {
                uploadMesh(mesh, createBuffer, writeBuffer)
            }
            val skinned = mesh.skinned && node.skin != null
            val modelSlot = acquireModelSlot(
                drawIndex, skinned, pipe.layouts.model, createBuffer, createBindGroup, writeBuffer,
            )
            // glTF：蒙皮顶点经 jointMatrix（已含关节世界×IBM）已在世界系；
            // 再乘 mesh 节点 world 会双重变换 → 炸模/大黑三角（SittingBox H5）。
            val modelWorld = if (skinned) Mat4.identity() else world
            writeBuffer(modelSlot.buf, packModelUniform(modelWorld))
            if (skinned) {
                writeBuffer(modelSlot.jointBuf!!, packJointUniform(node.skin!!.jointMatrices))
            }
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
            val mrTex = resolveTexture(
                mat.metallicRoughnessTextureBytes, mat.metallicRoughnessTextureWidth, mat.metallicRoughnessTextureHeight,
                defaultWhite!!, TextureFormat.RGBA8_UNORM,
                createBuffer, createTexture, writeTexture, writeBuffer,
            )
            val aoTex = resolveTexture(
                mat.occlusionTextureBytes, mat.occlusionTextureWidth, mat.occlusionTextureHeight,
                defaultWhite!!, TextureFormat.RGBA8_UNORM,
                createBuffer, createTexture, writeTexture, writeBuffer,
            )
            val emiTex = resolveTexture(
                mat.emissiveTextureBytes, mat.emissiveTextureWidth, mat.emissiveTextureHeight,
                defaultBlack!!, TextureFormat.RGBA8_UNORM,
                createBuffer, createTexture, writeTexture, writeBuffer,
            )
            val materialSlot = acquireMaterialSlot(
                drawIndex, pipe.layouts.material, baseTex, nrmTex, mrTex, aoTex, emiTex,
                createBuffer, createBindGroup,
            )
            writeBuffer(materialSlot.buf, packMaterialUniform(mat))
            draws.add(
                Draw(
                    meshGpu, modelSlot.bg!!, materialSlot.bg!!, mesh.indexCount,
                    mat.alphaMode, dist * dist, mesh.skinned,
                ),
            )
            drawIndex++
        }

        // OPAQUE/MASK：默认近→远（early-Z）；GLES 深度常失效时改远→近，避免大地片后画盖住前景。
        // BLEND：始终远→近。
        draws.sortWith(
            compareBy<Draw> {
                when (it.alphaMode) {
                    AlphaMode.OPAQUE -> 0
                    AlphaMode.MASK -> 1
                    AlphaMode.BLEND -> 2
                }
            }.thenByDescending {
                when {
                    it.alphaMode == AlphaMode.BLEND -> it.sortKey
                    glSafeMode -> it.sortKey
                    else -> -it.sortKey
                }
            },
        )

        if (shadowOn && shadowPipeline != null) {
            for (ci in 0 until cascadeCount) {
                val buf = shadowLightVpBufs.getOrNull(ci) ?: continue
                writeBuffer(buf, floatsToLeBytes(cascadeMats[ci].m))
            }
        }
        if (spotOn && spotLightVpBuf != null) {
            writeBuffer(spotLightVpBuf!!, floatsToLeBytes(spotVp.m))
        }
        if (pointOn) {
            for (fi in 0 until 6) {
                val buf = pointFaceVpBufs.getOrNull(fi) ?: continue
                writeBuffer(buf, floatsToLeBytes(pointFaceVps[fi].m))
            }
        }

        ensureGpuQueryResources(createBuffer, createQuerySet)
        val qs = gpuQuerySet
        val resolveBuf = gpuResolveBuf
        val stagingBuf = gpuStagingBuf
        val shadowPipe = shadowPipeline

        fun encodeShadowPass(
            enc: com.jlj.kmp.wgpu.CommandEncoder,
            depthTarget: TextureView,
            lightBg: BindGroup,
        ) {
            if (shadowPipe == null || shadowDummyColorView == null) return
            val sp = enc.beginRenderPass(
                shadowDummyColorView!!,
                LoadOp.CLEAR,
                0f, 0f, 0f, 1f,
                depthStencilView = depthTarget,
                clearDepth = 1f,
            )
            var lastSkinned: Boolean? = null
            sp.setBindGroup(0, lightBg)
            for (d in draws) {
                if (d.alphaMode == AlphaMode.BLEND) continue
                if (lastSkinned != d.skinned) {
                    sp.setPipeline(
                        if (d.skinned) shadowPipe.skinnedPipeline else shadowPipe.pipeline,
                    )
                    lastSkinned = d.skinned
                }
                sp.setBindGroup(1, d.modelBg)
                sp.setVertexBuffer(0, d.meshGpu.vb)
                sp.setIndexBuffer(d.meshGpu.ib, IndexFormat.UINT32)
                sp.drawIndexed(d.indexCount)
            }
            sp.end()
        }

        encodeAndSubmit { enc ->
            if (qs != null) {
                runCatching { enc.writeTimestamp(qs, 0) }
            }
            if (shadowPipe != null && shadowDummyColorView != null) {
                if (shadowOn) {
                    for (ci in 0 until cascadeCount) {
                        val layerView = shadowLayerViews.getOrNull(ci) ?: continue
                        val lightBg = shadowLightVpBgs.getOrNull(ci) ?: continue
                        encodeShadowPass(enc, layerView, lightBg)
                    }
                }
                if (spotOn && spotShadowView != null && spotLightVpBg != null) {
                    encodeShadowPass(enc, spotShadowView!!, spotLightVpBg!!)
                }
                if (pointOn) {
                    for (fi in 0 until 6) {
                        val faceView = pointShadowFaceViews.getOrNull(fi) ?: continue
                        val lightBg = pointFaceVpBgs.getOrNull(fi) ?: continue
                        encodeShadowPass(enc, faceView, lightBg)
                    }
                }
            }

            val pass = enc.beginRenderPass(
                colorView,
                LoadOp.CLEAR,
                clearR, clearG, clearB, clearA,
                depthStencilView = depthView,
                clearDepth = 1f,
            )
            pass.setBindGroup(0, frameBg!!)
            var lastSkinned: Boolean? = null
            for (d in draws) {
                if (lastSkinned != d.skinned) {
                    pass.setPipeline(if (d.skinned) pipe.skinnedPipeline else pipe.pipeline)
                    lastSkinned = d.skinned
                }
                pass.setBindGroup(1, d.modelBg)
                pass.setBindGroup(2, d.materialBg)
                pass.setVertexBuffer(0, d.meshGpu.vb)
                pass.setIndexBuffer(d.meshGpu.ib, IndexFormat.UINT32)
                pass.drawIndexed(d.indexCount)
            }
            pass.end()
            if (qs != null) {
                runCatching { enc.writeTimestamp(qs, 1) }
            }
        }

        lastGpuMs = if (qs != null && resolveBuf != null && stagingBuf != null) {
            readGpuMsAfterSubmit(
                qs, resolveBuf, stagingBuf,
                resolveQuerySet, timestampPeriodNs, encodeAndSubmit,
            )
        } else {
            Float.NaN
        }

        var tris = 0
        for (d in draws) tris += d.indexCount / 3
        lastDrawCalls = draws.size
        lastTriangleApprox = tris
    }

    private fun ensureSharedIdentityJointBuf(
        createBuffer: (Long, Int) -> Buffer,
        writeBuffer: (Buffer, ByteArray) -> Unit,
    ): Buffer {
        val existing = sharedIdentityJointBuf
        if (existing != null) return existing
        val buf = createBuffer(JOINT_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        writeBuffer(buf, IDENTITY_JOINT_BYTES)
        sharedIdentityJointBuf = buf
        return buf
    }

    private fun acquireModelSlot(
        index: Int,
        skinned: Boolean,
        layout: BindGroupLayout,
        createBuffer: (Long, Int) -> Buffer,
        createBindGroup: (BindGroupLayout, List<BindGroupEntry>) -> BindGroup,
        writeBuffer: (Buffer, ByteArray) -> Unit,
    ): UniformSlot {
        val identityJoints = if (!skinned) {
            ensureSharedIdentityJointBuf(createBuffer, writeBuffer)
        } else {
            null
        }
        if (index < modelUniformPool.size) {
            val slot = modelUniformPool[index]
            val wantShared = !skinned
            val usingShared = slot.jointBuf != null && slot.jointBuf === sharedIdentityJointBuf
            if (wantShared && (!usingShared || slot.bg == null)) {
                runCatching { slot.bg?.destroy() }
                if (slot.jointBuf != null && slot.jointBuf !== sharedIdentityJointBuf) {
                    runCatching { slot.jointBuf?.destroy() }
                }
                slot.jointBuf = identityJoints
                slot.bg = createBindGroup(
                    layout,
                    listOf(
                        BindGroupEntry.buffer(0, slot.buf, 0L, MODEL_UNIFORM_SIZE),
                        BindGroupEntry.buffer(1, identityJoints!!, 0L, JOINT_UNIFORM_SIZE),
                    ),
                )
            } else if (skinned) {
                if (slot.jointBuf == null || slot.jointBuf === sharedIdentityJointBuf) {
                    slot.jointBuf = createBuffer(
                        JOINT_UNIFORM_SIZE,
                        BufferUsage.UNIFORM or BufferUsage.COPY_DST,
                    )
                    runCatching { slot.bg?.destroy() }
                    slot.bg = null
                }
                if (slot.bg == null) {
                    slot.bg = createBindGroup(
                        layout,
                        listOf(
                            BindGroupEntry.buffer(0, slot.buf, 0L, MODEL_UNIFORM_SIZE),
                            BindGroupEntry.buffer(1, slot.jointBuf!!, 0L, JOINT_UNIFORM_SIZE),
                        ),
                    )
                }
            }
            return slot
        }
        val buf = createBuffer(MODEL_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        val jointBuf = if (skinned) {
            createBuffer(JOINT_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        } else {
            identityJoints!!
        }
        val bg = createBindGroup(
            layout,
            listOf(
                BindGroupEntry.buffer(0, buf, 0L, MODEL_UNIFORM_SIZE),
                BindGroupEntry.buffer(1, jointBuf, 0L, JOINT_UNIFORM_SIZE),
            ),
        )
        return UniformSlot(buf, bg, jointBuf = jointBuf).also { modelUniformPool.add(it) }
    }

    private fun acquireMaterialSlot(
        index: Int,
        layout: BindGroupLayout,
        baseTex: TexGpu,
        nrmTex: TexGpu,
        mrTex: TexGpu,
        aoTex: TexGpu,
        emiTex: TexGpu,
        createBuffer: (Long, Int) -> Buffer,
        createBindGroup: (BindGroupLayout, List<BindGroupEntry>) -> BindGroup,
    ): UniformSlot {
        val slot = if (index < materialUniformPool.size) {
            materialUniformPool[index]
        } else {
            val buf = createBuffer(MATERIAL_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
            UniformSlot(buf, null).also { materialUniformPool.add(it) }
        }
        val dirty = slot.baseTex !== baseTex || slot.nrmTex !== nrmTex ||
            slot.mrTex !== mrTex || slot.aoTex !== aoTex || slot.emiTex !== emiTex ||
            slot.bg == null
        if (dirty) {
            runCatching { slot.bg?.destroy() }
            slot.bg = createBindGroup(
                layout,
                listOf(
                    BindGroupEntry.buffer(0, slot.buf, 0L, MATERIAL_UNIFORM_SIZE),
                    BindGroupEntry.texture(1, baseTex.view),
                    BindGroupEntry.sampler(2, sharedSampler!!),
                    BindGroupEntry.texture(3, nrmTex.view),
                    BindGroupEntry.sampler(4, sharedSampler!!),
                    BindGroupEntry.texture(5, mrTex.view),
                    BindGroupEntry.sampler(6, sharedSampler!!),
                    BindGroupEntry.texture(7, aoTex.view),
                    BindGroupEntry.sampler(8, sharedSampler!!),
                    BindGroupEntry.texture(9, emiTex.view),
                    BindGroupEntry.sampler(10, sharedSampler!!),
                ),
            )
            slot.baseTex = baseTex
            slot.nrmTex = nrmTex
            slot.mrTex = mrTex
            slot.aoTex = aoTex
            slot.emiTex = emiTex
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
        createTexture: (TextureDescriptor) -> Texture,
        writeTexture: (Texture, ByteArray, Int, Int, Int, Int) -> Unit,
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

    private fun ensureShadowResources(
        mapSize: Int,
        cascadeCount: Int,
        spotOn: Boolean,
        pointOn: Boolean,
        modelLayout: BindGroupLayout,
        createBuffer: (Long, Int) -> Buffer,
        createTexture: (TextureDescriptor) -> Texture,
        createSampler: (SamplerDescriptor) -> Sampler,
        createBindGroup: (BindGroupLayout, List<BindGroupEntry>) -> BindGroup,
        createShader: (String) -> ShaderModule,
        createPipelineLayout: (List<BindGroupLayout>) -> PipelineLayout,
        createRenderPipeline: (
            PipelineLayout,
            ShaderModule,
            ShaderModule,
            Int,
            List<VertexBufferLayout>,
            DepthStencilState?,
        ) -> RenderPipeline,
        createBindGroupLayout: (List<BindGroupLayoutEntry>) -> BindGroupLayout,
    ) {
        val needRebuild = shadowDepthTex == null ||
            shadowMapSize != mapSize ||
            shadowCascadeCount != cascadeCount ||
            shadowPipeline == null ||
            spotShadowActive != spotOn ||
            pointShadowActive != pointOn ||
            spotShadowView == null ||
            pointShadowCubeView == null
        if (!needRebuild) return
        destroyShadowResources()
        shadowMapSize = mapSize
        shadowCascadeCount = cascadeCount
        spotShadowActive = spotOn
        pointShadowActive = pointOn

        shadowDepthTex = createTexture(
            TextureDescriptor(
                width = mapSize,
                height = mapSize,
                // DEPTH24_PLUS：GLES 比 DEPTH32_FLOAT 更稳（Mali 等）。
                format = TextureFormat.DEPTH24_PLUS,
                usage = TextureUsage.RENDER_ATTACHMENT or TextureUsage.TEXTURE_BINDING,
                depthOrArrayLayers = cascadeCount,
                viewDimension = TextureViewDimension.D2_ARRAY,
            ),
        )
        shadowDepthArrayView = shadowDepthTex!!.createView(
            TextureViewDescriptor(
                dimension = TextureViewDimension.D2_ARRAY,
                arrayLayerCount = cascadeCount,
            ),
        )
        shadowLayerViews = Array(cascadeCount) { i ->
            shadowDepthTex!!.createView(
                TextureViewDescriptor(
                    dimension = TextureViewDimension.D2,
                    baseArrayLayer = i,
                    arrayLayerCount = 1,
                ),
            )
        }
        shadowDummyColor = createTexture(
            TextureDescriptor(
                width = mapSize,
                height = mapSize,
                format = TextureFormat.RGBA8_UNORM,
                usage = TextureUsage.RENDER_ATTACHMENT,
            ),
        )
        shadowDummyColorView = shadowDummyColor!!.createView()
        shadowCompareSampler = createSampler(
            SamplerDescriptor(
                magFilter = FilterMode.LINEAR,
                minFilter = FilterMode.LINEAR,
                compare = CompareFunction.LESS_EQUAL,
            ),
        )
        shadowUbo = createBuffer(SHADOW_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)

        val lightLayout = createBindGroupLayout(
            listOf(
                BindGroupLayoutEntry(
                    0,
                    ShaderStage.VERTEX,
                    BindGroupLayoutResource.Buffer(
                        BufferBindingType.UNIFORM,
                        minBindingSize = SHADOW_LIGHT_VP_SIZE,
                    ),
                ),
            ),
        )
        val vs = createShader(PbrShaders.SHADOW_VERTEX_WGSL)
        val skinnedVs = createShader(PbrShaders.SHADOW_VERTEX_SKINNED_WGSL)
        val fs = createShader(PbrShaders.SHADOW_FRAGMENT_WGSL)
        // group(1) 必须与主路径 model BindGroup 同 layout（含 joints）
        val pl = createPipelineLayout(listOf(lightLayout, modelLayout))
        val depthState = DepthStencilState(TextureFormat.DEPTH24_PLUS, CompareFunction.LESS, true)
        val pipeline = createRenderPipeline(
            pl, vs, fs, TextureFormat.RGBA8_UNORM, VERTEX_LAYOUTS, depthState,
        )
        val skinnedPipeline = createRenderPipeline(
            pl, skinnedVs, fs, TextureFormat.RGBA8_UNORM, VERTEX_LAYOUTS_SKINNED, depthState,
        )
        shadowPipeline = ShadowPipelineBundle(vs, skinnedVs, fs, lightLayout, pl, pipeline, skinnedPipeline)

        shadowLightVpBufs = Array(cascadeCount) {
            createBuffer(SHADOW_LIGHT_VP_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        }
        shadowLightVpBgs = Array(cascadeCount) { i ->
            createBindGroup(
                lightLayout,
                listOf(BindGroupEntry.buffer(0, shadowLightVpBufs[i]!!, 0L, SHADOW_LIGHT_VP_SIZE)),
            )
        }

        // 聚光：开启用 mapSize；关闭用 1×1 dummy（bind group 始终合法）
        val spotSize = if (spotOn) mapSize else 1
        spotShadowTex = createTexture(
            TextureDescriptor(
                width = spotSize,
                height = spotSize,
                format = TextureFormat.DEPTH24_PLUS,
                usage = TextureUsage.RENDER_ATTACHMENT or TextureUsage.TEXTURE_BINDING,
            ),
        )
        spotShadowView = spotShadowTex!!.createView(
            TextureViewDescriptor(dimension = TextureViewDimension.D2),
        )
        spotLightVpBuf = createBuffer(SHADOW_LIGHT_VP_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        spotLightVpBg = createBindGroup(
            lightLayout,
            listOf(BindGroupEntry.buffer(0, spotLightVpBuf!!, 0L, SHADOW_LIGHT_VP_SIZE)),
        )

        // 点光 cube：开启用 mapSize×6；关闭用 1×1×6 dummy
        val pointSize = if (pointOn) mapSize else 1
        pointShadowTex = createTexture(
            TextureDescriptor(
                width = pointSize,
                height = pointSize,
                format = TextureFormat.DEPTH24_PLUS,
                usage = TextureUsage.RENDER_ATTACHMENT or TextureUsage.TEXTURE_BINDING,
                depthOrArrayLayers = 6,
                viewDimension = TextureViewDimension.CUBE,
            ),
        )
        pointShadowCubeView = pointShadowTex!!.createView(
            TextureViewDescriptor(
                dimension = TextureViewDimension.CUBE,
                arrayLayerCount = 6,
            ),
        )
        pointShadowFaceViews = Array(6) { i ->
            pointShadowTex!!.createView(
                TextureViewDescriptor(
                    dimension = TextureViewDimension.D2,
                    baseArrayLayer = i,
                    arrayLayerCount = 1,
                ),
            )
        }
        pointFaceVpBufs = Array(6) {
            createBuffer(SHADOW_LIGHT_VP_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        }
        pointFaceVpBgs = Array(6) { i ->
            createBindGroup(
                lightLayout,
                listOf(BindGroupEntry.buffer(0, pointFaceVpBufs[i]!!, 0L, SHADOW_LIGHT_VP_SIZE)),
            )
        }
    }

    private fun resolveShadowCaster(scene: Scene): DirectionalLight? {
        val ss = scene.shadowSettings
        if (!ss.enabled || !ss.directionalEnabled) return null
        return scene.directionalLights.firstOrNull { it.castShadows }
    }

    private fun resolveSpotShadowCaster(scene: Scene): SpotLight? {
        val ss = scene.shadowSettings
        if (!ss.enabled || !ss.spotEnabled) return null
        return scene.spotLights.firstOrNull { it.castShadows }
    }

    private fun resolvePointShadowCaster(scene: Scene): PointLight? {
        val ss = scene.shadowSettings
        if (!ss.enabled || !ss.pointEnabled) return null
        return scene.pointLights.firstOrNull { it.castShadows }
    }

    private fun updateSkinsUnderRoot(node: Node, root: Node) {
        node.skin?.updateJointMatrices(root)
        for (c in node.children) {
            updateSkinsUnderRoot(c, root)
        }
    }

    private fun ensureEnvCube(
        env: Environment,
        createTexture: (TextureDescriptor) -> Texture,
        createSampler: (SamplerDescriptor) -> Sampler,
        writeTexture: (Texture, ByteArray, Int, Int, Int, Int) -> Unit,
    ) {
        val faces = env.specularCubeFacesRgba
        val provided = faces != null && faces.size >= 6 && env.specularSize > 0
        val size = if (provided) env.specularSize else ENV_CUBE_SIZE
        val useFaces = if (provided) {
            faces!!
        } else {
            if (proceduralEnvFaces == null || proceduralEnvSize != size) {
                proceduralEnvFaces = proceduralStudioCubeFaces(size)
                proceduralEnvSize = size
            }
            proceduralEnvFaces!!
        }
        if (envCubeTex != null &&
            envCubeSize == size &&
            envCubeFacesKey === useFaces
        ) {
            return
        }
        destroyEnvCubeResources()
        // 重建后须刷新 frameBg
        runCatching { frameBg?.destroy() }
        frameBg = null
        envCubeTex = createTexture(
            TextureDescriptor(
                width = size,
                height = size,
                format = TextureFormat.RGBA8_UNORM,
                usage = TextureUsage.TEXTURE_BINDING or TextureUsage.COPY_DST,
                depthOrArrayLayers = 6,
                viewDimension = TextureViewDimension.CUBE,
            ),
        )
        val bpr = textureCopyBytesPerRow(size)
        for (face in 0 until 6) {
            val src = useFaces[face]
            val packed = if (src.size >= bpr * size && bpr == size * 4) {
                src
            } else {
                val out = ByteArray(bpr * size)
                val row = size * 4
                for (y in 0 until size) {
                    val s = y * row
                    val d = y * bpr
                    val end = (s + row).coerceAtMost(src.size)
                    if (s < src.size) {
                        src.copyInto(out, d, s, end)
                    }
                }
                out
            }
            // 整面一次写（ENV_CUBE_SIZE 很小）；originZ = face
            writeTexture(envCubeTex!!, packed, size, size, 0, face)
        }
        envCubeView = envCubeTex!!.createView(
            TextureViewDescriptor(
                dimension = TextureViewDimension.CUBE,
                arrayLayerCount = 6,
            ),
        )
        envCubeSampler = createSampler(
            SamplerDescriptor(FilterMode.LINEAR, FilterMode.LINEAR, FilterMode.LINEAR),
        )
        envCubeFacesKey = useFaces
        envCubeSize = size
    }

    private fun uploadRgba(
        pixelsIn: ByteArray,
        widthIn: Int,
        heightIn: Int,
        format: Int,
        createBuffer: (Long, Int) -> Buffer,
        createTexture: (TextureDescriptor) -> Texture,
        writeTexture: (Texture, ByteArray, Int, Int, Int, Int) -> Unit,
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
        val tex = createTexture(
            TextureDescriptor(w, h, format, TextureUsage.TEXTURE_BINDING or TextureUsage.COPY_DST),
        )
        val maxChunkBytes = 4 * 1024 * 1024
        val maxRows = (maxChunkBytes / bpr).coerceAtLeast(1)
        var y = 0
        while (y < h) {
            val rows = (h - y).coerceAtMost(maxRows)
            val start = y * bpr
            val end = (y + rows) * bpr
            val chunk = packed.copyOfRange(start, end)
            writeTexture(tex, chunk, w, rows, y, 0)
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
        /** 无业务 cube 时的 procedural IBL 边长。 */
        const val ENV_CUBE_SIZE: Int = 16
        const val POINT_SHADOW_NEAR: Float = 0.05f
        val FRAME_UNIFORM_SIZE: Long = (16 + 4 + 4 + PbrShaders.MAX_LIGHTS * 3 * 4) * 4L
        /**
         * Shadow UBO：meta(4) + light_vp[MAX_CASCADES×16] + splits(4) +
         * flags(4) + spot_vp(16) + point_near_far(4)。
         */
        val SHADOW_UNIFORM_SIZE: Long =
            (4 + ShadowCascades.MAX_CASCADES * 16 + 4 + 4 + 16 + 4) * 4L
        const val SHADOW_LIGHT_VP_SIZE: Long = 64L
        const val POST_UNIFORM_SIZE: Long = 16L
        const val MODEL_UNIFORM_SIZE: Long = 128L
        /** Joints UBO：MAX_JOINTS × mat4。 */
        val JOINT_UNIFORM_SIZE: Long = Skin.MAX_JOINTS * 16 * 4L
        /** base rgba + MR 标志 + alpha/emissive（16 个 float）。 */
        const val MATERIAL_UNIFORM_SIZE: Long = 64L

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

        /** 蒙皮：12 float 几何 + joints4 + weights4；stride=80。 */
        private val VERTEX_LAYOUTS_SKINNED = listOf(
            VertexBufferLayout(
                arrayStride = Mesh.FLOATS_PER_SKINNED_VERTEX * 4L,
                attributes = listOf(
                    VertexAttribute(0, VertexFormat.FLOAT32X3, 0),
                    VertexAttribute(1, VertexFormat.FLOAT32X3, 12),
                    VertexAttribute(2, VertexFormat.FLOAT32X2, 24),
                    VertexAttribute(3, VertexFormat.FLOAT32X4, 32),
                    VertexAttribute(4, VertexFormat.FLOAT32X4, 48),
                    VertexAttribute(5, VertexFormat.FLOAT32X4, 64),
                ),
            ),
        )

        private val WHITE_1X1 = byteArrayOf(
            0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(),
        )
        private val FLAT_NORMAL_1X1 = byteArrayOf(
            0x80.toByte(), 0x80.toByte(), 0xff.toByte(), 0xff.toByte(),
        )
        private val BLACK_1X1 = byteArrayOf(0, 0, 0, 0xff.toByte())

        /** 非蒙皮 draw 上传的单位关节矩阵（缓存一次）。 */
        private val IDENTITY_JOINT_BYTES: ByteArray = run {
            val f = FloatArray(Skin.MAX_JOINTS * 16)
            for (j in 0 until Skin.MAX_JOINTS) {
                val o = j * 16
                f[o] = 1f
                f[o + 5] = 1f
                f[o + 10] = 1f
                f[o + 15] = 1f
            }
            floatsToLeBytes(f)
        }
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
    var jointBuf: Buffer? = null,
    var baseTex: TexGpu? = null,
    var nrmTex: TexGpu? = null,
    var mrTex: TexGpu? = null,
    var aoTex: TexGpu? = null,
    var emiTex: TexGpu? = null,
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
    val glSafe: Boolean,
    val vs: ShaderModule,
    val skinnedVs: ShaderModule,
    val fs: ShaderModule,
    val layouts: Layouts,
    val pipelineLayout: PipelineLayout,
    val pipeline: RenderPipeline,
    val skinnedPipeline: RenderPipeline,
) {
    fun destroy() {
        runCatching { skinnedPipeline.destroy() }
        runCatching { pipeline.destroy() }
        runCatching { pipelineLayout.destroy() }
        layouts.destroy()
        runCatching { fs.destroy() }
        runCatching { skinnedVs.destroy() }
        runCatching { vs.destroy() }
    }
}

private class ShadowPipelineBundle(
    val vs: ShaderModule,
    val skinnedVs: ShaderModule,
    val fs: ShaderModule,
    val lightLayout: BindGroupLayout,
    val pipelineLayout: PipelineLayout,
    val pipeline: RenderPipeline,
    val skinnedPipeline: RenderPipeline,
) {
    fun destroy() {
        runCatching { skinnedPipeline.destroy() }
        runCatching { pipeline.destroy() }
        runCatching { pipelineLayout.destroy() }
        runCatching { lightLayout.destroy() }
        runCatching { fs.destroy() }
        runCatching { skinnedVs.destroy() }
        runCatching { vs.destroy() }
    }
}

private class PostPipelineBundle(
    val colorFormat: Int,
    val vs: ShaderModule,
    val fs: ShaderModule,
    val layout: BindGroupLayout,
    val pipelineLayout: PipelineLayout,
    val pipeline: RenderPipeline,
) {
    fun destroy() {
        runCatching { pipeline.destroy() }
        runCatching { pipelineLayout.destroy() }
        runCatching { layout.destroy() }
        runCatching { fs.destroy() }
        runCatching { vs.destroy() }
    }
}

private fun packShadowUniform(
    enabled: Boolean,
    cascadeCount: Int,
    pcfRadius: Float,
    lightVps: Array<Mat4>,
    maxRange: Float,
    spotOn: Boolean = false,
    pointOn: Boolean = false,
    spotVp: Mat4 = Mat4.identity(),
    pointNear: Float = 0.05f,
    pointFar: Float = 50f,
): ByteArray {
    val n = cascadeCount.coerceIn(2, ShadowCascades.MAX_CASCADES)
    // meta(4) + light_vp + splits(4) + flags(4) + spot_vp(16) + point_near_far(4)
    val floats = 4 + ShadowCascades.MAX_CASCADES * 16 + 4 + 4 + 16 + 4
    val f = FloatArray(floats)
    f[0] = n.toFloat()
    f[1] = pcfRadius
    f[2] = 0.0025f
    f[3] = if (enabled) 1f else 0f
    for (i in 0 until ShadowCascades.MAX_CASCADES) {
        val m = if (i < lightVps.size) lightVps[i].m else Mat4.identity().m
        val o = 4 + i * 16
        for (k in 0 until 16) f[o + k] = m[k]
    }
    val splitBase = 4 + ShadowCascades.MAX_CASCADES * 16
    for (i in 0 until 4) {
        val t = ((i + 1).toFloat() / n.toFloat())
        f[splitBase + i] = maxRange * t
    }
    val flagsBase = splitBase + 4
    f[flagsBase] = if (spotOn) 1f else 0f
    f[flagsBase + 1] = if (pointOn) 1f else 0f
    f[flagsBase + 2] = 0f
    f[flagsBase + 3] = 0f
    val spotBase = flagsBase + 4
    for (k in 0 until 16) f[spotBase + k] = spotVp.m[k]
    val pointBase = spotBase + 16
    f[pointBase] = pointNear
    f[pointBase + 1] = pointFar
    f[pointBase + 2] = 0f
    f[pointBase + 3] = 0f
    return floatsToLeBytes(f)
}

private fun packFrameUniform(
    viewProj: Mat4,
    camera: PerspectiveCamera,
    scene: Scene,
    spotShadowLight: SpotLight? = null,
    pointShadowLight: PointLight? = null,
): ByteArray {
    val max = scene.maxLights.coerceIn(1, PbrShaders.MAX_LIGHTS)
    val floats = 16 + 4 + 4 + PbrShaders.MAX_LIGHTS * 3 * 4
    val f = FloatArray(floats)
    val cameraPos = camera.position
    val envI = scene.environment.intensity
    // EV → 线性曝光因子（与后处理 tone map 共用约定）
    val exposure = 2.0.pow((-camera.exposureEv).toDouble()).toFloat()
    for (i in 0 until 16) f[i] = viewProj.m[i]
    f[16] = cameraPos.x; f[17] = cameraPos.y; f[18] = cameraPos.z
    f[19] = scene.ambient * exposure
    val irr = scene.environment.irradianceRgb
    if (irr != null && irr.size >= 3) {
        f[20] = irr[0] * envI * exposure
        f[21] = irr[1] * envI * exposure
        f[22] = irr[2] * envI * exposure
    } else {
        f[20] = scene.environment.color.x * envI * exposure
        f[21] = scene.environment.color.y * envI * exposure
        f[22] = scene.environment.color.z * envI * exposure
    }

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
        // c.y：点光影 caster 标志（与 FS `c.y > 0.5` 对齐）
        f[o + 9] = if (l === pointShadowLight) 1f else 0f
        f[o + 10] = 0f
        f[o + 11] = 0f
        slot++
    }
    fun writeSpot(l: SpotLight) {
        if (slot >= max) return
        val o = base + slot * 12
        val d = l.direction.normalized()
        // kind 2=聚光；3=带影聚光（FS `kind > 2.5`）
        f[o] = l.position.x; f[o + 1] = l.position.y; f[o + 2] = l.position.z
        f[o + 3] = if (l === spotShadowLight) 3f else 2f
        f[o + 4] = l.color.x; f[o + 5] = l.color.y; f[o + 6] = l.color.z; f[o + 7] = l.intensity
        f[o + 8] = d.x; f[o + 9] = d.y; f[o + 10] = d.z
        f[o + 11] = if (l.range > 0f) l.range else 1e6f
        slot++
    }
    val total = scene.directionalLights.size + scene.pointLights.size + scene.spotLights.size
    for (l in scene.directionalLights) writeDir(l)
    for (l in scene.pointLights) writePoint(l)
    for (l in scene.spotLights) writeSpot(l)
    if (slot == 0) writeDir(DirectionalLight())
    scene.truncatedLights = (total - slot).coerceAtLeast(0)
    f[23] = slot.toFloat()
    return floatsToLeBytes(f)
}

private fun packJointUniform(jointMatrices: FloatArray): ByteArray {
    val f = FloatArray(Skin.MAX_JOINTS * 16)
    val n = (jointMatrices.size / 16).coerceAtMost(Skin.MAX_JOINTS)
    for (j in 0 until n) {
        val src = j * 16
        val dst = j * 16
        for (k in 0 until 16) {
            f[dst + k] = jointMatrices[src + k]
        }
    }
    for (j in n until Skin.MAX_JOINTS) {
        val o = j * 16
        f[o] = 1f
        f[o + 5] = 1f
        f[o + 10] = 1f
        f[o + 15] = 1f
    }
    return floatsToLeBytes(f)
}

/** studio 程序化 IBL cube（+X/-X/+Y/-Y/+Z/-Z），冷天空 + 暖地板。 */
private fun proceduralStudioCubeFaces(size: Int): Array<ByteArray> {
    val s = size.coerceIn(1, 64)
    fun face(skyR: Int, skyG: Int, skyB: Int, floorR: Int, floorG: Int, floorB: Int, axis: Int): ByteArray {
        val out = ByteArray(s * s * 4)
        for (y in 0 until s) {
            val v = y.toFloat() / (s - 1).coerceAtLeast(1).toFloat()
            for (x in 0 until s) {
                val u = x.toFloat() / (s - 1).coerceAtLeast(1).toFloat()
                // axis: 0=+X 1=-X 2=+Y 3=-Y 4=+Z 5=-Z — 按朝向混合天空/地板
                val t = when (axis) {
                    2 -> 0f // +Y 全天空
                    3 -> 1f // -Y 全地板
                    else -> v
                }
                val r = (skyR + ((floorR - skyR) * t)).toInt().coerceIn(0, 255)
                val g = (skyG + ((floorG - skyG) * t)).toInt().coerceIn(0, 255)
                val b = (skyB + ((floorB - skyB) * t)).toInt().coerceIn(0, 255)
                // 轻微水平变化，避免纯色
                val side = ((u - 0.5f) * 12f).toInt()
                val i = (y * s + x) * 4
                out[i] = (r + side).coerceIn(0, 255).toByte()
                out[i + 1] = (g + side / 2).coerceIn(0, 255).toByte()
                out[i + 2] = (b - side / 3).coerceIn(0, 255).toByte()
                out[i + 3] = 0xff.toByte()
            }
        }
        return out
    }
    val skyR = 180; val skyG = 190; val skyB = 210
    val floorR = 90; val floorG = 70; val floorB = 55
    return Array(6) { axis ->
        face(skyR, skyG, skyB, floorR, floorG, floorB, axis)
    }
}

private fun spotLightViewProj(spot: SpotLight): Mat4 {
    val dir = spot.direction.normalized()
    val up = if (abs(dir.y) > 0.99f) Vec3(0f, 0f, 1f) else Vec3.UP
    val eye = spot.position
    val target = eye + dir
    val view = Mat4.lookAt(eye, target, up)
    val near = 0.05f
    val far = if (spot.range > near) spot.range else 50f
    val fovy = (spot.outerConeRadians * 2f).coerceIn(0.05f, (PI - 0.05).toFloat())
    val proj = Mat4.perspective(fovy, 1f, near, far)
    return proj.multiply(view)
}

/** 点光 cube 六面 VP（+X/-X/+Y/-Y/+Z/-Z）。 */
private fun pointLightCubeViewProjs(pos: Vec3, near: Float, far: Float): Array<Mat4> {
    val dirs = arrayOf(
        Vec3(1f, 0f, 0f) to Vec3(0f, -1f, 0f),
        Vec3(-1f, 0f, 0f) to Vec3(0f, -1f, 0f),
        Vec3(0f, 1f, 0f) to Vec3(0f, 0f, 1f),
        Vec3(0f, -1f, 0f) to Vec3(0f, 0f, -1f),
        Vec3(0f, 0f, 1f) to Vec3(0f, -1f, 0f),
        Vec3(0f, 0f, -1f) to Vec3(0f, -1f, 0f),
    )
    val n = near.coerceAtLeast(0.01f)
    val f = far.coerceAtLeast(n + 0.01f)
    val proj = Mat4.perspective((PI / 2.0).toFloat(), 1f, n, f)
    return Array(6) { i ->
        val (dir, up) = dirs[i]
        val view = Mat4.lookAt(pos, pos + dir, up)
        proj.multiply(view)
    }
}

private fun packModelUniform(world: Mat4): ByteArray {
    val f = FloatArray(32)
    for (i in 0 until 16) f[i] = world.m[i]
    val n = world.normalMatrix()
    for (i in 0 until 16) f[16 + i] = n.m[i]
    return floatsToLeBytes(f)
}

private fun packMaterialUniform(mat: PhysicallyBasedMaterial): ByteArray {
    fun hasTex(bytes: ByteArray?, w: Int, h: Int): Boolean =
        bytes != null && w > 0 && h > 0
    val f = FloatArray(16)
    f[0] = mat.baseColorFactor[0]
    f[1] = mat.baseColorFactor[1]
    f[2] = mat.baseColorFactor[2]
    f[3] = mat.baseColorFactor[3]
    f[4] = mat.metallic
    f[5] = mat.roughness
    f[6] = if (hasTex(mat.normalTextureBytes, mat.normalTextureWidth, mat.normalTextureHeight)) 1f else 0f
    f[7] = if (mat.doubleSided) 1f else 0f
    f[8] = if (hasTex(mat.metallicRoughnessTextureBytes, mat.metallicRoughnessTextureWidth, mat.metallicRoughnessTextureHeight)) 1f else 0f
    f[9] = if (hasTex(mat.occlusionTextureBytes, mat.occlusionTextureWidth, mat.occlusionTextureHeight)) 1f else 0f
    f[10] = if (hasTex(mat.emissiveTextureBytes, mat.emissiveTextureWidth, mat.emissiveTextureHeight)) 1f else 0f
    f[11] = when (mat.alphaMode) {
        AlphaMode.OPAQUE -> 0f
        AlphaMode.MASK -> 1f
        AlphaMode.BLEND -> 2f
    }
    f[12] = mat.alphaCutoff
    f[13] = mat.emissiveFactor[0]
    f[14] = mat.emissiveFactor[1]
    f[15] = mat.emissiveFactor[2]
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
