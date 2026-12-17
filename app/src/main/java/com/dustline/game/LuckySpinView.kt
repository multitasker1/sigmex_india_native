package com.dustline.game

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interactive LUCKY SPIN wheel modal opened from the Lobby:
 *  - 8 colorful prize slices awarding Coins and $ Cash
 *  - First spin (and every 5 minutes) is FREE; extra spins cost 100 Coins
 *  - Smooth decelerating spin animation + instant persistent reward
 */
class LuckySpinView(ctx: Context) : View(ctx) {
    private class Slice(val label: String, val cash: Int, val coins: Int, val col: Int)

    private val slices = arrayOf(
        Slice("+$5", 5, 0, 0xFF0E7490.toInt()),
        Slice("+100 C", 0, 100, 0xFF1D4ED8.toInt()),
        Slice("+$15", 15, 0, 0xFF047857.toInt()),
        Slice("+200 C", 0, 200, 0xFF7C3AED.toInt()),
        Slice("+$25", 25, 0, 0xFFB45309.toInt()),
        Slice("+350 C", 0, 350, 0xFF0F766E.toInt()),
        Slice("+$50", 50, 0, 0xFFBE123C.toInt()),
        Slice("+500 C", 0, 500, 0xFF4338CA.toInt())
    )

    var account: Account? = null
    var onClose: (() -> Unit)? = null
    var onRewarded: ((String) -> Unit)? = null
    var onSpinCompleteAd: (() -> Unit)? = null
    var onSound: ((String) -> Unit)? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val closeR = RectF()
    private val spinR = RectF()
    private val panelR = RectF()
    private val oval = RectF()
    private val ptrPath = Path()

    private var angleDeg = 0f
    private var spinning = false
    private var startAngle = 0f
    private var targetAngle = 0f
    private var animStartNs = 0L
    private var winSlice = -1
    private var resultMsg = ""
    private var pressed = 0

    companion object {
        private const val PREF_FILE = "sigmex"
        private const val PREF_KEY = "lucky_spin_next_ms"
        private const val FREE_COOLDOWN_MS = 5 * 60 * 1000L
        private const val EXTRA_COST_COINS = 100L
    }

    fun open() {
        resultMsg = ""
        spinning = false
        pressed = 0
        visibility = VISIBLE
        bringToFront()
        invalidate()
    }

    fun close() {
        if (!spinning) {
            visibility = GONE
            onClose?.invoke()
        }
    }

