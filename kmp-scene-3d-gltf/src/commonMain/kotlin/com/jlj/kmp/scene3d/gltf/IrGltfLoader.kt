package com.jlj.kmp.scene3d.gltf

import com.jlj.kmp.gltf.GltfDocument
import com.jlj.kmp.gltf.GltfException
import com.jlj.kmp.gltf.GltfImage
import com.jlj.kmp.gltf.GltfMaterial
import com.jlj.kmp.gltf.GltfPrimitive
import com.jlj.kmp.scene3d.GltfLoadException
import com.jlj.kmp.scene3d.GltfLoadOptions
import com.jlj.kmp.scene3d.GltfLoader
import com.jlj.kmp.scene3d.Mat4
import com.jlj.kmp.scene3d.Mesh
import com.jlj.kmp.scene3d.Node
import com.jlj.kmp.scene3d.PhysicallyBasedMaterial
import com.jlj.kmp.scene3d.Scene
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
        if (!options.bakeWorldTransforms) {
            throw GltfLoadException(
                "GltfLoadOptions.bakeWorldTransforms=false is not supported in v1 " +
                    "(scene-graph path reserved for animation wave)",
            )
        }
        if (doc.scenes.isEmpty()) throw GltfLoadException("document has no scenes")
        val sceneIndex = doc.defaultScene.coerceIn(0, doc.scenes.lastIndex)
        val materials = doc.materials.map { toPbr(it, doc.images) }
        val visiting = HashSet<Int>()
        val bakedNodes = ArrayList<Node>()

        fun walk(index: Int, parentWorld: Mat4) {
            if (index in visiting) {
                throw GltfLoadException("node cycle involving index=$index")
            }
            if (index < 0 || index >= doc.nodes.size) {
                throw GltfLoadException("node index OOB: $index")
            }
            visiting.add(index)
            try {
                val gn = doc.nodes[index]
                val local = Mat4(gn.matrix.copyOf())
                val world = parentWorld.multiply(local)
                if (gn.mesh >= 0) {
                    if (gn.mesh >= doc.meshes.size) {
                        throw GltfLoadException("mesh index OOB: ${gn.mesh}")
                    }
                    val gMesh = doc.meshes[gn.mesh]
                    for ((pi, prim) in gMesh.primitives.withIndex()) {
                        val srcMat = if (prim.material in doc.materials.indices) {
                            doc.materials[prim.material]
                        } else {
                            null
                        }
                        if (options.skipOutlineMaterials &&
                            srcMat != null &&
                            isOutlineMaterial(srcMat)
                        ) {
                            continue
                        }
                        val mat = if (prim.material in materials.indices) {
                            materials[prim.material]
                        } else {
                            PhysicallyBasedMaterial()
                        }
                        val mesh = toMeshBaked(prim, world)
                        bakedNodes += Node(
                            name = "${gn.name}/${gMesh.name}#$pi",
                            localTransform = Mat4.identity(),
                            mesh = mesh,
                            material = mat,
                        )
                    }
                }
                for (c in gn.children) {
                    walk(c, world)
                }
            } finally {
                visiting.remove(index)
            }
        }

        for (rootIdx in doc.scenes[sceneIndex].nodes) {
            walk(rootIdx, Mat4.identity())
        }
        if (bakedNodes.isEmpty()) {
            throw GltfLoadException("document produced no mesh nodes")
        }

        val center = aabbCenter(bakedNodes)
        if (center != null) {
            for (n in bakedNodes) {
                n.mesh?.let { mesh -> translateMeshInPlace(mesh, -center.x, -center.y, -center.z) }
            }
        }
        val root = Node(
            name = "gltf-root",
            localTransform = if (center != null) {
                Mat4.translation(center)
            } else {
                Mat4.identity()
            },
        )
        for (n in bakedNodes) {
            root.addChild(n)
        }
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
            doubleSided = mat.doubleSided,
        )
        if (mat.baseColorImage in images.indices) {
            val img = images[mat.baseColorImage]
            pbr.baseColorTextureBytes = img.rgba
            pbr.baseColorTextureWidth = img.width
            pbr.baseColorTextureHeight = img.height
        }
        if (mat.normalImage in images.indices) {
            val img = images[mat.normalImage]
            pbr.normalTextureBytes = img.rgba
            pbr.normalTextureWidth = img.width
            pbr.normalTextureHeight = img.height
        }
        return pbr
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
