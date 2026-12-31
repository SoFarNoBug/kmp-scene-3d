package com.jlj.kmp.scene3d

import kotlinx.coroutines.runBlocking

internal actual fun <T> gpuRunBlocking(block: suspend () -> T): T = runBlocking { block() }
