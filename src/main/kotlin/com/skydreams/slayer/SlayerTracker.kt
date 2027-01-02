package com.skydreams.slayer

import com.skydreams.SkydreamsMod
import com.skydreams.config.SkydreamsConfig
import com.skydreams.hypixel.HypixelLocationTracker
import com.skydreams.mixin.BossHealthOverlayAccessor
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
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.ambient.Bat
import net.minecraft.world.entity.animal.wolf.Wolf
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.item.PrimedTnt
import net.minecraft.world.entity.monster.Guardian
import net.minecraft.world.entity.projectile.EvokerFangs
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerTeam
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

enum class BlazeAttunement(
    val label: String,
    val bgColor: Int,
    val borderColor: Int,
    val textColor: Int,
    val barLeftRgb: Int,
    val barRightRgb: Int,
) {
    NONE("", 0x3844D684, 0xCCFFA64D.toInt(), 0xFFFFD8A8.toInt(), 0xE86A28, 0xFFB84D),
    ASHEN("ASHEN", 0x55484848, 0xFFAAAAAA.toInt(), 0xFFE6E6E6.toInt(), 0x6E6E6E, 0xB8B8B8),
    SPIRIT("SPIRIT", 0x55D8E4FF, 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xC8D8F0, 0xFFFFFF),
    AURIC("AURIC", 0x55C8A014, 0xFFFFDF4D.toInt(), 0xFFFFF29C.toInt(), 0xD9A218, 0xFFE95C),
    CRYSTAL("CRYSTAL", 0x552298B8, 0xFF55EEFF.toInt(), 0xFFB8F8FF.toInt(), 0x22A8D8, 0x7CF4FF),
}

enum class SlayerPhase(
    val label: String,
    val bgColor: Int,
    val borderColor: Int,
    val textColor: Int,
) {
    HITSHIELD("HITSHIELD", 0x48A24CFF, 0xFFD485FF.toInt(), 0xFFF0C2FF.toInt()),
    DAMAGE("DAMAGE", 0x3844D684, 0xFF55FF8C.toInt(), 0xFFA8FFC4.toInt()),
    LASERS("LASERS", 0x48FF5252, 0xFFFF6B6B.toInt(), 0xFFFFB8B8.toInt()),
    LASERS_GLYPH("LASERS + GLYPH", 0x55FF3B3B, 0xFFFF6B6B.toInt(), 0xFFFFC4C4.toInt()),
    GLYPH("YANG GLYPH", 0x48FF8833, 0xFFFFAA44.toInt(), 0xFFFFE0A8.toInt()),

    // Wolf T1–T5
    ALPHA_PUPS("ALPHA PUPS", 0x485CA8FF, 0xFF7FD4FF.toInt(), 0xFFC4ECFF.toInt()),
    POSSESSING("POSSESSING", 0x55A040FF, 0xFFD88CFF.toInt(), 0xFFF2CCFF.toInt()),
    POLTERAGE("POLTERAGE", 0x55FF4566, 0xFFFF6B8A.toInt(), 0xFFFFC2D0.toInt()),

    // Spider T3–T5
    WEB_OF_LIES("EGG SACS", 0x48A0D830, 0xFFC8FF55.toInt(), 0xFFE8FFB0.toInt()),
    CONJOINED("CONJOINED", 0x55FF4D6A, 0xFFFF7A8A.toInt(), 0xFFFFC4CC.toInt()),

    // Blaze T1–T4
    DEMON_SPLIT("DEMON SPLIT", 0x48FF8A2B, 0xFFFFB255.toInt(), 0xFFFFE0B2.toInt()),
    FIRE_PILLAR("FIRE PILLAR", 0x55FF4422, 0xFFFF6644.toInt(), 0xFFFFC4B0.toInt()),

    // Vampire T1–T5
    MANIA("MANIA", 0x559B30FF, 0xFFD87BFF.toInt(), 0xFFF2CCFF.toInt()),
    STAKE_NOW("STAKE NOW!", 0x66FF2244, 0xFFFF5577.toInt(), 0xFFFFD4DC.toInt()),
    KILLER_SPRING("SPRING!", 0x55FF8822, 0xFFFFB84D.toInt(), 0xFFFFE4B5.toInt()),

    // Zombie T5
    THERMONUCLEAR("TNT / NUKE", 0x55FF4444, 0xFFFF7755.toInt(), 0xFFFFCCB8.toInt()),
}

data class WorldHighlightBox(
    val box: AABB,
    val strokeColor: Int,
    val fillColor: Int,
    val label: String = "",
    val labelColor: Int = 0xFFFFFFFF.toInt(),
    val strokeWidth: Float = 2.5f,
    val isMiniboss: Boolean = false,
)

data class CenterAlertBanner(
    val text: String,
    val borderColor: Int,
    val textColor: Int,
    val bgColor: Int = 0xEE2B1116.toInt(),
    val remainingSec: Double = 0.0,
)

data class ActiveSlayerBossState(
    val type: SlayerType,
    val tier: Int,
    val bossTitle: String,
    val phase: SlayerPhase,
    val currentHp: Long,
    val maxHp: Long,
    val hitsRemaining: Int = 0,
    val maxHits: Int = 0,
    val hitsPhaseNumber: Int = 1,
    val timerText: String = "04:00",
    val dps: Double = 0.0,
    val hasShuriken: Boolean = false,
    val isCocooned: Boolean = false,
    val isConjoinedBrood: Boolean = false,
    val ownerName: String = "",
    val spawnedAtMs: Long = 0L,
    val lastSeenMs: Long = 0L,
    // Per-slayer live extras
    val yangGlyphRemainingSec: Double = 0.0,
    val nukekubiHeadCount: Int = 0,
    val wolfPupsAlive: Int = 0,
    val wolfPossessedLabel: String = "",
    val spiderEggsAlive: Int = 0,
    val blazeAttunement: BlazeAttunement = BlazeAttunement.NONE,
    val blazeActiveDemon: String = "",
    val blazePillarRemainingSec: Double = 0.0,
    val vampireStakeReady: Boolean = false,
    val vampireImpelOrder: String = "",
    val vampireImpelRemainingSec: Double = 0.0,
    val vampireSpringRemainingSec: Double = 0.0,
    val vampireIchorRemainingSec: Double = 0.0,
) {
    val hpRatio: Double
        get() = if (maxHp > 0L) (currentHp.toDouble() / maxHp.toDouble()).coerceIn(0.0, 1.0) else 0.0

    val hitsRatio: Double
        get() = if (maxHits > 0) (hitsRemaining.toDouble() / maxHits.toDouble()).coerceIn(0.0, 1.0) else 0.0

    fun barTicks(): List<Pair<Double, Int>> = when (type) {
        SlayerType.ENDERMAN -> if (tier >= 2 && phase != SlayerPhase.HITSHIELD) {
            listOf(0.333 to 0xEEFFE066.toInt(), 0.666 to 0xEEFFE066.toInt())
        } else {
            emptyList()
        }
        SlayerType.WOLF -> when {
            tier == 5 -> listOf(0.333 to 0xEEFF6B8A.toInt(), 0.666 to 0xEED88CFF.toInt())
            else -> listOf(0.50 to 0xEE7FD4FF.toInt())
        }
        SlayerType.SPIDER -> if (tier >= 3 && !isConjoinedBrood) {
            listOf(0.333 to 0xEEC8FF55.toInt(), 0.666 to 0xEEC8FF55.toInt())
        } else {
            emptyList()
        }
        SlayerType.BLAZE -> when {
            tier >= 3 -> listOf(0.333 to 0xEEFFB255.toInt(), 0.666 to 0xEEFFB255.toInt())
            else -> listOf(0.50 to 0xEEFFB255.toInt())
        }
        SlayerType.VAMPIRE -> {
            val ticks = mutableListOf(0.20 to 0xEEFF4466.toInt()) // Steak Stake execute threshold!
            when (tier) {
                1 -> ticks += 0.50 to 0xEED87BFF.toInt()
                2 -> ticks += 0.60 to 0xEED87BFF.toInt()
                else -> {
                    ticks += 0.40 to 0xEED87BFF.toInt()
                    ticks += 0.75 to 0xEED87BFF.toInt()
                }
            }
            ticks
        }
        SlayerType.ZOMBIE -> emptyList()
    }

    fun rightFooterText(): String = when (type) {
        SlayerType.ENDERMAN -> {
            if (tier <= 1) "Final Phase"
            else if (phase == SlayerPhase.HITSHIELD) "Hits Phase #$hitsPhaseNumber"
            else if (nukekubiHeadCount > 0 && SkydreamsConfig.data.slayerEmanNukekubiCounter) "⚠ $nukekubiHeadCount Heads Up!"
            else {
                val p66 = (maxHp * 0.666).toLong()
                val p33 = (maxHp * 0.333).toLong()
                when {
                    currentHp > p66 -> "Next Shield: 66% (${formatCompactHp(currentHp - p66)})"
                    currentHp > p33 -> "Next Shield: 33% (${formatCompactHp(currentHp - p33)})"
                    else -> "Final Phase!"
                }
            }
        }
        SlayerType.WOLF -> when {
            tier == 5 && wolfPossessedLabel.isNotBlank() -> "Hit: $wolfPossessedLabel"
            tier == 5 && currentHp > (maxHp * 0.666).toLong() -> "Dematerialize: 66% (${formatCompactHp(currentHp - (maxHp * 0.666).toLong())})"
            tier == 5 && currentHp > (maxHp * 0.333).toLong() -> "Polterage: 33% (${formatCompactHp(currentHp - (maxHp * 0.333).toLong())})"
            tier == 5 -> "POLTERAGE!"
            wolfPupsAlive > 0 -> {
                val dr = (wolfPupsAlive * 25).coerceAtMost(100)
                if (dr >= 100) "$wolfPupsAlive Pups (IMMUNE!)" else "$wolfPupsAlive Pups ($dr% DR)"
            }
            currentHp > maxHp / 2 -> "Pups: 50% (${formatCompactHp(currentHp - maxHp / 2)})"
            else -> "Final Phase!"
        }
        SlayerType.SPIDER -> when {
            isConjoinedBrood -> "Phase 2 • Conjoined"
            spiderEggsAlive > 0 -> "Break $spiderEggsAlive Egg Sacs!"
            tier >= 3 && currentHp > (maxHp * 0.666).toLong() -> "Web: 66% (${formatCompactHp(currentHp - (maxHp * 0.666).toLong())})"
            tier >= 3 && currentHp > (maxHp * 0.333).toLong() -> "Web: 33% (${formatCompactHp(currentHp - (maxHp * 0.333).toLong())})"
            tier == 5 -> "Conjoined at 0 HP!"
            else -> "Final Phase!"
        }
        SlayerType.BLAZE -> when {
            blazePillarRemainingSec > 0.0 -> String.format(Locale.US, "⚠ Pillar: %.1fs (8 hits)", blazePillarRemainingSec)
            blazeActiveDemon.isNotBlank() -> "Attack: $blazeActiveDemon"
            tier >= 3 && currentHp > (maxHp * 0.666).toLong() -> "Split: 66% (${formatCompactHp(currentHp - (maxHp * 0.666).toLong())})"
            tier >= 3 && currentHp > (maxHp * 0.333).toLong() -> "Split: 33% (${formatCompactHp(currentHp - (maxHp * 0.333).toLong())})"
            tier <= 2 && currentHp > maxHp / 2 -> "Split: 50% (${formatCompactHp(currentHp - maxHp / 2)})"
            else -> if (tier >= 3) "DDR Apocalypse!" else "Final Phase!"
        }
        SlayerType.VAMPIRE -> when {
            vampireStakeReady -> "⚡ USE STEAK STAKE!"
            vampireImpelOrder.isNotBlank() -> String.format(Locale.US, "IMPEL: %s (%.1fs)", vampireImpelOrder, vampireImpelRemainingSec)
            vampireSpringRemainingSec > 0.0 -> String.format(Locale.US, "Spring: %.1fs (L/R)", vampireSpringRemainingSec)
            vampireIchorRemainingSec > 0.0 -> String.format(Locale.US, "Ichor: %.1fs (Claws)", vampireIchorRemainingSec)
            else -> {
                val stakeHp = type.vampireStakeHp(tier)
                "Stake at ${stakeHp}❤ (${(currentHp - stakeHp).coerceAtLeast(0L)} left)"
            }
        }
        SlayerType.ZOMBIE -> if (tier == 5) "Atoned Horror (T5)" else "Tier ${SlayerType.tierRoman(tier)}"
    }

    companion object {
        fun formatCompactHp(hp: Long): String = when {
            hp >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", hp / 1_000_000_000.0)
            hp >= 1_000_000L -> {
                val m = hp / 1_000_000.0
                if (abs(m - m.toLong().toDouble()) < 0.05) "${m.toLong()}M" else String.format(Locale.US, "%.1fM", m)
            }
            hp >= 1_000L -> String.format(Locale.US, "%.0fk", hp / 1_000.0)
            else -> hp.toString()
        }
    }
}

