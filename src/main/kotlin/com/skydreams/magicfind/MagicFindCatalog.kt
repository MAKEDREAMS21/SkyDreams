package com.skydreams.magicfind

import com.skydreams.SkydreamsMod
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Locale
import kotlin.math.max

enum class MagicFindSection(val id: String, val label: String, val breadcrumb: String, val accentColor: Int) {
    ALL("ALL", "Magic Find", "Magic Find › All Sources (0.27.3)", 0xFF55AAFF.toInt()),
    FISHING("FISHING", "Fishing", "Magic Find › Fishing (All)", 0xFF55FFFF.toInt()),
    FISHING_LAVA("FISHING_LAVA", "Lava", "Magic Find › Fishing › Lava", 0xFFFF5555.toInt()),
    FISHING_WATER("FISHING_WATER", "Water", "Magic Find › Fishing › Water", 0xFF5599FF.toInt()),
    COMBAT("COMBAT", "Combat", "Magic Find › Combat", 0xFFFF5555.toInt()),
    DIANA("DIANA", "Diana", "Magic Find › Diana", 0xFF55FF7F.toInt()),
}

enum class MagicFindCategory(val label: String) {
    SHARDS("Shards & Attributes"),
    BEACON("Beacon"),
    GEAR("Gear & Enchants"),
    ACCESSORIES("Accessories"),
    PETS("Pets"),
    CONSUMABLES("Consumables & Profile"),
}

enum class CheckStatus(val symbol: String, val color: Int, val label: String) {
    OBTAINED("✓", 0xFF55FF7F.toInt(), "Obtained"),
    UPGRADEABLE("▲", 0xFFFFB84D.toInt(), "Upgradeable"),
    MISSING("✕", 0xFFFF5F5F.toInt(), "Missing"),
    UNSCANNED("?", 0xFF8C96AA.toInt(), "Not Scanned"),
}

data class MagicFindEntry(
    val id: String,
    val name: String,
    val category: MagicFindCategory,
    val status: CheckStatus,
    val detail: String,
    val bonusText: String,
    val currentMf: Double,
    val maxMf: Double,
    val isGlobal: Boolean,
    val icon: ItemStack,
    val clickableHint: String? = null,
    val onClick: (() -> Unit)? = null,
    val onRightClick: (() -> Unit)? = null,
    val bzProductIds: List<String> = emptyList(),
    val ahItemIds: List<String> = emptyList(),
    val upgradeQuantity: Int = 1,
    val ironmanGuide: String = "",
)

object MagicFindCatalog {
    private val ROMAN = arrayOf("0", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")

    // Exact Hypixel SkyBlock Attribute Shard costs per level (Levels 1 -> 10)
    private val SHARDS_PER_LEVEL_BY_RARITY = mapOf(
        "COMMON" to intArrayOf(1, 3, 5, 6, 7, 8, 10, 14, 18, 24), // 96 total
        "UNCOMMON" to intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 12, 16), // 64 total
        "RARE" to intArrayOf(1, 2, 3, 3, 4, 4, 5, 6, 8, 12), // 48 total
        "EPIC" to intArrayOf(1, 1, 2, 2, 3, 3, 4, 4, 5, 7), // 32 total
        "LEGENDARY" to intArrayOf(1, 1, 1, 2, 2, 2, 3, 3, 4, 5), // 24 total
    )

    private fun roman(level: Int): String = if (level in ROMAN.indices) ROMAN[level] else level.toString()

    /**
     * 100% Hypixel-safe: triggered ONLY by a direct human click inside /sd.
     * Closes /sd and executes ONE vanilla Hypixel search command (/bz or /ahs).
     * Never clicks GUI slots, never auto-fills signs, never auto-purchases.
     */
    private fun runSafeSearchCommand(
        command: String,
        chatMessage: String,
        clipboardAmount: Int? = null,
    ) {
        val client = Minecraft.getInstance()
        if (clipboardAmount != null && clipboardAmount > 0) {
            client.keyboardHandler.clipboard = clipboardAmount.toString()
        }
        client.gui.setScreen(null)
        client.gui.hud.chat.addClientSystemMessage(
            Component.literal("[${SkydreamsMod.MOD_NAME}] ")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                .append(Component.literal(chatMessage).withStyle(ChatFormatting.GRAY)),
        )
        val safeCommand = command.replace(Regex("[\\r\\n\\u0000§]"), "").trim().take(120)
        if (safeCommand.startsWith("bz ") || safeCommand.startsWith("ahs ")) {
            client.connection?.sendCommand(safeCommand)
        }
    }

    private fun openBazaarSearch(query: String, neededAmount: Int? = null) {
        val cleanQuery = query.trim()
        val msg = if (neededAmount != null && neededAmount > 0) {
            "Need $neededAmount more $cleanQuery to max (copied $neededAmount to clipboard) — running /bz $cleanQuery"
        } else {
            "Opening Bazaar search: /bz $cleanQuery"
        }
        runSafeSearchCommand("bz $cleanQuery", msg, neededAmount)
    }

    private fun openAuctionSearch(query: String) {
        val cleanQuery = query.trim()
        runSafeSearchCommand("ahs $cleanQuery", "Opening Auction House search: /ahs $cleanQuery")
    }

    private fun remainingShardsToMax(currentLevel: Int, maxLevel: Int, rarity: String?): Int? {
        if (currentLevel >= maxLevel) return 0
        val curve = SHARDS_PER_LEVEL_BY_RARITY[rarity?.uppercase()] ?: return null
        val start = currentLevel.coerceIn(0, curve.size)
        val end = maxLevel.coerceIn(start, curve.size)
        var sum = 0
        for (i in start until end) {
            sum += curve[i]
        }
        return sum
    }

