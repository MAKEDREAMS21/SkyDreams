package com.skydreams.social

import com.mojang.blaze3d.platform.InputConstants
import com.skydreams.SkydreamsMod
import com.skydreams.command.SkydreamsCommand
import com.skydreams.config.SkydreamsConfig
import com.skydreams.ui.SkydreamsScreen
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.util.Util
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.FloatControl
import javax.sound.sampled.LineEvent
import kotlin.concurrent.thread
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * Steam-style in-game DM & Guild @mention popup + customizable sound chime (.wav loader)
 * + standalone pixel-art Speech Bubble HUD overlay (no outer box, zoomable 0.75x-2.5x,
 * clickable only on ChatScreen + HUD, never over Inventory!) + quick keybind!
 */
object DmToastHud {
    private const val SLIDE_IN_MS = 220L
    private const val SLIDE_OUT_MS = 320L

    const val BASE_ICON_SIZE = 16
    const val MIN_BADGE_SCALE = 0.75f
    const val MAX_BADGE_SCALE = 2.50f
    private const val MAX_CUSTOM_WAV_BYTES = 5L * 1024L * 1024L // 5 MB safety cap for custom sounds

    // Handcrafted 16x16 pixel-art Speech Bubble matching Option 1 (no outer box!)
    // Legend: '.' = transparent, 'O' = dark ocean outline, 'W' = soft white, 'H' = bright specular white,
    //         'S' = cool light-blue shade, 'C' = sky-cyan rim, 'M' = mint-green gleam
    private val SPEECH_BUBBLE_PIXELS = arrayOf(
        "................",
        "..OOOOOOOOOOOO..",
        ".OOHHHHHHHHHHOO.",
        ".OHHWWWWWWWWWSO.",
        ".OHWWWWWWWWWWCO.",
        ".OWWWWWWWWWWWCO.",
        ".OWWWWWWWWWWCMO.",
        ".OWWWWWWWWWCMCO.",
        ".OSWWWWWWWWCCCO.",
        ".OSSSSSSSSCCCCO.",
        "..OOOSOOOOOOOO..",
        "...OOCO.........",
        "...OOCO.........",
        "...OOO..........",
        "................",
        "................",
    )

    private val BUILTIN_SOUNDS = listOf(
        "PLING" to "Pling (Steam-like)",
        "BELL" to "Bell",
        "CHIME" to "Chime",
        "XP_ORB" to "XP Orb",
        "AMETHYST" to "Amethyst",
    )

    private data class DmToast(
        val sender: String,
        val rankTag: String,
        val nameColor: Int,
        val message: String,
        val holdMs: Long,
        val badgeLabel: String = "DM",
        val accentColor: Int = 0xFF55FFAA.toInt(),
        val jumpChannel: String = "DM", // "DM", "GUILD", "PARTY", "ALL"
        val createdAtMs: Long = System.currentTimeMillis(),
    )

    private data class ToastHitbox(val x: Int, val y: Int, val w: Int, val h: Int, val toast: DmToast)

    private val activeToasts = CopyOnWriteArrayList<DmToast>()
    private val toastHitboxes = CopyOnWriteArrayList<ToastHitbox>()
    private var openSocialKey: KeyMapping? = null

    @Volatile
    private var lastScreenRenderMs: Long = 0L

