package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 阴影配置（ADR 0007）。Renderer 在 enabled 时走 shadow map 路径（依赖 kmp-wgpu 0.8）。
 */
class ShadowSettings(
    var enabled: Boolean = true,
    /** 方向光级联数（≥2）。 */
    var cascadeCount: Int = 3,
    var mapSize: Int = 1024,
    /** PCF 核半径（像素）。 */
    var pcfRadius: Float = 1.5f,
    var directionalEnabled: Boolean = true,
    var pointEnabled: Boolean = true,
    var spotEnabled: Boolean = true,
)
