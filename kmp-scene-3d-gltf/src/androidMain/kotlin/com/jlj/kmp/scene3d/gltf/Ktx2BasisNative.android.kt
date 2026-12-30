package com.jlj.kmp.scene3d.gltf

import com.jlj.kmp.scene3d.DecodedTexture
import com.jlj.kmp.scene3d.GltfLoadException

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: Android JNI → libkmp_ktx2_native.so（Basis → RGBA8）。
 */
internal actual fun decodeBasisSupercompressedKtx2(bytes: ByteArray): DecodedTexture {
    return AndroidKtx2BasisNative.transcode(bytes)
}

internal object AndroidKtx2BasisNative {
    init {
        System.loadLibrary("kmp_ktx2_native")
    }

    fun transcode(bytes: ByteArray): DecodedTexture {
        if (bytes.isEmpty()) {
            throw GltfLoadException("Ktx2BasisDecoder: empty KTX2 buffer")
        }
        val packed = nativeTranscodeKtx2ToRgba(bytes)
            ?: throw GltfLoadException(
                "Ktx2BasisDecoder: native transcoder failed: ${nativeLastError()}",
            )
        if (packed.size < 8) {
            throw GltfLoadException("Ktx2BasisDecoder: native header truncated (${packed.size})")
        }
        val width = u32le(packed, 0)
        val height = u32le(packed, 4)
        if (width < 1 || height < 1) {
            throw GltfLoadException("Ktx2BasisDecoder: native bad dimensions ${width}x$height")
        }
        val expected = width.toLong() * height.toLong() * 4L
        if (expected > Int.MAX_VALUE || packed.size.toLong() != 8L + expected) {
            throw GltfLoadException(
                "Ktx2BasisDecoder: native RGBA size mismatch " +
                    "(got ${packed.size - 8}, want $expected for ${width}x$height)",
            )
        }
        val rgba = packed.copyOfRange(8, packed.size)
        return DecodedTexture(width = width, height = height, rgbaBytes = rgba)
    }

    private fun u32le(b: ByteArray, at: Int): Int {
        val v0 = b[at].toInt() and 0xff
        val v1 = b[at + 1].toInt() and 0xff
        val v2 = b[at + 2].toInt() and 0xff
        val v3 = b[at + 3].toInt() and 0xff
        return v0 or (v1 shl 8) or (v2 shl 16) or (v3 shl 24)
    }

    @JvmStatic
    private external fun nativeTranscodeKtx2ToRgba(bytes: ByteArray): ByteArray?

    @JvmStatic
    private external fun nativeLastError(): String
}
