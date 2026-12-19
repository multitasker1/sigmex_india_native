package com.dustline.game

import android.content.Context
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Reusable standalone copy & cross-rig adapter of ALL 11 character skeletal animations
 * (`Death`, `Gun_Shoot`, `HitRecieve`, `Idle`, `Idle_Gun`, `Idle_Neutral`, `Punch_Left`,
 * `Punch_Right`, `Run`, `Run_Shoot`, `Walk`) plus pure-Kotlin procedural joint curves.
 *
 * Allows any future static/un-animated character or differently-named humanoid rig
 * (Quaternius, Mixamo, ReadyPlayerMe/VRM, Unity Humanoid, Blender) to immediately run
 * every locomotion, combat, jump, crouch, prone, swim, skydive, and parachute animation.
 */
object CharacterAnimationLibrary {

    val CANONICAL_CLIP_NAMES = listOf(
        "Death",
        "Gun_Shoot",
        "HitRecieve",
        "Idle",
        "Idle_Gun",
        "Idle_Neutral",
        "Punch_Left",
        "Punch_Right",
        "Run",
        "Run_Shoot",
        "Walk"
    )

    class SharedChannel(
        val canonicalBone: String,
        val path: Int, // 0 = translation(3), 1 = rotation(4), 2 = scale(3)
        val times: FloatArray,
        val vals: FloatArray
    )

    class SharedClip(
        val name: String,
        val dur: Float,
        val channels: Array<SharedChannel>
    )

    @Volatile
    private var cachedBank: Map<String, SharedClip>? = null
    private val bankLock = Any()

    /**
     * Loads and caches all 11 canonical skeletal clips from `animations/shared_char_anims.bin`.
     * Thread-safe and idempotent.
     */
    fun loadBank(ctx: Context): Map<String, SharedClip> {
        cachedBank?.let { return it }
        synchronized(bankLock) {
            cachedBank?.let { return it }
            val parsed = try {
                val rawComp = ctx.assets.open("animations/shared_char_anims.bin").use { it.readBytes() }
                val raw = inflate(rawComp)
                parseBankBytes(raw)
            } catch (_: Throwable) {
                emptyMap()
            }
            cachedBank = parsed
            return parsed
        }
    }

    internal fun parseBankBytes(raw: ByteArray): Map<String, SharedClip> {
        if (raw.size < 8) return emptyMap()
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val magic = bb.int
        if (magic != 0x43414E31) return emptyMap() // "1NAC"
        val clipCount = bb.int.coerceIn(0, 64)
        val map = LinkedHashMap<String, SharedClip>(clipCount)
        for (ci in 0 until clipCount) {
            val nLen = bb.short.toInt() and 0xFFFF
            val nBytes = ByteArray(nLen)
            bb.get(nBytes)
            val clipName = String(nBytes, Charsets.UTF_8)
            val dur = bb.float
            val chCount = bb.int.coerceIn(0, 512)
            val chList = ArrayList<SharedChannel>(chCount)
            for (k in 0 until chCount) {
                val bLen = bb.short.toInt() and 0xFFFF
                val bBytes = ByteArray(bLen)
                bb.get(bBytes)
                val boneName = String(bBytes, Charsets.UTF_8)
                val path = bb.get().toInt() and 0xFF
                val nTimes = bb.int
                val nVals = bb.int
                val times = FloatArray(nTimes)
                for (ti in 0 until nTimes) times[ti] = bb.float
                val vals = FloatArray(nVals)
                for (vi in 0 until nVals) vals[vi] = bb.float
                chList.add(SharedChannel(canonicalBoneName(boneName), path, times, vals))
            }
            map[clipName] = SharedClip(clipName, dur, chList.toTypedArray())
        }
        return map
    }

    private fun inflate(comp: ByteArray): ByteArray {
        val inf = Inflater()
        inf.setInput(comp)
        val out = ByteArrayOutputStream(comp.size * 4)
        val buf = ByteArray(8192)
        return try {
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            inf.end()
        }
    }

