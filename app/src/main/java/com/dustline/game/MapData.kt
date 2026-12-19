package com.dustline.game

import android.content.Context
import java.util.ArrayDeque
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Runtime world collision, elevation, spatial query, loot-spot, and India terrain wrapper
 * built directly from the KT3 realistic 3D India map (`Kt3IndiaWorld`).
 *
 * Supports:
 * - Oriented bounding boxes (`RotBox`) for all 285 rotated houses, 21k monument primitives, and 1,001 trees
 * - Open doorways & jump-through / vault-through room windows (thin window mullions excluded from wall blocks)
 * - Elevated road decks, curved bridges, monument plinths, and side-jump mounting onto raised roads
 */
class MapData(ctx: Context, onProgress: ((Float) -> Unit)? = null) {
    companion object {
        const val MAPK = 4f / 3f
        const val STRIDE = 11
        const val FAR_LIMIT = 2800f
        private const val COLLIDE_MIN = -1090f
        private const val COLLIDE_SPAN = 2180f
        private const val GRID_N = 128

        fun rayBox(
            ox: Float, oy: Float, oz: Float,
            dx: Float, dy: Float, dz: Float,
            x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float,
            reach: Float
        ): Float {
            var tn = -1e9f; var tf = reach
            fun axis(o: Float, d: Float, a: Float, b: Float): Boolean {
                if (abs(d) < 1e-8f) return o in a..b
                var t1 = (a - o) / d; var t2 = (b - o) / d
                if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
                if (t1 > tn) tn = t1; if (t2 < tf) tf = t2
                return tn <= tf
            }
            if (!axis(ox, dx, x0, x1) || !axis(oy, dy, y0, y1) || !axis(oz, dz, z0, z1)) return -1f
            return if (tn >= 0f) tn else if (tf >= 0f) 0f else -1f
        }
    }

    class RotBox(
        val cx: Float, val cz: Float,
        val hx: Float, val hz: Float,
        val minY: Float, val maxY: Float,
        val cosY: Float, val sinY: Float,
        val minX: Float, val maxX: Float,
        val minZ: Float, val maxZ: Float
    )

    class RoadSeg(
        val ax: Float, val az: Float,
        val bx: Float, val bz: Float,
        val ay: Float, val by: Float,
        val hw: Float,
        val isLifted: Boolean
    )

    class HouseMeta(
        val x: Float, val y: Float, val z: Float,
        val yaw: Float, val w: Float, val d: Float,
        val isLandmark: Boolean
    )

    class ExtraHouse(val x: Float, val z: Float)

    class EmbankQuad(
        val xt0: Float, val yt0: Float, val zt0: Float,
        val xb0: Float, val yb0: Float, val zb0: Float,
        val xt1: Float, val yt1: Float, val zt1: Float,
        val xb1: Float, val yb1: Float, val zb1: Float,
        val minX: Float, val maxX: Float,
        val minZ: Float, val maxZ: Float,
        val minY: Float, val maxY: Float
    )

    val v3Parts: V3SceneParts
    val td: TerrainData
    val n: Int = TerrainData.GRID
    val cell: Float = TerrainData.CELL
    val x0: Float = TerrainData.X0
    val seaColor: Int = 0xFF1166CC.toInt()
    val spawn: FloatArray

    val mainland = BooleanArray(n * n)
    val walkable = BooleanArray(n * n)

    val houseSpots = ArrayList<FloatArray>()
    private val houseMetas = ArrayList<HouseMeta>()
    val extraHouses = ArrayList<ExtraHouse>()

    @Suppress("UNCHECKED_CAST")
    private val bgrid: Array<ArrayList<RotBox>?> = arrayOfNulls(GRID_N * GRID_N)
    @Suppress("UNCHECKED_CAST")
    private val pgrid: Array<ArrayList<RotBox>?> = arrayOfNulls(GRID_N * GRID_N)
    @Suppress("UNCHECKED_CAST")
    private val rgrid: Array<ArrayList<RoadSeg>?> = arrayOfNulls(GRID_N * GRID_N)
    @Suppress("UNCHECKED_CAST")
    private val rivGrid: Array<ArrayList<RoadSeg>?> = arrayOfNulls(GRID_N * GRID_N)
    @Suppress("UNCHECKED_CAST")
    private val egrid: Array<ArrayList<EmbankQuad>?> = arrayOfNulls(GRID_N * GRID_N)
    @Suppress("UNCHECKED_CAST")
    private val pathGrid: Array<ArrayList<RoadSeg>?> = arrayOfNulls(GRID_N * GRID_N)

    val grassSystem: GrassSystem

    init {
        onProgress?.invoke(0.02f)
        v3Parts = Ktv3SceneBuilder.build(ctx, upgradedRealistic = true) { p ->
            onProgress?.invoke(0.02f + p * 0.56f)
        }
        td = v3Parts.terrainData
        onProgress?.invoke(0.60f)
        buildWalkableAndMainland()
        onProgress?.invoke(0.70f)
        buildRoadAndRiverGrids()
        buildWorldColliders()
        onProgress?.invoke(0.82f)
        buildHouseSpots()
        spawn = pickCentralSpawn()
        onProgress?.invoke(0.90f)
        grassSystem = GrassSystem(ctx).also { it.scatter(this) }
        onProgress?.invoke(1.0f)
    }

    private fun gridCell(v: Float): Int =
        (((v - COLLIDE_MIN) / COLLIDE_SPAN) * GRID_N).toInt().coerceIn(0, GRID_N - 1)

    private fun makeRotBox(cx: Float, cz: Float, hx: Float, hz: Float, minY: Float, maxY: Float, yaw: Float): RotBox {
        val c = cos(yaw); val s = sin(yaw)
        val ax = abs(c) * hx + abs(s) * hz
        val az = abs(s) * hx + abs(c) * hz
        return RotBox(cx, cz, hx, hz, minY, maxY, c, s, cx - ax, cx + ax, cz - az, cz + az)
    }

    private fun insertBox(grid: Array<ArrayList<RotBox>?>, b: RotBox) {
        val i0 = gridCell(b.minX); val i1 = gridCell(b.maxX)
        val k0 = gridCell(b.minZ); val k1 = gridCell(b.maxZ)
        for (k in k0..k1) for (i in i0..i1) {
            val idx = k * GRID_N + i
            var list = grid[idx]
            if (list == null) { list = ArrayList(4); grid[idx] = list }
            list.add(b)
        }
    }

