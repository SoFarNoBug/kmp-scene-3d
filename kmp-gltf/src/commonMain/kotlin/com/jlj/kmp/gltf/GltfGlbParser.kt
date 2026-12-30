package com.jlj.kmp.gltf

import com.jlj.kmp.draco.DecodedMesh
import com.jlj.kmp.draco.Draco
import com.jlj.kmp.draco.DracoException

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: 最小 GLB（glTF 2.0）→ 图 IR。
 * 仅静态；KHR_draco 走 Draco.mesh.decode 0.4；不做世界烘焙（ADR 0006）。
 */
internal object GltfGlbParser {
    private const val MAGIC = 0x46546C67 // glTF
    private const val CHUNK_JSON = 0x4E4F534A
    private const val CHUNK_BIN = 0x004E4942

    fun parse(bytes: ByteArray): GltfDocument {
        if (bytes.size < 12) throw GltfException("GLB too short")
        val magic = readU32(bytes, 0)
        val version = readU32(bytes, 4)
        val length = readU32(bytes, 8)
        if (magic != MAGIC) throw GltfException("Not a GLB (bad magic)")
        if (version != 2) throw GltfException("Unsupported glTF version $version")
        if (length > bytes.size) throw GltfException("GLB length exceeds buffer")
        var off = 12
        var jsonText: String? = null
        var bin: ByteArray? = null
        while (off + 8 <= length) {
            val chunkLen = readU32(bytes, off)
            val chunkType = readU32(bytes, off + 4)
            off += 8
            if (off + chunkLen > length) throw GltfException("Chunk overruns GLB")
            when (chunkType) {
                CHUNK_JSON -> jsonText = bytes.decodeToString(off, off + chunkLen).trimEnd('\u0000')
                CHUNK_BIN -> bin = bytes.copyOfRange(off, off + chunkLen)
            }
            off += chunkLen
        }
        val json = jsonText ?: throw GltfException("Missing JSON chunk")
        return assemble(GltfJson.parseObject(json), bin ?: ByteArray(0))
    }

