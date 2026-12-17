package com.dustline.game

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

/**
 * Sigmex System & Combat Preferences screen (Blue -> Emerald tactical UI):
 * Refreshed tab labels & option names across Aim/Optics, Audio/Haptics, Auto-Loot, Engine/HUD, and System.
 */
class SettingsView(ctx: Context) : View(ctx) {
    var account: Account? = null
    var onClose: (() -> Unit)? = null
    var onAccountChanged: (() -> Unit)? = null
    var inMatch = false
    var onEditHud: (() -> Unit)? = null
    var onSoundTest: (() -> Unit)? = null
    var onVolumeChanged: (() -> Unit)? = null
    var onMusicChanged: (() -> Unit)? = null
    var onSound: ((String) -> Unit)? = null

    private abstract class Row(val label: String) { val r = RectF() }
    private class Slider(l: String, val min: Int, val max: Int, val get: () -> Int, val set: (Int) -> Unit, val done: (() -> Unit)? = null) : Row(l)
    private class Toggle(l: String, val get: () -> Boolean, val set: (Boolean) -> Unit, val hint: (() -> String?)? = null) : Row(l)
    private class Seg(l: String, val opts: List<Pair<String, String>>, val get: () -> String, val set: (String) -> Unit) : Row(l)
    private class Btn(l: String, val act: () -> Unit) : Row(l)
    private class Note(val text: () -> String) : Row("")

    private val tabs = listOf("AIM & OPTICS", "AUDIO & HAPTICS", "AUTO-LOOT", "ENGINE & HUD", "SYSTEM")
    private val tabSub = arrayOf(
        "TARGETING & SENSITIVITY",
        "MASTER SOUND & VIBRATION",
        "SMART PICKUP RULES",
        "VISUAL ENGINE & LAYOUT",
        "ACCOUNT & COMPLIANCE"
    )
    private val tabAccents = intArrayOf(Ui.BLUE_LIGHT, Ui.GREEN, Ui.BLUE, Ui.GREEN_LIGHT, Ui.BLUE_LIGHT)
    private var tab = 0
    private var scroll = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tabR = Array(tabs.size) { RectF() }
    private val closeR = RectF()
    private var down: Row? = null
    private var dragSlider: Slider? = null
    private var dragY = 0f; private var moved = false; private var maxScroll = 0f
    private var listTop = 0f; private var listBottom = 0f

    private fun touch() { Prefs.save(context) }
    private fun custom() { Prefs.preset = "custom" }

    private val cache = HashMap<Int, List<Row>>()
    private fun rows(): List<Row> = cache.getOrPut(tab) { build(tab) }

    private fun buzzTest() {
        try {
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator ?: return
            if (android.os.Build.VERSION.SDK_INT >= 26) v.vibrate(android.os.VibrationEffect.createOneShot(40L, android.os.VibrationEffect.DEFAULT_AMPLITUDE)) else @Suppress("DEPRECATION") v.vibrate(40L)
        } catch (e: Exception) { }
    }

