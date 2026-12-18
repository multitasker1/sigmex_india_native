package com.dustline.game

import android.graphics.RectF

/**
 * Positions of EVERY touch control of the match HUD. `base()` = the default layout, `circle()` = default + the player's own layout
 * from the HUD layout editor (offset as a fraction of the screen, size factor).
 * Round buttons: [cx, cy, radius]. The wide controls (ids 40..45: EXIT, settings gear, GET OFF, weapon chip, scope chip, pick-up bar)
 * use the same numbers with radius = HALF WIDTH; their height comes from [ratio], and [rectOf] turns them into a RectF.
 * Ids 46 (joystick) and 47 (minimap) are round too. No control can be made smaller than [MIN_S] x its default size.
 * Phase 55: ids 53 (FPS / PING chip), 54 / 55 / 56 (the three ITEM slots: medkit, grenade, mushroom) and 45 (the LOOT LIST) are wide / square
 * controls, id 57 (PRONE) is a round button. The old round HEAL / NADE / EAT buttons (6, 8, 9) became the item slots.
 */
object HudLayout {
    const val MIN_S = 0.5f   // Phase 61: controls can now also be made SMALLER than the default (down to half)
    const val MAX_S = 2.5f

    /** widgets first, buttons last: in the editor the later id wins when two overlap, so a button is never hidden behind a big widget */
    val FOOT = intArrayOf(48, 49, 50, 51, 52, 53, 46, 47, 40, 41, 43, 44, 45, 54, 55, 56, 1, 2, 4, 5, 7, 8, 9, 17, 18, 19, 31, 57)
    /** plane + freefall + parachute context (ids 101+ so they are stored apart from the on-foot buttons) */
    val AIR = intArrayOf(48, 49, 52, 53, 46, 47, 40, 101, 102)   // Phase 64: no gear / sound / bars / ammo in the air

    fun isRect(id: Int): Boolean = id in 40..45 || id in 48..56
    /**
     * Phase 62: the default positions are fractions of the screen, so the SIZES must follow the screen too, otherwise the controls
     * crowd / overlap on a small or a high-density phone. `fit` = (screen vs the 2576 x 1178 reference reference at density 2.6),
     * recomputed every time a position is asked for. It is folded into [scale], so every drawing / hit-test that already uses scale() follows.
     */
    @Volatile private var fit = 1f
    private fun updateFit(w: Float, h: Float, d: Float) { if (d > 0f) fit = (minOf(w / 2576f, h / 1178f) * 2.6f / d).coerceIn(0.5f, 1.15f) }
    fun scale(id: Int): Float = Prefs.hudGet(id)[2].coerceIn(MIN_S, MAX_S) * fit

    fun label(id: Int): String = when (id) {
        8 -> "FIRE (LEFT)"; 9 -> "SCOPE OFF"; 1 -> "JUMP"; 2 -> "RUN"; 4 -> "FIRE"; 5 -> "RELOAD"; 7 -> "AIM"; 17 -> "SIT"; 18 -> "BAG"; 19 -> "SOUND"; 29 -> "VIEW"; 31 -> "CANCEL"; 57 -> "PRONE"; 101 -> "DROP"; 102 -> "SKATE"; 119 -> "SOUND"
        40 -> "EXIT"; 41 -> "SETTINGS"; 43 -> "WEAPON"; 44 -> "SCOPE"; 45 -> "LOOT LIST"; 46 -> "STICK"; 47 -> "MAP"
        48 -> "ALIVE / KILLS"; 49 -> "ZONE TIMER"; 50 -> "HP / SHIELD / EP"; 51 -> "AMMO"; 52 -> "COORDS"; 53 -> "FPS / PING"; 54 -> "MEDKIT"; 55 -> "NADE"; 56 -> "MUSHROOM"
        else -> "?"
    }

    /** height / half-width of the wide controls */
    private fun ratio(id: Int): Float = when (id) { 40 -> 0.425f; 41 -> 0.9f; 43 -> 0.145f; 44 -> 0.58f; 45 -> 0.8f; 48 -> 0.1625f; 49 -> 0.085f; 50 -> 0.24f; 51 -> 0.36f; 52 -> 0.125f; 53 -> 0.19f; else -> 1f }

    /** x of the weapon chip: centred */
    private fun wpnX(w: Float, d: Float): Float = w / 2f

