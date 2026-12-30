package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 保留模式场景根。
 */
class Scene(
    var ambient: Float = 0.08f,
    var environment: Environment = Environment(),
    var colorSpace: ColorSpace = ColorSpace.SrgbPbr,
    /** 前向灯光列表上限（方向光+点光），可配置（ADR 0006）。 */
    var maxLights: Int = DEFAULT_MAX_LIGHTS,
) {
    private val _roots: MutableList<Node> = mutableListOf()
    private val _directional: MutableList<DirectionalLight> = mutableListOf()
    private val _points: MutableList<PointLight> = mutableListOf()

    val nodes: List<Node> get() = _roots
    val directionalLights: List<DirectionalLight> get() = _directional
    val pointLights: List<PointLight> get() = _points

    /** @deprecated 请用 [directionalLights]；0.4 过渡期保留源码兼容。 */
    val lights: List<DirectionalLight> get() = _directional

    fun addNode(node: Node): Scene {
        _roots.add(node)
        return this
    }

    fun removeNode(node: Node): Boolean = _roots.remove(node)

    fun addLight(light: DirectionalLight): Scene {
        _directional.add(light)
        return this
    }

    fun addLight(light: PointLight): Scene {
        _points.add(light)
        return this
    }

    fun removeLight(light: DirectionalLight): Boolean = _directional.remove(light)

    fun removeLight(light: PointLight): Boolean = _points.remove(light)

    /** 深度优先遍历可渲染节点（mesh != null）。 */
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

    companion object {
        const val DEFAULT_MAX_LIGHTS: Int = 8
    }
}