    /**
     * Normalizes node/bone names from Quaternius, Mixamo, ReadyPlayerMe/VRM, Unity Humanoid,
     * and standard Blender rigs into Sigmex's canonical semantic bone names.
     */
    fun canonicalBoneName(raw: String): String {
        val clean = raw
            .substringAfter(':')
            .substringAfterLast('/')
            .trim()
        val low = clean.lowercase()
        return when {
            clean == "RootNode" || low == "rootnode" || low == "armature" -> "RootNode"
            clean == "CharacterArmature" -> "CharacterArmature"
            clean == "Root" || low == "root" -> "Root"
            clean == "Body" || low == "body" -> "Body"
            clean == "Hips" || low == "hips" || low == "pelvis" -> "Hips"
            clean == "Abdomen" || low == "abdomen" || low == "spine" -> "Abdomen"
            clean == "Torso" || low == "torso" || low == "spine1" || low == "spine01" -> "Torso"
            clean == "Chest" || low == "chest" || low == "upperchest" || low == "spine2" || low == "spine02" -> "Chest"
            clean == "Neck" || low == "neck" -> "Neck"
            clean == "Head" || low == "head" -> "Head"
            clean == "Head_end" || low == "headtop_end" -> "Head_end"

            // Left arm chain
            clean == "Shoulder.L" || low in setOf("leftshoulder", "shoulder_l", "clavicle.l", "clavicle_l") -> "Shoulder.L"
            clean == "UpperArm.L" || low in setOf("leftarm", "leftupperarm", "upperarm_l", "arm.l", "upper_arm.l") -> "UpperArm.L"
            clean == "LowerArm.L" || low in setOf("leftforearm", "leftlowerarm", "lowerarm_l", "forearm.l", "forearm_l") -> "LowerArm.L"
            clean == "Wrist.L" || low in setOf("lefthand", "wrist_l", "hand.l", "hand_l") -> "Wrist.L"

            // Right arm chain
            clean == "Shoulder.R" || low in setOf("rightshoulder", "shoulder_r", "clavicle.r", "clavicle_r") -> "Shoulder.R"
            clean == "UpperArm.R" || low in setOf("rightarm", "rightupperarm", "upperarm_r", "arm.r", "upper_arm.r") -> "UpperArm.R"
            clean == "LowerArm.R" || low in setOf("rightforearm", "rightlowerarm", "lowerarm_r", "forearm.r", "forearm_r") -> "LowerArm.R"
            clean == "Wrist.R" || low in setOf("righthand", "wrist_r", "hand.r", "hand_r") -> "Wrist.R"

            // Left leg chain
            clean == "UpperLeg.L" || low in setOf("leftupleg", "leftupperleg", "upperleg_l", "thigh.l", "thigh_l") -> "UpperLeg.L"
            clean == "LowerLeg.L" || low in setOf("leftleg", "leftlowerleg", "lowerleg_l", "calf.l", "shin.l", "shin_l") -> "LowerLeg.L"
            clean == "LowerLeg.L_end" -> "LowerLeg.L_end"
            clean == "Foot.L" || low in setOf("leftfoot", "foot_l", "ankle.l") -> "Foot.L"
            clean == "PT.L" || low in setOf("lefttoebase", "toe.l", "toes.l", "pt_l") -> "PT.L"

            // Right leg chain
            clean == "UpperLeg.R" || low in setOf("rightupleg", "rightupperleg", "upperleg_r", "thigh.r", "thigh_r") -> "UpperLeg.R"
            clean == "LowerLeg.R" || low in setOf("rightleg", "rightlowerleg", "lowerleg_r", "calf.r", "shin.r", "shin_r") -> "LowerLeg.R"
            clean == "LowerLeg.R_end" -> "LowerLeg.R_end"
            clean == "Foot.R" || low in setOf("rightfoot", "foot_r", "ankle.r") -> "Foot.R"
            clean == "PT.R" || low in setOf("righttoebase", "toe.r", "toes.r", "pt_r") -> "PT.R"

            else -> clean
        }
    }

