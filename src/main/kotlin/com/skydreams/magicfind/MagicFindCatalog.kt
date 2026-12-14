package com.skydreams.magicfind

import kotlin.math.max

enum class MagicFindSection(val id: String, val label: String, val breadcrumb: String) {
    ALL("ALL", "Magic Find", "Magic Find › All Sources (0.27.3)"),
    FISHING("FISHING", "Fishing", "Magic Find › Fishing (All)"),
    FISHING_LAVA("FISHING_LAVA", "Lava", "Magic Find › Fishing › Lava"),
    FISHING_WATER("FISHING_WATER", "Water", "Magic Find › Fishing › Water"),
    COMBAT("COMBAT", "Combat", "Magic Find › Combat"),
    DIANA("DIANA", "Diana", "Magic Find › Diana"),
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
    UPGRADEABLE("▲", 0xFFFFD155.toInt(), "Upgradeable"),
    MISSING("✕", 0xFFFF6B6B.toInt(), "Missing"),
    UNSCANNED("?", 0xFF8C96AA.toInt(), "Not Scanned"),
}

data class MagicFindEntry(
    val id: String,
    val name: String,
    val category: MagicFindCategory,
    val status: CheckStatus,
    val detail: String,
    val bonusText: String,
    val clickableHint: String? = null,
    val onClick: (() -> Unit)? = null,
)

