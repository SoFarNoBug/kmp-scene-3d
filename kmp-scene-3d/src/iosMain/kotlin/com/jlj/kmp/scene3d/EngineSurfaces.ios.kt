@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.surface.IosSurfaces
import kotlinx.cinterop.COpaquePointer

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: iOS EngineSurfaces → IosSurfaces.create(CAMetalLayer*)。
 */
actual object EngineSurfaces {
    fun create(metalLayer: COpaquePointer?, width: Int, height: Int): EngineSurface? {
        val gpu = IosSurfaces.create(metalLayer, width, height, emptySet()) ?: return null
        return EngineSurface(gpu)
    }

    actual fun lastCreateError(): String = IosSurfaces.lastCreateError()
}
