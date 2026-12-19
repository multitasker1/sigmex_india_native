package com.dustline.game

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sacred 3D landmarks integrated cleanly into the live India map:
 * - Mahadev Ji: Seated in Jammu & Kashmir overlooking the northern waterfall cliff (~76m tall, 2x Taj Mahal)
 * - Ram Ji & Hanuman Ji: Standing/kneeling together in the ocean off Kanyakumari (~76m & ~42m),
 *   cleanly separated from Ram Setu, with Hanuman Ji on Ram Ji's right (viewer's left).
 */
class SacredLandmarks(private val context: Context) {

    data class Spec(
        val id: String,
        val name: String,
        val meshAsset: String,
        val texAsset: String?,
        val worldX: Float,
        val worldZ: Float,
        val targetHeight: Float,
        val yawRad: Float,
        val inSea: Boolean,
        val baseRadius: Float,
        val yOffsetFromGround: Float
    )

    companion object {
        private const val TAJ_MAHAL_HEIGHT_M = 37.95f
        const val SACRED_HEIGHT_M = 152.0f // 2x larger than previous v5 size

        val SPECS = listOf(
            Spec(
                id = "mahadev_jk",
                name = "Mahadev Ji",
                meshAsset = "models/landmarks/mahadev.lmb",
                texAsset = "models/landmarks/mahadev_tex.jpg",
                worldX = -346f,
                worldZ = -638f,
                targetHeight = SACRED_HEIGHT_M,
                yawRad = -0.35f,
                inSea = false,
                baseRadius = 25.0f,
                yOffsetFromGround = -3.8f
            ),
            Spec(
                id = "ram_kanyakumari",
                name = "Ram Ji",
                meshAsset = "models/landmarks/ram.lmb",
                texAsset = "models/landmarks/ram_tex.jpg",
                worldX = -260f,
                worldZ = 754f,
                targetHeight = SACRED_HEIGHT_M,
                yawRad = PI.toFloat(),
                inSea = true,
                baseRadius = 22.0f,
                yOffsetFromGround = -0.8f
            ),
            Spec(
                id = "hanuman_kanyakumari",
                name = "Hanuman Ji",
                meshAsset = "models/landmarks/hanuman.lmb",
                texAsset = "models/landmarks/hanuman_tex.jpg",
                worldX = -196f,
                worldZ = 750f,
                targetHeight = 84.0f,
                yawRad = (PI - 0.12).toFloat(),
                inSea = true,
                baseRadius = 19.6f,
                yOffsetFromGround = -0.8f
            )
        )

        fun worldPosY(spec: Spec, td: TerrainData): Float =
            if (spec.inSea) spec.yOffsetFromGround else td.heightAt(spec.worldX, spec.worldZ) + spec.yOffsetFromGround

        private const val VERT_SHADER = """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNor;
            layout(location = 2) in vec2 aUv;
            layout(location = 3) in vec3 aCol;
            uniform mat4 uMVP;
            uniform mat4 uModel;
            out vec3 vWorld;
            out vec3 vNor;
            out vec2 vUv;
            out vec3 vCol;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorld = wp.xyz;
                vNor = normalize(mat3(uModel) * aNor);
                vUv = aUv;
                vCol = aCol;
                gl_Position = uMVP * wp;
            }
        """

        private const val FRAG_SHADER = """#version 300 es
            precision highp float;
            in vec3 vWorld;
            in vec3 vNor;
            in vec2 vUv;
            in vec3 vCol;
            uniform sampler2D uTex;
            uniform float uUseTex;
            uniform vec3 uCamPos;
            uniform vec3 uLightDir;
            uniform vec3 uFogColor;
            uniform float uFogNear;
            uniform float uFogFar;
            out vec4 outColor;
            void main() {
                vec3 tex = (uUseTex > 0.5) ? texture(uTex, vUv).rgb : vec3(1.0);
                vec3 albedo = tex * vCol;
                vec3 N = normalize(vNor);
                if (!gl_FrontFacing) N = -N;
                vec3 L = normalize(uLightDir);
                vec3 V = normalize(uCamPos - vWorld);
                vec3 H = normalize(L + V);
                float ndl = max(dot(N, L), 0.0);
                float wrap = max(dot(N, L) * 0.55 + 0.45, 0.0);
                float hemi = clamp(N.y * 0.35 + 0.65, 0.38, 1.0);
                float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * 0.16;
                float spec = pow(max(dot(N, H), 0.0), 28.0) * 0.16;
                vec3 ambient = vec3(0.46, 0.52, 0.58) * hemi;
                vec3 sun = vec3(1.0, 0.94, 0.84) * (ndl * 0.72 + wrap * 0.28);
                vec3 lit = albedo * (ambient * 0.74 + sun * 0.86) + vec3(spec + rim * 0.4);
                float dist = length(vWorld - uCamPos);
                float fgT = clamp((dist - uFogNear) / max(uFogFar - uFogNear, 1.0), 0.0, 1.0);
                float fg = 1.0 - exp(-pow(max(fgT * 1.45, 1e-4), 1.40));
                outColor = vec4(mix(lit, uFogColor, clamp(fg, 0.0, 1.0)), 1.0);
            }
        """
    }

