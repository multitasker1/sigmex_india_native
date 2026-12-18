package com.dustline.game

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30 as GL
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Drivable 3D Vehicle system (Car, Jeep, Motorcycle):
 * - Parses VMB1 binary meshes from assets/models/vehicles/{car,jeep,moto}.vmb (+ .jpg textures)
 * - Scatters 2 guaranteed vehicles in every India map village cluster (from houseInsts)
 * - Drives with terrain pitch/roll, road speed bonus, nitro boost, obstacle slide, water stall, and bot roadkills
 */
class VehicleSystem(private val ctx: Context) {

    enum class Type(
        val id: String,
        val label: String,
        val vmbPath: String,
        val texPath: String?,
        val maxSpeed: Float,
        val accel: Float,
        val reverseMax: Float,
        val turnRate: Float,
        val hpMax: Float,
        val radius: Float,
        val halfLen: Float,
        val halfW: Float,
        val camDist: Float,
        val camH: Float
    ) {
        CAR(
            "car", "CAR", "models/vehicles/car.vmb", "models/vehicles/car.jpg",
            maxSpeed = 24f, accel = 13.88f, reverseMax = 8.25f, turnRate = 2.25f,
            hpMax = 900f, radius = 1.45f, halfLen = 2.0f, halfW = 0.85f, camDist = 6.2f, camH = 2.3f
        ),
        JEEP(
            "jeep", "JEEP", "models/vehicles/jeep.vmb", null,
            maxSpeed = 21f, accel = 12.0f, reverseMax = 7.5f, turnRate = 2.00f,
            hpMax = 1300f, radius = 1.55f, halfLen = 2.05f, halfW = 0.92f, camDist = 6.6f, camH = 2.6f
        ),
        MOTO(
            "moto", "BIKE", "models/vehicles/moto.vmb", "models/vehicles/moto.jpg",
            maxSpeed = 27f, accel = 17.25f, reverseMax = 6f, turnRate = 2.85f,
            hpMax = 550f, radius = 0.90f, halfLen = 1.15f, halfW = 0.42f, camDist = 4.9f, camH = 1.9f
        )
    }

    private class SubmeshGl(val vao: Int, val count: Int, val textured: Boolean)
    private class ModelGl(val submeshes: List<SubmeshGl>, val texId: Int)

    class Vehicle(
        val id: Int,
        val type: Type,
        var x: Float,
        var y: Float,
        var z: Float,
        var yaw: Float
    ) {
        var speed = 0f
        var vy = 0f
        var pitchDeg = 0f
        var rollDeg = 0f
        var hp = type.hpMax
        var alive = true
        var occupied = false
        var driverHitCd = 0f
    }

    val vehicles = ArrayList<Vehicle>()
    private val models = HashMap<Type, ModelGl>()
    private val mat = FloatArray(16)
    private val tmpPos = FloatArray(3)
    private var hitCd = 0f
    private var skidCd = 0f

    fun initGl() {
        models.clear()
        for (t in Type.values()) {
            try {
                val texId = t.texPath?.let { loadTex(it) } ?: 0
                val raw = ctx.assets.open(t.vmbPath).use { it.readBytes() }
                val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                val magic = bb.int
                if (magic != 0x31424D56) continue // "VMB1"
                val nSub = bb.int
                val subs = ArrayList<SubmeshGl>(nSub)
                for (s in 0 until nSub) {
                    val hasTex = bb.int != 0
                    val r = bb.float
                    val g = bb.float
                    val b = bb.float
                    val nVerts = bb.int
                    val nIdx = bb.int
                    val verts = FloatArray(nVerts * MapData.STRIDE)
                    for (v in 0 until nVerts) {
                        val px = bb.float; val py = bb.float; val pz = bb.float
                        val nx = bb.float; val ny = bb.float; val nz = bb.float
                        val u = bb.float; val vv = bb.float
                        val o = v * MapData.STRIDE
                        verts[o] = px; verts[o + 1] = py; verts[o + 2] = pz
                        verts[o + 3] = nx; verts[o + 4] = ny; verts[o + 5] = nz
                        verts[o + 6] = u; verts[o + 7] = vv
                        if (hasTex && texId != 0) {
                            verts[o + 8] = 1f; verts[o + 9] = 1f; verts[o + 10] = 1f
                        } else {
                            verts[o + 8] = r; verts[o + 9] = g; verts[o + 10] = b
                        }
                    }
                    val idx = IntArray(nIdx) { bb.int }
                    subs.add(uploadSubmesh(verts, idx, hasTex && texId != 0))
                }
                if (subs.isNotEmpty()) models[t] = ModelGl(subs, texId)
            } catch (e: Throwable) {
                android.util.Log.e("VehicleSystem", "Failed to load ${t.vmbPath}", e)
            }
        }
        GL.glBindVertexArray(0)
    }