    private fun insertSeg(grid: Array<ArrayList<RoadSeg>?>, seg: RoadSeg, pad: Float) {
        val i0 = gridCell(min(seg.ax, seg.bx) - seg.hw - pad)
        val i1 = gridCell(max(seg.ax, seg.bx) + seg.hw + pad)
        val k0 = gridCell(min(seg.az, seg.bz) - seg.hw - pad)
        val k1 = gridCell(max(seg.az, seg.bz) + seg.hw + pad)
        for (k in k0..k1) for (i in i0..i1) {
            val idx = k * GRID_N + i
            var list = grid[idx]
            if (list == null) { list = ArrayList(4); grid[idx] = list }
            list.add(seg)
        }
    }

    private fun insertEmbank(q: EmbankQuad) {
        val i0 = gridCell(q.minX - 1.5f); val i1 = gridCell(q.maxX + 1.5f)
        val k0 = gridCell(q.minZ - 1.5f); val k1 = gridCell(q.maxZ + 1.5f)
        for (k in k0..k1) for (i in i0..i1) {
            val idx = k * GRID_N + i
            var list = egrid[idx]
            if (list == null) { list = ArrayList(4); egrid[idx] = list }
            list.add(q)
        }
    }

    private fun buildWalkableAndMainland() {
        for (k in 0 until n) {
            val z = x0 + k * cell
            for (i in 0 until n) {
                val idx = k * n + i
                if (td.land[idx].toInt() == 0) continue
                val x = x0 + i * cell
                if (td.heightAt(x, z) >= -0.05f && td.walkAt(x, z)) {
                    walkable[idx] = true
                }
            }
        }
        // BFS from central India (nearest India walkable cell to (0, 0))
        var bestIdx = -1; var bestD2 = 1e18f
        for (k in 0 until n) for (i in 0 until n) {
            val idx = k * n + i
            if (!walkable[idx] || td.ind[idx].toInt() == 0) continue
            val x = x0 + i * cell; val z = x0 + k * cell
            val d2 = x * x + z * z
            if (d2 < bestD2) { bestD2 = d2; bestIdx = idx }
        }
        if (bestIdx >= 0) {
            val q = ArrayDeque<Int>()
            mainland[bestIdx] = true
            q.add(bestIdx)
            val di = intArrayOf(1, -1, 0, 0)
            val dk = intArrayOf(0, 0, 1, -1)
            while (q.isNotEmpty()) {
                val c = q.removeFirst()
                val ci = c % n; val ck = c / n
                for (d in 0 until 4) {
                    val ni = ci + di[d]; val nk = ck + dk[d]
                    if (ni !in 0 until n || nk !in 0 until n) continue
                    val nIdx = nk * n + ni
                    if (!mainland[nIdx] && walkable[nIdx] && td.ind[nIdx].toInt() == 1) {
                        mainland[nIdx] = true
                        q.addLast(nIdx)
                    }
                }
            }
        }
    }

    private fun buildRoadAndRiverGrids() {
        for (r in v3Parts.roadList) {
            for (k in 0 until r.xs.size - 1) {
                val seg = RoadSeg(
                    r.xs[k], r.zs[k], r.xs[k + 1], r.zs[k + 1],
                    r.ys[k], r.ys[k + 1], r.hw, r.isLifted
                )
                insertSeg(rgrid, seg, 3.2f)
            }
        }
        for (rv in v3Parts.riverList) {
            for (k in 0 until rv.xs.size - 1) {
                val seg = RoadSeg(
                    rv.xs[k], rv.zs[k], rv.xs[k + 1], rv.zs[k + 1],
                    rv.ys[k], rv.ys[k + 1], rv.hw, false
                )
                insertSeg(rivGrid, seg, 3.5f)
            }
        }
        for (pt in v3Parts.pathList) {
            val hw = max(0.85f, pt.width * 0.5f)
            for (k in 0 until pt.xs.size - 1) {
                val seg = RoadSeg(
                    pt.xs[k], pt.zs[k], pt.xs[k + 1], pt.zs[k + 1],
                    0f, 0f, hw, false
                )
                insertSeg(pathGrid, seg, 2.8f)
            }
        }
    }