    private fun assemble(root: GltfJson.Obj, bin: ByteArray): GltfDocument {
        val accessors = root.arr("accessors")
        val bufferViews = root.arr("bufferViews")
        val meshesJson = root.arr("meshes")
        val nodesJson = root.arr("nodes")
        val scenesJson = root.arr("scenes")
        val materialsJson = root.arr("materials")
        val texturesJson = root.arr("textures")
        val imagesJson = root.arr("images")

        val requiredExt = root.values("extensionsRequired").mapNotNull { (it as? GltfJson.Str)?.v }
        val needsDraco = requiredExt.any { it == "KHR_draco_mesh_compression" }

        val imageCache = HashMap<Int, Int>() // glTF image index → IR image index
        val images = ArrayList<GltfImage>()

        fun resolveImage(gltfImageIndex: Int): Int {
            imageCache[gltfImageIndex]?.let { return it }
            if (gltfImageIndex < 0 || gltfImageIndex >= imagesJson.size) {
                throw GltfException("image index OOB: $gltfImageIndex")
            }
            val image = imagesJson[gltfImageIndex]
            val mime = image.str("mimeType", "")
            val viewIndex = image.int("bufferView", -1)
            if (viewIndex < 0 || viewIndex >= bufferViews.size) {
                throw GltfException("image bufferView missing (uri-only images unsupported)")
            }
            if (mime.isBlank()) throw GltfException("image mimeType missing")
            val view = bufferViews[viewIndex]
            val offset = view.int("byteOffset", 0)
            val length = view.int("byteLength", 0)
            if (offset < 0 || length <= 0 || offset + length > bin.size) {
                throw GltfException("image bufferView slice OOB")
            }
            val slice = bin.copyOfRange(offset, offset + length)
            val decoded = try {
                GltfImageDecoders.get().decode(mime, slice)
            } catch (e: GltfException) {
                throw e
            } catch (t: Throwable) {
                throw GltfException("image decode failed ($mime): ${t.message}", t)
            }
            val idx = images.size
            images += decoded
            imageCache[gltfImageIndex] = idx
            return idx
        }

        fun textureSource(texIndex: Int): Int {
            if (texIndex < 0 || texIndex >= texturesJson.size) {
                throw GltfException("texture index OOB: $texIndex")
            }
            val source = texturesJson[texIndex].int("source", -1)
            return resolveImage(source)
        }

        val materials = materialsJson.mapIndexed { mi, mat ->
            val pbr = mat.obj("pbrMetallicRoughness")
            val factor = floatArrayOf(1f, 1f, 1f, 1f)
            val f = pbr?.values("baseColorFactor") ?: emptyList()
            if (f.size >= 3) {
                factor[0] = f[0].asFloat(1f)
                factor[1] = f[1].asFloat(1f)
                factor[2] = f[2].asFloat(1f)
                if (f.size >= 4) factor[3] = f[3].asFloat(1f)
            }
            val baseTex = pbr?.obj("baseColorTexture")?.int("index", -1) ?: -1
            val normalTex = mat.obj("normalTexture")?.int("index", -1) ?: -1
            val mrTex = pbr?.obj("metallicRoughnessTexture")?.int("index", -1) ?: -1
            val occTex = mat.obj("occlusionTexture")?.int("index", -1) ?: -1
            val emiTex = mat.obj("emissiveTexture")?.int("index", -1) ?: -1
            val emi = floatArrayOf(0f, 0f, 0f)
            val ef = mat.values("emissiveFactor")
            if (ef.size >= 3) {
                emi[0] = ef[0].asFloat(0f)
                emi[1] = ef[1].asFloat(0f)
                emi[2] = ef[2].asFloat(0f)
            }
            val alphaMode = mat.str("alphaMode", "OPAQUE").uppercase()
            GltfMaterial(
                name = mat.str("name", "material$mi"),
                baseColorFactor = factor,
                metallic = pbr?.number("metallicFactor", 1f) ?: 1f,
                roughness = pbr?.number("roughnessFactor", 1f) ?: 1f,
                baseColorImage = if (baseTex >= 0) textureSource(baseTex) else -1,
                normalImage = if (normalTex >= 0) textureSource(normalTex) else -1,
                metallicRoughnessImage = if (mrTex >= 0) textureSource(mrTex) else -1,
                occlusionImage = if (occTex >= 0) textureSource(occTex) else -1,
                emissiveFactor = emi,
                emissiveImage = if (emiTex >= 0) textureSource(emiTex) else -1,
                alphaMode = when (alphaMode) {
                    "MASK", "BLEND" -> alphaMode
                    else -> "OPAQUE"
                },
                alphaCutoff = mat.number("alphaCutoff", 0.5f),
                doubleSided = mat.bool("doubleSided", false),
            )
        }

        val meshes = meshesJson.mapIndexed { meshIndex, mesh ->
            val name = mesh.str("name", "mesh$meshIndex")
            val primitives = mesh.arr("primitives").mapIndexed { pi, prim ->
                val attrs = prim.obj("attributes")
                    ?: throw GltfException("primitive missing attributes ($name#$pi)")
                val posAcc = attrs.int("POSITION", -1)
                if (posAcc < 0) throw GltfException("primitive missing POSITION ($name#$pi)")
                val dracoExt = prim.obj("extensions")?.obj("KHR_draco_mesh_compression")
                val positions: FloatArray
                var normals: FloatArray
                val uvs: FloatArray
                var tangents: FloatArray?
                val indices: IntArray
                val hadNormals: Boolean
                if (dracoExt != null) {
                    val decoded = decodeDracoPrimitive(dracoExt, bufferViews, bin)
                    val attrMap = dracoExt.obj("attributes")
                    positions = floatAttrFromDraco(decoded, attrMap, "POSITION", 3)
                        ?: throw GltfException("KHR_draco missing POSITION")
                    val nFromDraco = floatAttrFromDraco(decoded, attrMap, "NORMAL", 3)
                    hadNormals = nFromDraco != null
                    normals = nFromDraco ?: FloatArray(positions.size)
                    val uvFromDraco = floatAttrFromDraco(decoded, attrMap, "TEXCOORD_0", 2)
                    uvs = uvFromDraco ?: FloatArray(positions.size / 3 * 2)
                    tangents = floatAttrFromDraco(decoded, attrMap, "TANGENT", 4)
                    indices = if (decoded.indices.isNotEmpty()) {
                        decoded.indices
                    } else {
                        IntArray(positions.size / 3) { it }
                    }
                } else {
                    positions = readFloatAccessor(accessors, bufferViews, bin, posAcc, 3)
                    val nAcc = attrs.int("NORMAL", -1)
                    hadNormals = nAcc >= 0
                    normals = if (nAcc >= 0) {
                        readFloatAccessor(accessors, bufferViews, bin, nAcc, 3)
                    } else {
                        FloatArray(positions.size)
                    }
                    val uvAcc = attrs.int("TEXCOORD_0", -1)
                    uvs = if (uvAcc >= 0) {
                        readFloatAccessor(accessors, bufferViews, bin, uvAcc, 2)
                    } else {
                        FloatArray(positions.size / 3 * 2)
                    }
                    val tAcc = attrs.int("TANGENT", -1)
                    tangents = if (tAcc >= 0) {
                        readFloatAccessor(accessors, bufferViews, bin, tAcc, 4)
                    } else {
                        null
                    }
                    val indAcc = prim.int("indices", -1)
                    indices = if (indAcc >= 0) {
                        readIndices(accessors, bufferViews, bin, indAcc)
                    } else {
                        IntArray(positions.size / 3) { it }
                    }
                }
                if (!hadNormals) computeFlatNormals(positions, indices, normals)
                val matIndex = prim.int("material", -1)
                val jointAcc = attrs.int("JOINTS_0", -1)
                val weightAcc = attrs.int("WEIGHTS_0", -1)
                val joints = if (jointAcc >= 0) {
                    readFloatAccessor(accessors, bufferViews, bin, jointAcc, 4)
                } else {
                    null
                }
                val weights = if (weightAcc >= 0) {
                    readFloatAccessor(accessors, bufferViews, bin, weightAcc, 4)
                } else {
                    null
                }
                GltfPrimitive(
                    positions = positions,
                    normals = normals,
                    uvs = uvs,
                    tangents = tangents,
                    indices = indices,
                    material = matIndex,
                    joints = joints,
                    weights = weights,
                )
            }
            if (primitives.isEmpty()) {
                throw GltfException("mesh has no primitives: $name")
            }
            GltfMesh(name = name, primitives = primitives)
        }

        if (meshes.isEmpty()) {
            val hint = if (needsDraco) " (extensionsRequired includes KHR_draco_mesh_compression)" else ""
            throw GltfException("No meshes found$hint")
        }

        val nodes = nodesJson.mapIndexed { ni, node ->
            GltfNode(
                name = node.str("name", "node$ni"),
                children = node.ints("children"),
                mesh = node.int("mesh", -1),
                matrix = nodeMatrix(node).a.copyOf(),
                skin = node.int("skin", -1),
            )
        }

        val skinsJson = root.arr("skins")
        val skins = skinsJson.mapIndexed { si, skin ->
            val jointIdx = skin.ints("joints")
            val ibmAcc = skin.int("inverseBindMatrices", -1)
            val ibm = if (ibmAcc >= 0) {
                readFloatAccessor(accessors, bufferViews, bin, ibmAcc, 16)
            } else {
                FloatArray(jointIdx.size * 16).also { arr ->
                    for (j in jointIdx.indices) {
                        val o = j * 16
                        arr[o] = 1f; arr[o + 5] = 1f; arr[o + 10] = 1f; arr[o + 15] = 1f
                    }
                }
            }
            GltfSkin(
                name = skin.str("name", "skin$si"),
                joints = jointIdx,
                inverseBindMatrices = ibm,
                skeleton = skin.int("skeleton", -1),
            )
        }

        val animsJson = root.arr("animations")
        val animations = animsJson.mapIndexed { ai, anim ->
            val samplers = anim.arr("samplers")
            val channels = anim.arr("channels").mapNotNull { ch ->
                val samplerIdx = ch.int("sampler", -1)
                val target = ch.obj("target") ?: return@mapNotNull null
                val node = target.int("node", -1)
                val path = target.str("path", "")
                if (samplerIdx < 0 || samplerIdx >= samplers.size || node < 0 || path.isBlank()) {
                    return@mapNotNull null
                }
                val samp = samplers[samplerIdx]
                val inputAcc = samp.int("input", -1)
                val outputAcc = samp.int("output", -1)
                if (inputAcc < 0 || outputAcc < 0) return@mapNotNull null
                val comps = when (path) {
                    "translation", "scale" -> 3
                    "rotation" -> 4
                    "weights" -> 1
                    else -> return@mapNotNull null
                }
                GltfAnimChannel(
                    node = node,
                    path = path,
                    times = readFloatAccessor(accessors, bufferViews, bin, inputAcc, 1),
                    values = readFloatAccessor(accessors, bufferViews, bin, outputAcc, comps),
                    interpolation = samp.str("interpolation", "LINEAR"),
                )
            }
            GltfAnimation(name = anim.str("name", "anim$ai"), channels = channels)
        }

        val scenes = if (scenesJson.isEmpty()) {
            listOf(GltfScene(name = "default", nodes = nodes.indices.toList()))
        } else {
            scenesJson.mapIndexed { si, sc ->
                GltfScene(
                    name = sc.str("name", "scene$si"),
                    nodes = sc.ints("nodes"),
                )
            }
        }
        val defaultScene = root.int("scene", 0).coerceIn(0, (scenes.size - 1).coerceAtLeast(0))

        return GltfDocument(
            defaultScene = defaultScene,
            scenes = scenes,
            nodes = nodes,
            meshes = meshes,
            materials = materials,
            images = images,
            skins = skins,
            animations = animations,
        )
    }

