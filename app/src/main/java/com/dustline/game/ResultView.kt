package com.dustline.game

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

/**
 * Result screen after a match (after a WINNER celebration or after the spectate BACK).
 * The game's own lobby background and the player's 3D character (LobbyAvatarView, standing still) stay behind this view.
 *  - top left: mode + map
 *  - top centre: placement "#rank / players" (win = #1, elimination = number of players still alive + you), WINNER ! / MATCH OVER
 *  - in front of the character: name card with ELIMINATIONS and DAMAGE
 *  - bottom left: survival time + XP / coins, bottom right: BACK (-> loading -> lobby)
 * All sizes are relative to the screen height (u = height / 1080).
 */
class ResultView(ctx: Context) : View(ctx) {
    var onBack: (() -> Unit)? = null
    /** "WATCH VIDEO - 2X COINS" tapped: MainActivity shows the rewarded ad and, when it was watched to the end, doubles this match's coins. */
    var onWatchAd: (() -> Unit)? = null
    var onSound: ((String) -> Unit)? = null
    /** the button is drawn / tappable only while an ad is loaded (like the lobby button) and the coins were not doubled yet */
    var adReady: (() -> Boolean)? = null
    /** true after the ad reward was given: coins shown as doubled, button gone (one double per match) */
    var doubled = false; private set
    private var note: String? = null
    private var noteAt = 0L
    private var adA = 0f
    private var adPressed = false
    private val adR = RectF()
    private val tri = Path()

    private var sum: MatchSummary? = null
    private var name = ""
    private var shownAt = 0L
    private var pressed = false
    private val backR = RectF()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun show(s: MatchSummary, playerName: String) {
        sum = s; name = playerName.uppercase(); shownAt = System.nanoTime(); pressed = false
        doubled = false; note = null; adA = 0.55f; adPressed = false; adR.setEmpty()
        visibility = VISIBLE; bringToFront(); invalidate()
    }

    /** coins this match gave (the amount the ad doubles) */
    fun matchCoins(): Int = sum?.coins ?: 0
    /** ad reward given: show the doubled coins and hide the button */
    fun markDoubled() { doubled = true; note = "COINS DOUBLED!"; noteAt = System.nanoTime(); invalidate() }
    fun setNote(t: String) { note = t; noteAt = System.nanoTime(); invalidate() }

    private fun ease(x: Float): Float { val t = x.coerceIn(0f, 1f); return 1f - (1f - t) * (1f - t) * (1f - t) }

