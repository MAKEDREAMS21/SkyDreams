package com.skydreams.magicfind

import com.skydreams.SkydreamsMod
import com.skydreams.config.SkydreamsConfig
import com.skydreams.minion.MinionTracker
import com.skydreams.social.DmToastHud
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import kotlin.math.roundToInt

/**
 * Toggleable per-buff Expiring Soon (1h, 30m, 5m, 1m, Expired) & Missing Warning HUD.
 * Purely client-side — checks local cached timestamps once per second (zero packets, zero polling).
 */
object BuffAlertHud {
    private const val MS_1H = 3_600_000L
    private const val MS_30M = 1_800_000L
    private const val MS_5M = 300_000L
    private const val MS_1M = 60_000L
    private val MILESTONES = listOf(
        MS_1H to "1h",
        MS_30M to "30m",
        MS_5M to "5m",
        MS_1M to "1m",
        0L to "EXPIRED",
    )

    private const val BANNER_HOLD_MS = 6_500L

    private data class AlertBanner(
        val text: String,
        val urgent: Boolean,
        val createdAtMs: Long = System.currentTimeMillis(),
    )

    private data class TrackedBuff(
        val id: String,
        val label: String,
        val enabled: Boolean,
        val expiresAtMs: Long,
        val knownMissing: Boolean,
    )

    private var tickCounter = 0
    private val lastExpiryByBuff = mutableMapOf<String, Long>()
    private val lastRemainingByBuff = mutableMapOf<String, Long>()
    private var alertedMinionDueAtMs: Long = 0L
    private var worldJoinedAtMs: Long = 0L

