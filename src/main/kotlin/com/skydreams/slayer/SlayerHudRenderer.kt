package com.skydreams.slayer

import com.skydreams.SkydreamsMod
import com.skydreams.config.SkydreamsConfig
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.resources.Identifier
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renders SkyDreams' movable, scalable Slayer & Combat HUD widgets:
 * 1. Active Slayer Boss HP, Phase, Shuriken [✯ ✕/✓], Cocoon & Post-Kill Damage Breakdown (Beta) HUD
 * 2. Island-Aware Multi-Slayer Level, Kills-to-Level & Last-5 Avg Tracker HUD
 * 3. Weird / Weirder Tuba Buff Countdown Timer Pill HUD
 * 4. Center Mechanic Alert Banner (Yang Glyph, Fire Pillar, Impel, Stake, Miniboss, etc.)
 */
object SlayerHudRenderer {
    const val BOSS_BASE_W = 246
    const val BOSS_BASE_H = 58

    const val PROG_BASE_W = 182
    const val PROG_BASE_H = 66

    const val TUBA_BASE_W = 132
    const val TUBA_BASE_H = 24

    const val MIN_SCALE = 0.35f
    const val MAX_SCALE = 2.00f

    fun init() {
        HudElementRegistry.addLast(
            Identifier.fromNamespaceAndPath(SkydreamsMod.MOD_ID, "slayer_hud"),
        ) { graphics, _ ->
            renderInGameHud(graphics)
        }
    }

    fun clampedScale(raw: Float): Float = raw.coerceIn(MIN_SCALE, MAX_SCALE)

    fun resolveBossPos(screenW: Int, screenH: Int, scale: Float): Pair<Int, Int> {
        val cfg = SkydreamsConfig.data
        val w = (BOSS_BASE_W * scale).roundToInt()
        val h = (BOSS_BASE_H * scale).roundToInt()
        val defaultX = ((screenW - w) / 2).coerceAtLeast(8)
        val defaultY = 26
        val x = if (cfg.slayerBossHudX >= 0) cfg.slayerBossHudX else defaultX
        val y = if (cfg.slayerBossHudY >= 0) cfg.slayerBossHudY else defaultY
        return x.coerceIn(4, (screenW - w - 4).coerceAtLeast(4)) to
            y.coerceIn(4, (screenH - h - 4).coerceAtLeast(4))
    }

    fun resolveProgressPos(screenW: Int, screenH: Int, scale: Float): Pair<Int, Int> {
        val cfg = SkydreamsConfig.data
        val w = (PROG_BASE_W * scale).roundToInt()
        val h = (PROG_BASE_H * scale).roundToInt()
        val defaultX = (screenW - w - 10).coerceAtLeast(8)
        val defaultY = 26
        val x = if (cfg.slayerProgressHudX >= 0) cfg.slayerProgressHudX else defaultX
        val y = if (cfg.slayerProgressHudY >= 0) cfg.slayerProgressHudY else defaultY
        return x.coerceIn(4, (screenW - w - 4).coerceAtLeast(4)) to
            y.coerceIn(4, (screenH - h - 4).coerceAtLeast(4))
    }

    fun resolveTubaPos(screenW: Int, screenH: Int, scale: Float): Pair<Int, Int> {
        val cfg = SkydreamsConfig.data
        val w = (TUBA_BASE_W * scale).roundToInt()
        val h = (TUBA_BASE_H * scale).roundToInt()
        val defaultX = ((screenW - w) / 2).coerceAtLeast(8)
        val defaultY = (screenH - 72).coerceAtLeast(10)
        val x = if (cfg.tubaTimerHudX >= 0) cfg.tubaTimerHudX else defaultX
        val y = if (cfg.tubaTimerHudY >= 0) cfg.tubaTimerHudY else defaultY
        return x.coerceIn(4, (screenW - w - 4).coerceAtLeast(4)) to
            y.coerceIn(4, (screenH - h - 4).coerceAtLeast(4))
    }

