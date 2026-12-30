package com.skydreams.mining

import com.skydreams.SkydreamsMod
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

enum class MiningSection(val id: String, val label: String, val accentColor: Int) {
    OVERVIEW("OVERVIEW", "Mining", 0xFF4CE8D0.toInt()),
    HELPER("HELPER", "Mining Helper", 0xFF5CE1FF.toInt()),
}

enum class MiningStage(val id: String, val shortLabel: String, val title: String, val subtitle: String) {
    ALL("ALL", "All", "Full Mining Progression", "Early → Mid → Endgame (71 total steps)"),
    EARLY("EARLY", "Early", "Stage 1: Early Game", "Clean Divan's • Clean 555 • HOTM 7"),
    MID("MID", "Mid", "Stage 2: Mid Game", "Mid Divan's • 655 Drill • HOTM 7–10"),
    END("END", "End", "Stage 3: Endgame", "Maxed Divan's • Divan's Drill • HOTM 10"),
}

enum class MiningHelperCategory(val label: String, val color: Int) {
    DRILL("Drill", 0xFF5CE1FF.toInt()),
    ARMOR("Armor", 0xFF55FFAA.toInt()),
    GEMSTONES("Gemstones", 0xFFE68AFF.toInt()),
    EQUIPMENT("Equipment", 0xFFB87BFF.toInt()),
    FORGE("Forge", 0xFFFF9E55.toInt()),
    SHARDS("Shards", 0xFFC98BFF.toInt()),
    ACCESSORY("Accessory", 0xFFFFD155.toInt()),
    ESSENCE("Essence", 0xFFFFBE55.toInt()),
    PET("Pet", 0xFF66E8FF.toInt()),
    CONSUMABLE("Consumable", 0xFFFF85A8.toInt()),
    TOOL("Fuel / Tool", 0xFF75D6FF.toInt()),
    SKILL("Skill / Coll", 0xFF7BFF9C.toInt()),
}

data class AutoCheckState(
    val detected: Boolean,
    val note: String = "",
)

data class MiningHelperStep(
    val id: Int,
    val stage: MiningStage,
    val category: MiningHelperCategory,
    val title: String,
    val detail: String,
    val searchCommand: String? = null, // Safe /bz or /ahs command on right-click / button click
    val autoEvaluator: (MiningProfileData) -> AutoCheckState,
)

data class EvaluatedMiningStep(
    val step: MiningHelperStep,
    val done: Boolean,
    val autoDetected: Boolean,
    val autoNote: String,
)

object MiningHelperCatalog {
    // Official Hypixel SkyBlock Wiki (0.28) Optimal Permanent Caps (constant everyday stats)
    const val PRISTINE_OPTIMAL_MAX = 14.8
    const val PRISTINE_THEORETICAL_MAX = 21.35

    const val FORTUNE_OPTIMAL_MAX = 1812.0
    const val FORTUNE_THEORETICAL_MAX = 3530.5

    const val SPEED_OPTIMAL_MAX = 8541.0
    const val SPEED_THEORETICAL_FLAT_MAX = 11560.0
    const val SPEED_THEORETICAL_MSB_MAX = 46240.0

    fun runSafeSearchCommand(command: String) {
        val client = Minecraft.getInstance()
        val safe = command.removePrefix("/").replace(Regex("[\\r\\n\\u0000§]"), "").trim().take(120)
        if (!safe.startsWith("bz ") && !safe.startsWith("ahs ") && safe != "bz" && safe != "ahs") return
        client.gui.setScreen(null)
        client.gui.hud.chat.addClientSystemMessage(
            Component.literal("[${SkydreamsMod.MOD_NAME}] ")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                .append(Component.literal("Running /$safe").withStyle(ChatFormatting.GRAY)),
        )
        client.connection?.sendCommand(safe)
    }

    fun evaluateAll(profile: MiningProfileData): List<EvaluatedMiningStep> {
        return ALL_STEPS.map { step ->
            val auto = step.autoEvaluator(profile)
            val manual = profile.helperManualOverrides[step.id]
            val done = manual ?: auto.detected
            EvaluatedMiningStep(
                step = step,
                done = done,
                autoDetected = auto.detected && manual != false,
                autoNote = auto.note,
            )
        }
    }

    fun toggleManual(stepId: Int, currentlyDone: Boolean) {
        val profile = MiningProfile.data
        profile.helperManualOverrides[stepId] = !currentlyDone
        MiningProfile.save()
    }

    // ─── Helper Predicates for Clean In-Game Auto-Detection ──────────────────────

    private fun hasAnyId(p: MiningProfileData, vararg ids: String): Boolean =
        ids.any { id -> p.ownedItemIds.any { it.equals(id, ignoreCase = true) } }

    private fun hasLanternAtLeast(p: MiningProfileData, minTier: Int): Boolean {
        val tiers = listOf(
            1 to "DWARVEN_LANTERN",
            2 to "MITHRIL_LANTERN",
            3 to "TITANIUM_LANTERN",
            4 to "GLACITE_LANTERN",
            5 to "WILL_O_WISP",
        )
        return tiers.any { (t, id) -> t >= minTier && hasAnyId(p, id) }
    }

    private fun hasEngineAtLeast(p: MiningProfileData, minTier: Int): Boolean {
        if (p.bestDrill.engineTierRank() >= minTier) return true
        val tiers = listOf(
            1 to "MITHRIL_DRILL_ENGINE",
            2 to "TITANIUM_DRILL_ENGINE",
            3 to "RUBY_POLISHED_DRILL_ENGINE",
            4 to "SAPPHIRE_POLISHED_DRILL_ENGINE",
            5 to "AMBER_POLISHED_DRILL_ENGINE",
        )
        return tiers.any { (t, id) -> t >= minTier && hasAnyId(p, id) }
    }

