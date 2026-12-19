package com.dustline.game

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30 as GL
import android.opengl.GLUtils
import android.opengl.Matrix
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object CharRig {
    val BONES = arrayOf("body", "thighL", "thighR", "shinL", "shinR", "upperL", "upperR", "foreL", "foreR", "handL", "handR", "head")
    const val NB = 62
    val NECK = floatArrayOf(0f, 1.50f, 0f)
    const val SCALE = 0.96f
}

class CharPose {
    var mode = RIFLE
    var walk = 0f
    var speed = 0f
    var sprint = false
    var crouch = 0f
    var headYaw = 0f
    var headPitch = 0f
    var aimPitch = 0f
    var airT = 0f

    var jumpT = -1f; var jumpW = 0f; var jumpDrop = 0f
    var outLean = 0f; var outDrop = 0f
    var prone = 0f
    var supine = 0f
    var swim = 0f
    val gunFrame = FloatArray(16); var hasGun = false
    var gunId: String? = null

    var time = 0f
    var punchU = -1f
    var punchKind = 0

    var exTw = 0f
    var exArmLx = 0f; var exArmRx = 0f; var exArmLz = 0f; var exArmRz = 0f
    var exForeLx = 0f; var exForeRx = 0f; var exForeLz = 0f; var exForeRz = 0f
    var exLegLx = 0f; var exLegRx = 0f; var exLegLz = 0f; var exLegRz = 0f; var exKneeL = 0f; var exKneeR = 0f

    companion object { const val RIFLE = 0; const val RELAXED = 1; const val DIVE = 3; const val CHUTE = 4; const val AIR = 5; const val BOX = 6 }
}

object BoxAnim {
    const val JAB = 0; const val CROSS = 1; const val HOOK = 2; const val UPPER = 3
    val GUARD = floatArrayOf(0.336f, -0.117f, 2.222f, 0.506f)
    private val KEYS = arrayOf(
        arrayOf(floatArrayOf(0f, 0.336f, -0.117f, 2.222f, 0.506f), floatArrayOf(0.10f, -0.006f, -0.231f, 2.352f, 0.485f), floatArrayOf(0.36f, 1.572f, 0.133f, 0.03f, 0.204f), floatArrayOf(0.55f, 1.572f, 0.133f, 0.03f, 0.204f), floatArrayOf(1f, 0.336f, -0.117f, 2.222f, 0.506f)),
        arrayOf(floatArrayOf(0f, 0.336f, -0.117f, 2.222f, 0.506f), floatArrayOf(0.16f, -0.006f, -0.231f, 2.352f, 0.485f), floatArrayOf(0.42f, 1.545f, 0.251f, 0.03f, 0.099f), floatArrayOf(0.60f, 1.545f, 0.251f, 0.03f, 0.099f), floatArrayOf(1f, 0.336f, -0.117f, 2.222f, 0.506f)),
        arrayOf(floatArrayOf(0f, 0.336f, -0.117f, 2.222f, 0.506f), floatArrayOf(0.22f, 0.926f, -1.249f, 1.814f, 1.0f), floatArrayOf(0.50f, 1.143f, -0.306f, 1.369f, 1.0f), floatArrayOf(0.65f, 1.143f, -0.306f, 1.369f, 1.0f), floatArrayOf(1f, 0.336f, -0.117f, 2.222f, 0.506f)),
        arrayOf(floatArrayOf(0f, 0.336f, -0.117f, 2.222f, 0.506f), floatArrayOf(0.25f, -0.055f, -0.185f, 1.308f, 0.562f), floatArrayOf(0.52f, 0.813f, 0.142f, 1.647f, 0.437f), floatArrayOf(0.66f, 0.813f, 0.142f, 1.647f, 0.437f), floatArrayOf(1f, 0.336f, -0.117f, 2.222f, 0.506f))
    )
    val PEAK = floatArrayOf(0.36f, 0.42f, 0.50f, 0.52f)
    val HOLD = floatArrayOf(0.55f, 0.60f, 0.65f, 0.66f)
    fun leftArm(kind: Int) = kind == JAB || kind == HOOK
    val TWIST = floatArrayOf(-0.06f, 0.40f, -0.22f, 0.28f)
    val LEAN = floatArrayOf(-0.06f, -0.10f, -0.08f, -0.04f)
    const val STANCE_TWIST = -0.22f
    val DAMAGE = floatArrayOf(15f, 24f, 28f, 26f)
    val COOLDOWN = floatArrayOf(0.34f, 0.46f, 0.52f, 0.50f)
    val DURATION = floatArrayOf(0.30f, 0.38f, 0.44f, 0.42f)

    private fun sstep(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
    fun sample(kind: Int, u: Float, out: FloatArray) {
        val k = KEYS[kind.coerceIn(0, 3)]; val uu = u.coerceIn(0f, 1f)
        var i = 0
        while (i < k.size - 2 && uu > k[i + 1][0]) i++
        val a = k[i]; val b = k[i + 1]
        val t = sstep((uu - a[0]) / (b[0] - a[0]))
        for (j in 0..3) out[j] = a[j + 1] + (b[j + 1] - a[j + 1]) * t
    }
    fun envelope(kind: Int, u: Float): Float {
        val kk = kind.coerceIn(0, 3)
        return if (u <= 0f) 0f else if (u < PEAK[kk]) sstep(u / PEAK[kk]) else if (u < HOLD[kk]) 1f else 1f - sstep((u - HOLD[kk]) / (1f - HOLD[kk]))
    }
}

object Gait {
    fun cadence(v: Float): Float = min(1.9f + 0.215f * v, 4.2f)
    fun omega(v: Float, crouch: Boolean = false, prone: Boolean = false): Float {
        val k = (v / 0.8f).coerceIn(0f, 1f); val kk = k * k * (3f - 2f * k)
        val c = cadence(v) * (if (prone) 0.45f else if (crouch) 0.6f else 1f)
        return Math.PI.toFloat() * c * kk
    }
    fun amp(v: Float): Float = (0.50f + 0.065f * v).coerceIn(0.50f, 1.10f)
}

/**
 * Full glTF 2.0 / GLB Skeletal Animated Character Model.
 * Parses the 62-joint hierarchy, skins (including alternate IBMs like Adventurer Backpack),
 * PBR baseColorFactor materials (converted linear -> sRGB), and all 24 animation clips.
 */
class CharModel(ctx: Context, val id: String) {
    /** partKind: 0 = skin/face/hair (fixed), 1 = top/shirt, 2 = pants/boots */
    class Prim(val vao: Int, val count: Int, val useShort: Boolean, val skinIdx: Int, val r: Float, val g: Float, val b: Float, val partKind: Int, val nodeIdx: Int = 0, val texId: Int = 0)
    private class Channel(val node: Int, val path: Int, val times: FloatArray, val vals: FloatArray) // 0=T(3), 1=R(4), 2=S(3)
    private class Clip(val dur: Float, val channels: Array<Channel>)
    private class Skin(val joints: IntArray, val ibms: FloatArray) // ibms = joints.size * 16

    val prims = ArrayList<Prim>()
    var vertexCount = 0

    private val nodeCount: Int
    private val nodeParent: IntArray
    private val nodeCanNames: Array<String>
    private val nodeOrder: IntArray // topological order from root down
    private val baseT: Array<FloatArray>
    private val baseR: Array<FloatArray>
    private val baseS: Array<FloatArray>
    private val curT: Array<FloatArray>
    private val curR: Array<FloatArray>
    private val curS: Array<FloatArray>
    private val worldMats: Array<FloatArray>
    private val skins: List<Skin>
    val hasSkins: Boolean get() = skins.isNotEmpty()
    private val clips = HashMap<String, Clip>()

    // Named semantic joint node indices for procedural aim / crouch / prone / gun attachment / IK
    private var rootNodeIdx = 0
    private var bodyNodeIdx = -1
    private var hipsNodeIdx = -1
    private var torsoNodeIdx = -1
    private var chestNodeIdx = -1
    private var headNodeIdx = -1
    private var upperArmLIdx = -1
    private var lowerArmLIdx = -1
    private var wristLIdx = -1
    private var upperArmRIdx = -1
    private var lowerArmRIdx = -1
    private var wristRIdx = -1
    private var upperLegLIdx = -1
    private var lowerLegLIdx = -1
    private var lowerLegLEndIdx = -1
    private var upperLegRIdx = -1
    private var lowerLegRIdx = -1
    private var lowerLegREndIdx = -1
    private var footLIdx = -1
    private var ptLIdx = -1
    private var footRIdx = -1
    private var ptRIdx = -1

    private var footLSubtree = IntArray(0)
    private var footRSubtree = IntArray(0)
    private var footDetachedL = false
    private var footDetachedR = false
    private var hipsSubtree = IntArray(0)
    private var torsoSubtree = IntArray(0)
    private var chestSubtree = IntArray(0)
    private var headSubtree = IntArray(0)
    private var legLUpperSubtree = IntArray(0)
    private var legLLowerSubtree = IntArray(0)
    private var legRUpperSubtree = IntArray(0)
    private var legRLowerSubtree = IntArray(0)
    private var armLUpperSubtree = IntArray(0)
    private var armLLowerSubtree = IntArray(0)
    private var armRUpperSubtree = IntArray(0)
    private var armRLowerSubtree = IntArray(0)

    private val tmpM = FloatArray(16)
    private val locM = FloatArray(16)
    private val rotQ = FloatArray(4)
    private val clipAnkleL = FloatArray(3)
    private val clipAnkleR = FloatArray(3)
    private val rotMat3 = FloatArray(9)

    init {
        val raw = ctx.assets.open("models/characters/$id.glb").use { it.readBytes() }
        val hdr = ByteBuffer.wrap(raw, 0, 20).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLen = hdr.getInt(12)
        val g = JSONObject(String(raw, 20, jsonLen, Charsets.UTF_8))
        val binStart = 20 + jsonLen + 8
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)

        val accessors = g.getJSONArray("accessors")
        val bufViews = g.getJSONArray("bufferViews")

        fun accOffsetStride(idx: Int): IntArray {
            val a = accessors.getJSONObject(idx)
            val bv = bufViews.getJSONObject(a.getInt("bufferView"))
            val off = binStart + bv.optInt("byteOffset", 0) + a.optInt("byteOffset", 0)
            val count = a.getInt("count")
            val ct = a.getInt("componentType")
            val nc = when (a.getString("type")) {
                "SCALAR" -> 1; "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; "MAT4" -> 16; else -> 1
            }
            val elemBytes = when (ct) { 5120, 5121 -> 1; 5122, 5123 -> 2; else -> 4 } * nc
            val stride = bv.optInt("byteStride", elemBytes).let { if (it == 0) elemBytes else it }
            return intArrayOf(off, count, ct, nc, stride)
        }

