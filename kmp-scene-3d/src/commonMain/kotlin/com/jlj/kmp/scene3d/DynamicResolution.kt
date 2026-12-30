package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 动态分辨率（ADR 0007）。scale∈(0,1]；掉帧时 Engine 可自动下调。
 */
class DynamicResolutionSettings(
    var enabled: Boolean = true,
    /** 相对 Surface 的内部渲染比例。 */
    var scale: Float = 1f,
    var minScale: Float = 0.5f,
    var maxScale: Float = 1f,
    /** 目标帧时（ms）；超过则降 scale。 */
    var targetFrameMs: Float = 16.7f,
) {
    fun clampScale() {
        scale = scale.coerceIn(minScale, maxScale)
    }

    /** 根据上一窗平均 frameMs 调一档。 */
    fun adapt(frameMs: Float) {
        if (!enabled) return
        when {
            frameMs > targetFrameMs * 1.25f -> scale = (scale * 0.9f).coerceAtLeast(minScale)
            frameMs < targetFrameMs * 0.85f -> scale = (scale * 1.05f).coerceAtMost(maxScale)
        }
        clampScale()
    }
}
