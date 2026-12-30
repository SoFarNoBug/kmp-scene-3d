package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: 蒙皮（ADR 0007：≥4 bone/顶点）。关节矩阵由 draw 前 [updateJointMatrices] 刷新。
 */
class Skin(
    val jointNames: List<String>,
    /** 每关节 16 float 逆绑定矩阵（列主）。 */
    val inverseBindMatrices: FloatArray,
) {
    val jointCount: Int get() = jointNames.size

    /** 运行时关节世界×IBM，长度 jointCount*16；Renderer 上传。 */
    var jointMatrices: FloatArray = FloatArray(jointCount * 16)

    init {
        require(inverseBindMatrices.size >= jointCount * 16)
        // 默认单位
        for (j in 0 until jointCount) {
            val o = j * 16
            jointMatrices[o] = 1f
            jointMatrices[o + 5] = 1f
            jointMatrices[o + 10] = 1f
            jointMatrices[o + 15] = 1f
        }
    }

    /**
     * 在 [root] 子树按 [jointNames] 找关节节点，写
     * `jointMatrices[j] = world(joint) × IBM[j]`（列主）。
     */
    fun updateJointMatrices(root: Node) {
        val worlds = HashMap<String, Mat4>()
        collectWorld(root, null, worlds)
        val n = jointCount.coerceAtMost(MAX_JOINTS)
        for (j in 0 until n) {
            val name = jointNames[j]
            val world = worlds[name] ?: Mat4.identity()
            val ibm = Mat4(
                inverseBindMatrices.copyOfRange(j * 16, j * 16 + 16),
            )
            val skin = world.multiply(ibm)
            skin.m.copyInto(jointMatrices, j * 16)
        }
        // 超出未命名关节保持单位（已在 init / 未写区）
        for (j in n until jointCount) {
            val o = j * 16
            for (k in 0 until 16) jointMatrices[o + k] = 0f
            jointMatrices[o] = 1f
            jointMatrices[o + 5] = 1f
            jointMatrices[o + 10] = 1f
            jointMatrices[o + 15] = 1f
        }
    }

    companion object {
        const val MAX_JOINTS: Int = 64

        private fun collectWorld(node: Node, parentWorld: Mat4?, out: HashMap<String, Mat4>) {
            val world = node.computeWorldMatrix(parentWorld)
            if (node.name.isNotEmpty()) {
                out[node.name] = world
            }
            for (c in node.children) {
                collectWorld(c, world, out)
            }
        }
    }
}