    private fun hasTankAtLeast(p: MiningProfileData, minTier: Int): Boolean {
        if (p.bestDrill.fuelTankTierRank() >= minTier) return true
        val tiers = listOf(
            1 to "MITHRIL_FUEL_TANK",
            2 to "TITANIUM_FUEL_TANK",
            3 to "GEMSTONE_FUEL_TANK",
            4 to "PERFECTLY_CUT_FUEL_TANK",
        )
        return tiers.any { (t, id) -> t >= minTier && hasAnyId(p, id) }
    }

    private fun hasOmelette(p: MiningProfileData, vararg ids: String): Boolean {
        if (ids.any { p.bestDrill.upgradeModuleId.equals(it, true) || p.secondaryDrillOmeletteId.equals(it, true) }) return true
        return hasAnyId(p, *ids)
    }

    private fun hasPetItem(p: MiningProfileData, vararg ids: String): Boolean {
        if (ids.any { p.activeMiningPet.heldItemId.equals(it, true) }) return true
        if (p.ownedMiningPets.values.any { pet -> ids.any { pet.heldItemId.equals(it, true) } }) return true
        return hasAnyId(p, *ids)
    }

    private fun divanPieces(p: MiningProfileData): List<ScannedArmorPiece> =
        p.armorPieces.values.filter { it.isDivan() }

    private fun checkShard(p: MiningProfileData, shardId: String, name: String): AutoCheckState {
        val lvl = p.shardLevels[shardId]
        return when {
            lvl == null -> AutoCheckState(false, "Open /am to auto-scan $name")
            lvl >= 10 -> AutoCheckState(true, "Detected $name Lvl 10/10")
            else -> AutoCheckState(false, "Detected $name Lvl $lvl/10")
        }
    }

    private fun checkEssence(level: Int, name: String): AutoCheckState = when {
        level < 0 -> AutoCheckState(false, "Open Essence Shop to auto-scan $name")
        level >= 10 -> AutoCheckState(true, "Detected $name 10/10 MAX")
        else -> AutoCheckState(false, "Detected $name $level/10")
    }

