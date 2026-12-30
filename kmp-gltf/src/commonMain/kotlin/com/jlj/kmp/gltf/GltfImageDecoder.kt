package com.jlj.kmp.gltf

import kotlin.concurrent.Volatile

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 压缩贴图字节 → RGBA（ADR 0006）。宿主可 [GltfImageDecoders.setDefault] 覆盖。
 */
fun interface GltfImageDecoder {
    /**
     * @param mimeType 如 `image/png` / `image/jpeg`
     * @throws GltfException 不支持或解码失败
     */
    fun decode(mimeType: String, bytes: ByteArray): GltfImage
}

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 全局默认解码器槽；未 set 则用平台 Default。
 */
object GltfImageDecoders {
    @Volatile
    private var _override: GltfImageDecoder? = null

    fun setDefault(decoder: GltfImageDecoder?) {
        _override = decoder
    }

    fun get(): GltfImageDecoder = _override ?: platformDefaultGltfImageDecoder()
}

internal expect fun platformDefaultGltfImageDecoder(): GltfImageDecoder
