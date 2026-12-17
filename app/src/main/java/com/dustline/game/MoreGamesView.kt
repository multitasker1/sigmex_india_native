package com.dustline.game

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import kotlin.math.abs

/**
 * More Games screen featuring all 14 Play Store apps with crisp wooden cards,
 * pre-cropped PNG icons from assets/ui/more_games/, and direct PLAY buttons.
 */
class MoreGamesView(ctx: Context) : View(ctx) {

    data class GameItem(val iconFile: String, val title: String, val tag: String, val url: String)

    companion object {
        val GAMES = listOf(
            GameItem("app_sigmax3d_india.png", "SIGMAX Battle Royale 3D INDIA", "BATTLE ROYALE 3D", "https://play.google.com/store/apps/details?id=app.sigmax3d.india&pcampaignid=web_share"),
            GameItem("deshi_battleground_game.png", "Deshi Battleground 3D", "DESI ACTION BR", "https://play.google.com/store/apps/details?id=deshi.battleground.game&pcampaignid=web_share"),
            GameItem("anime_sigmax_battle.png", "Anime Sigmax Battle 3D", "ANIME SHOOTER", "https://play.google.com/store/apps/details?id=anime.sigmax.battle&pcampaignid=web_share"),
            GameItem("speed_racer_game.png", "Speed Racer 3D", "HIGH SPEED RACING", "https://play.google.com/store/apps/details?id=speed.racer.game&pcampaignid=web_share"),
            GameItem("one_indian_man.png", "OneIndian1 Sigmax", "HERO ACTION 3D", "https://play.google.com/store/apps/details?id=one.indian.man&pcampaignid=web_share"),
            GameItem("indian_solo_dare.png", "Indian Solo Dare Sigmax", "SOLO SURVIVAL", "https://play.google.com/store/apps/details?id=indian.solo.dare&pcampaignid=web_share"),
            GameItem("sigma_runner_game3d.png", "Sigma Runner 3D", "ENDLESS RUNNER", "https://play.google.com/store/apps/details?id=sigma.runner.game3d&pcampaignid=web_share"),
            GameItem("arena_fps_sigmax.png", "Arena FPS Sigmax 3D", "TACTICAL ARENA FPS", "https://play.google.com/store/apps/details?id=arena.fps.sigmax&pcampaignid=web_share"),
            GameItem("sigmax_spider_man.png", "Sigmax Rope Runner", "ROPE HERO RUNNER", "https://play.google.com/store/apps/details?id=sigmax.spider.man&pcampaignid=web_share"),
            GameItem("app_mister_india.png", "Mister India", "ADVENTURE GAME", "https://play.google.com/store/apps/details?id=app.mister.india&pcampaignid=web_share"),
            GameItem("com_sigmex_misterindianhunter.png", "Sigmex Mister Indian Hunter", "MONSTER HUNTER", "https://play.google.com/store/apps/details?id=com.sigmex.misterindianhunter&pcampaignid=web_share"),
            GameItem("app_misterindia2_twa.png", "Mister India 2", "SEQUEL ADVENTURE", "https://play.google.com/store/apps/details?id=app.misterindia2.twa&pcampaignid=web_share"),
            GameItem("app_boxscore_blast.png", "Box Sigmax Blast", "ARCADE PUZZLE", "https://play.google.com/store/apps/details?id=app.boxscore.blast&pcampaignid=web_share"),
            GameItem("app_vercel_pycode1_twa.png", "Pycode Learn & Compile", "PYTHON CODING APP", "https://play.google.com/store/apps/details?id=app.vercel.pycode1.twa&pcampaignid=web_share")
        )
    }

    var onClose: (() -> Unit)? = null
    var onSound: ((String) -> Unit)? = null
    var bottomInsetPx = 0

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val imgP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val icons = HashMap<String, Bitmap?>()
    private val closeR = RectF()
    private val playHits = ArrayList<Pair<RectF, GameItem>>()
    private val clipPath = Path()
    private val tmpR = RectF()