object MagicFindCatalog {
    private val ROMAN = arrayOf("0", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")

    private fun roman(level: Int): String = if (level in ROMAN.indices) ROMAN[level] else level.toString()

    fun entriesFor(section: MagicFindSection): List<MagicFindEntry> {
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

        // ─── BEACON (+0.5–3 ✯ in 0.27.3) ─────────────────────────────────────────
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
            entries += buildManualGearEntry(
                id = "diana_crown_avarice",
                name = "Crown of Avarice / Greed",
                detected = live.crownOfAvariceEquipped || live.crownOfGreedEquipped,
                detectedText = if (live.crownOfAvariceEquipped) "Crown of Avarice equipped (+1–10 ✯ Mythological)" else "Crown of Greed equipped (+5 ✯ Mythological)",
                missingText = "Equip Crown of Avarice (+1–10 ✯) or Crown of Greed (+5 ✯) for Diana",
                bonusText = "+1–10 ✯",
                profile = profile,
            )
            entries += buildManualGearEntry(
                id = "diana_golden_fleece",
                name = "Golden Fleece (Equipment)",
                detected = false,
                detectedText = "Golden Fleece equipped",
                missingText = "Mythological Equipment (+5 ✯) — click to mark obtained",
                bonusText = "+5 ✯",
                profile = profile,
            )
            entries += buildManualGearEntry(
                id = "diana_sword_revelations",
                name = "Sword of Revelations",
                detected = live.hasSwordOfRevelations,
                detectedText = "Sword of Revelations detected in inventory",
                missingText = "Mythological Weapon (+5 ✯) — click to mark obtained",
                bonusText = "+5 ✯",
                profile = profile,
            )
        }

        if (section in setOf(MagicFindSection.ALL, MagicFindSection.COMBAT)) {
            entries += buildHabaneroEntry(live, c)
            entries += buildManualGearEntry(
                id = "combat_sorrow_helmet",
                name = "Sorrow Helmet (Ghosts)",
                detected = live.sorrowHelmetEquipped,
                detectedText = "Sorrow Helmet equipped (+5–10 ✯ on Ghosts)",
                missingText = "Sorrow Helmet gives +5–10 ✯ against Ghosts — click to mark",
                bonusText = "+5–10 ✯",
                profile = profile,
            )
            entries += buildManualGearEntry(
                id = "combat_shriveled_bracelet",
                name = "Shriveled Bracelet (Spiders)",
                detected = false,
                detectedText = "Shriveled Bracelet obtained",
                missingText = "+5 ✯ on Arachne / Broodmother / Tarantula — click to mark",
                bonusText = "+5 ✯",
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
        entries += buildActivePetEntry(section, live)

        if (section in setOf(MagicFindSection.ALL, MagicFindSection.FISHING, MagicFindSection.FISHING_WATER)) {
            entries += buildOwnedPetEntry("pet_baby_yeti", "Baby Yeti Pet (Legendary+)", "Baby Yeti", "+0.1–10 ✯ Winter SC", profile)
            entries += buildOwnedPetEntry("pet_megalodon", "Megalodon Pet", "Megalodon", "+0.1–10 ✯ Sharks", profile)
        }
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.DIANA)) {
            entries += buildOwnedPetEntry("pet_griffin", "Griffin Pet (Legendary+)", "Griffin", "+0.1–10 ✯ Mythological", profile)
            entries += buildManualProfileToggle(
                id = "pet_item_four_eyed_fish",
                name = "Four-Eyed Fish (Pet Item)",
                category = MagicFindCategory.PETS,
                bonusText = "+5 ✯",
                description = "+5 ✯ on Mythological mobs when held by Griffin",
                profile = profile,
            )
        }
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.COMBAT)) {
            entries += buildOwnedPetEntry("pet_mole", "Mole Pet (Automatons)", "Mole", "+0.1–10 ✯ Automatons", profile)
        }

        // ─── CONSUMABLES & PROFILE (Exact 0.27.3 numbers) ────────────────────────
        entries += buildBoosterCookieEntry(profile, c)
        entries += buildGodPotionEntry(profile, c)
        entries += buildCenturyCakeEntry(profile, c)
        entries += buildManualProfileToggle(
            id = "consumable_celestial_jar",
            name = "Celestial Mason Jar",
            category = MagicFindCategory.CONSUMABLES,
            bonusText = "+${formatMf(c.celestialMasonJarMf)} ✯",
            description = "Temporary consumable (+1 ✯) — click to toggle active",
            profile = profile,
        )
        entries += buildManualProfileToggle(
            id = "consumable_shuriken",
            name = "Extremely Real Shuriken",
            category = MagicFindCategory.CONSUMABLES,
            bonusText = "+${formatMf(c.extremelyRealShurikenMf)} ✯",
            description = "+5 ✯ (not shown in /stats menu) — click to toggle",
            profile = profile,
        )
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.COMBAT)) {
            entries += buildManualProfileToggle(
                id = "consumable_wolf_fur_mixin",
                name = "Wolf Fur Mixin (Slayers)",
                category = MagicFindCategory.CONSUMABLES,
                bonusText = "+${formatMf(c.wolfFurMixinMf)} ✯",
                description = "+5 ✯ on Slayer Bosses (God Pot Mixin) — click to toggle",
                profile = profile,
            )
        }
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.FISHING, MagicFindSection.FISHING_WATER)) {
            entries += buildManualProfileToggle(
                id = "doug_denture_collector",
                name = "Doug's Denture Collector",
                category = MagicFindCategory.CONSUMABLES,
                bonusText = "+1–3 ✯",
                description = "Events Shop perk (+1–3 ✯ on Sharks) — click to toggle",
                profile = profile,
            )
        }
        if (section in setOf(MagicFindSection.ALL, MagicFindSection.DIANA)) {
            entries += buildManualProfileToggle(
                id = "doug_dianas_favor",
                name = "Doug's Diana's Favor",
                category = MagicFindCategory.CONSUMABLES,
                bonusText = "+1–3 ✯",
                description = "Events Shop perk (+1–3 ✯ on Mythological) — click to toggle",
                profile = profile,
            )
        }

        // Permanent profile sources
        entries += buildCombatSkillEntry(profile, c)
        entries += buildElizabethEntry(profile, c)
        entries += buildDivineGiftConsumableEntry(profile, c)
        entries += buildManualProfileToggle(
            id = "perm_dianas_bookshelf",
            name = "Diana's Bookshelf (Permanent)",
            category = MagicFindCategory.CONSUMABLES,
            bonusText = "+${formatMf(c.dianasBookshelfMf)} ✯",
            description = "Permanent consumable (+1 Base ✯) — click to mark consumed",
            profile = profile,
        )
        entries += buildManualProfileToggle(
            id = "perm_necrons_ladder",
            name = "Necron's Ladder (Permanent)",
            category = MagicFindCategory.CONSUMABLES,
            bonusText = "+${formatMf(c.necronsLadderMf)} ✯",
            description = "Permanent consumable (+1 Base ✯) — click to mark consumed",
            profile = profile,
        )

        return entries
    }

    private fun buildShardEntry(shard: ShardDef, profile: MagicFindProfileData): MagicFindEntry {
        val maxMf = shard.maxLevel * shard.mfPerLevel
        val scannedLevel = profile.shardLevels[shard.id]

        if (scannedLevel == null) {
            val manual = profile.manualOverrides["shard_${shard.id}"] == true
            return if (manual) {
                MagicFindEntry(
                    id = "shard_${shard.id}",
                    name = "${shard.attributeName} (${shard.shardName})",
                    category = MagicFindCategory.SHARDS,
                    status = CheckStatus.OBTAINED,
                    detail = "Marked maxed manually (${shard.condition}) — open /am page to auto-scan",
                    bonusText = "+${formatMf(maxMf)} ✯",
                    onClick = { toggleManual("shard_${shard.id}") },
                )
            } else {
                MagicFindEntry(
                    id = "shard_${shard.id}",
                    name = "${shard.attributeName} (${shard.shardName})",
                    category = MagicFindCategory.SHARDS,
                    status = CheckStatus.UNSCANNED,
                    detail = "Open /am page with this shard to scan (${shard.condition})",
                    bonusText = "0 / +${formatMf(maxMf)} ✯",
                    onClick = { toggleManual("shard_${shard.id}") },
                )
            }
        }

        val currentMf = scannedLevel * shard.mfPerLevel
        val status = when {
            scannedLevel >= shard.maxLevel -> CheckStatus.OBTAINED
            scannedLevel > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        val detail = when (status) {
            CheckStatus.OBTAINED -> "Maxed Level $scannedLevel/${shard.maxLevel} (${shard.condition})"
            CheckStatus.UPGRADEABLE -> "Level $scannedLevel/${shard.maxLevel} — ${shard.maxLevel - scannedLevel} lvls left (${shard.condition})"
            else -> "Not unlocked yet (${shard.condition})"
        }
        return MagicFindEntry(
            id = "shard_${shard.id}",
            name = "${shard.attributeName} (${shard.shardName})",
            category = MagicFindCategory.SHARDS,
            status = status,
            detail = detail,
            bonusText = "+${formatMf(currentMf)} / +${formatMf(maxMf)} ✯",
        )
    }

    private fun buildBeaconEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        if (!profile.beaconScanned) {
            return MagicFindEntry(
                id = "beacon_mf",
                name = "Island Beacon (Magic Find)",
                category = MagicFindCategory.BEACON,
                status = CheckStatus.UNSCANNED,
                detail = "Open your Private Island Beacon once to check status & fuel",
                bonusText = "0 / +${formatMf(c.beaconMaxMf)} ✯",
            )
        }

        val baseMf = if (profile.beaconMagicFindSelected && profile.beaconFuelActive) {
            profile.beaconTier * c.beaconMfPerTier
        } else {
            0.0
        }
        val crystalBonus = if (profile.beaconMagicFindSelected && profile.beaconFuelActive && profile.beaconScorchedCrystal) {
            c.beaconScorchedBonus
        } else {
            0.0
        }
        val totalMf = (baseMf + crystalBonus).coerceAtMost(c.beaconMaxMf)

        val status = when {
            !profile.beaconFuelActive || !profile.beaconMagicFindSelected -> CheckStatus.MISSING
            profile.beaconTier >= c.beaconMaxTier && profile.beaconScorchedCrystal -> CheckStatus.OBTAINED
            else -> CheckStatus.UPGRADEABLE
        }
        val detail = when {
            !profile.beaconFuelActive -> "Beacon is OFF / out of fuel (Tier ${roman(profile.beaconTier)})"
            !profile.beaconMagicFindSelected -> "Beacon is ON, but NOT set to Magic Find"
            profile.beaconTier < c.beaconMaxTier -> "Active Tier ${roman(profile.beaconTier)}/${c.beaconMaxTier} — upgrade to Beacon V"
            !profile.beaconScorchedCrystal -> "Active Beacon V (+2.5 ✯) — add Scorched Power Crystal for +3 ✯ max"
            else -> "Active Beacon V + Scorched Power Crystal (Maxed!)"
        }
        return MagicFindEntry(
            id = "beacon_mf",
            name = "Island Beacon (Magic Find)",
            category = MagicFindCategory.BEACON,
            status = status,
            detail = detail,
            bonusText = "+${formatMf(totalMf)} / +${formatMf(c.beaconMaxMf)} ✯",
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
                bonusText = "0 / +${formatMf(maxMf)} ✯",
            )
        }
        if (rodName.isBlank()) {
            return MagicFindEntry(
                id = id,
                name = name,
                category = MagicFindCategory.GEAR,
                status = CheckStatus.MISSING,
                detail = "No matching rod in inventory ($expectedRodHint)",
                bonusText = "0 / +${formatMf(maxMf)} ✯",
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
        return MagicFindEntry(
            id = id,
            name = name,
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "+${formatMf(curMf)} / +${formatMf(maxMf)} ✯",
        )
    }

    private fun buildWeaponLootingEntry(
        section: MagicFindSection,
        live: LiveGearSnapshot,
        c: MagicFindConstants,
    ): MagicFindEntry {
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
        return MagicFindEntry(
            id = "weapon_looting",
            name = "Weapon — Looting (I–${roman(maxLvl)})",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "+${formatMf(curMf)} / +${formatMf(maxMf)} ✯",
        )
    }

    private fun buildMagmaLordEntry(live: LiveGearSnapshot, c: MagicFindConstants): MagicFindEntry {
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
        return MagicFindEntry(
            id = "armor_magma_lord",
            name = "Magma Lord Armor",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "+${formatMf(curMf)} / +${formatMf(maxMf)} ✯",
        )
    }

    private fun buildBobbinTimeEntry(live: LiveGearSnapshot, c: MagicFindConstants): MagicFindEntry {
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
        return MagicFindEntry(
            id = "armor_bobbin_time",
            name = "Bobbin' Time (Sea Creatures)",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "Up to +${formatMf(c.bobbinTimeMaxMf)} ✯",
        )
    }

    private fun buildHabaneroEntry(live: LiveGearSnapshot, c: MagicFindConstants): MagicFindEntry {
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
        return MagicFindEntry(
            id = "armor_habanero",
            name = "Habanero Tactics (Slayers)",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = detail,
            bonusText = "Up to +${formatMf(c.habaneroTacticsMaxMf)} ✯",
        )
    }

    private fun buildDaedalusEntry(live: LiveGearSnapshot): MagicFindEntry {
        val status = when {
            !live.scanned -> CheckStatus.UNSCANNED
            live.hasDaedalusBlade -> CheckStatus.OBTAINED
            else -> CheckStatus.MISSING
        }
        return MagicFindEntry(
            id = "diana_daedalus",
            name = "Daedalus Blade (Fragged)",
            category = MagicFindCategory.GEAR,
            status = status,
            detail = when (status) {
                CheckStatus.OBTAINED -> "${live.daedalusName} detected (+0.1–46 ✯ on Mythological)"
                CheckStatus.MISSING -> "No Daedalus Blade in inventory (+0.1–46 ✯ on Mythological)"
                else -> "Join a world to scan inventory"
            },
            bonusText = "+0.1–46 ✯",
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
        )

        if (!profile.accessoriesScanned) {
            val manual = profile.manualOverrides["acc_${line.id}"] == true
            return if (manual) {
                MagicFindEntry(
                    id = "acc_${line.id}",
                    name = line.name,
                    category = MagicFindCategory.ACCESSORIES,
                    status = CheckStatus.OBTAINED,
                    detail = "Marked obtained manually (${line.condition}) — open /ab to auto-scan",
                    bonusText = "+${formatMf(maxTier.magicFind)} ✯",
                    onClick = { toggleManual("acc_${line.id}") },
                )
            } else {
                MagicFindEntry(
                    id = "acc_${line.id}",
                    name = line.name,
                    category = MagicFindCategory.ACCESSORIES,
                    status = CheckStatus.UNSCANNED,
                    detail = "Open Accessory Bag (/ab) pages to scan (${line.condition})",
                    bonusText = "0 / +${formatMf(maxTier.magicFind)} ✯",
                    onClick = { toggleManual("acc_${line.id}") },
                )
            }
        }

        // Find highest tier obtained in this accessory line
        val ownedTier = line.tiers.lastOrNull { it.skyblockId in profile.obtainedAccessoryIds }
        val status = when {
            ownedTier == null -> CheckStatus.MISSING
            ownedTier.skyblockId == maxTier.skyblockId -> CheckStatus.OBTAINED
            else -> CheckStatus.UPGRADEABLE
        }
        val curMf = ownedTier?.magicFind ?: 0.0
        val detail = when (status) {
            CheckStatus.OBTAINED -> "${ownedTier!!.name} obtained (${line.condition})"
            CheckStatus.UPGRADEABLE -> "Have ${ownedTier!!.name} (+${formatMf(curMf)} ✯) — upgrade to ${maxTier.name} (+${formatMf(maxTier.magicFind)} ✯)"
            else -> "Missing ${maxTier.name} (${line.condition})"
        }
        return MagicFindEntry(
            id = "acc_${line.id}",
            name = line.name,
            category = MagicFindCategory.ACCESSORIES,
            status = status,
            detail = detail,
            bonusText = "+${formatMf(curMf)} / +${formatMf(maxTier.magicFind)} ✯",
        )
    }

    private fun buildPetScoreEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        if (!profile.petsScanned || profile.petScore < 0) {
            return MagicFindEntry(
                id = "pet_score_mf",
                name = "Pet Score Bonus",
                category = MagicFindCategory.PETS,
                status = CheckStatus.UNSCANNED,
                detail = "Open /pets once to scan your Pet Score (500 = +13 ✯)",
                bonusText = "0 / +${formatMf(c.petScoreMaxMf)} ✯",
            )
        }
        val mf = petScoreToMagicFind(profile.petScore)
        val status = when {
            mf >= c.petScoreMaxMf -> CheckStatus.OBTAINED
            mf > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        return MagicFindEntry(
            id = "pet_score_mf",
            name = "Pet Score Bonus",
            category = MagicFindCategory.PETS,
            status = status,
            detail = "Pet Score: ${profile.petScore} (+$mf / +${formatMf(c.petScoreMaxMf)} ✯)",
            bonusText = "+$mf / +${formatMf(c.petScoreMaxMf)} ✯",
        )
    }

    private fun buildActivePetEntry(section: MagicFindSection, live: LiveGearSnapshot): MagicFindEntry {
        val pet = live.activePetName
        val status = if (!live.scanned || pet.isBlank()) CheckStatus.UNSCANNED else CheckStatus.OBTAINED
        return MagicFindEntry(
            id = "active_pet",
            name = "Active Pet (Tab)",
            category = MagicFindCategory.PETS,
            status = status,
            detail = if (pet.isNotBlank()) "Equipped: $pet" else "Enable Pet widget in /tab to display active pet",
            bonusText = pet.ifBlank { "Unknown" },
        )
    }

    private fun buildOwnedPetEntry(
        id: String,
        displayName: String,
        keyword: String,
        bonus: String,
        profile: MagicFindProfileData,
    ): MagicFindEntry {
        val owned = profile.ownedPets.any { it.contains(keyword, ignoreCase = true) } ||
            profile.manualOverrides[id] == true
        val status = when {
            owned -> CheckStatus.OBTAINED
            profile.petsScanned -> CheckStatus.MISSING
            else -> CheckStatus.UNSCANNED
        }
        val detail = when (status) {
            CheckStatus.OBTAINED -> "$displayName detected in /pets ($bonus)"
            CheckStatus.MISSING -> "Not found in scanned /pets pages ($bonus) — click to mark"
            else -> "Open /pets to scan (or click to mark owned)"
        }
        return MagicFindEntry(
            id = id,
            name = displayName,
            category = MagicFindCategory.PETS,
            status = status,
            detail = detail,
            bonusText = bonus,
            onClick = { toggleManual(id) },
        )
    }

    private fun buildBoosterCookieEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val active = profile.boosterCookieActive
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
                null -> "Auto-detected from Tab Footer or /effects (click Refresh)"
            },
            bonusText = if (active == true) "+${formatMf(c.boosterCookieMf)} ✯" else "0 / +${formatMf(c.boosterCookieMf)} ✯",
        )
    }

    private fun buildGodPotionEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val active = profile.godPotionActive
        val status = when (active) {
            true -> CheckStatus.OBTAINED
            false -> CheckStatus.MISSING
            null -> CheckStatus.UNSCANNED
        }
        return MagicFindEntry(
            id = "consumable_god_pot",
            name = "God Potion / MF Potion IV",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when (active) {
                true -> "God Potion active (+${formatMf(c.godPotionMf)} ✯)"
                false -> "God Potion is NOT active (+${formatMf(c.godPotionMf)} ✯)"
                null -> "Auto-detected from Tab Footer or /effects (click Refresh)"
            },
            bonusText = if (active == true) "+${formatMf(c.godPotionMf)} ✯" else "0 / +${formatMf(c.godPotionMf)} ✯",
        )
    }

    private fun buildCenturyCakeEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val remainingMs = profile.centuryCakeExpiresAtMs - System.currentTimeMillis()
        val active = remainingMs > 0L
        val detail = if (active) {
            val h = remainingMs / 3_600_000L
            val m = (remainingMs % 3_600_000L) / 60_000L
            "Active (${h}h ${m}m left) — click to clear"
        } else {
            "Century Cake of the Next Dungeon Floor — eat or click for 48h timer"
        }
        return MagicFindEntry(
            id = "consumable_century_cake",
            name = "Century Cake (+1 MF)",
            category = MagicFindCategory.CONSUMABLES,
            status = if (active) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = detail,
            bonusText = if (active) "+${formatMf(c.centuryCakeMf)} ✯" else "0 / +${formatMf(c.centuryCakeMf)} ✯",
            onClick = {
                profile.centuryCakeExpiresAtMs = if (active) 0L else System.currentTimeMillis() + 48L * 3_600_000L
                MagicFindProfile.save()
            },
        )
    }

    private fun buildCombatSkillEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val lvl = profile.combatLevel
        if (lvl < 0) {
            return MagicFindEntry(
                id = "profile_combat_skill",
                name = "Combat Skill (Lv 1–60)",
                category = MagicFindCategory.CONSUMABLES,
                status = CheckStatus.UNSCANNED,
                detail = "Open /skills once (or enable Skills in /tab) to scan Combat level",
                bonusText = "0 / +${formatMf(c.combatMaxMf)} ✯",
            )
        }
        val mf = (lvl.toDouble() / c.combatMaxLevel) * c.combatMaxMf
        val status = when {
            lvl >= c.combatMaxLevel -> CheckStatus.OBTAINED
            lvl > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        return MagicFindEntry(
            id = "profile_combat_skill",
            name = "Combat Skill (Lv $lvl/${c.combatMaxLevel})",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = if (lvl >= c.combatMaxLevel) "Combat LX maxed (+20 Base ✯)" else "Level $lvl/${c.combatMaxLevel} — keep leveling Combat for +20 ✯ max",
            bonusText = "+${formatMf(mf)} / +${formatMf(c.combatMaxMf)} ✯",
        )
    }

    private fun buildElizabethEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val lvl = profile.elizabethMfLevel
        val max = c.elizabethMaxLevel
        val status = when {
            lvl < 0 -> CheckStatus.UNSCANNED
            lvl >= max -> CheckStatus.OBTAINED
            lvl > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        return MagicFindEntry(
            id = "profile_elizabeth",
            name = "Elizabeth Account Upgrade",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when {
                lvl < 0 -> "Open Elizabeth's Account Upgrades (or click to set 0–$max)"
                lvl >= max -> "Account Upgrade $max/$max (Maxed!) — click to adjust"
                else -> "Account Upgrade $lvl/$max (+$lvl / +$max Base ✯) — click to adjust"
            },
            bonusText = if (lvl >= 0) "+$lvl / +$max ✯" else "Up to +$max ✯",
            onClick = {
                profile.elizabethMfLevel = if (profile.elizabethMfLevel >= max) 0 else profile.elizabethMfLevel + 1
                MagicFindProfile.save()
            },
        )
    }

    private fun buildDivineGiftConsumableEntry(profile: MagicFindProfileData, c: MagicFindConstants): MagicFindEntry {
        val count = profile.divineGiftsConsumed
        val max = c.divineGiftConsumableMax
        val status = when {
            count < 0 -> CheckStatus.UNSCANNED
            count >= max -> CheckStatus.OBTAINED
            count > 0 -> CheckStatus.UPGRADEABLE
            else -> CheckStatus.MISSING
        }
        return MagicFindEntry(
            id = "perm_divine_gift",
            name = "Divine Gift (Permanent Consumable)",
            category = MagicFindCategory.CONSUMABLES,
            status = status,
            detail = when {
                count < 0 -> "Consume up to 5 Divine Gifts (+1–5 Base ✯) — click to set 0–$max"
                count >= max -> "5/5 Divine Gifts consumed (Maxed!) — click to adjust"
                else -> "$count/$max Divine Gifts consumed — click to adjust"
            },
            bonusText = if (count >= 0) "+$count / +$max ✯" else "Up to +$max ✯",
            onClick = {
                profile.divineGiftsConsumed = if (profile.divineGiftsConsumed >= max) 0 else profile.divineGiftsConsumed + 1
                MagicFindProfile.save()
            },
        )
    }

    private fun buildManualGearEntry(
        id: String,
        name: String,
        detected: Boolean,
        detectedText: String,
        missingText: String,
        bonusText: String,
        profile: MagicFindProfileData,
    ): MagicFindEntry {
        val manual = profile.manualOverrides[id] == true
        val ok = detected || manual
        return MagicFindEntry(
            id = id,
            name = name,
            category = MagicFindCategory.GEAR,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (detected) detectedText else if (manual) "Marked obtained manually — click to clear" else missingText,
            bonusText = bonusText,
            onClick = { toggleManual(id) },
        )
    }

    private fun buildManualProfileToggle(
        id: String,
        name: String,
        category: MagicFindCategory,
        bonusText: String,
        description: String,
        profile: MagicFindProfileData,
    ): MagicFindEntry {
        val ok = profile.manualOverrides[id] == true
        return MagicFindEntry(
            id = id,
            name = name,
            category = category,
            status = if (ok) CheckStatus.OBTAINED else CheckStatus.MISSING,
            detail = if (ok) "Marked active/obtained — click to unmark" else description,
            bonusText = bonusText,
            onClick = { toggleManual(id) },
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

    private fun formatMf(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else String.format("%.1f", value)
}
