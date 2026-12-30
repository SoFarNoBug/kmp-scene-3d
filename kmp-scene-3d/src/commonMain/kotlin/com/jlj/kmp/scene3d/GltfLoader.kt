package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 将 glTF 载入 [Scene] 失败时抛出（ADR 0006）。
 */
class GltfLoadException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * [IrGltfLoader] 加载选项（ADR 0006 · v1 烘焙扁平）。
 *
 * @param bakeWorldTransforms true（默认）：节点世界矩阵烘进顶点，挂到单一 `gltf-root`。
 *   false 暂不支持（抛 [GltfLoadException]）；保留场景图留给动画波。
 * @param skipOutlineMaterials true（默认）：跳过名为 `outline` 的描边壳（Tokyo 等）。
 */
data class GltfLoadOptions(
    val bakeWorldTransforms: Boolean = true,
    val skipOutlineMaterials: Boolean = true,
)

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: `kmp-scene-3d-gltf`（或宿主）加载器扩展缝。
 * 核只带 [NoOpGltfLoader]；真解析在桥包。
 */
interface GltfLoader {
    /**
     * 将 glTF/GLB 字节载入 [scene]（追加节点）。
     * @throws GltfLoadException 失败时抛出（禁止静默空几何）
     */
    fun loadInto(scene: Scene, bytes: ByteArray, options: GltfLoadOptions = GltfLoadOptions())
}

/** 占位实现——始终抛错（未接线）。 */
object NoOpGltfLoader : GltfLoader {
    override fun loadInto(scene: Scene, bytes: ByteArray, options: GltfLoadOptions) {
        throw GltfLoadException("NoOpGltfLoader: add dependency on kmp-scene-3d-gltf and use IrGltfLoader")
    }
}
