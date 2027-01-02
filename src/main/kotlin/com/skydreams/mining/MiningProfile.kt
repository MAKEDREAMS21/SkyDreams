package com.skydreams.mining

import com.skydreams.SkydreamsMod
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

@Serializable
data class ScannedDrill(
    var skyblockId: String = "",
    var displayName: String = "",
    var rarity: String = "",
    var recombobulated: Boolean = false,
    var reforge: String = "",
    var engineId: String = "",
    var engineName: String = "",
    var fuelTankId: String = "",
    var fuelTankName: String = "",
    var upgradeModuleId: String = "",
    var upgradeModuleName: String = "",
    var powerScroll: String = "",
    var polarvoidBooks: Int = 0,
    var powderCoated: Boolean = false,
    var enchantments: MutableMap<String, Int> = mutableMapOf(),
    var gemstones: MutableMap<String, String> = mutableMapOf(), // slotKey -> "TYPE:TIER" (e.g. "JADE:PERFECT")
    var unlockedSlots: Int = 0,
) {
    fun drillTierRank(): Int = when (skyblockId.uppercase()) {
        "DIVAN_DRILL" -> 60
        "TITANIUM_DRILL_4" -> 50 // DR-X655
        "TITANIUM_DRILL_3" -> 40 // DR-X555
        "TITANIUM_DRILL_2" -> 30 // DR-X455
        "TITANIUM_DRILL_1" -> 20 // DR-X355
        "JASPER_DRILL_X" -> 35
        "TOPAZ_DRILL_KGR_12" -> 28
        "GEMSTONE_DRILL_4", "GEMSTONE_DRILL_3" -> 25
        "GEMSTONE_DRILL_2", "GEMSTONE_DRILL_1", "RUBY_DRILL_TX_15" -> 18
        "MITHRIL_DRILL_2" -> 15
        "MITHRIL_DRILL_1" -> 12
        "GEMSTONE_GAUNTLET" -> 10
        else -> if (skyblockId.isNotBlank()) 5 else 0
    }

    fun engineTierRank(): Int = when (engineId.uppercase()) {
        "AMBER_POLISHED_DRILL_ENGINE" -> 5
        "SAPPHIRE_POLISHED_DRILL_ENGINE" -> 4
        "RUBY_POLISHED_DRILL_ENGINE" -> 3
        "TITANIUM_DRILL_ENGINE" -> 2
        "MITHRIL_DRILL_ENGINE" -> 1
        else -> 0
    }

    fun fuelTankTierRank(): Int = when (fuelTankId.uppercase()) {
        "PERFECTLY_CUT_FUEL_TANK" -> 4
        "GEMSTONE_FUEL_TANK" -> 3
        "TITANIUM_FUEL_TANK" -> 2
        "MITHRIL_FUEL_TANK" -> 1
        else -> 0
    }

    fun countGemsAtLeast(gemType: String, minTier: String): Int {
        val minRank = gemTierRank(minTier)
        return gemstones.values.count { raw ->
            val parts = raw.split(":")
            parts.size == 2 && parts[0].equals(gemType, ignoreCase = true) && gemTierRank(parts[1]) >= minRank
        }
    }
}

@Serializable
data class ScannedArmorPiece(
    var slot: String = "", // HEAD, CHEST, LEGS, FEET
    var skyblockId: String = "",
    var displayName: String = "",
    var rarity: String = "",
    var recombobulated: Boolean = false,
    var reforge: String = "",
    var powderCoated: Boolean = false,
    var gemstones: MutableMap<String, String> = mutableMapOf(),
    var unlockedSlots: Int = 0,
) {
    fun isDivan(): Boolean = skyblockId.uppercase().startsWith("DIVAN_") || displayName.contains("Divan", ignoreCase = true)

    fun countGemsAtLeast(gemType: String, minTier: String): Int {
        val minRank = gemTierRank(minTier)
        return gemstones.values.count { raw ->
            val parts = raw.split(":")
            parts.size == 2 && parts[0].equals(gemType, ignoreCase = true) && gemTierRank(parts[1]) >= minRank
        }
    }
}

@Serializable
data class ScannedEquipmentPiece(
    var slot: String = "", // NECKLACE, CLOAK, BELT, GLOVES
    var skyblockId: String = "",
    var displayName: String = "",
    var rarity: String = "",
    var recombobulated: Boolean = false,
    var reforge: String = "",
    var powderCoated: Boolean = false,
    var gemstones: MutableMap<String, String> = mutableMapOf(),
) {
    fun countGemsAtLeast(gemType: String, minTier: String): Int {
        val minRank = gemTierRank(minTier)
        return gemstones.values.count { raw ->
            val parts = raw.split(":")
            parts.size == 2 && parts[0].equals(gemType, ignoreCase = true) && gemTierRank(parts[1]) >= minRank
        }
    }
}

@Serializable
data class ScannedMiningPet(
    var petType: String = "", // e.g. SCATHA, BAL, GLACITE_GOLEM, MOLE, ARMADILLO
    var displayName: String = "",
    var level: Int = 0,
    var rarity: String = "",
    var heldItemId: String = "",
    var heldItemName: String = "",
)

@Serializable
data class ScannedPowerAccessory(
    var skyblockId: String = "", // ARTIFACT_OF_POWER or RELIC_OF_POWER
    var rarity: String = "",
    var recombobulated: Boolean = false,
    var gemstones: MutableMap<String, String> = mutableMapOf(),
) {
    fun countGemsAtLeast(gemType: String, minTier: String): Int {
        val minRank = gemTierRank(minTier)
        return gemstones.values.count { raw ->
            val parts = raw.split(":")
            parts.size == 2 && parts[0].equals(gemType, ignoreCase = true) && gemTierRank(parts[1]) >= minRank
        }
    }

    fun perfectGemCount(): Int = gemstones.values.count { raw ->
        val parts = raw.split(":")
        parts.size == 2 && gemTierRank(parts[1]) >= gemTierRank("PERFECT")
    }
}