    private fun renderInGameHud(graphics: GuiGraphicsExtractor) {
        val client = Minecraft.getInstance()
        if (client.player == null) return
        val cfg = SkydreamsConfig.data
        if (!cfg.enabled) return

        val screenW = client.window.guiScaledWidth
        val screenH = client.window.guiScaledHeight
        val boss = SlayerTracker.activeBoss
        val now = System.currentTimeMillis()

        // 1. Center Mechanic / Miniboss Alert Banner
        SlayerTracker.activeBanner?.let { banner ->
            renderCenterBanner(graphics, screenW, banner)
        }

        // 2. Widget 1: Active Slayer Boss HUD (or 3.8s Post-Kill Damage Breakdown Beta summary!)
        if (cfg.slayerBossHudEnabled) {
            val scale = clampedScale(cfg.slayerBossHudScale)
            val (bx, by) = resolveBossPos(screenW, screenH, scale)
            if (boss != null) {
                renderBossHudAt(graphics, bx, by, scale, boss)
            } else if (cfg.slayerDamageBreakdownBeta &&
                now < SlayerTracker.postKillBreakdownUntilMs &&
                SlayerProfile.data.lastDamageBreakdown.totalDamage > 0L
            ) {
                renderDamageBreakdownHudAt(graphics, bx, by, scale, SlayerProfile.data.lastDamageBreakdown)
            }
        }

        // 3. Widget 2: Island-Aware Slayer Progress & Kills-to-Level Tracker
        if (SlayerTracker.shouldShowProgressHud()) {
            val scale = clampedScale(cfg.slayerProgressHudScale)
            val (px, py) = resolveProgressPos(screenW, screenH, scale)
            renderProgressHudAt(graphics, px, py, scale)
        }

        // 4. Widget 3: Weird / Weirder Tuba Countdown Timer Pill
        if (TubaTimerTracker.shouldShowHud()) {
            val scale = clampedScale(cfg.tubaTimerHudScale)
            val (tx, ty) = resolveTubaPos(screenW, screenH, scale)
            renderTubaTimerAt(graphics, tx, ty, scale)
        }
    }

    fun renderCenterBanner(
        graphics: GuiGraphicsExtractor,
        screenW: Int,
        banner: CenterAlertBanner,
        y: Int = 6,
    ) {
        val font = Minecraft.getInstance().font
        val w = font.width(banner.text) + 18
        val h = 18
        val x = (screenW - w) / 2

        val pulse = 0.5 + 0.5 * sin(System.currentTimeMillis() / 160.0)
        val borderCol = if (pulse > 0.5) 0xFFFFD866.toInt() else banner.borderColor
        fillRounded(graphics, x + 1, y + 2, w, h, 3, 0x66000000)
        fillRounded(graphics, x, y, w, h, 3, banner.bgColor)
        outlineRounded(graphics, x, y, w, h, 3, borderCol)
        graphics.text(font, banner.text, x + 9, y + (h - font.lineHeight) / 2, banner.textColor, true)
    }

    private fun themedPanelBg(): Int {
        val cfg = SkydreamsConfig.data
        val alpha = ((cfg.backgroundOpacity.coerceIn(20, 100) / 100.0) * 255.0).roundToInt().coerceIn(51, 255)
        return (alpha shl 24) or (cfg.backgroundColorRgb and 0xFFFFFF)
    }

    private fun themedShadowColor(): Int {
        val cfg = SkydreamsConfig.data
        val alpha = ((cfg.backgroundOpacity.coerceIn(20, 100) / 100.0) * 0x66).roundToInt().coerceIn(16, 0x66)
        return alpha shl 24
    }

    private fun themedTrackBg(): Int {
        val cfg = SkydreamsConfig.data
        val alpha = ((cfg.backgroundOpacity.coerceIn(20, 100) / 100.0) * 240.0).roundToInt().coerceIn(85, 240)
        return (alpha shl 24) or 0x090D16
    }