    // ─── All 71 Ordered, Cleanly Reworded Mining Progression Steps ───────────────
    val ALL_STEPS: List<MiningHelperStep> = listOf(
        // ═══════════════════════ STAGE 1: EARLY GAME (29 steps) ═══════════════════════
        MiningHelperStep(
            1, MiningStage.EARLY, MiningHelperCategory.DRILL,
            "Apply basic drill enchantments",
            "Efficiency V, Fortune IV, Smelting Touch, Experience IV, and Flowstate III.",
            "/bz",
        ) { p ->
            val e = p.bestDrill.enchantments
            if (p.bestDrill.skyblockId.isBlank()) AutoCheckState(false, "Hold a drill and click Refresh")
            else {
                val eff = (e["efficiency"] ?: 0) >= 5
                val fort = (e["fortune"] ?: 0) >= 4
                val exp = (e["experience"] ?: 0) >= 4
                val flow = (e["ultimate_flowstate"] ?: e["flowstate"] ?: 0) >= 3
                val smelt = (e["smelting_touch"] ?: 0) >= 1
                val count = listOf(eff, fort, exp, flow, smelt).count { it }
                if (count == 5) AutoCheckState(true, "All 5 starter enchants detected on drill")
                else AutoCheckState(false, "$count/5 starter enchants detected on drill")
            }
        },
        MiningHelperStep(
            2, MiningStage.EARLY, MiningHelperCategory.DRILL,
            "Apply an Amber Power Scroll to your drill",
            "Adds +20 Mining Speed for 5s when activating an ability.",
            "/bz Amber Power Scroll",
        ) { p ->
            if (p.bestDrill.powerScroll.contains("AMBER", true)) AutoCheckState(true, "Amber Power Scroll detected on drill")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            3, MiningStage.EARLY, MiningHelperCategory.EQUIPMENT,
            "Obtain Mithril Equipment",
            "Starter mining equipment set before upgrading to Titanium.",
            "/ahs Mithril",
        ) { p ->
            val eqCount = p.equipmentPieces.values.count {
                it.skyblockId.contains("MITHRIL") || it.skyblockId.contains("TITANIUM") ||
                    it.skyblockId in setOf("PENDANT_OF_DIVAN", "SAPPHIRE_CLOAK", "JADE_BELT", "DWARVEN_HANDWARMERS")
            }
            if (eqCount >= 4) AutoCheckState(true, "4/4 Mining Equipment detected in /eq")
            else if (eqCount > 0) AutoCheckState(false, "$eqCount/4 Mining Equipment in /eq")
            else AutoCheckState(false, "Open /eq to auto-scan equipment")
        },
        MiningHelperStep(
            4, MiningStage.EARLY, MiningHelperCategory.TOOL,
            "Purchase a Dwarven Lantern",
            "Early Mining Fortune & Speed utility deployable.",
            "/ahs Dwarven Lantern",
        ) { p ->
            if (hasLanternAtLeast(p, 1)) AutoCheckState(true, "Lantern detected in inventory/storage")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            5, MiningStage.EARLY, MiningHelperCategory.ESSENCE,
            "Max Eager Miner (Gold Essence Shop)",
            "Permanent +100 Mining Speed upgrade from Marigold's Gold Essence Shop.",
            null,
        ) { p -> checkEssence(p.eagerMinerLevel, "Eager Miner") },
        MiningHelperStep(
            6, MiningStage.EARLY, MiningHelperCategory.ACCESSORY,
            "Obtain a Haste Artifact",
            "Upgrade your Haste Ring for extra Mining Speed & Magical Power.",
            "/ahs Haste Artifact",
        ) { p ->
            if (hasAnyId(p, "HASTE_ARTIFACT")) AutoCheckState(true, "Detected in Accessory Bag")
            else AutoCheckState(false, "Open /ab to auto-scan")
        },
        MiningHelperStep(
            7, MiningStage.EARLY, MiningHelperCategory.GEMSTONES,
            "Socket Flawless Amber & Jade in your 555 Drill",
            "Put Flawless Amber in the speed slot, unlock the Fortune slot, and socket Flawless Jade.",
            "/bz Flawless",
        ) { p ->
            val amber = p.bestDrill.countGemsAtLeast("AMBER", "FLAWLESS")
            val jade = p.bestDrill.countGemsAtLeast("JADE", "FLAWLESS")
            if (amber >= 1 && jade >= 1) AutoCheckState(true, "Flawless+ Amber & Jade detected on drill")
            else AutoCheckState(false, "Drill gems: $amber Amber, $jade Jade (Flawless+)")
        },
        MiningHelperStep(
            8, MiningStage.EARLY, MiningHelperCategory.ARMOR,
            "Reforge Divan's Armor to Jaded",
            "Apply Jaderalds to all 4 pieces for best-in-slot Mining Fortune & Speed.",
            "/bz Jaderald",
        ) { p ->
            val jaded = divanPieces(p).count { it.reforge.equals("Jaded", true) }
            if (jaded >= 4) AutoCheckState(true, "4/4 Jaded Divan's Armor detected")
            else if (divanPieces(p).isNotEmpty()) AutoCheckState(false, "$jaded/4 Divan pieces Jaded")
            else AutoCheckState(false, "Wear Divan's or open Wardrobe to scan")
        },
        MiningHelperStep(
            9, MiningStage.EARLY, MiningHelperCategory.SHARDS,
            "Max Rotten Pickaxe attribute (96x Zombie Miner)",
            "Purchase 96 Miner Zombie Shards to reach Level 10 (+30 Mining Speed) in /am.",
            "/bz Miner Zombie Shard",
        ) { p -> checkShard(p, "zombie_miner", "Rotten Pickaxe") },
        MiningHelperStep(
            10, MiningStage.EARLY, MiningHelperCategory.SHARDS,
            "Max Mossy Box attribute (96x Hideonleaf)",
            "Purchase 96 Hideonleaf Shards to reach Level 10 (+50 Block Fortune) in /am.",
            "/bz Hideonleaf Shard",
        ) { p -> checkShard(p, "hideonleaf", "Mossy Box") },
        MiningHelperStep(
            11, MiningStage.EARLY, MiningHelperCategory.CONSUMABLE,
            "Consume 5x each early Dwarven O's",
            "Eat 5x Block Bran, 5x Ore Oats, and 5x Gemstone Grahams for permanent Fortune.",
            "/bz Dwarven O's",
        ) { p ->
            val b = p.consumedBlockBran.coerceAtLeast(0)
            val o = p.consumedOreOats.coerceAtLeast(0)
            val g = p.consumedGemstoneGrahams.coerceAtLeast(0)
            if (b >= 5 && o >= 5 && g >= 5) AutoCheckState(true, "All 3 early Dwarven O's maxed (5/5)")
            else if (b + o + g > 0) AutoCheckState(false, "Bran $b/5 • Oats $o/5 • Grahams $g/5")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            12, MiningStage.EARLY, MiningHelperCategory.PET,
            "Equip a Bejeweled Collar on your mining pet",
            "Affordable early pet item before upgrading to Quick Claw.",
            "/ahs Bejeweled Collar",
        ) { p ->
            if (hasPetItem(p, "BEJEWELED_COLLAR", "QUICK_CLAW", "HEPHAESTUS_RELIC")) {
                AutoCheckState(true, "Mining pet item detected in /pets")
            } else AutoCheckState(false, "Open /pets to auto-scan")
        },
        MiningHelperStep(
            13, MiningStage.EARLY, MiningHelperCategory.ACCESSORY,
            "Obtain a Mineral Talisman",
            "Grants flat Mining Fortune from your Accessory Bag.",
            "/ahs Mineral Talisman",
        ) { p ->
            if (hasAnyId(p, "MINERAL_TALISMAN", "GLOSSY_MINERAL_TALISMAN")) AutoCheckState(true, "Detected in Accessory Bag")
            else AutoCheckState(false, "Open /ab to auto-scan")
        },
        MiningHelperStep(
            14, MiningStage.EARLY, MiningHelperCategory.FORGE,
            "Forge a Mithril-Infused Fuel Tank",
            "Increases drill fuel capacity and Mining Speed.",
            null,
        ) { p ->
            if (hasTankAtLeast(p, 1)) AutoCheckState(true, "Fuel Tank tier >= Mithril detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            15, MiningStage.EARLY, MiningHelperCategory.TOOL,
            "Upgrade to a Mithril Lantern",
            "Next tier above the Dwarven Lantern.",
            "/ahs Mithril Lantern",
        ) { p ->
            if (hasLanternAtLeast(p, 2)) AutoCheckState(true, "Mithril+ Lantern detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            16, MiningStage.EARLY, MiningHelperCategory.GEMSTONES,
            "Unlock 2x Amber & 2x Jade slots on Divan's Armor",
            "Use Gemstone Chambers on all 4 pieces and socket Flawless Jade & Amber.",
            "/bz Gemstone Chamber",
        ) { p ->
            val pieces = divanPieces(p)
            val ready = pieces.count { it.countGemsAtLeast("AMBER", "FLAWLESS") >= 2 && it.countGemsAtLeast("JADE", "FLAWLESS") >= 2 }
            if (ready >= 4) AutoCheckState(true, "4/4 Divan pieces have 2x Amber & 2x Jade (Flawless+)")
            else if (pieces.isNotEmpty()) AutoCheckState(false, "$ready/4 Divan pieces have 2x Flawless+ Amber & Jade")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            17, MiningStage.EARLY, MiningHelperCategory.DRILL,
            "Apply 5x Silex to your drill",
            "Pushes Efficiency from V to X for a huge Mining Speed boost.",
            "/bz Silex",
        ) { p ->
            val eff = p.bestDrill.enchantments["efficiency"] ?: 0
            if (eff >= 10) AutoCheckState(true, "Efficiency X detected on drill")
            else if (eff > 0) AutoCheckState(false, "Drill has Efficiency $eff (need X)")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            18, MiningStage.EARLY, MiningHelperCategory.DRILL,
            "Apply 5x Polarvoid Books to your drill",
            "Adds +50 Mining Speed (+10 per book, max 5).",
            "/bz Polarvoid Book",
        ) { p ->
            val books = p.bestDrill.polarvoidBooks
            if (books >= 5) AutoCheckState(true, "5/5 Polarvoid Books detected on drill")
            else if (books > 0) AutoCheckState(false, "$books/5 Polarvoid Books on drill")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            19, MiningStage.EARLY, MiningHelperCategory.DRILL,
            "Apply Compact to your drill",
            "Levels up passively as you mine for extra Mining Wisdom & enchanted drops.",
            "/bz Compact",
        ) { p ->
            val c = p.bestDrill.enchantments["compact"] ?: 0
            if (c >= 1) AutoCheckState(true, "Compact $c detected on drill")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            20, MiningStage.EARLY, MiningHelperCategory.GEMSTONES,
            "Upgrade Jade slots to Perfect Jade (Armor & Drill)",
            "Replace Flawless Jades with Perfect Jades for maximum Mining Fortune.",
            "/bz Perfect Jade",
        ) { p ->
            val armorJade = divanPieces(p).sumOf { it.countGemsAtLeast("JADE", "PERFECT") }
            val drillJade = p.bestDrill.countGemsAtLeast("JADE", "PERFECT")
            if (armorJade >= 8 && drillJade >= 1) AutoCheckState(true, "8/8 Armor + Drill Perfect Jade detected")
            else if (armorJade + drillJade > 0) AutoCheckState(false, "Perfect Jade: $armorJade/8 Armor, $drillJade Drill")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            21, MiningStage.EARLY, MiningHelperCategory.ARMOR,
            "Recombobulate your Divan's Armor & Drill",
            "Boosts Jaded reforge stats and gemstone tier scaling.",
            "/bz Recombobulator 3000",
        ) { p ->
            val armorRecombs = divanPieces(p).count { it.recombobulated }
            val drillRecomb = p.bestDrill.recombobulated
            if (armorRecombs >= 4 && drillRecomb) AutoCheckState(true, "4/4 Divan's + Drill Recombobulated")
            else if (armorRecombs > 0 || drillRecomb) AutoCheckState(false, "Recomb: $armorRecombs/4 Armor, Drill=${if (drillRecomb) "Yes" else "No"}")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            22, MiningStage.EARLY, MiningHelperCategory.EQUIPMENT,
            "Upgrade to Titanium Equipment with Blazing reforge",
            "Noticeable Mining Fortune upgrade over Mithril Equipment.",
            "/ahs Titanium",
        ) { p ->
            val eqCount = p.equipmentPieces.values.count {
                val goodPiece = it.skyblockId.contains("TITANIUM") ||
                    it.skyblockId in setOf("PENDANT_OF_DIVAN", "SAPPHIRE_CLOAK", "JADE_BELT", "DWARVEN_HANDWARMERS")
                goodPiece && it.reforge.equals("Blazing", true)
            }
            if (eqCount >= 4) AutoCheckState(true, "4/4 Blazing Titanium+ Equipment detected")
            else if (eqCount > 0) AutoCheckState(false, "$eqCount/4 Blazing Titanium+ pieces in /eq")
            else AutoCheckState(false, "Open /eq to auto-scan")
        },
        MiningHelperStep(
            23, MiningStage.EARLY, MiningHelperCategory.FORGE,
            "Forge a Titanium-Infused Fuel Tank",
            "Mid-tier fuel tank upgrade for your drill.",
            null,
        ) { p ->
            if (hasTankAtLeast(p, 2)) AutoCheckState(true, "Fuel Tank tier >= Titanium detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            24, MiningStage.EARLY, MiningHelperCategory.TOOL,
            "Upgrade to a Titanium Lantern",
            "Next lantern tier above Mithril Lantern.",
            "/ahs Titanium Lantern",
        ) { p ->
            if (hasLanternAtLeast(p, 3)) AutoCheckState(true, "Titanium+ Lantern detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            25, MiningStage.EARLY, MiningHelperCategory.FORGE,
            "Forge a Sunny Side Goblin Omelette",
            "+50 Mining Fortune on your drill (uses slightly more fuel).",
            null,
        ) { p ->
            if (hasOmelette(p, "GOBLIN_OMELETTE_SUNNY_SIDE", "GOBLIN_OMELETTE_BLUE_CHEESE")) {
                AutoCheckState(true, "Sunny Side / Blue Cheese Omelette detected")
            } else AutoCheckState(false)
        },
        MiningHelperStep(
            26, MiningStage.EARLY, MiningHelperCategory.FORGE,
            "Forge a Mithril-Plated Drill Engine",
            "First drill engine tier for extra Mining Speed & Fortune.",
            null,
        ) { p ->
            if (hasEngineAtLeast(p, 1)) AutoCheckState(true, "Drill Engine tier >= Mithril detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            27, MiningStage.EARLY, MiningHelperCategory.FORGE,
            "Forge a Titanium-Plated Drill Engine",
            "Step-up drill engine before Ruby/Sapphire/Amber engines.",
            null,
        ) { p ->
            if (hasEngineAtLeast(p, 2)) AutoCheckState(true, "Drill Engine tier >= Titanium detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            28, MiningStage.EARLY, MiningHelperCategory.DRILL,
            "Apply Divan's Powder Coating to your drill",
            "Adds +500 Mining Speed permanently to your drill.",
            "/ahs Divan's Powder Coating",
        ) { p ->
            if (p.bestDrill.powderCoated) AutoCheckState(true, "Powder Coating detected on drill")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            29, MiningStage.EARLY, MiningHelperCategory.FORGE,
            "Forge your 555 Drill into a Titanium Drill DR-X655",
            "Major milestone — unlocks the third gemstone slot & higher base stats!",
            null,
        ) { p ->
            if (p.bestDrill.drillTierRank() >= 50 || hasAnyId(p, "TITANIUM_DRILL_4", "DIVAN_DRILL")) {
                AutoCheckState(true, "${p.bestDrill.displayName.ifBlank { "DR-X655+" }} detected")
            } else AutoCheckState(false)
        },

        // ═══════════════════════ STAGE 2: MID GAME (28 steps) ═══════════════════════
        MiningHelperStep(
            30, MiningStage.MID, MiningHelperCategory.ESSENCE,
            "Max Rhinestone Infusion (Diamond Essence Shop)",
            "Permanent +20 Gemstone Fortune perk from Gemma's Diamond Essence Shop.",
            null,
        ) { p -> checkEssence(p.rhinestoneInfusionLevel, "Rhinestone Infusion") },
        MiningHelperStep(
            31, MiningStage.MID, MiningHelperCategory.ACCESSORY,
            "Obtain a Jungle Amulet",
            "Grants +10 Gemstone Fortune from your Accessory Bag.",
            "/ahs Jungle Amulet",
        ) { p ->
            if (hasAnyId(p, "JUNGLE_AMULET")) AutoCheckState(true, "Detected in Accessory Bag")
            else AutoCheckState(false, "Open /ab to auto-scan")
        },
        MiningHelperStep(
            32, MiningStage.MID, MiningHelperCategory.GEMSTONES,
            "Unlock 3rd drill slot & socket Perfect Topaz",
            "Adds Pristine directly onto your 655 / Divan's Drill!",
            "/bz Perfect Topaz",
        ) { p ->
            if (p.bestDrill.countGemsAtLeast("TOPAZ", "PERFECT") >= 1) AutoCheckState(true, "Perfect Topaz detected on drill")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            33, MiningStage.MID, MiningHelperCategory.DRILL,
            "Apply Lapidary V & Prismatic V to your drill",
            "Essential endgame gemstone & Pristine (+2.5 ✧) enchantments.",
            "/bz Prismatic",
        ) { p ->
            val lap = p.bestDrill.enchantments["lapidary"] ?: 0
            val pris = p.bestDrill.enchantments["prismatic"] ?: 0
            if (lap >= 5 && pris >= 5) AutoCheckState(true, "Lapidary V & Prismatic V detected")
            else if (lap > 0 || pris > 0) AutoCheckState(false, "Lapidary $lap/5 • Prismatic $pris/5")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            34, MiningStage.MID, MiningHelperCategory.GEMSTONES,
            "Unlock Topaz slots on Divan's Armor & socket Perfect Topaz",
            "Massive +8.0 ✧ Pristine jump across all 4 armor pieces.",
            "/bz Perfect Topaz",
        ) { p ->
            val topazCount = divanPieces(p).sumOf { it.countGemsAtLeast("TOPAZ", "PERFECT") }
            if (topazCount >= 4) AutoCheckState(true, "4/4 Perfect Topaz on Divan's Armor")
            else if (topazCount > 0) AutoCheckState(false, "$topazCount/4 Perfect Topaz on Divan's Armor")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            35, MiningStage.MID, MiningHelperCategory.ACCESSORY,
            "Forge an Artifact of Power & socket Perfect Topaz",
            "Extra +1.0 ✧ Pristine straight from your Accessory Bag.",
            "/bz Perfect Topaz",
        ) { p ->
            val pa = p.powerAccessory
            val hasPower = pa.skyblockId in setOf("ARTIFACT_OF_POWER", "RELIC_OF_POWER")
            if (hasPower && pa.countGemsAtLeast("TOPAZ", "PERFECT") >= 1) AutoCheckState(true, "Perfect Topaz detected in ${pa.skyblockId}")
            else if (hasPower) AutoCheckState(false, "Owned — missing Perfect Topaz")
            else AutoCheckState(false, "Open /ab to auto-scan")
        },
        MiningHelperStep(
            36, MiningStage.MID, MiningHelperCategory.SHARDS,
            "Max Deep Technique attribute (32x Bal Shards)",
            "Purchase 32 Bal Shards to max Deep Technique in /am.",
            "/bz Bal Shard",
        ) { p -> checkShard(p, "bal", "Deep Technique") },
        MiningHelperStep(
            37, MiningStage.MID, MiningHelperCategory.TOOL,
            "Upgrade to a Glacite Lantern",
            "Higher-tier lantern upgrade for Dwarven / Glacite mining.",
            "/ahs Glacite Lantern",
        ) { p ->
            if (hasLanternAtLeast(p, 4)) AutoCheckState(true, "Glacite+ Lantern detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            38, MiningStage.MID, MiningHelperCategory.GEMSTONES,
            "Upgrade Amber slots to Perfect Amber (Armor & Drill)",
            "Replace all Flawless Ambers with Perfect Ambers for max Mining Speed.",
            "/bz Perfect Amber",
        ) { p ->
            val armorAmber = divanPieces(p).sumOf { it.countGemsAtLeast("AMBER", "PERFECT") }
            val drillAmber = p.bestDrill.countGemsAtLeast("AMBER", "PERFECT")
            if (armorAmber >= 8 && drillAmber >= 1) AutoCheckState(true, "8/8 Armor + Drill Perfect Amber detected")
            else if (armorAmber + drillAmber > 0) AutoCheckState(false, "Perfect Amber: $armorAmber/8 Armor, $drillAmber Drill")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            39, MiningStage.MID, MiningHelperCategory.ACCESSORY,
            "Obtain a Titanium Relic",
            "Top tier of the Titanium Talisman line (+60 Mining Speed).",
            "/ahs Titanium Relic",
        ) { p ->
            if (hasAnyId(p, "TITANIUM_RELIC")) AutoCheckState(true, "Detected in Accessory Bag")
            else AutoCheckState(false, "Open /ab to auto-scan")
        },
        MiningHelperStep(
            40, MiningStage.MID, MiningHelperCategory.FORGE,
            "Forge a Ruby-Polished Drill Engine",
            "Strong mid-game upgrade over the Titanium Drill Engine.",
            null,
        ) { p ->
            if (hasEngineAtLeast(p, 3)) AutoCheckState(true, "Drill Engine tier >= Ruby detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            41, MiningStage.MID, MiningHelperCategory.FORGE,
            "Forge a Gemstone Fuel Tank",
            "Steps up fuel capacity & speed on the way to Perfectly-Cut.",
            null,
        ) { p ->
            if (hasTankAtLeast(p, 3)) AutoCheckState(true, "Fuel Tank tier >= Gemstone detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            42, MiningStage.MID, MiningHelperCategory.CONSUMABLE,
            "Consume 5x Refined Dark Cacao Truffle",
            "Permanent Mining Fortune & Wisdom consumable bonus.",
            "/bz Refined Dark Cacao Truffle",
        ) { p ->
            val c = p.consumedDarkCacaoTruffle
            if (c >= 5) AutoCheckState(true, "5/5 Refined Dark Cacao Truffles consumed")
            else if (c > 0) AutoCheckState(false, "$c/5 consumed")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            43, MiningStage.MID, MiningHelperCategory.CONSUMABLE,
            "Consume 5x Dwarven O's Metallic Minis",
            "Permanent +10 Dwarven Metal Fortune boost.",
            "/bz Dwarven O's Metallic Minis",
        ) { p ->
            val c = p.consumedMetallicMinis
            if (c >= 5) AutoCheckState(true, "5/5 Metallic Minis consumed")
            else if (c > 0) AutoCheckState(false, "$c/5 consumed")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            44, MiningStage.MID, MiningHelperCategory.ESSENCE,
            "Max Dwarven Expertise (Fossil Essence Shop)",
            "Permanent +20 Dwarven Metal Fortune perk from Researcher Beryl.",
            null,
        ) { p -> checkEssence(p.dwarvenExpertiseLevel, "Dwarven Expertise") },
        MiningHelperStep(
            45, MiningStage.MID, MiningHelperCategory.DRILL,
            "Buy a Sapphire-Polished Drill Engine",
            "Tip: Buying directly on AH is usually cheaper than crafting materials + forging.",
            "/ahs Sapphire-Polished Drill Engine",
        ) { p ->
            if (hasEngineAtLeast(p, 4)) AutoCheckState(true, "Drill Engine tier >= Sapphire detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            46, MiningStage.MID, MiningHelperCategory.FORGE,
            "Forge a Perfectly-Cut Fuel Tank",
            "Best-in-slot drill fuel tank (+100k fuel & Mining Speed).",
            null,
        ) { p ->
            if (hasTankAtLeast(p, 4)) AutoCheckState(true, "Perfectly-Cut Fuel Tank detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            47, MiningStage.MID, MiningHelperCategory.FORGE,
            "Forge a Blue Cheese Goblin Omelette",
            "+1 level to all HOTM perks (put on a swap drill or main drill).",
            null,
        ) { p ->
            if (hasOmelette(p, "GOBLIN_OMELETTE_BLUE_CHEESE")) AutoCheckState(true, "Blue Cheese Omelette detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            48, MiningStage.MID, MiningHelperCategory.EQUIPMENT,
            "Obtain Dwarven Handwarmers",
            "Best-in-slot Mining glove slot equipment (+30 Fortune, +45 Speed).",
            "/ahs Dwarven Handwarmers",
        ) { p ->
            if (hasAnyId(p, "DWARVEN_HANDWARMERS") || p.equipmentPieces["GLOVES"]?.skyblockId == "DWARVEN_HANDWARMERS") {
                AutoCheckState(true, "Dwarven Handwarmers detected")
            } else AutoCheckState(false, "Open /eq to auto-scan")
        },
        MiningHelperStep(
            49, MiningStage.MID, MiningHelperCategory.DRILL,
            "Buy an Amber-Polished Drill Engine",
            "Best-in-slot engine (+100 Fortune, +600 Speed)! Tip: AH is usually cheaper than forging.",
            "/ahs Amber-Polished Drill Engine",
        ) { p ->
            if (hasEngineAtLeast(p, 5)) AutoCheckState(true, "Amber-Polished Drill Engine detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            50, MiningStage.MID, MiningHelperCategory.GEMSTONES,
            "Socket Perfect Amber & Perfect Jade in Artifact of Power",
            "Fills out the speed & fortune slots on your Artifact/Relic of Power.",
            "/bz Perfect",
        ) { p ->
            val pa = p.powerAccessory
            if (pa.countGemsAtLeast("AMBER", "PERFECT") >= 1 && pa.countGemsAtLeast("JADE", "PERFECT") >= 1) {
                AutoCheckState(true, "Perfect Amber & Jade detected in Power Accessory")
            } else AutoCheckState(false)
        },
        MiningHelperStep(
            51, MiningStage.MID, MiningHelperCategory.ACCESSORY,
            "Recombobulate your Artifact of Power",
            "Upgrades rarity to Mythic for stronger gemstone stats & Magical Power.",
            "/bz Recombobulator 3000",
        ) { p ->
            if (p.powerAccessory.recombobulated) AutoCheckState(true, "Recombobulated Power Accessory detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            52, MiningStage.MID, MiningHelperCategory.PET,
            "Buy a Quick Claw for your mining pet",
            "Adds +50 Mining Fortune and +50 Mining Speed at Level 100.",
            "/ahs Quick Claw",
        ) { p ->
            if (hasPetItem(p, "QUICK_CLAW", "HEPHAESTUS_RELIC")) AutoCheckState(true, "Quick Claw / Hephaestus Relic detected")
            else AutoCheckState(false, "Open /pets to auto-scan")
        },
        MiningHelperStep(
            53, MiningStage.MID, MiningHelperCategory.ACCESSORY,
            "Obtain a Dwarven Metal Talisman",
            "Extra +15 Dwarven Metal Fortune from your Accessory Bag.",
            "/ahs Dwarven Metal Talisman",
        ) { p ->
            if (hasAnyId(p, "DWARVEN_METAL_TALISMAN")) AutoCheckState(true, "Detected in Accessory Bag")
            else AutoCheckState(false, "Open /ab to auto-scan")
        },
        MiningHelperStep(
            54, MiningStage.MID, MiningHelperCategory.SKILL,
            "Max Obsidian, Glacite, Tungsten & Umber Collections + Mining 60",
            "Unlocks all +17 collection Mining Fortune milestones and +240 base Mining 60 Fortune.",
            null,
        ) { p ->
            val needed = setOf("OBSIDIAN", "GLACITE", "TUNGSTEN", "UMBER")
            val cols = needed.count { it in p.maxedCollections }
            val m60 = p.miningLevel >= 60
            if (m60 && cols == 4) AutoCheckState(true, "Mining 60 + all 4 collections maxed")
            else if (p.miningLevel > 0 || cols > 0) AutoCheckState(false, "Mining ${p.miningLevel.coerceAtLeast(0)}/60 • Collections $cols/4")
            else AutoCheckState(false, "Open Skills & Mining Collections to scan")
        },
        MiningHelperStep(
            55, MiningStage.MID, MiningHelperCategory.TOOL,
            "Upgrade to a Will-o'-Wisp",
            "Final lantern upgrade tier (+100 Speed, +25 Fortune, +2.5 Gemstone Spread).",
            "/ahs Will-o'-Wisp",
        ) { p ->
            if (hasLanternAtLeast(p, 5)) AutoCheckState(true, "Will-o'-Wisp detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            56, MiningStage.MID, MiningHelperCategory.FORGE,
            "Forge a Pendant of Divan",
            "Best-in-slot Mining necklace equipment (+25 Fortune, +100 Speed, +0.25 ✧ in Shafts).",
            null,
        ) { p ->
            if (hasAnyId(p, "PENDANT_OF_DIVAN") || p.equipmentPieces["NECKLACE"]?.skyblockId == "PENDANT_OF_DIVAN") {
                AutoCheckState(true, "Pendant of Divan detected")
            } else AutoCheckState(false, "Open /eq to auto-scan")
        },
        MiningHelperStep(
            57, MiningStage.MID, MiningHelperCategory.EQUIPMENT,
            "Max your Pendant of Divan (Perfect Amber/Jade, Blazing, Recomb)",
            "Socket Perfect Amber & Jade, apply Blazing reforge, and Recombobulate.",
            "/bz Perfect",
        ) { p ->
            val pend = p.equipmentPieces["NECKLACE"]?.takeIf { it.skyblockId == "PENDANT_OF_DIVAN" }
            if (pend == null) AutoCheckState(false)
            else {
                val ok = pend.recombobulated && pend.reforge.equals("Blazing", true) &&
                    pend.countGemsAtLeast("AMBER", "PERFECT") >= 1 && pend.countGemsAtLeast("JADE", "PERFECT") >= 1
                if (ok) AutoCheckState(true, "Maxed Pendant of Divan detected in /eq")
                else AutoCheckState(false, "Pendant found — check Blazing/Recomb/Perfect Gems")
            }
        },

        // ═══════════════════════ STAGE 3: ENDGAME (14 steps) ═══════════════════════
        MiningHelperStep(
            58, MiningStage.END, MiningHelperCategory.SHARDS,
            "Max Freezing Spread attribute (32x Littlefoot Shards)",
            "Purchase 32 Littlefoot Shards to reach Level 10 in /am.",
            "/bz Littlefoot Shard",
        ) { p -> checkShard(p, "littlefoot", "Freezing Spread") },
        MiningHelperStep(
            59, MiningStage.END, MiningHelperCategory.FORGE,
            "Forge your 655 Drill into a Divan's Drill",
            "Best-in-slot mining drill in SkyBlock (+150 Fortune, +1,800 Speed, Divine rarity)!",
            null,
        ) { p ->
            if (p.bestDrill.skyblockId == "DIVAN_DRILL" || hasAnyId(p, "DIVAN_DRILL")) {
                AutoCheckState(true, "Divan's Drill detected!")
            } else AutoCheckState(false)
        },
        MiningHelperStep(
            60, MiningStage.END, MiningHelperCategory.GEMSTONES,
            "Socket extra Perfect Amber & Perfect Jade into Divan's Drill",
            "Fill out Divan's Drill's 2x Amber & 2x Jade gemstone slots with Perfect gems.",
            "/bz Perfect",
        ) { p ->
            if (p.bestDrill.skyblockId == "DIVAN_DRILL" &&
                p.bestDrill.countGemsAtLeast("AMBER", "PERFECT") >= 2 &&
                p.bestDrill.countGemsAtLeast("JADE", "PERFECT") >= 2
            ) AutoCheckState(true, "2x Perfect Amber & 2x Perfect Jade on Divan's Drill")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            61, MiningStage.END, MiningHelperCategory.DRILL,
            "(Optional) Apply Paleontologist V & Experience V to Drill",
            "Extra fossil chance & maxed XP enchant if going for a hypermaxed drill.",
            "/bz Paleontologist",
        ) { p ->
            val paleo = p.bestDrill.enchantments["paleontologist"] ?: 0
            val exp = p.bestDrill.enchantments["experience"] ?: 0
            if (paleo >= 5 && exp >= 5) AutoCheckState(true, "Paleontologist V & Experience V detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            62, MiningStage.END, MiningHelperCategory.SHARDS,
            "Max Ultimate DNA attribute (24x Galaxy Fish Shards)",
            "Purchase 24 Galaxy Fish Shards to max Ultimate DNA (+10 Fortune) in /am.",
            "/bz Galaxy Fish Shard",
        ) { p -> checkShard(p, "galaxy_fish", "Ultimate DNA") },
        MiningHelperStep(
            63, MiningStage.END, MiningHelperCategory.ARMOR,
            "Apply Divan's Powder Coatings to Armor & Pendant",
            "Adds +50 Mining Fortune across all 4 Divan pieces + Pendant of Divan.",
            "/ahs Divan's Powder Coating",
        ) { p ->
            val armorCoated = divanPieces(p).count { it.powderCoated }
            val pendCoated = if (p.equipmentPieces["NECKLACE"]?.powderCoated == true) 1 else 0
            val total = armorCoated + pendCoated
            if (total >= 5) AutoCheckState(true, "5/5 Divan Armor + Pendant Powder Coated")
            else if (total > 0) AutoCheckState(false, "$total/5 Powder Coatings detected")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            64, MiningStage.END, MiningHelperCategory.FORGE,
            "Forge a Relic of Power",
            "Upgrades Artifact of Power with all gemstone slots unlocked.",
            null,
        ) { p ->
            if (p.powerAccessory.skyblockId == "RELIC_OF_POWER" || hasAnyId(p, "RELIC_OF_POWER")) {
                AutoCheckState(true, "Relic of Power detected in /ab")
            } else AutoCheckState(false)
        },
        MiningHelperStep(
            65, MiningStage.END, MiningHelperCategory.ACCESSORY,
            "Upgrade to a Glossy Mineral Talisman",
            "Top upgrade of the Mineral Talisman line (+6 Mining Fortune).",
            "/ahs Glossy Mineral Talisman",
        ) { p ->
            if (hasAnyId(p, "GLOSSY_MINERAL_TALISMAN")) AutoCheckState(true, "Detected in Accessory Bag")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            66, MiningStage.END, MiningHelperCategory.GEMSTONES,
            "Socket full Perfect Gemstones in Relic of Power",
            "Raises its rarity by +1 tier and boosts all gemstone stats inside it.",
            "/bz Perfect",
        ) { p ->
            val perf = p.powerAccessory.perfectGemCount()
            if (p.powerAccessory.skyblockId == "RELIC_OF_POWER" && perf >= 7) {
                AutoCheckState(true, "Full 7/7 Perfect Gemstones in Relic of Power")
            } else if (perf > 0) AutoCheckState(false, "$perf/7 Perfect Gemstones in Relic of Power")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            67, MiningStage.END, MiningHelperCategory.EQUIPMENT,
            "Recombobulate Dwarven Handwarmers",
            "Upgrades reforge scaling for extra Mining Fortune.",
            "/bz Recombobulator 3000",
        ) { p ->
            val gloves = p.equipmentPieces["GLOVES"]
            if (gloves?.skyblockId == "DWARVEN_HANDWARMERS" && gloves.recombobulated) {
                AutoCheckState(true, "Recombobulated Dwarven Handwarmers detected")
            } else AutoCheckState(false)
        },
        MiningHelperStep(
            68, MiningStage.END, MiningHelperCategory.EQUIPMENT,
            "Obtain Jade Belt & Sapphire Cloak (Blazing + Recomb)",
            "Endgame gemstone equipment pair with Blazing reforge & Recombobulators.",
            "/ahs Jade Belt",
        ) { p ->
            val cloak = p.equipmentPieces["CLOAK"]
            val belt = p.equipmentPieces["BELT"]
            val cloakOk = cloak?.skyblockId == "SAPPHIRE_CLOAK" && cloak.recombobulated && cloak.reforge.equals("Blazing", true)
            val beltOk = belt?.skyblockId == "JADE_BELT" && belt.recombobulated && belt.reforge.equals("Blazing", true)
            if (cloakOk && beltOk) AutoCheckState(true, "Maxed Jade Belt & Sapphire Cloak detected")
            else if (cloak?.skyblockId == "SAPPHIRE_CLOAK" || belt?.skyblockId == "JADE_BELT") {
                AutoCheckState(false, "Owned — check Blazing & Recombobulator on both")
            } else AutoCheckState(false)
        },
        MiningHelperStep(
            69, MiningStage.END, MiningHelperCategory.PET,
            "Obtain a Hephaestus Relic (Scatha only!)",
            "Note: Only best-in-slot on Scatha — for all other mining pets, Quick Claw is better.",
            "/ahs Hephaestus Relic",
        ) { p ->
            val scathaHas = p.ownedMiningPets["SCATHA"]?.heldItemId == "HEPHAESTUS_RELIC" ||
                (p.activeMiningPet.petType == "SCATHA" && p.activeMiningPet.heldItemId == "HEPHAESTUS_RELIC")
            if (scathaHas) AutoCheckState(true, "Hephaestus Relic detected on Scatha")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            70, MiningStage.END, MiningHelperCategory.ACCESSORY,
            "Obtain a Speed Relic",
            "Maxed speed talisman line for extra Magical Power & stats.",
            "/ahs Speed Relic",
        ) { p ->
            if (hasAnyId(p, "SPEED_RELIC")) AutoCheckState(true, "Detected in Accessory Bag")
            else AutoCheckState(false)
        },
        MiningHelperStep(
            71, MiningStage.END, MiningHelperCategory.ACCESSORY,
            "Obtain a Magic 8 Ball",
            "Final endgame Mining accessory milestone!",
            "/ahs Magic 8 Ball",
        ) { p ->
            if (hasAnyId(p, "MAGIC_8_BALL")) AutoCheckState(true, "Detected in Accessory Bag")
            else AutoCheckState(false)
        },
    )
}
