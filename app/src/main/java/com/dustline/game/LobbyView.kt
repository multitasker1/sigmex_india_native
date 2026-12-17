package com.dustline.game

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.sin

/**
 * Home Lobby UI:
 *  - Professional Blue -> Green gradient aesthetic
 *  - Left menu: STORE, CHARACTER, VAULT, GUN DETAILS (right under VAULT)
 *  - Right panel: SETTINGS gear (top-right), RANK (above MISSIONS), MISSIONS (below RANK), START (bottom-right)
 */
class LobbyView(ctx: Context) : View(ctx) {
    var account: Account? = null
    var profile: Profile = Profile()
    var missionCompleted = 0
    var missionClaimable = 0

    var onStart: (() -> Unit)? = null
    var onStore: (() -> Unit)? = null
    var onCharacter: (() -> Unit)? = null
    var onVault: (() -> Unit)? = null
    var onGunDetails: (() -> Unit)? = null
    var onMissions: (() -> Unit)? = null
    var onRank: (() -> Unit)? = null
    var onSettings: (() -> Unit)? = null
    var onProfile: (() -> Unit)? = null
    var onPlus: (() -> Unit)? = null
    var onCoin: (() -> Unit)? = null
    var onLuckySpin: (() -> Unit)? = null
    var onMoreGames: (() -> Unit)? = null
    var onSound: ((String) -> Unit)? = null

    var avatar3d = true

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = ProfileBar()
    private val btnRects = Array(4) { RectF() }
    private val rankRect = RectF()
    private val missionRect = RectF()
    private val startRect = RectF()
    private val gearRect = RectF()
    private var pressed = -1
    private var msg = ""
    private val handler = Handler(Looper.getMainLooper())
    private val t0 = System.nanoTime()
    private var startEnabled = true

    private val spinRect = RectF()
    private val moreGamesRect = RectF()

    private val labels = arrayOf("SUPPLY DEPOT", "HERO ROSTER", "GEAR LOCKER", "ARMORY PRO")
    private val gearPath = "M19.4 13c.1-.3.1-.7.1-1s0-.7-.1-1l2.1-1.6c.2-.2.3-.4.1-.6l-2-3.5c-.1-.2-.4-.3-.6-.2l-2.5 1c-.5-.4-1.1-.7-1.7-1l-.4-2.6c0-.2-.3-.4-.5-.4h-4c-.2 0-.5.2-.5.4l-.4 2.6c-.6.3-1.2.6-1.7 1l-2.5-1c-.2-.1-.5 0-.6.2l-2 3.5c-.1.2-.1.5.1.6L4.6 11c-.1.3-.1.7-.1 1s0 .7.1 1l-2.1 1.6c-.2.2-.3.4-.1.6l2 3.5c.1.2.4.3.6.2l2.5-1c.5.4 1.1.7 1.7 1l.4 2.6c0 .2.3.4.5.4h4c.2 0 .5-.2.5-.4l.4-2.6c.6-.3 1.2-.6 1.7-1l2.5 1c.2.1.5 0 .6-.2l2-3.5c.1-.2.1-.5-.1-.6zM12 15.5a3.5 3.5 0 1 1 0-7 3.5 3.5 0 0 1 0 7z"
    private val rankIconPath = "M12 2L4 5v6.1c0 5.1 3.4 9.8 8 10.9 4.6-1.1 8-5.8 8-10.9V5l-8-3zm0 15.5l-4.2-2.2.8-4.7-3.4-3.3 4.7-.7L12 2.3l2.1 4.3 4.7.7-3.4 3.3.8 4.7L12 17.5z"
    private val missionIconPath = "M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-9 14l-5-5 1.4-1.4L10 14.2l7.6-7.6L19 8l-9 9z"
    private val iconPaths = arrayOf(
        "M5 8h14l1 12H4zM8 8a4 4 0 0 1 8 0",
        "M12 4a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM4 21c0-4.4 3.6-7 8-7s8 2.6 8 7z",
        "M8 3 3 6l2 5 3-1v11h8V10l3 1 2-5-5-3c-.5 1.7-2 2.5-4 2.5S8.5 4.7 8 3z",
        "M3 9h14l2-2h2v3h-2l-1 1h-3v2h2l1 5h-3l-1-4H9v3H6v-4H3V9z"
    )
    private val logoBannerRect = RectF()