    private fun build(t: Int): List<Row> = when (t) {
        0 -> listOf(
            Seg("BOT DIFFICULTY", listOf("easy" to "RECRUIT", "normal" to "VETERAN", "hard" to "ACE"), { Prefs.difficulty }, { Prefs.difficulty = it; touch() }),
            Seg("OPTIC PRESET", listOf("low" to "STEADY", "default" to "BALANCED", "high" to "PRO"), { Prefs.preset }, { Prefs.applyPreset(it); touch() }),
            Slider("General Camera Look", 0, 200, { Prefs.sg }, { Prefs.sg = it; custom() }),
            Slider("Iron Sights / 1x Dot", 0, 200, { Prefs.rd }, { Prefs.rd = it; custom() }),
            Slider("2x Tactical Optic", 0, 200, { Prefs.s2 }, { Prefs.s2 = it; custom() }),
            Slider("4x Combat Optic", 0, 200, { Prefs.s4 }, { Prefs.s4 = it; custom() }),
            Slider("8x Sniper Scope", 0, 200, { Prefs.sn }, { Prefs.sn = it; custom() }),
            Slider("Recoil Swipe Camera", 0, 200, { Prefs.fd }, { Prefs.fd = it; custom() }),
            Slider("Vertical Pitch Ratio %", 0, 100, { Prefs.vert }, { Prefs.vert = it; custom() }),
            Toggle("Invert Vertical Look", { Prefs.inv }, { Prefs.inv = it; touch() }),
            Note { "Recoil Swipe Camera controls camera turning while holding FIRE. Updates take effect immediately in combat." },
            Btn("RESTORE DEFAULT SENSITIVITY") { Prefs.resetSens(); touch() })
        1 -> listOf(
            Slider("Master Audio Level", 0, 100, { Prefs.vol }, { Prefs.vol = it; onVolumeChanged?.invoke() }, { onSoundTest?.invoke() }),
            Toggle("Background Music", { Prefs.music }, { Prefs.music = it; touch(); onMusicChanged?.invoke(); if (it) onSoundTest?.invoke() }),
            Toggle("Weapon & Combat SFX", { Prefs.sfx }, { Prefs.sfx = it; touch(); if (it) onSoundTest?.invoke() }),
            Toggle("Tactical Vibration", { Prefs.vib }, { Prefs.vib = it; touch(); if (it) buzzTest() }))
        2 -> listOf(
            Toggle("Auto Med-Pouches", { Prefs.pickMedkit }, { Prefs.pickMedkit = it; touch() }),
            Toggle("Energy Mushrooms", { Prefs.pickMushroom }, { Prefs.pickMushroom = it; touch() }),
            Toggle("Ammunition Packs", { Prefs.pickAmmo }, { Prefs.pickAmmo = it; touch() }),
            Toggle("Body Armor & Vests", { Prefs.pickArmor }, { Prefs.pickArmor = it; touch() }),
            Toggle("Tactical Grenades", { Prefs.pickGrenade }, { Prefs.pickGrenade = it; touch() }),
            Seg("Loot Magnet Range", listOf("default" to "NORMAL", "fast" to "EXTENDED"), { if (Prefs.pickFast) "fast" else "default" }, { Prefs.pickFast = it == "fast"; touch() }),
            Note { "Firearms and optics are selected manually from the Loot List. EXTENDED expands auto-pickup reach to 2.6 m." },
            Btn("RESET AUTO-LOOT FILTERS") { Prefs.resetPick(); touch() })
        3 -> listOf(
            Seg("Render Quality", listOf("low" to "LITE", "mid" to "HD", "high" to "MAX"), { Prefs.gfx }, { Prefs.gfx = it; touch() }),
            Toggle("Radar Mini-Map", { Prefs.minimap }, { Prefs.minimap = it; touch() }),
            Toggle("Real-Time Shadows", { Prefs.shadows }, { Prefs.shadows = it; touch() }),
            Toggle("HDR Bloom Glow (HD+)", { Prefs.bloom }, { Prefs.bloom = it; touch() }, { if (Prefs.gfx == "low") "needs HD+" else null }),
            Toggle("Ambient Occlusion (MAX)", { Prefs.ao }, { Prefs.ao = it; touch() }, { if (Prefs.gfx != "high") "needs MAX" else null }),
            Seg("Camera View", listOf("fpp" to "1ST", "tpp" to "3RD"), { if (Prefs.thirdPerson) "tpp" else "fpp" }, { Prefs.thirdPerson = it == "tpp"; touch() }),
            Note { "1ST view renders animated tactical hands and full reloads. 3RD frames your operative over-the-shoulder." },
            Btn("EDIT TOUCH HUD LAYOUT") { onEditHud?.invoke() },
            Btn("RESTORE DEFAULT HUD") { Prefs.resetHud(); touch() },
            Note { "Render adjustments apply cleanly upon closing Preferences." })
        else -> listOf(
            Note { "OPERATIVE: " + (account?.name ?: "-") + "     UID: " + (account?.uid ?: "-") },
            Note { "COINS: " + (account?.coins ?: 0) + "     CASH: $" + (account?.diamonds ?: 0) },
            Btn("MODEL CREDITS & LICENSES") { showCredits() },
            Btn("PRIVACY POLICY") { (context as? android.app.Activity)?.let { Legal.showPrivacy(it) } },
            Btn("TERMS OF SERVICE") { (context as? android.app.Activity)?.let { Legal.showTerms(it) } },
            Btn("AD & DATA PRIVACY") { (context as? android.app.Activity)?.let { Legal.adPrivacyChoices(it) } },
            Btn("PLAYER SUPPORT") { (context as? android.app.Activity)?.let { Legal.contactSupport(it) } },
            Btn("WIPE LOCAL PROFILE") { (context as? android.app.Activity)?.let { Legal.confirmDeleteAll(it) } },
            Btn("RESET ALL PREFERENCES") { Prefs.resetAll(); touch() }) + consentDebugRows()
    }