    override fun onDraw(c: Canvas) {
        val s = sum ?: return
        val w = width.toFloat(); val h = height.toFloat(); val u = h / 1080f
        val age = (System.nanoTime() - shownAt) / 1e9f
        val fade = ease(age / 0.45f)
        fun a(col: Int, k: Float = 1f): Int = (((col ushr 24) * fade * k).toInt().coerceIn(0, 255) shl 24) or (col and 0x00FFFFFF)

        p.style = Paint.Style.FILL; p.shader = null; p.typeface = Ui.FONT_BOLD; p.letterSpacing = 0f; p.textAlign = Paint.Align.LEFT
        // soft shades so the texts read on any background
        p.shader = LinearGradient(0f, 0f, 0f, h * 0.38f, a(0x99000000.toInt()), 0x00000000, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h * 0.38f, p)
        p.shader = LinearGradient(0f, h * 0.8f, 0f, h, 0x00000000, a(0xAA000000.toInt()), Shader.TileMode.CLAMP); c.drawRect(0f, h * 0.8f, w, h, p); p.shader = null

        // ---- top left
        WoodUi.drawText3d(c, "BATTLE ROYALE", 40f * u, 62f * u, 34f * u, mainCol = a(Color.WHITE), align = Paint.Align.LEFT)
        WoodUi.drawText3d(c, "SIGMEX INDIA ISLAND", 40f * u, 96f * u, 26f * u, mainCol = a(0xFFB7C6D6.toInt()), align = Paint.Align.LEFT)

        // ---- rank  #N / total + title banner (top-left, keeping 3D character face in centre completely clear)
        val pop = 1f + 0.35f * (1f - ease((age - 0.1f) / 0.5f))
        val rankTxt = "#${s.place}"; val totTxt = "/${s.total}"
        val rs = 132f * u; val ts = 76f * u
        p.textSize = rs; val rw = p.measureText(rankTxt)
        val x0 = 40f * u; val by = 228f * u
        c.save(); c.scale(pop, pop, x0 + rw * 0.5f, by - rs * 0.35f)
        WoodUi.drawText3d(c, rankTxt, x0, by, rs, mainCol = a(if (s.won) Ui.GOLD else 0xFFFFC94D.toInt()), align = Paint.Align.LEFT)
        WoodUi.drawText3d(c, totTxt, x0 + rw + 6f * u, by, ts, mainCol = a(0xFFC9D2DC.toInt(), 0.90f), align = Paint.Align.LEFT)
        c.restore()
        val banW = 430f * u; val banH = 68f * u
        val titlePlaque = RectF(40f * u, by + 16f * u, 40f * u + banW, by + 16f * u + banH)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HEADER, titlePlaque, alpha = (fade * 245).toInt())
        if (s.won) {
            val flagH = banH * 0.72f
            val flagCx = titlePlaque.left + 40f * u
            WoodUi.drawSaffronFlag(c, flagCx, titlePlaque.centerY() + flagH * 0.48f, flagH, alpha = (fade * 255).toInt(), wave = age)
            WoodUi.drawText3dFit(
                c, "जय जय श्री राम",
                titlePlaque.centerX() + 26f * u, titlePlaque.centerY() + 13f * u, 36f * u, banW * 0.68f,
                mainCol = a(0xFFFFF3C4.toInt()), spacing = 0f, tech = false
            )
        } else {
            WoodUi.drawText3dFit(
                c, "राम राम",
                titlePlaque.centerX(), titlePlaque.centerY() + 14f * u, 40f * u, banW * 0.80f,
                mainCol = a(0xFFFFF3C4.toInt()), spacing = 0f, tech = false
            )
        }

