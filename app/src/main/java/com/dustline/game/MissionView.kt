package com.dustline.game

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Daily Missions screen: displays 10 random daily tasks, live progress,
 * and CLAIM buttons rewarding 10-50 coins each.
 */
class MissionView(ctx: Context) : View(ctx) {
    var account: Account? = null
    var onClose: (() -> Unit)? = null
    var onChanged: (() -> Unit)? = null
    var onSound: ((String) -> Unit)? = null
    var onClaimAd: (() -> Unit)? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val closeR = RectF()
    private val claimAllR = RectF()
    private val itemHits = ArrayList<Pair<RectF, String>>()
    private var missions: MutableList<MissionSystem.Mission> = ArrayList()
    private var scroll = 0f
    private var maxScroll = 0f
    private var listTop = 0f
    private var listBot = 0f
    private var downY = 0f
    private var lastY = 0f
    private var moved = false
    private var toast = ""
    private var toastUntil = 0L
    private val handler = Handler(Looper.getMainLooper())

    fun open() {
        missions = MissionSystem.loadToday(context)
        scroll = 0f
        visibility = VISIBLE
        bringToFront()
        invalidate()
    }

    private fun say(t: String) {
        toast = t
        toastUntil = System.currentTimeMillis() + 2200L
        invalidate()
        handler.postDelayed({ invalidate() }, 2300L)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        if (w <= 0f || h <= 0f) return
        itemHits.clear()

        // Deep Blue-Emerald Tactical Background
        c.drawColor(0xF606101B.toInt())
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(w * 0.85f, h * 0.12f, w * 0.65f, 0x3810B981, 0x0010B981, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.15f, h * 0.90f, w * 0.60f, 0x380284C7, 0x000284C7, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = LinearGradient(0f, 0f, w, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, 3.5f * d, p)
        p.shader = null

        val topH = (h * 0.14f).coerceIn(52f * d, 68f * d)
        p.color = 0xCC091524.toInt()
        c.drawRect(0f, 0f, w, topH, p)
        p.color = 0x3338BDF8
        c.drawRect(0f, topH - 1.5f * d, w, topH, p)

        // Header title + date on wooden plaque
        val completed = missions.count { it.completed }
        val claimable = missions.count { it.canClaim }
        val hdrR = RectF(16f * d, 6f * d, 250f * d, topH - 6f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HEADER, hdrR)
        WoodUi.drawText3dFit(c, "DAILY OPS", hdrR.centerX(), hdrR.centerY() + 7f * d, 19f * d, hdrR.width() * 0.80f, mainCol = 0xFFFFF5C0.toInt(), spacing = 0.10f)
        WoodUi.drawText3dFit(c, "${MissionSystem.todayKey()} · $completed/${missions.size} DONE", 262f * d, topH * 0.56f, 11.5f * d, w * 0.28f, mainCol = Ui.GREEN_LIGHT, align = Paint.Align.LEFT, tech = false)

        // Close button
        val cs = 38f * d
        closeR.set(w - 16f * d - cs, (topH - cs) / 2f, w - 16f * d, (topH + cs) / 2f)
        WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, closeR)
        WoodUi.drawText3d(c, "X", closeR.centerX(), closeR.centerY() + 6f * d, 17f * d, mainCol = Color.WHITE)

        // CLAIM ALL button
        val caW = 136f * d
        claimAllR.set(closeR.left - 12f * d - caW, closeR.top, closeR.left - 12f * d, closeR.bottom)
        WoodUi.drawPlaque(c, context, if (claimable > 0) WoodUi.Style.BTN else WoodUi.Style.PLANK_DARK, claimAllR, dim = claimable == 0)
        WoodUi.drawText3dFit(
            c, if (claimable > 0) "CLAIM ALL ($claimable)" else "ALL CLAIMED",
            claimAllR.centerX(), claimAllR.centerY() + 4.5f * d, 11.5f * d, claimAllR.width() * 0.84f,
            mainCol = if (claimable > 0) 0xFFFFF5C0.toInt() else 0xFF94A3B8.toInt()
        )

        // Coin pill left of CLAIM ALL
        val coinVal = (account?.coins ?: 0L).toString()
        val cw = WoodUi.measure(coinVal, 14f * d, 0.04f, false) + 46f * d
        val coinPill = RectF(claimAllR.left - 12f * d - cw, closeR.top + 2f * d, claimAllR.left - 12f * d, closeR.bottom - 2f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_LIGHT, coinPill)
        Fx.coin(c, coinPill.left + 16f * d, coinPill.centerY(), 10f * d)
        WoodUi.drawText3d(c, coinVal, coinPill.left + 32f * d, coinPill.centerY() + 5f * d, 14f * d, mainCol = Color.WHITE, align = Paint.Align.LEFT, tech = false)

        // Scrollable mission cards
        listTop = topH + 10f * d
        listBot = h - 12f * d
        val padX = 18f * d
        val cols = if (w > 660f * d) 2 else 1
        val gap = 10f * d
        val cardW = (w - padX * 2f - gap * (cols - 1)) / cols
        val cardH = 74f * d

        c.save(); c.clipRect(0f, listTop, w, listBot)
        var y = listTop + 4f * d - scroll
        for (i in missions.indices) {
            val col = i % cols
            val row = i / cols
            val cx = padX + col * (cardW + gap)
            val cy = y + row * (cardH + gap)
            val r = RectF(cx, cy, cx + cardW, cy + cardH)
            if (r.bottom >= listTop && r.top <= listBot) {
                drawMissionCard(c, r, i + 1, missions[i], d)
            }
        }
        c.restore()

        val rows = (missions.size + cols - 1) / cols
        val totalH = rows * (cardH + gap) + 12f * d
        maxScroll = (totalH - (listBot - listTop)).coerceAtLeast(0f)
        scroll = scroll.coerceIn(0f, maxScroll)

        // Scrollbar
        if (maxScroll > 0f) {
            val trackH = listBot - listTop
            val th = maxOf(32f * d, trackH * trackH / (trackH + maxScroll))
            val ty = listTop + (trackH - th) * (scroll / maxScroll)
            p.color = 0x8838BDF8.toInt()
            c.drawRoundRect(w - 7f * d, ty, w - 3f * d, ty + th, 2f * d, 2f * d, p)
        }

        // Toast
        if (System.currentTimeMillis() < toastUntil && toast.isNotEmpty()) {
            val tw = WoodUi.measure(toast, 13f * d, 0.04f, true) + 42f * d
            val tr = RectF(w / 2f - tw / 2f, h - 54f * d, w / 2f + tw / 2f, h - 18f * d)
            WoodUi.drawPlaque(c, context, WoodUi.Style.PILL, tr)
            WoodUi.drawText3dFit(c, toast, tr.centerX(), tr.centerY() + 4.5f * d, 13f * d, tr.width() - 16f * d, mainCol = 0xFFFFF5C0.toInt())
        }
    }

