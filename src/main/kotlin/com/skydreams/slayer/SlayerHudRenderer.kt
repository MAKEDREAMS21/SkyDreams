package com.skydreams.slayer

import com.skydreams.SkydreamsMod
import com.skydreams.config.SkydreamsConfig
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.resources.Identifier
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renders SkyDreams' two separate movable, scalable Voidgloom Slayer HUD widgets:
 * 1. Active Voidgloom Boss HP & Phase HUD (only visible while your boss is alive)
 * 2. Enderman Slayer Level & Kills-to-Next-Level Tracker (visible while grinding/spawning)
 * Plus a pulsing top-center Yang Glyph warning banner when a beacon lands.
 */
object SlayerHudRenderer {
    const val BOSS_BASE_W = 238
    const val BOSS_BASE_H = 58

    const val PROG_BASE_W = 178
    const val PROG_BASE_H = 66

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

    private fun renderInGameHud(graphics: GuiGraphicsExtractor) {
        val client = Minecraft.getInstance()
        if (client.player == null) return
        val cfg = SkydreamsConfig.data
        if (!cfg.enabled) return

        val screenW = client.window.guiScaledWidth
        val screenH = client.window.guiScaledHeight
        val boss = VoidgloomTracker.activeBoss
        val now = System.currentTimeMillis()

        // 1. Pulsing Yang Glyph alert banner (live glyph OR test alert)
        if (cfg.slayerYangGlyphAlertEnabled) {
            val liveRem = boss?.yangGlyphRemainingSec ?: 0.0
            val testRem = if (VoidgloomTracker.testGlyphBannerUntilMs > now) {
                (VoidgloomTracker.testGlyphBannerUntilMs - now) / 1000.0
            } else {
                0.0
            }
            val rem = maxOf(liveRem, testRem)
            if (rem > 0.05) {
                renderYangGlyphBanner(graphics, screenW, rem)
            }
        }

        // 2. Widget 1: Active Voidgloom Boss HP & Phase Bar (only when YOUR boss is alive)
        if (cfg.slayerBossHudEnabled && boss != null) {
            val scale = clampedScale(cfg.slayerBossHudScale)
            val (bx, by) = resolveBossPos(screenW, screenH, scale)
            renderBossHudAt(graphics, bx, by, scale, boss)
        }

        // 3. Widget 2: Enderman Slayer Level & Kills-to-Next-Level Tracker
        if (VoidgloomTracker.shouldShowProgressHud()) {
            val scale = clampedScale(cfg.slayerProgressHudScale)
            val (px, py) = resolveProgressPos(screenW, screenH, scale)
            renderProgressHudAt(graphics, px, py, scale)
        }
    }

