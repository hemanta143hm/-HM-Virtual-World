package com.example.engine3d

import android.content.Context
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

data class GlbPrimitiveRange(
    val materialName: String,
    val baseColorHex: Long,
    val startVertex: Int,
    val vertexCount: Int
)

data class GlbNodeData(
    val name: String,
    val children: IntArray,
    val translation: FloatArray,
    val rotation: FloatArray, // xyzw quaternion
    val scale: FloatArray
)

data class GlbSkinData(
    val jointNodeIndices: IntArray,
    val inverseBindMatrices: FloatArray // jointCount * 16 floats
)

data class GlbAnimChannelData(
    val targetNode: Int,
    val path: String, // "translation" | "rotation" | "scale"
    val inputTimes: FloatArray,
    val outputValues: FloatArray,
    val componentCount: Int
)

data class GlbAnimationClip(
    val name: String,
    val durationSec: Float,
    val channels: List<GlbAnimChannelData>
)

data class ParsedGlbGeometry(
    val interleavedVertices: FloatArray, // 8 floats per expanded triangle vertex: px,py,pz, nx,ny,nz, u,v
    val baseColorHex: Long,
    val triangleCount: Int,
    val nodes: List<GlbNodeData> = emptyList(),
    val skin: GlbSkinData? = null,
    val animations: List<GlbAnimationClip> = emptyList(),
    val expandedJoints: IntArray? = null,    // 4 joints per expanded vertex
    val expandedWeights: FloatArray? = null, // 4 weights per expanded vertex
    val primitives: List<GlbPrimitiveRange> = emptyList(),
    val jointIndexByName: Map<String, Int> = emptyMap(),
    val parentOfNode: IntArray = IntArray(0),
    val uniquePositions: FloatArray? = null,
    val uniqueNormals: FloatArray? = null,
    val uniqueJoints: IntArray? = null,
    val uniqueWeights: FloatArray? = null,
    val expandedToUniqueIndex: IntArray? = null
) {
    val hasSkinAndAnimation: Boolean
        get() = skin != null && animations.isNotEmpty() && expandedJoints != null && expandedWeights != null

    val hasSkin: Boolean
        get() = skin != null && (uniqueJoints != null || expandedJoints != null) && (uniqueWeights != null || expandedWeights != null)

    /**
     * Evaluates glTF 2.0 node keyframes + linear blend skinning on CPU into 8-float interleaved vertices.
     * Supports static pass-through when no skin/animation is present.
     */
    fun evaluateSkinnedVertices(clipIndex: Int, timeSec: Float): FloatArray {
        val sk = skin
        val joints = expandedJoints
        val weights = expandedWeights
        if (sk == null || animations.isEmpty() || joints == null || weights == null || nodes.isEmpty()) {
            return interleavedVertices
        }
        val clip = animations[clipIndex.coerceIn(0, animations.lastIndex)]
        val t = if (clip.durationSec > 0.0001f) timeSec.mod(clip.durationSec) else 0f

        val localT = Array(nodes.size) { i -> nodes[i].translation.copyOf() }
        val localR = Array(nodes.size) { i -> nodes[i].rotation.copyOf() }
        val localS = Array(nodes.size) { i -> nodes[i].scale.copyOf() }

        for (ch in clip.channels) {
            if (ch.targetNode !in nodes.indices || ch.inputTimes.isEmpty()) continue
            val times = ch.inputTimes
            val comps = ch.componentCount
            var idx0 = 0
            var idx1 = 0
            var alpha = 0f
            if (times.size == 1 || t <= times[0]) {
                idx0 = 0
                idx1 = 0
            } else if (t >= times.last()) {
                idx0 = times.lastIndex
                idx1 = times.lastIndex
            } else {
                for (k in 0 until times.lastIndex) {
                    if (t >= times[k] && t <= times[k + 1]) {
                        idx0 = k
                        idx1 = k + 1
                        val span = (times[k + 1] - times[k]).coerceAtLeast(1e-5f)
                        alpha = ((t - times[k]) / span).coerceIn(0f, 1f)
                        break
                    }
                }
            }
            val off0 = idx0 * comps
            val off1 = idx1 * comps
            when (ch.path) {
                "translation" -> if (comps == 3) {
                    for (c in 0..2) {
                        localT[ch.targetNode][c] = ch.outputValues[off0 + c] + (ch.outputValues[off1 + c] - ch.outputValues[off0 + c]) * alpha
                    }
                }
                "scale" -> if (comps == 3) {
                    for (c in 0..2) {
                        localS[ch.targetNode][c] = ch.outputValues[off0 + c] + (ch.outputValues[off1 + c] - ch.outputValues[off0 + c]) * alpha
                    }
                }
                "rotation" -> if (comps == 4) {
                    slerpOrNlerpQuat(
                        ch.outputValues, off0,
                        ch.outputValues, off1,
                        alpha,
                        localR[ch.targetNode]
                    )
                }
            }
        }

        val worldMats = computeWorldMatrices(localT, localR, localS)
        val jointCount = sk.jointNodeIndices.size
        val jointMats = Array(jointCount) { j ->
            val outM = FloatArray(16)
            val nodeIdx = sk.jointNodeIndices[j]
            val ibm = FloatArray(16)
            System.arraycopy(sk.inverseBindMatrices, j * 16, ibm, 0, 16)
            if (nodeIdx in worldMats.indices) {
                mulMat4(worldMats[nodeIdx], ibm, outM)
            } else {
                setIdentityMat4(outM)
            }
            outM
        }

        val skinned = FloatArray(interleavedVertices.size)
        skinExpandedVertices(jointMats, skinned)
        return skinned
    }

    /**
     * Zero-allocation-friendly custom pose evaluator.
     * Evaluates unique source vertices once and scatters results into [outExpandedVertices],
     * optionally exporting evaluated joint world matrices into [outJointWorldMats].
     */
    fun evaluateCustomPoseInto(
        jointLocalQuatsXyzw: Array<FloatArray>?,
        rootTranslationOffset: FloatArray?,
        jointLocalScales: Array<FloatArray>?,
        outExpandedVertices: FloatArray,
        scratchUniquePos: FloatArray? = null,
        scratchUniqueNorm: FloatArray? = null,
        outJointWorldMats: Array<FloatArray>? = null
    ) {
        val sk = skin
        if (sk == null || nodes.isEmpty() || outExpandedVertices.size < interleavedVertices.size) {
            System.arraycopy(interleavedVertices, 0, outExpandedVertices, 0, interleavedVertices.size.coerceAtMost(outExpandedVertices.size))
            return
        }

        val localT = Array(nodes.size) { i -> nodes[i].translation.copyOf() }
        val localR = Array(nodes.size) { i -> nodes[i].rotation.copyOf() }
        val localS = Array(nodes.size) { i -> nodes[i].scale.copyOf() }

        val jointCount = sk.jointNodeIndices.size
        if (rootTranslationOffset != null && jointCount > 0) {
            val rootNode = sk.jointNodeIndices[0]
            if (rootNode in localT.indices) {
                localT[rootNode][0] += rootTranslationOffset[0]
                localT[rootNode][1] += rootTranslationOffset[1]
                localT[rootNode][2] += rootTranslationOffset[2]
            }
        }
        if (jointLocalQuatsXyzw != null) {
            val lim = jointCount.coerceAtMost(jointLocalQuatsXyzw.size)
            for (j in 0 until lim) {
                val nodeIdx = sk.jointNodeIndices[j]
                if (nodeIdx in localR.indices) {
                    val q = jointLocalQuatsXyzw[j]
                    localR[nodeIdx][0] = q[0]
                    localR[nodeIdx][1] = q[1]
                    localR[nodeIdx][2] = q[2]
                    localR[nodeIdx][3] = q[3]
                }
            }
        }
        if (jointLocalScales != null) {
            val lim = jointCount.coerceAtMost(jointLocalScales.size)
            for (j in 0 until lim) {
                val nodeIdx = sk.jointNodeIndices[j]
                if (nodeIdx in localS.indices) {
                    val s = jointLocalScales[j]
                    localS[nodeIdx][0] = s[0]
                    localS[nodeIdx][1] = s[1]
                    localS[nodeIdx][2] = s[2]
                }
            }
        }

        val worldMats = computeWorldMatrices(localT, localR, localS)
        if (outJointWorldMats != null) {
            val lim = jointCount.coerceAtMost(outJointWorldMats.size)
            for (j in 0 until lim) {
                val nodeIdx = sk.jointNodeIndices[j]
                if (nodeIdx in worldMats.indices) {
                    System.arraycopy(worldMats[nodeIdx], 0, outJointWorldMats[j], 0, 16)
                }
            }
        }

        val jointMats = Array(jointCount) { j ->
            val outM = FloatArray(16)
            val nodeIdx = sk.jointNodeIndices[j]
            val ibm = FloatArray(16)
            System.arraycopy(sk.inverseBindMatrices, j * 16, ibm, 0, 16)
            if (nodeIdx in worldMats.indices) {
                mulMat4(worldMats[nodeIdx], ibm, outM)
            } else {
                setIdentityMat4(outM)
            }
            outM
        }

        val uPos = uniquePositions
        val uNorm = uniqueNormals
        val uJoints = uniqueJoints
        val uWeights = uniqueWeights
        val expToUni = expandedToUniqueIndex

        if (uPos != null && uNorm != null && uJoints != null && uWeights != null && expToUni != null) {
            val uCount = uPos.size / 3
            val dstPos = if (scratchUniquePos != null && scratchUniquePos.size >= uPos.size) scratchUniquePos else FloatArray(uPos.size)
            val dstNorm = if (scratchUniqueNorm != null && scratchUniqueNorm.size >= uNorm.size) scratchUniqueNorm else FloatArray(uNorm.size)

            for (ui in 0 until uCount) {
                val pOff = ui * 3
                val px = uPos[pOff]; val py = uPos[pOff + 1]; val pz = uPos[pOff + 2]
                val nx = uNorm[pOff]; val ny = uNorm[pOff + 1]; val nz = uNorm[pOff + 2]

                var sx = 0f; var sy = 0f; var sz = 0f
                var snx = 0f; var sny = 0f; var snz = 0f
                var totalW = 0f

                for (slot in 0..3) {
                    val w = uWeights[ui * 4 + slot]
                    if (w <= 0.0001f) continue
                    val ji = uJoints[ui * 4 + slot].coerceIn(0, jointCount - 1)
                    val m = jointMats[ji]
                    totalW += w
                    sx += (m[0] * px + m[4] * py + m[8] * pz + m[12]) * w
                    sy += (m[1] * px + m[5] * py + m[9] * pz + m[13]) * w
                    sz += (m[2] * px + m[6] * py + m[10] * pz + m[14]) * w

                    snx += (m[0] * nx + m[4] * ny + m[8] * nz) * w
                    sny += (m[1] * nx + m[5] * ny + m[9] * nz) * w
                    snz += (m[2] * nx + m[6] * ny + m[10] * nz) * w
                }

                if (totalW > 0.0001f) {
                    dstPos[pOff] = sx; dstPos[pOff + 1] = sy; dstPos[pOff + 2] = sz
                    val nLen = sqrt(snx * snx + sny * sny + snz * snz).coerceAtLeast(1e-5f)
                    dstNorm[pOff] = snx / nLen; dstNorm[pOff + 1] = sny / nLen; dstNorm[pOff + 2] = snz / nLen
                } else {
                    dstPos[pOff] = px; dstPos[pOff + 1] = py; dstPos[pOff + 2] = pz
                    dstNorm[pOff] = nx; dstNorm[pOff + 1] = ny; dstNorm[pOff + 2] = nz
                }
            }

            val vCount = expToUni.size
            for (vi in 0 until vCount) {
                val ui = expToUni[vi]
                val pOff = ui * 3
                val dst = vi * 8
                outExpandedVertices[dst] = dstPos[pOff]
                outExpandedVertices[dst + 1] = dstPos[pOff + 1]
                outExpandedVertices[dst + 2] = dstPos[pOff + 2]
                outExpandedVertices[dst + 3] = dstNorm[pOff]
                outExpandedVertices[dst + 4] = dstNorm[pOff + 1]
                outExpandedVertices[dst + 5] = dstNorm[pOff + 2]
                outExpandedVertices[dst + 6] = interleavedVertices[dst + 6]
                outExpandedVertices[dst + 7] = interleavedVertices[dst + 7]
            }
        } else {
            skinExpandedVertices(jointMats, outExpandedVertices)
        }
    }

    private fun computeWorldMatrices(
        localT: Array<FloatArray>,
        localR: Array<FloatArray>,
        localS: Array<FloatArray>
    ): Array<FloatArray> {
        val worldMats = Array(nodes.size) { FloatArray(16).apply { setIdentityMat4(this) } }
        val parentOf = if (parentOfNode.size == nodes.size) parentOfNode else IntArray(nodes.size) { -1 }.also { arr ->
            for (i in nodes.indices) {
                for (child in nodes[i].children) {
                    if (child in nodes.indices) arr[child] = i
                }
            }
        }
        val localMat = FloatArray(16)
        val computed = BooleanArray(nodes.size)
        fun computeNodeWorld(ni: Int) {
            if (computed[ni]) return
            val p = parentOf[ni]
            if (p >= 0) computeNodeWorld(p)
            trsToMatrix(localT[ni], localR[ni], localS[ni], localMat)
            if (p >= 0) {
                mulMat4(worldMats[p], localMat, worldMats[ni])
            } else {
                System.arraycopy(localMat, 0, worldMats[ni], 0, 16)
            }
            computed[ni] = true
        }
        for (i in nodes.indices) computeNodeWorld(i)
        return worldMats
    }

    private fun skinExpandedVertices(jointMats: Array<FloatArray>, outSkinned: FloatArray) {
        val joints = expandedJoints
        val weights = expandedWeights
        val vCount = interleavedVertices.size / 8
        if (joints == null || weights == null) {
            System.arraycopy(interleavedVertices, 0, outSkinned, 0, interleavedVertices.size)
            return
        }
        val jointCount = jointMats.size
        for (vi in 0 until vCount) {
            val vOff = vi * 8
            val px = interleavedVertices[vOff]
            val py = interleavedVertices[vOff + 1]
            val pz = interleavedVertices[vOff + 2]
            val nx = interleavedVertices[vOff + 3]
            val ny = interleavedVertices[vOff + 4]
            val nz = interleavedVertices[vOff + 5]

            var sx = 0f; var sy = 0f; var sz = 0f
            var snx = 0f; var sny = 0f; var snz = 0f
            var totalW = 0f

            for (slot in 0..3) {
                val w = weights[vi * 4 + slot]
                if (w <= 0.0001f) continue
                val ji = joints[vi * 4 + slot].coerceIn(0, jointCount - 1)
                val m = jointMats[ji]
                totalW += w
                sx += (m[0] * px + m[4] * py + m[8] * pz + m[12]) * w
                sy += (m[1] * px + m[5] * py + m[9] * pz + m[13]) * w
                sz += (m[2] * px + m[6] * py + m[10] * pz + m[14]) * w

                snx += (m[0] * nx + m[4] * ny + m[8] * nz) * w
                sny += (m[1] * nx + m[5] * ny + m[9] * nz) * w
                snz += (m[2] * nx + m[6] * ny + m[10] * nz) * w
            }

            if (totalW > 0.0001f) {
                outSkinned[vOff] = sx
                outSkinned[vOff + 1] = sy
                outSkinned[vOff + 2] = sz
                val nLen = sqrt(snx * snx + sny * sny + snz * snz).coerceAtLeast(1e-5f)
                outSkinned[vOff + 3] = snx / nLen
                outSkinned[vOff + 4] = sny / nLen
                outSkinned[vOff + 5] = snz / nLen
            } else {
                outSkinned[vOff] = px
                outSkinned[vOff + 1] = py
                outSkinned[vOff + 2] = pz
                outSkinned[vOff + 3] = nx
                outSkinned[vOff + 4] = ny
                outSkinned[vOff + 5] = nz
            }
            outSkinned[vOff + 6] = interleavedVertices[vOff + 6]
            outSkinned[vOff + 7] = interleavedVertices[vOff + 7]
        }
    }

    private fun slerpOrNlerpQuat(
        a: FloatArray, aOff: Int,
        b: FloatArray, bOff: Int,
        t: Float,
        out: FloatArray
    ) {
        var bx = b[bOff]
        var by = b[bOff + 1]
        var bz = b[bOff + 2]
        var bw = b[bOff + 3]
        val ax = a[aOff]
        val ay = a[aOff + 1]
        val az = a[aOff + 2]
        val aw = a[aOff + 3]
        val dot = ax * bx + ay * by + az * bz + aw * bw
        if (dot < 0f) {
            bx = -bx; by = -by; bz = -bz; bw = -bw
        }
        val qx = ax + (bx - ax) * t
        val qy = ay + (by - ay) * t
        val qz = az + (bz - az) * t
        val qw = aw + (bw - aw) * t
        val len = sqrt(qx * qx + qy * qy + qz * qz + qw * qw).coerceAtLeast(1e-6f)
        out[0] = qx / len
        out[1] = qy / len
        out[2] = qz / len
        out[3] = qw / len
    }

    private fun trsToMatrix(t: FloatArray, q: FloatArray, s: FloatArray, out: FloatArray) {
        val x = q[0]; val y = q[1]; val z = q[2]; val w = q[3]
        val x2 = x + x; val y2 = y + y; val z2 = z + z
        val xx = x * x2; val xy = x * y2; val xz = x * z2
        val yy = y * y2; val yz = y * z2; val zz = z * z2
        val wx = w * x2; val wy = w * y2; val wz = w * z2

        val sx = s[0]; val sy = s[1]; val sz = s[2]
        out[0] = (1f - (yy + zz)) * sx
        out[1] = (xy + wz) * sx
        out[2] = (xz - wy) * sx
        out[3] = 0f

        out[4] = (xy - wz) * sy
        out[5] = (1f - (xx + zz)) * sy
        out[6] = (yz + wx) * sy
        out[7] = 0f

        out[8] = (xz + wy) * sz
        out[9] = (yz - wx) * sz
        out[10] = (1f - (xx + yy)) * sz
        out[11] = 0f

        out[12] = t[0]
        out[13] = t[1]
        out[14] = t[2]
        out[15] = 1f
    }

    private fun setIdentityMat4(m: FloatArray) {
        m.fill(0f)
        m[0] = 1f; m[5] = 1f; m[10] = 1f; m[15] = 1f
    }

    private fun mulMat4(a: FloatArray, b: FloatArray, out: FloatArray) {
        for (col in 0..3) {
            val b0 = b[col * 4]
            val b1 = b[col * 4 + 1]
            val b2 = b[col * 4 + 2]
            val b3 = b[col * 4 + 3]
            for (row in 0..3) {
                out[col * 4 + row] =
                    a[row] * b0 +
                    a[4 + row] * b1 +
                    a[8 + row] * b2 +
                    a[12 + row] * b3
            }
        }
    }
}

