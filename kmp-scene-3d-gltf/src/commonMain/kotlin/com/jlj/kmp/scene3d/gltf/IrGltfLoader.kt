package com.jlj.kmp.scene3d.gltf

import com.jlj.kmp.gltf.GltfAnimChannel
import com.jlj.kmp.gltf.GltfAnimation
import com.jlj.kmp.gltf.GltfDocument
import com.jlj.kmp.gltf.GltfException
import com.jlj.kmp.gltf.GltfImage
import com.jlj.kmp.gltf.GltfMaterial
import com.jlj.kmp.gltf.GltfPrimitive
import com.jlj.kmp.scene3d.AlphaMode
import com.jlj.kmp.scene3d.Animation
import com.jlj.kmp.scene3d.AnimationChannel
import com.jlj.kmp.scene3d.GltfLoadException
import com.jlj.kmp.scene3d.GltfLoadOptions
import com.jlj.kmp.scene3d.GltfLoader
import com.jlj.kmp.scene3d.Mat4
import com.jlj.kmp.scene3d.Mesh
import com.jlj.kmp.scene3d.Node
import com.jlj.kmp.scene3d.PhysicallyBasedMaterial
import com.jlj.kmp.scene3d.Scene
import com.jlj.kmp.scene3d.Skin
import com.jlj.kmp.scene3d.Vec3
import kotlin.math.sqrt

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 桥接 [GltfLoader]：[GltfDocument] IR → [Scene]（ADR 0006）。
 * 缺 TANGENT → [TangentGen]；v1 默认烘焙世界矩阵到顶点并扁平到单一 root（见 [GltfLoadOptions]）。
 */
class IrGltfLoader : GltfLoader {
    override fun loadInto(scene: Scene, bytes: ByteArray, options: GltfLoadOptions) {
        val doc = try {
            GltfDocument.parse(bytes)
        } catch (e: GltfException) {
            throw GltfLoadException(e.message ?: "glTF parse failed", e)
        } catch (t: Throwable) {
            throw GltfLoadException("glTF parse failed: ${t.message}", t)
        }
        try {
            appendDocument(scene, doc, options)
        } catch (e: GltfLoadException) {
            throw e
        } catch (t: Throwable) {
            throw GltfLoadException("IR→Scene failed: ${t.message}", t)
        }
    }

    /** 测试/宿主辅助：追加已解析的文档。 */
    fun appendDocument(
        scene: Scene,
        doc: GltfDocument,
        options: GltfLoadOptions = GltfLoadOptions(),
    ) {
        if (doc.scenes.isEmpty()) throw GltfLoadException("document has no scenes")
        val sceneIndex = doc.defaultScene.coerceIn(0, doc.scenes.lastIndex)
        val materials = doc.materials.map { toPbr(it, doc.images) }
        if (options.bakeWorldTransforms) {
            appendBaked(scene, doc, sceneIndex, materials, options)
        } else {
            appendSceneGraph(scene, doc, sceneIndex, materials, options)
        }
    }

    /** 将 IR 动画转为引擎 [Animation] 列表（按节点名绑定）。 */
    fun loadAnimations(doc: GltfDocument): List<Animation> =
        doc.animations.map { ga -> toAnimation(doc, ga) }

    private fun resolveSkin(doc: GltfDocument, skinIndex: Int): Skin? {
        if (skinIndex < 0 || skinIndex >= doc.skins.size) return null
        val gs = doc.skins[skinIndex]
        val names = gs.joints.map { ji ->
            doc.nodes.getOrNull(ji)?.name?.ifBlank { "joint$ji" } ?: "joint$ji"
        }
        return Skin(jointNames = names, inverseBindMatrices = gs.inverseBindMatrices.copyOf())
    }

    private fun toAnimation(doc: GltfDocument, ga: GltfAnimation): Animation {
        val channels = ga.channels.mapNotNull { ch -> toAnimChannel(doc, ch) }
        var duration = 0f
        for (c in ga.channels) {
            val last = c.times.lastOrNull() ?: continue
            if (last > duration) duration = last
        }
        return Animation(name = ga.name, durationSeconds = duration, channels = channels)
    }

    private fun toAnimChannel(doc: GltfDocument, ch: GltfAnimChannel): AnimationChannel? {
        val nodeName = doc.nodes.getOrNull(ch.node)?.name?.ifBlank { "node${ch.node}" } ?: return null
        return when (ch.path) {
            "translation" -> AnimationChannel.Translation(nodeName, ch.times.copyOf(), ch.values.copyOf())
            "rotation" -> AnimationChannel.Rotation(nodeName, ch.times.copyOf(), ch.values.copyOf())
            "scale" -> AnimationChannel.Scale(nodeName, ch.times.copyOf(), ch.values.copyOf())
            "weights" -> {
                val frames = ch.times.size.coerceAtLeast(1)
                val weightCount = (ch.values.size / frames).coerceAtLeast(1)
                AnimationChannel.MorphWeights(nodeName, ch.times.copyOf(), ch.values.copyOf(), weightCount)
            }
            else -> null
        }
    }

