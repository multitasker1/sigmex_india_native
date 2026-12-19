package com.dustline.game

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Instanced 3D grass, turf, and botanical plant renderer using:
 * - 6 custom .glb->.gmb models in assets/models/grass/ (0..5)
 * - grass_patch.png alpha-cutout crossed turf (6)
 * - plant_1..4.png 6-quad 3D botanical rosette clusters (7..10)
 * Scatters clumps across walkable grassy regions of India (avoiding roads, rivers, water,
 * house footprints, and monument walls) and draws nearby spatial cells with wind sway + fog.
 */
class GrassSystem(private val context: Context) {

    companion object {
        private val NAMES = arrayOf(
            "grass", "grass1", "biggrass", "biggathergrass", "flowergrass", "bigflowergrass"
        )
        private val PLANTS = arrayOf(
            "plant_1.png", "plant_2.png", "plant_3.png", "plant_4.png"
        )
        private const val KIND_COUNT = 11 // 6 .gmb + grass_patch + 4 3D botanical plant clusters
        private const val MAX_INST = 4096
        private const val CELL_SZ = 44f
        private const val GRID_N = 50
        private const val GRID_MIN = -1100f
        private const val VIEW_DIST = 92f

        private const val VERT_SHADER = """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNor;
            layout(location = 2) in vec2 aUv;
            layout(location = 3) in vec4 aInst;
            layout(location = 4) in float aScale;
            uniform mat4 uMVP;
            uniform float uTime;
            out vec3 vWorld;
            out vec3 vNor;
            out vec2 vUv;
            void main() {
                float c = cos(aInst.w);
                float s = sin(aInst.w);
                vec3 p = aPos * aScale;
                float swayAmt = clamp(aPos.y, 0.0, 1.0);
                float gust = sin(uTime * 2.1 + aInst.x * 0.37 + aInst.z * 0.29) * 0.11 * swayAmt * swayAmt;
                vec3 wp = vec3(p.x * c + p.z * s + gust, p.y, -p.x * s + p.z * c + gust * 0.65) + aInst.xyz;
                vWorld = wp;
                vNor = normalize(vec3(aNor.x * c + aNor.z * s, aNor.y, -aNor.x * s + aNor.z * c));
                vUv = aUv;
                gl_Position = uMVP * vec4(wp, 1.0);
            }
        """

        private const val FRAG_SHADER = """#version 300 es
            precision highp float;
            in vec3 vWorld;
            in vec3 vNor;
            in vec2 vUv;
            uniform sampler2D uTex;
            uniform sampler2D uTexShadow;
            uniform float uHasShadow;
            uniform vec3 uCamPos;
            uniform float uMaxDist;
            uniform vec3 uFogColor;
            uniform float uFogNear;
            uniform float uFogFar;
            out vec4 outColor;
            void main() {
                float dist = length(vWorld - uCamPos);
                if (dist > uMaxDist) discard;
                vec4 texel = texture(uTex, vUv);
                if (texel.a < 0.30) discard;
                vec3 col = texel.rgb;
                vec3 N = normalize(vNor);
                vec3 L = normalize(vec3(-0.5652, 0.6935, 0.3596));
                float ndl = abs(dot(N, L)) * 0.65 + 0.35;
                float hemi = clamp(N.y * 0.35 + 0.65, 0.4, 1.0);
                vec2 shUv = clamp((vWorld.xz - vec2(-1066.6667)) / 2133.3333, 0.001, 0.999);
                float sunVis = (uHasShadow > 0.5) ? texture(uTexShadow, shUv).r : 1.0;
                vec3 lit = col * (vec3(0.46, 0.52, 0.56) * hemi + vec3(0.86, 0.83, 0.72) * ndl * mix(0.22, 1.0, sunVis));
                float fgT = clamp((dist - uFogNear) / max(uFogFar - uFogNear, 1.0), 0.0, 1.0);
                float fg = 1.0 - exp(-pow(max(fgT * 1.65, 1e-4), 1.45));
                outColor = vec4(mix(lit, uFogColor, clamp(fg, 0.0, 1.0)), 1.0);
            }
        """
    }

