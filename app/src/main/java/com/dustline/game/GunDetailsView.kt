package com.dustline.game

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Gun Details / Arsenal screen (opened from GUN DETAILS below VAULT in the lobby).
 * Features class filters, list of all 13 weapons from Weapons.ALL, an interactive rotatable
 * 3D mesh blueprint preview loaded from assets/models/guns/<id>.gun, and complete combat stats.
 */
class GunDetailsView(ctx: Context) : View(ctx) {
    var onClose: (() -> Unit)? = null
    var onSound: ((String) -> Unit)? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val closeR = RectF()
    private val filterNames = arrayOf("ALL", "SMG", "SHOTGUN", "DMR", "SNIPER", "AMR")
    private val filterR = Array(filterNames.size) { RectF() }
    private var selectedFilter = 0
    private var selectedGun: Gun = Weapons.ALL[0]

    private var listScroll = 0f
    private var maxListScroll = 0f
    private val gunRects = ArrayList<Pair<RectF, Gun>>()
    private val previewR = RectF()
    private val listR = RectF()

    private val modelCache = HashMap<String, GunModel?>()
    private var yaw = 0.55f
    private var lastX = 0f; private var lastY = 0f; private var downX = 0f; private var downY = 0f
    private var dragMode = 0 // 1 = scroll gun list, 2 = rotate 3D gun preview
    private var moved = false
    private var autoSpin = true
    private var t0 = System.nanoTime()

    fun open() {
        selectedFilter = 0
        selectedGun = Weapons.ALL[0]
        listScroll = 0f
        yaw = 0.55f
        autoSpin = true
        t0 = System.nanoTime()
        visibility = VISIBLE
        bringToFront()
        invalidate()
    }

    private fun filteredGuns(): List<Gun> {
        val f = filterNames[selectedFilter].lowercase()
        return if (f == "all") Weapons.ALL else Weapons.ALL.filter { it.cls.equals(f, ignoreCase = true) }
    }

    private fun modelFor(id: String): GunModel? =
        modelCache.getOrPut(id) { try { GunModel(context, id) } catch (_: Throwable) { null } }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        if (w <= 0f || h <= 0f) return

