package com.skydreams.magicfind

import com.skydreams.SkydreamsMod
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

@Serializable
data class MagicFindProfileData(
    // Cached menu scans (persisted in config/skydreams_magic_find.json across restarts)
    var flatBonusesScanned: Boolean = false,

    var shardsScanned: Boolean = false,
    var shardLevels: MutableMap<String, Int> = mutableMapOf(),
    var shardRarities: MutableMap<String, String> = mutableMapOf(),

    var cachedSkullTextures: MutableMap<String, String> = mutableMapOf(),

    var beaconScanned: Boolean = false,
    var beaconTier: Int = 0,
    var beaconMagicFindSelected: Boolean = false,
    var beaconFuelActive: Boolean = false,
    var beaconScorchedCrystal: Boolean = false,
    var beaconPowerExpiresAtMs: Long = 0L,
    var beaconMfFromStats: Double = -1.0, // Direct value parsed from Magic Find -> Flat Bonuses

    var accessoriesScanned: Boolean = false,
    var obtainedAccessoryIds: MutableSet<String> = mutableSetOf(),
    var totalAccessoriesScanned: Int = 0,

    var petsScanned: Boolean = false,
    var petScore: Int = -1,
    var petScoreMfFromStats: Double = -1.0,
    var ownedPets: MutableSet<String> = mutableSetOf(),
    var ownedPetRarities: MutableMap<String, String> = mutableMapOf(),

    var combatLevel: Int = -1, // -1 = not scanned, 0..60
    var combatMfFromStats: Double = -1.0,
    var elizabethMfLevel: Int = -1, // -1 = not scanned/set, 0..5

    // Tracking stat profile fields (0.3.0-beta.2)
    var trackingFlatBonusesScanned: Boolean = false,
    var trackingBeaconFromStats: Double = -1.0,
    var trackingBeaconSelected: Boolean = false,
    var brainFoodConsumed: Int = -1, // -1 = unset, 0..5 (+1 Tracking each)
    var endermanSlayerLevel: Int = -1, // -1 = unset, 9 = +5 Tracking
    var elusiveHunterLevel: Int = -1, // -1 = unset, 0..2 (+2.5 per lvl up to +5)
    var centerOfForestTier4: Boolean = false,
    var hephaestusCakeExpiresAtMs: Long = 0L,
    var beastslayersCodexRarity: String = "", // "", "COMMON".."LEGENDARY", "MYTHIC"

    // Permanent consumables (0.27.3)
    var divineGiftsConsumed: Int = -1, // -1 = unset, 0..5
    var dianasBookshelfConsumed: Boolean = false,
    var necronsLadderConsumed: Boolean = false,

    // Temporary consumables / buffs
    var boosterCookieActive: Boolean? = null,
    var cookieExpiresAtMs: Long = 0L,
    var godPotionActive: Boolean? = null,
    var godPotExpiresAtMs: Long = 0L,
    var centuryCakeExpiresAtMs: Long = 0L,
    var celestialMasonJarActive: Boolean = false,
    // Minion Collection Timer (auto-updated whenever you click/open a Minion GUI)
    var lastMinionCollectedAtMs: Long = 0L,
    var lastMinionName: String = "",

    // Bestiary Magic Find (/be) — mobId -> scanned MF (+3 ✯ per tier), plus auto-learned (MAX!) caps
    var bestiaryScanned: Boolean = false,
    var bestiaryTiers: MutableMap<String, Int> = mutableMapOf(),
    var bestiaryMaxMf: MutableMap<String, Int> = mutableMapOf(),

    // Doug / Carnival Events Shop perks (-1 = unscanned, 0..3)
    var dougDentureLevel: Int = -1,
    var dougDianaLevel: Int = -1,

    // Year of the Witch (Alcina) permanent mob-type stews (+1 ✯ each, 21 total)
    var witchStewsScanned: Boolean = false,
    var consumedWitchStews: MutableSet<String> = mutableSetOf(),

    // Ownership memory (so completion hits 100% even when wearing other gear!)
    var ownedLavaRodName: String = "",
    var ownedLavaRodLooting: Int = -1,
    var ownedWaterRodName: String = "",
    var ownedWaterRodLooting: Int = -1,
    var ownedCombatWeaponName: String = "",
    var ownedCombatLooting: Int = -1,
    var ownedDaedalus: Boolean = false,
    var ownedDaedalusName: String = "",
    var ownedDaedalusLooting: Int = -1,
    var ownedMagmaLordPieces: Int = 0,
    var ownedBobbinPieces: Int = 0,
    var ownedBobbinMinTier: Int = 0,
    var ownedBobbinMaxTier: Int = 0,
    var ownedHabaneroPieces: Int = 0,
    var ownedHabaneroMinTier: Int = 0,
    var ownedSorrowPieces: Int = 0,
    var ownedCrownOfAvarice: Boolean = false,
    var ownedCrownOfAvariceCoins: Long = -1L,

    // Optional manual overrides
    var manualOverrides: MutableMap<String, Boolean> = mutableMapOf(),
)