private data class HologramLine(
    val entityId: Int,
    val x: Double,
    val y: Double,
    val z: Double,
    val raw: String,
    val clean: String,
    val colorRgbs: Set<Int> = emptySet(),
    val digitColorRgbs: Set<Int> = emptySet(),
)

private data class PendingKillChatSummary(
    val type: SlayerType,
    val tier: Int,
    val title: String,
    val elapsedMs: Long,
    val queuedAtMs: Long,
)

private data class WolfTrackSample(
    val x: Double,
    val y: Double,
    val z: Double,
    val tick: Int,
    val lastPossessedScoreMs: Long = 0L,
    val reason: String = "",
)

/**
 * Universal 6-Slayer Tracker (Enderman, Wolf T1–T5, Spider T1–T5, Blaze T1–T4, Zombie T1–T5, Vampire T1–T5).
 *
 * Key architecture:
 * - Reads BOTH `Display.TextDisplay` (Hypixel 2026 hologram migration!) and legacy `ArmorStand` entities.
 * - Strict `Spawned by: <IGN>` owner locking + Entity-ID boss locking + 18s Cocoon hatch tracking.
 * - Real Shuriken `✯` indicator, optional Damage Breakdown (Beta), Island-Aware Progress HUD,
 *   Miniboss Spawn Alert, RNG Drop Tracker, and 3D world highlight targets for `SlayerWorldRenderer`.
 */
object SlayerTracker {
    private val FORMATTING_REGEX = Regex("§.")
    private val ROMAN_OR_NUM_REGEX = Regex("\\b(V|IV|III|II|I|[1-5])\\b")
    private val HITS_REGEX = Regex("(\\d+)\\s+Hits?", RegexOption.IGNORE_CASE)
    private val HP_PAIR_REGEX = Regex("([0-9.,]+)([kmbKMB]?)\\s*/\\s*([0-9.,]+)([kmbKMB]?)\\s*❤?")
    private val HP_HEART_REGEX = Regex("([0-9.,]+)([kmbKMB]?)\\s*❤")
    private val TIMER_REGEX = Regex("\\b(\\d{2}:\\d{2})\\b")
    private val OWNER_REGEX = Regex("Spawned\\s+by:?\\s*(?:\\[[^\\]]+]\\s*)?([A-Za-z0-9_]{1,16})", RegexOption.IGNORE_CASE)
    private val OWNER_POSSESSIVE_REGEX = Regex("(?:\\[[^\\]]+]\\s*)?([A-Za-z0-9_]{1,16})['’]s\\s+SLAYER\\s+BOSS", RegexOption.IGNORE_CASE)
    private val SHURIKEN_STAR_CHARS = setOf(
        '✯', '★', '☆', '⭐', '✪', '✦', '✧', '✩', '✫', '✬', '✭', '✮', '✰',
        '✴', '✵', '✶', '✷', '✸', '✹', '✺', '⭑', '⭒', '✨', '✳', '✲', '✱', '⛤', '⛧', '⚝', '⍟',
    )
    private val SPAWN_PROGRESS_REGEX = Regex("\\(?([0-9,]+)\\s*/\\s*([0-9,]+)\\)?\\s*(?:Kills|Combat XP)", RegexOption.IGNORE_CASE)
    private val CHAT_XP_NEXT_REGEX = Regex("(Zombie|Spider|Wolf|Enderman|Blaze|Vampire)\\s+Slayer\\s+LVL\\s+(\\d+)\\s*-\\s*Next\\s+LVL\\s+in\\s+([0-9,]+)\\s*XP", RegexOption.IGNORE_CASE)
    private val CHAT_XP_MAX_REGEX = Regex("(Zombie|Spider|Wolf|Enderman|Blaze|Vampire)\\s+Slayer\\s+LVL\\s+(\\d+)\\s*-\\s*MAXED", RegexOption.IGNORE_CASE)
    private val MENU_TOTAL_XP_REGEX = Regex("(?:Zombie|Spider|Wolf|Enderman|Blaze|Vampire)\\s+Slayer\\s+XP:?\\s*([0-9,]+)", RegexOption.IGNORE_CASE)
    private val MENU_NEXT_XP_REGEX = Regex("Next\\s+LVL\\s+in:?\\s*([0-9,]+)\\s*XP", RegexOption.IGNORE_CASE)
    private val RNG_DROP_REGEX = Regex(
        "(?:CRAZY\\s+RARE|INSANE|PRAY\\s+RNGESUS|VERY\\s+RARE|RARE)\\s+DROP!\\s*\\(?([^()]+?)\\)?(?:\\s*\\(\\+?([0-9,]+)%?[^)]*Magic\\s+Find\\))?",
        RegexOption.IGNORE_CASE,
    )
    private val DAMAGE_NUM_REGEX = Regex("^[^0-9A-Za-z/❤]{0,3}\\s*([0-9,]+(?:\\.[0-9]+)?[kmbKMB]?)\\s*[^0-9A-Za-z/❤]{0,3}$")
    private val IMPEL_ORDER_REGEX = Regex("\\b(CLICK\\s+UP|CLICK\\s+DOWN|JUMP|SNEAK)\\b", RegexOption.IGNORE_CASE)
    private val AREA_LINE_REGEX = Regex("^[⏣ф]\\s*(.+)$")

    @Volatile
    var activeBoss: ActiveSlayerBossState? = null
        private set

    @Volatile
    var activeQuestType: SlayerType? = null
        private set

    @Volatile
    var bossSpawnedOnScoreboard: Boolean = false
        private set

    @Volatile
    var spawnProgressText: String = ""
        private set

    @Volatile
    var currentScoreboardArea: String = ""
        private set

    @Volatile
    var lastBossActivityMs: Long = 0L
        private set

    @Volatile
    var worldHighlights: List<WorldHighlightBox> = emptyList()
        private set

    @Volatile
    var activeBanner: CenterAlertBanner? = null
        private set

    @Volatile
    var postKillBreakdownUntilMs: Long = 0L
        private set

    @Volatile
    var testBannerUntilMs: Long = 0L
        private set

    @Volatile
    var isVampireKillerSpringActive: Boolean = false
        private set

    private var tickCounter = 0
    private var lastScoreboardQuestTier: Int = 0
    private var lastScoreboardQuestType: SlayerType? = null
    private var bossSpawnTimestampMs = 0L
    private var lastKnownHp: Long = -1L
    private var hitsPhaseCount: Int = 1
    private var wasInHitshield: Boolean = false
    private val dpsSamples = ArrayDeque<Pair<Long, Long>>()

    // Strict Boss Locking + Cocooning state
    private var lockedBossTagEntityId: Int = -1
    private var lockedBossMissingSinceMs: Long = 0L
    private var lockedBossHasShuriken: Boolean = false
    private var lastBossPos: Triple<Double, Double, Double>? = null
    private val otherBossEntityIds = HashSet<Int>()
    private var currentBossCocooned: Boolean = false
    private var pendingKillChat: PendingKillChatSummary? = null

    private var recentlySlainType: SlayerType? = null
    private var recentlySlainTier: Int = 0
    private var recentlySlainPos: Triple<Double, Double, Double>? = null
    private var recentlySlainAtMs: Long = 0L

    // Damage Breakdown (Beta) live accumulators for current boss
    private val seenDamageEntityIds = HashSet<Int>()
    private var accumRawDmg: Long = 0L
    private var accumFireDmg: Long = 0L
    private var accumPoisonDmg: Long = 0L

    // Per-slayer mechanic timers
    private var activeGlyphKey: String = ""
    private var activeGlyphStartMs: Long = 0L
    private var lastGlyphSeenMs: Long = 0L
    private var lastGlyphSoundMs: Long = 0L

    private var activePillarKey: String = ""
    private var activePillarStartMs: Long = 0L
    private var lastPillarSeenMs: Long = 0L

    private var activeSpringKey: String = ""
    private var activeSpringStartMs: Long = 0L
    private var lastSpringSeenMs: Long = 0L

    private var activeIchorKey: String = ""
    private var activeIchorStartMs: Long = 0L
    private var lastIchorSeenMs: Long = 0L

    private var activeImpelOrder: String = ""
    private var activeImpelUntilMs: Long = 0L

    private var explosiveWolfAlertUntilMs: Long = 0L
    private var batBarrageAlertUntilMs: Long = 0L
    private var zombieTntAlertUntilMs: Long = 0L

    // Wolf T5 Possessed Alpha Chief tracking
    private val wolfSamples = HashMap<Int, WolfTrackSample>()
    private var detectedPossessedWolfId: Int = -1
    private var detectedPossessedLabel: String = ""
    private var detectedPossessedUntilMs: Long = 0L

