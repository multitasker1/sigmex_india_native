package com.dustline.game

import android.content.Context
import android.graphics.*

/**
 * Shared Sigmex UI engine for:
 *  - Wooden plaques & signboard frames (extracted cleanly into res/drawable/img_wood_*.png)
 *  - Neon tactical HUD bars (res/drawable/img_hud_bar_*.png)
 *  - Circular-masked SIGMEX INDIA 3D emblem logo (res/drawable/img_sigmex_logo.jpg)
 *  - Crisp 3D extruded bold game typography across all menus, buttons, and HUD labels.
 */
object WoodUi {
    enum class Style {
        HEADER,
        PANEL_DARK,
        PLANK_DARK,
        PLANK_LIGHT,
        BTN,
        CARD,
        PILL,
        SQUARE,
        HUD_BLUE,
        HUD_GOLD,
        HUD_GREEN
    }

    private val bmpCache = HashMap<Int, Bitmap?>()
    private var circleLogo: Bitmap? = null
    private val imgP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val txtP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pressedFilter = LightingColorFilter(0xFFD2D2D2.toInt(), 0)
    private val darkDimFilter = LightingColorFilter(0xFFA0A0A0.toInt(), 0)

    private fun resId(style: Style): Int = when (style) {
        Style.HEADER -> R.drawable.img_wood_header
        Style.PANEL_DARK -> R.drawable.img_wood_panel_dark
        Style.PLANK_DARK -> R.drawable.img_wood_plank_dark
        Style.PLANK_LIGHT -> R.drawable.img_wood_plank_light
        Style.BTN -> R.drawable.img_wood_btn
        Style.CARD -> R.drawable.img_wood_card
        Style.PILL -> R.drawable.img_wood_pill
        Style.SQUARE -> R.drawable.img_wood_square
        Style.HUD_BLUE -> R.drawable.img_hud_bar_blue
        Style.HUD_GOLD -> R.drawable.img_hud_bar_gold
        Style.HUD_GREEN -> R.drawable.img_hud_bar_green
    }

    private fun loadBmp(ctx: Context, id: Int): Bitmap? {
        bmpCache[id]?.let { if (!it.isRecycled) return it }
        val b = try { BitmapFactory.decodeResource(ctx.resources, id) } catch (_: Throwable) { null }
        bmpCache[id] = b
        return b
    }

    /** Returns circular-cropped transparent-corner SIGMEX INDIA 3D medallion bitmap. */
    fun logo(ctx: Context): Bitmap? {
        circleLogo?.let { if (!it.isRecycled) return it }
        val raw = loadBmp(ctx, R.drawable.img_sigmex_logo) ?: return null
        val sz = minOf(raw.width, raw.height)
        val out = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val r = sz * 0.485f
        val path = Path().apply { addCircle(sz / 2f, sz / 2f, r, Path.Direction.CW) }
        cv.clipPath(path)
        cv.drawBitmap(raw, Rect(0, 0, raw.width, raw.height), RectF(0f, 0f, sz.toFloat(), sz.toFloat()), p)
        circleLogo = out
        return out
    }

    /** Draw a rustic wooden plaque or cyber HUD bar inside [rect]. */
    fun drawPlaque(
        c: Canvas,
        ctx: Context,
        style: Style,
        rect: RectF,
        pressed: Boolean = false,
        dim: Boolean = false,
        alpha: Int = 255
    ) {
        if (rect.width() <= 1f || rect.height() <= 1f) return
        val b = loadBmp(ctx, resId(style))
        if (b != null && !b.isRecycled) {
            imgP.alpha = alpha.coerceIn(0, 255)
            imgP.colorFilter = when {
                pressed -> pressedFilter
                dim -> darkDimFilter
                else -> null
            }
            c.drawBitmap(b, null, rect, imgP)
            imgP.colorFilter = null
            imgP.alpha = 255
        } else {
            val fp = Paint(Paint.ANTI_ALIAS_FLAG)
            fp.color = if (pressed) 0xFF7A4419.toInt() else 0xFF5D3416.toInt()
            fp.alpha = alpha
            c.drawRoundRect(rect, 8f, 8f, fp)
        }
    }

