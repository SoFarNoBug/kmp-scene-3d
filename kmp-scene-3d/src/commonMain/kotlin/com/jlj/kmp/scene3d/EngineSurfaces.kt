package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 引擎建面工厂（expect）；各端 actual 调用 kmp-wgpu-surface，对外只返回 EngineSurface。
 */
expect object EngineSurfaces {
    fun lastCreateError(): String
}
