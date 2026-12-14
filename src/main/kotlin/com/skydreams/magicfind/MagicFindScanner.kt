package com.skydreams.magicfind

import com.skydreams.mixin.PlayerTabOverlayAccessor
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack

object MagicFindScanner {
    private val FORMATTING_REGEX = Regex("§.")
    private val MAGIC_FIND_TAB_REGEX = Regex("Magic Find:\\s*✯?\\s*([0-9.,]+)", RegexOption.IGNORE_CASE)
    private val COMBAT_LEVEL_REGEX = Regex("Combat\\s+(\\d+|LX|L[XV]?I{0,3}|XL|X{1,3}V?I{0,3}|IX|V?I{1,3})\\b", RegexOption.IGNORE_CASE)
    private val PET_SCORE_REGEX = Regex("Pet Score:\\s*([0-9,]+)", RegexOption.IGNORE_CASE)
    private val LEVEL_SLASH_REGEX = Regex("(\\d+)\\s*/\\s*10")
    private val LEVEL_WORD_REGEX = Regex("(?:Tier|Level|Lvl)\\s*:?\\s*(\\d+|X|IX|VIII|VII|VI|V|IV|III|II|I)\\b", RegexOption.IGNORE_CASE)
    private val ROMAN_SUFFIX_REGEX = Regex("\\b(X|IX|VIII|VII|VI|V|IV|III|II|I)\\s*$")

    private val LOOTING_LORE_REGEX = Regex("Looting\\s+(VII|VI|V|IV|III|II|I|\\d+)", RegexOption.IGNORE_CASE)
    private val BOBBIN_LORE_REGEX = Regex("Bobbin'\\s*Time\\s+(V|IV|III|II|I|\\d+)", RegexOption.IGNORE_CASE)
    private val HABANERO_LORE_REGEX = Regex("Habanero\\s*Tactics\\s+(V|IV|III|II|I|\\d+)", RegexOption.IGNORE_CASE)
    private val BEACON_TIER_REGEX = Regex("Beacon\\s+(V|IV|III|II|I|\\d+)", RegexOption.IGNORE_CASE)

    fun init() {
        // Zero background polling during gameplay:
        // Only attaches a lightweight page-change watcher WHILE a relevant SkyBlock container GUI is open!
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractContainerScreen<*>) return@register
            val title = stripFormatting(screen.title.string).trim()
            if (!isTrackedMenuTitle(title)) return@register

            var ticks = 0
            var lastSignature = 0

            ScreenEvents.beforeTick(screen).register { openScreen ->
                ticks++
                // Check every 8 ticks (~0.4s) ONLY while this SkyBlock menu is open so multi-page flips (/am, /ab, /pets) are all captured.
                if (ticks % 8 != 0) return@register
                if (openScreen is AbstractContainerScreen<*>) {
                    val sig = computeContainerSignature(openScreen)
                    if (sig != 0 && sig != lastSignature) {
                        lastSignature = sig
                        scanContainer(openScreen)
                    }
                }
            }

