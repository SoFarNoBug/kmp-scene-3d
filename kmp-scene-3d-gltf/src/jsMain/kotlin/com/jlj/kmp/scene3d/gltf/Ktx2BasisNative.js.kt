package com.jlj.kmp.scene3d.gltf

import com.jlj.kmp.scene3d.DecodedTexture
import com.jlj.kmp.scene3d.GltfLoadException

internal actual fun decodeBasisSupercompressedKtx2(bytes: ByteArray): DecodedTexture {
    throw GltfLoadException("Basis supercompression not linked on this target")
}