    fun renderBossHudAt(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        scale: Float,
        boss: ActiveSlayerBossState,
    ) {
        val cfg = SkydreamsConfig.data
        val font = Minecraft.getInstance().font
        val pose = graphics.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(scale, scale)

        val w = BOSS_BASE_W
        val h = BOSS_BASE_H

        // Peripheral Attunement Border for Blaze OR phase-colored border for all slayers!
        val cardBorder = when {
            boss.type == SlayerType.BLAZE &&
                cfg.slayerBlazeAttunementBorder &&
                boss.blazeAttunement != BlazeAttunement.NONE -> boss.blazeAttunement.borderColor
            boss.phase == SlayerPhase.HITSHIELD -> 0xCCC57BFF.toInt()
            boss.phase == SlayerPhase.LASERS || boss.phase == SlayerPhase.LASERS_GLYPH ||
                boss.phase == SlayerPhase.FIRE_PILLAR || boss.phase == SlayerPhase.STAKE_NOW ||
                boss.phase == SlayerPhase.POLTERAGE || boss.phase == SlayerPhase.THERMONUCLEAR -> 0xDDFF5F5F.toInt()
            boss.phase == SlayerPhase.GLYPH || boss.phase == SlayerPhase.KILLER_SPRING ||
                boss.phase == SlayerPhase.DEMON_SPLIT -> 0xDDFFAA44.toInt()
            boss.phase == SlayerPhase.POSSESSING || boss.phase == SlayerPhase.MANIA -> 0xDDD87BFF.toInt()
            boss.phase == SlayerPhase.WEB_OF_LIES -> 0xCCC8FF55.toInt()
            boss.phase == SlayerPhase.CONJOINED -> 0xDDFF6B8A.toInt()
            boss.phase == SlayerPhase.ALPHA_PUPS -> 0xCC7FD4FF.toInt()
            else -> (0xCC shl 24) or (boss.type.accentColor and 0xFFFFFF)
        }

        fillRounded(graphics, 1, 2, w, h, 3, themedShadowColor())
        fillRounded(graphics, 0, 0, w, h, 3, themedPanelBg())
        outlineRounded(graphics, 0, 0, w, h, 3, cardBorder)
        // Subtle 2nd inner glow frame when Blaze Attunement Border is active so it pops in peripheral vision!
        if (boss.type == SlayerType.BLAZE && cfg.slayerBlazeAttunementBorder && boss.blazeAttunement != BlazeAttunement.NONE) {
            outlineRounded(graphics, 1, 1, w - 2, h - 2, 2, (0x88 shl 24) or (boss.blazeAttunement.borderColor and 0xFFFFFF))
        }

        // Row 1: ☠ Boss Title [COCOON]   |   [✯ ✓ / ✯ ✕]   03:42
        val timerW = font.width(boss.timerText)
        val timerX = w - timerW - 8
        graphics.text(font, boss.timerText, timerX, 6, 0xFFFFD866.toInt(), true)

        var rightLimit = timerX - 6
        if (cfg.slayerShowShurikenStatus) {
            val shurikenMark = if (boss.hasShuriken) "✓" else "✕"
            val shurikenW = font.width("✯ $shurikenMark") + 7
            val sx = rightLimit - shurikenW
            val sBg = if (boss.hasShuriken) 0x88154832.toInt() else 0x77361920.toInt()
            val sBorder = if (boss.hasShuriken) 0xFF55FF7F.toInt() else 0xCCFF6B6B.toInt()
            fillRounded(graphics, sx, 4, shurikenW, 11, 2, sBg)
            outlineRounded(graphics, sx, 4, shurikenW, 11, 2, sBorder)
            val starCol = if (boss.hasShuriken) 0xFF5CE1FF.toInt() else 0xFF8C96AA.toInt()
            val markCol = if (boss.hasShuriken) 0xFF55FF7F.toInt() else 0xFFFF6B6B.toInt()
            graphics.text(font, "✯", sx + 3, 6, starCol, false)
            graphics.text(font, shurikenMark, sx + 3 + font.width("✯ "), 6, markCol, false)
            rightLimit = sx - 5
        }

        val skullCol = boss.type.accentColor
        val titlePrefix = "☠ "
        val fullTitle = if (boss.isCocooned) "${boss.bossTitle} [COCOON]" else boss.bossTitle
        graphics.text(font, titlePrefix, 8, 6, skullCol, true)
        val maxTitleW = (rightLimit - 8 - font.width(titlePrefix)).coerceAtLeast(40)
        graphics.text(font, trimText(font, fullTitle, maxTitleW), 8 + font.width(titlePrefix), 6, 0xFFF4F7FF.toInt(), true)

        // Row 2: [PHASE / ATTUNEMENT PILL]   |   67 / 100 Hits OR 151.2M / 210M ❤ (72%)
        val useAttunementPill = boss.type == SlayerType.BLAZE && boss.blazeAttunement != BlazeAttunement.NONE
        val pillText = if (useAttunementPill) boss.blazeAttunement.label else boss.phase.label
        val pillBg = if (useAttunementPill) boss.blazeAttunement.bgColor else boss.phase.bgColor
        val pillBorder = if (useAttunementPill) boss.blazeAttunement.borderColor else boss.phase.borderColor
        val pillTextCol = if (useAttunementPill) boss.blazeAttunement.textColor else boss.phase.textColor

        val pillW = font.width(pillText) + 8
        val pillH = 12
        fillRounded(graphics, 8, 18, pillW, pillH, 2, pillBg)
        outlineRounded(graphics, 8, 18, pillW, pillH, 2, pillBorder)
        graphics.text(font, pillText, 12, 20, pillTextCol, true)

        val valueText = if (boss.phase == SlayerPhase.HITSHIELD && boss.maxHits > 0) {
            "${boss.hitsRemaining} / ${boss.maxHits} Hits"
        } else {
            val pct = (boss.hpRatio * 100.0).roundToInt()
            "${ActiveSlayerBossState.formatCompactHp(boss.currentHp)} / ${ActiveSlayerBossState.formatCompactHp(boss.maxHp)} ❤ ($pct%)"
        }
        val valW = font.width(valueText)
        graphics.text(font, valueText, w - valW - 8, 20, 0xFFEEF4FF.toInt(), true)

        // Row 3: Rounded Gradient HP / Hits Progress Bar + Exact Phase Ticks
        val barX = 8
        val barY = 33
        val barW = w - 16
        val barH = 9
        fillRounded(graphics, barX, barY, barW, barH, 2, themedTrackBg())
        outlineRounded(graphics, barX, barY, barW, barH, 2, 0xAA32405C.toInt())

        val ratio = if (boss.phase == SlayerPhase.HITSHIELD && boss.maxHits > 0) boss.hitsRatio else boss.hpRatio
        val fillW = ((barW - 2) * ratio).roundToInt()
        if (fillW > 0) {
            val (leftRgb, rightRgb) = when {
                useAttunementPill -> boss.blazeAttunement.barLeftRgb to boss.blazeAttunement.barRightRgb
                boss.phase == SlayerPhase.HITSHIELD -> 0x9B4DFF to 0xE580FF
                boss.phase == SlayerPhase.LASERS || boss.phase == SlayerPhase.LASERS_GLYPH ||
                    boss.phase == SlayerPhase.FIRE_PILLAR || boss.phase == SlayerPhase.STAKE_NOW ||
                    boss.phase == SlayerPhase.THERMONUCLEAR -> 0xE04848 to 0xFF9944
                boss.phase == SlayerPhase.GLYPH || boss.phase == SlayerPhase.KILLER_SPRING -> 0xFF8833 to 0xFFD866
                boss.phase == SlayerPhase.POSSESSING || boss.phase == SlayerPhase.MANIA -> 0x8E44FF to 0xE08CFF
                boss.phase == SlayerPhase.WEB_OF_LIES -> 0x70C832 to 0xC8FF55
                boss.phase == SlayerPhase.CONJOINED -> 0xD83862 to 0xFF8599
                boss.phase == SlayerPhase.ALPHA_PUPS -> 0x3A98E8 to 0x7FD4FF
                else -> 0x28B86A to 0x66FF99
            }
            fillHorizontalGradientBar(graphics, barX + 1, barY + 1, fillW, barH - 2, leftRgb, rightRgb)
        }

        for ((tickRatio, tickColor) in boss.barTicks()) {
            val tx = barX + 1 + ((barW - 2) * tickRatio).roundToInt()
            graphics.fill(tx, barY + 1, tx + 1, barY + barH - 1, tickColor)
        }

        // Row 4: Footer (Left: HP / DPS / Active Mechanic  |  Right: Slayer-Specific Next Milestone)
        val leftFooter = when {
            boss.phase == SlayerPhase.HITSHIELD ->
                "HP: ${ActiveSlayerBossState.formatCompactHp(boss.currentHp)} / ${ActiveSlayerBossState.formatCompactHp(boss.maxHp)} ❤"
            boss.phase == SlayerPhase.LASERS || boss.phase == SlayerPhase.LASERS_GLYPH ->
                "⚠ Beam Spinning"
            boss.dps >= 1_000.0 ->
                "DPS: ${ActiveSlayerBossState.formatCompactHp(boss.dps.toLong())}/s"
            else ->
                "Owner: ${boss.ownerName}"
        }
        val leftCol = if (boss.phase == SlayerPhase.LASERS || boss.phase == SlayerPhase.LASERS_GLYPH || boss.phase == SlayerPhase.STAKE_NOW) {
            0xFFFF9A9A.toInt()
        } else {
            0xFF9FB0CC.toInt()
        }
        val rightFooter = boss.rightFooterText()
        val rightW = font.width(rightFooter)
        val maxLeftW = (w - rightW - 22).coerceAtLeast(36)
        graphics.text(font, trimText(font, leftFooter, maxLeftW), 8, 45, leftCol, false)
        graphics.text(font, rightFooter, w - rightW - 8, 45, 0xFF5CE1FF.toInt(), false)

        pose.popMatrix()
    }

