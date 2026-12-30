package com.skydreams.slayer

import com.skydreams.SkydreamsMod
import com.skydreams.config.SkydreamsConfig
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.Guardian
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerTeam
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot

enum class VoidgloomPhase(val label: String, val bgColor: Int, val borderColor: Int, val textColor: Int) {
    HITSHIELD("HITSHIELD", 0x48A24CFF, 0xFFD485FF.toInt(), 0xFFF0C2FF.toInt()),
    DAMAGE("DAMAGE", 0x3844D684, 0xFF55FF8C.toInt(), 0xFFA8FFC4.toInt()),
    LASERS("LASERS", 0x48FF5252, 0xFFFF6B6B.toInt(), 0xFFFFB8B8.toInt()),
    LASERS_GLYPH("LASERS + GLYPH", 0x55FF3B3B, 0xFFFF6B6B.toInt(), 0xFFFFC4C4.toInt()),
    GLYPH("YANG GLYPH", 0x48FF8833, 0xFFFFAA44.toInt(), 0xFFFFE0A8.toInt()),
}

data class ActiveVoidgloomState(
    val tier: Int,
    val phase: VoidgloomPhase,
    val currentHp: Long,
    val maxHp: Long,
    val hitsRemaining: Int,
    val maxHits: Int,
    val hitsPhaseNumber: Int, // 1, 2, or 3
    val timerText: String,
    val dps: Double,
    val yangGlyphRemainingSec: Double, // > 0 when a Yang Glyph beacon is active
    val ownerName: String,
    val spawnedAtMs: Long,
    val lastSeenMs: Long,
) {
    val hpRatio: Double
        get() = if (maxHp > 0L) (currentHp.toDouble() / maxHp.toDouble()).coerceIn(0.0, 1.0) else 0.0

    val hitsRatio: Double
        get() = if (maxHits > 0) (hitsRemaining.toDouble() / maxHits.toDouble()).coerceIn(0.0, 1.0) else 0.0

    fun nextShieldText(): String {
        if (tier <= 1) return "Final Phase"
        val p66 = (maxHp * 0.666).toLong()
        val p33 = (maxHp * 0.333).toLong()
        return when {
            phase == VoidgloomPhase.HITSHIELD -> "Hits Phase #$hitsPhaseNumber"
            currentHp > p66 -> "Next Shield: 66% (${formatCompactHp(currentHp - p66)})"
            currentHp > p33 -> "Next Shield: 33% (${formatCompactHp(currentHp - p33)})"
            else -> "Final Phase!"
        }
    }

    companion object {
        fun formatCompactHp(hp: Long): String = when {
            hp >= 1_000_000L -> {
                val m = hp / 1_000_000.0
                if (abs(m - m.toLong().toDouble()) < 0.05) "${m.toLong()}M" else String.format(Locale.US, "%.1fM", m)
            }
            hp >= 1_000L -> String.format(Locale.US, "%.0fk", hp / 1_000.0)
            else -> hp.toString()
        }
    }
}

/**
 * Purely client-side, zero-lag Voidgloom Seraph (Enderman Slayer T1–T4) tracker:
 * - Reads active Enderman Slayer quest & spawn progress from the vanilla scoreboard sidebar.
 * - Tracks ONLY YOUR Voidgloom boss (locked via "Spawned by: <IGN>") for live HP, Hitshield Hits,
 *   Timer, 66%/33% thresholds, Rolling DPS, Laser phase (Guardian beams), and Yang Glyph beacons.
 * - Parses Enderman Slayer LVL & exact XP-to-next-level from post-kill chat and Maddox /slayer menus.
 */
