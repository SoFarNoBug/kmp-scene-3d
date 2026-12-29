package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.BindGroupEntry
import com.jlj.kmp.wgpu.BindGroupLayoutEntry
import com.jlj.kmp.wgpu.BindGroupLayoutResource
import com.jlj.kmp.wgpu.BufferBindingType
import com.jlj.kmp.wgpu.BufferUsage
import com.jlj.kmp.wgpu.CompareFunction
import com.jlj.kmp.wgpu.DepthStencilState
import com.jlj.kmp.wgpu.Device
import com.jlj.kmp.wgpu.IndexFormat
import com.jlj.kmp.wgpu.LoadOp
import com.jlj.kmp.wgpu.ShaderStage
import com.jlj.kmp.wgpu.TextureFormat
import com.jlj.kmp.wgpu.TextureView
import com.jlj.kmp.wgpu.VertexAttribute
import com.jlj.kmp.wgpu.VertexBufferLayout
import com.jlj.kmp.wgpu.VertexFormat
import com.jlj.kmp.wgpu.TextureDescriptor
import com.jlj.kmp.wgpu.TextureUsage
import com.jlj.kmp.wgpu.createBindGroup
import com.jlj.kmp.wgpu.createBindGroupLayout
import com.jlj.kmp.wgpu.createBuffer
import com.jlj.kmp.wgpu.createCommandEncoder
import com.jlj.kmp.wgpu.createPipelineLayout
import com.jlj.kmp.wgpu.createRenderPipeline
import com.jlj.kmp.wgpu.createShaderModule
import com.jlj.kmp.wgpu.createTexture
import com.jlj.kmp.wgpu.surface.GpuSurface
import com.jlj.kmp.wgpu.surface.createCommandEncoder
import com.jlj.kmp.wgpu.surface.queue
import com.jlj.kmp.wgpu.writeBuffer

/**
 * Submits Scene + Camera via kmp-wgpu fine API (no ModelPass / FullscreenPass).
 *
 * Public Present: [renderToSurface] with [EngineSurface].
 * Offscreen Device path is [renderInternal] (module-internal).
 */
