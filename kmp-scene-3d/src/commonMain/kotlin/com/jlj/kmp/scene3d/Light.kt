package com.jlj.kmp.scene3d

/** Directional light; [direction] is the vector the light travels (from light toward scene). */
class DirectionalLight(
    var direction: Vec3 = Vec3(0f, -1f, -0.3f).normalized(),
    var color: Vec3 = Vec3(1f, 1f, 1f),
    var intensity: Float = 1f,
)

/** Environment / IBL placeholder — solid color boosts ambient in MVP. */
class Environment(
    var color: Vec3 = Vec3(0.15f, 0.15f, 0.18f),
)