    /** Draws circular SIGMEX INDIA 3D emblem centered at (cx, cy). */
    fun drawLogo(c: Canvas, ctx: Context, cx: Float, cy: Float, radius: Float) {
        val b = logo(ctx) ?: return
        val gp = Paint(Paint.ANTI_ALIAS_FLAG)
        gp.shader = RadialGradient(
            cx, cy, radius * 1.25f,
            intArrayOf(0x6638BDF8, 0x3310B981, 0x00000000),
            floatArrayOf(0.55f, 0.80f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, radius * 1.25f, gp)
        gp.shader = null
        imgP.alpha = 255
        imgP.colorFilter = null
        c.drawBitmap(b, null, RectF(cx - radius, cy - radius, cx + radius, cy + radius), imgP)
    }

    /**
     * Draws circular SIGMEX INDIA 3D logo to the LEFT of the rustic wooden signboard banner,
     * centered horizontally as one compact group at bottom-middle.
     */
    fun drawLogoWithBanner(
        c: Canvas,
        ctx: Context,
        cx: Float,
        bottomY: Float,
        logoDiam: Float,
        d: Float,
        bannerText: String = "SIGMEX INDIA",
        bannerRectOut: RectF? = null
    ) {
        val banH = (logoDiam * 0.56f).coerceIn(26f * d, 40f * d)
        val r = (banH * 0.62f).coerceIn(16f * d, 26f * d)
        val banW = maxOf(logoDiam * 2.25f, 152f * d)
        val gap = 8f * d
        val totalW = r * 2f + gap + banW
        val groupLeft = cx - totalW * 0.5f
        val banTop = bottomY - banH
        val logoCx = groupLeft + r
        val logoCy = banTop + banH * 0.5f
        drawLogo(c, ctx, logoCx, logoCy, r)
        val br = RectF(groupLeft + r * 2f + gap, banTop, groupLeft + totalW, bottomY)
        bannerRectOut?.set(RectF(groupLeft, banTop, groupLeft + totalW, bottomY))
        drawPlaque(c, ctx, Style.HEADER, br)
        drawText3dFit(
            c, bannerText, br.centerX(), br.centerY() + banH * 0.16f,
            banH * 0.48f, banW * 0.80f,
            mainCol = 0xFFFFF3C4.toInt(),
            strokeCol = 0xFF2B1304.toInt(),
            extrudeCol = 0xFF140700.toInt(),
            spacing = 0.10f
        )
    }

    private fun pickTypeface(text: String, tech: Boolean): Typeface {
        for (i in text.indices) {
            if (text[i] in '\u0900'..'\u097F') return Typeface.DEFAULT_BOLD
        }
        return if (tech) Ui.FONT_TECH else Ui.FONT_BOLD
    }

    /** Draws a ceremonial saffron flag (Bhagwa Dhwaja) anchored at pole bottom-center (cx, bottomY). */
    fun drawSaffronFlag(
        c: Canvas,
        cx: Float,
        bottomY: Float,
        height: Float,
        alpha: Int = 255,
        wave: Float = 0f
    ) {
        val al = alpha.coerceIn(0, 255)
        if (al <= 0 || height <= 2f) return
        val topY = bottomY - height
        val poleW = maxOf(2f, height * 0.065f)
        val flagW = height * 0.78f
        val flagH = height * 0.56f
        val w1 = kotlin.math.sin(wave * 5.2f) * height * 0.032f
        val w2 = kotlin.math.cos(wave * 4.4f) * height * 0.038f

        val fp = Paint(Paint.ANTI_ALIAS_FLAG)
        // Shadow behind pole & flag
        fp.color = ((al * 0.45f).toInt() shl 24) or 0x1A0800
        fp.style = Paint.Style.FILL
        c.drawRoundRect(cx - poleW * 0.5f + poleW * 0.4f, topY + poleW * 0.4f, cx + poleW * 0.5f + poleW * 0.4f, bottomY + poleW * 0.4f, poleW * 0.5f, poleW * 0.5f, fp)

        // Flag cloth (double-pennant triangular Bhagwa Dhwaja)
        val path = Path().apply {
            moveTo(cx + poleW * 0.25f, topY + height * 0.11f)
            quadTo(cx + flagW * 0.52f, topY + height * 0.15f + w1, cx + flagW, topY + height * 0.23f + w2)
            lineTo(cx + flagW * 0.64f, topY + height * 0.37f - w1 * 0.6f)
            lineTo(cx + flagW * 0.94f, topY + height * 0.48f - w2)
            quadTo(cx + flagW * 0.48f, topY + flagH + height * 0.08f + w1, cx + poleW * 0.25f, topY + flagH + height * 0.11f)
            close()
        }
        fp.shader = LinearGradient(
            cx, topY + height * 0.11f, cx + flagW, topY + flagH,
            ((al shl 24) or 0xFF5E00), ((al shl 24) or 0xFF9E1B),
            Shader.TileMode.CLAMP
        )
        c.drawPath(path, fp)
        fp.shader = null

        // Crisp golden border on flag
        fp.style = Paint.Style.STROKE
        fp.strokeWidth = maxOf(1.2f, height * 0.032f)
        fp.color = ((al shl 24) or 0xFFE066)
        c.drawPath(path, fp)

        // Wooden/golden flagpole + top kalash orb
        fp.style = Paint.Style.FILL
        fp.shader = LinearGradient(
            cx - poleW * 0.5f, topY, cx + poleW * 0.5f, bottomY,
            ((al shl 24) or 0xFFD966), ((al shl 24) or 0x8B4513),
            Shader.TileMode.CLAMP
        )
        c.drawRoundRect(cx - poleW * 0.5f, topY + height * 0.07f, cx + poleW * 0.5f, bottomY, poleW * 0.5f, poleW * 0.5f, fp)
        fp.shader = null
        fp.color = ((al shl 24) or 0xFFD700)
        c.drawCircle(cx, topY + height * 0.06f, poleW * 0.85f, fp)
    }

    /**
     * Draws crisp 3D extruded bold text (thick bottom-right 3D depth + crisp dark outline + bright face).
     * Automatically skips heavy blur calls so UI renders smoothly at 60 FPS on any device.
     */
    fun drawText3d(
        c: Canvas,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        mainCol: Int = Color.WHITE,
        strokeCol: Int = 0xFF1B0D04.toInt(),
        extrudeCol: Int = 0xFF0A0401.toInt(),
        depthPx: Float = 0f,
        align: Paint.Align = Paint.Align.CENTER,
        spacing: Float = 0.04f,
        tech: Boolean = true
    ) {
        if (text.isEmpty() || size <= 1f) return
        val alpha = (mainCol ushr 24) and 0xFF
        if (alpha <= 0) return

        txtP.shader = null
        txtP.typeface = pickTypeface(text, tech)
        txtP.textSize = size
        txtP.textAlign = align
        txtP.letterSpacing = if (txtP.typeface === Typeface.DEFAULT_BOLD) 0f else spacing

        val depth = if (depthPx > 0f) depthPx else (size * 0.11f).coerceIn(1.5f, 6f)
        val steps = maxOf(2, depth.toInt().coerceAtMost(5))
        val exAlphaCol = ((alpha * 0.92f).toInt() shl 24) or (extrudeCol and 0x00FFFFFF)
        val stAlphaCol = ((alpha * 0.95f).toInt() shl 24) or (strokeCol and 0x00FFFFFF)

        // 1. Extruded 3D depth steps
        txtP.style = Paint.Style.FILL_AND_STROKE
        txtP.strokeWidth = maxOf(1.2f, size * 0.10f)
        txtP.strokeJoin = Paint.Join.ROUND
        txtP.color = exAlphaCol
        for (i in steps downTo 1) {
            val k = i.toFloat() / steps * depth
            c.drawText(text, x + k * 0.55f, y + k, txtP)
        }

        // 2. Crisp dark contour around main face
        txtP.style = Paint.Style.STROKE
        txtP.strokeWidth = maxOf(1.6f, size * 0.12f)
        txtP.color = stAlphaCol
        c.drawText(text, x, y, txtP)

        // 3. Bright bold front face
        txtP.style = Paint.Style.FILL
        txtP.color = mainCol
        c.drawText(text, x, y, txtP)

        txtP.letterSpacing = 0f
        txtP.textAlign = Paint.Align.LEFT
    }

    /** Scales [size] down if [text] exceeds [maxW], then draws with [drawText3d]. */
    fun drawText3dFit(
        c: Canvas,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        maxW: Float,
        mainCol: Int = Color.WHITE,
        strokeCol: Int = 0xFF1B0D04.toInt(),
        extrudeCol: Int = 0xFF0A0401.toInt(),
        align: Paint.Align = Paint.Align.CENTER,
        spacing: Float = 0.04f,
        tech: Boolean = true
    ) {
        val tf = pickTypeface(text, tech)
        txtP.typeface = tf
        txtP.textSize = size
        txtP.letterSpacing = if (tf === Typeface.DEFAULT_BOLD) 0f else spacing
        val tw = txtP.measureText(text)
        val fitSize = if (tw > maxW && tw > 0f) maxOf(7f, size * (maxW / tw)) else size
        txtP.letterSpacing = 0f
        drawText3d(c, text, x, y, fitSize, mainCol, strokeCol, extrudeCol, 0f, align, spacing, tech)
    }

    fun measure(text: String, size: Float, spacing: Float = 0.04f, tech: Boolean = true): Float {
        val tf = pickTypeface(text, tech)
        txtP.typeface = tf
        txtP.textSize = size
        txtP.letterSpacing = if (tf === Typeface.DEFAULT_BOLD) 0f else spacing
        val w = txtP.measureText(text)
        txtP.letterSpacing = 0f
        return w
    }
}