object VoidgloomTracker {
    private val FORMATTING_REGEX = Regex("§.")
    private val QUEST_TIER_REGEX = Regex("Voidgloom Seraph\\s+(IV|III|II|I|\\d+)", RegexOption.IGNORE_CASE)
    private val HITS_REGEX = Regex("(\\d+)\\s+Hits?", RegexOption.IGNORE_CASE)
    private val HP_PAIR_REGEX = Regex("([0-9.,]+)([kmbKMB]?)\\s*/\\s*([0-9.,]+)([kmbKMB]?)\\s*❤?")
    private val HP_SINGLE_REGEX = Regex("Voidgloom Seraph\\s+(?:IV|III|II|I)?\\s*([0-9.,]+)([kmbKMB]?)\\s*❤", RegexOption.IGNORE_CASE)
    private val TIMER_REGEX = Regex("\\b(\\d{2}:\\d{2})\\b")
    private val OWNER_REGEX = Regex("Spawned by:\\s*(?:\\[[^\\]]+]\\s*)?([A-Za-z0-9_]{1,16})", RegexOption.IGNORE_CASE)
    private val CHAT_XP_NEXT_REGEX = Regex("Enderman Slayer\\s+LVL\\s+(\\d+)\\s*-\\s*Next\\s+LVL\\s+in\\s+([0-9,]+)\\s*XP", RegexOption.IGNORE_CASE)
    private val CHAT_XP_MAX_REGEX = Regex("Enderman Slayer\\s+LVL\\s+(\\d+)\\s*-\\s*MAXED", RegexOption.IGNORE_CASE)
    private val MENU_TOTAL_XP_REGEX = Regex("Enderman Slayer\\s+XP:?\\s*([0-9,]+)", RegexOption.IGNORE_CASE)
    private val MENU_NEXT_XP_REGEX = Regex("Next\\s+LVL\\s+in:?\\s*([0-9,]+)\\s*XP", RegexOption.IGNORE_CASE)
    private val SPAWN_PROGRESS_REGEX = Regex("\\(?([0-9,]+)\\s*/\\s*([0-9,]+)\\)?\\s*(?:Kills|Combat XP)", RegexOption.IGNORE_CASE)

    @Volatile
    var activeBoss: ActiveVoidgloomState? = null
        private set

    @Volatile
    var hasActiveEndermanQuest: Boolean = false
        private set

    @Volatile
    var bossSpawnedOnScoreboard: Boolean = false
        private set

    @Volatile
    var spawnProgressText: String = ""
        private set

    @Volatile
    var lastBossActivityMs: Long = 0L
        private set

    @Volatile
    var testGlyphBannerUntilMs: Long = 0L
        private set

    private var tickCounter = 0
    private var lastScoreboardQuestTier: Int = 0
    private var bossSpawnTimestampMs = 0L
    private var lastKnownHp: Long = -1L
    private var hitsPhaseCount: Int = 1
    private var wasInHitshield: Boolean = false
    private var dpsSamples = ArrayDeque<Pair<Long, Long>>() // (timestampMs, hp)