object GlbAssetLoader {
    private const val GLB_MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val CHUNK_BIN = 0x004E4942  // "BIN\0"

    fun loadMeshFromAssets(context: Context, assetPath: String): Pair<GlMesh, Long>? {
        return try {
            val parsed = loadRiggedAssetFromAssets(context, assetPath) ?: return null
            GlMesh(parsed.interleavedVertices) to parsed.baseColorHex
        } catch (_: Throwable) {
            null
        }
    }

    fun loadRiggedAssetFromAssets(context: Context, assetPath: String): ParsedGlbGeometry? {
        return try {
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            parseGlbBytes(bytes)
        } catch (_: Throwable) {
            null
        }
    }

    fun parseGlbBytes(bytes: ByteArray): ParsedGlbGeometry? {
        if (bytes.size < 20) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = bb.int
        val version = bb.int
        val totalLen = bb.int
        if (magic != GLB_MAGIC || version != 2 || totalLen > bytes.size) return null

        var jsonText: String? = null
        var binOffset = -1
        var binLength = 0

        while (bb.remaining() >= 8) {
            val chunkLen = bb.int
            val chunkType = bb.int
            if (chunkLen < 0 || chunkLen > bb.remaining()) break
            val startPos = bb.position()
            when (chunkType) {
                CHUNK_JSON -> {
                    val jBytes = ByteArray(chunkLen)
                    bb.get(jBytes)
                    jsonText = String(jBytes, Charsets.UTF_8).trim()
                }
                CHUNK_BIN -> {
                    binOffset = startPos
                    binLength = chunkLen
                    bb.position(startPos + chunkLen)
                }
                else -> bb.position(startPos + chunkLen)
            }
        }

        if (jsonText == null || binOffset < 0) return null
        val root = JSONObject(jsonText)
        val meshes = root.optJSONArray("meshes") ?: return null
        if (meshes.length() == 0) return null
        val primArr = meshes.getJSONObject(0).getJSONArray("primitives")
        if (primArr.length() == 0) return null

        val accessors = root.getJSONArray("accessors")
        val bufferViews = root.getJSONArray("bufferViews")
        val materials = root.optJSONArray("materials")
        val binSlice = ByteBuffer.wrap(bytes, binOffset, binLength).slice().order(ByteOrder.LITTLE_ENDIAN)

        fun readFloatAccessor(accIdx: Int, comps: Int): FloatArray {
            if (accIdx < 0 || accIdx >= accessors.length()) return FloatArray(0)
            val acc = accessors.getJSONObject(accIdx)
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val bvOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val stride = bv.optInt("byteStride", comps * 4)
            val count = acc.getInt("count")
            val out = FloatArray(count * comps)
            for (i in 0 until count) {
                val off = bvOffset + i * stride
                for (c in 0 until comps) {
                    out[i * comps + c] = binSlice.getFloat(off + c * 4)
                }
            }
            return out
        }

        fun readJointIndicesAccessor(accIdx: Int): IntArray {
            if (accIdx < 0 || accIdx >= accessors.length()) return IntArray(0)
            val acc = accessors.getJSONObject(accIdx)
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val bvOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val compType = acc.getInt("componentType")
            val elemSize = if (compType == 5121) 4 else 8
            val stride = bv.optInt("byteStride", elemSize)
            val count = acc.getInt("count")
            val out = IntArray(count * 4)
            for (i in 0 until count) {
                val off = bvOffset + i * stride
                for (c in 0..3) {
                    out[i * 4 + c] = if (compType == 5121) {
                        binSlice.get(off + c).toInt() and 0xFF
                    } else {
                        binSlice.getShort(off + c * 2).toInt() and 0xFFFF
                    }
                }
            }
            return out
        }

        val allOutFloats = ArrayList<Float>()
        val allExpJoints = ArrayList<Int>()
        val allExpWeights = ArrayList<Float>()
        val allUniquePos = ArrayList<Float>()
        val allUniqueNorm = ArrayList<Float>()
        val allUniqueJoints = ArrayList<Int>()
        val allUniqueWeights = ArrayList<Float>()
        val allExpToUnique = ArrayList<Int>()
        val primRanges = ArrayList<GlbPrimitiveRange>(primArr.length())

        var firstColorHex = 0xFFFBBF24L
        var anySkinAttrs = false
        var uniqueBaseOffset = 0
        var expandedVertexCursor = 0

        for (pIdx in 0 until primArr.length()) {
            val prim = primArr.getJSONObject(pIdx)
            val attrs = prim.getJSONObject("attributes")
            val posAccIdx = attrs.optInt("POSITION", -1)
            if (posAccIdx < 0) continue

            val normAccIdx = attrs.optInt("NORMAL", -1)
            val uvAccIdx = attrs.optInt("TEXCOORD_0", -1)
            val jointsAccIdx = attrs.optInt("JOINTS_0", -1)
            val weightsAccIdx = attrs.optInt("WEIGHTS_0", -1)
            val idxAccIdx = prim.optInt("indices", -1)

            val posArr = readFloatAccessor(posAccIdx, 3)
            val vCount = posArr.size / 3
            val normArr = if (normAccIdx >= 0) readFloatAccessor(normAccIdx, 3) else FloatArray(vCount * 3) { idx -> if (idx % 3 == 1) 1f else 0f }
            val uvArr = if (uvAccIdx >= 0) readFloatAccessor(uvAccIdx, 2) else FloatArray(vCount * 2)
            val rawJoints = if (jointsAccIdx >= 0) readJointIndicesAccessor(jointsAccIdx) else null
            val rawWeights = if (weightsAccIdx >= 0) readFloatAccessor(weightsAccIdx, 4) else null
            if (rawJoints != null && rawWeights != null) anySkinAttrs = true

            for (ui in 0 until vCount) {
                allUniquePos.add(posArr[ui * 3]); allUniquePos.add(posArr[ui * 3 + 1]); allUniquePos.add(posArr[ui * 3 + 2])
                allUniqueNorm.add(normArr[ui * 3]); allUniqueNorm.add(normArr[ui * 3 + 1]); allUniqueNorm.add(normArr[ui * 3 + 2])
                for (c in 0..3) {
                    allUniqueJoints.add(rawJoints?.getOrElse(ui * 4 + c) { 0 } ?: 0)
                    allUniqueWeights.add(rawWeights?.getOrElse(ui * 4 + c) { if (c == 0) 1f else 0f } ?: if (c == 0) 1f else 0f)
                }
            }

            val indices: IntArray = if (idxAccIdx >= 0) {
                val acc = accessors.getJSONObject(idxAccIdx)
                val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
                val off0 = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
                val count = acc.getInt("count")
                val compType = acc.getInt("componentType")
                IntArray(count) { i ->
                    when (compType) {
                        5121 -> binSlice.get(off0 + i).toInt() and 0xFF
                        5123 -> binSlice.getShort(off0 + i * 2).toInt() and 0xFFFF
                        5125 -> binSlice.getInt(off0 + i * 4)
                        else -> i
                    }
                }
            } else {
                IntArray(vCount) { it }
            }

            for (k in indices.indices) {
                val vi = indices[k].coerceIn(0, (vCount - 1).coerceAtLeast(0))
                allOutFloats.add(posArr[vi * 3])
                allOutFloats.add(posArr[vi * 3 + 1])
                allOutFloats.add(posArr[vi * 3 + 2])
                allOutFloats.add(normArr[vi * 3])
                allOutFloats.add(normArr[vi * 3 + 1])
                allOutFloats.add(normArr[vi * 3 + 2])
                allOutFloats.add(uvArr[vi * 2])
                allOutFloats.add(uvArr[vi * 2 + 1])
                allExpToUnique.add(uniqueBaseOffset + vi)

                if (rawJoints != null && rawWeights != null) {
                    for (c in 0..3) {
                        allExpJoints.add(rawJoints.getOrElse(vi * 4 + c) { 0 })
                        allExpWeights.add(rawWeights.getOrElse(vi * 4 + c) { 0f })
                    }
                } else {
                    allExpJoints.add(0); allExpJoints.add(0); allExpJoints.add(0); allExpJoints.add(0)
                    allExpWeights.add(1f); allExpWeights.add(0f); allExpWeights.add(0f); allExpWeights.add(0f)
                }
            }

            var matName = "material_$pIdx"
            var colorHex = 0xFFFBBF24L
            val matIdx = prim.optInt("material", -1)
            if (matIdx >= 0 && materials != null && matIdx < materials.length()) {
                val matObj = materials.getJSONObject(matIdx)
                matName = matObj.optString("name", matName)
                val pbr = matObj.optJSONObject("pbrMetallicRoughness")
                val base = pbr?.optJSONArray("baseColorFactor")
                if (base != null && base.length() >= 3) {
                    val r = (base.getDouble(0) * 255).toInt().coerceIn(0, 255)
                    val g = (base.getDouble(1) * 255).toInt().coerceIn(0, 255)
                    val b = (base.getDouble(2) * 255).toInt().coerceIn(0, 255)
                    colorHex = ((r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong())
                }
            }
            if (pIdx == 0) firstColorHex = colorHex

            primRanges.add(
                GlbPrimitiveRange(
                    materialName = matName,
                    baseColorHex = colorHex,
                    startVertex = expandedVertexCursor,
                    vertexCount = indices.size
                )
            )
            expandedVertexCursor += indices.size
            uniqueBaseOffset += vCount
        }

        if (expandedVertexCursor == 0) return null

        val out = allOutFloats.toFloatArray()
        val expJoints = if (anySkinAttrs) allExpJoints.toIntArray() else null
        val expWeights = if (anySkinAttrs) allExpWeights.toFloatArray() else null

        // Parse nodes
        val nodesList = buildList {
            val nodesArr = root.optJSONArray("nodes")
            if (nodesArr != null) {
                for (i in 0 until nodesArr.length()) {
                    val n = nodesArr.getJSONObject(i)
                    val chArr = n.optJSONArray("children")
                    val children = if (chArr != null) IntArray(chArr.length()) { idx -> chArr.getInt(idx) } else IntArray(0)
                    val tArr = n.optJSONArray("translation")
                    val tr = if (tArr != null && tArr.length() >= 3) floatArrayOf(tArr.getDouble(0).toFloat(), tArr.getDouble(1).toFloat(), tArr.getDouble(2).toFloat()) else floatArrayOf(0f, 0f, 0f)
                    val rArr = n.optJSONArray("rotation")
                    val rot = if (rArr != null && rArr.length() >= 4) floatArrayOf(rArr.getDouble(0).toFloat(), rArr.getDouble(1).toFloat(), rArr.getDouble(2).toFloat(), rArr.getDouble(3).toFloat()) else floatArrayOf(0f, 0f, 0f, 1f)
                    val sArr = n.optJSONArray("scale")
                    val sc = if (sArr != null && sArr.length() >= 3) floatArrayOf(sArr.getDouble(0).toFloat(), sArr.getDouble(1).toFloat(), sArr.getDouble(2).toFloat()) else floatArrayOf(1f, 1f, 1f)
                    add(GlbNodeData(n.optString("name", "node_$i"), children, tr, rot, sc))
                }
            }
        }

        val parentOf = IntArray(nodesList.size) { -1 }
        for (i in nodesList.indices) {
            for (child in nodesList[i].children) {
                if (child in nodesList.indices) parentOf[child] = i
            }
        }

        // Parse first skin if available
        var skinData: GlbSkinData? = null
        val jointNameMap = LinkedHashMap<String, Int>()
        val skinsArr = root.optJSONArray("skins")
        if (skinsArr != null && skinsArr.length() > 0) {
            val skObj = skinsArr.getJSONObject(0)
            val jArr = skObj.getJSONArray("joints")
            val jointIndices = IntArray(jArr.length()) { jArr.getInt(it) }
            for (j in jointIndices.indices) {
                val nIdx = jointIndices[j]
                if (nIdx in nodesList.indices) {
                    jointNameMap[nodesList[nIdx].name] = j
                }
            }
            val ibmAccIdx = skObj.optInt("inverseBindMatrices", -1)
            val ibmFloats = if (ibmAccIdx >= 0) {
                readFloatAccessor(ibmAccIdx, 16)
            } else {
                FloatArray(jointIndices.size * 16).apply {
                    for (j in jointIndices.indices) {
                        val base = j * 16
                        this[base] = 1f; this[base + 5] = 1f; this[base + 10] = 1f; this[base + 15] = 1f
                    }
                }
            }
            skinData = GlbSkinData(jointIndices, ibmFloats)
        }

        // Parse animations
        val animClips = buildList {
            val animsArr = root.optJSONArray("animations")
            if (animsArr != null) {
                for (a in 0 until animsArr.length()) {
                    val animObj = animsArr.getJSONObject(a)
                    val samplers = animObj.getJSONArray("samplers")
                    val chArr = animObj.getJSONArray("channels")
                    var maxDur = 0f
                    val parsedChannels = buildList {
                        for (c in 0 until chArr.length()) {
                            val chObj = chArr.getJSONObject(c)
                            val target = chObj.getJSONObject("target")
                            val nodeIdx = target.optInt("node", -1)
                            val path = target.optString("path", "")
                            val sampler = samplers.getJSONObject(chObj.getInt("sampler"))
                            val times = readFloatAccessor(sampler.getInt("input"), 1)
                            if (times.isNotEmpty() && times.last() > maxDur) maxDur = times.last()
                            val comps = if (path == "rotation") 4 else 3
                            val values = readFloatAccessor(sampler.getInt("output"), comps)
                            add(GlbAnimChannelData(nodeIdx, path, times, values, comps))
                        }
                    }
                    add(GlbAnimationClip(animObj.optString("name", "clip_$a"), maxDur, parsedChannels))
                }
            }
        }

        return ParsedGlbGeometry(
            interleavedVertices = out,
            baseColorHex = firstColorHex,
            triangleCount = expandedVertexCursor / 3,
            nodes = nodesList,
            skin = skinData,
            animations = animClips,
            expandedJoints = expJoints,
            expandedWeights = expWeights,
            primitives = primRanges,
            jointIndexByName = jointNameMap,
            parentOfNode = parentOf,
            uniquePositions = if (anySkinAttrs) allUniquePos.toFloatArray() else null,
            uniqueNormals = if (anySkinAttrs) allUniqueNorm.toFloatArray() else null,
            uniqueJoints = if (anySkinAttrs) allUniqueJoints.toIntArray() else null,
            uniqueWeights = if (anySkinAttrs) allUniqueWeights.toFloatArray() else null,
            expandedToUniqueIndex = if (anySkinAttrs) allExpToUnique.toIntArray() else null
        )
    }
}
