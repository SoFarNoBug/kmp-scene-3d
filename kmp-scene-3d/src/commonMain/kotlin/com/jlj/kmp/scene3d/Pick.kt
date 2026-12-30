package com.jlj.kmp.scene3d

import kotlin.math.sqrt

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 视口拾取（ADR 0007）；不依赖物理引擎。
 */
data class Ray(
    val origin: Vec3,
    val direction: Vec3,
)

data class PickHit(
    val node: Node,
    val distance: Float,
    val worldPoint: Vec3,
)

object Picker {
    /**
     * 屏幕像素 → 世界射线（NDC y 上为正）。
     * [viewportX]/[viewportY] 相对 Surface 左上；[height] 用于翻转 y。
     */
    fun screenRay(
        camera: PerspectiveCamera,
        viewportX: Float,
        viewportY: Float,
        width: Float,
        height: Float,
    ): Ray {
        val aspect = if (height > 0f) width / height else 1f
        val ndcX = (viewportX / width) * 2f - 1f
        val ndcY = 1f - (viewportY / height) * 2f
        val invVp = invert(camera.viewProjectionMatrix(aspect))
        val near = transformPoint(invVp, Vec3(ndcX, ndcY, -1f))
        val far = transformPoint(invVp, Vec3(ndcX, ndcY, 1f))
        val dir = Vec3(far.x - near.x, far.y - near.y, far.z - near.z).normalized()
        return Ray(near, dir)
    }

    /** 返回最近命中；无命中 null。AABB 近似（mesh 局部 ±0.5 盒 × 世界矩阵）。 */
    fun pickClosest(scene: Scene, ray: Ray): PickHit? {
        var best: PickHit? = null
        scene.forEachRenderable { node, world ->
            val hit = intersectAabb(ray, world) ?: return@forEachRenderable
            if (best == null || hit.distance < best!!.distance) {
                best = PickHit(node, hit.distance, hit.worldPoint)
            }
        }
        return best
    }

    private data class Seg(val distance: Float, val worldPoint: Vec3)

    private fun intersectAabb(ray: Ray, world: Mat4): Seg? {
        // 局部单位盒 [-0.5,0.5]^3 经世界矩阵；本地空间 slab 做 OBB 射线测试
        val inv = invert(world)
        val o = transformPoint(inv, ray.origin)
        val dWorld = Vec3(
            ray.origin.x + ray.direction.x,
            ray.origin.y + ray.direction.y,
            ray.origin.z + ray.direction.z,
        )
        val dLocal = transformPoint(inv, dWorld)
        val dir = Vec3(dLocal.x - o.x, dLocal.y - o.y, dLocal.z - o.z)
        val len = sqrt(dir.x * dir.x + dir.y * dir.y + dir.z * dir.z).coerceAtLeast(1e-8f)
        val dx = dir.x / len
        val dy = dir.y / len
        val dz = dir.z / len

        var tMin = -1e9f
        var tMax = 1e9f
        fun slab(oComp: Float, dComp: Float) {
            if (kotlin.math.abs(dComp) < 1e-8f) {
                if (oComp < -0.5f || oComp > 0.5f) {
                    tMin = 1e9f
                    tMax = -1e9f
                }
                return
            }
            var t1 = (-0.5f - oComp) / dComp
            var t2 = (0.5f - oComp) / dComp
            if (t1 > t2) {
                val tmp = t1; t1 = t2; t2 = tmp
            }
            tMin = maxOf(tMin, t1)
            tMax = minOf(tMax, t2)
        }
        slab(o.x, dx); slab(o.y, dy); slab(o.z, dz)
        if (tMax < tMin || tMax < 0f) return null
        val t = if (tMin >= 0f) tMin else tMax
        if (t < 0f) return null
        val wp = Vec3(
            ray.origin.x + ray.direction.x * t,
            ray.origin.y + ray.direction.y * t,
            ray.origin.z + ray.direction.z * t,
        )
        return Seg(t, wp)
    }

    private fun transformPoint(m: Mat4, p: Vec3): Vec3 {
        val a = m.m
        val x = a[0] * p.x + a[4] * p.y + a[8] * p.z + a[12]
        val y = a[1] * p.x + a[5] * p.y + a[9] * p.z + a[13]
        val z = a[2] * p.x + a[6] * p.y + a[10] * p.z + a[14]
        val w = a[3] * p.x + a[7] * p.y + a[11] * p.z + a[15]
        val iw = if (kotlin.math.abs(w) > 1e-8f) 1f / w else 1f
        return Vec3(x * iw, y * iw, z * iw)
    }