        // ---- name card in front of the character
        val cw = 500f * u; val chh = 204f * u
        val cl = w / 2 - cw / 2; val ct = h * 0.59f
        val card = RectF(cl, ct, cl + cw, ct + chh)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PANEL_DARK, card, alpha = (fade * 245).toInt())
        p.color = a(Ui.GOLD); c.drawRect(card.left + 12f * u, card.top + 16f * u, card.left + 18f * u, card.bottom - 16f * u, p)
        WoodUi.drawText3dFit(c, name, card.left + 32f * u, card.top + 56f * u, 38f * u, cw - 68f * u, mainCol = a(0xFFFFF3C4.toInt()), align = Paint.Align.LEFT)
        p.color = a(0x33FFFFFF); c.drawRect(card.left + 32f * u, card.top + 72f * u, card.right - 32f * u, card.top + 73.5f * u, p)
        // rows
        fun row(y: Float, label: String, value: String) {
            WoodUi.drawText3d(c, label, card.left + 32f * u, y, 28f * u, mainCol = a(0xFFE4E9EF.toInt()), align = Paint.Align.LEFT)
            WoodUi.drawText3d(c, value, card.right - 32f * u, y, 32f * u, mainCol = a(Ui.GOLD_LIGHT), align = Paint.Align.RIGHT)
        }
        row(card.top + 117f * u, "ELIMINATIONS", s.kills.toString())
        row(card.top + 163f * u, "DAMAGE", s.damage.toString())

        // ---- bottom left: time + rewards
        val mins = s.time.toInt() / 60; val secs = s.time.toInt() % 60
        WoodUi.drawText3d(c, "SURVIVAL TIME  " + String.format(java.util.Locale.US, "%d:%02d", mins, secs), 40f * u, h - 74f * u, 26f * u, mainCol = a(0xFFB7C6D6.toInt()), align = Paint.Align.LEFT)
        val shownCoins = if (doubled) s.coins * 2 else s.coins
        WoodUi.drawText3d(
            c, "+${s.xp} XP     +$shownCoins COINS" + (if (doubled) "  (2X)" else ""),
            40f * u, h - 34f * u, 30f * u, mainCol = a(Ui.GOLD_LIGHT), align = Paint.Align.LEFT
        )

        // ---- bottom right: BACK
        val bw = 300f * u; val bh = 96f * u
        backR.set(w - 40f * u - bw, h - 36f * u - bh, w - 40f * u, h - 36f * u)
        WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, backR, pressed = pressed, alpha = (fade * 255).toInt())
        WoodUi.drawText3d(c, "BACK", backR.centerX(), backR.centerY() + 14f * u, 38f * u, mainCol = a(0xFFFFF3C4.toInt()))

        // ---- WATCH VIDEO (ad): 2X COINS, left of BACK. Fades in once an ad is loaded; gone after the reward.
        val showBtn = !doubled
        val loaded = adReady?.invoke() ?: false
        val tgt = if (!showBtn) 0f else if (loaded) 1f else 0.55f
        adA += (tgt - adA) * 0.15f; if (kotlin.math.abs(tgt - adA) < 0.02f) adA = tgt
        if (showBtn) postInvalidateOnAnimation()
        if (adA > 0f && showBtn) {
            val aw = 400f * u
            adR.set(backR.left - 28f * u - aw, backR.top, backR.left - 28f * u, backR.bottom)
            val k = if (adPressed) 0.95f else 1f
            val sv = c.save(); c.scale(k, k, adR.centerX(), adR.centerY())
            val fa = fade * adA
            fun b(col: Int) = (((col ushr 24) * fa).toInt().coerceIn(0, 255) shl 24) or (col and 0x00FFFFFF)
            WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, adR, pressed = adPressed, dim = !loaded, alpha = (fa * 255).toInt())
            // film-clip play icon
            val ib = RectF(adR.left + 20f * u, adR.centerY() - 26f * u, adR.left + 72f * u, adR.centerY() + 26f * u)
            p.color = b(0xFF0A1530.toInt()); c.drawRoundRect(ib, 8f * u, 8f * u, p)
            tri.reset(); tri.moveTo(ib.left + 18f * u, ib.top + 13f * u); tri.lineTo(ib.left + 18f * u, ib.bottom - 13f * u); tri.lineTo(ib.right - 12f * u, ib.centerY()); tri.close()
            p.color = b(0xFFFFFFFF.toInt()); c.drawPath(tri, p)
            val tx = (ib.right + adR.right) / 2f
            WoodUi.drawText3d(c, "WATCH VIDEO", tx, adR.centerY() - 6f * u, 25f * u, mainCol = b(0xFFFFFFFF.toInt()))
            WoodUi.drawText3d(c, "2X COINS", tx, adR.centerY() + 30f * u, 33f * u, mainCol = b(Ui.GOLD_LIGHT))
            // red AD tag (top right corner)
            val tg = RectF(adR.right - 52f * u, adR.top - 10f * u, adR.right - 6f * u, adR.top + 20f * u)
            p.color = b(0xFFE0262B.toInt()); c.drawRoundRect(tg, 6f * u, 6f * u, p)
            WoodUi.drawText3d(c, "AD", tg.centerX(), tg.centerY() + 7f * u, 18f * u, mainCol = b(0xFFFFFFFF.toInt()))
            c.restoreToCount(sv)
        } else adR.setEmpty()
        // short status text above the buttons (ad loading / failed / doubled)
        val nt = note
        if (nt != null) {
            if ((System.nanoTime() - noteAt) / 1e9f > 3.5f) note = null
            else WoodUi.drawText3d(c, nt, w / 2, h - 150f * u, 30f * u, mainCol = a(if (doubled) Ui.GOLD_LIGHT else Color.WHITE), spacing = 0.04f)
        }
        if (age < 1.2f || !doubled || note != null) postInvalidateOnAnimation()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (backR.contains(e.x, e.y)) { pressed = true; invalidate() }
                else if (!adR.isEmpty && adR.contains(e.x, e.y)) { adPressed = true; invalidate() }
            }
            MotionEvent.ACTION_UP -> {
                val hit = pressed && backR.contains(e.x, e.y)
                val adHit = adPressed && !adR.isEmpty && adR.contains(e.x, e.y)
                pressed = false; adPressed = false; invalidate()
                if (hit) { onSound?.invoke("click"); onBack?.invoke() } else if (adHit) { onSound?.invoke("click"); onWatchAd?.invoke() }
            }
            MotionEvent.ACTION_CANCEL -> { pressed = false; adPressed = false; invalidate() }
        }
        return true
    }
}
