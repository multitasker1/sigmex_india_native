package com.dustline.game

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Operative Roster screen showing all 31 animated 3D characters (Male, Female, Monster) with live 3D preview BEFORE buying.
 * Left 68% = filter tabs [ALL | MALE | FEMALE | MONSTER] + scrollable wooden roster cards.
 * Right 32% = live rotating 3D model; nameplate sits at the bottom next to the BUY/EQUIP/ACTIVE button (never over the face).
 */
class CharacterSelectView(ctx: Context) : View(ctx) {
    var account: Account? = null
    var profile: Profile = Profile()
    var onBack: (() -> Unit)? = null
    var onPick: ((Character) -> Unit)? = null
    var onPreview: ((String) -> Unit)? = null
    var onRotate: ((Float) -> Unit)? = null
    var onHair: (() -> Unit)? = null
    var onChanged: (() -> Unit)? = null
    var onSound: ((String) -> Unit)? = null
    var onToast: ((String) -> Unit)? = null
    var onPurchaseAd: (() -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = ProfileBar()
    private val cardHits = ArrayList<Pair<RectF, Character>>()
    private val tabRects = Array(4) { RectF() }
    private val backRect = RectF()
    private val actRect = RectF()
    private val yesRect = RectF()
    private val noRect = RectF()
    private var pressedId: String? = null
    private var pressedCtrl = -1 // 100=back, 101=act, 200=yes, 201=no, 300..303=tabs
    private var previewCharId: String? = null
    private var lastPreviewSent: String? = null
    private var pendingUnlock: Character? = null
    private var draggingAvatar = false
    private var dragLastX = 0f

    // Filter + scrolling on left 68%
    private var filterTab = 0 // 0 = ALL, 1 = MALE, 2 = FEMALE, 3 = MONSTER
    private var gridScroll = 0f
    private var maxGridScroll = 0f
    private var gridTopY = 0f
    private var gridBotY = 0f
    private var scrollingGrid = false
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f

    private fun visibleChars(): List<Character> = when (filterTab) {
        1 -> Characters.ALL.filter { it.category == CharCategory.MALE }
        2 -> Characters.ALL.filter { it.category == CharCategory.FEMALE }
        3 -> Characters.ALL.filter { it.category == CharCategory.MONSTER }
        else -> Characters.ALL
    }

    private fun isOwned(chr: Character): Boolean =
        chr.price <= 0 || account?.ownsChar(chr.id) == true

    fun syncPreview() {
        previewCharId = profile.char
        lastPreviewSent = null
        pendingUnlock = null
        gridScroll = 0f
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        if (w <= 0f || h <= 0f) return
        cardHits.clear()
        val panelSplit = w * 0.68f
        val curPreview = previewCharId ?: profile.char
        if (curPreview != lastPreviewSent) {
            lastPreviewSent = curPreview
            onPreview?.invoke(curPreview)
        }

        // Left 68% solid/gradient backdrop; Right 32% transparent so live 3D LobbyAvatarView shines through
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = Ui.INK
        c.drawRect(0f, 0f, panelSplit, h, paint)
        paint.shader = LinearGradient(panelSplit, 0f, panelSplit + 28f * d, 0f, 0xCC060C14.toInt(), 0x00060C14, Shader.TileMode.CLAMP)
        c.drawRect(panelSplit, 0f, panelSplit + 28f * d, h, paint)
        paint.shader = RadialGradient(panelSplit * 0.55f, h * 0.45f, panelSplit * 0.65f, 0xFF11292C.toInt(), 0x0011292C, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, panelSplit, h, paint)
        paint.shader = null
        paint.color = Ui.GREEN_LIGHT; c.drawRect(0f, 0f, w, 4f * d, paint)

        val topH = (h * 0.12f).coerceIn(44f * d, 60f * d)
        paint.shader = LinearGradient(0f, 0f, w, 0f, 0xEB0B1418.toInt(), 0x800B1418.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, topH, paint); paint.shader = null
        bar.draw(c, account, 0f, 0f, topH, w, d, profile, context)

        // Wooden title signboard at top-right
        val hdrR = RectF(maxOf(panelSplit + 4f * d, w - 238f * d), 6f * d, w - 10f * d, topH - 4f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HEADER, hdrR)
        WoodUi.drawText3dFit(
            c, "HERO ROSTER (${Characters.ALL.size})", hdrR.centerX(), hdrR.centerY() + 1f * d,
            14.5f * d, hdrR.width() * 0.80f, mainCol = 0xFFFFF3C4.toInt(), spacing = 0.08f
        )
        WoodUi.drawText3dFit(
            c, "TAP TO 3D PREVIEW", hdrR.centerX(), hdrR.bottom - 5f * d,
            8.5f * d, hdrR.width() * 0.78f, mainCol = Ui.GREEN_LIGHT, spacing = 0.10f, tech = false
        )

        // Filter pills: ALL (31) | MALE (13) | FEMALE (11) | MONSTER (7)
        val padX = 14f * d
        val tabTop = topH + 6f * d
        val tabH = 30f * d
        val tabGap = 6f * d
        val tabW = (panelSplit - padX * 2f - tabGap * 3f) / 4f
        val maleN = Characters.ALL.count { it.category == CharCategory.MALE }
        val femaleN = Characters.ALL.count { it.category == CharCategory.FEMALE }
        val monsterN = Characters.ALL.count { it.category == CharCategory.MONSTER }
        val tabLabels = arrayOf("ALL (${Characters.ALL.size})", "MALE ($maleN)", "FEMALE ($femaleN)", "MONSTER ($monsterN)")
        for (ti in 0..3) {
            val tl = padX + ti * (tabW + tabGap)
            tabRects[ti].set(tl, tabTop, tl + tabW, tabTop + tabH)
            val active = filterTab == ti
            WoodUi.drawPlaque(
                c, context,
                if (active) WoodUi.Style.HUD_GOLD else WoodUi.Style.PLANK_DARK,
                tabRects[ti],
                pressed = pressedCtrl == 300 + ti
            )
            WoodUi.drawText3dFit(
                c, tabLabels[ti], tabRects[ti].centerX(), tabRects[ti].centerY() + 4.5f * d,
                10.5f * d, tabRects[ti].width() * 0.88f,
                mainCol = if (active) 0xFFFFF5C0.toInt() else Color.WHITE
            )
        }

        // Scrollable 4-column card grid
        val list = visibleChars()
        val cols = 4
        val rows = maxOf(1, ceil(list.size / cols.toFloat()).toInt())
        val gap = 8f * d
        gridTopY = tabTop + tabH + 8f * d
        gridBotY = h - 58f * d
        val cw = (panelSplit - padX * 2f - gap * (cols - 1)) / cols
        val ch = ((gridBotY - gridTopY - gap * 2f) / 3f).coerceIn(82f * d, cw * 1.24f)
        val contentH = rows * ch + maxOf(0, rows - 1) * gap + 8f * d
        maxGridScroll = (contentH - (gridBotY - gridTopY)).coerceAtLeast(0f)
        gridScroll = gridScroll.coerceIn(0f, maxGridScroll)

        c.save()
        c.clipRect(0f, gridTopY, panelSplit - 2f * d, gridBotY)
        for (i in list.indices) {
            val col = i % cols
            val row = i / cols
            val l = padX + col * (cw + gap)
            val t = gridTopY + row * (ch + gap) - gridScroll
            val r = RectF(l, t, l + cw, t + ch)
            if (r.bottom < gridTopY || r.top > gridBotY) continue
            cardHits.add(Pair(RectF(r), list[i]))

            val chr = list[i]
            val owned = isOwned(chr)
            val equipped = owned && profile.char == chr.id
            val previewing = curPreview == chr.id
            val sv = c.save()
            if (pressedId == chr.id) c.scale(0.96f, 0.96f, r.centerX(), r.centerY())

            paint.style = Paint.Style.FILL
            paint.color = when {
                previewing -> 0xFF163834.toInt()
                owned -> 0xE0111924.toInt()
                else -> 0xD80A1019.toInt()
            }
            c.drawRoundRect(r, 8f * d, 8f * d, paint)

            val pr = RectF(r.left + 4f * d, r.top + 4f * d, r.right - 4f * d, r.bottom - 24f * d)
            if (!owned) {
                val sc = c.saveLayerAlpha(pr, 175)
                PortraitRenderer.draw(c, chr, pr, null, null)
                c.restoreToCount(sc)
            } else {
                PortraitRenderer.draw(
                    c, chr, pr,
                    if (equipped) profile.hairStyle.ifEmpty { null } else null,
                    if (equipped) profile.hair.ifEmpty { null } else null
                )
            }

            // Wooden nameplate under portrait
            val plateH = 22f * d
            val plateR = RectF(r.left + 2f * d, r.bottom - plateH, r.right - 2f * d, r.bottom - 2f * d)
            WoodUi.drawPlaque(c, context, if (previewing) WoodUi.Style.PLANK_LIGHT else WoodUi.Style.PLANK_DARK, plateR)
            WoodUi.drawText3dFit(
                c, chr.name, r.centerX(), plateR.centerY() + 3.5f * d,
                (plateH * 0.42f).coerceIn(7.5f * d, 10.5f * d),
                plateR.width() - 8f * d,
                mainCol = if (previewing) 0xFFFFF3C4.toInt() else Color.WHITE,
                strokeCol = 0xFF241003.toInt(),
                spacing = 0.04f,
                tech = true
            )

            // Frame outline
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (if (previewing) 2.5f else 1.1f) * d
            paint.color = when {
                previewing -> Ui.GOLD_LIGHT
                owned -> Ui.GREEN_LIGHT
                else -> 0x44FFFFFF
            }
            c.drawRoundRect(r, 8f * d, 8f * d, paint)
            paint.style = Paint.Style.FILL

            // Top badge: ACTIVE / FREE / OWNED / $price
            if (equipped) {
                val badge = RectF(r.left + 4f * d, r.top + 4f * d, r.left + 56f * d, r.top + 20f * d)
                WoodUi.drawPlaque(c, context, WoodUi.Style.HUD_GREEN, badge)
                WoodUi.drawText3dFit(c, "ACTIVE", badge.centerX(), badge.centerY() + 3.2f * d, 8f * d, badge.width() - 6f * d, Ui.WHITE)
            } else if (chr.price <= 0) {
                val badge = RectF(r.left + 4f * d, r.top + 4f * d, r.left + 48f * d, r.top + 20f * d)
                WoodUi.drawPlaque(c, context, WoodUi.Style.HUD_BLUE, badge)
                WoodUi.drawText3dFit(c, "FREE", badge.centerX(), badge.centerY() + 3.2f * d, 8f * d, badge.width() - 6f * d, Ui.WHITE)
            } else if (owned) {
                val badge = RectF(r.left + 4f * d, r.top + 4f * d, r.left + 54f * d, r.top + 20f * d)
                WoodUi.drawPlaque(c, context, WoodUi.Style.HUD_GOLD, badge)
                WoodUi.drawText3dFit(c, "OWNED", badge.centerX(), badge.centerY() + 3.2f * d, 8f * d, badge.width() - 6f * d, Ui.WHITE)
            } else {
                val badge = RectF(r.left + 4f * d, r.top + 4f * d, r.left + 64f * d, r.top + 21f * d)
                paint.color = 0xD906131E.toInt()
                c.drawRoundRect(badge, 5f * d, 5f * d, paint)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.2f * d; paint.color = Ui.GREEN_LIGHT
                c.drawRoundRect(badge, 5f * d, 5f * d, paint)
                paint.style = Paint.Style.FILL
                Fx.gem(c, badge.left + 10f * d, badge.centerY(), 12f * d)
                WoodUi.drawText3dFit(
                    c, "${chr.price}", badge.left + 19f * d, badge.centerY() + 3.5f * d,
                    9.5f * d, badge.right - (badge.left + 22f * d),
                    mainCol = Ui.GREEN_LIGHT, align = Paint.Align.LEFT
                )
            }
            c.restoreToCount(sv)
        }
        c.restore()

        // Scrollbar on left grid edge
        if (maxGridScroll > 0f) {
            val trackH = gridBotY - gridTopY
            val th = maxOf(28f * d, trackH * trackH / (trackH + maxGridScroll))
            val ty = gridTopY + (trackH - th) * (gridScroll / maxGridScroll)
            paint.style = Paint.Style.FILL
            paint.color = 0x33FFFFFF
            c.drawRoundRect(panelSplit - 8f * d, gridTopY, panelSplit - 4f * d, gridBotY, 2f * d, 2f * d, paint)
            paint.color = 0xAA38BDF8.toInt()
            c.drawRoundRect(panelSplit - 8f * d, ty, panelSplit - 4f * d, ty + th, 2f * d, 2f * d, paint)
        }

        // Wooden BACK button bottom-left
        val bw = 136f * d; val bh = 42f * d
        backRect.set(14f * d, h - bh - 10f * d, 14f * d + bw, h - 10f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, backRect, pressedCtrl == 100)
        WoodUi.drawText3dFit(c, "< BACK", backRect.centerX(), backRect.centerY() + 5.5f * d, 14.5f * d, bw * 0.78f, Color.WHITE)

        // Right-panel bottom row: Character Nameplate SIDE-BY-SIDE (left) with BUY/EQUIP/ACTIVE button (right)
        // Keeps the top of the 3D preview completely clear so the character's face/head is NEVER covered!
        val previewChr = Characters.byId(curPreview)
        val rightCx = panelSplit + (w - panelSplit) * 0.5f
        val pOwned = isOwned(previewChr)
        val pEquipped = pOwned && profile.char == previewChr.id
        val rowL = panelSplit + 8f * d
        val rowR = w - 8f * d
        val rowW = rowR - rowL
        val rowGap = 6f * d
        val rowBot = h - 22f * d
        val rowH = 44f * d
        val rowTop = rowBot - rowH
        val nameW = (rowW - rowGap) * 0.52f
        val namePlaque = RectF(rowL, rowTop, rowL + nameW, rowBot)
        actRect.set(namePlaque.right + rowGap, rowTop, rowR, rowBot)

        WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_DARK, namePlaque)
        WoodUi.drawText3dFit(
            c, previewChr.name, namePlaque.centerX(), namePlaque.centerY() + 1.5f * d,
            12f * d, namePlaque.width() * 0.88f, mainCol = 0xFFFFF3C4.toInt()
        )
        val roleSub = previewChr.category.label + " · " +
            (if (previewChr.price <= 0) "FREE" else if (pOwned) "OWNED" else "$${previewChr.price}")
        WoodUi.drawText3dFit(
            c, roleSub, namePlaque.centerX(), namePlaque.bottom - 5.5f * d,
            8f * d, namePlaque.width() * 0.86f,
            mainCol = if (pOwned) Ui.GREEN_LIGHT else Ui.GOLD_LIGHT, tech = false
        )

        val actTxt = when {
            pEquipped -> "ACTIVE"
            pOwned -> "EQUIP"
            else -> "BUY $${previewChr.price}"
        }
        WoodUi.drawPlaque(
            c, context,
            if (pEquipped) WoodUi.Style.HUD_GREEN else WoodUi.Style.BTN,
            actRect, pressed = pressedCtrl == 101, dim = pEquipped
        )
        WoodUi.drawText3dFit(c, actTxt, actRect.centerX(), actRect.centerY() + 5f * d, 13.5f * d, actRect.width() * 0.86f, mainCol = 0xFFFFF5C0.toInt())
        WoodUi.drawText3d(c, "DRAG TO ROTATE", rightCx, h - 7f * d, 9f * d, mainCol = 0xFFD8CFC0.toInt(), tech = false)

        pendingUnlock?.let { chr -> drawUnlockModal(c, w, h, d, chr) }
    }

