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
data class SlayerProgressEntry(
    var level: Int = 0,
    var totalXp: Long = -1L,
    var xpToNextLevel: Long = -1L,
    var selectedTier: Int = 4,
    var bestKillTimeMs: Long = 0L,
    var recentKillTimesMs: MutableList<Long> = mutableListOf(), // Last 5 kills!
    var lifetimeTrackedKills: Int = 0,
)

@Serializable
data class SlayerRngDropRecord(
    val slayerId: String,
    val itemName: String,
    var count: Int = 1,
    var bestMagicFind: Int = 0,
    var lastDroppedAtMs: Long = 0L,
)

@Serializable
data class LastDamageBreakdown(
    val slayerId: String = "",
    val bossTitle: String = "",
    val rawDamage: Long = 0L,
    val fireDamage: Long = 0L,
    val poisonDamage: Long = 0L,
    val killDurationMs: Long = 0L,
    val recordedAtMs: Long = 0L,
) {
    val totalDamage: Long
        get() = (rawDamage + fireDamage + poisonDamage).coerceAtLeast(0L)

    fun rawPct(): Double = if (totalDamage > 0L) rawDamage * 100.0 / totalDamage else 0.0
    fun firePct(): Double = if (totalDamage > 0L) fireDamage * 100.0 / totalDamage else 0.0
    fun poisonPct(): Double = if (totalDamage > 0L) poisonDamage * 100.0 / totalDamage else 0.0
}

@Serializable
data class SlayerProfileData(
    // Legacy Enderman fields kept for seamless migration from 0.7.x
    var endermanLevel: Int = 0,
    var endermanTotalXp: Long = -1L,
    var endermanXpToNextLevel: Long = -1L,
    var selectedTier: Int = 4,
    var bestKillTimeMs: Long = 0L,
    var recentKillTimesMs: MutableList<Long> = mutableListOf(),
    var lifetimeTrackedKills: Int = 0,

    // 0.8.0 Multi-Slayer persisted progression (key = SlayerType.id)
    var slayers: MutableMap<String, SlayerProgressEntry> = mutableMapOf(),
    var lastActiveSlayerId: String = SlayerType.ENDERMAN.id,
    var rngDrops: MutableList<SlayerRngDropRecord> = mutableListOf(),
    var lastDamageBreakdown: LastDamageBreakdown = LastDamageBreakdown(),
)