    fun setMessage(t: String) {
        msg = t; invalidate()
        handler.postDelayed({ if (msg == t) { msg = ""; invalidate() } }, 3000)
    }

    fun setStartEnabled(e: Boolean) { startEnabled = e; invalidate() }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        drawBackdrop(c, w, h)

        val ins = 12f * d
        val pbh = (h * 0.12f).coerceIn(44f * d, 60f * d)
        bar.draw(c, account, 0f, 0f, pbh, w, d, profile, context)
        drawBrand(c, w, h, d, pbh)

        // settings wooden square button (top-right)
        val gs = 50f * d
        gearRect.set(w - ins - gs, 10f * d, w - ins, 10f * d + gs)
        val gOn = pressed == 10
        WoodUi.drawPlaque(c, context, if (gOn) WoodUi.Style.BTN else WoodUi.Style.SQUARE, gearRect, pressed = gOn)
        val gi = Ui.svg(gearPath, 24f, 24f * d)
        val s2 = c.save(); c.translate(gearRect.centerX() - 12f * d, gearRect.centerY() - 12f * d)
        paint.style = Paint.Style.FILL; paint.color = if (gOn) Ui.GOLD_LIGHT else 0xFFFFF5C0.toInt(); c.drawPath(gi, paint); c.restoreToCount(s2)

        // left buttons: SUPPLY DEPOT, HERO ROSTER, GEAR LOCKER, ARMORY PRO mounted on wooden plaques
        val bh = if (h < 420f * d) 38f * d else 45f * d
        val gapL = if (h < 420f * d) 6f * d else 8f * d
        val bw = (if (h < 420f * d) 176f else 208f) * d
        var by = h * (if (h < 420f * d) 0.24f else 0.26f)
        for (i in 0 until 4) {
            val off = if (pressed == i) 6f * d else 0f
            val l = ins + off
            val rct = RectF(l, by, l + bw, by + bh)
            btnRects[i].set(ins, by, ins + bw + 8f * d, by + bh)
            val on = pressed == i
            WoodUi.drawPlaque(c, context, if (on) WoodUi.Style.BTN else WoodUi.Style.PLANK_DARK, rct, pressed = on)

            // icon badge on wooden square
            val isz = bh * 0.64f; val ix = l + 10f * d; val iy = by + (bh - isz) / 2f
            val iconBox = RectF(ix, iy, ix + isz, iy + isz)
            WoodUi.drawPlaque(c, context, WoodUi.Style.SQUARE, iconBox, pressed = on)

            val ipSz = isz * 0.56f
            val ip = Ui.svg(iconPaths[i], 24f, ipSz)
            val sv2 = c.save(); c.translate(ix + (isz - ipSz) / 2f, iy + (isz - ipSz) / 2f)
            paint.color = if (on) Ui.GOLD_LIGHT else 0xFFFFF3C4.toInt(); paint.style = Paint.Style.FILL
            if (i == 0) { paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.2f * ipSz / 24f }
            c.drawPath(ip, paint); paint.style = Paint.Style.FILL
            c.restoreToCount(sv2)

            val textStart = ix + isz + 10f * d
            val textAvail = (rct.right - 10f * d - textStart).coerceAtLeast(40f * d)
            WoodUi.drawText3dFit(
                c, labels[i], textStart, by + bh * 0.62f,
                (if (h < 420f * d) 12.5f else 14.5f) * d, textAvail,
                mainCol = if (on) 0xFFFFF5C0.toInt() else Color.WHITE,
                align = Paint.Align.LEFT, spacing = 0.08f
            )
            by += bh + gapL
        }

        // right side wooden cards above DEPLOY: RANK LEDGER & DAILY OPS
        drawRightActionPanels(c, w, h, d, ins)

