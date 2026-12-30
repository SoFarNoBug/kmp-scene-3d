package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: KTX2 / Basis 解码入口（ADR 0007）。真解码在 `kmp-scene-3d-gltf`；核只持类型。
 */
data class DecodedTexture(
    val width: Int,
    val height: Int,
    val rgbaBytes: ByteArray,
    val mipCount: Int = 1,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DecodedTexture) return false
        return width == other.width && height == other.height &&
            mipCount == other.mipCount && rgbaBytes.contentEquals(other.rgbaBytes)
    }

    override fun hashCode(): Int {
        var r = width
        r = 31 * r + height
        r = 31 * r + mipCount
        r = 31 * r + rgbaBytes.contentHashCode()
        return r
    }
}

interface Ktx2Decoder {
    /**
     * 解码 KTX2（含 Basis UASTC/ETC1S）→ RGBA8 + mip。
     * @throws GltfLoadException 失败
     */
    fun decode(bytes: ByteArray): DecodedTexture
}

/** 核内占位：未接线桥包时抛错。 */
object NoOpKtx2Decoder : Ktx2Decoder {
    override fun decode(bytes: ByteArray): DecodedTexture {
        throw GltfLoadException("NoOpKtx2Decoder: use kmp-scene-3d-gltf Ktx2BasisDecoder")
    }
}
