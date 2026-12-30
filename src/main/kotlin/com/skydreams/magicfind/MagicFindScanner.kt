package com.skydreams.magicfind

import com.skydreams.mixin.PlayerTabOverlayAccessor
import com.skydreams.tracking.TrackingRepository
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import kotlin.math.roundToInt

object MagicFindScanner {
    private val FORMATTING_REGEX = Regex("§.")
    private val MAGIC_FIND_TAB_REGEX = Regex("Magic Find:\\s*✯?\\s*([0-9.,]+)", RegexOption.IGNORE_CASE)
    private val TRACKING_TAB_REGEX = Regex("Tracking:\\s*[^0-9\\n]{0,4}\\s*([0-9.,]+)", RegexOption.IGNORE_CASE)
    private val COMBAT_LEVEL_REGEX = Regex("Combat\\s+(\\d+|LX|L[XV]?I{0,3}|XL|X{1,3}V?I{0,3}|IX|V?I{1,3})\\b", RegexOption.IGNORE_CASE)
    private val PET_SCORE_REGEX = Regex("Pet Score:\\s*([0-9,]+)", RegexOption.IGNORE_CASE)
    private val LEVEL_SLASH_REGEX = Regex("(\\d+)\\s*/\\s*(\\d+)")
    private val LEVEL_WORD_REGEX = Regex("(?:Tier|Level|Lvl|Upgrade)\\s*:?\\s*(\\d+|X|IX|VIII|VII|VI|V|IV|III|II|I)\\b", RegexOption.IGNORE_CASE)
    private val ROMAN_SUFFIX_REGEX = Regex("\\b(X|IX|VIII|VII|VI|V|IV|III|II|I)\\s*$")

    private val LOOTING_LORE_REGEX = Regex("Looting\\s+(VII|VI|V|IV|III|II|I|\\d+)", RegexOption.IGNORE_CASE)
    private val BOBBIN_LORE_REGEX = Regex("Bobbin'\\s*Time\\s+(V|IV|III|II|I|\\d+)", RegexOption.IGNORE_CASE)
    private val HABANERO_LORE_REGEX = Regex("Habanero\\s*Tactics\\s+(V|IV|III|II|I|\\d+)", RegexOption.IGNORE_CASE)
    private val BEACON_TIER_REGEX = Regex("Beacon\\s+(V|IV|III|II|I|\\d+)", RegexOption.IGNORE_CASE)
    private val BEACON_STAT_VALUE_REGEX = Regex("\\+([0-9.]+)\\s*[^0-9A-Za-z\\s]{0,3}\\s*Magic Find", RegexOption.IGNORE_CASE)
    private val BESTIARY_TIER_SUFFIX_REGEX = Regex("\\s+(XXV|XXIV|XXIII|XXII|XXI|XX|XIX|XVIII|XVII|XVI|XV|XIV|XIII|XII|XI|X|IX|VIII|VII|VI|V|IV|III|II|I|\\d+)\\s*$")
    private val FLAT_BONUS_VALUE_REGEX = Regex("Value:\\s*\\+?([0-9.,]+)", RegexOption.IGNORE_CASE)
    private val POWER_REMAINING_REGEX = Regex("Power Remaining:\\s*(.+)", RegexOption.IGNORE_CASE)
    private val DURATION_PART_REGEX = Regex("(\\d+)\\s*([dhms])", RegexOption.IGNORE_CASE)
    private val PETS_TITLE_REGEX = Regex("""^(?:\(\d+/\d+\)\s*)?pets(?:\s*\(\d+/\d+\))?$""", RegexOption.IGNORE_CASE)
    private val ACCESSORY_BAG_TITLE_REGEX = Regex("""^(?:\(\d+/\d+\)\s*)?accessory bag(?:\s*\(\d+/\d+\))?$""", RegexOption.IGNORE_CASE)
    private val COLLECTED_COINS_REGEX = Regex("Collected Coins:\\s*([0-9,]+)", RegexOption.IGNORE_CASE)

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
        var crownOfAvarice = false
        var crownOfAvariceCoins = -1L
        var crownOfGreed = false
        var shurikenCount = 0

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

            if (sbId.equals("FAKE_SHURIKEN", ignoreCase = true) ||
                sbId.equals("EXTREMELY_REAL_SHURIKEN", ignoreCase = true) ||
                cleanName.contains("Extremely Real Shuriken", ignoreCase = true)
            ) {
                shurikenCount += stack.count.coerceAtLeast(1)
                MagicFindIcons.capture("consumable_shuriken", stack)
            }

            if (isLavaRod(sbId, cleanName)) {
                if (lavaRodName.isBlank() || looting > lavaRodLooting) {
                    lavaRodName = cleanName
                    lavaRodLooting = looting
                    MagicFindIcons.capture("lava_rod_looting", stack)
                }
            } else if (isWaterRod(sbId, cleanName, loreLines)) {
                if (waterRodName.isBlank() || looting > waterRodLooting) {
                    waterRodName = cleanName
                    waterRodLooting = looting
                    MagicFindIcons.capture("water_rod_looting", stack)
                }
            }

            if (isDaedalus(sbId, cleanName)) {
                if (!hasDaedalus || looting > daedalusLooting) {
                    hasDaedalus = true
                    daedalusName = cleanName
                    daedalusLooting = looting
                    MagicFindIcons.capture("diana_daedalus", stack)
                }
            }

            if (sbId.equals("SWORD_OF_REVELATIONS", ignoreCase = true) ||
                cleanName.contains("Sword of Revelations", ignoreCase = true)
            ) {
                hasSwordOfRevelations = true
                MagicFindIcons.capture("diana_sword_revelations", stack)
            }

            if (isCombatWeapon(sbId, cleanName, loreLines)) {
                if (combatWeaponName.isBlank() || looting > combatLooting) {
                    combatWeaponName = cleanName
                    combatLooting = looting
                    MagicFindIcons.capture("weapon_looting", stack)
                }
            }

