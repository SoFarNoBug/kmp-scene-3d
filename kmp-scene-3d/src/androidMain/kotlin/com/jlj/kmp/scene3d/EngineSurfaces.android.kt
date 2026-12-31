package com.jlj.kmp.scene3d

import android.util.Log
import android.view.Surface
import com.jlj.kmp.wgpu.surface.AndroidSurfaces

/**
 * Android EngineSurfaces → AndroidSurfaces.createCanvasContext + 0.9 设备（suspend）。
 */
actual object EngineSurfaces {
    private var lastError: String = ""
    actual fun lastCreateError(): String = lastError

    suspend fun create(surface: Surface, width: Int, height: Int): EngineSurface? {
        return try {
            val w = width.coerceAtLeast(1)
            val h = height.coerceAtLeast(1)
            val ctx = AndroidSurfaces.createCanvasContext(surface, w, h)
            val es = createEngineSurface(ctx)
            if (es == null) lastError = "createEngineSurface: no GPU adapter"
            else Log.i("kmp-scene-3d", "EngineSurfaces.create ok ${w}x$h")
            es
        } catch (t: Throwable) {
            lastError = t.message ?: t.toString()
            null
        }
    }
}