    private fun uploadSubmesh(verts: FloatArray, idx: IntArray, textured: Boolean): SubmeshGl {
        val vao = IntArray(1); GL.glGenVertexArrays(1, vao, 0); GL.glBindVertexArray(vao[0])
        val b = IntArray(2); GL.glGenBuffers(2, b, 0)
        val vb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder())
        vb.asFloatBuffer().put(verts)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, b[0])
        GL.glBufferData(GL.GL_ARRAY_BUFFER, verts.size * 4, vb, GL.GL_STATIC_DRAW)
        val ib = ByteBuffer.allocateDirect(idx.size * 4).order(ByteOrder.nativeOrder())
        ib.asIntBuffer().put(idx)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, b[1])
        GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, idx.size * 4, ib, GL.GL_STATIC_DRAW)
        val st = MapData.STRIDE * 4
        GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 3, GL.GL_FLOAT, false, st, 0)
        GL.glEnableVertexAttribArray(1); GL.glVertexAttribPointer(1, 3, GL.GL_FLOAT, false, st, 12)
        GL.glEnableVertexAttribArray(2); GL.glVertexAttribPointer(2, 2, GL.GL_FLOAT, false, st, 24)
        GL.glEnableVertexAttribArray(3); GL.glVertexAttribPointer(3, 3, GL.GL_FLOAT, false, st, 32)
        GL.glBindVertexArray(0)
        return SubmeshGl(vao[0], idx.size, textured)
    }

    private fun loadTex(path: String): Int {
        val bmp = ctx.assets.open(path).use { BitmapFactory.decodeStream(it) }
        val id = IntArray(1); GL.glGenTextures(1, id, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, id[0])
        GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, bmp, 0)
        bmp.recycle()
        GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_REPEAT)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_REPEAT)
        return id[0]
    }

    private class VillageCluster(var sx: Float, var sz: Float, var count: Int) {
        val cx: Float get() = sx / count
        val cz: Float get() = sz / count
    }

    /**
     * Groups the map's 285 houses into village clusters (~85 m radius) and spawns
     * 2 guaranteed vehicles in EVERY village (cycling Car, Jeep, Bike) on clear terrain.
     */
    fun scatterVillages(map: MapData, rnd: Random) {
        vehicles.clear()
        val clusters = ArrayList<VillageCluster>()
        val clusterRadius = 85f
        for (h in map.v3Parts.houseInsts) {
            var matched: VillageCluster? = null
            var bestD2 = clusterRadius * clusterRadius
            for (c in clusters) {
                val dx = h.x - c.cx; val dz = h.z - c.cz
                val d2 = dx * dx + dz * dz
                if (d2 < bestD2) {
                    bestD2 = d2; matched = c
                }
            }
            if (matched != null) {
                matched.sx += h.x; matched.sz += h.z; matched.count++
            } else {
                clusters.add(VillageCluster(h.x, h.z, 1))
            }
        }

        // Every settlement with >= 2 houses is a village; fall back to any remaining clusters if needed
        val villages = clusters.filter { it.count >= 2 }.ifEmpty { clusters }
        val types = Type.values()
        var typeCycle = rnd.nextInt(types.size)
        var nextId = 1

        for (v in villages) {
            val vcx = v.cx; val vcz = v.cz
            repeat(2) { slot ->
                val t = types[(typeCycle++) % types.size]
                val spot = findClearVehicleSpot(map, rnd, vcx, vcz, t.radius, maxSlope = 0.90f)
                    ?: findClearVehicleSpot(map, rnd, vcx, vcz, t.radius * 0.85f, maxSlope = 1.65f, maxR = 78f)
                if (spot != null) {
                    val yaw = rnd.nextFloat() * (2f * PI.toFloat())
                    vehicles.add(Vehicle(nextId++, t, spot[0], spot[1], spot[2], yaw))
                }
            }
        }
        // Also place 2 vehicles near player warm-up / central spawn if none within 55 m so player can test quickly
        val sx = map.spawn[0]; val sz = if (map.spawn.size >= 3) map.spawn[2] else map.spawn[1]
        if (vehicles.none { hypot(it.x - sx, it.z - sz) < 55f }) {
            for (t in arrayOf(Type.JEEP, Type.MOTO)) {
                val spot = findClearVehicleSpot(map, rnd, sx, sz, t.radius, maxSlope = 1.1f, minR = 9f, maxR = 44f)
                if (spot != null) {
                    vehicles.add(Vehicle(nextId++, t, spot[0], spot[1], spot[2], rnd.nextFloat() * 6.283f))
                }
            }
        }
    }

    private fun findClearVehicleSpot(
        map: MapData,
        rnd: Random,
        cx: Float,
        cz: Float,
        radius: Float,
        maxSlope: Float,
        minR: Float = 8f,
        maxR: Float = 56f
    ): FloatArray? {
        for (attempt in 0 until 90) {
            val a = rnd.nextFloat() * (2f * PI.toFloat())
            val d = minR + rnd.nextFloat() * max(4f, maxR - minR)
            val vx = (cx + sin(a) * d).coerceIn(-TerrainData.HALF_EXTENT + 28f, TerrainData.HALF_EXTENT - 28f)
            val vz = (cz + cos(a) * d).coerceIn(-TerrainData.HALF_EXTENT + 28f, TerrainData.HALF_EXTENT - 28f)
            if (!map.onMainland(vx, vz) || !map.walkAt(vx, vz)) continue
            if (map.waterDepth(vx, vz) > 0.12f) continue
            val gy = map.footY(vx, vz, map.ground(vx, vz) + 1.2f)
            if (gy < 0.25f) continue
            if (map.boxBlocked(vx, vz, radius + 0.55f, gy + 0.35f, gy + 2.2f)) continue
            // Check mild local slope across footprint so vehicle parks cleanly
            val y1 = map.footY(vx + 1.4f, vz, gy + 1.4f)
            val y2 = map.footY(vx - 1.4f, vz, gy + 1.4f)
            val y3 = map.footY(vx, vz + 1.4f, gy + 1.4f)
            val y4 = map.footY(vx, vz - 1.4f, gy + 1.4f)
            val span = max(max(y1, y2), max(y3, y4)) - min(min(y1, y2), min(y3, y4))
            if (span > maxSlope) continue
            // Avoid overlapping existing vehicles
            var tooClose = false
            for (other in vehicles) {
                val md = other.type.radius + radius + 4.5f
                val ox = other.x - vx; val oz = other.z - vz
                if (ox * ox + oz * oz < md * md) { tooClose = true; break }
            }
            if (tooClose) continue
            return floatArrayOf(vx, gy, vz)
        }
        return null
    }

    fun nearestEnterable(px: Float, py: Float, pz: Float, maxDist: Float = 4.5f): Vehicle? {
        var best: Vehicle? = null
        var bestD = maxDist
        for (v in vehicles) {
            if (!v.alive || v.occupied) continue
            if (abs(v.y - py) > 2.6f) continue
            val d = hypot(v.x - px, v.z - pz)
            if (d < bestD) { bestD = d; best = v }
        }
        return best
    }

    fun stepAll(
        dt: Float,
        map: MapData,
        active: Vehicle?,
        steer: Float,
        gas: Boolean,
        brake: Boolean,
        boost: Boolean,
        bots: List<Bot>,
        onKillBot: (Bot, Vehicle) -> Unit,
        onWaterStall: () -> Unit,
        onImpact: (Float) -> Unit,
        onSkid: () -> Unit = {}
    ) {
        hitCd = max(0f, hitCd - dt)
        skidCd = max(0f, skidCd - dt)
        for (v in vehicles) {
            if (!v.alive) continue
            if (v !== active) {
                // Coast unmanned vehicles smoothly to stop and snap to terrain
                if (abs(v.speed) > 0.05f) {
                    v.speed *= exp(-dt * 3.5f)
                    moveStep(v, dt, map)
                } else {
                    v.speed = 0f
                }
                alignToGround(v, dt, map)
                continue
            }

            // Active driven vehicle physics
            val onRoad = map.nearRoad(v.x, v.z, 3.0f)
            val surfaceK = if (onRoad) 1.10f else 0.90f
            val boostK = if (boost && gas) 1.32f else 1.0f
            val topFwd = v.type.maxSpeed * surfaceK * boostK

            if (gas) {
                val acc = v.type.accel * (if (boost) 1.38f else 1f) * (if (v.speed < 0f) 2.2f else 1f)
                v.speed = min(topFwd, v.speed + acc * dt)
            } else if (brake) {
                if (v.speed > 0.8f) {
                    v.speed = max(0f, v.speed - 30f * dt)
                } else {
                    v.speed = max(-v.type.reverseMax, v.speed - 14f * dt)
                }
            } else {
                v.speed *= exp(-dt * 1.45f)
                if (abs(v.speed) < 0.08f) v.speed = 0f
            }

            // Steering proportional to forward motion
            val spAbs = abs(v.speed)
            if (spAbs > 0.35f && abs(steer) > 0.01f) {
                val turnFactor = min(1f, spAbs / 5.0f) * (if (v.speed >= 0f) 1f else -0.75f)
                v.yaw += steer * v.type.turnRate * turnFactor * dt
            }

            if (skidCd <= 0f && spAbs > 13f && (brake || abs(steer) > 0.65f)) {
                skidCd = 0.42f
                onSkid()
            }

            val hitWall = moveStep(v, dt, map)
            if (hitWall > 0.1f && spAbs > 10f && hitCd <= 0f) {
                hitCd = 0.35f
                onImpact(min(1f, spAbs / v.type.maxSpeed))
            }

            alignToGround(v, dt, map)

            // Check deep water stall
            if (map.waterDepth(v.x, v.z, v.y) > 0.95f) {
                v.speed = 0f
                onWaterStall()
                continue
            }

            // Bot roadkill check when moving fast
            if (abs(v.speed) >= 6.4f) {
                val hitR = v.type.radius + 0.58f
                val hitR2 = hitR * hitR
                for (b in bots) {
                    if (!b.alive || b.air != 3) continue
                    if (abs(b.y - v.y) > 2.1f) continue
                    val dx = b.x - v.x; val dz = b.z - v.z
                    if (dx * dx + dz * dz <= hitR2) {
                        onKillBot(b, v)
                    }
                }
            }
        }
    }

    private fun moveStep(v: Vehicle, dt: Float, map: MapData): Float {
        if (abs(v.speed) < 0.01f) return 0f
        val fx = sin(v.yaw); val fz = -cos(v.yaw)
        val nx = (v.x + fx * v.speed * dt).coerceIn(-MapData.FAR_LIMIT + 40f, MapData.FAR_LIMIT - 40f)
        val nz = (v.z + fz * v.speed * dt).coerceIn(-MapData.FAR_LIMIT + 40f, MapData.FAR_LIMIT - 40f)
        val deckY = map.footY(nx, nz, v.y + 1.4f)
        val onDeck = deckY > map.ground(nx, nz) + 0.18f
        if ((!onDeck && !map.walkAt(nx, nz)) || map.terrainBlocked(nx, nz, v.type.radius * 0.65f, v.y + 0.6f, true)) {
            v.speed *= -0.25f
            return 1f
        }
        tmpPos[0] = nx; tmpPos[1] = v.y; tmpPos[2] = nz
        map.resolveVehicle(tmpPos, v.type.radius * 0.72f)
        val pushed = hypot(tmpPos[0] - nx, tmpPos[2] - nz)
        v.x = tmpPos[0]; v.z = tmpPos[2]
        if (pushed > 0.08f) {
            v.speed *= 0.45f
        }
        return pushed
    }

    private fun alignToGround(v: Vehicle, dt: Float, map: MapData) {
        val gy = map.footY(v.x, v.z, v.y + 1.4f)
        if (v.y > gy + 0.14f) {
            v.vy -= 22f * dt
            v.y += v.vy * dt
            if (v.y <= gy) { v.y = gy; v.vy = 0f }
        } else {
            v.y += (gy - v.y) * min(1f, dt * 16f)
            v.vy = 0f
        }

        val fx = sin(v.yaw); val fz = -cos(v.yaw)
        val rx = cos(v.yaw); val rz = sin(v.yaw)
        val hl = v.type.halfLen; val hw = v.type.halfW
        val fY = map.footY(v.x + fx * hl, v.z + fz * hl, v.y + 1.4f)
        val bY = map.footY(v.x - fx * hl, v.z - fz * hl, v.y + 1.4f)
        val rY = map.footY(v.x + rx * hw, v.z + rz * hw, v.y + 1.4f)
        val lY = map.footY(v.x - rx * hw, v.z - rz * hw, v.y + 1.4f)

        val targetPitch = (-Math.toDegrees(atan2((fY - bY).toDouble(), (2f * hl).toDouble())).toFloat()).coerceIn(-25f, 25f)
        val targetRoll = (Math.toDegrees(atan2((lY - rY).toDouble(), (2f * hw).toDouble())).toFloat()).coerceIn(-22f, 22f)
        val k = min(1f, dt * 10f)
        v.pitchDeg += (targetPitch - v.pitchDeg) * k
        v.rollDeg += (targetRoll - v.rollDeg) * k
    }

    fun dismountSpot(v: Vehicle, map: MapData): FloatArray {
        val rx = cos(v.yaw); val rz = sin(v.yaw)
        val sideDist = v.type.halfW + 1.15f
        for (dir in floatArrayOf(-1f, 1f)) {
            val tx = v.x + rx * sideDist * dir
            val tz = v.z + rz * sideDist * dir
            val ty = map.footY(tx, tz, v.y + 1.0f)
            if (!map.boxBlocked(tx, tz, 0.35f, ty + 0.3f, ty + 1.6f) && !map.terrainBlocked(tx, tz, 0.35f, ty, true)) {
                return floatArrayOf(tx, ty, tz)
            }
        }
        val fx = sin(v.yaw); val fz = -cos(v.yaw)
        val bx = v.x - fx * (v.type.halfLen + 1.1f)
        val bz = v.z - fz * (v.type.halfLen + 1.1f)
        return floatArrayOf(bx, map.footY(bx, bz, v.y + 1.0f), bz)
    }

    fun draw(
        ex: Float,
        ez: Float,
        uMode: Int,
        uTex: Int,
        setModel: (FloatArray) -> Unit
    ) {
        val drawR2 = 220f * 220f
        for (v in vehicles) {
            if (!v.alive) continue
            val dx = v.x - ex; val dz = v.z - ez
            if (dx * dx + dz * dz > drawR2) continue
            val model = models[v.type] ?: continue

            Matrix.setIdentityM(mat, 0)
            Matrix.translateM(mat, 0, v.x, v.y, v.z)
            val yawDeg = Math.toDegrees(v.yaw.toDouble()).toFloat()
            if (v.type == Type.MOTO) {
                // moto.vmb already faces -Z -> Ry(-yawDeg), with local +X = right, so negate pitch/roll
                Matrix.rotateM(mat, 0, -yawDeg, 0f, 1f, 0f)
                if (abs(v.pitchDeg) > 0.2f) Matrix.rotateM(mat, 0, -v.pitchDeg, 1f, 0f, 0f)
                if (abs(v.rollDeg) > 0.2f) Matrix.rotateM(mat, 0, -v.rollDeg, 0f, 0f, 1f)
            } else {
                // car.vmb & jeep.vmb face +Z; yaw = 0 faces -Z -> Ry(180 - yawDeg)
                Matrix.rotateM(mat, 0, 180f - yawDeg, 0f, 1f, 0f)
                if (abs(v.pitchDeg) > 0.2f) Matrix.rotateM(mat, 0, v.pitchDeg, 1f, 0f, 0f)
                if (abs(v.rollDeg) > 0.2f) Matrix.rotateM(mat, 0, v.rollDeg, 0f, 0f, 1f)
            }
            setModel(mat)

            if (model.texId != 0) {
                GL.glActiveTexture(GL.GL_TEXTURE0)
                GL.glBindTexture(GL.GL_TEXTURE_2D, model.texId)
                GL.glUniform1i(uTex, 0)
            }
            for (sub in model.submeshes) {
                GL.glUniform1i(uMode, if (sub.textured) 0 else 1)
                GL.glBindVertexArray(sub.vao)
                GL.glDrawElements(GL.GL_TRIANGLES, sub.count, GL.GL_UNSIGNED_INT, 0)
            }
        }
        GL.glBindVertexArray(0)
    }
}
