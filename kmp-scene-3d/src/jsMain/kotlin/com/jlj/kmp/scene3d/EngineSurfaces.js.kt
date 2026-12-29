package com.jlj.kmp.scene3d

import com.jlj.kmp.wgpu.surface.JsSurfaces
import org.w3c.dom.HTMLCanvasElement

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: H5 EngineSurfaces → JsSurfaces.create（异步）。
 */
actual object EngineSurfaces {
    fun create(
        canvas: HTMLCanvasElement,
        width: Int,
        height: Int,
        onSuccess: (EngineSurface) -> Unit,
        onError: (String) -> Unit,
    ) {
        JsSurfaces.create(
            canvas = canvas,
            width = width,
            height = height,
            requiredFeatures = emptySet(),
            onSuccess = { gpu -> onSuccess(EngineSurface(gpu)) },
            onError = onError,
        )
    }

    actual fun lastCreateError(): String = ""
}