        // Deep tactical backdrop
        c.drawColor(0xF606101B.toInt())
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(w * 0.78f, h * 0.24f, w * 0.62f, 0x360284C7, 0x000284C7, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.25f, h * 0.88f, w * 0.55f, 0x3010B981, 0x0010B981, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = LinearGradient(0f, 0f, w, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, 3.5f * d, p)
        p.shader = null

        val topH = (h * 0.13f).coerceIn(48f * d, 62f * d)
        p.color = 0xCC091524.toInt(); c.drawRect(0f, 0f, w, topH, p)
        p.color = 0x3338BDF8; c.drawRect(0f, topH - 1.5f * d, w, topH, p)

        val hdrPlaque = RectF(10f * d, 4f * d, minOf(w - 70f * d, 360f * d), topH - 4f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HEADER, hdrPlaque)
        WoodUi.drawText3dFit(
            c, "ARMORY PRO & SPECS", hdrPlaque.centerX(), hdrPlaque.centerY() + 3f * d,
            18f * d, hdrPlaque.width() * 0.84f, mainCol = 0xFFFFF3C4.toInt(), spacing = 0.08f
        )
        WoodUi.drawText3d(
            c, "${Weapons.ALL.size} FIREARMS  ·  DRAG 3D PREVIEW", hdrPlaque.right + 12f * d, topH * 0.62f,
            10.5f * d, mainCol = Ui.GREEN_LIGHT, align = Paint.Align.LEFT, spacing = 0.05f
        )

        val cs = 40f * d
        closeR.set(w - 16f * d - cs, (topH - cs) / 2f, w - 16f * d, (topH + cs) / 2f)
        WoodUi.drawPlaque(c, context, WoodUi.Style.SQUARE, closeR)
        WoodUi.drawText3d(c, "X", closeR.centerX(), closeR.centerY() + 6f * d, 17f * d, mainCol = Color.WHITE)

        // Filter Chips Bar
        val pad = 16f * d
        val chipT = topH + 10f * d
        val chipH = 30f * d
        var cx = pad
        for (i in filterNames.indices) {
            val cw = (WoodUi.measure(filterNames[i], 10.5f * d) + 26f * d).coerceAtLeast(56f * d)
            filterR[i].set(cx, chipT, cx + cw, chipT + chipH)
            val on = i == selectedFilter
            WoodUi.drawPlaque(c, context, if (on) WoodUi.Style.BTN else WoodUi.Style.PLANK_DARK, filterR[i])
            WoodUi.drawText3d(
                c, filterNames[i], filterR[i].centerX(), filterR[i].centerY() + 3.5f * d,
                10.5f * d, mainCol = if (on) 0xFFFFF3C4.toInt() else 0xFFCBD5E1.toInt()
            )
            cx += cw + 7f * d
        }

        // Left Weapon List
        val bodyT = chipT + chipH + 10f * d
        val bodyB = h - 12f * d
        val leftW = (w * 0.30f).coerceIn(185f * d, 260f * d)
        listR.set(pad, bodyT, pad + leftW, bodyB)

        gunRects.clear()
        val list = filteredGuns()
        val itemH = 56f * d; val gap = 7f * d
        c.save(); c.clipRect(listR)
        var y = listR.top - listScroll
        for (g in list) {
            val ir = RectF(listR.left, y, listR.right - 4f * d, y + itemH)
            if (ir.bottom >= listR.top && ir.top <= listR.bottom) {
                val sel = g.id == selectedGun.id
                WoodUi.drawPlaque(c, context, if (sel) WoodUi.Style.PLANK_LIGHT else WoodUi.Style.PLANK_DARK, ir)
                p.style = Paint.Style.FILL
                p.color = if (sel) Ui.GREEN_LIGHT else Ui.BLUE
                c.drawRoundRect(ir.left + 6f * d, ir.top + 9f * d, ir.left + 9.5f * d, ir.bottom - 9f * d, 2f * d, 2f * d, p)

                WoodUi.drawText3dFit(
                    c, g.name, ir.left + 17f * d, ir.top + 23f * d, 13.5f * d, ir.width() - 84f * d,
                    mainCol = if (sel) 0xFFFFF3C4.toInt() else Color.WHITE, align = Paint.Align.LEFT
                )
                WoodUi.drawText3d(
                    c, "${g.cls.uppercase()}  ·  MAG ${g.mag}", ir.left + 17f * d, ir.top + 42f * d, 10f * d,
                    mainCol = Ui.BLUE_LIGHT, align = Paint.Align.LEFT, tech = false
                )

                val dmgTxt = if (g.pellets > 1) "${g.damage}×${g.pellets}" else "${g.damage}"
                WoodUi.drawText3d(c, "DMG $dmgTxt", ir.right - 12f * d, ir.centerY() + 4f * d, 12f * d, mainCol = Ui.GREEN_LIGHT, align = Paint.Align.RIGHT)
            }
            gunRects.add(Pair(ir, g))
            y += itemH + gap
        }
        c.restore()
        maxListScroll = (list.size * (itemH + gap) - listR.height()).coerceAtLeast(0f)
        listScroll = listScroll.coerceIn(0f, maxListScroll)

        // Right Detail Card
        val detailL = listR.right + 14f * d
        val detailR = w - pad
        val detailRect = RectF(detailL, bodyT, detailR, bodyB)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PANEL_DARK, detailRect)

        val g = selectedGun
        val innerPad = 16f * d
        val prevW = (detailRect.width() * 0.48f).coerceAtLeast(180f * d)
        previewR.set(detailRect.left + innerPad, detailRect.top + 52f * d, detailRect.left + innerPad + prevW, detailRect.bottom - 14f * d)

