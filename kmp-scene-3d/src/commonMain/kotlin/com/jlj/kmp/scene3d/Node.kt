package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/28
 * @Author: sofarnobug
 * @Description: 场景图节点：局部 TRS（或显式 [localTransform]）+ 可选 mesh/material + 子节点。世界 up 为 Y+。
 */
class Node(
    var name: String = "",
    var position: Vec3 = Vec3.ZERO,
    /** 欧拉角（弧度，XYZ）。 */
    var rotation: Vec3 = Vec3.ZERO,
    var scale: Vec3 = Vec3.ONE,
    /** 非空时覆盖 TRS 合成，直接作为局部矩阵。 */
    var localTransform: Mat4? = null,
    var mesh: Mesh? = null,
    var material: PhysicallyBasedMaterial? = null,
    /** 变形（Morph）目标权重（ADR 0007）。 */
    var morphWeights: FloatArray? = null,
    /** 蒙皮；非空时 Renderer 读 jointMatrices。 */
    var skin: Skin? = null,
    /** LOD 档；null = 只用 [mesh]。 */
    var meshLod: MeshLod? = null,
) {
    private val _children: MutableList<Node> = mutableListOf()
    val children: List<Node> get() = _children

    fun addChild(node: Node): Node {
        _children.add(node)
        return this
    }

    fun removeChild(node: Node): Boolean = _children.remove(node)

    fun computeLocalMatrix(): Mat4 =
        localTransform ?: Mat4.trs(position, rotation, scale)

    fun computeWorldMatrix(parentWorld: Mat4? = null): Mat4 {
        val local = computeLocalMatrix()
        return if (parentWorld == null) local else parentWorld.multiply(local)
    }
}