    fun base(id: Int, w: Float, h: Float, d: Float): FloatArray = when (id) {
        40 -> floatArrayOf(w - 58f * d, 43f * d, 46f * d)          // EXIT
        41 -> floatArrayOf(w - 134f * d, 43f * d, 30f * d)         // settings gear
        43 -> floatArrayOf(wpnX(w, d), h - 102f * d, 168f * d)     // 4-slot weapon bar (Long, Short, Sniper, FISTS)
        44 -> floatArrayOf(wpnX(w, d) - 133f * d, h - 30f * d, 34f * d) // scope chip
        45 -> floatArrayOf(minOf(w * 0.14f + 161f * d, w / 2f - 115f * d), h / 2f - 6f * d, 85f * d)   // LOOT LIST
        48 -> floatArrayOf(w / 2f, 21f * d, 80f * d)               // ALIVE / KILLS pill
        49 -> floatArrayOf(w / 2f, 49f * d, 130f * d)              // zone timer bar
        50 -> floatArrayOf(wpnX(w, d), h - 42f * d, 128f * d)      // EP / Shield / HP bars (300 max)
        51 -> floatArrayOf(wpnX(w, d) + 147f * d, h - 30f * d, 48f * d) // ammo panel
        53 -> floatArrayOf(204f * d, 16f * d, 58f * d)             // FPS | PING chip
        54 -> floatArrayOf(w - 264f * d, 120f * d, 26f * d)        // ITEM slot 1: medkit
        55 -> floatArrayOf(w - 326f * d, 120f * d, 26f * d)        // ITEM slot 2: grenade (transparent circular button)
        56 -> floatArrayOf(w - 388f * d, 120f * d, 26f * d)        // ITEM slot 3: mushroom
        57 -> floatArrayOf(w - 130f * d, h - 198f * d, 30f * d)    // PRONE
        52 -> floatArrayOf(w / 2f, 14f * d, 95f * d)               // coordinates text
        46 -> floatArrayOf(w * 0.14f, h * 0.72f, 60f * d)          // joystick
        47 -> floatArrayOf(74f * d, 72f * d, 58f * d)              // minimap
        17 -> floatArrayOf(w - 190f * d, h - 184f * d, 30f * d)    // SIT / STAND
        29 -> floatArrayOf(w - 134f * d, 100f * d, 26f * d)        // FPP / TPP view switch
        31 -> floatArrayOf(w - 196f * d, h - 262f * d, 28f * d)    // CANCEL medkit heal
        101 -> base(1, w, h, d)
        102 -> base(2, w, h, d)                                    // SKATE / DIVE toggle
        119 -> base(19, w, h, d)
        18 -> floatArrayOf(172f * d, 62f * d, 26f * d)             // BACKPACK
        19 -> floatArrayOf(w * 0.731f, h * 0.0459f + 30f * d, 24f * d) // SOUND on / off
        1 -> floatArrayOf(w - 190f * d, h - 48f * d, 30f * d)
        2 -> floatArrayOf(w - 190f * d, h - 118f * d, 30f * d)
        4 -> floatArrayOf(w - 82f * d, h - 112f * d, 50f * d)
        7 -> floatArrayOf(w - 262f * d, h - 96f * d, 32f * d)
        8 -> floatArrayOf(w * 0.15f, h * 0.40f, 38f * d)           // left FIRE (only while aiming / scoped)
        9 -> floatArrayOf(w * 0.68f, h * 0.38f, 30f * d)           // SCOPE OFF (only while aiming / scoped)
        else -> floatArrayOf(w - 58f * d, h - 210f * d, 26f * d)   // 5 reload
    }


    /** screen position (in pixels of the reference screenshot, 2576 x 1178) -> this screen */
    private fun px(w: Float, h: Float, x: Float, y: Float) = floatArrayOf(w * x / 2576f, h * y / 1178f)