        // Gun Header across top of right card
        WoodUi.drawText3dFit(c, g.name, detailRect.left + innerPad, detailRect.top + 32f * d, 21f * d, detailRect.width() * 0.45f, mainCol = 0xFFFFF3C4.toInt(), align = Paint.Align.LEFT)
        val slotStr = when (g.slot) { 0 -> "PRIMARY"; 1 -> "SMG / COMPACT"; else -> "PRECISION / LONG" }
        val fireStr = if (g.semi) "SEMI-AUTO" else "FULL-AUTO"
        WoodUi.drawText3dFit(
            c, "${g.cls.uppercase()}  ·  $fireStr  ·  $slotStr",
            detailRect.right - innerPad, detailRect.top + 30f * d, 11f * d, detailRect.width() * 0.48f,
            mainCol = Ui.GREEN_LIGHT, align = Paint.Align.RIGHT, tech = false
        )
        p.color = 0x22FFFFFF; c.drawRect(detailRect.left + innerPad, detailRect.top + 42f * d, detailRect.right - innerPad, detailRect.top + 43f * d, p)

        // Draw 3D Blueprint Model inside previewR
        drawGunPreview(c, previewR, g, d)

        // Stat bars on the right half of detail card
        val statL = previewR.right + 14f * d
        val statR = detailRect.right - innerPad
        val statW = (statR - statL).coerceAtLeast(80f * d)
        val rpm = (60f / g.delay).toInt()
        val headDmg = g.head ?: (g.damage * 2)
        val effDmg = g.damage * g.pellets
        val accScore = (1f - (g.spread / 0.055f)).coerceIn(0.12f, 1f)
        val recScore = (1f - (g.recoil / 0.065f)).coerceIn(0.12f, 1f)

        val stats = listOf(
            Triple("DAMAGE", if (g.pellets > 1) "${g.damage}×${g.pellets} ($effDmg)" else "${g.damage}", (effDmg / 210f).coerceIn(0.08f, 1f)),
            Triple("HEADSHOT", "$headDmg", (headDmg / 850f).coerceIn(0.08f, 1f)),
            Triple("FIRE RATE", "$rpm RPM", (rpm / 1200f).coerceIn(0.08f, 1f)),
            Triple("EFF RANGE", "${g.eff.toInt()} m", (g.eff / 650f).coerceIn(0.05f, 1f)),
            Triple("MAGAZINE", "${g.mag} RDS", (g.mag / 64f).coerceIn(0.08f, 1f)),
            Triple("RELOAD TIME", "${g.reload} s", (1f - g.reload / 4.2f).coerceIn(0.12f, 1f)),
            Triple("ACCURACY", "${(accScore * 100).toInt()}%", accScore),
            Triple("STABILITY", "${(recScore * 100).toInt()}%", recScore)
        )
        val availH = previewR.height()
        val rowStep = availH / stats.size
        var sy = previewR.top + rowStep * 0.42f
        for (st in stats) {
            WoodUi.drawText3d(c, st.first, statL, sy, 10.5f * d, mainCol = 0xFFE2E8F0.toInt(), align = Paint.Align.LEFT)
            WoodUi.drawText3d(c, st.second, statL + statW, sy, 10.5f * d, mainCol = Ui.BLUE_LIGHT, align = Paint.Align.RIGHT)

            val barT = sy + 5f * d; val barB = sy + 11f * d
            p.color = 0x26FFFFFF; c.drawRoundRect(statL, barT, statL + statW, barB, 3f * d, 3f * d, p)
            p.shader = LinearGradient(statL, 0f, statL + statW, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
            c.drawRoundRect(statL, barT, statL + statW * st.third, barB, 3f * d, 3f * d, p)
            p.shader = null
            sy += rowStep
        }

        p.textAlign = Paint.Align.LEFT
        if (autoSpin) {
            yaw += 0.015f
            postInvalidateOnAnimation()
        }
    }

