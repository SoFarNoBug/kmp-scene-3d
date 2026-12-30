package com.jlj.kmp.scene3d.gltf

import kotlin.math.sqrt

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: glTF 无 TANGENT 时的 Lengyel 式切线生成（ADR 0006）。
 * 每顶点输出 VEC4（xyz + 手性 w）。
 */
internal object TangentGen {
    fun generate(
        positions: FloatArray,
        normals: FloatArray,
        uvs: FloatArray,
        indices: IntArray,
    ): FloatArray {
        val vertCount = positions.size / 3
        val tan1 = FloatArray(vertCount * 3)
        val tan2 = FloatArray(vertCount * 3)
        var i = 0
        while (i + 2 < indices.size) {
            val i0 = indices[i]
            val i1 = indices[i + 1]
            val i2 = indices[i + 2]
            val x0 = positions[i0 * 3]; val y0 = positions[i0 * 3 + 1]; val z0 = positions[i0 * 3 + 2]
            val x1 = positions[i1 * 3]; val y1 = positions[i1 * 3 + 1]; val z1 = positions[i1 * 3 + 2]
            val x2 = positions[i2 * 3]; val y2 = positions[i2 * 3 + 1]; val z2 = positions[i2 * 3 + 2]
            val u0 = uvs[i0 * 2]; val v0 = uvs[i0 * 2 + 1]
            val u1 = uvs[i1 * 2]; val v1 = uvs[i1 * 2 + 1]
            val u2 = uvs[i2 * 2]; val v2 = uvs[i2 * 2 + 1]
            val dx1 = x1 - x0; val dy1 = y1 - y0; val dz1 = z1 - z0
            val dx2 = x2 - x0; val dy2 = y2 - y0; val dz2 = z2 - z0
            val du1 = u1 - u0; val dv1 = v1 - v0
            val du2 = u2 - u0; val dv2 = v2 - v0
            val det = du1 * dv2 - du2 * dv1
            val r = if (kotlin.math.abs(det) < 1e-8f) 1f else 1f / det
            val tx = (dv2 * dx1 - dv1 * dx2) * r
            val ty = (dv2 * dy1 - dv1 * dy2) * r
            val tz = (dv2 * dz1 - dv1 * dz2) * r
            val bx = (du1 * dx2 - du2 * dx1) * r
            val by = (du1 * dy2 - du2 * dy1) * r
            val bz = (du1 * dz2 - du2 * dz1) * r
            for (idx in intArrayOf(i0, i1, i2)) {
                tan1[idx * 3] += tx
                tan1[idx * 3 + 1] += ty
                tan1[idx * 3 + 2] += tz
                tan2[idx * 3] += bx
                tan2[idx * 3 + 1] += by
                tan2[idx * 3 + 2] += bz
            }
            i += 3
        }
        val out = FloatArray(vertCount * 4)
        for (v in 0 until vertCount) {
            val nx = normals[v * 3]; val ny = normals[v * 3 + 1]; val nz = normals[v * 3 + 2]
            var tx = tan1[v * 3]; var ty = tan1[v * 3 + 1]; var tz = tan1[v * 3 + 2]
            // Gram-Schmidt: T' = normalize(T - N * dot(N,T))
            val ndt = nx * tx + ny * ty + nz * tz
            tx -= nx * ndt; ty -= ny * ndt; tz -= nz * ndt
            val len = sqrt(tx * tx + ty * ty + tz * tz)
            if (len > 1e-8f) {
                tx /= len; ty /= len; tz /= len
            } else {
                // Fallback orthogonal to normal
                if (kotlin.math.abs(nx) < 0.9f) {
                    tx = 1f; ty = 0f; tz = 0f
                } else {
                    tx = 0f; ty = 1f; tz = 0f
                }
                val ndt2 = nx * tx + ny * ty + nz * tz
                tx -= nx * ndt2; ty -= ny * ndt2; tz -= nz * ndt2
                val len2 = sqrt(tx * tx + ty * ty + tz * tz)
                if (len2 > 1e-8f) {
                    tx /= len2; ty /= len2; tz /= len2
                }
            }
            val bx = tan2[v * 3]; val by = tan2[v * 3 + 1]; val bz = tan2[v * 3 + 2]
            // handedness: sign(dot(cross(N,T), B))
            val cx = ny * tz - nz * ty
            val cy = nz * tx - nx * tz
            val cz = nx * ty - ny * tx
            val w = if (cx * bx + cy * by + cz * bz < 0f) -1f else 1f
            out[v * 4] = tx
            out[v * 4 + 1] = ty
            out[v * 4 + 2] = tz
            out[v * 4 + 3] = w
        }
        return out
    }
}
