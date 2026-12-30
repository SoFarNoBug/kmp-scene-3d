package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: Metallic-Roughness PBR（ADR 0006 / 0007）。贴图 RGBA8；null 时 Renderer 用 1×1 默认。
 */

/** glTF 透明度模式（alphaMode）。 */
enum class AlphaMode {
    OPAQUE,
    MASK,
    BLEND,
}

class PhysicallyBasedMaterial(
    var baseColorFactor: FloatArray = floatArrayOf(1f, 1f, 1f, 1f),
    var metallic: Float = 0f,
    var roughness: Float = 0.5f,
    var baseColorTextureBytes: ByteArray? = null,
    var baseColorTextureWidth: Int = 0,
    var baseColorTextureHeight: Int = 0,
    var normalTextureBytes: ByteArray? = null,
    var normalTextureWidth: Int = 0,
    var normalTextureHeight: Int = 0,
    /** 金属度-粗糙度贴图（B=金属度，G=粗糙度）。 */
    var metallicRoughnessTextureBytes: ByteArray? = null,
    var metallicRoughnessTextureWidth: Int = 0,
    var metallicRoughnessTextureHeight: Int = 0,
    var occlusionTextureBytes: ByteArray? = null,
    var occlusionTextureWidth: Int = 0,
    var occlusionTextureHeight: Int = 0,
    var emissiveFactor: FloatArray = floatArrayOf(0f, 0f, 0f),
    var emissiveTextureBytes: ByteArray? = null,
    var emissiveTextureWidth: Int = 0,
    var emissiveTextureHeight: Int = 0,
    var alphaMode: AlphaMode = AlphaMode.OPAQUE,
    var alphaCutoff: Float = 0.5f,
    var doubleSided: Boolean = false,
) {
    init {
        require(baseColorFactor.size >= 4) { "baseColorFactor needs rgba" }
        require(emissiveFactor.size >= 3) { "emissiveFactor needs rgb" }
        metallic = metallic.coerceIn(0f, 1f)
        roughness = roughness.coerceIn(0.04f, 1f)
        alphaCutoff = alphaCutoff.coerceIn(0f, 1f)
    }
}
