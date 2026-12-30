package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 后处理开关栈（ADR 0007）。Engine Present 在 enabled 时经 HDR 中间缓冲。
 */
class PostProcessSettings(
    var enabled: Boolean = true,
    var toneMap: ToneMap = ToneMap.ACES,
    var fxaa: Boolean = true,
    var bloom: Boolean = true,
    var bloomThreshold: Float = 1.0f,
    var bloomIntensity: Float = 0.4f,
    var exposure: Float = 0f,
    var contrast: Float = 1f,
    var saturation: Float = 1f,
)

enum class ToneMap {
    NONE,
    ACES,
    PBR_NEUTRAL,
}
