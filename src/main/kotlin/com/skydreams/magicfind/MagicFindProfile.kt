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
    var godPotionActive: Boolean? = null,
    var centuryCakeExpiresAtMs: Long = 0L,
    var celestialMasonJarActive: Boolean = false,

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
