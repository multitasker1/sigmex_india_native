package com.dustline.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser

/** Sigmex India palette: deep obsidian-slate panels, tactical sky-blue & emerald-green gradients, and cash/coin tokens. */
object Ui {
    const val BLUE = 0xFF0284C7.toInt()
    const val BLUE_LIGHT = 0xFF38BDF8.toInt()
    const val BLUE_DARK = 0xFF0369A1.toInt()
    const val GREEN = 0xFF10B981.toInt()
    const val GREEN_LIGHT = 0xFF34D399.toInt()
    const val GREEN_DARK = 0xFF047857.toInt()

    const val GOLD = 0xFFF59E0B.toInt()
    const val GOLD_LIGHT = 0xFFFBBF24.toInt()
    const val GOLD_DARK = 0xFFB45309.toInt()
    const val CASH = 0xFF10B981.toInt()
    const val CASH_LIGHT = 0xFF34D399.toInt()
    const val CASH_DARK = 0xFF047857.toInt()
    /** Per-page accents (settings tabs, store, character, vault, profile, rank, missions). */
    const val ACCENT_BLUE = 0xFF38BDF8.toInt()
    const val ACCENT_TEAL = 0xFF10B981.toInt()
    const val ACCENT_GREEN = 0xFF4ADE80.toInt()
    const val ACCENT_VIOLET = 0xFF22D3EE.toInt()
    const val ACCENT_ROSE = 0xFF34D399.toInt()
    const val PANEL_A = 0xF20D1A2B.toInt()
    const val PANEL_B = 0xCC07101C.toInt()
    const val INK = 0xFF07101B.toInt()
    const val WHITE = Color.WHITE

    /** Accent colour of a page / tab across the Blue-Emerald spectrum. */
    fun accentFor(index: Int): Int = when (index % 5) {
        0 -> ACCENT_BLUE
        1 -> ACCENT_TEAL
        2 -> ACCENT_GREEN
        3 -> ACCENT_VIOLET
        else -> ACCENT_ROSE
    }

    var FONT_BOLD: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    var FONT_MED: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    var FONT_TECH: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    fun init(c: Context) {
        try {
            FONT_BOLD = ResourcesCompat.getFont(c, R.font.space_grotesk) ?: FONT_BOLD
            FONT_MED = ResourcesCompat.getFont(c, R.font.plus_jakarta_sans) ?: FONT_MED
            FONT_TECH = ResourcesCompat.getFont(c, R.font.chakra_petch) ?: FONT_BOLD
        } catch (_: Throwable) { }
    }

    fun dp(c: Context, v: Float) = v * c.resources.displayMetrics.density

    /** Rebuild an SVG path-data string as an Android Path scaled to a box of `size` px. */
    fun svg(d: String, viewBox: Float, size: Float): Path {
        val p = PathParser.createPathFromPathData(d)
        val m = android.graphics.Matrix()
        m.setScale(size / viewBox, size / viewBox)
        p.transform(m)
        return p
    }

    /** The yellow/black diagonal hazard stripe used under buttons in the HTML. */
    fun hatch(c: Canvas, l: Float, t: Float, r: Float, b: Float, a: Int, bcol: Int, step: Float) {
        val save = c.save()
        c.clipRect(l, t, r, b)
        val pa = Paint().apply { color = a; style = Paint.Style.FILL }
        c.drawRect(l, t, r, b, pa)
        val pb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bcol; style = Paint.Style.FILL }
        var x = l - (b - t)
        while (x < r) {
            val path = Path()
            path.moveTo(x, b); path.lineTo(x + step, b); path.lineTo(x + step + (b - t), t); path.lineTo(x + (b - t), t); path.close()
            c.drawPath(path, pb)
            x += step * 2
        }
        c.restoreToCount(save)
    }

    fun polygon(vararg pts: Float): Path {
        val p = Path()
        p.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) { p.lineTo(pts[i], pts[i + 1]); i += 2 }
        p.close()
        return p
    }
}