/**
 * Live snapshot refreshed ONLY when opening /sd or clicking Refresh (never polled on a background timer).
 */
data class LiveGearSnapshot(
    val scanned: Boolean = false,
    val liveMagicFind: Double? = null,
    val liveTracking: Double? = null,
    val activePetName: String = "",

    // Rods (Looting I-VII in 0.27.3)
    val lavaRodName: String = "",
    val lavaRodLooting: Int = -1,
    val waterRodName: String = "",
    val waterRodLooting: Int = -1,

    // Combat & Diana weapons (Looting I-VII in 0.27.3)
    val combatWeaponName: String = "",
    val combatLooting: Int = -1,
    val hasDaedalusBlade: Boolean = false,
    val daedalusName: String = "",
    val daedalusLooting: Int = -1,
    val hasSwordOfRevelations: Boolean = false,

    // Equipped armor & equipment
    val bobbinTimePieces: Int = 0,
    val bobbinTimeMinTier: Int = 0,
    val bobbinTimeMaxTier: Int = 0,
    val magmaLordPieces: Int = 0,
    val habaneroPieces: Int = 0,
    val habaneroMinTier: Int = 0,
    val sorrowHelmetEquipped: Boolean = false,
    val sorrowPieces: Int = 0,
    val shurikenCount: Int = 0,
    val crownOfAvariceEquipped: Boolean = false,
    val crownOfAvariceCoins: Long = -1L,
    val crownOfGreedEquipped: Boolean = false,
)

object MagicFindProfile {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val profilePath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}_magic_find.json")

    var data: MagicFindProfileData = MagicFindProfileData()
        private set

    @Volatile
    var live: LiveGearSnapshot = LiveGearSnapshot()

    fun load() {
        val path = profilePath
        if (!Files.exists(path)) {
            data = MagicFindProfileData()
            return
        }
        try {
            data = json.decodeFromString<MagicFindProfileData>(Files.readString(path))
            // One-time self-heal: if an earlier beta cached another shard's skull under shard_cinderbat, wipe it!
            val cinderTex = data.cachedSkullTextures["shard_cinderbat"]
            if (!cinderTex.isNullOrBlank()) {
                val defaultCinder = MagicFindRepository.current.defaultSkullTextures["shard_cinderbat"]
                val collidesWithOther = data.cachedSkullTextures.any { (k, v) -> k != "shard_cinderbat" && v == cinderTex } ||
                    MagicFindRepository.current.defaultSkullTextures.any { (k, v) -> k != "shard_cinderbat" && v == cinderTex }
                if (collidesWithOther || (defaultCinder != null && cinderTex != defaultCinder)) {
                    data.cachedSkullTextures.remove("shard_cinderbat")
                    save()
                }
            }
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to load SkyDreams Magic Find profile, resetting.", e)
            data = MagicFindProfileData()
        }
    }

    fun save() {
        val path = profilePath
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(MagicFindProfileData.serializer(), data))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to save SkyDreams Magic Find profile.", e)
        }
    }

    fun resetCachedScans() {
        data = MagicFindProfileData()
        live = LiveGearSnapshot()
        MagicFindIcons.clearRuntime()
        try {
            Files.deleteIfExists(profilePath)
        } catch (_: Exception) {
        }
        save()
    }
}