    private fun buildWorldColliders() {
        // 1. 285 House instances -> rotated OBB walls + walkable interior floors/plinths
        for (h in v3Parts.houseInsts) {
            val tpl = v3Parts.houseTemplates.getOrNull(h.kind) ?: continue
            val c = cos(h.yaw); val s = sin(h.yaw)
            val sc = h.scale
            for (p in tpl) {
                // Skip thin window frames/mullions (mat == 8) so open room windows can be vaulted & shot through
                val minSide = min(p.hx, p.hz)
                if (p.mat == 8 && (minSide < 0.08f || p.hy < 0.06f)) continue

                val px = p.cx * sc; val py = p.cy * sc; val pz = p.cz * sc
                val phx = p.hx * sc; val phy = p.hy * sc; val phz = p.hz * sc
                val wx = h.x + px * c + pz * s
                val wz = h.z - px * s + pz * c
                val minY = h.y + py - phy
                val maxY = h.y + py + phy
                val box = makeRotBox(wx, wz, phx, phz, minY, maxY, h.yaw + p.yaw)

                // Low broad slabs (house plinth / entry step / floor mat) go to walkable plinth grid
                if (p.cy + p.hy <= 0.48f && p.hy <= 0.25f && minSide >= 0.35f) {
                    insertBox(pgrid, box)
                } else {
                    insertBox(bgrid, box)
                }
            }
        }

        // 2. Monument & bridge colliders from WP records
        for (p in v3Parts.wpColliders) {
            val minY = p.cy - p.hy
            val maxY = p.cy + p.hy
            if (p.mat < 0) {
                // Flat monument floor / plaza / stair tread -> walkable plinth
                insertBox(pgrid, makeRotBox(p.cx, p.cz, p.hx, p.hz, minY, maxY, p.yaw))
            } else {
                val box = makeRotBox(p.cx, p.cz, p.hx, p.hz, minY, maxY, p.yaw)
                val gy = ground(p.cx, p.cz)
                if (p.hy <= 0.45f && min(p.hx, p.hz) >= 0.45f && maxY - gy <= 2.2f) {
                    insertBox(pgrid, box)
                }
                if (maxY - gy > 0.35f || min(p.hx, p.hz) < 0.45f) {
                    insertBox(bgrid, box)
                }
            }
        }

        // 3. Tree trunks (road/river/monument trees already removed in Ktv3SceneBuilder)
        for (tb in v3Parts.trees) {
            var i = 0
            while (i + 4 < tb.inst.size) {
                val tx = tb.inst[i]; val ty = tb.inst[i + 1]; val tz = tb.inst[i + 2]
                if (nearRoad(tx, tz, 0.8f)) {
                    i += 5
                    continue
                }
                val r = if (tb.kind == 2) 0.26f else 0.36f
                insertBox(bgrid, makeRotBox(tx, tz, r, r, ty - 0.5f, ty + 4.8f, 0f))
                i += 5
            }
        }

        // 4. Roadside dirt embankment ramps & steep cliff faces (K records)
        for (e in v3Parts.embanks) {
            val p = e.pts
            for (j in 0 until e.n - 1) {
                val o0 = 6 * j; val o1 = o0 + 6
                val xt0 = p[o0]; val yt0 = p[o0 + 1]; val zt0 = p[o0 + 2]
                val xb0 = p[o0 + 3]; val yb0 = p[o0 + 4]; val zb0 = p[o0 + 5]
                val xt1 = p[o1]; val yt1 = p[o1 + 1]; val zt1 = p[o1 + 2]
                val xb1 = p[o1 + 3]; val yb1 = p[o1 + 4]; val zb1 = p[o1 + 5]
                if (yb0 > yt0 + 0.05f || yb1 > yt1 + 0.05f) continue

                val mx = 0.25f * (xt0 + xt1 + xb0 + xb1)
                val mz = 0.25f * (zt0 + zt1 + zb0 + zb1)
                if (nearRiver(mx, mz, 5.5f)) continue

                val minY = min(yb0, yb1)
                val maxY = max(yt0, yt1)
                var blocksLowerRoad = false
                val rlist = rgrid[gridCell(mz) * GRID_N + gridCell(mx)]
                if (rlist != null) {
                    for (ri in 0 until rlist.size) {
                        val s = rlist[ri]
                        val (d, ry) = segDistInfo(mx, mz, s)
                        if (d < s.hw + 1.6f && minY < ry + 2.5f && maxY > ry + 0.4f) {
                            blocksLowerRoad = true
                            break
                        }
                    }
                }
                if (blocksLowerRoad) continue

                val minX = min(min(xt0, xt1), min(xb0, xb1))
                val maxX = max(max(xt0, xt1), max(xb0, xb1))
                val minZ = min(min(zt0, zt1), min(zb0, zb1))
                val maxZ = max(max(zt0, zt1), max(zb0, zb1))
                insertEmbank(
                    EmbankQuad(
                        xt0, yt0, zt0, xb0, yb0, zb0,
                        xt1, yt1, zt1, xb1, yb1, zb1,
                        minX, maxX, minZ, maxZ, minY, maxY
                    )
                )
            }
        }

        // 5. Sacred Landmarks (Mahadev Ji in J&K, Ram Ji & Hanuman Ji in Kanyakumari ocean)
        for (sp in SacredLandmarks.SPECS) {
            val yBase = SacredLandmarks.worldPosY(sp, td)
            val pTop = yBase + (if (sp.inSea) 0.25f else 1.1f)
            val pr = sp.baseRadius * 1.12f
            val ph = if (sp.inSea) 6.5f else 7.5f
            insertBox(pgrid, makeRotBox(sp.worldX, sp.worldZ, pr, pr, pTop - ph, pTop, sp.yawRad))
            val bodyR = sp.baseRadius * 0.72f
            insertBox(bgrid, makeRotBox(sp.worldX, sp.worldZ, bodyR, bodyR, yBase, yBase + sp.targetHeight, sp.yawRad))
        }
    }

    private fun buildHouseSpots() {
        for (h in v3Parts.houseInsts) {
            val tpl = v3Parts.houseTemplates.getOrNull(h.kind)
            val sc = h.scale
            var w = 4.2f * sc; var d = 4.2f * sc
            if (tpl != null && tpl.isNotEmpty()) {
                val plinth = tpl[0]
                w = max(3.6f * sc, plinth.hx * 2f * sc)
                d = max(3.6f * sc, plinth.hz * 2f * sc)
            }
            houseSpots.add(floatArrayOf(h.x, h.z, w, d))
            houseMetas.add(HouseMeta(h.x, h.y, h.z, h.yaw, w, d, isLandmark = false))
        }
        // Add all 12 India Landmarks as loot hotspots (matching shifted off-road placement)
        for (lm in IndiaGeography.LANDMARKS) {
            val xz = IndiaGeography.lonLatToXZ(lm.lon, lm.lat)
            val sh = v3Parts.landmarkShifts[lm.id]
            val lx = xz[0] + lm.dx + (sh?.get(0) ?: 0f)
            val lz = xz[1] + lm.dz + (sh?.get(1) ?: 0f)
            val gy = ground(lx, lz)
            if (gy > 0f && waterDepth(lx, lz) < 0.2f) {
                houseSpots.add(floatArrayOf(lx, lz, 14f, 14f))
                houseMetas.add(HouseMeta(lx, gy, lz, 0f, 14f, 14f, isLandmark = true))
                extraHouses.add(ExtraHouse(lx, lz))
            }
        }
    }

    private fun pickCentralSpawn(): FloatArray {
        val candidates = arrayOf(0f to 0f, -25f to -65f, 35f to 20f, -230f to -320f)
        for ((cx, cz) in candidates) {
            val g = ground(cx, cz)
            if (g > 0.5f && waterDepth(cx, cz) <= 0f && !boxBlocked(cx, cz, 0.5f, g + 0.45f)) {
                return floatArrayOf(cx, footY(cx, cz, g + 0.5f), cz)
            }
        }
        val p = randomLand(Random(77), 0f, 0f, 5f, 240f)
        if (p != null) return p
        val g0 = ground(0f, 0f)
        return floatArrayOf(0f, footY(0f, 0f, g0 + 0.5f), 0f)
    }

    // =========================================================================
    // Terrain, Water & Elevation Queries
    // =========================================================================

    fun ground(x: Float, z: Float): Float = td.heightAt(x, z)

    fun walkAt(x: Float, z: Float): Boolean = td.walkAt(x, z)

    fun onMainland(x: Float, z: Float): Boolean {
        val i = ((x - x0) / cell).toInt(); val k = ((z - x0) / cell).toInt()
        if (i !in 0 until n || k !in 0 until n) return false
        return mainland[k * n + i]
    }