    private fun decodeDracoPrimitive(
        dracoExt: GltfJson.Obj,
        views: List<GltfJson.Obj>,
        bin: ByteArray,
    ): DecodedMesh {
        val viewIndex = dracoExt.int("bufferView", -1)
        if (viewIndex < 0 || viewIndex >= views.size) {
            throw GltfException("KHR_draco bufferView missing or OOB: $viewIndex")
        }
        val view = views[viewIndex]
        val offset = view.int("byteOffset", 0)
        val length = view.int("byteLength", -1)
        if (length < 0 || offset < 0 || offset + length > bin.size) {
            throw GltfException("KHR_draco bufferView slice OOB offset=$offset length=$length")
        }
        val slice = bin.copyOfRange(offset, offset + length)
        return try {
            Draco.mesh.decode(slice)
        } catch (e: DracoException) {
            throw GltfException("KHR_draco decode failed: ${e.message}", e)
        }
    }

    private fun floatAttrFromDraco(
        decoded: DecodedMesh,
        attrMap: GltfJson.Obj?,
        semantic: String,
        components: Int,
    ): FloatArray? {
        val uid = attrMap?.int(semantic, -1) ?: -1
        if (uid < 0) return null
        val attr = decoded.attributeByUniqueId(uid) ?: return null
        if (attr.numComponents == components) return attr.values
        if (attr.numComponents < components) {
            throw GltfException(
                "KHR_draco $semantic uniqueId=$uid comps=${attr.numComponents} < $components",
            )
        }
        val n = decoded.numPoints
        val out = FloatArray(n * components)
        val src = attr.values
        val srcComps = attr.numComponents
        for (i in 0 until n) {
            for (c in 0 until components) {
                out[i * components + c] = src[i * srcComps + c]
            }
        }
        return out
    }

