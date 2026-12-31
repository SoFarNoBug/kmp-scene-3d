package com.jlj.kmp.scene3d

internal actual fun <T> gpuRunBlocking(block: suspend () -> T): T =
    throw IllegalStateException("H5 has no blocking readback; use the suspend API (Buffer.mapReadSuspend)")