    private fun drawUnlockModal(c: Canvas, w: Float, h: Float, d: Float, chr: Character) {
        paint.style = Paint.Style.FILL; paint.color = 0xAA02060D.toInt()
        c.drawRect(0f, 0f, w, h, paint)

        val mw = 310f * d; val mh = 240f * d
        val mr = RectF(w / 2f - mw / 2f, h / 2f - mh / 2f, w / 2f + mw / 2f, h / 2f + mh / 2f)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PANEL_DARK, mr)

        val hdr = RectF(mr.left + 16f * d, mr.top + 14f * d, mr.right - 16f * d, mr.top + 52f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.HEADER, hdr)
        WoodUi.drawText3dFit(c, "UNLOCK ${chr.name}?", hdr.centerX(), hdr.centerY() + 5f * d, 15f * d, hdr.width() * 0.84f, 0xFFFFF3C4.toInt())

        val pr = RectF(mr.centerX() - 45f * d, hdr.bottom + 8f * d, mr.centerX() + 45f * d, mr.bottom - 88f * d)
        PortraitRenderer.draw(c, chr, pr, null, null)

        val have = account?.diamonds ?: 0L
        val enough = have >= chr.price.toLong()
        Fx.gem(c, mr.centerX() - 32f * d, mr.bottom - 70f * d, 22f * d)
        WoodUi.drawText3d(
            c, "$${chr.price}", mr.centerX() - 12f * d, mr.bottom - 63f * d, 19f * d,
            mainCol = if (enough) Ui.GREEN_LIGHT else 0xFFFB7185.toInt(), align = Paint.Align.LEFT
        )

