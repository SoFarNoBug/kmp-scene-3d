package com.jlj.kmp.scene3d

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 引擎要帧的 vsync/时钟源；宿主可覆盖。仍由引擎在回调里渲染。
 */
interface FramePump {
    fun start(onFrame: (dtSecs: Float) -> Unit)
    fun stop()
}

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 默认固定步长泵（约 16ms）；Kuikly 等 UI 层应覆盖成真 vsync。
 */
class FixedStepFramePump(
    private val intervalMs: Long = 16L,
) : FramePump {
    private val _scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var _job: Job? = null

    override fun start(onFrame: (dtSecs: Float) -> Unit) {
        stop()
        _job = _scope.launch {
            var mark = TimeSource.Monotonic.markNow()
            while (isActive) {
                delay(intervalMs)
                val dt = mark.elapsedNow().inWholeNanoseconds / 1_000_000_000f
                mark = TimeSource.Monotonic.markNow()
                onFrame(dt.coerceAtLeast(0f))
            }
        }
    }

    override fun stop() {
        _job?.cancel()
        _job = null
    }

    fun destroy() {
        stop()
        _scope.cancel()
    }
}