    private class MeshGl(
        val vao: Int,
        val vbo: Int,
        val ebo: Int,
        val instVbo: Int,
        val idxCount: Int,
        val texId: Int
    )

    private class CellBucket(val cx: Float, val cz: Float, val byKind: Array<FloatArray>)

    private var prog = 0
    private val meshes = arrayOfNulls<MeshGl>(KIND_COUNT)
    private val cells = HashMap<Int, CellBucket>()

    private var uMVP = 0
    private var uCamPos = 0
    private var uTime = 0
    private var uMaxDist = 0
    private var uFogColor = 0
    private var uFogNear = 0
    private var uFogFar = 0
    private var uTex = 0
    private var uTexShadow = 0
    private var uHasShadow = 0

    fun scatter(map: MapData) {
        cells.clear()
        val td = map.td
        val buckets = HashMap<Int, Array<ArrayList<Float>>>()
        val rnd = Random(20260417L)
        val step = 8.4f
        val xMin = -TerrainData.HALF_EXTENT + 20f
        val xMax = TerrainData.HALF_EXTENT - 20f
        val goldenAngle = 2.3999632f

        var gz = xMin
        while (gz <= xMax) {
            var gx = xMin
            while (gx <= xMax) {
                val cx = gx + (rnd.nextFloat() - 0.5f) * step * 0.72f
                val cz = gz + (rnd.nextFloat() - 0.5f) * step * 0.72f

                val cti = ((cx - TerrainData.X0) / TerrainData.CELL).toInt().coerceIn(0, TerrainData.GRID - 1)
                val ctk = ((cz - TerrainData.X0) / TerrainData.CELL).toInt().coerceIn(0, TerrainData.GRID - 1)
                val cIdx = ctk * TerrainData.GRID + cti

                if (td.ind[cIdx].toInt() != 0 && td.land[cIdx].toInt() != 0) {
                    val (czW, _) = td.zoneAt(cti, ctk)
                    val isGreenCenter = czW[0] > 0.54f && czW[1] < 0.36f && czW[2] < 0.16f && czW[3] < 0.36f && czW[4] < 0.24f
                    val centerChance = if (czW[0] > 0.72f) 0.92f else 0.78f
                    val cy = td.heightAt(cx, cz)
                    if (cy in 0.4f..38f && isGreenCenter && rnd.nextFloat() <= centerChance &&
                        td.waterDepth(cx, cz) <= 0f && td.walkAt(cx, cz) &&
                        !map.nearRoad(cx, cz, 2.5f) &&
                        !map.nearPath(cx, cz, 1.8f) &&
                        !map.nearRiver(cx, cz, 3.0f)
                    ) {
                        val baseAngle = rnd.nextFloat() * (2f * PI.toFloat())
                        // 20-patch group: 1 anchor patch + 19 clustered surrounding patches
                        for (gIdx in 0 until 20) {
                            val tx: Float
                            val tz: Float
                            if (gIdx == 0) {
                                tx = cx
                                tz = cz
                            } else {
                                val frac = gIdx / 19f
                                val rad = 0.42f + kotlin.math.sqrt(frac) * 2.45f + (rnd.nextFloat() - 0.5f) * 0.28f
                                val ang = baseAngle + gIdx * goldenAngle + (rnd.nextFloat() - 0.5f) * 0.30f
                                tx = cx + cos(ang) * rad
                                tz = cz + sin(ang) * rad
                            }

                            val ti = ((tx - TerrainData.X0) / TerrainData.CELL).toInt().coerceIn(0, TerrainData.GRID - 1)
                            val tk = ((tz - TerrainData.X0) / TerrainData.CELL).toInt().coerceIn(0, TerrainData.GRID - 1)
                            val idx = tk * TerrainData.GRID + ti
                            if (td.ind[idx].toInt() == 0 || td.land[idx].toInt() == 0) continue

                            val y = td.heightAt(tx, tz)
                            if (y < 0.4f || y > 38f) continue

                            val (zW, _) = td.zoneAt(ti, tk)
                            val isGreen = zW[0] > 0.52f && zW[1] < 0.38f && zW[2] < 0.16f && zW[3] < 0.38f && zW[4] < 0.24f
                            if (!isGreen || td.waterDepth(tx, tz) > 0f || !td.walkAt(tx, tz)) continue

                            // Exclude roads, footpaths/lanes, rivers, steep cliffs, and building/monument colliders
                            if (map.nearRoad(tx, tz, 2.8f) ||
                                map.nearPath(tx, tz, 2.0f) ||
                                map.nearRiver(tx, tz, 3.2f) ||
                                map.footY(tx, tz, y + 1.0f) > y + 0.12f ||
                                map.boxBlocked(tx, tz, 0.85f, y - 0.2f, y + 2.2f)
                            ) continue

                            val roll = rnd.nextFloat()
                            val kind = when {
                                roll < 0.36f -> 6                      // lush cutout grass_patch
                                roll < 0.54f -> 0                      // grass
                                roll < 0.69f -> 1                      // grass1
                                roll < 0.80f -> 2                      // biggrass
                                roll < 0.87f -> 3                      // biggathergrass
                                roll < 0.96f -> 7 + rnd.nextInt(4)     // 3D botanical plant_1..4
                                roll < 0.985f -> 4                     // flowergrass
                                else -> 5                              // bigflowergrass
                            }
                            val scale = when (kind) {
                                in 7..10 -> 0.82f + rnd.nextFloat() * 0.52f
                                6 -> 0.86f + rnd.nextFloat() * 0.54f
                                0, 1 -> 0.82f + rnd.nextFloat() * 0.48f
                                4 -> 0.74f + rnd.nextFloat() * 0.38f
                                else -> 0.76f + rnd.nextFloat() * 0.44f
                            }
                            val yaw = rnd.nextFloat() * (2f * PI.toFloat())
                            val ci = ((tx - GRID_MIN) / CELL_SZ).toInt().coerceIn(0, GRID_N - 1)
                            val ck = ((tz - GRID_MIN) / CELL_SZ).toInt().coerceIn(0, GRID_N - 1)
                            val key = ck * GRID_N + ci
                            val arr = buckets.getOrPut(key) { Array(KIND_COUNT) { ArrayList<Float>() } }
                            val list = arr[kind]
                            list.add(tx)
                            list.add(y - 0.05f)
                            list.add(tz)
                            list.add(yaw)
                            list.add(scale)
                        }
                    }
                }
                gx += step
            }
            gz += step
        }

        for ((key, arr) in buckets) {
            val ci = key % GRID_N
            val ck = key / GRID_N
            val cx = GRID_MIN + (ci + 0.5f) * CELL_SZ
            val cz = GRID_MIN + (ck + 0.5f) * CELL_SZ
            val packed = Array(KIND_COUNT) { k -> arr[k].toFloatArray() }
            cells[key] = CellBucket(cx, cz, packed)
        }
    }