            ScreenEvents.remove(screen).register { closedScreen ->
                if (closedScreen is AbstractContainerScreen<*>) {
                    scanContainer(closedScreen)
                }
            }
        }

        // Lightweight event-driven chat listener for consumables.
        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            if (overlay) return@register
            handleChatMessage(stripFormatting(message.string))
        }
    }

    /**
     * Scans equipped gear, inventory rods/weapons, and Tab List (columns + header + footer)
     * ONLY on demand when opening /sd or clicking Refresh.
     */
    fun scanLiveState() {
        val client = Minecraft.getInstance()
        val player = client.player ?: return

        var lavaRodName = ""
        var lavaRodLooting = -1
        var waterRodName = ""
        var waterRodLooting = -1

        var combatWeaponName = ""
        var combatLooting = -1
        var hasDaedalus = false
        var daedalusName = ""
        var daedalusLooting = -1
        var hasSwordOfRevelations = false

        // Scan main inventory + hotbar (36 slots)
        val inv = player.inventory
        val slotLimit = minOf(36, inv.containerSize)
        for (i in 0 until slotLimit) {
            val stack = inv.getItem(i)
            if (stack.isEmpty) continue

            val sbId = getSkyBlockId(stack)
            val cleanName = stripFormatting(stack.hoverName.string)
            val enchants = getEnchantments(stack)
            val loreLines = getLoreLines(stack)
            val looting = enchants["looting"] ?: findEnchantInLore(loreLines, LOOTING_LORE_REGEX)

            if (isLavaRod(sbId, cleanName)) {
                if (lavaRodName.isBlank() || looting > lavaRodLooting) {
                    lavaRodName = cleanName
                    lavaRodLooting = looting
                }
            } else if (isWaterRod(sbId, cleanName, loreLines)) {
                if (waterRodName.isBlank() || looting > waterRodLooting) {
                    waterRodName = cleanName
                    waterRodLooting = looting
                }
            }

            if (isDaedalus(sbId, cleanName)) {
                if (!hasDaedalus || looting > daedalusLooting) {
                    hasDaedalus = true
                    daedalusName = cleanName
                    daedalusLooting = looting
                }
            }

            if (sbId.equals("SWORD_OF_REVELATIONS", ignoreCase = true) ||
                cleanName.contains("Sword of Revelations", ignoreCase = true)
            ) {
                hasSwordOfRevelations = true
            }

            if (isCombatWeapon(sbId, cleanName, loreLines)) {
                if (combatWeaponName.isBlank() || looting > combatLooting) {
                    combatWeaponName = cleanName
                    combatLooting = looting
                }
            }
        }

        // Scan equipped armor slots
        val armorSlots = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)
        var bobbinPieces = 0
        var bobbinMin = Int.MAX_VALUE
        var bobbinMax = 0
        var magmaLordPieces = 0
        var habaneroPieces = 0
        var habaneroMin = Int.MAX_VALUE
        var sorrowHelmet = false
        var crownOfAvarice = false
        var crownOfGreed = false

        for (slot in armorSlots) {
            val stack = player.getItemBySlot(slot)
            if (stack.isEmpty) continue

            val sbId = getSkyBlockId(stack)
            val cleanName = stripFormatting(stack.hoverName.string)
            val enchants = getEnchantments(stack)
            val loreLines = getLoreLines(stack)

            val bobbin = enchants["ultimate_bobbin_time"] ?: findEnchantInLore(loreLines, BOBBIN_LORE_REGEX)
            if (bobbin > 0) {
                bobbinPieces++
                bobbinMin = minOf(bobbinMin, bobbin)
                bobbinMax = maxOf(bobbinMax, bobbin)
            }

            val habanero = enchants["ultimate_habanero_tactics"] ?: findEnchantInLore(loreLines, HABANERO_LORE_REGEX)
            if (habanero > 0) {
                habaneroPieces++
                habaneroMin = minOf(habaneroMin, habanero)
            }

            if (sbId.contains("MAGMA_LORD", ignoreCase = true) || cleanName.contains("Magma Lord", ignoreCase = true)) {
                magmaLordPieces++
            }
            if (slot == EquipmentSlot.HEAD) {
                if (sbId.contains("SORROW_HELMET", ignoreCase = true) || cleanName.contains("Sorrow Helmet", ignoreCase = true)) {
                    sorrowHelmet = true
                }
                if (sbId.contains("CROWN_OF_AVARICE", ignoreCase = true) || cleanName.contains("Crown of Avarice", ignoreCase = true)) {
                    crownOfAvarice = true
                }
                if (sbId.contains("CROWN_OF_GREED", ignoreCase = true) || cleanName.contains("Crown of Greed", ignoreCase = true)) {
                    crownOfGreed = true
                }
            }
        }

        // Read Tab List columns AND Tab List Footer/Header (where Cookie Buff & God Potion live!)
        var liveMf: Double? = null
        var activePet = ""
        var profileChanged = false
        val profile = MagicFindProfile.data

        val allTabLines = mutableListOf<String>()

        // 1. Tab List Footer & Header via read-only accessor
        val tabOverlay = client.gui.hud.tabList as? PlayerTabOverlayAccessor
        tabOverlay?.`skydreams$getHeader`()?.string?.let { raw ->
            stripFormatting(raw).lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { allTabLines += it }
        }
        tabOverlay?.`skydreams$getFooter`()?.string?.let { raw ->
            stripFormatting(raw).lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { allTabLines += it }
        }

        // 2. Tab List player columns (widgets)
        val connection = client.connection
        if (connection != null) {
            val seen = HashSet<String>()
            val playerEntries = connection.listedOnlinePlayers.ifEmpty { connection.onlinePlayers }
            for (info in playerEntries) {
                val text = info.tabListDisplayName?.string?.let(::stripFormatting)?.trim().orEmpty()
                if (text.isNotEmpty() && seen.add(text)) {
                    allTabLines += text
                }
            }
        }

        // Parse Tab lines cleanly
        for (i in allTabLines.indices) {
            val line = allTabLines[i]

            MAGIC_FIND_TAB_REGEX.find(line)?.let { m ->
                liveMf = m.groupValues[1].replace(",", "").toDoubleOrNull()
            }

            // Cookie Buff detection (works in both Tab Footer and Effects widget)
            if (line.contains("Cookie Buff", ignoreCase = true)) {
                val nextLine = allTabLines.getOrNull(i + 1).orEmpty()
                val combined = "$line $nextLine"
                val notActive = combined.contains("Not active", ignoreCase = true) ||
                    combined.contains("No cookie", ignoreCase = true) ||
                    combined.contains("None", ignoreCase = true)
                val looksActive = combined.contains("Active", ignoreCase = true) ||
                    Regex("\\d+[dhms]").containsMatchIn(combined)
                if (notActive) {
                    if (profile.boosterCookieActive != false) {
                        profile.boosterCookieActive = false
                        profileChanged = true
                    }
                } else if (looksActive) {
                    if (profile.boosterCookieActive != true) {
                        profile.boosterCookieActive = true
                        profileChanged = true
                    }
                }
            }

            // God Potion detection (works in both Tab Footer and Effects widget)
            if (line.contains("God Potion", ignoreCase = true)) {
                val nextLine = allTabLines.getOrNull(i + 1).orEmpty()
                val combined = "$line $nextLine"
                val notActive = combined.contains("Not active", ignoreCase = true) ||
                    combined.contains("None", ignoreCase = true) ||
                    combined.contains("No active", ignoreCase = true)
                val looksActive = combined.contains("Active", ignoreCase = true) ||
                    Regex("\\d+[dhms:]").containsMatchIn(combined)
                if (notActive) {
                    if (profile.godPotionActive != false) {
                        profile.godPotionActive = false
                        profileChanged = true
                    }
                } else if (looksActive) {
                    if (profile.godPotionActive != true) {
                        profile.godPotionActive = true
                        profileChanged = true
                    }
                }
            }

            // Active Pet detection
            if (line.equals("Pet:", ignoreCase = true) && i + 1 < allTabLines.size) {
                val nextLine = allTabLines[i + 1]
                if (nextLine.contains("[Lvl", ignoreCase = true)) {
                    activePet = nextLine
                }
            } else if (line.startsWith("Pet:", ignoreCase = true) && line.length > 5) {
                activePet = line.removePrefix("Pet:").trim()
            }

            // Combat Skill level if shown in Tab Skills widget
            if (line.startsWith("Combat ", ignoreCase = true)) {
                COMBAT_LEVEL_REGEX.find(line)?.let { m ->
                    val lvl = parseRomanOrInt(m.groupValues[1])
                    if (lvl in 1..60 && lvl != profile.combatLevel) {
                        profile.combatLevel = lvl
                        profileChanged = true
                    }
                }
            }
        }

        if (profileChanged) {
            MagicFindProfile.save()
        }

        MagicFindProfile.live = LiveGearSnapshot(
            scanned = true,
            liveMagicFind = liveMf,
            activePetName = activePet,
            lavaRodName = lavaRodName,
            lavaRodLooting = lavaRodLooting,
            waterRodName = waterRodName,
            waterRodLooting = waterRodLooting,
            combatWeaponName = combatWeaponName,
            combatLooting = combatLooting,
            hasDaedalusBlade = hasDaedalus,
            daedalusName = daedalusName,
            daedalusLooting = daedalusLooting,
            hasSwordOfRevelations = hasSwordOfRevelations,
            bobbinTimePieces = bobbinPieces,
            bobbinTimeMinTier = if (bobbinMin == Int.MAX_VALUE) 0 else bobbinMin,
            bobbinTimeMaxTier = bobbinMax,
            magmaLordPieces = magmaLordPieces,
            habaneroPieces = habaneroPieces,
            habaneroMinTier = if (habaneroMin == Int.MAX_VALUE) 0 else habaneroMin,
            sorrowHelmetEquipped = sorrowHelmet,
            crownOfAvariceEquipped = crownOfAvarice,
            crownOfGreedEquipped = crownOfGreed,
        )
    }

    private fun isTrackedMenuTitle(title: String): Boolean {
        val lower = title.lowercase()
        return "accessory bag" in lower ||
            "attribute" in lower ||
            "hunting box" in lower ||
            "shards" in lower ||
            "beacon" in lower ||
            lower == "pets" || lower.startsWith("pets (") ||
            "active effects" in lower ||
            "booster cookie" in lower ||
            "account & profile upgrades" in lower ||
            "profile upgrades" in lower ||
            "your skills" in lower ||
            lower == "skills"
    }

    private fun computeContainerSignature(screen: AbstractContainerScreen<*>): Int {
        val menu = screen.menu
        val containerSlotCount = (menu.slots.size - 36).coerceAtLeast(0)
        if (containerSlotCount == 0) return 0
        var hash = 17
        for (i in 0 until containerSlotCount) {
            val item = menu.slots[i].item
            if (!item.isEmpty) {
                hash = 31 * hash + i
                hash = 31 * hash + item.hoverName.string.hashCode()
                hash = 31 * hash + item.count
            }
        }
        return hash
    }

    private fun scanContainer(screen: AbstractContainerScreen<*>) {
        val title = stripFormatting(screen.title.string).trim()
        if (title.isBlank()) return

        val menu = screen.menu
        val containerSlotCount = (menu.slots.size - 36).coerceAtLeast(0)
        if (containerSlotCount == 0) return

        val stacks = (0 until containerSlotCount).map { menu.slots[it].item }.filter { !it.isEmpty }
        if (stacks.isEmpty()) return

        val lowerTitle = title.lowercase()
        when {
            "accessory bag" in lowerTitle -> scanAccessoryBag(stacks)
            "attribute" in lowerTitle || "hunting box" in lowerTitle || "shards" in lowerTitle -> scanAttributeShards(stacks)
            "beacon" in lowerTitle -> scanBeaconMenu(stacks)
            lowerTitle == "pets" || lowerTitle.startsWith("pets (") -> scanPetsMenu(stacks)
            "active effects" in lowerTitle || "booster cookie" in lowerTitle -> scanEffectsMenu(stacks)
            "account & profile upgrades" in lowerTitle || "profile upgrades" in lowerTitle -> scanElizabethMenu(stacks)
            "your skills" in lowerTitle || lowerTitle == "skills" -> scanSkillsMenu(stacks)
        }
    }

    private fun scanAccessoryBag(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        val repo = MagicFindRepository.current
        var foundAny = false

        // Lookup table from normalized accessory name -> SkyBlock ID as fallback if NBT id differs
        val nameToId = mutableMapOf<String, String>()
        for (line in repo.accessoryLines) {
            for (tier in line.tiers) {
                nameToId[tier.name.lowercase()] = tier.skyblockId
            }
        }

        for (stack in stacks) {
            val sbId = getSkyBlockId(stack)
            val cleanName = stripFormatting(stack.hoverName.string).trim()
            val lore = getLoreLines(stack)
            val isAccessory = lore.any {
                it.contains("ACCESSORY", ignoreCase = true) || it.contains("HATCESSORY", ignoreCase = true)
            }
            if (!isAccessory) continue

            foundAny = true
            if (sbId.isNotBlank()) {
                profile.obtainedAccessoryIds.add(sbId.uppercase())
            }
            for ((knownName, knownId) in nameToId) {
                if (cleanName.contains(knownName, ignoreCase = true)) {
                    profile.obtainedAccessoryIds.add(knownId)
                }
            }
        }

        if (foundAny) {
            profile.accessoriesScanned = true
            profile.totalAccessoriesScanned = maxOf(profile.totalAccessoriesScanned, profile.obtainedAccessoryIds.size)
            MagicFindProfile.save()
        }
    }

    private fun scanAttributeShards(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        val shardDefs = MagicFindRepository.current.shards
        var changed = false

        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            val lore = getLoreLines(stack)
            val lowerName = name.lowercase()
            val lowerLore = lore.joinToString("\n").lowercase()

            // Skip navigation arrows / glass panes / close buttons
            if (lowerName.isEmpty() || lowerName == "close" || lowerName == "go back" ||
                lowerName.contains("next page") || lowerName.contains("previous page")
            ) continue

            for (def in shardDefs) {
                val matchesName = def.matchKeywords.any { kw ->
                    lowerName == kw || lowerName.startsWith("$kw ") || lowerName.contains(kw)
                }
                val matchesLore = def.matchKeywords.any { kw -> lowerLore.contains(kw) } &&
                    (lowerLore.contains("magic find") || lowerLore.contains("shard") || lowerLore.contains("level"))

                if (matchesName || matchesLore) {
                    val level = extractAttributeLevel(name, lore)
                    val prev = profile.shardLevels[def.id]
                    // Always record the scanned level (including 0 if locked/not unlocked) so the UI knows this shard was scanned!
                    if (prev == null || level > prev) {
                        profile.shardLevels[def.id] = level.coerceIn(0, def.maxLevel)
                        changed = true
                    }
                    if (!profile.shardsScanned) {
                        profile.shardsScanned = true
                        changed = true
                    }
                }
            }
        }

        if (changed) {
            MagicFindProfile.save()
        }
    }

    private fun scanBeaconMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var tier = profile.beaconTier
        var mfSelected = false
        var fuelActive = false
        var scorched = false

        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string)
            val lore = getLoreLines(stack)
            val joined = lore.joinToString("\n")

            BEACON_TIER_REGEX.find(name)?.let {
                tier = maxOf(tier, parseRomanOrInt(it.groupValues[1]))
            }
            if (name.contains("Magic Find", ignoreCase = true)) {
                if (joined.contains("Selected", ignoreCase = true) ||
                    joined.contains("Active", ignoreCase = true) ||
                    joined.contains("Currently selected", ignoreCase = true)
                ) {
                    mfSelected = true
                }
            }
            if (joined.contains("Fuel Remaining", ignoreCase = true) ||
                joined.contains("Power Crystal", ignoreCase = true) ||
                name.contains("Power Crystal", ignoreCase = true)
            ) {
                if (!joined.contains("No fuel", ignoreCase = true) && !joined.contains("0s", ignoreCase = true)) {
                    fuelActive = true
                }
                if (joined.contains("Scorched Power Crystal", ignoreCase = true) ||
                    name.contains("Scorched Power Crystal", ignoreCase = true)
                ) {
                    scorched = true
                }
            }
        }

        profile.beaconScanned = true
        if (tier > 0) profile.beaconTier = tier.coerceIn(1, 5)
        profile.beaconMagicFindSelected = mfSelected
        profile.beaconFuelActive = fuelActive
        profile.beaconScorchedCrystal = scorched
        MagicFindProfile.save()
    }

    private fun scanPetsMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var changed = false

        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string)
            val lore = getLoreLines(stack)

            for (line in lore) {
                PET_SCORE_REGEX.find(line)?.let { m ->
                    val score = m.groupValues[1].replace(",", "").toIntOrNull()
                    if (score != null && score != profile.petScore) {
                        profile.petScore = score
                        profile.petsScanned = true
                        changed = true
                    }
                }
            }

            if (name.contains("[Lvl", ignoreCase = true)) {
                val petName = name.substringAfter("]").trim()
                if (petName.isNotEmpty() && profile.ownedPets.add(petName)) {
                    profile.petsScanned = true
                    changed = true
                }
            }
        }

        if (changed) MagicFindProfile.save()
    }

    private fun scanEffectsMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var changed = false
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string)
            val lore = getLoreLines(stack).joinToString("\n")
            if (name.contains("God Potion", ignoreCase = true)) {
                val active = !lore.contains("Not active", ignoreCase = true) && !lore.contains("None", ignoreCase = true)
                if (profile.godPotionActive != active) {
                    profile.godPotionActive = active
                    changed = true
                }
            }
            if (name.contains("Booster Cookie", ignoreCase = true)) {
                val active = !lore.contains("Not active", ignoreCase = true) && !lore.contains("None", ignoreCase = true)
                if (profile.boosterCookieActive != active) {
                    profile.boosterCookieActive = active
                    changed = true
                }
            }
        }
        if (changed) MagicFindProfile.save()
    }

    private fun scanElizabethMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string)
            if (!name.contains("Magic Find", ignoreCase = true)) continue
            val lore = getLoreLines(stack)
            val maxHit = lore.any { it.contains("MAXED", ignoreCase = true) }
            val level = if (maxHit) 5 else extractAttributeLevel(name, lore).coerceIn(0, 5)
            profile.elizabethMfLevel = level
            MagicFindProfile.save()
            return
        }
    }

    private fun scanSkillsMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string)
            if (!name.startsWith("Combat", ignoreCase = true)) continue
            COMBAT_LEVEL_REGEX.find(name)?.let { m ->
                val lvl = parseRomanOrInt(m.groupValues[1])
                if (lvl in 1..60 && lvl != profile.combatLevel) {
                    profile.combatLevel = lvl
                    MagicFindProfile.save()
                    return
                }
            }
        }
    }

    private fun handleChatMessage(clean: String) {
        val profile = MagicFindProfile.data
        if (clean.contains("Century Cake", ignoreCase = true) && clean.contains("Magic Find", ignoreCase = true)) {
            profile.centuryCakeExpiresAtMs = System.currentTimeMillis() + 48L * 3_600_000L
            MagicFindProfile.save()
        } else if (clean.contains("You consumed a Booster Cookie", ignoreCase = true)) {
            profile.boosterCookieActive = true
            MagicFindProfile.save()
        } else if (clean.contains("The God Potion grants you powers", ignoreCase = true)) {
            profile.godPotionActive = true
            MagicFindProfile.save()
        }
    }

    private fun extractAttributeLevel(name: String, lore: List<String>): Int {
        if (lore.any { it.contains("Not unlocked", ignoreCase = true) || it.contains("Locked", ignoreCase = true) && !it.contains("Unlocked", ignoreCase = true) }) {
            return 0
        }
        for (line in lore) {
            LEVEL_SLASH_REGEX.find(line)?.let {
                return it.groupValues[1].toIntOrNull() ?: 0
            }
            LEVEL_WORD_REGEX.find(line)?.let {
                return parseRomanOrInt(it.groupValues[1])
            }
        }
        ROMAN_SUFFIX_REGEX.find(name)?.let {
            return parseRomanOrInt(it.groupValues[1])
        }
        return if (lore.any { it.contains("MAXED", ignoreCase = true) }) 10 else 0
    }

    private fun getCustomTag(stack: ItemStack): CompoundTag? {
        val customData = stack.get(DataComponents.CUSTOM_DATA) ?: return null
        val root = customData.copyTag()
        val extra = root.getCompoundOrEmpty("ExtraAttributes")
        return if (!extra.isEmpty) extra else root
    }

    private fun getSkyBlockId(stack: ItemStack): String = getCustomTag(stack)?.getStringOr("id", "") ?: ""

    private fun getEnchantments(stack: ItemStack): Map<String, Int> {
        val tag = getCustomTag(stack) ?: return emptyMap()
        val enchTag = tag.getCompoundOrEmpty("enchantments")
        if (enchTag.isEmpty) return emptyMap()

        val result = mutableMapOf<String, Int>()
        for (key in enchTag.keySet()) {
            result[key.lowercase()] = enchTag.getIntOr(key, 0)
        }
        return result
    }

    private fun getLoreLines(stack: ItemStack): List<String> {
        val lore = stack.get(DataComponents.LORE) ?: return emptyList()
        return lore.lines().map { stripFormatting(it.string) }
    }

    private fun findEnchantInLore(lore: List<String>, regex: Regex): Int {
        for (line in lore) {
            regex.find(line)?.let {
                return parseRomanOrInt(it.groupValues[1])
            }
        }
        return 0
    }

    private fun isLavaRod(sbId: String, name: String): Boolean {
        val idUpper = sbId.uppercase()
        return idUpper in setOf("HELLFIRE_ROD", "INFERNO_ROD", "MAGMA_ROD", "STARTER_LAVA_ROD") ||
            name.contains("Hellfire Rod", ignoreCase = true) ||
            name.contains("Inferno Rod", ignoreCase = true) ||
            name.contains("Magma Rod", ignoreCase = true) ||
            name.contains("Lava Rod", ignoreCase = true)
    }

    private fun isWaterRod(sbId: String, name: String, lore: List<String>): Boolean {
        if (isLavaRod(sbId, name)) return false
        val idUpper = sbId.uppercase()
        if (idUpper.contains("ROD") || idUpper == "SHREDDER") return true
        return name.contains("Rod", ignoreCase = true) &&
            lore.any { it.contains("FISHING ROD", ignoreCase = true) || it.contains("FISHING WEAPON", ignoreCase = true) }
    }

    private fun isDaedalus(sbId: String, name: String): Boolean =
        sbId.contains("DAEDALUS", ignoreCase = true) || name.contains("Daedalus", ignoreCase = true)

    private fun isCombatWeapon(sbId: String, name: String, lore: List<String>): Boolean {
        if (isLavaRod(sbId, name) || isWaterRod(sbId, name, lore)) return false
        return lore.any {
            it.contains("SWORD", ignoreCase = true) ||
                it.contains("LONGSWORD", ignoreCase = true) ||
                it.contains("CLAYMORE", ignoreCase = true) ||
                it.contains("BOW", ignoreCase = true)
        } || isDaedalus(sbId, name)
    }

    private fun parseRomanOrInt(raw: String): Int {
        raw.toIntOrNull()?.let { return it }
        val s = raw.uppercase()
        var total = 0
        var prev = 0
        for (ch in s.reversed()) {
            val v = when (ch) {
                'I' -> 1
                'V' -> 5
                'X' -> 10
                'L' -> 50
                'C' -> 100
                else -> 0
            }
            if (v < prev) total -= v else {
                total += v
                prev = v
            }
        }
        return total
    }

    private fun stripFormatting(input: String): String = FORMATTING_REGEX.replace(input, "")
}
