@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.surface.OhosSurfaces
import kotlinx.cinterop.COpaquePointer

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: Ohos EngineSurfaces → OhosSurfaces.create(OHNativeWindow*)。
 */
actual object EngineSurfaces {
    fun create(nativeWindow: COpaquePointer?, width: Int, height: Int): EngineSurface? {
        val gpu = OhosSurfaces.create(nativeWindow, width, height, emptySet()) ?: return null
        return EngineSurface(gpu)
    }

    actual fun lastCreateError(): String = OhosSurfaces.lastCreateError()
}
