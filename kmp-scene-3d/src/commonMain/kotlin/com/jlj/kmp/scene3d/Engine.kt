package com.jlj.kmp.scene3d

/**
 * Engine façade: owns default [Renderer] and color-space policy.
 * Does not own OS windows — host injects [com.jlj.kmp.wgpu.surface.GpuSurface].
 */
class Engine(
    var colorSpace: ColorSpace = ColorSpace.SrgbPbr,
    val renderer: Renderer = Renderer(),
) {
    fun createScene(
        ambient: Float = 0.08f,
        environment: Environment = Environment(),
    ): Scene = Scene(
        ambient = ambient,
        environment = environment,
        colorSpace = colorSpace,
    )
}