    fun entriesFor(section: MagicFindSection, includeGlobal: Boolean = true): List<MagicFindEntry> {
        val repo = MagicFindRepository.current
        val c = repo.constants
        val profile = MagicFindProfile.data
        val live = MagicFindProfile.live
        val entries = mutableListOf<MagicFindEntry>()

        // ─── SHARDS (100% driven by data/magic_find.json) ────────────────────────
        for (shard in repo.shards) {
            if (section.id !in shard.sections) continue
            entries += buildShardEntry(shard, profile)
        }

        // ─── BEACON (+0.5–3 ✯ in 0.27.3 + live Power Remaining countdown) ───────
        entries += buildBeaconEntry(profile, c)

        // ─── GEAR & ENCHANTS (Looting I–VII = +2.5–25 ✯ in 0.27.3) ───────────────
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.FISHING, MagicFindSection.FISHING_LAVA)) {
            entries += buildRodLootingEntry(
                id = "lava_rod_looting",
                name = "Lava Rod — Looting",
                rodName = live.lavaRodName,
                lootingLevel = live.lavaRodLooting,
                expectedRodHint = "Magma / Inferno / Hellfire Rod",
                scanned = live.scanned,
                c = c,
                icon = MagicFindIcons.resolve(
                    "lava_rod_looting",
                    Items.BLAZE_ROD,
                    "HELLFIRE_ROD",
                    "hypixel_skyblock:item/fishing/rod/hellfire_rod",
                ),
            )
            entries += buildMagmaLordEntry(live, c)
        }

        if (section in setOf(MagicFindSection.ALL, MagicFindSection.FISHING, MagicFindSection.FISHING_WATER)) {
            entries += buildRodLootingEntry(
                id = "water_rod_looting",
                name = "Water Rod — Looting",
                rodName = live.waterRodName,
                lootingLevel = live.waterRodLooting,
                expectedRodHint = "Rod of the Sea / Yeti / Auger / Phantom Rod",
                scanned = live.scanned,
                c = c,
                icon = MagicFindIcons.resolve(
                    "water_rod_looting",
                    Items.FISHING_ROD,
                    "ROD_OF_THE_SEA",
                    "hypixel_skyblock:item/fishing/rod/rod_of_the_sea",
                ),
            )
        }

        if (section in setOf(MagicFindSection.ALL, MagicFindSection.FISHING, MagicFindSection.FISHING_LAVA, MagicFindSection.FISHING_WATER)) {
            entries += buildBobbinTimeEntry(live, c)
        }

        if (section in setOf(MagicFindSection.ALL, MagicFindSection.COMBAT, MagicFindSection.DIANA)) {
            entries += buildWeaponLootingEntry(section, live, c)
        }

        if (section in setOf(MagicFindSection.ALL, MagicFindSection.DIANA)) {
            entries += buildDaedalusEntry(live)
            entries += buildCrownOfAvariceEntry(live, profile)
            entries += buildManualGearEntry(
                id = "diana_golden_fleece",
                name = "Golden Fleece",
                detected = false,
                detectedText = "Golden Fleece equipped",
                missingText = "Mythological Equipment (+5 ✯)",
                maxMf = 5.0,
                icon = MagicFindIcons.resolve(
                    "diana_golden_fleece",
                    Items.GOLD_INGOT,
                    "GOLDEN_FLEECE",
                    "hypixel_skyblock:item/community_center/mayor/diana/golden_fleece",
                ),
                ahSearchQuery = "Golden Fleece",
                ahItemIds = listOf("GOLDEN_FLEECE"),
                ironmanGuide = "Diana Mythological Ritual drop",
                profile = profile,
            )
            // Only show Sword of Revelations if you don't already own the superior Daedalus Blade!
            if (!live.hasDaedalusBlade) {
                entries += buildManualGearEntry(
                    id = "diana_sword_revelations",
                    name = "Sword of Revelations",
                    detected = live.hasSwordOfRevelations,
                    detectedText = "Sword of Revelations detected in inventory",
                    missingText = "Mythological Weapon (+5 ✯) — superseded by Daedalus Blade",
                    maxMf = 5.0,
                    icon = MagicFindIcons.resolve(
                        "diana_sword_revelations",
                        Items.GOLDEN_SWORD,
                        "SWORD_OF_REVELATIONS",
                        "hypixel_skyblock:item/community_center/mayor/diana/sword_of_revelations",
                    ),
                    ahSearchQuery = "Sword of Revelations",
                    ahItemIds = listOf("SWORD_OF_REVELATIONS"),
                    ironmanGuide = "Craft from Mythological drops (Diana)",
                    profile = profile,
                )
            }
        }

        if (section in setOf(MagicFindSection.ALL, MagicFindSection.COMBAT)) {
            entries += buildHabaneroEntry(live, c)
            entries += buildManualGearEntry(
                id = "combat_shriveled_bracelet",
                name = "Shriveled Bracelet",
                detected = false,
                detectedText = "Shriveled Bracelet obtained",
                missingText = "+5 ✯ on Arachne / Broodmother / Tarantula",
                maxMf = 5.0,
                icon = MagicFindIcons.resolve(
                    "combat_shriveled_bracelet",
                    Items.FERMENTED_SPIDER_EYE,
                    "SHRIVELED_BRACELET",
                    "hypixel_skyblock:item/combat_1/shriveled_bracelet",
                ),
                ahSearchQuery = "Shriveled Bracelet",
                ahItemIds = listOf("SHRIVELED_BRACELET"),
                ironmanGuide = "Spider Slayer VII drop (Tarantula Broodfather)",
                profile = profile,
            )
        }

        // ─── ACCESSORIES (Real 0.27.3 MF accessory lines from data/magic_find.json) ─
        for (line in repo.accessoryLines) {
            if (section.id !in line.sections) continue
            entries += buildAccessoryLineEntry(line, profile)
        }

        // ─── PETS ────────────────────────────────────────────────────────────────
        entries += buildPetScoreEntry(profile, c)

        if (section in setOf(MagicFindSection.ALL, MagicFindSection.FISHING, MagicFindSection.FISHING_WATER)) {
            entries += buildOwnedPetEntry(
                id = "pet_baby_yeti",
                displayName = "Baby Yeti Pet",
                keyword = "Baby Yeti",
                maxMf = 10.0,
                condition = "Winter Sea Creatures",
                icon = MagicFindIcons.resolve("pet_baby_yeti", Items.SNOWBALL, "PET_BABY_YETI"),
                ahItemIds = listOf("PET-BABY_YETI-LEGENDARY", "PET-BABY_YETI-EPIC"),
                ironmanGuide = "Kill Yeti (Jerry's Workshop Winter Fishing)",
                profile = profile,
            )
            entries += buildOwnedPetEntry(
                id = "pet_megalodon",
                displayName = "Megalodon Pet",
                keyword = "Megalodon",
                maxMf = 10.0,
                condition = "Sharks",
                icon = MagicFindIcons.resolve("pet_megalodon", Items.COD, "PET_MEGALODON"),
                ahItemIds = listOf("PET-MEGALODON-LEGENDARY", "PET-MEGALODON-EPIC"),
                ironmanGuide = "Kill Great White / Tiger Sharks (Fishing Festival)",
                profile = profile,
            )
        }
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.DIANA)) {
            entries += buildOwnedPetEntry(
                id = "pet_griffin",
                displayName = "Griffin Pet",
                keyword = "Griffin",
                maxMf = 10.0,
                condition = "Mythological Mobs",
                icon = MagicFindIcons.resolve("pet_griffin", Items.FEATHER, "PET_GRIFFIN"),
                ahItemIds = listOf("PET-GRIFFIN-LEGENDARY", "PET-GRIFFIN-EPIC"),
                ironmanGuide = "Buy Common from Diana & upgrade via Mythological Ritual",
                profile = profile,
            )
            entries += buildManualProfileToggle(
                id = "pet_item_four_eyed_fish",
                name = "Four-Eyed Fish",
                category = MagicFindCategory.PETS,
                maxMf = 5.0,
                description = "+5 ✯ on Mythological mobs when held by Griffin",
                isGlobal = false,
                icon = MagicFindIcons.resolve("pet_item_four_eyed_fish", Items.TROPICAL_FISH, "FOUR_EYED_FISH"),
                ahSearchQuery = "Four-Eyed Fish",
                ahItemIds = listOf("FOUR_EYED_FISH"),
                ironmanGuide = "Diana Mythological Ritual / Burrows",
                profile = profile,
            )
        }
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.COMBAT)) {
            entries += buildOwnedPetEntry(
                id = "pet_mole",
                displayName = "Mole Pet",
                keyword = "Mole",
                maxMf = 10.0,
                condition = "Automatons",
                icon = MagicFindIcons.resolve("pet_mole", Items.IRON_SHOVEL, "PET_MOLE"),
                ahItemIds = listOf("PET-MOLE-LEGENDARY", "PET-MOLE-EPIC"),
                ironmanGuide = "Crystal Hollows Treasure Chests / Nucleus",
                profile = profile,
            )
        }

        // ─── CONSUMABLES & PROFILE (Exact 0.27.3 numbers) ────────────────────────
        entries += buildBoosterCookieEntry(profile, c)
        entries += buildGodPotionEntry(profile, c)
        entries += buildCenturyCakeEntry(profile, c)
        entries += buildManualProfileToggle(
            id = "consumable_celestial_jar",
            name = "Celestial Mason Jar",
            category = MagicFindCategory.CONSUMABLES,
            maxMf = c.celestialMasonJarMf,
            description = "Temporary consumable (+1 ✯)",
            isGlobal = true,
            icon = MagicFindIcons.resolve("consumable_celestial_jar", Items.GLASS_BOTTLE, "CELESTIAL_MASON_JAR"),
            bzSearchQuery = "Celestial Mason Jar",
            bzProductIds = listOf("CELESTIAL_MASON_JAR"),
            ironmanGuide = "Event / Carnival consumable",
            profile = profile,
        )
        entries += buildManualProfileToggle(
            id = "consumable_shuriken",
            name = "Extremely Real Shuriken",
            category = MagicFindCategory.CONSUMABLES,
            maxMf = c.extremelyRealShurikenMf,
            description = "+5 ✯ (not shown in /stats menu)",
            isGlobal = true,
            icon = MagicFindIcons.resolve(
                "consumable_shuriken",
                Items.NETHER_STAR,
                "FAKE_SHURIKEN",
                "hypixel_skyblock:item/island_relevant/rift/weapons/time_shuriken",
            ),
            bzSearchQuery = "Shuriken",
            bzProductIds = listOf("FAKE_SHURIKEN"),
            ahItemIds = listOf("FAKE_SHURIKEN"),
            ironmanGuide = "Rift Transferable (Sun Gecko / Rift)",
            profile = profile,
        )
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.COMBAT)) {
            entries += buildManualProfileToggle(
                id = "consumable_wolf_fur_mixin",
                name = "Wolf Fur Mixin",
                category = MagicFindCategory.CONSUMABLES,
                maxMf = c.wolfFurMixinMf,
                description = "+5 ✯ on Slayer Bosses (God Pot Mixin)",
                isGlobal = false,
                icon = MagicFindIcons.resolve("consumable_wolf_fur_mixin", Items.BONE, "WOLF_FUR_MIXIN"),
                bzSearchQuery = "Wolf Fur Mixin",
                bzProductIds = listOf("WOLF_FUR_MIXIN"),
                ahItemIds = listOf("WOLF_FUR_MIXIN"),
                ironmanGuide = "Bartender NPC / Wolf Slayer Mixin",
                profile = profile,
            )
        }
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.FISHING, MagicFindSection.FISHING_WATER)) {
            entries += buildManualProfileToggle(
                id = "doug_denture_collector",
                name = "Doug's Denture Collector",
                category = MagicFindCategory.CONSUMABLES,
                maxMf = 3.0,
                description = "Events Shop perk (+1–3 ✯ on Sharks)",
                isGlobal = false,
                icon = MagicFindIcons.resolve("doug_denture_collector", Items.PRISMARINE_SHARD),
                ironmanGuide = "Events Shop (Doug — Fishing Festival)",
                profile = profile,
            )
        }
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.DIANA)) {
            entries += buildManualProfileToggle(
                id = "doug_dianas_favor",
                name = "Doug's Diana's Favor",
                category = MagicFindCategory.CONSUMABLES,
                maxMf = 3.0,
                description = "Events Shop perk (+1–3 ✯ on Mythological)",
                isGlobal = false,
                icon = MagicFindIcons.resolve("doug_dianas_favor", Items.GOLD_INGOT),
                ironmanGuide = "Events Shop (Doug — Diana Ritual)",
                profile = profile,
            )
        }

        // Permanent profile sources
        entries += buildCombatSkillEntry(profile, c)
        entries += buildElizabethEntry(profile, c)
        entries += buildDivineGiftConsumableEntry(profile, c)
        entries += buildManualProfileToggle(
            id = "perm_dianas_bookshelf",
            name = "Diana's Bookshelf",
            category = MagicFindCategory.CONSUMABLES,
            maxMf = c.dianasBookshelfMf,
            description = "Permanent consumable (+1 Base ✯)",
            isGlobal = true,
            icon = MagicFindIcons.resolve("perm_dianas_bookshelf", Items.BOOKSHELF, "DIANAS_BOOKSHELF"),
            ahSearchQuery = "Diana's Bookshelf",
            ahItemIds = listOf("DIANAS_BOOKSHELF"),
            ironmanGuide = "Diana Mythological Ritual rare drop",
            profile = profile,
        )
        entries += buildManualProfileToggle(
            id = "perm_necrons_ladder",
            name = "Necron's Ladder",
            category = MagicFindCategory.CONSUMABLES,
            maxMf = c.necronsLadderMf,
            description = "Permanent consumable (+1 Base ✯)",
            isGlobal = true,
            icon = MagicFindIcons.resolve("perm_necrons_ladder", Items.LADDER, "NECRONS_LADDER"),
            ahSearchQuery = "Necron's Ladder",
            ahItemIds = listOf("NECRONS_LADDER"),
            ironmanGuide = "Catacombs Floor VII / M7 rare drop",
            profile = profile,
        )

        return if (section == MagicFindSection.ALL || includeGlobal) {
            entries
        } else {
            entries.filter { !it.isGlobal }
        }
    }

    private fun buildShardEntry(shard: ShardDef, profile: MagicFindProfileData): MagicFindEntry {
        val maxMf = shard.maxLevel * shard.mfPerLevel
        val isGlobal = shard.id == "cinderbat"
        val fallbackItem = when (shard.id) {
            "lava_flame" -> Items.MAGMA_CREAM
            "giant_water_bug", "giant_isopod" -> Items.PRISMARINE_CRYSTALS
            "billygoat" -> Items.BLUE_ICE
            "minotaur" -> Items.GOLDEN_AXE
            else -> Items.AMETHYST_SHARD
        }
        val shardBzId = if (shard.id == "cinderbat") "SHARD_CINDER_BAT" else "SHARD_${shard.id.uppercase()}"
        val ironmanShardGuide = shardIronmanGuide(shard)
        val icon = MagicFindIcons.resolve("shard_${shard.id}", fallbackItem, shardBzId)
        val scannedLevel = profile.shardLevels[shard.id]
        val rarity = profile.shardRarities[shard.id]
        val displayName = "${shard.attributeName} (${shard.shardName.removeSuffix(" Shard")})"

        if (scannedLevel == null) {
            val manual = profile.manualOverrides["shard_${shard.id}"] == true
            val estQty = remainingShardsToMax(0, shard.maxLevel, rarity) ?: 32
            return if (manual) {
                MagicFindEntry(
                    id = "shard_${shard.id}",
                    name = displayName,
                    category = MagicFindCategory.SHARDS,
                    status = CheckStatus.OBTAINED,
                    detail = "Marked maxed manually (${shard.condition}) — open /am to auto-scan",
                    bonusText = "${formatMf(maxMf)} / ${formatMf(maxMf)} ✯",
                    currentMf = maxMf,
                    maxMf = maxMf,
                    isGlobal = isGlobal,
                    icon = icon,
                    clickableHint = "Right-click to unmark",
                    onRightClick = { toggleManual("shard_${shard.id}") },
                    bzProductIds = listOf(shardBzId),
                    upgradeQuantity = estQty,
                    ironmanGuide = ironmanShardGuide,
                )
            } else {
                MagicFindEntry(
                    id = "shard_${shard.id}",
                    name = displayName,
                    category = MagicFindCategory.SHARDS,
                    status = CheckStatus.UNSCANNED,
                    detail = "Open /am page with ${shard.shardName} to scan (${shard.condition})",
                    bonusText = "0 / ${formatMf(maxMf)} ✯",
                    currentMf = 0.0,
                    maxMf = maxMf,
                    isGlobal = isGlobal,
                    icon = icon,
                    clickableHint = "Left-click: /bz ${shard.shardName}  |  Right-click: mark maxed",
                    onClick = { openBazaarSearch(shard.shardName) },
                    onRightClick = { toggleManual("shard_${shard.id}") },
                    bzProductIds = listOf(shardBzId),
                    upgradeQuantity = estQty,
                    ironmanGuide = ironmanShardGuide,
                )
            }
        }

        val currentMf = scannedLevel * shard.mfPerLevel
        val status = when {
            scannedLevel >= shard.maxLevel -> CheckStatus.OBTAINED
            scannedLevel > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        val neededShards = remainingShardsToMax(scannedLevel, shard.maxLevel, rarity)
        val neededNote = if (neededShards != null && neededShards > 0) " • Need $neededShards shards" else ""
        val detail = when (status) {
            CheckStatus.OBTAINED -> "Maxed Level $scannedLevel/${shard.maxLevel} (${shard.condition})"
            CheckStatus.UPGRADEABLE -> "Level $scannedLevel/${shard.maxLevel}$neededNote (${shard.condition})"
            else -> "Not unlocked yet$neededNote (${shard.condition})"
        }
        val canBuy = status != CheckStatus.OBTAINED
        val clickHint = if (canBuy) {
            if (neededShards != null && neededShards > 0) {
                "Click to search /bz ${shard.shardName} (copies $neededShards to clipboard)"
            } else {
                "Click to search /bz ${shard.shardName}"
            }
        } else null

        return MagicFindEntry(
            id = "shard_${shard.id}",
            name = displayName,
            category = MagicFindCategory.SHARDS,
            status = status,
            detail = detail,
            bonusText = "${formatMf(currentMf)} / ${formatMf(maxMf)} ✯",
            currentMf = currentMf,
            maxMf = maxMf,
            isGlobal = isGlobal,
            icon = icon,
            clickableHint = clickHint,
            onClick = if (canBuy) ({ openBazaarSearch(shard.shardName, neededShards) }) else null,
            bzProductIds = listOf(shardBzId),
            upgradeQuantity = (neededShards ?: (shard.maxLevel - scannedLevel).coerceAtLeast(1) * 3).coerceAtLeast(1),
            ironmanGuide = ironmanShardGuide,
        )
    }

    private fun shardIronmanGuide(shard: ShardDef): String = when (shard.id) {
        "cinderbat" -> "Hunt Cinderbats (Crimson Isle / Blazing Volcano)"
        "giant_isopod" -> "Hunting / Water & Bayou Sea Creatures"
        "lava_flame" -> "Lava Fishing / Hunting (Crimson Isle)"
        "giant_water_bug" -> "Water Fishing / Hunting (Galatea / Bayou)"
        "billygoat" -> "Winter Fishing / Jerry's Workshop Hunting"
        "minotaur" -> "Hunt Minotaurs (Diana Mythological Ritual)"
        else -> "Hunt ${shard.shardName.removeSuffix(" Shard")} / Attribute Fusion (/am)"
    }

    private fun buildBeaconEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("beacon_mf", Items.BEACON, "BEACON_5")
        val now = System.currentTimeMillis()
        val hasTimer = profile.beaconPowerExpiresAtMs > 0L
        val timerRemainingMs = profile.beaconPowerExpiresAtMs - now
        val timerActive = hasTimer && timerRemainingMs > 0L

        if (!profile.beaconScanned && profile.beaconMfFromStats < 0.0) {
            return MagicFindEntry(
                id = "beacon_mf",
                name = "Island Beacon",
                category = MagicFindCategory.BEACON,
                status = CheckStatus.UNSCANNED,
                detail = "Open /stats ➜ Magic Find ➜ Flat Bonuses (or click Beacon for fuel timer)",
                bonusText = "0 / ${formatMf(c.beaconMaxMf)} ✯",
                currentMf = 0.0,
                maxMf = c.beaconMaxMf,
                isGlobal = true,
                icon = icon,
                clickableHint = "Click to search /bz Scorched Power Crystal",
                onClick = { openBazaarSearch("Scorched Power Crystal") },
                bzProductIds = listOf("SCORCHED_POWER_CRYSTAL"),
                ironmanGuide = "Forge Beacon V + Scorched Power Crystal",
            )
        }

        val fuelRunning = if (hasTimer) timerActive else (profile.beaconFuelActive || profile.beaconMfFromStats > 0.0)
        val totalMf = when {
            !fuelRunning -> 0.0
            profile.beaconMfFromStats > 0.0 -> profile.beaconMfFromStats.coerceAtMost(c.beaconMaxMf)
            profile.beaconMagicFindSelected -> {
                val base = profile.beaconTier * c.beaconMfPerTier
                val bonus = if (profile.beaconScorchedCrystal) c.beaconScorchedBonus else 0.0
                (base + bonus).coerceAtMost(c.beaconMaxMf)
            }
            else -> 0.0
        }

        val status = when {
            totalMf <= 0.0 -> CheckStatus.MISSING
            totalMf >= c.beaconMaxMf - 0.01 -> CheckStatus.OBTAINED
            else -> CheckStatus.UPGRADEABLE
        }

        val timerSuffix = if (timerActive) " (${formatDurationShort(timerRemainingMs)} left)" else ""
        val detail = when {
            hasTimer && !timerActive -> "Beacon fuel EXPIRED — refuel with Scorched Power Crystal!"
            !fuelRunning -> "Beacon is OFF / out of fuel"
            totalMf <= 0.0 -> "Beacon is ON$timerSuffix, but NOT set to Magic Find"
            totalMf >= c.beaconMaxMf - 0.01 -> "Active Beacon V + Scorched Crystal$timerSuffix (Maxed!)"
            else -> "Active (+${formatMf(totalMf)} / +${formatMf(c.beaconMaxMf)} ✯)$timerSuffix — upgrade to Beacon V + Scorched Crystal"
        }

        val needsFuel = status != CheckStatus.OBTAINED
        return MagicFindEntry(
            id = "beacon_mf",
            name = "Island Beacon",
            category = MagicFindCategory.BEACON,
            status = status,
            detail = detail,
            bonusText = "${formatMf(totalMf)} / ${formatMf(c.beaconMaxMf)} ✯",
            currentMf = totalMf,
            maxMf = c.beaconMaxMf,
            isGlobal = true,
            icon = icon,
            clickableHint = if (needsFuel) "Click to search /bz Scorched Power Crystal" else null,
            onClick = if (needsFuel) ({ openBazaarSearch("Scorched Power Crystal") }) else null,
            bzProductIds = listOf("SCORCHED_POWER_CRYSTAL"),
            ironmanGuide = "Forge Beacon V + Scorched Power Crystal",
        )
    }

    private fun buildRodLootingEntry(
        id: String,
        name: String,
        rodName: String,
        lootingLevel: Int,
        expectedRodHint: String,
        scanned: Boolean,
        c: MagicFindConstants,
        icon: ItemStack,
    ): MagicFindEntry {
        val maxLvl = c.lootingMaxLevel
        val maxMf = lootingMf(maxLvl, c)
        if (!scanned) {
            return MagicFindEntry(
                id = id,
                name = name,
                category = MagicFindCategory.GEAR,
                status = CheckStatus.UNSCANNED,
                detail = "Join a world to scan inventory ($expectedRodHint)",
                bonusText = "0 / ${formatMf(maxMf)} ✯",
                currentMf = 0.0,
                maxMf = maxMf,
                isGlobal = false,
                icon = icon,
            )
        }
        if (rodName.isBlank()) {
            return MagicFindEntry(
                id = id,
                name = name,
                category = MagicFindCategory.GEAR,
                status = CheckStatus.MISSING,
                detail = "No matching rod in inventory ($expectedRodHint)",
                bonusText = "0 / ${formatMf(maxMf)} ✯",
                currentMf = 0.0,
                maxMf = maxMf,
                isGlobal = false,
                icon = icon,
                clickableHint = "Click to search /bz Looting",
                onClick = { openBazaarSearch("Looting") },
                bzProductIds = listOf("ENCHANTMENT_LOOTING_7", "ENCHANTMENT_LOOTING_NEW_7", "ENCHANTMENT_LOOTING_5"),
                ironmanGuide = "Experiments / Dark Auction / Rare Mob Drops",
            )
        }
        val level = max(0, lootingLevel)
        val curMf = lootingMf(level, c)
        val status = when {
            level >= maxLvl -> CheckStatus.OBTAINED
            level > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        val detail = when (status) {
            CheckStatus.OBTAINED -> "$rodName — Looting ${roman(level)} (Maxed!)"
            CheckStatus.UPGRADEABLE -> "$rodName — Looting ${roman(level)} (upgradeable to Looting ${roman(maxLvl)})"
            else -> "$rodName — missing Looting enchantment"
        }
        val canUpgrade = status != CheckStatus.OBTAINED
        val lootingBz = if (level < 5) {
            listOf("ENCHANTMENT_LOOTING_5", "ENCHANTMENT_LOOTING_7")
        } else {
            listOf("ENCHANTMENT_LOOTING_7", "ENCHANTMENT_LOOTING_NEW_7", "ENCHANTMENT_LOOTING_6", "ENCHANTMENT_LOOTING_5")
        }
        return MagicFindEntry(
            id = id,
            name = name,
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "${formatMf(curMf)} / ${formatMf(maxMf)} ✯",
            currentMf = curMf,
            maxMf = maxMf,
            isGlobal = false,
            icon = icon,
            clickableHint = if (canUpgrade) "Click to search /bz Looting" else null,
            onClick = if (canUpgrade) ({ openBazaarSearch("Looting") }) else null,
            bzProductIds = lootingBz,
            ironmanGuide = "Experiments / Dark Auction / Rare Mob Drops",
        )
    }

    private fun buildWeaponLootingEntry(
        section: MagicFindSection,
        live: LiveGearSnapshot,
        c: MagicFindConstants,
    ): MagicFindEntry {
        val icon = MagicFindIcons.resolve(
            "weapon_looting",
            Items.NETHERITE_SWORD,
            "DARK_CLAYMORE",
            "hypixel_skyblock:item/uncategorized/dark_claymore",
        )
        val maxLvl = c.lootingMaxLevel
        val maxMf = lootingMf(maxLvl, c)
        val useDiana = section == MagicFindSection.DIANA && live.hasDaedalusBlade
        val weaponName = if (useDiana) live.daedalusName else live.combatWeaponName
        val looting = if (useDiana) live.daedalusLooting else live.combatLooting
        val level = max(0, looting)
        val curMf = lootingMf(level, c)
        val status = when {
            !live.scanned -> CheckStatus.UNSCANNED
            weaponName.isBlank() || level <= 0 -> CheckStatus.MISSING
            level >= maxLvl -> CheckStatus.OBTAINED
            else -> CheckStatus.UPGRADEABLE
        }
        val detail = when (status) {
            CheckStatus.OBTAINED -> "$weaponName — Looting ${roman(level)} (Maxed!)"
            CheckStatus.UPGRADEABLE -> "$weaponName — Looting ${roman(level)} (upgradeable to Looting ${roman(maxLvl)})"
            CheckStatus.MISSING -> if (weaponName.isBlank()) "No combat weapon in inventory" else "$weaponName — missing Looting"
            CheckStatus.UNSCANNED -> "Join a world to scan weapons"
        }
        val canUpgrade = status != CheckStatus.OBTAINED
        val lootingBz = if (level < 5) {
            listOf("ENCHANTMENT_LOOTING_5", "ENCHANTMENT_LOOTING_7")
        } else {
            listOf("ENCHANTMENT_LOOTING_7", "ENCHANTMENT_LOOTING_NEW_7", "ENCHANTMENT_LOOTING_6", "ENCHANTMENT_LOOTING_5")
        }
        return MagicFindEntry(
            id = "weapon_looting",
            name = "Weapon — Looting",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "${formatMf(curMf)} / ${formatMf(maxMf)} ✯",
            currentMf = curMf,
            maxMf = maxMf,
            isGlobal = false,
            icon = icon,
            clickableHint = if (canUpgrade) "Click to search /bz Looting" else null,
            onClick = if (canUpgrade) ({ openBazaarSearch("Looting") }) else null,
            bzProductIds = lootingBz,
            ironmanGuide = "Experiments / Dark Auction / Rare Mob Drops",
        )
    }

    private fun buildMagmaLordEntry(live: LiveGearSnapshot, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("armor_magma_lord", Items.NETHERITE_CHESTPLATE, "MAGMA_LORD_CHESTPLATE")
        val curMf = live.magmaLordPieces * c.magmaLordMfPerPiece
        val maxMf = 4 * c.magmaLordMfPerPiece
        val status = when {
            !live.scanned -> CheckStatus.UNSCANNED
            live.magmaLordPieces >= 4 -> CheckStatus.OBTAINED
            live.magmaLordPieces > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        val detail = when (status) {
            CheckStatus.OBTAINED -> "Full 4/4 Magma Lord Armor equipped (+10 ✯ Lava SC)"
            CheckStatus.UPGRADEABLE -> "${live.magmaLordPieces}/4 Magma Lord equipped (+2.5 ✯ per piece on Lava SC)"
            CheckStatus.MISSING -> "Equip Magma Lord Armor (+2.5–10 ✯ on Lava Sea Creatures)"
            CheckStatus.UNSCANNED -> "Join a world to scan equipped armor"
        }
        val needMore = status != CheckStatus.OBTAINED
        return MagicFindEntry(
            id = "armor_magma_lord",
            name = "Magma Lord Armor",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "${formatMf(curMf)} / ${formatMf(maxMf)} ✯",
            currentMf = curMf,
            maxMf = maxMf,
            isGlobal = false,
            icon = icon,
            clickableHint = if (needMore) "Click to search /ahs Magma Lord" else null,
            onClick = if (needMore) ({ openAuctionSearch("Magma Lord") }) else null,
            ahItemIds = listOf("MAGMA_LORD_HELMET", "MAGMA_LORD_CHESTPLATE"),
            upgradeQuantity = (4 - live.magmaLordPieces).coerceAtLeast(1),
            ironmanGuide = "Kill Lord Jawbus (Lava Fishing 45+)",
        )
    }

    private fun buildBobbinTimeEntry(live: LiveGearSnapshot, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("armor_bobbin_time", Items.ENCHANTED_BOOK, "ENCHANTED_BOOK")
        val maxMf = c.bobbinTimeMaxMf
        val curMf = (live.bobbinTimePieces * (live.bobbinTimeMaxTier.coerceIn(0, 5))).toDouble().coerceAtMost(maxMf)
        val status = when {
            !live.scanned -> CheckStatus.UNSCANNED
            live.bobbinTimePieces >= 4 && live.bobbinTimeMinTier >= 5 -> CheckStatus.OBTAINED
            live.bobbinTimePieces > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        val detail = when (status) {
            CheckStatus.OBTAINED -> "4/4 armor pieces have Bobbin' Time V (+1–20 ✯ on Sea Creatures)"
            CheckStatus.UPGRADEABLE -> "${live.bobbinTimePieces}/4 pieces (Tier ${roman(live.bobbinTimeMinTier)}–${roman(live.bobbinTimeMaxTier)}) — max is V on 4/4"
            CheckStatus.MISSING -> "Add Bobbin' Time V to fishing armor (+1–20 ✯ on Sea Creatures)"
            CheckStatus.UNSCANNED -> "Equip fishing armor to scan Bobbin' Time"
        }
        val canUpgrade = status != CheckStatus.OBTAINED
        return MagicFindEntry(
            id = "armor_bobbin_time",
            name = "Bobbin' Time",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "${formatMf(curMf)} / ${formatMf(maxMf)} ✯",
            currentMf = curMf,
            maxMf = maxMf,
            isGlobal = false,
            icon = icon,
            clickableHint = if (canUpgrade) "Click to search /bz Bobbin' Time" else null,
            onClick = if (canUpgrade) ({ openBazaarSearch("Bobbin' Time") }) else null,
            bzProductIds = listOf("ENCHANTMENT_ULTIMATE_BOBBIN_TIME_5", "ENCHANTMENT_ULTIMATE_BOBBIN_TIME_3"),
            upgradeQuantity = (4 - live.bobbinTimePieces).coerceAtLeast(1),
            ironmanGuide = "Craft from Bobbin' Scriptures (Fishing)",
        )
    }

    private fun buildHabaneroEntry(live: LiveGearSnapshot, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("armor_habanero", Items.ENCHANTED_BOOK, "ENCHANTED_BOOK")
        val maxMf = c.habaneroTacticsMaxMf
        val curMf = (live.habaneroPieces * (live.habaneroMinTier.coerceIn(0, 5))).toDouble().coerceAtMost(maxMf)
        val status = when {
            !live.scanned -> CheckStatus.UNSCANNED
            live.habaneroPieces >= 4 && live.habaneroMinTier >= 5 -> CheckStatus.OBTAINED
            live.habaneroPieces > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        val detail = when (status) {
            CheckStatus.OBTAINED -> "4/4 Habanero Tactics V (requires Smoldering Polarization)"
            CheckStatus.UPGRADEABLE -> "${live.habaneroPieces}/4 Habanero Tactics equipped (+4–20 ✯ on Slayers)"
            CheckStatus.MISSING -> "Habanero Tactics + Smoldering Polarization (+4–20 ✯ on Slayers)"
            CheckStatus.UNSCANNED -> "Equip Slayer armor to scan Habanero Tactics"
        }
        val canUpgrade = status != CheckStatus.OBTAINED
        return MagicFindEntry(
            id = "armor_habanero",
            name = "Habanero Tactics",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "${formatMf(curMf)} / ${formatMf(maxMf)} ✯",
            currentMf = curMf,
            maxMf = maxMf,
            isGlobal = false,
            icon = icon,
            clickableHint = if (canUpgrade) "Click to search /bz Habanero Tactics" else null,
            onClick = if (canUpgrade) ({ openBazaarSearch("Habanero Tactics") }) else null,
            bzProductIds = listOf("ENCHANTMENT_ULTIMATE_HABANERO_TACTICS_5", "ENCHANTMENT_ULTIMATE_HABANERO_TACTICS_4"),
            upgradeQuantity = (4 - live.habaneroPieces).coerceAtLeast(1),
            ironmanGuide = "Blaze Slayer Drops (Habanero Tactics IV/V)",
        )
    }

    private fun buildCrownOfAvariceEntry(live: LiveGearSnapshot, profile: MagicFindProfileData): MagicFindEntry {
        val icon = MagicFindIcons.resolve("diana_crown_avarice", Items.GOLDEN_HELMET, "CROWN_OF_AVARICE")
        val maxMf = 10.0

        if (live.crownOfAvariceEquipped) {
            val coins = live.crownOfAvariceCoins
            val mf = if (coins >= 0L) crownCoinsToMf(coins).toDouble() else 1.0
            val status = when {
                mf >= maxMf -> CheckStatus.OBTAINED
                mf > 0.0 -> CheckStatus.UPGRADEABLE
                else -> CheckStatus.MISSING
            }
            val coinText = if (coins >= 0L) formatCoinsShort(coins) else "?"
            val detail = when (status) {
                CheckStatus.OBTAINED -> "Crown of Avarice maxed ($coinText / 1B coins — 10/10 digits!)"
                else -> "Crown of Avarice ($coinText / 1B coins — +1 ✯ per coin digit up to 1B)"
            }
            return MagicFindEntry(
                id = "diana_crown_avarice",
                name = "Crown of Avarice",
                category = MagicFindCategory.GEAR,
                status = status,
                detail = detail,
                bonusText = "${formatMf(mf)} / 10 ✯",
                currentMf = mf,
                maxMf = maxMf,
                isGlobal = false,
                icon = icon,
                ironmanGuide = "Collect up to 1B coins on Crown of Avarice (+1 ✯ per digit)",
            )
        }

        if (live.crownOfGreedEquipped) {
            return MagicFindEntry(
                id = "diana_crown_avarice",
                name = "Crown of Avarice / Greed",
                category = MagicFindCategory.GEAR,
                status = CheckStatus.UPGRADEABLE,
                detail = "Crown of Greed detected (+5 ✯) — upgrade to Crown of Avarice (+10 ✯ at 1B)",
                bonusText = "5 / 10 ✯",
                currentMf = 5.0,
                maxMf = maxMf,
                isGlobal = false,
                icon = icon,
                clickableHint = "Click to search /ahs Crown of Avarice",
                onClick = { openAuctionSearch("Crown of Avarice") },
                ahItemIds = listOf("CROWN_OF_AVARICE"),
                ironmanGuide = "Shen's Auction / Upgrade Crown of Greed (+1B coins)",
            )
        }

        val manual = profile.manualOverrides["diana_crown_avarice"] == true
        val cur = if (manual) maxMf else 0.0
        return MagicFindEntry(
            id = "diana_crown_avarice",
            name = "Crown of Avarice / Greed",
            category = MagicFindCategory.GEAR,
            status = if (manual) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (manual) "Marked obtained manually" else "Equip or carry Crown of Avarice (+1 ✯ per coin digit up to 1B = +10 ✯)",
            bonusText = "${formatMf(cur)} / 10 ✯",
            currentMf = cur,
            maxMf = maxMf,
            isGlobal = false,
            icon = icon,
            clickableHint = if (!manual) "Left-click: /ahs Crown of Avarice  |  Right-click: mark obtained" else "Right-click to clear",
            onClick = if (!manual) ({ openAuctionSearch("Crown of Avarice") }) else null,
            onRightClick = { toggleManual("diana_crown_avarice") },
            ahItemIds = listOf("CROWN_OF_AVARICE"),
            ironmanGuide = "Shen's Auction / Upgrade Crown of Greed (+1B coins)",
        )
    }

    private fun crownCoinsToMf(coins: Long): Int {
        if (coins <= 0L) return 0
        if (coins >= 1_000_000_000L) return 10
        return coins.toString().length.coerceIn(1, 10)
    }

    private fun formatCoinsShort(coins: Long): String = when {
        coins >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", coins / 1_000_000_000.0)
        coins >= 1_000_000L -> String.format(Locale.US, "%.1fM", coins / 1_000_000.0)
        coins >= 1_000L -> String.format(Locale.US, "%.1fK", coins / 1_000.0)
        else -> coins.toString()
    }

    private fun buildDaedalusEntry(live: LiveGearSnapshot): MagicFindEntry {
        val icon = MagicFindIcons.resolve(
            "diana_daedalus",
            Items.GOLDEN_AXE,
            "DAEDALUS_AXE",
            "hypixel_skyblock:item/community_center/mayor/diana/daedalus_blade",
        )
        val status = when {
            !live.scanned -> CheckStatus.UNSCANNED
            live.hasDaedalusBlade -> CheckStatus.OBTAINED
            else -> CheckStatus.MISSING
        }
        val cur = if (live.hasDaedalusBlade) 46.0 else 0.0
        val missing = status != CheckStatus.OBTAINED
        return MagicFindEntry(
            id = "diana_daedalus",
            name = "Daedalus Blade",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = when (status) {
                CheckStatus.OBTAINED -> "${live.daedalusName} detected (+0.1–46 ✯ on Mythological)"
                CheckStatus.MISSING -> "No Daedalus Blade in inventory (+0.1–46 ✯ on Mythological)"
                else -> "Join a world to scan inventory"
            },
            bonusText = "${formatMf(cur)} / 46 ✯",
            currentMf = cur,
            maxMf = 46.0,
            isGlobal = false,
            icon = icon,
            clickableHint = if (missing) "Click to search /ahs Daedalus Blade" else null,
            onClick = if (missing) ({ openAuctionSearch("Daedalus Blade") }) else null,
            ahItemIds = listOf("DAEDALUS_AXE"),
            ironmanGuide = "Craft with Daedalus Sticks (Diana Ritual)",
        )
    }

    private fun buildAccessoryLineEntry(line: AccessoryLineDef, profile: MagicFindProfileData): MagicFindEntry {
        val maxTier = line.tiers.lastOrNull() ?: return MagicFindEntry(
            id = "acc_${line.id}",
            name = line.name,
            category = MagicFindCategory.ACCESSORIES,
            status = CheckStatus.UNSCANNED,
            detail = "No tiers configured",
            bonusText = "0 ✯",
            currentMf = 0.0,
            maxMf = 0.0,
            isGlobal = true,
            icon = ItemStack(Items.EMERALD),
        )
        val isGlobal = line.condition.equals("Global", ignoreCase = true)
        val fallbackItem = when (line.id) {
            "four_leaf_clover" -> Items.FERN
            "pulse_line" -> Items.HEART_OF_THE_SEA
            "anguish_line" -> Items.REDSTONE
            "beastslayers_codex" -> Items.BOOK
            "odgers_tooth_line" -> Items.GHAST_TEAR
            "shark_tooth_line" -> Items.PRISMARINE_SHARD
            else -> Items.WRITABLE_BOOK
        }
        val itemModel = when (line.id) {
            "four_leaf_clover" -> "hypixel_skyblock:item/uncategorized/four_leaf_clover"
            "beastslayers_codex" -> "hypixel_skyblock:item/uncategorized/beastslayers_codex_1"
            else -> null
        }
        val ironmanGuide = when (line.id) {
            "four_leaf_clover" -> "Shen's Auction (Bid with coins)"
            "pulse_line" -> "Craft from Thunder / Crimson Isle drops"
            "anguish_line" -> "Upgrade using Plasma & Sorrow from Ghosts"
            "beastslayers_codex" -> "Bestiary Milestone L (Talk to Bramass Beastslayer)"
            "odgers_tooth_line" -> "Trophy Fishing Tiers (Odger — Soulbound)"
            "shark_tooth_line" -> "Fishing Festival Sharks (Nurse -> Great White teeth)"
            "animal_grimoire_line" -> "Catacombs Floor II / Scarf's Studies / Grimoire"
            else -> "Obtain ${maxTier.name} (${line.condition})"
        }
        val icon = MagicFindIcons.resolve("acc_${line.id}", fallbackItem, maxTier.skyblockId, itemModel)

        if (!profile.accessoriesScanned && !profile.flatBonusesScanned) {
            val manual = profile.manualOverrides["acc_${line.id}"] == true
            val cur = if (manual) maxTier.magicFind else 0.0
            val ahIds = buildList {
                add(maxTier.skyblockId)
                if (line.id == "pulse_line") add("PULSE_RING")
            }
            return MagicFindEntry(
                id = "acc_${line.id}",
                name = line.name,
                category = MagicFindCategory.ACCESSORIES,
                status = if (manual) CheckStatus.OBTAINED else CheckStatus.UNSCANNED,
                detail = if (manual) "Marked obtained manually (${line.condition}) — open /ab to auto-scan"
                else "Open Accessory Bag (/ab) pages to scan (${line.condition})",
                bonusText = "${formatMf(cur)} / ${formatMf(maxTier.magicFind)} ✯",
                currentMf = cur,
                maxMf = maxTier.magicFind,
                isGlobal = isGlobal,
                icon = icon,
                clickableHint = "Left-click: /ahs ${maxTier.name}  |  Right-click: mark obtained",
                onClick = { openAuctionSearch(maxTier.name) },
                onRightClick = { toggleManual("acc_${line.id}") },
                ahItemIds = ahIds,
                ironmanGuide = ironmanGuide,
            )
        }

        val ownedTier = line.tiers.lastOrNull { it.skyblockId in profile.obtainedAccessoryIds }
        val status = when {
            ownedTier == null -> CheckStatus.MISSING
            ownedTier.skyblockId == maxTier.skyblockId -> CheckStatus.OBTAINED
            else -> CheckStatus.UPGRADEABLE
        }
        val curMf = ownedTier?.magicFind ?: 0.0
        val nextTier = if (ownedTier == null) {
            line.tiers.firstOrNull() ?: maxTier
        } else {
            val idx = line.tiers.indexOfFirst { it.skyblockId == ownedTier.skyblockId }
            line.tiers.getOrNull(idx + 1) ?: maxTier
        }
        val detail = when (status) {
            CheckStatus.OBTAINED -> "${ownedTier!!.name} obtained (${line.condition})"
            CheckStatus.UPGRADEABLE -> "Have ${ownedTier!!.name} (+${formatMf(curMf)} ✯) — upgrade to ${maxTier.name} (+${formatMf(maxTier.magicFind)} ✯)"
            else -> "Missing ${maxTier.name} (${line.condition})"
        }
        val canSearch = status != CheckStatus.OBTAINED
        val ahIds = buildList {
            add(maxTier.skyblockId)
            if (nextTier.skyblockId != maxTier.skyblockId) add(nextTier.skyblockId)
            if (line.id == "pulse_line") add("PULSE_RING")
        }
        return MagicFindEntry(
            id = "acc_${line.id}",
            name = line.name,
            category = MagicFindCategory.ACCESSORIES,
            status = status,
            detail = detail,
            bonusText = "${formatMf(curMf)} / ${formatMf(maxTier.magicFind)} ✯",
            currentMf = curMf,
            maxMf = maxTier.magicFind,
            isGlobal = isGlobal,
            icon = icon,
            clickableHint = if (canSearch) "Click to search /ahs ${nextTier.name}" else null,
            onClick = if (canSearch) ({ openAuctionSearch(nextTier.name) }) else null,
            ahItemIds = ahIds,
            ironmanGuide = ironmanGuide,
        )
    }

    private fun buildPetScoreEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("pet_score_mf", Items.BONE)
        val mfFromStats = profile.petScoreMfFromStats
        if (!profile.petsScanned && mfFromStats < 0.0) {
            return MagicFindEntry(
                id = "pet_score_mf",
                name = "Pet Score",
                category = MagicFindCategory.PETS,
                status = CheckStatus.UNSCANNED,
                detail = "Open /pets or /stats ➜ Flat Bonuses to scan (500 = +13 ✯)",
                bonusText = "0 / ${formatMf(c.petScoreMaxMf)} ✯",
                currentMf = 0.0,
                maxMf = c.petScoreMaxMf,
                isGlobal = true,
                icon = icon,
                ironmanGuide = "Collect unique high-rarity pets (500 Pet Score = +13 ✯)",
            )
        }
        val mf = if (profile.petScore >= 0) {
            petScoreToMagicFind(profile.petScore).toDouble()
        } else {
            mfFromStats.coerceAtLeast(0.0)
        }
        val status = when {
            mf >= c.petScoreMaxMf -> CheckStatus.OBTAINED
            mf > 0.0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        val detail = if (profile.petScore >= 0) {
            "Pet Score: ${profile.petScore} (+${formatMf(mf)} / +${formatMf(c.petScoreMaxMf)} ✯)"
        } else {
            "From /stats Flat Bonuses: +${formatMf(mf)} / +${formatMf(c.petScoreMaxMf)} ✯"
        }
        return MagicFindEntry(
            id = "pet_score_mf",
            name = "Pet Score",
            category = MagicFindCategory.PETS,
            status = status,
            detail = detail,
            bonusText = "${formatMf(mf)} / ${formatMf(c.petScoreMaxMf)} ✯",
            currentMf = mf,
            maxMf = c.petScoreMaxMf,
            isGlobal = true,
            icon = icon,
            ironmanGuide = "Collect unique high-rarity pets (500 Pet Score = +13 ✯)",
        )
    }

    private fun buildOwnedPetEntry(
        id: String,
        displayName: String,
        keyword: String,
        maxMf: Double,
        condition: String,
        icon: ItemStack,
        ahItemIds: List<String>,
        ironmanGuide: String,
        profile: MagicFindProfileData,
    ): MagicFindEntry {
        val owned = profile.ownedPets.any { it.contains(keyword, ignoreCase = true) } ||
            profile.manualOverrides[id] == true
        val status = when {
            owned -> CheckStatus.OBTAINED
            profile.petsScanned -> CheckStatus.MISSING
            else -> CheckStatus.UNSCANNED
        }
        val cur = if (owned) maxMf else 0.0
        val detail = when (status) {
            CheckStatus.OBTAINED -> "$displayName detected (+0.1–${formatMf(maxMf)} ✯ on $condition)"
            CheckStatus.MISSING -> "Not found in scanned /pets pages ($condition)"
            else -> "Open /pets to scan ($condition)"
        }
        return MagicFindEntry(
            id = id,
            name = displayName,
            category = MagicFindCategory.PETS,
            status = status,
            detail = detail,
            bonusText = "${formatMf(cur)} / ${formatMf(maxMf)} ✯",
            currentMf = cur,
            maxMf = maxMf,
            isGlobal = false,
            icon = icon,
            clickableHint = if (!owned) "Left-click: /ahs $keyword  |  Right-click: mark owned" else "Right-click to toggle",
            onClick = if (!owned) ({ openAuctionSearch(keyword) }) else null,
            onRightClick = { toggleManual(id) },
            ahItemIds = ahItemIds,
            ironmanGuide = ironmanGuide,
        )
    }

    private fun buildBoosterCookieEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("consumable_cookie", Items.COOKIE, "BOOSTER_COOKIE")
        val active = profile.boosterCookieActive
        val cur = if (active == true) c.boosterCookieMf else 0.0
        val status = when (active) {
            true -> CheckStatus.OBTAINED
            false -> CheckStatus.MISSING
            null -> CheckStatus.UNSCANNED
        }
        return MagicFindEntry(
            id = "consumable_cookie",
            name = "Booster Cookie",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when (active) {
                true -> "Booster Cookie active (+${formatMf(c.boosterCookieMf)} ✯)"
                false -> "Booster Cookie is NOT active"
                null -> "Auto-detected from Tab Footer, /effects, or /stats Flat Bonuses"
            },
            bonusText = "${formatMf(cur)} / ${formatMf(c.boosterCookieMf)} ✯",
            currentMf = cur,
            maxMf = c.boosterCookieMf,
            isGlobal = true,
            icon = icon,
            clickableHint = if (active != true) "Click to search /bz Booster Cookie" else null,
            onClick = if (active != true) ({ openBazaarSearch("Booster Cookie") }) else null,
            bzProductIds = listOf("BOOSTER_COOKIE"),
            ironmanGuide = "Bazaar (Ironman can buy Booster Cookies on BZ)",
        )
    }

    private fun buildGodPotionEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("consumable_god_pot", Items.POTION, "GOD_POTION_2")
        val active = profile.godPotionActive
        val cur = if (active == true) c.godPotionMf else 0.0
        val status = when (active) {
            true -> CheckStatus.OBTAINED
            false -> CheckStatus.MISSING
            null -> CheckStatus.UNSCANNED
        }
        return MagicFindEntry(
            id = "consumable_god_pot",
            name = "God Potion",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when (active) {
                true -> "God Potion / MF Potion IV active (+${formatMf(c.godPotionMf)} ✯)"
                false -> "God Potion is NOT active (+${formatMf(c.godPotionMf)} ✯)"
                null -> "Auto-detected from Tab Footer, /effects, or /stats Flat Bonuses"
            },
            bonusText = "${formatMf(cur)} / ${formatMf(c.godPotionMf)} ✯",
            currentMf = cur,
            maxMf = c.godPotionMf,
            isGlobal = true,
            icon = icon,
            clickableHint = if (active != true) "Click to search /ahs God Potion" else null,
            onClick = if (active != true) ({ openAuctionSearch("God Potion") }) else null,
            ahItemIds = listOf("GOD_POTION_2"),
            ironmanGuide = "1,500 Bits at Elizabeth's Bits Shop",
        )
    }

    private fun buildCenturyCakeEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("consumable_century_cake", Items.CAKE, "CENTURY_CAKE")
        val remainingMs = profile.centuryCakeExpiresAtMs - System.currentTimeMillis()
        val active = remainingMs > 0L
        val cur = if (active) c.centuryCakeMf else 0.0
        val detail = if (active) {
            "Active (${formatDurationShort(remainingMs)} left) — click to clear"
        } else {
            "Century Cake of the Next Dungeon Floor — eat or click for 48h timer"
        }
        return MagicFindEntry(
            id = "consumable_century_cake",
            name = "Century Cake",
            category = MagicFindCategory.CONSUMABLES,
            status = if (active) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = detail,
            bonusText = "${formatMf(cur)} / ${formatMf(c.centuryCakeMf)} ✯",
            currentMf = cur,
            maxMf = c.centuryCakeMf,
            isGlobal = true,
            icon = icon,
            clickableHint = "Click to toggle 48h timer",
            onClick = {
                profile.centuryCakeExpiresAtMs = if (active) 0L else System.currentTimeMillis() + 48L * 3_600_000L
                MagicFindProfile.save()
            },
            ironmanGuide = "Free — visit a Cake Hub island (/visit prtl) for 48h buff",
        )
    }

    private fun buildCombatSkillEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("profile_combat_skill", Items.STONE_SWORD)
        val lvl = profile.combatLevel
        val fromStats = profile.combatMfFromStats
        if (lvl < 0 && fromStats < 0.0) {
            return MagicFindEntry(
                id = "profile_combat_skill",
                name = "Combat Skill",
                category = MagicFindCategory.CONSUMABLES,
                status = CheckStatus.UNSCANNED,
                detail = "Open /skills or /stats ➜ Flat Bonuses to scan Combat level",
                bonusText = "0 / ${formatMf(c.combatMaxMf)} ✯",
                currentMf = 0.0,
                maxMf = c.combatMaxMf,
                isGlobal = true,
                icon = icon,
                ironmanGuide = "Grind Combat XP to Combat LX (60) for +20 Base ✯",
            )
        }
        val mf = if (fromStats >= 0.0) fromStats.coerceAtMost(c.combatMaxMf) else (lvl.toDouble() / c.combatMaxLevel) * c.combatMaxMf
        val status = when {
            mf >= c.combatMaxMf - 0.01 -> CheckStatus.OBTAINED
            mf > 0.0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        val detail = if (status == CheckStatus.OBTAINED) {
            "Combat LX (60) maxed (+20 Base ✯)"
        } else {
            val lvlText = if (lvl >= 0) "Level $lvl/${c.combatMaxLevel}" else "From /stats"
            "$lvlText — +${formatMf(mf)} / +${formatMf(c.combatMaxMf)} Base ✯"
        }
        return MagicFindEntry(
            id = "profile_combat_skill",
            name = "Combat Skill",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = detail,
            bonusText = "${formatMf(mf)} / ${formatMf(c.combatMaxMf)} ✯",
            currentMf = mf,
            maxMf = c.combatMaxMf,
            isGlobal = true,
            icon = icon,
            ironmanGuide = "Grind Combat XP to Combat LX (60) for +20 Base ✯",
        )
    }

    private fun buildElizabethEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve("profile_elizabeth", Items.PAPER)
        val lvl = profile.elizabethMfLevel
        val max = c.elizabethMaxLevel
        val cur = lvl.coerceAtLeast(0).toDouble()
        val status = when {
            lvl < 0 -> CheckStatus.UNSCANNED
            lvl >= max -> CheckStatus.OBTAINED
            lvl > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        return MagicFindEntry(
            id = "profile_elizabeth",
            name = "Elizabeth Upgrade",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when {
                lvl < 0 -> "Open /stats Flat Bonuses or Elizabeth (click to cycle 0–$max)"
                lvl >= max -> "Account Upgrade $max/$max (Maxed!) — click to adjust"
                else -> "Account Upgrade $lvl/$max (+$lvl / +$max Base ✯) — click to adjust"
            },
            bonusText = "${formatMf(cur)} / $max ✯",
            currentMf = cur,
            maxMf = max.toDouble(),
            isGlobal = true,
            icon = icon,
            clickableHint = "Click to cycle 0–$max",
            onClick = {
                profile.elizabethMfLevel = if (profile.elizabethMfLevel >= max) 0 else profile.elizabethMfLevel + 1
                MagicFindProfile.save()
            },
            ironmanGuide = "Free Account Upgrade at Elizabeth (Community Center)",
        )
    }

    private fun buildDivineGiftConsumableEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val icon = MagicFindIcons.resolve(
            "perm_divine_gift",
            Items.DIAMOND,
            "DIVINE_GIFT",
            "hypixel_skyblock:item/uncategorized/divine_gift",
        )
        val count = profile.divineGiftsConsumed
        val max = c.divineGiftConsumableMax
        val cur = count.coerceAtLeast(0).toDouble()
        val status = when {
            count < 0 -> CheckStatus.UNSCANNED
            count >= max -> CheckStatus.OBTAINED
            count > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        val needed = (max - count.coerceAtLeast(0)).coerceAtLeast(1)
        return MagicFindEntry(
            id = "perm_divine_gift",
            name = "Divine Gifts",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when {
                count < 0 -> "Consume 5 Divine Gifts (+1–5 Base ✯) — open /stats or click to set"
                count >= max -> "5/5 Divine Gifts consumed (Maxed!) — click to adjust"
                else -> "$count/$max Divine Gifts consumed — click to adjust"
            },
            bonusText = "${formatMf(cur)} / $max ✯",
            currentMf = cur,
            maxMf = max.toDouble(),
            isGlobal = true,
            icon = icon,
            clickableHint = if (status != CheckStatus.OBTAINED) {
                "Left-click: /bz Divine Gift (copies $needed)  |  Right-click: set 0–$max"
            } else {
                "Right-click to adjust 0–$max"
            },
            onClick = if (status != CheckStatus.OBTAINED) ({ openBazaarSearch("Divine Gift", needed) }) else null,
            onRightClick = {
                profile.divineGiftsConsumed = if (profile.divineGiftsConsumed >= max) 0 else profile.divineGiftsConsumed + 1
                MagicFindProfile.save()
            },
            bzProductIds = listOf("DIVINE_GIFT"),
            ahItemIds = listOf("DIVINE_GIFT"),
            upgradeQuantity = needed,
            ironmanGuide = "Consume 5 Divine Gifts (Jerry's Workshop / Red & White Gifts)",
        )
    }

    private fun buildManualGearEntry(
        id: String,
        name: String,
        detected: Boolean,
        detectedText: String,
        missingText: String,
        maxMf: Double,
        icon: ItemStack,
        ahSearchQuery: String,
        ahItemIds: List<String> = emptyList(),
        ironmanGuide: String = "",
        profile: MagicFindProfileData,
    ): MagicFindEntry {
        val manual = profile.manualOverrides[id] == true
        val ok = detected || manual
        val cur = if (ok) maxMf else 0.0
        return MagicFindEntry(
            id = id,
            name = name,
            category = MagicFindCategory.GEAR,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (detected) detectedText else if (manual) "Marked obtained manually" else missingText,
            bonusText = "${formatMf(cur)} / ${formatMf(maxMf)} ✯",
            currentMf = cur,
            maxMf = maxMf,
            isGlobal = false,
            icon = icon,
            clickableHint = if (!ok) "Left-click: /ahs $ahSearchQuery  |  Right-click: mark obtained" else "Right-click to clear",
            onClick = if (!ok) ({ openAuctionSearch(ahSearchQuery) }) else null,
            onRightClick = { toggleManual(id) },
            ahItemIds = ahItemIds,
            ironmanGuide = ironmanGuide,
        )
    }

    private fun buildManualProfileToggle(
        id: String,
        name: String,
        category: MagicFindCategory,
        maxMf: Double,
        description: String,
        isGlobal: Boolean,
        icon: ItemStack,
        bzSearchQuery: String? = null,
        ahSearchQuery: String? = null,
        bzProductIds: List<String> = emptyList(),
        ahItemIds: List<String> = emptyList(),
        ironmanGuide: String = "",
        profile: MagicFindProfileData,
    ): MagicFindEntry {
        val ok = profile.manualOverrides[id] == true
        val cur = if (ok) maxMf else 0.0
        val hasSearch = !ok && (bzSearchQuery != null || ahSearchQuery != null)
        val searchHint = when {
            !ok && bzSearchQuery != null -> "Left-click: /bz $bzSearchQuery  |  Right-click: mark active"
            !ok && ahSearchQuery != null -> "Left-click: /ahs $ahSearchQuery  |  Right-click: mark obtained"
            else -> "Click to toggle"
        }
        val leftAction: () -> Unit = when {
            !ok && bzSearchQuery != null -> ({ openBazaarSearch(bzSearchQuery) })
            !ok && ahSearchQuery != null -> ({ openAuctionSearch(ahSearchQuery) })
            else -> ({ toggleManual(id) })
        }
        return MagicFindEntry(
            id = id,
            name = name,
            category = category,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (ok) "Marked active/obtained" else description,
            bonusText = "${formatMf(cur)} / ${formatMf(maxMf)} ✯",
            currentMf = cur,
            maxMf = maxMf,
            isGlobal = isGlobal,
            icon = icon,
            clickableHint = searchHint,
            onClick = leftAction,
            onRightClick = if (hasSearch) ({ toggleManual(id) }) else null,
            bzProductIds = bzProductIds,
            ahItemIds = ahItemIds,
            ironmanGuide = ironmanGuide,
        )
    }

    private fun toggleManual(id: String) {
        val current = MagicFindProfile.data.manualOverrides[id] == true
        MagicFindProfile.data.manualOverrides[id] = !current
        MagicFindProfile.save()
    }

    private fun lootingMf(level: Int, c: MagicFindConstants): Double {
        if (level <= 0) return 0.0
        val table = c.lootingMfByLevel
        return if (level < table.size) table[level] else table.lastOrNull() ?: 25.0
    }

    private fun petScoreToMagicFind(score: Int): Int = when {
        score >= 500 -> 13
        score >= 450 -> 12
        score >= 400 -> 11
        score >= 350 -> 10
        score >= 325 -> 9
        score >= 300 -> 8
        score >= 275 -> 7
        score >= 250 -> 6
        score >= 225 -> 5
        score >= 175 -> 4
        score >= 130 -> 3
        score >= 100 -> 2
        score >= 10 -> 1
        else -> 0
    }

    fun formatDurationShort(ms: Long): String {
        val totalSeconds = (ms / 1_000L).coerceAtLeast(0L)
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val mins = (totalSeconds % 3_600L) / 60L
        return when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${mins}m"
            else -> "${mins}m"
        }
    }

    fun formatMf(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString()
        else String.format(Locale.US, "%.1f", value)
}