    /** ADR 0007 默认：保留节点局部矩阵与层次。 */
    private fun appendSceneGraph(
        scene: Scene,
        doc: GltfDocument,
        sceneIndex: Int,
        materials: List<PhysicallyBasedMaterial>,
        options: GltfLoadOptions,
    ) {
        val visiting = HashSet<Int>()
        var meshCount = 0

        fun build(index: Int): Node {
            if (index in visiting) throw GltfLoadException("node cycle involving index=$index")
            if (index < 0 || index >= doc.nodes.size) throw GltfLoadException("node index OOB: $index")
            visiting.add(index)
            try {
                val gn = doc.nodes[index]
                val node = Node(
                    name = gn.name.ifBlank { "node$index" },
                    localTransform = Mat4(gn.matrix.copyOf()),
                )
                if (gn.mesh >= 0) {
                    if (gn.mesh >= doc.meshes.size) throw GltfLoadException("mesh index OOB: ${gn.mesh}")
                    val gMesh = doc.meshes[gn.mesh]
                    val skin = resolveSkin(doc, gn.skin)
                    for ((pi, prim) in gMesh.primitives.withIndex()) {
                        val srcMat = doc.materials.getOrNull(prim.material)
                        if (options.skipOutlineMaterials && srcMat != null && isOutlineMaterial(srcMat)) {
                            continue
                        }
                        val mat = materials.getOrElse(prim.material) { PhysicallyBasedMaterial() }
                        val child = Node(
                            name = "${gn.name}/${gMesh.name}#$pi",
                            localTransform = Mat4.identity(),
                            mesh = toMeshLocal(prim),
                            material = mat,
                            skin = skin,
                        )
                        node.addChild(child)
                        meshCount++
                    }
                }
                for (c in gn.children) {
                    node.addChild(build(c))
                }
                return node
            } finally {
                visiting.remove(index)
            }
        }

        val roots = ArrayList<Node>()
        for (rootIdx in doc.scenes[sceneIndex].nodes) {
            roots += build(rootIdx)
        }
        if (meshCount == 0) throw GltfLoadException("document produced no mesh nodes")
        val wrap = Node(name = "gltf-root", localTransform = Mat4.identity())
        for (r in roots) wrap.addChild(r)
        scene.addNode(wrap)
    }

    private fun appendBaked(
        scene: Scene,
        doc: GltfDocument,
        sceneIndex: Int,
        materials: List<PhysicallyBasedMaterial>,
        options: GltfLoadOptions,
    ) {
        val visiting = HashSet<Int>()
        val bakedNodes = ArrayList<Node>()

        fun walk(index: Int, parentWorld: Mat4) {
            if (index in visiting) throw GltfLoadException("node cycle involving index=$index")
            if (index < 0 || index >= doc.nodes.size) throw GltfLoadException("node index OOB: $index")
            visiting.add(index)
            try {
                val gn = doc.nodes[index]
                val local = Mat4(gn.matrix.copyOf())
                val world = parentWorld.multiply(local)
                if (gn.mesh >= 0) {
                    if (gn.mesh >= doc.meshes.size) throw GltfLoadException("mesh index OOB: ${gn.mesh}")
                    val gMesh = doc.meshes[gn.mesh]
                    for ((pi, prim) in gMesh.primitives.withIndex()) {
                        val srcMat = doc.materials.getOrNull(prim.material)
                        if (options.skipOutlineMaterials && srcMat != null && isOutlineMaterial(srcMat)) {
                            continue
                        }
                        val mat = materials.getOrElse(prim.material) { PhysicallyBasedMaterial() }
                        bakedNodes += Node(
                            name = "${gn.name}/${gMesh.name}#$pi",
                            localTransform = Mat4.identity(),
                            mesh = toMeshBaked(prim, world),
                            material = mat,
                        )
                    }
                }
                for (c in gn.children) walk(c, world)
            } finally {
                visiting.remove(index)
            }
        }

        for (rootIdx in doc.scenes[sceneIndex].nodes) {
            walk(rootIdx, Mat4.identity())
        }
        if (bakedNodes.isEmpty()) throw GltfLoadException("document produced no mesh nodes")

        val center = aabbCenter(bakedNodes)
        if (center != null) {
            for (n in bakedNodes) {
                n.mesh?.let { mesh -> translateMeshInPlace(mesh, -center.x, -center.y, -center.z) }
            }
        }
        val root = Node(
            name = "gltf-root",
            localTransform = if (center != null) Mat4.translation(center) else Mat4.identity(),
        )
        for (n in bakedNodes) root.addChild(n)
        scene.addNode(root)
    }