    /** 简易 4×4 逆（列主）。失败时返回单位阵。 */
    private fun invert(m: Mat4): Mat4 {
        val a = m.m
        val inv = FloatArray(16)
        inv[0] = a[5] * a[10] * a[15] - a[5] * a[11] * a[14] - a[9] * a[6] * a[15] +
            a[9] * a[7] * a[14] + a[13] * a[6] * a[11] - a[13] * a[7] * a[10]
        inv[4] = -a[4] * a[10] * a[15] + a[4] * a[11] * a[14] + a[8] * a[6] * a[15] -
            a[8] * a[7] * a[14] - a[12] * a[6] * a[11] + a[12] * a[7] * a[10]
        inv[8] = a[4] * a[9] * a[15] - a[4] * a[11] * a[13] - a[8] * a[5] * a[15] +
            a[8] * a[7] * a[13] + a[12] * a[5] * a[11] - a[12] * a[7] * a[9]
        inv[12] = -a[4] * a[9] * a[14] + a[4] * a[10] * a[13] + a[8] * a[5] * a[14] -
            a[8] * a[6] * a[13] - a[12] * a[5] * a[10] + a[12] * a[6] * a[9]
        inv[1] = -a[1] * a[10] * a[15] + a[1] * a[11] * a[14] + a[9] * a[2] * a[15] -
            a[9] * a[3] * a[14] - a[13] * a[2] * a[11] + a[13] * a[3] * a[10]
        inv[5] = a[0] * a[10] * a[15] - a[0] * a[11] * a[14] - a[8] * a[2] * a[15] +
            a[8] * a[3] * a[14] + a[12] * a[2] * a[11] - a[12] * a[3] * a[10]
        inv[9] = -a[0] * a[9] * a[15] + a[0] * a[11] * a[13] + a[8] * a[1] * a[15] -
            a[8] * a[3] * a[13] - a[12] * a[1] * a[11] + a[12] * a[3] * a[9]
        inv[13] = a[0] * a[9] * a[14] - a[0] * a[10] * a[13] - a[8] * a[1] * a[14] +
            a[8] * a[2] * a[13] + a[12] * a[1] * a[10] - a[12] * a[2] * a[9]
        inv[2] = a[1] * a[6] * a[15] - a[1] * a[7] * a[14] - a[5] * a[2] * a[15] +
            a[5] * a[3] * a[14] + a[13] * a[2] * a[7] - a[13] * a[3] * a[6]
        inv[6] = -a[0] * a[6] * a[15] + a[0] * a[7] * a[14] + a[4] * a[2] * a[15] -
            a[4] * a[3] * a[14] - a[12] * a[2] * a[7] + a[12] * a[3] * a[6]
        inv[10] = a[0] * a[5] * a[15] - a[0] * a[7] * a[13] - a[4] * a[1] * a[15] +
            a[4] * a[3] * a[13] + a[12] * a[1] * a[7] - a[12] * a[3] * a[5]
        inv[14] = -a[0] * a[5] * a[14] + a[0] * a[6] * a[13] + a[4] * a[1] * a[14] -
            a[4] * a[2] * a[13] - a[12] * a[1] * a[6] + a[12] * a[2] * a[5]
        inv[3] = -a[1] * a[6] * a[11] + a[1] * a[7] * a[10] + a[5] * a[2] * a[11] -
            a[5] * a[3] * a[10] - a[9] * a[2] * a[7] + a[9] * a[3] * a[6]
        inv[7] = a[0] * a[6] * a[11] - a[0] * a[7] * a[10] - a[4] * a[2] * a[11] +
            a[4] * a[3] * a[10] + a[8] * a[2] * a[7] - a[8] * a[3] * a[6]
        inv[11] = -a[0] * a[5] * a[11] + a[0] * a[7] * a[9] + a[4] * a[1] * a[11] -
            a[4] * a[3] * a[9] - a[8] * a[1] * a[7] + a[8] * a[3] * a[5]
        inv[15] = a[0] * a[5] * a[10] - a[0] * a[6] * a[9] - a[4] * a[1] * a[10] +
            a[4] * a[2] * a[9] + a[8] * a[1] * a[6] - a[8] * a[2] * a[5]
        var det = a[0] * inv[0] + a[1] * inv[4] + a[2] * inv[8] + a[3] * inv[12]
        if (kotlin.math.abs(det) < 1e-12f) return Mat4.identity()
        det = 1f / det
        for (i in 0 until 16) inv[i] *= det
        return Mat4(inv)
    }
}
