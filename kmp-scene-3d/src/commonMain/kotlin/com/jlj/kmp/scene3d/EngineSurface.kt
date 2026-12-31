package com.jlj.kmp.scene3d

/**
 * 引擎公开可画目标；内部包装 0.9 画布兼容壳，不对外暴露 wgpu 类型。
 */
class EngineSurface internal constructor(
    internal val gpu: GpuSurface,
) {
    val width: Int
        get() = gpu.configuration.width

    val height: Int
        get() = gpu.configuration.height

    fun configure(width: Int, height: Int) {
        gpu.configure(width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    fun preferredFormat(): Int = gpu.preferredFormat()

    fun destroy() {
        runCatching { gpu.surfaceDevice.destroy() }
    }
}