    private fun segDistInfo(x: Float, z: Float, s: RoadSeg): Pair<Float, Float> {
        val dx = s.bx - s.ax; val dz = s.bz - s.az
        val l2 = dx * dx + dz * dz
        val t = if (l2 < 1e-8f) 0f else (((x - s.ax) * dx + (z - s.az) * dz) / l2).coerceIn(0f, 1f)
        val qx = s.ax + t * dx; val qz = s.az + t * dz
        val d = hypot(x - qx, z - qz)
        val y = s.ay + (s.by - s.ay) * t
        return d to y
    }

    fun nearRoad(x: Float, z: Float, pad: Float): Boolean {
        val ci = gridCell(x); val ck = gridCell(z)
        val list = rgrid[ck * GRID_N + ci] ?: return false
        for (i in 0 until list.size) {
            val s = list[i]
            val (d, _) = segDistInfo(x, z, s)
            if (d <= s.hw + pad) return true
        }
        return false
    }

    fun nearRiver(x: Float, z: Float, pad: Float): Boolean {
        val ci = gridCell(x); val ck = gridCell(z)
        val list = rivGrid[ck * GRID_N + ci] ?: return false
        for (i in 0 until list.size) {
            val s = list[i]
            val (d, _) = segDistInfo(x, z, s)
            if (d <= s.hw + pad) return true
        }
        return false
    }

    fun nearPath(x: Float, z: Float, pad: Float): Boolean {
        val ci = gridCell(x); val ck = gridCell(z)
        val list = pathGrid[ck * GRID_N + ci] ?: return false
        for (i in 0 until list.size) {
            val s = list[i]
            val (d, _) = segDistInfo(x, z, s)
            if (d <= s.hw + pad) return true
        }
        return false
    }

    private fun isOnBridgeDeck(x: Float, z: Float, curY: Float, gh: Float): Boolean {
        val ci = gridCell(x); val ck = gridCell(z)
        val rlist = rgrid[ck * GRID_N + ci] ?: return false
        for (i in 0 until rlist.size) {
            val s = rlist[i]
            val (d, ry) = segDistInfo(x, z, s)
            if (d <= s.hw + 0.70f && ry > gh + 0.35f && (curY.isNaN() || curY >= ry - 0.80f)) {
                return true
            }
        }
        return false
    }

    fun waterLevelAt(x: Float, z: Float, curY: Float = Float.NaN): Float {
        val gh = td.heightAt(x, z)
        if (isOnBridgeDeck(x, z, curY, gh)) return -999f
        val ci = gridCell(x); val ck = gridCell(z)
        val list = rivGrid[ck * GRID_N + ci]
        if (list != null) {
            var bestRivY = -999f
            for (i in 0 until list.size) {
                val s = list[i]
                val (d, ry) = segDistInfo(x, z, s)
                if (d <= s.hw * 1.25f && ry > gh && ry > bestRivY) {
                    bestRivY = ry
                }
            }
            if (bestRivY > -500f) return max(bestRivY, 0f)
        }
        if (gh < -0.02f) return 0f
        return -999f
    }

    fun waterDepth(x: Float, z: Float, curY: Float = Float.NaN): Float {
        val gh = td.heightAt(x, z)
        if (isOnBridgeDeck(x, z, curY, gh)) return 0f
        val lvl = waterLevelAt(x, z, curY)
        if (lvl < -500f) return 0f
        return max(0f, lvl - gh)
    }

    fun swimSpeed(x: Float, z: Float, curY: Float = Float.NaN): Float {
        val d = waterDepth(x, z, curY)
        return when {
            d > 0.95f -> 0.55f
            d > 0.35f -> 0.80f
            else -> 1.0f
        }
    }

    fun swimFloor(x: Float, z: Float, clock: Float, curY: Float = Float.NaN): Float {
        val lvl = waterLevelAt(x, z, curY)
        if (lvl < -500f) return -999f
        return lvl - 1.25f + sin(clock * 2.5f) * 0.04f
    }

    fun footY(x: Float, z: Float, curY: Float): Float {
        var best = ground(x, z)
        val ci = gridCell(x); val ck = gridCell(z)

        // Elevated roads, embankments & bridge decks (walk smoothly on top; mount higher decks via jump)
        val rlist = rgrid[ck * GRID_N + ci]
        if (rlist != null) {
            for (i in 0 until rlist.size) {
                val s = rlist[i]
                val (d, ry) = segDistInfo(x, z, s)
                if (d <= s.hw + 0.44f && ry <= curY + 0.58f && ry > best) {
                    best = ry
                }
            }
        }

        // Roadside dirt embankment slopes (K records): walk cleanly along gentle slopes instead of clipping under
        val elist = egrid[ck * GRID_N + ci]
        if (elist != null) {
            for (i in 0 until elist.size) {
                val eq = elist[i]
                if (x < eq.minX - 0.5f || x > eq.maxX + 0.5f || z < eq.minZ - 0.5f || z > eq.maxZ + 0.5f) continue
                val tx = eq.xt1 - eq.xt0; val tz = eq.zt1 - eq.zt0
                val tl2 = tx * tx + tz * tz
                if (tl2 < 1e-6f) continue
                val u = ((x - eq.xt0) * tx + (z - eq.zt0) * tz) / tl2
                if (u < -0.05f || u > 1.05f) continue
                val uc = u.coerceIn(0f, 1f)
                val pxT = eq.xt0 + uc * tx; val pzT = eq.zt0 + uc * tz; val pyT = eq.yt0 + uc * (eq.yt1 - eq.yt0)
                val pxB = eq.xb0 + uc * (eq.xb1 - eq.xb0); val pzB = eq.zb0 + uc * (eq.zb1 - eq.zb0); val pyB = eq.yb0 + uc * (eq.yb1 - eq.yb0)
                val sx = pxB - pxT; val sz = pzB - pzT
                val sl2 = sx * sx + sz * sz
                if (sl2 < 1e-4f) continue
                val v = ((x - pxT) * sx + (z - pzT) * sz) / sl2
                if (v < -0.06f || v > 1.04f) continue
                val vc = v.coerceIn(0f, 1f)
                val slopeY = pyT + vc * (pyB - pyT)
                val dh = pyT - pyB
                val sl = sqrt(sl2)
                if ((dh <= 1.35f || dh / sl <= 1.25f || slopeY <= curY + 0.58f) && slopeY <= curY + 0.68f && slopeY > best) {
                    best = slopeY
                }
            }
        }

        // House plinths, interior floors, entry steps & monument platforms
        val plist = pgrid[ck * GRID_N + ci]
        if (plist != null) {
            for (i in 0 until plist.size) {
                val b = plist[i]
                if (x >= b.minX - 0.15f && x <= b.maxX + 0.15f && z >= b.minZ - 0.15f && z <= b.maxZ + 0.15f) {
                    if (insideRotBoxXZ(x, z, 0.18f, b) && b.maxY <= curY + 0.95f && b.maxY > best) {
                        best = b.maxY
                    }
                }
            }
        }
        return best
    }