        // Bottom-middle game logo + wooden "SIGMEX INDIA" signboard
        val logoDiam = (h * 0.145f).coerceIn(46f * d, 76f * d)
        WoodUi.drawLogoWithBanner(c, context, w * 0.50f, h - 8f * d, logoDiam, d, "SIGMEX INDIA", logoBannerRect)

        // lobby toast message
        if (msg.isNotEmpty()) {
            val mh = 28f * d
            val tw = WoodUi.measure(msg, 12.5f * d, 0.08f, true) + 36f * d
            val mx = w / 2 - tw / 2; val my = pbh + 10f * d
            WoodUi.drawPlaque(c, context, WoodUi.Style.PILL, RectF(mx, my, mx + tw, my + mh))
            WoodUi.drawText3dFit(c, msg, w / 2f, my + mh * 0.68f, 12.5f * d, tw - 16f * d, mainCol = 0xFFFFF5C0.toInt())
        }

        drawSpinAndMoreGames(c, w, h, d, ins, by)
        drawStart(c, w, h, d)
    }

    /** Right-side RANK LEDGER (top) & DAILY OPS (bottom) quick-access wooden panels above DEPLOY. */
    private fun drawRightActionPanels(c: Canvas, w: Float, h: Float, d: Float, ins: Float) {
        val startH = (h * 0.16f).coerceIn(44f * d, 74f * d)
        val panelW = (w * 0.22f).coerceIn(158f * d, 214f * d)
        val panelH = (if (h < 420f * d) 44f else 52f) * d
        val gap = 9f * d
        val r = w - 15f * d
        val l = r - panelW

        val missionB = h - 12f * d - startH - 10f * d
        val missionT = missionB - panelH
        val rankB = missionT - gap
        val rankT = rankB - panelH

        rankRect.set(l, rankT, r, rankB)
        missionRect.set(l, missionT, r, missionB)

        // 1. RANK LEDGER wooden plaque
        val tier = RankCalculator.of(account)
        val rOn = pressed == 30
        WoodUi.drawPlaque(c, context, if (rOn) WoodUi.Style.BTN else WoodUi.Style.PLANK_DARK, rankRect, pressed = rOn)
        val rIco = Ui.svg(rankIconPath, 24f, 20f * d)
        val svR = c.save(); c.translate(l + 14f * d, rankRect.centerY() - 10f * d)
        paint.color = Ui.GOLD_LIGHT; c.drawPath(rIco, paint); c.restoreToCount(svR)

        val txR = l + 40f * d; val availR = (r - 12f * d - txR).coerceAtLeast(40f * d)
        WoodUi.drawText3dFit(c, "RANK LEDGER", txR, rankT + panelH * 0.45f, 13f * d, availR, mainCol = Color.WHITE, align = Paint.Align.LEFT)
        val wCount = account?.wins ?: 0
        val mCount = account?.matches ?: 0
        WoodUi.drawText3dFit(c, "${tier.title} · ${wCount}W/${mCount}M", txR, rankT + panelH * 0.78f, 10f * d, availR, mainCol = Ui.GREEN_LIGHT, align = Paint.Align.LEFT, tech = false)

        // 2. DAILY OPS wooden plaque
        val mOn = pressed == 31
        WoodUi.drawPlaque(c, context, if (mOn) WoodUi.Style.BTN else WoodUi.Style.PLANK_DARK, missionRect, pressed = mOn)
        val mIco = Ui.svg(missionIconPath, 24f, 20f * d)
        val svM = c.save(); c.translate(l + 14f * d, missionRect.centerY() - 10f * d)
        paint.color = Ui.GREEN_LIGHT; c.drawPath(mIco, paint); c.restoreToCount(svM)

        WoodUi.drawText3dFit(c, "DAILY OPS", txR, missionT + panelH * 0.45f, 13f * d, availR - 40f * d, mainCol = Color.WHITE, align = Paint.Align.LEFT)
        WoodUi.drawText3dFit(c, "TASKS  $missionCompleted / ${MissionSystem.DAILY_COUNT}", txR, missionT + panelH * 0.78f, 10f * d, availR, mainCol = Ui.BLUE_LIGHT, align = Paint.Align.LEFT, tech = false)

        if (missionClaimable > 0) {
            val badgeR = RectF(r - 58f * d, missionT + 5f * d, r - 6f * d, missionT + 21f * d)
            WoodUi.drawPlaque(c, context, WoodUi.Style.PILL, badgeR)
            WoodUi.drawText3dFit(c, "CLAIM!", badgeR.centerX(), badgeR.centerY() + 3f * d, 9f * d, badgeR.width() - 6f * d, mainCol = Ui.GOLD_LIGHT)
        }
    }

    /** LUCKY SPIN button with MORE GAMES directly below it on the bottom-left wooden stack. */
    private fun drawSpinAndMoreGames(c: Canvas, w: Float, h: Float, d: Float, ins: Float, leftStackBottom: Float) {
        val gap = 5f * d
        val botLim = h - 8f * d
        val topLim = maxOf(leftStackBottom + 4f * d, botLim - 84f * d)
        val btnH = ((botLim - topLim - gap) / 2f).coerceIn(28f * d, 40f * d)
        val maxRight = (logoBannerRect.left - 8f * d).coerceAtLeast(ins + 144f * d)
        val btnW = minOf(if (h < 420f * d) 176f * d else 208f * d, maxRight - ins)

        val mgTop = botLim - btnH
        val spTop = mgTop - gap - btnH
        spinRect.set(ins, spTop, ins + btnW, spTop + btnH)
        moreGamesRect.set(ins, mgTop, ins + btnW, botLim)

        // 1. LUCKY SPIN wooden plaque
        val sOn = pressed == 21
        val scS = if (sOn) 0.96f else 1f
        val svS = c.save(); c.scale(scS, scS, spinRect.centerX(), spinRect.centerY())
        WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_LIGHT, spinRect, pressed = sOn)

        val wr = btnH * 0.34f
        val wcx = spinRect.left + wr + 10f * d
        val wcy = spinRect.centerY()
        val wheelCols = intArrayOf(0xFF0E7490.toInt(), 0xFF1D4ED8.toInt(), 0xFF047857.toInt(), 0xFFB45309.toInt(), 0xFFBE123C.toInt(), 0xFF7C3AED.toInt())
        val oval = RectF(wcx - wr, wcy - wr, wcx + wr, wcy + wr)
        paint.style = Paint.Style.FILL
        for (k in wheelCols.indices) {
            paint.color = wheelCols[k]
            c.drawArc(oval, k * 60f, 60f, true, paint)
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.6f * d; paint.color = Ui.GOLD_LIGHT
        c.drawCircle(wcx, wcy, wr, paint)
        paint.style = Paint.Style.FILL; paint.color = Ui.GOLD_LIGHT
        c.drawCircle(wcx, wcy, wr * 0.25f, paint)

        val sTxtX = wcx + wr + 8f * d
        val sTxtW = (spinRect.right - 28f * d - sTxtX).coerceAtLeast(40f * d)
        WoodUi.drawText3dFit(c, "LUCKY SPIN", sTxtX, wcy - 0.5f * d, (btnH * 0.33f).coerceIn(10f * d, 13f * d), sTxtW, mainCol = Color.WHITE, align = Paint.Align.LEFT)
        WoodUi.drawText3dFit(c, "WIN $ / COINS", sTxtX, wcy + (btnH * 0.31f).coerceIn(9f * d, 12f * d), (btnH * 0.26f).coerceIn(8.5f * d, 11f * d), sTxtW, mainCol = Ui.GREEN_LIGHT, align = Paint.Align.LEFT, tech = false)
        Fx.gem(c, spinRect.right - 14f * d, wcy, btnH * 0.44f, 1f)
        c.restoreToCount(svS)

        // 2. MORE GAMES wooden plaque directly below LUCKY SPIN
        val mOn = pressed == 25
        val scM = if (mOn) 0.96f else 1f
        val svM = c.save(); c.scale(scM, scM, moreGamesRect.centerX(), moreGamesRect.centerY())
        WoodUi.drawPlaque(c, context, if (mOn) WoodUi.Style.BTN else WoodUi.Style.PLANK_DARK, moreGamesRect, pressed = mOn)

        val gSz = btnH * 0.56f
        val gx = moreGamesRect.left + 10f * d
        val gy = moreGamesRect.centerY() - gSz * 0.5f
        val gBox = RectF(gx, gy, gx + gSz, gy + gSz)
        WoodUi.drawPlaque(c, context, WoodUi.Style.SQUARE, gBox, pressed = mOn)
        val dotR = gSz * 0.13f
        paint.style = Paint.Style.FILL; paint.color = 0xFFFFF5C0.toInt()
        for (row in 0..1) for (col in 0..1) {
            c.drawCircle(gBox.left + gSz * (0.33f + col * 0.34f), gBox.top + gSz * (0.33f + row * 0.34f), dotR, paint)
        }

        val mTxtX = gBox.right + 8f * d
        val mTxtW = (moreGamesRect.right - 10f * d - mTxtX).coerceAtLeast(40f * d)
        WoodUi.drawText3dFit(c, "MORE GAMES", mTxtX, moreGamesRect.centerY() + (btnH * 0.14f), (btnH * 0.36f).coerceIn(10.5f * d, 13.5f * d), mTxtW, mainCol = 0xFFFFF5C0.toInt(), align = Paint.Align.LEFT)
        c.restoreToCount(svM)
    }

    /** DEPLOY (Start) wooden-framed tactical action button with sweeping shine & 3D bold text. */
    private fun drawStart(c: Canvas, w: Float, h: Float, d: Float) {
        val bw = (w * 0.265f).coerceIn(158f * d, 260f * d)
        val bh = (h * 0.155f).coerceIn(44f * d, 72f * d)
        val r = w - 15f * d; val b = h - 10f * d
        val l = maxOf(r - bw, logoBannerRect.right + 8f * d); val t = b - bh
        startRect.set(l, t, r, b)
        val tt = (System.nanoTime() - t0) / 1e9f
        val on = pressed == 20
        val pulse = if (startEnabled && !on) 1f + 0.018f * sin(tt * 4.5f) else 1f
        val sc = pulse * (if (on) 0.96f else 1f)
        val sv = c.save(); c.scale(sc, sc, startRect.centerX(), startRect.centerY())

        WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, startRect, pressed = on, dim = !startEnabled)
        if (startEnabled) {
            val ph = (tt % 3f) / 1.1f
            if (ph in 0f..1f) {
                val sv2 = c.save(); c.clipRect(startRect)
                val sx = l - bh + (startRect.width() + bh * 2) * ph
                val shine = Path().apply {
                    moveTo(sx, t); lineTo(sx + bh * 0.45f, t); lineTo(sx + bh * 0.45f - bh * 0.35f, b); lineTo(sx - bh * 0.35f, b); close()
                }
                paint.color = 0x38FFFFFF; c.drawPath(shine, paint)
                c.restoreToCount(sv2)
            }
        }
        WoodUi.drawText3dFit(
            c, "DEPLOY", startRect.centerX(), startRect.centerY() + bh * 0.17f,
            bh * 0.46f, startRect.width() * 0.78f,
            mainCol = if (startEnabled) 0xFFFFF5C0.toInt() else 0xFFBBBBBB.toInt(),
            spacing = 0.16f
        )
        c.restoreToCount(sv)

        if (startEnabled) postInvalidateOnAnimation()
    }

    private fun hit(x: Float, y: Float): Int {
        if (gearRect.contains(x, y)) return 10
        if (bar.plusRect.contains(x, y)) return 22
        if (bar.coinRect.contains(x, y)) return 24
        if (bar.cardRect.contains(x, y)) return 23
        if (spinRect.contains(x, y)) return 21
        if (moreGamesRect.contains(x, y)) return 25
        if (startRect.contains(x, y)) return 20
        if (rankRect.contains(x, y)) return 30
        if (missionRect.contains(x, y)) return 31
        for (i in 0 until 4) if (btnRects[i].contains(x, y)) return i
        return -1
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                val p = hit(e.x, e.y)
                if (p < 0 || (p == 20 && !startEnabled)) return false
                pressed = p; invalidate(); return true
            }
            MotionEvent.ACTION_UP -> {
                val p = pressed; pressed = -1; invalidate()
                if (p >= 0 && hit(e.x, e.y) == p) {
                    onSound?.invoke("click")
                    when (p) {
                        0 -> onStore?.invoke()
                        1 -> onCharacter?.invoke()
                        2 -> onVault?.invoke()
                        3 -> onGunDetails?.invoke()
                        10 -> onSettings?.invoke()
                        20 -> onStart?.invoke()
                        21 -> onLuckySpin?.invoke()
                        22 -> onPlus?.invoke()
                        23 -> onProfile?.invoke()
                        24 -> onCoin?.invoke()
                        25 -> onMoreGames?.invoke()
                        30 -> onRank?.invoke()
                        31 -> onMissions?.invoke()
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; invalidate() }
        }
        return true
    }

    /** Compact wooden tagline plaque above the left action stack (full logo & game name live bottom-middle). */
    private fun drawBrand(c: Canvas, w: Float, h: Float, d: Float, pbh: Float) {
        val top = h * 0.25f
        val ch = (top - pbh - 6f * d).coerceIn(22f * d, 32f * d)
        val cy = pbh + (top - pbh) * 0.50f
        val rect = RectF(12f * d, cy - ch * 0.5f, (if (h < 420f * d) 188f else 220f) * d, cy + ch * 0.5f)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_LIGHT, rect)
        WoodUi.drawText3dFit(
            c, "BHARAT BATTLEGROUND", rect.centerX(), rect.centerY() + ch * 0.16f,
            ch * 0.42f, rect.width() * 0.84f,
            mainCol = 0xFFFFF5C0.toInt(), spacing = 0.09f
        )
    }

    private fun drawBackdrop(c: Canvas, w: Float, h: Float) {
        if (!avatar3d) {
            paint.shader = LinearGradient(0f, 0f, w, h, 0xFF061626.toInt(), 0xFF041418.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, paint)
            paint.shader = RadialGradient(w * 0.8f, h * 0.1f, w * 0.5f, 0x4D10B981, 0x0010B981, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, paint)
            paint.shader = RadialGradient(w * 0.1f, h * 0.95f, w * 0.55f, 0x4D0284C7, 0x000284C7, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, paint)
        }
        paint.shader = null
        if (!avatar3d) {
            val ch = Characters.ALL.firstOrNull { it.id == profile.char } ?: Characters.ALL[0]
            PortraitRenderer.draw(c, ch, RectF(w * 0.30f, h * 0.14f, w * 0.70f, h * 0.98f), profile.hairStyle.ifEmpty { null }, profile.hair.ifEmpty { null })
        }
        if (avatar3d) {
            paint.shader = LinearGradient(0f, 0f, 0f, h * 0.22f, 0x9906131C.toInt(), 0x0006131C, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h * 0.22f, paint)
            paint.shader = null
            return
        }
        paint.shader = RadialGradient(w * 0.55f, h * 0.58f, w * 0.65f, intArrayOf(0x00060C14, 0x00060C14, 0x9907101A.toInt()), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = LinearGradient(0f, 0f, w * 0.4f, 0f, 0xD107101A.toInt(), 0x0007101A, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w * 0.4f, h, paint)
        paint.shader = LinearGradient(0f, h, 0f, h * 0.68f, 0xC707101A.toInt(), 0x0007101A, Shader.TileMode.CLAMP); c.drawRect(0f, h * 0.68f, w, h, paint)
        paint.shader = LinearGradient(0f, 0f, 0f, h * 0.24f, 0xC707101A.toInt(), 0x0007101A, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h * 0.24f, paint)
        paint.shader = null
    }
}
