package com.jlj.kmp.gltf

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: glTF/GLB 解析或贴图解码失败的类型化异常（ADR 0006）。
 */
class GltfException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