    fun ceilAt(x: Float, z: Float, y0: Float, y1: Float): Float {
        var best = 1e9f
        val ci = gridCell(x); val ck = gridCell(z)

        val blist = bgrid[ck * GRID_N + ci]
        if (blist != null) {
            for (i in 0 until blist.size) {
                val b = blist[i]
                if (b.minY > y0 && b.minY <= y1 && b.minY < best && insideRotBoxXZ(x, z, 0.25f, b)) {
                    best = b.minY
                }
            }
        }

        val rlist = rgrid[ck * GRID_N + ci]
        if (rlist != null) {
            for (i in 0 until rlist.size) {
                val s = rlist[i]
                val (d, ry) = segDistInfo(x, z, s)
                val deckBot = ry - 0.55f
                if (d <= s.hw + 0.35f && deckBot > y0 && deckBot <= y1 && ry - ground(x, z) > 1.2f && deckBot < best) {
                    best = deckBot
                }
            }
        }
        return best
    }

    // =========================================================================
    // OBB Wall, Doorway, Window-Jump & Elevated-Road Collision
    // =========================================================================

    private fun insideRotBoxXZ(x: Float, z: Float, pad: Float, b: RotBox): Boolean {
        val dx = x - b.cx; val dz = z - b.cz
        val lx = dx * b.cosY - dz * b.sinY
        val lz = dx * b.sinY + dz * b.cosY
        return abs(lx) <= b.hx + pad && abs(lz) <= b.hz + pad
    }

    fun terrainBlocked(x: Float, z: Float, r: Float, y: Float = 0f, player: Boolean = false): Boolean {
        // Check world boundary & shallow-water rule for bots; allow standing on roads/bridges/plinths above terrain
        if (abs(x) > FAR_LIMIT || abs(z) > FAR_LIMIT) return true
        val curFoot = footY(x, z, y)
        if (curFoot > ground(x, z) + 0.2f) return false
        val i = ((x - x0) / cell).toInt(); val k = ((z - x0) / cell).toInt()
        if (i !in 1 until n - 1 || k !in 1 until n - 1) return !player
        if (!player && td.waterDepth(x, z) > 0.6f) return true
        return false
    }

    fun boxBlocked(x: Float, z: Float, r: Float, y: Float): Boolean =
        boxBlocked(x, z, r, y + 0.42f, y + 1.65f)

    fun boxBlocked(x: Float, z: Float, r: Float, y0: Float, y1: Float): Boolean {
        val ci0 = gridCell(x - r); val ci1 = gridCell(x + r)
        val ck0 = gridCell(z - r); val ck1 = gridCell(z + r)
        for (ck in ck0..ck1) for (ci in ci0..ci1) {
            val list = bgrid[ck * GRID_N + ci] ?: continue
            for (idx in 0 until list.size) {
                val b = list[idx]
                if (y1 <= b.minY || y0 >= b.maxY) continue
                if (x + r <= b.minX || x - r >= b.maxX || z + r <= b.minZ || z - r >= b.maxZ) continue
                val dx = x - b.cx; val dz = z - b.cz
                val lx = dx * b.cosY - dz * b.sinY
                val lz = dx * b.sinY + dz * b.cosY
                val cx = lx.coerceIn(-b.hx, b.hx)
                val cz = lz.coerceIn(-b.hz, b.hz)
                val ex = lx - cx; val ez = lz - cz
                if (ex * ex + ez * ez < r * r) return true
            }
        }
        return false
    }

    fun boxesAt(x: Float, z: Float): List<RotBox>? = bgrid[gridCell(z) * GRID_N + gridCell(x)]

    fun resolve(pos: FloatArray, r: Float) = resolve(pos, r, crouching = false, jumping = false)

