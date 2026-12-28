package com.jlj.kmp.scene3d

/**
 * Metallic-roughness PBR subset (ADR 0003).
 * [baseColorTextureBytes] reserved for later RGBA8 upload; null = factor only.
 */
class PhysicallyBasedMaterial(
    var baseColorFactor: FloatArray = floatArrayOf(1f, 1f, 1f, 1f),
    var metallic: Float = 0f,
    var roughness: Float = 0.5f,
    var baseColorTextureBytes: ByteArray? = null,
) {
    init {
        require(baseColorFactor.size >= 4) { "baseColorFactor needs rgba" }
        metallic = metallic.coerceIn(0f, 1f)
        roughness = roughness.coerceIn(0.04f, 1f)
    }
}