    private fun drawMissionCard(c: Canvas, r: RectF, num: Int, m: MissionSystem.Mission, d: Float) {
        WoodUi.drawPlaque(c, context, WoodUi.Style.PANEL_DARK, r, dim = m.claimed)
        // Left accent stripe
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(r.left, r.top, r.left, r.bottom, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
        c.drawRoundRect(r.left + 8f * d, r.top + 10f * d, r.left + 11.5f * d, r.bottom - 10f * d, 2f * d, 2f * d, p)
        p.shader = null

        // Index circle
        val icx = r.left + 30f * d; val icy = r.centerY()
        p.color = if (m.claimed) 0xFF064E3B.toInt() else if (m.canClaim) Ui.GREEN else 0xFF14283E.toInt()
        c.drawCircle(icx, icy, 13f * d, p)
        WoodUi.drawText3d(c, if (m.claimed) "✓" else num.toString(), icx, icy + 4f * d, 11f * d, mainCol = Color.WHITE)

        // Action / Claim wooden button on right
        val btnW = 94f * d; val btnH = 34f * d
        val btnR = RectF(r.right - 12f * d - btnW, r.bottom - 11f * d - btnH, r.right - 12f * d, r.bottom - 11f * d)
        if (m.canClaim) {
            WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, btnR)
            WoodUi.drawText3d(c, "CLAIM", btnR.centerX(), btnR.centerY() + 4.5f * d, 12f * d, mainCol = 0xFFFFF5C0.toInt())
            itemHits.add(Pair(RectF(btnR), m.id))
        } else if (m.claimed) {
            WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_DARK, btnR, dim = true)
            WoodUi.drawText3d(c, "CLAIMED", btnR.centerX(), btnR.centerY() + 4f * d, 10.5f * d, mainCol = Ui.GREEN_LIGHT)
        } else {
            WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_DARK, btnR)
            WoodUi.drawText3d(c, "${m.progress} / ${m.target}", btnR.centerX(), btnR.centerY() + 4f * d, 10.5f * d, mainCol = Color.WHITE)
        }

        // Coin reward pill top-right
        val rwX = btnR.centerX(); val rwY = r.top + 18f * d
        Fx.coin(c, rwX - 18f * d, rwY, 7.5f * d)
        WoodUi.drawText3d(c, "+${m.rewardCoins}", rwX - 6f * d, rwY + 4f * d, 12f * d, mainCol = Ui.GOLD_LIGHT, align = Paint.Align.LEFT, tech = false)

        // Title + Description + Progress bar
        val tx = r.left + 50f * d
        val maxTw = btnR.left - tx - 10f * d
        WoodUi.drawText3dFit(c, m.title, tx, r.top + 23f * d, 13f * d, maxTw, mainCol = Color.WHITE, align = Paint.Align.LEFT)
        p.textAlign = Paint.Align.LEFT; p.typeface = Ui.FONT_MED; p.textSize = 11f * d; p.color = 0xFFCBD5E1.toInt()
        c.drawText(TextUtilsEllipsize.fit(m.desc, p, maxTw), tx, r.top + 41f * d, p)

        val pbT = r.bottom - 16f * d; val pbB = r.bottom - 10f * d
        p.color = 0x28FFFFFF; c.drawRoundRect(tx, pbT, tx + maxTw, pbB, 3f * d, 3f * d, p)
        val frac = (m.progress.toFloat() / m.target.toFloat()).coerceIn(0f, 1f)
        if (frac > 0f) {
            p.shader = LinearGradient(tx, 0f, tx + maxTw, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
            c.drawRoundRect(tx, pbT, tx + maxTw * frac, pbB, 3f * d, 3f * d, p)
            p.shader = null
        }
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
                if (moved) return true
                if (closeR.contains(x, y)) { onSound?.invoke("click"); onClose?.invoke(); return true }
                if (claimAllR.contains(x, y)) {
                    val gained = MissionSystem.claimAll(context, account)
                    if (gained > 0) {
                        missions = MissionSystem.loadToday(context)
                        onSound?.invoke("pickup")
                        onChanged?.invoke()
                        say("+$gained COINS CLAIMED!")
                        postDelayed({ onClaimAd?.invoke() }, 350L)
                    } else {
                        onSound?.invoke("click")
                        say("COMPLETE MISSIONS TO CLAIM COINS")
                    }
                    return true
                }
                for ((rect, id) in itemHits) {
                    if (rect.contains(x, y)) {
                        val gained = MissionSystem.claim(context, id, account)
                        if (gained > 0) {
                            missions = MissionSystem.loadToday(context)
                            onSound?.invoke("pickup")
                            onChanged?.invoke()
                            say("+$gained COINS CLAIMED!")
                            postDelayed({ onClaimAd?.invoke() }, 350L)
                        }
                        return true
                    }
                }
                return true
            }
        }
        return true
    }
}