    fun resolve(pos: FloatArray, r: Float, crouching: Boolean, jumping: Boolean) {
        val footYMin = pos[1] + (if (jumping) 0.10f else 0.42f)
        val headYMax = pos[1] + (if (jumping) 0.80f else if (crouching) 0.90f else 1.65f)
        val px0 = pos[0]; val pz0 = pos[2]
        val ci0 = gridCell(px0 - r - 0.5f); val ci1 = gridCell(px0 + r + 0.5f)
        val ck0 = gridCell(pz0 - r - 0.5f); val ck1 = gridCell(pz0 + r + 0.5f)

        val seen = HashSet<RotBox>(16)
        for (pass in 0 until 2) {
            seen.clear()
            for (ck in ck0..ck1) for (ci in ci0..ci1) {
                val list = bgrid[ck * GRID_N + ci] ?: continue
                for (idx in 0 until list.size) {
                    val b = list[idx]
                    if (!seen.add(b)) continue
                    if (headYMax <= b.minY || footYMin >= b.maxY) continue
                    val x = pos[0]; val z = pos[2]
                    if (x + r <= b.minX || x - r >= b.maxX || z + r <= b.minZ || z - r >= b.maxZ) continue

                    val dx = x - b.cx; val dz = z - b.cz
                    val lx = dx * b.cosY - dz * b.sinY
                    val lz = dx * b.sinY + dz * b.cosY

                    val cx = lx.coerceIn(-b.hx, b.hx)
                    val cz = lz.coerceIn(-b.hz, b.hz)
                    val ex = lx - cx; val ez = lz - cz
                    val d2 = ex * ex + ez * ez
                    if (d2 >= r * r) continue

                    var pushLx = 0f; var pushLz = 0f
                    if (d2 > 1e-8f) {
                        val d = sqrt(d2)
                        val pen = r - d
                        pushLx = ex / d * pen
                        pushLz = ez / d * pen
                    } else {
                        val px = b.hx - abs(lx); val pz = b.hz - abs(lz)
                        if (px < pz) {
                            pushLx = (if (lx >= 0f) 1f else -1f) * (px + r)
                        } else {
                            pushLz = (if (lz >= 0f) 1f else -1f) * (pz + r)
                        }
                    }
                    // Inverse rotate local push back to world XZ
                    pos[0] += pushLx * b.cosY + pushLz * b.sinY
                    pos[2] += -pushLx * b.sinY + pushLz * b.cosY
                }
            }
        }

        // Keep players out of hollow steep embankment walls; push out toward the toe edge (yb) so nobody enters dirt geometry
        val ci = gridCell(pos[0]); val ck = gridCell(pos[2])
        val elist = egrid[ck * GRID_N + ci]
        if (elist != null) {
            val maxSlopeWall = if (jumping) 1.50f else 0.50f
            for (i in 0 until elist.size) {
                val eq = elist[i]
                if (pos[0] < eq.minX - r - 0.4f || pos[0] > eq.maxX + r + 0.4f ||
                    pos[2] < eq.minZ - r - 0.4f || pos[2] > eq.maxZ + r + 0.4f) continue
                if (pos[1] >= eq.maxY - 0.14f) continue
                val tx = eq.xt1 - eq.xt0; val tz = eq.zt1 - eq.zt0
                val tl2 = tx * tx + tz * tz
                if (tl2 < 1e-6f) continue
                val u = ((pos[0] - eq.xt0) * tx + (pos[2] - eq.zt0) * tz) / tl2
                if (u < -0.05f || u > 1.05f) continue
                val uc = u.coerceIn(0f, 1f)
                val pxT = eq.xt0 + uc * tx; val pzT = eq.zt0 + uc * tz; val pyT = eq.yt0 + uc * (eq.yt1 - eq.yt0)
                val pxB = eq.xb0 + uc * (eq.xb1 - eq.xb0); val pzB = eq.zb0 + uc * (eq.zb1 - eq.zb0); val pyB = eq.yb0 + uc * (eq.yb1 - eq.yb0)
                val sx = pxB - pxT; val sz = pzB - pzT
                val sl2 = sx * sx + sz * sz
                if (sl2 < 1e-4f) continue
                val sl = sqrt(sl2)
                val v = ((pos[0] - pxT) * sx + (pos[2] - pzT) * sz) / sl2
                if (v < -r / sl || v > 1f + r / sl) continue
                val vc = v.coerceIn(0f, 1f)
                val slopeY = pyT + vc * (pyB - pyT)
                val dh = pyT - pyB
                val isSteep = dh > 1.35f && (dh / sl) > 1.15f
                if ((isSteep || slopeY > pos[1] + maxSlopeWall) && slopeY > pos[1] + 0.46f && pos[1] < pyT - 0.16f) {
                    val vOut = 1f + (r + 0.12f) / sl
                    pos[0] = pxT + sx * vOut
                    pos[2] = pzT + sz * vOut
                }
            }
        }

        // Prevent walking into raised road embankment dirt from the side; jump/canVaultWindowOrLedge mounts onto deck
        val rlist = rgrid[ck * GRID_N + ci]
        if (rlist != null) {
            for (i in 0 until rlist.size) {
                val s = rlist[i]
                val dx = s.bx - s.ax; val dz = s.bz - s.az
                val l2 = dx * dx + dz * dz
                val t = if (l2 < 1e-8f) 0f else (((pos[0] - s.ax) * dx + (pos[2] - s.az) * dz) / l2).coerceIn(0f, 1f)
                val qx = s.ax + t * dx; val qz = s.az + t * dz
                val ry = s.ay + (s.by - s.ay) * t
                val rx = pos[0] - qx; val rz = pos[2] - qz
                val d = hypot(rx, rz)
                val edge = s.hw + r + 0.12f
                val maxWall = if (jumping) 1.55f else 0.48f
                if (d < edge && ry > pos[1] + maxWall && ry <= pos[1] + 2.85f) {
                    if (d > 1e-4f) {
                        val inv = edge / d
                        pos[0] = qx + rx * inv
                        pos[2] = qz + rz * inv
                    }
                }
            }
        }
    }

