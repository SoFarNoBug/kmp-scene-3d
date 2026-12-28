package com.jlj.kmp.scene3d

/** Retained-mode scene root. */
class Scene(
    var ambient: Float = 0.08f,
    var environment: Environment = Environment(),
    var colorSpace: ColorSpace = ColorSpace.SrgbPbr,
) {
    private val _roots: MutableList<Node> = mutableListOf()
    private val _lights: MutableList<DirectionalLight> = mutableListOf()

    val nodes: List<Node> get() = _roots
    val lights: List<DirectionalLight> get() = _lights

    fun addNode(node: Node): Scene {
        _roots.add(node)
        return this
    }

    fun removeNode(node: Node): Boolean = _roots.remove(node)

    fun addLight(light: DirectionalLight): Scene {
        _lights.add(light)
        return this
    }

    fun removeLight(light: DirectionalLight): Boolean = _lights.remove(light)

    /** Depth-first walk of renderables (mesh != null). */
    fun forEachRenderable(block: (node: Node, world: Mat4) -> Unit) {
        for (root in _roots) {
            walk(root, null, block)
        }
    }

    private fun walk(node: Node, parentWorld: Mat4?, block: (Node, Mat4) -> Unit) {
        val world = node.computeWorldMatrix(parentWorld)
        if (node.mesh != null) {
            block(node, world)
        }
        for (child in node.children) {
            walk(child, world, block)
        }
    }
}
