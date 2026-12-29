package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 宿主外驱 vsync（iOS CADisplayLink / Ohos 等）；[pulse] 由宿主每帧调用。
 */
class HostDrivenFramePump : FramePump {
    private var _onFrame: ((dtSecs: Float) -> Unit)? = null

    override fun start(onFrame: (dtSecs: Float) -> Unit) {
        _onFrame = onFrame
    }

    override fun stop() {
        _onFrame = null
    }

    fun pulse(dtSecs: Float) {
        _onFrame?.invoke(dtSecs.coerceAtLeast(0f))
    }
}