    /**
     * Vehicle collision resolution: stops vehicles against houses, pillars, rocks, and high viaduct drop walls,
     * while allowing smooth driving up embankment ramps and over curbs/bridge decks.
     */
    fun resolveVehicle(pos: FloatArray, r: Float) {
        val footYMin = pos[1] + 0.48f
        val headYMax = pos[1] + 2.05f
        val px0 = pos[0]; val pz0 = pos[2]
        val ci0 = gridCell(px0 - r - 0.5f); val ci1 = gridCell(px0 + r + 0.5f)
        val ck0 = gridCell(pz0 - r - 0.5f); val ck1 = gridCell(pz0 + r + 0.5f)

        val seen = HashSet<RotBox>(16)
        for (pass in 0 until 2) {
            seen.clear()
            for (ck in ck0..ck1) for (ci in ci0..ci1) {
                val list = bgrid[ck * GRID_N + ci] ?: continue
                for (idx in 0 until list.size) {
                    val b = list[idx]
                    if (!seen.add(b)) continue
                    if (headYMax <= b.minY || footYMin >= b.maxY) continue
                    val x = pos[0]; val z = pos[2]
                    if (x + r <= b.minX || x - r >= b.maxX || z + r <= b.minZ || z - r >= b.maxZ) continue

                    val dx = x - b.cx; val dz = z - b.cz
                    val lx = dx * b.cosY - dz * b.sinY
                    val lz = dx * b.sinY + dz * b.cosY
                    val cx = lx.coerceIn(-b.hx, b.hx)
                    val cz = lz.coerceIn(-b.hz, b.hz)
                    val ex = lx - cx; val ez = lz - cz
                    val d2 = ex * ex + ez * ez
                    if (d2 >= r * r) continue

                    var pushLx = 0f; var pushLz = 0f
                    if (d2 > 1e-8f) {
                        val d = sqrt(d2)
                        val pen = r - d
                        pushLx = ex / d * pen
                        pushLz = ez / d * pen
                    } else {
                        val px = b.hx - abs(lx); val pz = b.hz - abs(lz)
                        if (px < pz) pushLx = (if (lx >= 0f) 1f else -1f) * (px + r)
                        else pushLz = (if (lz >= 0f) 1f else -1f) * (pz + r)
                    }
                    pos[0] += pushLx * b.cosY + pushLz * b.sinY
                    pos[2] += -pushLx * b.sinY + pushLz * b.cosY
                }
            }
        }

        val ci = gridCell(pos[0]); val ck = gridCell(pos[2])
        val elist = egrid[ck * GRID_N + ci]
        if (elist != null) {
            for (i in 0 until elist.size) {
                val eq = elist[i]
                if (pos[0] < eq.minX - r || pos[0] > eq.maxX + r || pos[2] < eq.minZ - r || pos[2] > eq.maxZ + r) continue
                if (pos[1] >= eq.maxY - 0.18f) continue
                val tx = eq.xt1 - eq.xt0; val tz = eq.zt1 - eq.zt0
                val tl2 = tx * tx + tz * tz
                if (tl2 < 1e-6f) continue
                val u = ((pos[0] - eq.xt0) * tx + (pos[2] - eq.zt0) * tz) / tl2
                if (u < -0.04f || u > 1.04f) continue
                val uc = u.coerceIn(0f, 1f)
                val pxT = eq.xt0 + uc * tx; val pzT = eq.zt0 + uc * tz; val pyT = eq.yt0 + uc * (eq.yt1 - eq.yt0)
                val pxB = eq.xb0 + uc * (eq.xb1 - eq.xb0); val pzB = eq.zb0 + uc * (eq.zb1 - eq.zb0); val pyB = eq.yb0 + uc * (eq.yb1 - eq.yb0)
                val sx = pxB - pxT; val sz = pzB - pzT
                val sl2 = sx * sx + sz * sz
                if (sl2 < 1e-4f) continue
                val sl = sqrt(sl2)
                val v = ((pos[0] - pxT) * sx + (pos[2] - pzT) * sz) / sl2
                if (v < -r / sl || v > 1f + r / sl) continue
                val dh = pyT - pyB
                val slopeY = pyT + v.coerceIn(0f, 1f) * (pyB - pyT)
                if (dh > 1.35f && dh / sl > 1.15f && slopeY > pos[1] + 0.65f && pos[1] < pyT - 0.18f) {
                    val vOut = 1f + (r + 0.10f) / sl
                    pos[0] = pxT + sx * vOut
                    pos[2] = pzT + sz * vOut
                }
            }
        }

        val rlist = rgrid[ck * GRID_N + ci]
        if (rlist != null) {
            for (i in 0 until rlist.size) {
                val s = rlist[i]
                val (d, ry) = segDistInfo(pos[0], pos[2], s)
                val edge = s.hw + r + 0.10f
                if (d < edge && ry > pos[1] + 1.35f && ry <= pos[1] + 3.2f) {
                    val dx = s.bx - s.ax; val dz = s.bz - s.az
                    val l2 = dx * dx + dz * dz
                    val t = if (l2 < 1e-8f) 0f else (((pos[0] - s.ax) * dx + (pos[2] - s.az) * dz) / l2).coerceIn(0f, 1f)
                    val qx = s.ax + t * dx; val qz = s.az + t * dz
                    val rx = pos[0] - qx; val rz = pos[2] - qz
                    val rd = hypot(rx, rz)
                    if (rd > 1e-4f) {
                        val inv = edge / rd
                        pos[0] = qx + rx * inv
                        pos[2] = qz + rz * inv
                    }
                }
            }
        }
    }

    /**
     * Checks if there is an open room window sill or raised road embankment side ahead while jumping,
     * returning the vault/mount target height if reachable, or -999f otherwise.
     */
    fun canVaultWindowOrLedge(nx: Float, nz: Float, r: Float, curY: Float): Float {
        // 1. Check roadside K embankment top/slope within jump reach (+1.55 m)
        val ci = gridCell(nx); val ck = gridCell(nz)
        val elist = egrid[ck * GRID_N + ci]
        if (elist != null) {
            for (i in 0 until elist.size) {
                val eq = elist[i]
                if (nx < eq.minX - r - 0.5f || nx > eq.maxX + r + 0.5f ||
                    nz < eq.minZ - r - 0.5f || nz > eq.maxZ + r + 0.5f) continue
                val tx = eq.xt1 - eq.xt0; val tz = eq.zt1 - eq.zt0
                val tl2 = tx * tx + tz * tz
                if (tl2 < 1e-6f) continue
                val u = ((nx - eq.xt0) * tx + (nz - eq.zt0) * tz) / tl2
                if (u < -0.05f || u > 1.05f) continue
                val uc = u.coerceIn(0f, 1f)
                val pxT = eq.xt0 + uc * tx; val pzT = eq.zt0 + uc * tz; val pyT = eq.yt0 + uc * (eq.yt1 - eq.yt0)
                val pxB = eq.xb0 + uc * (eq.xb1 - eq.xb0); val pzB = eq.zb0 + uc * (eq.zb1 - eq.zb0); val pyB = eq.yb0 + uc * (eq.yb1 - eq.yb0)
                val sx = pxB - pxT; val sz = pzB - pzT
                val sl2 = sx * sx + sz * sz
                if (sl2 < 1e-4f) continue
                val v = ((nx - pxT) * sx + (nz - pzT) * sz) / sl2
                if (v in -0.08f..1.12f) {
                    val vc = v.coerceIn(0f, 1f)
                    val slopeY = pyT + vc * (pyB - pyT)
                    if (slopeY > curY + 0.14f && slopeY <= curY + 1.55f) return slopeY + 0.04f
                    if (pyT > curY + 0.14f && pyT <= curY + 1.55f) return pyT + 0.04f
                }
            }
        }
        // 2. Check elevated road edge within jump reach (+1.55 m)
        val rlist = rgrid[ck * GRID_N + ci]
        if (rlist != null) {
            for (i in 0 until rlist.size) {
                val s = rlist[i]
                val (d, ry) = segDistInfo(nx, nz, s)
                if (d <= s.hw + r + 0.60f && ry > curY + 0.18f && ry <= curY + 1.55f) {
                    return ry + 0.02f
                }
            }
        }
        // 2. Scan nearby wall/sill boxes for an open room window gap directly above the sill
        val ci0 = gridCell(nx - r - 0.3f); val ci1 = gridCell(nx + r + 0.3f)
        val ck0 = gridCell(nz - r - 0.3f); val ck1 = gridCell(nz + r + 0.3f)
        val vr = r + 0.18f
        val vr2 = vr * vr
        for (gk in ck0..ck1) for (gi in ci0..ci1) {
            val blist = bgrid[gk * GRID_N + gi] ?: continue
            for (i in 0 until blist.size) {
                val b = blist[i]
                if (b.maxY < curY + 0.12f || b.maxY > curY + 1.35f) continue
                if (nx + vr <= b.minX || nx - vr >= b.maxX || nz + vr <= b.minZ || nz - vr >= b.maxZ) continue
                val dx = nx - b.cx; val dz = nz - b.cz
                val lx = dx * b.cosY - dz * b.sinY
                val lz = dx * b.sinY + dz * b.cosY
                val cx = lx.coerceIn(-b.hx, b.hx); val cz = lz.coerceIn(-b.hz, b.hz)
                val ex = lx - cx; val ez = lz - cz
                if (ex * ex + ez * ez <= vr2 && !boxBlocked(nx, nz, r, b.maxY + 0.04f, b.maxY + 0.76f)) {
                    return b.maxY + 0.05f
                }
            }
        }
        return -999f
    }