class Renderer(
    var colorFormat: Int = TextureFormat.RGBA8_UNORM,
) {
    /** Last successful Present/offscreen draw-call count (for FramePerf). */
    var lastDrawCalls: Int = 0
        internal set

    /** Last successful frame triangle approx (sum of indexCount/3). */
    var lastTriangleApprox: Int = 0
        internal set

    private fun recordDrawStats(drawCount: Int, triangleApprox: Int) {
        lastDrawCalls = drawCount
        lastTriangleApprox = triangleApprox
    }

    /**
     * Offscreen / Device path (internal — wgpu types must not leak on public API).
     */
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
        require(width > 0 && height > 0) { "bad render size" }
        val aspect = width.toFloat() / height.toFloat()
        val viewProj = camera.viewProjectionMatrix(aspect)
        val light = scene.lights.firstOrNull() ?: DirectionalLight()
        val frameBytes = packFrameUniform(
            viewProj = viewProj,
            cameraPos = camera.position,
            light = light,
            ambient = scene.ambient,
            env = scene.environment,
        )

        val vs = device.createShaderModule(PbrShaders.VERTEX_WGSL)
        val fs = device.createShaderModule(PbrShaders.FRAGMENT_WGSL)
        val frameLayout = device.createBindGroupLayout(
            listOf(
                BindGroupLayoutEntry(
                    binding = 0,
                    visibility = ShaderStage.VERTEX or ShaderStage.FRAGMENT,
                    resource = BindGroupLayoutResource.Buffer(
                        type = BufferBindingType.UNIFORM,
                        minBindingSize = FRAME_UNIFORM_SIZE,
                    ),
                ),
            ),
        )
        val modelLayout = device.createBindGroupLayout(
            listOf(
                BindGroupLayoutEntry(
                    binding = 0,
                    visibility = ShaderStage.VERTEX,
                    resource = BindGroupLayoutResource.Buffer(
                        type = BufferBindingType.UNIFORM,
                        minBindingSize = MODEL_UNIFORM_SIZE,
                    ),
                ),
            ),
        )
        val materialLayout = device.createBindGroupLayout(
            listOf(
                BindGroupLayoutEntry(
                    binding = 0,
                    visibility = ShaderStage.FRAGMENT,
                    resource = BindGroupLayoutResource.Buffer(
                        type = BufferBindingType.UNIFORM,
                        minBindingSize = MATERIAL_UNIFORM_SIZE,
                    ),
                ),
            ),
        )
        val pipelineLayout = device.createPipelineLayout(listOf(frameLayout, modelLayout, materialLayout))
        val depthStencil = if (depthView != null) {
            DepthStencilState(
                format = TextureFormat.DEPTH24_PLUS,
                depthCompare = CompareFunction.LESS,
                depthWriteEnabled = true,
            )
        } else {
            null
        }
        val pipeline = device.createRenderPipeline(
            layout = pipelineLayout,
            vertexModule = vs,
            fragmentModule = fs,
            colorFormat = colorFormat,
            vertexBuffers = listOf(
                VertexBufferLayout(
                    arrayStride = Mesh.STRIDE_BYTES,
                    attributes = listOf(
                        VertexAttribute(0, VertexFormat.FLOAT32X3, 0),
                        VertexAttribute(1, VertexFormat.FLOAT32X3, 12),
                        VertexAttribute(2, VertexFormat.FLOAT32X2, 24),
                    ),
                ),
            ),
            depthStencil = depthStencil,
        )

        val frameBuf = device.createBuffer(FRAME_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
        device.queue.writeBuffer(frameBuf, 0L, frameBytes)
        val frameBg = device.createBindGroup(
            frameLayout,
            listOf(BindGroupEntry.buffer(0, frameBuf, 0L, FRAME_UNIFORM_SIZE)),
        )

        data class DrawItem(
            val vb: com.jlj.kmp.wgpu.Buffer,
            val ib: com.jlj.kmp.wgpu.Buffer,
            val indexCount: Int,
            val modelBg: com.jlj.kmp.wgpu.BindGroup,
            val materialBg: com.jlj.kmp.wgpu.BindGroup,
            val modelBuf: com.jlj.kmp.wgpu.Buffer,
            val materialBuf: com.jlj.kmp.wgpu.Buffer,
        )

        val draws = ArrayList<DrawItem>()
        val defaultMaterial = PhysicallyBasedMaterial()
        scene.forEachRenderable { node, world ->
            val mesh = node.mesh ?: return@forEachRenderable
            val mat = node.material ?: defaultMaterial
            val vertBytes = floatsToLeBytes(mesh.vertexInterleaved)
            val indexBytes = intsToLeBytes(mesh.indices)
            val vb = device.createBuffer(
                vertBytes.size.toLong().coerceAtLeast(4L),
                BufferUsage.VERTEX or BufferUsage.COPY_DST,
            )
            val ib = device.createBuffer(
                indexBytes.size.toLong().coerceAtLeast(4L),
                BufferUsage.INDEX or BufferUsage.COPY_DST,
            )
            device.queue.writeBuffer(vb, 0L, vertBytes)
            device.queue.writeBuffer(ib, 0L, indexBytes)

            val modelBytes = packModelUniform(world)
            val modelBuf = device.createBuffer(MODEL_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
            device.queue.writeBuffer(modelBuf, 0L, modelBytes)
            val modelBg = device.createBindGroup(
                modelLayout,
                listOf(BindGroupEntry.buffer(0, modelBuf, 0L, MODEL_UNIFORM_SIZE)),
            )

            val materialBytes = packMaterialUniform(mat)
            val materialBuf = device.createBuffer(MATERIAL_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
            device.queue.writeBuffer(materialBuf, 0L, materialBytes)
            val materialBg = device.createBindGroup(
                materialLayout,
                listOf(BindGroupEntry.buffer(0, materialBuf, 0L, MATERIAL_UNIFORM_SIZE)),
            )

            draws.add(
                DrawItem(vb, ib, mesh.indexCount, modelBg, materialBg, modelBuf, materialBuf),
            )
        }

        val enc = device.createCommandEncoder()
        val pass = enc.beginRenderPass(
            colorView,
            LoadOp.CLEAR,
            clearR,
            clearG,
            clearB,
            clearA,
            depthStencilView = depthView,
            clearDepth = 1f,
        )
        pass.setPipeline(pipeline)
        pass.setBindGroup(0, frameBg)
        for (d in draws) {
            pass.setBindGroup(1, d.modelBg)
            pass.setBindGroup(2, d.materialBg)
            pass.setVertexBuffer(0, d.vb)
            pass.setIndexBuffer(d.ib, IndexFormat.UINT32)
            pass.drawIndexed(d.indexCount)
        }
        pass.end()
        device.queue.submit(enc.finish())
        var trisOff = 0
        for (d in draws) trisOff += d.indexCount / 3
        recordDrawStats(draws.size, trisOff)

        // Tear down frame GPU objects (MVP: no long-lived cache).
        for (d in draws) {
            runCatching { d.materialBg.destroy() }
            runCatching { d.modelBg.destroy() }
            runCatching { d.materialBuf.destroy() }
            runCatching { d.modelBuf.destroy() }
            runCatching { d.ib.destroy() }
            runCatching { d.vb.destroy() }
        }
        runCatching { frameBg.destroy() }
        runCatching { frameBuf.destroy() }
        runCatching { pipeline.destroy() }
        runCatching { pipelineLayout.destroy() }
        runCatching { materialLayout.destroy() }
        runCatching { modelLayout.destroy() }
        runCatching { frameLayout.destroy() }
        runCatching { fs.destroy() }
        runCatching { vs.destroy() }
    }

    /**
     * Host Present path: acquire swap → PBR draw meshes + depth → present.
     */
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
        // 必须用表面真实 format（H5 常为 BGRA8_*）；勿折叠成 RGBA，否则 WebGPU 校验失败黑屏。
        val colorFormat = when (val fmt = surface.preferredFormat()) {
            TextureFormat.RGBA8_UNORM_SRGB -> TextureFormat.RGBA8_UNORM_SRGB
            TextureFormat.BGRA8_UNORM -> TextureFormat.BGRA8_UNORM
            TextureFormat.BGRA8_UNORM_SRGB -> TextureFormat.BGRA8_UNORM_SRGB
            TextureFormat.RGBA8_UNORM -> TextureFormat.RGBA8_UNORM
            else -> fmt
        }
        val aspect = width.toFloat() / height.toFloat()
        val viewProj = camera.viewProjectionMatrix(aspect)
        val light = scene.lights.firstOrNull() ?: DirectionalLight()
        val frameBytes = packFrameUniform(
            viewProj = viewProj,
            cameraPos = camera.position,
            light = light,
            ambient = scene.ambient,
            env = scene.environment,
        )

        val depthTex = sd.createTexture(
            TextureDescriptor(
                width = width,
                height = height,
                format = TextureFormat.DEPTH24_PLUS,
                usage = TextureUsage.RENDER_ATTACHMENT,
            ),
        )
        val depthView = depthTex.createView()

        val frame = surface.getCurrentTexture()
        val colorView = frame.createView()
        try {
            val vs = sd.createShaderModule(PbrShaders.VERTEX_WGSL)
            val fs = sd.createShaderModule(PbrShaders.FRAGMENT_WGSL)
            val frameLayout = sd.createBindGroupLayout(
                listOf(
                    BindGroupLayoutEntry(
                        binding = 0,
                        visibility = ShaderStage.VERTEX or ShaderStage.FRAGMENT,
                        resource = BindGroupLayoutResource.Buffer(
                            type = BufferBindingType.UNIFORM,
                            minBindingSize = FRAME_UNIFORM_SIZE,
                        ),
                    ),
                ),
            )
            val modelLayout = sd.createBindGroupLayout(
                listOf(
                    BindGroupLayoutEntry(
                        binding = 0,
                        visibility = ShaderStage.VERTEX,
                        resource = BindGroupLayoutResource.Buffer(
                            type = BufferBindingType.UNIFORM,
                            minBindingSize = MODEL_UNIFORM_SIZE,
                        ),
                    ),
                ),
            )
            val materialLayout = sd.createBindGroupLayout(
                listOf(
                    BindGroupLayoutEntry(
                        binding = 0,
                        visibility = ShaderStage.FRAGMENT,
                        resource = BindGroupLayoutResource.Buffer(
                            type = BufferBindingType.UNIFORM,
                            minBindingSize = MATERIAL_UNIFORM_SIZE,
                        ),
                    ),
                ),
            )
            val pipelineLayout = sd.createPipelineLayout(listOf(frameLayout, modelLayout, materialLayout))
            val pipeline = sd.createRenderPipeline(
                layout = pipelineLayout,
                vertexModule = vs,
                fragmentModule = fs,
                colorFormat = colorFormat,
                vertexBuffers = listOf(
                    VertexBufferLayout(
                        arrayStride = Mesh.STRIDE_BYTES,
                        attributes = listOf(
                            VertexAttribute(0, VertexFormat.FLOAT32X3, 0),
                            VertexAttribute(1, VertexFormat.FLOAT32X3, 12),
                            VertexAttribute(2, VertexFormat.FLOAT32X2, 24),
                        ),
                    ),
                ),
                depthStencil = DepthStencilState(
                    format = TextureFormat.DEPTH24_PLUS,
                    depthCompare = CompareFunction.LESS,
                    depthWriteEnabled = true,
                ),
            )

            val frameBuf = sd.createBuffer(FRAME_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
            sd.writeBuffer(frameBuf, 0L, frameBytes)
            val frameBg = sd.createBindGroup(
                frameLayout,
                listOf(BindGroupEntry.buffer(0, frameBuf, 0L, FRAME_UNIFORM_SIZE)),
            )

            data class DrawItem(
                val vb: com.jlj.kmp.wgpu.Buffer,
                val ib: com.jlj.kmp.wgpu.Buffer,
                val indexCount: Int,
                val modelBg: com.jlj.kmp.wgpu.BindGroup,
                val materialBg: com.jlj.kmp.wgpu.BindGroup,
                val modelBuf: com.jlj.kmp.wgpu.Buffer,
                val materialBuf: com.jlj.kmp.wgpu.Buffer,
            )
            val draws = ArrayList<DrawItem>()
            val defaultMaterial = PhysicallyBasedMaterial()
            scene.forEachRenderable { node, world ->
                val mesh = node.mesh ?: return@forEachRenderable
                val mat = node.material ?: defaultMaterial
                val vertBytes = floatsToLeBytes(mesh.vertexInterleaved)
                val indexBytes = intsToLeBytes(mesh.indices)
                val vb = sd.createBuffer(
                    vertBytes.size.toLong().coerceAtLeast(4L),
                    BufferUsage.VERTEX or BufferUsage.COPY_DST,
                )
                val ib = sd.createBuffer(
                    indexBytes.size.toLong().coerceAtLeast(4L),
                    BufferUsage.INDEX or BufferUsage.COPY_DST,
                )
                sd.writeBuffer(vb, 0L, vertBytes)
                sd.writeBuffer(ib, 0L, indexBytes)

                val modelBytes = packModelUniform(world)
                val modelBuf = sd.createBuffer(MODEL_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
                sd.writeBuffer(modelBuf, 0L, modelBytes)
                val modelBg = sd.createBindGroup(
                    modelLayout,
                    listOf(BindGroupEntry.buffer(0, modelBuf, 0L, MODEL_UNIFORM_SIZE)),
                )

                val materialBytes = packMaterialUniform(mat)
                val materialBuf = sd.createBuffer(MATERIAL_UNIFORM_SIZE, BufferUsage.UNIFORM or BufferUsage.COPY_DST)
                sd.writeBuffer(materialBuf, 0L, materialBytes)
                val materialBg = sd.createBindGroup(
                    materialLayout,
                    listOf(BindGroupEntry.buffer(0, materialBuf, 0L, MATERIAL_UNIFORM_SIZE)),
                )
                draws.add(DrawItem(vb, ib, mesh.indexCount, modelBg, materialBg, modelBuf, materialBuf))
            }

            val enc = sd.createCommandEncoder()
            val pass = enc.beginRenderPass(
                colorView,
                LoadOp.CLEAR,
                clearR,
                clearG,
                clearB,
                clearA,
                depthStencilView = depthView,
                clearDepth = 1f,
            )
            pass.setPipeline(pipeline)
            pass.setBindGroup(0, frameBg)
            for (d in draws) {
                pass.setBindGroup(1, d.modelBg)
                pass.setBindGroup(2, d.materialBg)
                pass.setVertexBuffer(0, d.vb)
                pass.setIndexBuffer(d.ib, IndexFormat.UINT32)
                pass.drawIndexed(d.indexCount)
            }
            pass.end()
            sd.queue.submit(enc.finish())
            surface.present(frame)
            var trisSurf = 0
            for (d in draws) trisSurf += d.indexCount / 3
            recordDrawStats(draws.size, trisSurf)

            for (d in draws) {
                runCatching { d.materialBg.destroy() }
                runCatching { d.modelBg.destroy() }
                runCatching { d.materialBuf.destroy() }
                runCatching { d.modelBuf.destroy() }
                runCatching { d.ib.destroy() }
                runCatching { d.vb.destroy() }
            }
            runCatching { frameBg.destroy() }
            runCatching { frameBuf.destroy() }
            runCatching { pipeline.destroy() }
            runCatching { pipelineLayout.destroy() }
            runCatching { materialLayout.destroy() }
            runCatching { modelLayout.destroy() }
            runCatching { frameLayout.destroy() }
            runCatching { fs.destroy() }
            runCatching { vs.destroy() }
        } finally {
            runCatching { colorView.destroy() }
            runCatching { depthView.destroy() }
            runCatching { depthTex.destroy() }
        }
    }

    /** Clear the current swap frame and present (no mesh draws). */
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
            gpu.present(frame)
            lastDrawCalls = 0
            lastTriangleApprox = 0
        } finally {
            runCatching { view.destroy() }
        }
    }

    companion object {
        const val FRAME_UNIFORM_SIZE: Long = 128L
        const val MODEL_UNIFORM_SIZE: Long = 128L
        const val MATERIAL_UNIFORM_SIZE: Long = 32L
    }
}

private fun packFrameUniform(
    viewProj: Mat4,
    cameraPos: Vec3,
    light: DirectionalLight,
    ambient: Float,
    env: Environment,
): ByteArray {
    val f = FloatArray(32) // 128 bytes
    // view_proj @0
    for (i in 0 until 16) f[i] = viewProj.m[i]
    // camera_pos @64 (16 floats = index 16)
    f[16] = cameraPos.x; f[17] = cameraPos.y; f[18] = cameraPos.z; f[19] = 0f
    val ld = light.direction.normalized()
    f[20] = ld.x; f[21] = ld.y; f[22] = ld.z; f[23] = light.intensity
    f[24] = light.color.x; f[25] = light.color.y; f[26] = light.color.z; f[27] = ambient
    f[28] = env.color.x; f[29] = env.color.y; f[30] = env.color.z; f[31] = 0f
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
    f[6] = 0f
    f[7] = 0f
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
