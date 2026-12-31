package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.surface.JsSurfaces
import org.w3c.dom.HTMLCanvasElement

/**
 * H5 EngineSurfaces → JsSurfaces.createCanvasContext(canvas) + 0.9 wasm 设备（suspend）。
 */
actual object EngineSurfaces {
    private var lastError: String = ""
    actual fun lastCreateError(): String = lastError

    suspend fun create(canvas: HTMLCanvasElement, width: Int, height: Int): EngineSurface? {
        return try {
            val w = width.coerceAtLeast(1)
            val h = height.coerceAtLeast(1)
            val ctx = JsSurfaces.createCanvasContext(canvas, w, h)
            val es = createEngineSurface(ctx)
            if (es == null) lastError = "createEngineSurface: no GPU adapter"
            es
        } catch (t: Throwable) {
            lastError = t.message ?: t.toString()
            null
        }
    }
}