fun gemTierRank(tier: String): Int = when (tier.uppercase()) {
    "ROUGH" -> 1
    "FLAWED" -> 2
    "FINE" -> 3
    "FLAWLESS" -> 4
    "PERFECT" -> 5
    else -> 0
}

@Serializable
data class MiningProfileData(
    // Last scanned live stats (persisted so Mining tab never blanks out on restart)
    var lastPristine: Double = -1.0,
    var lastMiningFortune: Double = -1.0,
    var lastMiningSpeed: Double = -1.0,
    var miningLevel: Int = -1, // 0..60
    var hotmLevel: Int = -1, // 0..10

    // Best scanned Mining loadout (persisted even when swapping to combat/fishing gear)
    var bestDrill: ScannedDrill = ScannedDrill(),
    var secondaryDrillOmeletteId: String = "", // e.g. Blue Cheese on a swap drill
    var armorPieces: MutableMap<String, ScannedArmorPiece> = mutableMapOf(),
    var equipmentPieces: MutableMap<String, ScannedEquipmentPiece> = mutableMapOf(),
    var activeMiningPet: ScannedMiningPet = ScannedMiningPet(),
    var ownedMiningPets: MutableMap<String, ScannedMiningPet> = mutableMapOf(),

    // Owned Mining items/parts/lanterns/accessories detected in inventory, storage, /ab, /eq, /wardrobe
    var ownedItemIds: MutableSet<String> = mutableSetOf(),
    var powerAccessory: ScannedPowerAccessory = ScannedPowerAccessory(),

    // Mining Shards (/am)
    var shardLevels: MutableMap<String, Int> = mutableMapOf(),

    // Essence Shop Perks (-1 = unscanned, 0..10)
    var eagerMinerLevel: Int = -1, // Gold Essence
    var rhinestoneInfusionLevel: Int = -1, // Diamond Essence
    var dwarvenExpertiseLevel: Int = -1, // Fossil Essence

    // Permanent Consumables (-1 = unscanned, 0..5)
    var consumedBlockBran: Int = -1,
    var consumedOreOats: Int = -1,
    var consumedGemstoneGrahams: Int = -1,
    var consumedMetallicMinis: Int = -1,
    var consumedDarkCacaoTruffle: Int = -1,

    // Maxed Mining Collections (OBSIDIAN, GLACITE, TUNGSTEN, UMBER)
    var maxedCollections: MutableSet<String> = mutableSetOf(),

    // Manual checkbox overrides for the 71 Mining Helper steps (stepId -> true/false)
    var helperManualOverrides: MutableMap<Int, Boolean> = mutableMapOf(),
)

data class LiveMiningSnapshot(
    val scanned: Boolean = false,
    val livePristine: Double? = null,
    val liveMiningFortune: Double? = null,
    val liveMiningSpeed: Double? = null,
    val equippedDrill: ScannedDrill? = null,
    val activePetRaw: String = "",
)

object MiningProfile {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val profilePath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}_mining.json")

    var data: MiningProfileData = MiningProfileData()
        private set

    @Volatile
    var live: LiveMiningSnapshot = LiveMiningSnapshot()

    fun load() {
        val path = profilePath
        if (!Files.exists(path)) {
            data = MiningProfileData()
            return
        }
        try {
            data = json.decodeFromString<MiningProfileData>(Files.readString(path))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to load SkyDreams Mining profile, resetting.", e)
            data = MiningProfileData()
        }
    }

    fun save() {
        val path = profilePath
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(MiningProfileData.serializer(), data))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to save SkyDreams Mining profile.", e)
        }
    }

    fun bestMiningPet(): ScannedMiningPet {
        val candidates = mutableListOf<ScannedMiningPet>()
        candidates.addAll(data.ownedMiningPets.values.filter { it.petType.isNotBlank() })
        if (data.activeMiningPet.petType.isNotBlank()) {
            candidates.add(data.activeMiningPet)
        }
        return candidates.maxWithOrNull(
            compareBy<ScannedMiningPet>(
                { miningPetPriority(it.petType) },
                { miningPetRarityRank(it.rarity) },
                { it.level },
            ),
        ) ?: ScannedMiningPet()
    }

    fun miningPetPriority(petType: String): Int = when (petType.uppercase()) {
        "SCATHA" -> 100
        "GLACITE_GOLEM" -> 80
        "BAL" -> 70
        "MOLE" -> 55
        "GOBLIN" -> 45
        "MITHRIL_GOLEM" -> 40
        "ARMADILLO" -> 35
        "SNAIL" -> 30
        "SILVERFISH" -> 20
        else -> 10
    }

    private fun miningPetRarityRank(rarity: String): Int = when (rarity.uppercase()) {
        "DIVINE" -> 7
        "MYTHIC" -> 6
        "LEGENDARY" -> 5
        "EPIC" -> 4
        "RARE" -> 3
        "UNCOMMON" -> 2
        "COMMON" -> 1
        else -> 0
    }

    fun resetCachedScans() {
        data = MiningProfileData()
        live = LiveMiningSnapshot()
        try {
            Files.deleteIfExists(profilePath)
        } catch (_: Exception) {
        }
        save()
    }
}