    fun renderDamageBreakdownHudAt(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        scale: Float,
        bd: LastDamageBreakdown,
    ) {
        val font = Minecraft.getInstance().font
        val pose = graphics.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(scale, scale)

        val w = BOSS_BASE_W
        val h = BOSS_BASE_H

        fillRounded(graphics, 1, 2, w, h, 3, themedShadowColor())
        fillRounded(graphics, 0, 0, w, h, 3, themedPanelBg())
        outlineRounded(graphics, 0, 0, w, h, 3, 0xCC5CE1FF.toInt())

        val title = "✦ Damage Breakdown (Beta)"
        graphics.text(font, title, 8, 6, 0xFF5CE1FF.toInt(), true)
        val timeStr = if (bd.killDurationMs > 0L) String.format(Locale.US, "%.1fs", bd.killDurationMs / 1000.0) else ""
        if (timeStr.isNotBlank()) {
            graphics.text(font, timeStr, w - font.width(timeStr) - 8, 6, 0xFF8CFFA8.toInt(), true)
        }

        val sub = "${bd.bossTitle} • Total: ${ActiveSlayerBossState.formatCompactHp(bd.totalDamage)}"
        graphics.text(font, trimText(font, sub, w - 16), 8, 18, 0xFFD0DCEB.toInt(), false)

        // Stacked 3-segment bar: Raw (Cyan/White) | Fire (Orange) | Poison (Green)
        val barX = 8
        val barY = 30
        val barW = w - 16
        val barH = 9
        fillRounded(graphics, barX, barY, barW, barH, 2, themedTrackBg())
        outlineRounded(graphics, barX, barY, barW, barH, 2, 0xAA32405C.toInt())

        val innerW = barW - 2
        val rawW = (innerW * (bd.rawPct() / 100.0)).roundToInt().coerceIn(0, innerW)
        val fireW = (innerW * (bd.firePct() / 100.0)).roundToInt().coerceIn(0, innerW - rawW)
        val poisonW = (innerW - rawW - fireW).coerceAtLeast(0)
        var cx = barX + 1
        if (rawW > 0) {
            graphics.fill(cx, barY + 1, cx + rawW, barY + barH - 1, 0xFF5CE1FF.toInt())
            cx += rawW
        }
        if (fireW > 0) {
            graphics.fill(cx, barY + 1, cx + fireW, barY + barH - 1, 0xFFFF9838.toInt())
            cx += fireW
        }
        if (poisonW > 0) {
            graphics.fill(cx, barY + 1, cx + poisonW, barY + barH - 1, 0xFF4AD66D.toInt())
        }

        val rawLbl = String.format(Locale.US, "Raw %.0f%%", bd.rawPct())
        val fireLbl = String.format(Locale.US, "Fire %.0f%%", bd.firePct())
        val poisLbl = String.format(Locale.US, "Poison %.0f%%", bd.poisonPct())
        graphics.text(font, rawLbl, 8, 44, 0xFF7FE8FF.toInt(), false)
        val fireX = (w - font.width(fireLbl)) / 2
        graphics.text(font, fireLbl, fireX, 44, 0xFFFFB255.toInt(), false)
        graphics.text(font, poisLbl, w - font.width(poisLbl) - 8, 44, 0xFF66FF99.toInt(), false)

        pose.popMatrix()
    }