    // =========================================================================
    // Raycasts & Random / Loot Placement Helpers
    // =========================================================================

    fun rayWorld(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float, maxDist: Float): Float {
        var best = maxDist

        // 1. Terrain heightmap coarse-to-fine march
        var t = 0.5f
        val step = 1.6f
        var prevT = 0f
        var prevAbove = oy - ground(ox, oz)
        while (t <= maxDist) {
            val px = ox + dx * t; val py = oy + dy * t; val pz = oz + dz * t
            val gh = ground(px, pz)
            val above = py - gh
            if (above <= 0f) {
                if (prevAbove > 0f) {
                    var lo = prevT; var hi = t
                    for (it in 0 until 6) {
                        val m = 0.5f * (lo + hi)
                        if (oy + dy * m <= ground(ox + dx * m, oz + dz * m)) hi = m else lo = m
                    }
                    best = min(best, hi)
                } else {
                    best = min(best, t)
                }
                break
            }
            prevT = t; prevAbove = above
            t += if (above > 18f) step * 2.5f else step
        }

        // 2. Traverse spatial hash cells along ray against solid OBBs
        val hitDist = min(best, maxDist)
        val steps = max(1, ceil((hitDist / 12f).toDouble()).toInt())
        val seen = HashSet<RotBox>(32)
        for (s in 0..steps) {
            val frac = s.toFloat() / steps
            val rx = ox + dx * (hitDist * frac)
            val rz = oz + dz * (hitDist * frac)
            val ci0 = max(0, gridCell(rx) - 1); val ci1 = min(GRID_N - 1, gridCell(rx) + 1)
            val ck0 = max(0, gridCell(rz) - 1); val ck1 = min(GRID_N - 1, gridCell(rz) + 1)
            for (ck in ck0..ck1) for (ci in ci0..ci1) {
                val list = bgrid[ck * GRID_N + ci] ?: continue
                for (i in 0 until list.size) {
                    val b = list[i]
                    if (!seen.add(b)) continue
                    val lox = ox - b.cx; val loz = oz - b.cz
                    val rox = lox * b.cosY - loz * b.sinY
                    val roz = lox * b.sinY + loz * b.cosY
                    val rdx = dx * b.cosY - dz * b.sinY
                    val rdz = dx * b.sinY + dz * b.cosY
                    val th = rayBox(rox, oy, roz, rdx, dy, rdz, -b.hx, b.hx, b.minY, b.maxY, -b.hz, b.hz, best)
                    if (th > 0f && th < best) best = th
                }
            }
        }
        return if (best < maxDist) best else -1f
    }

    fun randomLand(rnd: Random, cx: Float, cz: Float, minR: Float, maxR: Float): FloatArray? {
        for (tries in 0 until 80) {
            val a = rnd.nextFloat() * (2f * PI.toFloat())
            val d = minR + rnd.nextFloat() * max(1f, maxR - minR)
            val x = (cx + sin(a) * d).coerceIn(-TerrainData.HALF_EXTENT + 30f, TerrainData.HALF_EXTENT - 30f)
            val z = (cz + cos(a) * d).coerceIn(-TerrainData.HALF_EXTENT + 30f, TerrainData.HALF_EXTENT - 30f)
            if (!onMainland(x, z) || !walkAt(x, z)) continue
            if (waterDepth(x, z) > 0.1f) continue
            val y = footY(x, z, ground(x, z) + 0.5f)
            if (y < 0.2f || boxBlocked(x, z, 0.5f, y + 0.45f)) continue
            return floatArrayOf(x, y, z)
        }
        return null
    }

    fun houseSpotTry(rnd: Random): FloatArray? {
        if (houseMetas.isEmpty()) return null
        return houseSpotAt(rnd, rnd.nextInt(houseMetas.size))
    }

    fun houseSpotAt(rnd: Random, i: Int): FloatArray? {
        val m = houseMetas.getOrNull(i) ?: return null
        if (m.isLandmark) {
            for (t in 0 until 20) {
                val ox = (rnd.nextFloat() - 0.5f) * m.w
                val oz = (rnd.nextFloat() - 0.5f) * m.d
                val wx = m.x + ox; val wz = m.z + oz
                if (waterDepth(wx, wz) > 0.1f) continue
                val wy = footY(wx, wz, m.y + 0.8f)
                if (!boxBlocked(wx, wz, 0.35f, wy + 0.4f, wy + 1.5f)) {
                    return floatArrayOf(wx, wy + 0.04f, wz)
                }
            }
            return floatArrayOf(m.x, footY(m.x, m.z, m.y + 0.8f) + 0.04f, m.z)
        }

        // Inside room floor or front porch of the 285 houses
        val c = cos(m.yaw); val s = sin(m.yaw)
        val innerW = max(1.0f, m.w * 0.34f)
        val innerD = max(1.0f, m.d * 0.34f)
        for (t in 0 until 16) {
            val lx = (rnd.nextFloat() - 0.5f) * 2f * innerW
            val lz = if (t < 11) (rnd.nextFloat() - 0.5f) * 2f * innerD else m.d * 0.58f
            val wx = m.x + lx * c + lz * s
            val wz = m.z - lx * s + lz * c
            val baseY = if (t < 11) footY(wx, wz, m.y + 1.2f) else footY(wx, wz, m.y + 0.8f)
            if (!boxBlocked(wx, wz, 0.32f, baseY + 0.25f, baseY + 1.4f)) {
                return floatArrayOf(wx, baseY + 0.03f, wz)
            }
        }
        // Fallback right outside doorway
        val wx = m.x + (m.d * 0.65f) * s
        val wz = m.z + (m.d * 0.65f) * c
        return floatArrayOf(wx, footY(wx, wz, m.y + 0.8f) + 0.03f, wz)
    }
}