    private fun drawGunPreview(c: Canvas, r: RectF, g: Gun, d: Float) {
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(r.left, r.top, r.right, r.bottom, 0xFF071525.toInt(), 0xFF061B1A.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, 10f * d, 10f * d, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0x3310B981
        c.drawRoundRect(r, 10f * d, 10f * d, p)

        // Subtle grid lines
        p.color = 0x1638BDF8; p.strokeWidth = 1f
        var gx = r.left + 20f * d
        while (gx < r.right) { c.drawLine(gx, r.top, gx, r.bottom, p); gx += 20f * d }
        var gy = r.top + 20f * d
        while (gy < r.bottom) { c.drawLine(r.left, gy, r.right, gy, p); gy += 20f * d }

        val m = modelFor(g.id)
        if (m != null && m.indices.isNotEmpty()) {
            val sv = c.save(); c.clipRect(r)
            val v = m.verts; val idx = m.indices
            val nv = v.size / MapData.STRIDE
            // Compute bounds to center cleanly
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
            for (i in 0 until nv) {
                val px = v[i * MapData.STRIDE]; val py = v[i * MapData.STRIDE + 1]; val pz = v[i * MapData.STRIDE + 2]
                if (px < minX) minX = px; if (px > maxX) maxX = px
                if (py < minY) minY = py; if (py > maxY) maxY = py
                if (pz < minZ) minZ = pz; if (pz > maxZ) maxZ = pz
            }
            val cx0 = (minX + maxX) * 0.5f
            val cy0 = (minY + maxY) * 0.5f
            val cz0 = (minZ + maxZ) * 0.5f
            val span = maxOf(0.01f, maxOf(maxX - minX, maxOf(maxY - minY, maxZ - minZ)))
            val scale = minOf(r.width(), r.height()) * 0.72f / span
            val cy = cos(yaw); val sy = sin(yaw)
            val pitch = 0.22f
            val cp = cos(pitch); val sp = sin(pitch)

            val projX = FloatArray(nv)
            val projY = FloatArray(nv)
            for (i in 0 until nv) {
                val x = v[i * MapData.STRIDE] - cx0
                val y = v[i * MapData.STRIDE + 1] - cy0
                val z = v[i * MapData.STRIDE + 2] - cz0
                val rx = x * cy - z * sy
                val rz = x * sy + z * cy
                val ry = y * cp - rz * sp
                projX[i] = r.centerX() + rx * scale
                projY[i] = r.centerY() - ry * scale
            }

            // Sample triangle edges smoothly to stay 60fps on all devices
            val totalTris = idx.size / 3
            val step = maxOf(1, totalTris / 450)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.2f * d
            p.color = 0xAA38BDF8.toInt()
            var ti = 0
            while (ti < totalTris) {
                val a = idx[ti * 3]; val b = idx[ti * 3 + 1]; val cc = idx[ti * 3 + 2]
                if (a in 0 until nv && b in 0 until nv && cc in 0 until nv) {
                    c.drawLine(projX[a], projY[a], projX[b], projY[b], p)
                    c.drawLine(projX[b], projY[b], projX[cc], projY[cc], p)
                }
                ti += step
            }
            c.restoreToCount(sv)
        }

        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = Ui.FONT_TECH; p.textSize = 10f * d; p.color = Ui.GREEN_LIGHT
        c.drawText("3D WIREFRAME  ·  DRAG TO ROTATE", r.centerX(), r.bottom - 10f * d, p)
        p.textAlign = Paint.Align.LEFT
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y; val d = resources.displayMetrics.density
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; lastX = x; lastY = y; moved = false
                dragMode = when {
                    listR.contains(x, y) -> 1
                    previewR.contains(x, y) -> { autoSpin = false; 2 }
                    else -> 0
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(x - downX) > 6f * d || abs(y - downY) > 6f * d) moved = true
                if (dragMode == 1 && moved) {
                    listScroll = (listScroll + (lastY - y)).coerceIn(0f, maxListScroll)
                    invalidate()
                } else if (dragMode == 2) {
                    yaw += (x - lastX) * 0.012f
                    invalidate()
                }
                lastX = x; lastY = y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    if (closeR.contains(x, y)) { onSound?.invoke("click"); onClose?.invoke(); return true }
                    for (i in filterR.indices) {
                        if (filterR[i].contains(x, y)) {
                            onSound?.invoke("click")
                            selectedFilter = i; listScroll = 0f
                            val list = filteredGuns()
                            if (list.isNotEmpty() && !list.any { it.id == selectedGun.id }) selectedGun = list[0]
                            invalidate(); return true
                        }
                    }
                    if (listR.contains(x, y)) {
                        for ((rect, g) in gunRects) {
                            if (rect.contains(x, y)) {
                                onSound?.invoke("click")
                                selectedGun = g
                                invalidate()
                                return true
                            }
                        }
                    }
                }
                return true
            }
        }
        return true
    }
}
