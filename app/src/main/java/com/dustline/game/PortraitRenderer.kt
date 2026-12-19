package com.dustline.game

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.PathParser

/** Stylized bust portrait per character ID (supports all 31 GLB Male, Female & Monster characters). */
object PortraitRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun p(d: String): Path = PathParser.createPathFromPathData(d)

    private fun hair(c: Canvas, style: String, col: Int, female: Boolean) {
        if (style == "bald") return
        val sv = c.save(); c.translate(50f, 36f); c.scale(0.78f, 0.64f); c.translate(-50f, -42f)
        paint.style = Paint.Style.FILL; paint.color = col
        if (female) {
            c.drawPath(p("M28 40q-2-24 22-24t22 24v28h-9V48q-13-10-26 0v20h-9z"), paint)
            if (style == "tied") c.drawCircle(50f, 12f, 8f, paint)
        } else {
            when (style) {
                "buzz" -> c.drawPath(p("M33 36a17 17 0 0 1 34 0q-17-6-34 0z"), paint)
                "tied" -> { c.drawPath(p("M32 40a18 18 0 0 1 36 0q-18-8-36 0z"), paint); c.drawCircle(50f, 16f, 7f, paint) }
                else -> c.drawPath(p("M31 42q-2-24 19-24t19 24q-4-12-19-12T31 42z"), paint)
            }
        }
        c.restoreToCount(sv)
    }

    fun draw(c: Canvas, ch: Character, area: RectF, hairStyle: String? = null, hairColor: String? = null) {
        val o = ch.o
        val s = minOf(area.width() / 100f, area.height() / 150f)
        val save = c.save()
        c.translate(area.centerX() - 50f * s, area.bottom - 150f * s)
        c.scale(s, s)
        fun fill(path: Path, col: Int) { paint.style = Paint.Style.FILL; paint.color = col; c.drawPath(path, paint) }

        if (ch.female) {
            paint.style = Paint.Style.FILL; paint.color = Characters.col(hairColor ?: o.hair)
            if (o.head == "none" || o.head == "crown" || o.head == "hat" || o.head == "witch") {
                c.drawRoundRect(RectF(33f, 28f, 67f, 70f), 10f, 10f, paint)
            }
        }

        // Torso & vest
        if (ch.female) {
            fill(p("M25 150V88q0-21 25-21t25 21v62z"), Characters.col(o.shirt))
            fill(p("M36 150V76l14 13 14-13v74z"), Characters.col(o.vest))
        } else if (ch.monster) {
            fill(p("M18 150V84q0-24 32-24t32 24v66z"), Characters.col(o.shirt))
            fill(p("M31 150V74l19 14 19-14v76z"), Characters.col(o.vest))
        } else {
            fill(p("M22 150V86q0-22 28-22t28 22v64z"), Characters.col(o.shirt))
            fill(p("M34 150V76l16 12 16-12v74z"), Characters.col(o.vest))
        }

        // Neck & head
        paint.style = Paint.Style.FILL; paint.color = Characters.col(o.skin)
        c.drawRect(if (ch.female) 43.5f else 42f, 50f, if (ch.female) 56.5f else 58f, 66f, paint)
        c.drawCircle(50f, 36f, if (ch.female) 12.4f else if (ch.monster) 14f else 13f, paint)
        // Eyes (glowing amber/crimson for monsters)
        paint.color = if (ch.monster) 0xFFFFB703.toInt() else 0xFF1E1E24.toInt()
        c.drawCircle(45.5f, 36f, if (ch.monster) 2.1f else 1.4f, paint)
        c.drawCircle(54.5f, 36f, if (ch.monster) 2.1f else 1.4f, paint)

        when (o.head) {
            "none" -> {
                if (!ch.monster) hair(c, hairStyle ?: Characters.defaultHairStyle(ch.id), Characters.col(hairColor ?: o.hair), ch.female)
            }
            "hat" -> {
                fill(p("M35 30q15-15 30 0z"), Characters.col(o.headColor))
                paint.color = Characters.col(o.headColor)
                c.drawRoundRect(RectF(28f, 28f, 72f, 33f), 2f, 2f, paint)
            }
            "witch" -> {
                fill(p("M33 30L50 6L67 30z"), Characters.col(o.headColor))
                paint.color = Characters.col(o.headColor)
                c.drawRoundRect(RectF(25f, 28f, 75f, 33f), 2f, 2f, paint)
            }
            "hood" -> {
                fill(p("M32 45q0-25 18-25t18 25q-5-14-18-14t-18 14z"), Characters.col(o.headColor))
            }
            "crown" -> {
                hair(c, "short", Characters.col(o.hair), ch.female)
                fill(p("M35 28L37 14L44 22L50 12L56 22L63 14L65 28z"), Characters.col(o.headColor))
            }
            "helmet" -> {
                fill(p("M34 36q16-22 32 0z"), Characters.col(o.headColor))
                if (ch.id == "cyberpunk" || ch.id == "cyborg" || ch.id == "scifi_girl") {
                    paint.color = 0xCC38BDF8.toInt()
                    c.drawRoundRect(RectF(39f, 28f, 61f, 40f), 4f, 4f, paint)
                }
            }
            "horns" -> {
                fill(p("M38 25L27 10L34 29z"), Characters.col(o.headColor))
                fill(p("M62 25L73 10L66 29z"), Characters.col(o.headColor))
            }
            "beast" -> {
                fill(p("M39 24L34 11L44 22z"), Characters.col(o.headColor))
                fill(p("M61 24L66 11L56 22z"), Characters.col(o.headColor))
            }
            "wrap" -> {
                paint.color = Characters.col(o.headColor)
                c.drawRect(36f, 26f, 64f, 31f, paint)
                c.drawRect(36f, 42f, 64f, 47f, paint)
            }
            "skull" -> {
                paint.color = 0xFF292524.toInt()
                c.drawCircle(45.5f, 36f, 2.8f, paint)
                c.drawCircle(54.5f, 36f, 2.8f, paint)
                c.drawRect(47f, 42f, 53f, 45f, paint)
            }
            "horror" -> {
                paint.color = Characters.col(o.headColor)
                c.drawCircle(44.5f, 35f, 2.8f, paint)
                c.drawCircle(55.5f, 35f, 2.8f, paint)
                c.drawRoundRect(RectF(42f, 43f, 58f, 47f), 2f, 2f, paint)
            }
            else -> fill(p("M36 34q14-18 28 0z"), Characters.col(o.headColor))
        }
        c.restoreToCount(save)
    }
}
