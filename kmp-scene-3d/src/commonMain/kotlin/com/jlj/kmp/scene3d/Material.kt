package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: Metallic-Roughness PBR 子集（ADR 0003 / 0006）。
 * 贴图像素为 RGBA8；null 时 Renderer 使用 1×1 默认贴图。
 */
class PhysicallyBasedMaterial(
    var baseColorFactor: FloatArray = floatArrayOf(1f, 1f, 1f, 1f),
    var metallic: Float = 0f,
    var roughness: Float = 0.5f,
    /** baseColor 贴图 RGBA 字节；null = 默认白。 */
    var baseColorTextureBytes: ByteArray? = null,
    var baseColorTextureWidth: Int = 0,
    var baseColorTextureHeight: Int = 0,
    /** 法线贴图 RGBA 字节；null = 平坦法线。 */
    var normalTextureBytes: ByteArray? = null,
    var normalTextureWidth: Int = 0,
    var normalTextureHeight: Int = 0,
    /** glTF doubleSided：片元翻背向法线。 */
    var doubleSided: Boolean = false,
) {
    init {
        require(baseColorFactor.size >= 4) { "baseColorFactor needs rgba" }
        metallic = metallic.coerceIn(0f, 1f)
        roughness = roughness.coerceIn(0.04f, 1f)
    }
}
