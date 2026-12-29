package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.surface.GpuSurface
import com.jlj.kmp.wgpu.surface.SurfaceConfiguration

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 引擎公开可画目标；内部包装 GpuSurface，不对外暴露 wgpu 类型。
 */
class EngineSurface internal constructor(
    internal val gpu: GpuSurface,
) {
    val width: Int
        get() = gpu.configuration.width

    val height: Int
        get() = gpu.configuration.height

    fun configure(width: Int, height: Int) {
        gpu.configure(
            SurfaceConfiguration(
                width = width.coerceAtLeast(1),
                height = height.coerceAtLeast(1),
            ),
        )
    }

    fun preferredFormat(): Int = gpu.preferredFormat()

    fun destroy() {
        runCatching { gpu.surfaceDevice.destroy() }
    }
}