    fun renderYangGlyphBanner(
        graphics: GuiGraphicsExtractor,
        screenW: Int,
        remainingSec: Double,
        y: Int = 6,
    ) {
        val font = Minecraft.getInstance().font
        val text = String.format(Locale.US, "⚠ YANG GLYPH — STAND ON BEACON! (%.1fs)", remainingSec)
        val w = font.width(text) + 18
        val h = 18
        val x = (screenW - w) / 2

        val pulse = 0.5 + 0.5 * sin(System.currentTimeMillis() / 160.0)
        val borderCol = if (pulse > 0.5) 0xFFFFBE55.toInt() else 0xFFFF5F5F.toInt()
        fillRounded(graphics, x + 1, y + 2, w, h, 3, 0x66000000)
        fillRounded(graphics, x, y, w, h, 3, 0xEE2B1116.toInt())
        outlineRounded(graphics, x, y, w, h, 3, borderCol)
        graphics.text(font, text, x + 9, y + (h - font.lineHeight) / 2, 0xFFFFA0A0.toInt(), true)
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
        boss: ActiveVoidgloomState,
    ) {
        val font = Minecraft.getInstance().font
        val pose = graphics.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(scale, scale)

        val w = BOSS_BASE_W
        val h = BOSS_BASE_H

        val cardBorder = when (boss.phase) {
            VoidgloomPhase.HITSHIELD -> 0xCCC57BFF.toInt()
            VoidgloomPhase.DAMAGE -> 0xCC55FF8C.toInt()
            VoidgloomPhase.LASERS, VoidgloomPhase.LASERS_GLYPH -> 0xDDFF5F5F.toInt()
            VoidgloomPhase.GLYPH -> 0xDDFFAA44.toInt()
        }

        // Soft drop shadow + themed smoked-glass panel (matches Settings -> GUI opacity & color!)
        fillRounded(graphics, 1, 2, w, h, 3, themedShadowColor())
        fillRounded(graphics, 0, 0, w, h, 3, themedPanelBg())
        outlineRounded(graphics, 0, 0, w, h, 3, cardBorder)

        // Row 1: ☠ Voidgloom Seraph IV    |    03:42
        val skullCol = when (boss.phase) {
            VoidgloomPhase.LASERS, VoidgloomPhase.LASERS_GLYPH -> 0xFFFF7A7A.toInt()
            else -> 0xFFD88CFF.toInt()
        }
        val title = "Voidgloom Seraph ${SlayerProfile.tierRoman(boss.tier)}"
        graphics.text(font, "☠ ", 8, 6, skullCol, true)
        graphics.text(font, title, 8 + font.width("☠ "), 6, 0xFFF4F7FF.toInt(), true)
        val timerW = font.width(boss.timerText)
        graphics.text(font, boss.timerText, w - timerW - 8, 6, 0xFFFFD866.toInt(), true)

        // Row 2: [PHASE PILL]    |    67 / 100 Hits  OR  151.2M / 210M ❤ (72%)
        val pillText = boss.phase.label
        val pillW = font.width(pillText) + 8
        val pillH = 12
        fillRounded(graphics, 8, 18, pillW, pillH, 2, boss.phase.bgColor)
        outlineRounded(graphics, 8, 18, pillW, pillH, 2, boss.phase.borderColor)
        graphics.text(font, pillText, 12, 20, boss.phase.textColor, true)

        val valueText = if (boss.phase == VoidgloomPhase.HITSHIELD) {
            "${boss.hitsRemaining} / ${boss.maxHits} Hits"
        } else {
            val pct = (boss.hpRatio * 100.0).roundToInt()
            "${ActiveVoidgloomState.formatCompactHp(boss.currentHp)} / ${ActiveVoidgloomState.formatCompactHp(boss.maxHp)} ❤ ($pct%)"
        }
        val valW = font.width(valueText)
        graphics.text(font, valueText, w - valW - 8, 20, 0xFFEEF4FF.toInt(), true)

        // Row 3: Rounded Gradient HP / Hits Progress Bar + 33%/66% Hitshield Tick Markers
        val barX = 8
        val barY = 33
        val barW = w - 16
        val barH = 9
        fillRounded(graphics, barX, barY, barW, barH, 2, themedTrackBg())
        outlineRounded(graphics, barX, barY, barW, barH, 2, 0xAA32405C.toInt())

        val ratio = if (boss.phase == VoidgloomPhase.HITSHIELD) boss.hitsRatio else boss.hpRatio
        val fillW = ((barW - 2) * ratio).roundToInt()
        if (fillW > 0) {
            val (leftRgb, rightRgb) = when (boss.phase) {
                VoidgloomPhase.HITSHIELD -> 0x9B4DFF to 0xE580FF
                VoidgloomPhase.DAMAGE -> 0x28B86A to 0x66FF99
                VoidgloomPhase.LASERS, VoidgloomPhase.LASERS_GLYPH -> 0xE04848 to 0xFF9944
                VoidgloomPhase.GLYPH -> 0xFF8833 to 0xFFD866
            }
            fillHorizontalGradientBar(graphics, barX + 1, barY + 1, fillW, barH - 2, leftRgb, rightRgb)
        }

        // 33% and 66% Hitshield threshold ticks during Damage / Lasers on T2–T4
        if (boss.tier >= 2 && boss.phase != VoidgloomPhase.HITSHIELD) {
            val t33 = barX + 1 + ((barW - 2) * 0.333).roundToInt()
            val t66 = barX + 1 + ((barW - 2) * 0.666).roundToInt()
            graphics.fill(t33, barY + 1, t33 + 1, barY + barH - 1, 0xEEFFE066.toInt())
            graphics.fill(t66, barY + 1, t66 + 1, barY + barH - 1, 0xEEFFE066.toInt())
        }

        // Row 4: Footer info (Left: HP/DPS/Warning  |  Right: Next Shield / Hits Phase #)
        val leftFooter = when {
            boss.phase == VoidgloomPhase.HITSHIELD ->
                "HP: ${ActiveVoidgloomState.formatCompactHp(boss.currentHp)} / ${ActiveVoidgloomState.formatCompactHp(boss.maxHp)} ❤"
            boss.phase == VoidgloomPhase.LASERS || boss.phase == VoidgloomPhase.LASERS_GLYPH ->
                "⚠ Beam Spinning"
            boss.dps >= 10_000.0 ->
                "DPS: ${ActiveVoidgloomState.formatCompactHp(boss.dps.toLong())}/s"
            else ->
                "Owner: ${boss.ownerName}"
        }
        val leftCol = if (boss.phase == VoidgloomPhase.LASERS || boss.phase == VoidgloomPhase.LASERS_GLYPH) {
            0xFFFF9A9A.toInt()
        } else {
            0xFF9FB0CC.toInt()
        }
        val rightFooter = boss.nextShieldText()
        val rightW = font.width(rightFooter)
        val maxLeftW = (w - rightW - 22).coerceAtLeast(36)
        graphics.text(font, trimText(font, leftFooter, maxLeftW), 8, 45, leftCol, false)
        graphics.text(font, rightFooter, w - rightW - 8, 45, 0xFF5CE1FF.toInt(), false)

        pose.popMatrix()
    }