    fun init() {
        prog = Ktv3Shaders.link(VERT_SHADER, FRAG_SHADER)
        uMVP = GLES30.glGetUniformLocation(prog, "uMVP")
        uCamPos = GLES30.glGetUniformLocation(prog, "uCamPos")
        uTime = GLES30.glGetUniformLocation(prog, "uTime")
        uMaxDist = GLES30.glGetUniformLocation(prog, "uMaxDist")
        uFogColor = GLES30.glGetUniformLocation(prog, "uFogColor")
        uFogNear = GLES30.glGetUniformLocation(prog, "uFogNear")
        uFogFar = GLES30.glGetUniformLocation(prog, "uFogFar")
        uTex = GLES30.glGetUniformLocation(prog, "uTex")
        uTexShadow = GLES30.glGetUniformLocation(prog, "uTexShadow")
        uHasShadow = GLES30.glGetUniformLocation(prog, "uHasShadow")

        for (k in NAMES.indices) {
            meshes[k] = loadMesh(NAMES[k])
        }
        meshes[6] = buildCutoutClusterMesh("models/grass/grass_patch.png", 0.62f, 0.74f, botanical3D = false)
        for (p in PLANTS.indices) {
            meshes[7 + p] = buildCutoutClusterMesh("models/grass/${PLANTS[p]}", 0.68f, 0.92f, botanical3D = true)
        }
        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    /**
     * Builds an alpha-cutout 3D cluster mesh:
     * - botanical3D = false: 3 vertical star-crossed cards (turf patch).
     * - botanical3D = true: 6 quads (3 inner vertical cards + 3 outward-splayed conical frond cards tilted ~28 deg)
     *   so botanical plants have rich 3D volume from both eye-level and aerial views.
     */
    private fun buildCutoutClusterMesh(assetPath: String, hw: Float, h: Float, botanical3D: Boolean): MeshGl? {
        return try {
            val planeCount = if (botanical3D) 6 else 3
            val verts = FloatArray(planeCount * 4 * 8)
            val idxs = ShortArray(planeCount * 6)
            val baseAngles = floatArrayOf(0f, (PI / 3.0).toFloat(), (2.0 * PI / 3.0).toFloat())

            for (p in 0 until planeCount) {
                val outer = p >= 3
                val a = baseAngles[p % 3] + if (outer) (PI / 6.0).toFloat() else 0f
                val planeHw = if (outer) hw * 1.10f else hw
                val planeH = if (outer) h * 0.86f else h
                val dx = cos(a) * planeHw
                val dz = sin(a) * planeHw
                val nx = -sin(a)
                val nz = cos(a)
                // Outward tilt along plane normal for outer conical fronds (3D botanical volume)
                val topOffX = if (outer) nx * planeH * 0.44f else 0f
                val topOffZ = if (outer) nz * planeH * 0.44f else 0f
                val baseShiftX = if (outer) nx * 0.08f else 0f
                val baseShiftZ = if (outer) nz * 0.08f else 0f
                val nyTop = if (outer) 0.72f else 0.45f

                val vo = p * 32
                // bottom-left
                verts[vo + 0] = -dx + baseShiftX; verts[vo + 1] = 0f; verts[vo + 2] = -dz + baseShiftZ
                verts[vo + 3] = nx; verts[vo + 4] = 0.25f; verts[vo + 5] = nz
                verts[vo + 6] = 0f; verts[vo + 7] = 1f
                // bottom-right
                verts[vo + 8] = dx + baseShiftX; verts[vo + 9] = 0f; verts[vo + 10] = dz + baseShiftZ
                verts[vo + 11] = nx; verts[vo + 12] = 0.25f; verts[vo + 13] = nz
                verts[vo + 14] = 1f; verts[vo + 15] = 1f
                // top-right
                verts[vo + 16] = dx + baseShiftX + topOffX; verts[vo + 17] = planeH; verts[vo + 18] = dz + baseShiftZ + topOffZ
                verts[vo + 19] = nx; verts[vo + 20] = nyTop; verts[vo + 21] = nz
                verts[vo + 22] = 1f; verts[vo + 23] = 0f
                // top-left
                verts[vo + 24] = -dx + baseShiftX + topOffX; verts[vo + 25] = planeH; verts[vo + 26] = -dz + baseShiftZ + topOffZ
                verts[vo + 27] = nx; verts[vo + 28] = nyTop; verts[vo + 29] = nz
                verts[vo + 30] = 0f; verts[vo + 31] = 0f

                val vb = (p * 4).toShort()
                val io = p * 6
                idxs[io + 0] = vb; idxs[io + 1] = (vb + 1).toShort(); idxs[io + 2] = (vb + 2).toShort()
                idxs[io + 3] = vb; idxs[io + 4] = (vb + 2).toShort(); idxs[io + 5] = (vb + 3).toShort()
            }

            val ids = IntArray(4)
            GLES30.glGenVertexArrays(1, ids, 0)
            GLES30.glGenBuffers(3, ids, 1)
            val vao = ids[0]; val vbo = ids[1]; val ebo = ids[2]; val instVbo = ids[3]
            GLES30.glBindVertexArray(vao)
            val vb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            vb.put(verts).position(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vb, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0)
            GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 12)
            GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 32, 24)
            val ib = ByteBuffer.allocateDirect(idxs.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
            ib.put(idxs).position(0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, idxs.size * 2, ib, GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instVbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 4 * 5 * MAX_INST, null, GLES30.GL_DYNAMIC_DRAW)
            GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, 20, 0)
            GLES30.glVertexAttribDivisor(3, 1)
            GLES30.glEnableVertexAttribArray(4); GLES30.glVertexAttribPointer(4, 1, GLES30.GL_FLOAT, false, 20, 16)
            GLES30.glVertexAttribDivisor(4, 1)
            GLES30.glBindVertexArray(0)

            val texArr = IntArray(1)
            GLES30.glGenTextures(1, texArr, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texArr[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            context.assets.open(assetPath).use { st ->
                val bmp = BitmapFactory.decodeStream(st)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                bmp.recycle()
            }
            MeshGl(vao, vbo, ebo, instVbo, idxs.size, texArr[0])
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadMesh(name: String): MeshGl? {
        return try {
            val raw = context.assets.open("models/grass/$name.gmb").use { it.readBytes() }
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val magic = bb.int
            if (magic != 0x474D4231) return null
            val nVerts = bb.int
            val nIdx = bb.int
            val vFloats = FloatArray(nVerts * 8)
            for (i in vFloats.indices) vFloats[i] = bb.float
            val idxShorts = ShortArray(nIdx)
            for (i in 0 until nIdx) idxShorts[i] = bb.short

            val ids = IntArray(4)
            GLES30.glGenVertexArrays(1, ids, 0)
            GLES30.glGenBuffers(3, ids, 1)
            val vao = ids[0]; val vbo = ids[1]; val ebo = ids[2]; val instVbo = ids[3]

            GLES30.glBindVertexArray(vao)
            val vb = ByteBuffer.allocateDirect(vFloats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            vb.put(vFloats).position(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vFloats.size * 4, vb, GLES30.GL_STATIC_DRAW)

            val stride = 32
            GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
            GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 12)
            GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 24)

            val ib = ByteBuffer.allocateDirect(idxShorts.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
            ib.put(idxShorts).position(0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, idxShorts.size * 2, ib, GLES30.GL_STATIC_DRAW)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instVbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 4 * 5 * MAX_INST, null, GLES30.GL_DYNAMIC_DRAW)
            GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, 20, 0)
            GLES30.glVertexAttribDivisor(3, 1)
            GLES30.glEnableVertexAttribArray(4); GLES30.glVertexAttribPointer(4, 1, GLES30.GL_FLOAT, false, 20, 16)
            GLES30.glVertexAttribDivisor(4, 1)
            GLES30.glBindVertexArray(0)

            val texArr = IntArray(1)
            GLES30.glGenTextures(1, texArr, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texArr[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            context.assets.open("models/grass/$name.jpg").use { st ->
                val bmp = BitmapFactory.decodeStream(st)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                bmp.recycle()
            }

            MeshGl(vao, vbo, ebo, instVbo, nIdx, texArr[0])
        } catch (_: Throwable) {
            null
        }
    }

    private val scratch = Array(KIND_COUNT) { FloatArray(MAX_INST * 5) }
    private var uploadBuf = ByteBuffer.allocateDirect(MAX_INST * 5 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    fun draw(mvp: FloatArray, ex: Float, ey: Float, ez: Float, time: Float, fogK: Float, shadowTexId: Int = 0) {
        if (cells.isEmpty() || prog == 0) return
        // Skip grass when flying very high in plane/parachute for extra clarity & speed
        if (fogK > 1.8f) return

        val ci0 = (((ex - VIEW_DIST) - GRID_MIN) / CELL_SZ).toInt().coerceIn(0, GRID_N - 1)
        val ci1 = (((ex + VIEW_DIST) - GRID_MIN) / CELL_SZ).toInt().coerceIn(0, GRID_N - 1)
        val ck0 = (((ez - VIEW_DIST) - GRID_MIN) / CELL_SZ).toInt().coerceIn(0, GRID_N - 1)
        val ck1 = (((ez + VIEW_DIST) - GRID_MIN) / CELL_SZ).toInt().coerceIn(0, GRID_N - 1)

        val counts = IntArray(KIND_COUNT)
        val r2 = (VIEW_DIST + 10f) * (VIEW_DIST + 10f)

        for (ck in ck0..ck1) {
            for (ci in ci0..ci1) {
                val cell = cells[ck * GRID_N + ci] ?: continue
                val dcx = cell.cx - ex; val dcz = cell.cz - ez
                if (dcx * dcx + dcz * dcz > (VIEW_DIST + CELL_SZ) * (VIEW_DIST + CELL_SZ)) continue
                for (k in 0 until KIND_COUNT) {
                    val src = cell.byKind[k]
                    var i = 0
                    while (i + 4 < src.size) {
                        val dx = src[i] - ex; val dz = src[i + 2] - ez
                        if (dx * dx + dz * dz <= r2) {
                            val cnt = counts[k]
                            if (cnt < MAX_INST) {
                                val dst = scratch[k]
                                val o = cnt * 5
                                dst[o] = src[i]
                                dst[o + 1] = src[i + 1]
                                dst[o + 2] = src[i + 2]
                                dst[o + 3] = src[i + 3]
                                dst[o + 4] = src[i + 4]
                                counts[k] = cnt + 1
                            }
                        }
                        i += 5
                    }
                }
            }
        }

        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(prog)
        GLES30.glUniformMatrix4fv(uMVP, 1, false, mvp, 0)
        GLES30.glUniform3f(uCamPos, ex, ey, ez)
        GLES30.glUniform1f(uTime, time)
        GLES30.glUniform1f(uMaxDist, VIEW_DIST)
        GLES30.glUniform3f(uFogColor, 0.58f, 0.82f, 0.99f)
        GLES30.glUniform1f(uFogNear, 420f * fogK)
        GLES30.glUniform1f(uFogFar, 2350f * fogK)
        GLES30.glUniform1i(uTex, 0)
        if (shadowTexId != 0 && uTexShadow >= 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTexId)
            GLES30.glUniform1i(uTexShadow, 1)
            GLES30.glUniform1f(uHasShadow, 1f)
        } else {
            GLES30.glUniform1f(uHasShadow, 0f)
        }

        for (k in 0 until KIND_COUNT) {
            val cnt = counts[k]
            if (cnt == 0) continue
            val m = meshes[k] ?: continue
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, m.texId)
            GLES30.glBindVertexArray(m.vao)
            uploadBuf.clear()
            uploadBuf.put(scratch[k], 0, cnt * 5).flip()
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, m.instVbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, cnt * 20, uploadBuf, GLES30.GL_DYNAMIC_DRAW)
            GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, m.idxCount, GLES30.GL_UNSIGNED_SHORT, 0, cnt)
        }

        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

}
