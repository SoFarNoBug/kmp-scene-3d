package com.jlj.kmp.scene3d

/**
 * Scene-graph node: local TRS (or explicit [localTransform]) + optional mesh/material + children.
 * World up is Y+.
 */
class Node(
    var name: String = "",
    var position: Vec3 = Vec3.ZERO,
    /** Euler radians XYZ. */
    var rotation: Vec3 = Vec3.ZERO,
    var scale: Vec3 = Vec3.ONE,
    /** When non-null, overrides TRS composition for local matrix. */
    var localTransform: Mat4? = null,
    var mesh: Mesh? = null,
    var material: PhysicallyBasedMaterial? = null,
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
