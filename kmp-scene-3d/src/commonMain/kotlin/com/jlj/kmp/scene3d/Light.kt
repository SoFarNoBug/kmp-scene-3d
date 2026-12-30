package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 方向光；[direction] 为光线行进方向（从光源指向场景）。
 */
class DirectionalLight(
    var direction: Vec3 = Vec3(0f, -1f, -0.3f).normalized(),
    var color: Vec3 = Vec3(1f, 1f, 1f),
    var intensity: Float = 1f,
)

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 点光（距离衰减，ADR 0006）。[range] ≤ 0 表示极大有效范围。
 */
class PointLight(
    var position: Vec3 = Vec3.ZERO,
    var color: Vec3 = Vec3(1f, 1f, 1f),
    var intensity: Float = 1f,
    var range: Float = 10f,
)

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 环境光 / IBL 占位——纯色抬 ambient（预过滤 IBL 后置）。
 */
class Environment(
    var color: Vec3 = Vec3(0.15f, 0.15f, 0.18f),
)