        yesRect.set(mr.left + 22f * d, mr.bottom - 52f * d, mr.centerX() - 6f * d, mr.bottom - 16f * d)
        noRect.set(mr.centerX() + 6f * d, mr.bottom - 52f * d, mr.right - 22f * d, mr.bottom - 16f * d)
        WoodUi.drawPlaque(c, context, WoodUi.Style.BTN, yesRect, pressedCtrl == 200, !enough)
        WoodUi.drawPlaque(c, context, WoodUi.Style.PLANK_DARK, noRect, pressedCtrl == 201)
        WoodUi.drawText3dFit(c, if (enough) "BUY $${chr.price}" else "NEED $${chr.price}", yesRect.centerX(), yesRect.centerY() + 5f * d, 13f * d, yesRect.width() * 0.85f, if (enough) Ui.WHITE else 0xFFCBD5E1.toInt())
        WoodUi.drawText3dFit(c, "CANCEL", noRect.centerX(), noRect.centerY() + 5f * d, 13f * d, noRect.width() * 0.85f, Color.WHITE)
    }

    private fun tryUnlock(chr: Character) {
        val a = account ?: return
        if (a.diamonds < chr.price.toLong()) {
            onToast?.invoke("NEED $${chr.price} CASH - SPIN LUCKY WHEEL OR CONVERT COINS")
            pendingUnlock = null
            invalidate()
            return
        }
        a.diamonds -= chr.price.toLong()
        if (!a.ownedChars.contains(chr.id)) a.ownedChars.add(chr.id)
        profile.char = chr.id
        previewCharId = chr.id
        pendingUnlock = null
        onSound?.invoke("pickup")
        onChanged?.invoke()
        onPick?.invoke(chr)
        onToast?.invoke("UNLOCKED ${chr.name}!")
        invalidate()
        postDelayed({ onPurchaseAd?.invoke() }, 350L)
    }

    private fun hitCtrl(x: Float, y: Float): Int {
        if (pendingUnlock != null) {
            if (yesRect.contains(x, y)) return 200
            if (noRect.contains(x, y)) return 201
            return -1
        }
        if (backRect.contains(x, y)) return 100
        if (actRect.contains(x, y)) return 101
        for (i in 0..3) if (tabRects[i].contains(x, y)) return 300 + i
        return -1
    }

    private fun hitCard(x: Float, y: Float): Character? {
        if (pendingUnlock != null || y < gridTopY || y > gridBotY) return null
        for ((r, ch) in cardHits) if (r.contains(x, y)) return ch
        return null
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val d = resources.displayMetrics.density
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastY = e.y
                scrollingGrid = false
                draggingAvatar = pendingUnlock == null && e.x > width * 0.68f && !actRect.contains(e.x, e.y) && !backRect.contains(e.x, e.y)
                dragLastX = e.x
                pressedCtrl = if (draggingAvatar) -1 else hitCtrl(e.x, e.y)
                pressedId = if (draggingAvatar || pressedCtrl >= 0) null else hitCard(e.x, e.y)?.id
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingAvatar) {
                    onRotate?.invoke(e.x - dragLastX)
                    dragLastX = e.x
                } else if (pendingUnlock == null && downX < width * 0.68f && downY >= gridTopY && downY <= gridBotY) {
                    if (!scrollingGrid && abs(e.y - downY) > 10f * d) {
                        scrollingGrid = true
                        pressedId = null
                        pressedCtrl = -1
                    }
                    if (scrollingGrid) {
                        gridScroll = (gridScroll + (lastY - e.y)).coerceIn(0f, maxGridScroll)
                        invalidate()
                    }
                    lastY = e.y
                }
            }
            MotionEvent.ACTION_UP -> {
                if (draggingAvatar) { draggingAvatar = false; return true }
                if (scrollingGrid) { scrollingGrid = false; pressedId = null; pressedCtrl = -1; invalidate(); return true }
                val pc = pressedCtrl; val pid = pressedId
                pressedCtrl = -1; pressedId = null
                if (pendingUnlock != null) {
                    val chr = pendingUnlock!!
                    if (pc == 200 && hitCtrl(e.x, e.y) == 200) tryUnlock(chr)
                    else if (pc == 201 && hitCtrl(e.x, e.y) == 201) { pendingUnlock = null; invalidate() }
                    else if (pc < 0) { pendingUnlock = null; invalidate() }
                    return true
                }
                val upCtrl = hitCtrl(e.x, e.y)
                if (pc >= 0 && upCtrl == pc) {
                    when (pc) {
                        100 -> onBack?.invoke()
                        101 -> {
                            val chr = Characters.byId(previewCharId ?: profile.char)
                            if (isOwned(chr)) {
                                if (profile.char != chr.id) {
                                    onPick?.invoke(chr)
                                    onToast?.invoke("SELECTED ${chr.name}")
                                }
                            } else {
                                pendingUnlock = chr
                            }
                            invalidate()
                        }
                        in 300..303 -> {
                            filterTab = pc - 300
                            gridScroll = 0f
                            onSound?.invoke("pickup")
                            invalidate()
                        }
                    }
                    return true
                }
                val upCard = hitCard(e.x, e.y)
                if (pid != null && upCard != null && upCard.id == pid) {
                    previewCharId = upCard.id
                    onPreview?.invoke(upCard.id)
                    if (isOwned(upCard)) onPick?.invoke(upCard)
                    invalidate()
                } else {
                    invalidate()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedCtrl = -1; pressedId = null; draggingAvatar = false; scrollingGrid = false; invalidate()
            }
        }
        return true
    }
}
