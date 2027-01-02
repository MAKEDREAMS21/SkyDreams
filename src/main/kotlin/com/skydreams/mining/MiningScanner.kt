package com.skydreams.mining

import com.skydreams.magicfind.MagicFindIcons
import com.skydreams.mixin.PlayerTabOverlayAccessor
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack

/**
 * Zero-lag, event-driven Mining scanner.
 * - Live scan runs ONLY when opening /sd or clicking Refresh (no background polling!).
 * - Container scans run ONLY when the player manually opens relevant SkyBlock menus
 *   (/eq, /ab, /pets, /am, /hotm, /stats, Wardrobe, Storage/Backpacks, Essence Shops, Skills, Collections).
 */
object MiningScanner {
    private val FORMATTING_REGEX = Regex("§.")
    private val PRISTINE_REGEX = Regex("Pristine\\s*:?\\s*[^0-9\\n]{0,4}\\s*([0-9.,]+)", RegexOption.IGNORE_CASE)
    private val MINING_FORTUNE_REGEX = Regex("Mining Fortune\\s*:?\\s*[^0-9\\n]{0,4}\\s*([0-9.,]+)", RegexOption.IGNORE_CASE)
    private val MINING_SPEED_REGEX = Regex("Mining Speed\\s*:?\\s*[^0-9\\n]{0,4}\\s*([0-9.,]+)", RegexOption.IGNORE_CASE)
    private val MINING_LEVEL_REGEX = Regex("Mining\\s+(\\d+|LX|L[XV]?I{0,3}|XL|X{1,3}V?I{0,3}|IX|V?I{1,3})\\b", RegexOption.IGNORE_CASE)
    private val HOTM_TIER_REGEX = Regex("(?:Heart of the Mountain|HOTM)\\s*(?:Tier|Level|Lvl)?\\s*(\\d+|X|IX|VIII|VII|VI|V|IV|III|II|I)\\b", RegexOption.IGNORE_CASE)
    private val LEVEL_SLASH_REGEX = Regex("(\\d+)\\s*/\\s*(\\d+)")
    private val LEVEL_WORD_REGEX = Regex("(?:Tier|Level|Lvl|Upgrade)\\s*:?\\s*(\\d+|X|IX|VIII|VII|VI|V|IV|III|II|I)\\b", RegexOption.IGNORE_CASE)
    private val ROMAN_SUFFIX_REGEX = Regex("\\b(X|IX|VIII|VII|VI|V|IV|III|II|I)\\s*$")
    private val PET_LVL_REGEX = Regex("\\[Lvl\\s*(\\d+)]\\s*(.+)", RegexOption.IGNORE_CASE)
    private val HELD_ITEM_REGEX = Regex("Held Item:\\s*(.+)", RegexOption.IGNORE_CASE)

    private val MINING_PET_TYPES = mapOf(
        "scatha" to "SCATHA",
        "bal" to "BAL",
        "glacite golem" to "GLACITE_GOLEM",
        "mole" to "MOLE",
        "armadillo" to "ARMADILLO",
        "silverfish" to "SILVERFISH",
        "mithril golem" to "MITHRIL_GOLEM",
        "goblin" to "GOBLIN",
        "snail" to "SNAIL",
    )

    private val TRACKED_SHARDS = listOf(
        Triple("zombie_miner", listOf("rotten pickaxe"), listOf("miner zombie", "zombie miner")),
        Triple("hideonleaf", listOf("mossy box"), listOf("hideonleaf")),
        Triple("bal", listOf("deep technique"), listOf("bal shard", "bal")),
        Triple("littlefoot", listOf("freezing spread"), listOf("littlefoot")),
        Triple("galaxy_fish", listOf("ultimate dna"), listOf("galaxy fish")),
        Triple("flitter", listOf("fortunate miner"), listOf("flitter")),
        Triple("nilbog", listOf("royal riches"), listOf("nilbog")),
    )

    fun init() {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractContainerScreen<*>) return@register
            val title = stripFormatting(screen.title.string).trim()
            if (!isTrackedMenuTitle(title)) return@register

            var ticks = 0
            var lastSignature = 0

            ScreenEvents.beforeTick(screen).register { openScreen ->
                ticks++
                if (ticks == 3 || ticks % 6 == 0) {
                    if (openScreen is AbstractContainerScreen<*>) {
                        val sig = computeContainerSignature(openScreen)
                        if (sig != 0 && sig != lastSignature) {
                            lastSignature = sig
                            scanContainer(openScreen)
                        }
                    }
                }
            }