    fun renderProgressHudAt(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        scale: Float,
        previewOverride: Boolean = false,
    ) {
        val cfg = SkydreamsConfig.data
        val font = Minecraft.getInstance().font
        val pose = graphics.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(scale, scale)

        val w = PROG_BASE_W
        val h = PROG_BASE_H
        val type = SlayerTracker.displaySlayerType()
        val entry = SlayerProfile.entryFor(type)
        val aatrox = cfg.slayerAatroxBonus && type != SlayerType.VAMPIRE

        val useSample = previewOverride && entry.xpToNextLevel < 0L && entry.level == 0
        val unscanned = !useSample && entry.xpToNextLevel < 0L && entry.level == 0
        val lvl = if (useSample) (type.maxLevel - 2).coerceAtLeast(1) else entry.level.coerceIn(0, type.maxLevel)
        val tier = entry.selectedTier.coerceIn(1, type.maxTier)
        val xpLeft = if (useSample) 194_500L else SlayerProfile.remainingXpToNextLevel(type)
        val xpPct = if (useSample) 0.514 else if (unscanned) 0.0 else SlayerProfile.levelProgressRatio(type)
        val killsLeft = if (useSample) {
            val perKill = type.xpPerKill(tier, aatrox).coerceAtLeast(1)
            ceil(xpLeft.toDouble() / perKill.toDouble()).toInt()
        } else {
            SlayerProfile.killsNeededForNextLevel(type, tier, aatrox)
        }
        val avgSec = if (useSample) 26.4 else SlayerProfile.averageKillTimeSec(type)

        val accentRgb = cfg.accentColorRgb.takeIf { it != 0 } ?: (type.accentColor and 0xFFFFFF)
        val progBorder = (0xBB shl 24) or accentRgb
        val progTitleCol = (0xFF shl 24) or accentRgb
        fillRounded(graphics, 1, 2, w, h, 3, themedShadowColor())
        fillRounded(graphics, 0, 0, w, h, 3, themedPanelBg())
        outlineRounded(graphics, 0, 0, w, h, 3, progBorder)

        // Row 1: <Slayer> Slayer   |   [LVL 7 → 8] or [Not Synced]
        val lvlBadge = when {
            unscanned -> "Not Synced"
            lvl >= type.maxLevel -> "LVL ${type.maxLevel} MAX"
            else -> "LVL $lvl → ${lvl + 1}"
        }
        val lbW = font.width(lvlBadge) + 8
        graphics.text(font, trimText(font, type.displayName, w - lbW - 18), 8, 6, progTitleCol, true)
        fillRounded(graphics, w - lbW - 7, 4, lbW, 12, 2, if (unscanned) 0xAA1F2432.toInt() else 0xAA182E38.toInt())
        outlineRounded(graphics, w - lbW - 7, 4, lbW, 12, 2, if (unscanned) 0xFF455068.toInt() else progBorder)
        graphics.text(font, lvlBadge, w - lbW - 3, 6, if (unscanned) 0xFFA2AEC6.toInt() else 0xFF7BFFEA.toInt(), false)

        // Row 2: XP Progress Bar
        val barX = 8
        val barY = 19
        val barW = w - 16
        val barH = 6
        fillRounded(graphics, barX, barY, barW, barH, 2, themedTrackBg())
        outlineRounded(graphics, barX, barY, barW, barH, 2, 0xAA2D3B54.toInt())
        val fillW = ((barW - 2) * xpPct.coerceIn(0.0, 1.0)).roundToInt()
        if (fillW > 0) {
            fillHorizontalGradientBar(graphics, barX + 1, barY + 1, fillW, barH - 2, 0x32C9B0, 0x55FF7F)
        }

        // Row 3: XP Left
        graphics.text(font, "XP Left:", 8, 29, 0xFF98A6BE.toInt(), false)
        val xpStr = when {
            lvl >= type.maxLevel -> "MAXED!"
            xpLeft >= 0L -> String.format(Locale.US, "%,d XP", xpLeft)
            else -> "/call maddox"
        }
        graphics.text(font, xpStr, w - font.width(xpStr) - 8, 29, if (lvl >= type.maxLevel) 0xFF55FF7F.toInt() else 0xFFEEF4FF.toInt(), true)

        // Row 4: Kills Needed (respects slayerHudShowKillsToLevel toggle)
        if (cfg.slayerHudShowKillsToLevel) {
            graphics.text(font, "Kills Needed:", 8, 40, 0xFF98A6BE.toInt(), false)
            val killsStr = when {
                lvl >= type.maxLevel -> "0 (MAX)"
                xpLeft >= 0L -> {
                    val aatroxTag = if (aatrox) " +25%" else ""
                    String.format(Locale.US, "%,d× T%d%s", killsLeft, tier, aatroxTag)
                }
                else -> "Kill 1 boss"
            }
            graphics.text(font, killsStr, w - font.width(killsStr) - 8, 40, 0xFFFFD866.toInt(), true)
        } else {
            graphics.text(font, "Session:", 8, 40, 0xFF98A6BE.toInt(), false)
            val sessStr = "${SlayerProfile.sessionKillsFor(type)} kills"
            graphics.text(font, sessStr, w - font.width(sessStr) - 8, 40, 0xFF5CE1FF.toInt(), true)
        }

        // Divider + Row 5: Last-5 Avg / Spawn Progress  |  ETA
        graphics.fill(8, 51, w - 8, 52, 0x88263248.toInt())
        val leftBot = when {
            SlayerTracker.spawnProgressText.isNotBlank() && SlayerTracker.activeBoss == null ->
                "Spawn: ${SlayerTracker.spawnProgressText}"
            cfg.slayerHudShowAvgTime && avgSec != null ->
                String.format(Locale.US, "Avg5: %.1fs", avgSec)
            else ->
                "Session: ${SlayerProfile.sessionKillsFor(type)}"
        }
        val rightBot = when {
            lvl >= type.maxLevel -> "GG!"
            cfg.slayerHudShowEta && avgSec != null && killsLeft > 0 -> "ETA: ${formatEta((killsLeft * avgSec).toLong())}"
            else -> "T$tier (${type.xpPerKill(tier, aatrox)} XP)"
        }
        graphics.text(font, trimText(font, leftBot, w - font.width(rightBot) - 20), 8, 55, 0xFF7FD4FF.toInt(), false)
        graphics.text(font, rightBot, w - font.width(rightBot) - 8, 55, 0xFF8CFFB0.toInt(), false)

        pose.popMatrix()
    }

