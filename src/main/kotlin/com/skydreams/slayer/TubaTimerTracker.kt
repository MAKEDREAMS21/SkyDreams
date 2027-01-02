package com.skydreams.slayer

import com.skydreams.config.SkydreamsConfig
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.ItemStack

/**
 * Weird Tuba (20s) & Weirder Tuba (30s) Buff Countdown Tracker.
 * Multi-signal activation (immune to action-bar-hiding mods like SkyHanni/Skyblocker):
 * 1. Action bar `(Howl)` on ALLOW_GAME (runs before other mods cancel overlay) + GAME.
 * 2. Wolf howl sound (`entity.wolf.howl`) via SoundManagerMixin right after clicking/holding Tuba.
 * 3. Smart right-click confirmation fallback (both air & block clicks, auto-cancelled if chat reports cooldown or low mana).
 */
object TubaTimerTracker {
    private val FORMATTING_REGEX = Regex("§.")
    private const val TUBA_COOLDOWN_MS = 19_500L

    @Volatile
    var activeTubaName: String = "Weirder Tuba"
        private set

    @Volatile
    var activeDurationMs: Long = 30_000L
        private set

    @Volatile
    var buffExpiresAtMs: Long = 0L
        private set

    @Volatile
    var playerCarriesTuba: Boolean = false
        private set

    @Volatile
    var carriedTubaName: String = ""
        private set

    private var lastClickedTubaId: String = ""
    private var lastClickedAtMs: Long = 0L
    private var lastHowlTriggerMs: Long = 0L
    private var pendingClickTubaId: String = ""
    private var pendingClickAtMs: Long = 0L
    private var tickCounter = 0

    fun init() {
        UseItemCallback.EVENT.register { player, world, hand ->
            if (world.isClientSide) {
                onTubaRightClick(player.getItemInHand(hand))
            }
            InteractionResult.PASS
        }

        UseBlockCallback.EVENT.register { player, world, hand, _ ->
            if (world.isClientSide) {
                onTubaRightClick(player.getItemInHand(hand))
            }
            InteractionResult.PASS
        }

        // ALLOW_GAME runs BEFORE mods that cancel/replace the vanilla SkyBlock action bar!
        ClientReceiveMessageEvents.ALLOW_GAME.register { message, overlay ->
            if (overlay) {
                val clean = FORMATTING_REGEX.replace(message.string, "")
                if (clean.contains("(Howl)", ignoreCase = true)) {
                    triggerHowlBuff()
                }
            }
            true
        }

        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            val clean = FORMATTING_REGEX.replace(message.string, "")
            if (overlay) {
                if (clean.contains("(Howl)", ignoreCase = true)) {
                    triggerHowlBuff()
                }
                return@register
            }
            // Cancel pending right-click fallback if Hypixel rejected the ability (on cooldown / not enough mana)
            if (pendingClickAtMs > 0L) {
                val lower = clean.lowercase()
                if ("on cooldown" in lower || "not enough mana" in lower || "cannot use this ability" in lower) {
                    pendingClickAtMs = 0L
                    pendingClickTubaId = ""
                }
            }
        }

