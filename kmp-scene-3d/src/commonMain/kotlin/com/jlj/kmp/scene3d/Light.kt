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
    var castShadows: Boolean = false,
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
    var castShadows: Boolean = false,
)

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 聚光（ADR 0007）；[direction] 为锥轴方向。
 */
class SpotLight(
    var position: Vec3 = Vec3(0f, 2f, 0f),
    var direction: Vec3 = Vec3(0f, -1f, 0f).normalized(),
    var color: Vec3 = Vec3(1f, 1f, 1f),
    var intensity: Float = 1f,
    var range: Float = 12f,
    var innerConeRadians: Float = 0.3f,
    var outerConeRadians: Float = 0.6f,
    var castShadows: Boolean = false,
)

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 环境 / IBL（ADR 0007）：预过滤贴图字节可选；无则退回纯色 ambient。
 */
class Environment(
    var color: Vec3 = Vec3(0.15f, 0.15f, 0.18f),
    var intensity: Float = 1f,
    var rotationRadians: Float = 0f,
    /** 预过滤 specular 立方体（6×RGBA16 或 RGBA8 面）；null = 无 IBL。 */
    var specularCubeFacesRgba: Array<ByteArray>? = null,
    var specularSize: Int = 0,
    /** 漫反射 irradiance（可用 SH 或小 cube）；null 时用 [color]。 */
    var irradianceRgb: FloatArray? = null,
) {
    companion object {
        /** 默认 studio：冷灰天空 + 暖地板 irradiance SH 近似（L0）。 */
        fun studio(
            intensity: Float = 1f,
            rotationRadians: Float = 0f,
        ): Environment = Environment(
            color = Vec3(0.18f, 0.19f, 0.22f),
            intensity = intensity,
            rotationRadians = rotationRadians,
            irradianceRgb = floatArrayOf(0.22f, 0.21f, 0.20f),
        )
    }
}