    private fun consentDebugRows(): List<Row> {
        val a = context as? android.app.Activity ?: return emptyList()
        if (!ConsentManager.isDebugBuild(a)) return emptyList()
        return listOf(
            Note { "DEBUG ONLY - consent test region: " + ConsentManager.debugGeoLabel(a) },
            Btn("DEBUG: NEXT CONSENT TEST REGION") { ConsentManager.debugCycleGeo(a); touch() })
    }

    private fun showCredits() {
        try {
            val t = context.assets.open("credits.txt").bufferedReader().use { it.readText() }
            val sv = android.widget.ScrollView(context)
            val tv = android.widget.TextView(context)
            tv.text = t; tv.textSize = 13f; tv.setPadding(40, 30, 40, 30)
            android.text.util.Linkify.addLinks(tv, android.text.util.Linkify.WEB_URLS)
            tv.movementMethod = android.text.method.LinkMovementMethod.getInstance()
            sv.addView(tv)
            android.app.AlertDialog.Builder(context).setTitle("Credits & Licenses").setView(sv).setPositiveButton("OK", null).show()
        } catch (e: Exception) { }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        val ac = tabAccents[tab]
        c.drawColor(0xF606101B.toInt())
        p.shader = RadialGradient(w * 0.88f, h * 0.10f, w * 0.72f, (0x28 shl 24) or (ac and 0x00FFFFFF), 0x00000000, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, w, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, 3.5f * d, p); p.shader = null

        val hdrR = RectF(14f * d, 6f * d, 286f * d, 54f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HEADER, hdrR)
        WoodUi.drawText3dFit(c, "SYSTEM CONFIG", hdrR.centerX(), hdrR.centerY() + 6f * d, 19f * d, hdrR.width() * 0.84f, mainCol = 0xFFFFF5C0.toInt(), spacing = 0.10f)
        val subR = RectF(296f * d, 12f * d, w - 74f * d, 48f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_DARK, subR)
        WoodUi.drawText3dFit(c, tabSub[tab], subR.centerX(), subR.centerY() + 4.5f * d, 12.5f * d, subR.width() * 0.86f, mainCol = ac, spacing = 0.14f)

        closeR.set(w - 58f * d, 10f * d, w - 14f * d, 50f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, closeR)
        WoodUi.drawText3d(c, "X", closeR.centerX(), closeR.centerY() + 7f * d, 20f * d, mainCol = Color.WHITE)

        val sideW = 166f * d; var ty = 64f * d
        for (i in tabs.indices) {
            tabR[i].set(14f * d, ty, 14f * d + sideW, ty + 42f * d)
            val on = i == tab
            WoodUi.drawPlaque(c, context, if (on) WoodUi.Style.BTN else WoodUi.Style.PLANK_DARK, tabR[i])
            WoodUi.drawText3dFit(c, tabs[i], tabR[i].centerX(), tabR[i].centerY() + 4.5f * d, 12.5f * d, tabR[i].width() * 0.82f, mainCol = if (on) 0xFFFFF5C0.toInt() else 0xFFE2E8F0.toInt(), spacing = 0.06f)
            ty += 49f * d
        }
        p.textAlign = Paint.Align.LEFT
        val lx = sideW + 30f * d; val rw = w - lx - 18f * d
        listTop = 62f * d; listBottom = h - 10f * d
        val list = rows()
        var y = listTop - scroll
        c.save(); c.clipRect(lx - 4f * d, listTop, w, listBottom)
        for (row in list) {
            val rh = if (row is Note) (noteLines(row, rw, d).size * 16f + 16f) * d else 56f * d
            row.r.set(lx, y, lx + rw, y + rh - 7f * d)
            if (row.r.bottom > listTop && row.r.top < listBottom) drawRow(c, row, d)
            y += rh
        }
        c.restore()
        maxScroll = (y + scroll - listBottom).coerceAtLeast(0f)
    }

