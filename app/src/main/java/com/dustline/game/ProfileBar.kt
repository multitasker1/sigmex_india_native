package com.dustline.game

import android.content.Context
import android.graphics.*

/**
 * Top-left profile bar mounted on rustic wooden plaques:
 *   [avatar + name/ID/level/XP plaque]  [Coins plaque]  [$ Cash plaque]  [+ plaque]
 */
class ProfileBar {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val plusRect = RectF()
    val cardRect = RectF()
    /** the coin icon + coin number: tapping it opens the COINS -> $ CASH panel */
    val coinRect = RectF()

    fun draw(c: Canvas, a: Account?, x: Float, y: Float, pbh: Float, maxW: Float, d: Float, prof: Profile? = null, ctx: Context? = null) {
        val h = pbh
        val coinTxt = (a?.coins ?: 0L).toString()
        val diaTxt = (a?.diamonds ?: 0L).toString()

        val avL = h * 0.14f
        val tx = avL + h + h * 0.22f
        val lvR = h * 4.45f
        val divX = h * 4.72f
        val coinR = h * 0.26f
        val coinCx = h * 5.28f
        val coinTx = coinCx + coinR + h * 0.18f
        paint.typeface = Ui.FONT_BOLD; paint.textSize = h * 0.40f
        val coinW = paint.measureText(coinTxt)
        val diaX = coinTx + coinW + h * 0.54f
        val diaS = h * 0.54f
        val diaTx = diaX + diaS + h * 0.16f
        val diaW = paint.measureText(diaTxt)
        val pw = h * 0.56f
        val plusL = diaTx + diaW + h * 0.30f
        val barW = plusL + pw + h * 0.45f

        val sc = minOf(1f, (maxW * 0.80f) / barW)
        val sv = c.save()
        c.translate(x, y); c.scale(sc, sc)

        // ---- wooden plaques for profile card, coin counter, cash counter ----
        val cardBox = RectF(0f, 2f * d, divX - 4f * d, h - 2f * d)
        val coinBox = RectF(divX + 2f * d, h * 0.12f, diaX - 8f * d, h * 0.88f)
        val cashBox = RectF(diaX - 4f * d, h * 0.12f, plusL - 4f * d, h * 0.88f)
        if (ctx != null) {
            WoodUi.drawPlaque(c, ctx, WoodUi.Style.PLANK_DARK, cardBox)
            WoodUi.drawPlaque(c, ctx, WoodUi.Style.PLANK_LIGHT, coinBox)
            WoodUi.drawPlaque(c, ctx, WoodUi.Style.PLANK_LIGHT, cashBox)
        } else {
            paint.style = Paint.Style.FILL; paint.shader = null
            paint.shader = LinearGradient(0f, 0f, barW, 0f, 0xEE081728.toInt(), 0xE6071F21.toInt(), Shader.TileMode.CLAMP)
            c.drawRoundRect(RectF(0f, 0f, barW, h), 6f * d, 6f * d, paint); paint.shader = null
        }

        // ---- avatar ----
        val av = RectF(avL, 4f * d, avL + h - 8f * d, h - 4f * d)
        drawAvatar(c, av, prof)

        // ---- name / ID / level / xp ----
        val nm = a?.name ?: "PLAYER"
        WoodUi.drawText3dFit(c, nm, tx, h * 0.44f, h * 0.34f, lvR - tx, mainCol = Color.WHITE, align = Paint.Align.LEFT, tech = false)
        paint.typeface = Ui.FONT_MED; paint.textSize = h * 0.21f; paint.color = 0xFFFFF3C4.toInt(); paint.textAlign = Paint.Align.LEFT
        if (a != null && a.uid.isNotEmpty()) c.drawText("ID: ${a.uid}", tx, h * 0.72f, paint)
        WoodUi.drawText3d(c, "Lv.${a?.level ?: 1}", lvR, h * 0.72f, h * 0.23f, mainCol = Ui.GOLD_LIGHT, align = Paint.Align.RIGHT, tech = false)
        paint.textAlign = Paint.Align.LEFT
        val by = h * 0.84f; val bh = maxOf(2f * d, h * 0.045f)
        paint.color = 0x55000000; c.drawRect(tx, by, lvR, by + bh, paint)
        val progW = (lvR - tx) * (a?.progress ?: 0f).coerceIn(0f, 1f)
        paint.shader = LinearGradient(tx, 0f, lvR, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
        c.drawRect(tx, by, tx + progW, by + bh, paint); paint.shader = null

        // ---- coin ----
        val cy = h / 2f
        Fx.coin(c, coinCx, cy, coinR)
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = Ui.FONT_BOLD; paint.textSize = h * 0.40f
        val fm = paint.fontMetrics
        val ty = cy - (fm.ascent + fm.descent) / 2
        WoodUi.drawText3d(c, coinTxt, coinTx, ty, h * 0.38f, mainCol = 0xFFFFF5C0.toInt(), align = Paint.Align.LEFT, tech = false)

        // ---- cash ($) ----
        Fx.gem(c, diaX + diaS * 0.45f, cy, diaS)
        WoodUi.drawText3d(c, diaTxt, diaTx, ty, h * 0.38f, mainCol = Ui.GREEN_LIGHT, align = Paint.Align.LEFT, tech = false)

        // ---- plus button (wooden square plaque) ----
        val pr = RectF(plusL, cy - pw / 2f, plusL + pw, cy + pw / 2f)
        if (ctx != null) {
            WoodUi.drawPlaque(c, ctx, WoodUi.Style.BTN, pr)
        } else {
            paint.shader = LinearGradient(pr.left, pr.top, pr.right, pr.bottom, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
            c.drawRoundRect(pr, 4f * d, 4f * d, paint); paint.shader = null
        }
        paint.color = Color.WHITE
        val t = pw * 0.13f; val l = pw * 0.28f
        c.drawRect(pr.centerX() - l, pr.centerY() - t, pr.centerX() + l, pr.centerY() + t, paint)
        c.drawRect(pr.centerX() - t, pr.centerY() - l, pr.centerX() + t, pr.centerY() + l, paint)
        c.restoreToCount(sv)

        val pad = h * 0.18f
        plusRect.set(x + (pr.left - pad) * sc, y, x + (pr.right + pad) * sc, y + h * sc)
        cardRect.set(x, y, x + divX * sc, y + h * sc)
        coinRect.set(x + coinBox.left * sc, y, x + coinBox.right * sc, y + h * sc)
    }

    companion object {
        private val avPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun drawAvatar(c: Canvas, r: RectF, prof: Profile?) {
            val p = avPaint
            val dp = DpStore.bitmap
            if (dp != null && !dp.isRecycled) {
                val svd = c.save(); c.clipRect(r)
                p.style = Paint.Style.FILL; p.shader = null; p.isFilterBitmap = true
                c.drawBitmap(dp, null, r, p)
                c.restoreToCount(svd)
                p.style = Paint.Style.STROKE; p.strokeWidth = maxOf(1.5f, r.width() * 0.03f); p.color = Ui.BLUE_LIGHT
                val id = p.strokeWidth / 2f
                c.drawRect(r.left + id, r.top + id, r.right - id, r.bottom - id, p)
                p.style = Paint.Style.FILL
                return
            }
            val sv = c.save(); c.clipRect(r)
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(r.left, r.top, r.right, r.bottom, Ui.BLUE, Ui.GREEN_DARK, Shader.TileMode.CLAMP)
            c.drawRect(r, p); p.shader = null
            val ch = Characters.ALL.firstOrNull { it.id == prof?.char } ?: Characters.ALL[0]
            val sc = r.height() / 54f
            val bottom = r.top + r.height() * 0.46f + 114f * sc
            val area = RectF(r.centerX() - 50f * sc, bottom - 150f * sc, r.centerX() + 50f * sc, bottom)
            PortraitRenderer.draw(c, ch, area, prof?.hairStyle?.ifEmpty { null }, prof?.hair?.ifEmpty { null })
            c.restoreToCount(sv)
            p.style = Paint.Style.STROKE; p.strokeWidth = maxOf(1.5f, r.width() * 0.03f); p.color = Ui.GREEN_LIGHT
            val i = p.strokeWidth / 2f
            c.drawRect(r.left + i, r.top + i, r.right - i, r.bottom - i, p)
            p.style = Paint.Style.FILL
        }
    }
}

object TextUtilsEllipsize {
    fun fit(s: String, p: Paint, w: Float): String {
        if (p.measureText(s) <= w) return s
        var t = s
        while (t.length > 1 && p.measureText("$t…") > w) t = t.dropLast(1)
        return "$t…"
    }
}