    // Miniboss spawn deduplication
    private val seenMinibossIds = HashSet<Int>()
    private var minibossToastText: String = ""
    private var minibossToastUntilMs: Long = 0L

    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            if (client.player == null || client.level == null) {
                activeBoss = null
                activeQuestType = null
                bossSpawnedOnScoreboard = false
                worldHighlights = emptyList()
                activeBanner = null
                isVampireKillerSpringActive = false
                return@register
            }
            tickCounter++
            if (tickCounter % 5 == 0) {
                scanScoreboard(client)
            }
            val now = System.currentTimeMillis()
            val pendingChat = pendingKillChat
            if (pendingChat != null && now - pendingChat.queuedAtMs >= 800L) {
                flushPendingKillChat(usingUpdatedXp = false)
            }
            val inCocoonWindow = recentlySlainType != null && (now - recentlySlainAtMs) < 18_000L
            val shouldScanEntities = tickCounter % 2 == 0 && (
                activeQuestType != null ||
                    bossSpawnedOnScoreboard ||
                    activeBoss != null ||
                    inCocoonWindow ||
                    (now - lastBossActivityMs < 20_000L)
                )
            if (shouldScanEntities) {
                scanWorldEntities(client)
            } else if (tickCounter % 10 == 0 && activeBoss == null) {
                worldHighlights = emptyList()
                updateCenterBanner(now)
            }
        }

        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            val clean = stripFormatting(message.string).trim()
            if (overlay) {
                // Check action bar for Impel orders if fighting Vampire
                if (activeBoss?.type == SlayerType.VAMPIRE && SkydreamsConfig.data.slayerVampImpelAlert) {
                    checkImpelText(clean)
                }
                return@register
            }
            handleChatMessage(clean)
        }

        // Auto-scan Maddox (/call maddox) menus for ALL 6 slayers!
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractContainerScreen<*>) return@register
            val title = stripFormatting(screen.title.string).trim().lowercase()
            if ("slayer" !in title && "maddox" !in title &&
                "voidgloom" !in title && "revenant" !in title &&
                "tarantula" !in title && "sven" !in title &&
                "inferno" !in title && "bloodfiend" !in title
            ) {
                return@register
            }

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

    fun triggerTestBanner() {
        testBannerUntilMs = System.currentTimeMillis() + 5_000L
        if (SkydreamsConfig.data.slayerYangGlyphSoundEnabled) {
            playSubtlePing()
        }
    }

    private fun playSubtlePing() {
        val client = Minecraft.getInstance()
        client.execute {
            client.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.4f, 0.55f))
        }
    }

    fun displaySlayerType(): SlayerType = activeBoss?.type ?: activeQuestType ?: SlayerProfile.lastActiveSlayer()

    /**
     * Island-Aware Progress HUD visibility:
     * - Respects `slayerProgressHudEnabled`.
     * - If `slayerProgressOnlyOnSlayerIsland` is ON, ONLY shows when on the active/last slayer's valid island(s)!
     * - Remembers your last active slayer so entering Crimson Isle after Blaze never randomly shows Spider.
     */
    fun isOnValidSlayerIsland(type: SlayerType): Boolean {
        val mode = HypixelLocationTracker.location.mode
        val area = currentScoreboardArea
        return type.matchesIsland(mode, area)
    }

    fun shouldShowProgressHud(): Boolean {
        val cfg = SkydreamsConfig.data
        if (!cfg.slayerProgressHudEnabled) return false

        val targetType = displaySlayerType()
        if (cfg.slayerProgressOnlyOnSlayerIsland) {
            val onValidIsland = isOnValidSlayerIsland(targetType)
            if (!onValidIsland && activeBoss == null) return false
        }

        if (!cfg.slayerProgressOnlyWhenActiveQuest) return true
        return activeQuestType != null ||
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

        var foundType: SlayerType? = null
        var foundSlayBoss = false
        var progress = ""
        var detectedTier = 0

        for (i in lines.indices) {
            val line = lines[i]
            AREA_LINE_REGEX.find(line)?.let { am ->
                currentScoreboardArea = am.groupValues[1].trim()
            }

            val bossType = SlayerType.detectFromBossText(line)
            if (bossType != null) {
                foundType = bossType
                detectedTier = parseTierFromLine(line, bossType)
                val next = lines.getOrNull(i + 1).orEmpty()
                if (next.contains("Slay the boss", ignoreCase = true)) {
                    foundSlayBoss = true
                } else {
                    SPAWN_PROGRESS_REGEX.find(next)?.let { pm ->
                        progress = "${pm.groupValues[1]}/${pm.groupValues[2]}"
                    }
                }
            }
            if (foundType != null && line.contains("Slay the boss", ignoreCase = true)) {
                foundSlayBoss = true
            }
        }

        activeQuestType = foundType
        bossSpawnedOnScoreboard = foundType != null && foundSlayBoss
        spawnProgressText = progress

        if (foundType != null && detectedTier in 1..foundType.maxTier) {
            lastBossActivityMs = System.currentTimeMillis()
            SlayerProfile.setLastActiveSlayer(foundType)
            if (detectedTier != lastScoreboardQuestTier || foundType != lastScoreboardQuestType) {
                lastScoreboardQuestTier = detectedTier
                lastScoreboardQuestType = foundType
                val entry = SlayerProfile.entryFor(foundType)
                if (entry.selectedTier != detectedTier) {
                    entry.selectedTier = detectedTier
                    SlayerProfile.save()
                }
            }
        } else {
            lastScoreboardQuestTier = 0
            lastScoreboardQuestType = null
        }

        if (bossSpawnedOnScoreboard && bossSpawnTimestampMs == 0L) {
            bossSpawnTimestampMs = System.currentTimeMillis()
        }
    }

    private fun scanWorldEntities(client: Minecraft) {
        val player = client.player ?: return
        val level = client.level ?: return
        val cfg = SkydreamsConfig.data
        val myName = player.name.string
        val now = System.currentTimeMillis()

        val holograms = mutableListOf<HologramLine>()
        val guardians = mutableListOf<Guardian>()
        val wolves = mutableListOf<Wolf>()
        val fangs = mutableListOf<EvokerFangs>()
        val bats = mutableListOf<Bat>()
        val tnts = mutableListOf<PrimedTnt>()
        val allNearbyMobs = mutableListOf<Entity>()

        for (entity in level.entitiesForRendering()) {
            val dx = entity.x - player.x
            val dz = entity.z - player.z
            if (dx * dx + dz * dz > 52.0 * 52.0) continue

            when (entity) {
                is ArmorStand -> {
                    val comp = entity.customName ?: entity.displayName
                    if (comp.string.isNotBlank()) {
                        addHologramLines(holograms, entity.id, entity.x, entity.y, entity.z, comp)
                    }
                }
                is Display.TextDisplay -> {
                    val comp = entity.text
                    if (comp.string.isNotBlank()) {
                        addHologramLines(holograms, entity.id, entity.x, entity.y, entity.z, comp)
                    }
                }
                is Guardian -> guardians += entity
                is Wolf -> wolves += entity
                is EvokerFangs -> fangs += entity
                is Bat -> bats += entity
                is PrimedTnt -> tnts += entity
                else -> allNearbyMobs += entity
            }
        }

        // Collect all boss nametags, owner tags ("Spawned by: <IGN>"), and minibosses!
        val bossLines = mutableListOf<Pair<HologramLine, SlayerType>>()
        val myOwnerLines = mutableListOf<HologramLine>()
        val otherOwnerLines = mutableListOf<HologramLine>()
        val highlights = mutableListOf<WorldHighlightBox>()

        for (holo in holograms) {
            // Check for Impel orders on nearby holograms during Vampire Slayer
            if (activeBoss?.type == SlayerType.VAMPIRE && cfg.slayerVampImpelAlert) {
                checkImpelText(holo.clean)
            }

            extractOwnerName(holo.clean)?.let { ownerIgn ->
                if (ownerIgn.equals(myName, ignoreCase = true)) {
                    myOwnerLines += holo
                } else {
                    otherOwnerLines += holo
                }
                continue
            }

            val bType = SlayerType.detectFromBossText(holo.clean)
            if (bType != null) {
                bossLines += holo to bType
                continue
            }

            // Miniboss Spawn Alert across ALL slayers (only while doing a slayer quest!)
            val qType = activeQuestType
            if (cfg.slayerMinibossAlertEnabled && qType != null && qType.minibossNames.isNotEmpty()) {
                val matchedMini = qType.minibossNames.firstOrNull { holo.clean.contains(it, ignoreCase = true) }
                if (matchedMini != null) {
                    val dSq = (holo.x - player.x) * (holo.x - player.x) + (holo.z - player.z) * (holo.z - player.z)
                    if (dSq <= 28.0 * 28.0) {
                        if (seenMinibossIds.add(holo.entityId)) {
                            minibossToastText = "⚡ MINIBOSS: $matchedMini"
                            minibossToastUntilMs = now + 3_500L
                        }
                        if (cfg.slayer3dBoxesEnabled) {
                            val miniRgb = cfg.slayerMinibossBoxColorRgb and 0xFFFFFF
                            highlights += WorldHighlightBox(
                                box = AABB(holo.x - 0.55, holo.y - 2.1, holo.z - 0.55, holo.x + 0.55, holo.y - 0.1, holo.z + 0.55),
                                strokeColor = (0xFF shl 24) or miniRgb,
                                fillColor = (0x38 shl 24) or miniRgb,
                                label = matchedMini,
                                labelColor = (0xFF shl 24) or miniRgb,
                                isMiniboss = true,
                            )
                        }
                    }
                }
            }
        }

        if (seenMinibossIds.size > 128) seenMinibossIds.clear()
        if (otherBossEntityIds.size > 160) {
            val liveIds = bossLines.mapTo(HashSet()) { it.first.entityId }
            otherBossEntityIds.retainAll(liveIds)
        }

        val inCocoonWindow = recentlySlainType != null && (now - recentlySlainAtMs) < 18_000L

        // 1. If YOUR boss is NOT active on scoreboard, NO "Spawned by: <YourIGN>" exists, AND not in Cocoon window ->
        //    mark all currently-visible bosses as OTHER players' bosses and hide Boss HUD!
        if (!bossSpawnedOnScoreboard && myOwnerLines.isEmpty() && !inCocoonWindow && !currentBossCocooned) {
            for ((holo, _) in bossLines) {
                otherBossEntityIds.add(holo.entityId)
            }
            if (activeBoss != null && now - (activeBoss?.lastSeenMs ?: 0L) > 1_200L) {
                clearBossState()
            }
            worldHighlights = highlights
            isVampireKillerSpringActive = false
            updateCenterBanner(now)
            return
        }

        // 2. Resolve YOUR boss nametag (Priority A: Explicit "Spawned by: <YourIGN>" -> Priority B: Locked Entity ID -> Priority C: Fresh/Cocooned match)
        var pickedBoss: Pair<HologramLine, SlayerType>? = null

        // Priority A: Explicit "Spawned by: <YourIGN>" (both TextDisplay & ArmorStand!)
        if (myOwnerLines.isNotEmpty()) {
            var bestDist = Double.MAX_VALUE
            for (owner in myOwnerLines) {
                for (cand in bossLines) {
                    val hDist = hypot(cand.first.x - owner.x, cand.first.z - owner.z)
                    val vDiff = abs(cand.first.y - owner.y)
                    if (hDist <= 3.5 && vDiff <= 4.5 && hDist < bestDist) {
                        bestDist = hDist
                        pickedBoss = cand
                    }
                }
            }
            // If scoreboard is NOT saying "Slay the boss!" yet your owner tag matched a boss -> it's COCOONED!
            if (pickedBoss != null && !bossSpawnedOnScoreboard) {
                currentBossCocooned = true
            }
        }

        // Priority B: Already hard-locked Entity ID (immune to stacked lobbies!)
        if (pickedBoss == null && lockedBossTagEntityId != -1) {
            val locked = bossLines.firstOrNull { it.first.entityId == lockedBossTagEntityId }
            if (locked != null) {
                pickedBoss = locked
                lockedBossMissingSinceMs = 0L
            } else {
                // Check for Spider T5 Conjoined Brood seamless transition near lastBossPos!
                val anchor = lastBossPos
                if (activeBoss?.type == SlayerType.SPIDER && anchor != null) {
                    val conjoined = bossLines.firstOrNull { (h, t) ->
                        t == SlayerType.SPIDER &&
                            h.clean.contains("Conjoined Brood", ignoreCase = true) &&
                            hypot(h.x - anchor.first, h.z - anchor.third) <= 10.0
                    }
                    if (conjoined != null) {
                        pickedBoss = conjoined
                        lockedBossTagEntityId = conjoined.first.entityId
                        lockedBossMissingSinceMs = 0L
                    }
                }
                if (pickedBoss == null) {
                    if (lockedBossMissingSinceMs == 0L) lockedBossMissingSinceMs = now
                    if (now - lockedBossMissingSinceMs < 1_200L) {
                        worldHighlights = highlights
                        updateCenterBanner(now)
                        return
                    }
                    lockedBossTagEntityId = -1
                    lockedBossMissingSinceMs = 0L
                }
            }
        }

        // Priority C: Cocoon hatch window (boss hatched right where your previous boss died!)
        if (pickedBoss == null && inCocoonWindow) {
            val slayPos = recentlySlainPos
            val slayType = recentlySlainType
            if (slayPos != null && slayType != null) {
                val cocoonCand = bossLines
                    .filter { (h, t) ->
                        t == slayType &&
                            h.entityId !in otherBossEntityIds &&
                            !isOwnedByOther(h, otherOwnerLines) &&
                            hypot(h.x - slayPos.first, h.z - slayPos.third) <= 10.0
                    }
                    .minByOrNull { (h, _) ->
                        hypot(h.x - slayPos.first, h.z - slayPos.third)
                    }
                if (cocoonCand != null) {
                    pickedBoss = cocoonCand
                    currentBossCocooned = true
                    bossSpawnTimestampMs = now
                    recentlySlainAtMs = 0L
                }
            }
        }

        // Priority D: Freshly spawned boss matching active scoreboard quest (NOT in otherBossEntityIds!)
        if (pickedBoss == null && bossSpawnedOnScoreboard) {
            val expectedType = activeQuestType
            val candidates = bossLines.filter { (h, t) ->
                if (expectedType != null && t != expectedType) return@filter false
                if (h.entityId in otherBossEntityIds) return@filter false
                !isOwnedByOther(h, otherOwnerLines)
            }
            val anchor = lastBossPos
            pickedBoss = if (anchor != null) {
                candidates.minByOrNull { (h, _) ->
                    val dx = h.x - anchor.first
                    val dy = h.y - anchor.second
                    val dz = h.z - anchor.third
                    dx * dx + dy * dy + dz * dz
                }
            } else {
                candidates.minByOrNull { (h, _) ->
                    val dx = h.x - player.x
                    val dy = h.y - player.y
                    val dz = h.z - player.z
                    val distSq = dx * dx + dy * dy + dz * dz
                    val hitsBonus = if (HITS_REGEX.containsMatchIn(h.clean)) -25.0 else 0.0
                    distSq + hitsBonus
                }
            }
            if (pickedBoss != null) {
                for ((other, _) in bossLines) {
                    if (other.entityId != pickedBoss.first.entityId) {
                        otherBossEntityIds.add(other.entityId)
                    }
                }
            }
        }

        if (pickedBoss == null) {
            val cur = activeBoss
            if (cur != null && now - cur.lastSeenMs > 2_000L) {
                // If it was a cocooned boss that vanished cleanly (died!), record kill & save breakdown
                if (currentBossCocooned && now - cur.spawnedAtMs > 1_500L) {
                    finalizeDamageBreakdown(cur)
                }
                clearBossState()
            }
            worldHighlights = highlights
            isVampireKillerSpringActive = false
            updateCenterBanner(now)
            return
        }

        val (bossHolo, slayerType) = pickedBoss
        lockedBossTagEntityId = bossHolo.entityId
        lastBossPos = Triple(bossHolo.x, bossHolo.y, bossHolo.z)
        SlayerProfile.setLastActiveSlayer(slayerType)

        // 3. Parse tier, boss title, shuriken ✯, hits / HP, and stacked timer!
        val isConjoinedBrood = slayerType == SlayerType.SPIDER && bossHolo.clean.contains("Conjoined Brood", ignoreCase = true)
        val tier = when {
            isConjoinedBrood -> 5
            bossHolo.clean.contains("Packmaster Soul", ignoreCase = true) -> 5
            bossHolo.clean.contains("Atoned Horror", ignoreCase = true) -> 5
            bossHolo.clean.contains("Primordial Broodfather", ignoreCase = true) -> 5
            else -> parseTierFromLine(bossHolo.clean, slayerType)
                .takeIf { it > 0 }
                ?: (if (lastScoreboardQuestType == slayerType && lastScoreboardQuestTier in 1..slayerType.maxTier) lastScoreboardQuestTier else 0)
                    .takeIf { it > 0 }
                ?: SlayerProfile.entryFor(slayerType).selectedTier.coerceIn(1, slayerType.maxTier)
        }

        val bossTitle = when {
            isConjoinedBrood -> "Conjoined Brood V"
            slayerType == SlayerType.WOLF && tier == 5 -> "Packmaster Soul V"
            slayerType == SlayerType.ZOMBIE && tier == 5 -> "Atoned Horror V"
            else -> "${slayerType.primaryBossName} ${SlayerType.tierRoman(tier)}"
        }

        // Real Shuriken indicator: check boss nametag, stacked holograms (3 blocks), AND live top BossBar (instant!)
        val starOnBossBar = hasShurikenOnBossBar(client, slayerType)
        val starOnBossLine = starOnBossBar || containsShurikenStar(bossHolo.clean) || holograms.any { h ->
            h.entityId != bossHolo.entityId &&
                hypot(h.x - bossHolo.x, h.z - bossHolo.z) <= 3.0 &&
                abs(h.y - bossHolo.y) <= 3.5 &&
                containsShurikenStar(h.clean) &&
                !DAMAGE_NUM_REGEX.matches(h.clean)
        }
        if (starOnBossLine) {
            lockedBossHasShuriken = true
        }
        val hasShuriken = lockedBossHasShuriken

        val maxHpDefault = slayerType.maxHpForTier(tier, conjoinedBrood = isConjoinedBrood)
        val maxHits = slayerType.maxHitsForTier(tier)

        // Find adjacent timer hologram stacked on THIS boss
        var timerText = activeBoss?.timerText ?: "04:00"
        var bestTimerDist = Double.MAX_VALUE
        for (h in holograms) {
            if (h.entityId == bossHolo.entityId && h.clean == bossHolo.clean) continue
            val hDist = hypot(h.x - bossHolo.x, h.z - bossHolo.z)
            val vDiff = abs(h.y - bossHolo.y)
            if (hDist <= 2.2 && vDiff <= 3.5 && hDist < bestTimerDist) {
                TIMER_REGEX.find(h.clean)?.let { tm ->
                    bestTimerDist = hDist
                    timerText = tm.groupValues[1]
                }
            }
        }

        val hitsMatch = if (slayerType == SlayerType.ENDERMAN) HITS_REGEX.find(bossHolo.clean) else null
        val isHitshield = hitsMatch != null
        val hitsRemaining = hitsMatch?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, maxHits) ?: 0

        var currentHp = if (lastKnownHp > 0L && activeBoss?.type == slayerType && activeBoss?.isConjoinedBrood == isConjoinedBrood) {
            lastKnownHp
        } else {
            maxHpDefault
        }
        var maxHp = maxHpDefault

        if (!isHitshield) {
            val pairMatch = HP_PAIR_REGEX.find(bossHolo.clean)
            if (pairMatch != null) {
                currentHp = parseCompactNumber(pairMatch.groupValues[1], pairMatch.groupValues[2])
                val parsedMax = parseCompactNumber(pairMatch.groupValues[3], pairMatch.groupValues[4])
                if (parsedMax > 0L) maxHp = parsedMax
            } else {
                HP_HEART_REGEX.find(bossHolo.clean)?.let { sm ->
                    currentHp = parseCompactNumber(sm.groupValues[1], sm.groupValues[2])
                }
            }
            if (currentHp > maxHp) maxHp = currentHp
            currentHp = currentHp.coerceIn(0L, maxHp)
            lastKnownHp = currentHp
        }

        if (activeBoss == null || activeBoss?.type != slayerType) {
            if (bossSpawnTimestampMs == 0L) bossSpawnTimestampMs = now
            hitsPhaseCount = 1
            wasInHitshield = isHitshield
            dpsSamples.clear()
            resetDamageBreakdownAccum()
        } else {
            if (isHitshield && !wasInHitshield) {
                hitsPhaseCount = (hitsPhaseCount + 1).coerceAtMost(3)
            }
            wasInHitshield = isHitshield
        }

        // Rolling 3-second DPS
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

        // 4. Opt-in Damage Breakdown (Beta): scan floating damage holograms near YOUR boss (skip hitshield 0-HP phase)
        if (cfg.slayerDamageBreakdownBeta && !isHitshield) {
            scanDamageNumbersAroundBoss(holograms, bossHolo)
        }

        // 5. Per-Slayer Live Mechanics & 3D World Hitboxes
        var yangGlyphRemSec = 0.0
        var nukekubiCount = 0
        var wolfPupsAlive = 0
        var wolfPossessedLabel = ""
        var spiderEggsAlive = 0
        var blazeAttunement = BlazeAttunement.NONE
        var blazeActiveDemon = ""
        var blazePillarRemSec = 0.0
        var vampStakeReady = false
        var vampSpringRemSec = 0.0
        var vampIchorRemSec = 0.0
        var phase = SlayerPhase.DAMAGE

        when (slayerType) {
            SlayerType.ENDERMAN -> {
                val hasLasers = guardians.any { g -> hypot(g.x - bossHolo.x, g.z - bossHolo.z) <= 14.0 }

                // Yang Glyph beacon detection (placed Blocks.BEACON within 12 blocks of YOUR boss)
                var glyphPos: BlockPos? = null
                if (tier >= 2 && (cfg.slayerYangGlyphAlertEnabled || cfg.slayerEmanGlyphBox)) {
                    val cx = bossHolo.x.toInt()
                    val cy = (bossHolo.y - 2.0).toInt()
                    val cz = bossHolo.z.toInt()
                    outer@ for (dy in -3..3) {
                        for (dx in -12..12) {
                            for (dz in -12..12) {
                                if (dx * dx + dz * dz > 144) continue
                                val pos = BlockPos(cx + dx, cy + dy, cz + dz)
                                if (level.getBlockState(pos).`is`(Blocks.BEACON)) {
                                    glyphPos = pos
                                    break@outer
                                }
                            }
                        }
                    }
                }
                if (glyphPos != null) {
                    val key = "${glyphPos.x},${glyphPos.y},${glyphPos.z}"
                    lastGlyphSeenMs = now
                    if (key != activeGlyphKey) {
                        activeGlyphKey = key
                        activeGlyphStartMs = now
                        if (cfg.slayerYangGlyphSoundEnabled && now - lastGlyphSoundMs >= 6_000L) {
                            lastGlyphSoundMs = now
                            playSubtlePing()
                        }
                    }
                    yangGlyphRemSec = (5.0 - (now - activeGlyphStartMs) / 1000.0).coerceIn(0.1, 5.0)
                    if (cfg.slayer3dBoxesEnabled && cfg.slayerEmanGlyphBox) {
                        highlights += WorldHighlightBox(
                            box = AABB(
                                glyphPos.x.toDouble() - 0.05,
                                glyphPos.y.toDouble() - 0.05,
                                glyphPos.z.toDouble() - 0.05,
                                glyphPos.x.toDouble() + 1.05,
                                glyphPos.y.toDouble() + 1.05,
                                glyphPos.z.toDouble() + 1.05,
                            ),
                            strokeColor = 0xFFFF4444.toInt(),
                            fillColor = 0x44FF4444,
                            label = String.format(Locale.US, "GLYPH %.1fs", yangGlyphRemSec),
                            labelColor = 0xFFFFD866.toInt(),
                            strokeWidth = 3.5f,
                        )
                    }
                } else if (activeGlyphKey.isNotBlank() && now - lastGlyphSeenMs > 900L) {
                    activeGlyphKey = ""
                    activeGlyphStartMs = 0L
                } else if (activeGlyphKey.isNotBlank()) {
                    yangGlyphRemSec = (5.0 - (now - activeGlyphStartMs) / 1000.0).coerceIn(0.0, 5.0)
                }

                // Nukekubi Fixation heads counter (T3/T4 below 33% HP — small invisible armor stands wearing player skull around player!)
                if (tier >= 3 && currentHp <= (maxHp * 0.36).toLong() && cfg.slayerEmanNukekubiCounter) {
                    for (e in level.entitiesForRendering()) {
                        if (e is ArmorStand && e.isInvisible && e.customName == null) {
                            val dSq = e.distanceToSqr(player)
                            if (dSq in 2.25..225.0) {
                                val headItem = e.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)
                                if (!headItem.isEmpty && headItem.item == net.minecraft.world.item.Items.PLAYER_HEAD) {
                                    nukekubiCount++
                                }
                            }
                        }
                    }
                }

                phase = when {
                    isHitshield -> SlayerPhase.HITSHIELD
                    hasLasers && yangGlyphRemSec > 0.0 -> SlayerPhase.LASERS_GLYPH
                    hasLasers -> SlayerPhase.LASERS
                    yangGlyphRemSec > 0.0 -> SlayerPhase.GLYPH
                    else -> SlayerPhase.DAMAGE
                }
            }

            SlayerType.WOLF -> {
                if (tier <= 4) {
                    // T1–T4: Count Alpha Pups within 18 blocks of boss (at <=50% HP)
                    val pupHolograms = holograms.filter { h ->
                        (h.clean.contains("Pup", true) || h.clean.contains("Warrior Wolf", true) ||
                            h.clean.contains("Ranger Wolf", true) || h.clean.contains("Howling Wolf", true) ||
                            h.clean.contains("Explosive Wolf", true)) &&
                            hypot(h.x - bossHolo.x, h.z - bossHolo.z) <= 22.0
                    }
                    wolfPupsAlive = pupHolograms.map { it.entityId }.distinct().size.coerceAtMost(tier)
                    if (cfg.slayerWolfExplosiveAlert && pupHolograms.any { it.clean.contains("Explosive", true) }) {
                        explosiveWolfAlertUntilMs = now + 2_000L
                    }
                    phase = if (wolfPupsAlive > 0) SlayerPhase.ALPHA_PUPS else SlayerPhase.DAMAGE
                } else {
                    // T5 Packmaster Soul (60M HP): Alpha Council + Possessed Alpha Chief Detection!
                    val bossEntityNearby = wolves.firstOrNull { w ->
                        hypot(w.x - bossHolo.x, w.z - bossHolo.z) <= 1.6 && abs(w.y - bossHolo.y) <= 3.0
                    }
                    val councilWolves = wolves.filter { w ->
                        w.id != bossEntityNearby?.id &&
                            hypot(w.x - player.x, w.z - player.z) <= 24.0
                    }

                    // Signal A: Explicit "Possessed" hologram OR invisible Packmaster overlapping a wolf
                    for (w in councilWolves) {
                        val taggedPossessed = holograms.any { h ->
                            h.clean.contains("Possessed", ignoreCase = true) &&
                                hypot(h.x - w.x, h.z - w.z) <= 1.8 && abs(h.y - w.y) <= 3.0
                        }
                        val invisibleBossOnTop = bossEntityNearby != null && bossEntityNearby.isInvisible &&
                            hypot(bossEntityNearby.x - w.x, bossEntityNearby.z - w.z) <= 1.5
                        if (taggedPossessed || invisibleBossOnTop) {
                            detectedPossessedWolfId = w.id
                            detectedPossessedLabel = resolveWolfRole(w, holograms)
                            detectedPossessedUntilMs = now + 4_500L
                        }
                    }

                    // Signal B: Behavior Fingerprint (works even after 66% Dematerialization when boss is hidden!)
                    for (w in councilWolves) {
                        val prev = wolfSamples[w.id]
                        if (prev != null && tickCounter > prev.tick) {
                            val dt = (tickCounter - prev.tick).coerceAtLeast(1)
                            val moveDist = hypot(w.x - prev.x, w.z - prev.z)
                            val dy = w.y - prev.y
                            val speedPerTick = moveDist / dt

                            // 1. Explosive Wolf Possessed: teleports >2.5 blocks in a single scan!
                            if (moveDist > 2.5 && dt <= 3) {
                                detectedPossessedWolfId = w.id
                                detectedPossessedLabel = "Explosive (TP)"
                                detectedPossessedUntilMs = now + 5_000L
                                if (cfg.slayerWolfExplosiveAlert) explosiveWolfAlertUntilMs = now + 2_000L
                            }
                            // 2. Howling Wolf Possessed: spawns Evoker Fangs pits around itself!
                            else if (fangs.any { f -> hypot(f.x - w.x, f.z - w.z) <= 5.5 }) {
                                detectedPossessedWolfId = w.id
                                detectedPossessedLabel = "Howling (Fangs)"
                                detectedPossessedUntilMs = now + 5_000L
                            }
                            // 3. Warrior Wolf Possessed: +50% speed or triple-leaps toward player!
                            else if (speedPerTick > 0.44 || (dy > 0.30 && moveDist > 1.2)) {
                                detectedPossessedWolfId = w.id
                                detectedPossessedLabel = "Warrior (Leap)"
                                detectedPossessedUntilMs = now + 4_000L
                            }
                        }
                        wolfSamples[w.id] = WolfTrackSample(w.x, w.y, w.z, tickCounter)
                    }
                    // Clean dead wolves from sample map
                    if (wolfSamples.size > 64) {
                        val liveWolfIds = wolves.mapTo(HashSet()) { it.id }
                        wolfSamples.keys.retainAll(liveWolfIds)
                    }

                    if (now < detectedPossessedUntilMs && detectedPossessedWolfId != -1) {
                        val possessedWolf = wolves.firstOrNull { it.id == detectedPossessedWolfId }
                        if (possessedWolf != null) {
                            wolfPossessedLabel = detectedPossessedLabel.ifBlank { "Possessed Chief" }
                            if (cfg.slayer3dBoxesEnabled && cfg.slayerWolfPossessedBox) {
                                highlights += WorldHighlightBox(
                                    box = possessedWolf.boundingBox.inflate(0.18),
                                    strokeColor = 0xFFD94DFF.toInt(),
                                    fillColor = 0x44C84DFF,
                                    label = "POSSESSED!",
                                    labelColor = 0xFFF5B8FF.toInt(),
                                    strokeWidth = 3.5f,
                                )
                            }
                        } else {
                            detectedPossessedWolfId = -1
                        }
                    }

                    phase = when {
                        currentHp <= (maxHp * 0.335).toLong() -> SlayerPhase.POLTERAGE
                        wolfPossessedLabel.isNotBlank() || (bossEntityNearby?.isInvisible == true) -> SlayerPhase.POSSESSING
                        else -> SlayerPhase.DAMAGE
                    }
                }
            }

            SlayerType.SPIDER -> {
                // Web of Lies Egg Sacs (T3–T5): detect Egg Sac holograms or floating heads within 6 blocks above boss
                val eggHolos = holograms.filter { h ->
                    (h.clean.contains("Egg Sac", true) || h.clean.contains("Spider Egg", true)) &&
                        hypot(h.x - bossHolo.x, h.z - bossHolo.z) <= 8.0
                }
                spiderEggsAlive = eggHolos.map { it.entityId }.distinct().size
                if (cfg.slayer3dBoxesEnabled && cfg.slayerSpiderEggBox) {
                    for (egg in eggHolos) {
                        highlights += WorldHighlightBox(
                            box = AABB(egg.x - 0.45, egg.y - 0.85, egg.z - 0.45, egg.x + 0.45, egg.y + 0.15, egg.z + 0.45),
                            strokeColor = 0xFFC8FF55.toInt(),
                            fillColor = 0x40A8FF33,
                            label = "EGG SAC",
                            labelColor = 0xFFE8FFB0.toInt(),
                            strokeWidth = 3.0f,
                        )
                    }
                }
                // Bat Barrage alert (T4/T5)
                if (tier >= 4 && cfg.slayerSpiderBatAlert) {
                    val nearbyBats = bats.count { b -> hypot(b.x - bossHolo.x, b.z - bossHolo.z) <= 14.0 }
                    if (nearbyBats >= 3) {
                        batBarrageAlertUntilMs = now + 2_200L
                    }
                }

                phase = when {
                    isConjoinedBrood -> SlayerPhase.CONJOINED
                    spiderEggsAlive > 0 -> SlayerPhase.WEB_OF_LIES
                    else -> SlayerPhase.DAMAGE
                }
            }

            SlayerType.BLAZE -> {
                // Parse Attunement shield (ASHEN / SPIRIT / AURIC / CRYSTAL) from boss OR active Demon (Quazii / Typhoeus)
                blazeAttunement = parseBlazeAttunement(bossHolo.clean)

                var quaziiHolo: HologramLine? = null
                var typhoeusHolo: HologramLine? = null
                for (h in holograms) {
                    if (hypot(h.x - bossHolo.x, h.z - bossHolo.z) > 26.0) continue
                    if (h.clean.contains("Quazii", ignoreCase = true)) quaziiHolo = h
                    else if (h.clean.contains("Typhoeus", ignoreCase = true)) typhoeusHolo = h
                    // Fire Pillar hologram detection (e.g. "7s 8 hits" or "Fire Pillar")
                    if (h.clean.contains("hits", ignoreCase = true) && h.clean.contains("s", ignoreCase = true) &&
                        !h.clean.contains("Voidgloom", true)
                    ) {
                        val key = "${h.x.toInt()},${h.z.toInt()}"
                        lastPillarSeenMs = now
                        if (key != activePillarKey) {
                            activePillarKey = key
                            activePillarStartMs = now
                        }
                        if (cfg.slayer3dBoxesEnabled && cfg.slayerBlazePillarAlert) {
                            highlights += WorldHighlightBox(
                                box = AABB(h.x - 0.6, h.y - 4.0, h.z - 0.6, h.x + 0.6, h.y + 0.2, h.z + 0.6),
                                strokeColor = 0xFFFF5522.toInt(),
                                fillColor = 0x44FF5522,
                                label = "FIRE PILLAR!",
                                labelColor = 0xFFFFD866.toInt(),
                                strokeWidth = 3.5f,
                            )
                        }
                    }
                }

                if (activePillarKey.isNotBlank()) {
                    if (now - lastPillarSeenMs > 1_000L) {
                        activePillarKey = ""
                        activePillarStartMs = 0L
                    } else {
                        blazePillarRemSec = (7.0 - (now - activePillarStartMs) / 1000.0).coerceIn(0.1, 7.0)
                    }
                }

                // Check Demon Split (Quazii vs Typhoeus)
                if (quaziiHolo != null || typhoeusHolo != null) {
                    val qAtt = quaziiHolo?.let { parseBlazeAttunement(it.clean) } ?: BlazeAttunement.NONE
                    val tAtt = typhoeusHolo?.let { parseBlazeAttunement(it.clean) } ?: BlazeAttunement.NONE
                    if (qAtt != BlazeAttunement.NONE) {
                        blazeActiveDemon = "Quazii"
                        blazeAttunement = qAtt
                    } else if (tAtt != BlazeAttunement.NONE) {
                        blazeActiveDemon = "Typhoeus"
                        blazeAttunement = tAtt
                    } else if (quaziiHolo != null) {
                        blazeActiveDemon = "Quazii"
                    } else {
                        blazeActiveDemon = "Typhoeus"
                    }
                }

                phase = when {
                    blazePillarRemSec > 0.0 -> SlayerPhase.FIRE_PILLAR
                    blazeActiveDemon.isNotBlank() -> SlayerPhase.DEMON_SPLIT
                    else -> SlayerPhase.DAMAGE
                }
            }

            SlayerType.VAMPIRE -> {
                // Infer effective tier from maxHp too so T1-T4 never accidentally use T5's 600❤ stake threshold!
                val effectiveTier = when {
                    maxHp <= 700L -> 1
                    maxHp <= 1_200L -> 2
                    maxHp <= 1_950L -> 3
                    maxHp <= 2_550L -> 4
                    else -> tier
                }
                val stakeHp = minOf(SlayerType.VAMPIRE.vampireStakeHp(effectiveTier), (maxHp * 0.21).toLong().coerceAtLeast(1L))

                // Scan for Mania / Killer Spring / Blood Ichor holograms near boss
                // (strictly skip the boss's own hologram & anything stacked directly on the boss!)
                var inMania = bossHolo.clean.contains("MANIA", ignoreCase = true)
                for (h in holograms) {
                    val distToBoss = hypot(h.x - bossHolo.x, h.z - bossHolo.z)
                    if (distToBoss > 22.0) continue
                    val lower = h.clean.lowercase()
                    if ("mania" in lower) inMania = true
                    // Skip boss's own overhead text / countdowns stacked directly on top of the boss
                    if (h.entityId == bossHolo.entityId || distToBoss <= 1.7) continue
                    if (SlayerType.detectFromBossText(h.clean) != null) continue

                    if ("killer spring" in lower || ("spring" in lower && "click" in lower)) {
                        val key = "${h.x.toInt()},${h.z.toInt()}"
                        lastSpringSeenMs = now
                        if (key != activeSpringKey) {
                            activeSpringKey = key
                            activeSpringStartMs = now
                        }
                        if (cfg.slayer3dBoxesEnabled && cfg.slayerVampIchorBox) {
                            highlights += WorldHighlightBox(
                                box = AABB(h.x - 0.5, h.y - 1.5, h.z - 0.5, h.x + 0.5, h.y + 0.3, h.z + 0.5),
                                strokeColor = 0xFFFFAA33.toInt(),
                                fillColor = 0x44FFAA33,
                                label = "SPRING (L/R)",
                                labelColor = 0xFFFFE8A8.toInt(),
                                strokeWidth = 3.0f,
                            )
                        }
                    }
                    if ("blood ichor" in lower || ("ichor" in lower && !lower.contains("boss"))) {
                        val key = "${h.x.toInt()},${h.z.toInt()}"
                        lastIchorSeenMs = now
                        if (key != activeIchorKey) {
                            activeIchorKey = key
                            activeIchorStartMs = now
                        }
                        if (cfg.slayer3dBoxesEnabled && cfg.slayerVampIchorBox) {
                            highlights += WorldHighlightBox(
                                box = AABB(h.x - 0.55, h.y - 1.5, h.z - 0.55, h.x + 0.55, h.y + 0.4, h.z + 0.55),
                                strokeColor = 0xFFFF3366.toInt(),
                                fillColor = 0x44FF3366,
                                label = "BLOOD ICHOR",
                                labelColor = 0xFFFFC0D0.toInt(),
                                strokeWidth = 3.0f,
                            )
                        }
                    }
                }

                // Only trigger STAKE NOW! when actually at/below 20% HP and NOT invincible in Mania!
                vampStakeReady = !inMania && currentHp in 1L..stakeHp
                if (vampStakeReady && cfg.slayer3dBoxesEnabled && cfg.slayerVampStakeAlert) {
                    highlights += WorldHighlightBox(
                        box = AABB(bossHolo.x - 0.55, bossHolo.y - 2.1, bossHolo.z - 0.55, bossHolo.x + 0.55, bossHolo.y - 0.05, bossHolo.z + 0.55),
                        strokeColor = 0xFFFF3355.toInt(),
                        fillColor = 0x44FF3355,
                        label = "STAKE NOW!",
                        labelColor = 0xFFFFE066.toInt(),
                        strokeWidth = 3.5f,
                    )
                }

                if (activeSpringKey.isNotBlank()) {
                    if (now - lastSpringSeenMs > 1_200L) {
                        activeSpringKey = ""
                        activeSpringStartMs = 0L
                    } else {
                        vampSpringRemSec = (15.0 - (now - activeSpringStartMs) / 1000.0).coerceIn(0.1, 15.0)
                    }
                }
                if (activeIchorKey.isNotBlank()) {
                    if (now - lastIchorSeenMs > 1_200L) {
                        activeIchorKey = ""
                        activeIchorStartMs = 0L
                    } else {
                        vampIchorRemSec = (25.0 - (now - activeIchorStartMs) / 1000.0).coerceIn(0.1, 25.0)
                    }
                }

                isVampireKillerSpringActive = tier >= 3 && (vampSpringRemSec > 0.0 || currentHp <= (maxHp * 0.45).toLong())

                phase = when {
                    vampStakeReady -> SlayerPhase.STAKE_NOW
                    vampSpringRemSec > 0.0 -> SlayerPhase.KILLER_SPRING
                    inMania -> SlayerPhase.MANIA
                    else -> SlayerPhase.DAMAGE
                }
            }

            SlayerType.ZOMBIE -> {
                val hasTnt = tier == 5 && (
                    tnts.any { t -> hypot(t.x - bossHolo.x, t.z - bossHolo.z) <= 14.0 } ||
                        bossHolo.clean.contains("Thermonuclear", ignoreCase = true)
                    )
                if (hasTnt && cfg.slayerZombieTntAlert) {
                    zombieTntAlertUntilMs = now + 2_200L
                }
                phase = if (hasTnt) SlayerPhase.THERMONUCLEAR else SlayerPhase.DAMAGE
            }
        }

        val impelRem = if (now < activeImpelUntilMs) (activeImpelUntilMs - now) / 1000.0 else 0.0
        val impelOrder = if (impelRem > 0.0) activeImpelOrder else ""

        lastBossActivityMs = now
        activeBoss = ActiveSlayerBossState(
            type = slayerType,
            tier = tier,
            bossTitle = bossTitle,
            phase = phase,
            currentHp = currentHp,
            maxHp = maxHp,
            hitsRemaining = hitsRemaining,
            maxHits = maxHits,
            hitsPhaseNumber = hitsPhaseCount,
            timerText = timerText,
            dps = dps,
            hasShuriken = hasShuriken,
            isCocooned = currentBossCocooned,
            isConjoinedBrood = isConjoinedBrood,
            ownerName = myName,
            spawnedAtMs = bossSpawnTimestampMs,
            lastSeenMs = now,
            yangGlyphRemainingSec = yangGlyphRemSec,
            nukekubiHeadCount = nukekubiCount,
            wolfPupsAlive = wolfPupsAlive,
            wolfPossessedLabel = wolfPossessedLabel,
            spiderEggsAlive = spiderEggsAlive,
            blazeAttunement = blazeAttunement,
            blazeActiveDemon = blazeActiveDemon,
            blazePillarRemainingSec = blazePillarRemSec,
            vampireStakeReady = vampStakeReady,
            vampireImpelOrder = impelOrder,
            vampireImpelRemainingSec = impelRem,
            vampireSpringRemainingSec = vampSpringRemSec,
            vampireIchorRemainingSec = vampIchorRemSec,
        )

        worldHighlights = highlights
        updateCenterBanner(now)
    }

    private fun updateCenterBanner(now: Long) {
        val cfg = SkydreamsConfig.data
        val boss = activeBoss

        if (testBannerUntilMs > now) {
            val rem = (testBannerUntilMs - now) / 1000.0
            activeBanner = CenterAlertBanner(
                text = String.format(Locale.US, "⚠ YANG GLYPH — STAND ON BEACON! (%.1fs)", rem),
                borderColor = 0xFFFF5F5F.toInt(),
                textColor = 0xFFFFA0A0.toInt(),
                remainingSec = rem,
            )
            return
        }

        // Highest-priority deadly mechanic banners first!
        if (boss != null) {
            if (boss.type == SlayerType.ENDERMAN && cfg.slayerYangGlyphAlertEnabled && boss.yangGlyphRemainingSec > 0.05) {
                activeBanner = CenterAlertBanner(
                    text = String.format(Locale.US, "⚠ YANG GLYPH — STAND ON BEACON! (%.1fs)", boss.yangGlyphRemainingSec),
                    borderColor = 0xFFFF5F5F.toInt(),
                    textColor = 0xFFFFA0A0.toInt(),
                    remainingSec = boss.yangGlyphRemainingSec,
                )
                return
            }
            if (boss.type == SlayerType.BLAZE && cfg.slayerBlazePillarAlert && boss.blazePillarRemainingSec > 0.05) {
                activeBanner = CenterAlertBanner(
                    text = String.format(Locale.US, "⚠ FIRE PILLAR — HIT 8× TO BREAK! (%.1fs)", boss.blazePillarRemainingSec),
                    borderColor = 0xFFFF6633.toInt(),
                    textColor = 0xFFFFCC99.toInt(),
                    remainingSec = boss.blazePillarRemainingSec,
                )
                return
            }
            if (boss.type == SlayerType.VAMPIRE && cfg.slayerVampImpelAlert && boss.vampireImpelRemainingSec > 0.05 && boss.vampireImpelOrder.isNotBlank()) {
                activeBanner = CenterAlertBanner(
                    text = String.format(Locale.US, "⚡ IMPEL: %s! (%.1fs)", boss.vampireImpelOrder, boss.vampireImpelRemainingSec),
                    borderColor = 0xFFFF55EE.toInt(),
                    textColor = 0xFFFFCCFF.toInt(),
                    bgColor = 0xEE26102E.toInt(),
                    remainingSec = boss.vampireImpelRemainingSec,
                )
                return
            }
            if (boss.type == SlayerType.VAMPIRE && cfg.slayerVampStakeAlert && boss.vampireStakeReady) {
                activeBanner = CenterAlertBanner(
                    text = "⚡ STEAK STAKE READY — EXECUTE BOSS!",
                    borderColor = 0xFFFF3355.toInt(),
                    textColor = 0xFFFFD866.toInt(),
                    bgColor = 0xEE301018.toInt(),
                )
                return
            }
            if (boss.type == SlayerType.VAMPIRE && boss.vampireSpringRemainingSec > 0.05) {
                activeBanner = CenterAlertBanner(
                    text = String.format(Locale.US, "⚠ KILLER SPRING — ALTERNATE L/R CLICK! (%.1fs)", boss.vampireSpringRemainingSec),
                    borderColor = 0xFFFFAA33.toInt(),
                    textColor = 0xFFFFE0A0.toInt(),
                    remainingSec = boss.vampireSpringRemainingSec,
                )
                return
            }
            if (boss.type == SlayerType.WOLF && cfg.slayerWolfExplosiveAlert && now < explosiveWolfAlertUntilMs) {
                activeBanner = CenterAlertBanner(
                    text = "⚠ EXPLOSIVE WOLF — WATCH BLAST RADIUS!",
                    borderColor = 0xFFFF8833.toInt(),
                    textColor = 0xFFFFD8A8.toInt(),
                )
                return
            }
            if (boss.type == SlayerType.SPIDER && cfg.slayerSpiderBatAlert && now < batBarrageAlertUntilMs) {
                activeBanner = CenterAlertBanner(
                    text = "⚠ BAT BARRAGE — MELEE CLEAR!",
                    borderColor = 0xFFC8FF55.toInt(),
                    textColor = 0xFFE8FFB0.toInt(),
                    bgColor = 0xEE182614.toInt(),
                )
                return
            }
            if (boss.type == SlayerType.ZOMBIE && cfg.slayerZombieTntAlert && now < zombieTntAlertUntilMs) {
                activeBanner = CenterAlertBanner(
                    text = "⚠ ATONED HORROR TNT / THERMONUCLEAR!",
                    borderColor = 0xFFFF6644.toInt(),
                    textColor = 0xFFFFC4B0.toInt(),
                )
                return
            }
        }

        if (cfg.slayerMinibossAlertEnabled && now < minibossToastUntilMs && minibossToastText.isNotBlank()) {
            activeBanner = CenterAlertBanner(
                text = minibossToastText,
                borderColor = 0xFFFFD155.toInt(),
                textColor = 0xFFFFE89A.toInt(),
                bgColor = 0xEE1E1A0E.toInt(),
            )
            return
        }

        activeBanner = null
    }

    private fun scanDamageNumbersAroundBoss(holograms: List<HologramLine>, bossHolo: HologramLine) {
        if (seenDamageEntityIds.size > 400) seenDamageEntityIds.clear()
        for (h in holograms) {
            if (h.entityId == bossHolo.entityId) continue
            if (h.entityId in seenDamageEntityIds) continue
            val hDist = hypot(h.x - bossHolo.x, h.z - bossHolo.z)
            val vDiff = abs(h.y - bossHolo.y)
            if (hDist > 3.0 || vDiff > 3.2) continue

            val m = DAMAGE_NUM_REGEX.find(h.clean) ?: continue
            val rawNumStr = m.groupValues[1]
            val dmg = parseCompactDamageString(rawNumStr)
            if (dmg <= 0L) continue

            seenDamageEntityIds.add(h.entityId)
            val isCrit = h.clean.contains('✧') || h.clean.contains('✯') || h.clean.contains('✦') || h.clean.contains('★') || h.clean.contains('⭐')
            val isFlameGlyph = h.clean.contains("🔥") || h.clean.contains('♨')
            val digitCols = if (h.digitColorRgbs.isNotEmpty()) h.digitColorRgbs else h.colorRgbs
            val isMultiColorCrit = digitCols.size >= 2 && (0xFFFFFF in digitCols || 0xFFFF55 in digitCols)

            val allDigitsGreen = digitCols.isNotEmpty() && digitCols.all { isPoisonGreenRgb(it) }
            val allDigitsOrange = digitCols.isNotEmpty() && digitCols.all { isFireOrangeRgb(it) }

            val hasPoisonColor = h.raw.contains("§2") || (!isCrit && !isMultiColorCrit && (h.raw.contains("§a") || allDigitsGreen))
            val hasFireColor = isFlameGlyph || (!isCrit && !isMultiColorCrit && (h.raw.contains("§6") || allDigitsOrange))

            when {
                hasPoisonColor -> accumPoisonDmg += dmg
                hasFireColor -> accumFireDmg += dmg
                else -> accumRawDmg += dmg
            }
        }
    }

    private fun finalizeDamageBreakdown(boss: ActiveSlayerBossState) {
        if (!SkydreamsConfig.data.slayerDamageBreakdownBeta) return
        val total = accumRawDmg + accumFireDmg + accumPoisonDmg
        if (total <= 0L) return
        val now = System.currentTimeMillis()
        val duration = if (boss.spawnedAtMs > 0L) (now - boss.spawnedAtMs).coerceAtLeast(0L) else 0L

        // Normalize total against boss maxHp if cleave/overkill inflated the raw sum, preserving exact Raw/Fire/Poison ratios
        var finalRaw = accumRawDmg
        var finalFire = accumFireDmg
        var finalPoison = accumPoisonDmg
        if (boss.maxHp > 0L && total > (boss.maxHp * 1.12).toLong()) {
            val scale = boss.maxHp.toDouble() / total.toDouble()
            finalRaw = (accumRawDmg * scale).toLong()
            finalFire = (accumFireDmg * scale).toLong()
            finalPoison = (boss.maxHp - finalRaw - finalFire).coerceAtLeast(0L)
        }

        SlayerProfile.recordDamageBreakdown(
            LastDamageBreakdown(
                slayerId = boss.type.id,
                bossTitle = boss.bossTitle,
                rawDamage = finalRaw,
                fireDamage = finalFire,
                poisonDamage = finalPoison,
                killDurationMs = duration,
                recordedAtMs = now,
            ),
        )
        postKillBreakdownUntilMs = now + 3_800L
    }

    private fun handleChatMessage(clean: String) {
        var changed = false

        // 1. Check Impel chat order during Vampire Slayer
        if (activeBoss?.type == SlayerType.VAMPIRE && SkydreamsConfig.data.slayerVampImpelAlert) {
            checkImpelText(clean)
        }

        // 2. Slayer XP remaining line for ALL 6 slayers!
        CHAT_XP_NEXT_REGEX.find(clean)?.let { m ->
            val type = SlayerType.fromId(m.groupValues[1]) ?: return@let
            val lvl = m.groupValues[2].toIntOrNull()?.coerceIn(0, type.maxLevel) ?: return@let
            val nextXp = m.groupValues[3].replace(",", "").toLongOrNull() ?: return@let
            val entry = SlayerProfile.entryFor(type)

            // Auto-detect Aatrox +25% Slayer XP on overworld slayers
            if (type != SlayerType.VAMPIRE && entry.level == lvl && entry.xpToNextLevel > nextXp) {
                val gained = entry.xpToNextLevel - nextXp
                if (gained == 1_875L || gained == 625L || gained == 125L || gained == 31L) {
                    if (!SkydreamsConfig.data.slayerAatroxBonus) {
                        SkydreamsConfig.data.slayerAatroxBonus = true
                        SkydreamsConfig.save()
                    }
                } else if (gained == 1_500L || gained == 500L || gained == 100L || gained == 25L || gained == 5L) {
                    if (SkydreamsConfig.data.slayerAatroxBonus) {
                        SkydreamsConfig.data.slayerAatroxBonus = false
                        SkydreamsConfig.save()
                    }
                }
            }

            entry.level = lvl
            entry.xpToNextLevel = nextXp
            if (lvl < type.maxLevel) {
                entry.totalXp = (type.levelThresholds[lvl + 1] - nextXp).coerceAtLeast(0L)
            }
            SlayerProfile.setLastActiveSlayer(type)
            lastBossActivityMs = System.currentTimeMillis()
            changed = true
        }

        CHAT_XP_MAX_REGEX.find(clean)?.let { m ->
            val type = SlayerType.fromId(m.groupValues[1]) ?: return@let
            val lvl = m.groupValues[2].toIntOrNull()?.coerceIn(0, type.maxLevel) ?: type.maxLevel
            val entry = SlayerProfile.entryFor(type)
            entry.level = lvl
            entry.xpToNextLevel = 0L
            SlayerProfile.setLastActiveSlayer(type)
            lastBossActivityMs = System.currentTimeMillis()
            changed = true
        }

        if (changed) {
            SlayerProfile.save()
            if (pendingKillChat != null) {
                flushPendingKillChat(usingUpdatedXp = true)
            }
        }

        // 3. Auto-detect Slayer RNG Drops in chat!
        RNG_DROP_REGEX.find(clean)?.let { m ->
            val itemName = m.groupValues[1].trim()
            val mf = m.groupValues[2].replace(",", "").toIntOrNull() ?: 0
            val matchedType = matchRngDropToSlayer(itemName)
            if (matchedType != null) {
                SlayerProfile.recordRngDrop(matchedType, itemName, mf)
            }
        }

        // 4. Boss slain / quest complete -> record kill time, save Cocoon position, print clean 1-line summary!
        if (clean.contains("NICE! SLAYER BOSS SLAIN!", ignoreCase = true) ||
            clean.contains("SLAYER QUEST COMPLETE!", ignoreCase = true)
        ) {
            val boss = activeBoss
            val type = boss?.type ?: activeQuestType
            if (type != null && (boss != null || bossSpawnTimestampMs > 0L)) {
                val entry = SlayerProfile.entryFor(type)
                val tier = boss?.tier ?: entry.selectedTier.coerceIn(1, type.maxTier)
                val elapsedMs = if (bossSpawnTimestampMs > 0L) System.currentTimeMillis() - bossSpawnTimestampMs else 0L
                SlayerProfile.recordBossKill(type, elapsedMs)
                lastBossActivityMs = System.currentTimeMillis()

                if (boss != null) {
                    finalizeDamageBreakdown(boss)
                    // Remember slain boss position for 18s in case Primordial Belt Cocoons it!
                    recentlySlainType = boss.type
                    recentlySlainTier = boss.tier
                    recentlySlainPos = lastBossPos
                    recentlySlainAtMs = System.currentTimeMillis()
                }

                if (SkydreamsConfig.data.slayerKillTimeChatEnabled && elapsedMs in 1_000L..600_000L) {
                    val title = boss?.bossTitle ?: "${type.primaryBossName} ${SlayerType.tierRoman(tier)}"
                    // Defer 1 line so Hypixel's "Next LVL in X XP!" updates entry.xpToNextLevel first (eliminates off-by-1!)
                    pendingKillChat = PendingKillChatSummary(
                        type = type,
                        tier = tier,
                        title = title,
                        elapsedMs = elapsedMs,
                        queuedAtMs = System.currentTimeMillis(),
                    )
                }
                clearBossState()
            }
        } else if (clean.contains("SLAYER QUEST FAILED!", ignoreCase = true)) {
            recentlySlainAtMs = 0L
            clearBossState()
        } else if (clean.contains("SLAYER QUEST STARTED!", ignoreCase = true)) {
            bossSpawnTimestampMs = 0L
            recentlySlainAtMs = 0L
            clearBossState()
        }
    }

    private fun scanSlayerMenu(screen: AbstractContainerScreen<*>) {
        // Never scan Maddox's Leveling Rewards / Recipes / Drops screens — those list "Slayer LVL 1..9" reward preview slots!
        val titleLower = stripFormatting(screen.title.string).trim().lowercase()
        if ("reward" in titleLower || "leveling" in titleLower || "recipe" in titleLower || "drop" in titleLower) {
            return
        }

        val menu = screen.menu
        val containerSlotCount = (menu.slots.size - 36).coerceAtLeast(0)
        if (containerSlotCount == 0) return

        val rewardSlotNameRegex = Regex("Slayer\\s+LVL\\s+\\d+", RegexOption.IGNORE_CASE)
        var changed = false
        for (i in 0 until containerSlotCount) {
            val stack = menu.slots[i].item
            if (stack.isEmpty) continue
            val name = stripFormatting(stack.hoverName.string).trim()
            // Skip individual reward milestone icons (e.g. "Enderman Slayer LVL 9" preview slot!)
            if (rewardSlotNameRegex.containsMatchIn(name)) continue

            val lore = getLoreLines(stack)
            val joined = (listOf(name) + lore).joinToString("\n")
            val hasOwnProgressMarkers = MENU_TOTAL_XP_REGEX.containsMatchIn(joined) ||
                MENU_NEXT_XP_REGEX.containsMatchIn(joined) ||
                joined.contains("Your Slayer Level", ignoreCase = true) ||
                joined.contains("Current Level", ignoreCase = true)
            if (!hasOwnProgressMarkers) continue

            val type = SlayerType.detectFromSlayerName(joined) ?: SlayerType.detectFromBossText(joined) ?: continue
            val entry = SlayerProfile.entryFor(type)

            var parsedTotalXp = -1L
            MENU_TOTAL_XP_REGEX.find(joined)?.let { m ->
                val total = m.groupValues[1].replace(",", "").toLongOrNull() ?: return@let
                parsedTotalXp = total
                if (total != entry.totalXp) {
                    entry.totalXp = total
                    changed = true
                }
            }

            if (parsedTotalXp >= 0L) {
                // Derive true level strictly from XP thresholds so a preview slot can NEVER fake LVL 9!
                var xpLvl = 0
                for (l in 1..type.maxLevel) {
                    if (parsedTotalXp >= type.levelThresholds[l]) xpLvl = l
                }
                if (xpLvl != entry.level) {
                    entry.level = xpLvl
                    changed = true
                }
                if (xpLvl < type.maxLevel) {
                    val computedNext = (type.levelThresholds[xpLvl + 1] - parsedTotalXp).coerceAtLeast(0L)
                    if (computedNext != entry.xpToNextLevel) {
                        entry.xpToNextLevel = computedNext
                        changed = true
                    }
                } else if (entry.xpToNextLevel != 0L) {
                    entry.xpToNextLevel = 0L
                    changed = true
                }
            } else {
                Regex("${type.shortName}\\s+Slayer\\s+LVL\\s+(\\d+)", RegexOption.IGNORE_CASE).find(joined)?.let { m ->
                    val lvl = m.groupValues[1].toIntOrNull()?.coerceIn(0, type.maxLevel) ?: return@let
                    if (lvl != entry.level) {
                        entry.level = lvl
                        changed = true
                    }
                }
            }

            MENU_NEXT_XP_REGEX.find(joined)?.let { m ->
                val next = m.groupValues[1].replace(",", "").toLongOrNull() ?: return@let
                if (next != entry.xpToNextLevel) {
                    entry.xpToNextLevel = next
                    changed = true
                }
            }
            if (lore.any { it.contains("MAXED", true) } && entry.level >= type.maxLevel) {
                entry.xpToNextLevel = 0L
                changed = true
            }
        }
        if (changed) {
            SlayerProfile.save()
            if (pendingKillChat != null) {
                flushPendingKillChat(usingUpdatedXp = true)
            }
        }
    }

    private fun matchRngDropToSlayer(itemName: String): SlayerType? {
        val lower = itemName.lowercase()
        // Prioritize active/last slayer when drop is shared (like Paragon Shard)
        val preferred = displaySlayerType()
        if (preferred.rareDrops.any { lower.contains(it.lowercase()) }) return preferred
        for (type in SlayerType.entries) {
            if (type.rareDrops.any { lower.contains(it.lowercase()) }) return type
        }
        return null
    }

    private fun checkImpelText(clean: String) {
        IMPEL_ORDER_REGEX.find(clean)?.let { m ->
            activeImpelOrder = m.groupValues[1].uppercase().replace(Regex("\\s+"), " ")
            val durationMs = if ((activeBoss?.tier ?: 4) >= 4) 2_100L else 2_600L
            activeImpelUntilMs = System.currentTimeMillis() + durationMs
        }
    }

    private fun resolveWolfRole(wolf: Wolf, holograms: List<HologramLine>): String {
        val near = holograms.firstOrNull { h ->
            hypot(h.x - wolf.x, h.z - wolf.z) <= 2.2 && abs(h.y - wolf.y) <= 3.0 &&
                (h.clean.contains("Warrior", true) || h.clean.contains("Ranger", true) ||
                    h.clean.contains("Howling", true) || h.clean.contains("Explosive", true))
        }
        val text = near?.clean.orEmpty()
        return when {
            text.contains("Warrior", true) -> "Warrior Wolf"
            text.contains("Ranger", true) -> "Ranger Wolf"
            text.contains("Howling", true) -> "Howling Wolf"
            text.contains("Explosive", true) -> "Explosive Wolf"
            else -> "Possessed Chief"
        }
    }

    private fun parseBlazeAttunement(text: String): BlazeAttunement {
        val u = text.uppercase()
        return when {
            "ASHEN" in u -> BlazeAttunement.ASHEN
            "SPIRIT" in u -> BlazeAttunement.SPIRIT
            "AURIC" in u -> BlazeAttunement.AURIC
            "CRYSTAL" in u -> BlazeAttunement.CRYSTAL
            else -> BlazeAttunement.NONE
        }
    }

    private fun isOwnedByOther(holo: HologramLine, otherOwnerLines: List<HologramLine>): Boolean {
        return otherOwnerLines.any { other ->
            hypot(holo.x - other.x, holo.z - other.z) <= 2.2 && abs(holo.y - other.y) <= 4.5
        }
    }

    private fun flushPendingKillChat(usingUpdatedXp: Boolean) {
        val pending = pendingKillChat ?: return
        pendingKillChat = null
        val type = pending.type
        val tier = pending.tier
        val entry = SlayerProfile.entryFor(type)
        val secStr = String.format(Locale.US, "%.1fs", pending.elapsedMs / 1000.0)
        val avg5 = SlayerProfile.averageKillTimeSec(type)
        val avgPart = if (avg5 != null) String.format(Locale.US, " (Avg5: %.1fs)", avg5) else ""
        val rawKillsLeft = SlayerProfile.killsNeededForNextLevel(type, tier)
        val killsLeft = if (usingUpdatedXp || rawKillsLeft <= 0) rawKillsLeft else (rawKillsLeft - 1).coerceAtLeast(0)
        val nextLvl = (entry.level + 1).coerceAtMost(type.maxLevel)
        val suffix = when {
            entry.level >= type.maxLevel -> " • ${type.shortName} LVL ${type.maxLevel} MAXED!"
            killsLeft > 0 -> " • $killsLeft× T$tier to LVL $nextLvl"
            else -> ""
        }
        val client = Minecraft.getInstance()
        client.execute {
            client.gui.hud.chat.addClientSystemMessage(
                Component.literal("[${SkydreamsMod.MOD_NAME}] ")
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                    .append(
                        Component.literal("${pending.title} slain in $secStr$avgPart$suffix")
                            .withStyle(ChatFormatting.GREEN),
                    ),
            )
        }
    }

    private fun extractOwnerName(clean: String): String? {
        OWNER_REGEX.find(clean)?.let { return it.groupValues[1] }
        OWNER_POSSESSIVE_REGEX.find(clean)?.let { return it.groupValues[1] }
        return null
    }

    private fun containsShurikenStar(text: String): Boolean {
        for (ch in text) {
            if (ch in SHURIKEN_STAR_CHARS) return true
            if (ch.code > 0x2000) {
                val name = Character.getName(ch.code)
                if (name != null && "STAR" in name) return true
            }
        }
        return false
    }

    private fun hasShurikenOnBossBar(client: Minecraft, slayerType: SlayerType): Boolean {
        val overlay = client.gui.hud.bossOverlay
        val events = (overlay as? BossHealthOverlayAccessor)?.`skydreams$getEvents`() ?: return false
        for (event in events.values) {
            val clean = stripFormatting(event.name.string).trim()
            if (clean.isEmpty()) continue
            if (SlayerType.detectFromBossText(clean) == slayerType && containsShurikenStar(clean)) {
                return true
            }
        }
        return false
    }

    private fun isFireOrangeRgb(rgb: Int): Boolean {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return rgb == 0xFFAA00 || (r >= 0xC8 && g in 0x45..0xCC && b <= 0x48)
    }

    private fun isPoisonGreenRgb(rgb: Int): Boolean {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return rgb == 0x00AA00 || rgb == 0x55FF55 || (g >= 0x80 && r <= 0x65 && b <= 0x65)
    }

    private fun addHologramLines(out: MutableList<HologramLine>, id: Int, x: Double, y: Double, z: Double, comp: Component) {
        val rawText = comp.string
        val colors = HashSet<Int>()
        val digitColors = HashSet<Int>()
        for (seg in comp.toFlatList()) {
            val s = seg.string
            val rgb = seg.style.color?.value
            if (rgb != null && s.isNotBlank()) {
                val cleanRgb = rgb and 0xFFFFFF
                colors.add(cleanRgb)
                if (s.any { it.isDigit() }) {
                    digitColors.add(cleanRgb)
                }
            }
        }
        for (line in rawText.split('\n')) {
            val clean = stripFormatting(line).trim()
            if (clean.isNotEmpty()) {
                out += HologramLine(id, x, y, z, line, clean, colors, digitColors)
            }
        }
    }

    private fun resetDamageBreakdownAccum() {
        seenDamageEntityIds.clear()
        accumRawDmg = 0L
        accumFireDmg = 0L
        accumPoisonDmg = 0L
    }

    private fun clearBossState() {
        activeBoss = null
        lockedBossTagEntityId = -1
        lockedBossMissingSinceMs = 0L
        lockedBossHasShuriken = false
        lastBossPos = null
        bossSpawnTimestampMs = 0L
        lastKnownHp = -1L
        hitsPhaseCount = 1
        wasInHitshield = false
        currentBossCocooned = false
        activeGlyphKey = ""
        activeGlyphStartMs = 0L
        activePillarKey = ""
        activePillarStartMs = 0L
        activeSpringKey = ""
        activeSpringStartMs = 0L
        activeIchorKey = ""
        activeIchorStartMs = 0L
        activeImpelOrder = ""
        activeImpelUntilMs = 0L
        detectedPossessedWolfId = -1
        detectedPossessedLabel = ""
        detectedPossessedUntilMs = 0L
        isVampireKillerSpringActive = false
        dpsSamples.clear()
        resetDamageBreakdownAccum()
    }

    private fun getLoreLines(stack: ItemStack): List<String> {
        val lore = stack.get(DataComponents.LORE) ?: return emptyList()
        return lore.lines().map { stripFormatting(it.string) }
    }

    private fun parseTierFromLine(line: String, type: SlayerType): Int {
        for (bossName in type.bossMatchNames) {
            val idx = line.indexOf(bossName, ignoreCase = true)
            if (idx >= 0) {
                val tail = line.substring(idx + bossName.length).trim()
                ROMAN_OR_NUM_REGEX.find(tail)?.let { m ->
                    return parseRomanOrInt(m.groupValues[1]).coerceIn(1, type.maxTier)
                }
            }
        }
        return 0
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

    private fun parseCompactDamageString(raw: String): Long {
        val s = raw.trim().replace(",", "")
        if (s.isEmpty()) return 0L
        val last = s.last().lowercaseChar()
        return if (last == 'k' || last == 'm' || last == 'b') {
            parseCompactNumber(s.dropLast(1), last.toString())
        } else {
            s.toDoubleOrNull()?.toLong() ?: 0L
        }
    }

    private fun parseRomanOrInt(raw: String): Int {
        raw.toIntOrNull()?.let { return it }
        return when (raw.uppercase()) {
            "I" -> 1
            "II" -> 2
            "III" -> 3
            "IV" -> 4
            "V" -> 5
            else -> 0
        }
    }

    private fun stripFormatting(input: String): String = FORMATTING_REGEX.replace(input, "")
}
