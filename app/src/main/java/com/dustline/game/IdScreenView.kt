package com.dustline.game

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import kotlin.math.max

/** Starting Callsign / ID creation screen with twilight tactical backdrop, wooden plaques, and Sigmex branding. */
class IdScreenView(ctx: Context) : FrameLayout(ctx) {
    var onConfirm: ((String) -> Unit)? = null
    private val input: EditText
    private val err: TextView
    private val bgBmp: Bitmap? = try {
        BitmapFactory.decodeResource(resources, R.drawable.img_india_lobby_bg)
    } catch (_: Throwable) {
        null
    }

    init {
        val d = resources.displayMetrics.density
        setWillNotDraw(false)
        background = object : android.graphics.drawable.Drawable() {
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            override fun draw(c: Canvas) {
                val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
                if (w <= 0f || h <= 0f) return
                c.drawColor(0xFF040D17.toInt())
                val bmp = bgBmp
                if (bmp != null && !bmp.isRecycled) {
                    val s = max(w / bmp.width, h / bmp.height)
                    val vw = w / s; val vh = h / s
                    val sl = ((bmp.width - vw) / 2f).toInt().coerceAtLeast(0)
                    val st = ((bmp.height - vh) / 2f).toInt().coerceAtLeast(0)
                    val crop = Rect(sl, st, (sl + vw).toInt().coerceAtMost(bmp.width), (st + vh).toInt().coerceAtMost(bmp.height))
                    c.drawBitmap(bmp, crop, RectF(0f, 0f, w, h), p)
                }
                p.shader = LinearGradient(0f, 0f, w, h, 0xA8041222.toInt(), 0xBD041B19.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                p.shader = RadialGradient(w * 0.80f, h * 0.16f, w * 0.55f, 0x440284C7, 0x000284C7, Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                p.shader = RadialGradient(w * 0.20f, h * 0.88f, w * 0.55f, 0x4410B981, 0x0010B981, Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                p.shader = null
                // Bottom-middle game logo + wooden signboard banner
                val banW = 190f * d; val banH = 30f * d
                val br = RectF(w * 0.5f - banW * 0.5f, h - 10f * d - banH, w * 0.5f + banW * 0.5f, h - 10f * d)
                val logoR = (h * 0.068f).coerceIn(22f * d, 32f * d)
                WoodUi.drawLogo(c, ctx, w * 0.5f - banW * 0.5f - logoR - 8f * d, br.centerY(), logoR)
                WoodUi.drawPlaque(c, ctx, WoodUi.Style.HEADER, br)
                WoodUi.drawText3dFit(
                    c, "SIGMEX INDIA", br.centerX(), br.centerY() + banH * 0.17f,
                    15f * d, banW * 0.80f, mainCol = 0xFFFFF3C4.toInt(), spacing = 0.10f
                )
            }
            override fun setAlpha(a: Int) {}
            override fun setColorFilter(f: ColorFilter?) {}
            @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.OPAQUE
        }

        fun woodBg(style: WoodUi.Style) = object : android.graphics.drawable.Drawable() {
            override fun draw(c: Canvas) {
                WoodUi.drawPlaque(c, ctx, style, RectF(0f, 0f, bounds.width().toFloat(), bounds.height().toFloat()))
            }
            override fun setAlpha(a: Int) {}
            override fun setColorFilter(f: ColorFilter?) {}
            @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
        }

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((26 * d).toInt(), (18 * d).toInt(), (26 * d).toInt(), (18 * d).toInt())
            background = woodBg(WoodUi.Style.PANEL_DARK)
        }

        fun tv(t: String, size: Float, col: Int, sp: Float, bold: Boolean = true) = TextView(ctx).apply {
            text = t; textSize = size; setTextColor(col); letterSpacing = sp
            typeface = if (bold) Ui.FONT_TECH else Ui.FONT_MED
            setShadowLayer(2.5f * d, 1.5f * d, 2.2f * d, 0xFF0A0401.toInt())
        }

        val headerBadge = TextView(ctx).apply {
            text = "CREATE CALLSIGN"
            textSize = 20f
            setTextColor(0xFFFFF5C0.toInt())
            letterSpacing = 0.14f
            typeface = Ui.FONT_TECH
            gravity = Gravity.CENTER
            setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
            setShadowLayer(3f * d, 1.5f * d, 2.5f * d, 0xFF140700.toInt())
            background = woodBg(WoodUi.Style.HEADER)
        }
        box.addView(headerBadge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (42 * d).toInt()))
        box.addView(tv("ENTER OPERATIVE ID FOR DEPLOYMENT", 11f, 0xFFE2E8F0.toInt(), 0.09f, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, (6 * d).toInt(), 0, 0)
        })

        input = EditText(ctx).apply {
            hint = "Enter callsign (3-16 chars)"; setHintTextColor(0x88CBD5E1.toInt()); setTextColor(Color.WHITE); textSize = 18f
            typeface = Ui.FONT_BOLD; letterSpacing = 0.08f; maxLines = 1
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(android.text.InputFilter.LengthFilter(16))
            setPadding((14 * d).toInt(), 0, (14 * d).toInt(), 0)
            setShadowLayer(2f * d, 1f * d, 1.5f * d, 0xFF0A0401.toInt())
            background = GradientDrawable().apply {
                cornerRadius = 8f * d
                setColor(0xB8040B14.toInt())
                setStroke((2f * d).toInt(), 0xAA8B5A2B.toInt())
            }
            setOnFocusChangeListener { v, f ->
                (v.background as GradientDrawable).setStroke((2f * d).toInt(), if (f) Ui.GOLD_LIGHT else 0xAA8B5A2B.toInt())
            }
        }
        box.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (46 * d).toInt()).apply { topMargin = (8 * d).toInt() })

        err = tv("", 11f, 0xFFFB7185.toInt(), 0.06f, false).apply {
            minHeight = (16 * d).toInt()
            setPadding(0, (3 * d).toInt(), 0, (2 * d).toInt())
        }
        box.addView(err)

        val go = Button(ctx).apply {
            text = "DEPLOY NOW"; textSize = 18f; typeface = Ui.FONT_TECH; letterSpacing = 0.22f
            setTextColor(0xFFFFF5C0.toInt())
            setShadowLayer(3f * d, 1.5f * d, 2.5f * d, 0xFF140700.toInt())
            background = woodBg(WoodUi.Style.BTN)
            stateListAnimator = null
        }
        box.addView(go, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * d).toInt()))
        go.setOnClickListener { submit() }
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        addView(box, LayoutParams((440 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            bottomMargin = (26 * d).toInt()
        })
    }

    private fun submit() {
        val v = input.text.toString().replace(Regex("\\s+"), " ").trim()
        if (v.length < 3 || v.length > 16) { err.text = "CALLSIGN MUST BE 3 - 16 CHARACTERS"; return }
        err.text = ""
        onConfirm?.invoke(v)
    }

    fun focusInput() { input.requestFocus() }
}