        ClientTickEvents.END_CLIENT_TICK.register { client ->
            if (client.player == null) {
                playerCarriesTuba = false
                buffExpiresAtMs = 0L
                pendingClickAtMs = 0L
                return@register
            }
            val now = System.currentTimeMillis()
            if (pendingClickAtMs > 0L && now - pendingClickAtMs >= 260L) {
                val startMs = pendingClickAtMs
                val id = pendingClickTubaId
                pendingClickAtMs = 0L
                pendingClickTubaId = ""
                triggerHowlBuff(overrideId = id, startedAtMs = startMs)
            }
            tickCounter++
            if (tickCounter % 20 == 0) {
                scanInventoryForTuba(client)
            }
        }
    }

    /** Called by SoundManagerMixin whenever any sound plays on the client. */
    fun onSoundPlayed(soundPath: String) {
        if (!soundPath.contains("wolf", ignoreCase = true)) return
        if (!soundPath.contains("howl", ignoreCase = true) && !soundPath.contains("growl", ignoreCase = true)) return

        val now = System.currentTimeMillis()
        val client = Minecraft.getInstance()
        val heldId = client.player?.let { p ->
            detectTubaId(p.mainHandItem) ?: detectTubaId(p.offhandItem)
        }
        val clickedRecently = (now - lastClickedAtMs) <= 1_800L && lastClickedTubaId.isNotBlank()
        if (heldId != null || clickedRecently) {
            triggerHowlBuff(overrideId = heldId ?: lastClickedTubaId)
        }
    }

    private fun onTubaRightClick(stack: ItemStack) {
        val id = detectTubaId(stack) ?: return
        val now = System.currentTimeMillis()
        lastClickedTubaId = id
        lastClickedAtMs = now
        playerCarriesTuba = true
        // Schedule smart fallback if not on the 20s ability cooldown
        if (now - lastHowlTriggerMs >= TUBA_COOLDOWN_MS) {
            pendingClickTubaId = id
            pendingClickAtMs = now
        }
    }

    fun remainingSeconds(): Double {
        val rem = buffExpiresAtMs - System.currentTimeMillis()
        return if (rem > 0L) rem / 1000.0 else 0.0
    }

    fun remainingRatio(): Double {
        if (activeDurationMs <= 0L) return 0.0
        val rem = (buffExpiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
        return (rem.toDouble() / activeDurationMs.toDouble()).coerceIn(0.0, 1.0)
    }

    fun shouldShowHud(): Boolean {
        if (!SkydreamsConfig.data.tubaTimerHudEnabled) return false
        // Always show live countdown whenever (Howl) is active anywhere
        if (remainingSeconds() > 0.05) return true
        // Only show READY when carrying a Tuba AND fighting a boss OR on the active slayer's valid island!
        val questType = SlayerTracker.activeQuestType
        val onSlayerIsland = questType != null && SlayerTracker.isOnValidSlayerIsland(questType)
        return playerCarriesTuba && (SlayerTracker.activeBoss != null || onSlayerIsland)
    }

    private fun triggerHowlBuff(overrideId: String? = null, startedAtMs: Long = System.currentTimeMillis()) {
        val now = System.currentTimeMillis()
        if (now - lastHowlTriggerMs < 1_200L) return
        lastHowlTriggerMs = now
        pendingClickAtMs = 0L
        pendingClickTubaId = ""

        val client = Minecraft.getInstance()
        val heldId = client.player?.let { p ->
            detectTubaId(p.mainHandItem) ?: detectTubaId(p.offhandItem)
        }
        val resolvedId = when {
            !overrideId.isNullOrBlank() -> overrideId
            heldId != null -> heldId
            now - lastClickedAtMs <= 1_800L && lastClickedTubaId.isNotBlank() -> lastClickedTubaId
            carriedTubaName.contains("Weirder", ignoreCase = true) -> "WEIRDER_TUBA"
            else -> "WEIRD_TUBA"
        }

        val isWeirder = resolvedId == "WEIRDER_TUBA"
        activeTubaName = if (isWeirder) "Weirder Tuba" else "Weird Tuba"
        activeDurationMs = if (isWeirder) 30_000L else 20_000L
        buffExpiresAtMs = startedAtMs + activeDurationMs
        playerCarriesTuba = true
    }

    private fun scanInventoryForTuba(client: Minecraft) {
        val player = client.player ?: return
        val inv = player.inventory
        var foundWeirder = false
        var foundWeird = false
        val limit = minOf(36, inv.containerSize)
        for (i in 0 until limit) {
            val id = detectTubaId(inv.getItem(i))
            if (id == "WEIRDER_TUBA") foundWeirder = true
            else if (id == "WEIRD_TUBA") foundWeird = true
        }
        playerCarriesTuba = foundWeirder || foundWeird
        carriedTubaName = when {
            foundWeirder -> "Weirder Tuba"
            foundWeird -> "Weird Tuba"
            else -> ""
        }
    }

    private fun detectTubaId(stack: ItemStack): String? {
        if (stack.isEmpty) return null
        val customData = stack.get(DataComponents.CUSTOM_DATA)
        if (customData != null) {
            val root = customData.copyTag()
            val extra = root.getCompoundOrEmpty("ExtraAttributes")
            val tag = if (!extra.isEmpty) extra else root
            val sbId = tag.getStringOr("id", "").uppercase()
            if (sbId == "WEIRDER_TUBA" || sbId == "WEIRD_TUBA") return sbId
        }
        val name = FORMATTING_REGEX.replace(stack.hoverName.string, "").lowercase()
        return when {
            "weirder tuba" in name -> "WEIRDER_TUBA"
            "weird tuba" in name -> "WEIRD_TUBA"
            else -> null
        }
    }
}