    /** 仅按约定名跳过描边壳；不因暗色无贴图误杀 glass_transp。 */
    private fun isOutlineMaterial(mat: GltfMaterial): Boolean {
        val n = mat.name.trim().lowercase()
        return n == "outline" || n.endsWith("_outline") || n.startsWith("outline_")
    }

    private fun toPbr(mat: GltfMaterial, images: List<GltfImage>): PhysicallyBasedMaterial {
        val pbr = PhysicallyBasedMaterial(
            baseColorFactor = mat.baseColorFactor.copyOf(4),
            metallic = mat.metallic,
            roughness = mat.roughness,
            emissiveFactor = mat.emissiveFactor.copyOf(3),
            alphaMode = when (mat.alphaMode.uppercase()) {
                "MASK" -> AlphaMode.MASK
                "BLEND" -> AlphaMode.BLEND
                else -> AlphaMode.OPAQUE
            },
            alphaCutoff = mat.alphaCutoff,
            doubleSided = mat.doubleSided,
        )
        fun applyTex(idx: Int, set: (GltfImage) -> Unit) {
            if (idx in images.indices) set(images[idx])
        }
        applyTex(mat.baseColorImage) {
            pbr.baseColorTextureBytes = it.rgba
            pbr.baseColorTextureWidth = it.width
            pbr.baseColorTextureHeight = it.height
        }
        applyTex(mat.normalImage) {
            pbr.normalTextureBytes = it.rgba
            pbr.normalTextureWidth = it.width
            pbr.normalTextureHeight = it.height
        }
        applyTex(mat.metallicRoughnessImage) {
            pbr.metallicRoughnessTextureBytes = it.rgba
            pbr.metallicRoughnessTextureWidth = it.width
            pbr.metallicRoughnessTextureHeight = it.height
        }
        applyTex(mat.occlusionImage) {
            pbr.occlusionTextureBytes = it.rgba
            pbr.occlusionTextureWidth = it.width
            pbr.occlusionTextureHeight = it.height
        }
        applyTex(mat.emissiveImage) {
            pbr.emissiveTextureBytes = it.rgba
            pbr.emissiveTextureWidth = it.width
            pbr.emissiveTextureHeight = it.height
        }
        return pbr
    }

    /** 局部空间网格（场景图路径）。 */
    private fun toMeshLocal(prim: GltfPrimitive): Mesh {
        val vertCount = prim.positions.size / 3
        if (vertCount < 1) throw GltfLoadException("empty primitive")
        if (prim.normals.size < vertCount * 3) {
            throw GltfLoadException("normals shorter than positions")
        }
        val uvs = if (prim.uvs.size >= vertCount * 2) prim.uvs else FloatArray(vertCount * 2)
        val tangents = prim.tangents?.takeIf { it.size >= vertCount * 4 }
            ?: TangentGen.generate(prim.positions, prim.normals, uvs, prim.indices)
        val skinned = prim.joints != null && prim.weights != null &&
            prim.joints!!.size >= vertCount * 4 && prim.weights!!.size >= vertCount * 4
        val floatsPer = if (skinned) Mesh.FLOATS_PER_SKINNED_VERTEX else Mesh.FLOATS_PER_VERTEX
        val interleaved = FloatArray(vertCount * floatsPer)
        var o = 0
        for (v in 0 until vertCount) {
            interleaved[o++] = prim.positions[v * 3]
            interleaved[o++] = prim.positions[v * 3 + 1]
            interleaved[o++] = prim.positions[v * 3 + 2]
            interleaved[o++] = prim.normals[v * 3]
            interleaved[o++] = prim.normals[v * 3 + 1]
            interleaved[o++] = prim.normals[v * 3 + 2]
            interleaved[o++] = uvs[v * 2]
            interleaved[o++] = uvs[v * 2 + 1]
            interleaved[o++] = tangents[v * 4]
            interleaved[o++] = tangents[v * 4 + 1]
            interleaved[o++] = tangents[v * 4 + 2]
            interleaved[o++] = tangents[v * 4 + 3]
            if (skinned) {
                interleaved[o++] = prim.joints!![v * 4]
                interleaved[o++] = prim.joints!![v * 4 + 1]
                interleaved[o++] = prim.joints!![v * 4 + 2]
                interleaved[o++] = prim.joints!![v * 4 + 3]
                interleaved[o++] = prim.weights!![v * 4]
                interleaved[o++] = prim.weights!![v * 4 + 1]
                interleaved[o++] = prim.weights!![v * 4 + 2]
                interleaved[o++] = prim.weights!![v * 4 + 3]
            }
        }
        return Mesh(interleaved, prim.indices.copyOf(), skinned = skinned)
    }

