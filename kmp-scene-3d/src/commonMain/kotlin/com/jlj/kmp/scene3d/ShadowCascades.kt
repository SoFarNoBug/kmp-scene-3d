package com.jlj.kmp.scene3d

import kotlin.math.abs

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 方向光 CSM 级联矩阵（≥2）；ortho 包络以相机焦点为中心，半径随级联递增。
 */
object ShadowCascades {
    const val MAX_CASCADES: Int = 4

    /**
     * @param lightDirection 光线行进方向（与 [DirectionalLight.direction] 一致）
     * @param focus 级联中心（通常为相机位置或注视点）
     * @param cascadeCount 级联数，钳到 [2, MAX_CASCADES]
     * @param maxRange 最远级联半宽（世界单位）
     */
    fun directionalViewProjs(
        lightDirection: Vec3,
        focus: Vec3,
        cascadeCount: Int,
        maxRange: Float = 24f,
    ): Array<Mat4> {
        val n = cascadeCount.coerceIn(2, MAX_CASCADES)
        val lightDir = lightDirection.normalized()
        val up = if (abs(lightDir.y) > 0.99f) Vec3(0f, 0f, 1f) else Vec3.UP
        val range = maxRange.coerceAtLeast(1f)
        return Array(n) { i ->
            val t = (i + 1).toFloat() / n.toFloat()
            val half = range * t
            val lightPos = focus - lightDir * (half * 2.5f + 2f)
            val view = Mat4.lookAt(lightPos, focus, up)
            val near = 0.05f
            val far = half * 5f + 4f
            val proj = Mat4.ortho(-half, half, -half, half, near, far)
            proj.multiply(view)
        }
    }
}