            if (sbId.contains("CROWN_OF_AVARICE", ignoreCase = true) || cleanName.contains("Crown of Avarice", ignoreCase = true)) {
                crownOfAvarice = true
                crownOfAvariceCoins = maxOf(crownOfAvariceCoins, extractCrownCoins(stack, loreLines))
                MagicFindIcons.capture("diana_crown_avarice", stack)
            } else if (sbId.contains("CROWN_OF_GREED", ignoreCase = true) || cleanName.contains("Crown of Greed", ignoreCase = true)) {
                crownOfGreed = true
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
        var sorrowPieces = 0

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
                if (slot == EquipmentSlot.HEAD || slot == EquipmentSlot.CHEST) {
                    MagicFindIcons.capture("armor_magma_lord", stack)
                }
            }
            if (sbId.startsWith("SORROW_", ignoreCase = true) ||
                cleanName.contains("Sorrow Helmet", ignoreCase = true) ||
                cleanName.contains("Sorrow Chestplate", ignoreCase = true) ||
                cleanName.contains("Sorrow Leggings", ignoreCase = true) ||
                cleanName.contains("Sorrow Boots", ignoreCase = true)
            ) {
                sorrowPieces++
                if (slot == EquipmentSlot.CHEST || (slot == EquipmentSlot.HEAD && sorrowPieces == 1)) {
                    MagicFindIcons.capture("combat_sorrow_armor", stack)
                }
            }
            if (slot == EquipmentSlot.HEAD) {
                if (sbId.contains("SORROW_HELMET", ignoreCase = true) || cleanName.contains("Sorrow Helmet", ignoreCase = true)) {
                    sorrowHelmet = true
                    MagicFindIcons.capture("combat_sorrow_helmet", stack)
                }
                if (sbId.contains("CROWN_OF_AVARICE", ignoreCase = true) || cleanName.contains("Crown of Avarice", ignoreCase = true)) {
                    crownOfAvarice = true
                    crownOfAvariceCoins = maxOf(crownOfAvariceCoins, extractCrownCoins(stack, loreLines))
                    MagicFindIcons.capture("diana_crown_avarice", stack)
                }
                if (sbId.contains("CROWN_OF_GREED", ignoreCase = true) || cleanName.contains("Crown of Greed", ignoreCase = true)) {
                    crownOfGreed = true
                    MagicFindIcons.capture("diana_crown_avarice", stack)
                }
            }
        }

        // Read Tab List columns AND Tab List Footer/Header (where Cookie Buff & God Potion live!)
        var liveMf: Double? = null
        var liveTracking: Double? = null
        var activePet = ""
        var profileChanged = false
        val profile = MagicFindProfile.data

        val allTabLines = mutableListOf<String>()

        val tabOverlay = client.gui.hud.tabList as? PlayerTabOverlayAccessor
        tabOverlay?.`skydreams$getHeader`()?.string?.let { raw ->
            stripFormatting(raw).lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { allTabLines += it }
        }
        tabOverlay?.`skydreams$getFooter`()?.string?.let { raw ->
            stripFormatting(raw).lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { allTabLines += it }
        }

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

        for (i in allTabLines.indices) {
            val line = allTabLines[i]

            MAGIC_FIND_TAB_REGEX.find(line)?.let { m ->
                liveMf = m.groupValues[1].replace(",", "").toDoubleOrNull()
            }

            TRACKING_TAB_REGEX.find(line)?.let { m ->
                liveTracking = m.groupValues[1].replace(",", "").toDoubleOrNull()
            }

            if (line.contains("Cookie Buff", ignoreCase = true)) {
                val nextLine = allTabLines.getOrNull(i + 1).orEmpty()
                val combined = "$line $nextLine"
                val notActive = combined.contains("Not active", ignoreCase = true) ||
                    combined.contains("No cookie", ignoreCase = true) ||
                    combined.contains("None", ignoreCase = true)
                val looksActive = combined.contains("Active", ignoreCase = true) ||
                    Regex("\\d+[dhms]").containsMatchIn(combined)
                if (notActive) {
                    if (profile.boosterCookieActive != false || profile.cookieExpiresAtMs != 0L) {
                        profile.boosterCookieActive = false
                        profile.cookieExpiresAtMs = 0L
                        profileChanged = true
                    }
                } else if (looksActive) {
                    if (profile.boosterCookieActive != true) {
                        profile.boosterCookieActive = true
                        profileChanged = true
                    }
                    val durMs = parseDurationToMs(combined)
                    if (durMs > 0L) {
                        val newExp = System.currentTimeMillis() + durMs
                        if (kotlin.math.abs(newExp - profile.cookieExpiresAtMs) > 60_000L) {
                            profile.cookieExpiresAtMs = newExp
                            profileChanged = true
                        }
                    }
                }
            }

            if (line.contains("God Potion", ignoreCase = true)) {
                val nextLine = allTabLines.getOrNull(i + 1).orEmpty()
                val combined = "$line $nextLine"
                val notActive = combined.contains("Not active", ignoreCase = true) ||
                    combined.contains("None", ignoreCase = true) ||
                    combined.contains("No active", ignoreCase = true)
                val looksActive = combined.contains("Active", ignoreCase = true) ||
                    Regex("\\d+[dhms:]").containsMatchIn(combined)
                if (notActive) {
                    if (profile.godPotionActive != false || profile.godPotExpiresAtMs != 0L) {
                        profile.godPotionActive = false
                        profile.godPotExpiresAtMs = 0L
                        profileChanged = true
                    }
                } else if (looksActive) {
                    if (profile.godPotionActive != true) {
                        profile.godPotionActive = true
                        profileChanged = true
                    }
                    val durMs = parseDurationToMs(combined)
                    if (durMs > 0L) {
                        val newExp = System.currentTimeMillis() + durMs
                        if (kotlin.math.abs(newExp - profile.godPotExpiresAtMs) > 60_000L) {
                            profile.godPotExpiresAtMs = newExp
                            profileChanged = true
                        }
                    }
                }
            }

            if (line.equals("Pet:", ignoreCase = true) && i + 1 < allTabLines.size) {
                val nextLine = allTabLines[i + 1]
                if (nextLine.contains("[Lvl", ignoreCase = true)) {
                    activePet = nextLine
                }
            } else if (line.startsWith("Pet:", ignoreCase = true) && line.length > 5) {
                activePet = line.removePrefix("Pet:").trim()
            }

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

        // Persist best owned gear so ownership-based 100% completion stays intact when swapping loadouts!
        if (lavaRodName.isNotBlank() && (profile.ownedLavaRodName.isBlank() || lavaRodLooting >= profile.ownedLavaRodLooting)) {
            if (profile.ownedLavaRodName != lavaRodName || profile.ownedLavaRodLooting != lavaRodLooting) {
                profile.ownedLavaRodName = lavaRodName
                profile.ownedLavaRodLooting = lavaRodLooting
                profileChanged = true
            }
        }
        if (waterRodName.isNotBlank() && (profile.ownedWaterRodName.isBlank() || waterRodLooting >= profile.ownedWaterRodLooting)) {
            if (profile.ownedWaterRodName != waterRodName || profile.ownedWaterRodLooting != waterRodLooting) {
                profile.ownedWaterRodName = waterRodName
                profile.ownedWaterRodLooting = waterRodLooting
                profileChanged = true
            }
        }
        if (combatWeaponName.isNotBlank() && (profile.ownedCombatWeaponName.isBlank() || combatLooting >= profile.ownedCombatLooting)) {
            if (profile.ownedCombatWeaponName != combatWeaponName || profile.ownedCombatLooting != combatLooting) {
                profile.ownedCombatWeaponName = combatWeaponName
                profile.ownedCombatLooting = combatLooting
                profileChanged = true
            }
        }
        if (hasDaedalus) {
            if (!profile.ownedDaedalus || daedalusLooting > profile.ownedDaedalusLooting) {
                profile.ownedDaedalus = true
                profile.ownedDaedalusName = daedalusName
                profile.ownedDaedalusLooting = maxOf(profile.ownedDaedalusLooting, daedalusLooting)
                profileChanged = true
            }
        }
        if (magmaLordPieces > profile.ownedMagmaLordPieces) {
            profile.ownedMagmaLordPieces = magmaLordPieces
            profileChanged = true
        }
        val bobbinMinResolved = if (bobbinMin == Int.MAX_VALUE) 0 else bobbinMin
        if (bobbinPieces > profile.ownedBobbinPieces ||
            (bobbinPieces == profile.ownedBobbinPieces && bobbinMax > profile.ownedBobbinMaxTier)
        ) {
            profile.ownedBobbinPieces = bobbinPieces
            profile.ownedBobbinMinTier = bobbinMinResolved
            profile.ownedBobbinMaxTier = bobbinMax
            profileChanged = true
        }
        val habMinResolved = if (habaneroMin == Int.MAX_VALUE) 0 else habaneroMin
        if (habaneroPieces > profile.ownedHabaneroPieces ||
            (habaneroPieces == profile.ownedHabaneroPieces && habMinResolved > profile.ownedHabaneroMinTier)
        ) {
            profile.ownedHabaneroPieces = habaneroPieces
            profile.ownedHabaneroMinTier = habMinResolved
            profileChanged = true
        }
        if (sorrowPieces > profile.ownedSorrowPieces) {
            profile.ownedSorrowPieces = sorrowPieces
            profileChanged = true
        }
        if (crownOfAvarice) {
            if (!profile.ownedCrownOfAvarice || crownOfAvariceCoins > profile.ownedCrownOfAvariceCoins) {
                profile.ownedCrownOfAvarice = true
                profile.ownedCrownOfAvariceCoins = maxOf(profile.ownedCrownOfAvariceCoins, crownOfAvariceCoins)
                profileChanged = true
            }
        }

        if (profileChanged) {
            MagicFindProfile.save()
        }

        MagicFindProfile.live = LiveGearSnapshot(
            scanned = true,
            liveMagicFind = liveMf,
            liveTracking = liveTracking,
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
            bobbinTimeMinTier = bobbinMinResolved,
            bobbinTimeMaxTier = bobbinMax,
            magmaLordPieces = magmaLordPieces,
            habaneroPieces = habaneroPieces,
            habaneroMinTier = habMinResolved,
            sorrowHelmetEquipped = sorrowHelmet,
            sorrowPieces = sorrowPieces,
            shurikenCount = shurikenCount,
            crownOfAvariceEquipped = crownOfAvarice,
            crownOfAvariceCoins = crownOfAvariceCoins,
            crownOfGreedEquipped = crownOfGreed,
        )
    }

    private fun isTrackedMenuTitle(title: String): Boolean {
        val lower = title.lowercase()
        // Allow Doug's Events / Carnival Shop and Community Shop even though they contain "shop"
        val isAllowedShop = "event shop" in lower || "events shop" in lower || "carnival" in lower ||
            "doug" in lower || "community shop" in lower || "elizabeth" in lower
        // Never scan Bazaar / Auction House / Generic NPC Shop / Crafting / Collections menus
        if ("bazaar" in lower || "auction" in lower || "manage orders" in lower || "confirm" in lower ||
            "collection" in lower || "recipes" in lower || "merchant" in lower || "trade" in lower ||
            ("shop" in lower && !isAllowedShop)
        ) {
            return false
        }
        return ("magic find" in lower && ("flat bonuses" in lower || "bonuses" in lower || "breakdown" in lower)) ||
            ("tracking" in lower && ("flat bonuses" in lower || "bonuses" in lower || "breakdown" in lower)) ||
            isAccessoryBagTitle(lower) ||
            "attribute" in lower ||
            "hunting box" in lower ||
            "shards" in lower ||
            "beacon" in lower ||
            isPetsMenuTitle(lower) ||
            "active effects" in lower ||
            "booster cookie" in lower ||
            "account & profile upgrades" in lower ||
            "account upgrades" in lower ||
            "profile upgrades" in lower ||
            "community shop" in lower ||
            "elizabeth" in lower ||
            "event shop" in lower ||
            "events shop" in lower ||
            "carnival" in lower ||
            "doug" in lower ||
            "year of the witch" in lower ||
            "alcina" in lower ||
            "witch" in lower ||
            "wardrobe" in lower ||
            "your skills" in lower ||
            lower == "skills" ||
            "slayer" in lower ||
            "heart of the forest" in lower ||
            isPossibleBestiaryTitle(lower)
    }

    private fun isPossibleBestiaryTitle(lower: String): Boolean {
        return "bestiary" in lower ||
            "fishing" in lower ||
            "crimson isle" in lower ||
            "mythological" in lower ||
            "the end" in lower ||
            "dwarven" in lower ||
            "the mist" in lower ||
            "winter" in lower ||
            "spooky" in lower ||
            "shark" in lower ||
            "water" in lower ||
            "lava" in lower ||
            "hotspot" in lower ||
            "catacombs" in lower ||
            "bayou" in lower
    }

    private fun isAccessoryBagTitle(lower: String): Boolean {
        if ("upgrade" in lower || "missing" in lower || "power" in lower || "tuning" in lower || "enrichment" in lower) {
            return false
        }
        return ACCESSORY_BAG_TITLE_REGEX.matches(lower)
    }

    private fun isPetsMenuTitle(lower: String): Boolean {
        if ("pet item" in lower || "pet rules" in lower || "autopet" in lower || "kat" in lower) return false
        return PETS_TITLE_REGEX.matches(lower) ||
            lower.startsWith("pets:") ||
            lower.startsWith("pets ") ||
            lower.endsWith(" pets") ||
            lower == "your pets"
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
            "magic find" in lowerTitle && ("flat bonuses" in lowerTitle || "bonuses" in lowerTitle || "breakdown" in lowerTitle) ->
                scanMagicFindFlatBonuses(stacks)
            "tracking" in lowerTitle && ("flat bonuses" in lowerTitle || "bonuses" in lowerTitle || "breakdown" in lowerTitle) ->
                scanTrackingFlatBonuses(stacks)
            isAccessoryBagTitle(lowerTitle) -> scanAccessoryBag(stacks)
            "attribute" in lowerTitle || "hunting box" in lowerTitle || "shards" in lowerTitle -> scanAttributeShards(stacks)
            "beacon" in lowerTitle -> scanBeaconMenu(title, stacks)
            isPetsMenuTitle(lowerTitle) -> scanPetsMenu(stacks)
            "active effects" in lowerTitle || "booster cookie" in lowerTitle -> scanEffectsMenu(stacks)
            "account & profile upgrades" in lowerTitle || "account upgrades" in lowerTitle ||
                "profile upgrades" in lowerTitle || "community shop" in lowerTitle || "elizabeth" in lowerTitle ->
                scanElizabethMenu(stacks)
            "event shop" in lowerTitle || "events shop" in lowerTitle || "carnival" in lowerTitle || "doug" in lowerTitle ->
                scanEventsShopMenu(stacks)
            "year of the witch" in lowerTitle || "alcina" in lowerTitle || "witch" in lowerTitle ->
                scanWitchMenu(stacks)
            "wardrobe" in lowerTitle -> scanWardrobeMenu(stacks)
            "your skills" in lowerTitle || lowerTitle == "skills" -> scanSkillsMenu(stacks)
            "slayer" in lowerTitle -> scanSlayerMenu(stacks)
            "heart of the forest" in lowerTitle -> scanHotfMenu(stacks)
            isPossibleBestiaryTitle(lowerTitle) -> scanBestiaryMenu(stacks)
        }
    }

    /**
     * Scans Hypixel's "Magic Find ➜ Flat Bonuses" menu (/stats -> Magic Find -> Flat Bonuses),
     * auto-filling Beacon, Combat, Cookie, God Pot, Pet Score, Divine Gifts, Elizabeth, Century Cake,
     * Cinderbat, and unconditional MF accessories in ONE single click!
     */
    private fun scanMagicFindFlatBonuses(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        val repo = MagicFindRepository.current
        var foundBeacon = false
        var foundCookie = false
        var foundGodPot = false
        var foundAnyBonus = false

        val accLookup = mutableMapOf<String, String>()
        for (line in repo.accessoryLines) {
            for (tier in line.tiers) {
                accLookup[tier.name.lowercase()] = tier.skyblockId
            }
        }

        for (stack in stacks) {
            val rawName = stripFormatting(stack.hoverName.string).trim()
            val name = rawName.removePrefix("✯").trim()
            val lower = name.lowercase()
            val lore = getLoreLines(stack)

            var value: Double? = null
            for (line in lore) {
                FLAT_BONUS_VALUE_REGEX.find(line)?.let { m ->
                    value = m.groupValues[1].replace(",", "").toDoubleOrNull()
                }
            }
            val v = value ?: continue
            foundAnyBonus = true

            when {
                "beacon" in lower -> {
                    foundBeacon = true
                    profile.beaconScanned = true
                    profile.beaconMfFromStats = v
                    profile.beaconFuelActive = v > 0.0
                    profile.beaconMagicFindSelected = v > 0.0
                    if (v >= 3.0) {
                        profile.beaconTier = 5
                        profile.beaconScorchedCrystal = true
                    } else if (v > 0.0) {
                        profile.beaconTier = maxOf(profile.beaconTier, (v / 0.5).roundToInt().coerceIn(1, 5))
                    }
                }
                "combat" in lower -> {
                    profile.combatMfFromStats = v
                    // Combat 60 = +20 MF
                    if (v >= 20.0) {
                        profile.combatLevel = 60
                    } else if (profile.combatLevel < 0 && v > 0.0) {
                        profile.combatLevel = ((v / 20.0) * 60.0).roundToInt().coerceIn(1, 60)
                    }
                }
                "cookie" in lower -> {
                    foundCookie = true
                    profile.boosterCookieActive = v > 0.0
                }
                "god potion" in lower || "magic find potion" in lower || "potion" in lower -> {
                    foundGodPot = true
                    profile.godPotionActive = v > 0.0
                }
                "pet score" in lower -> {
                    profile.petsScanned = true
                    profile.petScoreMfFromStats = v
                }
                "cinderbat" in lower || lower == "magic find" || "attribute" in lower -> {
                    profile.shardsScanned = true
                    val lvl = (v / 0.5).roundToInt().coerceIn(0, 10)
                    profile.shardLevels["cinderbat"] = maxOf(profile.shardLevels["cinderbat"] ?: 0, lvl)
                }
                "divine gift" in lower -> {
                    profile.divineGiftsConsumed = v.roundToInt().coerceIn(0, 5)
                    MagicFindIcons.capture("perm_divine_gift", stack)
                }
                "account" in lower || "community" in lower || "elizabeth" in lower || "profile upgrade" in lower -> {
                    profile.elizabethMfLevel = v.roundToInt().coerceIn(0, 5)
                }
                "diana's bookshelf" in lower || "dianas bookshelf" in lower -> {
                    profile.dianasBookshelfConsumed = v > 0.0
                    profile.manualOverrides["perm_dianas_bookshelf"] = v > 0.0
                }
                "necron's ladder" in lower || "necrons ladder" in lower -> {
                    profile.necronsLadderConsumed = v > 0.0
                    profile.manualOverrides["perm_necrons_ladder"] = v > 0.0
                }
                "century cake" in lower -> {
                    if (v > 0.0 && profile.centuryCakeExpiresAtMs <= System.currentTimeMillis()) {
                        profile.centuryCakeExpiresAtMs = System.currentTimeMillis() + 24L * 3_600_000L
                    }
                    MagicFindIcons.capture("consumable_century_cake", stack)
                }
                "celestial mason jar" in lower || "mason jar" in lower -> {
                    profile.celestialMasonJarActive = v > 0.0
                    profile.manualOverrides["consumable_celestial_jar"] = v > 0.0
                    MagicFindIcons.capture("consumable_celestial_jar", stack)
                }
                else -> {
                    // Only count an accessory in Flat Bonuses if it actually grants positive Magic Find!
                    if (v > 0.0) {
                        for (line in repo.accessoryLines) {
                            for (tier in line.tiers) {
                                if (lower == tier.name.lowercase() || lower.contains(tier.name.lowercase())) {
                                    profile.accessoriesScanned = true
                                    profile.obtainedAccessoryIds.add(tier.skyblockId)
                                    MagicFindIcons.capture("acc_${line.id}", stack)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (foundAnyBonus) {
            profile.flatBonusesScanned = true
            // If Beacon / Cookie / God Pot weren't listed in Flat Bonuses, we know they're currently inactive!
            if (!foundBeacon && profile.beaconMfFromStats >= 0.0) {
                profile.beaconMfFromStats = 0.0
                profile.beaconMagicFindSelected = false
            }
            if (!foundCookie && profile.boosterCookieActive == null) {
                profile.boosterCookieActive = false
            }
            if (!foundGodPot && profile.godPotionActive == null) {
                profile.godPotionActive = false
            }
            MagicFindProfile.save()
        }
    }

    /**
     * Scans Hypixel's "Tracking ➜ Flat Bonuses" menu (/stats -> Tracking -> Flat Bonuses),
     * auto-filling Beacon, Enderman Slayer IX, Brain Food, Diana's Bookshelf, Celestial Mason Jar,
     * Hephaestus' Century Cake, Dodo Shard, Future Calories Talisman, and Beastslayer's Codex!
     */
    private fun scanTrackingFlatBonuses(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var foundBeacon = false
        var foundAnyBonus = false

        for (stack in stacks) {
            val rawName = stripFormatting(stack.hoverName.string).trim()
            val name = rawName.trimStart { !it.isLetterOrDigit() }
            val lower = name.lowercase()
            val lore = getLoreLines(stack)

            var value: Double? = null
            for (line in lore) {
                FLAT_BONUS_VALUE_REGEX.find(line)?.let { m ->
                    value = m.groupValues[1].replace(",", "").toDoubleOrNull()
                }
            }
            val v = value ?: continue
            foundAnyBonus = true

            when {
                "beacon" in lower -> {
                    foundBeacon = true
                    profile.beaconScanned = true
                    profile.trackingBeaconFromStats = v
                    profile.beaconFuelActive = v > 0.0
                    profile.trackingBeaconSelected = v > 0.0
                    if (v >= 3.0) {
                        profile.beaconTier = 5
                        profile.beaconScorchedCrystal = true
                    } else if (v > 0.0) {
                        profile.beaconTier = maxOf(profile.beaconTier, (v / 0.5).roundToInt().coerceIn(1, 5))
                    }
                }
                "enderman slayer" in lower || "voidgloom" in lower -> {
                    if (v >= 5.0) {
                        profile.endermanSlayerLevel = 9
                    }
                }
                "brain food" in lower -> {
                    profile.brainFoodConsumed = v.roundToInt().coerceIn(0, 5)
                    MagicFindIcons.capture("tracking_brain_food", stack)
                }
                "diana's bookshelf" in lower || "dianas bookshelf" in lower -> {
                    profile.dianasBookshelfConsumed = v > 0.0
                    profile.manualOverrides["perm_dianas_bookshelf"] = v > 0.0
                }
                "celestial mason jar" in lower || "mason jar" in lower -> {
                    profile.celestialMasonJarActive = v > 0.0
                    profile.manualOverrides["consumable_celestial_jar"] = v > 0.0
                    MagicFindIcons.capture("consumable_celestial_jar", stack)
                }
                "hephaestus" in lower || "century cake" in lower -> {
                    if (v > 0.0 && profile.hephaestusCakeExpiresAtMs <= System.currentTimeMillis()) {
                        profile.hephaestusCakeExpiresAtMs = System.currentTimeMillis() + 24L * 3_600_000L
                    }
                    MagicFindIcons.capture("tracking_hephaestus_cake", stack)
                }
                "dodo" in lower || lower == "tracking" || "attribute" in lower -> {
                    profile.shardsScanned = true
                    val lvl = (v / 0.5).roundToInt().coerceIn(0, 10)
                    profile.shardLevels["dodo"] = maxOf(profile.shardLevels["dodo"] ?: 0, lvl)
                }
                "future calories" in lower -> {
                    if (v > 0.0) {
                        profile.accessoriesScanned = true
                        profile.obtainedAccessoryIds.add("FUTURE_CALORIES")
                        MagicFindIcons.capture("tracking_future_calories", stack)
                    }
                }
                "beastslayer" in lower -> {
                    if (v > 0.0) {
                        profile.accessoriesScanned = true
                        profile.obtainedAccessoryIds.add("BEASTSLAYERS_CODEX")
                        val inferredRarity = when {
                            v >= 2.0 -> "MYTHIC"
                            v >= 1.0 -> "LEGENDARY"
                            else -> profile.beastslayersCodexRarity
                        }
                        if (inferredRarity.isNotBlank()) {
                            profile.beastslayersCodexRarity = pickHigherRarity(profile.beastslayersCodexRarity, inferredRarity)
                        }
                        MagicFindIcons.capture("tracking_beastslayers_codex", stack)
                    }
                }
            }
        }

        if (foundAnyBonus) {
            profile.trackingFlatBonusesScanned = true
            if (!foundBeacon && profile.trackingBeaconFromStats >= 0.0) {
                profile.trackingBeaconFromStats = 0.0
                profile.trackingBeaconSelected = false
            }
            MagicFindProfile.save()
        }
    }

    private fun scanAccessoryBag(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        val repo = MagicFindRepository.current
        var foundAny = false

        val idToLineId = mutableMapOf<String, String>()
        val nameToTierIdAndLine = mutableListOf<Triple<String, String, String>>()
        for (line in repo.accessoryLines) {
            for (tier in line.tiers) {
                idToLineId[tier.skyblockId.uppercase()] = line.id
                nameToTierIdAndLine += Triple(tier.name.lowercase(), tier.skyblockId.uppercase(), line.id)
            }
        }

        for (stack in stacks) {
            val sbId = getSkyBlockId(stack).uppercase()
            // Require an actual SkyBlock item ID (prevents menu buttons / placeholder previews from causing false positives!)
            if (sbId.isBlank()) continue
            val cleanName = stripFormatting(stack.hoverName.string).trim().lowercase()
            val lore = getLoreLines(stack)
            val isAccessory = lore.any {
                it.contains("ACCESSORY", ignoreCase = true) || it.contains("HATCESSORY", ignoreCase = true)
            }
            if (!isAccessory) continue
            // Reject any preview/locked/shop tooltips just in case
            val isPreview = lore.any {
                it.contains("Not unlocked", ignoreCase = true) ||
                    it.contains("Click to buy", ignoreCase = true) ||
                    it.contains("Costs:", ignoreCase = true) ||
                    it.contains("Missing Accessory", ignoreCase = true)
            }
            if (isPreview) continue

            foundAny = true
            profile.obtainedAccessoryIds.add(sbId)
            idToLineId[sbId]?.let { lineId ->
                MagicFindIcons.capture("acc_$lineId", stack)
            }

            // Tracking accessories (Future Calories Talisman & Beastslayer's Codex rarity)
            if (sbId == "FUTURE_CALORIES" || sbId == "FUTURE_CALORIES_TALISMAN" || cleanName.contains("future calories")) {
                profile.obtainedAccessoryIds.add("FUTURE_CALORIES")
                MagicFindIcons.capture("tracking_future_calories", stack)
            }
            if (sbId == "BEASTSLAYERS_CODEX" || cleanName.contains("beastslayer's codex")) {
                profile.obtainedAccessoryIds.add("BEASTSLAYERS_CODEX")
                extractRarity(lore)?.let { rarity ->
                    profile.beastslayersCodexRarity = pickHigherRarity(profile.beastslayersCodexRarity, rarity)
                }
                MagicFindIcons.capture("tracking_beastslayers_codex", stack)
            }

            // Also match by exact accessory display name (handles Hypixel ID aliases like Shark Tooth Necklace -> Shark Tooth Heirloom)
            for ((knownName, canonicalId, lineId) in nameToTierIdAndLine) {
                if (cleanName == knownName || cleanName.endsWith(" $knownName")) {
                    profile.obtainedAccessoryIds.add(canonicalId)
                    MagicFindIcons.capture("acc_$lineId", stack)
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
        val mfShardDefs = MagicFindRepository.current.shards
        val trackingShardDefs = TrackingRepository.current.shards
        var changed = false

        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            val lore = getLoreLines(stack)
            val lowerName = name.lowercase()
            val lowerLore = lore.joinToString("\n").lowercase()

            if (lowerName.isEmpty() || lowerName == "close" || lowerName == "go back" ||
                lowerName.contains("next page") || lowerName.contains("previous page")
            ) continue

            // Scan Magic Find shards (protect "magic find" so other shards mentioning MF never overwrite Cinderbat!)
            for (def in mfShardDefs) {
                val matchesName = def.matchKeywords.any { kw ->
                    if (kw == "magic find") {
                        lowerName == "magic find" || lowerName.startsWith("magic find ")
                    } else {
                        lowerName == kw || lowerName.startsWith("$kw ") || lowerName.contains(kw)
                    }
                }
                val matchesLore = def.matchKeywords.any { kw ->
                    kw != "magic find" && lowerLore.contains(kw)
                } && (lowerLore.contains("magic find") || lowerLore.contains("shard") || lowerLore.contains("level"))

                if (matchesName || matchesLore) {
                    val level = extractAttributeLevel(name, lore)
                    val prev = profile.shardLevels[def.id]
                    if (prev == null || level > prev) {
                        profile.shardLevels[def.id] = level.coerceIn(0, def.maxLevel)
                        changed = true
                    }
                    extractRarity(lore)?.let { rarity ->
                        if (profile.shardRarities[def.id] != rarity) {
                            profile.shardRarities[def.id] = rarity
                            changed = true
                        }
                    }
                    val safeIconCapture = if (def.id == "cinderbat") {
                        matchesName && ("cinderbat" in lowerName || "cinderbat" in lowerLore)
                    } else {
                        matchesName
                    }
                    if (safeIconCapture) {
                        MagicFindIcons.capture("shard_${def.id}", stack)
                    }
                    if (!profile.shardsScanned) {
                        profile.shardsScanned = true
                        changed = true
                    }
                }
            }

            // Scan Tracking shards (protect "tracking" keyword so it never collides with "echo of tracking")
            for (def in trackingShardDefs) {
                val matchesName = def.matchKeywords.any { kw ->
                    if (kw == "tracking") {
                        lowerName == "tracking" || lowerName.startsWith("tracking ")
                    } else {
                        lowerName == kw || lowerName.startsWith("$kw ") || lowerName.contains(kw)
                    }
                }
                val matchesLore = def.matchKeywords.any { kw ->
                    kw != "tracking" && lowerLore.contains(kw)
                } && (lowerLore.contains("tracking") || lowerLore.contains("tracker") || lowerLore.contains("echo") || lowerLore.contains("shard") || lowerLore.contains("level"))

                if (matchesName || matchesLore) {
                    val level = extractAttributeLevel(name, lore)
                    val prev = profile.shardLevels[def.id]
                    if (prev == null || level > prev) {
                        profile.shardLevels[def.id] = level.coerceIn(0, def.maxLevel)
                        changed = true
                    }
                    val rarity = extractRarity(lore) ?: def.rarity
                    if (profile.shardRarities[def.id] != rarity) {
                        profile.shardRarities[def.id] = rarity
                        changed = true
                    }
                    MagicFindIcons.capture("shard_${def.id}", stack)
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

    private fun scanBeaconMenu(title: String, stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var tier = profile.beaconTier
        var mfSelected = profile.beaconMagicFindSelected
        var trackingSelected = profile.trackingBeaconSelected
        var fuelActive = false
        var scorched = profile.beaconScorchedCrystal
        var parsedDurationMs = -1L

        BEACON_TIER_REGEX.find(title)?.let {
            tier = maxOf(tier, parseRomanOrInt(it.groupValues[1]))
        }

        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            val lore = getLoreLines(stack)
            val joined = lore.joinToString("\n")

            // Top Beacon item (e.g. "Beacon V" or lore mentioning tier)
            BEACON_TIER_REGEX.find(name)?.let {
                tier = maxOf(tier, parseRomanOrInt(it.groupValues[1]))
            }
            for (line in lore) {
                BEACON_TIER_REGEX.find(line)?.let {
                    tier = maxOf(tier, parseRomanOrInt(it.groupValues[1]))
                }

                // Exact format from Hypixel's Beacon Power item:
                // "Power Remaining: 1d 23h 59m 2s"
                POWER_REMAINING_REGEX.find(line)?.let { m ->
                    val rawDuration = m.groupValues[1].trim()
                    val ms = parseDurationToMs(rawDuration)
                    if (ms > 0L) {
                        fuelActive = true
                        parsedDurationMs = ms
                    } else if (rawDuration.contains("None", ignoreCase = true) || rawDuration == "0s") {
                        fuelActive = false
                        parsedDurationMs = 0L
                    }
                }

                // "Crystal used: Scorched Power Crystal"
                if (line.contains("Crystal used:", ignoreCase = true)) {
                    scorched = line.contains("Scorched", ignoreCase = true)
                }

                // Stat selector tooltip: "Current Stat: Magic Find" or "Current Stat: Tracking"
                if (line.contains("Current Stat:", ignoreCase = true) || line.contains("Selected Stat:", ignoreCase = true)) {
                    mfSelected = line.contains("Magic Find", ignoreCase = true)
                    trackingSelected = line.contains("Tracking", ignoreCase = true)
                }
                BEACON_STAT_VALUE_REGEX.find(line)?.let { m ->
                    val mfVal = m.groupValues[1].toDoubleOrNull()
                    if (mfVal != null && mfVal > 0.0) {
                        val inferredTier = if (scorched && mfVal > 0.5) {
                            ((mfVal - 0.5) / 0.5).roundToInt()
                        } else {
                            (mfVal / 0.5).roundToInt()
                        }
                        if (inferredTier in 1..5) {
                            tier = maxOf(tier, inferredTier)
                        }
                    }
                }
            }

            // Inside the Change Stat sub-menu ("Beacon" stat picker)
            if (name.contains("Magic Find", ignoreCase = true) &&
                (joined.contains("Selected", ignoreCase = true) || joined.contains("Active", ignoreCase = true))
            ) {
                mfSelected = true
                trackingSelected = false
            }
            if (name.contains("Tracking", ignoreCase = true) &&
                (joined.contains("Selected", ignoreCase = true) || joined.contains("Active", ignoreCase = true))
            ) {
                trackingSelected = true
                mfSelected = false
            }
        }

        profile.beaconScanned = true
        if (tier > 0) profile.beaconTier = tier.coerceIn(1, 5)
        profile.beaconMagicFindSelected = mfSelected
        profile.trackingBeaconSelected = trackingSelected
        profile.beaconFuelActive = fuelActive
        profile.beaconScorchedCrystal = scorched
        if (parsedDurationMs >= 0L) {
            profile.beaconPowerExpiresAtMs = if (parsedDurationMs > 0L) {
                System.currentTimeMillis() + parsedDurationMs
            } else {
                0L
            }
        }
        MagicFindProfile.save()
    }

    private fun scanPetsMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var changed = false

        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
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
                if (petName.isNotEmpty()) {
                    if (profile.ownedPets.add(petName)) {
                        changed = true
                    }
                    extractRarity(lore)?.let { rarity ->
                        val normKey = petName.lowercase()
                            .removeSuffix("✦")
                            .trim()
                        val best = pickHigherRarity(profile.ownedPetRarities[normKey].orEmpty(), rarity)
                        if (profile.ownedPetRarities[normKey] != best) {
                            profile.ownedPetRarities[normKey] = best
                            changed = true
                        }
                    }
                    when {
                        petName.contains("Baby Yeti", ignoreCase = true) -> MagicFindIcons.capture("pet_baby_yeti", stack)
                        petName.contains("Megalodon", ignoreCase = true) -> MagicFindIcons.capture("pet_megalodon", stack)
                        petName.contains("Griffin", ignoreCase = true) -> MagicFindIcons.capture("pet_griffin", stack)
                        petName.contains("Mole", ignoreCase = true) -> MagicFindIcons.capture("pet_mole", stack)
                    }
                    if (!profile.petsScanned) {
                        profile.petsScanned = true
                        changed = true
                    }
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
                if (!active && profile.godPotExpiresAtMs != 0L) {
                    profile.godPotExpiresAtMs = 0L
                    changed = true
                } else if (active) {
                    val durMs = parseDurationToMs(lore)
                    if (durMs > 0L) {
                        val newExp = System.currentTimeMillis() + durMs
                        if (kotlin.math.abs(newExp - profile.godPotExpiresAtMs) > 60_000L) {
                            profile.godPotExpiresAtMs = newExp
                            changed = true
                        }
                    }
                }
            }
            if (name.contains("Booster Cookie", ignoreCase = true)) {
                val active = !lore.contains("Not active", ignoreCase = true) && !lore.contains("None", ignoreCase = true)
                if (profile.boosterCookieActive != active) {
                    profile.boosterCookieActive = active
                    changed = true
                }
                if (!active && profile.cookieExpiresAtMs != 0L) {
                    profile.cookieExpiresAtMs = 0L
                    changed = true
                } else if (active) {
                    val durMs = parseDurationToMs(lore)
                    if (durMs > 0L) {
                        val newExp = System.currentTimeMillis() + durMs
                        if (kotlin.math.abs(newExp - profile.cookieExpiresAtMs) > 60_000L) {
                            profile.cookieExpiresAtMs = newExp
                            changed = true
                        }
                    }
                }
            }
        }
        if (changed) MagicFindProfile.save()
    }

    /**
     * Scans Hypixel /be Bestiary mob pages zero-lag to extract per-mob Bestiary Magic Find & real mob head icons!
     * Strictly verifies Bestiary lore markers so non-Bestiary menus are never touched.
     */
    private fun scanBestiaryMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var changed = false

        for (stack in stacks) {
            val rawName = stripFormatting(stack.hoverName.string).trim()
            if (rawName.isBlank()) continue
            val lore = getLoreLines(stack)
            if (lore.isEmpty()) continue

            val joinedLower = lore.joinToString("\n").lowercase()
            val isBestiaryEntry = "kills:" in joinedLower ||
                "progress to tier" in joinedLower ||
                "bestiary" in joinedLower ||
                ("magic find" in joinedLower && ("tier" in joinedLower || "maxed" in joinedLower || "deaths:" in joinedLower))
            if (!isBestiaryEntry) continue

            val strippedBaseName = BESTIARY_TIER_SUFFIX_REGEX.replace(rawName, "").trim().lowercase()
            val mob = MagicFindCatalog.BESTIARY_MOBS.firstOrNull { def ->
                def.matchKeywords.any { kw ->
                    strippedBaseName == kw ||
                        strippedBaseName.endsWith(" $kw") ||
                        (kw.length >= 6 && strippedBaseName.contains(kw))
                }
            } ?: continue

            // 1. Parse exact "+X ★/✯ Magic Find" from cumulative stats BEFORE "Progress to Tier" / "Next Tier"
            var parsedMf = -1
            for (line in lore) {
                val lowerLine = line.lowercase()
                if ("progress to tier" in lowerLine || "next tier" in lowerLine || ("tier " in lowerLine && "rewards" in lowerLine)) {
                    break
                }
                BEACON_STAT_VALUE_REGEX.find(line)?.let { m ->
                    val v = m.groupValues[1].toDoubleOrNull()?.roundToInt()
                    if (v != null && v >= 0) {
                        parsedMf = maxOf(parsedMf, v)
                    }
                }
            }

            val isMaxedInLore = "(max!)" in joinedLower ||
                "100% (max" in joinedLower ||
                "maxed" in joinedLower ||
                "max tier" in joinedLower

            // 2. Fallback: parse Roman/numeric tier suffix from item title (e.g. "Lord Jawbus XV" -> 15 * 3 = 45 ✯)
            val defaultMaxMf = mob.maxTier * mob.mfPerTier
            if (parsedMf < 0) {
                val suffixMatch = BESTIARY_TIER_SUFFIX_REGEX.find(rawName)
                parsedMf = if (suffixMatch != null) {
                    parseRomanOrInt(suffixMatch.groupValues[1]) * mob.mfPerTier
                } else if (isMaxedInLore) {
                    defaultMaxMf
                } else {
                    0
                }
            }

            val effectiveMaxMf = if (isMaxedInLore && parsedMf > 0) {
                if (profile.bestiaryMaxMf[mob.id] != parsedMf) {
                    profile.bestiaryMaxMf[mob.id] = parsedMf
                    changed = true
                }
                parsedMf
            } else {
                maxOf(defaultMaxMf, parsedMf)
            }

            val clamped = parsedMf.coerceIn(0, effectiveMaxMf)
            if (profile.bestiaryTiers[mob.id] != clamped) {
                profile.bestiaryTiers[mob.id] = clamped
                changed = true
            }
            if (!profile.bestiaryScanned) {
                profile.bestiaryScanned = true
                changed = true
            }
            MagicFindIcons.capture("be_${mob.id}", stack)
        }

        if (changed) {
            MagicFindProfile.save()
        }
    }

    private fun scanElizabethMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            if (!name.contains("Magic Find", ignoreCase = true)) continue
            val lore = getLoreLines(stack)
            val joined = lore.joinToString("\n")
            val maxHit = lore.any {
                it.contains("MAXED", ignoreCase = true) ||
                    it.contains("Max Tier", ignoreCase = true) ||
                    it.contains("Max Level", ignoreCase = true) ||
                    it.contains("5/5", ignoreCase = true)
            }
            val parsedBonus = BEACON_STAT_VALUE_REGEX.find(joined)?.groupValues?.get(1)?.toDoubleOrNull()?.roundToInt()
            val level = when {
                maxHit -> 5
                parsedBonus != null && parsedBonus in 0..5 -> parsedBonus
                else -> extractTierLevel(name, lore, maxLevel = 5)
            }
            if (level in 0..5 && level != profile.elizabethMfLevel) {
                profile.elizabethMfLevel = level
                MagicFindProfile.save()
            }
            return
        }
    }

    private fun scanEventsShopMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var changed = false
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            val lower = name.lowercase()
            val lore = getLoreLines(stack)
            when {
                "denture collector" in lower -> {
                    val lvl = extractTierLevel(name, lore, maxLevel = 3)
                    if (lvl in 0..3 && lvl != profile.dougDentureLevel) {
                        profile.dougDentureLevel = lvl
                        changed = true
                    }
                    MagicFindIcons.capture("doug_denture_collector", stack)
                }
                "diana's favor" in lower || "dianas favor" in lower -> {
                    val lvl = extractTierLevel(name, lore, maxLevel = 3)
                    if (lvl in 0..3 && lvl != profile.dougDianaLevel) {
                        profile.dougDianaLevel = lvl
                        changed = true
                    }
                    MagicFindIcons.capture("doug_dianas_favor", stack)
                }
            }
        }
        if (changed) MagicFindProfile.save()
    }

    private fun scanWitchMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var changed = false
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            val lower = name.lowercase()
            val stew = MagicFindCatalog.WITCH_STEWS.firstOrNull { def ->
                lower.contains(def.name.lowercase())
            } ?: continue

            val lore = getLoreLines(stack)
            val joined = lore.joinToString("\n").lowercase()
            val consumed = ("already" in joined && ("consumed" in joined || "claimed" in joined || "brewed" in joined || "drank" in joined)) ||
                "consumed!" in joined ||
                "✓" in joined ||
                "unlocked!" in joined ||
                "completed" in joined
            if (consumed && profile.consumedWitchStews.add(stew.id)) {
                changed = true
            }
            if (!profile.witchStewsScanned) {
                profile.witchStewsScanned = true
                changed = true
            }
            MagicFindIcons.capture("witch_${stew.id}", stack)
        }
        if (changed) MagicFindProfile.save()
    }

    private fun scanWardrobeMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        var magmaLord = 0
        var sorrow = 0
        var bobbin = 0
        var bobbinMin = Int.MAX_VALUE
        var bobbinMax = 0
        var habanero = 0
        var habMin = Int.MAX_VALUE

        for (stack in stacks) {
            val sbId = getSkyBlockId(stack)
            val cleanName = stripFormatting(stack.hoverName.string)
            val enchants = getEnchantments(stack)
            val lore = getLoreLines(stack)
            if (sbId.contains("MAGMA_LORD", ignoreCase = true) || cleanName.contains("Magma Lord", ignoreCase = true)) {
                magmaLord++
                MagicFindIcons.capture("armor_magma_lord", stack)
            }
            if (sbId.startsWith("SORROW_", ignoreCase = true) ||
                cleanName.contains("Sorrow Helmet", ignoreCase = true) ||
                cleanName.contains("Sorrow Chestplate", ignoreCase = true) ||
                cleanName.contains("Sorrow Leggings", ignoreCase = true) ||
                cleanName.contains("Sorrow Boots", ignoreCase = true)
            ) {
                sorrow++
                MagicFindIcons.capture("combat_sorrow_armor", stack)
            }
            val b = enchants["ultimate_bobbin_time"] ?: findEnchantInLore(lore, BOBBIN_LORE_REGEX)
            if (b > 0) {
                bobbin++
                bobbinMin = minOf(bobbinMin, b)
                bobbinMax = maxOf(bobbinMax, b)
            }
            val h = enchants["ultimate_habanero_tactics"] ?: findEnchantInLore(lore, HABANERO_LORE_REGEX)
            if (h > 0) {
                habanero++
                habMin = minOf(habMin, h)
            }
        }

        var changed = false
        val clampedMagma = magmaLord.coerceAtMost(4)
        if (clampedMagma > profile.ownedMagmaLordPieces) {
            profile.ownedMagmaLordPieces = clampedMagma
            changed = true
        }
        val clampedSorrow = sorrow.coerceAtMost(4)
        if (clampedSorrow > profile.ownedSorrowPieces) {
            profile.ownedSorrowPieces = clampedSorrow
            changed = true
        }
        val clampedBobbin = bobbin.coerceAtMost(4)
        val bMin = if (bobbinMin == Int.MAX_VALUE) 0 else bobbinMin
        if (clampedBobbin > profile.ownedBobbinPieces ||
            (clampedBobbin == profile.ownedBobbinPieces && bobbinMax > profile.ownedBobbinMaxTier)
        ) {
            profile.ownedBobbinPieces = clampedBobbin
            profile.ownedBobbinMinTier = bMin
            profile.ownedBobbinMaxTier = bobbinMax
            changed = true
        }
        val clampedHab = habanero.coerceAtMost(4)
        val hMin = if (habMin == Int.MAX_VALUE) 0 else habMin
        if (clampedHab > profile.ownedHabaneroPieces ||
            (clampedHab == profile.ownedHabaneroPieces && hMin > profile.ownedHabaneroMinTier)
        ) {
            profile.ownedHabaneroPieces = clampedHab
            profile.ownedHabaneroMinTier = hMin
            changed = true
        }
        if (changed) MagicFindProfile.save()
    }

    private fun extractTierLevel(name: String, lore: List<String>, maxLevel: Int): Int {
        if (lore.any { it.contains("MAXED", ignoreCase = true) || it.contains("Max Tier", ignoreCase = true) || it.contains("Max Level", ignoreCase = true) }) {
            return maxLevel
        }
        if (lore.any { it.contains("Not unlocked", ignoreCase = true) || (it.contains("Locked", ignoreCase = true) && !it.contains("Unlocked", ignoreCase = true)) }) {
            return 0
        }
        for (line in lore) {
            LEVEL_SLASH_REGEX.find(line)?.let { m ->
                val cur = m.groupValues[1].toIntOrNull()
                val denom = m.groupValues[2].toIntOrNull()
                if (cur != null && denom == maxLevel) {
                    return cur.coerceIn(0, maxLevel)
                }
            }
            LEVEL_WORD_REGEX.find(line)?.let { m ->
                val v = parseRomanOrInt(m.groupValues[1])
                if (v in 0..maxLevel) return v
            }
        }
        ROMAN_SUFFIX_REGEX.find(name)?.let { m ->
            val v = parseRomanOrInt(m.groupValues[1])
            if (v in 0..maxLevel) return v
        }
        return 0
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

    private fun scanSlayerMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string)
            if (!name.contains("Voidgloom", ignoreCase = true) && !name.contains("Enderman Slayer", ignoreCase = true)) continue
            val lore = getLoreLines(stack)
            val joined = lore.joinToString("\n")
            val match = Regex("Enderman Slayer\\s+LVL\\s+(\\d+)", RegexOption.IGNORE_CASE).find(joined)
                ?: Regex("Level\\s+(\\d+|IX|VIII|VII|VI|V|IV|III|II|I)\\b", RegexOption.IGNORE_CASE).find(joined)
            val lvl = match?.let { parseRomanOrInt(it.groupValues[1]) }
                ?: if (lore.any { it.contains("MAXED", ignoreCase = true) }) 9 else -1
            if (lvl in 0..9 && lvl > profile.endermanSlayerLevel) {
                profile.endermanSlayerLevel = lvl
                MagicFindProfile.save()
                return
            }
        }
    }

    private fun scanHotfMenu(stacks: List<ItemStack>) {
        val profile = MagicFindProfile.data
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string)
            if (!name.contains("Center of the Forest", ignoreCase = true)) continue
            val lore = getLoreLines(stack)
            val lvl = extractAttributeLevel(name, lore)
            if (lvl >= 4 && !profile.centerOfForestTier4) {
                profile.centerOfForestTier4 = true
                MagicFindProfile.save()
                return
            }
        }
    }

    private fun handleChatMessage(clean: String) {
        val profile = MagicFindProfile.data
        val isCakeYum = (clean.contains("Yum!", ignoreCase = true) || clean.contains("Century Cake", ignoreCase = true)) &&
            (clean.contains("48 hours", ignoreCase = true) || clean.contains("Century Cake", ignoreCase = true))
        if (isCakeYum && clean.contains("Magic Find", ignoreCase = true)) {
            profile.centuryCakeExpiresAtMs = System.currentTimeMillis() + 48L * 3_600_000L
            MagicFindProfile.save()
        } else if ((isCakeYum || clean.contains("Hephaestus", ignoreCase = true)) &&
            clean.contains("Tracking", ignoreCase = true)
        ) {
            profile.hephaestusCakeExpiresAtMs = System.currentTimeMillis() + 48L * 3_600_000L
            MagicFindProfile.save()
        } else if (clean.contains("You consumed a Booster Cookie", ignoreCase = true)) {
            profile.boosterCookieActive = true
            val base = maxOf(System.currentTimeMillis(), profile.cookieExpiresAtMs)
            profile.cookieExpiresAtMs = base + 4L * 86_400_000L
            MagicFindProfile.save()
        } else if (clean.contains("The God Potion grants you powers", ignoreCase = true)) {
            profile.godPotionActive = true
            profile.godPotExpiresAtMs = System.currentTimeMillis() + 12L * 3_600_000L
            MagicFindProfile.save()
        } else {
            val lower = clean.lowercase()
            if ("magic find" in lower || "consumed" in lower || "stew" in lower || "soup" in lower || "broth" in lower || "elixir" in lower || "porridge" in lower || "chilli" in lower || "slushie" in lower || "liquor" in lower || "chowder" in lower || "cereal" in lower) {
                for (stew in MagicFindCatalog.WITCH_STEWS) {
                    if (stew.name.lowercase() in lower) {
                        if (profile.consumedWitchStews.add(stew.id)) {
                            profile.witchStewsScanned = true
                            MagicFindProfile.save()
                        }
                        break
                    }
                }
            }
        }
    }

    private fun parseDurationToMs(raw: String): Long {
        var totalMs = 0L
        for (match in DURATION_PART_REGEX.findAll(raw)) {
            val amount = match.groupValues[1].toLongOrNull() ?: continue
            totalMs += when (match.groupValues[2].lowercase()) {
                "d" -> amount * 86_400_000L
                "h" -> amount * 3_600_000L
                "m" -> amount * 60_000L
                "s" -> amount * 1_000L
                else -> 0L
            }
        }
        return totalMs
    }

    private fun extractCrownCoins(stack: ItemStack, lore: List<String>): Long {
        val tag = getCustomTag(stack)
        if (tag != null) {
            val nbtDouble = tag.getDouble("collected_coins").orElse(-1.0)
            if (nbtDouble >= 0.0) return nbtDouble.toLong()
            val nbtLong = tag.getLong("collected_coins").orElse(-1L)
            if (nbtLong >= 0L) return nbtLong
        }
        for (line in lore) {
            COLLECTED_COINS_REGEX.find(line)?.let { m ->
                val parsed = m.groupValues[1].replace(",", "").toLongOrNull()
                if (parsed != null) return parsed
            }
        }
        return -1L
    }

    private fun extractRarity(lore: List<String>): String? {
        for (line in lore.asReversed()) {
            val upper = line.uppercase()
            when {
                "MYTHIC" in upper -> return "MYTHIC"
                "LEGENDARY" in upper -> return "LEGENDARY"
                "EPIC" in upper -> return "EPIC"
                "RARE" in upper -> return "RARE"
                "UNCOMMON" in upper -> return "UNCOMMON"
                "COMMON" in upper -> return "COMMON"
            }
        }
        return null
    }

    private fun pickHigherRarity(a: String, b: String): String {
        val rank = mapOf(
            "COMMON" to 1,
            "UNCOMMON" to 2,
            "RARE" to 3,
            "EPIC" to 4,
            "LEGENDARY" to 5,
            "MYTHIC" to 6,
        )
        return if ((rank[b.uppercase()] ?: 0) >= (rank[a.uppercase()] ?: 0)) b.uppercase() else a.uppercase()
    }

    private fun extractAttributeLevel(name: String, lore: List<String>): Int {
        if (lore.any { it.contains("Not unlocked", ignoreCase = true) || (it.contains("Locked", ignoreCase = true) && !it.contains("Unlocked", ignoreCase = true)) }) {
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