        fun readFloats(idx: Int): FloatArray {
            val meta = accOffsetStride(idx)
            val off = meta[0]; val count = meta[1]; val ct = meta[2]; val nc = meta[3]; val stride = meta[4]
            val out = FloatArray(count * nc)
            for (i in 0 until count) {
                val base = off + i * stride
                for (c in 0 until nc) {
                    out[i * nc + c] = when (ct) {
                        5126 -> bb.getFloat(base + c * 4)
                        5121 -> (bb.get(base + c).toInt() and 0xFF) / 255f
                        5123 -> (bb.getShort(base + c * 2).toInt() and 0xFFFF) / 65535f
                        5120 -> max(-1f, bb.get(base + c) / 127f)
                        5122 -> max(-1f, bb.getShort(base + c * 2) / 32767f)
                        else -> 0f
                    }
                }
            }
            return out
        }

        fun readInts(idx: Int): IntArray {
            val meta = accOffsetStride(idx)
            val off = meta[0]; val count = meta[1]; val ct = meta[2]; val nc = meta[3]; val stride = meta[4]
            val out = IntArray(count * nc)
            for (i in 0 until count) {
                val base = off + i * stride
                for (c in 0 until nc) {
                    out[i * nc + c] = when (ct) {
                        5121 -> bb.get(base + c).toInt() and 0xFF
                        5123 -> bb.getShort(base + c * 2).toInt() and 0xFFFF
                        5125 -> bb.getInt(base + c * 4)
                        else -> 0
                    }
                }
            }
            return out
        }

