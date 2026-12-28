package com.jlj.kmp.scene3d

/**
 * CPU-side mesh: interleaved vertices + indices.
 * Layout: pos3 + nrm3 + uv2 (8 floats / vertex, 32 bytes).
 */
class Mesh(
    val vertexInterleaved: FloatArray,
    val indices: IntArray,
) {
    val vertexCount: Int get() = vertexInterleaved.size / FLOATS_PER_VERTEX
    val indexCount: Int get() = indices.size

    companion object {
        const val FLOATS_PER_VERTEX: Int = 8
        const val BYTES_PER_VERTEX: Int = FLOATS_PER_VERTEX * 4
        const val STRIDE_BYTES: Long = BYTES_PER_VERTEX.toLong()
    }
}

/** Axis-aligned unit cuboid centered at origin (size [width]×[height]×[depth]). */
object CuboidGeometry {
    fun create(width: Float = 1f, height: Float = 1f, depth: Float = 1f): Mesh {
        val hx = width * 0.5f
        val hy = height * 0.5f
        val hz = depth * 0.5f
        // 6 faces × 4 verts; pos3 nrm3 uv2
        val v = FloatArray(6 * 4 * Mesh.FLOATS_PER_VERTEX)
        var o = 0
        fun put(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float, u: Float, vv: Float) {
            v[o++] = px; v[o++] = py; v[o++] = pz
            v[o++] = nx; v[o++] = ny; v[o++] = nz
            v[o++] = u; v[o++] = vv
        }
        // +Z
        put(-hx, -hy, hz, 0f, 0f, 1f, 0f, 0f)
        put(hx, -hy, hz, 0f, 0f, 1f, 1f, 0f)
        put(hx, hy, hz, 0f, 0f, 1f, 1f, 1f)
        put(-hx, hy, hz, 0f, 0f, 1f, 0f, 1f)
        // -Z
        put(hx, -hy, -hz, 0f, 0f, -1f, 0f, 0f)
        put(-hx, -hy, -hz, 0f, 0f, -1f, 1f, 0f)
        put(-hx, hy, -hz, 0f, 0f, -1f, 1f, 1f)
        put(hx, hy, -hz, 0f, 0f, -1f, 0f, 1f)
        // +X
        put(hx, -hy, hz, 1f, 0f, 0f, 0f, 0f)
        put(hx, -hy, -hz, 1f, 0f, 0f, 1f, 0f)
        put(hx, hy, -hz, 1f, 0f, 0f, 1f, 1f)
        put(hx, hy, hz, 1f, 0f, 0f, 0f, 1f)
        // -X
        put(-hx, -hy, -hz, -1f, 0f, 0f, 0f, 0f)
        put(-hx, -hy, hz, -1f, 0f, 0f, 1f, 0f)
        put(-hx, hy, hz, -1f, 0f, 0f, 1f, 1f)
        put(-hx, hy, -hz, -1f, 0f, 0f, 0f, 1f)
        // +Y
        put(-hx, hy, hz, 0f, 1f, 0f, 0f, 0f)
        put(hx, hy, hz, 0f, 1f, 0f, 1f, 0f)
        put(hx, hy, -hz, 0f, 1f, 0f, 1f, 1f)
        put(-hx, hy, -hz, 0f, 1f, 0f, 0f, 1f)
        // -Y
        put(-hx, -hy, -hz, 0f, -1f, 0f, 0f, 0f)
        put(hx, -hy, -hz, 0f, -1f, 0f, 1f, 0f)
        put(hx, -hy, hz, 0f, -1f, 0f, 1f, 1f)
        put(-hx, -hy, hz, 0f, -1f, 0f, 0f, 1f)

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