    fun renderProgressHudAt(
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

        val w = PROG_BASE_W
        val h = PROG_BASE_H
        val profile = SlayerProfile.data
        val aatrox = SkydreamsConfig.data.slayerAatroxBonus

        val useSample = previewOverride && profile.endermanXpToNextLevel < 0L && profile.endermanLevel == 0
        val lvl = if (useSample) 7 else profile.endermanLevel.coerceIn(0, 9)
        val tier = profile.selectedTier.coerceIn(1, 4)
        val xpLeft = if (useSample) 194_500L else SlayerProfile.remainingXpToNextLevel()
        val xpPct = if (useSample) 0.514 else SlayerProfile.levelProgressRatio()
        val killsLeft = if (useSample) {
            val perKill = SlayerProfile.xpPerKill(tier, aatrox).coerceAtLeast(1)
            kotlin.math.ceil(xpLeft.toDouble() / perKill.toDouble()).toInt()
        } else {
            SlayerProfile.killsNeededForNextLevel(tier, aatrox)
        }
        val avgSec = if (useSample) 44.2 else SlayerProfile.averageKillTimeSec()

        // Soft drop shadow + themed smoked-glass panel (matches Settings -> GUI opacity, color & accent!)
        val accentRgb = SkydreamsConfig.data.accentColorRgb.takeIf { it != 0 } ?: 0x4CE8D0
        val progBorder = (0xBB shl 24) or (accentRgb and 0xFFFFFF)
        val progTitleCol = (0xFF shl 24) or (SkydreamsConfig.data.accentColorRgb.takeIf { it != 0 } ?: 0x5CE1FF)
        fillRounded(graphics, 1, 2, w, h, 3, themedShadowColor())
        fillRounded(graphics, 0, 0, w, h, 3, themedPanelBg())
        outlineRounded(graphics, 0, 0, w, h, 3, progBorder)

        // Row 1: Enderman Slayer   |   [LVL 7 → 8]
        graphics.text(font, "Enderman Slayer", 8, 6, progTitleCol, true)
        val lvlBadge = if (lvl >= 9) "LVL 9 MAX" else "LVL $lvl → ${lvl + 1}"
        val lbW = font.width(lvlBadge) + 8
        fillRounded(graphics, w - lbW - 7, 4, lbW, 12, 2, 0xAA182E38.toInt())
        outlineRounded(graphics, w - lbW - 7, 4, lbW, 12, 2, progBorder)
        graphics.text(font, lvlBadge, w - lbW - 3, 6, 0xFF7BFFEA.toInt(), false)

        // Row 2: Rounded XP Progress Bar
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
            lvl >= 9 -> "MAXED!"
            xpLeft >= 0L -> String.format(Locale.US, "%,d XP", xpLeft)
            else -> "Open /slayer"
        }
        graphics.text(font, xpStr, w - font.width(xpStr) - 8, 29, if (lvl >= 9) 0xFF55FF7F.toInt() else 0xFFEEF4FF.toInt(), true)