    private fun nodeMatrix(node: GltfJson.Obj): Mat4 {
        val m = node.values("matrix")
        if (m.size == 16) {
            return Mat4(FloatArray(16) { i -> m[i].asFloat(0f) })
        }
        val t = node.values("translation")
        val r = node.values("rotation")
        val s = node.values("scale")
        val tx = if (t.size >= 3) t[0].asFloat(0f) else 0f
        val ty = if (t.size >= 3) t[1].asFloat(0f) else 0f
        val tz = if (t.size >= 3) t[2].asFloat(0f) else 0f
        val qx = if (r.size >= 4) r[0].asFloat(0f) else 0f
        val qy = if (r.size >= 4) r[1].asFloat(0f) else 0f
        val qz = if (r.size >= 4) r[2].asFloat(0f) else 0f
        val qw = if (r.size >= 4) r[3].asFloat(1f) else 1f
        val sx = if (s.size >= 3) s[0].asFloat(1f) else 1f
        val sy = if (s.size >= 3) s[1].asFloat(1f) else 1f
        val sz = if (s.size >= 3) s[2].asFloat(1f) else 1f
        return Mat4.fromTrs(tx, ty, tz, qx, qy, qz, qw, sx, sy, sz)
    }

    private fun readFloatAccessor(
        accessors: List<GltfJson.Obj>,
        views: List<GltfJson.Obj>,
        bin: ByteArray,
        index: Int,
        comps: Int,
    ): FloatArray {
        val acc = accessors[index]
        val count = acc.int("count", 0)
        val out = FloatArray(count * comps)
        readAccessorFloats(acc, views, bin, out, comps)
        return out
    }

