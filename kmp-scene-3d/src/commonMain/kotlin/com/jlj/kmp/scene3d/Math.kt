package com.jlj.kmp.scene3d

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * @CreateDate: 2026/12/28
 * @Author: sofarnobug
 * @Description: 三维向量；世界空间为右手 Y-up。
 */
data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: Vec3): Vec3 = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3): Vec3 = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float): Vec3 = Vec3(x * s, y * s, z * s)

    fun length(): Float = sqrt(x * x + y * y + z * z)

    fun normalized(): Vec3 {
        val len = length()
        return if (len < 1e-8f) this else Vec3(x / len, y / len, z / len)
    }

    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x,
    )

    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z

    companion object {
        val ZERO: Vec3 = Vec3()
        val UP: Vec3 = Vec3(0f, 1f, 0f)
        val ONE: Vec3 = Vec3(1f, 1f, 1f)
    }
}

/**
 * @CreateDate: 2026/12/28
 * @Author: sofarnobug
 * @Description: 列主序 4×4 矩阵（WebGPU / glTF 风格）；16 float，列 0…列 3。
 */
class Mat4(val m: FloatArray = identityArray()) {
    init {
        require(m.size == 16) { "Mat4 needs 16 floats" }
    }

    fun copy(): Mat4 = Mat4(m.copyOf())

    fun multiply(other: Mat4): Mat4 {
        val a = m
        val b = other.m
        val out = FloatArray(16)
        for (col in 0 until 4) {
            for (row in 0 until 4) {
                out[col * 4 + row] =
                    a[0 * 4 + row] * b[col * 4 + 0] +
                        a[1 * 4 + row] * b[col * 4 + 1] +
                        a[2 * 4 + row] * b[col * 4 + 2] +
                        a[3 * 4 + row] * b[col * 4 + 3]
            }
        }
        return Mat4(out)
    }

    /**
     * 法线矩阵：上 3×3（对齐 Holm transformNormals）。
     * glTF 加载已把非均匀缩放烘进顶点后，运行时多为旋转/平移；片元里会 normalize。
     */
    fun normalMatrix(): Mat4 {
        val out = identityArray()
        out[0] = m[0]; out[1] = m[1]; out[2] = m[2]
        out[4] = m[4]; out[5] = m[5]; out[6] = m[6]
        out[8] = m[8]; out[9] = m[9]; out[10] = m[10]
        return Mat4(out)
    }

    companion object {
        fun identity(): Mat4 = Mat4(identityArray())

        fun translation(t: Vec3): Mat4 {
            val out = identityArray()
            out[12] = t.x
            out[13] = t.y
            out[14] = t.z
            return Mat4(out)
        }

        fun scaling(s: Vec3): Mat4 {
            val out = identityArray()
            out[0] = s.x
            out[5] = s.y
            out[10] = s.z
            return Mat4(out)
        }

        /** XYZ 欧拉角（弧度）→ 旋转矩阵（Y-up）。 */
        fun rotationEulerYxz(rx: Float, ry: Float, rz: Float): Mat4 {
            val cx = cos(rx); val sx = sin(rx)
            val cy = cos(ry); val sy = sin(ry)
            val cz = cos(rz); val sz = sin(rz)
            // R = Rz * Ry * Rx（列主序）
            val out = identityArray()
            out[0] = cy * cz
            out[1] = cy * sz
            out[2] = -sy
            out[4] = sx * sy * cz - cx * sz
            out[5] = sx * sy * sz + cx * cz
            out[6] = sx * cy
            out[8] = cx * sy * cz + sx * sz
            out[9] = cx * sy * sz - sx * cz
            out[10] = cx * cy
            return Mat4(out)
        }

        fun trs(translation: Vec3, rotationEuler: Vec3, scale: Vec3): Mat4 {
            val t = translation(translation)
            val r = rotationEulerYxz(rotationEuler.x, rotationEuler.y, rotationEuler.z)
            val s = scaling(scale)
            return t.multiply(r.multiply(s))
        }

        fun lookAt(eye: Vec3, target: Vec3, up: Vec3 = Vec3.UP): Mat4 {
            val f = (target - eye).normalized()
            val s = f.cross(up.normalized()).normalized()
            val u = s.cross(f)
            val out = identityArray()
            // 列主序：列为 s、u、-f
            out[0] = s.x; out[1] = s.y; out[2] = s.z
            out[4] = u.x; out[5] = u.y; out[6] = u.z
            out[8] = -f.x; out[9] = -f.y; out[10] = -f.z
            out[12] = -s.dot(eye)
            out[13] = -u.dot(eye)
            out[14] = f.dot(eye)
            return Mat4(out)
        }

        /** 透视投影；[fovyRadians] 为垂直 FOV；裁剪 Z∈[0,1]（WebGPU）。 */
        fun perspective(fovyRadians: Float, aspect: Float, near: Float, far: Float): Mat4 {
            require(aspect > 0f && near > 0f && far > near)
            val f = 1f / tan(fovyRadians * 0.5f)
            val out = FloatArray(16)
            out[0] = f / aspect
            out[5] = f
            out[10] = far / (near - far)
            out[11] = -1f
            out[14] = (far * near) / (near - far)
            return Mat4(out)
        }

        /** 正交投影；裁剪 Z∈[0,1]（WebGPU）。 */
        fun ortho(
            left: Float,
            right: Float,
            bottom: Float,
            top: Float,
            near: Float,
            far: Float,
        ): Mat4 {
            require(right != left && top != bottom && far != near)
            val out = FloatArray(16)
            out[0] = 2f / (right - left)
            out[5] = 2f / (top - bottom)
            out[10] = 1f / (near - far)
            out[12] = -(right + left) / (right - left)
            out[13] = -(top + bottom) / (top - bottom)
            out[14] = near / (near - far)
            out[15] = 1f
            return Mat4(out)
        }

        private fun identityArray(): FloatArray = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f,
        )
    }
}
