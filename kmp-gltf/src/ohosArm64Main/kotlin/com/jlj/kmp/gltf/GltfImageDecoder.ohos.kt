package com.jlj.kmp.gltf

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: Ohos 默认：PNG 走 common 解码器。
 * JPEG：需要时由宿主 [GltfImageDecoders.setDefault] 注入 Image Kit（MinimalGlb 无贴图）。
 */
internal actual fun platformDefaultGltfImageDecoder(): GltfImageDecoder =
    GltfImageDecoder { mimeType, bytes ->
        when (mimeType.lowercase()) {
            "image/png" -> GltfPngDecoder.decode(bytes)
            "image/jpeg", "image/jpg" ->
                throw GltfException(
                    "Ohos default decoder has no JPEG; host must inject Image Kit decode",
                )
            else -> throw GltfException("Unsupported image mime: $mimeType")
        }
    }

internal actual fun inflateZlib(zlibBytes: ByteArray): ByteArray =
    GltfZlibTinyInflate.inflateZlib(zlibBytes)
