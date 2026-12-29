package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 引擎离屏出图结果（公开类型，无 wgpu）。
 */
class EngineImage(
    val width: Int,
    val height: Int,
    val rgbaBytes: ByteArray,
)
