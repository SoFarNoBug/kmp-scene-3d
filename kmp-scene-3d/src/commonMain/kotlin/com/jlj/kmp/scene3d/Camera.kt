package com.jlj.kmp.scene3d

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * @CreateDate: 2026/12/28
 * @Author: sofarnobug
 * @Description: 透视相机；世界坐标系右手 Y-up。
 */
class PerspectiveCamera(
    var position: Vec3 = Vec3(0f, 1.5f, 4f),
    var target: Vec3 = Vec3.ZERO,
    var up: Vec3 = Vec3.UP,
    var fovyRadians: Float = (45f * PI / 180.0).toFloat(),
    var near: Float = 0.1f,
    var far: Float = 100f,
    /** 物理曝光 EV（与后处理 tone map 打通；0 = 中性）。 */
    var exposureEv: Float = 0f,
) {
    fun viewMatrix(): Mat4 = Mat4.lookAt(position, target, up)

    fun projectionMatrix(aspect: Float): Mat4 =
        Mat4.perspective(fovyRadians, aspect, near, far)

    fun viewProjectionMatrix(aspect: Float): Mat4 =
        projectionMatrix(aspect).multiply(viewMatrix())
}

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 正交相机（ADR 0007）。
 */
class OrthographicCamera(
    var position: Vec3 = Vec3(0f, 1.5f, 4f),
    var target: Vec3 = Vec3.ZERO,
    var up: Vec3 = Vec3.UP,
    var left: Float = -2f,
    var right: Float = 2f,
    var bottom: Float = -2f,
    var top: Float = 2f,
    var near: Float = 0.1f,
    var far: Float = 100f,
) {
    fun viewMatrix(): Mat4 = Mat4.lookAt(position, target, up)

    fun projectionMatrix(): Mat4 =
        Mat4.ortho(left, right, bottom, top, near, far)

    fun viewProjectionMatrix(): Mat4 =
        projectionMatrix().multiply(viewMatrix())
}

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 轨道控制器（核内，ADR 0007）；由 UI 层接线触点。
 */
class OrbitController(
    var target: Vec3 = Vec3.ZERO,
    var distance: Float = 4f,
    var yawRadians: Float = 0f,
    var pitchRadians: Float = 0.4f,
    var minDistance: Float = 0.2f,
    var maxDistance: Float = 80f,
) {
    fun applyTo(camera: PerspectiveCamera) {
        val pitch = pitchRadians.coerceIn(-1.2f, 1.2f)
        pitchRadians = pitch
        distance = distance.coerceIn(minDistance, maxDistance)
        val cp = cos(pitch)
        val sp = sin(pitch)
        val cy = cos(yawRadians)
        val sy = sin(yawRadians)
        camera.position = Vec3(
            target.x + distance * cp * sy,
            target.y + distance * sp,
            target.z + distance * cp * cy,
        )
        camera.target = target
    }

    fun orbit(deltaYaw: Float, deltaPitch: Float) {
        yawRadians += deltaYaw
        pitchRadians += deltaPitch
    }

    fun zoom(factor: Float) {
        distance *= max(factor, 0.01f)
    }

    fun pan(right: Float, up: Float) {
        val pitch = pitchRadians
        val cy = cos(yawRadians)
        val sy = sin(yawRadians)
        val rightV = Vec3(cy, 0f, -sy)
        val upV = Vec3.UP
        target = Vec3(
            target.x + rightV.x * right + upV.x * up,
            target.y + rightV.y * right + upV.y * up,
            target.z + rightV.z * right + upV.z * up,
        )
    }
}

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 转盘控制器：锁定世界 up，仅绕 Y 轴旋转。
 */
class TurntableController(
    var target: Vec3 = Vec3.ZERO,
    var distance: Float = 4f,
    var yawRadians: Float = 0f,
    var height: Float = 1.5f,
) {
    fun applyTo(camera: PerspectiveCamera) {
        camera.position = Vec3(
            target.x + distance * sin(yawRadians),
            target.y + height,
            target.z + distance * cos(yawRadians),
        )
        camera.target = target
    }

    fun orbit(deltaYaw: Float) {
        yawRadians += deltaYaw
    }
}
