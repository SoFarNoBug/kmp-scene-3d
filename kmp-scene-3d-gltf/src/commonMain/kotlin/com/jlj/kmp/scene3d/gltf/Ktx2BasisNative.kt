package com.jlj.kmp.scene3d.gltf

import com.jlj.kmp.scene3d.DecodedTexture

/**
 * Platform path for Basis Universal supercompressed KTX2 (Wave 5 M0).
 * Android: JNI → libkmp_ktx2_native; other targets: loud [GltfLoadException].
 */
internal expect fun decodeBasisSupercompressedKtx2(bytes: ByteArray): DecodedTexture
