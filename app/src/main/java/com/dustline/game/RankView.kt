package com.dustline.game

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Live Rank & Match Ledger screen (opened from RANK button above MISSIONS in lobby).
 * Displays current Rank Tier, live summary (WIN, LOSS, MATCH, KILL, TOP 5, WIN RATE),
 * and full live match-by-match table with: WIN/LOSS, MATCH#, DATE, TIME, MODE, MAP, KILL, TOP 5.
 */
class RankView(ctx: Context) : View(ctx) {
    var account: Account? = null
    var onClose: (() -> Unit)? = null
    var onSound: ((String) -> Unit)? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val closeR = RectF()
    private var scroll = 0f
    private var maxScroll = 0f
    private var listTop = 0f
    private var listBot = 0f
    private var downY = 0f
    private var lastY = 0f
    private var moved = false
    private val dateFmt = SimpleDateFormat("dd MMM yy", Locale.US)
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.US)

    fun open() {
        scroll = 0f
        visibility = VISIBLE
        bringToFront()
        invalidate()
    }

    private fun fmtDur(sec: Int): String {
        val m = sec / 60; val s = sec % 60
        return String.format(Locale.US, "%d:%02d", m, s)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        if (w <= 0f || h <= 0f) return
        val a = account

        // Backdrop
        c.drawColor(0xF606101B.toInt())
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(w * 0.20f, h * 0.15f, w * 0.65f, 0x3A0284C7, 0x000284C7, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.85f, h * 0.85f, w * 0.60f, 0x3510B981, 0x0010B981, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = LinearGradient(0f, 0f, w, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, 3.5f * d, p)
        p.shader = null

        val topH = (h * 0.13f).coerceIn(48f * d, 62f * d)
        p.color = 0xCC091524.toInt(); c.drawRect(0f, 0f, w, topH, p)
        p.color = 0x3310B981; c.drawRect(0f, topH - 1.5f * d, w, topH, p)

        val hdrPlaque = RectF(10f * d, 4f * d, minOf(w - 70f * d, 380f * d), topH - 4f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HEADER, hdrPlaque)
        WoodUi.drawText3dFit(
            c, "RANK & COMBAT LEDGER", hdrPlaque.centerX(), hdrPlaque.centerY() + 3f * d,
            18f * d, hdrPlaque.width() * 0.84f, mainCol = 0xFFFFF3C4.toInt(), spacing = 0.08f
        )
        WoodUi.drawText3d(
            c, "LIVE MATCH STATS  ·  SOLO BR (71P)", hdrPlaque.right + 12f * d, topH * 0.62f,
            10.5f * d, mainCol = Ui.BLUE_LIGHT, align = Paint.Align.LEFT, spacing = 0.05f
        )

        val cs = 40f * d
        closeR.set(w - 16f * d - cs, (topH - cs) / 2f, w - 16f * d, (topH + cs) / 2f)
        WoodUi.drawPlaque(c, context, WoodUi.Style.SQUARE, closeR)
        WoodUi.drawText3d(c, "X", closeR.centerX(), closeR.centerY() + 6f * d, 17f * d, mainCol = Color.WHITE)

        // Hero Rank + Live Stats Strip
        val pad = 16f * d
        val heroT = topH + 10f * d
        val heroH = 84f * d
        val heroR = RectF(pad, heroT, w - pad, heroT + heroH)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PANEL_DARK, heroR)

        val tier = RankCalculator.of(a)
        // Rank Shield Emblem
        val sx = heroR.left + 38f * d; val sy = heroR.centerY()
        val sh = Ui.polygon(sx, sy - 24f * d, sx + 22f * d, sy - 14f * d, sx + 18f * d, sy + 14f * d, sx, sy + 26f * d, sx - 18f * d, sy + 14f * d, sx - 22f * d, sy - 14f * d)
        p.shader = LinearGradient(sx, sy - 24f * d, sx, sy + 26f * d, Ui.BLUE_LIGHT, tier.color, Shader.TileMode.CLAMP)
        c.drawPath(sh, p); p.shader = null
        p.textAlign = Paint.Align.CENTER; p.typeface = Ui.FONT_TECH; p.textSize = 13f * d; p.color = Ui.INK
        c.drawText("S1", sx, sy + 5f * d, p)

        // Rank Tier Title + RP bar
        val rx = heroR.left + 72f * d
        val rankBoxW = (heroR.width() * 0.28f).coerceAtLeast(155f * d)
        WoodUi.drawText3dFit(c, tier.title, rx, heroR.top + 30f * d, 18f * d, rankBoxW - 14f * d, mainCol = tier.color, align = Paint.Align.LEFT)
        val rpLabel = if (tier.nextRp > tier.floorRp) "${tier.rp} / ${tier.nextRp} RP" else "${tier.rp} RP (MAX)"
        WoodUi.drawText3d(c, rpLabel, rx, heroR.top + 49f * d, 11f * d, mainCol = 0xFFE2E8F0.toInt(), align = Paint.Align.LEFT, tech = false)
        val pbW = rankBoxW - 16f * d
        p.color = 0x33FFFFFF; c.drawRoundRect(rx, heroR.top + 58f * d, rx + pbW, heroR.top + 65f * d, 3f * d, 3f * d, p)
        p.shader = LinearGradient(rx, 0f, rx + pbW, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
        c.drawRoundRect(rx, heroR.top + 58f * d, rx + pbW * tier.progress, heroR.top + 65f * d, 3f * d, 3f * d, p)
        p.shader = null

        // 6 Live Summary Metric Boxes
        val statsL = rx + rankBoxW + 8f * d
        val statsW = heroR.right - 12f * d - statsL
        val mTotal = a?.matches ?: 0
        val wTotal = a?.wins ?: 0
        val lTotal = a?.losses ?: 0
        val t5Total = a?.effectiveTop5 ?: 0
        val kTotal = a?.kills ?: 0
        val wr = if (mTotal > 0) "${Math.round(wTotal * 100f / mTotal)}%" else "0%"
        val summary = arrayOf(
            Triple("MATCH", mTotal.toString(), Color.WHITE),
            Triple("WIN", wTotal.toString(), Ui.GREEN_LIGHT),
            Triple("LOSS", lTotal.toString(), 0xFFFB7185.toInt()),
            Triple("TOP 5", t5Total.toString(), Ui.BLUE_LIGHT),
            Triple("KILL", kTotal.toString(), Ui.GOLD_LIGHT),
            Triple("WIN %", wr, Ui.GREEN_LIGHT)
        )
        val boxGap = 6f * d
        val boxW = (statsW - boxGap * (summary.size - 1)) / summary.size
        for (i in summary.indices) {
            val bx = statsL + i * (boxW + boxGap)
            val br = RectF(bx, heroR.top + 11f * d, bx + boxW, heroR.bottom - 11f * d)
            WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_DARK, br)
            WoodUi.drawText3dFit(c, summary[i].second, br.centerX(), br.centerY() + 2f * d, 18f * d, br.width() * 0.85f, mainCol = summary[i].third)
            WoodUi.drawText3d(c, summary[i].first, br.centerX(), br.bottom - 8f * d, 9.5f * d, mainCol = 0xFFFFF3C4.toInt())
        }

        // Table Header Bar: MATCH#, WIN/LOSS, DATE, TIME, MODE, MAP, KILL, TOP 5
        val hdrT = heroR.bottom + 10f * d
        val hdrH = 32f * d
        val hdrR = RectF(pad, hdrT, w - pad, hdrT + hdrH)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_LIGHT, hdrR)

        // Normalized X columns inside [pad .. w - pad]
        val tw = hdrR.width()
        val colX = floatArrayOf(
            hdrR.left + tw * 0.05f, // MATCH #
            hdrR.left + tw * 0.16f, // WIN/LOSS
            hdrR.left + tw * 0.30f, // DATE
            hdrR.left + tw * 0.44f, // TIME
            hdrR.left + tw * 0.59f, // MODE
            hdrR.left + tw * 0.74f, // MAP
            hdrR.left + tw * 0.85f, // KILL
            hdrR.left + tw * 0.94f  // TOP 5
        )
        val colLabels = arrayOf("MATCH", "WIN / LOSS", "DATE", "TIME", "MODE", "MAP", "KILL", "TOP 5")
        for (i in colLabels.indices) {
            WoodUi.drawText3d(c, colLabels[i], colX[i], hdrR.centerY() + 3.5f * d, 10.5f * d, mainCol = 0xFFFFF3C4.toInt(), strokeCol = 0xFF2B1304.toInt())
        }

        // Match rows
        listTop = hdrR.bottom + 6f * d
        listBot = h - 10f * d
        val hs = a?.history ?: emptyList()

        if (hs.isEmpty()) {
            WoodUi.drawText3d(c, "NO LIVE MATCHES RECORDED YET", w / 2f, (listTop + listBot) / 2f - 6f * d, 15f * d, mainCol = 0xFFE2E8F0.toInt())
            WoodUi.drawText3d(c, "Finish or play a Battle Royale match to log Win, Loss, Date, Time, Mode, Map, Kill & Top 5.", w / 2f, (listTop + listBot) / 2f + 16f * d, 12f * d, mainCol = Ui.GREEN_LIGHT, tech = false)
            maxScroll = 0f
            return
        }

        val rowH = 44f * d; val gap = 6f * d
        c.save(); c.clipRect(pad, listTop, w - pad, listBot)
        var y = listTop - scroll
        for ((idx, e) in hs.withIndex()) {
            val rr = RectF(pad, y, w - pad, y + rowH)
            if (rr.bottom >= listTop && rr.top <= listBot) {
                val isWin = e.w && !e.q
                val isTop5 = !e.q && e.p in 1..5
                WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_DARK, rr)
                p.style = Paint.Style.FILL
                p.color = if (isWin) Ui.GREEN else if (e.q) 0xFF94A3B8.toInt() else 0xFFFB7185.toInt()
                c.drawRoundRect(rr.left + 6f * d, rr.top + 7f * d, rr.left + 10f * d, rr.bottom - 7f * d, 2f * d, 2f * d, p)

                val cy = rr.centerY() + 4f * d
                val matchNum = maxOf(1, (a?.matches ?: hs.size) - idx)
                WoodUi.drawText3d(c, "#$matchNum", colX[0], cy, 12f * d, mainCol = Color.WHITE)

                val resText = if (isWin) "WIN #1" else if (e.q) "QUIT #${e.p}" else "LOSS #${e.p}"
                WoodUi.drawText3d(
                    c, resText, colX[1], cy, 12f * d,
                    mainCol = if (isWin) Ui.GREEN_LIGHT else if (e.q) 0xFFCBD5E1.toInt() else 0xFFFB7185.toInt()
                )

                val dt = Date(e.d)
                WoodUi.drawText3d(c, dateFmt.format(dt), colX[2], cy, 11f * d, mainCol = 0xFFE2E8F0.toInt(), tech = false)
                WoodUi.drawText3d(c, "${timeFmt.format(dt)} (${fmtDur(e.t)})", colX[3], cy, 11f * d, mainCol = 0xFFE2E8F0.toInt(), tech = false)
                WoodUi.drawText3d(c, e.mode, colX[4], cy, 11f * d, mainCol = 0xFFE2E8F0.toInt(), tech = false)
                WoodUi.drawText3d(c, e.map, colX[5], cy, 11f * d, mainCol = 0xFFE2E8F0.toInt(), tech = false)

                WoodUi.drawText3d(c, e.k.toString(), colX[6], cy, 12f * d, mainCol = Ui.GOLD_LIGHT)
                WoodUi.drawText3d(c, if (isTop5) "YES" else "NO", colX[7], cy, 12f * d, mainCol = if (isTop5) Ui.GREEN_LIGHT else 0xFF94A3B8.toInt())
            }
            y += rowH + gap
        }
        c.restore()

        val totalH = hs.size * (rowH + gap)
        maxScroll = (totalH - (listBot - listTop)).coerceAtLeast(0f)
        scroll = scroll.coerceIn(0f, maxScroll)

        if (maxScroll > 0f) {
            val trackH = listBot - listTop
            val th = maxOf(28f * d, trackH * trackH / (trackH + maxScroll))
            val ty = listTop + (trackH - th) * (scroll / maxScroll)
            p.color = 0x8810B981.toInt()
            c.drawRoundRect(w - 7f * d, ty, w - 3f * d, ty + th, 2f * d, 2f * d, p)
        }
        p.textAlign = Paint.Align.LEFT
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y; val d = resources.displayMetrics.density
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downY = y; lastY = y; moved = false; return true }
            MotionEvent.ACTION_MOVE -> {
                if (abs(y - downY) > 8f * d) moved = true
                if (moved) {
                    scroll = (scroll + (lastY - y)).coerceIn(0f, maxScroll)
                    invalidate()
                }
                lastY = y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved && closeR.contains(x, y)) { onSound?.invoke("click"); onClose?.invoke() }
                return true
            }
        }
        return true
    }
}
