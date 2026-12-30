package com.jlj.kmp.scene3d.gltf

import com.jlj.kmp.scene3d.DecodedTexture
import com.jlj.kmp.scene3d.GltfLoadException
import com.jlj.kmp.scene3d.Ktx2Decoder

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: KTX2 解码（ADR 0007）。无超压缩 RGBA8 走纯 Kotlin；supercompression≠0 走平台 Basis 路径。
 */
object Ktx2BasisDecoder : Ktx2Decoder {
    private val KTX2_MAGIC = byteArrayOf(
        0xAB.toByte(), 0x4B, 0x54, 0x58, 0x20, 0x32, 0x30, 0xBB.toByte(), 0x0D, 0x0A, 0x1A, 0x0A,
    )

    /** VkFormat R8G8B8A8_UNORM / SRGB。 */
    private const val VK_R8G8B8A8_UNORM: Int = 37
    private const val VK_R8G8B8A8_SRGB: Int = 43

    override fun decode(bytes: ByteArray): DecodedTexture {
        if (bytes.size < 80 || !bytes.copyOfRange(0, KTX2_MAGIC.size).contentEquals(KTX2_MAGIC)) {
            throw GltfLoadException("Ktx2BasisDecoder: not a KTX2 file")
        }
        val vkFormat = u32(bytes, 12)
        val pixelWidth = u32(bytes, 20)
        val pixelHeight = u32(bytes, 24)
        val levelCount = u32(bytes, 40).coerceAtLeast(1)
        val supercompression = u32(bytes, 44)
        if (pixelWidth < 1 || pixelHeight < 1) {
            throw GltfLoadException("Ktx2BasisDecoder: bad dimensions")
        }
        if (supercompression != 0) {
            return decodeBasisSupercompressedKtx2(bytes)
        }
        if (vkFormat != VK_R8G8B8A8_UNORM && vkFormat != VK_R8G8B8A8_SRGB) {
            throw GltfLoadException(
                "Ktx2BasisDecoder: unsupported vkFormat=$vkFormat (only uncompressed RGBA8)",
            )
        }
        // Level index starts at byte 80: each level = byteOffset(u64) + byteLength(u64) + uncompressedByteLength(u64)
        val levelIndexBase = 80
        val levelStride = 24
        if (bytes.size < levelIndexBase + levelStride) {
            throw GltfLoadException("Ktx2BasisDecoder: truncated level index")
        }
        val byteOffset = u64(bytes, levelIndexBase).toInt()
        val byteLength = u64(bytes, levelIndexBase + 8).toInt()
        val expected = pixelWidth * pixelHeight * 4
        if (byteOffset < 0 || byteLength < expected || byteOffset + expected > bytes.size) {
            throw GltfLoadException("Ktx2BasisDecoder: level0 out of range")
        }
        val rgba = bytes.copyOfRange(byteOffset, byteOffset + expected)
        // 忽略更高 mip（引擎侧可后续 generateMipmap）；levelCount 仅诊断。
        if (levelCount < 1) {
            throw GltfLoadException("Ktx2BasisDecoder: levelCount < 1")
        }
        return DecodedTexture(width = pixelWidth, height = pixelHeight, rgbaBytes = rgba)
    }

    private fun u32(b: ByteArray, at: Int): Int {
        val v0 = b[at].toInt() and 0xff
        val v1 = b[at + 1].toInt() and 0xff
        val v2 = b[at + 2].toInt() and 0xff
        val v3 = b[at + 3].toInt() and 0xff
        return v0 or (v1 shl 8) or (v2 shl 16) or (v3 shl 24)
    }

    private fun u64(b: ByteArray, at: Int): Long {
        var v = 0L
        for (i in 0 until 8) {
            v = v or ((b[at + i].toLong() and 0xffL) shl (8 * i))
        }
        return v
    }
}
