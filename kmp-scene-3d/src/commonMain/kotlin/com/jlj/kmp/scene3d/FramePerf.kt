package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 约 1s 一窗的性能成绩单（ADR 0005）。frameMs 为提交段 CPU 墙钟均值，非 GPU 完成时间。
 */
data class FramePerfSample(
    val fps: Float,
    val frameMs: Float,
    val drawCalls: Int,
    val triangleApprox: Int,
    /**
     * GPU 完成时间（ms）。依赖 kmp-wgpu QuerySet；不可用时为 NaN（ADR 0007）。
     */
    val gpuMs: Float = Float.NaN,
)

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: Engine.perfListener；仅非空时引擎才统计并推送。
 */
fun interface FramePerfListener {
    fun onSample(sample: FramePerfSample)
}
