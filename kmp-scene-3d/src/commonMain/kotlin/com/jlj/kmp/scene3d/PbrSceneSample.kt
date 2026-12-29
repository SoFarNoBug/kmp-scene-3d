package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.BufferUsage
import com.jlj.kmp.wgpu.Device
import com.jlj.kmp.wgpu.Extent3D
import com.jlj.kmp.wgpu.TexelCopyBufferInfo
import com.jlj.kmp.wgpu.TexelCopyTextureInfo
import com.jlj.kmp.wgpu.TextureDescriptor
import com.jlj.kmp.wgpu.TextureFormat
import com.jlj.kmp.wgpu.TextureUsage
import com.jlj.kmp.wgpu.createBuffer
import com.jlj.kmp.wgpu.createCommandEncoder
import com.jlj.kmp.wgpu.createDevice
import com.jlj.kmp.wgpu.createDeviceAsync
import com.jlj.kmp.wgpu.createTexture
import com.jlj.kmp.wgpu.textureCopyBytesPerRow

/**
 * Offscreen smoke: one lit cuboid with depth via [Renderer.render] on [createDevice].
 * Android/iOS/Ohos: [runSync]; H5: [runAsync].
 */
object PbrSceneSample {
    fun runSync(): Result<Unit> {
        val device = createDevice(emptySet())
            ?: return Result.failure(
                IllegalStateException("createDevice failed (sync unavailable on H5; use runAsync)"),
            )
        return try {
            device.renderPbrCuboidAssert()
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { device.destroy() }
        }
    }

    fun runAsync(onDone: (Result<Unit>) -> Unit) {
        createDeviceAsync(emptySet()) { created ->
            val device = created.getOrElse {
                onDone(Result.failure(it))
                return@createDeviceAsync
            }
            try {
                val built = device.buildPbrCuboid()
                built.staging.mapReadAsync { mapped ->
                    val result = runCatching {
                        val bytes = mapped.getOrThrow()
                        assertLitCenter(bytes, W_SAMPLE, H_SAMPLE, textureCopyBytesPerRow(W_SAMPLE))
                    }
                    built.close()
                    runCatching { device.destroy() }
                    onDone(result)
                }
            } catch (t: Throwable) {
                runCatching { device.destroy() }
                onDone(Result.failure(t))
            }
        }
    }

    /** Build a default lit cuboid scene (for hosts that want to inject their own Device path). */
    fun buildDemoScene(): Pair<Scene, PerspectiveCamera> {
        val scene = Scene(
            ambient = 0.1f,
            environment = Environment(color = Vec3(0.12f, 0.12f, 0.16f)),
        )
        scene.addLight(
            DirectionalLight(
                direction = Vec3(-0.4f, -1f, -0.3f).normalized(),
                color = Vec3(1f, 0.98f, 0.95f),
                intensity = 2.2f,
            ),
        )
        scene.addNode(
            Node(
                name = "cuboid",
                position = Vec3(0f, 0f, 0f),
                mesh = CuboidGeometry.create(1.2f, 1.2f, 1.2f),
                material = PhysicallyBasedMaterial(
                    baseColorFactor = floatArrayOf(0.75f, 0.35f, 0.2f, 1f),
                    metallic = 0.15f,
                    roughness = 0.45f,
                ),
            ),
        )
        val camera = PerspectiveCamera(
            position = Vec3(2.2f, 1.6f, 2.8f),
            target = Vec3(0f, 0f, 0f),
        )
        return scene to camera
    }
}

private class PbrBuild(
    val staging: com.jlj.kmp.wgpu.Buffer,
    private val rest: List<() -> Unit>,
) {
    fun close() {
        rest.forEach { runCatching { it() } }
        runCatching { staging.destroy() }
    }
}

private fun Device.renderPbrCuboidAssert() {
    val built = buildPbrCuboid()
    try {
        val bytes = built.staging.mapRead()
        assertLitCenter(bytes, 64, 64)
    } finally {
        built.close()
    }
}

private fun Device.buildPbrCuboid(): PbrBuild {
    val w = W_SAMPLE
    val h = H_SAMPLE
    val (scene, camera) = PbrSceneSample.buildDemoScene()
    val renderer = Renderer(colorFormat = TextureFormat.RGBA8_UNORM)

    val colorTex = createTexture(
        TextureDescriptor(
            width = w,
            height = h,
            format = TextureFormat.RGBA8_UNORM,
            usage = TextureUsage.RENDER_ATTACHMENT or TextureUsage.COPY_SRC,
        ),
    )
    val colorView = colorTex.createView()
    val depthTex = createTexture(
        TextureDescriptor(
            width = w,
            height = h,
            format = TextureFormat.DEPTH24_PLUS,
            usage = TextureUsage.RENDER_ATTACHMENT,
        ),
    )
    val depthView = depthTex.createView()
    val bytesPerRow = textureCopyBytesPerRow(w)
    val staging = createBuffer(
        bytesPerRow.toLong() * h,
        BufferUsage.MAP_READ or BufferUsage.COPY_DST,
    )

    renderer.renderInternal(
        scene = scene,
        camera = camera,
        device = this,
        colorView = colorView,
        depthView = depthView,
        width = w,
        height = h,
    )

    val enc = createCommandEncoder()
    enc.copyTextureToBuffer(
        TexelCopyTextureInfo(colorTex),
        TexelCopyBufferInfo(staging, bytesPerRow = bytesPerRow),
        Extent3D(w, h, 1),
    )
    queue.submit(enc.finish())

    return PbrBuild(
        staging = staging,
        rest = listOf(
            { depthView.destroy() },
            { depthTex.destroy() },
            { colorView.destroy() },
            { colorTex.destroy() },
        ),
    )
}

private const val W_SAMPLE = 64
private const val H_SAMPLE = 64

private fun assertLitCenter(
    rgba: ByteArray,
    width: Int,
    height: Int,
    bytesPerRow: Int = textureCopyBytesPerRow(width),
) {
    require(bytesPerRow % 256 == 0) { "bytesPerRow must be 256-aligned" }
    require(rgba.size >= bytesPerRow * height) { "rgba too small: ${rgba.size}" }
    val cx = width / 2
    val cy = height / 2
    val at = cy * bytesPerRow + cx * 4
    val r = rgba[at].toInt() and 0xff
    val g = rgba[at + 1].toInt() and 0xff
    val b = rgba[at + 2].toInt() and 0xff
    if (r + g + b < 30) {
        throw IllegalStateException(
            "center pixel too dark rgb=($r,$g,$b); PBR cuboid / depth path likely failed",
        )
    }
}
