package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: CPU 侧网格：交错顶点 + 索引。
 * 非蒙皮：pos3 + nrm3 + uv2 + tangent4 = 12 float（ADR 0006）。
 * 蒙皮：再接 joints4 + weights4 = 20 float（ADR 0007）。
 */
class Mesh(
    val vertexInterleaved: FloatArray,
    val indices: IntArray,
    /** true 时每顶点 [FLOATS_PER_SKINNED_VERTEX] float。 */
    val skinned: Boolean = false,
) {
    val floatsPerVertex: Int get() = if (skinned) FLOATS_PER_SKINNED_VERTEX else FLOATS_PER_VERTEX
    val vertexCount: Int get() = vertexInterleaved.size / floatsPerVertex
    val indexCount: Int get() = indices.size
    val strideBytes: Long get() = floatsPerVertex * 4L

    init {
        require(vertexInterleaved.size % floatsPerVertex == 0) {
            "vertexInterleaved size ${vertexInterleaved.size} not divisible by $floatsPerVertex"
        }
    }

    companion object {
        const val FLOATS_PER_VERTEX: Int = 12
        const val FLOATS_PER_SKINNED_VERTEX: Int = 20
        const val BYTES_PER_VERTEX: Int = FLOATS_PER_VERTEX * 4
        const val STRIDE_BYTES: Long = BYTES_PER_VERTEX.toLong()
    }
}

/** 原点居中的轴对齐长方体，尺寸 [width]×[height]×[depth]。 */
object CuboidGeometry {
    fun create(width: Float = 1f, height: Float = 1f, depth: Float = 1f): Mesh {
        val hx = width * 0.5f
        val hy = height * 0.5f
        val hz = depth * 0.5f
        val v = FloatArray(6 * 4 * Mesh.FLOATS_PER_VERTEX)
        var o = 0
        fun put(
            px: Float, py: Float, pz: Float,
            nx: Float, ny: Float, nz: Float,
            u: Float, vv: Float,
            tx: Float, ty: Float, tz: Float, tw: Float,
        ) {
            v[o++] = px; v[o++] = py; v[o++] = pz
            v[o++] = nx; v[o++] = ny; v[o++] = nz
            v[o++] = u; v[o++] = vv
            v[o++] = tx; v[o++] = ty; v[o++] = tz; v[o++] = tw
        }
        // +Z — tangent +X
        put(-hx, -hy, hz, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
        put(hx, -hy, hz, 0f, 0f, 1f, 1f, 0f, 1f, 0f, 0f, 1f)
        put(hx, hy, hz, 0f, 0f, 1f, 1f, 1f, 1f, 0f, 0f, 1f)
        put(-hx, hy, hz, 0f, 0f, 1f, 0f, 1f, 1f, 0f, 0f, 1f)
        // -Z — tangent -X
        put(hx, -hy, -hz, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, 1f)
        put(-hx, -hy, -hz, 0f, 0f, -1f, 1f, 0f, -1f, 0f, 0f, 1f)
        put(-hx, hy, -hz, 0f, 0f, -1f, 1f, 1f, -1f, 0f, 0f, 1f)
        put(hx, hy, -hz, 0f, 0f, -1f, 0f, 1f, -1f, 0f, 0f, 1f)
        // +X — tangent -Z
        put(hx, -hy, hz, 1f, 0f, 0f, 0f, 0f, 0f, 0f, -1f, 1f)
        put(hx, -hy, -hz, 1f, 0f, 0f, 1f, 0f, 0f, 0f, -1f, 1f)
        put(hx, hy, -hz, 1f, 0f, 0f, 1f, 1f, 0f, 0f, -1f, 1f)
        put(hx, hy, hz, 1f, 0f, 0f, 0f, 1f, 0f, 0f, -1f, 1f)
        // -X — tangent +Z
        put(-hx, -hy, -hz, -1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f)
        put(-hx, -hy, hz, -1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 1f)
        put(-hx, hy, hz, -1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 1f)
        put(-hx, hy, -hz, -1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f)
        // +Y — tangent +X
        put(-hx, hy, hz, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f)
        put(hx, hy, hz, 0f, 1f, 0f, 1f, 0f, 1f, 0f, 0f, 1f)
        put(hx, hy, -hz, 0f, 1f, 0f, 1f, 1f, 1f, 0f, 0f, 1f)
        put(-hx, hy, -hz, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f)
        // -Y — tangent +X
        put(-hx, -hy, -hz, 0f, -1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f)
        put(hx, -hy, -hz, 0f, -1f, 0f, 1f, 0f, 1f, 0f, 0f, 1f)
        put(hx, -hy, hz, 0f, -1f, 0f, 1f, 1f, 1f, 0f, 0f, 1f)
        put(-hx, -hy, hz, 0f, -1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f)

        val indices = IntArray(6 * 6)
        var ii = 0
        for (face in 0 until 6) {
            val b = face * 4
            indices[ii++] = b; indices[ii++] = b + 1; indices[ii++] = b + 2
            indices[ii++] = b; indices[ii++] = b + 2; indices[ii++] = b + 3
        }
        return Mesh(v, indices)
    }
}