    private fun readAccessorFloats(
        acc: GltfJson.Obj,
        views: List<GltfJson.Obj>,
        bin: ByteArray,
        out: FloatArray,
        comps: Int,
    ) {
        val viewIndex = acc.int("bufferView", -1)
        if (viewIndex < 0 || viewIndex >= views.size) return
        val view = views[viewIndex]
        val viewOffset = view.int("byteOffset", 0)
        val byteStride = view.int("byteStride", 0)
        val accOffset = acc.int("byteOffset", 0)
        val componentType = acc.int("componentType", 5126)
        val count = acc.int("count", 0)
        val elemSize = when (componentType) {
            5126 -> 4 * comps
            5121, 5120 -> comps
            5123, 5122 -> 2 * comps
            5125 -> 4 * comps
            else -> 4 * comps
        }
        val stride = if (byteStride > 0) byteStride else elemSize
        var base = viewOffset + accOffset
        for (i in 0 until count) {
            var p = base
            for (c in 0 until comps) {
                val v = when (componentType) {
                    5126 -> readF32(bin, p).also { p += 4 }
                    5121 -> (bin.getOrElse(p) { 0 }.toInt() and 0xff).toFloat().also { p += 1 }
                    5123 -> readU16(bin, p).toFloat().also { p += 2 }
                    5125 -> readU32(bin, p).toFloat().also { p += 4 }
                    else -> 0f
                }
                out[i * comps + c] = v
            }
            base += stride
        }
    }

    private fun readIndices(
        accessors: List<GltfJson.Obj>,
        views: List<GltfJson.Obj>,
        bin: ByteArray,
        index: Int,
    ): IntArray {
        val acc = accessors[index]
        val count = acc.int("count", 0)
        val viewIndex = acc.int("bufferView", -1)
        if (viewIndex < 0 || viewIndex >= views.size) return IntArray(0)
        val view = views[viewIndex]
        val base = view.int("byteOffset", 0) + acc.int("byteOffset", 0)
        val componentType = acc.int("componentType", 5123)
        val out = IntArray(count)
        when (componentType) {
            5121 -> for (i in 0 until count) out[i] = bin[base + i].toInt() and 0xff
            5123 -> for (i in 0 until count) out[i] = readU16(bin, base + i * 2)
            5125 -> for (i in 0 until count) out[i] = readU32(bin, base + i * 4)
            else -> for (i in 0 until count) out[i] = readU16(bin, base + i * 2)
        }
        return out
    }

    private fun computeFlatNormals(pos: FloatArray, indices: IntArray, normals: FloatArray) {
        var i = 0
        while (i + 2 < indices.size) {
            val i0 = indices[i] * 3
            val i1 = indices[i + 1] * 3
            val i2 = indices[i + 2] * 3
            val ax = pos[i1] - pos[i0]
            val ay = pos[i1 + 1] - pos[i0 + 1]
            val az = pos[i1 + 2] - pos[i0 + 2]
            val bx = pos[i2] - pos[i0]
            val by = pos[i2 + 1] - pos[i0 + 1]
            val bz = pos[i2 + 2] - pos[i0 + 2]
            var nx = ay * bz - az * by
            var ny = az * bx - ax * bz
            var nz = ax * by - ay * bx
            val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-8f) {
                nx /= len
                ny /= len
                nz /= len
            }
            for (k in 0..2) {
                val vi = indices[i + k] * 3
                normals[vi] = nx
                normals[vi + 1] = ny
                normals[vi + 2] = nz
            }
            i += 3
        }
    }

    private fun readU32(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or
            ((b[o + 1].toInt() and 0xff) shl 8) or
            ((b[o + 2].toInt() and 0xff) shl 16) or
            ((b[o + 3].toInt() and 0xff) shl 24)

    private fun readU16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)

    private fun readF32(b: ByteArray, o: Int): Float = Float.fromBits(readU32(b, o))
}

/** 列主序 4×4（仅解析用）。 */
internal class Mat4(val a: FloatArray) {
    companion object {
        fun fromTrs(
            tx: Float, ty: Float, tz: Float,
            qx: Float, qy: Float, qz: Float, qw: Float,
            sx: Float, sy: Float, sz: Float,
        ): Mat4 {
            val x2 = qx + qx
            val y2 = qy + qy
            val z2 = qz + qz
            val xx = qx * x2
            val xy = qx * y2
            val xz = qx * z2
            val yy = qy * y2
            val yz = qy * z2
            val zz = qz * z2
            val wx = qw * x2
            val wy = qw * y2
            val wz = qw * z2
            val m = FloatArray(16)
            m[0] = (1f - (yy + zz)) * sx
            m[1] = (xy + wz) * sx
            m[2] = (xz - wy) * sx
            m[3] = 0f
            m[4] = (xy - wz) * sy
            m[5] = (1f - (xx + zz)) * sy
            m[6] = (yz + wx) * sy
            m[7] = 0f
            m[8] = (xz + wy) * sz
            m[9] = (yz - wx) * sz
            m[10] = (1f - (xx + yy)) * sz
            m[11] = 0f
            m[12] = tx
            m[13] = ty
            m[14] = tz
            m[15] = 1f
            return Mat4(m)
        }
    }
}
