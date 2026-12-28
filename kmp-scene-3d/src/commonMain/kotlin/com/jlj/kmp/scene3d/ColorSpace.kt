package com.jlj.kmp.scene3d

/**
 * Color-space policy for PBR sampling / lighting / present.
 * Default [SrgbPbr]: albedo treated as sRGB intent, lighting linear, present prefers sRGB swap when available.
 */
enum class ColorSpace {
    /** Default PBR convention (sRGB albedo intent + linear lighting). */
    SrgbPbr,

    /** Force non-sRGB / linear-only path (no sRGB decode assumption). */
    LinearNonSrgb,
}
