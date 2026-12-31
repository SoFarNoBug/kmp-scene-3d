@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.surface.IosSurfaces
import kotlinx.cinterop.COpaquePointer

/**
 * iOS EngineSurfaces → IosSurfaces.createCanvasContext(CAMetalLayer*) + 0.9 设备（suspend）。
 */
actual object EngineSurfaces {
    private var lastError: String = ""
    actual fun lastCreateError(): String = lastError

    suspend fun create(metalLayer: COpaquePointer?, width: Int, height: Int): EngineSurface? {
        return try {
            val w = width.coerceAtLeast(1)
            val h = height.coerceAtLeast(1)
            val ctx = IosSurfaces.createCanvasContext(metalLayer, w, h)
            val es = createEngineSurface(ctx)
            if (es == null) lastError = "createEngineSurface: no GPU adapter"
            es
        } catch (t: Throwable) {
            lastError = t.message ?: t.toString()
            null
        }
    }
}
