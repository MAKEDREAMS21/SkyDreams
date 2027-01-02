package com.skydreams.slayer

/**
 * Official 2026 Hypixel SkyBlock Slayer definitions (exact HP, XP, levels, islands, minibosses & RNG drops).
 */
enum class SlayerType(
    val id: String,
    val displayName: String,
    val shortName: String,
    val primaryBossName: String,
    val bossMatchNames: List<String>,
    val maxTier: Int,
    val maxLevel: Int,
    val accentColor: Int,
    val levelThresholds: LongArray,
    val tierBaseHp: LongArray, // index 0 = T1
    val tierBaseXp: IntArray, // index 0 = T1
    val validModes: Set<String>,
    val validAreaKeywords: List<String>,
    val minibossNames: List<String>,
    val rareDrops: List<String>,
) {
    ENDERMAN(
        id = "enderman",
        displayName = "Enderman Slayer",
        shortName = "Enderman",
        primaryBossName = "Voidgloom Seraph",
        bossMatchNames = listOf("Voidgloom Seraph"),
        maxTier = 4,
        maxLevel = 9,
        accentColor = 0xFFC57BFF.toInt(),
        levelThresholds = longArrayOf(0L, 10L, 30L, 250L, 1_500L, 5_000L, 20_000L, 100_000L, 400_000L, 1_000_000L),
        tierBaseHp = longArrayOf(300_000L, 12_000_000L, 50_000_000L, 210_000_000L),
        tierBaseXp = intArrayOf(5, 25, 100, 500),
        validModes = setOf("combat_3"),
        validAreaKeywords = listOf("the end", "dragon's nest", "void sepulture", "zealot bruiser", "end"),
        minibossNames = listOf("Voidling Devotee", "Voidling Radical", "Voidcrazed Maniac"),
        rareDrops = listOf(
            "Judgement Core",
            "Exceedingly Rare Ender Artifact Upgrader",
            "Enchant Rune",
            "Ender Slayer VII",
            "Pocket Espresso Machine",
            "Smarty Pants",
            "Handy Blood Chalice",
            "Sinful Dice",
            "Endersnake Rune",
            "Summoning Eye",
            "Mana Steal",
            "Transmission Tuner",
            "Null Atom",
            "Hazmat Enderman",
            "Paragon Shard",
            "Voidgloom Shard",
            "Enderman Dye",
            "Byzantium Dye",
        ),
    ),
    WOLF(
        id = "wolf",
        displayName = "Wolf Slayer",
        shortName = "Wolf",
        primaryBossName = "Sven Packmaster",
        bossMatchNames = listOf("Sven Packmaster", "Packmaster Soul"),
        maxTier = 5,
        maxLevel = 9,
        accentColor = 0xFF7FD4FF.toInt(),
        levelThresholds = longArrayOf(0L, 10L, 30L, 250L, 1_500L, 5_000L, 20_000L, 100_000L, 400_000L, 1_000_000L),
        tierBaseHp = longArrayOf(10_000L, 500_000L, 2_500_000L, 10_000_000L, 60_000_000L),
        tierBaseXp = intArrayOf(5, 25, 100, 500, 1_500),
        validModes = setOf("hub", "foraging_1"),
        validAreaKeywords = listOf("ruins", "howling cave", "the park", "park", "hub"),
        minibossNames = listOf("Pack Enforcer", "Sven Follower", "Sven Alpha", "Follower Soul", "Alpha Soul"),
        rareDrops = listOf(
            "Overflux Capacitor",
            "Plasma Nucleus",
            "Soul of the Omega",
            "Nature Spirit",
            "Pointy Eye",
            "Ever Regenerating Heart",
            "Packmaster Shard",
            "Grizzly Salmon",
            "Bowl of Fresh Air",
            "Slayen't Ring",
            "Red Claw Egg",
            "Paragon Shard",
            "Couture Rune",
            "Spirit Rune",
            "Celeste Dye",
            "Critical VI",
            "Butcher VI",
        ),
    ),
    SPIDER(
        id = "spider",
        displayName = "Spider Slayer",
        shortName = "Spider",
        primaryBossName = "Tarantula Broodfather",
        bossMatchNames = listOf("Tarantula Broodfather", "Primordial Broodfather", "Conjoined Brood"),
        maxTier = 5,
        maxLevel = 9,
        accentColor = 0xFFFF7A7A.toInt(),
        levelThresholds = longArrayOf(0L, 5L, 25L, 200L, 1_000L, 5_000L, 20_000L, 100_000L, 400_000L, 1_000_000L),
        tierBaseHp = longArrayOf(2_500L, 50_000L, 1_000_000L, 2_500_000L, 10_000_000L),
        tierBaseXp = intArrayOf(5, 25, 100, 500, 1_500),
        validModes = setOf("combat_1", "crimson_isle"),
        validAreaKeywords = listOf("spider's den", "arachne", "burning desert", "crimson isle"),
        minibossNames = listOf("Tarantula Vermin", "Tarantula Beast", "Mutant Tarantula", "Primordial Jockey", "Primordial Viscount"),
        rareDrops = listOf(
            "Primordial Eye",
            "Ensnared Snail",
            "Shriveled Wasp",
            "Digested Mosquito",
            "Vial of Venom",
            "Tarantula Talisman",
            "Fly Swatter",
            "Primordial Shard",
            "Paragon Shard",
            "Darkness Within Rune",
            "Bite Rune",
            "Brick Red Dye",
            "Bane of Arthropods VI",
        ),
    ),
    BLAZE(
        id = "blaze",
        displayName = "Blaze Slayer",
        shortName = "Blaze",
        primaryBossName = "Inferno Demonlord",
        bossMatchNames = listOf("Inferno Demonlord"),
        maxTier = 4,
        maxLevel = 9,
        accentColor = 0xFFFFA64D.toInt(),
        levelThresholds = longArrayOf(0L, 10L, 30L, 250L, 1_500L, 5_000L, 20_000L, 100_000L, 400_000L, 1_000_000L),
        tierBaseHp = longArrayOf(2_500_000L, 10_000_000L, 45_000_000L, 150_000_000L),
        tierBaseXp = intArrayOf(5, 25, 100, 500),
        validModes = setOf("crimson_isle"),
        validAreaKeywords = listOf("crimson isle", "stronghold", "smoldering tomb", "blazing volcano", "wasteland"),
        minibossNames = listOf("Flare Demon", "Kindleheart Demon", "Burningsoul Demon"),
        rareDrops = listOf(
            "High Class Archfiend Dice",
            "Subzero Inverter",
            "Wilson's Engineering Plans",
            "Sharpness VII",
            "Duplex I",
            "Archfiend Dice",
            "Smoldering VI",
            "Fiery Burst Rune",
            "Paragon Shard",
            "Inferno Demonlord Shard",
            "Kelvin Inverter",
            "Scorched Power Crystal",
            "Mana Disintegrator",
            "Flame Dye",
        ),
    ),
    ZOMBIE(
        id = "zombie",
        displayName = "Zombie Slayer",
        shortName = "Zombie",
        primaryBossName = "Revenant Horror",
        bossMatchNames = listOf("Revenant Horror", "Atoned Horror"),
        maxTier = 5,
        maxLevel = 9,
        accentColor = 0xFF55FF8C.toInt(),
        levelThresholds = longArrayOf(0L, 5L, 15L, 200L, 1_000L, 5_000L, 20_000L, 100_000L, 400_000L, 1_000_000L),
        tierBaseHp = longArrayOf(500L, 20_000L, 400_000L, 1_500_000L, 10_000_000L),
        tierBaseXp = intArrayOf(5, 25, 100, 500, 1_500),
        validModes = setOf("hub"),
        validAreaKeywords = listOf("crypt", "graveyard", "coal mine", "hub"),
        minibossNames = listOf("Revenant Sycophant", "Revenant Champion", "Deformed Revenant", "Atoned Champion", "Atoned Revenant"),
        rareDrops = listOf(
            "Warden Heart",
            "Shard of the Shredded",
            "Scythe Blade",
            "Smite VII",
            "Smite VI",
            "Beheaded Horror",
            "Snake Rune",
            "Revenant Viscera",
            "Revenant Shard",
            "Paragon Shard",
            "Matcha Dye",
        ),
    ),
    VAMPIRE(
        id = "vampire",
        displayName = "Vampire Slayer",
        shortName = "Vampire",
        primaryBossName = "Riftstalker Bloodfiend",
        bossMatchNames = listOf("Riftstalker Bloodfiend", "Bloodfiend"),
        maxTier = 5,
        maxLevel = 5,
        accentColor = 0xFFFF5F7E.toInt(),
        levelThresholds = longArrayOf(0L, 20L, 75L, 240L, 840L, 2_400L),
        tierBaseHp = longArrayOf(625L, 1_100L, 1_800L, 2_400L, 3_000L),
        tierBaseXp = intArrayOf(10, 25, 60, 120, 150),
        validModes = setOf("rift"),
        validAreaKeywords = listOf("stillgore", "château", "chateau", "rift", "oubliette", "living cave"),
        minibossNames = emptyList(),
        rareDrops = listOf(
            "Unfanged Vampire Part",
            "McGrubber's Burger",
            "Enchanted Book Bundle (The One)",
            "Guardian Lucky Block",
            "Bubba Blister",
            "Fang-tastic Chocolate Chip",
            "Enchanted Book Bundle (Quantum III)",
            "Soultwist Rune",
            "Sangria Dye",
        ),
    ),
    ;

    fun xpPerKill(tier: Int, aatrox: Boolean): Int {
        val idx = (tier.coerceIn(1, maxTier)) - 1
        val base = tierBaseXp[idx]
        // Aatrox +25% applies to overworld slayers (not Rift Vampire)
        return if (aatrox && this != VAMPIRE) (base * 1.25).toInt() else base
    }

    fun maxHpForTier(tier: Int, conjoinedBrood: Boolean = false): Long {
        if (this == SPIDER && tier == 5 && conjoinedBrood) return 20_000_000L
        val idx = (tier.coerceIn(1, maxTier)) - 1
        return tierBaseHp[idx]
    }

    fun maxHitsForTier(tier: Int): Int = if (this == ENDERMAN) {
        when (tier.coerceIn(1, 4)) {
            1 -> 15
            2 -> 30
            3 -> 60
            else -> 100
        }
    } else {
        0
    }

    fun vampireStakeHp(tier: Int): Long = if (this == VAMPIRE) {
        when (tier.coerceIn(1, 5)) {
            1 -> 125L
            2 -> 220L
            3 -> 360L
            4 -> 480L
            else -> 600L
        }
    } else {
        0L
    }

    fun matchesIsland(mode: String, scoreboardArea: String): Boolean {
        val m = mode.trim().lowercase()
        val a = scoreboardArea.trim().lowercase()
        if (m.isNotEmpty() && m in validModes) {
            // Refine Hub vs Park for Wolf/Zombie if scoreboard area is specifically Private Island
            if ("private island" in a || "garden" in a) return false
            return true
        }
        if (a.isNotEmpty()) {
            if ("private island" in a || "garden" in a) return false
            return validAreaKeywords.any { it in a }
        }
        return false
    }

    companion object {
        fun fromId(raw: String): SlayerType? = entries.firstOrNull { it.id.equals(raw, ignoreCase = true) }

        fun detectFromBossText(text: String): SlayerType? {
            for (type in entries) {
                if (type.bossMatchNames.any { text.contains(it, ignoreCase = true) }) {
                    return type
                }
            }
            return null
        }

        fun detectFromSlayerName(text: String): SlayerType? {
            for (type in entries) {
                if (text.contains(type.displayName, ignoreCase = true) ||
                    text.contains("${type.shortName} Slayer", ignoreCase = true)
                ) {
                    return type
                }
            }
            return null
        }

        fun tierRoman(tier: Int): String = when (tier.coerceIn(1, 5)) {
            1 -> "I"
            2 -> "II"
            3 -> "III"
            4 -> "IV"
            else -> "V"
        }
    }
}