    private fun noteLines(n: Note, width: Float, d: Float): List<String> {
        p.typeface = Ui.FONT_MED; p.textSize = 12f * d
        val out = ArrayList<String>(); var cur = ""
        for (wd in n.text().split(" ")) {
            val t = if (cur.isEmpty()) wd else "$cur $wd"
            if (p.measureText(t) > width && cur.isNotEmpty()) { out.add(cur); cur = wd } else cur = t
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    private fun drawRow(c: Canvas, row: Row, d: Float) {
        val r = row.r
        val ac = tabAccents[tab]
        val rad = 10f * d
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.LEFT
        if (row is Note) { p.typeface = Ui.FONT_MED; p.textSize = 12f * d; p.color = 0xFFCBD5E1.toInt(); var ty = r.top + 13f * d; for (ln in noteLines(row, r.width(), d)) { c.drawText(ln, r.left + 4f * d, ty, p); ty += 16f * d }; return }
        if (row is Btn) {
            WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, r, pressed = down === row)
            WoodUi.drawText3dFit(c, row.label, r.centerX(), r.centerY() + 5f * d, 13.5f * d, r.width() * 0.84f, mainCol = 0xFFFFF5C0.toInt(), spacing = 0.08f)
            return
        }
        p.color = 0xFF0B1827.toInt(); c.drawRoundRect(r, rad, rad, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0x338B5A2B; c.drawRoundRect(r, rad, rad, p)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(r.left, r.top, r.left, r.bottom, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
        c.drawRoundRect(r.left + 4f * d, r.top + 9f * d, r.left + 7.5f * d, r.bottom - 9f * d, 2f * d, 2f * d, p); p.shader = null
        val labelMax = when (row) {
            is Slider -> r.width() * 0.39f
            is Seg -> r.width() - (78f * d * row.opts.size) - 24f * d
            else -> r.width() * 0.60f
        }.coerceAtLeast(60f * d)
        WoodUi.drawText3dFit(c, row.label, r.left + 16f * d, r.centerY() + 5f * d, 13.5f * d, labelMax, mainCol = Color.WHITE, align = Paint.Align.LEFT, tech = false)
        when (row) {
            is Slider -> {
                val tx0 = r.left + r.width() * 0.42f; val tx1 = r.right - 60f * d; val v = row.get()
                p.color = 0xFF1D3048.toInt(); c.drawRoundRect(tx0, r.centerY() - 3f * d, tx1, r.centerY() + 3f * d, 3f * d, 3f * d, p)
                val f = (v - row.min).toFloat() / (row.max - row.min)
                val kx = tx0 + (tx1 - tx0) * f
                p.shader = LinearGradient(tx0, 0f, tx1, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
                c.drawRoundRect(tx0, r.centerY() - 3f * d, kx, r.centerY() + 3f * d, 3f * d, 3f * d, p); p.shader = null
                p.color = Color.WHITE; c.drawCircle(kx, r.centerY(), 8.5f * d, p)
                p.color = ac; c.drawCircle(kx, r.centerY(), 4.5f * d, p)
                WoodUi.drawText3d(c, v.toString(), r.right - 14f * d, r.centerY() + 5f * d, 13.5f * d, mainCol = ac, align = Paint.Align.RIGHT)
            }
            is Toggle -> {
                val on = row.get(); val tw = 52f * d; val tr = RectF(r.right - tw - 14f * d, r.centerY() - 12f * d, r.right - 14f * d, r.centerY() + 12f * d)
                if (on) {
                    p.style = Paint.Style.FILL
                    p.shader = LinearGradient(tr.left, 0f, tr.right, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
                    c.drawRoundRect(tr, 12f * d, 12f * d, p); p.shader = null
                } else {
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = 0xFF56708E.toInt(); val i = RectF(tr); i.inset(1f * d, 1f * d); c.drawRoundRect(i, 11f * d, 11f * d, p); p.style = Paint.Style.FILL
                }
                p.style = Paint.Style.FILL; p.color = if (on) Ui.INK else Color.WHITE; c.drawCircle(if (on) tr.right - 12f * d else tr.left + 12f * d, tr.centerY(), 8.5f * d, p)
                val h = row.hint?.invoke()
                if (h != null) { p.typeface = Ui.FONT_MED; p.textSize = 11f * d; p.color = 0xFF9FB4C8.toInt(); p.textAlign = Paint.Align.RIGHT; c.drawText(h, tr.left - 12f * d, r.centerY() + 4f * d, p); p.typeface = Ui.FONT_BOLD; p.textAlign = Paint.Align.LEFT }
            }
            is Seg -> {
                val n = row.opts.size; val sw = 78f * d; var x = r.right - 10f * d - sw * n
                for ((k, o) in row.opts) {
                    val on = row.get() == k; val br = RectF(x, r.top + 8f * d, x + sw - 5f * d, r.bottom - 8f * d)
                    WoodUi.drawPlaque(c, context, if (on) WoodUi.Style.BTN else WoodUi.Style.PLANK_DARK, br)
                    WoodUi.drawText3dFit(c, o, br.centerX(), br.centerY() + 3.5f * d, 10.5f * d, br.width() * 0.84f, mainCol = if (on) 0xFFFFF5C0.toInt() else Color.WHITE)
                    x += sw
                }
            }
        }
        p.textAlign = Paint.Align.LEFT
    }

    private fun trackX0(r: RectF) = r.left + r.width() * 0.42f
    private fun trackX1(r: RectF) = r.right - 60f * d()

    private fun sliderAt(s: Slider, x: Float) {
        val tx0 = trackX0(s.r); val tx1 = trackX1(s.r)
        val f = ((x - tx0) / (tx1 - tx0)).coerceIn(0f, 1f)
        s.set(s.min + Math.round(f * (s.max - s.min))); invalidate()
    }
    private fun d() = resources.displayMetrics.density

    private var pendingSlider: Slider? = null
    private var downX = 0f; private var downY = 0f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y; val dd = d()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                moved = false; dragY = y; downX = x; downY = y; down = null; dragSlider = null; pendingSlider = null
                if (y >= listTop && x > tabR[0].right) for (row in rows()) if (row !is Note && row.r.contains(x, y)) {
                    down = row
                    if (row is Slider && x >= trackX0(row.r) - 18f * dd && x <= trackX1(row.r) + 18f * dd) pendingSlider = row
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val sl = dragSlider
                if (sl != null) { sliderAt(sl, x) }
                else {
                    val ps = pendingSlider
                    if (ps != null && !moved) {
                        if (Math.abs(x - downX) > 6f * dd && Math.abs(x - downX) >= Math.abs(y - downY)) { dragSlider = ps; sliderAt(ps, x) }
                        else if (Math.abs(y - downY) > 10f * dd) { pendingSlider = null; down = null; moved = true; dragY = y }
                    } else if (Math.abs(y - dragY) > 6f * dd || moved) { moved = true; down = null; scroll = (scroll - (y - dragY)).coerceIn(0f, maxScroll); dragY = y; invalidate() }
                }
            }
            MotionEvent.ACTION_UP -> {
                val sl = dragSlider; dragSlider = null
                if (sl != null) { touch(); sl.done?.invoke(); down = null; pendingSlider = null; invalidate(); return true }
                val ps = pendingSlider; pendingSlider = null
                if (ps != null && !moved) { sliderAt(ps, x); touch(); ps.done?.invoke(); down = null; invalidate(); return true }
                if (closeR.contains(x, y)) { onSound?.invoke("click"); onClose?.invoke(); return true }
                if (!moved) for (i in tabR.indices) if (tabR[i].contains(x, y)) { onSound?.invoke("click"); tab = i; scroll = 0f; down = null; invalidate(); return true }
                val row = down; down = null
                if (!moved && row != null && row.r.contains(x, y)) when (row) {
                    is Toggle -> { onSound?.invoke("click"); row.set(!row.get()) }
                    is Btn -> { onSound?.invoke("click"); row.act() }
                    is Seg -> { val n = row.opts.size; val sw = 78f * dd; val x0 = row.r.right - 10f * dd - sw * n; val k = ((x - x0) / sw).toInt(); if (k in 0 until n && x >= x0) { onSound?.invoke("click"); row.set(row.opts[k].first) } }
                    else -> {}
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { down = null; dragSlider = null; pendingSlider = null; invalidate() }
        }
        return true
    }
}
