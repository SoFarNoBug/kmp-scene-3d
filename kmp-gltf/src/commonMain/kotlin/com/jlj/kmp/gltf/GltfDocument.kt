package com.jlj.kmp.gltf

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: glTF/GLB 中间 IR（ADR 0006）。
 * 几何为局部空间；世界矩阵烘焙与切线生成在引擎桥包。
 */
data class GltfDocument(
    val defaultScene: Int,
    val scenes: List<GltfScene>,
    val nodes: List<GltfNode>,
    val meshes: List<GltfMesh>,
    val materials: List<GltfMaterial>,
    val images: List<GltfImage>,
) {
    companion object {
        /** 解析嵌入 JSON+BIN 的 `.glb`。失败抛 [GltfException]。 */
        fun parse(bytes: ByteArray): GltfDocument = GltfGlbParser.parse(bytes)
    }
}

data class GltfScene(
    val name: String,
    val nodes: List<Int>,
)

data class GltfNode(
    val name: String,
    val children: List<Int>,
    /** mesh 下标；无则 -1。 */
    val mesh: Int,
    /** 局部 TRS，列主序 4×4。 */
    val matrix: FloatArray,
)

data class GltfMesh(
    val name: String,
    val primitives: List<GltfPrimitive>,
)

data class GltfPrimitive(
    val positions: FloatArray,
    val normals: FloatArray,
    val uvs: FloatArray,
    /** VEC4 切线 xyz + w；null 由桥包生成。 */
    val tangents: FloatArray?,
    val indices: IntArray,
    /** 材质下标；无则 -1。 */
    val material: Int,
)

data class GltfMaterial(
    val name: String,
    val baseColorFactor: FloatArray = floatArrayOf(1f, 1f, 1f, 1f),
    val metallic: Float = 1f,
    val roughness: Float = 1f,
    /** 指向 [GltfDocument.images] 的下标；无则 -1。 */
    val baseColorImage: Int = -1,
    /** 指向 [GltfDocument.images] 的下标；无则 -1。 */
    val normalImage: Int = -1,
    /** glTF `doubleSided`；true 时片元翻背向法线。 */
    val doubleSided: Boolean = false,
)

data class GltfImage(
    val width: Int,
    val height: Int,
    /** RGBA8888 行优先。 */
    val rgba: ByteArray,
)