    private class StatueGpu(
        val spec: Spec,
        val vao: Int,
        val idxCount: Int,
        val texId: Int,
        val modelMat: FloatArray
    )

    private var prog = 0
    private var uMVP = 0
    private var uModel = 0
    private var uTex = 0
    private var uUseTex = 0
    private var uCamPos = 0
    private var uLightDir = 0
    private var uFogColor = 0
    private var uFogNear = 0
    private var uFogFar = 0

    private val statues = ArrayList<StatueGpu>(3)
    private var plinthVao = 0
    private var plinthIdxCount = 0
    private val plinthMats = ArrayList<FloatArray>(3)

    private val lightDir = run {
        val lx = -55f; val ly = 67.5f; val lz = 35f
        val l = sqrt(lx * lx + ly * ly + lz * lz)
        floatArrayOf(lx / l, ly / l, lz / l)
    }

    fun init(td: TerrainData) {
        statues.clear()
        plinthMats.clear()
        prog = Ktv3Shaders.link(VERT_SHADER, FRAG_SHADER)
        if (prog == 0) return

        uMVP = GLES30.glGetUniformLocation(prog, "uMVP")
        uModel = GLES30.glGetUniformLocation(prog, "uModel")
        uTex = GLES30.glGetUniformLocation(prog, "uTex")
        uUseTex = GLES30.glGetUniformLocation(prog, "uUseTex")
        uCamPos = GLES30.glGetUniformLocation(prog, "uCamPos")
        uLightDir = GLES30.glGetUniformLocation(prog, "uLightDir")
        uFogColor = GLES30.glGetUniformLocation(prog, "uFogColor")
        uFogNear = GLES30.glGetUniformLocation(prog, "uFogNear")
        uFogFar = GLES30.glGetUniformLocation(prog, "uFogFar")

        buildPlinthMesh()

        for (sp in SPECS) {
            try {
                val g = loadLmb(sp, td)
                if (g != null) statues.add(g)
            } catch (t: Throwable) {
                android.util.Log.e("SacredLandmarks", "Failed loading ${sp.id}", t)
            }
        }
        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    private fun loadLmb(sp: Spec, td: TerrainData): StatueGpu? {
        val raw = context.assets.open(sp.meshAsset).use { it.readBytes() }
        if (raw.size < 16) return null
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val magic = bb.int
        if (magic != 0x4C4D4231) return null
        bb.int // flags
        val nv = bb.int
        val ni = bb.int

        val vBytes = nv * 44
        val iBytes = ni * 2
        if (raw.size < 16 + vBytes + iBytes) return null

        val ids = IntArray(3)
        GLES30.glGenVertexArrays(1, ids, 0)
        GLES30.glGenBuffers(2, ids, 1)
        val vao = ids[0]
        val vbo = ids[1]
        val ebo = ids[2]

        GLES30.glBindVertexArray(vao)
        val vb = ByteBuffer.allocateDirect(vBytes).order(ByteOrder.nativeOrder())
        vb.put(raw, 16, vBytes)
        vb.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vBytes, vb, GLES30.GL_STATIC_DRAW)

        val ib = ByteBuffer.allocateDirect(iBytes).order(ByteOrder.nativeOrder())
        ib.put(raw, 16 + vBytes, iBytes)
        ib.position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, iBytes, ib, GLES30.GL_STATIC_DRAW)