        // Row 4: Kills Needed
        graphics.text(font, "Kills Needed:", 8, 40, 0xFF98A6BE.toInt(), false)
        val killsStr = when {
            lvl >= 9 -> "0 (MAX)"
            xpLeft >= 0L -> {
                val aatroxTag = if (aatrox) " +25%" else ""
                String.format(Locale.US, "%,d× T%d%s", killsLeft, tier, aatroxTag)
            }
            else -> "Kill 1 boss"
        }
        graphics.text(font, killsStr, w - font.width(killsStr) - 8, 40, 0xFFFFD866.toInt(), true)

        // Divider + Row 5: Avg / Spawn Progress  |  ETA
        graphics.fill(8, 51, w - 8, 52, 0x88263248.toInt())
        val leftBot = when {
            VoidgloomTracker.spawnProgressText.isNotBlank() && VoidgloomTracker.activeBoss == null ->
                "Spawn: ${VoidgloomTracker.spawnProgressText}"
            avgSec != null ->
                String.format(Locale.US, "Avg: %.1fs", avgSec)
            else ->
                "Session: ${SlayerProfile.sessionKills} kills"
        }
        val rightBot = when {
            lvl >= 9 -> "GG!"
            avgSec != null && killsLeft > 0 -> "ETA: ${formatEta((killsLeft * avgSec).toLong())}"
            else -> "T$tier (${SlayerProfile.xpPerKill(tier, aatrox)} XP)"
        }
        graphics.text(font, trimText(font, leftBot, w - font.width(rightBot) - 20), 8, 55, 0xFF7FD4FF.toInt(), false)
        graphics.text(font, rightBot, w - font.width(rightBot) - 8, 55, 0xFF8CFFB0.toInt(), false)

        pose.popMatrix()
    }

    fun sampleBossState(phaseIndex: Int): ActiveVoidgloomState {
        val now = System.currentTimeMillis()
        val myName = Minecraft.getInstance().player?.name?.string ?: "Player"
        return when (phaseIndex % 3) {
            0 -> ActiveVoidgloomState(
                tier = 4,
                phase = VoidgloomPhase.HITSHIELD,
                currentHp = 210_000_000L,
                maxHp = 210_000_000L,
                hitsRemaining = 67,
                maxHits = 100,
                hitsPhaseNumber = 1,
                timerText = "03:49",
                dps = 0.0,
                yangGlyphRemainingSec = 0.0,
                ownerName = myName,
                spawnedAtMs = now - 11_000L,
                lastSeenMs = now,
            )
            1 -> ActiveVoidgloomState(
                tier = 4,
                phase = VoidgloomPhase.DAMAGE,
                currentHp = 151_200_000L,
                maxHp = 210_000_000L,
                hitsRemaining = 0,
                maxHits = 100,
                hitsPhaseNumber = 1,
                timerText = "03:18",
                dps = 4_800_000.0,
                yangGlyphRemainingSec = 0.0,
                ownerName = myName,
                spawnedAtMs = now - 42_000L,
                lastSeenMs = now,
            )
            else -> ActiveVoidgloomState(
                tier = 4,
                phase = VoidgloomPhase.LASERS_GLYPH,
                currentHp = 88_400_000L,
                maxHp = 210_000_000L,
                hitsRemaining = 0,
                maxHits = 100,
                hitsPhaseNumber = 2,
                timerText = "02:51",
                dps = 3_200_000.0,
                yangGlyphRemainingSec = 4.2,
                ownerName = myName,
                spawnedAtMs = now - 69_000L,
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