    @Volatile
    private var activeBanner: AlertBanner? = null

    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            if (client.player == null) {
                worldJoinedAtMs = 0L
                return@register
            }
            if (worldJoinedAtMs == 0L) {
                worldJoinedAtMs = System.currentTimeMillis()
            }
            tickCounter++
            if (tickCounter % 20 != 0) return@register
            checkBuffMilestones()
            checkMinionOverdue()
        }

        HudElementRegistry.addLast(
            Identifier.fromNamespaceAndPath(SkydreamsMod.MOD_ID, "buff_alerts"),
        ) { graphics, _ ->
            renderHudPill(graphics)
        }
    }

    fun pushTestBuffWarning() {
        activeBanner = AlertBanner(
            text = "Century Cake expires in 5m!",
            urgent = false,
            createdAtMs = System.currentTimeMillis(),
        )
        DmToastHud.playConfiguredSound()
    }

    private fun trackedBuffs(now: Long): List<TrackedBuff> {
        val cfg = SkydreamsConfig.data
        val p = MagicFindProfile.data

        val cakeExpired = p.centuryCakeExpiresAtMs in 1..now
        val cakeMissing = cakeExpired || (p.flatBonusesScanned && p.centuryCakeExpiresAtMs <= now)

        val beaconHasTimer = p.beaconPowerExpiresAtMs > 0L
        val beaconRunning = if (beaconHasTimer) p.beaconPowerExpiresAtMs > now else (p.beaconFuelActive || p.beaconMfFromStats > 0.0)
        val beaconMissing = (p.beaconScanned || beaconHasTimer) && !beaconRunning

        val cookieExpired = p.cookieExpiresAtMs in 1..now
        val cookieMissing = p.boosterCookieActive == false || cookieExpired

        val godPotExpired = p.godPotExpiresAtMs in 1..now
        val godPotMissing = p.godPotionActive == false || godPotExpired

        return listOf(
            TrackedBuff(
                id = "century_cake",
                label = "Century Cake",
                enabled = cfg.buffAlertCake,
                expiresAtMs = p.centuryCakeExpiresAtMs,
                knownMissing = cakeMissing,
            ),
            TrackedBuff(
                id = "beacon",
                label = "Island Beacon",
                enabled = cfg.buffAlertBeacon,
                expiresAtMs = p.beaconPowerExpiresAtMs,
                knownMissing = beaconMissing,
            ),
            TrackedBuff(
                id = "cookie",
                label = "Booster Cookie",
                enabled = cfg.buffAlertCookie,
                expiresAtMs = p.cookieExpiresAtMs,
                knownMissing = cookieMissing,
            ),
            TrackedBuff(
                id = "god_pot",
                label = "God Potion",
                enabled = cfg.buffAlertGodPot,
                expiresAtMs = p.godPotExpiresAtMs,
                knownMissing = godPotMissing,
            ),
        )
    }

    private fun checkBuffMilestones() {
        val cfg = SkydreamsConfig.data
        if (!cfg.buffAlertsEnabled) return
        val now = System.currentTimeMillis()

        for (buff in trackedBuffs(now)) {
            if (!buff.enabled || buff.expiresAtMs <= 0L) {
                lastExpiryByBuff.remove(buff.id)
                lastRemainingByBuff.remove(buff.id)
                continue
            }

            val remaining = (buff.expiresAtMs - now).coerceAtLeast(0L)
            val prevExpiry = lastExpiryByBuff[buff.id]
            val prevRemaining = lastRemainingByBuff[buff.id]

            // First time seeing this expiry cycle: seed without spamming already-passed milestones
            if (prevExpiry == null || kotlin.math.abs(prevExpiry - buff.expiresAtMs) > 90_000L || prevRemaining == null) {
                lastExpiryByBuff[buff.id] = buff.expiresAtMs
                lastRemainingByBuff[buff.id] = remaining
                continue
            }

            // Detect crossing any milestone (1h, 30m, 5m, 1m, EXPIRED) strictly once
            for ((thresholdMs, label) in MILESTONES) {
                if (prevRemaining > thresholdMs && remaining <= thresholdMs) {
                    fireMilestoneAlert(buff.label, thresholdMs, label)
                    break
                }
            }

            lastExpiryByBuff[buff.id] = buff.expiresAtMs
            lastRemainingByBuff[buff.id] = remaining
        }
    }

    private fun checkMinionOverdue() {
        val cfg = SkydreamsConfig.data
        if (!cfg.buffAlertsEnabled || !cfg.buffAlertMinions) return
        val now = System.currentTimeMillis()
        // Wait 5s after joining a world so the login reminder pops cleanly once HUD is settled
        if (worldJoinedAtMs > 0L && now - worldJoinedAtMs < 5_000L) return

        val dueAt = MinionTracker.dueAtMs()
        if (dueAt <= 0L) return
        if (now < dueAt) {
            if (alertedMinionDueAtMs != 0L && alertedMinionDueAtMs != dueAt) {
                alertedMinionDueAtMs = 0L
            }
            return
        }
        // Fire strictly once per overdue cycle (resets automatically once you click a Minion or raise alert hours!)
        if (alertedMinionDueAtMs == dueAt) return
        alertedMinionDueAtMs = dueAt

        val elapsed = MinionTracker.elapsedSinceLastMs(now)
        val elapsedStr = MinionTracker.formatDurationCompact(elapsed)
        val msg = "Collect Minions! Not checked for $elapsedStr"

        if (cfg.buffAlertTitleWarnings) {
            activeBanner = AlertBanner(text = msg, urgent = false, createdAtMs = now)
            DmToastHud.playConfiguredSound()

            val client = Minecraft.getInstance()
            client.execute {
                client.gui.hud.chat.addClientSystemMessage(
                    Component.literal("[${SkydreamsMod.MOD_NAME}] ")
                        .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                        .append(Component.literal("⚠ $msg").withStyle(ChatFormatting.GOLD)),
                )
            }
        }
    }

    private fun fireMilestoneAlert(buffLabel: String, thresholdMs: Long, milestoneLabel: String) {
        val cfg = SkydreamsConfig.data
        val isExpired = thresholdMs <= 0L
        val urgent = isExpired || thresholdMs <= MS_1M
        val text = if (isExpired) {
            "$buffLabel has EXPIRED!"
        } else {
            "$buffLabel expires in $milestoneLabel!"
        }

        if (cfg.buffAlertTitleWarnings) {
            activeBanner = AlertBanner(text = text, urgent = urgent, createdAtMs = System.currentTimeMillis())
            DmToastHud.playConfiguredSound()

            val client = Minecraft.getInstance()
            client.execute {
                client.gui.hud.chat.addClientSystemMessage(
                    Component.literal("[${SkydreamsMod.MOD_NAME}] ")
                        .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                        .append(
                            Component.literal("⚠ $text")
                                .withStyle(if (urgent) ChatFormatting.RED else ChatFormatting.GOLD),
                        ),
                )
            }
        }
    }

    private fun renderHudPill(graphics: GuiGraphicsExtractor) {
        val client = Minecraft.getInstance()
        if (client.player == null) return
        val cfg = SkydreamsConfig.data
        val now = System.currentTimeMillis()

        // 1. Live milestone / test warning banner (takes priority for 6.5s)
        val liveBanner = activeBanner
        if (liveBanner != null) {
            val elapsed = now - liveBanner.createdAtMs
            if (elapsed >= BANNER_HOLD_MS) {
                activeBanner = null
            } else {
                val fade = when {
                    elapsed < 200L -> elapsed / 200.0
                    elapsed > BANNER_HOLD_MS - 400L -> ((BANNER_HOLD_MS - elapsed) / 400.0).coerceIn(0.0, 1.0)
                    else -> 1.0
                }
                drawTopCenterWarningPill(
                    graphics = graphics,
                    text = liveBanner.text,
                    urgent = liveBanner.urgent,
                    alphaScale = fade,
                )
                return
            }
        }

        // 2. Persistent subtle top-center HUD pill for expiring-soon (<= 1h) or missing enabled buffs
        if (!cfg.buffAlertsEnabled || !cfg.buffAlertShowMissingHud) return
        val buffs = trackedBuffs(now).filter { it.enabled }

        val soonest = buffs
            .filter { it.expiresAtMs > now && (it.expiresAtMs - now) <= MS_1H }
            .minByOrNull { it.expiresAtMs - now }

        if (soonest != null) {
            val remMs = soonest.expiresAtMs - now
            val remText = formatRemainingCompact(remMs)
            drawTopCenterWarningPill(
                graphics = graphics,
                text = "${soonest.label} expires in $remText!",
                urgent = remMs <= MS_5M,
                alphaScale = 0.94,
            )
            return
        }

        val missing = buffs.filter { it.knownMissing }.map { it.label }.toMutableList()
        if (cfg.buffAlertMinions && MinionTracker.isOverdue(now)) {
            val elapsedStr = MinionTracker.formatDurationCompact(MinionTracker.elapsedSinceLastMs(now))
            missing.add("Minions ($elapsedStr)")
        }
        if (missing.isNotEmpty()) {
            val joined = if (missing.size <= 2) {
                missing.joinToString(", ")
            } else {
                "${missing[0]}, ${missing[1]} +${missing.size - 2}"
            }
            drawTopCenterWarningPill(
                graphics = graphics,
                text = "Missing: $joined",
                urgent = false,
                alphaScale = 0.90,
            )
        }
    }

    private fun drawTopCenterWarningPill(
        graphics: GuiGraphicsExtractor,
        text: String,
        urgent: Boolean,
        alphaScale: Double,
    ) {
        val client = Minecraft.getInstance()
        val font = client.font
        val screenW = client.window.guiScaledWidth

        val prefix = "⚠ "
        val fullText = "$prefix$text"
        val textW = font.width(fullText)
        val pillW = textW + 18
        val pillH = 18
        val x = (screenW - pillW) / 2
        val y = 8

        val bgAlpha = (0xE0 * alphaScale).roundToInt().coerceIn(24, 0xE8)
        val borderAlpha = (0xEB * alphaScale).roundToInt().coerceIn(40, 0xFF)
        val textAlpha = (0xFF * alphaScale).roundToInt().coerceIn(48, 0xFF)

        val bgRgb = if (urgent) 0x261012 else 0x23190D
        val borderRgb = if (urgent) 0xFF5F5F else 0xE8A848
        val iconRgb = if (urgent) 0xFF6B6B else 0xFFD060
        val textRgb = if (urgent) 0xFFE6E6 else 0xFFF2D6

        val bgColor = (bgAlpha shl 24) or bgRgb
        val borderColor = (borderAlpha shl 24) or borderRgb
        val iconColor = (textAlpha shl 24) or iconRgb
        val textColor = (textAlpha shl 24) or textRgb

        // Soft drop shadow
        val shadowAlpha = (0x55 * alphaScale).roundToInt().coerceIn(0, 0x55)
        fillRoundedPill(graphics, x + 1, y + 2, pillW, pillH, (shadowAlpha shl 24))
        // Rounded dark-amber/crimson glass fill + crisp rounded outline
        fillRoundedPill(graphics, x, y, pillW, pillH, bgColor)
        outlineRoundedPill(graphics, x, y, pillW, pillH, borderColor)

        val tx = x + 9
        val ty = y + (pillH - font.lineHeight) / 2
        graphics.text(font, prefix, tx, ty, iconColor, true)
        graphics.text(font, text, tx + font.width(prefix), ty, textColor, true)
    }

    private fun fillRoundedPill(graphics: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, color: Int) {
        if (w < 6 || h < 6) {
            graphics.fill(x, y, x + w, y + h, color)
            return
        }
        graphics.fill(x + 2, y, x + w - 2, y + 1, color)
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, color)
        graphics.fill(x, y + 2, x + w, y + h - 2, color)
        graphics.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color)
        graphics.fill(x + 2, y + h - 1, x + w - 2, y + h, color)
    }

    private fun outlineRoundedPill(graphics: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, color: Int) {
        if (w < 6 || h < 6) {
            graphics.outline(x, y, w, h, color)
            return
        }
        // Top & bottom edges
        graphics.fill(x + 2, y, x + w - 2, y + 1, color)
        graphics.fill(x + 2, y + h - 1, x + w - 2, y + h, color)
        // Left & right edges
        graphics.fill(x, y + 2, x + 1, y + h - 2, color)
        graphics.fill(x + w - 1, y + 2, x + w, y + h - 2, color)
        // 4 rounded corner pixels
        graphics.fill(x + 1, y + 1, x + 2, y + 2, color)
        graphics.fill(x + w - 2, y + 1, x + w - 1, y + 2, color)
        graphics.fill(x + 1, y + h - 2, x + 2, y + h - 1, color)
        graphics.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, color)
    }

    private fun formatRemainingCompact(ms: Long): String {
        val totalSec = (ms / 1_000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return when {
            mins >= 60L -> "${mins / 60L}h ${mins % 60L}m"
            mins >= 1L -> "${mins}m"
            else -> "${secs}s"
        }
    }
}
