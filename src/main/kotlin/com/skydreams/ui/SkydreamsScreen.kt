package com.skydreams.ui

import com.skydreams.config.HitboxStyle
import com.skydreams.config.SkydreamsConfig
import com.skydreams.config.UiStyle
import com.skydreams.config.UpdateStream
import com.skydreams.magicfind.BuffAlertHud
import com.skydreams.magicfind.CheckStatus
import com.skydreams.magicfind.EffectiveMfBreakdown
import com.skydreams.magicfind.MagicFindCatalog
import com.skydreams.magicfind.MagicFindCategory
import com.skydreams.magicfind.MagicFindEntry
import com.skydreams.magicfind.MagicFindIcons
import com.skydreams.magicfind.MagicFindPriceService
import com.skydreams.magicfind.MagicFindProfile
import com.skydreams.magicfind.MagicFindRepository
import com.skydreams.magicfind.MagicFindScanner
import com.skydreams.magicfind.MagicFindSection
import com.skydreams.magicfind.MagicFindSubMode
import com.skydreams.magicfind.MagicFindUpgrade
import com.skydreams.magicfind.MfLoadoutGroup
import com.skydreams.mining.EvaluatedMiningStep
import com.skydreams.mining.MiningHelperCatalog
import com.skydreams.mining.MiningHelperCategory
import com.skydreams.mining.MiningProfile
import com.skydreams.mining.MiningScanner
import com.skydreams.mining.MiningSection
import com.skydreams.mining.MiningStage
import com.skydreams.mining.ScannedArmorPiece
import com.skydreams.mining.ScannedDrill
import com.skydreams.mining.ScannedEquipmentPiece
import com.skydreams.mining.ScannedMiningPet
import com.skydreams.minion.MinionTracker
import com.skydreams.slayer.SlayerHudRenderer
import com.skydreams.slayer.SlayerProfile
import com.skydreams.slayer.SlayerTracker
import com.skydreams.slayer.SlayerType
import com.skydreams.slayer.TubaTimerTracker
import com.skydreams.social.DmToastHud
import com.skydreams.social.EmojiEntry
import com.skydreams.social.FriendEntry
import com.skydreams.social.GuildMemberEntry
import com.skydreams.social.InGameChatManager
import com.skydreams.social.SocialChatMessage
import com.skydreams.social.SocialEmojis
import com.skydreams.social.SocialGroup
import com.skydreams.social.SocialManager
import com.skydreams.social.SocialPresence
import com.skydreams.social.SocialSortMode
import com.skydreams.social.SocialSubTab
import com.skydreams.tracking.TrackingCatalog
import com.skydreams.tracking.TrackingRepository
import com.skydreams.tracking.TrackingSection
import com.skydreams.update.UpdateChecker
import com.skydreams.update.UpdateStatus
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.lwjgl.glfw.GLFW
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

class SkydreamsScreen(
    initialSocialTab: SocialSubTab? = null,
    initialDmTarget: String? = null,
) : Screen(Component.literal("SkyDreams")) {
    private enum class MainTab {
        ABOUT,
        SOCIAL,
        TRACKING,
        MAGIC_FIND,
        MINING,
        SLAYERS,
        UPGRADES,
        SETTINGS,
    }

    private enum class SidebarIcon {
        NONE,
        SPARKLE,
        MAGIC_STAR,
        SOCIAL,
        UP_ARROW,
        GEAR,
    }

    private enum class StatusFilter {
        ALL,
        MISSING_UPGRADE,
        OBTAINED,
    }

    private enum class UpgradeSortMode {
        COINS_PER_MF,
        CHEAPEST_TOTAL,
    }

    private enum class UpgradeStatMode {
        MAGIC_FIND,
        TRACKING,
    }

    private enum class SettingsSubTab {
        DATA_SCANS,
        SOCIAL,
        CHAT,
        BUFFS,
        GUI,
    }

    private enum class SocialEditMode {
        NICKNAME,
        NOTE,
    }

    private enum class SlayerSubSection(val id: String, val label: String, val slayerType: SlayerType? = null) {
        OVERVIEW("overview", "Overview"),
        ENDERMAN("enderman", "Enderman", SlayerType.ENDERMAN),
        WOLF("wolf", "Wolf", SlayerType.WOLF),
        SPIDER("spider", "Spider", SlayerType.SPIDER),
        BLAZE("blaze", "Blaze", SlayerType.BLAZE),
        ZOMBIE("zombie", "Zombie", SlayerType.ZOMBIE),
        VAMPIRE("vampire", "Vampire", SlayerType.VAMPIRE),
        HUD_TOOLS("hud_tools", "HUD & Tools"),
    }

    private data class SidebarItem(
        val id: String,
        val label: String,
        val indentLevel: Int,
        val themeColor: Int,
        val icon: SidebarIcon = SidebarIcon.NONE,
        val expandable: Boolean = false,
        val expanded: Boolean = false,
        val active: Boolean = false,
        val onClick: () -> Unit,
    )

    private data class ClickRegion(
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val onRightClick: (() -> Unit)? = null,
        val onClick: (() -> Unit)? = null,
    )

    private data class ColorPreset(val name: String, val rgb: Int)

    private val bgColorPresets = listOf(
        ColorPreset("Charcoal", 0x1D1F23),
        ColorPreset("Obsidian", 0x0F1117),
        ColorPreset("Midnight", 0x0E1118),
        ColorPreset("Slate", 0x171E2B),
        ColorPreset("Amethyst", 0x170E24),
        ColorPreset("Forest", 0x0C1B15),
    )

    private val accentColorPresets = listOf(
        ColorPreset("Auto", 0x000000),
        ColorPreset("Sky Blue", 0x3B82F6),
        ColorPreset("Ice Cyan", 0x38BDF8),
        ColorPreset("Amethyst", 0xA855F7),
        ColorPreset("Emerald", 0x22C55E),
        ColorPreset("Amber", 0xF59E0B),
        ColorPreset("Crimson", 0xEF4444),
    )

    private val smoothFontDesc = FontDescription.Resource(Identifier.fromNamespaceAndPath("skydreams", "smooth"))
    private val smoothBoldDesc = FontDescription.Resource(Identifier.fromNamespaceAndPath("skydreams", "smooth_bold"))
    private val smoothFontStyle: Style = Style.EMPTY.withFont(smoothFontDesc)
    private val smoothBoldStyle: Style = Style.EMPTY.withFont(smoothBoldDesc)

    private fun useSmoothFont(): Boolean = isBentoUi

    private fun styledText(text: String, bold: Boolean = false): Component =
        if (useSmoothFont()) {
            Component.literal(text).withStyle(if (bold) smoothBoldStyle else smoothFontStyle)
        } else {
            Component.literal(text)
        }

    private fun textW(text: String, bold: Boolean = false): Int =
        if (useSmoothFont()) font.width(styledText(text, bold)) else font.width(text)

    private fun drawText(
        graphics: GuiGraphicsExtractor,
        text: String,
        x: Int,
        y: Int,
        color: Int,
        shadow: Boolean = false,
    ) {
        if (useSmoothFont()) {
            // In Modern (Bento), shadow=true uses crisp hinted Roboto-Bold with NO blurry drop-shadow!
            graphics.text(font, styledText(text, bold = shadow), x, y, color, false)
        } else {
            graphics.text(font, text, x, y, color, shadow)
        }
    }

    /**
     * Exact integer physical pixel scale for Modern (Bento):
     * Maps 1 virtual pixel = EXACTLY 2×2 physical monitor pixels on GUI Scale 3/4 (zero fractional blur!)
     * while keeping the modal floating at ~78% of the screen with a spacious 740×418 interior!
     */
    private fun currentUiScale(): Float {
        if (!isBentoUi) return 1.0f
        val gs = minecraft.window.guiScale.coerceAtLeast(1)
        return if (gs >= 3) 2.0f / gs.toFloat() else 1.0f
    }

    private fun placeWidget(box: EditBox?, vx: Int, vy: Int, vw: Int, vh: Int? = null) {
        if (box == null) return
        val s = currentUiScale()
        box.x = (vx * s).roundToInt()
        box.y = (vy * s).roundToInt()
        box.width = (vw * s).roundToInt().coerceAtLeast(36)
        if (vh != null) {
            box.height = (vh * s).roundToInt().coerceAtLeast(13)
        }
    }

    private var activeTab: MainTab = if (initialSocialTab != null) MainTab.SOCIAL else MainTab.ABOUT
    private var activeSocialTab: SocialSubTab = initialSocialTab ?: SocialSubTab.FRIENDS
    private var socialOnlineOnly: Boolean = false
    private var socialSortMode: SocialSortMode = SocialSortMode.STATUS
    private var selectedFriendName: String? = initialDmTarget?.also { SocialManager.markDmRead(it) }
        ?: SocialManager.openDmTabs().lastOrNull()
    private var selectedGuildMemberName: String? = null
    private var selectedGroupId: String? = null
    private var pendingRemoveFriendName: String? = null
    private var pendingRemoveUntilMs: Long = 0L
    private var pendingClearDmHistoryUntilMs: Long = 0L

    // Floating right-click Steam context menu state
    private var contextMenuTarget: String? = null
    private var contextMenuIsGuild: Boolean = false
    private var contextMenuX: Int = 0
    private var contextMenuY: Int = 0
    private var contextMenuBounds: IntArray = intArrayOf(0, 0, 0, 0)
    private val contextMenuRegions = mutableListOf<ClickRegion>()

    private var activeMfSection: MagicFindSection = MagicFindSection.ALL
    private var activeMfSubMode: MagicFindSubMode? = null
    private var activeMfGroupFilter: MfLoadoutGroup? = null
    private var activeTrackingSection: TrackingSection = TrackingSection.ALL
    private var activeMiningSection: MiningSection = MiningSection.OVERVIEW
    private var miningStageFilter: MiningStage = MiningStage.EARLY
    private var miningCatFilter: MiningHelperCategory? = null
    private var miningHideDone: Boolean = false
    private var miningExpanded: Boolean
        get() = SkydreamsConfig.data.sidebarMiningExpanded
        set(value) {
            if (SkydreamsConfig.data.sidebarMiningExpanded != value) {
                SkydreamsConfig.data.sidebarMiningExpanded = value
                SkydreamsConfig.save()
            }
        }
    private var activeSlayerSection: SlayerSubSection = SlayerSubSection.OVERVIEW
    private var selectedBentoSlayer: SlayerType = SlayerTracker.displaySlayerType()
    private var sidebarScroll: Double = 0.0
    private var sidebarMaxScroll: Int = 0
    private var slayersExpanded: Boolean
        get() = SkydreamsConfig.data.sidebarSlayersExpanded
        set(value) {
            if (SkydreamsConfig.data.sidebarSlayersExpanded != value) {
                SkydreamsConfig.data.sidebarSlayersExpanded = value
                SkydreamsConfig.save()
            }
        }
    private var trackingExpanded: Boolean
        get() = SkydreamsConfig.data.sidebarTrackingExpanded
        set(value) {
            if (SkydreamsConfig.data.sidebarTrackingExpanded != value) {
                SkydreamsConfig.data.sidebarTrackingExpanded = value
                SkydreamsConfig.save()
            }
        }
    private var trackingFishingExpanded: Boolean
        get() = SkydreamsConfig.data.sidebarTrackingFishingExpanded
        set(value) {
            if (SkydreamsConfig.data.sidebarTrackingFishingExpanded != value) {
                SkydreamsConfig.data.sidebarTrackingFishingExpanded = value
                SkydreamsConfig.save()
            }
        }
    private var magicFindExpanded: Boolean
        get() = SkydreamsConfig.data.sidebarMagicFindExpanded
        set(value) {
            if (SkydreamsConfig.data.sidebarMagicFindExpanded != value) {
                SkydreamsConfig.data.sidebarMagicFindExpanded = value
                SkydreamsConfig.save()
            }
        }
    private var fishingExpanded: Boolean
        get() = SkydreamsConfig.data.sidebarMagicFindFishingExpanded
        set(value) {
            if (SkydreamsConfig.data.sidebarMagicFindFishingExpanded != value) {
                SkydreamsConfig.data.sidebarMagicFindFishingExpanded = value
                SkydreamsConfig.save()
            }
        }
    private var aboutCreditsExpanded: Boolean
        get() = SkydreamsConfig.data.aboutCreditsExpanded
        set(value) {
            if (SkydreamsConfig.data.aboutCreditsExpanded != value) {
                SkydreamsConfig.data.aboutCreditsExpanded = value
                SkydreamsConfig.save()
            }
        }
    private var settingsDataExpanded: Boolean
        get() = SkydreamsConfig.data.settingsDataExpanded
        set(value) {
            if (SkydreamsConfig.data.settingsDataExpanded != value) {
                SkydreamsConfig.data.settingsDataExpanded = value
                SkydreamsConfig.save()
            }
        }
    private var statusFilter: StatusFilter = StatusFilter.ALL
    private var upgradeSortMode: UpgradeSortMode = UpgradeSortMode.COINS_PER_MF
    private var upgradeStatMode: UpgradeStatMode = UpgradeStatMode.MAGIC_FIND
    private var settingsSubTab: SettingsSubTab = SettingsSubTab.DATA_SCANS
    private var showTutorialOverlay: Boolean = initialSocialTab == null && !SkydreamsConfig.data.completedSetupTutorial

    private var searchQuery: String = ""
    private var searchBox: EditBox? = null
    private var socialChatBox: EditBox? = null
    private var newGroupBox: EditBox? = null
    private var customMentionBox: EditBox? = null
    private var noteEditBox: EditBox? = null
    private var editingNoteTarget: String? = null
    private var editingFieldMode: SocialEditMode = SocialEditMode.NICKNAME

    // Emoji picker & live :shortcode autocomplete popup state
    private var emojiPickerOpen: Boolean = false
    private var emojiPickerHypixelTab: Boolean = !SocialEmojis.isRfuInstalled
    private var emojiPickerScrollRow: Int = 0
    private var emojiPickerMaxScrollRow: Int = 0
    private var emojiSuggestIndex: Int = 0
    private var emojiPopupBounds: IntArray = intArrayOf(0, 0, 0, 0)
    private val emojiPopupRegions = mutableListOf<ClickRegion>()
    private var socialInputLeft: Int = 0
    private var socialInputTop: Int = 0
    private var socialInputRight: Int = 0
    private var socialChatScrollOffset: Int = 0
    private var socialChatPaneLeft: Int = 0
    private var socialChatPaneTop: Int = 0
    private var socialChatPaneRight: Int = 0
    private var socialChatPaneBottom: Int = 0
    private var socialChatMaxScroll: Int = 0

    // Smooth scrolling state (frame-rate independent exponential lerp)
    private var targetScroll: Double = 0.0
    private var visualScroll: Double = 0.0
    private var maxScroll: Int = 0
    private var lastFrameNanos: Long = System.nanoTime()

    // Draggable scrollbar geometry
    private var draggingScrollbar: Boolean = false
    private var scrollTrackX = 0
    private var scrollTrackTop = 0
    private var scrollTrackHeight = 0
    private var scrollThumbHeight = 0

    // Draggable opacity slider geometry (Settings -> GUI)
    private var draggingOpacitySlider: Boolean = false
    private var opacitySliderX = 0
    private var opacitySliderY = 0
    private var opacitySliderW = 0
    private var opacitySliderH = 0

    // Draggable volume & duration slider geometry (Settings -> Social)
    private var draggingVolumeSlider: Boolean = false
    private var volumeSliderX = 0
    private var volumeSliderY = 0
    private var volumeSliderW = 0
    private var volumeSliderH = 0

    private var draggingDurationSlider: Boolean = false
    private var durationSliderX = 0
    private var durationSliderY = 0
    private var durationSliderW = 0
    private var durationSliderH = 0

    private var panelX = 0
    private var panelY = 0
    private var panelWidth = 620
    private var panelHeight = 348
    private var lastLayoutBento: Boolean = false

    private val isBentoUi: Boolean
        get() = SkydreamsConfig.data.uiStyle == UiStyle.MODERN

    private val headerHeight = 32
    private val sidebarWidth: Int
        get() = if (isBentoUi) 40 else 124

    private val clickRegions = mutableListOf<ClickRegion>()
    private var pendingTooltip: List<Component>? = null
    private var settingsFeedback: String = ""
    private var settingsFeedbackUntilMs: Long = 0L
    private var hasScannedOnOpen = false

    override fun init() {
        super.init()

        if (!hasScannedOnOpen) {
            hasScannedOnOpen = true
            SocialManager.markUserActivity()
            MagicFindIcons.clearFallbacks()
            TrackingCatalog.refreshSymbolCache()
            MagicFindScanner.scanLiveState()
            MiningScanner.scanLiveState()
        }

        val bento = isBentoUi
        lastLayoutBento = bento
        val s = currentUiScale()
        val vw = (width / s).roundToInt()
        val vh = (height / s).roundToInt()
        panelWidth = if (bento) {
            minOf(740, (vw * 0.80).roundToInt()).coerceAtLeast(420)
        } else {
            minOf(620, width - 16).coerceAtLeast(360)
        }
        panelHeight = if (bento) {
            minOf(388, (vh * 0.76).roundToInt()).coerceAtLeast(260)
        } else {
            minOf(344, height - 16).coerceAtLeast(220)
        }
        panelX = (vw - panelWidth) / 2
        panelY = (vh - panelHeight) / 2

        val searchWidth = minOf(165, panelWidth - sidebarWidth - 130).coerceAtLeast(84)
        val searchHeight = 17
        val searchX = panelX + panelWidth - searchWidth - 10
        val searchY = panelY + (headerHeight - searchHeight) / 2

        val editBox = EditBox(
            font,
            (searchX * s).roundToInt(),
            (searchY * s).roundToInt(),
            (searchWidth * s).roundToInt(),
            (searchHeight * s).roundToInt().coerceAtLeast(13),
            Component.literal("Search"),
        ).apply {
            setMaxLength(48)
            setHint(Component.literal("Search..."))
            value = searchQuery
            setResponder { text ->
                searchQuery = text
                resetScroll()
            }
        }

        searchBox = addRenderableWidget(editBox).apply {
            visible = !showTutorialOverlay
        }

        val chatBox = EditBox(
            font,
            panelX + sidebarWidth + 200,
            panelY + panelHeight - 28,
            160,
            18,
            Component.literal("ChatMessage"),
        ).apply {
            setMaxLength(180)
            setHint(Component.literal("Type a message..."))
            visible = !showTutorialOverlay && activeTab == MainTab.SOCIAL
        }
        socialChatBox = addRenderableWidget(chatBox)

        val groupBox = EditBox(
            font,
            panelX + sidebarWidth + 14,
            panelY + headerHeight + 48,
            120,
            16,
            Component.literal("NewGroup"),
        ).apply {
            setMaxLength(24)
            setHint(Component.literal("New group name..."))
            visible = false
        }
        newGroupBox = addRenderableWidget(groupBox)

        val mentionBox = EditBox(
            font,
            panelX + sidebarWidth + 140,
            panelY + headerHeight + 100,
            180,
            16,
            Component.literal("CustomMentions"),
        ).apply {
            setMaxLength(80)
            setHint(Component.literal("e.g. nick, alias (IGN auto)"))
            value = SkydreamsConfig.data.customMentionWords
            setResponder { text ->
                if (SkydreamsConfig.data.customMentionWords != text) {
                    SkydreamsConfig.data.customMentionWords = text
                    SkydreamsConfig.save()
                }
            }
            visible = false
        }
        customMentionBox = addRenderableWidget(mentionBox)

        val noteBox = EditBox(
            font,
            panelX + sidebarWidth + 200,
            panelY + headerHeight + 80,
            130,
            15,
            Component.literal("PlayerNote"),
        ).apply {
            setMaxLength(80)
            setHint(Component.literal("Set nickname or note..."))
            visible = false
        }
        noteEditBox = addRenderableWidget(noteBox)
    }

    fun switchToSocial(subTab: SocialSubTab) {
        activeTab = MainTab.SOCIAL
        activeSocialTab = subTab
        showTutorialOverlay = false
        resetScroll()
        socialChatScrollOffset = 0
    }

    override fun removed() {
        SocialManager.activeDmTarget = null
        SocialManager.viewingGuildChat = false
        super.removed()
    }

    private fun updatePanelBounds() {
        val bento = isBentoUi
        val s = currentUiScale()
        val vw = (width / s).roundToInt()
        val vh = (height / s).roundToInt()
        val targetW = if (bento) {
            minOf(740, (vw * 0.80).roundToInt()).coerceAtLeast(420)
        } else {
            minOf(620, width - 16).coerceAtLeast(360)
        }
        val targetH = if (bento) {
            minOf(388, (vh * 0.76).roundToInt()).coerceAtLeast(260)
        } else {
            minOf(344, height - 16).coerceAtLeast(220)
        }
        if (targetW != panelWidth || targetH != panelHeight || bento != lastLayoutBento) {
            lastLayoutBento = bento
            panelWidth = targetW
            panelHeight = targetH
            panelX = (vw - panelWidth) / 2
            panelY = (vh - panelHeight) / 2
            val searchW = minOf(165, panelWidth - sidebarWidth - 130).coerceAtLeast(84)
            placeWidget(searchBox, panelX + panelWidth - searchW - 10, panelY + (headerHeight - 17) / 2, searchW, 17)
        }
    }

    private fun resetScroll() {
        targetScroll = 0.0
        visualScroll = 0.0
        draggingScrollbar = false
    }

    private fun resolveAccent(defaultAccent: Int): Int {
        val cfg = SkydreamsConfig.data
        return if (cfg.accentColorRgb != 0) {
            (0xFF shl 24) or (cfg.accentColorRgb and 0xFFFFFF)
        } else {
            defaultAccent
        }
    }

    private fun bentoAccent(fallback: Int = 0xFF4DE1FF.toInt()): Int = resolveAccent(fallback)

    private fun slayerItemStack(type: SlayerType): ItemStack = when (type) {
        SlayerType.ENDERMAN -> ItemStack(Items.ENDER_EYE)
        SlayerType.WOLF -> ItemStack(Items.BONE)
        SlayerType.SPIDER -> ItemStack(Items.SPIDER_EYE)
        SlayerType.BLAZE -> ItemStack(Items.BLAZE_POWDER)
        SlayerType.ZOMBIE -> ItemStack(Items.ROTTEN_FLESH)
        SlayerType.VAMPIRE -> ItemStack(Items.REDSTONE)
    }

    /**
     * Sleek anti-aliased SDF sliding pill switch (28×14px capsule + circular 10×10px knob).
     */
    private fun drawPillSwitch(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        enabled: Boolean,
        accentColor: Int = bentoAccent(),
    ) {
        val w = 28
        val h = 14
        val trackBg = if (enabled) accentColor else 0xFF333844.toInt()
        val trackBorder = if (enabled) brighten(accentColor) else 0xFF474E5E.toInt()
        fillRounded(graphics, x, y, w, h, 7, trackBg)
        outlineRounded(graphics, x, y, w, h, 7, trackBorder)
        val knobSize = 10
        val knobX = if (enabled) x + w - knobSize - 2 else x + 2
        val knobY = y + 2
        fillRounded(graphics, knobX, knobY, knobSize, knobSize, 5, if (enabled) 0xFFFFFFFF.toInt() else 0xFFD0D5E0.toInt())
    }

    private fun bentoSurfaceAlpha(): Double =
        (SkydreamsConfig.data.backgroundOpacity.coerceIn(20, 100)) / 100.0

    private fun bentoCardBg(hovered: Boolean = false): Int {
        val base = SkydreamsConfig.data.backgroundColorRgb
        val rgb = shiftBrightness(base, if (hovered) 20 else 12)
        return argb(rgb, bentoSurfaceAlpha())
    }

    private fun bentoSubCardBg(hovered: Boolean = false): Int {
        val base = SkydreamsConfig.data.backgroundColorRgb
        val rgb = shiftBrightness(base, if (hovered) 4 else -6)
        return argb(rgb, bentoSurfaceAlpha())
    }

    private fun bentoBorderCol(): Int {
        val base = SkydreamsConfig.data.backgroundColorRgb
        return argb(shiftBrightness(base, 30), (bentoSurfaceAlpha() + 0.14).coerceAtMost(1.0))
    }

    /**
     * Clean Bento matte tile surface derived from the active background palette & opacity (100% = solid opaque!).
     */
    private fun drawBentoCard(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        hovered: Boolean = false,
        borderColor: Int = bentoBorderCol(),
        bgColor: Int = bentoCardBg(hovered),
    ) {
        fillRounded(graphics, x, y, w, h, 5, bgColor)
        outlineRounded(graphics, x, y, w, h, 5, borderColor)
    }

    /**
     * Crisp 7x7 pixel-art Up Arrow icon for Upgrades (replaces old triangle).
     */
    private fun drawPixelUpArrow(graphics: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        graphics.fill(x + 3, y, x + 4, y + 7, color)
        graphics.fill(x + 2, y + 1, x + 5, y + 2, color)
        graphics.fill(x + 1, y + 2, x + 6, y + 3, color)
        graphics.fill(x, y + 3, x + 2, y + 4, color)
        graphics.fill(x + 5, y + 3, x + 7, y + 4, color)
    }

    private fun argb(rgb: Int, alphaFraction: Double): Int {
        val a = (alphaFraction.coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (rgb and 0xFFFFFF)
    }

    private fun shiftBrightness(rgb: Int, delta: Int): Int {
        val r = (((rgb shr 16) and 0xFF) + delta).coerceIn(0, 255)
        val g = (((rgb shr 8) and 0xFF) + delta).coerceIn(0, 255)
        val b = ((rgb and 0xFF) + delta).coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    private fun buildSidebarItems(): List<SidebarItem> {
        val items = mutableListOf<SidebarItem>()

        val hasUpdate = UpdateChecker.status == UpdateStatus.UPDATE_AVAILABLE
        items += SidebarItem(
            id = "about",
            label = if (hasUpdate) "✦ About (!)" else "✦ About",
            indentLevel = 0,
            themeColor = if (hasUpdate) 0xFFFF7A7A.toInt() else 0xFF5CE1FF.toInt(),
            active = activeTab == MainTab.ABOUT,
            onClick = {
                activeTab = MainTab.ABOUT
                resetScroll()
            },
        )

        val unreadSocial = SocialManager.totalUnreadAlerts()
        val unreadTag = if (unreadSocial > 9) "9+" else "$unreadSocial"
        items += SidebarItem(
            id = "social",
            label = if (unreadSocial > 0) "Social ($unreadTag)" else "Social",
            indentLevel = 0,
            themeColor = 0xFF55FFAA.toInt(),
            icon = SidebarIcon.SOCIAL,
            active = activeTab == MainTab.SOCIAL,
            onClick = {
                activeTab = MainTab.SOCIAL
                contextMenuTarget = null
                resetScroll()
                if (activeSocialTab == SocialSubTab.GUILD) {
                    if (!SocialManager.guildLoaded) SocialManager.requestGuildList(false)
                } else {
                    SocialManager.autoRefreshFriendsIfStale()
                }
            },
        )

        items += SidebarItem(
            id = "tracking",
            label = "${TrackingCatalog.SYMBOL} Tracking",
            indentLevel = 0,
            themeColor = TrackingSection.ALL.accentColor,
            expandable = true,
            expanded = trackingExpanded,
            active = activeTab == MainTab.TRACKING && activeTrackingSection == TrackingSection.ALL,
            onClick = {
                if (activeTab == MainTab.TRACKING && activeTrackingSection == TrackingSection.ALL) {
                    trackingExpanded = !trackingExpanded
                } else {
                    activeTab = MainTab.TRACKING
                    activeTrackingSection = TrackingSection.ALL
                    trackingExpanded = true
                    magicFindExpanded = false
                    miningExpanded = false
                }
                resetScroll()
            },
        )

        if (trackingExpanded) {
            items += SidebarItem(
                id = "tr_diana",
                label = TrackingSection.DIANA.label,
                indentLevel = 1,
                themeColor = TrackingSection.DIANA.accentColor,
                active = activeTab == MainTab.TRACKING && activeTrackingSection == TrackingSection.DIANA,
                onClick = {
                    activeTab = MainTab.TRACKING
                    activeTrackingSection = TrackingSection.DIANA
                    resetScroll()
                },
            )

            items += SidebarItem(
                id = "tr_fishing",
                label = TrackingSection.FISHING.label,
                indentLevel = 1,
                themeColor = TrackingSection.FISHING.accentColor,
                expandable = true,
                expanded = trackingFishingExpanded,
                active = activeTab == MainTab.TRACKING && activeTrackingSection == TrackingSection.FISHING,
                onClick = {
                    if (activeTab == MainTab.TRACKING && activeTrackingSection == TrackingSection.FISHING) {
                        trackingFishingExpanded = !trackingFishingExpanded
                    } else {
                        activeTab = MainTab.TRACKING
                        activeTrackingSection = TrackingSection.FISHING
                        trackingFishingExpanded = true
                    }
                    resetScroll()
                },
            )

            if (trackingFishingExpanded) {
                items += SidebarItem(
                    id = "tr_fishing_lava",
                    label = TrackingSection.FISHING_LAVA.label,
                    indentLevel = 2,
                    themeColor = TrackingSection.FISHING_LAVA.accentColor,
                    active = activeTab == MainTab.TRACKING && activeTrackingSection == TrackingSection.FISHING_LAVA,
                    onClick = {
                        activeTab = MainTab.TRACKING
                        activeTrackingSection = TrackingSection.FISHING_LAVA
                        resetScroll()
                    },
                )
                items += SidebarItem(
                    id = "tr_fishing_water",
                    label = TrackingSection.FISHING_WATER.label,
                    indentLevel = 2,
                    themeColor = TrackingSection.FISHING_WATER.accentColor,
                    active = activeTab == MainTab.TRACKING && activeTrackingSection == TrackingSection.FISHING_WATER,
                    onClick = {
                        activeTab = MainTab.TRACKING
                        activeTrackingSection = TrackingSection.FISHING_WATER
                        resetScroll()
                    },
                )
            }

            for (sec in listOf(TrackingSection.COMBAT, TrackingSection.MINING, TrackingSection.FORAGING)) {
                items += SidebarItem(
                    id = "tr_${sec.id.lowercase()}",
                    label = sec.label,
                    indentLevel = 1,
                    themeColor = sec.accentColor,
                    active = activeTab == MainTab.TRACKING && activeTrackingSection == sec,
                    onClick = {
                        activeTab = MainTab.TRACKING
                        activeTrackingSection = sec
                        resetScroll()
                    },
                )
            }
        }

        items += SidebarItem(
            id = "magic_find",
            label = "✯ Magic Find",
            indentLevel = 0,
            themeColor = MagicFindSection.ALL.accentColor,
            expandable = true,
            expanded = magicFindExpanded,
            active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.ALL,
            onClick = {
                if (activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.ALL) {
                    magicFindExpanded = !magicFindExpanded
                } else {
                    activeTab = MainTab.MAGIC_FIND
                    activeMfSection = MagicFindSection.ALL
                    activeMfSubMode = MagicFindSubMode.defaultFor(MagicFindSection.ALL)
                    activeMfGroupFilter = null
                    magicFindExpanded = true
                    trackingExpanded = false
                    miningExpanded = false
                }
                resetScroll()
            },
        )

        if (magicFindExpanded) {
            items += SidebarItem(
                id = "mf_fishing",
                label = "Fishing",
                indentLevel = 1,
                themeColor = MagicFindSection.FISHING.accentColor,
                expandable = true,
                expanded = fishingExpanded,
                active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.FISHING,
                onClick = {
                    if (activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.FISHING) {
                        fishingExpanded = !fishingExpanded
                    } else {
                        activeTab = MainTab.MAGIC_FIND
                        activeMfSection = MagicFindSection.FISHING
                        activeMfSubMode = MagicFindSubMode.defaultFor(MagicFindSection.FISHING)
                        activeMfGroupFilter = null
                        fishingExpanded = true
                    }
                    resetScroll()
                },
            )

            if (fishingExpanded) {
                items += SidebarItem(
                    id = "mf_fishing_lava",
                    label = "Lava",
                    indentLevel = 2,
                    themeColor = MagicFindSection.FISHING_LAVA.accentColor,
                    active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.FISHING_LAVA,
                    onClick = {
                        activeTab = MainTab.MAGIC_FIND
                        activeMfSection = MagicFindSection.FISHING_LAVA
                        activeMfSubMode = MagicFindSubMode.defaultFor(MagicFindSection.FISHING_LAVA)
                        activeMfGroupFilter = null
                        resetScroll()
                    },
                )
                items += SidebarItem(
                    id = "mf_fishing_water",
                    label = "Water",
                    indentLevel = 2,
                    themeColor = MagicFindSection.FISHING_WATER.accentColor,
                    active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.FISHING_WATER,
                    onClick = {
                        activeTab = MainTab.MAGIC_FIND
                        activeMfSection = MagicFindSection.FISHING_WATER
                        activeMfSubMode = MagicFindSubMode.defaultFor(MagicFindSection.FISHING_WATER)
                        activeMfGroupFilter = null
                        resetScroll()
                    },
                )
            }

            items += SidebarItem(
                id = "mf_combat",
                label = "Combat",
                indentLevel = 1,
                themeColor = MagicFindSection.COMBAT.accentColor,
                active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.COMBAT,
                onClick = {
                    activeTab = MainTab.MAGIC_FIND
                    activeMfSection = MagicFindSection.COMBAT
                    activeMfSubMode = MagicFindSubMode.defaultFor(MagicFindSection.COMBAT)
                    activeMfGroupFilter = null
                    resetScroll()
                },
            )

            items += SidebarItem(
                id = "mf_diana",
                label = "Diana",
                indentLevel = 1,
                themeColor = MagicFindSection.DIANA.accentColor,
                active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.DIANA,
                onClick = {
                    activeTab = MainTab.MAGIC_FIND
                    activeMfSection = MagicFindSection.DIANA
                    activeMfSubMode = MagicFindSubMode.defaultFor(MagicFindSection.DIANA)
                    activeMfGroupFilter = null
                    resetScroll()
                },
            )
        }

        items += SidebarItem(
            id = "mining",
            label = "⛏ Mining",
            indentLevel = 0,
            themeColor = MiningSection.OVERVIEW.accentColor,
            expandable = true,
            expanded = miningExpanded,
            active = activeTab == MainTab.MINING && activeMiningSection == MiningSection.OVERVIEW,
            onClick = {
                if (activeTab == MainTab.MINING && activeMiningSection == MiningSection.OVERVIEW) {
                    miningExpanded = !miningExpanded
                } else {
                    activeTab = MainTab.MINING
                    activeMiningSection = MiningSection.OVERVIEW
                    miningExpanded = true
                    trackingExpanded = false
                    magicFindExpanded = false
                }
                resetScroll()
            },
        )

        if (miningExpanded) {
            items += SidebarItem(
                id = "mining_helper",
                label = MiningSection.HELPER.label,
                indentLevel = 1,
                themeColor = MiningSection.HELPER.accentColor,
                active = activeTab == MainTab.MINING && activeMiningSection == MiningSection.HELPER,
                onClick = {
                    activeTab = MainTab.MINING
                    activeMiningSection = MiningSection.HELPER
                    resetScroll()
                },
            )
        }

        items += SidebarItem(
            id = "slayers",
            label = "⚔ Slayers",
            indentLevel = 0,
            themeColor = 0xFFC57BFF.toInt(),
            expandable = true,
            expanded = slayersExpanded,
            active = activeTab == MainTab.SLAYERS && activeSlayerSection == SlayerSubSection.OVERVIEW,
            onClick = {
                if (activeTab == MainTab.SLAYERS && activeSlayerSection == SlayerSubSection.OVERVIEW) {
                    slayersExpanded = !slayersExpanded
                } else {
                    activeTab = MainTab.SLAYERS
                    activeSlayerSection = SlayerSubSection.OVERVIEW
                    slayersExpanded = true
                    trackingExpanded = false
                    magicFindExpanded = false
                    miningExpanded = false
                }
                resetScroll()
            },
        )

        if (slayersExpanded) {
            val subTabs = listOf(
                SlayerSubSection.ENDERMAN to SlayerType.ENDERMAN.accentColor,
                SlayerSubSection.WOLF to SlayerType.WOLF.accentColor,
                SlayerSubSection.SPIDER to SlayerType.SPIDER.accentColor,
                SlayerSubSection.BLAZE to SlayerType.BLAZE.accentColor,
                SlayerSubSection.ZOMBIE to SlayerType.ZOMBIE.accentColor,
                SlayerSubSection.VAMPIRE to SlayerType.VAMPIRE.accentColor,
                SlayerSubSection.HUD_TOOLS to 0xFF5CE1FF.toInt(),
            )
            for ((sub, accent) in subTabs) {
                items += SidebarItem(
                    id = "slayers_${sub.id}",
                    label = sub.label,
                    indentLevel = 1,
                    themeColor = accent,
                    active = activeTab == MainTab.SLAYERS && activeSlayerSection == sub,
                    onClick = {
                        activeTab = MainTab.SLAYERS
                        activeSlayerSection = sub
                        resetScroll()
                    },
                )
            }
        }

        items += SidebarItem(
            id = "upgrades",
            label = "Upgrades",
            indentLevel = 0,
            themeColor = 0xFFFFD155.toInt(),
            icon = SidebarIcon.UP_ARROW,
            active = activeTab == MainTab.UPGRADES,
            onClick = {
                if (activeTab == MainTab.TRACKING) {
                    upgradeStatMode = UpgradeStatMode.TRACKING
                } else if (activeTab == MainTab.MAGIC_FIND) {
                    upgradeStatMode = UpgradeStatMode.MAGIC_FIND
                }
                activeTab = MainTab.UPGRADES
                if (!SkydreamsConfig.data.ironmanMode) {
                    MagicFindPriceService.ensureLoadedAsync()
                }
                resetScroll()
            },
        )

        items += SidebarItem(
            id = "settings",
            label = "Settings",
            indentLevel = 0,
            themeColor = 0xFFC8D0E0.toInt(),
            icon = SidebarIcon.GEAR,
            active = activeTab == MainTab.SETTINGS,
            onClick = {
                activeTab = MainTab.SETTINGS
                resetScroll()
            },
        )

        return items
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        if (isBentoUi && SkydreamsConfig.data.blurBehindWindow) {
            extractBlurredBackground(graphics)
        }
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        updatePanelBounds()
        clickRegions.clear()
        pendingTooltip = null
        opacitySliderW = 0
        volumeSliderW = 0
        durationSliderW = 0

        // Only suppress DM popup/ping for the exact friend whose chat pane is actively open RIGHT NOW!
        val inSocialTab = !showTutorialOverlay && activeTab == MainTab.SOCIAL
        SocialManager.activeDmTarget = if (inSocialTab && activeSocialTab != SocialSubTab.GUILD) {
            selectedFriendName
        } else {
            null
        }
        SocialManager.viewingGuildChat = inSocialTab && activeSocialTab == SocialSubTab.GUILD
        if (SocialManager.viewingGuildChat) {
            SocialManager.clearGuildMentions()
        }

        val cfg = SkydreamsConfig.data
        val isBento = isBentoUi
        val opacity = (cfg.backgroundOpacity.coerceIn(20, 100)) / 100.0
        val baseRgb = cfg.backgroundColorRgb

        // Frame-rate independent smooth scroll update
        val nowNanos = System.nanoTime()
        val dtSec = ((nowNanos - lastFrameNanos) / 1_000_000_000.0).coerceIn(0.0, 0.1)
        lastFrameNanos = nowNanos
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        val diff = targetScroll - visualScroll
        if (abs(diff) < 0.25) {
            visualScroll = targetScroll
        } else {
            val factor = 1.0 - exp(-18.0 * dtSec)
            visualScroll += diff * factor
        }

        // Optional dim behind window (Bento uses native GPU world blur when blurBehindWindow is ON!)
        if (isBento) {
            if (cfg.dimBehindWindow) {
                graphics.fill(0, 0, width, height, 0x55000000)
            } else if (!cfg.blurBehindWindow) {
                graphics.fill(0, 0, width, height, 0x28000000)
            }
        } else if (cfg.dimBehindWindow) {
            graphics.fill(0, 0, width, height, 0x55000000)
        }

        // Main panel + border:
        // - Modern (Bento): floating matte window with TRUE 100% solid opacity + internal ~0.80x crisp UI scale!
        // - Classic: previous glowing translucent smoked-glass window with cyan-to-purple hairline glow + full sidebar
        val uiScale = currentUiScale()
        val vmx = (mouseX / uiScale).roundToInt()
        val vmy = (mouseY / uiScale).roundToInt()
        val isBentoHome = isBento && !showTutorialOverlay && activeTab == MainTab.ABOUT
        val panelBg = argb(baseRgb, opacity)
        val headerBg = if (isBento) {
            argb(shiftBrightness(baseRgb, 4), opacity)
        } else {
            argb(shiftBrightness(baseRgb, 8), (opacity + 0.08).coerceAtMost(1.0))
        }
        val dividerColor = if (isBento) {
            bentoBorderCol()
        } else {
            argb(shiftBrightness(baseRgb, 44), (opacity * 0.60).coerceIn(0.22, 0.72))
        }
        val sidebarBg = if (isBento) {
            argb(shiftBrightness(baseRgb, -7), opacity)
        } else {
            argb(shiftBrightness(baseRgb, 4), (opacity * 0.85).coerceAtMost(1.0))
        }

        val pose = graphics.pose()
        pose.pushMatrix()
        if (uiScale != 1.0f) {
            pose.scale(uiScale, uiScale)
        }

        // Soft drop shadow + smooth anti-aliased rounded window frame
        val winRadius = if (isBento) 7 else 5
        fillRounded(graphics, panelX + 2, panelY + 3, panelWidth, panelHeight, winRadius, if (isBento) 0x68000000 else 0x44000000)
        fillRounded(graphics, panelX, panelY, panelWidth, panelHeight, winRadius, panelBg)
        if (!isBentoHome) {
            fillRounded(graphics, panelX + 1, panelY + 1, panelWidth - 2, headerHeight + 4, (winRadius - 1).coerceAtLeast(2), headerBg)
            graphics.fill(panelX + 1, panelY + headerHeight, panelX + panelWidth - 1, panelY + headerHeight + 6, panelBg)
            graphics.fill(panelX + 1, panelY + headerHeight, panelX + panelWidth - 1, panelY + headerHeight + 1, dividerColor)
        }

        if (isBento) {
            outlineRounded(graphics, panelX, panelY, panelWidth, panelHeight, winRadius, dividerColor)
        } else {
            val leftBorderRgb = if (cfg.accentColorRgb != 0) cfg.accentColorRgb else 0x4DC8FF
            val rightBorderRgb = if (cfg.accentColorRgb != 0) shiftBrightness(cfg.accentColorRgb, -20) else 0x9B6BFF
            outlineGradientRounded(graphics, panelX, panelY, panelWidth, panelHeight, winRadius, leftBorderRgb, rightBorderRgb, (opacity * 0.72).coerceIn(0.35, 0.85))
        }

        val bodyTop = panelY + headerHeight + 1
        val bodyBottom = panelY + panelHeight - 1

        searchBox?.visible = !showTutorialOverlay && !isBentoHome
        socialChatBox?.visible = !showTutorialOverlay && activeTab == MainTab.SOCIAL
        newGroupBox?.visible = !showTutorialOverlay && activeTab == MainTab.SOCIAL && activeSocialTab == SocialSubTab.GROUPS
        customMentionBox?.visible = !showTutorialOverlay && activeTab == MainTab.SETTINGS && settingsSubTab == SettingsSubTab.SOCIAL
        if (showTutorialOverlay || activeTab != MainTab.SOCIAL) {
            editingNoteTarget = null
            noteEditBox?.visible = false
            emojiPickerOpen = false
        } else if (editingNoteTarget == null) {
            noteEditBox?.visible = false
        }

        // Modern (Bento) Idea 1: SkyDreams Command Center Home — Always-On Compact Left Icon Rail + 50/50 Live Dashboard!
        if (isBentoHome) {
            val sbW = sidebarWidth
            fillRounded(graphics, panelX + 1, panelY + 1, sbW + 4, panelHeight - 2, (winRadius - 1).coerceAtLeast(2), sidebarBg)
            graphics.fill(panelX + sbW, panelY + 1, panelX + sbW + 6, panelY + panelHeight - 1, panelBg)
            graphics.fill(panelX + sbW, panelY + 1, panelX + sbW + 1, panelY + panelHeight - 1, dividerColor)
            renderCompactIconRail(graphics, panelX + 1, panelY + 10, sbW - 1, panelHeight - 20, vmx, vmy)
            renderBentoHomeHub(graphics, panelX + sbW + 14, panelY + 13, panelX + panelWidth - 14, panelY + panelHeight - 10, vmx, vmy)
            outlineRounded(graphics, panelX, panelY, panelWidth, panelHeight, winRadius, dividerColor)
            pose.popMatrix()
            super.extractRenderState(graphics, mouseX, mouseY, delta)
            DmToastHud.renderInScreen(graphics)
            pendingTooltip?.let { lines ->
                graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY)
            }
            return
        }

        // Header title (inner Bento tabs show ‹ Home back arrow + SkyDreams; Classic shows ✦ SkyDreams)
        val titleY = panelY + (headerHeight - font.lineHeight) / 2
        val titleEndX = if (isBento) {
            val backX = panelX + 10
            val backHov = isInside(vmx, vmy, backX - 2, panelY + 6, 16, headerHeight - 12)
            drawText(graphics, "‹", backX + 2, titleY, if (backHov) 0xFFFFFFFF.toInt() else 0xFF9CA3AF.toInt(), false)
            if (backHov) {
                pendingTooltip = listOf(Component.literal("Back to Home").withStyle(ChatFormatting.GRAY))
            }
            clickRegions += ClickRegion(backX - 2, panelY + 6, 16, headerHeight - 12) {
                activeTab = MainTab.ABOUT
                resetScroll()
            }
            drawGradientTitle(graphics, "✦ SkyDreams", backX + 14, titleY)
        } else {
            drawGradientTitle(graphics, "✦ SkyDreams", panelX + 12, titleY)
        }

        // Live stat badge next to title
        val showingTracking = activeTab == MainTab.TRACKING ||
            (activeTab == MainTab.UPGRADES && upgradeStatMode == UpgradeStatMode.TRACKING)
        val liveTr = MagicFindProfile.live.liveTracking
        val liveMf = MagicFindProfile.live.liveMagicFind
        val livePristine = MiningProfile.live.livePristine ?: MiningProfile.data.lastPristine.takeIf { it >= 0.0 }
        if (activeTab == MainTab.MINING && livePristine != null) {
            val prText = "✧ ${MagicFindCatalog.formatMf(livePristine)}"
            val badgeX = titleEndX + 8
            val badgeW = textW(prText) + 10
            fillRounded(graphics, badgeX, titleY - 2, badgeW, font.lineHeight + 4, 2, 0x99123035.toInt())
            outlineRounded(graphics, badgeX, titleY - 2, badgeW, font.lineHeight + 4, 2, 0xCC4CE8D0.toInt())
            drawText(graphics, prText, badgeX + 5, titleY, 0xFF55F5DC.toInt(), false)
        } else if (showingTracking && liveTr != null) {
            val trText = "${TrackingCatalog.SYMBOL} ${MagicFindCatalog.formatMf(liveTr)}"
            val badgeX = titleEndX + 8
            val badgeW = textW(trText) + 10
            fillRounded(graphics, badgeX, titleY - 2, badgeW, font.lineHeight + 4, 2, 0x99281D3A.toInt())
            outlineRounded(graphics, badgeX, titleY - 2, badgeW, font.lineHeight + 4, 2, 0xCC9A6CE0.toInt())
            drawText(graphics, trText, badgeX + 5, titleY, 0xFFD49BFF.toInt(), false)
        } else if (liveMf != null) {
            val mfText = "✯ ${MagicFindCatalog.formatMf(liveMf)}"
            val badgeX = titleEndX + 8
            val badgeW = textW(mfText) + 10
            fillRounded(graphics, badgeX, titleY - 2, badgeW, font.lineHeight + 4, 2, 0x9915293A.toInt())
            outlineRounded(graphics, badgeX, titleY - 2, badgeW, font.lineHeight + 4, 2, 0xCC48B8E0.toInt())
            drawText(graphics, mfText, badgeX + 5, titleY, 0xFF5CE1FF.toInt(), false)
        }

        if (showTutorialOverlay) {
            renderTutorialOverlay(graphics, panelX + 14, bodyTop + 10, panelX + panelWidth - 14, bodyBottom - 10, vmx, vmy)
            pose.popMatrix()
            return
        }

        // Refresh button + sleek custom rounded Search pill (borderless EditBox inside our SDF pill in Bento!)
        val searchVirtualW = minOf(165, panelWidth - sidebarWidth - 130).coerceAtLeast(84)
        val searchVirtualX = panelX + panelWidth - searchVirtualW - 10
        val searchVirtualY = panelY + (headerHeight - 18) / 2
        val searchVirtualH = 18
        if (isBento) {
            val sFocused = searchBox?.isFocused == true
            val sHover = isInside(vmx, vmy, searchVirtualX, searchVirtualY, searchVirtualW, searchVirtualH)
            fillRounded(graphics, searchVirtualX, searchVirtualY, searchVirtualW, searchVirtualH, 4, bentoSubCardBg(sHover))
            outlineRounded(
                graphics,
                searchVirtualX,
                searchVirtualY,
                searchVirtualW,
                searchVirtualH,
                4,
                if (sFocused) bentoAccent() else if (sHover) brighten(dividerColor) else dividerColor,
            )
            graphics.text(font, "⌕", searchVirtualX + 5, searchVirtualY + (searchVirtualH - font.lineHeight) / 2, if (sFocused) bentoAccent() else 0xFF7B859A.toInt(), false)
            if (searchQuery.isEmpty() && !sFocused) {
                drawText(graphics, "Search...", searchVirtualX + 16, searchVirtualY + (searchVirtualH - font.lineHeight) / 2, 0xFF7B859A.toInt(), false)
            }
            searchBox?.let { box ->
                box.setBordered(false)
                box.setHint(Component.empty())
                placeWidget(box, searchVirtualX + 16, searchVirtualY + 4, searchVirtualW - 20, 12)
            }
        } else {
            searchBox?.let { box ->
                box.setBordered(true)
                box.setHint(Component.literal("Search..."))
                placeWidget(box, searchVirtualX, searchVirtualY, searchVirtualW, searchVirtualH)
            }
        }

        val refreshLabel = "Refresh"
        val refreshW = textW(refreshLabel) + 12
        val refreshH = 18
        val refreshX = searchVirtualX - refreshW - 6
        val refreshY = panelY + (headerHeight - refreshH) / 2
        val refreshHover = isInside(vmx, vmy, refreshX, refreshY, refreshW, refreshH)
        val refreshBg = when {
            isBento -> bentoCardBg(refreshHover)
            refreshHover -> argb(shiftBrightness(baseRgb, 38), 0.85)
            else -> argb(shiftBrightness(baseRgb, 18), 0.65)
        }
        fillRounded(graphics, refreshX, refreshY, refreshW, refreshH, 4, refreshBg)
        outlineRounded(graphics, refreshX, refreshY, refreshW, refreshH, 4, if (refreshHover) resolveAccent(0xFF4DE1FF.toInt()) else dividerColor)
        drawText(graphics, refreshLabel, refreshX + 6, refreshY + (refreshH - font.lineHeight) / 2, 0xFFD9E2F2.toInt(), false)
        clickRegions += ClickRegion(refreshX, refreshY, refreshW, refreshH, onClick = {
            if (activeTab == MainTab.SOCIAL) {
                if (activeSocialTab == SocialSubTab.GUILD) {
                    SocialManager.requestGuildList(socialOnlineOnly)
                } else {
                    SocialManager.requestFriendsPage(1, force = true)
                }
            } else {
                MagicFindScanner.scanLiveState()
                MiningScanner.scanLiveState()
                if (activeTab == MainTab.UPGRADES && !SkydreamsConfig.data.ironmanMode) {
                    MagicFindPriceService.ensureLoadedAsync(force = true)
                }
            }
        })

        // Sidebar panel + divider
        val sbW = sidebarWidth
        graphics.fill(panelX + 1, bodyTop, panelX + sbW, bodyBottom, sidebarBg)
        graphics.fill(panelX + sbW, bodyTop, panelX + sbW + 1, bodyBottom, dividerColor)

        if (isBento) {
            sidebarMaxScroll = 0
            sidebarScroll = 0.0
            renderCompactIconRail(graphics, panelX + 1, bodyTop, sbW - 1, bodyBottom - bodyTop, vmx, vmy)
        } else {
            // Classic glowing full sidebar — smoothly scrollable when expanded so Upgrades & Settings NEVER clip!
            val sidebarItems = buildSidebarItems()
            val sbTotalH = sidebarItems.sumOf { (if (it.indentLevel == 0) 20 else 15) + 2 } + 10
            val sbVisH = (bodyBottom - bodyTop).coerceAtLeast(40)
            sidebarMaxScroll = (sbTotalH - sbVisH).coerceAtLeast(0)
            sidebarScroll = sidebarScroll.coerceIn(0.0, sidebarMaxScroll.toDouble())
            val sbScrollPx = sidebarScroll.roundToInt()

            graphics.enableScissor(panelX + 1, bodyTop, panelX + sbW, bodyBottom)
            var itemY = bodyTop + 6 - sbScrollPx
            for (item in sidebarItems) {
                val indentPx = item.indentLevel * 9
                val itemX = panelX + 6 + indentPx
                val itemW = sbW - 12 - indentPx - (if (sidebarMaxScroll > 0) 3 else 0)
                val itemH = if (item.indentLevel == 0) 20 else 15

                if (itemY + itemH >= bodyTop && itemY <= bodyBottom) {
                    val visTop = max(itemY, bodyTop)
                    val visBot = minOf(itemY + itemH, bodyBottom)
                    val hovered = vmx in itemX until (itemX + itemW) && vmy in visTop until visBot
                    val bgColor = when {
                        item.active -> argb(shiftBrightness(baseRgb, 34), 0.72)
                        hovered -> argb(shiftBrightness(baseRgb, 22), 0.50)
                        item.indentLevel == 0 -> argb(shiftBrightness(baseRgb, 10), 0.30)
                        else -> 0x00000000
                    }
                    if (bgColor != 0) {
                        fillRounded(graphics, itemX, itemY, itemW, itemH, 2, bgColor)
                        if (item.active) {
                            outlineRounded(graphics, itemX, itemY, itemW, itemH, 2, argb(item.themeColor and 0xFFFFFF, 0.45))
                        }
                    }

                    if (item.active) {
                        graphics.fill(itemX, itemY + 2, itemX + 2, itemY + itemH - 2, resolveAccent(item.themeColor))
                    }

                    val textY = itemY + (itemH - font.lineHeight) / 2
                    val textX = itemX + 6

                    if (item.expandable) {
                        val arrow = if (item.expanded) "v" else ">"
                        drawText(graphics, arrow, textX, textY, 0xFF8C98B0.toInt(), false)
                        val labelColor = if (item.active) brighten(item.themeColor) else item.themeColor
                        drawText(graphics, item.label, textX + 9, textY, labelColor, true)
                    } else if (item.indentLevel > 0) {
                        graphics.fill(textX + 1, itemY + itemH / 2 - 1, textX + 4, itemY + itemH / 2 + 2, item.themeColor)
                        val labelColor = if (item.active) brighten(item.themeColor) else item.themeColor
                        drawText(graphics, item.label, textX + 8, textY, labelColor, true)
                    } else {
                        val labelColor = if (item.active) 0xFFFFFFFF.toInt() else item.themeColor
                        when (item.icon) {
                            SidebarIcon.SPARKLE -> {
                                drawModernSparkle(graphics, textX - 1, itemY + (itemH - 11) / 2, labelColor)
                                drawText(graphics, item.label, textX + 12, textY, labelColor, true)
                            }
                            SidebarIcon.MAGIC_STAR -> {
                                drawModernMagicStar(graphics, textX - 1, itemY + (itemH - 11) / 2, labelColor)
                                drawText(graphics, item.label, textX + 12, textY, labelColor, true)
                            }
                            SidebarIcon.GEAR -> {
                                drawPixelGear(graphics, textX, itemY + (itemH - 7) / 2, labelColor)
                                drawText(graphics, item.label, textX + 11, textY, labelColor, true)
                            }
                            SidebarIcon.SOCIAL -> {
                                drawPixelSocial(graphics, textX, itemY + (itemH - 7) / 2, labelColor)
                                drawText(graphics, item.label, textX + 12, textY, labelColor, true)
                            }
                            SidebarIcon.UP_ARROW -> {
                                drawPixelUpArrow(graphics, textX, itemY + (itemH - 7) / 2, labelColor)
                                drawText(graphics, item.label, textX + 11, textY, labelColor, true)
                            }
                            SidebarIcon.NONE -> {
                                drawText(graphics, item.label, textX, textY, labelColor, true)
                            }
                        }
                    }

                    if (visBot > visTop) {
                        clickRegions += ClickRegion(itemX, visTop, itemW, visBot - visTop, onClick = item.onClick)
                    }
                }
                itemY += itemH + 2
            }
            graphics.disableScissor()

            // Subtle sidebar scroll indicator when Classic sidebar is expanded
            if (sidebarMaxScroll > 0) {
                val trackX = panelX + sbW - 4
                val thumbH = max(18, (sbVisH.toDouble() * sbVisH / sbTotalH).toInt()).coerceAtMost(sbVisH)
                val thumbY = bodyTop + ((sbVisH - thumbH) * (sidebarScroll / sidebarMaxScroll)).roundToInt()
                graphics.fill(trackX, bodyTop + 2, trackX + 2, bodyBottom - 2, 0x33FFFFFF)
                graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, 0xAA6A7EA0.toInt())
            }
        }

        // Right content area
        val contentLeft = panelX + sbW + 10
        val contentRight = panelX + panelWidth - 10
        val contentTop = bodyTop + 8
        val contentBottom = bodyBottom - 8

        when (activeTab) {
            MainTab.ABOUT -> renderAboutTab(graphics, contentLeft, contentTop, contentRight, contentBottom, vmx, vmy)
            MainTab.SOCIAL -> renderSocialTab(graphics, contentLeft, contentTop, contentRight, contentBottom, vmx, vmy)
            MainTab.TRACKING -> renderTrackingTab(graphics, contentLeft, contentTop, contentRight, contentBottom, vmx, vmy)
            MainTab.MAGIC_FIND -> renderMagicFindTab(graphics, contentLeft, contentTop, contentRight, contentBottom, vmx, vmy)
            MainTab.MINING -> renderMiningTab(graphics, contentLeft, contentTop, contentRight, contentBottom, vmx, vmy)
            MainTab.SLAYERS -> renderSlayersTab(graphics, contentLeft, contentTop, contentRight, contentBottom, vmx, vmy)
            MainTab.UPGRADES -> renderUpgradesTab(graphics, contentLeft, contentTop, contentRight, contentBottom, vmx, vmy)
            MainTab.SETTINGS -> renderSettingsTab(graphics, contentLeft, contentTop, contentRight, contentBottom, vmx, vmy)
        }

        // Render Emoji Picker OR live :shortcode Autocomplete popup ON TOP of chat feed (in virtual coords)!
        emojiPopupRegions.clear()
        emojiPopupBounds = intArrayOf(0, 0, 0, 0)
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && socialChatBox?.visible == true) {
            renderEmojiOverlay(graphics, vmx, vmy)
        }

        // Render floating Steam-style right-click context menu ON TOP of everything (in virtual coords)!
        contextMenuRegions.clear()
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && contextMenuTarget != null) {
            renderSocialContextMenu(graphics, vmx, vmy)
        }

        // Restore unscaled matrix BEFORE rendering native Minecraft EditBox widgets, toasts & tooltips!
        pose.popMatrix()

        // Render child widgets (search EditBox, Social chat box, New group box)
        super.extractRenderState(graphics, mouseX, mouseY, delta)

        // Render live DM notification popup on top if triggered (e.g. via Test Notification in Settings!)
        DmToastHud.renderInScreen(graphics)

        // Render hover tooltip cleanly on top of everything
        pendingTooltip?.let { lines ->
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY)
        }
    }

    private fun drawGradientTitle(graphics: GuiGraphicsExtractor, text: String, startX: Int, y: Int): Int {
        val stops = intArrayOf(0x5CE1FF, 0x6EC8FF, 0xA8B8FF, 0xDF9EFF, 0xFFB5E8)
        var x = startX
        val count = max(1, text.length - 1)
        for (i in text.indices) {
            val t = i.toDouble() / count.toDouble()
            val color = sampleGradient(stops, t) or (0xFF shl 24)
            val ch = text[i].toString()
            drawText(graphics, ch, x, y, color, true)
            x += textW(ch, bold = true)
        }
        return x
    }

    private fun sampleGradient(stops: IntArray, t: Double): Int {
        val scaled = (t.coerceIn(0.0, 1.0)) * (stops.size - 1)
        val idx = scaled.toInt().coerceIn(0, stops.size - 2)
        val local = scaled - idx
        val c1 = stops[idx]
        val c2 = stops[idx + 1]
        val r = (((c1 shr 16) and 0xFF) * (1.0 - local) + ((c2 shr 16) and 0xFF) * local).roundToInt()
        val g = (((c1 shr 8) and 0xFF) * (1.0 - local) + ((c2 shr 8) and 0xFF) * local).roundToInt()
        val b = ((c1 and 0xFF) * (1.0 - local) + (c2 and 0xFF) * local).roundToInt()
        return (r shl 16) or (g shl 8) or b
    }

    /**
     * Smooth SkyHanni-style completion bar gradient:
     * 0% = deep red/crimson -> 35% = warm amber -> 70% = yellow-green -> 100% = bright neon green!
     */
    private fun skyHanniBarColor(ratio: Double): Int {
        val stops = intArrayOf(0xB82E2E, 0xD48A1E, 0x99CC28, 0x2AE840)
        return sampleGradient(stops, ratio.coerceIn(0.0, 1.0)) or (0xFF shl 24)
    }

    private fun brighten(argb: Int): Int {
        val r = minOf(255, ((argb shr 16) and 0xFF) + 35)
        val g = minOf(255, ((argb shr 8) and 0xFF) + 35)
        val b = minOf(255, (argb and 0xFF) + 35)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun drawScaledText(
        graphics: GuiGraphicsExtractor,
        text: String,
        x: Int,
        y: Int,
        scale: Float,
        color: Int,
        shadow: Boolean = true,
    ) {
        val pose = graphics.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(scale, scale)
        graphics.text(font, text, 0, 0, color, shadow)
        pose.popMatrix()
    }

    /**
     * Modern (Bento) Compact 42px Left Icon Rail — preserves the EXACT 8 tabs & icons in original order:
     * Home/About (✦), Social (pixel dual-person), Tracking (⌕), Magic Find (✯), Mining (⛏), Slayers (⚔), Upgrades (▲), Settings (pixel gear pinned at bottom).
     */
    private fun renderCompactIconRail(
        graphics: GuiGraphicsExtractor,
        railX: Int,
        railTop: Int,
        railW: Int,
        railH: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        data class RailBtn(
            val tab: MainTab,
            val tooltip: String,
            val symbol: String,
            val color: Int,
            val icon: SidebarIcon = SidebarIcon.NONE,
            val badgeCount: Int = 0,
            val dotAlert: Boolean = false,
            val onClick: () -> Unit,
        )

        val hasUpdate = UpdateChecker.status == UpdateStatus.UPDATE_AVAILABLE
        val unreadSocial = SocialManager.totalUnreadAlerts()
        val accent = bentoAccent()

        val topButtons = listOf(
            RailBtn(MainTab.ABOUT, if (hasUpdate) "Home • Update Available!" else "Home & Updates", "", if (hasUpdate) 0xFFFF7A7A.toInt() else 0xFF5CE1FF.toInt(), icon = SidebarIcon.SPARKLE, dotAlert = hasUpdate) {
                activeTab = MainTab.ABOUT
                resetScroll()
            },
            RailBtn(MainTab.SOCIAL, if (unreadSocial > 0) "Social ($unreadSocial unread)" else "Social", "", 0xFF55FFAA.toInt(), icon = SidebarIcon.SOCIAL, badgeCount = unreadSocial) {
                activeTab = MainTab.SOCIAL
                contextMenuTarget = null
                resetScroll()
                if (activeSocialTab == SocialSubTab.GUILD) {
                    if (!SocialManager.guildLoaded) SocialManager.requestGuildList(false)
                } else {
                    SocialManager.autoRefreshFriendsIfStale()
                }
            },
            RailBtn(MainTab.TRACKING, "Tracking", TrackingCatalog.SYMBOL, TrackingSection.ALL.accentColor) {
                activeTab = MainTab.TRACKING
                resetScroll()
            },
            RailBtn(MainTab.MAGIC_FIND, "Magic Find", "", MagicFindSection.ALL.accentColor, icon = SidebarIcon.MAGIC_STAR) {
                activeTab = MainTab.MAGIC_FIND
                resetScroll()
            },
            RailBtn(MainTab.MINING, "Mining", "⛏", MiningSection.OVERVIEW.accentColor) {
                activeTab = MainTab.MINING
                resetScroll()
            },
            RailBtn(MainTab.SLAYERS, "Slayers", "⚔", 0xFFC57BFF.toInt()) {
                activeTab = MainTab.SLAYERS
                if (activeSlayerSection == SlayerSubSection.HUD_TOOLS) {
                    activeSlayerSection = SlayerSubSection.OVERVIEW
                }
                resetScroll()
            },
            RailBtn(MainTab.UPGRADES, "Upgrades", "", 0xFFFFD155.toInt(), icon = SidebarIcon.UP_ARROW) {
                if (activeTab == MainTab.TRACKING) upgradeStatMode = UpgradeStatMode.TRACKING
                else if (activeTab == MainTab.MAGIC_FIND) upgradeStatMode = UpgradeStatMode.MAGIC_FIND
                activeTab = MainTab.UPGRADES
                if (!SkydreamsConfig.data.ironmanMode) MagicFindPriceService.ensureLoadedAsync()
                resetScroll()
            },
        )

        val settingsBtn = RailBtn(MainTab.SETTINGS, "Settings", "", 0xFFC8D0E0.toInt(), icon = SidebarIcon.GEAR) {
            activeTab = MainTab.SETTINGS
            resetScroll()
        }

        val btnW = 26
        val btnH = 22
        val btnX = railX + (railW - btnW) / 2
        val gap = if (railH >= 230) 4 else 2

        fun drawRailBtn(btn: RailBtn, by: Int) {
            val active = activeTab == btn.tab
            val hovered = isInside(mouseX, mouseY, btnX, by, btnW, btnH)
            val bg = when {
                active -> bentoCardBg(hovered = true)
                hovered -> bentoCardBg(hovered = false)
                else -> 0x00000000
            }
            if (bg != 0) {
                fillRounded(graphics, btnX, by, btnW, btnH, 3, bg)
                if (active) {
                    outlineRounded(graphics, btnX, by, btnW, btnH, 3, argb(accent and 0xFFFFFF, 0.45))
                }
            }
            if (active) {
                graphics.fill(railX + 1, by + 4, railX + 3, by + btnH - 4, accent)
            }

            val iconCol = when {
                active -> brighten(btn.color)
                hovered -> 0xFFFFFFFF.toInt()
                else -> btn.color
            }

            when (btn.icon) {
                SidebarIcon.SPARKLE -> drawModernSparkle(graphics, btnX + (btnW - 11) / 2, by + (btnH - 11) / 2, iconCol)
                SidebarIcon.MAGIC_STAR -> drawModernMagicStar(graphics, btnX + (btnW - 11) / 2, by + (btnH - 11) / 2, iconCol)
                SidebarIcon.SOCIAL -> drawPixelSocial(graphics, btnX + (btnW - 8) / 2, by + (btnH - 7) / 2, iconCol)
                SidebarIcon.UP_ARROW -> drawPixelUpArrow(graphics, btnX + (btnW - 7) / 2, by + (btnH - 7) / 2, iconCol)
                SidebarIcon.GEAR -> drawModernGear(graphics, btnX + (btnW - 11) / 2, by + (btnH - 11) / 2, iconCol)
                SidebarIcon.NONE -> {
                    val sw = font.width(btn.symbol)
                    graphics.text(font, btn.symbol, btnX + (btnW - sw) / 2, by + (btnH - font.lineHeight) / 2, iconCol, active)
                }
            }

            if (btn.badgeCount > 0) {
                val tag = if (btn.badgeCount > 9) "9+" else "${btn.badgeCount}"
                val bw = (font.width(tag) + 4).coerceAtLeast(10)
                graphics.fill(btnX + btnW - bw + 2, by - 1, btnX + btnW + 2, by + 8, 0xFFE63946.toInt())
                graphics.text(font, tag, btnX + btnW - bw + 4, by, 0xFFFFFFFF.toInt(), false)
            } else if (btn.dotAlert) {
                graphics.fill(btnX + btnW - 5, by + 3, btnX + btnW - 1, by + 7, 0xFFFF5F5F.toInt())
            }

            if (hovered) {
                pendingTooltip = listOf(Component.literal(btn.tooltip).withStyle { it.withColor(btn.color and 0xFFFFFF) })
            }
            clickRegions += ClickRegion(btnX, by, btnW, btnH, onClick = btn.onClick)
        }

        var cy = railTop + 6
        for (btn in topButtons) {
            drawRailBtn(btn, cy)
            cy += btnH + gap
        }

        // Settings pinned cleanly at the bottom of the rail
        val settingsY = (railTop + railH - btnH - 6).coerceAtLeast(cy + 2)
        graphics.fill(railX + 8, settingsY - 4, railX + railW - 8, settingsY - 3, bentoBorderCol())
        drawRailBtn(settingsBtn, settingsY)
    }

    /**
     * Idea 1 — SkyDreams Command Center (50/50 Live Dashboard):
     * - Top: Twilight Starlight Hero Banner with gradient logo, version, [Beta | Full | Off] segmented pill & Update button
     * - Left 50%: Live Profile Progress (clickable bars for Active Slayer, Magic Find, Mining Helper & Tracking + RNG count)
     * - Right 50%: 2×2 Quick Launch Tiles (Slayers, Move HUDs, Social, Settings) + Live Active Buffs (Cookie/God Pot/Cake/Beacon)
     */
    private fun renderBentoHomeHub(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        val accent = bentoAccent(0xFF38BDF8.toInt())
        val maxW = right - left
        val status = UpdateChecker.status
        val currentVer = UpdateChecker.currentVersion
        val latestVer = UpdateChecker.latestVersion
        val borderCol = bentoBorderCol()

        // ─── 1. SkyDreams Signature Twilight Starlight Hero Banner (Seamless Smooth Gradient!) ───
        val bannerH = 46
        val bannerBg = bentoCardBg()
        val bannerBorder = if (status == UpdateStatus.UPDATE_AVAILABLE) 0xFF4CE88A.toInt() else argb(accent and 0xFFFFFF, 0.45)
        drawBentoCard(graphics, left, top, maxW, bannerH, hovered = false, borderColor = bannerBorder, bgColor = bannerBg)
        // Smooth continuous horizontal twilight wash hugging the exact r=5 rounded banner corners (ZERO left seam!)
        val cornerR = 5.0
        val gradStartX = left + 1
        val gradEndX = right - 1
        val gradSpan = (gradEndX - gradStartX).coerceAtLeast(1)
        var gx = gradStartX
        while (gx < gradEndX) {
            val nearCorner = (gx < left + 6) || (gx >= right - 6)
            val sliceW = if (nearCorner) 1 else minOf(3, (right - 6 - gx).coerceAtLeast(1))
            val t = (gx - gradStartX).toDouble() / gradSpan.toDouble()
            val alpha = ((1.0 - t) * (1.0 - t) * 0.17).coerceIn(0.0, 0.18)
            if (alpha > 0.008) {
                val tintRgb = if (t < 0.5) {
                    sampleGradient(intArrayOf(accent and 0xFFFFFF, 0xA855F7), t * 2.0)
                } else {
                    0xA855F7
                }
                val dx = when {
                    gx < left + 5 -> (left + cornerR) - (gx + 0.5)
                    gx >= right - 5 -> (gx + 0.5) - (right - cornerR)
                    else -> 0.0
                }
                val yInset = if (dx > 0.0) {
                    (cornerR - kotlin.math.sqrt((cornerR * cornerR - dx * dx).coerceAtLeast(0.0))).roundToInt().coerceAtLeast(1)
                } else {
                    1
                }
                graphics.fill(gx, top + yInset, gx + sliceW, top + bannerH - yInset, argb(tintRgb, alpha))
            }
            gx += sliceW
        }
        outlineRounded(graphics, left, top, maxW, bannerH, 5, bannerBorder)

        // Logo box with crisp centered 13×13 anti-aliased SkyDreams sparkle
        val logoS = 28
        val logoX = left + 10
        val logoY = top + (bannerH - logoS) / 2
        fillRounded(graphics, logoX, logoY, logoS, logoS, 5, argb(accent and 0xFFFFFF, 0.16))
        outlineRounded(graphics, logoX, logoY, logoS, logoS, 5, argb(accent and 0xFFFFFF, 0.50))
        drawModernSparkleLarge(graphics, logoX + (logoS - 13) / 2, logoY + (logoS - 13) / 2, brighten(accent))

        // Right side: Update action button ("✓ Up to date" / "Download 0.8.1" / "Checking...")
        val actionLabel = when (status) {
            UpdateStatus.UPDATE_AVAILABLE -> "Download $latestVer"
            UpdateStatus.UP_TO_DATE -> "✓ Up to date"
            UpdateStatus.CHECKING -> "Checking..."
            UpdateStatus.DISABLED -> "Updates Off"
            UpdateStatus.ERROR -> "Retry Check"
        }
        val actionW = textW(actionLabel, true) + 16
        val actionH = 20
        val actionX = right - actionW - 10
        val actionY = top + (bannerH - actionH) / 2
        val actionHover = isInside(mouseX, mouseY, actionX, actionY, actionW, actionH)
        val actionBg = when {
            status == UpdateStatus.UPDATE_AVAILABLE && actionHover -> 0xFF1F6B3F.toInt()
            status == UpdateStatus.UPDATE_AVAILABLE -> 0xFF16522F.toInt()
            status == UpdateStatus.UP_TO_DATE && actionHover -> 0xFF193C2F.toInt()
            status == UpdateStatus.UP_TO_DATE -> 0xFF132D24.toInt()
            else -> bentoSubCardBg(actionHover)
        }
        val actionBorder = when (status) {
            UpdateStatus.UPDATE_AVAILABLE -> 0xFF4ADE80.toInt()
            UpdateStatus.UP_TO_DATE -> 0xFF2E6B52.toInt()
            UpdateStatus.ERROR -> 0xFFFFB84D.toInt()
            else -> if (actionHover) accent else borderCol
        }
        val actionTxtCol = when (status) {
            UpdateStatus.UPDATE_AVAILABLE -> 0xFFDCFCE7.toInt()
            UpdateStatus.UP_TO_DATE -> 0xFF86EFAC.toInt()
            UpdateStatus.ERROR -> 0xFFFFCE7A.toInt()
            else -> 0xFFE6EEFA.toInt()
        }
        fillRounded(graphics, actionX, actionY, actionW, actionH, 4, actionBg)
        outlineRounded(graphics, actionX, actionY, actionW, actionH, 4, actionBorder)
        drawText(graphics, actionLabel, actionX + (actionW - textW(actionLabel, true)) / 2, actionY + (actionH - font.lineHeight) / 2, actionTxtCol, true)
        clickRegions += ClickRegion(actionX, actionY, actionW, actionH) {
            if (status == UpdateStatus.UPDATE_AVAILABLE) {
                UpdateChecker.openUrl(UpdateChecker.latestReleaseUrl)
            } else {
                UpdateChecker.checkAsync(force = true)
            }
        }

        // Real 3-Way Segmented Pill: [ Beta | Full | Off ] (ZERO fake "v" arrow!)
        val segOptions = listOf(
            Triple(UpdateStream.BETA, "Beta", 0xFFD8B4FE.toInt()),
            Triple(UpdateStream.FULL, "Full", 0xFF86EFAC.toInt()),
            Triple(UpdateStream.NONE, "Off", 0xFFCBD5E1.toInt()),
        )
        val segPad = 2
        val segGap = 2
        val segWidths = segOptions.map { textW(it.second, true) + 12 }
        val segTotalW = segWidths.sum() + segPad * 2 + segGap * (segOptions.size - 1)
        val segX = actionX - segTotalW - 8
        val segY = actionY
        val segH = actionH
        fillRounded(graphics, segX, segY, segTotalW, segH, 5, bentoSubCardBg())
        outlineRounded(graphics, segX, segY, segTotalW, segH, 5, borderCol)

        var optX = segX + segPad
        for (idx in segOptions.indices) {
            val (streamVal, lbl, activeCol) = segOptions[idx]
            val ow = segWidths[idx]
            val selected = cfg.updateStream == streamVal
            val hov = isInside(mouseX, mouseY, optX, segY + segPad, ow, segH - segPad * 2)
            if (selected) {
                fillRounded(graphics, optX, segY + segPad, ow, segH - segPad * 2, 3, bentoCardBg(true))
                outlineRounded(graphics, optX, segY + segPad, ow, segH - segPad * 2, 3, argb(activeCol and 0xFFFFFF, 0.45))
            } else if (hov) {
                fillRounded(graphics, optX, segY + segPad, ow, segH - segPad * 2, 3, bentoCardBg(false))
            }
            drawText(graphics, lbl, optX + (ow - textW(lbl, selected)) / 2, segY + (segH - font.lineHeight) / 2, if (selected) activeCol else 0xFF9CA3AF.toInt(), selected)
            if (hov) {
                pendingTooltip = listOf(
                    Component.literal("Update Channel: ${streamVal.label}").withStyle(ChatFormatting.AQUA),
                    Component.literal(streamVal.description).withStyle(ChatFormatting.GRAY),
                )
            }
            clickRegions += ClickRegion(optX, segY + segPad, ow, segH - segPad * 2) {
                if (cfg.updateStream != streamVal) {
                    cfg.updateStream = streamVal
                    SkydreamsConfig.save()
                    UpdateChecker.checkAsync(force = true)
                }
            }
            optX += ow + segGap
        }

        // Left banner title + version subtitle
        val titleX = logoX + logoS + 10
        val titleMaxW = (segX - titleX - 10).coerceAtLeast(80)
        val bannerMidY = top + bannerH / 2
        drawGradientTitle(graphics, "SkyDreams", titleX, bannerMidY - 11)
        if (status == UpdateStatus.UPDATE_AVAILABLE && latestVer.isNotBlank()) {
            drawText(graphics, "Version ", titleX, bannerMidY + 2, 0xFFCBD5E1.toInt(), false)
            val vx = titleX + textW("Version ")
            drawText(graphics, currentVer, vx, bannerMidY + 2, 0xFFFF6B6B.toInt(), true)
            val ax = vx + textW(currentVer, true)
            drawText(graphics, " ➜ ", ax, bannerMidY + 2, 0xFF9CA3AF.toInt(), false)
            drawText(graphics, latestVer, ax + textW(" ➜ "), bannerMidY + 2, 0xFF55FF7F.toInt(), true)
        } else {
            drawText(graphics, trimToWidth("Version $currentVer  •  MC 26.2  •  All 6 Slayers Ready", titleMaxW), titleX, bannerMidY + 2, 0xFFCBD5E1.toInt(), false)
        }

        // ─── 2. 50 / 50 Symmetric Live Dashboard ─────────────────────────────────
        val footerH = 15
        val gridTop = top + bannerH + 11
        val gridBottom = (bottom - footerH - 7).coerceAtLeast(gridTop + 160)
        val gridH = gridBottom - gridTop
        val colGap = 11
        val halfW = (maxW - colGap) / 2
        val rightColX = left + halfW + colGap
        val rightColW = right - rightColX

        // ─── LEFT 50%: LIVE PROFILE PROGRESS CARD ────────────────────────────────
        drawBentoCard(graphics, left, gridTop, halfW, gridH, hovered = false, borderColor = borderCol)
        drawText(graphics, "Live Profile Progress", left + 12, gridTop + 10, 0xFFF8FAFC.toInt(), true)
        val hintClick = "Click any row →"
        drawText(graphics, hintClick, left + halfW - textW(hintClick) - 12, gridTop + 10, 0xFF9CA3AF.toInt(), false)

        // Compute real live stats for all 4 telemetry progress rows
        val activeSlayer = SlayerTracker.displaySlayerType()
        val slEntry = SlayerProfile.entryFor(activeSlayer)
        val slUnscanned = slEntry.xpToNextLevel < 0L && slEntry.level == 0
        val slLvl = slEntry.level.coerceIn(0, activeSlayer.maxLevel)
        val slTier = slEntry.selectedTier.coerceIn(1, activeSlayer.maxTier)
        val slAatrox = cfg.slayerAatroxBonus && activeSlayer != SlayerType.VAMPIRE
        val slKills = SlayerProfile.killsNeededForNextLevel(activeSlayer, slTier, slAatrox)
        val slRatio = if (slUnscanned) 0.0 else SlayerProfile.levelProgressRatio(activeSlayer)
        val slValStr = when {
            slUnscanned -> "Not Synced"
            slLvl >= activeSlayer.maxLevel -> "LVL ${activeSlayer.maxLevel} MAX"
            slKills > 0 -> "LVL $slLvl → ${slLvl + 1} (${String.format(Locale.US, "%,d× T%d", slKills, slTier)})"
            else -> "LVL $slLvl → ${slLvl + 1}"
        }

        val mfEntries = MagicFindCatalog.entriesFor(MagicFindSection.ALL, includeGlobal = true)
        val mfDone = mfEntries.count { it.status == CheckStatus.OBTAINED }
        val mfTotal = mfEntries.size.coerceAtLeast(1)
        val mfRatio = mfDone.toDouble() / mfTotal.toDouble()
        val mfLive = MagicFindProfile.live.liveMagicFind
        val mfValStr = if (mfLive != null) {
            "${MagicFindCatalog.formatMf(mfLive)} ✯  ($mfDone/$mfTotal)"
        } else {
            "$mfDone / $mfTotal Maxed (${(mfRatio * 100.0).roundToInt()}%)"
        }

        val miningSteps = MiningHelperCatalog.evaluateAll(MiningProfile.data)
        val miningDone = miningSteps.count { it.done }
        val miningTotal = miningSteps.size.coerceAtLeast(1)
        val miningRatio = miningDone.toDouble() / miningTotal.toDouble()
        val miningValStr = "$miningDone / $miningTotal Steps (${(miningRatio * 100.0).roundToInt()}%)"

        val trEntries = TrackingCatalog.entriesFor(TrackingSection.ALL, includeGlobal = true)
        val trDone = trEntries.count { it.status == CheckStatus.OBTAINED }
        val trTotal = trEntries.size.coerceAtLeast(1)
        val trRatio = trDone.toDouble() / trTotal.toDouble()
        val trValStr = "$trDone / $trTotal Maxed (${(trRatio * 100.0).roundToInt()}%)"

        data class ProgressRow(
            val title: String,
            val valueText: String,
            val ratio: Double,
            val color: Int,
            val customMagicStar: Boolean = false,
            val onClick: () -> Unit,
        )
        val progressRows = listOf(
            ProgressRow("⚔ ${activeSlayer.displayName}", slValStr, slRatio, activeSlayer.accentColor) {
                selectedBentoSlayer = activeSlayer
                activeTab = MainTab.SLAYERS
                activeSlayerSection = SlayerSubSection.OVERVIEW
                resetScroll()
            },
            ProgressRow("Magic Find", mfValStr, mfRatio, 0xFF38BDF8.toInt(), customMagicStar = true) {
                activeTab = MainTab.MAGIC_FIND
                resetScroll()
            },
            ProgressRow("⛏ Mining Helper", miningValStr, miningRatio, 0xFF2DD4BF.toInt()) {
                activeTab = MainTab.MINING
                activeMiningSection = MiningSection.HELPER
                resetScroll()
            },
            ProgressRow("${TrackingCatalog.SYMBOL} Tracking", trValStr, trRatio, 0xFFA855F7.toInt()) {
                activeTab = MainTab.TRACKING
                resetScroll()
            },
        )

        val leftFooterY = gridBottom - 24
        val rowsTop = gridTop + 28
        val rowsAvailH = (leftFooterY - rowsTop - 6).coerceAtLeast(96)
        val rowPitch = rowsAvailH / progressRows.size
        val rowBarW = halfW - 24

        var ry = rowsTop
        for (row in progressRows) {
            val rowH = (rowPitch - 4).coerceAtLeast(22)
            val hov = isInside(mouseX, mouseY, left + 8, ry - 2, halfW - 16, rowH)
            if (hov) {
                fillRounded(graphics, left + 8, ry - 2, halfW - 16, rowH, 4, bentoSubCardBg(true))
            }
            val valW = textW(row.valueText, true)
            val iconOffset = if (row.customMagicStar) 12 else 0
            val maxTitleW = (rowBarW - valW - 10 - iconOffset).coerceAtLeast(60)
            if (row.customMagicStar) {
                drawModernMagicStarSmall(graphics, left + 12, ry + 1, row.color)
            }
            drawText(graphics, trimToWidth(row.title, maxTitleW), left + 12 + iconOffset, ry + 1, 0xFFF3F4F6.toInt(), false)
            drawText(graphics, row.valueText, left + halfW - valW - 12, ry + 1, row.color, true)

            val barY = ry + 14
            fillRounded(graphics, left + 12, barY, rowBarW, 6, 3, bentoSubCardBg())
            outlineRounded(graphics, left + 12, barY, rowBarW, 6, 3, argb(shiftBrightness(cfg.backgroundColorRgb, 18), 0.70))
            val fillW = (rowBarW * row.ratio.coerceIn(0.0, 1.0)).roundToInt()
            if (fillW >= 3) {
                fillRounded(graphics, left + 12, barY, fillW, 6, 3, row.color)
            } else if (fillW > 0) {
                graphics.fill(left + 12, barY + 1, left + 12 + fillW, barY + 5, row.color)
            }

            clickRegions += ClickRegion(left + 8, ry - 2, halfW - 16, rowH, onClick = row.onClick)
            ry += rowPitch
        }

        // Bottom strip inside Left Progress Card: RNG Drops Logged + Open Upgrades ↑
        graphics.fill(left + 12, leftFooterY - 4, left + halfW - 12, leftFooterY - 3, borderCol)
        val rngTotal = SlayerProfile.rngDropsFor(null).sumOf { it.count }
        drawText(graphics, "RNG Drops Logged: ", left + 12, leftFooterY + 3, 0xFF9CA3AF.toInt(), false)
        drawText(graphics, "$rngTotal", left + 12 + textW("RNG Drops Logged: "), leftFooterY + 3, 0xFFFACC15.toInt(), true)

        val upgLbl = "Open Upgrades"
        val upgTextW = textW(upgLbl, true)
        val upgTotalW = upgTextW + 11
        val upgX = left + halfW - upgTotalW - 12
        val upgHov = isInside(mouseX, mouseY, upgX - 2, leftFooterY, upgTotalW + 4, 15)
        val upgCol = if (upgHov) 0xFFFFFFFF.toInt() else accent
        drawText(graphics, upgLbl, upgX, leftFooterY + 3, upgCol, true)
        drawPixelUpArrow(graphics, upgX + upgTextW + 4, leftFooterY + 4, upgCol)
        clickRegions += ClickRegion(upgX - 2, leftFooterY, upgTotalW + 4, 15) {
            activeTab = MainTab.UPGRADES
            if (!cfg.ironmanMode) MagicFindPriceService.ensureLoadedAsync()
            resetScroll()
        }

        // ─── RIGHT 50% TOP: 2×2 QUICK LAUNCH TILES ───────────────────────────────
        val buffsH = 64
        val quickGap = 9
        val quickAreaH = (gridH - buffsH - 10).coerceAtLeast(100)
        val qTileW = (rightColW - quickGap) / 2
        val qTileH = (quickAreaH - quickGap) / 2

        val onlineFriends = SocialManager.onlineFriendCount()
        val socialSub = if (SocialManager.friendsLoaded) "$onlineFriends Friends Online" else "Friends, Guild & DMs"

        data class QuickCard(
            val title: String,
            val subtitle: String,
            val color: Int,
            val icon: SidebarIcon = SidebarIcon.NONE,
            val itemIcon: ItemStack? = null,
            val onClick: () -> Unit,
        )

        val quickCards = listOf(
            QuickCard("Slayers", "6 Bosses • 3D Boxes", 0xFFC57BFF.toInt(), itemIcon = slayerItemStack(selectedBentoSlayer)) {
                activeTab = MainTab.SLAYERS
                activeSlayerSection = SlayerSubSection.OVERVIEW
                resetScroll()
            },
            QuickCard("Move HUDs", "/sd gui • Drag & Zoom", 0xFF38BDF8.toInt(), itemIcon = ItemStack(Items.ITEM_FRAME)) {
                minecraft.gui.setScreen(OverlayPositionScreen(this, OverlayPositionScreen.Target.SLAYER_BOSS))
            },
            QuickCard("Social", socialSub, 0xFF4ADE80.toInt(), icon = SidebarIcon.SOCIAL) {
                activeTab = MainTab.SOCIAL
                contextMenuTarget = null
                resetScroll()
                SocialManager.autoRefreshFriendsIfStale()
            },
            QuickCard("Settings", "Themes, Blur & Alerts", 0xFFE2E8F0.toInt(), icon = SidebarIcon.GEAR) {
                activeTab = MainTab.SETTINGS
                settingsSubTab = SettingsSubTab.GUI
                resetScroll()
            },
        )

        for (i in quickCards.indices) {
            val card = quickCards[i]
            val col = i % 2
            val row = i / 2
            val qx = rightColX + col * (qTileW + quickGap)
            val qy = gridTop + row * (qTileH + quickGap)
            val hov = isInside(mouseX, mouseY, qx, qy, qTileW, qTileH)
            drawBentoCard(graphics, qx, qy, qTileW, qTileH, hovered = hov, borderColor = if (hov) argb(card.color and 0xFFFFFF, 0.72) else borderCol)

            val boxS = 28
            if (qTileW >= 136) {
                // Crisp horizontally-centered layout: icon box on left, title & subtitle tightly aligned beside it (zero dead vertical gap!)
                val bx = qx + 11
                val by = qy + (qTileH - boxS) / 2
                fillRounded(graphics, bx, by, boxS, boxS, 5, bentoSubCardBg())
                outlineRounded(graphics, bx, by, boxS, boxS, 5, if (hov) argb(card.color and 0xFFFFFF, 0.60) else borderCol)
                when {
                    card.itemIcon != null -> graphics.fakeItem(card.itemIcon, bx + (boxS - 16) / 2, by + (boxS - 16) / 2)
                    card.icon == SidebarIcon.SOCIAL -> drawPixelSocial(graphics, bx + (boxS - 8) / 2, by + (boxS - 7) / 2, card.color)
                    card.icon == SidebarIcon.GEAR -> drawModernGear(graphics, bx + (boxS - 11) / 2, by + (boxS - 11) / 2, card.color)
                    else -> Unit
                }

                val textX = bx + boxS + 10
                val textWMax = (qx + qTileW - textX - 10).coerceAtLeast(48)
                val midY = qy + qTileH / 2
                drawText(graphics, trimToWidth(card.title, textWMax), textX, midY - 10, 0xFFF8FAFC.toInt(), true)
                drawText(graphics, trimToWidth(card.subtitle, textWMax), textX, midY + 2, 0xFF9CA3AF.toInt(), false)
            } else {
                // Compact vertically-centered stack for narrow windows
                val groupH = 50
                val startY = qy + (qTileH - groupH) / 2
                val bx = qx + 10
                val by = startY
                fillRounded(graphics, bx, by, 24, 24, 4, bentoSubCardBg())
                outlineRounded(graphics, bx, by, 24, 24, 4, borderCol)
                when {
                    card.itemIcon != null -> graphics.fakeItem(card.itemIcon, bx + 4, by + 4)
                    card.icon == SidebarIcon.SOCIAL -> drawPixelSocial(graphics, bx + 8, by + 8, card.color)
                    card.icon == SidebarIcon.GEAR -> drawModernGear(graphics, bx + 6, by + 6, card.color)
                    else -> Unit
                }
                val textWMax = (qTileW - 20).coerceAtLeast(50)
                drawText(graphics, trimToWidth(card.title, textWMax), qx + 10, startY + 28, 0xFFF8FAFC.toInt(), true)
                drawText(graphics, trimToWidth(card.subtitle, textWMax), qx + 10, startY + 40, 0xFF9CA3AF.toInt(), false)
            }

            clickRegions += ClickRegion(qx, qy, qTileW, qTileH, onClick = card.onClick)
        }

        // ─── RIGHT 50% BOTTOM: LIVE ACTIVE BUFFS CARD (Cookie / God Pot / Cake / Beacon / Minions) ───
        val buffsY = gridBottom - buffsH
        val buffsHov = isInside(mouseX, mouseY, rightColX, buffsY, rightColW, buffsH)
        drawBentoCard(graphics, rightColX, buffsY, rightColW, buffsH, hovered = buffsHov, borderColor = if (buffsHov) accent else borderCol)

        val now = System.currentTimeMillis()
        val mfData = MagicFindProfile.data
        fun buffStatus(expiresAtMs: Long, activeFlag: Boolean?): Pair<String, Int> {
            val rem = expiresAtMs - now
            return when {
                rem > 0L -> MagicFindCatalog.formatDurationShort(rem) to (if (rem < 3_600_000L) 0xFFFACC15.toInt() else 0xFF4ADE80.toInt())
                activeFlag == true -> "Active" to 0xFF4ADE80.toInt()
                activeFlag == false -> "Off" to 0xFFFF7A7A.toInt()
                else -> "—" to 0xFF6B7280.toInt()
            }
        }
        val cookieStat = buffStatus(mfData.cookieExpiresAtMs, mfData.boosterCookieActive)
        val godPotStat = buffStatus(mfData.godPotExpiresAtMs, mfData.godPotionActive)
        val cakeRem = mfData.centuryCakeExpiresAtMs - now
        val cakeStat = when {
            cakeRem > 0L -> MagicFindCatalog.formatDurationShort(cakeRem) to (if (cakeRem < 3_600_000L) 0xFFFACC15.toInt() else 0xFF4ADE80.toInt())
            mfData.centuryCakeExpiresAtMs > 0L -> "Expired" to 0xFFFF7A7A.toInt()
            else -> "—" to 0xFF6B7280.toInt()
        }
        val beaconRem = mfData.beaconPowerExpiresAtMs - now
        val beaconStat = when {
            beaconRem > 0L -> MagicFindCatalog.formatDurationShort(beaconRem) to 0xFF38BDF8.toInt()
            mfData.beaconMfFromStats > 0.0 || mfData.trackingBeaconFromStats > 0.0 -> "Active" to 0xFF38BDF8.toInt()
            mfData.beaconScanned -> "Off" to 0xFFFF7A7A.toInt()
            else -> "—" to 0xFF6B7280.toInt()
        }
        val minionStat = when {
            !cfg.buffAlertMinions -> "Off" to 0xFF6B7280.toInt()
            MinionTracker.isOverdue(now) -> "Due!" to 0xFFFF7A7A.toInt()
            MinionTracker.lastCollectedAtMs() > 0L -> {
                val rem = MinionTracker.remainingMs(now)
                MinionTracker.formatDurationCompact(rem) to (if (rem < 6 * 3_600_000L) 0xFFFACC15.toInt() else 0xFF4ADE80.toInt())
            }
            else -> "—" to 0xFF6B7280.toInt()
        }

        val buffItems = listOf(
            "Cookie" to cookieStat,
            "God Pot" to godPotStat,
            "Cake" to cakeStat,
            "Beacon" to beaconStat,
            "Minions" to minionStat,
        )
        val coreActiveCount = buffItems.take(4).count { it.second.second == 0xFF4ADE80.toInt() || it.second.second == 0xFF38BDF8.toInt() || it.second.second == 0xFFFACC15.toInt() }
        drawText(graphics, "Active Buffs & Timers", rightColX + 11, buffsY + 8, 0xFFF3F4F6.toInt(), true)
        val cntLbl = if (cfg.buffAlertMinions && MinionTracker.isOverdue(now)) {
            "⚠ Minions Due!"
        } else {
            "$coreActiveCount / 4 Active"
        }
        val cntCol = when {
            cfg.buffAlertMinions && MinionTracker.isOverdue(now) -> 0xFFFF7A7A.toInt()
            coreActiveCount >= 3 -> 0xFF4ADE80.toInt()
            coreActiveCount > 0 -> 0xFFFACC15.toInt()
            else -> 0xFF9CA3AF.toInt()
        }
        drawText(graphics, cntLbl, rightColX + rightColW - textW(cntLbl) - 11, buffsY + 8, cntCol, false)

        val bGap = 4
        val bTileW = (rightColW - 22 - bGap * (buffItems.size - 1)) / buffItems.size
        val bTileY = buffsY + 23
        val bTileH = buffsH - 31
        for (i in buffItems.indices) {
            val (bName, bStat) = buffItems[i]
            val bx = rightColX + 11 + i * (bTileW + bGap)
            val isMinionOverdueTile = i == 4 && cfg.buffAlertMinions && MinionTracker.isOverdue(now)
            fillRounded(graphics, bx, bTileY, bTileW, bTileH, 4, bentoSubCardBg())
            outlineRounded(graphics, bx, bTileY, bTileW, bTileH, 4, if (isMinionOverdueTile) 0xCCFF6B6B.toInt() else borderCol)
            val bMidY = bTileY + bTileH / 2
            val nTrim = trimToWidth(bName, bTileW - 4)
            val vTrim = trimToWidth(bStat.first, bTileW - 4)
            drawText(graphics, nTrim, bx + (bTileW - textW(nTrim)) / 2, bMidY - 10, 0xFFE5E7EB.toInt(), false)
            drawText(graphics, vTrim, bx + (bTileW - textW(vTrim, true)) / 2, bMidY + 1, bStat.second, true)
        }
        clickRegions += ClickRegion(rightColX, buffsY, rightColW, buffsH) {
            activeTab = MainTab.SETTINGS
            settingsSubTab = SettingsSubTab.BUFFS
            resetScroll()
        }

        // ─── 3. Slim Footer Links Bar ────────────────────────────────────────────
        val fy = bottom - 10
        var fx = left
        val footerLinks = listOf(
            Triple("GitHub", 0xFF9CA3AF.toInt()) { UpdateChecker.openUrl(UpdateChecker.REPO_URL) },
            Triple("Releases", 0xFF9CA3AF.toInt()) { UpdateChecker.openUrl(UpdateChecker.RELEASES_URL) },
            Triple("Check Updates", 0xFF69E6A8.toInt()) { UpdateChecker.checkAsync(force = true) },
            Triple("Setup Guide", 0xFFFFD866.toInt()) {
                showTutorialOverlay = true
                searchBox?.visible = false
            },
        )
        for (idx in footerLinks.indices) {
            val (lbl, col, act) = footerLinks[idx]
            val lw = textW(lbl)
            val hov = isInside(mouseX, mouseY, fx, fy - 1, lw, 11)
            drawText(graphics, lbl, fx, fy, if (hov) 0xFFFFFFFF.toInt() else col, false)
            clickRegions += ClickRegion(fx, fy - 1, lw, 11, onClick = act)
            fx += lw
            if (idx < footerLinks.lastIndex) {
                drawText(graphics, "  ·  ", fx, fy, 0xFF4B5563.toInt(), false)
                fx += textW("  ·  ")
            }
        }
    }

    private fun renderAboutTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        if (isBentoUi) {
            renderBentoHomeHub(graphics, left, top, right, bottom, mouseX, mouseY)
            return
        }
        val cfg = SkydreamsConfig.data
        val isModern = true
        val maxW = right - left
        val cardBg = 0x55141A26
        val cardBorder = 0x663A4864

        // Subtitle
        graphics.text(font, "Information about SkyDreams and updates.", left, top, 0xFFC5D0E6.toInt(), isModern)

        // ─── 1. Version & Update Status Banner ───────────────────────────────────
        var y = top + 14
        val heroH = 54
        graphics.fill(left, y, right, y + heroH, cardBg)
        graphics.outline(left, y, maxW, heroH, if (UpdateChecker.status == UpdateStatus.UPDATE_AVAILABLE) 0xFF55FF7F.toInt() else cardBorder)

        val currentVer = UpdateChecker.currentVersion
        val latestVer = UpdateChecker.latestVersion
        val status = UpdateChecker.status

        // Right-side action button ("Up to date" / "Download Update" / "Check Updates")
        val actionLabel = when (status) {
            UpdateStatus.UPDATE_AVAILABLE -> "Download Update"
            UpdateStatus.UP_TO_DATE -> "Up to date"
            UpdateStatus.CHECKING -> "Checking..."
            UpdateStatus.DISABLED -> "Disabled"
            UpdateStatus.ERROR -> "Retry Check"
        }
        val actionW = font.width(actionLabel) + 18
        val actionH = 20
        val actionX = right - actionW - 10
        val actionY = y + 11
        val actionHover = isInside(mouseX, mouseY, actionX, actionY, actionW, actionH)
        val actionBorder = when (status) {
            UpdateStatus.UPDATE_AVAILABLE -> 0xFF55FF7F.toInt()
            UpdateStatus.ERROR -> 0xFFFFB84D.toInt()
            else -> if (actionHover) resolveAccent(0xFF5CE1FF.toInt()) else 0xFF8C96AA.toInt()
        }
        val actionBg = when {
            status == UpdateStatus.UPDATE_AVAILABLE && actionHover -> 0xFF25613B.toInt()
            status == UpdateStatus.UPDATE_AVAILABLE -> 0xFF1B452B.toInt()
            actionHover -> 0x88283652.toInt()
            else -> if (isModern) 0x5510141F else 0xFF111622.toInt()
        }
        graphics.fill(actionX, actionY, actionX + actionW, actionY + actionH, actionBg)
        graphics.outline(actionX, actionY, actionW, actionH, actionBorder)
        graphics.text(
            font,
            actionLabel,
            actionX + (actionW - font.width(actionLabel)) / 2,
            actionY + (actionH - font.lineHeight) / 2,
            if (status == UpdateStatus.UPDATE_AVAILABLE) 0xFF8CFFA8.toInt() else 0xFFFFFFFF.toInt(),
            true,
        )
        clickRegions += ClickRegion(actionX, actionY, actionW, actionH) {
            if (status == UpdateStatus.UPDATE_AVAILABLE) {
                UpdateChecker.openUrl(UpdateChecker.latestReleaseUrl)
            } else {
                UpdateChecker.checkAsync(force = true)
            }
        }

        // Left-side big scaled version display
        val verAreaW = (actionX - left - 18).coerceAtLeast(100)
        if (status == UpdateStatus.UPDATE_AVAILABLE && latestVer.isNotBlank()) {
            // Outdated: red old version ➜ bright green new version!
            val arrow = " ➜ "
            val fullW = font.width(currentVer) + font.width(arrow) + font.width(latestVer)
            val scale = if (fullW * 1.45f <= verAreaW) 1.45f else if (fullW * 1.15f <= verAreaW) 1.15f else 1.0f
            val vx = left + 12
            val vy = y + 13
            drawScaledText(graphics, currentVer, vx, vy, scale, 0xFFFF5F5F.toInt(), true)
            val arrowX = vx + (font.width(currentVer) * scale).roundToInt()
            drawScaledText(graphics, arrow, arrowX, vy, scale, 0xFFAAB4C8.toInt(), true)
            val newX = arrowX + (font.width(arrow) * scale).roundToInt()
            drawScaledText(graphics, latestVer, newX, vy, scale, 0xFF55FF7F.toInt(), true)
        } else {
            val scale = if (font.width(currentVer) * 1.65f <= verAreaW) 1.65f else 1.3f
            val verColor = when (status) {
                UpdateStatus.UP_TO_DATE -> 0xFF55FF7F.toInt()
                UpdateStatus.CHECKING -> 0xFF5CE1FF.toInt()
                UpdateStatus.ERROR -> 0xFFFFB84D.toInt()
                UpdateStatus.DISABLED -> 0xFFAAB4C8.toInt()
                UpdateStatus.UPDATE_AVAILABLE -> 0xFFFF5F5F.toInt()
            }
            drawScaledText(graphics, currentVer, left + 12, y + 11, scale, verColor, true)
        }

        // Status detail line under version
        val detailColor = if (status == UpdateStatus.UPDATE_AVAILABLE) 0xFF8CFFA8.toInt() else 0xFF98A6BE.toInt()
        graphics.text(font, trimToWidth(UpdateChecker.statusDetail, maxW - 24), left + 12, y + 38, detailColor, false)

        // ─── 2. Update Stream Card (Full / Beta / None) ──────────────────────────
        y += heroH + 8
        val streamH = 44
        graphics.fill(left, y, right, y + streamH, cardBg)
        graphics.outline(left, y, maxW, streamH, cardBorder)

        val stream = cfg.updateStream
        graphics.text(font, "Update Stream", left + 10, y + 7, 0xFFFFFFFF.toInt(), isModern)

        val dropW = 92
        val dropH = 16
        val dropX = left + 10
        val dropY = y + 21
        val dropHover = isInside(mouseX, mouseY, dropX, dropY, dropW, dropH)
        graphics.fill(dropX, dropY, dropX + dropW, dropY + dropH, if (dropHover) 0x88283752.toInt() else 0xAA10141F.toInt())
        graphics.outline(dropX, dropY, dropW, dropH, if (dropHover) resolveAccent(0xFF5CE1FF.toInt()) else 0xFF3E4E6E.toInt())
        val streamColor = when (stream) {
            UpdateStream.BETA -> 0xFFD49BFF.toInt()
            UpdateStream.FULL -> 0xFF55FF7F.toInt()
            UpdateStream.NONE -> 0xFF98A2B8.toInt()
        }
        graphics.text(font, stream.label, dropX + 6, dropY + 4, streamColor, false)
        graphics.text(font, "v", dropX + dropW - 11, dropY + 4, 0xFFAAB4C8.toInt(), false)
        clickRegions += ClickRegion(dropX, dropY, dropW, dropH) {
            val all = UpdateStream.entries
            cfg.updateStream = all[(stream.ordinal + 1) % all.size]
            SkydreamsConfig.save()
            UpdateChecker.checkAsync(force = true)
        }

        val descX = dropX + dropW + 14
        val descW = (right - descX - 8).coerceAtLeast(60)
        graphics.text(font, trimToWidth("How frequently you want updates for SkyDreams.", descW), descX, y + 10, 0xFFE2ECFF.toInt(), false)
        graphics.text(font, trimToWidth(stream.description, descW), descX, y + 23, 0xFF98A6BE.toInt(), false)

        // ─── 3. Quick Action Buttons ─────────────────────────────────────────────
        y += streamH + 8
        var bx = left
        val quickButtons = listOf(
            Triple("GitHub", 0xFF5CE1FF.toInt()) { UpdateChecker.openUrl(UpdateChecker.REPO_URL) },
            Triple("Releases", 0xFFB87BFF.toInt()) { UpdateChecker.openUrl(UpdateChecker.RELEASES_URL) },
            Triple("Check Updates", 0xFF55FF7F.toInt()) { UpdateChecker.checkAsync(force = true) },
            Triple("Setup Guide", 0xFFFFD155.toInt()) {
                showTutorialOverlay = true
                searchBox?.visible = false
            },
        )
        for ((label, col, action) in quickButtons) {
            val bw = font.width(label) + 14
            if (bx + bw > right + 2) break
            val hover = isInside(mouseX, mouseY, bx, y, bw, 20)
            graphics.fill(bx, y, bx + bw, y + 20, if (hover) 0x88283752.toInt() else cardBg)
            graphics.outline(bx, y, bw, 20, if (hover) col else cardBorder)
            graphics.text(font, label, bx + 7, y + 6, if (hover) col else 0xFFE2ECFF.toInt(), false)
            clickRegions += ClickRegion(bx, y, bw, 20, onClick = action)
            bx += bw + 6
        }

        // ─── 4. Collapsible Used Software & Data Credits ─────────────────────────
        y += 28
        if (y + 16 < bottom) {
            val headerArrow = if (aboutCreditsExpanded) "v" else ">"
            val headerText = "$headerArrow Used Software & Data"
            val hdrW = font.width(headerText) + 12
            val hdrHover = isInside(mouseX, mouseY, left, y - 2, hdrW, 14)
            if (hdrHover) {
                graphics.fill(left, y - 2, left + hdrW, y + 12, 0x443A4E70)
            }
            graphics.text(font, headerText, left + 2, y, if (hdrHover) 0xFFFFFFFF.toInt() else resolveAccent(0xFF5CE1FF.toInt()), isModern)
            clickRegions += ClickRegion(left, y - 2, hdrW, 14) {
                aboutCreditsExpanded = !aboutCreditsExpanded
            }
            y += 14

            if (aboutCreditsExpanded) {
                val credits = listOf(
                    Triple("SkyDreams", "LGPL-3.0", "Open-source SkyBlock helper for Minecraft 26.2"),
                    Triple("Fabric & Kotlin", "Apache-2.0", "Fabric Loader, Fabric API & Fabric Language Kotlin"),
                    Triple("Hypixel & NEU-REPO", "Public API", "Live Bazaar, Lowest BIN & SkyBlock item icons"),
                )
                for ((lib, license, desc) in credits) {
                    if (y + 22 > bottom) break
                    graphics.fill(left, y, right, y + 20, cardBg)
                    graphics.outline(left, y, maxW, 20, cardBorder)
                    graphics.text(font, lib, left + 8, y + 6, 0xFFFFFFFF.toInt(), isModern)
                    val licX = left + 114
                    val licText = trimToWidth("$license — $desc", (right - licX - 8).coerceAtLeast(40))
                    graphics.text(font, licText, licX, y + 6, 0xFF98A6BE.toInt(), false)
                    y += 23
                }
            }
        }
    }

    private fun drawAntiAliasedPattern(graphics: GuiGraphicsExtractor, x: Int, y: Int, color: Int, rows: Array<String>) {
        val rgb = color and 0xFFFFFF
        val baseA = ((color ushr 24) and 0xFF).takeIf { it > 0 } ?: 255
        for (ry in rows.indices) {
            val row = rows[ry]
            for (rx in row.indices) {
                val mult = when (row[rx]) {
                    '#' -> 1.0
                    '+' -> 0.65
                    ':' -> 0.35
                    else -> 0.0
                }
                if (mult > 0.0) {
                    val a = (baseA * mult).roundToInt().coerceIn(0, 255)
                    graphics.fill(x + rx, y + ry, x + rx + 1, y + ry + 1, (a shl 24) or rgb)
                }
            }
        }
    }

    /** Crisp 11×11 anti-aliased 4-point SkyDreams sparkle icon for the left icon rail. */
    private fun drawModernSparkle(graphics: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        drawAntiAliasedPattern(
            graphics, x, y, color,
            arrayOf(
                ".....#.....",
                "....+#+....",
                "....###....",
                "...+###+...",
                ".++#####++.",
                "###########",
                ".++#####++.",
                "...+###+...",
                "....###....",
                "....+#+....",
                ".....#.....",
            ),
        )
    }

    /** Crisp 13×13 anti-aliased 4-point SkyDreams hero logo sparkle. */
    private fun drawModernSparkleLarge(graphics: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        drawAntiAliasedPattern(
            graphics, x, y, color,
            arrayOf(
                "......#......",
                ".....+#+.....",
                ".....###.....",
                "....+###+....",
                "...+#####+...",
                ".++#######++.",
                "#############",
                ".++#######++.",
                "...+#####+...",
                "....+###+....",
                ".....###.....",
                ".....+#+.....",
                "......#......",
            ),
        )
    }

    /** Crisp 11×11 anti-aliased 5-point Magic Find star icon for the left icon rail. */
    private fun drawModernMagicStar(graphics: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        drawAntiAliasedPattern(
            graphics, x, y, color,
            arrayOf(
                ".....#.....",
                "....+#+....",
                "....###....",
                "+#########+",
                ".+#######+.",
                "..#######..",
                "..#######..",
                "..###+###..",
                ".+###.###+.",
                ".##+...+##.",
                ".:.......:.",
            ),
        )
    }

    /** Crisp 9×9 anti-aliased 5-point Magic Find star icon for inline progress rows. */
    private fun drawModernMagicStarSmall(graphics: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        drawAntiAliasedPattern(
            graphics, x, y, color,
            arrayOf(
                "....#....",
                "...+#+...",
                "+#######+",
                ".+#####+.",
                "..#####..",
                "..##+##..",
                ".+##.##+.",
                ".#+...+#.",
                ".:.....:.",
            ),
        )
    }

    /**
     * Crisp 11×11 anti-aliased 8-tooth modern mechanical gear icon for Settings.
     */
    private fun drawModernGear(graphics: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        drawAntiAliasedPattern(
            graphics, x, y, color,
            arrayOf(
                "....###....",
                ".+..###..+.",
                ".##+###+##.",
                "..#######..",
                "####:.:####",
                "####...####",
                "####:.:####",
                "..#######..",
                ".##+###+##.",
                ".+..###..+.",
                "....###....",
            ),
        )
    }

    /**
     * Compact 7x7 pixel-art gear icon for Classic narrow sidebar rows.
     */
    private fun drawPixelGear(graphics: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        // Cardinal teeth (top, bottom, left, right)
        graphics.fill(x + 3, y, x + 4, y + 1, color)
        graphics.fill(x + 3, y + 6, x + 4, y + 7, color)
        graphics.fill(x, y + 3, x + 1, y + 4, color)
        graphics.fill(x + 6, y + 3, x + 7, y + 4, color)
        // Outer ring + diagonal teeth
        graphics.fill(x + 1, y + 1, x + 6, y + 2, color)
        graphics.fill(x + 1, y + 5, x + 6, y + 6, color)
        graphics.fill(x + 1, y + 2, x + 2, y + 5, color)
        graphics.fill(x + 5, y + 2, x + 6, y + 5, color)
        // Inner dark ring contrast (leaves crisp hollow center)
        graphics.fill(x + 2, y + 2, x + 3, y + 3, color)
        graphics.fill(x + 4, y + 2, x + 5, y + 3, color)
        graphics.fill(x + 2, y + 4, x + 3, y + 5, color)
        graphics.fill(x + 4, y + 4, x + 5, y + 5, color)
    }

    /**
     * Crisp 8x7 pixel-art dual-person icon for Social (Friends & Guild).
     */
    private fun drawPixelSocial(graphics: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        // Front person (left-center)
        graphics.fill(x + 2, y, x + 4, y + 2, color)
        graphics.fill(x + 1, y + 3, x + 5, y + 6, color)
        // Back person (right, slightly dimmer)
        val dim = (0xAA shl 24) or (color and 0xFFFFFF)
        graphics.fill(x + 5, y + 1, x + 7, y + 3, dim)
        graphics.fill(x + 5, y + 4, x + 8, y + 7, dim)
    }

    private fun renderSocialTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        val isModern = true
        val paneBg = if (isBentoUi) 0xFF131722.toInt() else 0x4810141F
        val paneBorder = if (isBentoUi) 0xFF252B3B.toInt() else 0x663A4864
        val rowHoverBg = if (isBentoUi) 0xFF1C2333.toInt() else 0x6628354D
        val rowActiveBg = if (isBentoUi) 0xFF1F2E44.toInt() else 0x88243854.toInt()

        // ─── Row 1: Top Social Tabs (★ Favorites | Friends | Guild | Groups) ─────
        var tx = left
        val favOnline = SocialManager.onlineFavoriteCount()
        val favTotal = SocialManager.favoriteCount()
        val favLabel = if (favTotal > 0) "★ Favorites ($favOnline/$favTotal)" else "★ Favorites"
        val favEndX = drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = activeSocialTab == SocialSubTab.FAVORITES,
            borderColor = 0xFFFFD155.toInt(),
            segments = listOf(favLabel to 0xFFFFDF7A.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            activeSocialTab = SocialSubTab.FAVORITES
            contextMenuTarget = null
            resetScroll()
            socialChatScrollOffset = 0
            SocialManager.autoRefreshFriendsIfStale()
        }
        tx = favEndX + 9

        val onlineFriends = SocialManager.onlineFriendCount()
        val friendsLabel = if (SocialManager.friendsLoaded) "Friends ($onlineFriends)" else "Friends"
        val friendsEndX = drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = activeSocialTab == SocialSubTab.FRIENDS,
            borderColor = 0xFF55FFAA.toInt(),
            segments = listOf(friendsLabel to 0xFF7BFFBE.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            activeSocialTab = SocialSubTab.FRIENDS
            contextMenuTarget = null
            resetScroll()
            socialChatScrollOffset = 0
            SocialManager.autoRefreshFriendsIfStale()
        }
        tx = friendsEndX + 9

        val onlineGuild = SocialManager.onlineGuildCount()
        val guildLabel = if (SocialManager.guildLoaded) "Guild ($onlineGuild)" else "Guild"
        val guildEndX = drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = activeSocialTab == SocialSubTab.GUILD,
            borderColor = 0xFF5CE1FF.toInt(),
            segments = listOf(guildLabel to 0xFF7CE8FF.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            activeSocialTab = SocialSubTab.GUILD
            contextMenuTarget = null
            SocialManager.clearGuildMentions()
            resetScroll()
            socialChatScrollOffset = 0
            if (!SocialManager.guildLoaded) SocialManager.requestGuildList(false)
        }
        tx = guildEndX + 9

        val grpCount = SocialManager.groups().size
        val groupsLabel = if (grpCount > 0) "Groups ($grpCount)" else "Groups"
        drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = activeSocialTab == SocialSubTab.GROUPS,
            borderColor = 0xFFB87BFF.toInt(),
            segments = listOf(groupsLabel to 0xFFD49BFF.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            activeSocialTab = SocialSubTab.GROUPS
            contextMenuTarget = null
            resetScroll()
            socialChatScrollOffset = 0
            SocialManager.autoRefreshFriendsIfStale()
        }

        // Crisp unread counter badges on top-right corner of Favorites, Friends & Guild tabs!
        drawCornerBadge(graphics, favEndX, top - 2, SocialManager.totalUnreadFavorites())
        drawCornerBadge(graphics, friendsEndX, top - 2, SocialManager.totalUnreadDms())
        drawCornerBadge(graphics, guildEndX, top - 2, SocialManager.unreadGuildMentions)

        // ─── Row 2: Online Only | Sort Mode | /g online or Status Notice ─────────
        val bar2Y = top + 16
        var bx = left
        val onlineOnlyLabel = if (socialOnlineOnly) "Online Only: ON" else "Online Only"
        val onlineOnlyColor = if (socialOnlineOnly) 0xFF55FF7F.toInt() else 0xFFAAB4C8.toInt()
        bx = drawFilterPill(
            graphics = graphics,
            x = bx,
            y = bar2Y,
            selected = socialOnlineOnly,
            borderColor = 0xFF55FF7F.toInt(),
            segments = listOf(onlineOnlyLabel to onlineOnlyColor),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            socialOnlineOnly = !socialOnlineOnly
            resetScroll()
        } + 4

        bx = drawFilterPill(
            graphics = graphics,
            x = bx,
            y = bar2Y,
            selected = socialSortMode != SocialSortMode.STATUS,
            borderColor = 0xFF5CE1FF.toInt(),
            segments = listOf(
                "Sort: " to 0xFF8C96AA.toInt(),
                "${socialSortMode.label} v" to 0xFFE2ECFF.toInt(),
            ),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            val modes = SocialSortMode.entries
            socialSortMode = modes[(socialSortMode.ordinal + 1) % modes.size]
            resetScroll()
        } + 4

        val now = System.currentTimeMillis()
        if (activeSocialTab == SocialSubTab.GUILD) {
            val gOnlineLabel = "Refresh Online"
            val gw = font.width(gOnlineLabel) + 10
            val gx = (right - gw).coerceAtLeast(bx)
            if (gx + gw <= right + 2) {
                val h = isInside(mouseX, mouseY, gx, bar2Y, gw, 15)
                graphics.fill(gx, bar2Y, gx + gw, bar2Y + 15, if (h) rowHoverBg else paneBg)
                graphics.outline(gx, bar2Y, gw, 15, if (h) 0xFF5CE1FF.toInt() else paneBorder)
                graphics.text(font, gOnlineLabel, gx + 5, bar2Y + 3, 0xFF9CE8FF.toInt(), false)
                clickRegions += ClickRegion(gx, bar2Y, gw, 15) {
                    SocialManager.requestGuildList(onlineOnly = true)
                }
            }
        } else {
            val unloaded = SocialManager.unloadedFriendPagesCount()
            val loadingAll = SocialManager.isLoadingAllFriends
            if (loadingAll || unloaded > 0) {
                val loadedCount = SocialManager.loadedFriendPages.size
                val totalPages = SocialManager.friendsTotalPages
                val btnLabel = if (loadingAll) "Stop ($loadedCount/$totalPages)" else "Load All ($loadedCount/$totalPages)"
                val bw = font.width(btnLabel) + 10
                val lx = (right - bw).coerceAtLeast(bx)
                if (lx + bw <= right + 2) {
                    val h = isInside(mouseX, mouseY, lx, bar2Y, bw, 15)
                    val borderCol = if (loadingAll) 0xFFFFB84D.toInt() else 0xFF55FFAA.toInt()
                    val textCol = if (loadingAll) 0xFFFFD88A.toInt() else 0xFF8CFFCA.toInt()
                    graphics.fill(lx, bar2Y, lx + bw, bar2Y + 15, if (h) rowHoverBg else paneBg)
                    graphics.outline(lx, bar2Y, bw, 15, if (h) borderCol else paneBorder)
                    graphics.text(font, btnLabel, lx + 5, bar2Y + 3, textCol, false)
                    clickRegions += ClickRegion(lx, bar2Y, bw, 15) {
                        if (loadingAll) SocialManager.stopLoadAllFriends() else SocialManager.startLoadAllFriends()
                    }
                }
            } else if (SocialManager.statusNotice.isNotEmpty() && now < SocialManager.statusNoticeUntilMs) {
                val notice = trimToWidth(SocialManager.statusNotice, (right - bx - 4).coerceAtLeast(30))
                graphics.text(font, notice, right - font.width(notice), bar2Y + 3, 0xFF98A6BE.toInt(), false)
            } else {
                val tip = "Right-click player for menu"
                if (right - bx > font.width(tip) + 6) {
                    graphics.text(font, tip, right - font.width(tip), bar2Y + 3, 0xFF6B7790.toInt(), false)
                }
            }
        }

        // ─── Split Pane Geometry (Steam-style: Left Roster | Right Live Chat) ───
        val splitTop = bar2Y + 19
        val splitBottom = bottom
        val splitH = (splitBottom - splitTop).coerceAtLeast(60)
        val totalW = right - left
        val gap = 6
        val rosterW = ((totalW - gap) * 0.47).roundToInt().coerceIn(155, 240)
        val rosterLeft = left
        val rosterRight = rosterLeft + rosterW
        val chatLeft = rosterRight + gap
        val chatRight = right

        graphics.fill(rosterLeft, splitTop, rosterRight, splitBottom, paneBg)
        graphics.outline(rosterLeft, splitTop, rosterW, splitH, paneBorder)

        graphics.fill(chatLeft, splitTop, chatRight, splitBottom, paneBg)
        graphics.outline(chatLeft, splitTop, chatRight - chatLeft, splitH, paneBorder)

        when (activeSocialTab) {
            SocialSubTab.FAVORITES -> {
                renderFriendsRosterPane(graphics, rosterLeft + 3, splitTop + 3, rosterRight - 3, splitBottom - 3, rowHoverBg, rowActiveBg, isModern, mouseX, mouseY, onlyFavorites = true)
                renderFriendChatPane(graphics, chatLeft + 4, splitTop + 4, chatRight - 4, splitBottom - 4, isModern, mouseX, mouseY)
            }
            SocialSubTab.FRIENDS -> {
                renderFriendsRosterPane(graphics, rosterLeft + 3, splitTop + 3, rosterRight - 3, splitBottom - 3, rowHoverBg, rowActiveBg, isModern, mouseX, mouseY, onlyFavorites = false)
                renderFriendChatPane(graphics, chatLeft + 4, splitTop + 4, chatRight - 4, splitBottom - 4, isModern, mouseX, mouseY)
            }
            SocialSubTab.GROUPS -> {
                renderGroupsRosterPane(graphics, rosterLeft + 3, splitTop + 3, rosterRight - 3, splitBottom - 3, rowHoverBg, rowActiveBg, isModern, mouseX, mouseY)
                renderFriendChatPane(graphics, chatLeft + 4, splitTop + 4, chatRight - 4, splitBottom - 4, isModern, mouseX, mouseY)
            }
            SocialSubTab.GUILD -> {
                renderGuildRosterPane(graphics, rosterLeft + 3, splitTop + 3, rosterRight - 3, splitBottom - 3, rowHoverBg, rowActiveBg, isModern, mouseX, mouseY)
                renderGuildChatPane(graphics, chatLeft + 4, splitTop + 4, chatRight - 4, splitBottom - 4, isModern, mouseX, mouseY)
            }
        }
    }

    private fun renderFriendRow(
        graphics: GuiGraphicsExtractor,
        friend: FriendEntry,
        left: Int,
        rowY: Int,
        rowW: Int,
        rowH: Int,
        clipTop: Int,
        clipBottom: Int,
        rowHoverBg: Int,
        rowActiveBg: Int,
        isModern: Boolean,
        mouseX: Int,
        mouseY: Int,
    ) {
        val visTop = max(rowY, clipTop)
        val visBottom = minOf(rowY + rowH, clipBottom)
        val selected = friend.username.equals(selectedFriendName, ignoreCase = true)
        val hovered = contextMenuTarget == null && mouseX in left until (left + rowW) && mouseY in visTop until visBottom

        if (selected || hovered) {
            graphics.fill(left, rowY, left + rowW, rowY + rowH, if (selected) rowActiveBg else rowHoverBg)
        }
        if (selected) {
            graphics.fill(left, rowY, left + 2, rowY + rowH, 0xFF55FFAA.toInt())
        }

        // Real Minecraft player head + crisp Steam-style status dot
        graphics.fakeItem(SocialManager.playerHead(friend.username), left + 4, rowY + 5)
        graphics.fill(left + 16, rowY + 16, left + 21, rowY + 21, 0xFF0A0D14.toInt())
        graphics.fill(left + 17, rowY + 17, left + 20, rowY + 20, friend.presence.dotColor)

        val fav = SocialManager.isFavorite(friend.username)
        val unread = SocialManager.unreadDmCount(friend.username)
        val unreadText = if (unread > 9) "9+" else "$unread"
        val unreadBadgeW = if (unread > 0) font.width(unreadText) + 10 else 0

        var nx = left + 24
        if (fav) {
            graphics.text(font, "★", nx, rowY + 4, 0xFFFFD155.toInt(), false)
            nx += font.width("★") + 2
        }

        val displayName = friend.username
        val nick = SocialManager.nicknameFor(friend.username)
        val note = SocialManager.noteFor(friend.username)
        val noteMarkW = if (note.isNotBlank()) font.width(" ✎") else 0
        val availNameW = (left + rowW - nx - unreadBadgeW - noteMarkW - 3).coerceAtLeast(24)
        val trimmedName = trimToWidth(displayName, availNameW)
        graphics.text(font, trimmedName, nx, rowY + 4, friend.nameColor, isModern)

        var afterNameX = nx + font.width(trimmedName)
        if (nick.isNotBlank()) {
            val remForNick = (left + rowW - afterNameX - unreadBadgeW - noteMarkW - 4)
            if (remForNick >= 20) {
                val nickDisplay = trimToWidth(" ($nick)", remForNick)
                graphics.text(font, nickDisplay, afterNameX, rowY + 4, 0xFF9AA7BE.toInt(), false)
                afterNameX += font.width(nickDisplay)
            }
        }
        if (note.isNotBlank()) {
            if (afterNameX + noteMarkW <= left + rowW - unreadBadgeW - 2) {
                graphics.text(font, " ✎", afterNameX, rowY + 4, 0xFFE6C873.toInt(), false)
            }
        }
        if (hovered && (nick.isNotBlank() || note.isNotBlank())) {
            val lines = mutableListOf<Component>()
            val title = if (nick.isNotBlank()) "${friend.username} ($nick)" else friend.username
            lines += Component.literal(title).withStyle { it.withColor(friend.nameColor and 0xFFFFFF) }
            if (note.isNotBlank()) {
                lines += Component.literal("Note: $note").withStyle(ChatFormatting.GRAY)
            }
            pendingTooltip = lines
        }

        if (unread > 0) {
            val bw = (font.width(unreadText) + 5).coerceAtLeast(11)
            val bh = 11
            val bx = left + rowW - bw - 4
            val by = rowY + (rowH - bh) / 2
            graphics.fill(bx, by, bx + bw, by + bh, 0xFFE63946.toInt())
            graphics.outline(bx, by, bw, bh, 0xFFFF8A93.toInt())
            graphics.text(font, unreadText, bx + (bw - font.width(unreadText) + 1) / 2, by + 2, 0xFFFFFFFF.toInt(), false)
        }

        // Second line: live location when online, or exact Hypixel "Offline — 3d 20h ago" when offline!
        val subLine = when (friend.presence) {
            SocialPresence.OFFLINE -> SocialManager.formatOfflineAgo(friend.lastSeenOnlineMs)
            else -> friend.location
        }
        val locColor = when (friend.presence) {
            SocialPresence.ONLINE -> 0xFF9AE8B0.toInt()
            SocialPresence.AWAY -> 0xFFE8D07A.toInt()
            SocialPresence.OFFLINE -> 0xFF8C96AA.toInt()
        }
        val subMaxW = (rowW - 26 - unreadBadgeW).coerceAtLeast(24)
        graphics.text(font, trimToWidth(subLine, subMaxW), left + 24, rowY + 15, locColor, false)

        if (visBottom > visTop) {
            clickRegions += ClickRegion(
                x = left,
                y = visTop,
                w = rowW,
                h = visBottom - visTop,
                onRightClick = {
                    openSocialContextMenu(friend.username, isGuild = false, mouseX, mouseY)
                },
                onClick = {
                    selectedFriendName = friend.username
                    SocialManager.markDmRead(friend.username)
                    socialChatScrollOffset = 0
                    pendingRemoveFriendName = null
                },
            )
        }
    }

    private fun renderFriendsRosterPane(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        rowHoverBg: Int,
        rowActiveBg: Int,
        isModern: Boolean,
        mouseX: Int,
        mouseY: Int,
        onlyFavorites: Boolean,
    ) {
        val friends = SocialManager.sortedFriends(searchQuery, socialOnlineOnly, socialSortMode, onlyFavorites = onlyFavorites)
        val nextPage = if (onlyFavorites) null else SocialManager.nextUnloadedFriendsPage()
        val listHeight = (bottom - top).coerceAtLeast(24)

        if (friends.isEmpty()) {
            maxScroll = 0
            targetScroll = 0.0
            visualScroll = 0.0
            val msg = when {
                onlyFavorites -> "No favorites yet! Right-click any friend to star them."
                !SocialManager.friendsLoaded -> "No friends loaded yet."
                else -> "No matching friends."
            }
            val wrapped = font.split(Component.literal(msg), (right - left - 8).coerceAtLeast(60))
            var my = top + 8
            for (line in wrapped) {
                graphics.text(font, line, left + 4, my, 0xFF98A6BE.toInt(), false)
                my += font.lineHeight + 2
            }
            if (!onlyFavorites && !SocialManager.friendsLoaded) {
                val btnLabel = "Load Friends (/fl)"
                val bw = font.width(btnLabel) + 14
                val bx = left + 4
                val by = my + 6
                val hover = isInside(mouseX, mouseY, bx, by, bw, 18)
                graphics.fill(bx, by, bx + bw, by + 18, if (hover) 0xFF23523B.toInt() else 0xFF1A3A2C.toInt())
                graphics.outline(bx, by, bw, 18, 0xFF55FFAA.toInt())
                graphics.text(font, btnLabel, bx + 7, by + 5, 0xFF8CFFCA.toInt(), false)
                clickRegions += ClickRegion(bx, by, bw, 18) { SocialManager.requestFriendsPage(1, force = true) }
            }
            return
        }

        val rowH = 26
        val rowGap = 2
        val loadMoreH = if (nextPage != null) 22 else 0
        val totalHeight = friends.size * (rowH + rowGap) + loadMoreH + 4
        val sbReserve = if (totalHeight > listHeight) 7 else 0
        val areaRight = right - sbReserve
        val rowW = (areaRight - left).coerceAtLeast(60)

        maxScroll = max(0, totalHeight - listHeight)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        graphics.enableScissor(left, top, areaRight + 1, bottom)
        var cy = top - scrollPx

        for (friend in friends) {
            val rowY = cy
            if (rowY + rowH >= top && rowY <= bottom) {
                renderFriendRow(graphics, friend, left, rowY, rowW, rowH, top, bottom, rowHoverBg, rowActiveBg, isModern, mouseX, mouseY)
            }
            cy += rowH + rowGap
        }

        if (nextPage != null) {
            val btnY = cy + 2
            if (btnY + 18 >= top && btnY <= bottom) {
                val visTop = max(btnY, top)
                val visBottom = minOf(btnY + 18, bottom)
                val hovered = contextMenuTarget == null && mouseX in left until (left + rowW) && mouseY in visTop until visBottom
                val label = "Load Page $nextPage / ${SocialManager.friendsTotalPages} (/fl $nextPage)"
                graphics.fill(left, btnY, left + rowW, btnY + 18, if (hovered) 0xFF253A54.toInt() else 0xFF1A2538.toInt())
                graphics.outline(left, btnY, rowW, 18, if (hovered) 0xFF55FFAA.toInt() else 0xFF3A4B6C.toInt())
                val trimmed = trimToWidth(label, rowW - 8)
                graphics.text(font, trimmed, left + (rowW - font.width(trimmed)) / 2, btnY + 5, 0xFF9CFFD0.toInt(), false)
                if (visBottom > visTop) {
                    clickRegions += ClickRegion(left, visTop, rowW, visBottom - visTop) {
                        SocialManager.requestFriendsPage(nextPage, force = true)
                    }
                }
            }
        }

        graphics.disableScissor()
        drawMiniRosterScrollbar(graphics, right - 4, top, bottom, listHeight, totalHeight, 0xFF55FFAA.toInt(), mouseX, mouseY)
    }

    private fun renderGroupsRosterPane(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        rowHoverBg: Int,
        rowActiveBg: Int,
        isModern: Boolean,
        mouseX: Int,
        mouseY: Int,
    ) {
        val w = right - left
        // Inline "+ New Group" bar at top of Groups roster
        val addBtnW = font.width("+ Add") + 10
        val inputW = (w - addBtnW - 4).coerceAtLeast(60)
        newGroupBox?.let { box ->
            box.visible = true
            placeWidget(box, left, top, inputW, 16)
        }
        val addX = left + inputW + 4
        val addHover = isInside(mouseX, mouseY, addX, top, addBtnW, 16)
        graphics.fill(addX, top, addX + addBtnW, top + 16, if (addHover) 0xFF3B285C.toInt() else 0xFF281D40.toInt())
        graphics.outline(addX, top, addBtnW, 16, 0xFFB87BFF.toInt())
        graphics.text(font, "+ Add", addX + 5, top + 4, 0xFFE2C2FF.toInt(), false)
        clickRegions += ClickRegion(addX, top, addBtnW, 16) { createGroupFromInput() }

        val listTop = top + 20
        val listHeight = (bottom - listTop).coerceAtLeast(24)
        val groups = SocialManager.groups()

        if (groups.isEmpty()) {
            maxScroll = 0
            targetScroll = 0.0
            visualScroll = 0.0
            val hint = "Create a group (e.g. Lava Fishing), then right-click friends to add them!"
            val wrapped = font.split(Component.literal(hint), (w - 8).coerceAtLeast(60))
            var hy = listTop + 6
            for (line in wrapped) {
                graphics.text(font, line, left + 4, hy, 0xFF98A6BE.toInt(), false)
                hy += font.lineHeight + 2
            }
            return
        }

        if (selectedGroupId == null || groups.none { it.id == selectedGroupId }) {
            selectedGroupId = groups.first().id
        }

        // Calculate height: group headers + expanded selected group members
        val groupRowH = 22
        val memberRowH = 26
        val gap = 2
        val selectedMembersMap = mutableMapOf<String, List<FriendEntry>>()
        var totalHeight = 4
        for (g in groups) {
            totalHeight += groupRowH + gap
            if (g.id == selectedGroupId) {
                val members = SocialManager.sortedFriends(searchQuery, socialOnlineOnly, socialSortMode, filterMemberKeys = g.members)
                selectedMembersMap[g.id] = members
                totalHeight += if (members.isEmpty()) 18 else members.size * (memberRowH + gap) + 4
            }
        }

        val sbReserve = if (totalHeight > listHeight) 7 else 0
        val areaRight = right - sbReserve
        val rowW = (areaRight - left).coerceAtLeast(60)

        maxScroll = max(0, totalHeight - listHeight)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        graphics.enableScissor(left, listTop, areaRight + 1, bottom)
        var cy = listTop - scrollPx

        for (group in groups) {
            val isExpanded = group.id == selectedGroupId
            val rowY = cy
            if (rowY + groupRowH >= listTop && rowY <= bottom) {
                val visTop = max(rowY, listTop)
                val visBottom = minOf(rowY + groupRowH, bottom)
                val hovered = contextMenuTarget == null && mouseX in left until (left + rowW) && mouseY in visTop until visBottom

                val bg = when {
                    isExpanded -> 0x8832224E.toInt()
                    hovered -> rowHoverBg
                    else -> if (isModern) 0x55181C2B else 0xFF1A1F2E.toInt()
                }
                graphics.fill(left, rowY, left + rowW, rowY + groupRowH, bg)
                graphics.outline(left, rowY, rowW, groupRowH, if (isExpanded) 0xFFB87BFF.toInt() else 0x55404E6C)

                val (onCount, totCount) = SocialManager.groupOnlineCounts(group)
                val delW = 14
                val delX = left + rowW - delW - 2
                val countText = "$onCount/$totCount"
                val countW = font.width(countText)
                val countX = delX - countW - 5

                val arrow = if (isExpanded) "v " else "> "
                val titleMaxW = (countX - left - 8).coerceAtLeast(24)
                graphics.text(font, trimToWidth(arrow + group.name, titleMaxW), left + 5, rowY + 7, 0xFFE8D0FF.toInt(), isModern)
                graphics.text(font, countText, countX, rowY + 7, if (onCount > 0) 0xFF55FF7F.toInt() else 0xFF8C96AA.toInt(), false)

                val delHover = hovered && mouseX >= delX && mouseX < delX + delW
                graphics.text(font, "✕", delX + 3, rowY + 7, if (delHover) 0xFFFF5F5F.toInt() else 0xFF7B859A.toInt(), false)

                if (visBottom > visTop) {
                    clickRegions += ClickRegion(delX, visTop, delW, visBottom - visTop) {
                        SocialManager.deleteGroup(group.id)
                        if (selectedGroupId == group.id) selectedGroupId = null
                    }
                    clickRegions += ClickRegion(left, visTop, (delX - left).coerceAtLeast(10), visBottom - visTop) {
                        selectedGroupId = group.id
                    }
                }
            }
            cy += groupRowH + gap

            if (isExpanded) {
                val members = selectedMembersMap[group.id] ?: emptyList()
                if (members.isEmpty()) {
                    if (cy + 14 >= listTop && cy <= bottom) {
                        graphics.text(font, trimToWidth("Right-click a friend to add!", rowW - 10), left + 8, cy + 3, 0xFF7B879E.toInt(), false)
                    }
                    cy += 18
                } else {
                    for (member in members) {
                        if (cy + memberRowH >= listTop && cy <= bottom) {
                            renderFriendRow(graphics, member, left + 4, cy, rowW - 4, memberRowH, listTop, bottom, rowHoverBg, rowActiveBg, isModern, mouseX, mouseY)
                        }
                        cy += memberRowH + gap
                    }
                    cy += 4
                }
            }
        }

        graphics.disableScissor()
        drawMiniRosterScrollbar(graphics, right - 4, listTop, bottom, listHeight, totalHeight, 0xFFB87BFF.toInt(), mouseX, mouseY)
    }

    private fun createGroupFromInput() {
        val box = newGroupBox ?: return
        val name = box.value.trim()
        if (name.isEmpty()) return
        val created = SocialManager.createGroup(name)
        if (created != null) {
            selectedGroupId = created.id
            box.value = ""
        }
    }

    private fun renderGuildRosterPane(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        rowHoverBg: Int,
        rowActiveBg: Int,
        isModern: Boolean,
        mouseX: Int,
        mouseY: Int,
    ) {
        val members = SocialManager.sortedGuildMembers(searchQuery, socialOnlineOnly, socialSortMode)
        val listHeight = (bottom - top).coerceAtLeast(24)

        if (members.isEmpty()) {
            maxScroll = 0
            targetScroll = 0.0
            visualScroll = 0.0
            val msg = if (!SocialManager.guildLoaded) "Guild roster not loaded yet." else "No matching guild members."
            graphics.text(font, trimToWidth(msg, right - left - 6), left + 4, top + 8, 0xFF98A6BE.toInt(), false)
            if (!SocialManager.guildLoaded) {
                val btnLabel = "Load Guild (/g list)"
                val bw = font.width(btnLabel) + 14
                val bx = left + 4
                val by = top + 24
                val hover = isInside(mouseX, mouseY, bx, by, bw, 18)
                graphics.fill(bx, by, bx + bw, by + 18, if (hover) 0xFF23425E.toInt() else 0xFF1A2D42.toInt())
                graphics.outline(bx, by, bw, 18, 0xFF5CE1FF.toInt())
                graphics.text(font, btnLabel, bx + 7, by + 5, 0xFF9CE8FF.toInt(), false)
                clickRegions += ClickRegion(bx, by, bw, 18) { SocialManager.requestGuildList(false) }
            }
            return
        }

        val grouped = if (socialSortMode == SocialSortMode.STATUS) {
            members.groupBy { it.guildRank }
        } else {
            mapOf("GUILD MEMBERS (${socialSortMode.label})" to members)
        }
        val headerH = 13
        val rowH = 22
        val rowGap = 2
        val totalHeight = grouped.entries.sumOf { (_, list) -> headerH + list.size * (rowH + rowGap) + 3 }
        val sbReserve = if (totalHeight > listHeight) 7 else 0
        val areaRight = right - sbReserve
        val rowW = (areaRight - left).coerceAtLeast(60)

        maxScroll = max(0, totalHeight - listHeight)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        graphics.enableScissor(left, top, areaRight + 1, bottom)
        var cy = top - scrollPx

        for ((rank, list) in grouped) {
            if (cy + headerH >= top && cy <= bottom) {
                val headerText = trimToWidth("${rank.uppercase()} (${list.size})", rowW - 4)
                graphics.text(font, headerText, left + 3, cy + 2, 0xFF5CE1FF.toInt(), false)
            }
            cy += headerH

            for (member in list) {
                val rowY = cy
                if (rowY + rowH >= top && rowY <= bottom) {
                    val visTop = max(rowY, top)
                    val visBottom = minOf(rowY + rowH, bottom)
                    val selected = member.username.equals(selectedGuildMemberName, ignoreCase = true)
                    val hovered = contextMenuTarget == null && mouseX in left until (left + rowW) && mouseY in visTop until visBottom

                    if (selected || hovered) {
                        graphics.fill(left, rowY, left + rowW, rowY + rowH, if (selected) rowActiveBg else rowHoverBg)
                    }
                    if (selected) {
                        graphics.fill(left, rowY, left + 2, rowY + rowH, 0xFF5CE1FF.toInt())
                    }

                    graphics.fakeItem(SocialManager.playerHead(member.username), left + 4, rowY + 3)
                    graphics.fill(left + 16, rowY + 14, left + 21, rowY + 19, 0xFF0A0D14.toInt())
                    graphics.fill(left + 17, rowY + 15, left + 20, rowY + 18, member.presence.dotColor)

                    var gx = left + 24
                    if (SocialManager.isFavorite(member.username)) {
                        graphics.text(font, "★", gx, rowY + 7, 0xFFFFD155.toInt(), false)
                        gx += font.width("★") + 2
                    }
                    val displayName = member.username
                    val nick = SocialManager.nicknameFor(member.username)
                    val note = SocialManager.noteFor(member.username)
                    val noteMarkW = if (note.isNotBlank()) font.width(" ✎") else 0
                    val trimmed = trimToWidth(displayName, (left + rowW - gx - noteMarkW - 3).coerceAtLeast(24))
                    graphics.text(font, trimmed, gx, rowY + 7, member.nameColor, isModern)
                    var afterGx = gx + font.width(trimmed)
                    if (nick.isNotBlank()) {
                        val rem = left + rowW - afterGx - noteMarkW - 4
                        if (rem >= 20) {
                            val nickDisp = trimToWidth(" ($nick)", rem)
                            graphics.text(font, nickDisp, afterGx, rowY + 7, 0xFF9AA7BE.toInt(), false)
                            afterGx += font.width(nickDisp)
                        }
                    }
                    if (note.isNotBlank() && afterGx + noteMarkW <= left + rowW - 2) {
                        graphics.text(font, " ✎", afterGx, rowY + 7, 0xFFE6C873.toInt(), false)
                    }
                    if (hovered && (nick.isNotBlank() || note.isNotBlank())) {
                        val lines = mutableListOf<Component>()
                        val title = if (nick.isNotBlank()) "${member.username} ($nick)" else member.username
                        lines += Component.literal(title).withStyle { it.withColor(member.nameColor and 0xFFFFFF) }
                        if (note.isNotBlank()) {
                            lines += Component.literal("Note: $note").withStyle(ChatFormatting.GRAY)
                        }
                        pendingTooltip = lines
                    }

                    if (visBottom > visTop) {
                        clickRegions += ClickRegion(
                            x = left,
                            y = visTop,
                            w = rowW,
                            h = visBottom - visTop,
                            onRightClick = {
                                openSocialContextMenu(member.username, isGuild = true, mouseX, mouseY)
                            },
                            onClick = {
                                selectedGuildMemberName = member.username
                            },
                        )
                    }
                }
                cy += rowH + rowGap
            }
            cy += 3
        }

        graphics.disableScissor()
        drawMiniRosterScrollbar(graphics, right - 4, top, bottom, listHeight, totalHeight, 0xFF5CE1FF.toInt(), mouseX, mouseY)
    }

    private fun openSocialContextMenu(username: String, isGuild: Boolean, mouseX: Int, mouseY: Int) {
        contextMenuTarget = username
        contextMenuIsGuild = isGuild
        contextMenuX = mouseX
        contextMenuY = mouseY
        pendingRemoveFriendName = null
    }

    private fun renderSocialContextMenu(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val target = contextMenuTarget ?: return
        val groups = SocialManager.groups()
        val fav = SocialManager.isFavorite(target)
        val now = System.currentTimeMillis()
        val confirmingRemove = pendingRemoveFriendName.equals(target, ignoreCase = true) && now < pendingRemoveUntilMs

        data class MenuAction(val label: String, val color: Int, val closeOnClick: Boolean = true, val action: () -> Unit)

        val entries = mutableListOf<MenuAction>()
        entries += MenuAction("Message $target", 0xFF55FFAA.toInt()) {
            selectedFriendName = target
            SocialManager.markDmRead(target)
            if (activeSocialTab == SocialSubTab.GUILD) activeSocialTab = SocialSubTab.FRIENDS
            socialChatScrollOffset = 0
            socialChatBox?.let { box -> setFocused(box) }
        }
        entries += MenuAction("Party Invite", 0xFF5CE1FF.toInt()) {
            SocialManager.sendPartyInvite(target)
        }
        entries += MenuAction("Visit Island", 0xFF55FF7F.toInt()) {
            SocialManager.sendVisit(target)
        }
        entries += MenuAction("Profile (/pv)", 0xFFD49BFF.toInt()) {
            SocialManager.sendProfileView(target)
        }
        entries += MenuAction(if (fav) "★ Unfavorite" else "★ Add Favorite", 0xFFFFD155.toInt()) {
            SocialManager.toggleFavorite(target)
        }
        val existingNick = SocialManager.nicknameFor(target)
        entries += MenuAction(if (existingNick.isNotBlank()) "✎ Edit Nickname" else "✎ Set Nickname", 0xFF9CD8FF.toInt()) {
            if (contextMenuIsGuild) {
                selectedGuildMemberName = target
                startEditingField(target, SocialEditMode.NICKNAME, switchToDm = false)
            } else {
                startEditingField(target, SocialEditMode.NICKNAME, switchToDm = true)
            }
        }
        val existingNote = SocialManager.noteFor(target)
        entries += MenuAction(if (existingNote.isNotBlank()) "☰ Edit Note" else "☰ Add Note", 0xFFFFE082.toInt()) {
            if (contextMenuIsGuild) {
                selectedGuildMemberName = target
                startEditingField(target, SocialEditMode.NOTE, switchToDm = false)
            } else {
                startEditingField(target, SocialEditMode.NOTE, switchToDm = true)
            }
        }

        for (g in groups) {
            val inGroup = SocialManager.isMemberInGroup(g.id, target)
            entries += MenuAction(
                label = if (inGroup) "✓ Group: ${g.name}" else "+ Group: ${g.name}",
                color = if (inGroup) 0xFFD49BFF.toInt() else 0xFFC5D0E6.toInt(),
                closeOnClick = false,
            ) {
                SocialManager.toggleMemberInGroup(g.id, target)
            }
        }

        if (!contextMenuIsGuild) {
            entries += MenuAction(
                label = if (confirmingRemove) "Confirm Remove?" else "Remove Friend",
                color = 0xFFFF5F5F.toInt(),
                closeOnClick = confirmingRemove,
            ) {
                if (confirmingRemove) {
                    SocialManager.sendRemoveFriend(target)
                    if (selectedFriendName.equals(target, ignoreCase = true)) selectedFriendName = null
                    pendingRemoveFriendName = null
                } else {
                    pendingRemoveFriendName = target
                    pendingRemoveUntilMs = System.currentTimeMillis() + 4_000L
                }
            }
        }

        val itemH = 16
        val menuW = (entries.maxOf { font.width(it.label) } + 18).coerceIn(115, 175)
        val menuH = entries.size * itemH + 6
        val mx = contextMenuX.coerceIn(panelX + 4, (panelX + panelWidth - menuW - 4).coerceAtLeast(panelX + 4))
        val my = contextMenuY.coerceIn(panelY + 4, (panelY + panelHeight - menuH - 4).coerceAtLeast(panelY + 4))

        contextMenuBounds = intArrayOf(mx, my, menuW, menuH)

        // Subtle drop shadow + sleek menu box
        graphics.fill(mx + 2, my + 2, mx + menuW + 2, my + menuH + 2, 0x88000000.toInt())
        graphics.fill(mx, my, mx + menuW, my + menuH, 0xF5141925.toInt())
        graphics.outline(mx, my, menuW, menuH, 0xFF4B5E82.toInt())

        var ey = my + 3
        for (item in entries) {
            val hover = isInside(mouseX, mouseY, mx + 2, ey, menuW - 4, itemH)
            if (hover) {
                graphics.fill(mx + 2, ey, mx + menuW - 2, ey + itemH, 0xFF263550.toInt())
            }
            graphics.text(font, trimToWidth(item.label, menuW - 12), mx + 7, ey + 4, if (hover) 0xFFFFFFFF.toInt() else item.color, false)
            contextMenuRegions += ClickRegion(mx + 2, ey, menuW - 4, itemH) {
                item.action()
                if (item.closeOnClick) {
                    contextMenuTarget = null
                }
            }
            ey += itemH
        }
    }

    private fun drawMiniRosterScrollbar(
        graphics: GuiGraphicsExtractor,
        trackX: Int,
        top: Int,
        bottom: Int,
        listHeight: Int,
        totalHeight: Int,
        accent: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        if (maxScroll > 0) {
            scrollTrackX = trackX
            scrollTrackTop = top
            scrollTrackHeight = listHeight
            scrollThumbHeight = max(18, (listHeight.toDouble() * listHeight / totalHeight).toInt()).coerceAtMost(listHeight)
            val thumbY = top + ((listHeight - scrollThumbHeight) * (visualScroll / maxScroll)).roundToInt()
            val trackHover = isInside(mouseX, mouseY, trackX - 2, top, 7, listHeight)
            graphics.fill(trackX, top, trackX + 3, bottom, 0x44000000)
            val col = when {
                draggingScrollbar -> accent
                trackHover -> 0xCC7B92BA.toInt()
                else -> 0x885C6E90.toInt()
            }
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + scrollThumbHeight, col)
        } else {
            scrollTrackHeight = 0
        }
    }

    private fun startEditingField(username: String, mode: SocialEditMode, switchToDm: Boolean) {
        if (switchToDm) {
            selectedFriendName = username
            SocialManager.ensureDmTabOpen(username)
            if (activeSocialTab == SocialSubTab.GUILD) activeSocialTab = SocialSubTab.FRIENDS
        }
        editingNoteTarget = username
        editingFieldMode = mode
        noteEditBox?.let { box ->
            box.setMaxLength(if (mode == SocialEditMode.NICKNAME) 20 else 80)
            box.setHint(
                Component.literal(
                    if (mode == SocialEditMode.NICKNAME) "Nickname (e.g. Xico)..." else "Personal note (e.g. M7 Tank)...",
                ),
            )
            box.value = if (mode == SocialEditMode.NICKNAME) SocialManager.nicknameFor(username) else SocialManager.noteFor(username)
            box.visible = true
            setFocused(box)
        }
    }

    private fun commitNoteEdit() {
        val target = editingNoteTarget ?: return
        val raw = noteEditBox?.value.orEmpty()
        when (editingFieldMode) {
            SocialEditMode.NICKNAME -> SocialManager.setNickname(target, raw)
            SocialEditMode.NOTE -> SocialManager.setNote(target, raw)
        }
        editingNoteTarget = null
        noteEditBox?.visible = false
    }

    private fun drawCornerBadge(graphics: GuiGraphicsExtractor, tabRightX: Int, tabTopY: Int, count: Int) {
        if (count <= 0) return
        val label = if (count > 9) "9+" else "$count"
        val bw = (font.width(label) + 4).coerceAtLeast(10)
        val bh = 9
        val bx = tabRightX - 3
        val by = tabTopY - 4
        graphics.fill(bx, by, bx + bw, by + bh, 0xFFE63946.toInt())
        graphics.outline(bx, by, bw, bh, 0xFFFF9AA2.toInt())
        graphics.text(font, label, bx + (bw - font.width(label) + 1) / 2, by + 1, 0xFFFFFFFF.toInt(), false)
    }

    private fun renderFriendChatPane(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        isModern: Boolean,
        mouseX: Int,
        mouseY: Int,
    ) {
        val w = right - left
        var headerTop = top

        // ─── Steam-Style Persistent Open DM Tabs Bar ([ ● aocos_ × ] [ ● Meow × ]) ─
        val openTabs = SocialManager.openDmTabs()
        if (openTabs.isNotEmpty()) {
            val tabH = 15
            val tabGap = 2
            val maxTabW = ((w - tabGap * (openTabs.size - 1)) / openTabs.size).coerceIn(38, 92)
            var tx = left
            for (tabName in openTabs) {
                val tabW = minOf(maxTabW, (right - tx))
                if (tabW < 28) break
                val isActive = tabName.equals(selectedFriendName, ignoreCase = true)
                val tabUnread = SocialManager.unreadDmCount(tabName)
                val tabFriend = SocialManager.findPlayer(tabName)
                val tabDot = tabFriend?.presence?.dotColor ?: SocialPresence.ONLINE.dotColor

                val closeW = 10
                val closeX = tx + tabW - closeW - 1
                val tabHover = isInside(mouseX, mouseY, tx, headerTop, tabW, tabH)
                val closeHover = isInside(mouseX, mouseY, closeX, headerTop, closeW, tabH)

                val tabBg = when {
                    isActive -> if (isModern) 0x8824364E.toInt() else 0xFF212D42.toInt()
                    tabHover -> if (isModern) 0x661C283B else 0xFF1A2233.toInt()
                    else -> if (isModern) 0x4410141F else 0xFF121723.toInt()
                }
                graphics.fill(tx, headerTop, tx + tabW, headerTop + tabH, tabBg)
                graphics.outline(tx, headerTop, tabW, tabH, if (isActive) 0xFF55FFAA.toInt() else 0x553A4864)
                if (isActive) {
                    graphics.fill(tx + 1, headerTop + 1, tx + tabW - 1, headerTop + 2, 0xFF55FFAA.toInt())
                }

                // Presence dot
                graphics.fill(tx + 4, headerTop + 6, tx + 7, headerTop + 9, tabDot)

                // Unread mini count before ×
                val unreadStr = if (tabUnread > 0) (if (tabUnread > 9) "9+" else "$tabUnread") else ""
                val unreadW = if (unreadStr.isNotEmpty()) font.width(unreadStr) + 5 else 0
                val nameMaxW = (tabW - 10 - closeW - unreadW - 2).coerceAtLeast(12)
                val nameColor = if (isActive) 0xFFFFFFFF.toInt() else (tabFriend?.nameColor ?: 0xFFB8C4DA.toInt())
                graphics.text(font, trimToWidth(tabName, nameMaxW), tx + 9, headerTop + 4, nameColor, false)

                if (unreadStr.isNotEmpty()) {
                    val ux = closeX - unreadW + 1
                    graphics.fill(ux, headerTop + 3, ux + unreadW - 2, headerTop + 12, 0xFFE63946.toInt())
                    graphics.text(font, unreadStr, ux + 2, headerTop + 4, 0xFFFFFFFF.toInt(), false)
                }

                graphics.text(font, "×", closeX + 2, headerTop + 4, if (closeHover) 0xFFFF5F5F.toInt() else 0xFF8C96AA.toInt(), false)

                clickRegions += ClickRegion(closeX, headerTop, closeW + 1, tabH) {
                    val next = SocialManager.closeDmTab(tabName)
                    if (tabName.equals(selectedFriendName, ignoreCase = true)) {
                        selectedFriendName = next
                        socialChatScrollOffset = 0
                        pendingRemoveFriendName = null
                    }
                }
                clickRegions += ClickRegion(tx, headerTop, (closeX - tx).coerceAtLeast(10), tabH) {
                    selectedFriendName = tabName
                    SocialManager.markDmRead(tabName)
                    socialChatScrollOffset = 0
                    pendingRemoveFriendName = null
                }

                tx += tabW + tabGap
            }
            headerTop += tabH + 2
        }

        val targetName = selectedFriendName
        if (targetName.isNullOrBlank()) {
            socialChatBox?.visible = false
            graphics.text(font, "Select a friend to chat or invite.", left + 6, headerTop + 10, 0xFF98A6BE.toInt(), false)
            return
        }

        val friend = SocialManager.findPlayer(targetName)
        val nameColor = friend?.nameColor ?: 0xFF5CE1FF.toInt()
        val locText = when {
            friend == null -> "Online"
            friend.presence == SocialPresence.OFFLINE -> SocialManager.formatOfflineAgo(friend.lastSeenOnlineMs)
            else -> friend.location
        }
        val friendsForCompact = friend?.friendsForText?.let { SocialManager.formatCompactDuration(it) }.orEmpty()
        val friendsForSuffix = if (friendsForCompact.isNotBlank()) " • Friends $friendsForCompact" else ""
        val dotColor = friend?.presence?.dotColor ?: SocialPresence.ONLINE.dotColor
        val displayHeaderName = targetName

        // Header: Player head + Name (Nickname) + Status + ★ Favorite + Quick Action Buttons
        val nick = SocialManager.nicknameFor(targetName)
        val note = SocialManager.noteFor(targetName)
        val isEditingThisTarget = editingNoteTarget.equals(targetName, ignoreCase = true)
        val headerH = if (isEditingThisTarget) 56 else 38
        graphics.fill(left, headerTop, right, headerTop + headerH, if (isModern) 0x55141A26 else 0xFF181F2E.toInt())
        graphics.fill(left, headerTop + headerH, right, headerTop + headerH + 1, 0x663A4864)

        graphics.fakeItem(SocialManager.playerHead(targetName), left + 4, headerTop + 3)
        graphics.fill(left + 16, headerTop + 14, left + 21, headerTop + 19, 0xFF0A0D14.toInt())
        graphics.fill(left + 17, headerTop + 15, left + 20, headerTop + 18, dotColor)
        val nameLineMaxW = (w - 44).coerceAtLeast(30)
        val trimmedHdrName = trimToWidth(displayHeaderName, nameLineMaxW)
        graphics.text(font, trimmedHdrName, left + 24, headerTop + 3, nameColor, true)
        if (nick.isNotBlank()) {
            val nickX = left + 24 + font.width(trimmedHdrName)
            val nickRem = (right - 18 - nickX)
            if (nickRem >= 18) {
                graphics.text(font, trimToWidth(" ($nick)", nickRem), nickX, headerTop + 3, 0xFF9AA7BE.toInt(), false)
            }
        }
        graphics.text(font, trimToWidth(locText + friendsForSuffix, w - 30), left + 24, headerTop + 13, 0xFF98A6BE.toInt(), false)

        // Clickable ★ Favorite star top-right of chat header
        val fav = SocialManager.isFavorite(targetName)
        val starX = right - 15
        val starY = headerTop + 2
        val starHover = isInside(mouseX, mouseY, starX - 2, starY - 1, 14, 12)
        graphics.text(font, "★", starX, starY, if (fav) 0xFFFFD155.toInt() else if (starHover) 0xFFE2ECFF.toInt() else 0xFF55627A.toInt(), true)
        clickRegions += ClickRegion(starX - 2, starY - 1, 14, 12) {
            SocialManager.toggleFavorite(targetName)
        }

        // Action pills row (compact so Party | Visit | PV | Nick | Note | Remove all fit cleanly!)
        val actY = headerTop + 23
        var ax = left + 4
        ax = drawSocialActionPill(graphics, ax, actY, "Party", 0xFF5CE1FF.toInt(), mouseX, mouseY) {
            SocialManager.sendPartyInvite(targetName)
        } + 2
        ax = drawSocialActionPill(graphics, ax, actY, "Visit", 0xFF55FF7F.toInt(), mouseX, mouseY) {
            SocialManager.sendVisit(targetName)
        } + 2
        ax = drawSocialActionPill(graphics, ax, actY, "PV", 0xFFD49BFF.toInt(), mouseX, mouseY) {
            SocialManager.sendProfileView(targetName)
        } + 2
        ax = drawSocialActionPill(graphics, ax, actY, "Nick", 0xFF9CD8FF.toInt(), mouseX, mouseY) {
            if (isEditingThisTarget && editingFieldMode == SocialEditMode.NICKNAME) {
                commitNoteEdit()
            } else {
                startEditingField(targetName, SocialEditMode.NICKNAME, switchToDm = false)
            }
        } + 2
        val noteBtnLabel = if (note.isNotBlank()) "Note*" else "Note"
        val noteBtnStartX = ax
        val noteBtnEndX = drawSocialActionPill(
            graphics,
            ax,
            actY,
            noteBtnLabel,
            if (note.isNotBlank()) 0xFFFFD155.toInt() else 0xFFD0C498.toInt(),
            mouseX,
            mouseY,
        ) {
            if (isEditingThisTarget && editingFieldMode == SocialEditMode.NOTE) {
                commitNoteEdit()
            } else {
                startEditingField(targetName, SocialEditMode.NOTE, switchToDm = false)
            }
        }
        if (note.isNotBlank() && isInside(mouseX, mouseY, noteBtnStartX, actY, noteBtnEndX - noteBtnStartX, 13)) {
            pendingTooltip = listOf(
                Component.literal("Personal Note").withStyle(ChatFormatting.GOLD),
                Component.literal(note).withStyle(ChatFormatting.WHITE),
                Component.literal("Click to edit").withStyle(ChatFormatting.DARK_GRAY),
            )
        }
        ax = noteBtnEndX + 2

        val now = System.currentTimeMillis()
        val confirming = pendingRemoveFriendName.equals(targetName, ignoreCase = true) && now < pendingRemoveUntilMs
        val remLabel = if (confirming) "Confirm?" else "Remove"
        drawSocialActionPill(graphics, ax, actY, remLabel, 0xFFFF5F5F.toInt(), mouseX, mouseY) {
            if (confirming) {
                SocialManager.sendRemoveFriend(targetName)
                val next = SocialManager.closeDmTab(targetName)
                selectedFriendName = next
                pendingRemoveFriendName = null
            } else {
                pendingRemoveFriendName = targetName
                pendingRemoveUntilMs = System.currentTimeMillis() + 4_000L
            }
        }

        if (isEditingThisTarget) {
            val editY = headerTop + 39
            val saveW = font.width("Save") + 8
            val cancelW = 14
            val boxW = (w - saveW - cancelW - 14).coerceAtLeast(50)
            noteEditBox?.let { box ->
                box.visible = true
                placeWidget(box, left + 4, editY, boxW, 15)
            }
            val saveX = left + 4 + boxW + 3
            val saveHover = isInside(mouseX, mouseY, saveX, editY, saveW, 15)
            graphics.fill(saveX, editY, saveX + saveW, editY + 15, if (saveHover) 0xFF285C42.toInt() else 0xFF1D4030.toInt())
            graphics.outline(saveX, editY, saveW, 15, 0xFF55FFAA.toInt())
            graphics.text(font, "Save", saveX + 4, editY + 3, 0xFFFFFFFF.toInt(), false)
            clickRegions += ClickRegion(saveX, editY, saveW, 15) { commitNoteEdit() }

            val cancelX = saveX + saveW + 3
            val cancelHover = isInside(mouseX, mouseY, cancelX, editY, cancelW, 15)
            graphics.fill(cancelX, editY, cancelX + cancelW, editY + 15, if (cancelHover) 0xFF4A252A.toInt() else 0xFF281A20.toInt())
            graphics.outline(cancelX, editY, cancelW, 15, 0xFFFF5F5F.toInt())
            graphics.text(font, "×", cancelX + 4, editY + 3, 0xFFFFB0B0.toInt(), false)
            clickRegions += ClickRegion(cancelX, editY, cancelW, 15) {
                editingNoteTarget = null
                noteEditBox?.visible = false
            }
        } else {
            noteEditBox?.visible = false
        }

        // Message History Feed
        val inputH = 18
        val feedTop = headerTop + headerH + 4
        val feedBottom = bottom - inputH - 5
        val isOffline = friend?.presence == SocialPresence.OFFLINE
        renderChatFeed(
            graphics = graphics,
            messages = SocialManager.dmHistoryFor(targetName),
            emptyHint = if (isOffline) "⚠ $targetName is currently offline" else "DM $targetName below — Enter sends /msg",
            left = left,
            top = feedTop,
            right = right,
            bottom = feedBottom,
            isModern = isModern,
        )

        // Bottom Steam-style Message Input + ☺ Emoji Picker + Send Button
        val inputHint = if (isOffline) "⚠ $targetName is offline..." else "Message $targetName..."
        positionSocialChatInput(graphics, left, bottom - inputH, right, inputH, inputHint, mouseX, mouseY)
    }

    private fun renderGuildChatPane(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        isModern: Boolean,
        mouseX: Int,
        mouseY: Int,
    ) {
        val w = right - left
        val guildTitle = if (SocialManager.guildName.isNotBlank()) {
            "Guild Chat — ${SocialManager.guildName}"
        } else {
            "Guild Chat"
        }
        val selectedMember = selectedGuildMemberName
        val memberNick = selectedMember?.let { SocialManager.nicknameFor(it) }.orEmpty()
        val memberNote = selectedMember?.let { SocialManager.noteFor(it) }.orEmpty()
        val isEditingGuildTarget = selectedMember != null && editingNoteTarget.equals(selectedMember, ignoreCase = true)
        val headerH = when {
            selectedMember == null -> 18
            isEditingGuildTarget -> 52
            else -> 34
        }

        graphics.fill(left, top, right, top + headerH, if (isModern) 0x55141A26 else 0xFF181F2E.toInt())
        graphics.fill(left, top + headerH, right, top + headerH + 1, 0x663A4864)
        graphics.text(font, trimToWidth(guildTitle, w - 8), left + 5, top + 5, 0xFF5CE1FF.toInt(), true)

        if (selectedMember != null) {
            val rowY = top + 18
            val labelBase = if (memberNick.isNotBlank()) "$selectedMember ($memberNick)" else selectedMember
            val label = trimToWidth(labelBase, (w - 155).coerceAtLeast(30))
            graphics.text(font, label, left + 5, rowY + 2, 0xFFE2ECFF.toInt(), false)
            var ax = left + font.width(label) + 6
            ax = drawSocialActionPill(graphics, ax, rowY, "DM", 0xFF55FFAA.toInt(), mouseX, mouseY) {
                selectedFriendName = selectedMember
                SocialManager.markDmRead(selectedMember)
                activeSocialTab = SocialSubTab.FRIENDS
                socialChatScrollOffset = 0
            } + 2
            ax = drawSocialActionPill(graphics, ax, rowY, "Party", 0xFF5CE1FF.toInt(), mouseX, mouseY) {
                SocialManager.sendPartyInvite(selectedMember)
            } + 2
            ax = drawSocialActionPill(graphics, ax, rowY, "PV", 0xFFD49BFF.toInt(), mouseX, mouseY) {
                SocialManager.sendProfileView(selectedMember)
            } + 2
            ax = drawSocialActionPill(graphics, ax, rowY, "Nick", 0xFF9CD8FF.toInt(), mouseX, mouseY) {
                if (isEditingGuildTarget && editingFieldMode == SocialEditMode.NICKNAME) commitNoteEdit()
                else startEditingField(selectedMember, SocialEditMode.NICKNAME, switchToDm = false)
            } + 2
            val gNoteLabel = if (memberNote.isNotBlank()) "Note*" else "Note"
            val gNoteStart = ax
            val gNoteEnd = drawSocialActionPill(
                graphics,
                ax,
                rowY,
                gNoteLabel,
                if (memberNote.isNotBlank()) 0xFFFFD155.toInt() else 0xFFD0C498.toInt(),
                mouseX,
                mouseY,
            ) {
                if (isEditingGuildTarget && editingFieldMode == SocialEditMode.NOTE) commitNoteEdit()
                else startEditingField(selectedMember, SocialEditMode.NOTE, switchToDm = false)
            }
            if (memberNote.isNotBlank() && isInside(mouseX, mouseY, gNoteStart, rowY, gNoteEnd - gNoteStart, 13)) {
                pendingTooltip = listOf(
                    Component.literal("Personal Note").withStyle(ChatFormatting.GOLD),
                    Component.literal(memberNote).withStyle(ChatFormatting.WHITE),
                    Component.literal("Click to edit").withStyle(ChatFormatting.DARK_GRAY),
                )
            }

            if (isEditingGuildTarget) {
                val editY = top + 34
                val saveW = font.width("Save") + 8
                val cancelW = 14
                val boxW = (w - saveW - cancelW - 14).coerceAtLeast(50)
                noteEditBox?.let { box ->
                    box.visible = true
                    box.x = left + 4
                    box.y = editY
                    box.width = boxW
                }
                val saveX = left + 4 + boxW + 3
                val saveHover = isInside(mouseX, mouseY, saveX, editY, saveW, 15)
                graphics.fill(saveX, editY, saveX + saveW, editY + 15, if (saveHover) 0xFF285C42.toInt() else 0xFF1D4030.toInt())
                graphics.outline(saveX, editY, saveW, 15, 0xFF55FFAA.toInt())
                graphics.text(font, "Save", saveX + 4, editY + 3, 0xFFFFFFFF.toInt(), false)
                clickRegions += ClickRegion(saveX, editY, saveW, 15) { commitNoteEdit() }

                val cancelX = saveX + saveW + 3
                val cancelHover = isInside(mouseX, mouseY, cancelX, editY, cancelW, 15)
                graphics.fill(cancelX, editY, cancelX + cancelW, editY + 15, if (cancelHover) 0xFF4A252A.toInt() else 0xFF281A20.toInt())
                graphics.outline(cancelX, editY, cancelW, 15, 0xFFFF5F5F.toInt())
                graphics.text(font, "×", cancelX + 4, editY + 3, 0xFFFFB0B0.toInt(), false)
                clickRegions += ClickRegion(cancelX, editY, cancelW, 15) {
                    editingNoteTarget = null
                    noteEditBox?.visible = false
                }
            } else {
                noteEditBox?.visible = false
            }
        } else {
            noteEditBox?.visible = false
        }

        val inputH = 18
        val feedTop = top + headerH + 4
        val feedBottom = bottom - inputH - 5
        renderChatFeed(
            graphics = graphics,
            messages = SocialManager.guildMessages(),
            emptyHint = "Live Guild Chat — Enter sends /gc",
            left = left,
            top = feedTop,
            right = right,
            bottom = feedBottom,
            isModern = isModern,
        )

        positionSocialChatInput(graphics, left, bottom - inputH, right, inputH, "Message Guild Chat...", mouseX, mouseY)
    }

    private fun renderChatFeed(
        graphics: GuiGraphicsExtractor,
        messages: List<SocialChatMessage>,
        emptyHint: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        isModern: Boolean,
    ) {
        socialChatPaneLeft = left
        socialChatPaneTop = top
        socialChatPaneRight = right
        socialChatPaneBottom = bottom

        val feedH = (bottom - top).coerceAtLeast(20)
        val feedW = (right - left).coerceAtLeast(60)

        if (messages.isEmpty()) {
            socialChatMaxScroll = 0
            socialChatScrollOffset = 0
            graphics.text(font, trimToWidth(emptyHint, feedW - 8), left + 4, top + 6, 0xFF7B879E.toInt(), false)
            return
        }

        // Pre-wrap lines for clean bubble heights
        val wrapped = messages.map { msg ->
            val header = "${msg.timestamp} ${msg.sender}"
            val bodyLines = font.split(Component.literal(msg.content), (feedW - 14).coerceAtLeast(40))
            Triple(msg, header, bodyLines)
        }
        val lineH = font.lineHeight + 1
        val totalH = wrapped.sumOf { (msg, _, bodyLines) ->
            val bh = if (msg.isSystemNotice) 4 + bodyLines.size * lineH + 4 else 12 + bodyLines.size * lineH + 2
            bh + 4
        }
        socialChatMaxScroll = max(0, totalH - feedH)
        socialChatScrollOffset = socialChatScrollOffset.coerceIn(0, socialChatMaxScroll)

        // Anchor to bottom (offset 0 = latest messages visible!)
        val baseScroll = (totalH - feedH - socialChatScrollOffset).coerceAtLeast(0)

        graphics.enableScissor(left, top, right, bottom)
        var cy = top - baseScroll

        for ((msg, header, bodyLines) in wrapped) {
            val bubbleH = if (msg.isSystemNotice) 4 + bodyLines.size * lineH + 4 else 12 + bodyLines.size * lineH + 2
            if (cy + bubbleH >= top && cy <= bottom) {
                if (msg.isSystemNotice) {
                    graphics.fill(left + 2, cy, right - 2, cy + bubbleH, if (isModern) 0x664A161C else 0xFF341419.toInt())
                    graphics.fill(left + 2, cy, left + 4, cy + bubbleH, 0xFFFF5F5F.toInt())
                    var ly = cy + 3
                    for ((idx, seq) in bodyLines.withIndex()) {
                        if (idx == 0) {
                            graphics.text(font, "⚠ ", left + 7, ly, 0xFFFF7A7A.toInt(), false)
                            graphics.text(font, seq, left + 7 + font.width("⚠ "), ly, 0xFFFFB0B0.toInt(), false)
                        } else {
                            graphics.text(font, seq, left + 7, ly, 0xFFFFB0B0.toInt(), false)
                        }
                        ly += lineH
                    }
                } else {
                    val bubbleBg = when {
                        msg.mentionsMe -> if (isModern) 0x664A3912 else 0xFF332810.toInt()
                        msg.fromSelf -> if (isModern) 0x5518362B else 0xFF172D25.toInt()
                        else -> if (isModern) 0x55171F30 else 0xFF192030.toInt()
                    }
                    val stripeColor = if (msg.mentionsMe) 0xFFFFD155.toInt() else msg.senderColor
                    val headerText = if (msg.mentionsMe) "$header  [@]" else header
                    graphics.fill(left + 2, cy, right - 2, cy + bubbleH, bubbleBg)
                    graphics.fill(left + 2, cy, left + 4, cy + bubbleH, stripeColor)
                    graphics.text(font, trimToWidth(headerText, feedW - 12), left + 7, cy + 2, stripeColor, false)
                    var ly = cy + 12
                    for (seq in bodyLines) {
                        graphics.text(font, seq, left + 7, ly, 0xFFE6ECF8.toInt(), false)
                        ly += lineH
                    }
                }
            }
            cy += bubbleH + 4
        }

        graphics.disableScissor()
    }

    private fun positionSocialChatInput(
        graphics: GuiGraphicsExtractor,
        left: Int,
        y: Int,
        right: Int,
        h: Int,
        hint: String,
        mouseX: Int,
        mouseY: Int,
    ) {
        socialInputLeft = left
        socialInputTop = y
        socialInputRight = right

        val sendLabel = "Send"
        val sendW = font.width(sendLabel) + 10
        val emojiW = 18
        val boxW = (right - left - sendW - emojiW - 6).coerceAtLeast(45)

        socialChatBox?.let { box ->
            box.visible = true
            placeWidget(box, left, y, boxW, h)
            box.setHint(Component.literal(hint))
        }

        // ☺ Emoji Picker toggle button
        val emojiX = left + boxW + 3
        val emojiHover = isInside(mouseX, mouseY, emojiX, y, emojiW, h)
        val emojiBg = when {
            emojiPickerOpen -> 0xFF334B6B.toInt()
            emojiHover -> 0xFF283750.toInt()
            else -> 0xFF161D2C.toInt()
        }
        graphics.fill(emojiX, y, emojiX + emojiW, y + h, emojiBg)
        graphics.outline(emojiX, y, emojiW, h, if (emojiPickerOpen || emojiHover) 0xFFFFD155.toInt() else 0xFF3B4B6B.toInt())
        graphics.text(font, "☺", emojiX + (emojiW - font.width("☺")) / 2, y + (h - font.lineHeight) / 2, 0xFFFFDF7A.toInt(), false)
        clickRegions += ClickRegion(emojiX, y, emojiW, h) {
            emojiPickerOpen = !emojiPickerOpen
            contextMenuTarget = null
        }

        val sendX = emojiX + emojiW + 3
        val hover = isInside(mouseX, mouseY, sendX, y, sendW, h)
        graphics.fill(sendX, y, sendX + sendW, y + h, if (hover) 0xFF285C42.toInt() else 0xFF1D4030.toInt())
        graphics.outline(sendX, y, sendW, h, 0xFF55FFAA.toInt())
        graphics.text(font, sendLabel, sendX + 5, y + (h - font.lineHeight) / 2, 0xFFFFFFFF.toInt(), false)
        clickRegions += ClickRegion(sendX, y, sendW, h) {
            emojiPickerOpen = false
            sendActiveSocialMessage()
        }
    }

    private fun insertEmojiIntoChat(entry: EmojiEntry, replaceShortcode: Boolean) {
        val box = socialChatBox ?: return
        val cur = box.value
        val next = if (replaceShortcode) {
            val token = SocialEmojis.extractTrailingShortcode(cur)
            if (token != null) {
                cur.dropLast(token.length) + entry.insertText + " "
            } else {
                cur + entry.insertText + " "
            }
        } else {
            val sep = if (cur.isNotEmpty() && !cur.endsWith(" ")) " " else ""
            cur + sep + entry.insertText + " "
        }
        box.value = next.take(180)
        setFocused(box)
        emojiSuggestIndex = 0
    }

    /**
     * Draws a shortcode like ":fire:" split across two draw calls so RFU's FontMixin
     * renders the sprite ONLY in the preview slot and keeps the readable text label intact!
     */
    private fun drawRawShortcodeLabel(
        graphics: GuiGraphicsExtractor,
        code: String,
        x: Int,
        y: Int,
        maxWidth: Int,
        color: Int,
    ) {
        val trimmed = trimToWidth(code, maxWidth)
        if (trimmed.length >= 2 && trimmed.startsWith(":")) {
            val colonW = font.width(":")
            graphics.text(font, ":", x, y, color, false)
            graphics.text(font, trimmed.substring(1), x + colonW, y, color, false)
        } else {
            graphics.text(font, trimmed, x, y, color, false)
        }
    }

    private fun renderEmojiOverlay(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val chatBox = socialChatBox ?: return
        val paneW = (socialInputRight - socialInputLeft).coerceAtLeast(160)

        // 1. Floating Emoji Picker (when user clicked ☺ button)
        if (emojiPickerOpen) {
            val rfuList = SocialEmojis.rfuEmojis()
            val popW = minOf(paneW, 212).coerceAtLeast(164)
            val popH = 122
            val px = (socialInputRight - popW).coerceAtLeast(panelX + sidebarWidth + 6)
            val py = (socialInputTop - popH - 3).coerceAtLeast(panelY + headerHeight + 4)
            emojiPopupBounds = intArrayOf(px, py, popW, popH)

            graphics.fill(px + 2, py + 2, px + popW + 2, py + popH + 2, 0x88000000.toInt())
            graphics.fill(px, py, px + popW, py + popH, 0xF5121723.toInt())
            graphics.outline(px, py, popW, popH, 0xFF4A5D82.toInt())

            // Category header tabs: RFU | Hypixel
            val tabY = py + 4
            val rfuTabLabel = if (rfuList.isNotEmpty()) "RFU (${rfuList.size})" else "RFU"
            val tab1W = font.width(rfuTabLabel) + 10
            val tab2W = font.width("Hypixel") + 10
            val t1Active = !emojiPickerHypixelTab
            val t2Active = emojiPickerHypixelTab

            graphics.fill(px + 5, tabY, px + 5 + tab1W, tabY + 13, if (t1Active) 0xFF284163.toInt() else 0xFF171E2E.toInt())
            graphics.outline(px + 5, tabY, tab1W, 13, if (t1Active) 0xFFFFD155.toInt() else 0xFF33415C.toInt())
            graphics.text(font, rfuTabLabel, px + 10, tabY + 3, if (t1Active) 0xFFFFE79A.toInt() else 0xFF98A6BE.toInt(), false)
            emojiPopupRegions += ClickRegion(px + 5, tabY, tab1W, 13) {
                emojiPickerHypixelTab = false
                emojiPickerScrollRow = 0
            }

            val tab2X = px + 9 + tab1W
            graphics.fill(tab2X, tabY, tab2X + tab2W, tabY + 13, if (t2Active) 0xFF284163.toInt() else 0xFF171E2E.toInt())
            graphics.outline(tab2X, tabY, tab2W, 13, if (t2Active) 0xFF55FFAA.toInt() else 0xFF33415C.toInt())
            graphics.text(font, "Hypixel", tab2X + 5, tabY + 3, if (t2Active) 0xFF8CFFCA.toInt() else 0xFF98A6BE.toInt(), false)
            emojiPopupRegions += ClickRegion(tab2X, tabY, tab2W, 13) {
                emojiPickerHypixelTab = true
                emojiPickerScrollRow = 0
            }

            val closeX = px + popW - 14
            val closeHov = isInside(mouseX, mouseY, closeX, tabY, 10, 13)
            graphics.text(font, "×", closeX + 2, tabY + 3, if (closeHov) 0xFFFF5F5F.toInt() else 0xFF8C96AA.toInt(), false)
            emojiPopupRegions += ClickRegion(closeX, tabY, 12, 13) { emojiPickerOpen = false }

            val gridTop = tabY + 17
            val gridBottom = py + popH - 4
            if (!emojiPickerHypixelTab) {
                if (rfuList.isEmpty()) {
                    emojiPickerMaxScrollRow = 0
                    val msg = "Install RiccioFishingUtils (RFU) to use RFU emotes here! Use the Hypixel tab meanwhile."
                    var my = gridTop + 4
                    for (seq in font.split(Component.literal(msg), popW - 14)) {
                        graphics.text(font, seq, px + 7, my, 0xFF98A6BE.toInt(), false)
                        my += font.lineHeight + 2
                    }
                } else {
                    // Scrollable 8-column RFU pixel-art sprite grid!
                    val cols = 8
                    val visibleRows = 4
                    val totalRows = (rfuList.size + cols - 1) / cols
                    emojiPickerMaxScrollRow = (totalRows - visibleRows).coerceAtLeast(0)
                    emojiPickerScrollRow = emojiPickerScrollRow.coerceIn(0, emojiPickerMaxScrollRow)
                    val sbReserve = if (emojiPickerMaxScrollRow > 0) 5 else 0
                    val cellW = (popW - 10 - sbReserve) / cols
                    val cellH = 22
                    val startIdx = emojiPickerScrollRow * cols
                    val endIdx = minOf(rfuList.size, startIdx + cols * visibleRows)
                    for (idx in startIdx until endIdx) {
                        val entry = rfuList[idx]
                        val rel = idx - startIdx
                        val col = rel % cols
                        val row = rel / cols
                        val cx = px + 5 + col * cellW
                        val cy = gridTop + row * cellH
                        if (cy + cellH > gridBottom + 2) break
                        val hov = isInside(mouseX, mouseY, cx, cy, cellW - 1, cellH - 1)
                        if (hov) {
                            graphics.fill(cx, cy, cx + cellW - 1, cy + cellH - 1, 0xFF2A3B58.toInt())
                            graphics.outline(cx, cy, cellW - 1, cellH - 1, 0xFFFFD155.toInt())
                            pendingTooltip = listOf(
                                Component.literal(entry.displayName).withStyle(ChatFormatting.YELLOW),
                                Component.literal("Alias: ${entry.alias}").withStyle(ChatFormatting.GRAY),
                            )
                        }
                        val dw = font.width(entry.display)
                        graphics.text(font, entry.display, cx + (cellW - 1 - dw) / 2, cy + (cellH - 1 - font.lineHeight) / 2, 0xFFFFFFFF.toInt(), false)
                        emojiPopupRegions += ClickRegion(cx, cy, cellW - 1, cellH - 1) {
                            insertEmojiIntoChat(entry, replaceShortcode = false)
                        }
                    }
                    // Compact scroll indicator bar
                    if (emojiPickerMaxScrollRow > 0) {
                        val trackH = (gridBottom - gridTop).coerceAtLeast(16)
                        val thumbH = max(12, (trackH * visibleRows) / totalRows)
                        val thumbY = gridTop + ((trackH - thumbH) * emojiPickerScrollRow) / emojiPickerMaxScrollRow
                        graphics.fill(px + popW - 5, gridTop, px + popW - 3, gridBottom, 0x44000000)
                        graphics.fill(px + popW - 5, thumbY, px + popW - 3, thumbY + thumbH, 0xCCFFD155.toInt())
                    }
                }
            } else {
                // Scrollable 2-column Hypixel Emote grid (all 28 official Hypixel chat emotes!)
                val list = SocialEmojis.hypixelEmojis
                val cols = 2
                val visibleRows = 6
                val totalRows = (list.size + cols - 1) / cols
                emojiPickerMaxScrollRow = (totalRows - visibleRows).coerceAtLeast(0)
                emojiPickerScrollRow = emojiPickerScrollRow.coerceIn(0, emojiPickerMaxScrollRow)
                val sbReserve = if (emojiPickerMaxScrollRow > 0) 5 else 0
                val cellW = (popW - 12 - sbReserve) / cols
                val cellH = 15
                val startIdx = emojiPickerScrollRow * cols
                val endIdx = minOf(list.size, startIdx + cols * visibleRows)
                for (idx in startIdx until endIdx) {
                    val entry = list[idx]
                    val rel = idx - startIdx
                    val col = rel % cols
                    val row = rel / cols
                    val cx = px + 5 + col * (cellW + 2)
                    val cy = gridTop + row * cellH
                    if (cy + cellH > gridBottom + 2) break
                    val hov = isInside(mouseX, mouseY, cx, cy, cellW, cellH - 1)
                    graphics.fill(cx, cy, cx + cellW, cy + cellH - 1, if (hov) 0xFF283B58.toInt() else 0xFF171E2D.toInt())
                    if (hov) {
                        graphics.outline(cx, cy, cellW, cellH - 1, 0xFF55FFAA.toInt())
                        pendingTooltip = listOf(Component.literal("${entry.display}  —  ${entry.displayName}").withStyle(ChatFormatting.AQUA))
                    }
                    val prev = trimToWidth(entry.display, 26)
                    graphics.text(font, prev, cx + 3, cy + 3, 0xFFFFFFFF.toInt(), false)
                    val lblX = cx + 5 + font.width(prev)
                    drawRawShortcodeLabel(
                        graphics,
                        entry.code,
                        lblX,
                        cy + 3,
                        (cx + cellW - lblX - 2).coerceAtLeast(16),
                        if (hov) 0xFFFFFFFF.toInt() else 0xFFB8C6DE.toInt(),
                    )
                    emojiPopupRegions += ClickRegion(cx, cy, cellW, cellH - 1) {
                        insertEmojiIntoChat(entry, replaceShortcode = false)
                    }
                }
                if (emojiPickerMaxScrollRow > 0) {
                    val trackH = (gridBottom - gridTop).coerceAtLeast(16)
                    val thumbH = max(12, (trackH * visibleRows) / totalRows)
                    val thumbY = gridTop + ((trackH - thumbH) * emojiPickerScrollRow) / emojiPickerMaxScrollRow
                    graphics.fill(px + popW - 5, gridTop, px + popW - 3, gridBottom, 0x44000000)
                    graphics.fill(px + popW - 5, thumbY, px + popW - 3, thumbY + thumbH, 0xCC55FFAA.toInt())
                }
            }
            return
        }

        // 2. Live :shortcode Autocomplete & Preview when typing `:something` in the Social chat box!
        if (!chatBox.isFocused) return
        val token = SocialEmojis.extractTrailingShortcode(chatBox.value) ?: return
        val matches = SocialEmojis.suggest(token, limit = 6)
        if (matches.isEmpty()) return
        emojiSuggestIndex = emojiSuggestIndex.coerceIn(0, matches.lastIndex)

        val rowH = 15
        val popW = minOf(paneW, 192).coerceAtLeast(134)
        val popH = matches.size * rowH + 14
        val px = socialInputLeft
        val py = (socialInputTop - popH - 3).coerceAtLeast(panelY + headerHeight + 4)
        emojiPopupBounds = intArrayOf(px, py, popW, popH)

        graphics.fill(px + 2, py + 2, px + popW + 2, py + popH + 2, 0x88000000.toInt())
        graphics.fill(px, py, px + popW, py + popH, 0xF5121723.toInt())
        graphics.outline(px, py, popW, popH, 0xFF4B5E82.toInt())
        graphics.text(font, "Tab / Click to insert", px + 5, py + 3, 0xFF7B879E.toInt(), false)

        var ry = py + 13
        for ((idx, entry) in matches.withIndex()) {
            val hov = isInside(mouseX, mouseY, px + 2, ry, popW - 4, rowH)
            val active = hov || idx == emojiSuggestIndex
            if (active) {
                graphics.fill(px + 2, ry, px + popW - 2, ry + rowH, 0xFF263854.toInt())
            }
            graphics.text(font, entry.display, px + 6, ry + 3, 0xFFFFFFFF.toInt(), false)
            val codeX = px + 22 + (font.width(entry.display) - 10).coerceAtLeast(0)
            val tag = if (entry.isHypixel) "${entry.code} [Hypixel]" else entry.code
            drawRawShortcodeLabel(
                graphics,
                tag,
                codeX,
                ry + 3,
                (px + popW - codeX - 4).coerceAtLeast(30),
                if (active) 0xFFFFE79A.toInt() else 0xFFB8C4DA.toInt(),
            )
            emojiPopupRegions += ClickRegion(px + 2, ry, popW - 4, rowH) {
                insertEmojiIntoChat(entry, replaceShortcode = true)
            }
            ry += rowH
        }
    }

    private fun sendActiveSocialMessage() {
        val box = socialChatBox ?: return
        val text = box.value.trim()
        if (text.isEmpty()) return

        val sent = if (activeSocialTab != SocialSubTab.GUILD) {
            val target = selectedFriendName
            if (!target.isNullOrBlank()) {
                SocialManager.markDmRead(target)
                SocialManager.sendDirectMessage(target, text)
            } else {
                false
            }
        } else {
            SocialManager.sendGuildMessage(text)
        }
        if (sent) {
            box.value = ""
            socialChatScrollOffset = 0
        }
    }

    private fun drawSocialActionPill(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        label: String,
        color: Int,
        mouseX: Int,
        mouseY: Int,
        onClick: () -> Unit,
    ): Int {
        val w = font.width(label) + 8
        val h = 13
        val hover = isInside(mouseX, mouseY, x, y, w, h)
        graphics.fill(x, y, x + w, y + h, if (hover) 0x88283852.toInt() else 0x55121722)
        graphics.outline(x, y, w, h, if (hover) color else 0x88425270.toInt())
        graphics.text(font, label, x + 4, y + 2, if (hover) 0xFFFFFFFF.toInt() else color, false)
        clickRegions += ClickRegion(x, y, w, h, onClick = onClick)
        return x + w
    }

    private fun renderTrackingTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        var contentTop = top
        if (isBentoUi) {
            var px = left
            val sections = listOf(
                TrackingSection.ALL to "All",
                TrackingSection.DIANA to "Diana",
                TrackingSection.FISHING to "Fishing",
                TrackingSection.FISHING_LAVA to "Lava",
                TrackingSection.FISHING_WATER to "Water",
                TrackingSection.COMBAT to "Combat",
                TrackingSection.MINING to "Mining",
                TrackingSection.FORAGING to "Foraging",
            )
            for ((sec, lbl) in sections) {
                val pw = font.width(lbl) + 10
                if (px + pw > right + 2) break
                px = drawFilterPill(
                    graphics = graphics,
                    x = px,
                    y = contentTop - 2,
                    selected = activeTrackingSection == sec,
                    borderColor = bentoAccent(sec.accentColor),
                    segments = listOf(lbl to if (activeTrackingSection == sec) 0xFFFFFFFF.toInt() else 0xFFA6B4CC.toInt()),
                    mouseX = mouseX,
                    mouseY = mouseY,
                ) {
                    activeTrackingSection = sec
                    resetScroll()
                } + 3
            }
            contentTop += 18
        }
        val showGlobal = activeTrackingSection == TrackingSection.ALL || SkydreamsConfig.data.showGlobalInSubTabs
        val allEntries = TrackingCatalog.entriesFor(activeTrackingSection, includeGlobal = showGlobal)
        renderChecklistTab(
            graphics = graphics,
            allEntries = allEntries,
            breadcrumb = activeTrackingSection.breadcrumb,
            accentColor = resolveAccent(activeTrackingSection.accentColor),
            sectionLabel = activeTrackingSection.label,
            isAllSection = activeTrackingSection == TrackingSection.ALL,
            statName = "Tracking",
            statSymbol = TrackingCatalog.SYMBOL,
            left = left,
            top = contentTop,
            right = right,
            bottom = bottom,
            mouseX = mouseX,
            mouseY = mouseY,
        )
    }

    private fun renderMagicFindTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        var contentTop = top
        if (isBentoUi) {
            var px = left
            val sections = listOf(
                MagicFindSection.ALL to "All",
                MagicFindSection.FISHING to "Fishing",
                MagicFindSection.FISHING_LAVA to "Lava",
                MagicFindSection.FISHING_WATER to "Water",
                MagicFindSection.COMBAT to "Combat",
                MagicFindSection.DIANA to "Diana",
            )
            for ((sec, lbl) in sections) {
                val pw = font.width(lbl) + 10
                if (px + pw > right + 2) break
                px = drawFilterPill(
                    graphics = graphics,
                    x = px,
                    y = contentTop - 2,
                    selected = activeMfSection == sec,
                    borderColor = bentoAccent(sec.accentColor),
                    segments = listOf(lbl to if (activeMfSection == sec) 0xFFFFFFFF.toInt() else 0xFFA6B4CC.toInt()),
                    mouseX = mouseX,
                    mouseY = mouseY,
                ) {
                    activeMfSection = sec
                    activeMfSubMode = MagicFindSubMode.defaultFor(sec)
                    activeMfGroupFilter = null
                    resetScroll()
                } + 4
            }
            contentTop += 18
        }
        val currentSub = activeMfSubMode?.takeIf { it.section == activeMfSection } ?: MagicFindSubMode.defaultFor(activeMfSection)
        activeMfSubMode = currentSub
        // All-in-One Activity Loadouts with 1-click inline sub-modes & [Gear] [Bestiary] [Shards] [Global] pills!
        val allEntries = MagicFindCatalog.entriesFor(activeMfSection, includeGlobal = true, subMode = currentSub)
        renderChecklistTab(
            graphics = graphics,
            allEntries = allEntries,
            breadcrumb = activeMfSection.breadcrumb,
            accentColor = resolveAccent(currentSub?.accentColor ?: activeMfSection.accentColor),
            sectionLabel = currentSub?.heroName ?: activeMfSection.label,
            isAllSection = activeMfSection == MagicFindSection.ALL,
            statName = "Magic Find",
            statSymbol = "✯",
            left = left,
            top = contentTop,
            right = right,
            bottom = bottom,
            mouseX = mouseX,
            mouseY = mouseY,
        )
    }

    private fun renderChecklistTab(
        graphics: GuiGraphicsExtractor,
        allEntries: List<MagicFindEntry>,
        breadcrumb: String,
        accentColor: Int,
        sectionLabel: String,
        isAllSection: Boolean,
        statName: String,
        statSymbol: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        // Both Modern (Bento) and Classic use the modern rounded SkyHanni cards & Hero Banner!
        val isModern = true
        val isMagicFind = statName == "Magic Find"
        val obtainedCount = allEntries.count { it.status == CheckStatus.OBTAINED }
        val upgradeCount = allEntries.count { it.status == CheckStatus.UPGRADEABLE }
        val missingCount = allEntries.count { it.status == CheckStatus.MISSING || it.status == CheckStatus.UNSCANNED }

        // Row 1: Colored Breadcrumb (or Short Title + Inline Sub-Mode Pills!) + Colored Summary Counters
        val subModes = if (isMagicFind) MagicFindSubMode.forSection(activeMfSection) else emptyList()
        val countersW = drawColoredSummaryCounters(graphics, right, top, obtainedCount, upgradeCount, missingCount)
        val row1MaxRight = right - countersW - 6
        if (subModes.isNotEmpty()) {
            val shortTitle = activeMfSection.label
            graphics.text(font, shortTitle, left, top, accentColor, true)
            var sx = left + font.width(shortTitle) + 7
            val pillH = 13
            val pillY = top - 2
            for (mode in subModes) {
                val pw = font.width(mode.label) + 8
                if (sx + pw > row1MaxRight) break
                val selected = activeMfSubMode == mode
                val hovered = isInside(mouseX, mouseY, sx, pillY, pw, pillH)
                val bg = when {
                    selected -> argb(mode.accentColor and 0xFFFFFF, 0.30)
                    hovered -> 0x77232E44
                    else -> if (isModern) 0x55121724 else 0xFF161B27.toInt()
                }
                val border = if (selected || hovered) mode.accentColor else if (isModern) 0x66405070 else 0xFF2B3447.toInt()
                if (isModern) {
                    fillRounded(graphics, sx, pillY, pw, pillH, 2, bg)
                    outlineRounded(graphics, sx, pillY, pw, pillH, 2, border)
                } else {
                    graphics.fill(sx, pillY, sx + pw, pillY + pillH, bg)
                    graphics.outline(sx, pillY, pw, pillH, border)
                }
                val textCol = if (selected) 0xFFFFFFFF.toInt() else 0xFFB8C4DC.toInt()
                graphics.text(font, mode.label, sx + 4, pillY + 2, textCol, selected || isModern)
                clickRegions += ClickRegion(sx, pillY, pw, pillH) {
                    activeMfSubMode = mode
                    resetScroll()
                }
                sx += pw + 3
            }
        } else {
            graphics.text(font, trimToWidth(breadcrumb, (row1MaxRight - left).coerceAtLeast(40)), left, top, accentColor, true)
        }

        // Row 2: Effective Activity MF Hero Banner (Magic Find Modern) OR Progress Bar
        val filterY: Int
        if (isMagicFind && isModern) {
            val breakdown = MagicFindCatalog.computeEffectiveBreakdown(activeMfSection, allEntries)
            filterY = renderEffectiveMfHeroBanner(
                graphics = graphics,
                breakdown = breakdown,
                sectionLabel = if (isAllSection) "Total" else sectionLabel,
                left = left,
                top = top + 13,
                right = right,
                mouseX = mouseX,
                mouseY = mouseY,
            ) + 5
        } else {
            val totalCurrent = allEntries.sumOf { it.currentMf }
            val totalMax = allEntries.sumOf { it.maxMf }.coerceAtLeast(1.0)
            val totalRatio = (totalCurrent / totalMax).coerceIn(0.0, 1.0)
            if (isModern) {
                val statsY = top + 12
                val totalStr = "${MagicFindCatalog.formatMf(totalCurrent)} / ${MagicFindCatalog.formatMf(totalMax)} $statSymbol"
                val pctStr = String.format(Locale.US, "%.1f%%", totalRatio * 100.0)
                graphics.text(font, totalStr, left, statsY, 0xFF66FF7A.toInt(), true)
                if (cfg.showPercentages) {
                    graphics.text(font, pctStr, right - font.width(pctStr), statsY, 0xFF66FF7A.toInt(), true)
                }
                val barY = statsY + 10
                drawSleekProgressBar(graphics, left, barY, right - left, 5, totalRatio)
                filterY = barY + 9
            } else {
                val totalBarY = top + 13
                val totalBarH = 12
                drawProgressBar(
                    graphics = graphics,
                    x = left,
                    y = totalBarY,
                    w = right - left,
                    h = totalBarH,
                    ratio = totalRatio,
                    fillColor = if (totalRatio >= 0.999) 0xFF288248.toInt() else blendWithDark(accentColor),
                    text = "${MagicFindCatalog.formatMf(totalCurrent)} / ${MagicFindCatalog.formatMf(totalMax)} $statSymbol",
                )
                filterY = totalBarY + totalBarH + 5
            }
        }

        // Row 3: Left status pills (All | Missing / Upgrade | Done) + Right category quick-filter pills!
        var chipX = left
        chipX = drawFilterPill(
            graphics = graphics,
            x = chipX,
            y = filterY,
            selected = statusFilter == StatusFilter.ALL,
            borderColor = 0xFF8C96AA.toInt(),
            segments = listOf("All (${allEntries.size})" to 0xFFC5CDDC.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            statusFilter = StatusFilter.ALL
            resetScroll()
        } + 4

        chipX = drawFilterPill(
            graphics = graphics,
            x = chipX,
            y = filterY,
            selected = statusFilter == StatusFilter.MISSING_UPGRADE,
            borderColor = 0xFFFF8844.toInt(),
            segments = listOf(
                "Missing" to 0xFFFF5F5F.toInt(),
                " / " to 0xFF8C96AA.toInt(),
                "Upgrade" to 0xFFFFA63D.toInt(),
                " (${missingCount + upgradeCount})" to 0xFFC5CDDC.toInt(),
            ),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            statusFilter = StatusFilter.MISSING_UPGRADE
            resetScroll()
        } + 4

        chipX = drawFilterPill(
            graphics = graphics,
            x = chipX,
            y = filterY,
            selected = statusFilter == StatusFilter.OBTAINED,
            borderColor = 0xFF55FF7F.toInt(),
            segments = listOf("Done ($obtainedCount)" to 0xFF55FF7F.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            statusFilter = StatusFilter.OBTAINED
            resetScroll()
        } + 4

        if (isMagicFind) {
            // Right-aligned [Gear] [Bestiary] [Shards] [Global] quick-category filter pills!
            val groups = MfLoadoutGroup.entries
            val pillWidths = groups.map { font.width(it.label) + 9 }
            val totalGroupW = pillWidths.sum() + (groups.size - 1) * 3
            var gx = right - totalGroupW
            if (gx >= chipX) {
                for ((idx, grp) in groups.withIndex()) {
                    val pw = pillWidths[idx]
                    val selected = activeMfGroupFilter == grp
                    val hovered = isInside(mouseX, mouseY, gx, filterY, pw, 15)
                    val bg = when {
                        selected -> argb(grp.accentColor and 0xFFFFFF, 0.30)
                        hovered -> 0x77232E44
                        else -> if (isModern) 0x55121724 else 0xFF161B27.toInt()
                    }
                    val border = if (selected || hovered) grp.accentColor else if (isModern) 0x66405070 else 0xFF2B3447.toInt()
                    if (isModern) {
                        fillRounded(graphics, gx, filterY, pw, 15, 2, bg)
                        outlineRounded(graphics, gx, filterY, pw, 15, 2, border)
                    } else {
                        graphics.fill(gx, filterY, gx + pw, filterY + 15, bg)
                        graphics.outline(gx, filterY, pw, 15, border)
                    }
                    val textCol = if (selected) 0xFFFFFFFF.toInt() else grp.accentColor
                    graphics.text(font, grp.label, gx + 4, filterY + 3, textCol, isModern)
                    clickRegions += ClickRegion(gx, filterY, pw, 15) {
                        activeMfGroupFilter = if (activeMfGroupFilter == grp) null else grp
                        resetScroll()
                    }
                    gx += pw + 3
                }
            }
        } else if (!isAllSection) {
            val globalOn = cfg.showGlobalInSubTabs
            val label = if (globalOn) "+ Global: ON" else "Only $sectionLabel"
            val chipW = font.width(label) + 10
            val chipH = 15
            val gx = (right - chipW).coerceAtLeast(chipX)
            if (gx + chipW <= right + 2) {
                val hovered = isInside(mouseX, mouseY, gx, filterY, chipW, chipH)
                val bg = if (isModern) {
                    if (hovered) 0x8828344B.toInt() else 0x55161B28.toInt()
                } else {
                    if (hovered) 0xFF253249.toInt() else 0xFF1A202E.toInt()
                }
                if (isModern) {
                    fillRounded(graphics, gx, filterY, chipW, chipH, 2, bg)
                    outlineRounded(graphics, gx, filterY, chipW, chipH, 2, if (globalOn) 0xFF495A7A.toInt() else accentColor)
                } else {
                    graphics.fill(gx, filterY, gx + chipW, filterY + chipH, bg)
                    graphics.outline(gx, filterY, chipW, chipH, if (globalOn) 0xFF495A7A.toInt() else accentColor)
                }
                graphics.text(
                    font,
                    label,
                    gx + 5,
                    filterY + (chipH - font.lineHeight) / 2,
                    if (globalOn) 0xFFAAB4C8.toInt() else accentColor,
                    false,
                )
                clickRegions += ClickRegion(gx, filterY, chipW, chipH) {
                    cfg.showGlobalInSubTabs = !cfg.showGlobalInSubTabs
                    SkydreamsConfig.save()
                    resetScroll()
                }
            }
        }

        // Apply status + group + search filter
        val query = searchQuery.trim()
        val filtered = allEntries.filter { entry ->
            val matchesStatus = when (statusFilter) {
                StatusFilter.ALL -> true
                StatusFilter.OBTAINED -> entry.status == CheckStatus.OBTAINED
                StatusFilter.MISSING_UPGRADE -> entry.status != CheckStatus.OBTAINED
            }
            val matchesGroup = !isMagicFind || activeMfGroupFilter == null || entry.loadoutGroup() == activeMfGroupFilter
            val matchesSearch = query.isEmpty() ||
                entry.name.contains(query, ignoreCase = true) ||
                entry.detail.contains(query, ignoreCase = true) ||
                entry.category.label.contains(query, ignoreCase = true)
            matchesStatus && matchesGroup && matchesSearch
        }

        val listTop = filterY + 19
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(24)
        val scrollbarReserve = 9
        val contentAreaRight = right - scrollbarReserve
        val contentAreaWidth = (contentAreaRight - left).coerceAtLeast(100)

        if (filtered.isEmpty()) {
            maxScroll = 0
            targetScroll = 0.0
            visualScroll = 0.0
            graphics.text(font, "No matching $statName entries.", left, listTop + 8, 0xFF8C96AA.toInt(), false)
            return
        }

        // Build clean grouped loadout sections!
        val sections: List<Pair<String, List<MagicFindEntry>>> = if (isMagicFind) {
            buildList {
                val gearList = filtered.filter { it.loadoutGroup() == MfLoadoutGroup.GEAR }
                if (gearList.isNotEmpty()) {
                    add((if (isAllSection) "GEAR, ENCHANTS & PETS" else "${sectionLabel.uppercase()} GEAR & PETS") to gearList)
                }
                val bestiaryList = filtered.filter { it.loadoutGroup() == MfLoadoutGroup.BESTIARY }
                if (bestiaryList.isNotEmpty()) {
                    add("BESTIARY (/be)" to bestiaryList)
                }
                val shardsList = filtered.filter { it.loadoutGroup() == MfLoadoutGroup.SHARDS }
                if (shardsList.isNotEmpty()) {
                    add("ATTRIBUTE SHARDS (/am)" to shardsList)
                }
                val stewsList = filtered.filter { it.category == MagicFindCategory.WITCH_STEWS }
                if (stewsList.isNotEmpty()) {
                    val consumedStews = stewsList.count { it.status == CheckStatus.OBTAINED }
                    add("WITCH STEWS — YEAR OF THE WITCH ($consumedStews/${stewsList.size})" to stewsList)
                }
                val globalList = filtered.filter { it.loadoutGroup() == MfLoadoutGroup.GLOBAL && it.category != MagicFindCategory.WITCH_STEWS }
                if (globalList.isNotEmpty()) {
                    add("GLOBAL BUFFS & PROFILE" to globalList)
                }
            }
        } else if (isAllSection) {
            MagicFindCategory.entries.mapNotNull { cat ->
                val list = filtered.filter { it.category == cat }
                if (list.isEmpty()) null else cat.label.uppercase() to list
            }
        } else {
            val specific = filtered.filter { !it.isGlobal }
            val general = filtered.filter { it.isGlobal }
            buildList {
                if (specific.isNotEmpty()) {
                    add("${sectionLabel.uppercase()} ${statName.uppercase()}" to specific)
                }
                if (general.isNotEmpty()) {
                    add("GENERAL ${statName.uppercase()}" to general)
                }
            }
        }

        val sectionHeaderH = 14
        val cols = if (isModern) cfg.modernColumns.coerceIn(2, 3) else 2
        val cardH = if (isModern) 35 else 38
        val gapY = if (isModern) 6 else 5
        val gapX = if (isModern) 7 else 6

        val totalHeight = sections.sumOf { (_, list) ->
            val rows = (list.size + cols - 1) / cols
            sectionHeaderH + rows * (cardH + gapY) + 6
        }

        maxScroll = max(0, totalHeight - listHeight)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())

        val scrollPx = visualScroll.roundToInt()

        // Render clipped scrollable content
        graphics.enableScissor(left, listTop, contentAreaRight + 1, listBottom)
        var cursorY = listTop - scrollPx
        val cardW = (contentAreaWidth - gapX * (cols - 1)) / cols

        for ((heading, list) in sections) {
            if (cursorY + sectionHeaderH >= listTop && cursorY <= listBottom) {
                val headingColor = when {
                    heading.startsWith("BESTIARY") -> MfLoadoutGroup.BESTIARY.accentColor
                    heading.startsWith("ATTRIBUTE SHARDS") -> MfLoadoutGroup.SHARDS.accentColor
                    heading.startsWith("WITCH STEWS") -> 0xFFE68AFF.toInt()
                    heading.startsWith("GLOBAL") -> MfLoadoutGroup.GLOBAL.accentColor
                    heading.startsWith("GENERAL") -> 0xFFB8C4DC.toInt()
                    else -> accentColor
                }
                graphics.text(font, heading, left, cursorY + 2, headingColor, isModern)
            }
            cursorY += sectionHeaderH

            var rowIndex = 0
            while (rowIndex < list.size) {
                val rowY = cursorY
                if (rowY + cardH >= listTop && rowY <= listBottom) {
                    for (col in 0 until cols) {
                        val idx = rowIndex + col
                        if (idx >= list.size) break
                        val cardX = left + col * (cardW + gapX)
                        if (isModern) {
                            renderSkyHanniCell(graphics, list[idx], cardX, rowY, cardW, cardH, listTop, listBottom, mouseX, mouseY)
                        } else {
                            renderClassicBoxedCard(graphics, list[idx], cardX, rowY, cardW, cardH, listTop, listBottom, mouseX, mouseY)
                        }
                    }
                }
                cursorY += cardH + gapY
                rowIndex += cols
            }
            cursorY += 6
        }

        graphics.disableScissor()

        // Draggable scrollbar
        if (maxScroll > 0) {
            scrollTrackX = right - 5
            scrollTrackTop = listTop
            scrollTrackHeight = listHeight
            scrollThumbHeight = max(20, (listHeight.toDouble() * listHeight / totalHeight).toInt()).coerceAtMost(listHeight)
            val thumbY = listTop + ((listHeight - scrollThumbHeight) * (visualScroll / maxScroll)).roundToInt()
            val trackHover = isInside(mouseX, mouseY, scrollTrackX - 2, listTop, 8, listHeight)

            graphics.fill(scrollTrackX, listTop, scrollTrackX + 4, listBottom, if (isModern) 0x44000000 else 0xFF1A202E.toInt())
            val thumbColor = when {
                draggingScrollbar -> accentColor
                trackHover -> 0xCC7B92BA.toInt()
                else -> if (isModern) 0x885C6E90.toInt() else 0xFF3E4E6E.toInt()
            }
            graphics.fill(scrollTrackX, thumbY, scrollTrackX + 4, thumbY + scrollThumbHeight, thumbColor)
        } else {
            scrollTrackHeight = 0
        }
    }

    /**
     * Effective Activity Magic Find Hero Banner matching our approved rounded-glass mockup:
     * Cyan-to-purple rounded gradient outline, bold Effective MF headline, vs Max Possible (%),
     * full-width rounded progress bar, and 4 clickable color-coded breakdown pills!
     */
    private fun renderEffectiveMfHeroBanner(
        graphics: GuiGraphicsExtractor,
        breakdown: EffectiveMfBreakdown,
        sectionLabel: String,
        left: Int,
        top: Int,
        right: Int,
        mouseX: Int,
        mouseY: Int,
    ): Int {
        val w = right - left
        val hasReadyCheck = breakdown.readyCheckItems.isNotEmpty()
        val h = if (hasReadyCheck) 58 else 46
        val ratio = if (breakdown.totalMax > 0.0) (breakdown.totalEffective / breakdown.totalMax).coerceIn(0.0, 1.0) else 0.0

        fillRounded(graphics, left, top, w, h, 3, 0xB8101624.toInt())
        outlineGradientRounded(graphics, left, top, w, h, 3, 0x5CE1FF, 0xB87BFF, 0xCC)

        // Row 1: Effective <Activity> MF: XXX.X ✯   |   vs. Max: YYY.Y ✯ (ZZ.Z%)
        val r1Y = top + 5
        val prefix = "Effective $sectionLabel MF: "
        val valueStr = "${MagicFindCatalog.formatMf(breakdown.totalEffective)} ✯"
        graphics.text(font, prefix, left + 9, r1Y, 0xFFE6EEF8.toInt(), true)
        graphics.text(font, valueStr, left + 9 + font.width(prefix), r1Y, 0xFF66F0FF.toInt(), true)

        val pctStr = String.format(Locale.US, "%.1f%%", ratio * 100.0)
        val maxText = "vs. Max: ${MagicFindCatalog.formatMf(breakdown.totalMax)} ✯ ($pctStr)"
        val maxX = right - font.width(maxText) - 9
        if (maxX > left + 12 + font.width(prefix) + font.width(valueStr)) {
            graphics.text(font, maxText, maxX, r1Y, 0xFFB5C4DC.toInt(), false)
        }

        // Row 2: Full-width rounded progress bar
        drawSleekProgressBar(graphics, left + 9, top + 18, w - 18, 5, ratio)

        // Row 3: 4 color-coded rounded breakdown pills (Global | Gear | Bestiary | Shards)
        val pillsY = top + 27
        val pillH = 14
        val pillGap = 5
        val bestiaryPillLabel = if (breakdown.bestiaryApplicable) {
            "Bestiary: +${MagicFindCatalog.formatMf(breakdown.bestiaryMf)}"
        } else {
            "Bestiary: —"
        }
        val pills = listOf(
            Triple(MfLoadoutGroup.GLOBAL, "Global: +${MagicFindCatalog.formatMf(breakdown.globalMf)}", if (breakdown.usingLiveGlobal) "Live Tab List MF baseline" else "Scanned global MF buffs"),
            Triple(MfLoadoutGroup.GEAR, "Gear: +${MagicFindCatalog.formatMf(breakdown.gearMf)}", "Activity rods, weapons, armor & best owned pet"),
            Triple(MfLoadoutGroup.BESTIARY, bestiaryPillLabel, if (breakdown.bestiaryApplicable) "Peak /be mob Magic Find in this tab" else "No mob-specific Bestiary in this sub-mode"),
            Triple(MfLoadoutGroup.SHARDS, "Shards: +${MagicFindCatalog.formatMf(breakdown.shardsMf)}", "Activity Attribute Shards (/am)"),
        )
        val pillW = ((w - 18 - pillGap * 3) / 4).coerceAtLeast(48)
        var px = left + 9
        for ((grp, label, tip) in pills) {
            val active = activeMfGroupFilter == grp
            val hovered = isInside(mouseX, mouseY, px, pillsY, pillW, pillH)
            val bg = when {
                active -> argb(grp.accentColor and 0xFFFFFF, 0.30)
                hovered -> argb(grp.accentColor and 0xFFFFFF, 0.18)
                else -> 0x77121928
            }
            val border = if (active || hovered) grp.accentColor else argb(grp.accentColor and 0xFFFFFF, 0.55)
            fillRounded(graphics, px, pillsY, pillW, pillH, 2, bg)
            outlineRounded(graphics, px, pillsY, pillW, pillH, 2, border)
            val trimmed = trimToWidth(label, pillW - 6)
            graphics.text(
                font,
                trimmed,
                px + (pillW - font.width(trimmed)) / 2,
                pillsY + (pillH - font.lineHeight) / 2,
                if (active) 0xFFFFFFFF.toInt() else grp.accentColor,
                false,
            )
            if (hovered) {
                pendingTooltip = listOf(
                    Component.literal(label).withStyle { it.withColor(grp.accentColor and 0xFFFFFF) },
                    Component.literal(tip).withStyle(ChatFormatting.GRAY),
                    Component.literal("Click to filter by ${grp.label}").withStyle(ChatFormatting.YELLOW),
                )
            }
            clickRegions += ClickRegion(px, pillsY, pillW, pillH) {
                activeMfGroupFilter = if (activeMfGroupFilter == grp) null else grp
                resetScroll()
            }
            px += pillW + pillGap
        }

        // Optional slim 1-line Ready Check footer tucked inside Hero Banner (ONLY shown if something owned is inactive / buff is off!)
        if (hasReadyCheck) {
            val rcY = top + 44
            val rcText = "⚠ Ready Check: " + breakdown.readyCheckItems.joinToString("  •  ")
            graphics.text(font, trimToWidth(rcText, w - 18), left + 10, rcY, 0xFFFFCA66.toInt(), false)
        }

        return top + h
    }

    /**
     * Rounded-Glass Modern Loadout Card (matching approved 0.6.0 mockup):
     * Sleek dark translucent rounded rectangle + subtle hairline border, crisp 16x16 item icon,
     * clean title, value + right-aligned percentage, and thin rounded color-graded progress bar!
     */
    private fun renderSkyHanniCell(
        graphics: GuiGraphicsExtractor,
        entry: MagicFindEntry,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        val visibleTop = max(y, clipTop)
        val visibleBottom = minOf(y + h, clipBottom)
        val hovered = mouseX in x until (x + w) && mouseY in visibleTop until visibleBottom

        val ratio = if (entry.maxMf > 0.0) (entry.currentMf / entry.maxMf).coerceIn(0.0, 1.0) else 0.0
        val cardBg = if (hovered) 0x881F293E.toInt() else 0x6E131926.toInt()
        val cardBorder = when {
            hovered -> resolveAccent(0xFF5CE1FF.toInt())
            entry.status == CheckStatus.OBTAINED -> 0x6640A868
            entry.status == CheckStatus.UPGRADEABLE -> 0x66B88E38
            else -> 0x553B4B6B
        }
        fillRounded(graphics, x, y, w, h, 3, cardBg)
        outlineRounded(graphics, x, y, w, h, 3, cardBorder)

        val padX = 5
        val showIcon = cfg.showCardIcons
        val titleX = if (showIcon) x + padX + 18 else x + padX
        if (showIcon) {
            graphics.fakeItem(entry.icon, x + padX, y + 4)
        }
        val titleColor = when (entry.status) {
            CheckStatus.OBTAINED -> 0xFFEAF7EE.toInt()
            CheckStatus.UPGRADEABLE -> 0xFFFFE49E.toInt()
            CheckStatus.MISSING -> 0xFFD4DEEE.toInt()
            CheckStatus.UNSCANNED -> 0xFF9EAAC0.toInt()
        }
        val inactiveTag = if (entry.inactiveWarning != null) "Inactive" else null
        val tagW = if (inactiveTag != null) (font.width(inactiveTag) + 6) else 0
        val maxTitleW = (x + w - padX - titleX - (if (tagW > 0) tagW + 3 else 0)).coerceAtLeast(24)
        graphics.text(font, trimToWidth(entry.name, maxTitleW), titleX, y + 4, titleColor, true)

        if (inactiveTag != null) {
            val tx = x + w - padX - tagW
            val ty = y + 3
            fillRounded(graphics, tx, ty, tagW, 10, 1, 0x883A2810.toInt())
            outlineRounded(graphics, tx, ty, tagW, 10, 1, 0xCCCF9840.toInt())
            graphics.text(font, inactiveTag, tx + 3, ty + 1, 0xFFFFD67A.toInt(), false)
        }

        // Row 2: Value text left + Percentage right
        val valueY = y + 15
        val pctText = if (cfg.showPercentages) String.format(Locale.US, "%.1f%%", ratio * 100.0) else ""
        val pctW = if (pctText.isNotEmpty()) font.width(pctText) + 4 else 0
        val valColor = when (entry.status) {
            CheckStatus.OBTAINED -> 0xFF66FF85.toInt()
            CheckStatus.UPGRADEABLE -> 0xFFFFD866.toInt()
            CheckStatus.MISSING -> 0xFFFF8080.toInt()
            CheckStatus.UNSCANNED -> 0xFF8C96AA.toInt()
        }
        val valueStr = trimToWidth(entry.bonusText, (x + w - padX - titleX - pctW).coerceAtLeast(20))
        graphics.text(font, valueStr, titleX, valueY, valColor, false)

        if (pctText.isNotEmpty()) {
            val pctColor = when {
                ratio >= 0.999 -> 0xFF55FF7F.toInt()
                ratio > 0.0 -> 0xFFFFD155.toInt()
                else -> 0xFF8C96AA.toInt()
            }
            graphics.text(font, pctText, x + w - padX - font.width(pctText), valueY, pctColor, false)
        }

        // Row 3: Sleek 4px rounded color-gradient progress bar
        drawSleekProgressBar(graphics, x + padX, y + h - 7, w - padX * 2, 4, ratio)

        // Hover tooltip
        if (hovered && visibleBottom > visibleTop) {
            buildEntryTooltip(entry)
        }

        if ((entry.onClick != null || entry.onRightClick != null) && visibleBottom > visibleTop) {
            clickRegions += ClickRegion(x, visibleTop, w, visibleBottom - visibleTop, onRightClick = entry.onRightClick, onClick = entry.onClick)
        }
    }

    private fun drawSleekProgressBar(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        ratio: Double,
    ) {
        val clamped = ratio.coerceIn(0.0, 1.0)
        val trackBg = if (clamped <= 0.001) 0x8838151B.toInt() else 0x880D121C.toInt()
        fillRounded(graphics, x, y, w, h, 1, trackBg)
        val fillW = (w * clamped).roundToInt()
        if (fillW > 0) {
            fillRounded(graphics, x, y, fillW, h, 1, skyHanniBarColor(clamped))
        }
    }

    /**
     * True sub-pixel anti-aliased SDF rounded rectangle fill:
     * Flat center/top/bottom spans draw in 3 fast fills; the 4 corner arcs blend smooth sub-pixel alpha!
     */
    private fun fillRounded(graphics: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, radius: Int, color: Int) {
        if (w <= 0 || h <= 0) return
        val baseA = (color ushr 24) and 0xFF
        if (baseA == 0) return
        val r = radius.coerceAtMost(minOf(w, h) / 2)
        if (r <= 0) {
            graphics.fill(x, y, x + w, y + h, color)
            return
        }
        val rgb = color and 0xFFFFFF
        // Fast center & top/bottom flat spans
        if (h > r * 2) {
            graphics.fill(x, y + r, x + w, y + h - r, color)
        }
        if (w > r * 2) {
            graphics.fill(x + r, y, x + w - r, y + r, color)
            graphics.fill(x + r, y + h - r, x + w - r, y + h, color)
        }
        // Smooth sub-pixel anti-aliased corner arcs
        val rF = r.toDouble()
        for (py in 0 until r) {
            val dy = rF - (py + 0.5)
            for (px in 0 until r) {
                val dx = rF - (px + 0.5)
                val cov = (0.5 - (hypot(dx, dy) - rF)).coerceIn(0.0, 1.0)
                if (cov > 0.03) {
                    val c = ((baseA * cov).roundToInt().coerceIn(1, 255) shl 24) or rgb
                    val lx = x + px
                    val rx = x + w - 1 - px
                    val ty = y + py
                    val by = y + h - 1 - py
                    graphics.fill(lx, ty, lx + 1, ty + 1, c)
                    graphics.fill(rx, ty, rx + 1, ty + 1, c)
                    graphics.fill(lx, by, lx + 1, by + 1, c)
                    graphics.fill(rx, by, rx + 1, by + 1, c)
                }
            }
        }
    }

    /**
     * True sub-pixel anti-aliased SDF 1px rounded rectangle border!
     */
    private fun outlineRounded(graphics: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, radius: Int, color: Int) {
        if (w < 4 || h < 4 || radius <= 0) {
            graphics.outline(x, y, w, h, color)
            return
        }
        val baseA = (color ushr 24) and 0xFF
        if (baseA == 0) return
        val r = radius.coerceAtMost(minOf(w, h) / 2)
        val rgb = color and 0xFFFFFF
        // 4 flat straight 1px edges
        if (w > r * 2) {
            graphics.fill(x + r, y, x + w - r, y + 1, color)
            graphics.fill(x + r, y + h - 1, x + w - r, y + h, color)
        }
        if (h > r * 2) {
            graphics.fill(x, y + r, x + 1, y + h - r, color)
            graphics.fill(x + w - 1, y + r, x + w, y + h - r, color)
        }
        // Smooth sub-pixel anti-aliased 1px corner arc strokes
        val rF = r.toDouble()
        val ringR = rF - 0.5
        for (py in 0 until r) {
            val dy = rF - (py + 0.5)
            for (px in 0 until r) {
                val dx = rF - (px + 0.5)
                val ringDist = abs(hypot(dx, dy) - ringR)
                val cov = (1.0 - ringDist).coerceIn(0.0, 1.0)
                if (cov > 0.04) {
                    val c = ((baseA * cov).roundToInt().coerceIn(1, 255) shl 24) or rgb
                    val lx = x + px
                    val rx = x + w - 1 - px
                    val ty = y + py
                    val by = y + h - 1 - py
                    graphics.fill(lx, ty, lx + 1, ty + 1, c)
                    graphics.fill(rx, ty, rx + 1, ty + 1, c)
                    graphics.fill(lx, by, lx + 1, by + 1, c)
                    graphics.fill(rx, by, rx + 1, by + 1, c)
                }
            }
        }
    }

    private fun outlineGradientRounded(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        radius: Int,
        leftRgb: Int,
        rightRgb: Int,
        alphaFraction: Double,
    ) {
        val alpha = (alphaFraction.coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
        outlineGradientRounded(graphics, x, y, w, h, radius, leftRgb, rightRgb, alpha)
    }

    private fun outlineGradientRounded(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        radius: Int,
        leftRgb: Int,
        rightRgb: Int,
        alpha: Int,
    ) {
        if (w < 8 || h < 8) return
        val a = (alpha.coerceIn(0, 255)) shl 24
        val stops = intArrayOf(leftRgb, rightRgb)
        val steps = 16
        val startX = x + 2
        val spanW = (w - 4).coerceAtLeast(1)
        for (i in 0 until steps) {
            val sx = startX + (spanW * i) / steps
            val ex = startX + (spanW * (i + 1)) / steps
            val t = i.toDouble() / (steps - 1).toDouble()
            val col = a or sampleGradient(stops, t)
            graphics.fill(sx, y, ex, y + 1, col)
            graphics.fill(sx, y + h - 1, ex, y + h, col)
        }
        val leftCol = a or (leftRgb and 0xFFFFFF)
        val rightCol = a or (rightRgb and 0xFFFFFF)
        graphics.fill(x, y + 2, x + 1, y + h - 2, leftCol)
        graphics.fill(x + w - 1, y + 2, x + w, y + h - 2, rightCol)
        // Corner pixels
        graphics.fill(x + 1, y + 1, x + 2, y + 2, leftCol)
        graphics.fill(x + 1, y + h - 2, x + 2, y + h - 1, leftCol)
        graphics.fill(x + w - 2, y + 1, x + w - 1, y + 2, rightCol)
        graphics.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, rightCol)
    }

    /**
     * Classic Style — preserves our crisp 0.3.0-beta.1 boxed dark card grid!
     */
    private fun renderClassicBoxedCard(
        graphics: GuiGraphicsExtractor,
        entry: MagicFindEntry,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val visibleTop = max(y, clipTop)
        val visibleBottom = minOf(y + h, clipBottom)
        val hovered = mouseX in x until (x + w) && mouseY in visibleTop until visibleBottom

        val bg = if (hovered) 0xFF1D2434.toInt() else 0xFF151A25.toInt()
        val border = if (hovered) 0xFF425273.toInt() else 0xFF242D3F.toInt()
        graphics.fill(x, y, x + w, y + h, bg)
        graphics.outline(x, y, w, h, border)

        graphics.fakeItem(entry.icon, x + 4, y + 3)

        val titleX = x + 23
        val infoW = font.width("ⓘ")
        val maxTitleW = (w - 23 - infoW - 8).coerceAtLeast(24)
        val titleText = trimToWidth(entry.name, maxTitleW)
        val titleColor = when (entry.status) {
            CheckStatus.OBTAINED -> 0xFFEAF7EE.toInt()
            CheckStatus.UPGRADEABLE -> 0xFFFFE7B8.toInt()
            else -> 0xFFD4DCEB.toInt()
        }
        graphics.text(font, titleText, titleX, y + 7, titleColor, false)
        graphics.text(font, "ⓘ", x + w - infoW - 5, y + 7, if (hovered) 0xFF5CE1FF.toInt() else 0xFF556B94.toInt(), false)

        val barX = x + 5
        val barY = y + 22
        val barW = w - 10
        val barH = 11
        val ratio = if (entry.maxMf > 0.0) (entry.currentMf / entry.maxMf).coerceIn(0.0, 1.0) else 0.0
        val fillColor = when (entry.status) {
            CheckStatus.OBTAINED -> 0xFF288248.toInt()
            CheckStatus.UPGRADEABLE -> 0xFF9E6A1A.toInt()
            CheckStatus.MISSING -> 0xFF6B2428.toInt()
            CheckStatus.UNSCANNED -> 0xFF2A3242.toInt()
        }
        drawProgressBar(graphics, barX, barY, barW, barH, ratio, fillColor, entry.bonusText)

        if (hovered && visibleBottom > visibleTop) {
            buildEntryTooltip(entry)
        }

        if ((entry.onClick != null || entry.onRightClick != null) && visibleBottom > visibleTop) {
            clickRegions += ClickRegion(x, visibleTop, w, visibleBottom - visibleTop, onRightClick = entry.onRightClick, onClick = entry.onClick)
        }
    }

    private fun buildEntryTooltip(entry: MagicFindEntry) {
        val statusFmt = when (entry.status) {
            CheckStatus.OBTAINED -> ChatFormatting.GREEN
            CheckStatus.UPGRADEABLE -> ChatFormatting.GOLD
            CheckStatus.MISSING -> ChatFormatting.RED
            CheckStatus.UNSCANNED -> ChatFormatting.GRAY
        }
        val lines = mutableListOf<Component>(
            Component.literal(entry.name).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
            Component.literal("${entry.status.symbol} ${entry.status.label}  (${entry.bonusText})").withStyle(statusFmt),
            Component.literal(entry.detail).withStyle(ChatFormatting.GRAY),
        )
        entry.inactiveWarning?.let { warn ->
            lines += Component.literal("⚠ $warn (owned — currently inactive)").withStyle(ChatFormatting.GOLD)
        }
        entry.clickableHint?.let { hint ->
            lines += Component.literal(hint).withStyle(ChatFormatting.YELLOW)
        }
        pendingTooltip = lines
    }

    private fun drawColoredSummaryCounters(
        graphics: GuiGraphicsExtractor,
        right: Int,
        y: Int,
        obtained: Int,
        upgrade: Int,
        missing: Int,
    ): Int {
        val parts = listOf(
            "✓$obtained" to 0xFF55FF7F.toInt(),
            "  " to 0xFF000000.toInt(),
            "▲$upgrade" to 0xFFFFD155.toInt(),
            "  " to 0xFF000000.toInt(),
            "✕$missing" to 0xFFFF5F5F.toInt(),
        )
        val totalW = parts.sumOf { font.width(it.first) }
        var x = right - totalW
        for ((text, color) in parts) {
            if (text.isNotBlank()) {
                graphics.text(font, text, x, y, color, true)
            }
            x += font.width(text)
        }
        return totalW
    }

    private fun drawFilterPill(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        selected: Boolean,
        borderColor: Int,
        segments: List<Pair<String, Int>>,
        mouseX: Int,
        mouseY: Int,
        onClick: () -> Unit,
    ): Int {
        val totalSegW = segments.sumOf { textW(it.first) }
        val chipW = totalSegW + 10
        val chipH = 15
        val hovered = isInside(mouseX, mouseY, x, y, chipW, chipH)
        val bg = if (isBentoUi) {
            when {
                selected -> argb(borderColor and 0xFFFFFF, 0.20)
                hovered -> bentoCardBg(hovered = true)
                else -> bentoCardBg(hovered = false)
            }
        } else {
            when {
                selected -> 0x9923324E.toInt()
                hovered -> 0x771E273A.toInt()
                else -> 0x44121622.toInt()
            }
        }
        fillRounded(graphics, x, y, chipW, chipH, 2, bg)
        outlineRounded(graphics, x, y, chipW, chipH, 2, if (selected) borderColor else if (isBentoUi) bentoBorderCol() else 0x66405070)

        var tx = x + 5
        val ty = y + (chipH - font.lineHeight) / 2
        for ((segText, segColor) in segments) {
            drawText(graphics, segText, tx, ty, segColor, true)
            tx += textW(segText)
        }

        clickRegions += ClickRegion(x, y, chipW, chipH, onClick = onClick)
        return x + chipW
    }

    private fun drawProgressBar(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        ratio: Double,
        fillColor: Int,
        text: String,
    ) {
        graphics.fill(x, y, x + w, y + h, 0xFF0E121B.toInt())
        val fillW = (w * ratio.coerceIn(0.0, 1.0)).roundToInt()
        if (fillW > 0) {
            graphics.fill(x, y, x + fillW, y + h, fillColor)
        }
        graphics.outline(x, y, w, h, 0xFF252E42.toInt())
        val textX = x + (w - font.width(text)) / 2
        val textY = y + (h - font.lineHeight) / 2
        graphics.text(font, text, textX, textY, 0xFFFFFFFF.toInt(), true)
    }

    private fun blendWithDark(argb: Int): Int {
        val r = (((argb shr 16) and 0xFF) * 0.55).roundToInt()
        val g = (((argb shr 8) and 0xFF) * 0.55).roundToInt()
        val b = ((argb and 0xFF) * 0.55).roundToInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // MINING OVERVIEW + MINING HELPER (71-STEP PROGRESSION CHECKLIST)
    // ═══════════════════════════════════════════════════════════════════════════

    private fun renderMiningTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        var contentTop = top
        if (isBentoUi) {
            val doneCnt = MiningHelperCatalog.evaluateAll(MiningProfile.data).count { it.done }
            var px = left
            px = drawFilterPill(
                graphics = graphics,
                x = px,
                y = contentTop - 2,
                selected = activeMiningSection == MiningSection.OVERVIEW,
                borderColor = bentoAccent(MiningSection.OVERVIEW.accentColor),
                segments = listOf("Overview" to if (activeMiningSection == MiningSection.OVERVIEW) 0xFFFFFFFF.toInt() else 0xFFA6B4CC.toInt()),
                mouseX = mouseX,
                mouseY = mouseY,
            ) {
                activeMiningSection = MiningSection.OVERVIEW
                resetScroll()
            } + 4

            drawFilterPill(
                graphics = graphics,
                x = px,
                y = contentTop - 2,
                selected = activeMiningSection == MiningSection.HELPER,
                borderColor = bentoAccent(MiningSection.HELPER.accentColor),
                segments = listOf("Mining Helper ($doneCnt/71)" to if (activeMiningSection == MiningSection.HELPER) 0xFFFFFFFF.toInt() else 0xFFA6B4CC.toInt()),
                mouseX = mouseX,
                mouseY = mouseY,
            ) {
                activeMiningSection = MiningSection.HELPER
                resetScroll()
            }
            contentTop += 18
        }
        if (activeMiningSection == MiningSection.HELPER) {
            renderMiningHelper(graphics, left, contentTop, right, bottom, mouseX, mouseY)
        } else {
            renderMiningOverview(graphics, left, contentTop, right, bottom, mouseX, mouseY)
        }
    }

    private fun renderMiningOverview(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val isModern = true
        val profile = MiningProfile.data
        val live = MiningProfile.live
        val w = right - left

        // Row 1: Header ("Mining") + HOTM / Mining Skill pills + "Mining Helper ->" shortcut button
        graphics.text(font, "Mining", left, top + 1, MiningSection.OVERVIEW.accentColor, true)
        var tagX = left + font.width("Mining") + 8
        if (profile.hotmLevel > 0) {
            val ht = "HOTM ${profile.hotmLevel}"
            val hw = font.width(ht) + 8
            fillRounded(graphics, tagX, top - 1, hw, 13, 2, 0x88241936.toInt())
            outlineRounded(graphics, tagX, top - 1, hw, 13, 2, 0xAA9A6CE0.toInt())
            graphics.text(font, ht, tagX + 4, top + 1, 0xFFD8A8FF.toInt(), false)
            tagX += hw + 4
        }
        if (profile.miningLevel > 0) {
            val mt = "Mining ${profile.miningLevel}"
            val mw = font.width(mt) + 8
            fillRounded(graphics, tagX, top - 1, mw, 13, 2, 0x88152936.toInt())
            outlineRounded(graphics, tagX, top - 1, mw, 13, 2, 0xAA4CE8D0.toInt())
            graphics.text(font, mt, tagX + 4, top + 1, 0xFF75F5E0.toInt(), false)
        }

        // Right-side quick jump button into Mining Helper
        val evaluated = MiningHelperCatalog.evaluateAll(profile)
        val helperDone = evaluated.count { it.done }
        val helperBtnLabel = "Mining Helper ($helperDone/71) →"
        val helperBtnW = font.width(helperBtnLabel) + 12
        val helperBtnX = right - helperBtnW
        val helperBtnHover = isInside(mouseX, mouseY, helperBtnX, top - 2, helperBtnW, 15)
        fillRounded(graphics, helperBtnX, top - 2, helperBtnW, 15, 2, if (helperBtnHover) 0xBB1E4548.toInt() else 0x88132B30.toInt())
        outlineRounded(graphics, helperBtnX, top - 2, helperBtnW, 15, 2, if (helperBtnHover) 0xFF55F5DC.toInt() else 0xAA3D9E92.toInt())
        graphics.text(font, helperBtnLabel, helperBtnX + 6, top + 1, 0xFF8CFFF0.toInt(), false)
        clickRegions += ClickRegion(helperBtnX, top - 2, helperBtnW, 15) {
            activeMiningSection = MiningSection.HELPER
            miningExpanded = true
            resetScroll()
        }

        // Compute scrollable body (in case window is short on smaller GUI scales)
        val listTop = top + 18
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(40)
        val statsHeroH = 104
        val gridGap = 8
        val cardH = 74
        val totalContentH = statsHeroH + 10 + cardH * 2 + gridGap + 14
        maxScroll = (totalContentH - listHeight).coerceAtLeast(0)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        val areaRight = if (maxScroll > 0) right - 9 else right
        val areaW = (areaRight - left).coerceAtLeast(180)

        graphics.enableScissor(left, listTop, areaRight + 1, listBottom)
        var y = listTop - scrollPx

        // ─── HERO PANEL: 3 Constant-Stat Completion Bars (Official 0.28 Optimal Permanent Max) ───
        if (isModern) {
            fillRounded(graphics, left, y, areaW, statsHeroH, 3, 0xB8101624.toInt())
            outlineGradientRounded(graphics, left, y, areaW, statsHeroH, 3, 0x4CE8D0, 0x9B6BFF, 0xCC)
        } else {
            graphics.fill(left, y, left + areaW, y + statsHeroH, 0xFF131824.toInt())
            graphics.outline(left, y, areaW, statsHeroH, 0xFF31445E.toInt())
        }

        val curPristine = live.livePristine ?: profile.lastPristine.takeIf { it >= 0.0 }
        val curFortune = live.liveMiningFortune ?: profile.lastMiningFortune.takeIf { it >= 0.0 }
        val curSpeed = live.liveMiningSpeed ?: profile.lastMiningSpeed.takeIf { it >= 0.0 }

        graphics.text(font, "MINING STATS  (OPTIMAL PERMANENT CAPS)", left + 10, y + 7, 0xFF8FA8C8.toInt(), false)
        val hintRight = if (curPristine == null && curFortune == null && curSpeed == null) {
            "Open /stats or Tab in Mining Island"
        } else {
            "Hover bars for Theoretical Max"
        }
        graphics.text(font, hintRight, left + areaW - font.width(hintRight) - 10, y + 7, 0xFF6B7D99.toInt(), false)

        drawMiningStatBar(
            graphics = graphics,
            x = left + 10,
            y = y + 21,
            w = areaW - 20,
            symbol = "✧",
            label = "Pristine",
            current = curPristine,
            optimalMax = MiningHelperCatalog.PRISTINE_OPTIMAL_MAX,
            barRgb = 0xD866FF,
            labelColor = 0xFFE29BFF.toInt(),
            tooltipLines = listOf(
                Component.literal("✧ Pristine").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD),
                Component.literal("Optimal Permanent Max: 14.8 ✧").withStyle(ChatFormatting.GREEN),
                Component.literal("  Prismatic V (2.5) • Divine Drill Topaz (2.2) • 4× Divan Topaz (8.0)").withStyle(ChatFormatting.GRAY),
                Component.literal("  Relic/Artifact Topaz (1.0) • Mining Master X (1.0) • Blue Cheese (0.1)").withStyle(ChatFormatting.GRAY),
                Component.literal("Theoretical Max: 21.35 ✧").withStyle(ChatFormatting.AQUA),
                Component.literal("  +4.0 Glacite Golem (4 Corpses) • +2.2 Gemstone Infusion • +0.25 Pendant • +0.1 Potato").withStyle(ChatFormatting.DARK_GRAY),
            ),
            clipTop = listTop,
            clipBottom = listBottom,
            mouseX = mouseX,
            mouseY = mouseY,
        )

        drawMiningStatBar(
            graphics = graphics,
            x = left + 10,
            y = y + 48,
            w = areaW - 20,
            symbol = "☘",
            label = "Mining Fortune",
            current = curFortune,
            optimalMax = MiningHelperCatalog.FORTUNE_OPTIMAL_MAX,
            barRgb = 0xFFB838,
            labelColor = 0xFFFFD166.toInt(),
            tooltipLines = listOf(
                Component.literal("☘ Mining Fortune").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                Component.literal("Optimal Permanent Max: 1,812 ☘").withStyle(ChatFormatting.GREEN),
                Component.literal("  Mining 60 (240) • Collections (17) • HOTM (250) • Shards (35)").withStyle(ChatFormatting.GRAY),
                Component.literal("  Divan's Armor+Pendant+Gems+Coatings+Jaded (773) • Equipment (71) • Drill (420)").withStyle(ChatFormatting.GRAY),
                Component.literal("Pure-Fortune Swap (Scatha + Sunny Side + 3rd Jade): 2,134.5 ☘").withStyle(ChatFormatting.YELLOW),
                Component.literal("Theoretical Max (Maniac Miner + Cold + Events): 3,530.5 ☘").withStyle(ChatFormatting.AQUA),
            ),
            clipTop = listTop,
            clipBottom = listBottom,
            mouseX = mouseX,
            mouseY = mouseY,
        )

        drawMiningStatBar(
            graphics = graphics,
            x = left + 10,
            y = y + 75,
            w = areaW - 20,
            symbol = "⸕",
            label = "Mining Speed",
            current = curSpeed,
            optimalMax = MiningHelperCatalog.SPEED_OPTIMAL_MAX,
            barRgb = 0x4CE8D0,
            labelColor = 0xFF66F5E0.toInt(),
            tooltipLines = listOf(
                Component.literal("⸕ Mining Speed").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
                Component.literal("Optimal Permanent Max (Divan's): 8,541 ⸕").withStyle(ChatFormatting.GREEN),
                Component.literal("  HOTM (3,000) • Divan's Drill+Amber Engine+Eff X+Coating+Gems (3,400)").withStyle(ChatFormatting.GRAY),
                Component.literal("  Divan's Armor+8× Amber+Jaded (1,360) • Blue Cheese (60) • Eq/Acc/Islands (721)").withStyle(ChatFormatting.GRAY),
                Component.literal("Theoretical Flat Max (Flowstate + Mineshafts + Events): 11,560 ⸕").withStyle(ChatFormatting.YELLOW),
                Component.literal("With Mining Speed Boost (+300%): 46,240 ⸕").withStyle(ChatFormatting.LIGHT_PURPLE),
            ),
            clipTop = listTop,
            clipBottom = listBottom,
            mouseX = mouseX,
            mouseY = mouseY,
        )

        y += statsHeroH + 10

        // ─── 2×2 LIVE MINING LOADOUT GRID (DRILL, PET, ARMOR, EQUIPMENT) ─────────
        val colW = (areaW - gridGap) / 2
        val rightColX = left + colW + gridGap

        renderMiningDrillCard(graphics, left, y, colW, cardH, profile.bestDrill, listTop, listBottom, mouseX, mouseY)
        renderMiningPetCard(graphics, rightColX, y, colW, cardH, MiningProfile.bestMiningPet(), profile.ownedMiningPets.values.toList(), listTop, listBottom, mouseX, mouseY)

        y += cardH + gridGap

        renderMiningArmorCard(graphics, left, y, colW, cardH, profile.armorPieces, listTop, listBottom, mouseX, mouseY)
        renderMiningEquipmentCard(graphics, rightColX, y, colW, cardH, profile.equipmentPieces, listTop, listBottom, mouseX, mouseY)

        graphics.disableScissor()

        // Draggable scrollbar if needed
        if (maxScroll > 0) {
            scrollTrackX = right - 5
            scrollTrackTop = listTop
            scrollTrackHeight = listHeight
            scrollThumbHeight = max(20, (listHeight.toDouble() * listHeight / totalContentH).toInt()).coerceAtMost(listHeight)
            val thumbY = listTop + ((listHeight - scrollThumbHeight) * (visualScroll / maxScroll)).roundToInt()
            graphics.fill(scrollTrackX, listTop, scrollTrackX + 4, listBottom, 0x44000000)
            graphics.fill(scrollTrackX, thumbY, scrollTrackX + 4, thumbY + scrollThumbHeight, 0x994CE8D0.toInt())
        } else {
            scrollTrackHeight = 0
        }
    }

    private fun drawMiningStatBar(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        symbol: String,
        label: String,
        current: Double?,
        optimalMax: Double,
        barRgb: Int,
        labelColor: Int,
        tooltipLines: List<Component>,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val rowH = 22
        val visTop = max(y, clipTop)
        val visBot = minOf(y + rowH, clipBottom)
        val hovered = mouseX in x until (x + w) && mouseY in visTop until visBot
        if (hovered && visBot > visTop) {
            pendingTooltip = tooltipLines
        }

        val curVal = current ?: 0.0
        val ratio = (curVal / optimalMax).coerceIn(0.0, 1.0)
        val curText = if (current == null) "—" else formatMiningNum(curVal)
        val maxText = formatMiningNum(optimalMax)
        val pctText = String.format(Locale.US, "%.1f%%", ratio * 100.0)

        graphics.text(font, "$symbol $label", x, y, labelColor, true)
        val rightStr = "$curText / $maxText $symbol  ($pctText)"
        val rightColor = when {
            current == null -> 0xFF8C96AA.toInt()
            ratio >= 0.999 -> 0xFF55FF7F.toInt()
            else -> 0xFFE6EEF8.toInt()
        }
        graphics.text(font, rightStr, x + w - font.width(rightStr), y, rightColor, false)

        // Rounded track + colored gradient fill
        val barY = y + 11
        val barH = 7
        fillRounded(graphics, x, barY, w, barH, 2, 0xAA0A0F1A.toInt())
        outlineRounded(graphics, x, barY, w, barH, 2, if (hovered) (0xCC shl 24) or barRgb else 0x553A4B66)
        val fillW = ((w - 2) * ratio).roundToInt()
        if (fillW > 0) {
            fillRounded(graphics, x + 1, barY + 1, fillW, barH - 2, 1, (0xFF shl 24) or barRgb)
        }
    }

    private fun renderMiningDrillCard(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        drill: ScannedDrill,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val visTop = max(y, clipTop)
        val visBot = minOf(y + h, clipBottom)
        val hovered = mouseX in x until (x + w) && mouseY in visTop until visBot
        drawMiningCardFrame(graphics, x, y, w, h, 0xFF5CE1FF.toInt(), hovered)

        graphics.text(font, "DRILL", x + 9, y + 6, 0xFF5CE1FF.toInt(), true)
        val icon = MagicFindIcons.resolve("mining_drill", Items.DIAMOND_PICKAXE, drill.skyblockId.ifBlank { "DIVAN_DRILL" })
        graphics.fakeItem(icon, x + 8, y + 19)

        val textX = x + 29
        val textW = (w - 37).coerceAtLeast(60)
        if (drill.skyblockId.isBlank()) {
            graphics.text(font, "No Drill Scanned", textX, y + 20, 0xFF8C96AA.toInt(), false)
            graphics.text(font, trimToWidth("Hold drill & click Refresh", textW), textX, y + 32, 0xFF6B7B99.toInt(), false)
            return
        }

        val nameCol = rarityColor(drill.rarity)
        graphics.text(font, trimToWidth(drill.displayName, textW), textX, y + 19, nameCol, true)

        val partLine = buildList {
            if (drill.engineName.isNotBlank()) add(drill.engineName.replace(" Engine", ""))
            if (drill.fuelTankName.isNotBlank()) add(drill.fuelTankName.replace(" Fuel Tank", " Tank"))
            if (drill.upgradeModuleName.isNotBlank()) add(drill.upgradeModuleName.replace(" Omelette", ""))
        }.joinToString(" • ").ifBlank { "No drill parts detected" }
        graphics.text(font, trimToWidth(partLine, textW), textX, y + 31, 0xFFB5C4DC.toInt(), false)

        val eff = drill.enchantments["efficiency"] ?: 0
        val pris = drill.enchantments["prismatic"] ?: 0
        val fort = drill.enchantments["fortune"] ?: 0
        val flow = drill.enchantments["ultimate_flowstate"] ?: drill.enchantments["flowstate"] ?: 0
        val enchLine = buildList {
            if (eff > 0) add("Eff $eff")
            if (pris > 0) add("Pris $pris")
            if (fort > 0) add("Fort $fort")
            if (flow > 0) add("Flow $flow")
            if (drill.powderCoated) add("Coated")
            if (drill.polarvoidBooks > 0) add("PV ${drill.polarvoidBooks}/5")
        }.joinToString(" • ").ifBlank { "Enchants: none" }
        graphics.text(font, trimToWidth(enchLine, w - 18), x + 9, y + 46, 0xFF8CFFA8.toInt(), false)

        val perfectCount = drill.gemstones.values.count { it.endsWith(":PERFECT") }
        val gemLine = if (drill.gemstones.isEmpty()) {
            "Gemstones: none"
        } else {
            "Gems: ${drill.gemstones.size} socketed ($perfectCount Perfect)" + if (drill.recombobulated) " • Recomb" else ""
        }
        graphics.text(font, trimToWidth(gemLine, w - 18), x + 9, y + 58, 0xFFD8A8FF.toInt(), false)

        if (hovered && visBot > visTop) {
            val lines = mutableListOf<Component>(
                Component.literal(drill.displayName).withStyle { it.withColor(nameCol and 0xFFFFFF).withBold(true) },
            )
            if (drill.reforge.isNotBlank()) lines += Component.literal("Reforge: ${drill.reforge}").withStyle(ChatFormatting.BLUE)
            if (drill.engineName.isNotBlank()) lines += Component.literal("Engine: ${drill.engineName}").withStyle(ChatFormatting.GOLD)
            if (drill.fuelTankName.isNotBlank()) lines += Component.literal("Tank: ${drill.fuelTankName}").withStyle(ChatFormatting.AQUA)
            if (drill.upgradeModuleName.isNotBlank()) lines += Component.literal("Omelette: ${drill.upgradeModuleName}").withStyle(ChatFormatting.GREEN)
            if (drill.powerScroll.isNotBlank()) lines += Component.literal("Scroll: ${drill.powerScroll}").withStyle(ChatFormatting.YELLOW)
            if (drill.gemstones.isNotEmpty()) {
                lines += Component.literal("Gems: " + drill.gemstones.values.joinToString(", ")).withStyle(ChatFormatting.LIGHT_PURPLE)
            }
            pendingTooltip = lines
        }
    }

    private fun renderMiningPetCard(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        pet: ScannedMiningPet,
        ownedPets: List<ScannedMiningPet>,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val visTop = max(y, clipTop)
        val visBot = minOf(y + h, clipBottom)
        val hovered = mouseX in x until (x + w) && mouseY in visTop until visBot
        drawMiningCardFrame(graphics, x, y, w, h, 0xFF66E8FF.toInt(), hovered)

        graphics.text(font, "PET", x + 9, y + 6, 0xFF66E8FF.toInt(), true)
        val petIconKey = if (pet.petType.isNotBlank()) "mining_pet_${pet.petType.lowercase()}" else "mining_pet_active"
        val icon = MagicFindIcons.resolve(petIconKey, Items.BONE)
        graphics.fakeItem(icon, x + 8, y + 19)

        val textX = x + 29
        val textW = (w - 37).coerceAtLeast(60)
        if (pet.petType.isBlank()) {
            graphics.text(font, "No Mining Pet Scanned", textX, y + 20, 0xFF8C96AA.toInt(), false)
            graphics.text(font, trimToWidth("Open /pets to auto-scan", textW), textX, y + 32, 0xFF6B7B99.toInt(), false)
            return
        }

        val petColor = rarityColor(pet.rarity)
        graphics.text(font, trimToWidth(pet.displayName.ifBlank { pet.petType }, textW), textX, y + 19, petColor, true)
        val heldText = if (pet.heldItemName.isNotBlank()) "Held: ${pet.heldItemName}" else "Held Item: None"
        graphics.text(font, trimToWidth(heldText, textW), textX, y + 31, 0xFFFFD166.toInt(), false)

        val perkHint = when (pet.petType) {
            "SCATHA" -> "Gemstone Fortune + Wormhole + Mining Fortune"
            "GLACITE_GOLEM" -> "+1 Pristine per Frozen Corpse in Shafts"
            "BAL" -> "+2-3 Pristine in Magma Fields • Heat Immunity"
            "MOLE" -> "+150 Mining Speed • Treasure Hunter"
            else -> "Owned Mining Pets: ${ownedPets.size}"
        }
        graphics.text(font, trimToWidth(perkHint, w - 18), x + 9, y + 46, 0xFF98A6BE.toInt(), false)

        val ownedSummary = if (ownedPets.isNotEmpty()) {
            "Scanned: " + ownedPets.joinToString(", ") { it.petType.lowercase().replace("_", " ").replaceFirstChar { c -> c.uppercase() } }
        } else {
            "Open /pets to scan all mining pets"
        }
        graphics.text(font, trimToWidth(ownedSummary, w - 18), x + 9, y + 58, 0xFF6EC8FF.toInt(), false)

        if (hovered && visBot > visTop) {
            val lines = mutableListOf<Component>(
                Component.literal(pet.displayName.ifBlank { pet.petType }).withStyle { it.withColor(petColor and 0xFFFFFF).withBold(true) },
                Component.literal(heldText).withStyle(ChatFormatting.GOLD),
            )
            if (ownedPets.isNotEmpty()) {
                lines += Component.literal("Owned Mining Pets:").withStyle(ChatFormatting.AQUA)
                for (op in ownedPets) {
                    val hi = if (op.heldItemName.isNotBlank()) " (${op.heldItemName})" else ""
                    lines += Component.literal(" • ${op.displayName}$hi").withStyle(ChatFormatting.GRAY)
                }
            }
            pendingTooltip = lines
        }
    }

    private fun renderMiningArmorCard(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        armor: Map<String, ScannedArmorPiece>,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val visTop = max(y, clipTop)
        val visBot = minOf(y + h, clipBottom)
        val hovered = mouseX in x until (x + w) && mouseY in visTop until visBot
        drawMiningCardFrame(graphics, x, y, w, h, 0xFF55FFAA.toInt(), hovered)

        val count = armor.size
        graphics.text(font, "ARMOR ($count/4)", x + 9, y + 6, 0xFF55FFAA.toInt(), true)

        val slots = listOf(
            "HEAD" to Items.GOLDEN_HELMET,
            "CHEST" to Items.GOLDEN_CHESTPLATE,
            "LEGS" to Items.GOLDEN_LEGGINGS,
            "FEET" to Items.GOLDEN_BOOTS,
        )
        var ix = x + 9
        for ((slotKey, fallback) in slots) {
            val piece = armor[slotKey]
            val slotBg = if (piece != null) 0x88162922.toInt() else 0x55101520
            fillRounded(graphics, ix, y + 19, 18, 18, 2, slotBg)
            outlineRounded(graphics, ix, y + 19, 18, 18, 2, if (piece != null) 0xAA55FFAA.toInt() else 0x443A4864)
            if (piece != null) {
                val icon = MagicFindIcons.resolve("mining_armor_${slotKey.lowercase()}", fallback, piece.skyblockId)
                graphics.fakeItem(icon, ix + 1, y + 20)
            }
            ix += 21
        }

        if (count == 0) {
            graphics.text(font, trimToWidth("Wear Divan's or open Wardrobe", w - 18), x + 9, y + 44, 0xFF8C96AA.toInt(), false)
            return
        }

        val pieces = armor.values.toList()
        val jadedCount = pieces.count { it.reforge.equals("Jaded", true) }
        val recombCount = pieces.count { it.recombobulated }
        val coatedCount = pieces.count { it.powderCoated }
        val perfJade = pieces.sumOf { it.countGemsAtLeast("JADE", "PERFECT") }
        val perfAmber = pieces.sumOf { it.countGemsAtLeast("AMBER", "PERFECT") }
        val perfTopaz = pieces.sumOf { it.countGemsAtLeast("TOPAZ", "PERFECT") }

        val line1 = "Jaded $jadedCount/4 • Recomb $recombCount/4 • Coated $coatedCount/4"
        val line2 = "Perfect: $perfJade Jade • $perfAmber Amber • $perfTopaz Topaz"
        graphics.text(font, trimToWidth(line1, w - 18), x + 9, y + 44, 0xFFE2ECFF.toInt(), false)
        graphics.text(font, trimToWidth(line2, w - 18), x + 9, y + 57, 0xFFD8A8FF.toInt(), false)

        if (hovered && visBot > visTop) {
            val lines = mutableListOf<Component>(
                Component.literal("Mining Armor ($count/4)").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD),
            )
            for ((slotKey, _) in slots) {
                val p = armor[slotKey]
                if (p != null) {
                    val gems = p.gemstones.values.count { it.endsWith(":PERFECT") }
                    val coat = if (p.powderCoated) " • Coated" else ""
                    lines += Component.literal(" • ${p.displayName} ($gems Perfect$coat)").withStyle(ChatFormatting.GRAY)
                } else {
                    lines += Component.literal(" • $slotKey: Not scanned").withStyle(ChatFormatting.DARK_GRAY)
                }
            }
            pendingTooltip = lines
        }
    }

    private fun renderMiningEquipmentCard(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        eq: Map<String, ScannedEquipmentPiece>,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val visTop = max(y, clipTop)
        val visBot = minOf(y + h, clipBottom)
        val hovered = mouseX in x until (x + w) && mouseY in visTop until visBot
        drawMiningCardFrame(graphics, x, y, w, h, 0xFFB87BFF.toInt(), hovered)

        val count = eq.size
        graphics.text(font, "EQUIPMENT ($count/4)", x + 9, y + 6, 0xFFB87BFF.toInt(), true)

        val slots = listOf(
            "NECKLACE" to Items.GOLD_NUGGET,
            "CLOAK" to Items.LAPIS_LAZULI,
            "BELT" to Items.EMERALD,
            "GLOVES" to Items.IRON_INGOT,
        )
        var ix = x + 9
        for ((slotKey, fallback) in slots) {
            val piece = eq[slotKey]
            val slotBg = if (piece != null) 0x88241936.toInt() else 0x55101520
            fillRounded(graphics, ix, y + 19, 18, 18, 2, slotBg)
            outlineRounded(graphics, ix, y + 19, 18, 18, 2, if (piece != null) 0xAAB87BFF.toInt() else 0x443A4864)
            if (piece != null) {
                val icon = MagicFindIcons.resolve("mining_eq_${slotKey.lowercase()}", fallback, piece.skyblockId)
                graphics.fakeItem(icon, ix + 1, y + 20)
            }
            ix += 21
        }

        if (count == 0) {
            graphics.text(font, trimToWidth("Open /eq to auto-scan equipment", w - 18), x + 9, y + 44, 0xFF8C96AA.toInt(), false)
            return
        }

        val pieces = eq.values.toList()
        val blazingCount = pieces.count { it.reforge.equals("Blazing", true) }
        val recombCount = pieces.count { it.recombobulated }
        val namesLine = slots.mapNotNull { (k, _) ->
            eq[k]?.displayName?.replace("Blazing ", "")?.replace("Royal ", "")?.replace("Dwarven ", "")
        }.joinToString(" • ")

        graphics.text(font, trimToWidth(namesLine, w - 18), x + 9, y + 44, 0xFFE2ECFF.toInt(), false)
        graphics.text(font, trimToWidth("Blazing $blazingCount/4 • Recomb $recombCount/4", w - 18), x + 9, y + 57, 0xFFFFCA66.toInt(), false)

        if (hovered && visBot > visTop) {
            val lines = mutableListOf<Component>(
                Component.literal("Mining Equipment ($count/4)").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD),
            )
            for ((slotKey, _) in slots) {
                val p = eq[slotKey]
                if (p != null) {
                    val rec = if (p.recombobulated) " • Recomb" else ""
                    lines += Component.literal(" • ${p.displayName}$rec").withStyle(ChatFormatting.GRAY)
                } else {
                    lines += Component.literal(" • $slotKey: Not scanned").withStyle(ChatFormatting.DARK_GRAY)
                }
            }
            pendingTooltip = lines
        }
    }

    private fun drawMiningCardFrame(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        accentColor: Int,
        hovered: Boolean,
    ) {
        val bg = if (isBentoUi) {
            if (hovered) 0xFF1B2232.toInt() else 0xFF131823.toInt()
        } else {
            if (hovered) 0x99192234.toInt() else 0x77121826
        }
        val border = if (hovered) accentColor else if (isBentoUi) 0xFF252B3B.toInt() else argb(accentColor and 0xFFFFFF, 0.42)
        fillRounded(graphics, x, y, w, h, 3, bg)
        outlineRounded(graphics, x, y, w, h, 3, border)
    }

    private fun renderMiningHelper(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val isModern = true
        val profile = MiningProfile.data
        val allEvaluated = MiningHelperCatalog.evaluateAll(profile)

        fun poolFor(st: MiningStage): List<EvaluatedMiningStep> =
            if (st == MiningStage.ALL) allEvaluated else allEvaluated.filter { it.step.stage == st }

        // ─── Row 1: "Mining Helper" + Inline Stage Tabs + "Hide Done" toggle ───
        graphics.text(font, "Mining Helper", left, top + 1, MiningSection.HELPER.accentColor, true)
        var sx = left + font.width("Mining Helper") + 7
        for (st in MiningStage.entries) {
            val pool = poolFor(st)
            val doneCnt = pool.count { it.done }
            val lbl = "${st.shortLabel} ($doneCnt/${pool.size})"
            sx = drawFilterPill(
                graphics = graphics,
                x = sx,
                y = top - 2,
                selected = miningStageFilter == st,
                borderColor = 0xFF4CE8D0.toInt(),
                segments = listOf(lbl to if (miningStageFilter == st) 0xFFFFFFFF.toInt() else 0xFFB0BDD4.toInt()),
                mouseX = mouseX,
                mouseY = mouseY,
            ) {
                miningStageFilter = st
                miningCatFilter = null
                resetScroll()
            } + 3
        }

        val hideLabel = if (miningHideDone) "Hide Done: ON" else "Hide Done: OFF"
        val hideW = font.width(hideLabel) + 10
        val hideX = right - hideW
        if (hideX >= sx) {
            drawFilterPill(
                graphics = graphics,
                x = hideX,
                y = top - 2,
                selected = miningHideDone,
                borderColor = 0xFF55FF7F.toInt(),
                segments = listOf(hideLabel to if (miningHideDone) 0xFF8CFFA8.toInt() else 0xFFC5D0E6.toInt()),
                mouseX = mouseX,
                mouseY = mouseY,
            ) {
                miningHideDone = !miningHideDone
                resetScroll()
            }
        }

        // ─── Hero Stage Progress Banner + "➜ Next Up" ──────────────────────────
        val stagePool = poolFor(miningStageFilter)
        val stageDone = stagePool.count { it.done }
        val stageTotal = stagePool.size.coerceAtLeast(1)
        val stageRatio = stageDone.toDouble() / stageTotal.toDouble()
        val nextUp = stagePool.firstOrNull { !it.done }

        val heroY = top + 17
        val heroH = 40
        val heroW = right - left
        if (isModern) {
            fillRounded(graphics, left, heroY, heroW, heroH, 3, 0xB8101624.toInt())
            outlineGradientRounded(graphics, left, heroY, heroW, heroH, 3, 0x4CE8D0, 0x9B6BFF, 0xCC)
        } else {
            graphics.fill(left, heroY, right, heroY + heroH, 0xFF141925.toInt())
            graphics.outline(left, heroY, heroW, heroH, 0xFF39506E.toInt())
        }

        val pctStr = String.format(Locale.US, "%.1f%%", stageRatio * 100.0)
        val countStr = "$stageDone / $stageTotal  ($pctStr)"
        val countW = font.width(countStr)
        val titleStr = "${miningStageFilter.title}  "
        graphics.text(font, titleStr, left + 9, heroY + 5, 0xFFFFFFFF.toInt(), true)
        val subX = left + 9 + font.width(titleStr)
        val subMaxW = (right - countW - 14 - subX).coerceAtLeast(0)
        if (subMaxW > 40) {
            graphics.text(font, trimToWidth("(${miningStageFilter.subtitle})", subMaxW), subX, heroY + 5, 0xFF8C96AA.toInt(), false)
        }
        graphics.text(font, countStr, right - countW - 9, heroY + 5, 0xFF55F5DC.toInt(), true)

        drawSleekProgressBar(graphics, left + 9, heroY + 17, heroW - 18, 5, stageRatio)

        val nextText = if (nextUp != null) {
            "➜ Next Up (#${nextUp.step.id}): ${nextUp.step.title}"
        } else {
            "✓ Stage 100% Complete! GG!"
        }
        val nextColor = if (nextUp != null) 0xFFFFD866.toInt() else 0xFF55FF7F.toInt()
        graphics.text(font, trimToWidth(nextText, heroW - 18), left + 9, heroY + 26, nextColor, false)

        // ─── Category Filter Chips (only categories present in current stage) ──
        val catY = heroY + heroH + 5
        val presentCats = stagePool.map { it.step.category }.distinct()
        var cx = left
        cx = drawCompactChip(graphics, cx, catY, "All", miningCatFilter == null, 0xFF5CE1FF.toInt(), mouseX, mouseY) {
            miningCatFilter = null
            resetScroll()
        } + 3
        for (cat in presentCats) {
            val chipW = font.width(cat.label) + 8
            if (cx + chipW > right) break
            cx = drawCompactChip(graphics, cx, catY, cat.label, miningCatFilter == cat, cat.color, mouseX, mouseY) {
                miningCatFilter = if (miningCatFilter == cat) null else cat
                resetScroll()
            } + 3
        }

        // ─── Filtered Scrollable Checklist Rows ────────────────────────────────
        val query = searchQuery.trim()
        val visibleSteps = stagePool.filter { ev ->
            if (miningHideDone && ev.done) return@filter false
            if (miningCatFilter != null && ev.step.category != miningCatFilter) return@filter false
            if (query.isNotEmpty() &&
                !ev.step.title.contains(query, true) &&
                !ev.step.detail.contains(query, true) &&
                !ev.step.category.label.contains(query, true)
            ) return@filter false
            true
        }

        val listTop = catY + 17
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(30)
        val scrollbarReserve = 9
        val areaRight = right - scrollbarReserve
        val areaW = (areaRight - left).coerceAtLeast(140)

        if (visibleSteps.isEmpty()) {
            maxScroll = 0
            targetScroll = 0.0
            visualScroll = 0.0
            graphics.text(font, "No matching Mining Helper steps.", left, listTop + 8, 0xFF8C96AA.toInt(), false)
            return
        }

        val rowH = 30
        val rowGap = 4
        val totalHeight = visibleSteps.size * (rowH + rowGap)
        maxScroll = (totalHeight - listHeight).coerceAtLeast(0)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        graphics.enableScissor(left, listTop, areaRight + 1, listBottom)
        var cursorY = listTop - scrollPx
        for (ev in visibleSteps) {
            val step = ev.step
            if (cursorY + rowH >= listTop && cursorY <= listBottom) {
                val isNext = nextUp != null && nextUp.step.id == step.id
                val visTop = max(cursorY, listTop)
                val visBot = minOf(cursorY + rowH, listBottom)
                val hovered = mouseX in left until areaRight && mouseY in visTop until visBot

                val bg = when {
                    ev.done && hovered -> 0x99163223.toInt()
                    ev.done -> 0x7710241A
                    isNext && hovered -> 0xAA173644.toInt()
                    isNext -> 0x88122A36.toInt()
                    hovered -> 0x991B2436.toInt()
                    else -> 0x66121724
                }
                val border = when {
                    ev.done -> 0xAA3CC96E.toInt()
                    isNext -> 0xDD4CE8D0.toInt()
                    hovered -> 0xAA5CE1FF.toInt()
                    else -> 0x553A4864
                }
                if (isModern) {
                    fillRounded(graphics, left, cursorY, areaW, rowH, 2, bg)
                    outlineRounded(graphics, left, cursorY, areaW, rowH, 2, border)
                } else {
                    graphics.fill(left, cursorY, left + areaW, cursorY + rowH, bg)
                    graphics.outline(left, cursorY, areaW, rowH, border)
                }

                // Checkbox box on the left
                val boxX = left + 7
                val boxY = cursorY + 8
                val boxSize = 13
                fillRounded(graphics, boxX, boxY, boxSize, boxSize, 2, if (ev.done) 0xFF1D6B3C.toInt() else 0xFF0E131E.toInt())
                outlineRounded(graphics, boxX, boxY, boxSize, boxSize, 2, if (ev.done) 0xFF55FF7F.toInt() else 0xFF4B5D82.toInt())
                if (ev.done) {
                    graphics.text(font, "✓", boxX + 3, boxY + 2, 0xFFFFFFFF.toInt(), true)
                }

                // Right-side tags: Category pill + optional /bz or /ahs pill + AUTO badge
                var rightEdge = left + areaW - 6
                val catLabel = step.category.label
                val catW = font.width(catLabel) + 8
                val catX = rightEdge - catW
                val catPillY = cursorY + 4
                fillRounded(graphics, catX, catPillY, catW, 12, 2, argb(step.category.color and 0xFFFFFF, 0.16))
                outlineRounded(graphics, catX, catPillY, catW, 12, 2, argb(step.category.color and 0xFFFFFF, 0.55))
                graphics.text(font, catLabel, catX + 4, catPillY + 2, step.category.color, false)
                rightEdge = catX - 4

                var cmdHovered = false
                if (!step.searchCommand.isNullOrBlank() && !ev.done) {
                    val cmdTag = step.searchCommand.substringBefore(" ")
                    val cmdW = font.width(cmdTag) + 8
                    val cmdX = rightEdge - cmdW
                    cmdHovered = mouseX in cmdX until (cmdX + cmdW) && mouseY in max(catPillY, listTop) until minOf(catPillY + 12, listBottom)
                    fillRounded(graphics, cmdX, catPillY, cmdW, 12, 2, if (cmdHovered) 0xCC4A3914.toInt() else 0x992A2210.toInt())
                    outlineRounded(graphics, cmdX, catPillY, cmdW, 12, 2, 0xCCFFD155.toInt())
                    graphics.text(font, cmdTag, cmdX + 4, catPillY + 2, 0xFFFFD866.toInt(), false)
                    if (visBot > visTop) {
                        clickRegions += ClickRegion(cmdX, max(catPillY, listTop), cmdW, (minOf(catPillY + 12, listBottom) - max(catPillY, listTop)).coerceAtLeast(1)) {
                            MiningHelperCatalog.runSafeSearchCommand(step.searchCommand)
                        }
                    }
                    rightEdge = cmdX - 4
                }

                if (ev.autoDetected) {
                    val autoLbl = "AUTO"
                    val autoW = font.width(autoLbl) + 6
                    val autoX = rightEdge - autoW
                    fillRounded(graphics, autoX, catPillY, autoW, 12, 2, 0x99163A26.toInt())
                    outlineRounded(graphics, autoX, catPillY, autoW, 12, 2, 0xAA55FF7F.toInt())
                    graphics.text(font, autoLbl, autoX + 3, catPillY + 2, 0xFF7BFFAA.toInt(), false)
                    rightEdge = autoX - 4
                } else if (isNext) {
                    val nextLbl = "NEXT"
                    val nextW = font.width(nextLbl) + 6
                    val nextX = rightEdge - nextW
                    fillRounded(graphics, nextX, catPillY, nextW, 12, 2, 0x99143742.toInt())
                    outlineRounded(graphics, nextX, catPillY, nextW, 12, 2, 0xCC5CE1FF.toInt())
                    graphics.text(font, nextLbl, nextX + 3, catPillY + 2, 0xFF5CE1FF.toInt(), false)
                    rightEdge = nextX - 4
                }

                // Title line: #id + step title
                val textX = boxX + boxSize + 7
                val titleMaxW = (rightEdge - textX - 4).coerceAtLeast(40)
                val numStr = "#${step.id} "
                val numCol = if (ev.done) 0xFF55FF7F.toInt() else 0xFF7B8CA8.toInt()
                graphics.text(font, numStr, textX, cursorY + 5, numCol, false)
                val titleCol = if (ev.done) 0xFF9BE8B4.toInt() else 0xFFEEF4FF.toInt()
                graphics.text(font, trimToWidth(step.title, (titleMaxW - font.width(numStr)).coerceAtLeast(24)), textX + font.width(numStr), cursorY + 5, titleCol, !ev.done)

                // Detail / live auto-progress line
                val subLine = if (ev.autoNote.isNotBlank() && !ev.done) {
                    "${ev.autoNote} • ${step.detail}"
                } else {
                    step.detail
                }
                val subCol = if (ev.done) 0xFF729680.toInt() else 0xFF98A6BE.toInt()
                graphics.text(font, trimToWidth(subLine, (left + areaW - textX - 8).coerceAtLeast(40)), textX, cursorY + 17, subCol, false)

                if (hovered && visBot > visTop) {
                    val tip = mutableListOf<Component>(
                        Component.literal("#${step.id} ${step.title}").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
                        Component.literal(step.detail).withStyle(ChatFormatting.GRAY),
                    )
                    if (ev.autoNote.isNotBlank()) {
                        tip += Component.literal("In-game scan: ${ev.autoNote}")
                            .withStyle(if (ev.autoDetected) ChatFormatting.GREEN else ChatFormatting.YELLOW)
                    }
                    tip += Component.literal(
                        if (!step.searchCommand.isNullOrBlank()) {
                            "Left-click: toggle checkmark  |  Right-click: ${step.searchCommand}"
                        } else {
                            "Left-click: toggle checkmark"
                        },
                    ).withStyle(ChatFormatting.YELLOW)
                    pendingTooltip = tip
                }

                if (!cmdHovered && visBot > visTop) {
                    clickRegions += ClickRegion(
                        x = left,
                        y = visTop,
                        w = areaW,
                        h = visBot - visTop,
                        onRightClick = step.searchCommand?.let { cmd -> { MiningHelperCatalog.runSafeSearchCommand(cmd) } },
                        onClick = { MiningHelperCatalog.toggleManual(step.id, ev.done) },
                    )
                }
            }
            cursorY += rowH + rowGap
        }
        graphics.disableScissor()

        // Draggable scrollbar
        if (maxScroll > 0) {
            scrollTrackX = right - 5
            scrollTrackTop = listTop
            scrollTrackHeight = listHeight
            scrollThumbHeight = max(20, (listHeight.toDouble() * listHeight / totalHeight).toInt()).coerceAtMost(listHeight)
            val thumbY = listTop + ((listHeight - scrollThumbHeight) * (visualScroll / maxScroll)).roundToInt()
            val trackHover = isInside(mouseX, mouseY, scrollTrackX - 2, listTop, 8, listHeight)
            graphics.fill(scrollTrackX, listTop, scrollTrackX + 4, listBottom, 0x44000000)
            val thumbColor = when {
                draggingScrollbar -> MiningSection.OVERVIEW.accentColor
                trackHover -> 0xCC7B92BA.toInt()
                else -> 0x885C6E90.toInt()
            }
            graphics.fill(scrollTrackX, thumbY, scrollTrackX + 4, thumbY + scrollThumbHeight, thumbColor)
        } else {
            scrollTrackHeight = 0
        }
    }

    private fun drawCompactChip(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        label: String,
        selected: Boolean,
        color: Int,
        mouseX: Int,
        mouseY: Int,
        onClick: () -> Unit,
    ): Int {
        val w = font.width(label) + 8
        val h = 13
        val hovered = isInside(mouseX, mouseY, x, y, w, h)
        val bg = when {
            selected -> argb(color and 0xFFFFFF, 0.28)
            hovered -> argb(color and 0xFFFFFF, 0.16)
            else -> 0x66121826
        }
        val border = if (selected || hovered) color else 0x553A4864
        fillRounded(graphics, x, y, w, h, 2, bg)
        outlineRounded(graphics, x, y, w, h, 2, border)
        graphics.text(font, label, x + 4, y + 2, if (selected) 0xFFFFFFFF.toInt() else color, false)
        clickRegions += ClickRegion(x, y, w, h, onClick = onClick)
        return x + w
    }

    private fun formatMiningNum(value: Double): String {
        val rounded = (value * 100.0).roundToInt() / 100.0
        return if (abs(rounded - rounded.toLong().toDouble()) < 0.005) {
            String.format(Locale.US, "%,d", rounded.toLong())
        } else {
            String.format(Locale.US, "%,.1f", rounded)
        }
    }

    private fun rarityColor(rarity: String): Int = when (rarity.uppercase()) {
        "DIVINE" -> 0xFF55FFFF.toInt()
        "MYTHIC" -> 0xFFFF55FF.toInt()
        "LEGENDARY" -> 0xFFFFAA00.toInt()
        "EPIC" -> 0xFFAA55FF.toInt()
        "RARE" -> 0xFF5555FF.toInt()
        "UNCOMMON" -> 0xFF55FF55.toInt()
        else -> 0xFFE6EEF8.toInt()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // SLAYERS TAB — MULTI-SLAYER OVERVIEW, PER-SLAYER QOL & HUD TOOLS (0.8.0)
    // ═══════════════════════════════════════════════════════════════════════════

    private fun renderSlayersTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        if (isBentoUi) {
            if (activeSlayerSection == SlayerSubSection.HUD_TOOLS) {
                renderBentoSlayersHudTools(graphics, left, top, right, bottom, mouseX, mouseY)
            } else {
                activeSlayerSection.slayerType?.let { selectedBentoSlayer = it }
                renderBentoSlayersDashboard(graphics, left, top, right, bottom, mouseX, mouseY)
            }
            return
        }
        when (activeSlayerSection) {
            SlayerSubSection.OVERVIEW -> renderSlayersOverview(graphics, left, top, right, bottom, mouseX, mouseY)
            SlayerSubSection.HUD_TOOLS -> renderSlayersHudTools(graphics, left, top, right, bottom, mouseX, mouseY)
            else -> {
                val type = activeSlayerSection.slayerType ?: SlayerType.ENDERMAN
                renderSingleSlayerTab(graphics, type, left, top, right, bottom, mouseX, mouseY)
            }
        }
    }

    /**
     * Concept B (Obsidian Bento) Slayers Dashboard:
     * - Top Row: Hero Boss & Level Tile (real MC icon + T1..T5 pills + LVL / Not Synced + 4 stat cells) + Quick Actions Tile (pill switches)
     * - Middle Row: 6-Slayer Horizontal Selector Strip with REAL Minecraft item icons + HUD field pills
     * - Bottom Row: 2-Column <Slayer> QOL & Features (with sliding pill switches) + RNG Drops Bento Tile
     */
    private fun renderBentoSlayersDashboard(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        val accent = bentoAccent()
        val type = selectedBentoSlayer
        val entry = SlayerProfile.entryFor(type)
        val qolToggles = buildPerSlayerToggles(type)
        val rngDrops = SlayerProfile.rngDropsFor(type).ifEmpty { SlayerProfile.rngDropsFor(null) }
        val showingAllDrops = SlayerProfile.rngDropsFor(type).isEmpty() && rngDrops.isNotEmpty()

        val listTop = top
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(100)

        val heroRowH = 84
        val stripSectionH = 56
        val toggleRows = (qolToggles.size + 1) / 2
        val qolCardH = (24 + toggleRows * 35 + 6).coerceAtLeast(116)
        val totalContentH = heroRowH + 8 + stripSectionH + 8 + qolCardH + 10

        maxScroll = (totalContentH - listHeight).coerceAtLeast(0)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        val areaRight = if (maxScroll > 0) right - 8 else right
        val areaW = (areaRight - left).coerceAtLeast(220)
        val colGap = 8
        val leftColW = ((areaW - colGap) * 0.68).roundToInt().coerceAtLeast(180)
        val rightColX = left + leftColW + colGap
        val rightColW = (left + areaW - rightColX).coerceAtLeast(110)

        graphics.enableScissor(left, listTop, areaRight + 1, listBottom)
        var y = listTop - scrollPx

        val borderCol = bentoBorderCol()

        // ─── ROW 1 LEFT: HERO BOSS & LEVEL BENTO TILE ────────────────────────────
        drawBentoCard(graphics, left, y, leftColW, heroRowH, hovered = false, borderColor = argb(accent and 0xFFFFFF, 0.50))

        val unscanned = entry.xpToNextLevel < 0L && entry.level == 0
        val lvl = entry.level.coerceIn(0, type.maxLevel)
        val tier = entry.selectedTier.coerceIn(1, type.maxTier)
        val aatrox = cfg.slayerAatroxBonus && type != SlayerType.VAMPIRE
        val xpLeft = SlayerProfile.remainingXpToNextLevel(type)
        val xpRatio = if (unscanned) 0.0 else SlayerProfile.levelProgressRatio(type)
        val killsNeeded = SlayerProfile.killsNeededForNextLevel(type, tier, aatrox)
        val avgSec = SlayerProfile.averageKillTimeSec(type)

        // Real MC icon + Slayer Title + T1..T4/T5 Tier Pills
        graphics.fakeItem(slayerItemStack(type), left + 8, y + 6)
        var trx = left + leftColW - 8
        for (t in type.maxTier downTo 1) {
            val sel = tier == t
            val tl = "T$t"
            val tw = textW(tl, sel) + 8
            trx -= tw
            val visTop = max(y + 6, listTop)
            val visBot = minOf(y + 19, listBottom)
            val thov = mouseX in trx until (trx + tw) && mouseY in visTop until visBot
            fillRounded(graphics, trx, y + 6, tw, 13, 2, if (sel) argb(accent and 0xFFFFFF, 0.28) else bentoSubCardBg(thov))
            outlineRounded(graphics, trx, y + 6, tw, 13, 2, if (sel) accent else borderCol)
            drawText(graphics, tl, trx + 4, y + 8, if (sel) 0xFFFFFFFF.toInt() else 0xFF9CA3AF.toInt(), sel)
            if (visBot > visTop) {
                clickRegions += ClickRegion(trx, visTop, tw, visBot - visTop) {
                    entry.selectedTier = t
                    SlayerProfile.setLastActiveSlayer(type)
                    SlayerProfile.save()
                }
            }
            trx -= 3
        }

        val nameMaxW = (trx - (left + 28) - 4).coerceAtLeast(48)
        drawText(graphics, trimToWidth(type.displayName, nameMaxW), left + 28, y + 8, 0xFFF8FAFC.toInt(), true)

        // Level badge (LVL 7 → 8 / LVL 9 MAX / Not Synced) + XP Left right text
        val lvlText = when {
            unscanned -> "Not Synced"
            lvl >= type.maxLevel -> "LVL ${type.maxLevel} MAX"
            else -> "LVL $lvl → ${lvl + 1}"
        }
        val lvlPillW = textW(lvlText, !unscanned) + 10
        val lvlBg = when {
            unscanned -> bentoSubCardBg()
            lvl >= type.maxLevel -> 0xFF173D2A.toInt()
            else -> argb(accent and 0xFFFFFF, 0.22)
        }
        val lvlBorder = when {
            unscanned -> borderCol
            lvl >= type.maxLevel -> 0xFF4CE88A.toInt()
            else -> accent
        }
        val lvlCol = when {
            unscanned -> 0xFF9CA3AF.toInt()
            lvl >= type.maxLevel -> 0xFF8CFFA8.toInt()
            else -> brighten(accent)
        }
        fillRounded(graphics, left + 9, y + 23, lvlPillW, 12, 2, lvlBg)
        outlineRounded(graphics, left + 9, y + 23, lvlPillW, 12, 2, lvlBorder)
        drawText(graphics, lvlText, left + 14, y + 25, lvlCol, !unscanned)

        val xpRightStr = when {
            unscanned -> "Run /call maddox or kill 1 boss"
            lvl >= type.maxLevel -> "Max Level Reached!"
            xpLeft >= 0L -> String.format(Locale.US, "%,d XP left", xpLeft)
            else -> "Run /call maddox"
        }
        val xpRightMaxW = (leftColW - lvlPillW - 24).coerceAtLeast(40)
        val trimmedXp = trimToWidth(xpRightStr, xpRightMaxW)
        drawText(graphics, trimmedXp, left + leftColW - textW(trimmedXp) - 9, y + 25, if (unscanned) 0xFF9CA3AF.toInt() else 0xFFD1D5DB.toInt(), false)

        // Sleek XP progress bar
        val barX = left + 9
        val barY = y + 38
        val barW = leftColW - 18
        fillRounded(graphics, barX, barY, barW, 5, 2, 0xFF0C1018.toInt())
        outlineRounded(graphics, barX, barY, barW, 5, 2, borderCol)
        val fillW = ((barW - 2) * xpRatio.coerceIn(0.0, 1.0)).roundToInt()
        if (fillW > 0) {
            fillRounded(graphics, barX + 1, barY + 1, fillW, 3, 1, if (lvl >= type.maxLevel) 0xFF4CE88A.toInt() else accent)
        }

        // 4 Compact Stat Cells (Left | Avg5 | Best | ETA)
        val statY = y + 47
        val statH = 29
        val statGap = 5
        val statW = (leftColW - 18 - statGap * 3) / 4
        val leftVal = when {
            unscanned -> "—"
            lvl >= type.maxLevel -> "MAX"
            xpLeft >= 0L -> String.format(Locale.US, "%,d× T%d", killsNeeded, tier)
            else -> "—"
        }
        val avgVal = if (avgSec != null) String.format(Locale.US, "%.1fs", avgSec) else "—"
        val bestVal = if (entry.bestKillTimeMs > 0L) String.format(Locale.US, "%.1fs", entry.bestKillTimeMs / 1000.0) else "—"
        val etaVal = when {
            unscanned -> "—"
            lvl >= type.maxLevel -> "GG!"
            avgSec != null && killsNeeded > 0 -> SlayerHudRenderer.formatEta((killsNeeded * avgSec).toLong())
            else -> "—"
        }
        val statCells = listOf(
            Triple("Left", leftVal, 0xFFFFD866.toInt()),
            Triple("Avg5", avgVal, 0xFF7BFFB0.toInt()),
            Triple("Best", bestVal, accent),
            Triple("ETA", etaVal, 0xFFD8B8FF.toInt()),
        )
        var sx = left + 9
        for ((lbl, valTxt, col) in statCells) {
            fillRounded(graphics, sx, statY, statW, statH, 2, bentoSubCardBg())
            outlineRounded(graphics, sx, statY, statW, statH, 2, borderCol)
            drawText(graphics, lbl, sx + 5, statY + 4, 0xFF9CA3AF.toInt(), false)
            drawText(graphics, trimToWidth(valTxt, statW - 8), sx + 5, statY + 15, col, true)
            sx += statW + statGap
        }

        // ─── ROW 1 RIGHT: QUICK ACTIONS BENTO TILE (with Sliding Pill Switches!) ───
        drawBentoCard(graphics, rightColX, y, rightColW, heroRowH, hovered = false, borderColor = borderCol)

        val qaPad = 8
        val qaInnerW = rightColW - qaPad * 2
        val halfBtnGap = 5
        val halfBtnW = (qaInnerW - halfBtnGap) / 2

        // Row A: Call Maddox | Move HUDs
        val btn1Y = y + 7
        val btn1H = 18
        val b1VisTop = max(btn1Y, listTop)
        val b1VisBot = minOf(btn1Y + btn1H, listBottom)
        val maddoxHov = mouseX in (rightColX + qaPad) until (rightColX + qaPad + halfBtnW) && mouseY in b1VisTop until b1VisBot
        fillRounded(graphics, rightColX + qaPad, btn1Y, halfBtnW, btn1H, 3, bentoSubCardBg(maddoxHov))
        outlineRounded(graphics, rightColX + qaPad, btn1Y, halfBtnW, btn1H, 3, if (maddoxHov) accent else borderCol)
        val madLbl = trimToWidth("Call Maddox", halfBtnW - 6)
        drawText(graphics, madLbl, rightColX + qaPad + (halfBtnW - textW(madLbl)) / 2, btn1Y + 5, 0xFFE6F0FF.toInt(), false)
        if (b1VisBot > b1VisTop) {
            clickRegions += ClickRegion(rightColX + qaPad, b1VisTop, halfBtnW, b1VisBot - b1VisTop) {
                minecraft.gui.setScreen(null)
                minecraft.connection?.sendCommand("call maddox")
            }
        }

        val moveX = rightColX + qaPad + halfBtnW + halfBtnGap
        val moveHov = mouseX in moveX until (moveX + halfBtnW) && mouseY in b1VisTop until b1VisBot
        fillRounded(graphics, moveX, btn1Y, halfBtnW, btn1H, 3, bentoSubCardBg(moveHov))
        outlineRounded(graphics, moveX, btn1Y, halfBtnW, btn1H, 3, if (moveHov) accent else borderCol)
        val mvLbl = trimToWidth("Move HUDs", halfBtnW - 6)
        drawText(graphics, mvLbl, moveX + (halfBtnW - textW(mvLbl)) / 2, btn1Y + 5, 0xFFE6F0FF.toInt(), false)
        if (b1VisBot > b1VisTop) {
            clickRegions += ClickRegion(moveX, b1VisTop, halfBtnW, b1VisBot - b1VisTop) {
                minecraft.gui.setScreen(OverlayPositionScreen(this, OverlayPositionScreen.Target.SLAYER_BOSS))
            }
        }

        // Row B: HUD & Tools -> (plus compact Test button for Enderman)
        val btn2Y = y + 29
        val btn2H = 16
        val b2VisTop = max(btn2Y, listTop)
        val b2VisBot = minOf(btn2Y + btn2H, listBottom)
        val testW = if (type == SlayerType.ENDERMAN) 34 else 0
        val hudToolsW = qaInnerW - (if (testW > 0) testW + 4 else 0)
        val htHov = mouseX in (rightColX + qaPad) until (rightColX + qaPad + hudToolsW) && mouseY in b2VisTop until b2VisBot
        fillRounded(graphics, rightColX + qaPad, btn2Y, hudToolsW, btn2H, 3, bentoSubCardBg(htHov))
        outlineRounded(graphics, rightColX + qaPad, btn2Y, hudToolsW, btn2H, 3, if (htHov) accent else borderCol)
        val htLbl = trimToWidth("HUD & Tools  →", hudToolsW - 8)
        drawText(graphics, htLbl, rightColX + qaPad + (hudToolsW - textW(htLbl)) / 2, btn2Y + 4, if (htHov) 0xFFFFFFFF.toInt() else 0xFFD1D5DB.toInt(), false)
        if (b2VisBot > b2VisTop) {
            clickRegions += ClickRegion(rightColX + qaPad, b2VisTop, hudToolsW, b2VisBot - b2VisTop) {
                activeSlayerSection = SlayerSubSection.HUD_TOOLS
                resetScroll()
            }
        }
        if (testW > 0) {
            val tx = rightColX + qaPad + hudToolsW + 4
            val tHov = mouseX in tx until (tx + testW) && mouseY in b2VisTop until b2VisBot
            fillRounded(graphics, tx, btn2Y, testW, btn2H, 3, if (tHov) 0xFF3E2025.toInt() else 0xFF28171B.toInt())
            outlineRounded(graphics, tx, btn2Y, testW, btn2H, 3, if (tHov) 0xFFFF7A7A.toInt() else 0xFF5A2E36.toInt())
            drawText(graphics, "Test", tx + (testW - textW("Test")) / 2, btn2Y + 4, 0xFFFFB0B0.toInt(), false)
            if (b2VisBot > b2VisTop) {
                clickRegions += ClickRegion(tx, b2VisTop, testW, b2VisBot - b2VisTop) {
                    SlayerTracker.triggerTestBanner()
                }
            }
        }

        // Row C & D: Aatrox +25% & Island-Only HUD Pill Switches
        val qaToggles = listOf(
            Triple("Aatrox +25%", cfg.slayerAatroxBonus) {
                cfg.slayerAatroxBonus = !cfg.slayerAatroxBonus; SkydreamsConfig.save()
            },
            Triple("Island-Only HUD", cfg.slayerProgressOnlyOnSlayerIsland) {
                cfg.slayerProgressOnlyOnSlayerIsland = !cfg.slayerProgressOnlyOnSlayerIsland; SkydreamsConfig.save()
            },
        )
        var ty = y + 49
        for ((lbl, on, act) in qaToggles) {
            val visTop = max(ty, listTop)
            val visBot = minOf(ty + 15, listBottom)
            val hov = mouseX in (rightColX + qaPad) until (rightColX + rightColW - qaPad) && mouseY in visTop until visBot
            if (hov) {
                fillRounded(graphics, rightColX + qaPad - 2, ty, qaInnerW + 4, 15, 2, bentoSubCardBg(true))
            }
            drawText(graphics, trimToWidth(lbl, qaInnerW - 32), rightColX + qaPad, ty + 3, if (on) 0xFFF3F4F6.toInt() else 0xFF9CA3AF.toInt(), false)
            drawPillSwitch(graphics, rightColX + rightColW - qaPad - 26, ty + 1, on, accent)
            if (visBot > visTop) {
                clickRegions += ClickRegion(rightColX + qaPad - 2, visTop, qaInnerW + 4, visBot - visTop, onClick = act)
            }
            ty += 16
        }

        y += heroRowH + 8

        // ─── ROW 2: 6-SLAYER HORIZONTAL SELECTOR STRIP (REAL MC ITEM ICONS!) ─────
        drawText(graphics, "SELECT SLAYER", left, y + 1, 0xFF9CA3AF.toInt(), true)

        // Compact HUD Fields toggles right-aligned on the selector header
        val hudPills = listOf(
            Triple("ETA", cfg.slayerHudShowEta) { cfg.slayerHudShowEta = !cfg.slayerHudShowEta; SkydreamsConfig.save() },
            Triple("Kills", cfg.slayerHudShowKillsToLevel) { cfg.slayerHudShowKillsToLevel = !cfg.slayerHudShowKillsToLevel; SkydreamsConfig.save() },
            Triple("Avg5", cfg.slayerHudShowAvgTime) { cfg.slayerHudShowAvgTime = !cfg.slayerHudShowAvgTime; SkydreamsConfig.save() },
        )
        var hpx = left + areaW
        for ((lbl, on, act) in hudPills) {
            val pw = textW(lbl) + 8
            hpx -= pw
            val visTop = max(y - 1, listTop)
            val visBot = minOf(y + 11, listBottom)
            val hov = mouseX in hpx until (hpx + pw) && mouseY in visTop until visBot
            fillRounded(graphics, hpx, y - 1, pw, 12, 2, if (on) argb(accent and 0xFFFFFF, 0.22) else bentoCardBg(hov))
            outlineRounded(graphics, hpx, y - 1, pw, 12, 2, if (on) accent else borderCol)
            drawText(graphics, lbl, hpx + 4, y + 1, if (on) 0xFFFFFFFF.toInt() else 0xFF9CA3AF.toInt(), false)
            if (visBot > visTop) {
                clickRegions += ClickRegion(hpx, visTop, pw, visBot - visTop, onClick = act)
            }
            hpx -= 4
        }
        val hudLbl = "HUD: "
        drawText(graphics, hudLbl, hpx - textW(hudLbl) + 2, y + 1, 0xFF6B7280.toInt(), false)

        val stripY = y + 14
        val stripH = 42
        val stripGap = 5
        val allTypes = SlayerType.entries
        val cardW = (areaW - stripGap * (allTypes.size - 1)) / allTypes.size
        for (i in allTypes.indices) {
            val st = allTypes[i]
            val cx = left + i * (cardW + stripGap)
            val selected = st == type
            val visTop = max(stripY, listTop)
            val visBot = minOf(stripY + stripH, listBottom)
            val hov = mouseX in cx until (cx + cardW) && mouseY in visTop until visBot

            val stEntry = SlayerProfile.entryFor(st)
            val stUnscanned = stEntry.xpToNextLevel < 0L && stEntry.level == 0
            val bg = when {
                selected -> argb(accent and 0xFFFFFF, 0.16)
                hov -> bentoCardBg(hovered = true)
                else -> bentoCardBg(hovered = false)
            }
            val border = when {
                selected -> accent
                hov -> brighten(borderCol)
                else -> borderCol
            }
            drawBentoCard(graphics, cx, stripY, cardW, stripH, hovered = false, borderColor = border, bgColor = bg)

            // Small glowing indicator dot on active/selected slayer
            if (selected) {
                graphics.fill(cx + cardW - 6, stripY + 4, cx + cardW - 3, stripY + 7, accent)
            } else if (!stUnscanned) {
                graphics.fill(cx + cardW - 6, stripY + 4, cx + cardW - 3, stripY + 7, 0xFF3FD67A.toInt())
            }

            // Real MC Item Icon centered at top
            graphics.fakeItem(slayerItemStack(st), cx + (cardW - 16) / 2, stripY + 3)

            // Short Name centered
            val shortLbl = trimToWidth(st.shortName, cardW - 6)
            drawText(graphics, shortLbl, cx + (cardW - textW(shortLbl, selected)) / 2, stripY + 21, if (selected) 0xFFFFFFFF.toInt() else 0xFFD1D5DB.toInt(), selected)

            // Level or muted "—" when unscanned
            val subTxt = if (stUnscanned) "—" else "LVL ${stEntry.level.coerceIn(0, st.maxLevel)}"
            val subCol = when {
                stUnscanned -> 0xFF6B7280.toInt()
                selected -> accent
                else -> 0xFF9CA3AF.toInt()
            }
            drawText(graphics, subTxt, cx + (cardW - textW(subTxt)) / 2, stripY + 31, subCol, false)

            if (visBot > visTop) {
                clickRegions += ClickRegion(cx, visTop, cardW, visBot - visTop) {
                    selectedBentoSlayer = st
                    activeSlayerSection = SlayerSubSection.entries.firstOrNull { it.slayerType == st } ?: SlayerSubSection.OVERVIEW
                    resetScroll()
                }
            }
        }

        y += stripSectionH + 8

        // ─── ROW 3 LEFT: <SLAYER> QOL & FEATURES BENTO TILE (Sliding Pill Switches) ───
        drawBentoCard(graphics, left, y, leftColW, qolCardH, hovered = false, borderColor = borderCol)
        drawText(graphics, "${type.shortName} QOL & Features", left + 9, y + 7, 0xFFF8FAFC.toInt(), true)

        val resetSessLbl = "Reset Session"
        val resetSessW = textW(resetSessLbl)
        val rsX = left + leftColW - resetSessW - 9
        val rsVisTop = max(y + 6, listTop)
        val rsVisBot = minOf(y + 17, listBottom)
        val rsHov = mouseX in rsX until (rsX + resetSessW) && mouseY in rsVisTop until rsVisBot
        drawText(graphics, resetSessLbl, rsX, y + 7, if (rsHov) 0xFFFF8585.toInt() else 0xFF9CA3AF.toInt(), false)
        if (rsVisBot > rsVisTop) {
            clickRegions += ClickRegion(rsX, rsVisTop, resetSessW, rsVisBot - rsVisTop) {
                SlayerProfile.resetSession(type)
                settingsFeedback = "✓ ${type.shortName} session cleared!"
                settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
            }
        }

        val tGap = 6
        val tColW = (leftColW - 18 - tGap) / 2
        val tRowH = 30
        val tStartY = y + 22
        for (i in qolToggles.indices) {
            val col = i % 2
            val row = i / 2
            val tx = left + 9 + col * (tColW + tGap)
            val tty = tStartY + row * (tRowH + 5)
            val (tTitle, tDesc, stateAndAction) = qolToggles[i]
            val enabled = stateAndAction.first
            val visTop = max(tty, listTop)
            val visBot = minOf(tty + tRowH, listBottom)
            val hov = mouseX in tx until (tx + tColW) && mouseY in visTop until visBot

            fillRounded(graphics, tx, tty, tColW, tRowH, 4, bentoSubCardBg(hov))
            outlineRounded(graphics, tx, tty, tColW, tRowH, 4, if (hov) accent else borderCol)

            drawPillSwitch(graphics, tx + tColW - 34, tty + 8, enabled, accent)
            drawText(graphics, trimToWidth(tTitle, tColW - 44), tx + 8, tty + 5, 0xFFF3F4F6.toInt(), true)
            drawText(graphics, trimToWidth(tDesc, tColW - 44), tx + 8, tty + 17, 0xFF9CA3AF.toInt(), false)

            if (hov && visBot > visTop) {
                pendingTooltip = listOf(
                    Component.literal(tTitle).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
                    Component.literal(tDesc).withStyle(ChatFormatting.GRAY),
                    Component.literal(if (enabled) "Status: ON (click to disable)" else "Status: OFF (click to enable)")
                        .withStyle(if (enabled) ChatFormatting.GREEN else ChatFormatting.RED),
                )
            }

            if (visBot > visTop) {
                clickRegions += ClickRegion(tx, visTop, tColW, visBot - visTop, onClick = stateAndAction.second)
            }
        }

        // ─── ROW 3 RIGHT: RNG DROPS BENTO TILE (+ Optional Beta Damage Breakdown) ───
        drawBentoCard(graphics, rightColX, y, rightColW, qolCardH, hovered = false, borderColor = borderCol)
        val rngTitle = if (showingAllDrops) "All RNG Drops (${rngDrops.sumOf { it.count }})" else "RNG Drops (${rngDrops.sumOf { it.count }})"
        drawText(graphics, trimToWidth(rngTitle, rightColW - 48), rightColX + 9, y + 7, 0xFFFFD866.toInt(), true)

        if (rngDrops.isNotEmpty()) {
            val clrLbl = "Clear"
            val clrW = textW(clrLbl)
            val clrX = rightColX + rightColW - clrW - 9
            val cVisTop = max(y + 6, listTop)
            val cVisBot = minOf(y + 17, listBottom)
            val cHov = mouseX in clrX until (clrX + clrW) && mouseY in cVisTop until cVisBot
            drawText(graphics, clrLbl, clrX, y + 7, if (cHov) 0xFFFF7A7A.toInt() else 0xFF9CA3AF.toInt(), false)
            if (cVisBot > cVisTop) {
                clickRegions += ClickRegion(clrX, cVisTop, clrW, cVisBot - cVisTop) {
                    SlayerProfile.resetRngDrops()
                }
            }
        }

        val bd = SlayerProfile.data.lastDamageBreakdown
        val showBd = cfg.slayerDamageBreakdownBeta && bd.totalDamage > 0L
        val rngBottomLimit = y + qolCardH - (if (showBd) 34 else 8)
        var ry = y + 22
        if (rngDrops.isEmpty()) {
            val emptyLines = font.split(styledText("Auto-logs CRAZY RARE / INSANE / RNGESUS drops from chat."), rightColW - 18)
            for (line in emptyLines) {
                if (ry + 10 > rngBottomLimit) break
                graphics.text(font, line, rightColX + 9, ry, 0xFF9CA3AF.toInt(), false)
                ry += 10
            }
        } else {
            for (drop in rngDrops) {
                if (ry + 17 > rngBottomLimit) break
                fillRounded(graphics, rightColX + 8, ry, rightColW - 16, 15, 2, bentoSubCardBg())
                outlineRounded(graphics, rightColX + 8, ry, rightColW - 16, 15, 2, borderCol)
                val cntTxt = if (drop.bestMagicFind > 0) "×${drop.count} ${drop.bestMagicFind}✯" else "×${drop.count}"
                val cntW = textW(cntTxt)
                drawText(graphics, trimToWidth(drop.itemName, rightColW - 28 - cntW), rightColX + 13, ry + 3, 0xFFFFE485.toInt(), false)
                drawText(graphics, cntTxt, rightColX + rightColW - 12 - cntW, ry + 3, accent, false)
                ry += 17
            }
        }

        if (showBd) {
            val bdY = y + qolCardH - 30
            graphics.fill(rightColX + 9, bdY - 3, rightColX + rightColW - 9, bdY - 2, borderCol)
            val bdTitle = String.format(Locale.US, "DPS: R%.0f%% F%.0f%% P%.0f%%", bd.rawPct(), bd.firePct(), bd.poisonPct())
            drawText(graphics, trimToWidth(bdTitle, rightColW - 18), rightColX + 9, bdY + 1, 0xFFD1D5DB.toInt(), false)
            val bBarX = rightColX + 9
            val bBarY = bdY + 13
            val bBarW = rightColW - 18
            fillRounded(graphics, bBarX, bBarY, bBarW, 6, 2, 0xFF0C1018.toInt())
            val rW = (bBarW * (bd.rawPct() / 100.0)).roundToInt().coerceIn(0, bBarW)
            val fW = (bBarW * (bd.firePct() / 100.0)).roundToInt().coerceIn(0, bBarW - rW)
            val pW = (bBarW - rW - fW).coerceAtLeast(0)
            var bx = bBarX
            if (rW > 0) { graphics.fill(bx, bBarY + 1, bx + rW, bBarY + 5, 0xFF5CE1FF.toInt()); bx += rW }
            if (fW > 0) { graphics.fill(bx, bBarY + 1, bx + fW, bBarY + 5, 0xFFFF9838.toInt()); bx += fW }
            if (pW > 0) { graphics.fill(bx, bBarY + 1, bx + pW, bBarY + 5, 0xFF4AD66D.toInt()) }
        }

        graphics.disableScissor()
        drawSlayerScrollbar(graphics, right, listTop, listBottom, listHeight, totalContentH, argb(accent and 0xFFFFFF, 0.70))
    }

    /**
     * Live right-hand HUD Preview Pane shared by Settings -> GUI and Slayers -> HUD & Tools (Modern Bento).
     */
    private fun renderLiveHudPreviewPane(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        showHudToolsSummary: Boolean,
    ) {
        val cfg = SkydreamsConfig.data
        val accent = bentoAccent(0xFF38BDF8.toInt())
        val borderCol = bentoBorderCol()
        val w = (right - left).coerceAtLeast(110)
        val h = (bottom - top).coerceAtLeast(100)

        // Subtle vertical divider on left edge of preview pane
        graphics.fill(left - 5, top, left - 4, bottom, borderCol)

        // Top backdrop box showing the live HUD widgets over a soft simulated sky backdrop
        val previewBoxH = minOf(124, (h * 0.62).roundToInt()).coerceAtLeast(88)
        fillRounded(graphics, left, top, w, previewBoxH, 4, 0xFF1A2A42.toInt())
        outlineRounded(graphics, left, top, w, previewBoxH, 4, borderCol)

        val bgLabel = bgColorPresets.firstOrNull { it.rgb == cfg.backgroundColorRgb }?.name ?: "Custom"
        val headerTag = "${cfg.backgroundOpacity}% • $bgLabel"
        drawText(graphics, "Live Preview", left + 7, top + 6, 0xFFE2E8F0.toInt(), true)
        drawText(graphics, headerTag, left + w - textW(headerTag) - 7, top + 6, accent, false)

        // Render real Boss HUD scaled to fit cleanly inside preview box
        val bossScale = ((w - 14).toFloat() / SlayerHudRenderer.BOSS_BASE_W.toFloat()).coerceIn(0.42f, 0.72f)
        val bossScaledW = (SlayerHudRenderer.BOSS_BASE_W * bossScale).roundToInt()
        val bossScaledH = (SlayerHudRenderer.BOSS_BASE_H * bossScale).roundToInt()
        val bossX = left + (w - bossScaledW) / 2
        val bossY = top + 20
        val sampleIdx = if (cfg.slayerBlazeAttunementBorder && selectedBentoSlayer == SlayerType.BLAZE) 4 else 0
        if (cfg.slayerBossHudEnabled) {
            SlayerHudRenderer.renderBossHudAt(graphics, bossX, bossY, bossScale, SlayerHudRenderer.sampleBossState(sampleIdx))
        } else {
            fillRounded(graphics, bossX, bossY, bossScaledW, bossScaledH, 2, 0x6610141E)
            outlineRounded(graphics, bossX, bossY, bossScaledW, bossScaledH, 2, 0x66405068)
            val offLbl = "Boss HUD OFF"
            drawText(graphics, offLbl, left + (w - textW(offLbl)) / 2, bossY + (bossScaledH - font.lineHeight) / 2, 0xFF9CA3AF.toInt(), false)
        }

        // Render real Weird / Weirder Tuba Pill below Boss HUD
        val tubaY = bossY + bossScaledH + 7
        val tubaScale = ((w - 28).toFloat() / SlayerHudRenderer.TUBA_BASE_W.toFloat()).coerceIn(0.55f, 0.92f)
        val tubaScaledW = (SlayerHudRenderer.TUBA_BASE_W * tubaScale).roundToInt()
        val tubaScaledH = (SlayerHudRenderer.TUBA_BASE_H * tubaScale).roundToInt()
        if (tubaY + tubaScaledH <= top + previewBoxH - 4) {
            if (cfg.tubaTimerHudEnabled) {
                SlayerHudRenderer.renderTubaTimerAt(graphics, left + (w - tubaScaledW) / 2, tubaY, tubaScale, previewOverride = true)
            } else {
                val offTuba = "Tuba HUD hidden"
                drawText(graphics, offTuba, left + (w - textW(offTuba)) / 2, tubaY + 4, 0xFF9CA3AF.toInt(), false)
            }
        }

        // Bottom info card summarizing active settings or HUD tips
        val infoY = top + previewBoxH + 7
        val infoH = (bottom - infoY).coerceAtLeast(36)
        if (infoH >= 36) {
            drawBentoCard(graphics, left, infoY, w, infoH, hovered = false, borderColor = borderCol)
            val cardTitle = if (showHudToolsSummary) "Overlay Summary" else "Active Appearance"
            drawText(graphics, cardTitle, left + 8, infoY + 6, 0xFFF8FAFC.toInt(), true)
            val summaryText = if (showHudToolsSummary) {
                val dpsState = if (cfg.slayerDamageBreakdownBeta) "DPS Beta ON" else "DPS Beta OFF"
                val shurState = if (cfg.slayerShowShurikenStatus) "Shuriken ON" else "Shuriken OFF"
                "$shurState • $dpsState. Use /sd gui to drag & zoom Boss, Progress & Tuba HUDs."
            } else {
                val bgName = bgColorPresets.firstOrNull { it.rgb == cfg.backgroundColorRgb }?.name ?: "Custom"
                val blurTxt = if (cfg.blurBehindWindow) "Blur ON" else "Blur OFF"
                val opTxt = if (cfg.backgroundOpacity >= 100) "100% Solid" else "${cfg.backgroundOpacity}%"
                "$bgName • $opTxt • $blurTxt. Switch to Classic anytime for the glowing full sidebar."
            }
            val wrapped = font.split(styledText(summaryText), (w - 16).coerceAtLeast(40))
            var sy = infoY + 18
            for (line in wrapped) {
                if (sy + 9 > infoY + infoH - 4) break
                graphics.text(font, line, left + 8, sy, 0xFF9CA3AF.toInt(), false)
                sy += 9
            }
        }
    }

    /**
     * Modern (Bento) HUD & Tools sub-view with Back button, sliding pill switches & Live HUD Preview Pane.
     */
    private fun renderBentoSlayersHudTools(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        val accent = bentoAccent(0xFF38BDF8.toInt())
        val borderCol = bentoBorderCol()

        // Top Bar: <- Back to Slayers  |  HUD & Shared Slayer Tools  |  Move HUDs
        val backLbl = "← Slayers"
        val backW = textW(backLbl) + 12
        val backHov = isInside(mouseX, mouseY, left, top - 2, backW, 16)
        fillRounded(graphics, left, top - 2, backW, 16, 3, bentoCardBg(backHov))
        outlineRounded(graphics, left, top - 2, backW, 16, 3, if (backHov) accent else borderCol)
        drawText(graphics, backLbl, left + 6, top + 2, 0xFFE6EEFA.toInt(), false)
        clickRegions += ClickRegion(left, top - 2, backW, 16) {
            activeSlayerSection = SlayerSubSection.OVERVIEW
            resetScroll()
        }

        drawText(graphics, "HUD & Shared Slayer Tools", left + backW + 9, top + 2, 0xFFF8FAFC.toInt(), true)

        val moveLbl = "Move HUDs (/sd gui)"
        val moveW = textW(moveLbl) + 12
        val moveX = right - moveW
        val moveHov = isInside(mouseX, mouseY, moveX, top - 2, moveW, 16)
        fillRounded(graphics, moveX, top - 2, moveW, 16, 3, bentoCardBg(moveHov))
        outlineRounded(graphics, moveX, top - 2, moveW, 16, 3, if (moveHov) accent else argb(accent and 0xFFFFFF, 0.55))
        drawText(graphics, moveLbl, moveX + 6, top + 2, brighten(accent), false)
        clickRegions += ClickRegion(moveX, top - 2, moveW, 16) {
            minecraft.gui.setScreen(OverlayPositionScreen(this, OverlayPositionScreen.Target.SLAYER_BOSS))
        }

        val toggles: List<Triple<String, String, Pair<Boolean, () -> Unit>>> = listOf(
            Triple("Boss HP & Phase HUD", "Live HP, phase & ticks", Pair(cfg.slayerBossHudEnabled) {
                cfg.slayerBossHudEnabled = !cfg.slayerBossHudEnabled; SkydreamsConfig.save()
            }),
            Triple("Kills-to-Level HUD", "Level progress, Avg5 & ETA", Pair(cfg.slayerProgressHudEnabled) {
                cfg.slayerProgressHudEnabled = !cfg.slayerProgressHudEnabled; SkydreamsConfig.save()
            }),
            Triple("Only on Slayer Island", "Hides HUD outside slayer island", Pair(cfg.slayerProgressOnlyOnSlayerIsland) {
                cfg.slayerProgressOnlyOnSlayerIsland = !cfg.slayerProgressOnlyOnSlayerIsland; SkydreamsConfig.save()
            }),
            Triple("Only on Active Quest", "Hides HUD with no active quest", Pair(cfg.slayerProgressOnlyWhenActiveQuest) {
                cfg.slayerProgressOnlyWhenActiveQuest = !cfg.slayerProgressOnlyWhenActiveQuest; SkydreamsConfig.save()
            }),
            Triple("Real Shuriken [✯ ✕/✓]", "Boss shuriken status badge", Pair(cfg.slayerShowShurikenStatus) {
                cfg.slayerShowShurikenStatus = !cfg.slayerShowShurikenStatus; SkydreamsConfig.save()
            }),
            Triple("DPS Breakdown (Beta)", "Raw / Fire / Poison post-kill", Pair(cfg.slayerDamageBreakdownBeta) {
                cfg.slayerDamageBreakdownBeta = !cfg.slayerDamageBreakdownBeta; SkydreamsConfig.save()
            }),
            Triple("Weird / Weirder Tuba", "READY in Slayers or live timer", Pair(cfg.tubaTimerHudEnabled) {
                cfg.tubaTimerHudEnabled = !cfg.tubaTimerHudEnabled; SkydreamsConfig.save()
            }),
            Triple("3D World Hitboxes", "Glyph, Wolf & Egg 3D boxes", Pair(cfg.slayer3dBoxesEnabled) {
                cfg.slayer3dBoxesEnabled = !cfg.slayer3dBoxesEnabled; SkydreamsConfig.save()
            }),
            Triple("Miniboss Spawn Alert", "Alert + gold box on spawn", Pair(cfg.slayerMinibossAlertEnabled) {
                cfg.slayerMinibossAlertEnabled = !cfg.slayerMinibossAlertEnabled; SkydreamsConfig.save()
            }),
            Triple("Kill Time in Chat", "Post-kill summary with Avg5", Pair(cfg.slayerKillTimeChatEnabled) {
                cfg.slayerKillTimeChatEnabled = !cfg.slayerKillTimeChatEnabled; SkydreamsConfig.save()
            }),
            Triple("HUD: Avg Time (Last 5)", "Rolling 5-kill avg on HUD", Pair(cfg.slayerHudShowAvgTime) {
                cfg.slayerHudShowAvgTime = !cfg.slayerHudShowAvgTime; SkydreamsConfig.save()
            }),
            Triple("HUD: Kills Needed", "Kills-to-level row on HUD", Pair(cfg.slayerHudShowKillsToLevel) {
                cfg.slayerHudShowKillsToLevel = !cfg.slayerHudShowKillsToLevel; SkydreamsConfig.save()
            }),
            Triple("HUD: Level-Up ETA", "Estimated time to next level", Pair(cfg.slayerHudShowEta) {
                cfg.slayerHudShowEta = !cfg.slayerHudShowEta; SkydreamsConfig.save()
            }),
            Triple("Aatrox +25% XP", "Toggle for kills calculator", Pair(cfg.slayerAatroxBonus) {
                cfg.slayerAatroxBonus = !cfg.slayerAatroxBonus; SkydreamsConfig.save()
            }),
        )

        val listTop = top + 20
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(40)
        val totalW = right - left
        val showPreview = totalW >= 360
        val previewW = if (showPreview) (totalW * 0.36).roundToInt().coerceIn(136, 178) else 0
        val leftPaneRight = if (showPreview) right - previewW - 10 else right

        val rows = (toggles.size + 1) / 2
        val hitboxCardH = 74
        val totalContentH = rows * 33 + hitboxCardH + 46

        maxScroll = (totalContentH - listHeight).coerceAtLeast(0)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        val areaRight = if (maxScroll > 0) leftPaneRight - 7 else leftPaneRight
        val areaW = (areaRight - left).coerceAtLeast(160)

        graphics.enableScissor(left, listTop, areaRight + 1, listBottom)
        var y = listTop - scrollPx

        val tGap = 5
        val tColW = (areaW - tGap) / 2
        val tRowH = 28
        for (i in toggles.indices) {
            val col = i % 2
            val row = i / 2
            val tx = left + col * (tColW + tGap)
            val tty = y + row * (tRowH + 5)
            val (tTitle, tDesc, stateAndAction) = toggles[i]
            val enabled = stateAndAction.first
            val visTop = max(tty, listTop)
            val visBot = minOf(tty + tRowH, listBottom)
            val hov = mouseX in tx until (tx + tColW) && mouseY in visTop until visBot

            drawBentoCard(graphics, tx, tty, tColW, tRowH, hovered = hov, borderColor = if (hov) accent else borderCol)
            drawPillSwitch(graphics, tx + tColW - 29, tty + 8, enabled, accent)
            drawText(graphics, trimToWidth(tTitle, tColW - 38), tx + 7, tty + 5, 0xFFF2F6FF.toInt(), true)
            drawText(graphics, trimToWidth(tDesc, tColW - 38), tx + 7, tty + 16, 0xFF9CA3AF.toInt(), false)
            if (visBot > visTop) {
                clickRegions += ClickRegion(tx, visTop, tColW, visBot - visTop, onClick = stateAndAction.second)
            }
        }
        y += rows * (tRowH + 5) + 4

        // ─── 3D Hitbox Style, Fill Opacity & Miniboss Color Card ───
        y = drawHitboxCustomizationCard(graphics, left, y, areaW, listTop, listBottom, mouseX, mouseY, accent, borderCol, bentoMode = true) + 6

        var ax = left
        val footerBtns: List<Triple<String, Int, () -> Unit>> = listOf(
            Triple("Reset HUD Pos", 0xFFFFD866.toInt()) {
                cfg.slayerBossHudX = -1; cfg.slayerBossHudY = -1; cfg.slayerBossHudScale = 1.0f
                cfg.slayerProgressHudX = -1; cfg.slayerProgressHudY = -1; cfg.slayerProgressHudScale = 1.0f
                cfg.tubaTimerHudX = -1; cfg.tubaTimerHudY = -1; cfg.tubaTimerHudScale = 1.0f
                SkydreamsConfig.save()
                settingsFeedback = "✓ Slayer & Tuba HUD positions reset!"
                settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
            },
            Triple("Reset Sessions", 0xFFFF7A7A.toInt()) {
                SlayerProfile.resetSession(null)
                settingsFeedback = "✓ All slayer sessions cleared!"
                settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
            },
        )
        for ((lbl, col, action) in footerBtns) {
            val bw = textW(lbl) + 12
            if (ax + bw > left + areaW + 2) break
            val visTop = max(y, listTop)
            val visBot = minOf(y + 18, listBottom)
            val hov = mouseX in ax until (ax + bw) && mouseY in visTop until visBot
            fillRounded(graphics, ax, y, bw, 18, 3, bentoCardBg(hov))
            outlineRounded(graphics, ax, y, bw, 18, 3, if (hov) col else borderCol)
            drawText(graphics, lbl, ax + 6, y + 5, col, false)
            if (visBot > visTop) {
                clickRegions += ClickRegion(ax, visTop, bw, visBot - visTop, onClick = action)
            }
            ax += bw + 6
        }
        if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs) {
            drawText(graphics, trimToWidth(settingsFeedback, areaW), left, y + 21, 0xFF55FF7F.toInt(), false)
        }

        graphics.disableScissor()
        drawSlayerScrollbar(graphics, leftPaneRight, listTop, listBottom, listHeight, totalContentH, argb(accent and 0xFFFFFF, 0.70))

        // Right-hand Live HUD Preview Pane
        if (showPreview) {
            renderLiveHudPreviewPane(graphics, leftPaneRight + 10, listTop, right, listBottom, showHudToolsSummary = true)
        }
    }

    private fun drawSlayersHeaderBar(
        graphics: GuiGraphicsExtractor,
        title: String,
        titleColor: Int,
        left: Int,
        top: Int,
        right: Int,
        mouseX: Int,
        mouseY: Int,
        showTestAlert: Boolean = false,
    ) {
        graphics.text(font, title, left, top + 1, titleColor, true)

        val moveLabel = "Move HUDs"
        val moveW = font.width(moveLabel) + 10
        val moveX = right - moveW
        val moveHover = isInside(mouseX, mouseY, moveX, top - 2, moveW, 15)
        fillRounded(graphics, moveX, top - 2, moveW, 15, 2, if (moveHover) 0xCC3C245C.toInt() else 0x9926183D.toInt())
        outlineRounded(graphics, moveX, top - 2, moveW, 15, 2, if (moveHover) 0xFFE5B0FF.toInt() else 0xCC9A6CE0.toInt())
        graphics.text(font, moveLabel, moveX + 5, top + 1, 0xFFFFFFFF.toInt(), false)
        clickRegions += ClickRegion(moveX, top - 2, moveW, 15) {
            minecraft.gui.setScreen(OverlayPositionScreen(this, OverlayPositionScreen.Target.SLAYER_BOSS))
        }

        val maddoxLabel = "Call Maddox"
        val maddoxW = font.width(maddoxLabel) + 10
        val maddoxX = moveX - maddoxW - 5
        if (maddoxX > left + font.width(title) + 6) {
            val mHover = isInside(mouseX, mouseY, maddoxX, top - 2, maddoxW, 15)
            fillRounded(graphics, maddoxX, top - 2, maddoxW, 15, 2, if (mHover) 0xAA1E3F54.toInt() else 0x88132938.toInt())
            outlineRounded(graphics, maddoxX, top - 2, maddoxW, 15, 2, if (mHover) 0xFF7CE8FF.toInt() else 0xBB4CA8CC.toInt())
            graphics.text(font, maddoxLabel, maddoxX + 5, top + 1, 0xFF9EEFFF.toInt(), false)
            clickRegions += ClickRegion(maddoxX, top - 2, maddoxW, 15) {
                minecraft.gui.setScreen(null)
                minecraft.connection?.sendCommand("call maddox")
            }
        }

        if (showTestAlert) {
            val testLabel = "Test Alert"
            val testW = font.width(testLabel) + 10
            val testX = maddoxX - testW - 5
            if (testX > left + font.width(title) + 6) {
                val testHover = isInside(mouseX, mouseY, testX, top - 2, testW, 15)
                fillRounded(graphics, testX, top - 2, testW, 15, 2, if (testHover) 0xBB4A2226.toInt() else 0x882E161A.toInt())
                outlineRounded(graphics, testX, top - 2, testW, 15, 2, if (testHover) 0xFFFF8585.toInt() else 0xBBCC5555.toInt())
                graphics.text(font, testLabel, testX + 5, top + 1, 0xFFFFB8B8.toInt(), false)
                clickRegions += ClickRegion(testX, top - 2, testW, 15) {
                    SlayerTracker.triggerTestBanner()
                }
            }
        }
    }

    private fun renderSlayersOverview(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        drawSlayersHeaderBar(graphics, "⚔ Slayers  •  Overview", 0xFFD49BFF.toInt(), left, top, right, mouseX, mouseY)

        val listTop = top + 18
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(40)

        val bd = SlayerProfile.data.lastDamageBreakdown
        val showBdCard = cfg.slayerDamageBreakdownBeta && bd.totalDamage > 0L
        val rngDrops = SlayerProfile.rngDropsFor(null)
        val rngRows = if (rngDrops.isEmpty()) 1 else minOf(rngDrops.size, 8)
        val totalContentH = 22 + (3 * 54) + 10 + 46 + (if (showBdCard) 58 else 0) + 22 + rngRows * 17 + 26

        maxScroll = (totalContentH - listHeight).coerceAtLeast(0)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        val areaRight = if (maxScroll > 0) right - 9 else right
        val areaW = (areaRight - left).coerceAtLeast(180)

        graphics.enableScissor(left, listTop, areaRight + 1, listBottom)
        var y = listTop - scrollPx

        // Row 0: Quick Pills — Aatrox +25% | Island-Aware | Tuba Timer | DPS Log (Beta)
        var px = left
        data class QuickPill(val label: String, val active: Boolean, val color: Int, val action: () -> Unit)
        val quickPills = listOf(
            QuickPill(if (cfg.slayerAatroxBonus) "Aatrox +25%: ON" else "Aatrox +25%", cfg.slayerAatroxBonus, 0xFFFFD155.toInt()) {
                cfg.slayerAatroxBonus = !cfg.slayerAatroxBonus
                SkydreamsConfig.save()
            },
            QuickPill(if (cfg.slayerProgressOnlyOnSlayerIsland) "Island HUD: ON" else "Island HUD: OFF", cfg.slayerProgressOnlyOnSlayerIsland, 0xFF5CE1FF.toInt()) {
                cfg.slayerProgressOnlyOnSlayerIsland = !cfg.slayerProgressOnlyOnSlayerIsland
                SkydreamsConfig.save()
            },
            QuickPill(if (cfg.tubaTimerHudEnabled) "Tuba Timer: ON" else "Tuba Timer: OFF", cfg.tubaTimerHudEnabled, 0xFF55FF8C.toInt()) {
                cfg.tubaTimerHudEnabled = !cfg.tubaTimerHudEnabled
                SkydreamsConfig.save()
            },
            QuickPill(if (cfg.slayerDamageBreakdownBeta) "DPS Log (Beta): ON" else "DPS Log (Beta)", cfg.slayerDamageBreakdownBeta, 0xFFD49BFF.toInt()) {
                cfg.slayerDamageBreakdownBeta = !cfg.slayerDamageBreakdownBeta
                SkydreamsConfig.save()
            },
        )
        for ((lbl, on, col, action) in quickPills) {
            val pw = font.width(lbl) + 10
            if (px + pw > left + areaW + 2) break
            val visTop = max(y, listTop)
            val visBot = minOf(y + 15, listBottom)
            val hov = mouseX in px until (px + pw) && mouseY in visTop until visBot
            fillRounded(graphics, px, y, pw, 15, 2, if (on) argb(col and 0xFFFFFF, 0.25) else if (hov) 0x88242C3D.toInt() else 0x66121826)
            outlineRounded(graphics, px, y, pw, 15, 2, if (on) col else 0x553A4864)
            graphics.text(font, lbl, px + 5, y + 3, if (on) col else 0xFF98A6BE.toInt(), false)
            if (visBot > visTop) {
                clickRegions += ClickRegion(px, visTop, pw, visBot - visTop, onClick = action)
            }
            px += pw + 4
        }
        y += 22

        // ─── 1. ALL 6 SLAYERS OVERVIEW CARDS (2×3 Grid) ──────────────────────────
        val gap = 6
        val colW = (areaW - gap) / 2
        val cardH = 48
        val allTypes = SlayerType.entries
        for (i in allTypes.indices) {
            val type = allTypes[i]
            val col = i % 2
            val row = i / 2
            val cx = left + col * (colW + gap)
            val cy = y + row * (cardH + 6)
            val visTop = max(cy, listTop)
            val visBot = minOf(cy + cardH, listBottom)
            val hov = mouseX in cx until (cx + colW) && mouseY in visTop until visBot

            val entry = SlayerProfile.entryFor(type)
            val unscanned = entry.xpToNextLevel < 0L && entry.level == 0
            val lvl = entry.level.coerceIn(0, type.maxLevel)
            val tier = entry.selectedTier.coerceIn(1, type.maxTier)
            val aatrox = cfg.slayerAatroxBonus && type != SlayerType.VAMPIRE
            val xpLeft = SlayerProfile.remainingXpToNextLevel(type)
            val xpRatio = if (unscanned) 0.0 else SlayerProfile.levelProgressRatio(type)
            val killsLeft = SlayerProfile.killsNeededForNextLevel(type, tier, aatrox)
            val avgSec = SlayerProfile.averageKillTimeSec(type)

            fillRounded(graphics, cx, cy, colW, cardH, 3, if (hov) 0xAA1C2538.toInt() else 0x77121826)
            outlineRounded(graphics, cx, cy, colW, cardH, 3, if (hov) type.accentColor else argb(type.accentColor and 0xFFFFFF, 0.50))

            // Row 1: Real MC Icon + Slayer Name + LVL / Not Synced badge
            graphics.fakeItem(slayerItemStack(type), cx + 4, cy + 2)
            val lvlBadge = when {
                unscanned -> "Not Synced"
                lvl >= type.maxLevel -> "LVL ${type.maxLevel} MAX"
                else -> "LVL $lvl → ${lvl + 1}"
            }
            val lbW = font.width(lvlBadge) + 8
            graphics.text(font, trimToWidth(type.displayName, colW - lbW - 30), cx + 22, cy + 5, type.accentColor, true)
            fillRounded(graphics, cx + colW - lbW - 6, cy + 4, lbW, 11, 2, if (unscanned) 0x99202634.toInt() else 0x99162030.toInt())
            outlineRounded(graphics, cx + colW - lbW - 6, cy + 4, lbW, 11, 2, if (unscanned) 0xFF455068.toInt() else argb(type.accentColor and 0xFFFFFF, 0.65))
            graphics.text(font, lvlBadge, cx + colW - lbW - 2, cy + 5, if (unscanned) 0xFF9AA6BE.toInt() else 0xFFE8F4FF.toInt(), false)

            // Row 2: XP bar
            drawSleekProgressBar(graphics, cx + 7, cy + 18, colW - 14, 5, xpRatio)

            // Row 3: Kills Needed | Avg5
            val killsTxt = when {
                lvl >= type.maxLevel -> "MAXED!"
                xpLeft >= 0L -> String.format(Locale.US, "%,d× T%d left", killsLeft, tier)
                else -> "Run /call maddox"
            }
            val avgTxt = if (avgSec != null) String.format(Locale.US, "Avg5: %.1fs", avgSec) else "Avg5: —"
            graphics.text(font, trimToWidth(killsTxt, colW - font.width(avgTxt) - 18), cx + 7, cy + 27, 0xFFFFD866.toInt(), false)
            graphics.text(font, avgTxt, cx + colW - font.width(avgTxt) - 7, cy + 27, 0xFF8CFFA8.toInt(), false)

            // Row 4: Best time | Click hint
            val bestTxt = if (entry.bestKillTimeMs > 0L) String.format(Locale.US, "Best: %.1fs", entry.bestKillTimeMs / 1000.0) else "Kills: ${entry.lifetimeTrackedKills}"
            val hint = "QOL Options ➜"
            graphics.text(font, bestTxt, cx + 7, cy + 37, 0xFF98A6BE.toInt(), false)
            graphics.text(font, hint, cx + colW - font.width(hint) - 7, cy + 37, if (hov) 0xFFFFFFFF.toInt() else 0xFF6B7B99.toInt(), false)

            if (visBot > visTop) {
                clickRegions += ClickRegion(cx, visTop, colW, visBot - visTop) {
                    activeSlayerSection = SlayerSubSection.entries.firstOrNull { it.slayerType == type } ?: SlayerSubSection.ENDERMAN
                    slayersExpanded = true
                    resetScroll()
                }
            }
        }

        y += 3 * (cardH + 6) + 4

        // ─── 2. QUICK HUD FIELD TOGGLES (Avg5 / Kills-to-Level / ETA) ────────────
        graphics.text(font, "PROGRESS HUD FIELDS", left, y, 0xFF5CE1FF.toInt(), true)
        y += 12
        val hudFieldToggles = listOf(
            Triple("Avg Time (Last 5)", cfg.slayerHudShowAvgTime) {
                cfg.slayerHudShowAvgTime = !cfg.slayerHudShowAvgTime
                SkydreamsConfig.save()
            },
            Triple("Kills to Level Up", cfg.slayerHudShowKillsToLevel) {
                cfg.slayerHudShowKillsToLevel = !cfg.slayerHudShowKillsToLevel
                SkydreamsConfig.save()
            },
            Triple("Level-Up ETA", cfg.slayerHudShowEta) {
                cfg.slayerHudShowEta = !cfg.slayerHudShowEta
                SkydreamsConfig.save()
            },
        )
        val hfGap = 5
        val hfW = (areaW - hfGap * 2) / 3
        for (i in hudFieldToggles.indices) {
            val (lbl, on, action) = hudFieldToggles[i]
            val hx = left + i * (hfW + hfGap)
            val visTop = max(y, listTop)
            val visBot = minOf(y + 22, listBottom)
            val hov = mouseX in hx until (hx + hfW) && mouseY in visTop until visBot
            fillRounded(graphics, hx, y, hfW, 22, 2, if (hov) 0x991C2436.toInt() else 0x66121826)
            outlineRounded(graphics, hx, y, hfW, 22, 2, if (on) 0xAA55FF8C.toInt() else 0x553A4864)
            val tag = if (on) "ON" else "OFF"
            graphics.text(font, trimToWidth(lbl, hfW - font.width(tag) - 14), hx + 6, y + 7, 0xFFEEF4FF.toInt(), false)
            graphics.text(font, tag, hx + hfW - font.width(tag) - 6, y + 7, if (on) 0xFF8CFFA8.toInt() else 0xFFFF8A8A.toInt(), true)
            if (visBot > visTop) {
                clickRegions += ClickRegion(hx, visTop, hfW, visBot - visTop, onClick = action)
            }
        }
        y += 30

        // ─── 3. LAST BOSS DAMAGE BREAKDOWN (BETA) ────────────────────────────────
        if (showBdCard) {
            val bdH = 50
            fillRounded(graphics, left, y, areaW, bdH, 3, 0x77121A2A)
            outlineRounded(graphics, left, y, areaW, bdH, 3, 0xAA5CE1FF.toInt())
            graphics.text(font, "LAST BOSS DAMAGE BREAKDOWN (BETA)  •  ${bd.bossTitle}", left + 8, y + 6, 0xFF5CE1FF.toInt(), true)

            val barX = left + 8
            val barY = y + 20
            val barW = areaW - 16
            fillRounded(graphics, barX, barY, barW, 8, 2, 0xAA0A0F1A.toInt())
            val rawW = (barW * (bd.rawPct() / 100.0)).roundToInt().coerceIn(0, barW)
            val fireW = (barW * (bd.firePct() / 100.0)).roundToInt().coerceIn(0, barW - rawW)
            val poisW = (barW - rawW - fireW).coerceAtLeast(0)
            var bx = barX
            if (rawW > 0) {
                graphics.fill(bx, barY + 1, bx + rawW, barY + 7, 0xFF5CE1FF.toInt())
                bx += rawW
            }
            if (fireW > 0) {
                graphics.fill(bx, barY + 1, bx + fireW, barY + 7, 0xFFFF9838.toInt())
                bx += fireW
            }
            if (poisW > 0) {
                graphics.fill(bx, barY + 1, bx + poisW, barY + 7, 0xFF4AD66D.toInt())
            }

            val rawTxt = String.format(Locale.US, "Raw: %.1f%%", bd.rawPct())
            val fireTxt = String.format(Locale.US, "Fire: %.1f%%", bd.firePct())
            val poisTxt = String.format(Locale.US, "Poison: %.1f%%", bd.poisonPct())
            graphics.text(font, rawTxt, left + 8, y + 34, 0xFF7FE8FF.toInt(), false)
            graphics.text(font, fireTxt, left + areaW / 2 - font.width(fireTxt) / 2, y + 34, 0xFFFFB255.toInt(), false)
            graphics.text(font, poisTxt, left + areaW - font.width(poisTxt) - 8, y + 34, 0xFF66FF99.toInt(), false)
            y += bdH + 8
        }

        // ─── 4. SLAYER RNG DROP TRACKER ──────────────────────────────────────────
        graphics.text(font, "RNG DROP TRACKER (${rngDrops.sumOf { it.count }})", left, y, 0xFFFFD155.toInt(), true)
        if (rngDrops.isNotEmpty()) {
            val clearLbl = "Clear RNG"
            val clearW = font.width(clearLbl) + 8
            val clearX = left + areaW - clearW
            val visTop = max(y - 2, listTop)
            val visBot = minOf(y + 11, listBottom)
            val hov = mouseX in clearX until (clearX + clearW) && mouseY in visTop until visBot
            fillRounded(graphics, clearX, y - 2, clearW, 12, 2, if (hov) 0x99441A22.toInt() else 0x662A141A)
            outlineRounded(graphics, clearX, y - 2, clearW, 12, 2, 0xAAFF6B6B.toInt())
            graphics.text(font, clearLbl, clearX + 4, y, 0xFFFFA0A0.toInt(), false)
            if (visBot > visTop) {
                clickRegions += ClickRegion(clearX, visTop, clearW, visBot - visTop) {
                    SlayerProfile.resetRngDrops()
                }
            }
        }
        y += 14

        if (rngDrops.isEmpty()) {
            fillRounded(graphics, left, y, areaW, 20, 2, 0x55121826)
            outlineRounded(graphics, left, y, areaW, 20, 2, 0x443A4864)
            graphics.text(font, "Auto-logs CRAZY RARE / INSANE / RNGESUS slayer drops from chat!", left + 8, y + 6, 0xFF98A6BE.toInt(), false)
        } else {
            for (drop in rngDrops.take(8)) {
                val sType = SlayerType.fromId(drop.slayerId)
                val accent = sType?.accentColor ?: 0xFFFFD155.toInt()
                fillRounded(graphics, left, y, areaW, 15, 2, 0x66121826)
                outlineRounded(graphics, left, y, areaW, 15, 2, argb(accent and 0xFFFFFF, 0.45))
                val prefix = "${sType?.shortName ?: "Slayer"} • "
                graphics.text(font, prefix, left + 6, y + 3, accent, false)
                val rightInfo = if (drop.bestMagicFind > 0) "×${drop.count}  (+${drop.bestMagicFind}% ✯)" else "×${drop.count}"
                val maxItemW = (areaW - font.width(prefix) - font.width(rightInfo) - 18).coerceAtLeast(40)
                graphics.text(font, trimToWidth(drop.itemName, maxItemW), left + 6 + font.width(prefix), y + 3, 0xFFFFE485.toInt(), true)
                graphics.text(font, rightInfo, left + areaW - font.width(rightInfo) - 6, y + 3, 0xFF5CE1FF.toInt(), false)
                y += 17
            }
        }

        graphics.disableScissor()
        drawSlayerScrollbar(graphics, right, listTop, listBottom, listHeight, totalContentH, 0x99C57BFF.toInt())
    }

    private fun renderSingleSlayerTab(
        graphics: GuiGraphicsExtractor,
        type: SlayerType,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        val isModern = true
        val entry = SlayerProfile.entryFor(type)

        drawSlayersHeaderBar(
            graphics,
            "⚔ ${type.displayName}",
            type.accentColor,
            left,
            top,
            right,
            mouseX,
            mouseY,
            showTestAlert = (type == SlayerType.ENDERMAN),
        )

        val qolToggles = buildPerSlayerToggles(type)
        val rngDrops = SlayerProfile.rngDropsFor(type)

        val listTop = top + 18
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(40)
        val toggleRows = (qolToggles.size + 1) / 2
        val totalContentH = 82 + 24 + toggleRows * 35 + 28 + (if (rngDrops.isEmpty()) 22 else minOf(rngDrops.size, 5) * 17) + 34

        maxScroll = (totalContentH - listHeight).coerceAtLeast(0)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        val areaRight = if (maxScroll > 0) right - 9 else right
        val areaW = (areaRight - left).coerceAtLeast(180)

        graphics.enableScissor(left, listTop, areaRight + 1, listBottom)
        var y = listTop - scrollPx

        // ─── 1. HERO PROGRESS & KILLS CALCULATOR CARD ────────────────────────────
        val heroH = 82
        if (isModern) {
            fillRounded(graphics, left, y, areaW, heroH, 3, 0xB8101624.toInt())
            outlineGradientRounded(graphics, left, y, areaW, heroH, 3, type.accentColor and 0xFFFFFF, 0x4CE8D0, 0xCC)
        } else {
            graphics.fill(left, y, left + areaW, y + heroH, 0xFF141925.toInt())
            graphics.outline(left, y, areaW, heroH, type.accentColor)
        }

        val unscanned = entry.xpToNextLevel < 0L && entry.level == 0
        val lvl = entry.level.coerceIn(0, type.maxLevel)
        val tier = entry.selectedTier.coerceIn(1, type.maxTier)
        val aatrox = cfg.slayerAatroxBonus && type != SlayerType.VAMPIRE
        val xpLeft = SlayerProfile.remainingXpToNextLevel(type)
        val xpRatio = if (unscanned) 0.0 else SlayerProfile.levelProgressRatio(type)
        val killsNeeded = SlayerProfile.killsNeededForNextLevel(type, tier, aatrox)
        val avgSec = SlayerProfile.averageKillTimeSec(type)

        val lvlTitle = when {
            unscanned -> "${type.displayName}  (Not Synced)"
            lvl >= type.maxLevel -> "${type.displayName}  LVL ${type.maxLevel} (MAX!)"
            else -> "${type.displayName}  LVL $lvl → ${lvl + 1}"
        }
        graphics.text(font, lvlTitle, left + 10, y + 7, if (unscanned) 0xFFAAB4C8.toInt() else 0xFF7BFFEA.toInt(), true)

        var rx = left + areaW - 9
        if (type != SlayerType.VAMPIRE) {
            val aatroxLabel = if (cfg.slayerAatroxBonus) "Aatrox +25%: ON" else "Aatrox +25%"
            val aatroxW = font.width(aatroxLabel) + 8
            rx -= aatroxW
            val aatroxHover = isInside(mouseX, mouseY, rx, y + 4, aatroxW, 13)
            fillRounded(graphics, rx, y + 4, aatroxW, 13, 2, if (cfg.slayerAatroxBonus) 0xBB3A2E14.toInt() else if (aatroxHover) 0x88242C3D.toInt() else 0x66131824)
            outlineRounded(graphics, rx, y + 4, aatroxW, 13, 2, if (cfg.slayerAatroxBonus) 0xFFFFD155.toInt() else 0x66405070)
            graphics.text(font, aatroxLabel, rx + 4, y + 6, if (cfg.slayerAatroxBonus) 0xFFFFE082.toInt() else 0xFF98A6BE.toInt(), false)
            if (y + 17 >= listTop && y + 4 <= listBottom) {
                clickRegions += ClickRegion(rx, max(y + 4, listTop), aatroxW, (minOf(y + 17, listBottom) - max(y + 4, listTop)).coerceAtLeast(1)) {
                    cfg.slayerAatroxBonus = !cfg.slayerAatroxBonus
                    SkydreamsConfig.save()
                }
            }
        }

        for (t in type.maxTier downTo 1) {
            val tl = "T$t"
            val tw = font.width(tl) + 8
            rx -= tw + 3
            val sel = tier == t
            val thov = isInside(mouseX, mouseY, rx, y + 4, tw, 13)
            fillRounded(graphics, rx, y + 4, tw, 13, 2, if (sel) argb(type.accentColor and 0xFFFFFF, 0.35) else if (thov) 0x88242C3D.toInt() else 0x66131824)
            outlineRounded(graphics, rx, y + 4, tw, 13, 2, if (sel) type.accentColor else 0x553A4864)
            graphics.text(font, tl, rx + 4, y + 6, if (sel) 0xFFFFFFFF.toInt() else 0xFF98A6BE.toInt(), false)
            if (y + 17 >= listTop && y + 4 <= listBottom) {
                clickRegions += ClickRegion(rx, max(y + 4, listTop), tw, (minOf(y + 17, listBottom) - max(y + 4, listTop)).coerceAtLeast(1)) {
                    entry.selectedTier = t
                    SlayerProfile.setLastActiveSlayer(type)
                    SlayerProfile.save()
                }
            }
        }

        val xpLine = when {
            lvl >= type.maxLevel -> "${type.displayName} MAXED!"
            xpLeft >= 0L -> String.format(Locale.US, "XP Left: %,d XP   •   Kills Needed: %,d× T%d (%d XP/kill)", xpLeft, killsNeeded, tier, type.xpPerKill(tier, aatrox))
            else -> "Kill 1 ${type.primaryBossName} or run /call maddox to auto-sync exact XP!"
        }
        graphics.text(font, trimToWidth(xpLine, areaW - 20), left + 10, y + 22, if (xpLeft >= 0L) 0xFFFFD866.toInt() else 0xFFAAB4C8.toInt(), false)

        drawSleekProgressBar(graphics, left + 10, y + 35, areaW - 20, 6, xpRatio)

        val statY = y + 46
        val statGap = 5
        val statW = (areaW - 20 - statGap * 3) / 4
        val statH = 28
        val etaStr = if (lvl >= type.maxLevel) "MAX!" else if (avgSec != null && killsNeeded > 0) SlayerHudRenderer.formatEta((killsNeeded * avgSec).toLong()) else "—"
        val avgStr = if (avgSec != null) String.format(Locale.US, "%.1fs", avgSec) else "—"
        val bestStr = if (entry.bestKillTimeMs > 0L) String.format(Locale.US, "%.1fs", entry.bestKillTimeMs / 1000.0) else "—"
        val statsCards = listOf(
            Triple("Session Kills", "${SlayerProfile.sessionKillsFor(type)}", 0xFF5CE1FF.toInt()),
            Triple("Avg5 Kill Time", avgStr, 0xFF8CFFA8.toInt()),
            Triple("Fastest Kill", bestStr, 0xFFFFD866.toInt()),
            Triple("ETA Next LVL", etaStr, type.accentColor),
        )
        var sx = left + 10
        for ((lbl, valStr, col) in statsCards) {
            fillRounded(graphics, sx, statY, statW, statH, 2, 0x77141C2B)
            outlineRounded(graphics, sx, statY, statW, statH, 2, argb(col and 0xFFFFFF, 0.42))
            graphics.text(font, trimToWidth(lbl, statW - 6), sx + 5, statY + 4, 0xFF8C96AA.toInt(), false)
            graphics.text(font, trimToWidth(valStr, statW - 6), sx + 5, statY + 15, col, true)
            sx += statW + statGap
        }

        y += heroH + 10

        // ─── 2. PER-SLAYER QOL & 3D HITBOX TOGGLES ───────────────────────────────
        graphics.text(font, "${type.shortName.uppercase()} QOL & ALERTS", left, y, type.accentColor, true)
        y += 12
        y = drawSlayerToggleGrid(graphics, qolToggles, left, y, areaW, listTop, listBottom, mouseX, mouseY) + 8

        // ─── 3. SLAYER RNG DROPS ─────────────────────────────────────────────────
        graphics.text(font, "${type.shortName.uppercase()} RNG DROPS (${rngDrops.sumOf { it.count }})", left, y, 0xFFFFD155.toInt(), true)
        y += 12
        if (rngDrops.isEmpty()) {
            fillRounded(graphics, left, y, areaW, 18, 2, 0x55121826)
            outlineRounded(graphics, left, y, areaW, 18, 2, 0x443A4864)
            graphics.text(font, "No ${type.shortName} RNG drops logged yet — drops auto-track from chat!", left + 7, y + 5, 0xFF98A6BE.toInt(), false)
            y += 24
        } else {
            for (drop in rngDrops.take(5)) {
                fillRounded(graphics, left, y, areaW, 15, 2, 0x66121826)
                outlineRounded(graphics, left, y, areaW, 15, 2, argb(type.accentColor and 0xFFFFFF, 0.45))
                val rightInfo = if (drop.bestMagicFind > 0) "×${drop.count}  (+${drop.bestMagicFind}% ✯)" else "×${drop.count}"
                graphics.text(font, trimToWidth(drop.itemName, areaW - font.width(rightInfo) - 16), left + 6, y + 3, 0xFFFFE485.toInt(), true)
                graphics.text(font, rightInfo, left + areaW - font.width(rightInfo) - 6, y + 3, 0xFF5CE1FF.toInt(), false)
                y += 17
            }
            y += 6
        }

        // ─── 4. FOOTER ACTIONS ───────────────────────────────────────────────────
        val btnH = 19
        var ax = left
        val footerBtns: List<Triple<String, Int, () -> Unit>> = listOf(
            Triple("Call Maddox", 0xFF5CE1FF.toInt()) {
                minecraft.gui.setScreen(null)
                minecraft.connection?.sendCommand("call maddox")
            },
            Triple("HUD & Tools", 0xFFD49BFF.toInt()) {
                activeSlayerSection = SlayerSubSection.HUD_TOOLS
                resetScroll()
            },
            Triple("Reset ${type.shortName} Session", 0xFFFF6B6B.toInt()) {
                SlayerProfile.resetSession(type)
                settingsFeedback = "✓ ${type.shortName} session stats cleared!"
                settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
            },
        )
        for ((lbl, col, action) in footerBtns) {
            val bw = font.width(lbl) + 12
            if (ax + bw > left + areaW + 2) break
            val visTop = max(y, listTop)
            val visBot = minOf(y + btnH, listBottom)
            val hov = mouseX in ax until (ax + bw) && mouseY in visTop until visBot
            fillRounded(graphics, ax, y, bw, btnH, 2, if (hov) 0x9925344D.toInt() else 0x77141C2B)
            outlineRounded(graphics, ax, y, bw, btnH, 2, col)
            graphics.text(font, lbl, ax + 6, y + 5, col, false)
            if (visBot > visTop) {
                clickRegions += ClickRegion(ax, visTop, bw, visBot - visTop, onClick = action)
            }
            ax += bw + 6
        }
        if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs) {
            graphics.text(font, settingsFeedback, left, y + btnH + 5, 0xFF55FF7F.toInt(), false)
        }

        graphics.disableScissor()
        drawSlayerScrollbar(graphics, right, listTop, listBottom, listHeight, totalContentH, argb(type.accentColor and 0xFFFFFF, 0.65))
    }

    private fun renderSlayersHudTools(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        drawSlayersHeaderBar(graphics, "⚔ Slayers  •  HUD & Tools", 0xFF5CE1FF.toInt(), left, top, right, mouseX, mouseY, showTestAlert = true)

        val toggles: List<Triple<String, String, Pair<Boolean, () -> Unit>>> = listOf(
            Triple("Boss HP & Phase HUD", "Live HP, phase, Cocoon & ticks for all 6 slayers", Pair(cfg.slayerBossHudEnabled) {
                cfg.slayerBossHudEnabled = !cfg.slayerBossHudEnabled; SkydreamsConfig.save()
            }),
            Triple("Kills-to-Level HUD", "Level progress, kills left, Last-5 Avg & ETA", Pair(cfg.slayerProgressHudEnabled) {
                cfg.slayerProgressHudEnabled = !cfg.slayerProgressHudEnabled; SkydreamsConfig.save()
            }),
            Triple("Only on Slayer Island", "Hides Progress HUD in Hub/other islands unless valid", Pair(cfg.slayerProgressOnlyOnSlayerIsland) {
                cfg.slayerProgressOnlyOnSlayerIsland = !cfg.slayerProgressOnlyOnSlayerIsland; SkydreamsConfig.save()
            }),
            Triple("Only on Active Quest", "Hides Progress HUD when no slayer quest is active", Pair(cfg.slayerProgressOnlyWhenActiveQuest) {
                cfg.slayerProgressOnlyWhenActiveQuest = !cfg.slayerProgressOnlyWhenActiveQuest; SkydreamsConfig.save()
            }),
            Triple("Real Shuriken [✯ ✕/✓]", "Shows if boss is tagged by a Real Shuriken", Pair(cfg.slayerShowShurikenStatus) {
                cfg.slayerShowShurikenStatus = !cfg.slayerShowShurikenStatus; SkydreamsConfig.save()
            }),
            Triple("Damage Breakdown (Beta)", "Opt-in Raw / Fire / Poison post-kill breakdown", Pair(cfg.slayerDamageBreakdownBeta) {
                cfg.slayerDamageBreakdownBeta = !cfg.slayerDamageBreakdownBeta; SkydreamsConfig.save()
            }),
            Triple("Weird / Weirder Tuba", "20s / 30s Howl buff countdown pill in /sd gui", Pair(cfg.tubaTimerHudEnabled) {
                cfg.tubaTimerHudEnabled = !cfg.tubaTimerHudEnabled; SkydreamsConfig.save()
            }),
            Triple("3D World Hitboxes", "Master toggle for Glyph, Possessed Wolf & Egg boxes", Pair(cfg.slayer3dBoxesEnabled) {
                cfg.slayer3dBoxesEnabled = !cfg.slayer3dBoxesEnabled; SkydreamsConfig.save()
            }),
            Triple("Miniboss Spawn Alert", "Alert + box when high-tier minibosses spawn nearby", Pair(cfg.slayerMinibossAlertEnabled) {
                cfg.slayerMinibossAlertEnabled = !cfg.slayerMinibossAlertEnabled; SkydreamsConfig.save()
            }),
            Triple("Kill Time in Chat", "1-line post-kill summary with Avg5 & kills left", Pair(cfg.slayerKillTimeChatEnabled) {
                cfg.slayerKillTimeChatEnabled = !cfg.slayerKillTimeChatEnabled; SkydreamsConfig.save()
            }),
            Triple("HUD: Avg Time (Last 5)", "Show rolling 5-kill average on Progress HUD", Pair(cfg.slayerHudShowAvgTime) {
                cfg.slayerHudShowAvgTime = !cfg.slayerHudShowAvgTime; SkydreamsConfig.save()
            }),
            Triple("HUD: Kills Needed", "Show kills-to-level row on Progress HUD", Pair(cfg.slayerHudShowKillsToLevel) {
                cfg.slayerHudShowKillsToLevel = !cfg.slayerHudShowKillsToLevel; SkydreamsConfig.save()
            }),
            Triple("HUD: Level-Up ETA", "Show estimated time to next slayer level", Pair(cfg.slayerHudShowEta) {
                cfg.slayerHudShowEta = !cfg.slayerHudShowEta; SkydreamsConfig.save()
            }),
            Triple("Aatrox +25% XP", "Auto-detected or toggle manually for kills calc", Pair(cfg.slayerAatroxBonus) {
                cfg.slayerAatroxBonus = !cfg.slayerAatroxBonus; SkydreamsConfig.save()
            }),
        )

        val listTop = top + 18
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(40)
        val rows = (toggles.size + 1) / 2
        val hitboxCardH = 74
        val totalContentH = rows * 35 + hitboxCardH + 52

        maxScroll = (totalContentH - listHeight).coerceAtLeast(0)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())
        val scrollPx = visualScroll.roundToInt()

        val areaRight = if (maxScroll > 0) right - 9 else right
        val areaW = (areaRight - left).coerceAtLeast(180)

        graphics.enableScissor(left, listTop, areaRight + 1, listBottom)
        var y = listTop - scrollPx

        y = drawSlayerToggleGrid(graphics, toggles, left, y, areaW, listTop, listBottom, mouseX, mouseY) + 6
        y = drawHitboxCustomizationCard(graphics, left, y, areaW, listTop, listBottom, mouseX, mouseY, 0xFF5CE1FF.toInt(), 0x663A4864, bentoMode = false) + 8

        val btnH = 19
        var ax = left
        val footerBtns: List<Triple<String, Int, () -> Unit>> = listOf(
            Triple("Move & Resize HUDs", 0xFFD49BFF.toInt()) {
                minecraft.gui.setScreen(OverlayPositionScreen(this, OverlayPositionScreen.Target.SLAYER_BOSS))
            },
            Triple("Reset HUD Positions", 0xFFFFD155.toInt()) {
                cfg.slayerBossHudX = -1; cfg.slayerBossHudY = -1; cfg.slayerBossHudScale = 1.0f
                cfg.slayerProgressHudX = -1; cfg.slayerProgressHudY = -1; cfg.slayerProgressHudScale = 1.0f
                cfg.tubaTimerHudX = -1; cfg.tubaTimerHudY = -1; cfg.tubaTimerHudScale = 1.0f
                SkydreamsConfig.save()
                settingsFeedback = "✓ All Slayer & Tuba HUD positions reset!"
                settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
            },
            Triple("Reset All Sessions", 0xFFFF6B6B.toInt()) {
                SlayerProfile.resetSession(null)
                settingsFeedback = "✓ All slayer session stats cleared!"
                settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
            },
        )
        for ((lbl, col, action) in footerBtns) {
            val bw = font.width(lbl) + 12
            if (ax + bw > left + areaW + 2) break
            val visTop = max(y, listTop)
            val visBot = minOf(y + btnH, listBottom)
            val hov = mouseX in ax until (ax + bw) && mouseY in visTop until visBot
            fillRounded(graphics, ax, y, bw, btnH, 2, if (hov) 0x9925344D.toInt() else 0x77141C2B)
            outlineRounded(graphics, ax, y, bw, btnH, 2, col)
            graphics.text(font, lbl, ax + 6, y + 5, col, false)
            if (visBot > visTop) {
                clickRegions += ClickRegion(ax, visTop, bw, visBot - visTop, onClick = action)
            }
            ax += bw + 6
        }
        if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs) {
            graphics.text(font, settingsFeedback, left, y + btnH + 5, 0xFF55FF7F.toInt(), false)
        }

        graphics.disableScissor()
        drawSlayerScrollbar(graphics, right, listTop, listBottom, listHeight, totalContentH, 0x995CE1FF.toInt())
    }

    private fun drawHitboxCustomizationCard(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
        accent: Int,
        borderCol: Int,
        bentoMode: Boolean,
    ): Int {
        val cfg = SkydreamsConfig.data
        val cardH = 72
        if (bentoMode) {
            drawBentoCard(graphics, x, y, w, cardH, hovered = false, borderColor = borderCol)
        } else {
            fillRounded(graphics, x, y, w, cardH, 3, 0x77141C2B)
            outlineRounded(graphics, x, y, w, cardH, 3, borderCol)
        }

        // Row 1: Title + Live 3D Box Swatch Preview + Style Segmented Pills (Lines Only | Translucent | Solid)
        val row1Y = y + 7
        drawText(graphics, "3D Hitbox Style & Miniboss Color", x + 8, row1Y + 2, 0xFFF2F6FF.toInt(), true)

        val styles = listOf(HitboxStyle.OUTLINE, HitboxStyle.TRANSLUCENT, HitboxStyle.SOLID)
        var sx = x + w - 8
        for (st in styles.reversed()) {
            val bw = textW(st.label, true) + 10
            sx -= bw
            val visTop = max(row1Y, clipTop)
            val visBot = minOf(row1Y + 15, clipBottom)
            val selected = cfg.slayerBoxStyle == st
            val hov = mouseX in sx until (sx + bw) && mouseY in visTop until visBot
            val bg = if (selected) argb(accent and 0xFFFFFF, 0.24) else if (bentoMode) bentoSubCardBg(hov) else if (hov) 0x9925344D.toInt() else 0x77101624
            val bdr = if (selected) accent else borderCol
            fillRounded(graphics, sx, row1Y, bw, 15, 3, bg)
            outlineRounded(graphics, sx, row1Y, bw, 15, 3, bdr)
            drawText(graphics, st.label, sx + 5, row1Y + 3, if (selected) brighten(accent) else 0xFFB5C2D6.toInt(), selected)
            if (visBot > visTop) {
                clickRegions += ClickRegion(sx, visTop, bw, visBot - visTop) {
                    cfg.slayerBoxStyle = st
                    SkydreamsConfig.save()
                }
            }
            sx -= 4
        }

        // Row 2: Fill Opacity control (active in Translucent mode; clearly labeled in Lines Only / Solid)
        val row2Y = y + 27
        val opLabel = when (cfg.slayerBoxStyle) {
            HitboxStyle.OUTLINE -> "Fill Opacity: 0% (Lines Only)"
            HitboxStyle.SOLID -> "Fill Opacity: Solid (${cfg.slayerBoxFillOpacity.coerceAtLeast(85)}%)"
            HitboxStyle.TRANSLUCENT -> "Fill Opacity: ${cfg.slayerBoxFillOpacity}%"
        }
        drawText(graphics, opLabel, x + 8, row2Y + 3, if (cfg.slayerBoxStyle == HitboxStyle.OUTLINE) 0xFF7B879B.toInt() else 0xFFD0DCEB.toInt(), false)

        val stepBtns = listOf("-10%" to -10, "-5%" to -5, "+5%" to 5, "+10%" to 10)
        var bx = x + w - 8
        for ((lbl, delta) in stepBtns.reversed()) {
            val bw = textW(lbl) + 8
            bx -= bw
            val visTop = max(row2Y, clipTop)
            val visBot = minOf(row2Y + 15, clipBottom)
            val hov = mouseX in bx until (bx + bw) && mouseY in visTop until visBot
            val bg = if (bentoMode) bentoSubCardBg(hov) else if (hov) 0x9925344D.toInt() else 0x77101624
            fillRounded(graphics, bx, row2Y, bw, 15, 3, bg)
            outlineRounded(graphics, bx, row2Y, bw, 15, 3, if (hov) accent else borderCol)
            drawText(graphics, lbl, bx + 4, row2Y + 3, if (cfg.slayerBoxStyle == HitboxStyle.OUTLINE) 0xFF6B7280.toInt() else 0xFFE2E8F0.toInt(), false)
            if (visBot > visTop) {
                clickRegions += ClickRegion(bx, visTop, bw, visBot - visTop) {
                    if (cfg.slayerBoxStyle == HitboxStyle.OUTLINE) {
                        cfg.slayerBoxStyle = HitboxStyle.TRANSLUCENT
                    }
                    cfg.slayerBoxFillOpacity = (cfg.slayerBoxFillOpacity + delta).coerceIn(5, 100)
                    SkydreamsConfig.save()
                }
            }
            bx -= 3
        }

        // Row 3: Miniboss Box Color Swatches + Live Box Preview Chip
        val row3Y = y + 48
        drawText(graphics, "Miniboss Color:", x + 8, row3Y + 4, 0xFF9CA3AF.toInt(), false)

        val swatches = listOf(
            0xFFD155 to "Gold",
            0x38BDF8 to "Cyan",
            0x4ADE80 to "Neon Green",
            0xC57BFF to "Purple",
            0xFF5F5F to "Crimson",
            0xFF72D2 to "Pink",
            0xFF9838 to "Orange",
            0xF8FAFC to "White",
        )
        var swX = x + 8 + textW("Miniboss Color:") + 8
        val swSize = 15
        for ((rgb, swName) in swatches) {
            if (swX + swSize > x + w - 34) break
            val visTop = max(row3Y, clipTop)
            val visBot = minOf(row3Y + swSize, clipBottom)
            val selected = (cfg.slayerMinibossBoxColorRgb and 0xFFFFFF) == rgb
            val hov = mouseX in swX until (swX + swSize) && mouseY in visTop until visBot
            fillRounded(graphics, swX, row3Y, swSize, swSize, 3, (0xFF shl 24) or rgb)
            outlineRounded(
                graphics,
                swX,
                row3Y,
                swSize,
                swSize,
                3,
                if (selected) 0xFFFFFFFF.toInt() else if (hov) 0xCCFFFFFF.toInt() else 0x8810141C.toInt(),
            )
            if (selected) {
                outlineRounded(graphics, swX + 1, row3Y + 1, swSize - 2, swSize - 2, 2, 0xFF10141C.toInt())
            }
            if (hov) {
                pendingTooltip = listOf(Component.literal("Miniboss Box: $swName").withStyle(ChatFormatting.YELLOW))
            }
            if (visBot > visTop) {
                clickRegions += ClickRegion(swX, visTop, swSize, visBot - visTop) {
                    cfg.slayerMinibossBoxColorRgb = rgb
                    SkydreamsConfig.save()
                }
            }
            swX += swSize + 4
        }

        // Mini live preview swatch on the far right showing exact Outline/Translucent/Solid look!
        val prevS = 16
        val prevX = x + w - prevS - 8
        val prevRgb = cfg.slayerMinibossBoxColorRgb and 0xFFFFFF
        val prevFillAlpha = when (cfg.slayerBoxStyle) {
            HitboxStyle.OUTLINE -> 0.0
            HitboxStyle.TRANSLUCENT -> (cfg.slayerBoxFillOpacity.coerceIn(5, 100) / 100.0)
            HitboxStyle.SOLID -> (cfg.slayerBoxFillOpacity.coerceAtLeast(85) / 100.0)
        }
        fillRounded(graphics, prevX, row3Y, prevS, prevS, 2, 0xFF0E121A.toInt())
        if (prevFillAlpha > 0.01) {
            fillRounded(graphics, prevX + 1, row3Y + 1, prevS - 2, prevS - 2, 1, argb(prevRgb, prevFillAlpha))
        }
        outlineRounded(graphics, prevX, row3Y, prevS, prevS, 2, (0xFF shl 24) or prevRgb)

        return y + cardH
    }

    private fun buildPerSlayerToggles(type: SlayerType): List<Triple<String, String, Pair<Boolean, () -> Unit>>> {
        val cfg = SkydreamsConfig.data
        val list = mutableListOf<Triple<String, String, Pair<Boolean, () -> Unit>>>()
        when (type) {
            SlayerType.ENDERMAN -> {
                list += Triple("Yang Glyph Banner", "Pulsing beacon countdown alert", Pair(cfg.slayerYangGlyphAlertEnabled) {
                    cfg.slayerYangGlyphAlertEnabled = !cfg.slayerYangGlyphAlertEnabled; SkydreamsConfig.save()
                })
                list += Triple("Yang Glyph 3D Box", "Bright 3D box on thrown beacon", Pair(cfg.slayerEmanGlyphBox) {
                    cfg.slayerEmanGlyphBox = !cfg.slayerEmanGlyphBox; SkydreamsConfig.save()
                })
                list += Triple("Yang Glyph Sound", "Soft ping when beacon lands", Pair(cfg.slayerYangGlyphSoundEnabled) {
                    cfg.slayerYangGlyphSoundEnabled = !cfg.slayerYangGlyphSoundEnabled; SkydreamsConfig.save()
                })
                list += Triple("Nukekubi Counter", "Active heads count below 33% HP", Pair(cfg.slayerEmanNukekubiCounter) {
                    cfg.slayerEmanNukekubiCounter = !cfg.slayerEmanNukekubiCounter; SkydreamsConfig.save()
                })
            }
            SlayerType.WOLF -> {
                list += Triple("Possessed Chief Box", "Neon box on T5 Possessed Wolf", Pair(cfg.slayerWolfPossessedBox) {
                    cfg.slayerWolfPossessedBox = !cfg.slayerWolfPossessedBox; SkydreamsConfig.save()
                })
                list += Triple("Explosive Wolf Alert", "Banner for Black Explosive Wolf", Pair(cfg.slayerWolfExplosiveAlert) {
                    cfg.slayerWolfExplosiveAlert = !cfg.slayerWolfExplosiveAlert; SkydreamsConfig.save()
                })
            }
            SlayerType.SPIDER -> {
                list += Triple("Egg Sac 3D Boxes", "Highlights T3–T5 floating Eggs", Pair(cfg.slayerSpiderEggBox) {
                    cfg.slayerSpiderEggBox = !cfg.slayerSpiderEggBox; SkydreamsConfig.save()
                })
                list += Triple("Bat Barrage Alert", "Banner on T4–T5 Primordial Bats", Pair(cfg.slayerSpiderBatAlert) {
                    cfg.slayerSpiderBatAlert = !cfg.slayerSpiderBatAlert; SkydreamsConfig.save()
                })
            }
            SlayerType.BLAZE -> {
                list += Triple("Attunement Border", "Tints Boss HUD per dagger color", Pair(cfg.slayerBlazeAttunementBorder) {
                    cfg.slayerBlazeAttunementBorder = !cfg.slayerBlazeAttunementBorder; SkydreamsConfig.save()
                })
                list += Triple("Fire Pillar Alert", "7s countdown + 3D box on Pillars", Pair(cfg.slayerBlazePillarAlert) {
                    cfg.slayerBlazePillarAlert = !cfg.slayerBlazePillarAlert; SkydreamsConfig.save()
                })
            }
            SlayerType.ZOMBIE -> {
                list += Triple("TNT / Nuke Alert", "Banner for T5 Atoned TNT / Nuke", Pair(cfg.slayerZombieTntAlert) {
                    cfg.slayerZombieTntAlert = !cfg.slayerZombieTntAlert; SkydreamsConfig.save()
                })
            }
            SlayerType.VAMPIRE -> {
                list += Triple("STAKE NOW! Alert", "Flashes & boxes under 20% HP", Pair(cfg.slayerVampStakeAlert) {
                    cfg.slayerVampStakeAlert = !cfg.slayerVampStakeAlert; SkydreamsConfig.save()
                })
                list += Triple("Impel Callout", "Center order for Impel actions", Pair(cfg.slayerVampImpelAlert) {
                    cfg.slayerVampImpelAlert = !cfg.slayerVampImpelAlert; SkydreamsConfig.save()
                })
                list += Triple("Spring / Ichor Box", "Highlights Spring & Blood Ichor", Pair(cfg.slayerVampIchorBox) {
                    cfg.slayerVampIchorBox = !cfg.slayerVampIchorBox; SkydreamsConfig.save()
                })
                list += Triple("Spring Sound Fix", "Stops wither spam muting audio", Pair(cfg.slayerVampSpringSoundFix) {
                    cfg.slayerVampSpringSoundFix = !cfg.slayerVampSpringSoundFix; SkydreamsConfig.save()
                })
            }
        }
        // Common useful toggles right inside each slayer tab too
        if (type != SlayerType.VAMPIRE) {
            list += Triple("Real Shuriken [✯ ✓]", "Shuriken status on Boss HUD", Pair(cfg.slayerShowShurikenStatus) {
                cfg.slayerShowShurikenStatus = !cfg.slayerShowShurikenStatus; SkydreamsConfig.save()
            })
            list += Triple("Miniboss Alert", "Alert + gold box on miniboss", Pair(cfg.slayerMinibossAlertEnabled) {
                cfg.slayerMinibossAlertEnabled = !cfg.slayerMinibossAlertEnabled; SkydreamsConfig.save()
            })
        }
        return list
    }

    private fun drawSlayerToggleGrid(
        graphics: GuiGraphicsExtractor,
        toggles: List<Triple<String, String, Pair<Boolean, () -> Unit>>>,
        left: Int,
        startY: Int,
        areaW: Int,
        listTop: Int,
        listBottom: Int,
        mouseX: Int,
        mouseY: Int,
    ): Int {
        val tGap = 6
        val tColW = (areaW - tGap) / 2
        val tRowH = 30
        for (i in toggles.indices) {
            val col = i % 2
            val row = i / 2
            val tx = left + col * (tColW + tGap)
            val ty = startY + row * (tRowH + 5)
            val (tTitle, tDesc, stateAndAction) = toggles[i]
            val enabled = stateAndAction.first
            val visTop = max(ty, listTop)
            val visBot = minOf(ty + tRowH, listBottom)
            val hovered = mouseX in tx until (tx + tColW) && mouseY in visTop until visBot

            fillRounded(graphics, tx, ty, tColW, tRowH, 2, if (hovered) 0x991C2436.toInt() else 0x66121826)
            outlineRounded(graphics, tx, ty, tColW, tRowH, 2, if (enabled) 0x994CE8D0.toInt() else 0x553A4864)

            val badge = if (enabled) "ON" else "OFF"
            val badgeW = font.width(badge) + 8
            val bx = tx + tColW - badgeW - 6
            fillRounded(graphics, bx, ty + 5, badgeW, 12, 2, if (enabled) 0xAA1A4D30.toInt() else 0x883A1E24.toInt())
            outlineRounded(graphics, bx, ty + 5, badgeW, 12, 2, if (enabled) 0xFF55FF7F.toInt() else 0xFFFF5F5F.toInt())
            graphics.text(font, badge, bx + 4, ty + 7, if (enabled) 0xFF8CFFA8.toInt() else 0xFFFF9A9A.toInt(), false)

            graphics.text(font, trimToWidth(tTitle, tColW - badgeW - 18), tx + 7, ty + 5, 0xFFEEF4FF.toInt(), true)
            graphics.text(font, trimToWidth(tDesc, tColW - 14), tx + 7, ty + 17, 0xFF98A6BE.toInt(), false)

            if (visBot > visTop) {
                clickRegions += ClickRegion(tx, visTop, tColW, visBot - visTop, onClick = stateAndAction.second)
            }
        }
        val rows = (toggles.size + 1) / 2
        return startY + rows * (tRowH + 5)
    }

    private fun drawSlayerScrollbar(
        graphics: GuiGraphicsExtractor,
        right: Int,
        listTop: Int,
        listBottom: Int,
        listHeight: Int,
        totalContentH: Int,
        thumbColor: Int,
    ) {
        if (maxScroll > 0) {
            scrollTrackX = right - 5
            scrollTrackTop = listTop
            scrollTrackHeight = listHeight
            scrollThumbHeight = max(20, (listHeight.toDouble() * listHeight / totalContentH).toInt()).coerceAtMost(listHeight)
            val thumbY = listTop + ((listHeight - scrollThumbHeight) * (visualScroll / maxScroll)).roundToInt()
            graphics.fill(scrollTrackX, listTop, scrollTrackX + 4, listBottom, 0x44000000)
            graphics.fill(scrollTrackX, thumbY, scrollTrackX + 4, thumbY + scrollThumbHeight, thumbColor)
        } else {
            scrollTrackHeight = 0
        }
    }

    private fun renderUpgradesTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        val isModern = true
        val ironman = cfg.ironmanMode
        val isTracking = upgradeStatMode == UpgradeStatMode.TRACKING
        val statName = if (isTracking) "Tracking" else "Magic Find"
        val statSymbol = if (isTracking) TrackingCatalog.SYMBOL else "✯"

        val allEntries = if (isTracking) {
            TrackingCatalog.entriesFor(TrackingSection.ALL, includeGlobal = true)
        } else {
            MagicFindCatalog.entriesFor(MagicFindSection.ALL, includeGlobal = true)
        }
        val rawUpgrades = MagicFindPriceService.buildUpgrades(allEntries)

        val query = searchQuery.trim()
        val upgrades = if (query.isEmpty()) {
            rawUpgrades
        } else {
            rawUpgrades.filter { u ->
                u.entry.name.contains(query, ignoreCase = true) ||
                    u.entry.detail.contains(query, ignoreCase = true) ||
                    u.ironmanGuide.contains(query, ignoreCase = true)
            }
        }

        // Row 1: Stat Switcher (✯ Magic Find |  Tracking) + Mode badge
        var sx = left
        sx = drawFilterPill(
            graphics = graphics,
            x = sx,
            y = top - 2,
            selected = !isTracking,
            borderColor = 0xFF55AAFF.toInt(),
            segments = listOf("✯ Magic Find" to 0xFF5CE1FF.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            upgradeStatMode = UpgradeStatMode.MAGIC_FIND
            resetScroll()
        } + 5

        drawFilterPill(
            graphics = graphics,
            x = sx,
            y = top - 2,
            selected = isTracking,
            borderColor = 0xFFB87BFF.toInt(),
            segments = listOf("${TrackingCatalog.SYMBOL} Tracking" to 0xFFD49BFF.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            upgradeStatMode = UpgradeStatMode.TRACKING
            resetScroll()
        }

        val modeLabel = if (ironman) "Ironman Mode" else "Normal (BZ / AH)"
        val modeColor = if (ironman) 0xFF55FF7F.toInt() else 0xFF5CE1FF.toInt()
        val modeW = font.width(modeLabel) + 10
        val modeX = right - modeW
        graphics.fill(modeX, top - 2, right, top + 13, if (isModern) 0x661A2233 else 0xFF1A2233.toInt())
        graphics.outline(modeX, top - 2, modeW, 15, modeColor)
        graphics.text(font, modeLabel, modeX + 5, top + 1, modeColor, false)

        // Row 2: Controls
        val controlsY = top + 17
        if (!ironman) {
            var cx = left
            cx = drawFilterPill(
                graphics = graphics,
                x = cx,
                y = controlsY,
                selected = upgradeSortMode == UpgradeSortMode.COINS_PER_MF,
                borderColor = 0xFFFFD155.toInt(),
                segments = listOf("Best Coins / $statSymbol" to 0xFFFFD155.toInt()),
                mouseX = mouseX,
                mouseY = mouseY,
            ) {
                upgradeSortMode = UpgradeSortMode.COINS_PER_MF
                resetScroll()
            } + 5

            cx = drawFilterPill(
                graphics = graphics,
                x = cx,
                y = controlsY,
                selected = upgradeSortMode == UpgradeSortMode.CHEAPEST_TOTAL,
                borderColor = 0xFF5CE1FF.toInt(),
                segments = listOf("Cheapest Total" to 0xFF5CE1FF.toInt()),
                mouseX = mouseX,
                mouseY = mouseY,
            ) {
                upgradeSortMode = UpgradeSortMode.CHEAPEST_TOTAL
                resetScroll()
            } + 5

            val priceBtnLabel = if (MagicFindPriceService.isLoading) "Loading..." else "Refresh Prices"
            val priceBtnW = font.width(priceBtnLabel) + 10
            val priceBtnX = (right - priceBtnW).coerceAtLeast(cx)
            if (priceBtnX + priceBtnW <= right + 2) {
                val hovered = isInside(mouseX, mouseY, priceBtnX, controlsY, priceBtnW, 15)
                val btnBg = if (isModern) {
                    if (hovered) 0x88283752.toInt() else 0x551A2130.toInt()
                } else {
                    if (hovered) 0xFF283752.toInt() else 0xFF1A2130.toInt()
                }
                graphics.fill(priceBtnX, controlsY, priceBtnX + priceBtnW, controlsY + 15, btnBg)
                graphics.outline(priceBtnX, controlsY, priceBtnW, 15, 0xFF495A7A.toInt())
                graphics.text(font, priceBtnLabel, priceBtnX + 5, controlsY + 3, 0xFFC5CDDC.toInt(), false)
                clickRegions += ClickRegion(priceBtnX, controlsY, priceBtnW, 15, onClick = {
                    MagicFindPriceService.ensureLoadedAsync(force = true)
                })
            }
        } else {
            graphics.text(
                font,
                trimToWidth("Sorted by highest +$statSymbol gain — shows where to grind, craft, or buy from NPCs.", right - left),
                left,
                controlsY + 3,
                0xFF98A2B8.toInt(),
                false,
            )
        }

        var listTop = controlsY + 20

        if (!ironman && (MagicFindPriceService.isLoading || !MagicFindPriceService.hasPrices)) {
            val bannerH = 16
            graphics.fill(left, listTop, right, listTop + bannerH, if (isModern) 0x771D2434 else 0xFF1D2434.toInt())
            graphics.outline(left, listTop, right - left, bannerH, 0xFF3A4B6C.toInt())
            val msg = MagicFindPriceService.statusMessage
            graphics.text(font, trimToWidth(msg, right - left - 12), left + 6, listTop + 4, 0xFFFFD155.toInt(), false)
            listTop += bannerH + 5
        }

        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(24)
        val scrollbarReserve = 9
        val contentAreaRight = right - scrollbarReserve
        val contentAreaWidth = (contentAreaRight - left).coerceAtLeast(100)

        if (upgrades.isEmpty()) {
            maxScroll = 0
            targetScroll = 0.0
            visualScroll = 0.0
            val emptyMsg = if (query.isEmpty()) "All $statName sources maxed! GG!" else "No matching upgrades."
            graphics.text(font, emptyMsg, left, listTop + 8, 0xFF55FF7F.toInt(), false)
            return
        }

        val sections: List<Pair<String, List<MagicFindUpgrade>>> = if (ironman) {
            val sorted = upgrades.sortedWith(compareByDescending<MagicFindUpgrade> { it.mfGain }.thenBy { it.entry.name })
            listOf("IRONMAN ${statName.uppercase()} ROADMAP (${sorted.size})" to sorted)
        } else {
            val buyable = upgrades.filter { it.totalCostCoins != null }.let { list ->
                when (upgradeSortMode) {
                    UpgradeSortMode.COINS_PER_MF -> list.sortedWith(compareBy<MagicFindUpgrade> { it.coinsPerMf ?: Double.MAX_VALUE }.thenBy { it.totalCostCoins ?: Double.MAX_VALUE })
                    UpgradeSortMode.CHEAPEST_TOTAL -> list.sortedWith(compareBy<MagicFindUpgrade> { it.totalCostCoins ?: Double.MAX_VALUE }.thenByDescending { it.mfGain })
                }
            }
            val grind = upgrades.filter { it.totalCostCoins == null }
                .sortedWith(compareByDescending<MagicFindUpgrade> { it.mfGain }.thenBy { it.entry.name })
            buildList {
                if (buyable.isNotEmpty()) {
                    val sortTitle = if (upgradeSortMode == UpgradeSortMode.COINS_PER_MF) {
                        "BUYABLE UPGRADES — BEST COINS / $statSymbol (${buyable.size})"
                    } else {
                        "BUYABLE UPGRADES — CHEAPEST FIRST (${buyable.size})"
                    }
                    add(sortTitle to buyable)
                }
                if (grind.isNotEmpty()) {
                    add("GRIND / NPC / SOULBOUND UPGRADES (${grind.size})" to grind)
                }
            }
        }

        val sectionHeaderH = 14
        val cardH = 34
        val gapY = 4
        val totalHeight = sections.sumOf { (_, list) ->
            sectionHeaderH + list.size * (cardH + gapY) + 5
        }

        maxScroll = max(0, totalHeight - listHeight)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())

        val scrollPx = visualScroll.roundToInt()

        graphics.enableScissor(left, listTop, contentAreaRight + 1, listBottom)
        var cursorY = listTop - scrollPx

        for ((heading, list) in sections) {
            if (cursorY + sectionHeaderH >= listTop && cursorY <= listBottom) {
                val headingColor = if (heading.startsWith("GRIND")) 0xFFAAB4C8.toInt() else resolveAccent(0xFFFFD155.toInt())
                graphics.text(font, heading, left, cursorY + 2, headingColor, isModern)
            }
            cursorY += sectionHeaderH

            for (upgrade in list) {
                val cardY = cursorY
                if (cardY + cardH >= listTop && cardY <= listBottom) {
                    renderUpgradeRow(graphics, upgrade, ironman, isModern, statSymbol, left, cardY, contentAreaWidth, cardH, listTop, listBottom, mouseX, mouseY)
                }
                cursorY += cardH + gapY
            }
            cursorY += 5
        }

        graphics.disableScissor()

        if (maxScroll > 0) {
            scrollTrackX = right - 5
            scrollTrackTop = listTop
            scrollTrackHeight = listHeight
            scrollThumbHeight = max(20, (listHeight.toDouble() * listHeight / totalHeight).toInt()).coerceAtMost(listHeight)
            val thumbY = listTop + ((listHeight - scrollThumbHeight) * (visualScroll / maxScroll)).roundToInt()
            val trackHover = isInside(mouseX, mouseY, scrollTrackX - 2, listTop, 8, listHeight)

            graphics.fill(scrollTrackX, listTop, scrollTrackX + 4, listBottom, if (isModern) 0x44000000 else 0xFF1A202E.toInt())
            val thumbColor = when {
                draggingScrollbar -> resolveAccent(0xFFFFD155.toInt())
                trackHover -> 0xFF5D7298.toInt()
                else -> 0xFF3E4E6E.toInt()
            }
            graphics.fill(scrollTrackX, thumbY, scrollTrackX + 4, thumbY + scrollThumbHeight, thumbColor)
        } else {
            scrollTrackHeight = 0
        }
    }

    private fun renderUpgradeRow(
        graphics: GuiGraphicsExtractor,
        upgrade: MagicFindUpgrade,
        ironman: Boolean,
        isModern: Boolean,
        statSymbol: String,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val visibleTop = max(y, clipTop)
        val visibleBottom = minOf(y + h, clipBottom)
        val hovered = mouseX in x until (x + w) && mouseY in visibleTop until visibleBottom
        val entry = upgrade.entry

        val bg = if (isModern) {
            if (hovered) 0x662B364E else 0x40121824
        } else {
            if (hovered) 0xFF1F2739.toInt() else 0xFF151B27.toInt()
        }
        val border = if (isModern) {
            if (hovered) 0xAA5A729C.toInt() else 0x443A4864
        } else {
            if (hovered) 0xFF4A5C80.toInt() else 0xFF242E42.toInt()
        }
        val stripeColor = when {
            ironman -> 0xFF55FF7F.toInt()
            upgrade.priceSource == "Bazaar" -> 0xFFFFD155.toInt()
            upgrade.priceSource == "Auction" -> 0xFF5CE1FF.toInt()
            else -> 0xFF8C96AA.toInt()
        }
        if (isModern) {
            fillRounded(graphics, x, y, w, h, 3, bg)
            outlineRounded(graphics, x, y, w, h, 3, border)
            graphics.fill(x + 1, y + 2, x + 3, y + h - 2, stripeColor)
        } else {
            graphics.fill(x, y, x + w, y + h, bg)
            graphics.outline(x, y, w, h, border)
            graphics.fill(x, y, x + 2, y + h, stripeColor)
        }

        graphics.fakeItem(entry.icon, x + 6, y + 9)

        val textLeft = x + 26
        val gainText = "+${MagicFindCatalog.formatMf(upgrade.mfGain)} $statSymbol"
        val gainW = font.width(gainText)

        val rightTopText = if (!ironman && upgrade.coinsPerMf != null) {
            "${MagicFindPriceService.formatCoins(upgrade.coinsPerMf)} / $statSymbol"
        } else {
            gainText
        }
        val rightTopColor = if (!ironman && upgrade.coinsPerMf != null) 0xFFFFD155.toInt() else 0xFF55FF7F.toInt()
        val rightTopW = font.width(rightTopText)

        val maxNameW = (w - 26 - rightTopW - (if (!ironman && upgrade.coinsPerMf != null) gainW + 18 else 14)).coerceAtLeast(40)
        val nameText = trimToWidth(entry.name, maxNameW)
        graphics.text(font, nameText, textLeft, y + 5, 0xFFFFFFFF.toInt(), isModern)

        if (!ironman && upgrade.coinsPerMf != null) {
            val gainX = textLeft + font.width(nameText) + 6
            graphics.text(font, gainText, gainX, y + 5, 0xFF55FF7F.toInt(), isModern)
        }
        graphics.text(font, rightTopText, x + w - rightTopW - 6, y + 5, rightTopColor, isModern)

        val subText = if (ironman || upgrade.totalCostCoins == null) {
            upgrade.ironmanGuide.ifBlank { entry.detail }
        } else {
            upgrade.costSummary
        }
        val subColor = if (!ironman && upgrade.totalCostCoins != null) 0xFFC5D0E6.toInt() else 0xFFA2AEC6.toInt()
        graphics.text(font, trimToWidth(subText, w - 34), textLeft, y + 19, subColor, false)

        if (hovered && visibleBottom > visibleTop) {
            val lines = mutableListOf<Component>(
                Component.literal(entry.name).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                Component.literal("Potential Gain: +${MagicFindCatalog.formatMf(upgrade.mfGain)} $statSymbol (${entry.bonusText})")
                    .withStyle(ChatFormatting.GREEN),
            )
            if (!ironman && upgrade.totalCostCoins != null && upgrade.coinsPerMf != null) {
                lines += Component.literal("Est. Cost: ${upgrade.costSummary}  (${MagicFindPriceService.formatCoins(upgrade.coinsPerMf)} / $statSymbol)")
                    .withStyle(ChatFormatting.YELLOW)
            }
            if (upgrade.ironmanGuide.isNotBlank()) {
                lines += Component.literal("How to get: ${upgrade.ironmanGuide}").withStyle(ChatFormatting.AQUA)
            }
            lines += Component.literal(entry.detail).withStyle(ChatFormatting.GRAY)
            if (!ironman) {
                entry.clickableHint?.let { hint ->
                    lines += Component.literal(hint).withStyle(ChatFormatting.YELLOW)
                }
            } else if (entry.onRightClick != null) {
                lines += Component.literal("Right-click to mark obtained").withStyle(ChatFormatting.YELLOW)
            }
            pendingTooltip = lines
        }

        if (visibleBottom > visibleTop) {
            val leftAction = if (!ironman) entry.onClick else null
            val rightAction = entry.onRightClick
            if (leftAction != null || rightAction != null) {
                clickRegions += ClickRegion(x, visibleTop, w, visibleBottom - visibleTop, onRightClick = rightAction, onClick = leftAction)
            }
        }
    }

    private fun renderTutorialOverlay(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val w = right - left
        val h = bottom - top
        val profile = MagicFindProfile.data

        graphics.fill(left, top, right, bottom, 0xEE131824.toInt())
        graphics.outline(left, top, w, h, 0xFF3D567A.toInt())

        var y = top + 12
        graphics.text(font, "Welcome to SkyDreams — Quick Setup", left + 14, y, 0xFF5CE1FF.toInt(), true)
        y += 13
        graphics.text(
            font,
            trimToWidth("SkyDreams never lags or polls in the background. Open these menus once to scan your profile:", w - 28),
            left + 14,
            y,
            0xFFAAB4C8.toInt(),
            false,
        )

        y += 18
        val steps = listOf(
            Triple(profile.flatBonusesScanned && profile.trackingFlatBonusesScanned, "1. Open /stats ➜ Magic Find & Tracking ➜ Flat Bonuses", "Scans Beacon, Cookie, God Pot, Brain Food, Eman 9, Pet Score"),
            Triple(profile.shardsScanned, "2. Open /am (flip through Attribute pages)", "Scans all 32 Magic Find & Tracking Attribute Shards"),
            Triple(profile.accessoriesScanned, "3. Open /ab (flip through Accessory Bag)", "Scans Magic Find & Tracking accessories + Codex rarity"),
            Triple(profile.petsScanned, "4. Open /pets (flip through Pet pages)", "Scans Pet Score & Fishing / Diana / Mythic pets"),
            Triple(profile.beaconPowerExpiresAtMs > 0L, "5. Click your Island Beacon (Optional)", "Starts live Beacon fuel countdown timer"),
        )

        val footerY = bottom - 30
        val availStepsH = (footerY - 6 - y).coerceAtLeast(90)
        val stepPitch = minOf(31, availStepsH / steps.size)
        val rowH = (stepPitch - 4).coerceAtLeast(16)
        val showDesc = rowH >= 23

        val completedCount = steps.count { it.first }
        for ((done, title, desc) in steps) {
            graphics.fill(left + 14, y, right - 14, y + rowH, if (done) 0xFF162821.toInt() else 0xFF192030.toInt())
            graphics.outline(left + 14, y, w - 28, rowH, if (done) 0xFF2D7A4D.toInt() else 0xFF2A354D.toInt())

            val sym = if (done) "✓" else "•"
            val symColor = if (done) 0xFF55FF7F.toInt() else 0xFF5CE1FF.toInt()
            val titleY = if (showDesc) y + 4 else y + (rowH - font.lineHeight) / 2
            graphics.text(font, sym, left + 22, titleY, symColor, true)
            graphics.text(font, trimToWidth(title, w - 60), left + 34, titleY, if (done) 0xFF9FFFC0.toInt() else 0xFFFFFFFF.toInt(), false)
            if (showDesc) {
                graphics.text(font, trimToWidth(desc, w - 60), left + 34, y + 14, 0xFF8C96AA.toInt(), false)
            }
            y += stepPitch
        }

        val progressText = "Scanned $completedCount / ${steps.size} steps — saved automatically across restarts!"
        graphics.text(font, trimToWidth(progressText, w - 180), left + 14, footerY + 7, 0xFF8C96AA.toInt(), false)

        val btnLabel = "Continue to SkyDreams →"
        val btnW = font.width(btnLabel) + 20
        val btnH = 22
        val btnX = right - btnW - 14
        val btnY = footerY
        val btnHover = isInside(mouseX, mouseY, btnX, btnY, btnW, btnH)
        graphics.fill(btnX, btnY, btnX + btnW, btnY + btnH, if (btnHover) 0xFF2F5E87.toInt() else 0xFF224464.toInt())
        graphics.outline(btnX, btnY, btnW, btnH, 0xFF5CE1FF.toInt())
        graphics.text(font, btnLabel, btnX + 10, btnY + 7, 0xFFFFFFFF.toInt(), true)
        clickRegions += ClickRegion(btnX, btnY, btnW, btnH, onClick = {
            SkydreamsConfig.data.completedSetupTutorial = true
            SkydreamsConfig.save()
            showTutorialOverlay = false
            searchBox?.visible = true
        })
    }

    private fun renderSettingsTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        // Sub-tab bar: Data & Scans | Social | Chat | Buff Alerts | GUI
        var tx = left
        tx = drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = settingsSubTab == SettingsSubTab.DATA_SCANS,
            borderColor = resolveAccent(0xFF5CE1FF.toInt()),
            segments = listOf("Data & Scans" to 0xFFFFFFFF.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            settingsSubTab = SettingsSubTab.DATA_SCANS
        } + 5

        tx = drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = settingsSubTab == SettingsSubTab.SOCIAL,
            borderColor = 0xFF55FFAA.toInt(),
            segments = listOf("Social" to 0xFF8CFFCA.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            settingsSubTab = SettingsSubTab.SOCIAL
        } + 5

        tx = drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = settingsSubTab == SettingsSubTab.CHAT,
            borderColor = 0xFFFFD155.toInt(),
            segments = listOf("Chat" to 0xFFFFE79A.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            settingsSubTab = SettingsSubTab.CHAT
        } + 5

        tx = drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = settingsSubTab == SettingsSubTab.BUFFS,
            borderColor = 0xFFFFA84D.toInt(),
            segments = listOf("Buff Alerts" to 0xFFFFCA80.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            settingsSubTab = SettingsSubTab.BUFFS
        } + 5

        drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = settingsSubTab == SettingsSubTab.GUI,
            borderColor = resolveAccent(0xFFB87BFF.toInt()),
            segments = listOf("GUI" to 0xFFE2B8FF.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            settingsSubTab = SettingsSubTab.GUI
        }

        val bodyStartY = top + 20
        when (settingsSubTab) {
            SettingsSubTab.DATA_SCANS -> renderDataScansSettingsSubTab(graphics, left, bodyStartY, right, bottom, mouseX, mouseY)
            SettingsSubTab.SOCIAL -> renderSocialSettingsSubTab(graphics, left, bodyStartY, right, bottom, mouseX, mouseY)
            SettingsSubTab.CHAT -> renderChatSettingsSubTab(graphics, left, bodyStartY, right, bottom, mouseX, mouseY)
            SettingsSubTab.BUFFS -> renderBuffAlertsSettingsSubTab(graphics, left, bodyStartY, right, bottom, mouseX, mouseY)
            SettingsSubTab.GUI -> renderGuiSettingsSubTab(graphics, left, bodyStartY, right, bottom, mouseX, mouseY)
        }
    }

    private fun renderBuffAlertsSettingsSubTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val config = SkydreamsConfig.data
        val isModern = true
        val maxW = right - left
        val rowBg = if (isBentoUi) 0xFF151923.toInt() else 0x55141A26
        val rowBorder = if (isBentoUi) 0xFF252B3B.toInt() else 0x663A4864

        graphics.text(
            font,
            trimToWidth("Expiring soon (1h, 30m, 5m, 1m) & missing buff warnings — toggle each buff below.", maxW),
            left,
            top,
            0xFFA2AEC6.toInt(),
            false,
        )

        var y = top + 13
        val masterToggles = listOf(
            Triple("Buff Alerts (Master Toggle)", config.buffAlertsEnabled) {
                config.buffAlertsEnabled = !config.buffAlertsEnabled
                SkydreamsConfig.save()
            },
            Triple("Top-Center HUD Warning Pill (Expiring / Missing)", config.buffAlertShowMissingHud) {
                config.buffAlertShowMissingHud = !config.buffAlertShowMissingHud
                SkydreamsConfig.save()
            },
            Triple("1h / 30m / 5m / 1m Chime & Alert Banner", config.buffAlertTitleWarnings) {
                config.buffAlertTitleWarnings = !config.buffAlertTitleWarnings
                SkydreamsConfig.save()
            },
        )

        val offW = font.width("OFF") + 12
        val onW = font.width("ON") + 12
        val offX = right - offW - 6
        val onX = offX - onW - 4
        val labelMaxW = (onX - left - 12).coerceAtLeast(80)

        for ((label, active, toggleAction) in masterToggles) {
            if (isModern) {
                fillRounded(graphics, left, y, maxW, 20, 2, rowBg)
                outlineRounded(graphics, left, y, maxW, 20, 2, rowBorder)
            } else {
                graphics.fill(left, y, right, y + 20, rowBg)
                graphics.outline(left, y, maxW, 20, rowBorder)
            }
            graphics.text(font, trimToWidth(label, labelMaxW), left + 8, y + 6, 0xFFFFFFFF.toInt(), isModern)
            drawStyleToggle(graphics, onX, y + 2, onW, 16, "ON", active, mouseX, mouseY) {
                if (!active) toggleAction()
            }
            drawStyleToggle(graphics, offX, y + 2, offW, 16, "OFF", !active, mouseX, mouseY) {
                if (active) toggleAction()
            }
            y += 23
        }

        // Per-Buff Individual 2x2 Grid
        y += 2
        graphics.text(font, "Tracked Buffs (toggle individually)", left, y, 0xFFFFCA80.toInt(), isModern)
        y += 11

        val halfGap = 6
        val halfW = (maxW - halfGap) / 2

        drawTweakRow(
            graphics, left, y, halfW, 20, rowBg, rowBorder, isModern,
            label = "Century Cake",
            valueLabel = if (config.buffAlertCake) "ON" else "OFF",
            active = config.buffAlertCake,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.buffAlertCake = !config.buffAlertCake
            SkydreamsConfig.save()
        }

        drawTweakRow(
            graphics, left + halfW + halfGap, y, halfW, 20, rowBg, rowBorder, isModern,
            label = "Island Beacon",
            valueLabel = if (config.buffAlertBeacon) "ON" else "OFF",
            active = config.buffAlertBeacon,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.buffAlertBeacon = !config.buffAlertBeacon
            SkydreamsConfig.save()
        }

        y += 23
        drawTweakRow(
            graphics, left, y, halfW, 20, rowBg, rowBorder, isModern,
            label = "Booster Cookie",
            valueLabel = if (config.buffAlertCookie) "ON" else "OFF",
            active = config.buffAlertCookie,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.buffAlertCookie = !config.buffAlertCookie
            SkydreamsConfig.save()
        }

        drawTweakRow(
            graphics, left + halfW + halfGap, y, halfW, 20, rowBg, rowBorder, isModern,
            label = "God Potion",
            valueLabel = if (config.buffAlertGodPot) "ON" else "OFF",
            active = config.buffAlertGodPot,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.buffAlertGodPot = !config.buffAlertGodPot
            SkydreamsConfig.save()
        }

        // ─── Minion Collection Timer Card ───
        y += 26
        val minionCardH = 66
        if (isModern) {
            fillRounded(graphics, left, y, maxW, minionCardH, 3, rowBg)
            outlineRounded(graphics, left, y, maxW, minionCardH, 3, rowBorder)
        } else {
            graphics.fill(left, y, right, y + minionCardH, rowBg)
            graphics.outline(left, y, maxW, minionCardH, rowBorder)
        }

        // Row 1: Minion Collection Alert ON/OFF
        graphics.text(font, trimToWidth("Minion Collection Timer (resets on Minion click)", labelMaxW), left + 8, y + 6, 0xFFFFD866.toInt(), isModern)
        drawStyleToggle(graphics, onX, y + 3, onW, 15, "ON", config.buffAlertMinions, mouseX, mouseY) {
            if (!config.buffAlertMinions) {
                config.buffAlertMinions = true
                SkydreamsConfig.save()
            }
        }
        drawStyleToggle(graphics, offX, y + 3, offW, 15, "OFF", !config.buffAlertMinions, mouseX, mouseY) {
            if (config.buffAlertMinions) {
                config.buffAlertMinions = false
                SkydreamsConfig.save()
            }
        }

        // Row 2: Alert After Hours (presets + -1h / +1h fine-tune)
        val mRow2Y = y + 23
        val thresholdLbl = "Alert After: ${MinionTracker.formatThresholdLabel(config.minionAlertHours)}"
        graphics.text(font, thresholdLbl, left + 8, mRow2Y + 3, 0xFFE2E8F0.toInt(), false)

        val hourControls = listOf(
            "12h" to { config.minionAlertHours = 12 },
            "24h" to { config.minionAlertHours = 24 },
            "48h" to { config.minionAlertHours = 48 },
            "72h" to { config.minionAlertHours = 72 },
            "-1h" to { config.minionAlertHours = (config.minionAlertHours - 1).coerceIn(1, 720) },
            "+1h" to { config.minionAlertHours = (config.minionAlertHours + 1).coerceIn(1, 720) },
        )
        var hx = right - 6
        for ((lbl, act) in hourControls.reversed()) {
            val bw = font.width(lbl) + 8
            hx -= bw
            val isPresetMatch = (lbl == "12h" && config.minionAlertHours == 12) ||
                (lbl == "24h" && config.minionAlertHours == 24) ||
                (lbl == "48h" && config.minionAlertHours == 48) ||
                (lbl == "72h" && config.minionAlertHours == 72)
            val hov = isInside(mouseX, mouseY, hx, mRow2Y, bw, 15)
            val bg = if (isPresetMatch) 0xFF1F3B4D.toInt() else if (hov) 0xFF283244.toInt() else 0xFF121620.toInt()
            val bdr = if (isPresetMatch) 0xFF38BDF8.toInt() else if (hov) 0xFF7FD4FF.toInt() else rowBorder
            fillRounded(graphics, hx, mRow2Y, bw, 15, 2, bg)
            outlineRounded(graphics, hx, mRow2Y, bw, 15, 2, bdr)
            graphics.text(font, lbl, hx + 4, mRow2Y + 3, if (isPresetMatch) 0xFF7FD4FF.toInt() else 0xFFCBD5E1.toInt(), false)
            clickRegions += ClickRegion(hx, mRow2Y, bw, 15) {
                act()
                SkydreamsConfig.save()
            }
            hx -= 3
        }

        // Row 3: Live Minion Status + "Mark Collected" button
        val mRow3Y = y + 44
        val nowMs = System.currentTimeMillis()
        val markLbl = "Mark Collected"
        val markW = font.width(markLbl) + 12
        val markX = right - markW - 6
        val markHov = isInside(mouseX, mouseY, markX, mRow3Y - 1, markW, 16)
        fillRounded(graphics, markX, mRow3Y - 1, markW, 16, 2, if (markHov) 0xFF1D4B34.toInt() else 0xFF153626.toInt())
        outlineRounded(graphics, markX, mRow3Y - 1, markW, 16, 2, 0xFF4ADE80.toInt())
        graphics.text(font, markLbl, markX + 6, mRow3Y + 3, 0xFF86EFAC.toInt(), false)
        clickRegions += ClickRegion(markX, mRow3Y - 1, markW, 16) {
            MinionTracker.markCollected()
            settingsFeedback = "✓ Minion timer reset! Next alert in ${MinionTracker.formatThresholdLabel()}."
            settingsFeedbackUntilMs = System.currentTimeMillis() + 3_500L
        }

        val lastAt = MinionTracker.lastCollectedAtMs()
        val (statusText, statusColor) = when {
            lastAt <= 0L -> "Status: Click any Minion on your island to start the timer." to 0xFF9CA3AF.toInt()
            MinionTracker.isOverdue(nowMs) -> {
                val el = MinionTracker.formatDurationCompact(MinionTracker.elapsedSinceLastMs(nowMs))
                "Status: OVERDUE! Last checked $el ago" to 0xFFFF7A7A.toInt()
            }
            else -> {
                val el = MinionTracker.formatDurationCompact(MinionTracker.elapsedSinceLastMs(nowMs))
                val rem = MinionTracker.formatDurationCompact(MinionTracker.remainingMs(nowMs))
                val who = MinionTracker.lastMinionName().takeIf { it.isNotBlank() }?.let { "$it • " } ?: ""
                "Status: ${who}Checked $el ago • Alert in $rem" to 0xFF86EFAC.toInt()
            }
        }
        val statusMaxW = (markX - left - 14).coerceAtLeast(80)
        graphics.text(font, trimToWidth(statusText, statusMaxW), left + 8, mRow3Y + 3, statusColor, false)

        // Test Warning Button
        y += minionCardH + 6
        val testLabel = "Test Buff Warning"
        val testW = font.width(testLabel) + 16
        if (y + 18 <= bottom) {
            val tHover = isInside(mouseX, mouseY, left, y, testW, 18)
            if (isModern) {
                fillRounded(graphics, left, y, testW, 18, 2, if (tHover) 0xFF42301A.toInt() else 0xFF2B2013.toInt())
                outlineRounded(graphics, left, y, testW, 18, 2, 0xFFFFB84D.toInt())
            } else {
                graphics.fill(left, y, left + testW, y + 18, if (tHover) 0xFF42301A.toInt() else 0xFF2B2013.toInt())
                graphics.outline(left, y, testW, 18, 0xFFFFB84D.toInt())
            }
            graphics.text(font, testLabel, left + 8, y + 5, 0xFFFFE29A.toInt(), true)
            clickRegions += ClickRegion(left, y, testW, 18) {
                BuffAlertHud.pushTestBuffWarning()
                settingsFeedback = "✓ Buff warning preview triggered at top-center!"
                settingsFeedbackUntilMs = System.currentTimeMillis() + 3_500L
            }
            if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs) {
                graphics.text(font, trimToWidth(settingsFeedback, maxW - testW - 10), left + testW + 8, y + 5, 0xFF55FF7F.toInt(), false)
            }
        }
    }

    private fun renderChatSettingsSubTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val config = SkydreamsConfig.data
        val isModern = true
        val maxW = right - left
        val rowBg = if (isBentoUi) 0xFF151923.toInt() else 0x55141A26
        val rowBorder = if (isBentoUi) 0xFF252B3B.toInt() else 0x663A4864

        graphics.text(
            font,
            trimToWidth("Unified Social features on Minecraft's chat bar — 100% visual (safe for SBO, Feesh & RFU).", maxW),
            left,
            top,
            0xFFA2AEC6.toInt(),
            false,
        )

        var y = top + 14
        val toggles = listOf(
            Triple("Chat Channel & Open DM Tabs (All | Guild | Party | DMs)", config.chatTabsEnabled) {
                config.chatTabsEnabled = !config.chatTabsEnabled
                SkydreamsConfig.save()
                if (!config.chatTabsEnabled) InGameChatManager.selectTab(InGameChatManager.ChatTab.All)
                else InGameChatManager.applyChatFilter()
            },
            Triple("Show Nicknames & Hover Notes in Vanilla Chat", config.chatShowNicknamesInChat) {
                config.chatShowNicknamesInChat = !config.chatShowNicknamesInChat
                SkydreamsConfig.save()
            },
            Triple("Highlight @Mentions & Trigger Words ([@] Badge)", config.chatHighlightMentions) {
                config.chatHighlightMentions = !config.chatHighlightMentions
                SkydreamsConfig.save()
            },
            Triple("In-Game ☺ Emote Picker & :Autocomplete on Chat Bar", config.chatEmojiPickerInChat) {
                config.chatEmojiPickerInChat = !config.chatEmojiPickerInChat
                SkydreamsConfig.save()
            },
        )

        val offW = font.width("OFF") + 12
        val onW = font.width("ON") + 12
        val offX = right - offW - 6
        val onX = offX - onW - 4
        val labelMaxW = (onX - left - 12).coerceAtLeast(80)

        for ((label, active, toggleAction) in toggles) {
            graphics.fill(left, y, right, y + 23, rowBg)
            graphics.outline(left, y, maxW, 23, rowBorder)
            graphics.text(font, trimToWidth(label, labelMaxW), left + 8, y + 7, 0xFFFFFFFF.toInt(), isModern)
            drawStyleToggle(graphics, onX, y + 3, onW, 17, "ON", active, mouseX, mouseY) {
                if (!active) toggleAction()
            }
            drawStyleToggle(graphics, offX, y + 3, offW, 17, "OFF", !active, mouseX, mouseY) {
                if (active) toggleAction()
            }
            y += 27
        }

        // Info card explaining SBO/Feesh compatibility + Reset Active Tab button
        y += 4
        val cardH = 38
        if (y + cardH <= bottom - 28) {
            graphics.fill(left, y, right, y + cardH, rowBg)
            graphics.outline(left, y, maxW, cardH, 0x6655FFAA)
            graphics.text(font, "Mod Compatibility Guarantee", left + 8, y + 6, 0xFF55FFAA.toInt(), isModern)
            graphics.text(
                font,
                trimToWidth("Other mods (SBO, Feesh, RFU, SkyHanni) always receive raw unmodified Hypixel chat.", maxW - 16),
                left + 8,
                y + 17,
                0xFFC5D0E6.toInt(),
                false,
            )
            graphics.text(
                font,
                trimToWidth("Typing on Guild, Party, or a DM tab auto-routes to /gc, /pc, or /msg (/ commands stay normal).", maxW - 16),
                left + 8,
                y + 27,
                0xFF98A6BE.toInt(),
                false,
            )
            y += cardH + 8
        }

        val resetLabel = "Reset Active Chat Tab to All"
        val resetW = font.width(resetLabel) + 14
        if (y + 20 <= bottom) {
            val rHover = isInside(mouseX, mouseY, left, y, resetW, 20)
            graphics.fill(left, y, left + resetW, y + 20, if (rHover) 0xFF283A56.toInt() else 0xFF1D293E.toInt())
            graphics.outline(left, y, resetW, 20, 0xFF5CE1FF.toInt())
            graphics.text(font, resetLabel, left + 7, y + 6, 0xFFD4ECFF.toInt(), false)
            clickRegions += ClickRegion(left, y, resetW, 20) {
                InGameChatManager.selectTab(InGameChatManager.ChatTab.All)
                settingsFeedback = "✓ In-game chat filter reset to All!"
                settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
            }
            if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs) {
                graphics.text(font, settingsFeedback, left + resetW + 8, y + 6, 0xFF55FF7F.toInt(), false)
            }
        }
    }

    private fun renderGuiSettingsSubTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val config = SkydreamsConfig.data
        val isBento = isBentoUi
        val accent = resolveAccent(0xFF38BDF8.toInt())
        val totalW = right - left
        val showPreview = isBento && totalW >= 360
        val previewW = if (showPreview) (totalW * 0.36).roundToInt().coerceIn(136, 178) else 0
        val cRight = if (showPreview) right - previewW - 10 else right
        val maxW = cRight - left

        val rowBg = if (isBento) bentoCardBg() else 0x55141A26
        val rowBorder = if (isBento) bentoBorderCol() else 0x663A4864

        var y = top

        // Row 1: GUI Style (Modern Bento vs Classic)
        fillRounded(graphics, left, y, maxW, 22, 3, rowBg)
        outlineRounded(graphics, left, y, maxW, 22, 3, rowBorder)
        drawText(graphics, "GUI Style", left + 8, y + 7, 0xFFFFFFFF.toInt(), true)

        val classicW = textW("Classic") + 12
        val modernW = textW("Modern (Bento)") + 12
        val classicX = cRight - classicW - 5
        val modernX = classicX - modernW - 4
        drawStyleToggle(graphics, modernX, y + 3, modernW, 16, "Modern (Bento)", config.uiStyle == UiStyle.MODERN, mouseX, mouseY) {
            config.uiStyle = UiStyle.MODERN
            SkydreamsConfig.save()
            updatePanelBounds()
        }
        drawStyleToggle(graphics, classicX, y + 3, classicW, 16, "Classic", config.uiStyle == UiStyle.CLASSIC, mouseX, mouseY) {
            config.uiStyle = UiStyle.CLASSIC
            SkydreamsConfig.save()
            updatePanelBounds()
        }
        if (isInside(mouseX, mouseY, modernX, y + 3, modernW, 16)) {
            pendingTooltip = listOf(
                Component.literal("Modern (Bento)").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
                Component.literal("Floating matte Bento layout, pill switches, live previews & compact rail.").withStyle(ChatFormatting.GRAY),
            )
        } else if (isInside(mouseX, mouseY, classicX, y + 3, classicW, 16)) {
            pendingTooltip = listOf(
                Component.literal("Classic").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD),
                Component.literal("Glowing translucent smoked-glass UI with the full left sidebar.").withStyle(ChatFormatting.GRAY),
            )
        }

        // Row 2: World Blur & Dim World (clean sliding pill switches!)
        y += 26
        val halfGap = 6
        val halfW = (maxW - halfGap) / 2

        // Left: World Blur
        val blurHov = isInside(mouseX, mouseY, left, y, halfW, 22)
        fillRounded(graphics, left, y, halfW, 22, 3, if (isBento) bentoCardBg(blurHov) else rowBg)
        outlineRounded(graphics, left, y, halfW, 22, 3, if (blurHov) accent else rowBorder)
        drawText(graphics, "World Blur", left + 7, y + 7, 0xFFFFFFFF.toInt(), true)
        drawPillSwitch(graphics, left + halfW - 31, y + 4, config.blurBehindWindow, accent)
        clickRegions += ClickRegion(left, y, halfW, 22) {
            config.blurBehindWindow = !config.blurBehindWindow
            SkydreamsConfig.save()
        }

        // Right: Dim World
        val dimX = left + halfW + halfGap
        val dimHov = isInside(mouseX, mouseY, dimX, y, halfW, 22)
        fillRounded(graphics, dimX, y, halfW, 22, 3, if (isBento) bentoCardBg(dimHov) else rowBg)
        outlineRounded(graphics, dimX, y, halfW, 22, 3, if (dimHov) accent else rowBorder)
        drawText(graphics, "Dim World", dimX + 7, y + 7, 0xFFFFFFFF.toInt(), true)
        drawPillSwitch(graphics, dimX + halfW - 31, y + 4, config.dimBehindWindow, accent)
        clickRegions += ClickRegion(dimX, y, halfW, 22) {
            config.dimBehindWindow = !config.dimBehindWindow
            SkydreamsConfig.save()
        }

        // Row 3: Window Opacity (draggable slider 20%..100% — 100% = TRUE solid opaque!)
        y += 26
        fillRounded(graphics, left, y, maxW, 24, 3, rowBg)
        outlineRounded(graphics, left, y, maxW, 24, 3, rowBorder)
        val opTitle = if (config.backgroundOpacity >= 100) "Opacity (Solid)" else "Opacity"
        drawText(graphics, opTitle, left + 8, y + 8, 0xFFFFFFFF.toInt(), true)

        val pctLabel = "${config.backgroundOpacity}%"
        val pctW = textW("100%") + 4
        val sliderW = minOf(140, (maxW - textW(opTitle) - pctW - 28).coerceAtLeast(64))
        val sliderH = 12
        val sliderX = cRight - pctW - sliderW - 10
        val sliderY = y + 6

        opacitySliderX = sliderX
        opacitySliderY = sliderY
        opacitySliderW = sliderW
        opacitySliderH = sliderH

        val sliderRatio = ((config.backgroundOpacity - 20) / 80.0).coerceIn(0.0, 1.0)
        graphics.fill(sliderX, sliderY + 3, sliderX + sliderW, sliderY + sliderH - 3, 0xFF0E121A.toInt())
        val fillW = (sliderW * sliderRatio).roundToInt()
        if (fillW > 0) {
            graphics.fill(sliderX, sliderY + 3, sliderX + fillW, sliderY + sliderH - 3, accent)
        }
        graphics.outline(sliderX, sliderY + 3, sliderW, sliderH - 6, 0xFF3E4E6E.toInt())
        val knobX = (sliderX + fillW - 3).coerceIn(sliderX, sliderX + sliderW - 6)
        graphics.fill(knobX, sliderY, knobX + 6, sliderY + sliderH, 0xFFFFFFFF.toInt())
        graphics.outline(knobX, sliderY, 6, sliderH, accent)

        drawText(graphics, pctLabel, cRight - pctW - 4, y + 8, if (config.backgroundOpacity >= 100) 0xFF69E6A8.toInt() else 0xFFE2ECFF.toInt(), true)

        // Row 4: Surface Palette Swatches
        y += 28
        fillRounded(graphics, left, y, maxW, 24, 3, rowBg)
        outlineRounded(graphics, left, y, maxW, 24, 3, rowBorder)
        val activeBgName = bgColorPresets.firstOrNull { it.rgb == config.backgroundColorRgb }?.name ?: "Custom"
        drawText(graphics, "Surface ($activeBgName)", left + 8, y + 8, 0xFFFFFFFF.toInt(), true)

        val swatchSize = 15
        val swatchGap = 4
        var swX = cRight - (bgColorPresets.size * (swatchSize + swatchGap)) - 3
        val swY = y + 4
        for (preset in bgColorPresets) {
            val selected = config.backgroundColorRgb == preset.rgb
            val hovered = isInside(mouseX, mouseY, swX, swY, swatchSize, swatchSize)
            graphics.fill(swX, swY, swX + swatchSize, swY + swatchSize, (0xFF shl 24) or shiftBrightness(preset.rgb, 24))
            val outlineColor = when {
                selected -> 0xFFFFFFFF.toInt()
                hovered -> 0xFF98B4E0.toInt()
                else -> 0xFF3A465C.toInt()
            }
            graphics.outline(swX, swY, swatchSize, swatchSize, outlineColor)
            if (hovered) {
                pendingTooltip = listOf(Component.literal("Surface: ${preset.name}").withStyle(ChatFormatting.AQUA))
            }
            clickRegions += ClickRegion(swX, swY, swatchSize, swatchSize) {
                config.backgroundColorRgb = preset.rgb
                SkydreamsConfig.save()
            }
            swX += swatchSize + swatchGap
        }

        // Row 5: Accent Color Swatches
        y += 28
        fillRounded(graphics, left, y, maxW, 24, 3, rowBg)
        outlineRounded(graphics, left, y, maxW, 24, 3, rowBorder)
        val activeAccName = accentColorPresets.firstOrNull { it.rgb == config.accentColorRgb }?.name ?: "Custom"
        drawText(graphics, "Accent ($activeAccName)", left + 8, y + 8, 0xFFFFFFFF.toInt(), true)

        var acX = cRight - (accentColorPresets.size * (swatchSize + swatchGap)) - 3
        val acY = y + 4
        for (preset in accentColorPresets) {
            val selected = config.accentColorRgb == preset.rgb
            val hovered = isInside(mouseX, mouseY, acX, acY, swatchSize, swatchSize)
            if (preset.rgb == 0) {
                graphics.fill(acX, acY, acX + swatchSize / 2, acY + swatchSize, 0xFF38BDF8.toInt())
                graphics.fill(acX + swatchSize / 2, acY, acX + swatchSize, acY + swatchSize, 0xFFA855F7.toInt())
            } else {
                graphics.fill(acX, acY, acX + swatchSize, acY + swatchSize, (0xFF shl 24) or preset.rgb)
            }
            val outlineColor = when {
                selected -> 0xFFFFFFFF.toInt()
                hovered -> 0xFFC5D4EE.toInt()
                else -> 0xFF3A465C.toInt()
            }
            graphics.outline(acX, acY, swatchSize, swatchSize, outlineColor)
            if (hovered) {
                val tip = if (preset.rgb == 0) "Accent: Auto (matches active tab)" else "Accent: ${preset.name}"
                pendingTooltip = listOf(Component.literal(tip).withStyle(ChatFormatting.AQUA))
            }
            clickRegions += ClickRegion(acX, acY, swatchSize, swatchSize) {
                config.accentColorRgb = preset.rgb
                SkydreamsConfig.save()
            }
            acX += swatchSize + swatchGap
        }

        // Row 6 & 7: Compact 2×2 Tweaks Grid
        y += 28
        drawTweakRow(
            graphics, left, y, halfW, 20, rowBg, rowBorder, true,
            label = "Columns",
            valueLabel = "${config.modernColumns} Cols",
            active = true,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.modernColumns = if (config.modernColumns == 3) 2 else 3
            SkydreamsConfig.save()
        }

        drawTweakRow(
            graphics, left + halfW + halfGap, y, halfW, 20, rowBg, rowBorder, true,
            label = "Percentages",
            valueLabel = if (config.showPercentages) "ON" else "OFF",
            active = config.showPercentages,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.showPercentages = !config.showPercentages
            SkydreamsConfig.save()
        }

        y += 24
        drawTweakRow(
            graphics, left, y, halfW, 20, rowBg, rowBorder, true,
            label = "Item Icons",
            valueLabel = if (config.showCardIcons) "ON" else "OFF",
            active = config.showCardIcons,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.showCardIcons = !config.showCardIcons
            SkydreamsConfig.save()
        }

        drawTweakRow(
            graphics, left + halfW + halfGap, y, halfW, 20, rowBg, rowBorder, true,
            label = "Global in Sub-Tabs",
            valueLabel = if (config.showGlobalInSubTabs) "ON" else "OFF",
            active = config.showGlobalInSubTabs,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.showGlobalInSubTabs = !config.showGlobalInSubTabs
            SkydreamsConfig.save()
        }

        // Bottom Reset GUI button
        y += 25
        val resetLabel = "Reset GUI Defaults"
        val resetW = textW(resetLabel) + 14
        val resetHover = isInside(mouseX, mouseY, left, y, resetW, 18)
        fillRounded(graphics, left, y, resetW, 18, 3, if (resetHover) 0xFF3E3524.toInt() else 0xFF28231A.toInt())
        outlineRounded(graphics, left, y, resetW, 18, 3, 0xFFFFD155.toInt())
        drawText(graphics, resetLabel, left + 7, y + 5, 0xFFFFE7A0.toInt(), false)
        clickRegions += ClickRegion(left, y, resetW, 18) {
            SkydreamsConfig.resetGuiDefaults()
            updatePanelBounds()
            settingsFeedback = "✓ GUI defaults restored!"
            settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
        }

        if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs && y + 18 <= bottom) {
            drawText(graphics, trimToWidth(settingsFeedback, maxW - resetW - 10), left + resetW + 8, y + 5, 0xFF55FF7F.toInt(), false)
        }

        // Right-hand Live Appearance & HUD Preview Pane (Modern Bento)
        if (showPreview) {
            renderLiveHudPreviewPane(graphics, cRight + 10, top, right, bottom, showHudToolsSummary = false)
        }
    }

    private fun drawTweakRow(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        rowBg: Int,
        rowBorder: Int,
        isModern: Boolean,
        label: String,
        valueLabel: String,
        active: Boolean,
        mouseX: Int,
        mouseY: Int,
        onClick: () -> Unit,
    ) {
        val hovered = isInside(mouseX, mouseY, x, y, w, h)
        if (isModern) {
            fillRounded(graphics, x, y, w, h, 2, if (hovered) (if (isBentoUi) bentoCardBg(true) else 0x77253249) else rowBg)
            outlineRounded(graphics, x, y, w, h, 2, if (hovered) resolveAccent(0xFF38BDF8.toInt()) else rowBorder)
        } else {
            graphics.fill(x, y, x + w, y + h, if (hovered) 0x77253249 else rowBg)
            graphics.outline(x, y, w, h, if (hovered) resolveAccent(0xFF38BDF8.toInt()) else rowBorder)
        }
        drawText(graphics, label, x + 7, y + (h - font.lineHeight) / 2, 0xFFFFFFFF.toInt(), isModern)

        val pillW = textW(valueLabel) + 10
        val px = x + w - pillW - 4
        val py = y + 3
        if (isModern) {
            fillRounded(graphics, px, py, pillW, h - 6, 2, if (active) 0xFF204832.toInt() else 0xFF2B2228.toInt())
            outlineRounded(graphics, px, py, pillW, h - 6, 2, if (active) 0xFF55FF7F.toInt() else 0xFF6B4850.toInt())
        } else {
            graphics.fill(px, py, px + pillW, py + h - 6, if (active) 0xFF204832.toInt() else 0xFF2B2228.toInt())
            graphics.outline(px, py, pillW, h - 6, if (active) 0xFF55FF7F.toInt() else 0xFF6B4850.toInt())
        }
        drawText(
            graphics,
            valueLabel,
            px + 5,
            py + ((h - 6) - font.lineHeight) / 2,
            if (active) 0xFF7BFF9C.toInt() else 0xFFC59EA6.toInt(),
            false,
        )
        clickRegions += ClickRegion(x, y, w, h, onClick = onClick)
    }

    private fun renderSocialSettingsSubTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val config = SkydreamsConfig.data
        val isModern = true
        val maxW = right - left
        val rowBg = if (isBentoUi) 0xFF151923.toInt() else 0x55141A26
        val rowBorder = if (isBentoUi) 0xFF252B3B.toInt() else 0x663A4864

        graphics.text(
            font,
            trimToWidth("Customize Social overlay, chat @mention pings, trigger words & alerts.", maxW),
            left,
            top,
            0xFFA2AEC6.toInt(),
            false,
        )

        // Row 1: Auto-open Social UI on /fl & /guild list
        var y = top + 12
        graphics.fill(left, y, right, y + 20, rowBg)
        graphics.outline(left, y, maxW, 20, rowBorder)
        graphics.text(font, "Auto-open on /fl, /friends & /guild list", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)
        val offW = font.width("OFF") + 10
        val onW = font.width("ON") + 10
        val offX = right - offW - 5
        val onX = offX - onW - 4
        drawStyleToggle(graphics, onX, y + 2, onW, 16, "ON", config.interceptSocialCommands, mouseX, mouseY) {
            config.interceptSocialCommands = true
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, offX, y + 2, offW, 16, "OFF", !config.interceptSocialCommands, mouseX, mouseY) {
            config.interceptSocialCommands = false
            SkydreamsConfig.save()
        }

        // Row 2: Alert Mode (Popup + Sound | Popup Only | OFF)
        y += 23
        graphics.fill(left, y, right, y + 20, rowBg)
        graphics.outline(left, y, maxW, 20, rowBorder)
        graphics.text(font, "Alert Style", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)

        val dmOffW = font.width("OFF") + 10
        val popOnlyW = font.width("Popup Only") + 10
        val popSoundW = font.width("Popup + Sound") + 10
        val dmOffX = right - dmOffW - 5
        val popOnlyX = dmOffX - popOnlyW - 4
        val popSoundX = popOnlyX - popSoundW - 4
        drawStyleToggle(graphics, popSoundX, y + 2, popSoundW, 16, "Popup + Sound", config.dmNotificationsEnabled && config.dmPingSoundEnabled, mouseX, mouseY) {
            config.dmNotificationsEnabled = true
            config.dmPingSoundEnabled = true
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, popOnlyX, y + 2, popOnlyW, 16, "Popup Only", config.dmNotificationsEnabled && !config.dmPingSoundEnabled, mouseX, mouseY) {
            config.dmNotificationsEnabled = true
            config.dmPingSoundEnabled = false
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, dmOffX, y + 2, dmOffW, 16, "OFF", !config.dmNotificationsEnabled, mouseX, mouseY) {
            config.dmNotificationsEnabled = false
            SkydreamsConfig.save()
        }

        // Row 3: Per-Channel Chat @Mention Pings + ★ Favorite Came Online Toast
        y += 23
        graphics.fill(left, y, right, y + 20, rowBg)
        graphics.outline(left, y, maxW, 20, rowBorder)
        graphics.text(font, "Pings & Online Alerts", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)

        val favOnW = font.width("★ Fav") + 10
        val allW = font.width("All @") + 10
        val partyW = font.width("Party @") + 10
        val guildW = font.width("Guild @") + 10
        val favOnX = right - favOnW - 5
        val allX = favOnX - allW - 4
        val partyX = allX - partyW - 4
        val guildX = partyX - guildW - 4
        drawStyleToggle(graphics, guildX, y + 2, guildW, 16, "Guild @", config.mentionGuildEnabled, mouseX, mouseY) {
            config.mentionGuildEnabled = !config.mentionGuildEnabled
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, partyX, y + 2, partyW, 16, "Party @", config.mentionPartyEnabled, mouseX, mouseY) {
            config.mentionPartyEnabled = !config.mentionPartyEnabled
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, allX, y + 2, allW, 16, "All @", config.mentionAllChatEnabled, mouseX, mouseY) {
            config.mentionAllChatEnabled = !config.mentionAllChatEnabled
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, favOnX, y + 2, favOnW, 16, "★ Fav", config.favoriteOnlineToastEnabled, mouseX, mouseY) {
            config.favoriteOnlineToastEnabled = !config.favoriteOnlineToastEnabled
            SkydreamsConfig.save()
        }
        if (isInside(mouseX, mouseY, favOnX, y + 2, favOnW, 16)) {
            pendingTooltip = listOf(
                Component.literal("★ Favorite Online Toast").withStyle(ChatFormatting.GOLD),
                Component.literal("Pop up a Steam-style ONLINE alert when a starred favorite logs in.").withStyle(ChatFormatting.GRAY),
            )
        }

        // Row 4: Extra Trigger Words (comma-separated nicknames alongside automatic IGN!)
        y += 23
        graphics.fill(left, y, right, y + 20, rowBg)
        graphics.outline(left, y, maxW, 20, rowBorder)
        graphics.text(font, "Trigger Words (IGN auto)", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)
        val triggerBoxW = (maxW - font.width("Trigger Words (IGN auto)") - 22).coerceIn(110, 220)
        customMentionBox?.let { box ->
            box.visible = true
            placeWidget(box, right - triggerBoxW - 5, y + 2, triggerBoxW, 16)
        }

        // Row 5: Alert Sound Selector (Built-in + Custom .wav files!)
        y += 23
        graphics.fill(left, y, right, y + 20, rowBg)
        graphics.outline(left, y, maxW, 20, rowBorder)
        graphics.text(font, "Alert Sound", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)

        val soundOptions = DmToastHud.availableSoundOptions()
        val curSoundName = DmToastHud.soundDisplayName(config.dmNotificationSound)
        val soundBtnLabel = "$curSoundName v"
        val soundBtnW = (font.width(soundBtnLabel) + 16).coerceIn(110, 190)
        val soundBtnX = right - soundBtnW - 5
        val soundHover = isInside(mouseX, mouseY, soundBtnX, y + 2, soundBtnW, 16)
        graphics.fill(soundBtnX, y + 2, soundBtnX + soundBtnW, y + 18, if (soundHover) 0xFF283B58.toInt() else 0xFF141B29.toInt())
        graphics.outline(soundBtnX, y + 2, soundBtnW, 16, if (soundHover) 0xFF55FFAA.toInt() else 0xFF3E4E6E.toInt())
        val trimmedSound = trimToWidth(soundBtnLabel, soundBtnW - 10)
        graphics.text(font, trimmedSound, soundBtnX + (soundBtnW - font.width(trimmedSound)) / 2, y + 6, 0xFF9CFFD0.toInt(), false)
        clickRegions += ClickRegion(soundBtnX, y + 2, soundBtnW, 16) {
            val curIdx = soundOptions.indexOfFirst { it.first.equals(config.dmNotificationSound, ignoreCase = true) }
            val next = soundOptions[(curIdx + 1) % soundOptions.size]
            config.dmNotificationSound = next.first
            SkydreamsConfig.save()
            DmToastHud.playConfiguredSound()
        }

        // Row 7: Alert Volume Slider (0%..100%)
        y += 23
        graphics.fill(left, y, right, y + 21, rowBg)
        graphics.outline(left, y, maxW, 21, rowBorder)
        graphics.text(font, "Alert Volume", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)

        val volLabel = "${config.dmNotificationVolume}%"
        val volW = font.width("100%") + 4
        val sliderW = minOf(165, (maxW - 145).coerceAtLeast(80))
        val sliderH = 11
        val sliderX = right - volW - sliderW - 9
        val sliderY = y + 5

        volumeSliderX = sliderX
        volumeSliderY = sliderY
        volumeSliderW = sliderW
        volumeSliderH = sliderH

        val volRatio = (config.dmNotificationVolume / 100.0).coerceIn(0.0, 1.0)
        graphics.fill(sliderX, sliderY + 3, sliderX + sliderW, sliderY + sliderH - 3, 0xFF0E121A.toInt())
        val fillW = (sliderW * volRatio).roundToInt()
        if (fillW > 0) {
            graphics.fill(sliderX, sliderY + 3, sliderX + fillW, sliderY + sliderH - 3, 0xFF55FFAA.toInt())
        }
        graphics.outline(sliderX, sliderY + 3, sliderW, sliderH - 6, 0xFF3E4E6E.toInt())
        val knobX = (sliderX + fillW - 3).coerceIn(sliderX, sliderX + sliderW - 6)
        graphics.fill(knobX, sliderY, knobX + 6, sliderY + sliderH, 0xFFFFFFFF.toInt())
        graphics.outline(knobX, sliderY, 6, sliderH, 0xFF55FFAA.toInt())
        graphics.text(font, volLabel, right - volW - 4, y + 6, 0xFFE2ECFF.toInt(), isModern)

        // Row 8: Alert Duration Slider (2s..15s)
        y += 24
        graphics.fill(left, y, right, y + 21, rowBg)
        graphics.outline(left, y, maxW, 21, rowBorder)
        graphics.text(font, "Alert Duration", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)

        val durSec = config.dmNotificationDurationSec.coerceIn(2, 15)
        val durLabel = "${durSec}s"
        val durSliderY = y + 5
        durationSliderX = sliderX
        durationSliderY = durSliderY
        durationSliderW = sliderW
        durationSliderH = sliderH

        val durRatio = ((durSec - 2) / 13.0).coerceIn(0.0, 1.0)
        graphics.fill(sliderX, durSliderY + 3, sliderX + sliderW, durSliderY + sliderH - 3, 0xFF0E121A.toInt())
        val durFillW = (sliderW * durRatio).roundToInt()
        if (durFillW > 0) {
            graphics.fill(sliderX, durSliderY + 3, sliderX + durFillW, durSliderY + sliderH - 3, 0xFF5CE1FF.toInt())
        }
        graphics.outline(sliderX, durSliderY + 3, sliderW, sliderH - 6, 0xFF3E4E6E.toInt())
        val durKnobX = (sliderX + durFillW - 3).coerceIn(sliderX, sliderX + sliderW - 6)
        graphics.fill(durKnobX, durSliderY, durKnobX + 6, durSliderY + sliderH, 0xFFFFFFFF.toInt())
        graphics.outline(durKnobX, durSliderY, 6, sliderH, 0xFF5CE1FF.toInt())
        graphics.text(font, durLabel, right - volW - 4, y + 6, 0xFFE2ECFF.toInt(), isModern)

        // Row 9: Test Notification + Sounds Folder (.wav) + Clear DM History
        y += 25
        val testLabel = "Test Notification"
        val testW = font.width(testLabel) + 14
        val testHover = isInside(mouseX, mouseY, left, y, testW, 19)
        graphics.fill(left, y, left + testW, y + 19, if (testHover) 0xFF235C41.toInt() else 0xFF1A4230.toInt())
        graphics.outline(left, y, testW, 19, 0xFF55FFAA.toInt())
        graphics.text(font, testLabel, left + 7, y + 5, 0xFF9CFFD0.toInt(), true)
        clickRegions += ClickRegion(left, y, testW, 19) {
            DmToastHud.pushTestNotification()
            settingsFeedback = "✓ Test popup sent (${durSec}s)!"
            settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
        }

        val folderX = left + testW + 6
        val folderLabel = "Sounds Folder (.wav)"
        val folderW = font.width(folderLabel) + 14
        if (folderX + folderW <= right + 2) {
            val fHover = isInside(mouseX, mouseY, folderX, y, folderW, 19)
            graphics.fill(folderX, y, folderX + folderW, y + 19, if (fHover) 0xFF283A56.toInt() else 0xFF1D293E.toInt())
            graphics.outline(folderX, y, folderW, 19, 0xFF5CE1FF.toInt())
            graphics.text(font, folderLabel, folderX + 7, y + 5, 0xFFD4ECFF.toInt(), false)
            clickRegions += ClickRegion(folderX, y, folderW, 19) {
                DmToastHud.openSoundsFolder()
                settingsFeedback = "✓ Drop any .wav into config/skydreams_sounds!"
                settingsFeedbackUntilMs = System.currentTimeMillis() + 5_000L
            }
        }

        val clearX = folderX + folderW + 6
        val confirmingClear = System.currentTimeMillis() < pendingClearDmHistoryUntilMs
        val clearLabel = if (confirmingClear) "Confirm Clear?" else "Clear DM History"
        val clearW = font.width(clearLabel) + 14
        if (clearX + clearW <= right + 2) {
            val cHover = isInside(mouseX, mouseY, clearX, y, clearW, 19)
            graphics.fill(clearX, y, clearX + clearW, y + 19, if (cHover) 0xFF552A2A.toInt() else 0xFF3A2024.toInt())
            graphics.outline(clearX, y, clearW, 19, 0xFFFF5F5F.toInt())
            graphics.text(font, clearLabel, clearX + 7, y + 5, 0xFFFFD6D6.toInt(), false)
            clickRegions += ClickRegion(clearX, y, clearW, 19) {
                if (confirmingClear) {
                    SocialManager.clearAllDmHistory()
                    pendingClearDmHistoryUntilMs = 0L
                    settingsFeedback = "✓ Saved DM history cleared!"
                    settingsFeedbackUntilMs = System.currentTimeMillis() + 3_500L
                } else {
                    pendingClearDmHistoryUntilMs = System.currentTimeMillis() + 4_000L
                    settingsFeedback = "Click again to confirm clearing all saved DMs."
                    settingsFeedbackUntilMs = System.currentTimeMillis() + 4_000L
                }
            }
        }

        y += 22
        if (y + 9 <= bottom) {
            val msg = if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs) {
                settingsFeedback
            } else {
                "Tip: Separate extra trigger words with commas; /sd gui moves & resizes Slayer & Tuba HUDs."
            }
            val msgCol = if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs) 0xFF55FF7F.toInt() else 0xFF8C96AA.toInt()
            graphics.text(font, trimToWidth(msg, maxW), left, y, msgCol, false)
        }
    }

    private fun renderDataScansSettingsSubTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val profile = MagicFindProfile.data
        val config = SkydreamsConfig.data
        val isModern = true
        val maxW = right - left
        val rowBg = if (isBentoUi) 0xFF151923.toInt() else 0x55141A26
        val rowBorder = if (isBentoUi) 0xFF252B3B.toInt() else 0x663A4864

        graphics.text(
            font,
            trimToWidth("Zero background polling — scans only on /sd open or menu view.", maxW),
            left,
            top,
            0xFFA2AEC6.toInt(),
            false,
        )

        // Row 1: Upgrades Mode (Normal BZ/AH vs Ironman)
        var y = top + 14
        graphics.fill(left, y, right, y + 22, rowBg)
        graphics.outline(left, y, maxW, 22, rowBorder)
        graphics.text(font, "Upgrades Mode", left + 8, y + 7, 0xFFFFFFFF.toInt(), isModern)

        val ironmanW = font.width("Ironman") + 14
        val normalW = font.width("Normal (BZ/AH)") + 14
        val ironmanX = right - ironmanW - 6
        val normalX = ironmanX - normalW - 4
        val modeToggleY = y + 3

        drawStyleToggle(graphics, normalX, modeToggleY, normalW, 16, "Normal (BZ/AH)", !config.ironmanMode, mouseX, mouseY) {
            config.ironmanMode = false
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, ironmanX, modeToggleY, ironmanW, 16, "Ironman", config.ironmanMode, mouseX, mouseY) {
            config.ironmanMode = true
            SkydreamsConfig.save()
        }

        // Collapsible SkyDreams Data & Scan Cache section!
        y += 28
        val dataArrow = if (settingsDataExpanded) "v" else ">"
        val dataHeader = "$dataArrow SkyDreams Data & Scan Cache  (${MagicFindRepository.sourceLabel})"
        val hdrHover = isInside(mouseX, mouseY, left, y, maxW, 18)
        graphics.fill(left, y, right, y + 18, if (hdrHover) 0x77253249 else rowBg)
        graphics.outline(left, y, maxW, 18, if (hdrHover) resolveAccent(0xFF5CE1FF.toInt()) else rowBorder)
        graphics.text(font, trimToWidth(dataHeader, maxW - 14), left + 7, y + 5, resolveAccent(0xFF5CE1FF.toInt()), isModern)
        clickRegions += ClickRegion(left, y, maxW, 18) {
            settingsDataExpanded = !settingsDataExpanded
        }
        y += 21

        if (settingsDataExpanded) {
            val now = System.currentTimeMillis()
            val beaconRem = profile.beaconPowerExpiresAtMs - now
            val beaconState = when {
                beaconRem > 0L -> "Active (${MagicFindCatalog.formatDurationShort(beaconRem)} left)"
                profile.beaconMfFromStats > 0.0 -> "Scanned (+${MagicFindCatalog.formatMf(profile.beaconMfFromStats)} ✯)"
                profile.trackingBeaconFromStats > 0.0 -> "Scanned (+${MagicFindCatalog.formatMf(profile.trackingBeaconFromStats)} ${TrackingCatalog.SYMBOL})"
                profile.beaconScanned -> "Scanned (Off / Expired)"
                else -> "Open /stats Flat Bonuses or Beacon"
            }

            val totalTrackedShards = MagicFindRepository.current.shards.size + TrackingRepository.current.shards.size
            val flatStatus = when {
                profile.flatBonusesScanned && profile.trackingFlatBonusesScanned -> "Scanned (MF + Tracking)"
                profile.flatBonusesScanned -> "Scanned (MF — open Tracking too)"
                profile.trackingFlatBonusesScanned -> "Scanned (Tracking — open MF too)"
                else -> "Open /stats ➜ MF & Tracking"
            }
            val rows = listOf(
                "/stats Flat Bonuses" to flatStatus,
                "Attribute Shards (/am)" to if (profile.shardsScanned) "Scanned (${profile.shardLevels.size}/$totalTrackedShards)" else "Flip through /am",
                "Bestiary (/be)" to if (profile.bestiaryScanned) "Scanned (${profile.bestiaryTiers.size}/${MagicFindCatalog.BESTIARY_MOBS.size} mobs)" else "Open /be pages",
                "Witch Stews (Alcina)" to if (profile.witchStewsScanned || profile.consumedWitchStews.isNotEmpty()) "Scanned (${profile.consumedWitchStews.size}/${MagicFindCatalog.WITCH_STEWS.size})" else "Open Year of the Witch",
                "Island Beacon" to beaconState,
                "Accessory Bag (/ab)" to if (profile.accessoriesScanned) "Scanned (${profile.obtainedAccessoryIds.size} IDs)" else "Flip through /ab",
                "Pets / Pet Score" to if (profile.petsScanned) {
                    if (profile.petScore >= 0) "Scanned (Score: ${profile.petScore})" else "Scanned (${profile.ownedPets.size} pets)"
                } else {
                    "Open /pets"
                },
            )

            for ((label, state) in rows) {
                graphics.fill(left + 4, y, right, y + 18, rowBg)
                graphics.text(font, label, left + 10, y + 5, 0xFFE2ECFF.toInt(), isModern)
                val good = state.startsWith("Scanned") || state.startsWith("Active")
                val stateColor = if (good) 0xFF55FF7F.toInt() else 0xFF8C96AA.toInt()
                val trimmedState = trimToWidth(state, maxW - font.width(label) - 28)
                graphics.text(font, trimmedState, right - font.width(trimmedState) - 8, y + 5, stateColor, false)
                y += 20
            }
        }

        // Action buttons
        val btnY = y + 6
        val refreshText = "Refresh Live Gear"
        val refreshW = font.width(refreshText) + 14
        val refreshHover = isInside(mouseX, mouseY, left, btnY, refreshW, 20)
        graphics.fill(left, btnY, left + refreshW, btnY + 20, if (refreshHover) 0xFF2C4263.toInt() else 0xFF202F47.toInt())
        graphics.outline(left, btnY, refreshW, 20, 0xFF5CE1FF.toInt())
        graphics.text(font, refreshText, left + 7, btnY + 6, 0xFFFFFFFF.toInt(), false)
        clickRegions += ClickRegion(left, btnY, refreshW, 20, onClick = {
            MagicFindScanner.scanLiveState()
            MiningScanner.scanLiveState()
            settingsFeedback = "✓ Live gear refreshed!"
            settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
        })

        val resetX = left + refreshW + 6
        val resetText = "Reset Cached Scans"
        val resetW = font.width(resetText) + 14
        val resetHover = isInside(mouseX, mouseY, resetX, btnY, resetW, 20)
        graphics.fill(resetX, btnY, resetX + resetW, btnY + 20, if (resetHover) 0xFF552A2A.toInt() else 0xFF3A2024.toInt())
        graphics.outline(resetX, btnY, resetW, 20, 0xFFFF5F5F.toInt())
        graphics.text(font, resetText, resetX + 7, btnY + 6, 0xFFFFD6D6.toInt(), false)
        clickRegions += ClickRegion(resetX, btnY, resetW, 20, onClick = {
            MagicFindProfile.resetCachedScans()
            MiningProfile.resetCachedScans()
            settingsFeedback = "✓ Cached scans cleared!"
            settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
        })

        val tutX = resetX + resetW + 6
        val tutText = "Setup Guide"
        val tutW = font.width(tutText) + 14
        if (tutX + tutW <= right + 2) {
            val tutHover = isInside(mouseX, mouseY, tutX, btnY, tutW, 20)
            graphics.fill(tutX, btnY, tutX + tutW, btnY + 20, if (tutHover) 0xFF3C3420.toInt() else 0xFF2B2619.toInt())
            graphics.outline(tutX, btnY, tutW, 20, 0xFFFFD155.toInt())
            graphics.text(font, tutText, tutX + 7, btnY + 6, 0xFFFFE7A0.toInt(), false)
            clickRegions += ClickRegion(tutX, btnY, tutW, 20, onClick = {
                showTutorialOverlay = true
                searchBox?.visible = false
            })
        }

        if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs && btnY + 25 <= bottom) {
            graphics.text(font, settingsFeedback, left, btnY + 25, 0xFF55FF7F.toInt(), false)
        }
    }

    private fun drawStyleToggle(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        label: String,
        active: Boolean,
        mouseX: Int,
        mouseY: Int,
        onClick: () -> Unit,
    ) {
        val hovered = isInside(mouseX, mouseY, x, y, w, h)
        val accent = resolveAccent(0xFF38BDF8.toInt())
        val bg = when {
            active -> if (isBentoUi) argb(accent and 0xFFFFFF, 0.24) else 0xFF284366.toInt()
            hovered -> if (isBentoUi) bentoCardBg(true) else 0xFF212B3E.toInt()
            else -> if (isBentoUi) bentoSubCardBg(false) else 0xFF131822.toInt()
        }
        val border = if (active) accent else if (isBentoUi) bentoBorderCol() else 0xFF2E384E.toInt()
        fillRounded(graphics, x, y, w, h, 2, bg)
        outlineRounded(graphics, x, y, w, h, 2, border)
        drawText(
            graphics,
            label,
            x + (w - textW(label)) / 2,
            y + (h - font.lineHeight) / 2,
            if (active) 0xFFFFFFFF.toInt() else 0xFF9CA3AF.toInt(),
            false,
        )
        clickRegions += ClickRegion(x, y, w, h, onClick = onClick)
    }

    private fun updateOpacityFromMouseX(mouseX: Double) {
        if (opacitySliderW <= 0) return
        val fraction = ((mouseX - opacitySliderX) / opacitySliderW.toDouble()).coerceIn(0.0, 1.0)
        val pct = (20 + (fraction * 80.0).roundToInt()).coerceIn(20, 100)
        if (SkydreamsConfig.data.backgroundOpacity != pct) {
            SkydreamsConfig.data.backgroundOpacity = pct
        }
    }

    private fun updateVolumeFromMouseX(mouseX: Double) {
        if (volumeSliderW <= 0) return
        val fraction = ((mouseX - volumeSliderX) / volumeSliderW.toDouble()).coerceIn(0.0, 1.0)
        val pct = (fraction * 100.0).roundToInt().coerceIn(0, 100)
        if (SkydreamsConfig.data.dmNotificationVolume != pct) {
            SkydreamsConfig.data.dmNotificationVolume = pct
        }
    }

    private fun updateDurationFromMouseX(mouseX: Double) {
        if (durationSliderW <= 0) return
        val fraction = ((mouseX - durationSliderX) / durationSliderW.toDouble()).coerceIn(0.0, 1.0)
        val sec = (2 + (fraction * 13.0).roundToInt()).coerceIn(2, 15)
        if (SkydreamsConfig.data.dmNotificationDurationSec != sec) {
            SkydreamsConfig.data.dmNotificationDurationSec = sec
        }
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        SocialManager.markUserActivity()
        val s = currentUiScale().toDouble()
        val mx = event.x() / s
        val my = event.y() / s

        // Floating right-click Steam context menu intercepts clicks first!
        if (contextMenuTarget != null) {
            // Floating Emoji Picker / Autocomplete popup intercepts clicks!
        val eb = emojiPopupBounds
        if (eb[2] > 0 && eb[3] > 0) {
            if (event.button() == 0) {
                for (region in emojiPopupRegions) {
                    val action = region.onClick ?: continue
                    if (mx >= region.x && mx < region.x + region.w && my >= region.y && my < region.y + region.h) {
                        action()
                        return true
                    }
                }
            }
            val insideEmoji = mx >= eb[0] && mx < eb[0] + eb[2] && my >= eb[1] && my < eb[1] + eb[3]
            if (insideEmoji) return true
            if (emojiPickerOpen) {
                emojiPickerOpen = false
            }
        }

        if (event.button() == 0) {
                for (region in contextMenuRegions) {
                    val action = region.onClick ?: continue
                    if (mx >= region.x && mx < region.x + region.w && my >= region.y && my < region.y + region.h) {
                        action()
                        return true
                    }
                }
            }
            val b = contextMenuBounds
            val insideMenu = mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]
            if (!insideMenu) {
                contextMenuTarget = null
                if (event.button() == 0) return true
            } else {
                return true
            }
        }

        // Floating Emoji Picker / Autocomplete popup intercepts clicks!
        val eb = emojiPopupBounds
        if (eb[2] > 0 && eb[3] > 0) {
            if (event.button() == 0) {
                for (region in emojiPopupRegions) {
                    val action = region.onClick ?: continue
                    if (mx >= region.x && mx < region.x + region.w && my >= region.y && my < region.y + region.h) {
                        action()
                        return true
                    }
                }
            }
            val insideEmoji = mx >= eb[0] && mx < eb[0] + eb[2] && my >= eb[1] && my < eb[1] + eb[3]
            if (insideEmoji) return true
            if (emojiPickerOpen) {
                emojiPickerOpen = false
            }
        }

        if (event.button() == 0) {
            // Check duration slider in Settings -> Social
            if (!showTutorialOverlay && activeTab == MainTab.SETTINGS && settingsSubTab == SettingsSubTab.SOCIAL &&
                durationSliderW > 0 &&
                mx >= durationSliderX - 4 && mx <= durationSliderX + durationSliderW + 4 &&
                my >= durationSliderY - 4 && my <= durationSliderY + durationSliderH + 4
            ) {
                draggingDurationSlider = true
                updateDurationFromMouseX(mx)
                SkydreamsConfig.save()
                return true
            }

            // Check volume slider in Settings -> Social
            if (!showTutorialOverlay && activeTab == MainTab.SETTINGS && settingsSubTab == SettingsSubTab.SOCIAL &&
                volumeSliderW > 0 &&
                mx >= volumeSliderX - 4 && mx <= volumeSliderX + volumeSliderW + 4 &&
                my >= volumeSliderY - 4 && my <= volumeSliderY + volumeSliderH + 4
            ) {
                draggingVolumeSlider = true
                updateVolumeFromMouseX(mx)
                SkydreamsConfig.save()
                return true
            }

            // Check opacity slider in Settings -> GUI
            if (!showTutorialOverlay && activeTab == MainTab.SETTINGS && settingsSubTab == SettingsSubTab.GUI &&
                opacitySliderW > 0 &&
                mx >= opacitySliderX - 4 && mx <= opacitySliderX + opacitySliderW + 4 &&
                my >= opacitySliderY - 4 && my <= opacitySliderY + opacitySliderH + 4
            ) {
                draggingOpacitySlider = true
                updateOpacityFromMouseX(mx)
                SkydreamsConfig.save()
                return true
            }

            // Start dragging scrollbar if clicked on the track
            val scrollableTab = !showTutorialOverlay && (activeTab == MainTab.SOCIAL || activeTab == MainTab.TRACKING || activeTab == MainTab.MAGIC_FIND || activeTab == MainTab.MINING || activeTab == MainTab.SLAYERS || activeTab == MainTab.UPGRADES)
            if (scrollableTab && maxScroll > 0 && scrollTrackHeight > 0 &&
                mx >= scrollTrackX - 3 && mx <= scrollTrackX + 7 &&
                my >= scrollTrackTop && my <= scrollTrackTop + scrollTrackHeight
            ) {
                draggingScrollbar = true
                updateScrollFromMouseY(my)
                return true
            }

            for (region in clickRegions) {
                val action = region.onClick ?: continue
                if (mx >= region.x && mx < region.x + region.w && my >= region.y && my < region.y + region.h) {
                    action()
                    return true
                }
            }
        } else if (event.button() == 1) {
            for (region in clickRegions) {
                val action = region.onRightClick ?: continue
                if (mx >= region.x && mx < region.x + region.w && my >= region.y && my < region.y + region.h) {
                    action()
                    return true
                }
            }
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        val s = currentUiScale().toDouble()
        if (draggingDurationSlider && event.button() == 0) {
            updateDurationFromMouseX(event.x() / s)
            return true
        }
        if (draggingVolumeSlider && event.button() == 0) {
            updateVolumeFromMouseX(event.x() / s)
            return true
        }
        if (draggingOpacitySlider && event.button() == 0) {
            updateOpacityFromMouseX(event.x() / s)
            return true
        }
        if (draggingScrollbar && event.button() == 0) {
            updateScrollFromMouseY(event.y() / s)
            return true
        }
        return super.mouseDragged(event, dragX, dragY)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        if (draggingDurationSlider && event.button() == 0) {
            draggingDurationSlider = false
            SkydreamsConfig.save()
            return true
        }
        if (draggingVolumeSlider && event.button() == 0) {
            draggingVolumeSlider = false
            SkydreamsConfig.save()
            DmToastHud.playConfiguredSound()
            return true
        }
        if (draggingOpacitySlider && event.button() == 0) {
            draggingOpacitySlider = false
            SkydreamsConfig.save()
            return true
        }
        if (draggingScrollbar && event.button() == 0) {
            draggingScrollbar = false
            return true
        }
        return super.mouseReleased(event)
    }

    private fun updateScrollFromMouseY(mouseY: Double) {
        val usable = (scrollTrackHeight - scrollThumbHeight).coerceAtLeast(1)
        val fraction = ((mouseY - scrollTrackTop - scrollThumbHeight / 2.0) / usable).coerceIn(0.0, 1.0)
        targetScroll = fraction * maxScroll
        visualScroll = targetScroll
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        SocialManager.markUserActivity()
        val nBox = noteEditBox
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && editingNoteTarget != null && nBox != null && nBox.isFocused) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                commitNoteEdit()
                return true
            }
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                editingNoteTarget = null
                nBox.visible = false
                return true
            }
        }
        val grpBox = newGroupBox
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && activeSocialTab == SocialSubTab.GROUPS && grpBox != null && grpBox.isFocused) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                createGroupFromInput()
                return true
            }
        }
        val chatBox = socialChatBox
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && chatBox != null && chatBox.isFocused) {
            val token = SocialEmojis.extractTrailingShortcode(chatBox.value)
            val matches = if (token != null && !emojiPickerOpen) SocialEmojis.suggest(token, limit = 6) else emptyList()
            if (matches.isNotEmpty()) {
                if (event.key() == GLFW.GLFW_KEY_TAB) {
                    val chosen = matches[emojiSuggestIndex.coerceIn(0, matches.lastIndex)]
                    insertEmojiIntoChat(chosen, replaceShortcode = true)
                    return true
                }
                if (event.key() == GLFW.GLFW_KEY_UP) {
                    emojiSuggestIndex = (emojiSuggestIndex - 1 + matches.size) % matches.size
                    return true
                }
                if (event.key() == GLFW.GLFW_KEY_DOWN) {
                    emojiSuggestIndex = (emojiSuggestIndex + 1) % matches.size
                    return true
                }
            }
            if (event.key() == GLFW.GLFW_KEY_ESCAPE && emojiPickerOpen) {
                emojiPickerOpen = false
                return true
            }
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                emojiPickerOpen = false
                sendActiveSocialMessage()
                return true
            }
        }
        return super.keyPressed(event)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val s = currentUiScale().toDouble()
        val vmx = mouseX / s
        val vmy = mouseY / s
        // Scroll inside the floating Emoji Picker if open & hovered
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && emojiPickerOpen && emojiPickerMaxScrollRow > 0) {
            val eb = emojiPopupBounds
            if (vmx >= eb[0] && vmx <= eb[0] + eb[2] && vmy >= eb[1] && vmy <= eb[1] + eb[3]) {
                val step = if (scrollY > 0) -1 else 1
                emojiPickerScrollRow = (emojiPickerScrollRow + step).coerceIn(0, emojiPickerMaxScrollRow)
                return true
            }
        }
        // Independent chat feed scroll when hovering the right-hand Social chat pane
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && socialChatMaxScroll > 0 &&
            vmx >= socialChatPaneLeft && vmx <= socialChatPaneRight &&
            vmy >= socialChatPaneTop && vmy <= socialChatPaneBottom
        ) {
            socialChatScrollOffset = (socialChatScrollOffset + (scrollY * 18.0).roundToInt()).coerceIn(0, socialChatMaxScroll)
            return true
        }
        // Scroll Classic full sidebar when expanded and hovered!
        if (!showTutorialOverlay && !isBentoUi && sidebarMaxScroll > 0 &&
            vmx >= panelX && vmx <= panelX + sidebarWidth &&
            vmy >= panelY + headerHeight && vmy <= panelY + panelHeight
        ) {
            sidebarScroll = (sidebarScroll - scrollY * 22.0).coerceIn(0.0, sidebarMaxScroll.toDouble())
            return true
        }
        val scrollableTab = !showTutorialOverlay && (activeTab == MainTab.SOCIAL || activeTab == MainTab.TRACKING || activeTab == MainTab.MAGIC_FIND || activeTab == MainTab.MINING || activeTab == MainTab.SLAYERS || activeTab == MainTab.UPGRADES)
        if (scrollableTab && maxScroll > 0) {
            val contentLeft = panelX + sidebarWidth
            if (vmx >= contentLeft && vmx <= panelX + panelWidth &&
                vmy >= panelY + headerHeight && vmy <= panelY + panelHeight
            ) {
                targetScroll = (targetScroll - scrollY * 26.0).coerceIn(0.0, maxScroll.toDouble())
                return true
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    private fun trimToWidth(text: String, maxWidth: Int): String {
        if (textW(text) <= maxWidth) return text
        val ellipsis = "..."
        val target = (maxWidth - textW(ellipsis)).coerceAtLeast(10)
        return if (useSmoothFont()) {
            font.substrByWidth(styledText(text), target).string + ellipsis
        } else {
            font.plainSubstrByWidth(text, target) + ellipsis
        }
    }

    private fun isInside(mx: Int, my: Int, x: Int, y: Int, w: Int, h: Int): Boolean =
        mx >= x && mx < x + w && my >= y && my < y + h

    override fun isPauseScreen(): Boolean = false
}
