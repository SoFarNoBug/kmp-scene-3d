package com.jlj.kmp.scene3d

import android.util.Log
import android.view.Surface
import com.jlj.kmp.wgpu.surface.AndroidSurfaces

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: Android EngineSurfaces → AndroidSurfaces.create。
 */
actual object EngineSurfaces {
    fun create(surface: Surface, width: Int, height: Int): EngineSurface? {
        val gpu = AndroidSurfaces.create(surface, width, height, emptySet()) ?: return null
        Log.i(
            "kmp-scene-3d",
            "EngineSurfaces.create backendId=${gpu.surfaceDevice.backendId} ${width}x${height}",
        )
        return EngineSurface(gpu)
    }

    actual fun lastCreateError(): String = AndroidSurfaces.lastCreateError()
}