    fun renderTubaTimerAt(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        scale: Float,
        previewOverride: Boolean = false,
    ) {
        val font = Minecraft.getInstance().font
        val pose = graphics.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(scale, scale)

        val w = TUBA_BASE_W
        val h = TUBA_BASE_H

        val liveRem = TubaTimerTracker.remainingSeconds()
        val active = liveRem > 0.05 || previewOverride
        val rem = if (liveRem > 0.05) liveRem else if (previewOverride) 18.4 else 0.0
        val ratio = if (liveRem > 0.05) TubaTimerTracker.remainingRatio() else if (previewOverride) 18.4 / 30.0 else 0.0
        val name = if (liveRem > 0.05) {
            TubaTimerTracker.activeTubaName
        } else if (TubaTimerTracker.carriedTubaName.isNotBlank()) {
            TubaTimerTracker.carriedTubaName
        } else {
            "Weirder Tuba"
        }

        val (borderCol, accentCol, barLeft, barRight) = when {
            !active -> QuadColor(0x995A6A88.toInt(), 0xFF98A6BE.toInt(), 0x4A5870, 0x6A7A94)
            rem <= 5.0 -> QuadColor(0xEEFF5555.toInt(), 0xFFFF7A7A.toInt(), 0xD93838, 0xFF7A55)
            rem <= 10.0 -> QuadColor(0xEEFFBE44.toInt(), 0xFFFFDF7A.toInt(), 0xE68A20, 0xFFD855)
            else -> QuadColor(0xCC55FF8C.toInt(), 0xFF8CFFB8.toInt(), 0x28B86A, 0x55FFAA)
        }

        fillRounded(graphics, 1, 2, w, h, 3, themedShadowColor())
        fillRounded(graphics, 0, 0, w, h, 3, themedPanelBg())
        outlineRounded(graphics, 0, 0, w, h, 3, borderCol)

        graphics.text(font, "♪ ", 7, 5, accentCol, true)
        val timeText = if (active) String.format(Locale.US, "%.1fs", rem) else "READY"
        val timeW = font.width(timeText)
        val nameMaxW = (w - timeW - 22).coerceAtLeast(32)
        graphics.text(font, trimText(font, name, nameMaxW), 7 + font.width("♪ "), 5, 0xFFF2F6FF.toInt(), true)
        graphics.text(font, timeText, w - timeW - 7, 5, accentCol, true)

        // Slim bottom countdown bar
        val barX = 7
        val barY = 17
        val barW = w - 14
        fillRounded(graphics, barX, barY, barW, 4, 1, themedTrackBg())
        val fillW = (barW * ratio).roundToInt().coerceIn(0, barW)
        if (fillW > 0) {
            fillHorizontalGradientBar(graphics, barX, barY, fillW, 4, barLeft, barRight)
        }

        pose.popMatrix()
    }

