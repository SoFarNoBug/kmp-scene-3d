package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.BufferUsage
import com.jlj.kmp.wgpu.Extent3D
import com.jlj.kmp.wgpu.TexelCopyBufferInfo
import com.jlj.kmp.wgpu.TexelCopyTextureInfo
import com.jlj.kmp.wgpu.TextureDescriptor
import com.jlj.kmp.wgpu.TextureFormat
import com.jlj.kmp.wgpu.TextureUsage
import com.jlj.kmp.wgpu.createBuffer
import com.jlj.kmp.wgpu.createCommandEncoder
import com.jlj.kmp.wgpu.createDevice
import com.jlj.kmp.wgpu.createTexture
import com.jlj.kmp.wgpu.textureCopyBytesPerRow
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.TimeSource
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 引擎门面：一 Surface 一实例；拥有帧循环与 Renderer；不拥有 OS 窗口。
 */
class Engine(
    var colorSpace: ColorSpace = ColorSpace.SrgbPbr,
    val renderer: Renderer = Renderer(),
) {
    private var _surface: EngineSurface? = null
    private var _scene: Scene? = null
    private var _camera: PerspectiveCamera? = null
    private var _framePump: FramePump = FixedStepFramePump()
    private var _running: Boolean = false
    private var _defaultPump: FixedStepFramePump? = _framePump as? FixedStepFramePump
    /** 离屏专用，避免 destroyGpuCache 清掉 Present 缓存。 */
    private val offscreenRenderer = Renderer()

    private var _perfListener: FramePerfListener? = null
    private var _perfWindowMark: TimeSource.Monotonic.ValueTimeMark? = null
    private var _perfSubmitted: Int = 0
    private var _perfCpuMsSum: Float = 0f
    private var _perfLastDrawCalls: Int = 0
    private var _perfLastTris: Int = 0
    private var _perfLastGpuMs: Float = Float.NaN

    /** Present 失败回调；UI 层可接到 onError。 */
    var onRenderError: ((Throwable) -> Unit)? = null

    /** 动态分辨率（ADR 0007）。 */
    val dynamicResolution: DynamicResolutionSettings = DynamicResolutionSettings()

    /** 可选动画播放器；非空时每帧 tick。 */
    var animationPlayer: AnimationPlayer? = null

    /** 上一成功提交的 GPU ms（Query 不可用则为 NaN）。 */
    var lastGpuMs: Float = Float.NaN
        internal set

    /**
     * 可选 FramePerf 接收方（ADR 0005）。非空时约 1s 推送一次；置空则停止统计。
     */
    var perfListener: FramePerfListener?
        get() = _perfListener
        set(value) {
            _perfListener = value
            resetPerfWindow()
        }

    var framePump: FramePump
        get() = _framePump
        set(value) {
            val wasRunning = _running
            if (wasRunning) stop()
            _framePump = value
            if (wasRunning) start()
        }

    fun createScene(
        ambient: Float = 0.08f,
        environment: Environment = Environment(),
    ): Scene = Scene(
        ambient = ambient,
        environment = environment,
        colorSpace = colorSpace,
    )

    fun attach(surface: EngineSurface) {
        _surface?.destroy()
        _surface = surface
        renderer.colorFormat = when (val fmt = surface.preferredFormat()) {
            TextureFormat.RGBA8_UNORM_SRGB -> TextureFormat.RGBA8_UNORM_SRGB
            TextureFormat.BGRA8_UNORM -> TextureFormat.BGRA8_UNORM
            TextureFormat.BGRA8_UNORM_SRGB -> TextureFormat.BGRA8_UNORM_SRGB
            TextureFormat.RGBA8_UNORM -> TextureFormat.RGBA8_UNORM
            else -> fmt
        }
    }

    fun setContent(scene: Scene, camera: PerspectiveCamera) {
        _scene = scene
        _camera = camera
    }

    fun resize(width: Int, height: Int) {
        _surface?.configure(width, height)
    }

    /**
     * 视口拾取（ADR 0007）。坐标相对 Surface 左上像素。
     */
    fun pick(viewportX: Float, viewportY: Float): PickHit? {
        val surface = _surface ?: return null
        val scene = _scene ?: return null
        val camera = _camera ?: return null
        if (surface.width <= 0 || surface.height <= 0) return null
        val ray = Picker.screenRay(
            camera, viewportX, viewportY,
            surface.width.toFloat(), surface.height.toFloat(),
        )
        return Picker.pickClosest(scene, ray)
    }

    fun start() {
        // 可重入：宿主 FramePump 若曾自行停表，仍需重新 arm。
        _running = true
        _framePump.start { dt ->
            if (!_running) return@start
            val surface = _surface ?: return@start
            val scene = _scene ?: return@start
            val camera = _camera ?: return@start
            if (surface.width <= 0 || surface.height <= 0) return@start
            animationPlayer?.tick(dt)
            renderer.renderScale = dynamicResolution.scale
            val listen = _perfListener
            if (listen == null) {
                runCatching {
                    renderer.renderToSurface(scene, camera, surface)
                    lastGpuMs = renderer.lastGpuMs
                }.onFailure { t ->
                    onRenderError?.invoke(t)
                }
                return@start
            }
            val mark = TimeSource.Monotonic.markNow()
            val ok = runCatching {
                renderer.renderToSurface(scene, camera, surface)
                lastGpuMs = renderer.lastGpuMs
            }
            val cpuMs = mark.elapsedNow().inWholeNanoseconds / 1_000_000f
            ok.onFailure { t ->
                onRenderError?.invoke(t)
            }.onSuccess {
                runCatching { notePerfSuccess(cpuMs, listen) }
            }
        }
    }

    fun stop() {
        if (!_running) return
        _running = false
        _framePump.stop()
        resetPerfWindow()
    }

    /**
     * 离屏绘制 + GPU readback（ADR 0006）。
     * 挂起直到像素 map 完成；成功时 [EngineImage.rgbaBytes] 非空。
     */
    suspend fun renderOffscreen(
        scene: Scene,
        camera: PerspectiveCamera,
        width: Int,
        height: Int,
        clearR: Float = 0.05f,
        clearG: Float = 0.05f,
        clearB: Float = 0.08f,
        clearA: Float = 1f,
    ): EngineImage {
        require(width > 0 && height > 0) { "bad offscreen size" }
        val device = createDevice(emptySet())
            ?: error("createDevice failed for offscreen")
        val colorTex = device.createTexture(
            TextureDescriptor(
                width = width,
                height = height,
                format = TextureFormat.RGBA8_UNORM,
                usage = TextureUsage.RENDER_ATTACHMENT or TextureUsage.COPY_SRC,
            ),
        )
        val colorView = colorTex.createView()
        val depthTex = device.createTexture(
            TextureDescriptor(
                width = width,
                height = height,
                format = TextureFormat.DEPTH24_PLUS,
                usage = TextureUsage.RENDER_ATTACHMENT,
            ),
        )
        val depthView = depthTex.createView()
        val bpr = textureCopyBytesPerRow(width)
        val staging = device.createBuffer(
            bpr.toLong() * height,
            BufferUsage.MAP_READ or BufferUsage.COPY_DST,
        )
        try {
            offscreenRenderer.colorFormat = TextureFormat.RGBA8_UNORM
            offscreenRenderer.renderInternal(
                scene = scene,
                camera = camera,
                device = device,
                colorView = colorView,
                depthView = depthView,
                width = width,
                height = height,
                clearR = clearR,
                clearG = clearG,
                clearB = clearB,
                clearA = clearA,
            )
            val enc = device.createCommandEncoder()
            enc.copyTextureToBuffer(
                TexelCopyTextureInfo(colorTex),
                TexelCopyBufferInfo(staging, bytesPerRow = bpr),
                Extent3D(width, height, 1),
            )
            device.queue.submit(enc.finish())
            // staging/device 须活到 map 完成；finally 在 resume 之后跑。
            val rgba = suspendCancellableCoroutine { cont ->
                staging.mapReadAsync { result ->
                    if (!cont.isActive) return@mapReadAsync
                    result.fold(
                        onSuccess = { bytes -> cont.resume(bytes) {} },
                        onFailure = { err ->
                            if (cont.isActive) cont.resumeWithException(err)
                        },
                    )
                }
            }
            return EngineImage(width = width, height = height, rgbaBytes = rgba)
        } finally {
            runCatching { depthView.destroy() }
            runCatching { depthTex.destroy() }
            runCatching { colorView.destroy() }
            runCatching { colorTex.destroy() }
            runCatching { staging.destroy() }
            runCatching { device.destroy() }
            offscreenRenderer.destroyGpuCache()
        }
    }

    fun destroy() {
        stop()
        _perfListener = null
        renderer.destroyGpuCache()
        offscreenRenderer.destroyGpuCache()
        _surface?.destroy()
        _surface = null
        _scene = null
        _camera = null
        _defaultPump?.destroy()
        _defaultPump = null
    }

    private fun resetPerfWindow() {
        _perfWindowMark = null
        _perfSubmitted = 0
        _perfCpuMsSum = 0f
        _perfLastDrawCalls = 0
        _perfLastTris = 0
        _perfLastGpuMs = Float.NaN
    }

    private fun notePerfSuccess(cpuMs: Float, listener: FramePerfListener) {
        val nowMark = TimeSource.Monotonic.markNow()
        val windowMark = _perfWindowMark
        if (windowMark == null) {
            _perfWindowMark = nowMark
            _perfSubmitted = 1
            _perfCpuMsSum = cpuMs
            _perfLastDrawCalls = renderer.lastDrawCalls
            _perfLastTris = renderer.lastTriangleApprox
            _perfLastGpuMs = lastGpuMs
            return
        }
        _perfSubmitted += 1
        _perfCpuMsSum += cpuMs
        _perfLastDrawCalls = renderer.lastDrawCalls
        _perfLastTris = renderer.lastTriangleApprox
        _perfLastGpuMs = lastGpuMs
        val elapsedMs = windowMark.elapsedNow().inWholeMilliseconds
        if (elapsedMs < PERF_WINDOW_MS) return
        val submitted = _perfSubmitted
        if (submitted > 0) {
            val fps = submitted * 1000f / elapsedMs.toFloat()
            val frameMs = _perfCpuMsSum / submitted
            dynamicResolution.adapt(frameMs)
            listener.onSample(
                FramePerfSample(
                    fps = fps,
                    frameMs = frameMs,
                    drawCalls = _perfLastDrawCalls,
                    triangleApprox = _perfLastTris,
                    gpuMs = _perfLastGpuMs,
                ),
            )
        }
        _perfWindowMark = nowMark
        _perfSubmitted = 0
        _perfCpuMsSum = 0f
        _perfLastDrawCalls = 0
        _perfLastTris = 0
        _perfLastGpuMs = Float.NaN
    }

    private companion object {
        const val PERF_WINDOW_MS = 1000L
    }
}
