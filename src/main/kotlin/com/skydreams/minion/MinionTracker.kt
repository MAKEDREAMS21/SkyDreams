package com.skydreams.minion

import com.skydreams.config.SkydreamsConfig
import com.skydreams.magicfind.MagicFindProfile
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen

/**
 * Tracks when the player last opened/clicked a Hypixel SkyBlock Minion GUI
 * (e.g. `Slime Minion XI`, `Inferno Minion XI`, `Revenant Minion XII`) and computes
 * whether minions are due for collection based on `SkydreamsConfig.data.minionAlertHours`.
 *
 * Purely passive client-side listener — zero packets, zero polling.
 */
object MinionTracker {
    private val FORMATTING_REGEX = Regex("§.")

    // Matches Hypixel Minion GUI titles: "<Type> Minion I..XII" (never matches "Crafted Minions" / "Minion Slots")
    private val MINION_GUI_REGEX = Regex(
        "^.+?\\s+Minion\\s+(?:XII|XI|X|IX|VIII|VII|VI|V|IV|III|II|I)\\b",
        RegexOption.IGNORE_CASE,
    )

    private const val MS_PER_HOUR = 3_600_000L

    fun init() {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractContainerScreen<*>) return@register
            val cleanTitle = FORMATTING_REGEX.replace(screen.title.string, "").trim()
            if (MINION_GUI_REGEX.containsMatchIn(cleanTitle)) {
                markCollected(cleanTitle)
            }
        }
    }

    fun markCollected(minionTitle: String = "") {
        val data = MagicFindProfile.data
        data.lastMinionCollectedAtMs = System.currentTimeMillis()
        if (minionTitle.isNotBlank()) {
            data.lastMinionName = minionTitle
        }
        MagicFindProfile.save()
    }

    fun lastCollectedAtMs(): Long = MagicFindProfile.data.lastMinionCollectedAtMs

    fun lastMinionName(): String = MagicFindProfile.data.lastMinionName

    fun thresholdHours(): Int = SkydreamsConfig.data.minionAlertHours.coerceIn(1, 720)

    fun dueAtMs(): Long {
        val last = lastCollectedAtMs()
        if (last <= 0L) return 0L
        return last + thresholdHours().toLong() * MS_PER_HOUR
    }

    fun remainingMs(now: Long = System.currentTimeMillis()): Long {
        val due = dueAtMs()
        if (due <= 0L) return -1L
        return (due - now).coerceAtLeast(0L)
    }

    fun elapsedSinceLastMs(now: Long = System.currentTimeMillis()): Long {
        val last = lastCollectedAtMs()
        if (last <= 0L) return -1L
        return (now - last).coerceAtLeast(0L)
    }

    fun isOverdue(now: Long = System.currentTimeMillis()): Boolean {
        val due = dueAtMs()
        return due > 0L && now >= due
    }

    fun formatThresholdLabel(hours: Int = thresholdHours()): String {
        val h = hours.coerceIn(1, 720)
        val days = h / 24
        val remH = h % 24
        return when {
            days > 0 && remH == 0 -> "${h}h (${days}d)"
            days > 0 -> "${h}h (${days}d ${remH}h)"
            else -> "${h}h"
        }
    }

    fun formatDurationCompact(ms: Long): String {
        val totalMin = (ms / 60_000L).coerceAtLeast(0L)
        val days = totalMin / (60L * 24L)
        val hours = (totalMin % (60L * 24L)) / 60L
        val mins = totalMin % 60L
        return when {
            days > 0L -> "${days}d ${hours}h"
            hours > 0L -> "${hours}h ${mins}m"
            mins > 0L -> "${mins}m"
            else -> "Just now"
        }
    }
}