    /**
     * Phase 63: DEFAULT position and size of every control aligned to the user's HUD layout reference:
     *  - Top-left: Minimap at corner; EXIT, FPS/PING, and SOUND neatly beside/under it
     *  - Top-centre: COORDS above ZONE TIMER
     *  - Top-right: ALIVE/KILLS, SETTINGS gear beside it, AMMO directly underneath ALIVE/KILLS
     *  - Left column: CANCEL, left FIRE, MUSHROOM, MEDKIT, BAG; RUN above joystick, NADE right of joystick
     *  - Bottom-centre: WEAPON 4-slot bar cleanly aligned above HP / SHIELD / EP bars
     *  - Right side: SCOPE, AIM, SCOPE OFF + LOOT LIST, JUMP, FIRE, RELOAD, PRONE, SIT
     */
    fun home(id: Int, w: Float, h: Float, d: Float): FloatArray {
        val b = base(id, w, h, d)
        fun at(x: Float, y: Float, r: Float = b[2]): FloatArray { val p = px(w, h, x, y); return floatArrayOf(p[0], p[1], r) }
        return when (id) {
            4 -> at(2084f, 932f, 50f * d)         // FIRE (big button, lower right)
            1, 101 -> at(2351f, 713f, 31f * d)    // JUMP (also DROP in the plane)
            2, 102 -> at(500f, 471f, 31f * d)     // RUN (high above move stick)
            17 -> at(2383f, 1011f, 31f * d)       // SIT / STAND (crouch, bottom-right)
            57 -> at(1844f, 1045f, 31f * d)       // PRONE (left of FIRE)
            5 -> at(1651f, 1045f, 25f * d)        // RELOAD (left of PRONE)
            7 -> at(2351f, 482f, 33f * d)         // AIM (right side below SCOPE)
            8 -> at(247f, 465f, 37f * d)          // left FIRE while scoped
            9 -> at(1938f, 295f, 30f * d)         // SCOPE OFF while scoped
            18 -> at(93f, 962f, 19f * d)          // BAG (bottom-left edge below medkit)
            19, 119 -> at(410f, 194f, 18f * d)    // SOUND (under EXIT beside minimap)
            29 -> at(2452f, 229f, 20f * d)        // FPP / TPP view (under settings gear)
            31 -> at(80f, 421f, 28f * d)          // CANCEL heal (left edge above mushroom)
            46 -> at(492f, 880f, 62f * d)         // STICK (left joystick)
            47 -> at(183f, 170f, 58f * d)         // MINIMAP (top-left corner)
            40 -> at(438f, 69f, 33f * d)          // EXIT (top bar beside minimap)
            41 -> at(2496f, 76f, 23f * d)         // SETTINGS gear (top-right corner)
            43 -> at(1236f, 918f, 128f * d)       // WEAPON 4-slot bar (aligned above vitals)
            44 -> at(2452f, 339f, 34f * d)        // SCOPE chip (right edge above AIM)
            45 -> at(1816f, 626f, 85f * d)        // LOOT LIST (right of centre)
            48 -> at(2215f, 68f, 83f * d)         // ALIVE / KILLS (top-right left of gear)
            49 -> at(1288f, 94f, 130f * d)        // ZONE TIMER (top-centre under coords)
            50 -> at(1236f, 1067f, 128f * d)      // EP / SHIELD / HP bars (bottom-centre)
            51 -> at(2251f, 162f, 66f * d)        // AMMO panel (top-right under alive/kills)
            52 -> at(1288f, 42f, 95f * d)         // COORDS (top-centre)
            53 -> at(673f, 71f, 49f * d)          // FPS | PING (top-left beside EXIT)
            54 -> at(113f, 760f, 26f * d)         // ITEM: medkit (left edge below mushroom)
            55 -> at(876f, 772f, 26f * d)         // ITEM: grenade (right of stick)
            56 -> at(121f, 603f, 26f * d)         // ITEM: mushroom (left edge below cancel)
            else -> b
        }
    }

    /** half width / half height a control occupies (so it can never be dragged or placed outside the screen) */
    fun extent(id: Int, r: Float): FloatArray = if (isRect(id)) floatArrayOf(r, r * ratio(id)) else floatArrayOf(r * 1.1f, r * 1.1f)

    fun circle(id: Int, w: Float, h: Float, d: Float): FloatArray {
        updateFit(w, h, d)
        val b = home(id, w, h, d)
        val a = Prefs.hudGet(id)
        b[0] += a[0] * w; b[1] += a[1] * h; b[2] *= scale(id)
        val e = extent(id, b[2])   // keep the whole control on the screen
        if (e[0] * 2f < w) b[0] = b[0].coerceIn(e[0], w - e[0])
        if (e[1] * 2f < h) b[1] = b[1].coerceIn(e[1], h - e[1])
        return b
    }

    /** the rectangle of a wide control (ids 40..45, 48..56), with the player's position + size already applied */
    fun rectOf(id: Int, w: Float, h: Float, d: Float, out: RectF) {
        val k = circle(id, w, h, d); val hw = k[2]; val hh = hw * ratio(id)
        out.set(k[0] - hw, k[1] - hh, k[0] + hw, k[1] + hh)
    }
}
