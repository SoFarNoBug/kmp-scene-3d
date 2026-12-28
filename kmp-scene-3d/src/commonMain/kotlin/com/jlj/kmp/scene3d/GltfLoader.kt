package com.jlj.kmp.scene3d

/**
 * Extension seam for future `kmp-gltf` (or host) loaders.
 * This package ships [NoOpGltfLoader] only — no glTF parse in 0.1.
 */
interface GltfLoader {
    /**
     * Load glTF/GLB bytes into [scene] (append nodes).
     * @return true if something was appended
     */
    fun loadInto(scene: Scene, bytes: ByteArray): Boolean
}

/** Placeholder loader — always returns false. */
object NoOpGltfLoader : GltfLoader {
    override fun loadInto(scene: Scene, bytes: ByteArray): Boolean = false
}
