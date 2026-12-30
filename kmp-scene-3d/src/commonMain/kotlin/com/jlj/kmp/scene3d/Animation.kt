package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 动画剪辑与播放（ADR 0007：节点 TRS / 蒙皮 / Morph）。
 */

/** 一条可复用动画描述（通常来自 glTF）。 */
class Animation(
    val name: String,
    val durationSeconds: Float,
    val channels: List<AnimationChannel>,
)

sealed class AnimationChannel {
    abstract val nodeName: String
    data class Translation(
        override val nodeName: String,
        val times: FloatArray,
        val values: FloatArray,
    ) : AnimationChannel()

    data class Rotation(
        override val nodeName: String,
        val times: FloatArray,
        /** xyzw 四元数交错。 */
        val values: FloatArray,
    ) : AnimationChannel()

    data class Scale(
        override val nodeName: String,
        val times: FloatArray,
        val values: FloatArray,
    ) : AnimationChannel()

    data class MorphWeights(
        override val nodeName: String,
        val times: FloatArray,
        val values: FloatArray,
        val weightCount: Int,
    ) : AnimationChannel()
}

/** 绑定到场景子树的剪辑实例。 */
class AnimationClip(
    val animation: Animation,
    var speed: Float = 1f,
    var looping: Boolean = true,
    var weight: Float = 1f,
) {
    var timeSeconds: Float = 0f
        internal set
    var playing: Boolean = false
        internal set
}

/**
 * 驱动一棵节点子树上的 [AnimationClip]。
 * 蒙皮矩阵由 Renderer 在 draw 时读取 [Node.skin]（若有）。
 */
class AnimationPlayer(
    private val root: Node,
) {
    private val clips = ArrayList<AnimationClip>()

    fun add(clip: AnimationClip): AnimationClip {
        clips += clip
        return clip
    }

    fun play(clip: AnimationClip) {
        clip.playing = true
    }

    fun stop(clip: AnimationClip) {
        clip.playing = false
        clip.timeSeconds = 0f
    }

    fun tick(dtSeconds: Float) {
        for (clip in clips) {
            if (!clip.playing) continue
            clip.timeSeconds += dtSeconds * clip.speed
            val dur = clip.animation.durationSeconds.coerceAtLeast(1e-4f)
            if (clip.looping) {
                while (clip.timeSeconds >= dur) clip.timeSeconds -= dur
            } else if (clip.timeSeconds > dur) {
                clip.timeSeconds = dur
                clip.playing = false
            }
            sample(clip)
        }
    }

    private fun sample(clip: AnimationClip) {
        val t = clip.timeSeconds
        for (ch in clip.animation.channels) {
            val node = findNode(root, ch.nodeName) ?: continue
            when (ch) {
                is AnimationChannel.Translation -> {
                    val v = sampleVec3(ch.times, ch.values, t)
                    node.position = v
                    node.localTransform = null
                }
                is AnimationChannel.Scale -> {
                    val v = sampleVec3(ch.times, ch.values, t)
                    node.scale = v
                    node.localTransform = null
                }
                is AnimationChannel.Rotation -> {
                    // 简化：用欧拉近似（完整四元数→矩阵可后补）
                    val q = sampleVec4(ch.times, ch.values, t)
                    node.rotation = Vec3(
                        2f * (q[0] * q[2] + q[3] * q[1]),
                        kotlin.math.asin((2f * (q[3] * q[0] - q[1] * q[2])).coerceIn(-1f, 1f)),
                        2f * (q[0] * q[1] + q[3] * q[2]),
                    )
                    node.localTransform = null
                }
                is AnimationChannel.MorphWeights -> {
                    node.morphWeights = sampleWeights(ch.times, ch.values, ch.weightCount, t)
                }
            }
        }
    }

    companion object {
        private fun findNode(n: Node, name: String): Node? {
            if (n.name == name) return n
            for (c in n.children) {
                val f = findNode(c, name)
                if (f != null) return f
            }
            return null
        }

        private fun sampleVec3(times: FloatArray, values: FloatArray, t: Float): Vec3 {
            if (times.isEmpty()) return Vec3.ZERO
            val i = keyIndex(times, t)
            val i1 = (i + 1).coerceAtMost(times.lastIndex)
            val u = if (i == i1) 0f else ((t - times[i]) / (times[i1] - times[i])).coerceIn(0f, 1f)
            val a = i * 3
            val b = i1 * 3
            return Vec3(
                values[a] + (values[b] - values[a]) * u,
                values[a + 1] + (values[b + 1] - values[a + 1]) * u,
                values[a + 2] + (values[b + 2] - values[a + 2]) * u,
            )
        }

        private fun sampleVec4(times: FloatArray, values: FloatArray, t: Float): FloatArray {
            val out = FloatArray(4)
            if (times.isEmpty()) return out
            val i = keyIndex(times, t)
            val i1 = (i + 1).coerceAtMost(times.lastIndex)
            val u = if (i == i1) 0f else ((t - times[i]) / (times[i1] - times[i])).coerceIn(0f, 1f)
            val a = i * 4
            val b = i1 * 4
            for (k in 0 until 4) out[k] = values[a + k] + (values[b + k] - values[a + k]) * u
            return out
        }

        private fun sampleWeights(times: FloatArray, values: FloatArray, count: Int, t: Float): FloatArray {
            val out = FloatArray(count)
            if (times.isEmpty() || count < 1) return out
            val i = keyIndex(times, t)
            val i1 = (i + 1).coerceAtMost(times.lastIndex)
            val u = if (i == i1) 0f else ((t - times[i]) / (times[i1] - times[i])).coerceIn(0f, 1f)
            val a = i * count
            val b = i1 * count
            for (k in 0 until count) {
                out[k] = values[a + k] + (values[b + k] - values[a + k]) * u
            }
            return out
        }

        private fun keyIndex(times: FloatArray, t: Float): Int {
            var i = 0
            while (i + 1 < times.size && times[i + 1] <= t) i++
            return i
        }
    }
}