        // Materials (glTF linear baseColorFactor -> sRGB for our un-tonemapped ES3 shader + embedded baseColorTexture)
        val matsArr = g.optJSONArray("materials")
        val texArr = g.optJSONArray("textures")
        val imgArr = g.optJSONArray("images")
        val matCols = Array(matsArr?.length() ?: 0) { floatArrayOf(1f, 1f, 1f) }
        val matNames = Array(matsArr?.length() ?: 0) { "" }
        val matTex = IntArray(matsArr?.length() ?: 0) { 0 }
        val uploadedImgs = HashMap<Int, Int>()
        if (matsArr != null) {
            for (mi in 0 until matsArr.length()) {
                val mObj = matsArr.getJSONObject(mi)
                matNames[mi] = mObj.optString("name", "")
                val pbr = mObj.optJSONObject("pbrMetallicRoughness")
                val bcf = pbr?.optJSONArray("baseColorFactor")
                if (bcf != null && bcf.length() >= 3) {
                    for (c in 0..2) {
                        val lin = bcf.getDouble(c).toFloat().coerceIn(0f, 1f)
                        matCols[mi][c] = lin.pow(1f / 2.2f).coerceIn(0f, 1f)
                    }
                } else {
                    matCols[mi] = floatArrayOf(1f, 1f, 1f)
                }
                val bcTex = pbr?.optJSONObject("baseColorTexture")
                if (bcTex != null && texArr != null && imgArr != null) {
                    val texIdx = bcTex.optInt("index", -1)
                    if (texIdx in 0 until texArr.length()) {
                        val srcIdx = texArr.getJSONObject(texIdx).optInt("source", -1)
                        if (srcIdx in 0 until imgArr.length()) {
                            val cached = uploadedImgs[srcIdx]
                            if (cached != null) {
                                matTex[mi] = cached
                            } else {
                                val imObj = imgArr.getJSONObject(srcIdx)
                                val bvIdx = imObj.optInt("bufferView", -1)
                                if (bvIdx in 0 until bufViews.length()) {
                                    val bv = bufViews.getJSONObject(bvIdx)
                                    val off = binStart + bv.optInt("byteOffset", 0)
                                    val len = bv.optInt("byteLength", 0)
                                    if (len > 0 && off + len <= raw.size) {
                                        val bmp = try {
                                            BitmapFactory.decodeByteArray(raw, off, len)
                                        } catch (_: Throwable) { null }
                                        if (bmp != null) {
                                            val tids = IntArray(1)
                                            GL.glGenTextures(1, tids, 0)
                                            val tid = tids[0]
                                            GL.glBindTexture(GL.GL_TEXTURE_2D, tid)
                                            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_REPEAT)
                                            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_REPEAT)
                                            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR)
                                            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
                                            GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, bmp, 0)
                                            GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
                                            bmp.recycle()
                                            uploadedImgs[srcIdx] = tid
                                            matTex[mi] = tid
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Nodes
        val nodesArr = g.getJSONArray("nodes")
        nodeCount = nodesArr.length()
        nodeParent = IntArray(nodeCount) { -1 }
        nodeCanNames = Array(nodeCount) { "" }
        baseT = Array(nodeCount) { floatArrayOf(0f, 0f, 0f) }
        baseR = Array(nodeCount) { floatArrayOf(0f, 0f, 0f, 1f) }
        baseS = Array(nodeCount) { floatArrayOf(1f, 1f, 1f) }
        curT = Array(nodeCount) { floatArrayOf(0f, 0f, 0f) }
        curR = Array(nodeCount) { floatArrayOf(0f, 0f, 0f, 1f) }
        curS = Array(nodeCount) { floatArrayOf(1f, 1f, 1f) }
        worldMats = Array(nodeCount) { FloatArray(16) }

        val nodeMesh = IntArray(nodeCount) { -1 }
        val nodeSkin = IntArray(nodeCount) { -1 }

        for (ni in 0 until nodeCount) {
            val nd = nodesArr.getJSONObject(ni)
            val nm = CharacterAnimationLibrary.canonicalBoneName(nd.optString("name", ""))
            nodeCanNames[ni] = nm
            when (nm) {
                "RootNode" -> rootNodeIdx = ni
                "Body", "Root" -> if (bodyNodeIdx < 0 || nm == "Body") bodyNodeIdx = ni
                "Hips" -> hipsNodeIdx = ni
                "Torso" -> torsoNodeIdx = ni
                "Chest" -> chestNodeIdx = ni
                "Head" -> headNodeIdx = ni
                "UpperArm.L" -> upperArmLIdx = ni
                "LowerArm.L" -> lowerArmLIdx = ni
                "Wrist.L" -> wristLIdx = ni
                "UpperArm.R" -> upperArmRIdx = ni
                "LowerArm.R" -> lowerArmRIdx = ni
                "Wrist.R" -> wristRIdx = ni
                "UpperLeg.L" -> upperLegLIdx = ni
                "LowerLeg.L" -> lowerLegLIdx = ni
                "LowerLeg.L_end" -> lowerLegLEndIdx = ni
                "UpperLeg.R" -> upperLegRIdx = ni
                "LowerLeg.R" -> lowerLegRIdx = ni
                "LowerLeg.R_end" -> lowerLegREndIdx = ni
                "Foot.L" -> footLIdx = ni
                "PT.L" -> ptLIdx = ni
                "Foot.R" -> footRIdx = ni
                "PT.R" -> ptRIdx = ni
            }
            if (nd.has("mesh")) nodeMesh[ni] = nd.getInt("mesh")
            if (nd.has("skin")) nodeSkin[ni] = nd.getInt("skin")
            nd.optJSONArray("translation")?.let { for (k in 0..2) baseT[ni][k] = it.getDouble(k).toFloat() }
            nd.optJSONArray("rotation")?.let { for (k in 0..3) baseR[ni][k] = it.getDouble(k).toFloat() }
            nd.optJSONArray("scale")?.let { for (k in 0..2) baseS[ni][k] = it.getDouble(k).toFloat() }
            nd.optJSONArray("children")?.let { ch -> for (k in 0 until ch.length()) nodeParent[ch.getInt(k)] = ni }
        }

        // Topological BFS order so parents always compute before children
        val ord = IntArray(nodeCount)
        var oi = 0
        val q = ArrayDeque<Int>()
        for (ni in 0 until nodeCount) if (nodeParent[ni] < 0) q.add(ni)
        while (q.isNotEmpty()) {
            val u = q.removeFirst()
            ord[oi++] = u
            nodesArr.getJSONObject(u).optJSONArray("children")?.let { ch ->
                for (k in 0 until ch.length()) q.add(ch.getInt(k))
            }
        }
        while (oi < nodeCount) { ord[oi] = oi; oi++ }
        nodeOrder = ord

        fun collectSubtree(vararg roots: Int): IntArray {
            val set = LinkedHashSet<Int>()
            val stk = ArrayDeque<Int>()
            for (rt in roots) if (rt >= 0 && set.add(rt)) stk.add(rt)
            while (stk.isNotEmpty()) {
                val u = stk.removeFirst()
                nodesArr.getJSONObject(u).optJSONArray("children")?.let { ch ->
                    for (k in 0 until ch.length()) {
                        val c = ch.getInt(k)
                        if (set.add(c)) stk.add(c)
                    }
                }
            }
            return set.toIntArray()
        }
        fun isDescendant(node: Int, ancestor: Int): Boolean {
            if (node < 0 || ancestor < 0) return false
            var cur = nodeParent[node]
            while (cur >= 0) {
                if (cur == ancestor) return true
                cur = nodeParent[cur]
            }
            return false
        }
        footLSubtree = collectSubtree(footLIdx, ptLIdx)
        footRSubtree = collectSubtree(footRIdx, ptRIdx)
        footDetachedL = footLIdx >= 0 && lowerLegLIdx >= 0 && !isDescendant(footLIdx, lowerLegLIdx)
        footDetachedR = footRIdx >= 0 && lowerLegRIdx >= 0 && !isDescendant(footRIdx, lowerLegRIdx)
        hipsSubtree = collectSubtree(if (hipsNodeIdx >= 0) hipsNodeIdx else bodyNodeIdx)
        torsoSubtree = collectSubtree(torsoNodeIdx)
        chestSubtree = collectSubtree(chestNodeIdx)
        headSubtree = collectSubtree(headNodeIdx)
        legLUpperSubtree = collectSubtree(upperLegLIdx)
        legLLowerSubtree = collectSubtree(lowerLegLIdx)
        legRUpperSubtree = collectSubtree(upperLegRIdx)
        legRLowerSubtree = collectSubtree(lowerLegRIdx)
        armLUpperSubtree = collectSubtree(upperArmLIdx)
        armLLowerSubtree = collectSubtree(lowerArmLIdx)
        armRUpperSubtree = collectSubtree(upperArmRIdx)
        armRLowerSubtree = collectSubtree(lowerArmRIdx)

        // Skins (optional so static / un-skinned future characters still load and animate via node hierarchy)
        val skinsArr = g.optJSONArray("skins")
        val skList = ArrayList<Skin>(skinsArr?.length() ?: 0)
        if (skinsArr != null) {
            for (si in 0 until skinsArr.length()) {
                val sk = skinsArr.getJSONObject(si)
                val ja = sk.getJSONArray("joints")
                val joints = IntArray(ja.length()) { ja.getInt(it) }
                val ibms = readFloats(sk.getInt("inverseBindMatrices"))
                skList.add(Skin(joints, ibms))
            }
        }
        skins = skList

        // Animations (GLB native clips first, then backfill any missing clips from CharacterAnimationLibrary)
        g.optJSONArray("animations")?.let { anims ->
            for (ai in 0 until anims.length()) {
                val a = anims.getJSONObject(ai)
                val fullName = a.optString("name", "")
                val rawShort = fullName.substringAfter('|').trim()
                val shortName = when (rawShort.lowercase()) {
                    "walk" -> "Walk"
                    "run" -> "Run"
                    "idle" -> "Idle"
                    "death" -> "Death"
                    "run_shoot" -> "Run_Shoot"
                    "idle_gun" -> "Idle_Gun"
                    "idle_neutral" -> "Idle_Neutral"
                    "gun_shoot" -> "Gun_Shoot"
                    "punch_left" -> "Punch_Left"
                    "punch_right" -> "Punch_Right"
                    "hitrecieve", "hitreceive" -> "HitRecieve"
                    else -> rawShort
                }
                val sampArr = a.getJSONArray("samplers")
                val chArr = a.getJSONArray("channels")
                val chList = ArrayList<Channel>(chArr.length())
                var maxDur = 0.01f
                for (ci in 0 until chArr.length()) {
                    val ch = chArr.getJSONObject(ci)
                    val tgt = ch.getJSONObject("target")
                    val pathStr = tgt.optString("path", "")
                    val path = when (pathStr) { "translation" -> 0; "rotation" -> 1; "scale" -> 2; else -> -1 }
                    if (path < 0 || !tgt.has("node")) continue
                    val sp = sampArr.getJSONObject(ch.getInt("sampler"))
                    val times = readFloats(sp.getInt("input"))
                    val vals = readFloats(sp.getInt("output"))
                    if (times.isNotEmpty() && times.last() > maxDur) maxDur = times.last()
                    chList.add(Channel(tgt.getInt("node"), path, times, vals))
                }
                clips[shortName] = Clip(maxDur, chList.toTypedArray())
            }
        }

        val bank = CharacterAnimationLibrary.loadBank(ctx)
        val isCmScaledRig = rootNodeIdx in baseS.indices &&
            (baseS[rootNodeIdx][0] < 0.1f || baseS[rootNodeIdx][1] < 0.1f || baseS[rootNodeIdx][2] < 0.1f)
        val sharedRigCompatible = !isCmScaledRig && run {
            val idle = bank["Idle"] ?: return@run false
            val uLeg = upperLegLIdx
            if (uLeg < 0) return@run true
            val ch = idle.channels.firstOrNull { it.canonicalBone == "UpperLeg.L" && it.path == 1 && it.vals.size >= 4 }
                ?: return@run true
            val bx = baseR[uLeg][0]; val by = baseR[uLeg][1]; val bz = baseR[uLeg][2]; val bw = baseR[uLeg][3]
            val bl = max(1e-6f, sqrt(bx * bx + by * by + bz * bz + bw * bw))
            val qx = ch.vals[0]; val qy = ch.vals[1]; val qz = ch.vals[2]; val qw = ch.vals[3]
            val ql = max(1e-6f, sqrt(qx * qx + qy * qy + qz * qz + qw * qw))
            val dot = kotlin.math.abs((bx * qx + by * qy + bz * qz + bw * qw) / (bl * ql))
            dot > 0.93f // <= ~43 deg rest-pose difference
        }
        if (bank.isNotEmpty() && sharedRigCompatible) {
            val boneToNode = HashMap<String, Int>(nodeCount * 2)
            for (ni in 0 until nodeCount) {
                val bn = nodeCanNames[ni]
                if (bn.isNotEmpty() && !boneToNode.containsKey(bn)) boneToNode[bn] = ni
            }
            for ((clipName, sharedClip) in bank) {
                if (clips.containsKey(clipName)) continue
                val bound = ArrayList<Channel>(sharedClip.channels.size)
                for (sc in sharedClip.channels) {
                    val targetNi = boneToNode[sc.canonicalBone] ?: continue
                    bound.add(Channel(targetNi, sc.path, sc.times, sc.vals))
                }
                if (bound.isNotEmpty()) {
                    clips[clipName] = Clip(sharedClip.dur, bound.toTypedArray())
                }
            }
        }

        // Meshes & Primitives grouped by mesh node
        val meshesArr = g.getJSONArray("meshes")
        for (ni in 0 until nodeCount) {
            val mi = nodeMesh[ni]
            if (mi < 0) continue
            val sIdx = nodeSkin[ni].coerceAtLeast(0)
            val primArr = meshesArr.getJSONObject(mi).getJSONArray("primitives")
            for (pi in 0 until primArr.length()) {
                val p = primArr.getJSONObject(pi)
                val attrs = p.getJSONObject("attributes")
                val pos = readFloats(attrs.getInt("POSITION"))
                val nVerts = pos.size / 3
                val nor = if (attrs.has("NORMAL")) readFloats(attrs.getInt("NORMAL")) else FloatArray(nVerts * 3)
                val uvs = if (attrs.has("TEXCOORD_0")) readFloats(attrs.getInt("TEXCOORD_0")) else FloatArray(nVerts * 2)
                val joints = if (attrs.has("JOINTS_0")) readInts(attrs.getInt("JOINTS_0")) else IntArray(nVerts * 4)
                val weights = if (attrs.has("WEIGHTS_0")) readFloats(attrs.getInt("WEIGHTS_0")) else FloatArray(nVerts * 4) { if (it % 4 == 0) 1f else 0f }
                val indices = readInts(p.getInt("indices"))
                val matIdx = p.optInt("material", 0)
                val col = if (matIdx in matCols.indices) matCols[matIdx] else floatArrayOf(1f, 1f, 1f)
                val texId = if (matIdx in matTex.indices) matTex[matIdx] else 0
                val mName = if (matIdx in matNames.indices) matNames[matIdx] else ""
                var sumY = 0f
                for (v in 0 until nVerts) sumY += pos[v * 3 + 1]
                val avgY = if (nVerts > 0) sumY / nVerts else 1.0f
                val partKind = if (texId != 0) 0 else classifyMat(mName, avgY)

                val vb = FloatArray(nVerts * 16)
                for (v in 0 until nVerts) {
                    val o = v * 16
                    vb[o] = pos[v * 3]; vb[o + 1] = pos[v * 3 + 1]; vb[o + 2] = pos[v * 3 + 2]
                    vb[o + 3] = nor[v * 3]; vb[o + 4] = nor[v * 3 + 1]; vb[o + 5] = nor[v * 3 + 2]
                    var ws = 0f
                    for (k in 0..3) ws += weights[v * 4 + k]
                    if (ws <= 1e-6f) ws = 1f
                    for (k in 0..3) {
                        vb[o + 6 + k] = joints[v * 4 + k].coerceIn(0, CharRig.NB - 1).toFloat()
                        vb[o + 10 + k] = weights[v * 4 + k] / ws
                    }
                    vb[o + 14] = uvs[v * 2]; vb[o + 15] = uvs[v * 2 + 1]
                }
                prims.add(upload(vb, nVerts, indices, sIdx, col[0], col[1], col[2], partKind, ni, texId))
                vertexCount += nVerts
            }
        }
    }

    private fun classifyMat(name: String, avgY: Float): Int {
        val n = name.lowercase()
        if (n.contains("skin") || n.contains("eyebrow") || n == "eye" || n.contains("hair") ||
            n.contains("moustache") || n.contains("visor") || n.contains("earring") || n == "gold"
        ) return 0
        if (n.contains("green") || n.contains("suit") || n.contains("tie") || n.contains("purple") ||
            n.contains("yellow") || n.contains("vest") || n.contains("red") || n == "blue" ||
            n.contains("scifi_light") || n == "swat" || n == "beige" ||
            (avgY >= 0.90f && !n.contains("black") && !n.contains("brown") && !n.contains("grey"))
        ) return 1
        return 2
    }

    private fun upload(v: FloatArray, nVerts: Int, idx: IntArray, skinIdx: Int, r: Float, g: Float, b: Float, partKind: Int, nodeIdx: Int = 0, texId: Int = 0): Prim {
        val vao = IntArray(1); GL.glGenVertexArrays(1, vao, 0); GL.glBindVertexArray(vao[0])
        val bufs = IntArray(2); GL.glGenBuffers(2, bufs, 0)
        val vb = ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder()); vb.asFloatBuffer().put(v)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, bufs[0]); GL.glBufferData(GL.GL_ARRAY_BUFFER, v.size * 4, vb, GL.GL_STATIC_DRAW)
        val useShort = nVerts <= 65535
        if (useShort) {
            val ib = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder())
            val sb = ib.asShortBuffer()
            for (i in idx.indices) sb.put(idx[i].toShort())
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, bufs[1]); GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, idx.size * 2, ib, GL.GL_STATIC_DRAW)
        } else {
            val ib = ByteBuffer.allocateDirect(idx.size * 4).order(ByteOrder.nativeOrder()); ib.asIntBuffer().put(idx)
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, bufs[1]); GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, idx.size * 4, ib, GL.GL_STATIC_DRAW)
        }
        val st = 64
        GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 3, GL.GL_FLOAT, false, st, 0)
        GL.glEnableVertexAttribArray(1); GL.glVertexAttribPointer(1, 3, GL.GL_FLOAT, false, st, 12)
        GL.glEnableVertexAttribArray(2); GL.glVertexAttribPointer(2, 4, GL.GL_FLOAT, false, st, 24)
        GL.glEnableVertexAttribArray(3); GL.glVertexAttribPointer(3, 4, GL.GL_FLOAT, false, st, 40)
        GL.glEnableVertexAttribArray(4); GL.glVertexAttribPointer(4, 2, GL.GL_FLOAT, false, st, 56)
        GL.glBindVertexArray(0)
        return Prim(vao[0], idx.size, useShort, skinIdx, r, g, b, partKind, nodeIdx, texId)
    }

    private fun sampleClip(clip: Clip?, tSec: Float) {
        if (clip == null) return
        val t = if (clip.dur > 1e-4f) ((tSec % clip.dur) + clip.dur) % clip.dur else 0f
        for (ch in clip.channels) {
            val times = ch.times
            if (times.isEmpty()) continue
            var k = 0
            if (t >= times.last()) {
                k = times.size - 1
            } else {
                var lo = 0; var hi = times.size - 1
                while (lo + 1 < hi) {
                    val mid = (lo + hi) ushr 1
                    if (times[mid] <= t) lo = mid else hi = mid
                }
                k = lo
            }
            val kNext = min(k + 1, times.size - 1)
            val f = if (k == kNext) 0f else ((t - times[k]) / max(1e-6f, times[kNext] - times[k])).coerceIn(0f, 1f)
            val ni = ch.node
            when (ch.path) {
                0 -> {
                    val dst = curT[ni]; val v0 = k * 3; val v1 = kNext * 3
                    for (c in 0..2) dst[c] = ch.vals[v0 + c] + (ch.vals[v1 + c] - ch.vals[v0 + c]) * f
                }
                1 -> {
                    val dst = curR[ni]; val v0 = k * 4; val v1 = kNext * 4
                    var bx = ch.vals[v1]; var by = ch.vals[v1 + 1]; var bz = ch.vals[v1 + 2]; var bw = ch.vals[v1 + 3]
                    val ax = ch.vals[v0]; val ay = ch.vals[v0 + 1]; val az = ch.vals[v0 + 2]; val aw = ch.vals[v0 + 3]
                    if (ax * bx + ay * by + az * bz + aw * bw < 0f) { bx = -bx; by = -by; bz = -bz; bw = -bw }
                    val rx = ax + (bx - ax) * f; val ry = ay + (by - ay) * f; val rz = az + (bz - az) * f; val rw = aw + (bw - aw) * f
                    val il = 1f / max(1e-6f, sqrt(rx * rx + ry * ry + rz * rz + rw * rw))
                    dst[0] = rx * il; dst[1] = ry * il; dst[2] = rz * il; dst[3] = rw * il
                }
                2 -> {
                    val dst = curS[ni]; val v0 = k * 3; val v1 = kNext * 3
                    for (c in 0..2) dst[c] = ch.vals[v0 + c] + (ch.vals[v1 + c] - ch.vals[v0 + c]) * f
                }
            }
        }
    }

    private fun mulQuat(q: FloatArray, ax: Float, ay: Float, az: Float, rad: Float) {
        if (rad == 0f) return
        val h = rad * 0.5f; val s = sin(h); val c = cos(h)
        val qx = ax * s; val qy = ay * s; val qz = az * s; val qw = c
        val x = q[0]; val y = q[1]; val z = q[2]; val w = q[3]
        // local post-multiply: q * dq
        q[0] = w * qx + x * qw + y * qz - z * qy
        q[1] = w * qy - x * qz + y * qw + z * qx
        q[2] = w * qz + x * qy - y * qx + z * qw
        q[3] = w * qw - x * qx - y * qy - z * qz
    }

    private fun setQuatEulerXYZ(q: FloatArray, rx: Float, ry: Float, rz: Float) {
        q[0] = 0f; q[1] = 0f; q[2] = 0f; q[3] = 1f
        mulQuat(q, 0f, 1f, 0f, ry)
        mulQuat(q, 1f, 0f, 0f, rx)
        mulQuat(q, 0f, 0f, 1f, rz)
    }

    fun evaluatePose(p: CharPose) {
        for (i in 0 until nodeCount) {
            System.arraycopy(baseT[i], 0, curT[i], 0, 3)
            System.arraycopy(baseR[i], 0, curR[i], 0, 4)
            System.arraycopy(baseS[i], 0, curS[i], 0, 3)
        }

        val pr = p.prone.coerceIn(0f, 1f)
        val su = p.supine.coerceIn(0f, 1f)
        val cw = p.crouch.coerceIn(0f, 1f) * (1f - pr)
        val moving = p.speed > 0.25f

        var clipName = "Idle"
        var clipTime = p.time
        when (p.mode) {
            CharPose.RIFLE -> {
                if (moving) {
                    clipName = if (p.speed > 5.0f) "Run_Shoot" else "Walk"
                    val clip = clips[clipName]
                    clipTime = ((p.walk / (2f * PI.toFloat())) % 1f) * (clip?.dur ?: 0.8f)
                } else {
                    clipName = "Idle_Gun"
                    clipTime = p.time
                }
            }
            CharPose.RELAXED -> {
                if (moving) {
                    clipName = if (p.speed > 5.0f) "Run" else "Walk"
                    val clip = clips[clipName]
                    clipTime = ((p.walk / (2f * PI.toFloat())) % 1f) * (clip?.dur ?: 0.8f)
                } else {
                    clipName = "Idle"
                    clipTime = p.time
                }
            }
            CharPose.BOX -> {
                if (p.punchU >= 0f) {
                    clipName = if (BoxAnim.leftArm(p.punchKind)) "Punch_Left" else "Punch_Right"
                    val clip = clips[clipName]
                    clipTime = p.punchU.coerceIn(0f, 0.99f) * (clip?.dur ?: 0.8f)
                } else if (moving) {
                    clipName = if (p.speed > 5.0f) "Run" else "Walk"
                    val clip = clips[clipName]
                    clipTime = ((p.walk / (2f * PI.toFloat())) % 1f) * (clip?.dur ?: 0.8f)
                } else {
                    clipName = "Idle_Neutral"
                    clipTime = p.time
                }
            }
            CharPose.DIVE, CharPose.CHUTE, CharPose.AIR -> {
                clipName = "Idle"
                clipTime = 0f
            }
        }
        val isCmRig = rootNodeIdx in baseS.indices &&
            (baseS[rootNodeIdx][0] < 0.1f || baseS[rootNodeIdx][1] < 0.1f || baseS[rootNodeIdx][2] < 0.1f)
        val useWorldSpaceRig = isCmRig || bodyNodeIdx < 0

        val chosen = when (clipName) {
            "Run_Shoot" -> clips["Run_Shoot"] ?: clips["Run"] ?: clips["Walk"]
            "Run" -> clips["Run"] ?: clips["Walk"]
            "Walk" -> clips["Walk"] ?: clips["Run"]
            else -> clips[clipName] ?: clips["Idle"]
        }
        val playClip = if (useWorldSpaceRig && (p.mode == CharPose.DIVE || p.mode == CharPose.CHUTE || p.mode == CharPose.AIR || pr > 0.5f)) {
            null
        } else chosen
        if (playClip != null) {
            sampleClip(playClip, clipTime)
        } else if (!useWorldSpaceRig) {
            CharacterAnimationLibrary.applyProceduralJointPose(
                p, curR, ::mulQuat,
                hipsNodeIdx, torsoNodeIdx, chestNodeIdx, headNodeIdx,
                upperArmLIdx, lowerArmLIdx, upperArmRIdx, lowerArmRIdx,
                upperLegLIdx, lowerLegLIdx, footLIdx,
                upperLegRIdx, lowerLegRIdx, footRIdx
            )
        }

        val needFootSync = (footDetachedL || footDetachedR) &&
            (p.mode == CharPose.CHUTE || p.mode == CharPose.AIR || p.jumpW > 0.01f || cw > 0.01f || pr > 0.01f)
        if (needFootSync) {
            computeWorldMats(0f)
            val lIdx = if (lowerLegLEndIdx >= 0) lowerLegLEndIdx else lowerLegLIdx
            val rIdx = if (lowerLegREndIdx >= 0) lowerLegREndIdx else lowerLegRIdx
            if (lIdx >= 0) {
                clipAnkleL[0] = worldMats[lIdx][12] - worldMats[rootNodeIdx][12]
                clipAnkleL[1] = worldMats[lIdx][13] - worldMats[rootNodeIdx][13]
                clipAnkleL[2] = worldMats[lIdx][14] - worldMats[rootNodeIdx][14]
            }
            if (rIdx >= 0) {
                clipAnkleR[0] = worldMats[rIdx][12] - worldMats[rootNodeIdx][12]
                clipAnkleR[1] = worldMats[rIdx][13] - worldMats[rootNodeIdx][13]
                clipAnkleR[2] = worldMats[rIdx][14] - worldMats[rootNodeIdx][14]
            }
        }

        val jDrop = if (p.jumpW > 0.01f) 0.14f * p.jumpDrop else 0f
        val cDrop = if (cw > 0.01f) 0.38f * cw else 0f
        val rootDrop = if (pr > 0.01f) 0.72f * pr else max(jDrop, cDrop)

        if (!useWorldSpaceRig) {
            // Legacy Quaternius local-bone overlays
            if (p.mode == CharPose.DIVE && bodyNodeIdx >= 0) mulQuat(curR[bodyNodeIdx], 1f, 0f, 0f, 1.35f)
            else if (p.mode == CharPose.CHUTE) {
                if (lowerLegLIdx >= 0) mulQuat(curR[lowerLegLIdx], 1f, 0f, 0f, 0.35f)
                if (lowerLegRIdx >= 0) mulQuat(curR[lowerLegRIdx], 1f, 0f, 0f, 0.25f)
            } else if (p.mode == CharPose.AIR) {
                if (torsoNodeIdx >= 0) mulQuat(curR[torsoNodeIdx], 0f, 1f, 0f, -p.exTw)
                if (upperLegLIdx >= 0) mulQuat(curR[upperLegLIdx], 1f, 0f, 0f, -p.exLegLx * 0.6f)
                if (upperLegRIdx >= 0) mulQuat(curR[upperLegRIdx], 1f, 0f, 0f, -p.exLegRx * 0.6f)
            }
            if (p.jumpW > 0.01f) {
                if (upperLegLIdx >= 0) mulQuat(curR[upperLegLIdx], 1f, 0f, 0f, -0.45f * p.jumpW)
                if (lowerLegLIdx >= 0) mulQuat(curR[lowerLegLIdx], 1f, 0f, 0f, 0.85f * p.jumpW)
                if (upperLegRIdx >= 0) mulQuat(curR[upperLegRIdx], 1f, 0f, 0f, -0.25f * p.jumpW)
                if (lowerLegRIdx >= 0) mulQuat(curR[lowerLegRIdx], 1f, 0f, 0f, 0.65f * p.jumpW)
            }
            if (cw > 0.01f) {
                if (upperLegLIdx >= 0) mulQuat(curR[upperLegLIdx], 1f, 0f, 0f, -0.95f * cw)
                if (lowerLegLIdx >= 0) mulQuat(curR[lowerLegLIdx], 1f, 0f, 0f, 1.45f * cw)
                if (upperLegRIdx >= 0) mulQuat(curR[upperLegRIdx], 1f, 0f, 0f, -0.85f * cw)
                if (lowerLegRIdx >= 0) mulQuat(curR[lowerLegRIdx], 1f, 0f, 0f, 1.35f * cw)
                if (torsoNodeIdx >= 0) mulQuat(curR[torsoNodeIdx], 1f, 0f, 0f, 0.25f * cw)
            }
            if (pr > 0.01f) {
                val bodyTilt = (1.42f * (1f - su) - 1.42f * su) * pr
                if (bodyNodeIdx >= 0) mulQuat(curR[bodyNodeIdx], 1f, 0f, 0f, bodyTilt)
                if (headNodeIdx >= 0) mulQuat(curR[headNodeIdx], 1f, 0f, 0f, (-1.1f * (1f - su) + 0.55f * su) * pr)
                if (p.swim > 0.01f) {
                    val ph = p.walk
                    if (upperArmLIdx >= 0) mulQuat(curR[upperArmLIdx], 1f, 0f, 0f, -1.6f * sin(ph) * p.swim)
                    if (upperArmRIdx >= 0) mulQuat(curR[upperArmRIdx], 1f, 0f, 0f, 1.6f * sin(ph) * p.swim)
                    if (upperLegLIdx >= 0) mulQuat(curR[upperLegLIdx], 1f, 0f, 0f, 0.4f * sin(ph * 2f) * p.swim)
                    if (upperLegRIdx >= 0) mulQuat(curR[upperLegRIdx], 1f, 0f, 0f, -0.4f * sin(ph * 2f) * p.swim)
                }
            }
            if (p.mode == CharPose.RIFLE && p.aimPitch != 0f && chestNodeIdx >= 0) {
                mulQuat(curR[chestNodeIdx], 1f, 0f, 0f, -p.aimPitch * 0.45f)
            }
            if (headNodeIdx >= 0 && (p.headYaw != 0f || p.headPitch != 0f)) {
                mulQuat(curR[headNodeIdx], 0f, 1f, 0f, p.headYaw * 0.7f)
                mulQuat(curR[headNodeIdx], 1f, 0f, 0f, -p.headPitch * 0.5f)
            }
        }

        p.outDrop = rootDrop
        p.outLean = -0.22f * cw

        computeWorldMats(rootDrop)

        // Character-world-space overlays for ALL Mixamo rigs (+X=right, +Y=up, -Z=forward).
        // Guarantees anatomically accurate Idle, Crouch/Sit, Sit Run, Prone/Lie Down, Crawl,
        // Swim, Jump, Dive, Parachute Swing, Boxing, Aim & Run Fire regardless of bone local axes!
        if (useWorldSpaceRig) {
            fun rotWorld(sub: IntArray, pivotIdx: Int, ax: Float, ay: Float, az: Float, rad: Float) {
                if (pivotIdx < 0 || sub.isEmpty() || kotlin.math.abs(rad) < 1e-4f) return
                val pm = worldMats[pivotIdx]
                rotateSubtreeAxisAngle(sub, pm[12], pm[13], pm[14], ax, ay, az, rad)
            }

            // 1. Whole-body tilt (Skydive / Prone / Supine / Swim)
            val wholeBodyIdx = if (hipsNodeIdx >= 0) hipsNodeIdx else bodyNodeIdx
            if (p.mode == CharPose.DIVE) {
                rotWorld(hipsSubtree, wholeBodyIdx, 1f, 0f, 0f, -1.32f)
                rotWorld(headSubtree, headNodeIdx, 1f, 0f, 0f, 0.95f)
                rotWorld(legLLowerSubtree, lowerLegLIdx, 1f, 0f, 0f, -0.35f)
                rotWorld(legRLowerSubtree, lowerLegRIdx, 1f, 0f, 0f, -0.28f)
            } else if (pr > 0.01f) {
                val bodyPitch = (-1.42f * (1f - su) + 1.42f * su) * pr
                rotWorld(hipsSubtree, wholeBodyIdx, 1f, 0f, 0f, bodyPitch)
                rotWorld(headSubtree, headNodeIdx, 1f, 0f, 0f, (1.10f * (1f - su) - 0.55f * su) * pr)
                if (p.swim > 0.01f) {
                    val ph = p.walk
                    val kick = 0.36f * p.swim
                    rotWorld(legLUpperSubtree, upperLegLIdx, 1f, 0f, 0f, sin(ph * 2f) * kick)
                    rotWorld(legRUpperSubtree, upperLegRIdx, 1f, 0f, 0f, -sin(ph * 2f) * kick)
                    rotWorld(legLLowerSubtree, lowerLegLIdx, 1f, 0f, 0f, -0.22f * p.swim)
                    rotWorld(legRLowerSubtree, lowerLegRIdx, 1f, 0f, 0f, -0.22f * p.swim)
                } else if (moving) {
                    // Lie down run / crawl alternating leg drive
                    val crawl = 0.42f * pr
                    rotWorld(legLUpperSubtree, upperLegLIdx, 1f, 0f, 0f, sin(p.walk) * crawl)
                    rotWorld(legLLowerSubtree, lowerLegLIdx, 1f, 0f, 0f, -max(0f, sin(p.walk)) * 0.65f * pr)
                    rotWorld(legRUpperSubtree, upperLegRIdx, 1f, 0f, 0f, -sin(p.walk) * crawl)
                    rotWorld(legRLowerSubtree, lowerLegRIdx, 1f, 0f, 0f, -max(0f, -sin(p.walk)) * 0.65f * pr)
                }
            } else {
                // 2. Upright Idle subtle breathing & sway
                if (!moving && p.mode != CharPose.CHUTE && p.mode != CharPose.AIR) {
                    val breath = sin(p.time * 2.1f) * 0.025f
                    rotWorld(torsoSubtree, torsoNodeIdx, 1f, 0f, 0f, -breath)
                    rotWorld(chestSubtree, chestNodeIdx, 1f, 0f, 0f, breath * 0.7f)
                    rotWorld(headSubtree, headNodeIdx, 0f, 1f, 0f, sin(p.time * 0.85f) * 0.03f)
                }

                // 3. Parachute Swing (hanging knees + subtle body sway)
                if (p.mode == CharPose.CHUTE) {
                    val sway = sin(p.time * 1.9f) * 0.08f
                    rotWorld(hipsSubtree, wholeBodyIdx, 0f, 0f, 1f, sway)
                    rotWorld(legLUpperSubtree, upperLegLIdx, 1f, 0f, 0f, 0.36f)
                    rotWorld(legLLowerSubtree, lowerLegLIdx, 1f, 0f, 0f, -0.58f)
                    rotWorld(legRUpperSubtree, upperLegRIdx, 1f, 0f, 0f, 0.24f)
                    rotWorld(legRLowerSubtree, lowerLegRIdx, 1f, 0f, 0f, -0.44f)
                } else if (p.mode == CharPose.AIR) {
                    rotWorld(torsoSubtree, torsoNodeIdx, 0f, 1f, 0f, -p.exTw)
                    rotWorld(legLUpperSubtree, upperLegLIdx, 1f, 0f, 0f, p.exLegLx * 0.6f + 0.25f)
                    rotWorld(legLLowerSubtree, lowerLegLIdx, 1f, 0f, 0f, -0.42f)
                    rotWorld(legRUpperSubtree, upperLegRIdx, 1f, 0f, 0f, p.exLegRx * 0.6f + 0.25f)
                    rotWorld(legRLowerSubtree, lowerLegRIdx, 1f, 0f, 0f, -0.42f)
                }

                // 4. Jump athletic knee tuck
                if (p.jumpW > 0.01f) {
                    val jw = p.jumpW
                    rotWorld(torsoSubtree, torsoNodeIdx, 1f, 0f, 0f, -0.14f * jw)
                    rotWorld(legLUpperSubtree, upperLegLIdx, 1f, 0f, 0f, 0.50f * jw)
                    rotWorld(legLLowerSubtree, lowerLegLIdx, 1f, 0f, 0f, -0.88f * jw)
                    rotWorld(legRUpperSubtree, upperLegRIdx, 1f, 0f, 0f, 0.32f * jw)
                    rotWorld(legRLowerSubtree, lowerLegRIdx, 1f, 0f, 0f, -0.70f * jw)
                }

                // 5. Sit / Crouch & Sit Run (crouch-walk)
                if (cw > 0.01f) {
                    val damp = if (moving) 0.72f else 1.0f
                    rotWorld(torsoSubtree, torsoNodeIdx, 1f, 0f, 0f, -0.26f * cw)
                    rotWorld(headSubtree, headNodeIdx, 1f, 0f, 0f, 0.18f * cw)
                    rotWorld(legLUpperSubtree, upperLegLIdx, 1f, 0f, 0f, 0.96f * cw * damp)
                    rotWorld(legLLowerSubtree, lowerLegLIdx, 1f, 0f, 0f, -1.46f * cw * damp)
                    rotWorld(legRUpperSubtree, upperLegRIdx, 1f, 0f, 0f, 0.86f * cw * damp)
                    rotWorld(legRLowerSubtree, lowerLegRIdx, 1f, 0f, 0f, -1.36f * cw * damp)
                }

                // 6. Boxing stance twist
                if (p.mode == CharPose.BOX) {
                    val twist = if (p.punchU >= 0f) {
                        val env = BoxAnim.envelope(p.punchKind, p.punchU)
                        BoxAnim.STANCE_TWIST * (1f - env) + BoxAnim.TWIST[p.punchKind.coerceIn(0, 3)] * env
                    } else BoxAnim.STANCE_TWIST
                    rotWorld(torsoSubtree, torsoNodeIdx, 0f, 1f, 0f, twist)
                    rotWorld(chestSubtree, chestNodeIdx, 1f, 0f, 0f, -0.10f)
                }
            }

            // 7. Aim pitch & head look
            if (p.mode == CharPose.RIFLE && p.aimPitch != 0f) {
                rotWorld(chestSubtree, chestNodeIdx, 1f, 0f, 0f, p.aimPitch * 0.45f)
            }
            if (p.headYaw != 0f || p.headPitch != 0f) {
                rotWorld(headSubtree, headNodeIdx, 0f, 1f, 0f, p.headYaw * 0.7f)
                rotWorld(headSubtree, headNodeIdx, 1f, 0f, 0f, p.headPitch * 0.5f)
            }
        }

        // Sync IK Foot.L / PT.L / Foot.R / PT.R ONLY on detached Quaternius IK rigs
        if (needFootSync) {
            val lIdx = if (lowerLegLEndIdx >= 0) lowerLegLEndIdx else lowerLegLIdx
            val rIdx = if (lowerLegREndIdx >= 0) lowerLegREndIdx else lowerLegRIdx
            if (footDetachedL && lIdx >= 0 && footLSubtree.isNotEmpty()) {
                val dlx = (worldMats[lIdx][12] - worldMats[rootNodeIdx][12]) - clipAnkleL[0]
                val dly = (worldMats[lIdx][13] - worldMats[rootNodeIdx][13]) - clipAnkleL[1]
                val dlz = (worldMats[lIdx][14] - worldMats[rootNodeIdx][14]) - clipAnkleL[2]
                for (ni in footLSubtree) {
                    worldMats[ni][12] += dlx
                    worldMats[ni][13] += dly
                    worldMats[ni][14] += dlz
                }
            }
            if (footDetachedR && rIdx >= 0 && footRSubtree.isNotEmpty()) {
                val drx = (worldMats[rIdx][12] - worldMats[rootNodeIdx][12]) - clipAnkleR[0]
                val dry = (worldMats[rIdx][13] - worldMats[rootNodeIdx][13]) - clipAnkleR[1]
                val drz = (worldMats[rIdx][14] - worldMats[rootNodeIdx][14]) - clipAnkleR[2]
                for (ni in footRSubtree) {
                    worldMats[ni][12] += drx
                    worldMats[ni][13] += dry
                    worldMats[ni][14] += drz
                }
            }
        }

        // Exact 2-bone analytical arm IK in character space for skydiving, parachute swing, swim, crawl, boxing, and rifle gripping
        if (p.mode == CharPose.CHUTE) {
            val cy = if (chestNodeIdx >= 0) worldMats[chestNodeIdx][13] else 1.34f - rootDrop
            val cz = if (chestNodeIdx >= 0) worldMats[chestNodeIdx][14] else 0f
            aimArmIK(upperArmLIdx, lowerArmLIdx, wristLIdx, armLUpperSubtree, armLLowerSubtree, -0.28f, cy + 0.56f, cz - 0.14f, -0.52f, cy + 0.16f, cz + 0.12f)
            aimArmIK(upperArmRIdx, lowerArmRIdx, wristRIdx, armRUpperSubtree, armRLowerSubtree, 0.28f, cy + 0.56f, cz - 0.14f, 0.52f, cy + 0.16f, cz + 0.12f)
        } else if (p.mode == CharPose.DIVE) {
            val cy = if (chestNodeIdx >= 0) worldMats[chestNodeIdx][13] else 1.15f
            val cz = if (chestNodeIdx >= 0) worldMats[chestNodeIdx][14] else -0.25f
            aimArmIK(upperArmLIdx, lowerArmLIdx, wristLIdx, armLUpperSubtree, armLLowerSubtree, -0.45f, cy + 0.08f, cz + 0.25f, -0.40f, cy + 0.25f, cz + 0.10f)
            aimArmIK(upperArmRIdx, lowerArmRIdx, wristRIdx, armRUpperSubtree, armRLowerSubtree, 0.45f, cy + 0.08f, cz + 0.25f, 0.40f, cy + 0.25f, cz + 0.10f)
        } else if (p.mode == CharPose.AIR) {
            val cy = if (chestNodeIdx >= 0) worldMats[chestNodeIdx][13] else 1.34f
            val cz = if (chestNodeIdx >= 0) worldMats[chestNodeIdx][14] else 0f
            aimArmIK(upperArmLIdx, lowerArmLIdx, wristLIdx, armLUpperSubtree, armLLowerSubtree, -0.42f, cy + 0.05f, cz - 0.10f, -0.45f, cy - 0.20f, cz + 0.20f)
            aimArmIK(upperArmRIdx, lowerArmRIdx, wristRIdx, armRUpperSubtree, armRLowerSubtree, 0.42f, cy + 0.05f, cz - 0.10f, 0.45f, cy - 0.20f, cz + 0.20f)
        } else if (useWorldSpaceRig && p.swim > 0.01f) {
            val ch = if (chestNodeIdx >= 0) worldMats[chestNodeIdx] else null
            val bx = ch?.get(12) ?: 0f; val by = ch?.get(13) ?: 0.55f; val bz = ch?.get(14) ?: -0.35f
            val ph = p.walk
            aimArmIK(upperArmLIdx, lowerArmLIdx, wristLIdx, armLUpperSubtree, armLLowerSubtree,
                bx - 0.28f, by + 0.10f + sin(ph) * 0.16f, bz - 0.22f - cos(ph) * 0.34f, bx - 0.48f, by + 0.22f, bz)
            aimArmIK(upperArmRIdx, lowerArmRIdx, wristRIdx, armRUpperSubtree, armRLowerSubtree,
                bx + 0.28f, by + 0.10f - sin(ph) * 0.16f, bz - 0.22f + cos(ph) * 0.34f, bx + 0.48f, by + 0.22f, bz)
        } else if (useWorldSpaceRig && pr > 0.01f && p.mode != CharPose.RIFLE) {
            val ch = if (chestNodeIdx >= 0) worldMats[chestNodeIdx] else null
            val bx = ch?.get(12) ?: 0f; val by = ch?.get(13) ?: 0.35f; val bz = ch?.get(14) ?: -0.35f
            val ph = if (moving) p.walk else 0f
            val reachL = if (moving) 0.18f * sin(ph) else 0f
            val reachR = -reachL
            aimArmIK(upperArmLIdx, lowerArmLIdx, wristLIdx, armLUpperSubtree, armLLowerSubtree,
                bx - 0.22f, by - 0.04f, bz - 0.34f - reachL, bx - 0.46f, by + 0.10f, bz - 0.10f)
            aimArmIK(upperArmRIdx, lowerArmRIdx, wristRIdx, armRUpperSubtree, armRLowerSubtree,
                bx + 0.22f, by - 0.04f, bz - 0.34f - reachR, bx + 0.46f, by + 0.10f, bz - 0.10f)
        } else if (p.mode == CharPose.BOX && useWorldSpaceRig) {
            val ch = if (chestNodeIdx >= 0) worldMats[chestNodeIdx] else null
            val bx = ch?.get(12) ?: 0f
            val by = ch?.get(13) ?: (1.30f - rootDrop)
            val bz = ch?.get(14) ?: 0f
            val bob = if (moving) sin(p.walk * 2f) * 0.03f else sin(p.time * 3.4f) * 0.018f
            val punchEnv = if (p.punchU >= 0f) BoxAnim.envelope(p.punchKind, p.punchU) else 0f
            val leftPunch = p.punchU >= 0f && BoxAnim.leftArm(p.punchKind)
            val rightPunch = p.punchU >= 0f && !BoxAnim.leftArm(p.punchKind)
            val hookSide = if (p.punchKind == BoxAnim.HOOK) 0.16f else 0f
            val upperLift = if (p.punchKind == BoxAnim.UPPER) 0.20f else 0f
            val lExt = if (leftPunch) punchEnv else 0f
            val rExt = if (rightPunch) punchEnv else 0f
            aimArmIK(upperArmLIdx, lowerArmLIdx, wristLIdx, armLUpperSubtree, armLLowerSubtree,
                bx - 0.14f + hookSide * lExt, by + 0.16f + bob + upperLift * lExt, bz - 0.26f - 0.40f * lExt,
                bx - 0.38f, by - 0.16f, bz - 0.05f)
            aimArmIK(upperArmRIdx, lowerArmRIdx, wristRIdx, armRUpperSubtree, armRLowerSubtree,
                bx + 0.14f - hookSide * rExt, by + 0.16f + bob + upperLift * rExt, bz - 0.26f - 0.40f * rExt,
                bx + 0.38f, by - 0.16f, bz - 0.05f)
        }

        // Update gunFrame and place BOTH hands cleanly on grip + handguard when carrying a weapon
        val hasGun = p.mode == CharPose.RIFLE && (p.gunId != null || pr < 0.05f)
        p.hasGun = hasGun
        if (hasGun) {
            val ch = if (chestNodeIdx >= 0) worldMats[chestNodeIdx] else null
            val baseX = if (ch != null) ch[12] else 0f
            val baseY = if (ch != null) ch[13] - 0.07f else 1.25f - rootDrop
            val baseZ = if (ch != null) ch[14] - 0.24f else -0.24f
            val ap = p.aimPitch
            val sp = sin(ap); val cp = cos(ap)
            // Right hand at trigger/grip; left hand cradling forward barrel/handguard
            val rx = baseX + 0.15f
            val ry = baseY - 0.04f + sp * 0.04f
            val rz = baseZ + 0.06f
            val lx = baseX - 0.03f
            val ly = ry + 0.02f + sp * 0.22f
            val lz = rz - cp * 0.22f
            aimArmIK(upperArmRIdx, lowerArmRIdx, wristRIdx, armRUpperSubtree, armRLowerSubtree, rx, ry, rz, baseX + 0.38f, ry - 0.24f, rz + 0.24f)
            aimArmIK(upperArmLIdx, lowerArmLIdx, wristLIdx, armLUpperSubtree, armLLowerSubtree, lx, ly, lz, baseX - 0.32f, ly - 0.26f, lz + 0.18f)

            val gx = rx - GunHold.OX
            val gy = ry - GunHold.OY + 0.04f
            val gz = rz + 0.24f
            Matrix.setIdentityM(p.gunFrame, 0)
            Matrix.translateM(p.gunFrame, 0, gx, gy, gz)
            Matrix.rotateM(p.gunFrame, 0, Math.toDegrees(ap.toDouble()).toFloat(), 1f, 0f, 0f)
        }
    }

    private fun computeWorldMats(rootDrop: Float) {
        for (idx in nodeOrder) {
            if (idx == rootNodeIdx && nodeParent[idx] < 0) {
                val t = curT[idx]
                val s = curS[idx]
                Matrix.setIdentityM(worldMats[idx], 0)
                Matrix.translateM(worldMats[idx], 0, t[0], t[1] - rootDrop, t[2])
                Matrix.rotateM(worldMats[idx], 0, 180f, 0f, 1f, 0f)
                Matrix.scaleM(worldMats[idx], 0, s[0], s[1], s[2])
                continue
            }
            val t = curT[idx]; val r = curR[idx]; val s = curS[idx]
            val x = r[0]; val y = r[1]; val z = r[2]; val w = r[3]
            val xx = x * x; val yy = y * y; val zz = z * z
            val xy = x * y; val xz = x * z; val yz = y * z
            val wx = w * x; val wy = w * y; val wz = w * z
            locM[0] = (1f - 2f * (yy + zz)) * s[0]; locM[1] = 2f * (xy + wz) * s[0]; locM[2] = 2f * (xz - wy) * s[0]; locM[3] = 0f
            locM[4] = 2f * (xy - wz) * s[1]; locM[5] = (1f - 2f * (xx + zz)) * s[1]; locM[6] = 2f * (yz + wx) * s[1]; locM[7] = 0f
            locM[8] = 2f * (xz + wy) * s[2]; locM[9] = 2f * (yz - wx) * s[2]; locM[10] = (1f - 2f * (xx + yy)) * s[2]; locM[11] = 0f
            locM[12] = t[0]; locM[13] = t[1]; locM[14] = t[2]; locM[15] = 1f
            val par = nodeParent[idx]
            if (par >= 0) {
                mul4x4(worldMats[idx], 0, worldMats[par], 0, locM, 0)
            } else {
                System.arraycopy(locM, 0, worldMats[idx], 0, 16)
            }
        }
    }

    private fun aimArmIK(
        uIdx: Int, lIdx: Int, wIdx: Int,
        uSub: IntArray, lSub: IntArray,
        tx: Float, ty: Float, tz: Float,
        px: Float, py: Float, pz: Float
    ) {
        if (uIdx < 0 || lIdx < 0 || wIdx < 0 || uSub.isEmpty() || lSub.isEmpty()) return
        val sm = worldMats[uIdx]; val em = worldMats[lIdx]; val wm = worldMats[wIdx]
        val sx = sm[12]; val sy = sm[13]; val sz = sm[14]
        val e0x = em[12]; val e0y = em[13]; val e0z = em[14]
        val w0x = wm[12]; val w0y = wm[13]; val w0z = wm[14]

        val u0x = e0x - sx; val u0y = e0y - sy; val u0z = e0z - sz
        val l1 = sqrt(u0x * u0x + u0y * u0y + u0z * u0z)
        val f0x = w0x - e0x; val f0y = w0y - e0y; val f0z = w0z - e0z
        val l2 = sqrt(f0x * f0x + f0y * f0y + f0z * f0z)
        if (l1 < 0.02f || l2 < 0.02f) return

        val vx = tx - sx; val vy = ty - sy; val vz = tz - sz
        val rawD = sqrt(vx * vx + vy * vy + vz * vz)
        val d = rawD.coerceIn(kotlin.math.abs(l1 - l2) + 0.02f, l1 + l2 - 0.01f)
        val invD = if (rawD > 1e-5f) 1f / rawD else 1f
        val dx = vx * invD; val dy = vy * invD; val dz = vz * invD

        // Orthonormal bend direction toward pole hint P
        var bx = px - sx; var by = py - sy; var bz = pz - sz
        val proj = bx * dx + by * dy + bz * dz
        bx -= dx * proj; by -= dy * proj; bz -= dz * proj
        var bl = sqrt(bx * bx + by * by + bz * bz)
        if (bl < 1e-4f) { bx = 0f; by = -1f; bz = 0f; bl = 1f }
        bx /= bl; by /= bl; bz /= bl

        val cosA = ((l1 * l1 + d * d - l2 * l2) / (2f * l1 * d)).coerceIn(-1f, 1f)
        val sinA = sqrt(max(0f, 1f - cosA * cosA))
        val ex = sx + (dx * cosA + bx * sinA) * l1
        val ey = sy + (dy * cosA + by * sinA) * l1
        val ez = sz + (dz * cosA + bz * sinA) * l1

        // 1. Rotate upper arm subtree so current upper direction aligns with (E - S)
        rotateSubtreeVecToVec(uSub, sx, sy, sz, u0x / l1, u0y / l1, u0z / l1, (ex - sx) / l1, (ey - sy) / l1, (ez - sz) / l1)

        // 2. Rotate forearm subtree so current forearm direction aligns with (T - E)
        val curEx = em[12]; val curEy = em[13]; val curEz = em[14]
        val curFx = wm[12] - curEx; val curFy = wm[13] - curEy; val curFz = wm[14] - curEz
        val fl = sqrt(curFx * curFx + curFy * curFy + curFz * curFz)
        val tx2 = sx + dx * d; val ty2 = sy + dy * d; val tz2 = sz + dz * d
        val nfx = tx2 - curEx; val nfy = ty2 - curEy; val nfz = tz2 - curEz
        val nfl = sqrt(nfx * nfx + nfy * nfy + nfz * nfz)
        if (fl > 1e-4f && nfl > 1e-4f) {
            rotateSubtreeVecToVec(lSub, curEx, curEy, curEz, curFx / fl, curFy / fl, curFz / fl, nfx / nfl, nfy / nfl, nfz / nfl)
        }
    }

    private fun rotateSubtreeVecToVec(
        sub: IntArray, px: Float, py: Float, pz: Float,
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float
    ) {
        val dot = (ax * bx + ay * by + az * bz).coerceIn(-1f, 1f)
        if (dot > 0.99995f) return
        val qx: Float; val qy: Float; val qz: Float; val qw: Float
        if (dot < -0.9999f) {
            var ox = 1f; var oy = 0f; var oz = 0f
            if (kotlin.math.abs(ax) > 0.85f) { ox = 0f; oy = 0f; oz = 1f }
            val cx = ay * oz - az * oy; val cy = az * ox - ax * oz; val cz = ax * oy - ay * ox
            val cl = max(1e-5f, sqrt(cx * cx + cy * cy + cz * cz))
            qx = cx / cl; qy = cy / cl; qz = cz / cl; qw = 0f
        } else {
            val cx = ay * bz - az * by; val cy = az * bx - ax * bz; val cz = ax * by - ay * bx
            val s = sqrt((1f + dot) * 2f)
            val invS = 1f / s
            qx = cx * invS; qy = cy * invS; qz = cz * invS; qw = s * 0.5f
        }
        val xx = qx * qx; val yy = qy * qy; val zz = qz * qz
        val xy = qx * qy; val xz = qx * qz; val yz = qy * qz
        val wx = qw * qx; val wy = qw * qy; val wz = qw * qz
        val r00 = 1f - 2f * (yy + zz); val r01 = 2f * (xy - wz);      val r02 = 2f * (xz + wy)
        val r10 = 2f * (xy + wz);      val r11 = 1f - 2f * (xx + zz); val r12 = 2f * (yz - wx)
        val r20 = 2f * (xz - wy);      val r21 = 2f * (yz + wx);      val r22 = 1f - 2f * (xx + yy)

        for (ni in sub) {
            val m = worldMats[ni]
            for (c in 0..2) {
                val o = c * 4
                val mx = m[o]; val my = m[o + 1]; val mz = m[o + 2]
                m[o]     = r00 * mx + r01 * my + r02 * mz
                m[o + 1] = r10 * mx + r11 * my + r12 * mz
                m[o + 2] = r20 * mx + r21 * my + r22 * mz
            }
            val dx = m[12] - px; val dy = m[13] - py; val dz = m[14] - pz
            m[12] = px + (r00 * dx + r01 * dy + r02 * dz)
            m[13] = py + (r10 * dx + r11 * dy + r12 * dz)
            m[14] = pz + (r20 * dx + r21 * dy + r22 * dz)
        }
    }

    private fun rotateSubtreeAxisAngle(
        sub: IntArray, px: Float, py: Float, pz: Float,
        ax: Float, ay: Float, az: Float, rad: Float
    ) {
        val h = rad * 0.5f; val s = sin(h); val qw = cos(h)
        val qx = ax * s; val qy = ay * s; val qz = az * s
        val xx = qx * qx; val yy = qy * qy; val zz = qz * qz
        val xy = qx * qy; val xz = qx * qz; val yz = qy * qz
        val wx = qw * qx; val wy = qw * qy; val wz = qw * qz
        val r00 = 1f - 2f * (yy + zz); val r01 = 2f * (xy - wz);      val r02 = 2f * (xz + wy)
        val r10 = 2f * (xy + wz);      val r11 = 1f - 2f * (xx + zz); val r12 = 2f * (yz - wx)
        val r20 = 2f * (xz - wy);      val r21 = 2f * (yz + wx);      val r22 = 1f - 2f * (xx + yy)
        for (ni in sub) {
            val m = worldMats[ni]
            for (c in 0..2) {
                val o = c * 4
                val mx = m[o]; val my = m[o + 1]; val mz = m[o + 2]
                m[o]     = r00 * mx + r01 * my + r02 * mz
                m[o + 1] = r10 * mx + r11 * my + r12 * mz
                m[o + 2] = r20 * mx + r21 * my + r22 * mz
            }
            val dx = m[12] - px; val dy = m[13] - py; val dz = m[14] - pz
            m[12] = px + (r00 * dx + r01 * dy + r02 * dz)
            m[13] = py + (r10 * dx + r11 * dy + r12 * dz)
            m[14] = pz + (r20 * dx + r21 * dy + r22 * dz)
        }
    }

    private fun mul4x4(dst: FloatArray, dOff: Int, a: FloatArray, aOff: Int, b: FloatArray, bOff: Int) {
        val a00 = a[aOff]; val a01 = a[aOff + 1]; val a02 = a[aOff + 2]; val a03 = a[aOff + 3]
        val a10 = a[aOff + 4]; val a11 = a[aOff + 5]; val a12 = a[aOff + 6]; val a13 = a[aOff + 7]
        val a20 = a[aOff + 8]; val a21 = a[aOff + 9]; val a22 = a[aOff + 10]; val a23 = a[aOff + 11]
        val a30 = a[aOff + 12]; val a31 = a[aOff + 13]; val a32 = a[aOff + 14]; val a33 = a[aOff + 15]
        for (c in 0..3) {
            val bo = bOff + c * 4
            val b0 = b[bo]; val b1 = b[bo + 1]; val b2 = b[bo + 2]; val b3 = b[bo + 3]
            val o = dOff + c * 4
            dst[o]     = a00 * b0 + a10 * b1 + a20 * b2 + a30 * b3
            dst[o + 1] = a01 * b0 + a11 * b1 + a21 * b2 + a31 * b3
            dst[o + 2] = a02 * b0 + a12 * b1 + a22 * b2 + a32 * b3
            dst[o + 3] = a03 * b0 + a13 * b1 + a23 * b2 + a33 * b3
        }
    }

    fun fillSkinBones(skinIdx: Int, outBones: FloatArray, nodeIdx: Int = 0) {
        if (skins.isEmpty()) {
            val ni = nodeIdx.coerceIn(0, worldMats.lastIndex)
            System.arraycopy(worldMats[ni], 0, outBones, 0, 16)
            for (j in 1 until CharRig.NB) Matrix.setIdentityM(outBones, j * 16)
            return
        }
        val sk = skins[skinIdx.coerceIn(0, skins.lastIndex)]
        val joints = sk.joints
        val ibms = sk.ibms
        for (j in joints.indices) {
            if (j >= CharRig.NB) break
            mul4x4(outBones, j * 16, worldMats[joints[j]], 0, ibms, j * 16)
        }
    }
}