            ScreenEvents.remove(screen).register { closedScreen ->
                if (closedScreen is AbstractContainerScreen<*>) {
                    scanContainer(closedScreen)
                }
            }
        }

        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            if (overlay) return@register
            handleChatMessage(stripFormatting(message.string))
        }
    }

    /**
     * Scans inventory Drills/Lanterns, equipped Armor, and Tab List ONLY on demand (/sd open or Refresh).
     */
    fun scanLiveState() {
        val client = Minecraft.getInstance()
        val player = client.player ?: return
        val profile = MiningProfile.data
        var changed = false

        var bestInvDrill: ScannedDrill? = null

        // 1. Scan inventory + hotbar (36 slots)
        val inv = player.inventory
        val slotLimit = minOf(36, inv.containerSize)
        for (i in 0 until slotLimit) {
            val stack = inv.getItem(i)
            if (stack.isEmpty) continue
            if (inspectItemStack(stack, profile, onDrill = { drill ->
                    if (bestInvDrill == null || drill.drillTierRank() > (bestInvDrill?.drillTierRank() ?: 0)) {
                        bestInvDrill = drill
                    }
                })
            ) {
                changed = true
            }
        }

        // 2. Scan equipped armor (4 slots)
        val armorSlots = listOf(
            EquipmentSlot.HEAD to "HEAD",
            EquipmentSlot.CHEST to "CHEST",
            EquipmentSlot.LEGS to "LEGS",
            EquipmentSlot.FEET to "FEET",
        )
        for ((slot, slotKey) in armorSlots) {
            val stack = player.getItemBySlot(slot)
            if (stack.isEmpty) continue
            if (inspectArmorStack(stack, slotKey, profile)) {
                changed = true
            }
        }

        // 3. Scan Tab List (columns + header + footer) for live Pristine, Mining Fortune, Mining Speed, Pet, Mining lvl
        var livePristine: Double? = null
        var liveFortune: Double? = null
        var liveSpeed: Double? = null
        var activePetRaw = ""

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
            PRISTINE_REGEX.find(line)?.let { m ->
                m.groupValues[1].replace(",", "").toDoubleOrNull()?.let { v ->
                    if (v in 0.0..50.0) livePristine = v
                }
            }
            MINING_FORTUNE_REGEX.find(line)?.let { m ->
                m.groupValues[1].replace(",", "").toDoubleOrNull()?.let { v ->
                    if (v in 0.0..20_000.0) liveFortune = v
                }
            }
            MINING_SPEED_REGEX.find(line)?.let { m ->
                m.groupValues[1].replace(",", "").toDoubleOrNull()?.let { v ->
                    if (v in 0.0..100_000.0) liveSpeed = v
                }
            }
            if (line.startsWith("Mining ", ignoreCase = true) && !line.contains("Fortune", true) && !line.contains("Speed", true)) {
                MINING_LEVEL_REGEX.find(line)?.let { m ->
                    val lvl = parseRomanOrInt(m.groupValues[1])
                    if (lvl in 1..60 && lvl != profile.miningLevel) {
                        profile.miningLevel = lvl
                        changed = true
                    }
                }
            }
            if (line.equals("Pet:", ignoreCase = true) && i + 1 < allTabLines.size) {
                val next = allTabLines[i + 1]
                if (next.contains("[Lvl", ignoreCase = true)) activePetRaw = next
            } else if (line.startsWith("Pet:", ignoreCase = true) && line.length > 5) {
                activePetRaw = line.removePrefix("Pet:").trim()
            }
        }

        if (livePristine != null && livePristine != profile.lastPristine) {
            profile.lastPristine = livePristine
            changed = true
        }
        if (liveFortune != null && liveFortune != profile.lastMiningFortune) {
            profile.lastMiningFortune = liveFortune
            changed = true
        }
        if (liveSpeed != null && liveSpeed != profile.lastMiningSpeed) {
            profile.lastMiningSpeed = liveSpeed
            changed = true
        }
        if (activePetRaw.isNotBlank()) {
            val lower = activePetRaw.lowercase()
            for ((kw, petType) in MINING_PET_TYPES) {
                if (kw in lower) {
                    val existing = profile.ownedMiningPets[petType]
                    val lvl = PET_LVL_REGEX.find(activePetRaw)?.groupValues?.get(1)?.toIntOrNull() ?: existing?.level ?: 100
                    val updated = (existing?.copy() ?: ScannedMiningPet(petType = petType)).apply {
                        displayName = activePetRaw
                        level = maxOf(level, lvl)
                    }
                    if (profile.ownedMiningPets[petType] != updated) {
                        profile.ownedMiningPets[petType] = updated
                        changed = true
                    }
                    break
                }
            }
        }
        val bestPet = MiningProfile.bestMiningPet()
        if (bestPet.petType.isNotBlank() && profile.activeMiningPet != bestPet) {
            profile.activeMiningPet = bestPet
            changed = true
        }

        if (changed) {
            MiningProfile.save()
        }

        MiningProfile.live = LiveMiningSnapshot(
            scanned = true,
            livePristine = livePristine,
            liveMiningFortune = liveFortune,
            liveMiningSpeed = liveSpeed,
            equippedDrill = bestInvDrill,
            activePetRaw = activePetRaw,
        )
    }

    private fun isTrackedMenuTitle(title: String): Boolean {
        val lower = title.lowercase()
        val isAllowedShop = "essence shop" in lower || "marigold" in lower || "gemma" in lower ||
            "researcher beryl" in lower || "beryl" in lower || "gold essence" in lower ||
            "diamond essence" in lower || "fossil" in lower
        if ("bazaar" in lower || "auction" in lower || "manage orders" in lower || "confirm" in lower ||
            "recipes" in lower || "merchant" in lower || "trade" in lower ||
            ("shop" in lower && !isAllowedShop)
        ) {
            return false
        }
        return "equipment" in lower ||
            "skyblock menu" in lower ||
            "your skyblock profile" in lower ||
            "skyblock stats" in lower ||
            "pristine" in lower ||
            "mining fortune" in lower ||
            "mining speed" in lower ||
            "heart of the mountain" in lower ||
            "accessory bag" in lower ||
            "wardrobe" in lower ||
            "ender chest" in lower ||
            "backpack" in lower ||
            "storage" in lower ||
            "attribute" in lower ||
            "hunting box" in lower ||
            "shards" in lower ||
            "your skills" in lower ||
            lower == "skills" ||
            "mining collection" in lower ||
            "collections" in lower ||
            isPetsMenuTitle(lower) ||
            isAllowedShop
    }

    private fun isPetsMenuTitle(lower: String): Boolean {
        if ("pet item" in lower || "pet rules" in lower || "autopet" in lower || "kat" in lower) return false
        return lower == "pets" || lower.startsWith("pets ") || lower.startsWith("pets:") ||
            lower.endsWith(" pets") || lower == "your pets" || Regex("""^\(\d+/\d+\)\s*pets""").containsMatchIn(lower)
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

        val lower = title.lowercase()
        val profile = MiningProfile.data
        var changed = false

        when {
            "equipment" in lower -> {
                if (scanEquipmentMenu(stacks, profile)) changed = true
            }
            "skyblock menu" in lower || "your skyblock profile" in lower || "skyblock stats" in lower ||
                "pristine" in lower || "mining fortune" in lower || "mining speed" in lower -> {
                if (scanStatsMenu(stacks, profile)) changed = true
            }
            "heart of the mountain" in lower -> {
                if (scanHotmMenu(stacks, profile)) changed = true
            }
            "accessory bag" in lower -> {
                if (scanAccessoryBag(stacks, profile)) changed = true
            }
            isPetsMenuTitle(lower) -> {
                if (scanPetsMenu(stacks, profile)) changed = true
            }
            "wardrobe" in lower -> {
                if (scanWardrobeMenu(stacks, profile)) changed = true
            }
            "ender chest" in lower || "backpack" in lower || "storage" in lower -> {
                for (stack in stacks) {
                    if (inspectItemStack(stack, profile)) changed = true
                }
            }
            "attribute" in lower || "hunting box" in lower || "shards" in lower -> {
                if (scanShardsMenu(stacks, profile)) changed = true
            }
            "essence" in lower || "marigold" in lower || "gemma" in lower || "beryl" in lower || "fossil" in lower -> {
                if (scanEssenceShopMenu(stacks, profile)) changed = true
            }
            "your skills" in lower || lower == "skills" -> {
                if (scanSkillsMenu(stacks, profile)) changed = true
            }
            "collection" in lower -> {
                if (scanCollectionsMenu(stacks, profile)) changed = true
            }
        }

        if (changed) {
            MiningProfile.save()
        }
    }

    private fun scanStatsMenu(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            val lore = getLoreLines(stack)
            val lines = listOf(name) + lore
            for (line in lines) {
                PRISTINE_REGEX.find(line)?.let { m ->
                    val v = m.groupValues[1].replace(",", "").toDoubleOrNull()
                    if (v != null && v in 0.0..50.0 && !line.contains("+") && v != profile.lastPristine) {
                        profile.lastPristine = v
                        changed = true
                    }
                }
                MINING_FORTUNE_REGEX.find(line)?.let { m ->
                    val v = m.groupValues[1].replace(",", "").toDoubleOrNull()
                    if (v != null && v in 0.0..20_000.0 && !line.contains("+") && v != profile.lastMiningFortune) {
                        profile.lastMiningFortune = v
                        changed = true
                    }
                }
                MINING_SPEED_REGEX.find(line)?.let { m ->
                    val v = m.groupValues[1].replace(",", "").toDoubleOrNull()
                    if (v != null && v in 0.0..100_000.0 && !line.contains("+") && v != profile.lastMiningSpeed) {
                        profile.lastMiningSpeed = v
                        changed = true
                    }
                }
            }
        }
        return changed
    }

    private fun scanHotmMenu(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string)
            val lore = getLoreLines(stack)
            val joined = (listOf(name) + lore).joinToString("\n")
            HOTM_TIER_REGEX.find(joined)?.let { m ->
                val tier = parseRomanOrInt(m.groupValues[1])
                if (tier in 1..10 && tier > profile.hotmLevel) {
                    profile.hotmLevel = tier
                    changed = true
                }
            }
        }
        return changed
    }

    private fun scanEquipmentMenu(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        for (stack in stacks) {
            val sbId = getSkyBlockId(stack).uppercase()
            if (sbId.isBlank()) continue
            val name = stripFormatting(stack.hoverName.string).trim()
            val lore = getLoreLines(stack)
            val slotType = detectEquipmentSlot(sbId, name, lore) ?: continue

            if (profile.ownedItemIds.add(sbId)) changed = true

            // Keep mining equipment in the Mining loadout card (including any piece granting Mining stats or Glistening/Royal!)
            if (isMiningEquipment(sbId, name, lore)) {
                val piece = ScannedEquipmentPiece(
                    slot = slotType,
                    skyblockId = sbId,
                    displayName = name,
                    rarity = extractRarity(lore).orEmpty(),
                    recombobulated = isRecombobulated(stack),
                    reforge = getReforge(stack),
                    powderCoated = isPowderCoated(stack),
                    gemstones = extractGemstones(stack),
                )
                if (profile.equipmentPieces[slotType] != piece) {
                    profile.equipmentPieces[slotType] = piece
                    changed = true
                }
                MagicFindIcons.capture("mining_eq_${slotType.lowercase()}", stack)
            }
        }
        return changed
    }

    private fun scanWardrobeMenu(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        for (stack in stacks) {
            val sbId = getSkyBlockId(stack).uppercase()
            if (sbId.isBlank()) continue
            val slotKey = when {
                sbId.endsWith("_HELMET") -> "HEAD"
                sbId.endsWith("_CHESTPLATE") -> "CHEST"
                sbId.endsWith("_LEGGINGS") -> "LEGS"
                sbId.endsWith("_BOOTS") -> "FEET"
                else -> continue
            }
            if (inspectArmorStack(stack, slotKey, profile)) changed = true
        }
        return changed
    }

    private fun scanAccessoryBag(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        for (stack in stacks) {
            val sbId = getSkyBlockId(stack).uppercase()
            if (sbId.isBlank()) continue
            val lore = getLoreLines(stack)
            val isAcc = lore.any { it.contains("ACCESSORY", true) || it.contains("HATCESSORY", true) }
            if (!isAcc) continue
            if (lore.any { it.contains("Not unlocked", true) || it.contains("Missing Accessory", true) }) continue

            if (profile.ownedItemIds.add(sbId)) changed = true

            if (sbId == "ARTIFACT_OF_POWER" || sbId == "RELIC_OF_POWER") {
                val scanned = ScannedPowerAccessory(
                    skyblockId = sbId,
                    rarity = extractRarity(lore).orEmpty(),
                    recombobulated = isRecombobulated(stack),
                    gemstones = extractGemstones(stack),
                )
                val existingRank = if (profile.powerAccessory.skyblockId == "RELIC_OF_POWER") 2 else if (profile.powerAccessory.skyblockId == "ARTIFACT_OF_POWER") 1 else 0
                val newRank = if (sbId == "RELIC_OF_POWER") 2 else 1
                if (newRank >= existingRank && profile.powerAccessory != scanned) {
                    profile.powerAccessory = scanned
                    changed = true
                }
            }
        }
        return changed
    }

    private fun scanPetsMenu(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            val m = PET_LVL_REGEX.find(name) ?: continue
            val lvl = m.groupValues[1].toIntOrNull() ?: 0
            val petRaw = m.groupValues[2].trim()
            val lowerPet = petRaw.lowercase()
            val petType = MINING_PET_TYPES.entries.firstOrNull { (kw, _) -> kw in lowerPet }?.value ?: continue

            val lore = getLoreLines(stack)
            val rarity = extractRarity(lore).orEmpty()
            var heldName = ""
            for (line in lore) {
                HELD_ITEM_REGEX.find(line)?.let { hm ->
                    heldName = hm.groupValues[1].trim()
                }
            }
            val heldId = normalizePetItemId(heldName)
            if (heldId.isNotBlank() && profile.ownedItemIds.add(heldId)) changed = true

            val scanned = ScannedMiningPet(
                petType = petType,
                displayName = name,
                level = lvl,
                rarity = rarity,
                heldItemId = heldId,
                heldItemName = heldName,
            )

            val prev = profile.ownedMiningPets[petType]
            if (prev == null || rarityRank(rarity) > rarityRank(prev.rarity) ||
                (rarityRank(rarity) == rarityRank(prev.rarity) && lvl >= prev.level)
            ) {
                if (prev != scanned) {
                    profile.ownedMiningPets[petType] = scanned
                    changed = true
                }
            }

            MagicFindIcons.capture("mining_pet_${petType.lowercase()}", stack)
        }
        // Always display the best stat Mining Pet on the PET card (Scatha #1 -> Glacite Golem -> Bal -> ...)
        val bestPet = MiningProfile.bestMiningPet()
        if (bestPet.petType.isNotBlank() && profile.activeMiningPet != bestPet) {
            profile.activeMiningPet = bestPet
            changed = true
        }
        return changed
    }

    private fun scanShardsMenu(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            if (name.isBlank()) continue
            val lore = getLoreLines(stack)
            val lowerName = name.lowercase()
            val lowerLore = lore.joinToString("\n").lowercase()

            for ((shardId, attrNames, shardNames) in TRACKED_SHARDS) {
                val matched = attrNames.any { it in lowerName || it in lowerLore } ||
                    shardNames.any { it in lowerName }
                if (!matched) continue

                val lvl = extractLevel(name, lore, 10)
                val prev = profile.shardLevels[shardId] ?: -1
                if (lvl > prev) {
                    profile.shardLevels[shardId] = lvl
                    changed = true
                }
            }
        }
        return changed
    }

    private fun scanEssenceShopMenu(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            val lower = name.lowercase()
            val lore = getLoreLines(stack)

            when {
                "eager miner" in lower -> {
                    val lvl = extractLevel(name, lore, 10)
                    if (lvl > profile.eagerMinerLevel) {
                        profile.eagerMinerLevel = lvl
                        changed = true
                    }
                }
                "rhinestone infusion" in lower -> {
                    val lvl = extractLevel(name, lore, 10)
                    if (lvl > profile.rhinestoneInfusionLevel) {
                        profile.rhinestoneInfusionLevel = lvl
                        changed = true
                    }
                }
                "dwarven expertise" in lower -> {
                    val lvl = extractLevel(name, lore, 10)
                    if (lvl > profile.dwarvenExpertiseLevel) {
                        profile.dwarvenExpertiseLevel = lvl
                        changed = true
                    }
                }
            }
        }
        return changed
    }

    private fun scanSkillsMenu(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            if (!name.startsWith("Mining", ignoreCase = true)) continue
            MINING_LEVEL_REGEX.find(name)?.let { m ->
                val lvl = parseRomanOrInt(m.groupValues[1])
                if (lvl in 1..60 && lvl != profile.miningLevel) {
                    profile.miningLevel = lvl
                    changed = true
                }
            }
        }
        return changed
    }

    private fun scanCollectionsMenu(stacks: List<ItemStack>, profile: MiningProfileData): Boolean {
        var changed = false
        val targets = mapOf(
            "obsidian" to "OBSIDIAN",
            "glacite" to "GLACITE",
            "tungsten" to "TUNGSTEN",
            "umber" to "UMBER",
        )
        for (stack in stacks) {
            val name = stripFormatting(stack.hoverName.string).trim()
            val lower = name.lowercase()
            val key = targets.entries.firstOrNull { (kw, _) -> lower.startsWith(kw) }?.value ?: continue
            val lore = getLoreLines(stack)
            val isMax = lore.any {
                it.contains("MAXED", ignoreCase = true) ||
                    it.contains("100%", ignoreCase = true) ||
                    it.contains("Collection Maxed", ignoreCase = true)
            }
            if (isMax && profile.maxedCollections.add(key)) {
                changed = true
            }
        }
        return changed
    }

    private fun inspectItemStack(
        stack: ItemStack,
        profile: MiningProfileData,
        onDrill: ((ScannedDrill) -> Unit)? = null,
    ): Boolean {
        val sbId = getSkyBlockId(stack).uppercase()
        if (sbId.isBlank()) return false
        val name = stripFormatting(stack.hoverName.string).trim()
        val lore = getLoreLines(stack)
        var changed = false

        if (isTrackedMiningItem(sbId, name)) {
            if (profile.ownedItemIds.add(sbId)) changed = true
        }

        // Check if this is a Drill or Gemstone Gauntlet
        if (isMiningTool(sbId, name, lore)) {
            val tag = getCustomTag(stack)
            val engineId = tag?.getStringOr("drill_part_engine", "").orEmpty().uppercase()
            val tankId = tag?.getStringOr("drill_part_fuel_tank", "").orEmpty().uppercase()
            val moduleId = tag?.getStringOr("drill_part_upgrade_module", "").orEmpty().uppercase()
            val scrollId = tag?.getStringOr("power_ability_scroll", "").orEmpty().uppercase()
            val polarvoid = tag?.getIntOr("polarvoid", 0) ?: 0

            if (engineId.isNotBlank() && profile.ownedItemIds.add(engineId)) changed = true
            if (tankId.isNotBlank() && profile.ownedItemIds.add(tankId)) changed = true
            if (moduleId.isNotBlank() && profile.ownedItemIds.add(moduleId)) changed = true

            if (moduleId == "GOBLIN_OMELETTE_BLUE_CHEESE" && profile.secondaryDrillOmeletteId != moduleId) {
                profile.secondaryDrillOmeletteId = moduleId
                changed = true
            }

            val drill = ScannedDrill(
                skyblockId = sbId,
                displayName = name,
                rarity = extractRarity(lore).orEmpty(),
                recombobulated = isRecombobulated(stack),
                reforge = getReforge(stack),
                engineId = engineId,
                engineName = prettyPartName(engineId),
                fuelTankId = tankId,
                fuelTankName = prettyPartName(tankId),
                upgradeModuleId = moduleId,
                upgradeModuleName = prettyPartName(moduleId),
                powerScroll = scrollId,
                polarvoidBooks = polarvoid,
                powderCoated = isPowderCoated(stack),
                enchantments = getEnchantments(stack).toMutableMap(),
                gemstones = extractGemstones(stack),
                unlockedSlots = extractUnlockedSlotCount(stack),
            )
            onDrill?.invoke(drill)

            val prevRank = profile.bestDrill.drillTierRank()
            val newRank = drill.drillTierRank()
            if (newRank > prevRank || (newRank == prevRank && (drill.skyblockId == profile.bestDrill.skyblockId || drill.engineTierRank() >= profile.bestDrill.engineTierRank()))) {
                if (profile.bestDrill != drill) {
                    profile.bestDrill = drill
                    changed = true
                }
                MagicFindIcons.capture("mining_drill", stack)
            }
        }

        // Also catch Mining Equipment sitting in inventory, backpacks, or ender chest
        val eqSlot = detectEquipmentSlot(sbId, name, lore)
        if (eqSlot != null && isMiningEquipment(sbId, name, lore)) {
            val piece = ScannedEquipmentPiece(
                slot = eqSlot,
                skyblockId = sbId,
                displayName = name,
                rarity = extractRarity(lore).orEmpty(),
                recombobulated = isRecombobulated(stack),
                reforge = getReforge(stack),
                powderCoated = isPowderCoated(stack),
                gemstones = extractGemstones(stack),
            )
            val prev = profile.equipmentPieces[eqSlot]
            if (prev == null || equipmentTierRank(sbId) >= equipmentTierRank(prev.skyblockId)) {
                if (prev != piece) {
                    profile.equipmentPieces[eqSlot] = piece
                    changed = true
                }
                MagicFindIcons.capture("mining_eq_${eqSlot.lowercase()}", stack)
            }
        }

        // Also catch Power Accessory if sitting in inventory
        if (sbId == "ARTIFACT_OF_POWER" || sbId == "RELIC_OF_POWER") {
            val scanned = ScannedPowerAccessory(
                skyblockId = sbId,
                rarity = extractRarity(lore).orEmpty(),
                recombobulated = isRecombobulated(stack),
                gemstones = extractGemstones(stack),
            )
            if (profile.powerAccessory != scanned) {
                profile.powerAccessory = scanned
                changed = true
            }
        }

        return changed
    }

    private fun inspectArmorStack(stack: ItemStack, slotKey: String, profile: MiningProfileData): Boolean {
        val sbId = getSkyBlockId(stack).uppercase()
        if (sbId.isBlank()) return false
        val name = stripFormatting(stack.hoverName.string).trim()
        if (!isMiningArmor(sbId, name)) return false

        var changed = false
        if (profile.ownedItemIds.add(sbId)) changed = true

        val lore = getLoreLines(stack)
        val piece = ScannedArmorPiece(
            slot = slotKey,
            skyblockId = sbId,
            displayName = name,
            rarity = extractRarity(lore).orEmpty(),
            recombobulated = isRecombobulated(stack),
            reforge = getReforge(stack),
            powderCoated = isPowderCoated(stack),
            gemstones = extractGemstones(stack),
            unlockedSlots = extractUnlockedSlotCount(stack),
        )
        val prev = profile.armorPieces[slotKey]
        val prevRank = armorTierRank(prev?.skyblockId.orEmpty())
        val newRank = armorTierRank(sbId)
        if (prev == null || newRank >= prevRank) {
            if (prev != piece) {
                profile.armorPieces[slotKey] = piece
                changed = true
            }
            MagicFindIcons.capture("mining_armor_${slotKey.lowercase()}", stack)
        }
        return changed
    }

    private fun handleChatMessage(clean: String) {
        val profile = MiningProfile.data
        val lower = clean.lowercase()
        var changed = false

        val countMatch = Regex("\\((\\d+)\\s*/\\s*5\\)").find(clean)
        val parsedCount = countMatch?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 5)

        when {
            "block bran" in lower && ("ate" in lower || "consumed" in lower || "yum" in lower || "fortune" in lower) -> {
                profile.consumedBlockBran = parsedCount ?: (profile.consumedBlockBran.coerceAtLeast(0) + 1).coerceAtMost(5)
                changed = true
            }
            "ore oats" in lower && ("ate" in lower || "consumed" in lower || "yum" in lower || "fortune" in lower) -> {
                profile.consumedOreOats = parsedCount ?: (profile.consumedOreOats.coerceAtLeast(0) + 1).coerceAtMost(5)
                changed = true
            }
            "gemstone graham" in lower && ("ate" in lower || "consumed" in lower || "yum" in lower || "fortune" in lower) -> {
                profile.consumedGemstoneGrahams = parsedCount ?: (profile.consumedGemstoneGrahams.coerceAtLeast(0) + 1).coerceAtMost(5)
                changed = true
            }
            "metallic mini" in lower && ("ate" in lower || "consumed" in lower || "yum" in lower || "fortune" in lower) -> {
                profile.consumedMetallicMinis = parsedCount ?: (profile.consumedMetallicMinis.coerceAtLeast(0) + 1).coerceAtMost(5)
                changed = true
            }
            "dark cacao truffle" in lower && ("ate" in lower || "consumed" in lower || "yum" in lower || "fortune" in lower || "wisdom" in lower) -> {
                profile.consumedDarkCacaoTruffle = parsedCount ?: (profile.consumedDarkCacaoTruffle.coerceAtLeast(0) + 1).coerceAtMost(5)
                changed = true
            }
        }

        if ("heart of the mountain" in lower && "tier" in lower) {
            HOTM_TIER_REGEX.find(clean)?.let { m ->
                val tier = parseRomanOrInt(m.groupValues[1])
                if (tier in 1..10 && tier > profile.hotmLevel) {
                    profile.hotmLevel = tier
                    changed = true
                }
            }
        }

        if (changed) MiningProfile.save()
    }

    // ─── NBT & Classification Helpers ────────────────────────────────────────────

    private fun isMiningTool(sbId: String, name: String, lore: List<String>): Boolean {
        val u = sbId.uppercase()
        return u.contains("DRILL") || u == "GEMSTONE_GAUNTLET" ||
            lore.any { it.contains("DRILL", true) } ||
            name.contains("Drill", true)
    }

    private fun isMiningArmor(sbId: String, name: String): Boolean {
        val u = sbId.uppercase()
        return u.startsWith("DIVAN_") || u.startsWith("SORROW_") || u.startsWith("YOG_") ||
            u.startsWith("GLACITE_") || u.startsWith("MINERAL_") || u.startsWith("GLOSSY_MINERAL_") ||
            name.contains("Divan", true) || name.contains("Sorrow", true) || name.contains("Yog", true)
    }

    private fun armorTierRank(sbId: String): Int {
        val u = sbId.uppercase()
        return when {
            u.startsWith("DIVAN_") -> 50
            u.startsWith("GLOSSY_MINERAL_") -> 40
            u.startsWith("SORROW_") -> 30
            u.startsWith("YOG_") -> 20
            u.startsWith("MINERAL_") -> 15
            u.startsWith("GLACITE_") -> 10
            else -> 0
        }
    }

    private fun isMiningEquipment(sbId: String, name: String, lore: List<String> = emptyList()): Boolean {
        val u = sbId.uppercase()
        if (u == "PENDANT_OF_DIVAN" || u == "SAPPHIRE_CLOAK" || u == "JADE_BELT" ||
            u == "DWARVEN_HANDWARMERS" || u.startsWith("TITANIUM_") || u.startsWith("MITHRIL_") ||
            u.startsWith("ANCIENT_CLOAK") || u.startsWith("GLACITE_") || u.startsWith("UMBER_") ||
            u.startsWith("TUNGSTEN_") || u.startsWith("AMBER_") || u.contains("DWARVEN") ||
            u.contains("MINING") || u.contains("DIVAN") ||
            name.contains("Divan", true) || name.contains("Titanium", true) || name.contains("Mithril", true) ||
            name.contains("Handwarmers", true) || name.contains("Jade Belt", true) ||
            name.contains("Sapphire Cloak", true) || name.contains("Amber Necklace", true) ||
            name.contains("Glacite", true) || name.contains("Umber", true) || name.contains("Tungsten", true)
        ) {
            return true
        }
        return lore.any { line ->
            line.contains("Mining Fortune:", ignoreCase = true) ||
                line.contains("Mining Speed:", ignoreCase = true) ||
                line.contains("Pristine:", ignoreCase = true) ||
                line.contains("Glistening Bonus", ignoreCase = true) ||
                line.contains("Royal Bonus", ignoreCase = true)
        }
    }

    private fun equipmentTierRank(sbId: String): Int {
        val u = sbId.uppercase()
        return when {
            u == "PENDANT_OF_DIVAN" || u == "DWARVEN_HANDWARMERS" || u == "JADE_BELT" || u == "SAPPHIRE_CLOAK" -> 50
            u.startsWith("TITANIUM_") -> 40
            u.startsWith("GLACITE_") || u.startsWith("UMBER_") || u.startsWith("TUNGSTEN_") -> 35
            u.startsWith("ANCIENT_CLOAK") || u.startsWith("AMBER_") -> 30
            u.startsWith("MITHRIL_") -> 20
            else -> 10
        }
    }

    private fun detectEquipmentSlot(sbId: String, name: String, lore: List<String>): String? {
        val joined = lore.joinToString(" ").uppercase()
        return when {
            "NECKLACE" in joined || sbId.contains("NECKLACE") || sbId.contains("PENDANT") || name.contains("Pendant", true) -> "NECKLACE"
            "CLOAK" in joined || sbId.contains("CLOAK") -> "CLOAK"
            "BELT" in joined || sbId.contains("BELT") -> "BELT"
            "GLOVES" in joined || "BRACELET" in joined || "GAUNTLET" in joined || sbId.contains("HANDWARMERS") || sbId.contains("GAUNTLET") -> "GLOVES"
            else -> null
        }
    }

    private fun isTrackedMiningItem(sbId: String, name: String): Boolean {
        val u = sbId.uppercase()
        return u.contains("DRILL") || u.contains("FUEL_TANK") || u.contains("OMELETTE") ||
            u.contains("LANTERN") || u.contains("WILL_O_WISP") || u == "WILL_O_WISP" ||
            u.contains("DIVAN") || u.contains("MITHRIL") || u.contains("TITANIUM") ||
            u.contains("DWARVEN") || u.contains("MINERAL") || u.contains("JUNGLE_AMULET") ||
            u.contains("HASTE_") || u.contains("SPEED_") || u.contains("MAGIC_8_BALL") ||
            u.contains("ARTIFACT_OF_POWER") || u.contains("RELIC_OF_POWER") ||
            u.contains("SAPPHIRE_CLOAK") || u.contains("JADE_BELT") ||
            name.contains("Will-o'-wisp", true) || name.contains("Lantern", true)
    }

    private fun prettyPartName(id: String): String {
        if (id.isBlank()) return ""
        return when (id.uppercase()) {
            "AMBER_POLISHED_DRILL_ENGINE" -> "Amber-Polished Engine"
            "SAPPHIRE_POLISHED_DRILL_ENGINE" -> "Sapphire-Polished Engine"
            "RUBY_POLISHED_DRILL_ENGINE" -> "Ruby-Polished Engine"
            "TITANIUM_DRILL_ENGINE" -> "Titanium Drill Engine"
            "MITHRIL_DRILL_ENGINE" -> "Mithril Drill Engine"
            "PERFECTLY_CUT_FUEL_TANK" -> "Perfectly-Cut Tank"
            "GEMSTONE_FUEL_TANK" -> "Gemstone Fuel Tank"
            "TITANIUM_FUEL_TANK" -> "Titanium Fuel Tank"
            "MITHRIL_FUEL_TANK" -> "Mithril Fuel Tank"
            "GOBLIN_OMELETTE_BLUE_CHEESE" -> "Blue Cheese Omelette"
            "GOBLIN_OMELETTE_SUNNY_SIDE" -> "Sunny Side Omelette"
            "GOBLIN_OMELETTE_PESTO" -> "Pesto Omelette"
            "GOBLIN_OMELETTE_SPICY" -> "Spicy Omelette"
            "GOBLIN_OMELETTE" -> "Goblin Omelette"
            else -> id.lowercase().split("_").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        }
    }

    private fun normalizePetItemId(heldName: String): String {
        val lower = heldName.lowercase()
        return when {
            "hephaestus relic" in lower -> "HEPHAESTUS_RELIC"
            "quick claw" in lower -> "QUICK_CLAW"
            "bejeweled collar" in lower -> "BEJEWELED_COLLAR"
            "yellow bandana" in lower -> "YELLOW_BANDANA"
            "green bandana" in lower -> "GREEN_BANDANA"
            "mining exp boost" in lower -> "MINING_EXP_BOOST"
            else -> heldName.uppercase().replace(Regex("[^A-Z0-9]+"), "_").trim('_')
        }
    }

    private fun getCustomTag(stack: ItemStack): CompoundTag? {
        val customData = stack.get(DataComponents.CUSTOM_DATA) ?: return null
        val root = customData.copyTag()
        val extra = root.getCompoundOrEmpty("ExtraAttributes")
        return if (!extra.isEmpty) extra else root
    }

    private fun getSkyBlockId(stack: ItemStack): String = getCustomTag(stack)?.getStringOr("id", "") ?: ""

    private fun getReforge(stack: ItemStack): String =
        getCustomTag(stack)?.getStringOr("modifier", "").orEmpty().replaceFirstChar { it.uppercase() }

    private fun isRecombobulated(stack: ItemStack): Boolean =
        (getCustomTag(stack)?.getIntOr("rarity_upgrades", 0) ?: 0) > 0

    private fun isPowderCoated(stack: ItemStack): Boolean =
        (getCustomTag(stack)?.getIntOr("divan_powder_coating", 0) ?: 0) > 0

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

    /**
     * Parses Hypixel's ExtraAttributes.gems NBT cleanly across both legacy string slots
     * ("JADE_0": "PERFECT") and modern universal/mining compound slots ("MINING_0": {quality: "PERFECT"}, "MINING_0_gem": "JADE").
     */
    private fun extractGemstones(stack: ItemStack): MutableMap<String, String> {
        val result = mutableMapOf<String, String>()
        val tag = getCustomTag(stack) ?: return result
        val gems = tag.getCompoundOrEmpty("gems")
        if (gems.isEmpty) return result

        val knownGemTypes = setOf("AMBER", "JADE", "TOPAZ", "SAPPHIRE", "RUBY", "AMETHYST", "JASPER", "OPAL", "ONYX", "AQUAMARINE", "CITRINE", "PERIDOT")

        for (key in gems.keySet()) {
            if (key == "unlocked_slots" || key.endsWith("_gem")) continue
            val upperKey = key.uppercase()
            val explicitGem = gems.getStringOr("${key}_gem", "").uppercase()

            // Determine tier (either direct string or compound {quality: "PERFECT"})
            var tier = gems.getStringOr(key, "").uppercase()
            if (tier.isBlank()) {
                val sub = gems.getCompoundOrEmpty(key)
                if (!sub.isEmpty) {
                    tier = sub.getStringOr("quality", "").uppercase()
                }
            }
            if (tier !in setOf("ROUGH", "FLAWED", "FINE", "FLAWLESS", "PERFECT")) continue

            val gemType = when {
                explicitGem in knownGemTypes -> explicitGem
                else -> knownGemTypes.firstOrNull { upperKey.startsWith(it) } ?: ""
            }
            if (gemType.isNotBlank()) {
                result[upperKey] = "$gemType:$tier"
            }
        }
        return result
    }

    private fun extractUnlockedSlotCount(stack: ItemStack): Int {
        val tag = getCustomTag(stack) ?: return 0
        val gems = tag.getCompoundOrEmpty("gems")
        if (gems.isEmpty) return 0
        val unlockedList = gems.getListOrEmpty("unlocked_slots")
        val gemCount = extractGemstones(stack).size
        return maxOf(unlockedList.size, gemCount)
    }

    private fun getLoreLines(stack: ItemStack): List<String> {
        val lore = stack.get(DataComponents.LORE) ?: return emptyList()
        return lore.lines().map { stripFormatting(it.string) }
    }

    private fun extractRarity(lore: List<String>): String? {
        for (line in lore.asReversed()) {
            val upper = line.uppercase()
            when {
                "DIVINE" in upper -> return "DIVINE"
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

    private fun rarityRank(r: String): Int = when (r.uppercase()) {
        "COMMON" -> 1
        "UNCOMMON" -> 2
        "RARE" -> 3
        "EPIC" -> 4
        "LEGENDARY" -> 5
        "MYTHIC" -> 6
        "DIVINE" -> 7
        else -> 0
    }

    private fun extractLevel(name: String, lore: List<String>, maxLevel: Int): Int {
        if (lore.any { it.contains("MAXED", true) || it.contains("Max Tier", true) || it.contains("Max Level", true) }) {
            return maxLevel
        }
        if (lore.any { it.contains("Not unlocked", true) || (it.contains("Locked", true) && !it.contains("Unlocked", true)) }) {
            return 0
        }
        for (line in lore) {
            LEVEL_SLASH_REGEX.find(line)?.let { m ->
                val cur = m.groupValues[1].toIntOrNull()
                val denom = m.groupValues[2].toIntOrNull()
                if (cur != null && denom == maxLevel) return cur.coerceIn(0, maxLevel)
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