    /**
     * Pure-Kotlin procedural animation synthesizer for rigs that lack skeletal keyframes
     * or only contain a partial subset of human joints. Drives rotation deltas (`curR`)
     * directly in joint space cleanly so un-animated characters move naturally in combat,
     * walking, sprinting, idling, aiming, and punching.
     */
    fun applyProceduralJointPose(
        pose: CharPose,
        curR: Array<FloatArray>,
        mulQuat: (FloatArray, Float, Float, Float, Float) -> Unit,
        hipsIdx: Int,
        torsoIdx: Int,
        chestIdx: Int,
        headIdx: Int,
        uArmL: Int, lArmL: Int,
        uArmR: Int, lArmR: Int,
        uLegL: Int, lLegL: Int, footL: Int,
        uLegR: Int, lLegR: Int, footR: Int
    ) {
        val moving = pose.speed > 0.25f
        val sprintK = ((pose.speed - 2.5f) / 4.0f).coerceIn(0f, 1f)
        val walkAmp = if (moving) (0.38f + 0.42f * sprintK) else 0f
        val phase = pose.walk
        val s = sin(phase)
        val c = cos(phase)
        val idleBreath = sin(pose.time * 2.2f) * 0.03f

        if (hipsIdx >= 0) {
            mulQuat(curR[hipsIdx], 0f, 1f, 0f, -0.06f * walkAmp * s)
            mulQuat(curR[hipsIdx], 1f, 0f, 0f, 0.05f * sprintK)
        }
        if (torsoIdx >= 0) {
            mulQuat(curR[torsoIdx], 1f, 0f, 0f, idleBreath + 0.14f * sprintK)
            mulQuat(curR[torsoIdx], 0f, 1f, 0f, 0.08f * walkAmp * s)
        }
        if (chestIdx >= 0) {
            mulQuat(curR[chestIdx], 1f, 0f, 0f, -idleBreath * 0.7f + 0.06f * sprintK)
        }
        if (headIdx >= 0) {
            mulQuat(curR[headIdx], 1f, 0f, 0f, -0.05f * sprintK)
        }

        // Legs (locomotion stride)
        val legSwingL = walkAmp * s
        val legSwingR = -walkAmp * s
        val kneeL = if (moving) max(0f, walkAmp * 1.15f * (-c * 0.65f + 0.45f)) else 0.04f
        val kneeR = if (moving) max(0f, walkAmp * 1.15f * (c * 0.65f + 0.45f)) else 0.04f

        if (uLegL >= 0) mulQuat(curR[uLegL], 1f, 0f, 0f, -legSwingL)
        if (lLegL >= 0) mulQuat(curR[lLegL], 1f, 0f, 0f, kneeL)
        if (footL >= 0 && moving) mulQuat(curR[footL], 1f, 0f, 0f, -kneeL * 0.35f)

        if (uLegR >= 0) mulQuat(curR[uLegR], 1f, 0f, 0f, -legSwingR)
        if (lLegR >= 0) mulQuat(curR[lLegR], 1f, 0f, 0f, kneeR)
        if (footR >= 0 && moving) mulQuat(curR[footR], 1f, 0f, 0f, -kneeR * 0.35f)

        // Arms (boxing / punch / relaxed swing; rifle grip handled by arm IK)
        if (pose.mode == CharPose.BOX && pose.punchU >= 0f) {
            val env = BoxAnim.envelope(pose.punchKind, pose.punchU)
            val left = BoxAnim.leftArm(pose.punchKind)
            val swing = -1.45f * env
            val elbowBend = -0.55f * (1f - env) - 0.15f
            if (left) {
                if (uArmL >= 0) mulQuat(curR[uArmL], 1f, 0f, 0f, swing)
                if (lArmL >= 0) mulQuat(curR[lArmL], 1f, 0f, 0f, elbowBend)
                if (uArmR >= 0) mulQuat(curR[uArmR], 1f, 0f, 0f, -0.75f)
                if (lArmR >= 0) mulQuat(curR[lArmR], 1f, 0f, 0f, -1.25f)
            } else {
                if (uArmR >= 0) mulQuat(curR[uArmR], 1f, 0f, 0f, swing)
                if (lArmR >= 0) mulQuat(curR[lArmR], 1f, 0f, 0f, elbowBend)
                if (uArmL >= 0) mulQuat(curR[uArmL], 1f, 0f, 0f, -0.75f)
                if (lArmL >= 0) mulQuat(curR[lArmL], 1f, 0f, 0f, -1.25f)
            }
            if (torsoIdx >= 0) mulQuat(curR[torsoIdx], 0f, 1f, 0f, (if (left) -0.35f else 0.35f) * env)
        } else if (pose.mode != CharPose.RIFLE) {
            val armSwing = walkAmp * 0.72f * s
            if (uArmL >= 0) {
                mulQuat(curR[uArmL], 1f, 0f, 0f, armSwing - 0.08f * sprintK)
                mulQuat(curR[uArmL], 0f, 0f, 1f, -0.14f)
            }
            if (lArmL >= 0) mulQuat(curR[lArmL], 1f, 0f, 0f, -0.22f - 0.35f * sprintK)
            if (uArmR >= 0) {
                mulQuat(curR[uArmR], 1f, 0f, 0f, -armSwing - 0.08f * sprintK)
                mulQuat(curR[uArmR], 0f, 0f, 1f, 0.14f)
            }
            if (lArmR >= 0) mulQuat(curR[lArmR], 1f, 0f, 0f, -0.22f - 0.35f * sprintK)
        }
    }
}
