package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 视锥剔除 / LOD / 实例化（ADR 0007）。
 */

/** 轴对齐包围盒（世界空间）。 */
data class Aabb(
    val min: Vec3,
    val max: Vec3,
) {
    fun center(): Vec3 = Vec3(
        (min.x + max.x) * 0.5f,
        (min.y + max.y) * 0.5f,
        (min.z + max.z) * 0.5f,
    )

    fun radius(): Float {
        val dx = max.x - min.x
        val dy = max.y - min.y
        val dz = max.z - min.z
        return kotlin.math.sqrt(dx * dx + dy * dy + dz * dz) * 0.5f
    }
}

object FrustumCuller {
    /**
     * 粗筛：用相机位置与 far 的球；精细平面裁剪可后补。
     * @return true = 可能可见，应绘制
     */
    fun isVisible(camera: PerspectiveCamera, world: Mat4, localRadius: Float = 0.75f): Boolean {
        val wx = world.m[12]
        val wy = world.m[13]
        val wz = world.m[14]
        val dx = wx - camera.position.x
        val dy = wy - camera.position.y
        val dz = wz - camera.position.z
        val dist = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
        return dist - localRadius < camera.far
    }
}

/**
 * 网格 LOD：按与相机距离选 [Mesh] 档。
 * levels[0] 为最高精度。
 */
class MeshLod(
    val levels: List<Mesh>,
    val switchDistances: FloatArray,
) {
    init {
        require(levels.isNotEmpty())
        require(switchDistances.size == levels.size - 1 || levels.size == 1)
    }

    fun select(distance: Float): Mesh {
        if (levels.size == 1) return levels[0]
        for (i in switchDistances.indices) {
            if (distance < switchDistances[i]) return levels[i]
        }
        return levels.last()
    }
}

/**
 * 实例化绘制描述：同一 mesh/material，多份世界矩阵。
 * 供 Renderer 实例化绘制消费。
 */
class MeshInstanceBatch(
    val mesh: Mesh,
    val material: PhysicallyBasedMaterial,
    /** 每实例 16 float 列主世界矩阵，紧密排列。 */
    val worldMatrices: FloatArray,
) {
    val instanceCount: Int get() = worldMatrices.size / 16
}
