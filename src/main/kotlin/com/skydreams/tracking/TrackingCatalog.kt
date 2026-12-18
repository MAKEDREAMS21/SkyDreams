package com.skydreams.tracking

import com.skydreams.SkydreamsMod
import com.skydreams.magicfind.CheckStatus
import com.skydreams.magicfind.LiveGearSnapshot
import com.skydreams.magicfind.MagicFindCatalog
import com.skydreams.magicfind.MagicFindCategory
import com.skydreams.magicfind.MagicFindEntry
import com.skydreams.magicfind.MagicFindIcons
import com.skydreams.magicfind.MagicFindProfile
import com.skydreams.magicfind.MagicFindProfileData
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.math.max

enum class TrackingSection(val id: String, val label: String, val breadcrumb: String, val accentColor: Int) {
    ALL("ALL", "Tracking", "Tracking › All Sources (0.27.3)", 0xFFB87BFF.toInt()),
    DIANA("DIANA", "Diana", "Tracking › Diana", 0xFF55FF7F.toInt()),
    FISHING("FISHING", "Fishing", "Tracking › Fishing (All)", 0xFF55FFFF.toInt()),
    FISHING_LAVA("FISHING_LAVA", "Lava", "Tracking › Fishing › Lava", 0xFFFF5555.toInt()),
    FISHING_WATER("FISHING_WATER", "Water", "Tracking › Fishing › Water", 0xFF5599FF.toInt()),
    COMBAT("COMBAT", "Combat", "Tracking › Combat", 0xFFFF5555.toInt()),
    MINING("MINING", "Mining", "Tracking › Mining", 0xFFFFD155.toInt()),
    FORAGING("FORAGING", "Foraging", "Tracking › Foraging", 0xFF55DD77.toInt()),
}

object TrackingCatalog {
    private const val OFFICIAL_GLYPH = "\uE077" // Hypixel's official Tracking magnifying-glass glyph
    private const val FALLBACK_GLYPH = "✦"

    @Volatile
    private var cachedSymbol: String? = null

    val SYMBOL: String
        get() {
            cachedSymbol?.let { return it }
            val hasHypixelPack = try {
                "hypixel_skyblock" in Minecraft.getInstance().resourceManager.namespaces
            } catch (_: Exception) {
                false
            }
            val sym = if (hasHypixelPack) OFFICIAL_GLYPH else FALLBACK_GLYPH
            cachedSymbol = sym
            return sym
        }

    fun refreshSymbolCache() {
        cachedSymbol = null
    }

    private val ROMAN = arrayOf("0", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")

    private val SHARDS_PER_LEVEL_BY_RARITY = mapOf(
        "COMMON" to intArrayOf(1, 3, 5, 6, 7, 8, 10, 14, 18, 24), // 96 total
        "UNCOMMON" to intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 12, 16), // 64 total
        "RARE" to intArrayOf(1, 2, 3, 3, 4, 4, 5, 6, 8, 12), // 48 total
        "EPIC" to intArrayOf(1, 1, 2, 2, 3, 3, 4, 4, 5, 7), // 32 total
        "LEGENDARY" to intArrayOf(1, 1, 1, 2, 2, 2, 3, 3, 4, 5), // 24 total
    )

    private fun roman(level: Int): String = if (level in ROMAN.indices) ROMAN[level] else level.toString()

    private fun fmt(v: Double): String = MagicFindCatalog.formatMf(v)

