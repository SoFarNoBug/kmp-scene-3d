package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/28
 * @Author: sofarnobug
 * @Description: PBR 采样 / 光照 / Present 的色域策略。默认 [SrgbPbr]：albedo 按 sRGB 意图，光照线性，Present 优先 sRGB swap。
 */
enum class ColorSpace {
    /** 默认 PBR 约定（sRGB albedo 意图 + 线性光照）。 */
    SrgbPbr,

    /** 强制非 sRGB / 纯线性路径（不做 sRGB 解码假设）。 */
    LinearNonSrgb,
}
