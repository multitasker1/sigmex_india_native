package com.dustline.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.abs

/**
 * Top-down map & minimap picture of the 3D India battleground (`TerrainData.buildMinimapBitmap`
 * enhanced with KT3 rivers, highways, village paths, houses, and India landmarks).
 */
class MapImage(ctx0: Context, private val map: MapData) {
    private val ctx = ctx0.applicationContext
    val seaColor: Int = map.seaColor
    val half: Float = abs(map.x0)

    val low: Bitmap = renderMapBitmap(384)
    private var satBmp: Bitmap? = null
    private var midBmp: Bitmap? = null
    private var satStarted = false

    fun sat(): Bitmap {
        satBmp?.let { return it }
        val built = renderMapBitmap(1024)
        satBmp = built
        midBmp = Bitmap.createScaledBitmap(built, 512, 512, true)
        return built
    }

    fun pick(drawPx: Float): Bitmap {
        if (drawPx > 300f && !satStarted) {
            satStarted = true
            Thread { try { sat() } catch (_: Throwable) { } }.start()
        }
        val sb = satBmp
        val mb = midBmp
        return when {
            drawPx > 560f && sb != null -> sb
            drawPx > 300f && mb != null -> mb
            else -> low
        }
    }

    private fun toPx(v: Float, size: Int): Float =
        ((v + half) / (2f * half)) * size

    private fun renderMapBitmap(size: Int): Bitmap {
        val bmp = map.td.buildMinimapBitmap(size)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val scale = size / (2f * half)

        // Rivers
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = 0xFF1C78B4.toInt()
        for (rv in map.v3Parts.riverList) {
            if (rv.xs.size < 2) continue
            p.strokeWidth = maxOf(1.5f, rv.hw * 2f * scale)
            for (k in 0 until rv.xs.size - 1) {
                c.drawLine(
                    toPx(rv.xs[k], size), toPx(rv.zs[k], size),
                    toPx(rv.xs[k + 1], size), toPx(rv.zs[k + 1], size), p
                )
            }
        }

        // Asphalt roads & bridges
        for (rd in map.v3Parts.roadList) {
            if (rd.xs.size < 2) continue
            p.color = if (rd.isLifted) 0xFF424752.toInt() else 0xFF2D3138.toInt()
            p.strokeWidth = maxOf(1.8f, rd.hw * 2f * scale)
            for (k in 0 until rd.xs.size - 1) {
                c.drawLine(
                    toPx(rd.xs[k], size), toPx(rd.zs[k], size),
                    toPx(rd.xs[k + 1], size), toPx(rd.zs[k + 1], size), p
                )
            }
        }

        // 285 India houses as crisp warm terracotta squares
        p.style = Paint.Style.FILL
        p.color = 0xFFD98448.toInt()
        val hs = maxOf(1.4f, 4.2f * scale)
        for (h in map.v3Parts.houseInsts) {
            val px = toPx(h.x, size)
            val pz = toPx(h.z, size)
            c.drawRect(px - hs * 0.5f, pz - hs * 0.5f, px + hs * 0.5f, pz + hs * 0.5f, p)
        }

        // 12 Landmarks as subtle gold beacons (matching any road/river shift)
        p.color = 0xFFFFC947.toInt()
        val lr = maxOf(2.2f, size * 0.0045f)
        for (lm in IndiaGeography.LANDMARKS) {
            val xz = IndiaGeography.lonLatToXZ(lm.lon, lm.lat)
            val sh = map.v3Parts.landmarkShifts[lm.id]
            val lx = xz[0] + lm.dx + (sh?.get(0) ?: 0f)
            val lz = xz[1] + lm.dz + (sh?.get(1) ?: 0f)
            c.drawCircle(toPx(lx, size), toPx(lz, size), lr, p)
        }

        // Sacred Landmarks (Mahadev Ji, Ram Ji, Hanuman Ji) as radiant saffron-gold markers
        p.color = 0xFFFF9800.toInt()
        val sr = maxOf(2.8f, size * 0.0062f)
        for (sp in SacredLandmarks.SPECS) {
            c.drawCircle(toPx(sp.worldX, size), toPx(sp.worldZ, size), sr, p)
        }
        return bmp
    }
}