    private data class QuadColor(val border: Int, val accent: Int, val barLeft: Int, val barRight: Int)

    fun sampleBossState(idx: Int): ActiveSlayerBossState {
        val now = System.currentTimeMillis()
        val myName = Minecraft.getInstance().player?.name?.string ?: "Player"
        return when (idx % 6) {
            0 -> ActiveSlayerBossState(
                type = SlayerType.ENDERMAN,
                tier = 4,
                bossTitle = "Voidgloom Seraph IV",
                phase = SlayerPhase.HITSHIELD,
                currentHp = 210_000_000L,
                maxHp = 210_000_000L,
                hitsRemaining = 67,
                maxHits = 100,
                hitsPhaseNumber = 1,
                timerText = "03:49",
                hasShuriken = false,
                ownerName = myName,
                spawnedAtMs = now - 11_000L,
                lastSeenMs = now,
            )
            1 -> ActiveSlayerBossState(
                type = SlayerType.ENDERMAN,
                tier = 4,
                bossTitle = "Voidgloom Seraph IV",
                phase = SlayerPhase.LASERS_GLYPH,
                currentHp = 88_400_000L,
                maxHp = 210_000_000L,
                timerText = "02:51",
                dps = 4_800_000.0,
                hasShuriken = true,
                isCocooned = true,
                yangGlyphRemainingSec = 4.2,
                ownerName = myName,
                spawnedAtMs = now - 42_000L,
                lastSeenMs = now,
            )
            2 -> ActiveSlayerBossState(
                type = SlayerType.WOLF,
                tier = 5,
                bossTitle = "Packmaster Soul V",
                phase = SlayerPhase.POSSESSING,
                currentHp = 34_200_000L,
                maxHp = 60_000_000L,
                timerText = "03:12",
                dps = 2_400_000.0,
                hasShuriken = true,
                wolfPossessedLabel = "Explosive (TP)",
                ownerName = myName,
                spawnedAtMs = now - 30_000L,
                lastSeenMs = now,
            )
            3 -> ActiveSlayerBossState(
                type = SlayerType.SPIDER,
                tier = 5,
                bossTitle = "Conjoined Brood V",
                phase = SlayerPhase.CONJOINED,
                currentHp = 14_600_000L,
                maxHp = 20_000_000L,
                timerText = "02:38",
                dps = 1_900_000.0,
                hasShuriken = true,
                isConjoinedBrood = true,
                ownerName = myName,
                spawnedAtMs = now - 22_000L,
                lastSeenMs = now,
            )
            4 -> ActiveSlayerBossState(
                type = SlayerType.BLAZE,
                tier = 4,
                bossTitle = "Inferno Demonlord IV",
                phase = SlayerPhase.DAMAGE,
                currentHp = 94_500_000L,
                maxHp = 150_000_000L,
                timerText = "03:05",
                dps = 3_600_000.0,
                hasShuriken = true,
                blazeAttunement = BlazeAttunement.CRYSTAL,
                ownerName = myName,
                spawnedAtMs = now - 35_000L,
                lastSeenMs = now,
            )
            else -> ActiveSlayerBossState(
                type = SlayerType.VAMPIRE,
                tier = 5,
                bossTitle = "Riftstalker Bloodfiend V",
                phase = SlayerPhase.STAKE_NOW,
                currentHp = 540L,
                maxHp = 3_000L,
                timerText = "02:14",
                vampireStakeReady = true,
                ownerName = myName,
                spawnedAtMs = now - 58_000L,
                lastSeenMs = now,
            )
        }
    }