object SlayerProfile {
    const val AVG_WINDOW_SIZE = 5

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val profilePath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}_slayer.json")

    var data: SlayerProfileData = SlayerProfileData()
        private set

    // Session-only stats per slayer (reset on restart or Reset Session click)
    private val sessionKillsMap = mutableMapOf<SlayerType, Int>()

    @Volatile
    var sessionKills: Int = 0

    @Volatile
    var sessionStartedMs: Long = 0L

    fun load() {
        val path = profilePath
        if (!Files.exists(path)) {
            data = SlayerProfileData()
            ensureAllEntries()
            return
        }
        try {
            data = json.decodeFromString<SlayerProfileData>(Files.readString(path))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to load SkyDreams Slayer profile, resetting.", e)
            data = SlayerProfileData()
        }
        migrateLegacyAndNormalize()
    }

    private fun migrateLegacyAndNormalize() {
        ensureAllEntries()
        val eman = entryFor(SlayerType.ENDERMAN)
        if (eman.level == 0 && data.endermanLevel > 0) eman.level = data.endermanLevel
        if (eman.totalXp < 0L && data.endermanTotalXp >= 0L) eman.totalXp = data.endermanTotalXp
        if (eman.xpToNextLevel < 0L && data.endermanXpToNextLevel >= 0L) eman.xpToNextLevel = data.endermanXpToNextLevel
        if (eman.bestKillTimeMs == 0L && data.bestKillTimeMs > 0L) eman.bestKillTimeMs = data.bestKillTimeMs
        if (eman.lifetimeTrackedKills == 0 && data.lifetimeTrackedKills > 0) eman.lifetimeTrackedKills = data.lifetimeTrackedKills
        if (eman.recentKillTimesMs.isEmpty() && data.recentKillTimesMs.isNotEmpty()) {
            eman.recentKillTimesMs.addAll(data.recentKillTimesMs.takeLast(AVG_WINDOW_SIZE))
        }
        // Trim all slayers' avg kill windows to last 5 attempts
        for (entry in data.slayers.values) {
            while (entry.recentKillTimesMs.size > AVG_WINDOW_SIZE) {
                entry.recentKillTimesMs.removeAt(0)
            }
        }
    }

    private fun ensureAllEntries() {
        for (type in SlayerType.entries) {
            if (type.id !in data.slayers) {
                data.slayers[type.id] = SlayerProgressEntry(selectedTier = type.maxTier)
            }
        }
    }

    fun save() {
        ensureAllEntries()
        // Keep legacy fields synced for Enderman
        val eman = entryFor(SlayerType.ENDERMAN)
        data.endermanLevel = eman.level
        data.endermanTotalXp = eman.totalXp
        data.endermanXpToNextLevel = eman.xpToNextLevel
        data.selectedTier = eman.selectedTier
        data.bestKillTimeMs = eman.bestKillTimeMs
        data.lifetimeTrackedKills = eman.lifetimeTrackedKills

        val path = profilePath
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(SlayerProfileData.serializer(), data))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to save SkyDreams Slayer profile.", e)
        }
    }

    fun entryFor(type: SlayerType): SlayerProgressEntry {
        return data.slayers.getOrPut(type.id) {
            SlayerProgressEntry(selectedTier = type.maxTier)
        }
    }

    fun lastActiveSlayer(): SlayerType = SlayerType.fromId(data.lastActiveSlayerId) ?: SlayerType.ENDERMAN

    fun setLastActiveSlayer(type: SlayerType) {
        if (data.lastActiveSlayerId != type.id) {
            data.lastActiveSlayerId = type.id
            save()
        }
    }

    fun sessionKillsFor(type: SlayerType): Int = sessionKillsMap[type] ?: 0

    fun resetSession(type: SlayerType? = null) {
        if (type == null) {
            sessionKills = 0
            sessionKillsMap.clear()
            sessionStartedMs = 0L
            for (e in data.slayers.values) {
                e.recentKillTimesMs.clear()
                e.bestKillTimeMs = 0L
            }
        } else {
            val prev = sessionKillsMap.remove(type) ?: 0
            sessionKills = (sessionKills - prev).coerceAtLeast(0)
            val e = entryFor(type)
            e.recentKillTimesMs.clear()
            e.bestKillTimeMs = 0L
        }
        save()
    }

    fun resetRngDrops() {
        data.rngDrops.clear()
        save()
    }

    fun levelProgressRatio(type: SlayerType = lastActiveSlayer()): Double {
        val e = entryFor(type)
        val lvl = e.level.coerceIn(0, type.maxLevel)
        if (lvl >= type.maxLevel) return 1.0
        val prevThreshold = type.levelThresholds[lvl]
        val nextThreshold = type.levelThresholds[lvl + 1]
        val span = (nextThreshold - prevThreshold).coerceAtLeast(1L)

        val remaining = remainingXpToNextLevel(type)
        if (remaining >= 0L) {
            return (1.0 - remaining.toDouble() / span.toDouble()).coerceIn(0.0, 1.0)
        }
        if (e.totalXp >= 0L) {
            return ((e.totalXp - prevThreshold).toDouble() / span.toDouble()).coerceIn(0.0, 1.0)
        }
        return 0.0
    }

    fun remainingXpToNextLevel(type: SlayerType = lastActiveSlayer()): Long {
        val e = entryFor(type)
        val lvl = e.level.coerceIn(0, type.maxLevel)
        if (lvl >= type.maxLevel) return 0L
        if (e.xpToNextLevel >= 0L) return e.xpToNextLevel
        if (e.totalXp >= 0L) {
            val target = type.levelThresholds[lvl + 1]
            return (target - e.totalXp).coerceAtLeast(0L)
        }
        return -1L
    }

    fun killsNeededForNextLevel(
        type: SlayerType = lastActiveSlayer(),
        tier: Int = entryFor(type).selectedTier,
        aatrox: Boolean = SkydreamsConfig.data.slayerAatroxBonus,
    ): Int {
        val rem = remainingXpToNextLevel(type)
        if (rem <= 0L) return 0
        val perKill = type.xpPerKill(tier, aatrox).coerceAtLeast(1)
        return ceil(rem.toDouble() / perKill.toDouble()).toInt()
    }

    fun averageKillTimeSec(type: SlayerType = lastActiveSlayer()): Double? {
        val list = entryFor(type).recentKillTimesMs
        if (list.isEmpty()) return null
        return list.average() / 1000.0
    }

    fun recordBossKill(type: SlayerType, killDurationMs: Long) {
        if (sessionStartedMs == 0L) sessionStartedMs = System.currentTimeMillis()
        sessionKills++
        sessionKillsMap[type] = (sessionKillsMap[type] ?: 0) + 1
        data.lastActiveSlayerId = type.id

        val e = entryFor(type)
        e.lifetimeTrackedKills++
        if (killDurationMs in 1_000L..600_000L) {
            e.recentKillTimesMs.add(killDurationMs)
            while (e.recentKillTimesMs.size > AVG_WINDOW_SIZE) {
                e.recentKillTimesMs.removeAt(0)
            }
            if (e.bestKillTimeMs == 0L || killDurationMs < e.bestKillTimeMs) {
                e.bestKillTimeMs = killDurationMs
            }
        }
        save()
    }

    fun recordRngDrop(type: SlayerType, itemName: String, magicFind: Int) {
        val cleanName = itemName.trim()
        if (cleanName.isBlank()) return
        val existing = data.rngDrops.firstOrNull {
            it.slayerId.equals(type.id, ignoreCase = true) && it.itemName.equals(cleanName, ignoreCase = true)
        }
        val now = System.currentTimeMillis()
        if (existing != null) {
            existing.count++
            if (magicFind > existing.bestMagicFind) existing.bestMagicFind = magicFind
            existing.lastDroppedAtMs = now
        } else {
            data.rngDrops.add(
                0,
                SlayerRngDropRecord(
                    slayerId = type.id,
                    itemName = cleanName,
                    count = 1,
                    bestMagicFind = magicFind,
                    lastDroppedAtMs = now,
                ),
            )
            while (data.rngDrops.size > 60) {
                data.rngDrops.removeAt(data.rngDrops.lastIndex)
            }
        }
        save()
    }

    fun recordDamageBreakdown(breakdown: LastDamageBreakdown) {
        if (breakdown.totalDamage <= 0L) return
        data.lastDamageBreakdown = breakdown
        save()
    }

    fun rngDropsFor(type: SlayerType? = null): List<SlayerRngDropRecord> {
        val list = if (type == null) data.rngDrops else data.rngDrops.filter { it.slayerId.equals(type.id, true) }
        return list.sortedByDescending { it.lastDroppedAtMs }
    }
}