        val stride = 44
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 12)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 24)
        GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, stride, 32)
        GLES30.glBindVertexArray(0)

        var texId = 0
        if (sp.texAsset != null) {
            val tArr = IntArray(1)
            GLES30.glGenTextures(1, tArr, 0)
            texId = tArr[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            context.assets.open(sp.texAsset).use { st ->
                val bmp = BitmapFactory.decodeStream(st)
                if (bmp != null) {
                    GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
                    GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                    bmp.recycle()
                }
            }
        }

        val yBase = worldPosY(sp, td)
        val model = FloatArray(16)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, sp.worldX, yBase, sp.worldZ)
        Matrix.rotateM(model, 0, Math.toDegrees(sp.yawRad.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.scaleM(model, 0, sp.targetHeight, sp.targetHeight, sp.targetHeight)

        // Anchored stone rock pedestal so slope / ocean base meets terrain or sea bed cleanly
        val pm = FloatArray(16)
        Matrix.setIdentityM(pm, 0)
        Matrix.translateM(pm, 0, sp.worldX, yBase + (if (sp.inSea) 0.25f else 1.1f), sp.worldZ)
        Matrix.rotateM(pm, 0, Math.toDegrees(sp.yawRad.toDouble()).toFloat(), 0f, 1f, 0f)
        val pr = sp.baseRadius * 1.15f
        val ph = if (sp.inSea) 12.0f else 14.0f
        Matrix.scaleM(pm, 0, pr, ph, pr)
        plinthMats.add(pm)

        return StatueGpu(sp, vao, ni, texId, model)
    }

    /** Builds a unit octagonal tapered stone pedestal spanning y in [-1, 0]. */
    private fun buildPlinthMesh() {
        val segs = 12
        val vList = ArrayList<Float>()
        val iList = ArrayList<Short>()
        fun addVert(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, r: Float, g: Float, b: Float) {
            vList.add(x); vList.add(y); vList.add(z)
            vList.add(nx); vList.add(ny); vList.add(nz)
            vList.add(0f); vList.add(0f)
            vList.add(r); vList.add(g); vList.add(b)
        }
        val topR = 0.88f; val botR = 1.16f
        for (k in 0..segs) {
            val a = (k.toFloat() / segs) * (2f * PI.toFloat())
            val ca = cos(a); val sa = sin(a)
            addVert(ca * topR, 0f, sa * topR, ca * 0.92f, 0.38f, sa * 0.92f, 0.36f, 0.35f, 0.34f)
            addVert(ca * botR, -1f, sa * botR, ca * 0.92f, 0.38f, sa * 0.92f, 0.24f, 0.23f, 0.22f)
        }
        for (k in 0 until segs) {
            val a = (k * 2).toShort()
            iList.add(a); iList.add((a + 1).toShort()); iList.add((a + 2).toShort())
            iList.add((a + 2).toShort()); iList.add((a + 1).toShort()); iList.add((a + 3).toShort())
        }
        val topC = (vList.size / 11).toShort()
        addVert(0f, 0f, 0f, 0f, 1f, 0f, 0.42f, 0.40f, 0.38f)
        for (k in 0 until segs) {
            val a = (k * 2).toShort()
            iList.add(topC); iList.add(a); iList.add((a + 2).toShort())
        }

        val vArr = vList.toFloatArray()
        val iArr = iList.toShortArray()
        plinthIdxCount = iArr.size
        val ids = IntArray(3)
        GLES30.glGenVertexArrays(1, ids, 0)
        GLES30.glGenBuffers(2, ids, 1)
        plinthVao = ids[0]
        GLES30.glBindVertexArray(plinthVao)
        val vb = ByteBuffer.allocateDirect(vArr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(vArr).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[1])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vArr.size * 4, vb, GLES30.GL_STATIC_DRAW)
        val ib = ByteBuffer.allocateDirect(iArr.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(iArr).position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ids[2])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, iArr.size * 2, ib, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 44, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 44, 12)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 44, 24)
        GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, 44, 32)
        GLES30.glBindVertexArray(0)
    }

    fun draw(mvp: FloatArray, ex: Float, ey: Float, ez: Float, fogK: Float) {
        if (prog == 0 || statues.isEmpty()) return
        val fogNear = 520f * fogK
        val fogFar = 2600f * fogK

        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(prog)
        GLES30.glUniformMatrix4fv(uMVP, 1, false, mvp, 0)
        GLES30.glUniform3f(uCamPos, ex, ey, ez)
        GLES30.glUniform3fv(uLightDir, 1, lightDir, 0)
        GLES30.glUniform3f(uFogColor, 0.58f, 0.82f, 0.99f)
        GLES30.glUniform1f(uFogNear, fogNear)
        GLES30.glUniform1f(uFogFar, fogFar)

        if (plinthVao != 0 && plinthIdxCount > 0) {
            GLES30.glUniform1f(uUseTex, 0f)
            GLES30.glBindVertexArray(plinthVao)
            for (pm in plinthMats) {
                GLES30.glUniformMatrix4fv(uModel, 1, false, pm, 0)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, plinthIdxCount, GLES30.GL_UNSIGNED_SHORT, 0)
            }
        }

        for (st in statues) {
            GLES30.glUniformMatrix4fv(uModel, 1, false, st.modelMat, 0)
            if (st.texId != 0) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, st.texId)
                GLES30.glUniform1i(uTex, 0)
                GLES30.glUniform1f(uUseTex, 1f)
            } else {
                GLES30.glUniform1f(uUseTex, 0f)
            }
            GLES30.glBindVertexArray(st.vao)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, st.idxCount, GLES30.GL_UNSIGNED_SHORT, 0)
        }

        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }
}
