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
    MODERN("Modern (Bento)"),
}

@Serializable
enum class UpdateStream(val label: String, val description: String) {
    FULL("Full", "Only notifies for full stable releases."),
    BETA("Beta", "Includes beta and pre-release updates."),
    NONE("None", "Disables automatic update checks."),
}

@Serializable
enum class HitboxStyle(val label: String) {
    OUTLINE("Lines Only"),
    TRANSLUCENT("Translucent"),
    SOLID("Solid"),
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
    var buffAlertMinions: Boolean = true,
    var minionAlertHours: Int = 48, // Default 48h (2 days) between minion collections
    var buffAlertShowMissingHud: Boolean = false,
    var buffAlertTitleWarnings: Boolean = true,
    var dmNotificationVolume: Int = 65, // 0..100 (%)
    var dmNotificationDurationSec: Int = 6, // 2..15 seconds
    var dmNotificationSound: String = "PLING", // Built-in preset or "custom:<file.wav>"
    var dmBadgeEnabled: Boolean = false,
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
    var sidebarSlayersExpanded: Boolean = false,
    // Slayers HUD & QOL (All 6 Slayers)
    var slayerBossHudEnabled: Boolean = true,
    var slayerProgressHudEnabled: Boolean = true,
    var slayerProgressOnlyWhenActiveQuest: Boolean = true,
    var slayerProgressOnlyOnSlayerIsland: Boolean = true,
    var slayerHudShowAvgTime: Boolean = true,
    var slayerHudShowKillsToLevel: Boolean = true,
    var slayerHudShowEta: Boolean = true,
    var slayerShowShurikenStatus: Boolean = true,
    var slayerDamageBreakdownBeta: Boolean = false,
    var slayerMinibossAlertEnabled: Boolean = true,
    var slayer3dBoxesEnabled: Boolean = true,
    var slayerBoxStyle: HitboxStyle = HitboxStyle.TRANSLUCENT,
    var slayerBoxFillOpacity: Int = 28, // 5..100 (%) fill opacity in Translucent mode
    var slayerMinibossBoxColorRgb: Int = 0xFFD155, // Gold default for Miniboss 3D boxes
    // Enderman (Voidgloom)
    var slayerYangGlyphAlertEnabled: Boolean = true,
    var slayerYangGlyphSoundEnabled: Boolean = false,
    var slayerEmanGlyphBox: Boolean = true,
    var slayerEmanNukekubiCounter: Boolean = true,
    // Wolf (Reworked Sven T1–T5)
    var slayerWolfPossessedBox: Boolean = true,
    var slayerWolfExplosiveAlert: Boolean = true,
    // Spider (Reworked Tarantula T1–T5)
    var slayerSpiderEggBox: Boolean = true,
    var slayerSpiderBatAlert: Boolean = true,
    // Vampire (Riftstalker Bloodfiend T1–T5)
    var slayerVampStakeAlert: Boolean = true,
    var slayerVampImpelAlert: Boolean = true,
    var slayerVampSpringSoundFix: Boolean = true,
    var slayerVampIchorBox: Boolean = true,
    // Blaze (Inferno Demonlord T1–T4)
    var slayerBlazeAttunementBorder: Boolean = true,
    var slayerBlazePillarAlert: Boolean = true,
    // Zombie (Revenant / Atoned Horror T1–T5)
    var slayerZombieTntAlert: Boolean = true,
    // Post-kill chat & Aatrox
    var slayerKillTimeChatEnabled: Boolean = true,
    var slayerAatroxBonus: Boolean = false,
    // HUD coordinates & scales
    var slayerBossHudX: Int = -1,
    var slayerBossHudY: Int = -1,
    var slayerBossHudScale: Float = 1.0f,
    var slayerProgressHudX: Int = -1,
    var slayerProgressHudY: Int = -1,
    var slayerProgressHudScale: Float = 1.0f,
    // Weird / Weirder Tuba Countdown Timer HUD
    var tubaTimerHudEnabled: Boolean = true,
    var tubaTimerHudX: Int = -1,
    var tubaTimerHudY: Int = -1,
    var tubaTimerHudScale: Float = 1.0f,
    // Modern GUI customization (Settings -> GUI)
    var backgroundOpacity: Int = 100, // 20..100 (%) — 100 = true 100% solid opaque
    var backgroundColorRgb: Int = 0x1D1F23, // Base RGB tint (default Charcoal)
    var accentColorRgb: Int = 0, // 0 = Auto (follows active section color)
    var smoothFontEnabled: Boolean = true, // true = Smooth TTF font, false = Pixel Minecraft font
    var blurBehindWindow: Boolean = true, // Soft Minecraft world blur behind Modern Bento menu
    var dimBehindWindow: Boolean = false, // Optional dim behind window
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
        data.backgroundOpacity = 100
        data.backgroundColorRgb = 0x1D1F23
        data.accentColorRgb = 0
        data.smoothFontEnabled = true
        data.blurBehindWindow = true
        data.dimBehindWindow = false
        data.showPercentages = true
        data.showCardIcons = true
        data.modernColumns = 3
        save()
    }
}