    private var scroll = 0f
    private var maxScroll = 0f
    private var listTop = 0f
    private var listBot = 0f
    private var downY = 0f
    private var lastY = 0f
    private var moved = false
    private var pressedIdx = -1

    fun open() {
        scroll = 0f
        pressedIdx = -1
        visibility = VISIBLE
        bringToFront()
        invalidate()
    }

    private fun iconOf(file: String): Bitmap? {
        if (icons.containsKey(file)) return icons[file]
        val bmp = try {
            context.assets.open("ui/more_games/$file").use { BitmapFactory.decodeStream(it) }
        } catch (_: Throwable) {
            null
        }
        icons[file] = bmp
        return bmp
    }

    private fun launchStore(item: GameItem) {
        onSound?.invoke("pickup")
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
            Toast.makeText(context, "Unable to open Play Store link", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        if (w <= 0f || h <= 0f) return
        playHits.clear()

        // Deep Blue-Emerald Tactical Background
        c.drawColor(0xF606101B.toInt())
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(w * 0.85f, h * 0.14f, w * 0.65f, 0x3810B981, 0x0010B981, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.15f, h * 0.88f, w * 0.60f, 0x380284C7, 0x000284C7, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = LinearGradient(0f, 0f, w, 0f, Ui.BLUE_LIGHT, Ui.GREEN, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, 3.5f * d, p)
        p.shader = null

        val topH = (h * 0.14f).coerceIn(52f * d, 68f * d)
        p.color = 0xCC091524.toInt()
        c.drawRect(0f, 0f, w, topH, p)
        p.color = 0x3338BDF8
        c.drawRect(0f, topH - 1.5f * d, w, topH, p)

        // Header wooden signboard + subtitle
        val hdrR = RectF(16f * d, 6f * d, 272f * d, topH - 6f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HEADER, hdrR)
        WoodUi.drawText3dFit(
            c, "MORE GAMES (${GAMES.size})", hdrR.centerX(), hdrR.centerY() + 6.5f * d,
            18f * d, hdrR.width() * 0.82f, mainCol = 0xFFFFF5C0.toInt(), spacing = 0.08f
        )
        WoodUi.drawText3dFit(
            c, "SIGMEX STUDIO PLAY STORE COLLECTION", 286f * d, topH * 0.56f,
            11.5f * d, w - 370f * d, mainCol = Ui.GREEN_LIGHT, align = Paint.Align.LEFT, tech = false
        )

        // Close button
        val cs = 38f * d
        closeR.set(w - 16f * d - cs, (topH - cs) / 2f, w - 16f * d, (topH + cs) / 2f)
        WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, closeR)
        WoodUi.drawText3d(c, "X", closeR.centerX(), closeR.centerY() + 6f * d, 17f * d, mainCol = Color.WHITE)

        // Scrollable 2-column grid of 14 game cards
        listTop = topH + 10f * d
        listBot = (h - 12f * d - bottomInsetPx).coerceAtLeast(listTop + 60f * d)
        val padX = 18f * d
        val cols = if (w > 600f * d) 2 else 1
        val gap = 10f * d
        val cardW = (w - padX * 2f - gap * (cols - 1)) / cols
        val cardH = 74f * d

        val rows = (GAMES.size + cols - 1) / cols
        val totalH = rows * (cardH + gap) + 12f * d
        maxScroll = (totalH - (listBot - listTop)).coerceAtLeast(0f)
        scroll = scroll.coerceIn(0f, maxScroll)

        c.save()
        c.clipRect(0f, listTop, w, listBot)
        val startY = listTop + 4f * d - scroll
        for (i in GAMES.indices) {
            val col = i % cols
            val row = i / cols
            val cx = padX + col * (cardW + gap)
            val cy = startY + row * (cardH + gap)
            val r = RectF(cx, cy, cx + cardW, cy + cardH)
            if (r.bottom >= listTop && r.top <= listBot) {
                drawGameCard(c, r, i, GAMES[i], d)
            }
        }
        c.restore()

        // Scrollbar
        if (maxScroll > 0f) {
            val trackH = listBot - listTop
            val th = maxOf(34f * d, trackH * trackH / (trackH + maxScroll))
            val ty = listTop + (trackH - th) * (scroll / maxScroll)
            p.style = Paint.Style.FILL
            p.color = 0x33FFFFFF
            c.drawRoundRect(w - 8f * d, listTop + 4f * d, w - 4f * d, listBot - 4f * d, 2f * d, 2f * d, p)
            p.color = 0xAA38BDF8.toInt()
            c.drawRoundRect(w - 8f * d, ty, w - 4f * d, ty + th, 2f * d, 2f * d, p)
        }
    }

    private fun drawGameCard(c: Canvas, r: RectF, idx: Int, g: GameItem, d: Float) {
        WoodUi.drawPlaque(c, context, WoodUi.Style.PANEL_DARK, r)

        // App icon (rounded square on left)
        val iconSz = r.height() - 16f * d
        val iconR = RectF(r.left + 10f * d, r.top + 8f * d, r.left + 10f * d + iconSz, r.bottom - 8f * d)
        p.style = Paint.Style.FILL
        p.color = 0xFF0E1D2F.toInt()
        c.drawRoundRect(iconR, 10f * d, 10f * d, p)

        val bmp = iconOf(g.iconFile)
        if (bmp != null) {
            clipPath.reset()
            clipPath.addRoundRect(iconR, 10f * d, 10f * d, Path.Direction.CW)
            c.save()
            c.clipPath(clipPath)
            c.drawBitmap(bmp, null, iconR, imgP)
            c.restore()
        } else {
            WoodUi.drawText3d(c, "${idx + 1}", iconR.centerX(), iconR.centerY() + 5f * d, 14f * d, mainCol = Ui.GOLD_LIGHT)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.4f * d
        p.color = 0x88FBBF24.toInt()
        c.drawRoundRect(iconR, 10f * d, 10f * d, p)
        p.style = Paint.Style.FILL

        // Wooden PLAY button on right
        val btnW = 86f * d; val btnH = 38f * d
        val btnR = RectF(r.right - 12f * d - btnW, r.centerY() - btnH / 2f, r.right - 12f * d, r.centerY() + btnH / 2f)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HUD_GREEN, btnR, pressed = pressedIdx == idx)
        WoodUi.drawText3d(c, "PLAY", btnR.centerX(), btnR.centerY() + 5f * d, 13.5f * d, mainCol = 0xFFFFF5C0.toInt())
        playHits.add(Pair(RectF(r), g))

        // Game title + category badge
        val tx = iconR.right + 12f * d
        val maxTw = btnR.left - tx - 10f * d
        WoodUi.drawText3dFit(c, g.title, tx, r.centerY() - 2f * d, 13.5f * d, maxTw, mainCol = Color.WHITE, align = Paint.Align.LEFT)
        WoodUi.drawText3dFit(c, g.tag, tx, r.centerY() + 16f * d, 9.5f * d, maxTw, mainCol = Ui.GREEN_LIGHT, align = Paint.Align.LEFT, tech = false)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y; val d = resources.displayMetrics.density
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = y; lastY = y; moved = false; pressedIdx = -1
                if (y >= listTop && y <= listBot) {
                    for (i in playHits.indices) {
                        if (playHits[i].first.contains(x, y)) { pressedIdx = i; break }
                    }
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(y - downY) > 10f * d) {
                    moved = true
                    pressedIdx = -1
                }
                if (moved) {
                    scroll = (scroll + (lastY - y)).coerceIn(0f, maxScroll)
                    invalidate()
                }
                lastY = y
                return true
            }
            MotionEvent.ACTION_UP -> {
                val pIdx = pressedIdx
                pressedIdx = -1
                invalidate()
                if (moved) return true
                if (closeR.contains(x, y)) {
                    onSound?.invoke("click")
                    onClose?.invoke()
                    return true
                }
                for (i in playHits.indices) {
                    if (playHits[i].first.contains(x, y) && (pIdx == i || pIdx < 0)) {
                        launchStore(playHits[i].second)
                        return true
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedIdx = -1
                invalidate()
            }
        }
        return true
    }
}
