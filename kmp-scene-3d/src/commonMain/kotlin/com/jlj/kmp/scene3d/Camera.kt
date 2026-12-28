package com.jlj.kmp.scene3d

import kotlin.math.PI

/** Perspective camera; world is right-handed Y-up. */
class PerspectiveCamera(
    var position: Vec3 = Vec3(0f, 1.5f, 4f),
    var target: Vec3 = Vec3.ZERO,
    var up: Vec3 = Vec3.UP,
    var fovyRadians: Float = (45f * PI / 180.0).toFloat(),
    var near: Float = 0.1f,
    var far: Float = 100f,
) {
    fun viewMatrix(): Mat4 = Mat4.lookAt(position, target, up)

    fun projectionMatrix(aspect: Float): Mat4 =
        Mat4.perspective(fovyRadians, aspect, near, far)

    fun viewProjectionMatrix(aspect: Float): Mat4 =
        projectionMatrix(aspect).multiply(viewMatrix())
}
