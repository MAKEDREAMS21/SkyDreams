package com.skydreams.slayer

import com.skydreams.SkydreamsMod
import com.skydreams.config.SkydreamsConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.ceil

@Serializable
data class SlayerProfileData(
    // Enderman Slayer (Voidgloom Seraph) persisted progression
    var endermanLevel: Int = 0, // 0..9
    var endermanTotalXp: Long = -1L, // -1 = unknown
    var endermanXpToNextLevel: Long = -1L, // exact remaining XP from chat or /slayer
    var selectedTier: Int = 4, // 1..4 (auto-updated when Voidgloom quest/boss is seen)
    var bestKillTimeMs: Long = 0L,
    var recentKillTimesMs: MutableList<Long> = mutableListOf(), // up to last 30 kills
    var lifetimeTrackedKills: Int = 0,
)

object SlayerProfile {
    // Official Hypixel SkyBlock Enderman Slayer cumulative XP thresholds for Levels 0..9
    val ENDERMAN_LEVEL_XP = longArrayOf(
        0L, // LVL 0
        10L, // LVL 1
        30L, // LVL 2
        250L, // LVL 3
        1_500L, // LVL 4
        5_000L, // LVL 5
        20_000L, // LVL 6
        100_000L, // LVL 7
        400_000L, // LVL 8
        1_000_000L, // LVL 9
    )

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val profilePath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}_slayer.json")

    var data: SlayerProfileData = SlayerProfileData()
        private set

    // Session-only stats (reset on restart or Reset Session click)
    @Volatile
    var sessionKills: Int = 0

    @Volatile
    var sessionStartedMs: Long = 0L

    fun load() {
        val path = profilePath
        if (!Files.exists(path)) {
            data = SlayerProfileData()
            return
        }
        try {
            data = json.decodeFromString<SlayerProfileData>(Files.readString(path))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to load SkyDreams Slayer profile, resetting.", e)
            data = SlayerProfileData()
        }
    }

    fun save() {
        val path = profilePath
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(SlayerProfileData.serializer(), data))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to save SkyDreams Slayer profile.", e)
        }
    }

    fun resetSession() {
        sessionKills = 0
        sessionStartedMs = 0L
        data.recentKillTimesMs.clear()
        data.bestKillTimeMs = 0L
        save()
    }

    fun xpPerKill(tier: Int, aatrox: Boolean = SkydreamsConfig.data.slayerAatroxBonus): Int {
        val base = when (tier.coerceIn(1, 4)) {
            1 -> 5
            2 -> 25
            3 -> 100
            else -> 500
        }
        return if (aatrox) (base * 1.25).toInt() else base
    }

    fun maxHpForTier(tier: Int): Long = when (tier.coerceIn(1, 4)) {
        1 -> 300_000L
        2 -> 12_000_000L
        3 -> 50_000_000L
        else -> 210_000_000L
    }

    fun maxHitsForTier(tier: Int): Int = when (tier.coerceIn(1, 4)) {
        1 -> 15
        2 -> 30
        3 -> 60
        else -> 100
    }

    fun tierRoman(tier: Int): String = when (tier.coerceIn(1, 4)) {
        1 -> "I"
        2 -> "II"
        3 -> "III"
        else -> "IV"
    }

    fun levelProgressRatio(): Double {
        val lvl = data.endermanLevel.coerceIn(0, 9)
        if (lvl >= 9) return 1.0
        val prevThreshold = ENDERMAN_LEVEL_XP[lvl]
        val nextThreshold = ENDERMAN_LEVEL_XP[lvl + 1]
        val span = (nextThreshold - prevThreshold).coerceAtLeast(1L)

        val remaining = remainingXpToNextLevel()
        if (remaining >= 0L) {
            return (1.0 - remaining.toDouble() / span.toDouble()).coerceIn(0.0, 1.0)
        }
        if (data.endermanTotalXp >= 0L) {
            return ((data.endermanTotalXp - prevThreshold).toDouble() / span.toDouble()).coerceIn(0.0, 1.0)
        }
        return 0.0
    }

    fun remainingXpToNextLevel(): Long {
        val lvl = data.endermanLevel.coerceIn(0, 9)
        if (lvl >= 9) return 0L
        if (data.endermanXpToNextLevel >= 0L) return data.endermanXpToNextLevel
        if (data.endermanTotalXp >= 0L) {
            val target = ENDERMAN_LEVEL_XP[lvl + 1]
            return (target - data.endermanTotalXp).coerceAtLeast(0L)
        }
        return -1L
    }

    fun killsNeededForNextLevel(tier: Int = data.selectedTier, aatrox: Boolean = SkydreamsConfig.data.slayerAatroxBonus): Int {
        val rem = remainingXpToNextLevel()
        if (rem <= 0L) return 0
        val perKill = xpPerKill(tier, aatrox).coerceAtLeast(1)
        return ceil(rem.toDouble() / perKill.toDouble()).toInt()
    }

    fun averageKillTimeSec(): Double? {
        if (data.recentKillTimesMs.isEmpty()) return null
        return data.recentKillTimesMs.average() / 1000.0
    }

    fun recordBossKill(killDurationMs: Long) {
        if (sessionStartedMs == 0L) sessionStartedMs = System.currentTimeMillis()
        sessionKills++
        data.lifetimeTrackedKills++
        if (killDurationMs in 2_000L..600_000L) {
            data.recentKillTimesMs.add(killDurationMs)
            while (data.recentKillTimesMs.size > 30) {
                data.recentKillTimesMs.removeAt(0)
            }
            if (data.bestKillTimeMs == 0L || killDurationMs < data.bestKillTimeMs) {
                data.bestKillTimeMs = killDurationMs
            }
        }
        save()
    }
}
