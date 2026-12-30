package com.skydreams.config

import com.skydreams.SkydreamsMod
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

@Serializable
enum class UiStyle(val label: String) {
    CLASSIC("Classic"),
    MODERN("Modern"),
}

@Serializable
enum class UpdateStream(val label: String, val description: String) {
    FULL("Full", "Only notifies for full stable releases."),
    BETA("Beta", "Includes beta and pre-release updates."),
    NONE("None", "Disables automatic update checks."),
}

@Serializable
data class ConfigData(
    var enabled: Boolean = true,
    var uiStyle: UiStyle = UiStyle.MODERN,
    var updateStream: UpdateStream = UpdateStream.BETA,
    var showGlobalInSubTabs: Boolean = true,
    var ironmanMode: Boolean = false,
    var completedSetupTutorial: Boolean = false,
    var interceptSocialCommands: Boolean = true,
    var dmNotificationsEnabled: Boolean = true,
    var dmPingSoundEnabled: Boolean = true,
    var favoriteOnlineToastEnabled: Boolean = true,
    var mentionGuildEnabled: Boolean = true,
    var mentionPartyEnabled: Boolean = true,
    var mentionAllChatEnabled: Boolean = true,
    var customMentionWords: String = "", // Comma-separated extra trigger words (IGN is always matched automatically)
    // Per-buff Expiring Soon (1h, 30m, 5m, 1m) & Missing Warnings (Settings -> Buff Alerts)
    var buffAlertsEnabled: Boolean = true,
    var buffAlertCake: Boolean = true,
    var buffAlertBeacon: Boolean = true,
    var buffAlertCookie: Boolean = true,
    var buffAlertGodPot: Boolean = true,
    var buffAlertShowMissingHud: Boolean = false,
    var buffAlertTitleWarnings: Boolean = true,
    var dmNotificationVolume: Int = 65, // 0..100 (%)
    var dmNotificationDurationSec: Int = 6, // 2..15 seconds
    var dmNotificationSound: String = "PLING", // Built-in preset or "custom:<file.wav>"
    var dmBadgeEnabled: Boolean = true,
    var dmBadgeOnlyWhenUnread: Boolean = false,
    var dmBadgeX: Int = -1, // -1 = auto default position
    var dmBadgeY: Int = -1,
    var dmBadgeScale: Float = 1.25f, // 0.75f .. 2.5f zoom scale
    // Unified In-Game Chat integration (Settings -> Chat) — purely visual, zero conflict with SBO/Feesh/RFU/SkyHanni!
    var chatTabsEnabled: Boolean = true,
    var chatShowNicknamesInChat: Boolean = true,
    var chatHighlightMentions: Boolean = true,
    var chatEmojiPickerInChat: Boolean = true,
    // Remembered open/closed states for collapsible sections & sidebar trees (default closed!)
    var aboutCreditsExpanded: Boolean = false,
    var settingsDataExpanded: Boolean = false,
    var sidebarTrackingExpanded: Boolean = false,
    var sidebarTrackingFishingExpanded: Boolean = false,
    var sidebarMagicFindExpanded: Boolean = false,
    var sidebarMagicFindFishingExpanded: Boolean = false,
    var sidebarMiningExpanded: Boolean = false,
    // Voidgloom Slayer HUD (Slayers tab)
    var slayerBossHudEnabled: Boolean = true,
    var slayerProgressHudEnabled: Boolean = true,
    var slayerProgressOnlyWhenActiveQuest: Boolean = true,
    var slayerYangGlyphAlertEnabled: Boolean = true,
    var slayerYangGlyphSoundEnabled: Boolean = false,
    var slayerKillTimeChatEnabled: Boolean = true,
    var slayerAatroxBonus: Boolean = false,
    var slayerBossHudX: Int = -1,
    var slayerBossHudY: Int = -1,
    var slayerBossHudScale: Float = 1.0f,
    var slayerProgressHudX: Int = -1,
    var slayerProgressHudY: Int = -1,
    var slayerProgressHudScale: Float = 1.0f,
    // Modern GUI customization (Settings -> GUI)
    var backgroundOpacity: Int = 72, // 20..100 (%)
    var backgroundColorRgb: Int = 0x0E1118, // Base RGB tint (default Midnight)
    var accentColorRgb: Int = 0, // 0 = Auto (follows active section color)
    var dimBehindWindow: Boolean = false, // Off = crisp translucent HUD over world
    var showPercentages: Boolean = true, // Show right-aligned XX.X% on Modern bars
    var showCardIcons: Boolean = true, // Show SkyBlock item icons beside titles
    var modernColumns: Int = 3, // 2 or 3 columns in Modern HUD
)

object SkydreamsConfig {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val configPath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}.json")

    var data: ConfigData = ConfigData()
        private set

    fun load() {
        val path = configPath
        if (!Files.exists(path)) {
            data = ConfigData()
            save()
            return
        }

        try {
            val content = Files.readString(path).removePrefix("\uFEFF")
            data = json.decodeFromString<ConfigData>(content)
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to load SkyDreams config, using defaults.", e)
            data = ConfigData()
        }
    }

    fun save() {
        val path = configPath
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(ConfigData.serializer(), data))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to save SkyDreams config.", e)
        }
    }

    fun resetGuiDefaults() {
        data.backgroundOpacity = 72
        data.backgroundColorRgb = 0x0E1118
        data.accentColorRgb = 0
        data.dimBehindWindow = false
        data.showPercentages = true
        data.showCardIcons = true
        data.modernColumns = 3
        save()
    }
}