    /**
     * 100% Hypixel-safe: triggered ONLY by a direct human click inside /sd.
     * Closes /sd and runs ONE vanilla Hypixel search command (/bz or /ahs).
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
                .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)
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

    fun entriesFor(section: TrackingSection, includeGlobal: Boolean = true): List<MagicFindEntry> {
        val repo = TrackingRepository.current
        val profile = MagicFindProfile.data
        val live = MagicFindProfile.live
        val entries = mutableListOf<MagicFindEntry>()

        // ─── SHARDS & ATTRIBUTES (All 14 Tracking Shards from data/tracking.json) ─
        for (shard in repo.shards) {
            if (section.id !in shard.sections) continue
            entries += buildShardEntry(shard, profile)
        }

        // ─── BEACON (+0.5–3 ✦ when set to Tracking) ──────────────────────────────
        entries += buildBeaconEntry(profile)

        // ─── GEAR & ENCHANTS ─────────────────────────────────────────────────────
        if (section in setOf(TrackingSection.ALL, TrackingSection.DIANA)) {
            entries += buildGoldenFleeceEntry(profile)
        }
        if (section in setOf(TrackingSection.ALL, TrackingSection.FISHING, TrackingSection.FISHING_LAVA, TrackingSection.FISHING_WATER)) {
            entries += buildBobbinTimeEntry(live)
        }

        // ─── ACCESSORIES (Global Tracking accessories) ───────────────────────────
        entries += buildFutureCaloriesEntry(profile)
        entries += buildBeastslayersCodexEntry(profile)

        // ─── PETS (Mythic Baby Yeti & Mythic Griffin) ────────────────────────────
        if (section in setOf(TrackingSection.ALL, TrackingSection.FISHING, TrackingSection.FISHING_WATER)) {
            entries += buildMythicPetEntry(
                id = "tracking_pet_baby_yeti",
                displayName = "Baby Yeti Pet (Mythic)",
                petKey = "baby yeti",
                perkDescription = "Family Gathering: +10 $SYMBOL on Jerry's Workshop",
                maxTracking = 10.0,
                iconKey = "pet_baby_yeti",
                mythicAhId = "PET-BABY_YETI-MYTHIC",
                upgradeStoneAhId = null,
                ahSearchQuery = "Baby Yeti",
                upgradeSearchQuery = "Baby Yeti",
                ironmanGuide = "Yeti drop (Winter Fishing) + Kat Mythic upgrade",
                profile = profile,
                live = live,
            )
        }
        if (section in setOf(TrackingSection.ALL, TrackingSection.DIANA)) {
            entries += buildMythicPetEntry(
                id = "tracking_pet_griffin",
                displayName = "Griffin Pet (Mythic)",
                petKey = "griffin",
                perkDescription = "Ancient Earth: +10 $SYMBOL on Griffin Burrows",
                maxTracking = 10.0,
                iconKey = "pet_griffin",
                mythicAhId = "PET-GRIFFIN-MYTHIC",
                upgradeStoneAhId = "GRIFFIN_UPGRADE_STONE_MYTHIC",
                ahSearchQuery = "Griffin",
                upgradeSearchQuery = "Mythic Griffin Upgrade Stone",
                ironmanGuide = "Diana Shop + Craft Mythic Griffin Upgrade Stone",
                profile = profile,
                live = live,
            )
        }

        // ─── CONSUMABLES & PROFILE ───────────────────────────────────────────────
        entries += buildEndermanSlayerEntry(profile)
        entries += buildBrainFoodEntry(profile)
        entries += buildDianasBookshelfEntry(profile)
        entries += buildCelestialMasonJarEntry(profile)
        entries += buildHephaestusCakeEntry(profile)

        if (section in setOf(TrackingSection.ALL, TrackingSection.DIANA)) {
            entries += buildElusiveHunterEntry(profile)
        }
        if (section in setOf(TrackingSection.ALL, TrackingSection.FORAGING)) {
            entries += buildCenterOfForestEntry(profile)
        }
        if (section in setOf(TrackingSection.ALL, TrackingSection.MINING)) {
            entries += buildScathaInABottleEntry(profile)
        }
        if (section in setOf(TrackingSection.ALL, TrackingSection.FISHING, TrackingSection.FISHING_WATER)) {
            entries += buildBlizzardMixinEntry(profile)
        }

        return if (section == TrackingSection.ALL || includeGlobal) {
            entries
        } else {
            entries.filter { !it.isGlobal }
        }
    }

    private fun buildShardEntry(def: TrackingShardDef, profile: MagicFindProfileData): MagicFindEntry {
        val level = profile.shardLevels[def.id]
        val rarity = profile.shardRarities[def.id] ?: def.rarity
        val maxVal = def.maxLevel * def.trackingPerLevel
        val curVal = (level ?: 0) * def.trackingPerLevel
        val remaining = remainingShardsToMax(level ?: 0, def.maxLevel, rarity)
        val needSuffix = if (remaining != null && remaining > 0) " — Need $remaining shards" else ""
        val icon = MagicFindIcons.resolve("shard_${def.id}", Items.AMETHYST_SHARD, def.bzProductId.ifBlank { null })

        val status: CheckStatus
        val detail: String
        val bonusText: String

        if (def.isMultiplier) {
            val maxPct = (def.maxLevel * def.multiplierPercentPerLevel).toInt()
            val curPct = ((level ?: 0) * def.multiplierPercentPerLevel).toInt()
            when {
                !profile.shardsScanned && level == null -> {
                    status = CheckStatus.UNSCANNED
                    detail = "Open /am to scan (${def.condition})"
                    bonusText = "0% / +${maxPct}%"
                }
                level == null || level <= 0 -> {
                    status = CheckStatus.MISSING
                    detail = "Not unlocked (${def.condition})$needSuffix"
                    bonusText = "0% / +${maxPct}%"
                }
                level < def.maxLevel -> {
                    status = CheckStatus.UPGRADEABLE
                    detail = "Level $level/${def.maxLevel} (${def.condition})$needSuffix"
                    bonusText = "+${curPct}% / +${maxPct}%"
                }
                else -> {
                    status = CheckStatus.OBTAINED
                    detail = "Maxed Level ${def.maxLevel}/${def.maxLevel} (${def.condition})"
                    bonusText = "+${maxPct}% / +${maxPct}%"
                }
            }
        } else {
            when {
                !profile.shardsScanned && level == null -> {
                    status = CheckStatus.UNSCANNED
                    detail = "Open /am to scan (${def.condition})"
                    bonusText = "0 / ${fmt(maxVal)} $SYMBOL"
                }
                level == null || level <= 0 -> {
                    status = CheckStatus.MISSING
                    detail = "Not unlocked (${def.condition})$needSuffix"
                    bonusText = "0 / ${fmt(maxVal)} $SYMBOL"
                }
                level < def.maxLevel -> {
                    status = CheckStatus.UPGRADEABLE
                    detail = "Level $level/${def.maxLevel} (${def.condition})$needSuffix"
                    bonusText = "${fmt(curVal)} / ${fmt(maxVal)} $SYMBOL"
                }
                else -> {
                    status = CheckStatus.OBTAINED
                    detail = "Maxed Level ${def.maxLevel}/${def.maxLevel} (${def.condition})"
                    bonusText = "${fmt(maxVal)} / ${fmt(maxVal)} $SYMBOL"
                }
            }
        }

        val canBuyMore = status != CheckStatus.OBTAINED
        val clickHint = if (canBuyMore) {
            if (remaining != null && remaining > 0) {
                "Click to open /bz ${def.shardName} (copies $remaining to clipboard)"
            } else {
                "Click to open /bz ${def.shardName}"
            }
        } else {
            null
        }

        return MagicFindEntry(
            id = "tracking_shard_${def.id}",
            name = "${def.attributeName} (${def.shardName})",
            category = MagicFindCategory.SHARDS,
            status = status,
            detail = detail,
            bonusText = bonusText,
            currentMf = curVal,
            maxMf = maxVal,
            isGlobal = def.isGlobal,
            icon = icon,
            clickableHint = clickHint,
            onClick = if (canBuyMore) ({ openBazaarSearch(def.shardName, remaining) }) else null,
            bzProductIds = if (def.bzProductId.isNotBlank()) listOf(def.bzProductId) else emptyList(),
            upgradeQuantity = (remaining ?: 1).coerceAtLeast(1),
            ironmanGuide = def.ironmanGuide.ifBlank { "Hunt / Fuse ${def.shardName}" },
        )
    }

    private fun buildBeaconEntry(profile: MagicFindProfileData): MagicFindEntry {
        val maxVal = 3.0
        val now = System.currentTimeMillis()
        val remainingMs = profile.beaconPowerExpiresAtMs - now
        val timerActive = remainingMs > 0L
        val timerSuffix = if (timerActive) " (${MagicFindCatalog.formatDurationShort(remainingMs)} left)" else ""
        val statsVal = profile.trackingBeaconFromStats

        val curVal: Double
        val status: CheckStatus
        val detail: String

        when {
            statsVal > 0.0 -> {
                curVal = statsVal.coerceAtMost(maxVal)
                if (curVal >= maxVal - 0.01) {
                    status = CheckStatus.OBTAINED
                    detail = "Beacon V + Scorched Crystal active on Tracking$timerSuffix"
                } else {
                    status = CheckStatus.UPGRADEABLE
                    detail = "Active (+${fmt(curVal)} $SYMBOL)$timerSuffix — upgrade to Beacon V + Scorched (+3 $SYMBOL)"
                }
            }
            profile.beaconScanned && profile.trackingBeaconSelected && (timerActive || profile.beaconFuelActive) -> {
                val base = profile.beaconTier.coerceIn(0, 5) * 0.5
                val scorched = if (profile.beaconScorchedCrystal) 0.5 else 0.0
                curVal = (base + scorched).coerceAtMost(maxVal)
                if (curVal >= maxVal - 0.01) {
                    status = CheckStatus.OBTAINED
                    detail = "Beacon V + Scorched Crystal active on Tracking$timerSuffix"
                } else {
                    status = CheckStatus.UPGRADEABLE
                    detail = "Beacon ${roman(profile.beaconTier)} active$timerSuffix — upgrade to Beacon V + Scorched"
                }
            }
            profile.beaconScanned && profile.beaconMagicFindSelected && (timerActive || profile.beaconFuelActive || profile.beaconMfFromStats > 0.0) -> {
                curVal = 0.0
                status = CheckStatus.MISSING
                detail = "Beacon is set to Magic Find$timerSuffix — switch stat to Tracking for +3 $SYMBOL"
            }
            profile.trackingFlatBonusesScanned || profile.beaconScanned -> {
                curVal = 0.0
                status = CheckStatus.MISSING
                detail = if (profile.beaconPowerExpiresAtMs > 0L && !timerActive) {
                    "Beacon power expired — refuel with Scorched Power Crystal & set to Tracking"
                } else {
                    "Beacon not active on Tracking — refuel & set Beacon stat to Tracking"
                }
            }
            else -> {
                curVal = 0.0
                status = CheckStatus.UNSCANNED
                detail = "Open /stats ➜ Tracking ➜ Flat Bonuses (or click Island Beacon)"
            }
        }

        val canBuy = status != CheckStatus.OBTAINED
        return MagicFindEntry(
            id = "tracking_beacon",
            name = "Island Beacon (Tracking)",
            category = MagicFindCategory.BEACON,
            status = status,
            detail = detail,
            bonusText = "${fmt(curVal)} / ${fmt(maxVal)} $SYMBOL",
            currentMf = curVal,
            maxMf = maxVal,
            isGlobal = true,
            icon = MagicFindIcons.resolve("beacon_mf", Items.BEACON, "BEACON_5"),
            clickableHint = if (canBuy) "Click to open /bz Scorched Power Crystal" else null,
            onClick = if (canBuy) ({ openBazaarSearch("Scorched Power Crystal") }) else null,
            bzProductIds = listOf("SCORCHED_POWER_CRYSTAL"),
            ironmanGuide = "Craft Beacon V + Scorched Power Crystal (Blaze Slayer)",
        )
    }

    private fun buildGoldenFleeceEntry(profile: MagicFindProfileData): MagicFindEntry {
        val ok = profile.manualOverrides["diana_golden_fleece"] == true
        val cur = if (ok) 15.0 else 0.0
        val icon = MagicFindIcons.resolve(
            "diana_golden_fleece",
            Items.GOLD_INGOT,
            "GOLDEN_FLEECE",
            "hypixel_skyblock:item/community_center/mayor/diana/golden_fleece",
        )
        return MagicFindEntry(
            id = "tracking_golden_fleece",
            name = "Golden Fleece",
            category = MagicFindCategory.GEAR,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (ok) "Obtained — Empyrean Intuition (+15 $SYMBOL on Griffin Burrows)" else "Legendary Cloak — +15 $SYMBOL on Griffin Burrows",
            bonusText = "${fmt(cur)} / 15 $SYMBOL",
            currentMf = cur,
            maxMf = 15.0,
            isGlobal = false,
            icon = icon,
            clickableHint = if (ok) "Click to unmark" else "Left-click: /ahs Golden Fleece  |  Right-click: mark obtained",
            onClick = if (ok) ({ toggleManual("diana_golden_fleece") }) else ({ openAuctionSearch("Golden Fleece") }),
            onRightClick = if (!ok) ({ toggleManual("diana_golden_fleece") }) else null,
            ahItemIds = listOf("GOLDEN_FLEECE"),
            ironmanGuide = "Diana Mythological Ritual drop",
        )
    }

    private fun buildBobbinTimeEntry(live: LiveGearSnapshot): MagicFindEntry {
        val maxVal = 20.0
        val pieces = live.bobbinTimePieces
        val minTier = live.bobbinTimeMinTier
        val maxTier = live.bobbinTimeMaxTier
        val estVal = when {
            pieces <= 0 -> 0.0
            else -> (pieces * (minTier * 0.2).coerceAtMost(1.0) * 5.0).coerceAtMost(maxVal)
        }
        val status: CheckStatus
        val detail: String
        when {
            !live.scanned -> {
                status = CheckStatus.UNSCANNED
                detail = "Click Refresh while wearing your Fishing armor"
            }
            pieces == 0 -> {
                status = CheckStatus.MISSING
                detail = "No Bobbin' Time on equipped armor (+20 $SYMBOL max with 5 bobbers)"
            }
            pieces < 4 || minTier < 5 -> {
                status = CheckStatus.UPGRADEABLE
                detail = "$pieces/4 pieces (Tier ${roman(minTier)}–${roman(maxTier)}) — max 4/4 Bobbin' Time V"
            }
            else -> {
                status = CheckStatus.OBTAINED
                detail = "4/4 Bobbin' Time V equipped (up to +20 $SYMBOL on Sea Creatures)"
            }
        }
        val canBuy = status != CheckStatus.OBTAINED
        val neededPieces = (4 - pieces).coerceAtLeast(1)
        return MagicFindEntry(
            id = "tracking_bobbin_time",
            name = "Bobbin' Time (Armor)",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "${fmt(estVal)} / 20 $SYMBOL",
            currentMf = estVal,
            maxMf = maxVal,
            isGlobal = false,
            icon = MagicFindIcons.resolve("enchant_bobbin_time", Items.ENCHANTED_BOOK),
            clickableHint = if (canBuy) "Click to open /bz Bobbin' Time" else null,
            onClick = if (canBuy) ({ openBazaarSearch("Bobbin' Time") }) else null,
            bzProductIds = listOf("ENCHANTMENT_ULTIMATE_BOBBIN_TIME_5", "ENCHANTMENT_ULTIMATE_BOBBIN_TIME_3"),
            upgradeQuantity = neededPieces,
            ironmanGuide = "Craft from Bobbin' Scriptures (Fishing)",
        )
    }

    private fun buildFutureCaloriesEntry(profile: MagicFindProfileData): MagicFindEntry {
        val owned = "FUTURE_CALORIES" in profile.obtainedAccessoryIds ||
            "FUTURE_CALORIES_TALISMAN" in profile.obtainedAccessoryIds ||
            profile.manualOverrides["tracking_future_calories"] == true
        val status = when {
            owned -> CheckStatus.OBTAINED
            !profile.accessoriesScanned && !profile.trackingFlatBonusesScanned -> CheckStatus.UNSCANNED
            else -> CheckStatus.MISSING
        }
        val cur = if (owned) 0.5 else 0.0
        return MagicFindEntry(
            id = "tracking_future_calories",
            name = "Future Calories Talisman",
            category = MagicFindCategory.ACCESSORIES,
            status = status,
            detail = when (status) {
                CheckStatus.OBTAINED -> "Obtained in Accessory Bag (Global +0.5 $SYMBOL)"
                CheckStatus.UNSCANNED -> "Open /ab (Accessory Bag) to scan"
                else -> "Missing — Common Rift-Transferable Accessory (+0.5 $SYMBOL)"
            },
            bonusText = "${fmt(cur)} / 0.5 $SYMBOL",
            currentMf = cur,
            maxMf = 0.5,
            isGlobal = true,
            icon = MagicFindIcons.resolve("tracking_future_calories", Items.PLAYER_HEAD, "FUTURE_CALORIES"),
            clickableHint = if (!owned) "Left-click: /ahs Future Calories Talisman  |  Right-click: mark obtained" else null,
            onClick = if (!owned) ({ openAuctionSearch("Future Calories Talisman") }) else null,
            onRightClick = if (!owned) ({ toggleManual("tracking_future_calories") }) else null,
            ahItemIds = listOf("FUTURE_CALORIES"),
            ironmanGuide = "Rift — Half-Eaten Cave / Rift-Transferable",
        )
    }

    private fun buildBeastslayersCodexEntry(profile: MagicFindProfileData): MagicFindEntry {
        val owned = "BEASTSLAYERS_CODEX" in profile.obtainedAccessoryIds || profile.beastslayersCodexRarity.isNotBlank()
        val rarity = profile.beastslayersCodexRarity.uppercase()
        val cur = when (rarity) {
            "MYTHIC" -> 2.0
            "LEGENDARY" -> 1.0
            else -> 0.0
        }
        val status = when {
            rarity == "MYTHIC" -> CheckStatus.OBTAINED
            owned -> CheckStatus.UPGRADEABLE
            !profile.accessoriesScanned && !profile.trackingFlatBonusesScanned -> CheckStatus.UNSCANNED
            else -> CheckStatus.MISSING
        }
        val detail = when (status) {
            CheckStatus.OBTAINED -> "Mythic Beastslayer's Codex obtained (+2 $SYMBOL Global)"
            CheckStatus.UPGRADEABLE -> if (rarity == "LEGENDARY") {
                "Legendary (+1 $SYMBOL) — upgrade to Mythic for +2 $SYMBOL (Soulbound)"
            } else {
                "Owned (${rarity.ifBlank { "Lower Tier" }}) — upgrade to Legendary (+1) / Mythic (+2 $SYMBOL)"
            }
            CheckStatus.UNSCANNED -> "Open /ab or /stats ➜ Tracking ➜ Flat Bonuses to scan"
            CheckStatus.MISSING -> "Missing — Soulbound Accessory (Legendary +1 / Mythic +2 $SYMBOL)"
        }
        return MagicFindEntry(
            id = "tracking_beastslayers_codex",
            name = "Beastslayer's Codex",
            category = MagicFindCategory.ACCESSORIES,
            status = status,
            detail = detail,
            bonusText = "${fmt(cur)} / 2 $SYMBOL",
            currentMf = cur,
            maxMf = 2.0,
            isGlobal = true,
            icon = MagicFindIcons.resolve(
                "tracking_beastslayers_codex",
                Items.BOOK,
                "BEASTSLAYERS_CODEX",
                "hypixel_skyblock:item/uncategorized/beastslayers_codex_1",
            ),
            clickableHint = "Click to cycle rarity (None / Legendary / Mythic)",
            onClick = {
                val next = when (profile.beastslayersCodexRarity.uppercase()) {
                    "" -> "LEGENDARY"
                    "LEGENDARY" -> "MYTHIC"
                    else -> ""
                }
                profile.beastslayersCodexRarity = next
                if (next.isNotBlank()) profile.obtainedAccessoryIds.add("BEASTSLAYERS_CODEX")
                MagicFindProfile.save()
            },
            ironmanGuide = "Soulbound — Beastslayer progression (Mythic = +2 $SYMBOL)",
        )
    }

    private fun buildMythicPetEntry(
        id: String,
        displayName: String,
        petKey: String,
        perkDescription: String,
        maxTracking: Double,
        iconKey: String,
        mythicAhId: String,
        upgradeStoneAhId: String?,
        ahSearchQuery: String,
        upgradeSearchQuery: String,
        ironmanGuide: String,
        profile: MagicFindProfileData,
        live: LiveGearSnapshot,
    ): MagicFindEntry {
        val rarity = profile.ownedPetRarities.entries
            .firstOrNull { it.key.contains(petKey, ignoreCase = true) }
            ?.value?.uppercase().orEmpty()
        val hasAny = rarity.isNotBlank() ||
            profile.ownedPets.any { it.contains(petKey, ignoreCase = true) } ||
            live.activePetName.contains(petKey, ignoreCase = true)
        val manualOk = profile.manualOverrides[id] == true
        val hasMythic = rarity == "MYTHIC" || manualOk

        val status = when {
            hasMythic -> CheckStatus.OBTAINED
            hasAny -> CheckStatus.UPGRADEABLE
            !profile.petsScanned -> CheckStatus.UNSCANNED
            else -> CheckStatus.MISSING
        }
        val cur = if (hasMythic) maxTracking else 0.0
        val detail = when (status) {
            CheckStatus.OBTAINED -> "Mythic owned — $perkDescription"
            CheckStatus.UPGRADEABLE -> "Owned (${rarity.ifBlank { "Non-Mythic" }}) — upgrade to Mythic for $perkDescription"
            CheckStatus.UNSCANNED -> "Open /pets to scan — $perkDescription"
            CheckStatus.MISSING -> "Missing — $perkDescription"
        }

        val activeAhId = if (status == CheckStatus.UPGRADEABLE && upgradeStoneAhId != null) upgradeStoneAhId else mythicAhId
        val activeSearch = if (status == CheckStatus.UPGRADEABLE && upgradeStoneAhId != null) upgradeSearchQuery else ahSearchQuery

        return MagicFindEntry(
            id = id,
            name = displayName,
            category = MagicFindCategory.PETS,
            status = status,
            detail = detail,
            bonusText = "${fmt(cur)} / ${fmt(maxTracking)} $SYMBOL",
            currentMf = cur,
            maxMf = maxTracking,
            isGlobal = false,
            icon = MagicFindIcons.resolve(iconKey, Items.BONE),
            clickableHint = if (!hasMythic) "Left-click: /ahs $activeSearch  |  Right-click: mark Mythic" else "Right-click: unmark",
            onClick = if (!hasMythic) ({ openAuctionSearch(activeSearch) }) else null,
            onRightClick = { toggleManual(id) },
            ahItemIds = listOf(activeAhId),
            ironmanGuide = ironmanGuide,
        )
    }

    private fun buildEndermanSlayerEntry(profile: MagicFindProfileData): MagicFindEntry {
        val lvl = profile.endermanSlayerLevel
        val ok = lvl >= 9 || profile.manualOverrides["tracking_eman_9"] == true
        val status = when {
            ok -> CheckStatus.OBTAINED
            lvl in 0..8 -> CheckStatus.UPGRADEABLE
            profile.trackingFlatBonusesScanned -> CheckStatus.MISSING
            else -> CheckStatus.UNSCANNED
        }
        val cur = if (ok) 5.0 else 0.0
        return MagicFindEntry(
            id = "tracking_eman_9",
            name = "Enderman Slayer IX",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when (status) {
                CheckStatus.OBTAINED -> "Enderman Slayer 9 unlocked (+5 $SYMBOL Global)"
                CheckStatus.UPGRADEABLE -> "Currently Level $lvl/9 — reach Enderman Slayer 9 for +5 $SYMBOL"
                CheckStatus.UNSCANNED -> "Open /stats ➜ Tracking ➜ Flat Bonuses or Slayer menu (click to toggle)"
                CheckStatus.MISSING -> "Reach Enderman Slayer IX (9) for +5 $SYMBOL Global"
            },
            bonusText = "${fmt(cur)} / 5 $SYMBOL",
            currentMf = cur,
            maxMf = 5.0,
            isGlobal = true,
            icon = MagicFindIcons.resolve("tracking_eman_9", Items.ENDER_EYE),
            clickableHint = "Click to toggle Enderman Slayer 9",
            onClick = { toggleManual("tracking_eman_9") },
            ironmanGuide = "Grind Voidgloom Seraph to Enderman Slayer 9",
        )
    }

    private fun buildBrainFoodEntry(profile: MagicFindProfileData): MagicFindEntry {
        val eaten = profile.brainFoodConsumed
        val remaining = (5 - eaten.coerceAtLeast(0)).coerceAtLeast(0)
        val cur = eaten.coerceIn(0, 5).toDouble()
        val status = when {
            eaten >= 5 -> CheckStatus.OBTAINED
            eaten in 1..4 -> CheckStatus.UPGRADEABLE
            eaten == 0 || profile.trackingFlatBonusesScanned -> CheckStatus.MISSING
            else -> CheckStatus.UNSCANNED
        }
        val canBuy = status != CheckStatus.OBTAINED
        return MagicFindEntry(
            id = "tracking_brain_food",
            name = "Brain Food (Permanent)",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when (status) {
                CheckStatus.OBTAINED -> "5/5 consumed (+5 $SYMBOL permanent Global)"
                CheckStatus.UPGRADEABLE -> "$eaten/5 consumed — need $remaining more Brain Food"
                CheckStatus.UNSCANNED -> "Open /stats ➜ Tracking ➜ Flat Bonuses (or right-click to cycle 0–5)"
                CheckStatus.MISSING -> "0/5 consumed — eat 5 Brain Food for +5 $SYMBOL permanent"
            },
            bonusText = "${fmt(cur)} / 5 $SYMBOL",
            currentMf = cur,
            maxMf = 5.0,
            isGlobal = true,
            icon = MagicFindIcons.resolve("tracking_brain_food", Items.PLAYER_HEAD, "BRAIN_FOOD"),
            clickableHint = if (canBuy) {
                "Left-click: /bz Brain Food (copies $remaining)  |  Right-click: cycle 0–5"
            } else {
                "Right-click: cycle 0–5"
            },
            onClick = if (canBuy) ({ openBazaarSearch("Brain Food", remaining) }) else null,
            onRightClick = {
                val curLvl = if (profile.brainFoodConsumed < 0) 0 else profile.brainFoodConsumed
                profile.brainFoodConsumed = (curLvl + 1) % 6
                MagicFindProfile.save()
            },
            bzProductIds = listOf("BRAIN_FOOD"),
            ahItemIds = listOf("BRAIN_FOOD"),
            upgradeQuantity = max(1, remaining),
            ironmanGuide = "Rift / Carnivore & Vampire Drops (5 max)",
        )
    }

    private fun buildDianasBookshelfEntry(profile: MagicFindProfileData): MagicFindEntry {
        val ok = profile.dianasBookshelfConsumed || profile.manualOverrides["perm_dianas_bookshelf"] == true
        val cur = if (ok) 1.0 else 0.0
        return MagicFindEntry(
            id = "tracking_dianas_bookshelf",
            name = "Diana's Bookshelf",
            category = MagicFindCategory.CONSUMABLES,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (ok) "Permanent +1 $SYMBOL & +1 ✯ consumed" else "Permanent consumable (+1 $SYMBOL & +1 ✯ Global)",
            bonusText = "${fmt(cur)} / 1 $SYMBOL",
            currentMf = cur,
            maxMf = 1.0,
            isGlobal = true,
            icon = MagicFindIcons.resolve("perm_dianas_bookshelf", Items.BOOKSHELF, "DIANAS_BOOKSHELF"),
            clickableHint = if (ok) "Click to unmark" else "Left-click: /ahs Diana's Bookshelf  |  Right-click: mark obtained",
            onClick = if (ok) ({ toggleBookshelf(profile) }) else ({ openAuctionSearch("Diana's Bookshelf") }),
            onRightClick = if (!ok) ({ toggleBookshelf(profile) }) else null,
            ahItemIds = listOf("DIANAS_BOOKSHELF"),
            ironmanGuide = "Diana Mythological Ritual drop",
        )
    }

    private fun toggleBookshelf(profile: MagicFindProfileData) {
        val next = !(profile.dianasBookshelfConsumed || profile.manualOverrides["perm_dianas_bookshelf"] == true)
        profile.dianasBookshelfConsumed = next
        profile.manualOverrides["perm_dianas_bookshelf"] = next
        MagicFindProfile.save()
    }

    private fun buildCelestialMasonJarEntry(profile: MagicFindProfileData): MagicFindEntry {
        val ok = profile.celestialMasonJarActive || profile.manualOverrides["consumable_celestial_jar"] == true
        val cur = if (ok) 5.0 else 0.0
        return MagicFindEntry(
            id = "tracking_celestial_jar",
            name = "Celestial Mason Jar (Mixin)",
            category = MagicFindCategory.CONSUMABLES,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (ok) "Active — +5 $SYMBOL Global (36h God Potion Mixin)" else "Legendary Mixin — +5 $SYMBOL Global (36h)",
            bonusText = "${fmt(cur)} / 5 $SYMBOL",
            currentMf = cur,
            maxMf = 5.0,
            isGlobal = true,
            icon = MagicFindIcons.resolve("consumable_celestial_jar", Items.GLASS_BOTTLE, "CELESTIAL_MASON_JAR"),
            clickableHint = if (ok) "Click to unmark" else "Left-click: /bz Celestial Mason Jar  |  Right-click: mark active",
            onClick = if (ok) ({ toggleCelestialJar(profile) }) else ({ openBazaarSearch("Celestial Mason Jar") }),
            onRightClick = if (!ok) ({ toggleCelestialJar(profile) }) else null,
            bzProductIds = listOf("CELESTIAL_MASON_JAR"),
            ahItemIds = listOf("CELESTIAL_MASON_JAR"),
            ironmanGuide = "Craft / Events Shop Mixin (+5 $SYMBOL)",
        )
    }

    private fun toggleCelestialJar(profile: MagicFindProfileData) {
        val next = !(profile.celestialMasonJarActive || profile.manualOverrides["consumable_celestial_jar"] == true)
        profile.celestialMasonJarActive = next
        profile.manualOverrides["consumable_celestial_jar"] = next
        MagicFindProfile.save()
    }

    private fun buildHephaestusCakeEntry(profile: MagicFindProfileData): MagicFindEntry {
        val rem = profile.hephaestusCakeExpiresAtMs - System.currentTimeMillis()
        val active = rem > 0L
        val cur = if (active) 1.0 else 0.0
        return MagicFindEntry(
            id = "tracking_hephaestus_cake",
            name = "Hephaestus' Century Cake",
            category = MagicFindCategory.CONSUMABLES,
            status = if (active) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (active) {
                "Active (${MagicFindCatalog.formatDurationShort(rem)} left — +1 $SYMBOL Global)"
            } else {
                "Eat Hephaestus' Century Cake for +1 $SYMBOL (48h)"
            },
            bonusText = "${fmt(cur)} / 1 $SYMBOL",
            currentMf = cur,
            maxMf = 1.0,
            isGlobal = true,
            icon = MagicFindIcons.resolve("tracking_hephaestus_cake", Items.CAKE, "EPOCH_CAKE_HEPHAESTUS"),
            clickableHint = if (active) {
                "Right-click to clear 48h timer"
            } else {
                "Left-click: /ahs Hephaestus' Century Cake  |  Right-click: start 48h timer"
            },
            onClick = if (!active) ({ openAuctionSearch("Hephaestus' Century Cake") }) else null,
            onRightClick = {
                profile.hephaestusCakeExpiresAtMs = if (active) 0L else System.currentTimeMillis() + 48L * 3_600_000L
                MagicFindProfile.save()
            },
            ahItemIds = listOf("EPOCH_CAKE_HEPHAESTUS"),
            ironmanGuide = "Visit any Cake Hub (e.g. /visit prtl) for free 48h buff",
        )
    }

    private fun buildElusiveHunterEntry(profile: MagicFindProfileData): MagicFindEntry {
        val lvl = profile.elusiveHunterLevel.coerceIn(-1, 2)
        val cur = if (lvl > 0) lvl * 2.5 else 0.0
        val status = when {
            lvl >= 2 -> CheckStatus.OBTAINED
            lvl == 1 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        return MagicFindEntry(
            id = "tracking_elusive_hunter",
            name = "Elusive Hunter (Shop Perk)",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when (status) {
                CheckStatus.OBTAINED -> "Maxed Level 2/2 (+5 $SYMBOL on Griffin Burrows)"
                CheckStatus.UPGRADEABLE -> "Level 1/2 (+2.5 $SYMBOL) — upgrade to Level 2 for +5 $SYMBOL"
                else -> "Events Shop Perk (+2.5 → +5 $SYMBOL on Griffin Burrows)"
            },
            bonusText = "${fmt(cur)} / 5 $SYMBOL",
            currentMf = cur,
            maxMf = 5.0,
            isGlobal = false,
            icon = MagicFindIcons.resolve("tracking_elusive_hunter", Items.COMPASS),
            clickableHint = "Click to cycle level (0 / 1 / 2)",
            onClick = {
                val curLvl = if (profile.elusiveHunterLevel < 0) 0 else profile.elusiveHunterLevel
                profile.elusiveHunterLevel = (curLvl + 1) % 3
                MagicFindProfile.save()
            },
            ironmanGuide = "Buy Elusive Hunter II from Events Shop / Doug",
        )
    }

    private fun buildCenterOfForestEntry(profile: MagicFindProfileData): MagicFindEntry {
        val ok = profile.centerOfForestTier4 || profile.manualOverrides["tracking_cotf_4"] == true
        val cur = if (ok) 5.0 else 0.0
        return MagicFindEntry(
            id = "tracking_cotf_4",
            name = "Center of the Forest (Tier 4)",
            category = MagicFindCategory.CONSUMABLES,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (ok) "Unlocked — +5 $SYMBOL on Tree Gifts (Foraging)" else "Heart of the Forest Tier 4 perk (+5 $SYMBOL on Tree Gifts)",
            bonusText = "${fmt(cur)} / 5 $SYMBOL",
            currentMf = cur,
            maxMf = 5.0,
            isGlobal = false,
            icon = MagicFindIcons.resolve("tracking_cotf_4", Items.OAK_SAPLING),
            clickableHint = "Click to toggle (or open Heart of the Forest menu)",
            onClick = {
                val next = !ok
                profile.centerOfForestTier4 = next
                profile.manualOverrides["tracking_cotf_4"] = next
                MagicFindProfile.save()
            },
            ironmanGuide = "Unlock Center of the Forest Tier 4 (Heart of the Forest)",
        )
    }

    private fun buildScathaInABottleEntry(profile: MagicFindProfileData): MagicFindEntry {
        val ok = profile.manualOverrides["tracking_scatha_bottle"] == true
        val cur = if (ok) 20.0 else 0.0
        return MagicFindEntry(
            id = "tracking_scatha_bottle",
            name = "Scatha-in-a-Bottle (Mixin)",
            category = MagicFindCategory.CONSUMABLES,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (ok) "Active — +20 $SYMBOL on Scathas (36h Mixin)" else "Rare Mixin — +20 $SYMBOL on Scathas (Crystal Hollows)",
            bonusText = "${fmt(cur)} / 20 $SYMBOL",
            currentMf = cur,
            maxMf = 20.0,
            isGlobal = false,
            icon = MagicFindIcons.resolve(
                "tracking_scatha_bottle",
                Items.POTION,
                "SCATHA_IN_A_BOTTLE",
                "hypixel_skyblock:item/uncategorized/scatha_in_a_bottle",
            ),
            clickableHint = if (ok) "Click to unmark" else "Left-click: /ahs Scatha-in-a-Bottle  |  Right-click: mark active",
            onClick = if (ok) ({ toggleManual("tracking_scatha_bottle") }) else ({ openAuctionSearch("Scatha-in-a-Bottle") }),
            onRightClick = if (!ok) ({ toggleManual("tracking_scatha_bottle") }) else null,
            ahItemIds = listOf("SCATHA_IN_A_BOTTLE"),
            ironmanGuide = "Crystal Hollows Worm / Scatha Mixin (+20 $SYMBOL)",
        )
    }

    private fun buildBlizzardMixinEntry(profile: MagicFindProfileData): MagicFindEntry {
        val ok = profile.manualOverrides["tracking_blizzard_mixin"] == true
        val cur = if (ok) 1.0 else 0.0
        return MagicFindEntry(
            id = "tracking_blizzard_mixin",
            name = "Blizzard in a Bottle Mixin",
            category = MagicFindCategory.CONSUMABLES,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (ok) "Active — +10% Weather Tracking stats (36h Mixin)" else "Rare Mixin — +10% to Weather stats (Jerry's Workshop / Rain)",
            bonusText = if (ok) "+10% Weather" else "0% / +10% Weather",
            currentMf = cur,
            maxMf = 1.0,
            isGlobal = false,
            icon = MagicFindIcons.resolve(
                "tracking_blizzard_mixin",
                Items.SNOWBALL,
                "BLIZZARD_BOTTLE",
                "hypixel_skyblock:item/uncategorized/mixin_blizzard_in_a_bottle",
            ),
            clickableHint = if (ok) "Click to unmark" else "Left-click: /bz Blizzard in a Bottle  |  Right-click: mark active",
            onClick = if (ok) ({ toggleManual("tracking_blizzard_mixin") }) else ({ openBazaarSearch("Blizzard in a Bottle") }),
            onRightClick = if (!ok) ({ toggleManual("tracking_blizzard_mixin") }) else null,
            bzProductIds = listOf("BLIZZARD_BOTTLE"),
            ahItemIds = listOf("BLIZZARD_BOTTLE"),
            ironmanGuide = "Jerry's Workshop / Winter Event Mixin",
        )
    }

    private fun toggleManual(id: String) {
        val current = MagicFindProfile.data.manualOverrides[id] == true
        MagicFindProfile.data.manualOverrides[id] = !current
        MagicFindProfile.save()
    }
}
