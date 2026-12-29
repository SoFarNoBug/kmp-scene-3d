package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.TextureDescriptor
import com.jlj.kmp.wgpu.TextureFormat
import com.jlj.kmp.wgpu.TextureUsage
import com.jlj.kmp.wgpu.createDevice
import com.jlj.kmp.wgpu.createTexture
import kotlin.time.TimeSource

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

    private var _perfListener: FramePerfListener? = null
    private var _perfWindowMark: TimeSource.Monotonic.ValueTimeMark? = null
    private var _perfSubmitted: Int = 0
    private var _perfCpuMsSum: Float = 0f
    private var _perfLastDrawCalls: Int = 0
    private var _perfLastTris: Int = 0

    /** Present 失败回调；UI 层可接到 onError。 */
    var onRenderError: ((Throwable) -> Unit)? = null

    /**
     * Opt-in FramePerf 接收方（ADR 0005）。非空时约 1s 推送一次；置空则停止统计。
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

    fun start() {
        if (_running) return
        _running = true
        _framePump.start { _ ->
            val surface = _surface ?: return@start
            val scene = _scene ?: return@start
            val camera = _camera ?: return@start
            if (surface.width <= 0 || surface.height <= 0) return@start
            val listen = _perfListener
            if (listen == null) {
                runCatching {
                    renderer.renderToSurface(scene, camera, surface)
                }.onFailure { t ->
                    onRenderError?.invoke(t)
                }
                return@start
            }
            val mark = TimeSource.Monotonic.markNow()
            val ok = runCatching {
                renderer.renderToSurface(scene, camera, surface)
            }
            val cpuMs = mark.elapsedNow().inWholeNanoseconds / 1_000_000f
            ok.onFailure { t ->
                onRenderError?.invoke(t)
            }.onSuccess {
                notePerfSuccess(cpuMs, listen)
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
     * Offscreen path without exposing wgpu Device/TextureView.
     *
     * MVP：**不**做 GPU readback；[EngineImage.rgbaBytes] 恒为空数组，仅保证尺寸与侧效绘制。
     * 需要像素时另开 ADR，勿把空 bytes 当成功出图。
     */
    fun renderOffscreen(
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
                usage = TextureUsage.RENDER_ATTACHMENT,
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
        try {
            renderer.colorFormat = TextureFormat.RGBA8_UNORM
            renderer.renderInternal(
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
        } finally {
            runCatching { depthView.destroy() }
            runCatching { depthTex.destroy() }
            runCatching { colorView.destroy() }
            runCatching { colorTex.destroy() }
            runCatching { device.destroy() }
        }
        return EngineImage(width = width, height = height, rgbaBytes = ByteArray(0))
    }

    fun destroy() {
        stop()
        _perfListener = null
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
            return
        }
        _perfSubmitted += 1
        _perfCpuMsSum += cpuMs
        _perfLastDrawCalls = renderer.lastDrawCalls
        _perfLastTris = renderer.lastTriangleApprox
        val elapsedMs = windowMark.elapsedNow().inWholeMilliseconds
        if (elapsedMs < PERF_WINDOW_MS) return
        val submitted = _perfSubmitted
        if (submitted > 0) {
            val fps = submitted * 1000f / elapsedMs.toFloat()
            val frameMs = _perfCpuMsSum / submitted
            listener.onSample(
                FramePerfSample(
                    fps = fps,
                    frameMs = frameMs,
                    drawCalls = _perfLastDrawCalls,
                    triangleApprox = _perfLastTris,
                ),
            )
        }
        _perfWindowMark = nowMark
        _perfSubmitted = 0
        _perfCpuMsSum = 0f
        _perfLastDrawCalls = 0
        _perfLastTris = 0
    }

    private companion object {
        const val PERF_WINDOW_MS = 1000L
    }
}