    fun formatEta(totalSec: Long): String {
        val clamped = totalSec.coerceAtLeast(0L)
        val h = clamped / 3600L
        val m = (clamped % 3600L) / 60L
        return if (h > 0L) "~${h}h ${m}m" else "~${m.coerceAtLeast(1L)}m"
    }

    private fun fillHorizontalGradientBar(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        leftRgb: Int,
        rightRgb: Int,
    ) {
        if (w <= 0 || h <= 0) return
        val steps = minOf(w, 16).coerceAtLeast(1)
        val r1 = (leftRgb shr 16) and 0xFF
        val g1 = (leftRgb shr 8) and 0xFF
        val b1 = leftRgb and 0xFF
        val r2 = (rightRgb shr 16) and 0xFF
        val g2 = (rightRgb shr 8) and 0xFF
        val b2 = rightRgb and 0xFF
        for (i in 0 until steps) {
            val sx = x + (w * i) / steps
            val ex = x + (w * (i + 1)) / steps
            val t = if (steps == 1) 0.0 else i.toDouble() / (steps - 1).toDouble()
            val r = (r1 + (r2 - r1) * t).roundToInt()
            val g = (g1 + (g2 - g1) * t).roundToInt()
            val b = (b1 + (b2 - b1) * t).roundToInt()
            graphics.fill(sx, y, ex, y + h, (0xFF shl 24) or (r shl 16) or (g shl 8) or b)
        }
    }

    private fun fillRounded(graphics: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, radius: Int, color: Int) {
        if (w < 6 || h < 6 || radius <= 0) {
            graphics.fill(x, y, x + w, y + h, color)
            return
        }
        val r = radius.coerceIn(1, 3)
        if (r == 1) {
            graphics.fill(x + 1, y, x + w - 1, y + 1, color)
            graphics.fill(x, y + 1, x + w, y + h - 1, color)
            graphics.fill(x + 1, y + h - 1, x + w - 1, y + h, color)
            return
        }
        graphics.fill(x + 2, y, x + w - 2, y + 1, color)
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, color)
        graphics.fill(x, y + 2, x + w, y + h - 2, color)
        graphics.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color)
        graphics.fill(x + 2, y + h - 1, x + w - 2, y + h, color)
    }

    private fun outlineRounded(graphics: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, radius: Int, color: Int) {
        if (w < 6 || h < 6 || radius <= 0) {
            graphics.outline(x, y, w, h, color)
            return
        }
        graphics.fill(x + 2, y, x + w - 2, y + 1, color)
        graphics.fill(x + 2, y + h - 1, x + w - 2, y + h, color)
        graphics.fill(x, y + 2, x + 1, y + h - 2, color)
        graphics.fill(x + w - 1, y + 2, x + w, y + h - 2, color)
        graphics.fill(x + 1, y + 1, x + 2, y + 2, color)
        graphics.fill(x + w - 2, y + 1, x + w - 1, y + 2, color)
        graphics.fill(x + 1, y + h - 2, x + 2, y + h - 1, color)
        graphics.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, color)
    }

    private fun trimText(font: net.minecraft.client.gui.Font, text: String, maxW: Int): String {
        if (font.width(text) <= maxW) return text
        val ell = "..."
        val target = (maxW - font.width(ell)).coerceAtLeast(8)
        return font.plainSubstrByWidth(text, target) + ell
    }
}