    /** Holm 同款：pos 全矩阵；nrm/tangent 上 3×3 后归一化。 */
    private fun toMeshBaked(prim: GltfPrimitive, world: Mat4): Mesh {
        val vertCount = prim.positions.size / 3
        if (vertCount < 1) throw GltfLoadException("empty primitive")
        if (prim.normals.size < vertCount * 3) {
            throw GltfLoadException("normals shorter than positions")
        }
        val uvs = if (prim.uvs.size >= vertCount * 2) {
            prim.uvs
        } else {
            FloatArray(vertCount * 2)
        }
        val positions = prim.positions.copyOf()
        val normals = prim.normals.copyOf()
        transformPositions(positions, world)
        transformDirections(normals, world)
        val tangentsSrc = prim.tangents?.takeIf { it.size >= vertCount * 4 }
            ?: TangentGen.generate(positions, normals, uvs, prim.indices)
        val tangents = tangentsSrc.copyOf()
        if (prim.tangents != null && prim.tangents!!.size >= vertCount * 4) {
            transformTangents(tangents, world)
        }
        val interleaved = FloatArray(vertCount * Mesh.FLOATS_PER_VERTEX)
        var o = 0
        for (v in 0 until vertCount) {
            interleaved[o++] = positions[v * 3]
            interleaved[o++] = positions[v * 3 + 1]
            interleaved[o++] = positions[v * 3 + 2]
            interleaved[o++] = normals[v * 3]
            interleaved[o++] = normals[v * 3 + 1]
            interleaved[o++] = normals[v * 3 + 2]
            interleaved[o++] = uvs[v * 2]
            interleaved[o++] = uvs[v * 2 + 1]
            interleaved[o++] = tangents[v * 4]
            interleaved[o++] = tangents[v * 4 + 1]
            interleaved[o++] = tangents[v * 4 + 2]
            interleaved[o++] = tangents[v * 4 + 3]
        }
        return Mesh(interleaved, prim.indices.copyOf())
    }

    private fun aabbCenter(nodes: List<Node>): Vec3? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var any = false
        for (n in nodes) {
            val v = n.mesh?.vertexInterleaved ?: continue
            var i = 0
            while (i + 2 < v.size) {
                val x = v[i]
                val y = v[i + 1]
                val z = v[i + 2]
                any = true
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (z < minZ) minZ = z
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                if (z > maxZ) maxZ = z
                i += Mesh.FLOATS_PER_VERTEX
            }
        }
        if (!any) return null
        return Vec3(
            (minX + maxX) * 0.5f,
            (minY + maxY) * 0.5f,
            (minZ + maxZ) * 0.5f,
        )
    }

    private fun translateMeshInPlace(mesh: Mesh, dx: Float, dy: Float, dz: Float) {
        val v = mesh.vertexInterleaved
        var i = 0
        while (i + 2 < v.size) {
            v[i] += dx
            v[i + 1] += dy
            v[i + 2] += dz
            i += Mesh.FLOATS_PER_VERTEX
        }
    }

    private fun transformPositions(pos: FloatArray, m: Mat4) {
        val a = m.m
        var i = 0
        while (i + 2 < pos.size) {
            val x = pos[i]
            val y = pos[i + 1]
            val z = pos[i + 2]
            pos[i] = a[0] * x + a[4] * y + a[8] * z + a[12]
            pos[i + 1] = a[1] * x + a[5] * y + a[9] * z + a[13]
            pos[i + 2] = a[2] * x + a[6] * y + a[10] * z + a[14]
            i += 3
        }
    }

    private fun transformDirections(dir: FloatArray, m: Mat4) {
        val a = m.m
        var i = 0
        while (i + 2 < dir.size) {
            val x = dir[i]
            val y = dir[i + 1]
            val z = dir[i + 2]
            var nx = a[0] * x + a[4] * y + a[8] * z
            var ny = a[1] * x + a[5] * y + a[9] * z
            var nz = a[2] * x + a[6] * y + a[10] * z
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-8f) {
                nx /= len
                ny /= len
                nz /= len
            }
            dir[i] = nx
            dir[i + 1] = ny
            dir[i + 2] = nz
            i += 3
        }
    }

    private fun transformTangents(tan: FloatArray, m: Mat4) {
        val a = m.m
        var i = 0
        while (i + 3 < tan.size) {
            val x = tan[i]
            val y = tan[i + 1]
            val z = tan[i + 2]
            var nx = a[0] * x + a[4] * y + a[8] * z
            var ny = a[1] * x + a[5] * y + a[9] * z
            var nz = a[2] * x + a[6] * y + a[10] * z
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-8f) {
                nx /= len
                ny /= len
                nz /= len
            }
            tan[i] = nx
            tan[i + 1] = ny
            tan[i + 2] = nz
            i += 4
        }
    }
}