    // Yang Glyph tracking (lasts ~5.0s from landing until explosion)
    private var activeGlyphKey: String = ""
    private var activeGlyphStartMs: Long = 0L
    private var lastGlyphSeenMs: Long = 0L
    private var lastGlyphSoundMs: Long = 0L

    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            if (client.player == null || client.level == null) {
                activeBoss = null
                hasActiveEndermanQuest = false
                bossSpawnedOnScoreboard = false
                return@register
            }
            tickCounter++
            if (tickCounter % 5 == 0) {
                scanScoreboard(client)
            }
            // Only scan entities when player has an Enderman quest or an active boss is already locked!
            val shouldScanEntities = tickCounter % 2 == 0 && (
                hasActiveEndermanQuest ||
                    bossSpawnedOnScoreboard ||
                    activeBoss != null ||
                    (System.currentTimeMillis() - lastBossActivityMs < 15_000L)
                )
            if (shouldScanEntities) {
                scanVoidgloomEntities(client)
            }
        }

        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            if (overlay) return@register
            handleChatMessage(stripFormatting(message.string).trim())
        }

        // Scan Maddox /slayer menu automatically when opened
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractContainerScreen<*>) return@register
            val title = stripFormatting(screen.title.string).trim().lowercase()
            if ("slayer" !in title && "voidgloom" !in title && "enderman" !in title && "maddox" !in title) return@register

            var ticks = 0
            ScreenEvents.beforeTick(screen).register { openScreen ->
                ticks++
                if (ticks == 8 || ticks == 24) {
                    if (openScreen is AbstractContainerScreen<*>) {
                        scanSlayerMenu(openScreen)
                    }
                }
            }
        }
    }

    fun triggerTestGlyphAlert() {
        testGlyphBannerUntilMs = System.currentTimeMillis() + 5_000L
        if (SkydreamsConfig.data.slayerYangGlyphSoundEnabled) {
            playSubtleGlyphPing()
        }
    }

    private fun playSubtleGlyphPing() {
        val client = Minecraft.getInstance()
        client.execute {
            client.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.4f, 0.55f))
        }
    }

    fun shouldShowProgressHud(): Boolean {
        val cfg = SkydreamsConfig.data
        if (!cfg.slayerProgressHudEnabled) return false
        if (!cfg.slayerProgressOnlyWhenActiveQuest) return true
        return hasActiveEndermanQuest ||
            activeBoss != null ||
            (System.currentTimeMillis() - lastBossActivityMs < 120_000L)
    }

    private fun scanScoreboard(client: Minecraft) {
        val level = client.level ?: return
        val scoreboard = level.scoreboard
        val sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return

        val scores = scoreboard.listPlayerScores(sidebar)
        val lines = scores.sortedByDescending { it.value() }.map { entry ->
            val team = scoreboard.getPlayersTeam(entry.owner())
            val raw = PlayerTeam.formatNameForTeam(team, Component.literal(entry.owner())).string
            stripFormatting(raw).trim()
        }

        var foundEman = false
        var foundSlayBoss = false
        var progress = ""
        var detectedTier = 0

        for (i in lines.indices) {
            val line = lines[i]
            QUEST_TIER_REGEX.find(line)?.let { m ->
                foundEman = true
                detectedTier = parseRomanOrInt(m.groupValues[1]).coerceIn(1, 4)
                val next = lines.getOrNull(i + 1).orEmpty()
                if (next.contains("Slay the boss", ignoreCase = true)) {
                    foundSlayBoss = true
                } else {
                    SPAWN_PROGRESS_REGEX.find(next)?.let { pm ->
                        progress = "${pm.groupValues[1]}/${pm.groupValues[2]}"
                    }
                }
            }
            if (foundEman && line.contains("Slay the boss", ignoreCase = true)) {
                foundSlayBoss = true
            }
        }

        hasActiveEndermanQuest = foundEman
        bossSpawnedOnScoreboard = foundEman && foundSlayBoss
        spawnProgressText = progress

        if (detectedTier in 1..4) {
            lastBossActivityMs = System.currentTimeMillis()
            if (detectedTier != lastScoreboardQuestTier) {
                lastScoreboardQuestTier = detectedTier
                if (SlayerProfile.data.selectedTier != detectedTier) {
                    SlayerProfile.data.selectedTier = detectedTier
                    SlayerProfile.save()
                }
            }
        } else {
            lastScoreboardQuestTier = 0
        }
        if (bossSpawnedOnScoreboard && bossSpawnTimestampMs == 0L) {
            bossSpawnTimestampMs = System.currentTimeMillis()
        }
        if (!foundEman && activeBoss != null && System.currentTimeMillis() - (activeBoss?.lastSeenMs ?: 0L) > 2_500L) {
            clearBossState()
        }
    }

    private fun scanVoidgloomEntities(client: Minecraft) {
        val player = client.player ?: return
        val level = client.level ?: return
        val myName = player.name.string
        val now = System.currentTimeMillis()

        val armorStands = mutableListOf<ArmorStand>()
        val guardians = mutableListOf<Guardian>()

        for (entity in level.entitiesForRendering()) {
            val dx = entity.x - player.x
            val dz = entity.z - player.z
            if (dx * dx + dz * dz > 38.0 * 38.0) continue

            when (entity) {
                is ArmorStand -> armorStands += entity
                is Guardian -> guardians += entity
            }
        }

        // 1. STRICT owner lock: ONLY track the ArmorStand that explicitly says "Spawned by: <YourIGN>"!
        //    Never falls back to unowned / other players' Voidgloom bosses even if standing right next to you.
        var ownerStand: ArmorStand? = null
        var ownerDistSq = Double.MAX_VALUE
        for (stand in armorStands) {
            val text = stripFormatting(stand.displayName.string).trim()
            val m = OWNER_REGEX.find(text) ?: continue
            if (m.groupValues[1].equals(myName, ignoreCase = true)) {
                val dSq = stand.distanceToSqr(player)
                if (dSq < ownerDistSq) {
                    ownerDistSq = dSq
                    ownerStand = stand
                }
            }
        }

        if (ownerStand == null) {
            val cur = activeBoss
            if (cur != null && now - cur.lastSeenMs > 2_500L) {
                clearBossState()
            }
            return
        }

        // 2. Match ONLY the Voidgloom nametag stacked directly on YOUR ownerStand's vertical (x, z) column!
        var bossTagStand: ArmorStand? = null
        var bossTagText = ""
        var bestDist = Double.MAX_VALUE

        for (stand in armorStands) {
            val text = stripFormatting(stand.displayName.string).trim()
            if (!text.contains("Voidgloom Seraph", ignoreCase = true)) continue

            val hDist = hypot(stand.x - ownerStand.x, stand.z - ownerStand.z)
            val vDiff = abs(stand.y - ownerStand.y)
            if (hDist <= 1.0 && vDiff <= 3.5 && hDist < bestDist) {
                bestDist = hDist
                bossTagStand = stand
                bossTagText = text
            }
        }

        if (bossTagStand == null) {
            val cur = activeBoss
            if (cur != null && now - cur.lastSeenMs > 2_500L) {
                clearBossState()
            }
            return
        }

        // 3. Parse tier, hits / HP, and adjacent countdown timer stacked on the same vertical column
        val tier = QUEST_TIER_REGEX.find(bossTagText)?.let { parseRomanOrInt(it.groupValues[1]).coerceIn(1, 4) }
            ?: SlayerProfile.data.selectedTier.coerceIn(1, 4)
        val maxHpDefault = SlayerProfile.maxHpForTier(tier)
        val maxHits = SlayerProfile.maxHitsForTier(tier)

        var timerText = activeBoss?.timerText ?: "04:00"
        var bestTimerDist = Double.MAX_VALUE
        for (stand in armorStands) {
            if (stand === bossTagStand) continue
            val hDist = hypot(stand.x - bossTagStand.x, stand.z - bossTagStand.z)
            val vDiff = abs(stand.y - bossTagStand.y)
            if (hDist <= 1.0 && vDiff <= 3.0 && hDist < bestTimerDist) {
                val t = stripFormatting(stand.displayName.string).trim()
                TIMER_REGEX.find(t)?.let { tm ->
                    bestTimerDist = hDist
                    timerText = tm.groupValues[1]
                }
            }
        }

        val hitsMatch = HITS_REGEX.find(bossTagText)
        val isHitshield = hitsMatch != null
        val hitsRemaining = hitsMatch?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, maxHits) ?: 0

        var currentHp = if (lastKnownHp > 0L) lastKnownHp else maxHpDefault
        var maxHp = maxHpDefault

        if (!isHitshield) {
            val pairMatch = HP_PAIR_REGEX.find(bossTagText)
            if (pairMatch != null) {
                currentHp = parseCompactNumber(pairMatch.groupValues[1], pairMatch.groupValues[2])
                val parsedMax = parseCompactNumber(pairMatch.groupValues[3], pairMatch.groupValues[4])
                if (parsedMax > 0L) maxHp = parsedMax
            } else {
                HP_SINGLE_REGEX.find(bossTagText)?.let { sm ->
                    currentHp = parseCompactNumber(sm.groupValues[1], sm.groupValues[2])
                }
            }
            currentHp = currentHp.coerceIn(0L, maxHp)
            lastKnownHp = currentHp
        }

        // Track boss spawn timestamp & Hits Phase counter (#1, #2, #3)
        if (activeBoss == null) {
            if (bossSpawnTimestampMs == 0L) bossSpawnTimestampMs = now
            hitsPhaseCount = 1
            wasInHitshield = isHitshield
            dpsSamples.clear()
        } else {
            if (isHitshield && !wasInHitshield) {
                hitsPhaseCount = (hitsPhaseCount + 1).coerceAtMost(3)
            }
            wasInHitshield = isHitshield
        }

        // Rolling 3-second DPS calculation during damage phases
        var dps = 0.0
        if (!isHitshield && currentHp > 0L) {
            dpsSamples.addLast(now to currentHp)
            while (dpsSamples.size > 2 && now - dpsSamples.first().first > 3_500L) {
                dpsSamples.removeFirst()
            }
            if (dpsSamples.size >= 2) {
                val oldest = dpsSamples.first()
                val dt = (now - oldest.first) / 1000.0
                val dmg = (oldest.second - currentHp).coerceAtLeast(0L)
                if (dt >= 0.4) dps = dmg / dt
            }
        } else {
            dpsSamples.clear()
        }

        // 4. Detect Lasers Phase (rotating Guardian beams spawned around Voidgloom!)
        val hasLasers = guardians.any { g ->
            val hDist = hypot(g.x - bossTagStand.x, g.z - bossTagStand.z)
            hDist <= 14.0
        }

        // 5. Detect landed Yang Glyph Beacon (T3/T4) within 12 blocks of YOUR boss
        //    (Uses placed Blocks.BEACON only so flying armor stands & distant players never spam!)
        var glyphKeyFound = ""
        if (tier >= 3 && SkydreamsConfig.data.slayerYangGlyphAlertEnabled) {
            val cx = bossTagStand.x.toInt()
            val cy = (bossTagStand.y - 2.0).toInt()
            val cz = bossTagStand.z.toInt()
            outer@ for (dy in -2..2) {
                for (dx in -12..12) {
                    for (dz in -12..12) {
                        if (dx * dx + dz * dz > 144) continue
                        val pos = BlockPos(cx + dx, cy + dy, cz + dz)
                        if (level.getBlockState(pos).`is`(Blocks.BEACON)) {
                            glyphKeyFound = "block:${pos.x},${pos.y},${pos.z}"
                            break@outer
                        }
                    }
                }
            }
        }

        var glyphRemSec = 0.0
        if (glyphKeyFound.isNotBlank()) {
            lastGlyphSeenMs = now
            if (glyphKeyFound != activeGlyphKey) {
                activeGlyphKey = glyphKeyFound
                activeGlyphStartMs = now
                // Optional subtle note-block ping (OFF by default, strict 6s cooldown, never plays DM sound!)
                if (SkydreamsConfig.data.slayerYangGlyphSoundEnabled && now - lastGlyphSoundMs >= 6_000L) {
                    lastGlyphSoundMs = now
                    playSubtleGlyphPing()
                }
            }
            glyphRemSec = (5.0 - (now - activeGlyphStartMs) / 1000.0).coerceIn(0.1, 5.0)
        } else if (activeGlyphKey.isNotBlank() && now - lastGlyphSeenMs > 900L) {
            activeGlyphKey = ""
            activeGlyphStartMs = 0L
        } else if (activeGlyphKey.isNotBlank()) {
            glyphRemSec = (5.0 - (now - activeGlyphStartMs) / 1000.0).coerceIn(0.0, 5.0)
        }

        val phase = when {
            isHitshield -> VoidgloomPhase.HITSHIELD
            hasLasers && glyphRemSec > 0.0 -> VoidgloomPhase.LASERS_GLYPH
            hasLasers -> VoidgloomPhase.LASERS
            glyphRemSec > 0.0 -> VoidgloomPhase.GLYPH
            else -> VoidgloomPhase.DAMAGE
        }

        lastBossActivityMs = now
        activeBoss = ActiveVoidgloomState(
            tier = tier,
            phase = phase,
            currentHp = currentHp,
            maxHp = maxHp,
            hitsRemaining = hitsRemaining,
            maxHits = maxHits,
            hitsPhaseNumber = hitsPhaseCount,
            timerText = timerText,
            dps = dps,
            yangGlyphRemainingSec = glyphRemSec,
            ownerName = myName,
            spawnedAtMs = bossSpawnTimestampMs,
            lastSeenMs = now,
        )
    }

    private fun handleChatMessage(clean: String) {
        val profile = SlayerProfile.data
        var changed = false

        // 1. Exact Enderman Slayer XP remaining line after killing a boss!
        CHAT_XP_NEXT_REGEX.find(clean)?.let { m ->
            val lvl = m.groupValues[1].toIntOrNull()?.coerceIn(0, 9) ?: return@let
            val nextXp = m.groupValues[2].replace(",", "").toLongOrNull() ?: return@let
            val prevRem = profile.endermanXpToNextLevel
            val prevLvl = profile.endermanLevel

            // Auto-detect Aatrox +25% Slayer XP if we observe a clean +625 / +125 / +31 XP drop!
            if (prevLvl == lvl && prevRem > nextXp) {
                val gained = prevRem - nextXp
                if (gained == 625L || gained == 125L || gained == 31L) {
                    if (!SkydreamsConfig.data.slayerAatroxBonus) {
                        SkydreamsConfig.data.slayerAatroxBonus = true
                        SkydreamsConfig.save()
                    }
                } else if (gained == 500L || gained == 100L || gained == 25L || gained == 5L) {
                    if (SkydreamsConfig.data.slayerAatroxBonus) {
                        SkydreamsConfig.data.slayerAatroxBonus = false
                        SkydreamsConfig.save()
                    }
                }
            }

            profile.endermanLevel = lvl
            profile.endermanXpToNextLevel = nextXp
            if (lvl < 9) {
                profile.endermanTotalXp = (SlayerProfile.ENDERMAN_LEVEL_XP[lvl + 1] - nextXp).coerceAtLeast(0L)
            }
            lastBossActivityMs = System.currentTimeMillis()
            changed = true
        }

        CHAT_XP_MAX_REGEX.find(clean)?.let { m ->
            val lvl = m.groupValues[1].toIntOrNull()?.coerceIn(0, 9) ?: 9
            profile.endermanLevel = lvl
            profile.endermanXpToNextLevel = 0L
            lastBossActivityMs = System.currentTimeMillis()
            changed = true
        }

        if (changed) {
            SlayerProfile.save()
        }

        // 2. Boss slain / quest complete -> record kill time & optional clean chat summary!
        if (clean.contains("NICE! SLAYER BOSS SLAIN!", ignoreCase = true) ||
            clean.contains("SLAYER QUEST COMPLETE!", ignoreCase = true)
        ) {
            val boss = activeBoss
            if (boss != null || (hasActiveEndermanQuest && bossSpawnTimestampMs > 0L)) {
                val tier = boss?.tier ?: profile.selectedTier
                val elapsedMs = if (bossSpawnTimestampMs > 0L) System.currentTimeMillis() - bossSpawnTimestampMs else 0L
                SlayerProfile.recordBossKill(elapsedMs)
                lastBossActivityMs = System.currentTimeMillis()

                if (SkydreamsConfig.data.slayerKillTimeChatEnabled && elapsedMs in 2_000L..600_000L) {
                    val secStr = String.format(Locale.US, "%.1fs", elapsedMs / 1000.0)
                    val killsLeft = SlayerProfile.killsNeededForNextLevel(tier)
                    val nextLvl = (profile.endermanLevel + 1).coerceAtMost(9)
                    val suffix = when {
                        profile.endermanLevel >= 9 -> " • Enderman LVL 9 MAXED!"
                        killsLeft > 0 -> " • $killsLeft× T$tier to LVL $nextLvl"
                        else -> ""
                    }
                    val client = Minecraft.getInstance()
                    client.execute {
                        client.gui.hud.chat.addClientSystemMessage(
                            Component.literal("[${SkydreamsMod.MOD_NAME}] ")
                                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                                .append(
                                    Component.literal("Voidgloom ${SlayerProfile.tierRoman(tier)} slain in $secStr$suffix")
                                        .withStyle(ChatFormatting.GREEN),
                                ),
                        )
                    }
                }
                clearBossState()
            }
        } else if (clean.contains("SLAYER QUEST FAILED!", ignoreCase = true)) {
            clearBossState()
        } else if (clean.contains("SLAYER QUEST STARTED!", ignoreCase = true)) {
            bossSpawnTimestampMs = 0L
            clearBossState()
        }
    }

    private fun scanSlayerMenu(screen: AbstractContainerScreen<*>) {
        val menu = screen.menu
        val containerSlotCount = (menu.slots.size - 36).coerceAtLeast(0)
        if (containerSlotCount == 0) return

        val profile = SlayerProfile.data
        var changed = false

        for (i in 0 until containerSlotCount) {
            val stack = menu.slots[i].item
            if (stack.isEmpty) continue
            val name = stripFormatting(stack.hoverName.string).trim()
            if (!name.contains("Voidgloom", true) && !name.contains("Enderman Slayer", true)) continue

            val lore = getLoreLines(stack)
            val joined = (listOf(name) + lore).joinToString("\n")

            Regex("Enderman Slayer\\s+LVL\\s+(\\d+)", RegexOption.IGNORE_CASE).find(joined)?.let { m ->
                val lvl = m.groupValues[1].toIntOrNull()?.coerceIn(0, 9) ?: return@let
                if (lvl != profile.endermanLevel) {
                    profile.endermanLevel = lvl
                    changed = true
                }
            }
            MENU_TOTAL_XP_REGEX.find(joined)?.let { m ->
                val total = m.groupValues[1].replace(",", "").toLongOrNull() ?: return@let
                if (total != profile.endermanTotalXp) {
                    profile.endermanTotalXp = total
                    changed = true
                }
            }
            MENU_NEXT_XP_REGEX.find(joined)?.let { m ->
                val next = m.groupValues[1].replace(",", "").toLongOrNull() ?: return@let
                if (next != profile.endermanXpToNextLevel) {
                    profile.endermanXpToNextLevel = next
                    changed = true
                }
            }
            if (lore.any { it.contains("MAXED", true) } && profile.endermanLevel >= 9) {
                profile.endermanXpToNextLevel = 0L
                changed = true
            }
        }

        if (changed) SlayerProfile.save()
    }

    private fun clearBossState() {
        activeBoss = null
        bossSpawnTimestampMs = 0L
        lastKnownHp = -1L
        hitsPhaseCount = 1
        wasInHitshield = false
        activeGlyphKey = ""
        activeGlyphStartMs = 0L
        dpsSamples.clear()
    }

    private fun getLoreLines(stack: ItemStack): List<String> {
        val lore = stack.get(DataComponents.LORE) ?: return emptyList()
        return lore.lines().map { stripFormatting(it.string) }
    }

    private fun parseCompactNumber(numStr: String, suffix: String): Long {
        val base = numStr.replace(",", "").toDoubleOrNull() ?: return 0L
        val mult = when (suffix.lowercase()) {
            "k" -> 1_000.0
            "m" -> 1_000_000.0
            "b" -> 1_000_000_000.0
            else -> 1.0
        }
        return (base * mult).toLong()
    }

    private fun parseRomanOrInt(raw: String): Int {
        raw.toIntOrNull()?.let { return it }
        return when (raw.uppercase()) {
            "I" -> 1
            "II" -> 2
            "III" -> 3
            "IV" -> 4
            "V" -> 5
            else -> 4
        }
    }

    private fun stripFormatting(input: String): String = FORMATTING_REGEX.replace(input, "")
}