    private fun nextFreeMs(): Long =
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE).getLong(PREF_KEY, 0L)

    private fun markFreeUsed() {
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE).edit()
            .putLong(PREF_KEY, System.currentTimeMillis() + FREE_COOLDOWN_MS).apply()
    }

    private fun isFreeNow(): Boolean = System.currentTimeMillis() >= nextFreeMs()

    private fun startSpin() {
        if (spinning) return
        val a = account ?: return
        val free = isFreeNow()
        if (!free) {
            if (a.coins < EXTRA_COST_COINS) {
                resultMsg = "NEED $EXTRA_COST_COINS COINS OR WAIT FOR FREE SPIN"
                invalidate()
                return
            }
            a.coins -= EXTRA_COST_COINS
        } else {
            markFreeUsed()
        }
        winSlice = kotlin.random.Random.nextInt(slices.size)
        val step = 360f / slices.size
        // Pointer sits at top (270 deg). When wheel rotates by angleDeg clockwise, slice i center (i*step + step/2) lands at 270 deg.
        val sliceCenter = winSlice * step + step * 0.5f
        val desiredMod = ((270f - sliceCenter) % 360f + 360f) % 360f
        val curMod = ((angleDeg % 360f) + 360f) % 360f
        var delta = desiredMod - curMod
        if (delta < 0f) delta += 360f
        startAngle = angleDeg
        targetAngle = angleDeg + 360f * 5f + delta
        animStartNs = System.nanoTime()
        spinning = true
        resultMsg = ""
        onSound?.invoke("jump")
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        p.style = Paint.Style.FILL; p.shader = null
        p.color = 0xBD030912.toInt()
        c.drawRect(0f, 0f, w, h, p)

        val mw = minOf(w * 0.88f, 520f * d)
        val mh = minOf(h * 0.88f, 360f * d)
        panelR.set(w / 2f - mw / 2f, h / 2f - mh / 2f, w / 2f + mw / 2f, h / 2f + mh / 2f)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PANEL_DARK, panelR)

        val hdrR = RectF(panelR.left + 26f * d, panelR.top - 14f * d, panelR.right - 56f * d, panelR.top + 28f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HEADER, hdrR)
        WoodUi.drawText3dFit(c, "LUCKY SPIN WHEEL", hdrR.centerX(), hdrR.centerY() + 6f * d, 16f * d, hdrR.width() * 0.84f, mainCol = 0xFFFFF3C4.toInt(), spacing = 0.08f)

        val cs = 36f * d
        closeR.set(panelR.right - cs - 8f * d, panelR.top + 8f * d, panelR.right - 8f * d, panelR.top + 8f * d + cs)
        WoodUi.drawPlaque(c, context, WoodUi.Style.SQUARE, closeR, pressed = pressed == 2)
        WoodUi.drawText3d(c, "X", closeR.centerX(), closeR.centerY() + 6f * d, 16f * d, mainCol = Color.WHITE)

        if (spinning) {
            val dur = 3.2f
            val t = ((System.nanoTime() - animStartNs) / 1e9f / dur).coerceIn(0f, 1f)
            val ease = 1f - (1f - t) * (1f - t) * (1f - t)
            angleDeg = startAngle + (targetAngle - startAngle) * ease
            if (t >= 1f) {
                spinning = false
                val sl = slices[winSlice]
                account?.let { a ->
                    if (sl.cash > 0) a.diamonds += sl.cash
                    if (sl.coins > 0) a.coins += sl.coins
                }
                resultMsg = if (sl.cash > 0) "WON $${sl.cash} CASH!" else "WON +${sl.coins} COINS!"
                onSound?.invoke("pickup")
                onRewarded?.invoke(resultMsg)
                postDelayed({ onSpinCompleteAd?.invoke() }, 450L)
            } else {
                postInvalidateOnAnimation()
            }
        }

        // Wheel on left half of modal
        val wr = minOf(mh * 0.36f, mw * 0.25f)
        val wcx = panelR.left + wr + 32f * d
        val wcy = panelR.centerY() + 8f * d
        oval.set(wcx - wr, wcy - wr, wcx + wr, wcy + wr)

        // Outer gold rim
        p.style = Paint.Style.FILL; p.color = 0xFF3E2208.toInt(); c.drawCircle(wcx, wcy, wr + 9f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 4f * d; p.color = Ui.GOLD_LIGHT; c.drawCircle(wcx, wcy, wr + 6f * d, p)

        val step = 360f / slices.size
        p.style = Paint.Style.FILL
        for (i in slices.indices) {
            val st = angleDeg + i * step
            p.color = slices[i].col
            c.drawArc(oval, st, step, true, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = 0xAAFFF3C4.toInt()
            c.drawArc(oval, st, step, true, p)
            p.style = Paint.Style.FILL

            val midRad = Math.toRadians((st + step * 0.5f).toDouble())
            val tx = wcx + (cos(midRad) * wr * 0.64f).toFloat()
            val ty = wcy + (sin(midRad) * wr * 0.64f).toFloat()
            val sv = c.save(); c.rotate(st + step * 0.5f, tx, ty)
            WoodUi.drawText3dFit(c, slices[i].label, tx, ty + 4f * d, 11.5f * d, wr * 0.44f, mainCol = Color.WHITE)
            c.restoreToCount(sv)
        }

        // Hub
        p.style = Paint.Style.FILL; p.color = Ui.GOLD; c.drawCircle(wcx, wcy, wr * 0.17f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = Ui.INK; c.drawCircle(wcx, wcy, wr * 0.17f, p)

        // Top pointer triangle
        ptrPath.rewind()
        ptrPath.moveTo(wcx - 10f * d, wcy - wr - 14f * d)
        ptrPath.lineTo(wcx + 10f * d, wcy - wr - 14f * d)
        ptrPath.lineTo(wcx, wcy - wr + 8f * d)
        ptrPath.close()
        p.style = Paint.Style.FILL; p.color = Ui.GOLD_LIGHT; c.drawPath(ptrPath, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f * d; p.color = Ui.INK; c.drawPath(ptrPath, p)
        p.style = Paint.Style.FILL

        // Right info & SPIN button
        val rx0 = wcx + wr + 24f * d
        val rx1 = panelR.right - 20f * d
        val rcx = (rx0 + rx1) / 2f
        val rw = (rx1 - rx0).coerceAtLeast(80f * d)

        val a = account
        WoodUi.drawText3dFit(c, "CASH: $${a?.diamonds ?: 0}   COINS: ${a?.coins ?: 0}", rcx, panelR.top + 66f * d, 13f * d, rw, mainCol = Ui.GREEN_LIGHT)
        val free = isFreeNow()
        val waitSec = ((nextFreeMs() - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L).toInt()
        val subTxt = if (free) "FREE DAILY SPIN READY!" else "FREE IN ${waitSec / 60}m ${waitSec % 60}s  ·  EXTRA: 100 COINS"
        WoodUi.drawText3dFit(c, subTxt, rcx, panelR.top + 96f * d, 11.5f * d, rw, mainCol = 0xFFE2E8F0.toInt(), tech = false)
        if (!free && !spinning) postInvalidateDelayed(1000L)

        if (resultMsg.isNotEmpty()) {
            val resBox = RectF(rx0, panelR.centerY() - 22f * d, rx1, panelR.centerY() + 24f * d)
            WoodUi.drawPlaque(c, context, WoodUi.Style.PILL, resBox)
            WoodUi.drawText3dFit(c, resultMsg, resBox.centerX(), resBox.centerY() + 5f * d, 14.5f * d, resBox.width() * 0.86f, mainCol = Ui.GOLD_LIGHT)
        } else {
            WoodUi.drawText3dFit(c, "WIN UP TO $50 CASH OR 500 COINS!", rcx, panelR.centerY() + 4f * d, 12.5f * d, rw, mainCol = 0xFFFFF3C4.toInt(), tech = false)
        }

        val bw = minOf(rw, 190f * d); val bh = 48f * d
        spinR.set(rcx - bw / 2f, panelR.bottom - bh - 22f * d, rcx + bw / 2f, panelR.bottom - 22f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, spinR, pressed = pressed == 1, dim = spinning)
        val btnTxt = when {
            spinning -> "SPINNING..."
            free -> "SPIN FREE!"
            else -> "SPIN (100 C)"
        }
        WoodUi.drawText3dFit(c, btnTxt, spinR.centerX(), spinR.centerY() + 6f * d, 16f * d, spinR.width() * 0.82f, mainCol = 0xFFFFF5C0.toInt())
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = when {
                    spinR.contains(e.x, e.y) -> 1
                    closeR.contains(e.x, e.y) -> 2
                    else -> 0
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val p0 = pressed; pressed = 0; invalidate()
                if (p0 == 1 && spinR.contains(e.x, e.y)) startSpin()
                else if (p0 == 2 && closeR.contains(e.x, e.y) && !spinning) onClose?.invoke()
            }
            MotionEvent.ACTION_CANCEL -> { pressed = 0; invalidate() }
        }
        return true
    }
}