    fun soundsDir(): Path =
        FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}_sounds")

    fun init() {
        val category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(SkydreamsMod.MOD_ID, "general"))
        openSocialKey = KeyMappingHelper.registerKeyMapping(
            KeyMapping("key.skydreams.open_social", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.value, category),
        )
        ClientTickEvents.END_CLIENT_TICK.register {
            val key = openSocialKey ?: return@register
            while (key.consumeClick()) {
                openLatestDmOrSocial()
            }
        }

        HudElementRegistry.addLast(
            Identifier.fromNamespaceAndPath(SkydreamsMod.MOD_ID, "dm_toast"),
        ) { graphics, _ ->
            if (System.currentTimeMillis() - lastScreenRenderMs > 80L) {
                renderToasts(graphics)
                renderHudBadge(graphics, mouseX = -1, mouseY = -1)
            }
        }

        // Only show & make clickable in ChatScreen (T) — NEVER over Inventory / Chest / Bazaar menus!
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is ChatScreen) return@register

            ScreenEvents.afterExtract(screen).register { _, graphics, mouseX, mouseY, _ ->
                if (SkydreamsConfig.data.dmBadgeEnabled) {
                    renderHudBadge(graphics, mouseX, mouseY)
                }
                renderInScreen(graphics)
            }

            ScreenMouseEvents.allowMouseClick(screen).register { _, event ->
                if (event.button() != 0) return@register true
                val mx = event.x()
                val my = event.y()

                // 1. Clicking a live slide-in popup jumps directly to that mention / DM tab!
                for (box in toastHitboxes) {
                    if (mx >= box.x && mx <= box.x + box.w && my >= box.y && my <= box.y + box.h) {
                        val t = box.toast
                        activeToasts.remove(t)
                        when (t.jumpChannel) {
                            "GUILD" -> InGameChatManager.jumpToMention(InGameChatManager.ChatTab.Guild, t.message)
                            "PARTY" -> InGameChatManager.jumpToMention(InGameChatManager.ChatTab.Party, t.message)
                            "ALL" -> InGameChatManager.jumpToMention(InGameChatManager.ChatTab.All, t.message)
                            else -> {
                                SocialManager.ensureDmTabOpen(t.sender)
                                InGameChatManager.selectTab(InGameChatManager.ChatTab.DmThread(t.sender))
                            }
                        }
                        return@register false
                    }
                }

                // 2. Standalone Speech Bubble HUD icon hitbox
                if (!isBadgeVisibleNow()) return@register true
                val client = Minecraft.getInstance()
                val scale = clampedScale()
                val size = badgePixelSize(scale)
                val (bx, by) = resolveBadgePosition(client.window.guiScaledWidth, client.window.guiScaledHeight, scale)
                if (mx >= bx && mx <= bx + size && my >= by && my <= by + size) {
                    openLatestDmOrSocial()
                    return@register false
                }
                true
            }
        }
    }

    fun openLatestDmOrSocial() {
        val unreadSender = SocialManager.latestUnreadSenderOrNull()
        if (unreadSender != null) {
            SkydreamsCommand.openDeferred(
                SkydreamsScreen(
                    initialSocialTab = SocialSubTab.FRIENDS,
                    initialDmTarget = unreadSender,
                ),
            )
            return
        }
        // If latest unread alert is a Guild / Party / All @mention, jump straight to it in chat with gold flash!
        if (SkydreamsConfig.data.chatTabsEnabled) {
            when {
                SocialManager.latestMentionChannel == "PARTY" && SocialManager.unreadPartyMentions > 0 -> {
                    InGameChatManager.jumpToMention(InGameChatManager.ChatTab.Party, SocialManager.latestPartyMentionText, openChatIfClosed = true)
                    return
                }
                SocialManager.latestMentionChannel == "ALL" && SocialManager.unreadAllMentions > 0 -> {
                    InGameChatManager.jumpToMention(InGameChatManager.ChatTab.All, SocialManager.latestAllMentionText, openChatIfClosed = true)
                    return
                }
                SocialManager.latestMentionChannel == "GUILD" && SocialManager.unreadGuildMentions > 0 -> {
                    InGameChatManager.jumpToMention(InGameChatManager.ChatTab.Guild, SocialManager.latestGuildMentionText, openChatIfClosed = true)
                    return
                }
                SocialManager.unreadPartyMentions > 0 -> {
                    InGameChatManager.jumpToMention(InGameChatManager.ChatTab.Party, SocialManager.latestPartyMentionText, openChatIfClosed = true)
                    return
                }
                SocialManager.unreadAllMentions > 0 -> {
                    InGameChatManager.jumpToMention(InGameChatManager.ChatTab.All, SocialManager.latestAllMentionText, openChatIfClosed = true)
                    return
                }
                SocialManager.unreadGuildMentions > 0 -> {
                    InGameChatManager.jumpToMention(InGameChatManager.ChatTab.Guild, SocialManager.latestGuildMentionText, openChatIfClosed = true)
                    return
                }
            }
        }
        val openGuild = SocialManager.unreadGuildMentions > 0
        SkydreamsCommand.openDeferred(
            SkydreamsScreen(
                initialSocialTab = if (openGuild) SocialSubTab.GUILD else SocialSubTab.FRIENDS,
                initialDmTarget = null,
            ),
        )
    }

    fun clampedScale(raw: Float = SkydreamsConfig.data.dmBadgeScale): Float =
        raw.coerceIn(MIN_BADGE_SCALE, MAX_BADGE_SCALE)

    fun badgePixelSize(scale: Float = clampedScale()): Int =
        (BASE_ICON_SIZE * scale).roundToInt().coerceAtLeast(12)

    fun resolveBadgePosition(screenW: Int, screenH: Int, scale: Float = clampedScale()): Pair<Int, Int> {
        val cfg = SkydreamsConfig.data
        val size = badgePixelSize(scale)
        val margin = 6
        val maxX = (screenW - size - margin).coerceAtLeast(margin)
        val maxY = (screenH - size - margin).coerceAtLeast(margin)
        val x = if (cfg.dmBadgeX >= 0) cfg.dmBadgeX.coerceIn(margin, maxX) else (screenW - size - 14).coerceIn(margin, maxX)
        val y = if (cfg.dmBadgeY >= 0) cfg.dmBadgeY.coerceIn(margin, maxY) else 12.coerceIn(margin, maxY)
        return x to y
    }

    private fun isBadgeVisibleNow(): Boolean {
        val cfg = SkydreamsConfig.data
        if (!cfg.dmBadgeEnabled) return false
        if (cfg.dmBadgeOnlyWhenUnread && SocialManager.totalUnreadAlerts() <= 0) return false
        return true
    }

    private fun renderHudBadge(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (!isBadgeVisibleNow()) return
        val client = Minecraft.getInstance()
        val scale = clampedScale()
        val size = badgePixelSize(scale)
        val (bx, by) = resolveBadgePosition(client.window.guiScaledWidth, client.window.guiScaledHeight, scale)
        val unread = SocialManager.totalUnreadAlerts()
        val hovered = mouseX in bx..(bx + size) && mouseY in by..(by + size)
        drawSpeechBubbleAt(graphics, bx, by, scale, unread, hovered)
    }

    /**
     * Draws standalone pixel-art Speech Bubble (Option 1) at exact scale with ZERO outer box!
     */
    fun drawSpeechBubbleAt(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        scale: Float,
        unreadCount: Int,
        hovered: Boolean,
    ) {
        val hasUnread = unreadCount > 0
        val alpha = if (hasUnread || hovered) 0xFF else 0xCC

        val pose = graphics.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(scale, scale)

        for (row in SPEECH_BUBBLE_PIXELS.indices) {
            val line = SPEECH_BUBBLE_PIXELS[row]
            for (col in line.indices) {
                val rgb = when (line[col]) {
                    'O' -> if (hovered) 0x2B6A8E else 0x1A3850
                    'H' -> 0xFFFFFF
                    'W' -> if (hovered) 0xF5FBFF else 0xE6F0FA
                    'S' -> 0xB8D4E8
                    'C' -> 0x62D4FF
                    'M' -> if (hasUnread) 0x55FFAA else 0x7CE6C2
                    else -> -1
                }
                if (rgb >= 0) {
                    graphics.fill(col, row, col + 1, row + 1, (alpha shl 24) or rgb)
                }
            }
        }
        pose.popMatrix()

        // Crisp bright red unread counter bubble tucked onto top-right corner of the Speech Bubble
        if (hasUnread) {
            val font = Minecraft.getInstance().font
            val size = badgePixelSize(scale)
            val countText = if (unreadCount > 9) "9+" else "$unreadCount"
            val cw = (font.width(countText) + 5).coerceAtLeast(10)
            val ch = 10
            val cx = x + size - cw + 3
            val cy = (y - 2).coerceAtLeast(1)
            graphics.fill(cx, cy, cx + cw, cy + ch, 0xFFE8353E.toInt())
            graphics.outline(cx, cy, cw, ch, 0xFFFF9A9E.toInt())
            graphics.text(font, countText, cx + (cw - font.width(countText) + 1) / 2, cy + 1, 0xFFFFFFFF.toInt(), false)
        }
    }

    fun availableSoundOptions(): List<Pair<String, String>> {
        val result = BUILTIN_SOUNDS.toMutableList()
        val dir = soundsDir()
        if (Files.isDirectory(dir)) {
            try {
                Files.list(dir).use { stream ->
                    stream.filter { Files.isRegularFile(it) && it.fileName.toString().lowercase().endsWith(".wav") }
                        .sorted()
                        .forEach { path ->
                            val fname = path.fileName.toString()
                            val cleanLabel = "Custom: ${fname.removeSuffix(".wav").removeSuffix(".WAV")}"
                            result += ("custom:$fname" to cleanLabel)
                        }
                }
            } catch (_: Exception) {
            }
        }
        return result
    }

    fun soundDisplayName(soundId: String): String {
        BUILTIN_SOUNDS.firstOrNull { it.first.equals(soundId, ignoreCase = true) }?.let { return it.second }
        if (soundId.startsWith("custom:", ignoreCase = true)) {
            val fname = soundId.substringAfter(":")
            return "Custom: ${fname.removeSuffix(".wav").removeSuffix(".WAV")}"
        }
        return "Pling (Steam-like)"
    }

    fun openSoundsFolder() {
        val dir = soundsDir()
        try {
            Files.createDirectories(dir)
            val readme = dir.resolve("HOW_TO_ADD_SOUNDS.txt")
            if (!Files.exists(readme)) {
                Files.writeString(
                    readme,
                    "Drop any .wav sound files into this folder (e.g. discord_ping.wav or steam_msg.wav).\n" +
                        "Then open /sd -> Settings -> Social -> Alert Sound and select your custom sound!\n",
                )
            }
            Util.getPlatform().openPath(dir)
        } catch (e: Exception) {
            SkydreamsMod.logger.warn("Failed to open custom sounds folder: {}", e.message)
        }
    }

    fun push(
        sender: String,
        rankTag: String,
        nameColor: Int,
        message: String,
        ignoreToggle: Boolean = false,
        badgeLabel: String = "DM",
        accentColor: Int = 0xFF55FFAA.toInt(),
        jumpChannel: String = "DM",
    ) {
        val cfg = SkydreamsConfig.data
        if (!ignoreToggle && !cfg.dmNotificationsEnabled) return

        val holdMs = (cfg.dmNotificationDurationSec.coerceIn(2, 15)) * 1_000L
        activeToasts += DmToast(
            sender = sender,
            rankTag = rankTag,
            nameColor = nameColor,
            message = message,
            holdMs = holdMs,
            badgeLabel = badgeLabel,
            accentColor = accentColor,
            jumpChannel = jumpChannel,
        )
        while (activeToasts.size > 3) {
            activeToasts.removeAt(0)
        }

        if (ignoreToggle || cfg.dmPingSoundEnabled) {
            playConfiguredSound()
        }
    }

    fun pushTestNotification() {
        val myName = Minecraft.getInstance().player?.gameProfile?.name ?: "SkyDreams"
        push(
            sender = myName,
            rankTag = "[MVP+]",
            nameColor = 0xFF55FFFF.toInt(),
            message = "Test DM! Wanna go lava fishing?",
            ignoreToggle = true,
        )
    }

    fun playConfiguredSound() {
        val cfg = SkydreamsConfig.data
        val volFraction = (cfg.dmNotificationVolume.coerceIn(0, 100)) / 100.0f
        if (volFraction <= 0.001f) return

        val soundId = cfg.dmNotificationSound
        if (soundId.startsWith("custom:", ignoreCase = true)) {
            val fname = soundId.substringAfter(":")
            val safeFile = fname.isNotBlank() &&
                !fname.contains('/') &&
                !fname.contains('\\') &&
                !fname.contains("..") &&
                !fname.contains('\u0000') &&
                fname.lowercase().endsWith(".wav")
            if (safeFile) {
                val baseDir = soundsDir().normalize()
                val wavPath = baseDir.resolve(fname).normalize()
                if (wavPath.startsWith(baseDir) && Files.isRegularFile(wavPath) && !Files.isSymbolicLink(wavPath)) {
                    val sizeBytes = try { Files.size(wavPath) } catch (_: Exception) { Long.MAX_VALUE }
                    if (sizeBytes in 1..MAX_CUSTOM_WAV_BYTES) {
                        playCustomWavAsync(wavPath, volFraction)
                        return
                    }
                }
            }
        }

        val (soundEvent: SoundEvent, pitch: Float) = when (soundId.uppercase()) {
            "BELL" -> SoundEvents.NOTE_BLOCK_BELL.value() to 1.25f
            "CHIME" -> SoundEvents.NOTE_BLOCK_CHIME.value() to 1.2f
            "XP_ORB" -> SoundEvents.EXPERIENCE_ORB_PICKUP to 1.0f
            "AMETHYST" -> SoundEvents.AMETHYST_BLOCK_CHIME to 1.15f
            else -> SoundEvents.NOTE_BLOCK_PLING.value() to 1.38f
        }

        val client = Minecraft.getInstance()
        client.execute {
            try {
                client.soundManager.play(SimpleSoundInstance.forUI(soundEvent, pitch, volFraction))
            } catch (_: Exception) {
            }
        }
    }

    private fun playCustomWavAsync(path: Path, volumeFraction: Float) {
        thread(name = "SkyDreams-CustomSound", isDaemon = true) {
            try {
                AudioSystem.getAudioInputStream(path.toFile()).use { stream ->
                    val clip = AudioSystem.getClip()
                    clip.open(stream)
                    if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                        val gain = clip.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
                        val db = (20.0 * log10(volumeFraction.toDouble().coerceAtLeast(0.0001))).toFloat()
                        gain.value = db.coerceIn(gain.minimum, gain.maximum)
                    }
                    clip.addLineListener { ev ->
                        if (ev.type == LineEvent.Type.STOP) {
                            clip.close()
                        }
                    }
                    clip.start()
                }
            } catch (e: Exception) {
                SkydreamsMod.logger.warn("Failed to play custom sound {}: {}", path.fileName, e.message)
                val client = Minecraft.getInstance()
                client.execute {
                    try {
                        client.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.38f, volumeFraction))
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun renderInScreen(graphics: GuiGraphicsExtractor) {
        if (activeToasts.isEmpty()) return
        lastScreenRenderMs = System.currentTimeMillis()
        renderToasts(graphics)
    }

    private fun renderToasts(graphics: GuiGraphicsExtractor) {
        toastHitboxes.clear()
        if (activeToasts.isEmpty()) return

        val now = System.currentTimeMillis()
        activeToasts.removeIf { (now - it.createdAtMs) >= (SLIDE_IN_MS + it.holdMs + SLIDE_OUT_MS) }
        if (activeToasts.isEmpty()) return

        val client = Minecraft.getInstance()
        val font = client.font
        val screenW = client.window.guiScaledWidth
        val screenH = client.window.guiScaledHeight

        val toastW = 196
        val gap = 6
        var bottomY = screenH - 12

        for (toast in activeToasts.asReversed()) {
            val totalMs = SLIDE_IN_MS + toast.holdMs + SLIDE_OUT_MS
            val elapsed = (now - toast.createdAtMs).coerceAtLeast(0L)
            val slideProgress = when {
                elapsed < SLIDE_IN_MS -> easeOutCubic(elapsed / SLIDE_IN_MS.toDouble())
                elapsed > SLIDE_IN_MS + toast.holdMs -> {
                    val outElapsed = (elapsed - SLIDE_IN_MS - toast.holdMs).coerceAtLeast(0L)
                    1.0 - easeOutCubic((outElapsed / SLIDE_OUT_MS.toDouble()).coerceIn(0.0, 1.0))
                }
                else -> 1.0
            }

            val wrapped = font.split(Component.literal(toast.message), toastW - 34).take(2)
            val toastH = 26 + wrapped.size * (font.lineHeight + 1)
            val targetX = screenW - toastW - 10
            val offsetX = ((1.0 - slideProgress) * (toastW + 20)).roundToInt()
            val x = targetX + offsetX
            val y = bottomY - toastH

            graphics.fill(x + 2, y + 2, x + toastW + 2, y + toastH + 2, 0x66000000)
            graphics.fill(x, y, x + toastW, y + toastH, 0xEC111622.toInt())
            graphics.outline(x, y, toastW, toastH, 0xCC3B5070.toInt())
            graphics.fill(x, y, x + 3, y + toastH, toast.accentColor)

            graphics.fakeItem(SocialManager.playerHead(toast.sender), x + 7, y + 6)
            graphics.fill(x + 19, y + 17, x + 24, y + 22, 0xFF0A0D14.toInt())
            graphics.fill(x + 20, y + 18, x + 23, y + 21, 0xFF55FF7F.toInt())

            val headerName = if (toast.badgeLabel == "ONLINE" && toast.rankTag.isNotBlank()) toast.rankTag else toast.sender
            val dmTag = toast.badgeLabel
            val dmW = font.width(dmTag) + 6
            val maxNameW = (toastW - 30 - dmW - 8).coerceAtLeast(40)
            val trimmedName = if (font.width(headerName) > maxNameW) {
                font.plainSubstrByWidth(headerName, maxNameW - 8) + "..."
            } else {
                headerName
            }
            graphics.text(font, trimmedName, x + 27, y + 5, toast.nameColor, true)
            val (tagBg, tagFg) = when {
                dmTag == "ONLINE" -> 0xFF1D4834.toInt() to 0xFF7BFF9C.toInt()
                dmTag.startsWith("GUILD") -> 0xFF4A3A14.toInt() to 0xFFFFDF7A.toInt()
                dmTag.startsWith("PARTY") -> 0xFF1A3A54.toInt() to 0xFF8CE8FF.toInt()
                dmTag.startsWith("CHAT") -> 0xFF3A2256.toInt() to 0xFFE2B8FF.toInt()
                else -> 0xFF1D4834.toInt() to 0xFF7BFFBE.toInt()
            }
            graphics.fill(x + toastW - dmW - 5, y + 4, x + toastW - 5, y + 14, tagBg)
            graphics.text(font, dmTag, x + toastW - dmW - 2, y + 5, tagFg, false)

            var ly = y + 16
            for (seq in wrapped) {
                graphics.text(font, seq, x + 27, ly, 0xFFE6ECF8.toInt(), false)
                ly += font.lineHeight + 1
            }

            val footerHint = when {
                toast.badgeLabel == "ONLINE" -> "Click in chat to DM"
                toast.jumpChannel != "DM" -> "Click in chat to jump"
                else -> "Click in chat or /sd"
            }
            graphics.text(font, footerHint, x + toastW - font.width(footerHint) - 6, y + toastH - 10, 0xFF7B879E.toInt(), false)

            val remainFrac = (1.0 - (elapsed.toDouble() / totalMs.toDouble())).coerceIn(0.0, 1.0)
            val barW = ((toastW - 3) * remainFrac).roundToInt()
            if (barW > 0) {
                graphics.fill(x + 3, y + toastH - 2, x + 3 + barW, y + toastH, toast.accentColor)
            }

            toastHitboxes += ToastHitbox(x, y, toastW, toastH, toast)
            bottomY = y - gap
        }
    }

    private fun easeOutCubic(t: Double): Double {
        val inv = 1.0 - t.coerceIn(0.0, 1.0)
        return 1.0 - inv * inv * inv
    }
}