class CharRenderer(private val ctx: Context) {
    private val VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNor;
layout(location=2) in vec4 aSI;
layout(location=3) in vec4 aSW;
layout(location=4) in vec2 aUv;
uniform mat4 uVP;
uniform mat4 uModel;
uniform vec4 uBones[${CharRig.NB * 3}];
uniform vec3 uEye;
out vec3 vN;
out float vD;
out vec2 vUv;
void main(){
  int b0 = int(aSI.x + 0.5) * 3;
  int b1 = int(aSI.y + 0.5) * 3;
  int b2 = int(aSI.z + 0.5) * 3;
  int b3 = int(aSI.w + 0.5) * 3;
  vec4 r0 = aSW.x * uBones[b0]     + aSW.y * uBones[b1]     + aSW.z * uBones[b2]     + aSW.w * uBones[b3];
  vec4 r1 = aSW.x * uBones[b0 + 1] + aSW.y * uBones[b1 + 1] + aSW.z * uBones[b2 + 1] + aSW.w * uBones[b3 + 1];
  vec4 r2 = aSW.x * uBones[b0 + 2] + aSW.y * uBones[b1 + 2] + aSW.z * uBones[b2 + 2] + aSW.w * uBones[b3 + 2];
  vec4 p4 = vec4(aPos, 1.0);
  vec4 lp = vec4(dot(r0, p4), dot(r1, p4), dot(r2, p4), 1.0);
  vec3 ln = vec3(dot(r0.xyz, aNor), dot(r1.xyz, aNor), dot(r2.xyz, aNor));
  vec4 w = uModel * lp;
  gl_Position = uVP * w;
  vN = mat3(uModel) * ln;
  vD = distance(w.xyz, uEye);
  vUv = aUv;
}"""

    private val FS = """#version 300 es
precision highp float;
in vec3 vN;
in float vD;
in vec2 vUv;
uniform float uFog;
uniform vec3 uColor;
uniform sampler2D uTex;
uniform float uUseTex;
const vec3 SUN = vec3(-0.5652, 0.6935, 0.3596);
out vec4 o;
void main(){
  vec3 n = normalize(vN);
  if (!gl_FrontFacing) n = -n;
  vec3 texCol = (uUseTex > 0.5) ? texture(uTex, vUv).rgb : vec3(1.0);
  vec3 base = texCol * uColor;
  vec3 hemi = mix(vec3(0.56, 0.60, 0.44), vec3(0.90, 0.95, 1.0), 0.5 + 0.5 * n.y);
  vec3 lit = base * (hemi * 0.72 + vec3(1.0, 0.94, 0.84) * max(dot(n, SUN), 0.0) * 0.96) + vec3(0.14, 0.14, 0.13) * base;
  float f = clamp((vD - 280.0 * uFog) / (1200.0 * uFog), 0.0, 1.0);
  o = vec4(mix(lit, vec3(0.58, 0.82, 0.99), f * f), 1.0);
}"""

    private var prog = 0
    private var uVP = 0; private var uModel = 0; private var uBones = 0; private var uEye = 0; private var uFog = 0; private var uColor = 0
    private var uTex = 0; private var uUseTex = 0
    private val models = HashMap<String, CharModel?>()
    private val knownIds = Characters.IDS.toHashSet()
    private val bones = FloatArray(CharRig.NB * 16)
    private val bones3x4 = FloatArray(CharRig.NB * 12)
    private var lastLoadNs = 0L

    private fun compile(type: Int, src: String): Int {
        val s = GL.glCreateShader(type); GL.glShaderSource(s, src); GL.glCompileShader(s)
        val ok = IntArray(1); GL.glGetShaderiv(s, GL.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GL.glGetShaderInfoLog(s)
            GL.glDeleteShader(s)
            throw RuntimeException("Char shader: $log")
        }
        return s
    }

    fun init() {
        models.clear()
        var vs = 0; var fs = 0
        try {
            vs = compile(GL.GL_VERTEX_SHADER, VS)
            fs = compile(GL.GL_FRAGMENT_SHADER, FS)
            prog = GL.glCreateProgram()
            GL.glAttachShader(prog, vs)
            GL.glAttachShader(prog, fs)
            GL.glLinkProgram(prog)
            val ok = IntArray(1); GL.glGetProgramiv(prog, GL.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) {
                val log = GL.glGetProgramInfoLog(prog)
                GL.glDeleteProgram(prog)
                prog = 0
                android.util.Log.e("CharRenderer", "Link failed: $log")
                return
            }
            uVP = GL.glGetUniformLocation(prog, "uVP")
            uModel = GL.glGetUniformLocation(prog, "uModel")
            uBones = GL.glGetUniformLocation(prog, "uBones")
            uEye = GL.glGetUniformLocation(prog, "uEye")
            uFog = GL.glGetUniformLocation(prog, "uFog")
            uColor = GL.glGetUniformLocation(prog, "uColor")
            uTex = GL.glGetUniformLocation(prog, "uTex")
            uUseTex = GL.glGetUniformLocation(prog, "uUseTex")
        } catch (e: Throwable) {
            android.util.Log.e("CharRenderer", "Init failed", e)
            prog = 0
            return
        } finally {
            if (vs != 0) GL.glDeleteShader(vs)
            if (fs != 0) GL.glDeleteShader(fs)
        }

        // Preload default boxerman immediately; remaining 30 characters load lazily on demand
        ensure("boxerman", force = true)
    }

    private fun ensure(id: String, force: Boolean = false): CharModel? {
        if (models.containsKey(id)) return models[id]
        if (!force) {
            val now = System.nanoTime()
            if (now - lastLoadNs < 22_000_000L && models.isNotEmpty()) return models["boxerman"]
            lastLoadNs = now
        }
        val m = try { CharModel(ctx, id) } catch (t: Throwable) {
            android.util.Log.e("CharRenderer", "Failed to load character $id", t)
            null
        }
        models[id] = m
        return m ?: models["boxerman"]
    }

    val ready get() = prog != 0
    fun has(charId: String) = ready && (models[charId] != null || knownIds.contains(charId) || models["boxerman"] != null)
    fun fileOf(charId: String) = if (knownIds.contains(charId)) charId else "boxerman"
    fun vertices(charId: String) = models[fileOf(charId)]?.vertexCount ?: 0

    private fun outfitRgb(id: String?, isTop: Boolean): FloatArray? {
        if (id.isNullOrEmpty()) return null
        return if (isTop) {
            when (id) {
                "t-shirt" -> floatArrayOf(0.18f, 0.36f, 0.80f)
                "sweater_pack" -> floatArrayOf(0.36f, 0.48f, 0.22f)
                "t-shirt___lp" -> floatArrayOf(0.28f, 0.46f, 0.68f)
                "t-shirt_3d_model_free" -> floatArrayOf(0.95f, 0.96f, 0.98f)
                "tee_desert_stripe" -> floatArrayOf(0.86f, 0.65f, 0.30f)
                "tee_crimson_crosshair" -> floatArrayOf(0.85f, 0.14f, 0.20f)
                else -> floatArrayOf(0.22f, 0.58f, 0.72f)
            }
        } else {
            when (id) {
                "jeans_blue_denim" -> floatArrayOf(0.20f, 0.38f, 0.72f)
                "cargo_pants_charcoal" -> floatArrayOf(0.26f, 0.28f, 0.32f)
                "camo_olive_combat" -> floatArrayOf(0.32f, 0.42f, 0.24f)
                "track_black_stripe" -> floatArrayOf(0.12f, 0.13f, 0.16f)
                "tartan_red_punk" -> floatArrayOf(0.74f, 0.14f, 0.18f)
                "flame_ember_black" -> floatArrayOf(0.88f, 0.34f, 0.10f)
                else -> floatArrayOf(0.24f, 0.30f, 0.44f)
            }
        }
    }

    fun draw(
        charId: String,
        vp: FloatArray,
        model: FloatArray,
        ex: Float,
        ey: Float,
        ez: Float,
        fog: Float,
        pose: CharPose,
        tr: Float = 1f,
        tg: Float = 1f,
        tb: Float = 1f,
        wear: String? = null,
        pants: String? = null
    ) {
        if (prog == 0) return
        val fid = fileOf(charId)
        val m = ensure(fid) ?: return
        m.evaluatePose(pose)
        GL.glUseProgram(prog)
        GL.glUniformMatrix4fv(uVP, 1, false, vp, 0)
        GL.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GL.glUniform3f(uEye, ex, ey, ez)
        GL.glUniform1f(uFog, fog)

        val topTint = outfitRgb(wear, isTop = true)
        val pantTint = outfitRgb(pants, isTop = false)
        var activeSkin = Int.MIN_VALUE
        for (p in m.prims) {
            val skinKey = if (m.hasSkins) p.skinIdx else (-1 - p.nodeIdx)
            if (skinKey != activeSkin) {
                activeSkin = skinKey
                m.fillSkinBones(p.skinIdx, bones, p.nodeIdx)
                for (j in 0 until CharRig.NB) {
                    val mo = j * 16; val bo = j * 12
                    bones3x4[bo]      = bones[mo];     bones3x4[bo + 1]  = bones[mo + 4]; bones3x4[bo + 2]  = bones[mo + 8];  bones3x4[bo + 3]  = bones[mo + 12]
                    bones3x4[bo + 4]  = bones[mo + 1]; bones3x4[bo + 5]  = bones[mo + 5]; bones3x4[bo + 6]  = bones[mo + 9];  bones3x4[bo + 7]  = bones[mo + 13]
                    bones3x4[bo + 8]  = bones[mo + 2]; bones3x4[bo + 9]  = bones[mo + 6]; bones3x4[bo + 10] = bones[mo + 10]; bones3x4[bo + 11] = bones[mo + 14]
                }
                GL.glUniform4fv(uBones, CharRig.NB * 3, bones3x4, 0)
            }
            if (p.texId != 0) {
                GL.glActiveTexture(GL.GL_TEXTURE0)
                GL.glBindTexture(GL.GL_TEXTURE_2D, p.texId)
                GL.glUniform1i(uTex, 0)
                GL.glUniform1f(uUseTex, 1f)
            } else {
                GL.glUniform1f(uUseTex, 0f)
            }
            val tint = if (p.partKind == 1) topTint else if (p.partKind == 2) pantTint else null
            if (tint != null) {
                val lum = (0.3f * p.r + 0.59f * p.g + 0.11f * p.b).coerceIn(0.25f, 1.0f)
                val shade = 0.68f + 0.32f * lum
                val cr = (p.r * 0.18f + tint[0] * 0.82f * shade) * tr
                val cg = (p.g * 0.18f + tint[1] * 0.82f * shade) * tg
                val cb = (p.b * 0.18f + tint[2] * 0.82f * shade) * tb
                GL.glUniform3f(uColor, cr.coerceIn(0f, 1f), cg.coerceIn(0f, 1f), cb.coerceIn(0f, 1f))
            } else {
                GL.glUniform3f(uColor, p.r * tr, p.g * tg, p.b * tb)
            }
            GL.glBindVertexArray(p.vao)
            GL.glDrawElements(GL.GL_TRIANGLES, p.count, if (p.useShort) GL.GL_UNSIGNED_SHORT else GL.GL_UNSIGNED_INT, 0)
        }
        GL.glBindVertexArray(0)
        GL.glActiveTexture(GL.GL_TEXTURE0)
    }
}

class GunArms(val uq: Array<FloatArray>, val fq: Array<FloatArray>, val e1: Array<FloatArray>)

object GunHold {
    const val OX = 0.15f; const val OY = -0.19f
    private val OZ = hashMapOf(
        "mp5" to -0.3113f, "ump" to -0.3537f, "mp40" to -0.3495f, "vector" to -0.2560f,
        "bizon" to -0.3580f, "p90" to -0.2390f, "vss" to -0.4387f, "vsk94" to -0.3877f,
        "m590" to -0.3750f, "kar98k" to -0.4260f, "m24" to -0.4600f, "awm" to -0.4813f, "m82" to -0.5663f
    )
    fun oz(id: String) = OZ[id] ?: -0.34f
    fun arms(@Suppress("UNUSED_PARAMETER") id: String?): GunArms? = null
}
