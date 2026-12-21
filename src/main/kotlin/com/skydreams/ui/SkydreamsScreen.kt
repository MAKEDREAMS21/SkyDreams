package com.skydreams.ui

import com.skydreams.config.SkydreamsConfig
import com.skydreams.config.UiStyle
import com.skydreams.config.UpdateStream
import com.skydreams.magicfind.CheckStatus
import com.skydreams.magicfind.MagicFindCatalog
import com.skydreams.magicfind.MagicFindCategory
import com.skydreams.magicfind.MagicFindEntry
import com.skydreams.magicfind.MagicFindIcons
import com.skydreams.magicfind.MagicFindPriceService
import com.skydreams.magicfind.MagicFindProfile
import com.skydreams.magicfind.MagicFindRepository
import com.skydreams.magicfind.MagicFindScanner
import com.skydreams.magicfind.MagicFindSection
import com.skydreams.magicfind.MagicFindUpgrade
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
import org.lwjgl.glfw.GLFW
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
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
        UPGRADES,
        SETTINGS,
    }

    private enum class SidebarIcon {
        NONE,
        SOCIAL,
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
        GUI,
    }

    private enum class SocialEditMode {
        NICKNAME,
        NOTE,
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
        ColorPreset("Midnight", 0x0E1118),
        ColorPreset("Obsidian", 0x070709),
        ColorPreset("Slate", 0x171E2B),
        ColorPreset("Abyss", 0x0A1626),
        ColorPreset("Amethyst", 0x170E24),
        ColorPreset("Forest", 0x0C1B15),
    )

    private val accentColorPresets = listOf(
        ColorPreset("Auto", 0x000000),
        ColorPreset("Cyan", 0x5CE1FF),
        ColorPreset("Purple", 0xB87BFF),
        ColorPreset("Green", 0x55FF7F),
        ColorPreset("Gold", 0xFFD155),
        ColorPreset("Pink", 0xFF85C8),
        ColorPreset("Red", 0xFF5555),
    )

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
    private var activeTrackingSection: TrackingSection = TrackingSection.ALL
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
    private var panelWidth = 560
    private var panelHeight = 330

    private val headerHeight = 36
    private val sidebarWidth = 124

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
        }

        val isModern = SkydreamsConfig.data.uiStyle == UiStyle.MODERN
        panelWidth = minOf(if (isModern) 620 else 560, width - 16).coerceAtLeast(340)
        panelHeight = minOf(if (isModern) 344 else 330, height - 16).coerceAtLeast(220)
        panelX = (width - panelWidth) / 2
        panelY = (height - panelHeight) / 2

        val searchWidth = minOf(145, panelWidth - sidebarWidth - 110).coerceAtLeast(80)
        val searchHeight = 18
        val searchX = panelX + panelWidth - searchWidth - 10
        val searchY = panelY + (headerHeight - searchHeight) / 2

        val editBox = EditBox(
            font,
            searchX,
            searchY,
            searchWidth,
            searchHeight,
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
        val isModern = SkydreamsConfig.data.uiStyle == UiStyle.MODERN
        val targetW = minOf(if (isModern) 620 else 560, width - 16).coerceAtLeast(340)
        val targetH = minOf(if (isModern) 344 else 330, height - 16).coerceAtLeast(220)
        if (targetW != panelWidth || targetH != panelHeight) {
            panelWidth = targetW
            panelHeight = targetH
            panelX = (width - panelWidth) / 2
            panelY = (height - panelHeight) / 2
            searchBox?.let { box ->
                val searchW = minOf(145, panelWidth - sidebarWidth - 110).coerceAtLeast(80)
                box.x = panelX + panelWidth - searchW - 10
                box.y = panelY + (headerHeight - 18) / 2
                box.width = searchW
            }
        }
    }

    private fun resetScroll() {
        targetScroll = 0.0
        visualScroll = 0.0
        draggingScrollbar = false
    }

    private fun resolveAccent(defaultAccent: Int): Int {
        val cfg = SkydreamsConfig.data
        return if (cfg.uiStyle == UiStyle.MODERN && cfg.accentColorRgb != 0) {
            (0xFF shl 24) or (cfg.accentColorRgb and 0xFFFFFF)
        } else {
            defaultAccent
        }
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
                    magicFindExpanded = true
                    trackingExpanded = false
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
                    resetScroll()
                },
            )
        }

        items += SidebarItem(
            id = "upgrades",
            label = "▲ Upgrades",
            indentLevel = 0,
            themeColor = 0xFFFFD155.toInt(),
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
        // Custom background is drawn in extractRenderState so vanilla blur/dim doesn't obscure the UI.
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
        val isModern = cfg.uiStyle == UiStyle.MODERN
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

        // Optional world dim behind window (Classic always dims; Modern respects user toggle!)
        if (!isModern || cfg.dimBehindWindow) {
            graphics.fill(0, 0, width, height, if (isModern) 0x55000000 else 0x88000000.toInt())
        }

        // Main panel + border (Classic = solid dark, Modern = custom translucent smoked glass!)
        val panelBg = if (isModern) argb(baseRgb, opacity) else 0xF410131C.toInt()
        val borderColor = if (isModern) {
            val borderRgb = if (cfg.accentColorRgb != 0) cfg.accentColorRgb else shiftBrightness(baseRgb, 48)
            argb(borderRgb, (opacity * 0.72).coerceIn(0.28, 0.75))
        } else {
            0xFF2B3447.toInt()
        }
        val headerBg = if (isModern) argb(shiftBrightness(baseRgb, 8), (opacity + 0.08).coerceAtMost(0.95)) else 0xFF171C29.toInt()
        val dividerColor = if (isModern) argb(shiftBrightness(baseRgb, 44), (opacity * 0.60).coerceIn(0.22, 0.65)) else 0xFF2B3447.toInt()
        val sidebarBg = if (isModern) argb(shiftBrightness(baseRgb, 4), (opacity * 0.85).coerceAtMost(0.90)) else 0xFF141923.toInt()

        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, panelBg)
        graphics.outline(panelX, panelY, panelWidth, panelHeight, borderColor)

        // Top header bar
        graphics.fill(panelX + 1, panelY + 1, panelX + panelWidth - 1, panelY + headerHeight, headerBg)
        graphics.fill(panelX + 1, panelY + headerHeight, panelX + panelWidth - 1, panelY + headerHeight + 1, dividerColor)

        // Styled gradient "✦ SkyDreams" title
        val titleY = panelY + (headerHeight - font.lineHeight) / 2
        val titleEndX = drawGradientTitle(graphics, "✦ SkyDreams", panelX + 12, titleY)

        // Live stat badge next to title
        val showingTracking = activeTab == MainTab.TRACKING ||
            (activeTab == MainTab.UPGRADES && upgradeStatMode == UpgradeStatMode.TRACKING)
        val liveTr = MagicFindProfile.live.liveTracking
        val liveMf = MagicFindProfile.live.liveMagicFind
        if (showingTracking && liveTr != null) {
            val trText = "${TrackingCatalog.SYMBOL} ${MagicFindCatalog.formatMf(liveTr)}"
            val badgeX = titleEndX + 8
            val badgeW = font.width(trText) + 8
            graphics.fill(badgeX, titleY - 2, badgeX + badgeW, titleY + font.lineHeight + 2, if (isModern) 0x88281D3A.toInt() else 0xFF281D3A.toInt())
            graphics.outline(badgeX, titleY - 2, badgeW, font.lineHeight + 4, 0xFF7B50B5.toInt())
            graphics.text(font, trText, badgeX + 4, titleY, 0xFFD49BFF.toInt(), false)
        } else if (liveMf != null) {
            val mfText = "✯ ${MagicFindCatalog.formatMf(liveMf)}"
            val badgeX = titleEndX + 8
            val badgeW = font.width(mfText) + 8
            graphics.fill(badgeX, titleY - 2, badgeX + badgeW, titleY + font.lineHeight + 2, if (isModern) 0x881D2C3A.toInt() else 0xFF1D2C3A.toInt())
            graphics.outline(badgeX, titleY - 2, badgeW, font.lineHeight + 4, 0xFF2E4E68.toInt())
            graphics.text(font, mfText, badgeX + 4, titleY, 0xFF5CE1FF.toInt(), false)
        }

        val bodyTop = panelY + headerHeight + 1
        val bodyBottom = panelY + panelHeight - 1

        searchBox?.visible = !showTutorialOverlay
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

        if (showTutorialOverlay) {
            renderTutorialOverlay(graphics, panelX + 14, bodyTop + 10, panelX + panelWidth - 14, bodyBottom - 10, mouseX, mouseY)
            return
        }

        // Refresh button right before search box
        val searchX = searchBox?.x ?: (panelX + panelWidth - 150)
        val refreshLabel = "Refresh"
        val refreshW = font.width(refreshLabel) + 12
        val refreshH = 18
        val refreshX = searchX - refreshW - 6
        val refreshY = panelY + (headerHeight - refreshH) / 2
        val refreshHover = isInside(mouseX, mouseY, refreshX, refreshY, refreshW, refreshH)
        val refreshBg = when {
            isModern && refreshHover -> argb(shiftBrightness(baseRgb, 38), 0.85)
            isModern -> argb(shiftBrightness(baseRgb, 18), 0.65)
            refreshHover -> 0xFF2A3A54.toInt()
            else -> 0xFF1E2738.toInt()
        }
        graphics.fill(refreshX, refreshY, refreshX + refreshW, refreshY + refreshH, refreshBg)
        graphics.outline(refreshX, refreshY, refreshW, refreshH, if (isModern) dividerColor else 0xFF394763.toInt())
        graphics.text(font, refreshLabel, refreshX + 6, refreshY + (refreshH - font.lineHeight) / 2, 0xFFD9E2F2.toInt(), false)
        clickRegions += ClickRegion(refreshX, refreshY, refreshW, refreshH, onClick = {
            if (activeTab == MainTab.SOCIAL) {
                if (activeSocialTab == SocialSubTab.GUILD) {
                    SocialManager.requestGuildList(socialOnlineOnly)
                } else {
                    SocialManager.requestFriendsPage(1, force = true)
                }
            } else {
                MagicFindScanner.scanLiveState()
                if (activeTab == MainTab.UPGRADES && !SkydreamsConfig.data.ironmanMode) {
                    MagicFindPriceService.ensureLoadedAsync(force = true)
                }
            }
        })

        // Sidebar panel + divider
        graphics.fill(panelX + 1, bodyTop, panelX + sidebarWidth, bodyBottom, sidebarBg)
        graphics.fill(panelX + sidebarWidth, bodyTop, panelX + sidebarWidth + 1, bodyBottom, dividerColor)

        // Left sidebar tree with themed colors & crisp pixel icons
        var itemY = bodyTop + 6
        for (item in buildSidebarItems()) {
            val indentPx = item.indentLevel * 10
            val itemX = panelX + 7 + indentPx
            val itemW = sidebarWidth - 14 - indentPx
            val itemH = if (item.indentLevel == 0) 21 else 18

            if (itemY + itemH > bodyBottom - 4) break

            val hovered = isInside(mouseX, mouseY, itemX, itemY, itemW, itemH)
            val bgColor = if (isModern) {
                when {
                    item.active -> argb(shiftBrightness(baseRgb, 34), 0.72)
                    hovered -> argb(shiftBrightness(baseRgb, 22), 0.50)
                    item.indentLevel == 0 -> argb(shiftBrightness(baseRgb, 10), 0.30)
                    else -> 0x00000000
                }
            } else {
                when {
                    item.active -> 0xFF212D44.toInt()
                    hovered -> 0xFF1B2334.toInt()
                    item.indentLevel == 0 -> 0xFF171D2A.toInt()
                    else -> 0x00000000
                }
            }
            if (bgColor != 0) {
                graphics.fill(itemX, itemY, itemX + itemW, itemY + itemH, bgColor)
            }

            if (item.active) {
                graphics.fill(itemX, itemY, itemX + 2, itemY + itemH, resolveAccent(item.themeColor))
            }

            val textY = itemY + (itemH - font.lineHeight) / 2
            val textX = itemX + 7

            if (item.expandable) {
                val arrow = if (item.expanded) "v" else ">"
                graphics.text(font, arrow, textX, textY, 0xFF8C98B0.toInt(), false)
                val labelColor = if (item.active) brighten(item.themeColor) else item.themeColor
                graphics.text(font, item.label, textX + 9, textY, labelColor, item.active || isModern)
            } else if (item.indentLevel > 0) {
                graphics.fill(textX + 1, itemY + itemH / 2 - 1, textX + 4, itemY + itemH / 2 + 2, item.themeColor)
                val labelColor = if (item.active) brighten(item.themeColor) else item.themeColor
                graphics.text(font, item.label, textX + 8, textY, labelColor, item.active || isModern)
            } else {
                val labelColor = if (item.active) 0xFFFFFFFF.toInt() else item.themeColor
                when (item.icon) {
                    SidebarIcon.GEAR -> {
                        drawPixelGear(graphics, textX, itemY + (itemH - 7) / 2, labelColor)
                        graphics.text(font, item.label, textX + 11, textY, labelColor, item.active || isModern)
                    }
                    SidebarIcon.SOCIAL -> {
                        drawPixelSocial(graphics, textX, itemY + (itemH - 7) / 2, labelColor)
                        graphics.text(font, item.label, textX + 12, textY, labelColor, item.active || isModern)
                    }
                    SidebarIcon.NONE -> {
                        graphics.text(font, item.label, textX, textY, labelColor, item.active || isModern)
                    }
                }
            }

            clickRegions += ClickRegion(itemX, itemY, itemW, itemH, onClick = item.onClick)
            itemY += itemH + 2
        }

        // Right content area
        val contentLeft = panelX + sidebarWidth + 10
        val contentRight = panelX + panelWidth - 10
        val contentTop = bodyTop + 8
        val contentBottom = bodyBottom - 8

        when (activeTab) {
            MainTab.ABOUT -> renderAboutTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
            MainTab.SOCIAL -> renderSocialTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
            MainTab.TRACKING -> renderTrackingTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
            MainTab.MAGIC_FIND -> renderMagicFindTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
            MainTab.UPGRADES -> renderUpgradesTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
            MainTab.SETTINGS -> renderSettingsTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
        }

        // Render child widgets (search EditBox, Social chat box, New group box)
        super.extractRenderState(graphics, mouseX, mouseY, delta)

        // Render Emoji Picker OR live :shortcode Autocomplete popup ON TOP of chat feed!
        emojiPopupRegions.clear()
        emojiPopupBounds = intArrayOf(0, 0, 0, 0)
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && socialChatBox?.visible == true) {
            renderEmojiOverlay(graphics, mouseX, mouseY)
        }

        // Render floating Steam-style right-click context menu ON TOP of everything!
        contextMenuRegions.clear()
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && contextMenuTarget != null) {
            renderSocialContextMenu(graphics, mouseX, mouseY)
        }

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
            graphics.text(font, ch, x, y, color, true)
            x += font.width(ch)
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

    private fun renderAboutTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cfg = SkydreamsConfig.data
        val isModern = cfg.uiStyle == UiStyle.MODERN
        val maxW = right - left
        val cardBg = if (isModern) 0x55141A26 else 0xFF171C28.toInt()
        val cardBorder = if (isModern) 0x663A4864 else 0xFF242D3F.toInt()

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

    /**
     * Crisp 7x7 pixel-art gear icon for Settings (replaces clunky Unifont ⚙).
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
        val isModern = cfg.uiStyle == UiStyle.MODERN
        val paneBg = if (isModern) 0x4810141F else 0xFF141924.toInt()
        val paneBorder = if (isModern) 0x663A4864 else 0xFF242D3F.toInt()
        val rowHoverBg = if (isModern) 0x6628354D else 0xFF1F283B.toInt()
        val rowActiveBg = if (isModern) 0x88243854.toInt() else 0xFF24344E.toInt()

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
            box.x = left
            box.y = top
            box.width = inputW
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
            box.x = left
            box.y = y
            box.width = boxW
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
            top = top,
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
        val showGlobal = activeMfSection == MagicFindSection.ALL || SkydreamsConfig.data.showGlobalInSubTabs
        val allEntries = MagicFindCatalog.entriesFor(activeMfSection, includeGlobal = showGlobal)
        renderChecklistTab(
            graphics = graphics,
            allEntries = allEntries,
            breadcrumb = activeMfSection.breadcrumb,
            accentColor = resolveAccent(activeMfSection.accentColor),
            sectionLabel = activeMfSection.label,
            isAllSection = activeMfSection == MagicFindSection.ALL,
            statName = "Magic Find",
            statSymbol = "✯",
            left = left,
            top = top,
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
        val isModern = cfg.uiStyle == UiStyle.MODERN
        val obtainedCount = allEntries.count { it.status == CheckStatus.OBTAINED }
        val upgradeCount = allEntries.count { it.status == CheckStatus.UPGRADEABLE }
        val missingCount = allEntries.count { it.status == CheckStatus.MISSING || it.status == CheckStatus.UNSCANNED }

        // Row 1: Colored Breadcrumb + Colored Summary Counters
        graphics.text(font, breadcrumb, left, top, accentColor, true)
        drawColoredSummaryCounters(graphics, right, top, obtainedCount, upgradeCount, missingCount)

        // Row 2: Total Section Stat Progress Bar
        val totalCurrent = allEntries.sumOf { it.currentMf }
        val totalMax = allEntries.sumOf { it.maxMf }.coerceAtLeast(1.0)
        val totalRatio = (totalCurrent / totalMax).coerceIn(0.0, 1.0)

        val filterY: Int
        if (isModern) {
            // Sleek SkyHanni-style top summary header + thin gradient bar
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

        // Row 3: Color-coded Filter Pills + optional Show/Hide Global toggle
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
        } + 5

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
        } + 5

        chipX = drawFilterPill(
            graphics = graphics,
            x = chipX,
            y = filterY,
            selected = statusFilter == StatusFilter.OBTAINED,
            borderColor = 0xFF55FF7F.toInt(),
            segments = listOf("Obtained ($obtainedCount)" to 0xFF55FF7F.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            statusFilter = StatusFilter.OBTAINED
            resetScroll()
        } + 5

        if (!isAllSection) {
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
                graphics.fill(gx, filterY, gx + chipW, filterY + chipH, bg)
                graphics.outline(gx, filterY, chipW, chipH, if (globalOn) 0xFF495A7A.toInt() else accentColor)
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

        // Apply status + search filter
        val query = searchQuery.trim()
        val filtered = allEntries.filter { entry ->
            val matchesStatus = when (statusFilter) {
                StatusFilter.ALL -> true
                StatusFilter.OBTAINED -> entry.status == CheckStatus.OBTAINED
                StatusFilter.MISSING_UPGRADE -> entry.status != CheckStatus.OBTAINED
            }
            val matchesSearch = query.isEmpty() ||
                entry.name.contains(query, ignoreCase = true) ||
                entry.detail.contains(query, ignoreCase = true) ||
                entry.category.label.contains(query, ignoreCase = true)
            matchesStatus && matchesSearch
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

        // Build clean sections
        val sections: List<Pair<String, List<MagicFindEntry>>> = if (isAllSection) {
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
        val cardH = if (isModern) 32 else 38
        val gapY = if (isModern) 6 else 5
        val gapX = if (isModern) 8 else 6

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
                val headingColor = if (heading.startsWith("GENERAL")) 0xFFB8C4DC.toInt() else accentColor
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
     * New Modern Style — SkyHanni `/ff`-inspired borderless translucent HUD cell:
     * Optional SkyBlock item icon + shadowed title on row 1,
     * `current / max <sym>` on left + `XX.X%` on right on row 2,
     * sleek 5px color-graded progress bar on row 3 (crimson -> amber -> neon green).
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

        if (hovered) {
            graphics.fill(x - 2, y - 1, x + w + 2, y + h + 1, 0x44FFFFFF)
        }

        val ratio = if (entry.maxMf > 0.0) (entry.currentMf / entry.maxMf).coerceIn(0.0, 1.0) else 0.0
        val showIcon = cfg.showCardIcons

        // Row 1: Optional crisp item icon + title
        val titleX = if (showIcon) x + 18 else x
        if (showIcon) {
            graphics.fakeItem(entry.icon, x, y + 1)
        }
        val titleColor = when (entry.status) {
            CheckStatus.OBTAINED -> 0xFF5BFF6E.toInt()
            CheckStatus.UPGRADEABLE -> 0xFFFFD866.toInt()
            CheckStatus.MISSING -> 0xFF55DD66.toInt()
            CheckStatus.UNSCANNED -> 0xFFAAB4C8.toInt()
        }
        val maxTitleW = (w - (titleX - x)).coerceAtLeast(24)
        graphics.text(font, trimToWidth(entry.name, maxTitleW), titleX, y + 1, titleColor, true)

        // Row 2: Value text left + Percentage right
        val valueY = y + 12
        val pctText = if (cfg.showPercentages) String.format(Locale.US, "%.1f%%", ratio * 100.0) else ""
        val pctW = if (pctText.isNotEmpty()) font.width(pctText) + 4 else 0
        val valColor = when (entry.status) {
            CheckStatus.OBTAINED -> 0xFF66FF7A.toInt()
            CheckStatus.UPGRADEABLE -> 0xFFE8E28A.toInt()
            else -> 0xFF66D877.toInt()
        }
        val valueStr = trimToWidth(entry.bonusText, (w - (titleX - x) - pctW).coerceAtLeast(20))
        graphics.text(font, valueStr, titleX, valueY, valColor, true)

        if (pctText.isNotEmpty()) {
            val pctColor = when {
                ratio >= 0.999 -> 0xFF5BFF6E.toInt()
                ratio > 0.0 -> 0xFF8CFF78.toInt()
                else -> 0xFF82B888.toInt()
            }
            graphics.text(font, pctText, x + w - font.width(pctText), valueY, pctColor, true)
        }

        // Row 3: Sleek 5px SkyHanni-style color-gradient progress bar
        drawSleekProgressBar(graphics, x, y + 24, w, 5, ratio)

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
        // Dark translucent track with subtle crimson empty tint (matches SkyHanni /ff 0.0% bars!)
        val trackBg = if (clamped <= 0.001) 0x99421316.toInt() else 0x88141820.toInt()
        graphics.fill(x, y, x + w, y + h, trackBg)
        val fillW = (w * clamped).roundToInt()
        if (fillW > 0) {
            graphics.fill(x, y, x + fillW, y + h, skyHanniBarColor(clamped))
        }
        graphics.outline(x, y, w, h, 0xAA0A0D12.toInt())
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
    ) {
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
        val isModern = SkydreamsConfig.data.uiStyle == UiStyle.MODERN
        val textW = segments.sumOf { font.width(it.first) }
        val chipW = textW + 10
        val chipH = 15
        val hovered = isInside(mouseX, mouseY, x, y, chipW, chipH)
        val bg = if (isModern) {
            when {
                selected -> 0x9923324E.toInt()
                hovered -> 0x771E273A.toInt()
                else -> 0x44121622.toInt()
            }
        } else {
            when {
                selected -> 0xFF23304A.toInt()
                hovered -> 0xFF1E273A.toInt()
                else -> 0xFF161B27.toInt()
            }
        }
        graphics.fill(x, y, x + chipW, y + chipH, bg)
        graphics.outline(x, y, chipW, chipH, if (selected) borderColor else if (isModern) 0x66405070 else 0xFF2B3447.toInt())

        var tx = x + 5
        val ty = y + (chipH - font.lineHeight) / 2
        for ((segText, segColor) in segments) {
            graphics.text(font, segText, tx, ty, segColor, isModern)
            tx += font.width(segText)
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
        val isModern = cfg.uiStyle == UiStyle.MODERN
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
        graphics.fill(x, y, x + w, y + h, bg)
        graphics.outline(x, y, w, h, border)

        val stripeColor = when {
            ironman -> 0xFF55FF7F.toInt()
            upgrade.priceSource == "Bazaar" -> 0xFFFFD155.toInt()
            upgrade.priceSource == "Auction" -> 0xFF5CE1FF.toInt()
            else -> 0xFF8C96AA.toInt()
        }
        graphics.fill(x, y, x + 2, y + h, stripeColor)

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
        // Sub-tab bar: Data & Scans | Social | GUI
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
        } + 6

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
        } + 6

        tx = drawFilterPill(
            graphics = graphics,
            x = tx,
            y = top - 2,
            selected = settingsSubTab == SettingsSubTab.CHAT,
            borderColor = 0xFFFFD155.toInt(),
            segments = listOf("In-Game Chat" to 0xFFFFE79A.toInt()),
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            settingsSubTab = SettingsSubTab.CHAT
        } + 6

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
            SettingsSubTab.GUI -> renderGuiSettingsSubTab(graphics, left, bodyStartY, right, bottom, mouseX, mouseY)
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
        val isModern = config.uiStyle == UiStyle.MODERN
        val maxW = right - left
        val rowBg = if (isModern) 0x55141A26 else 0xFF171C28.toInt()
        val rowBorder = if (isModern) 0x663A4864 else 0xFF242D3F.toInt()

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
        val isModern = config.uiStyle == UiStyle.MODERN
        val maxW = right - left
        val rowBg = if (isModern) 0x55141A26 else 0xFF171C28.toInt()
        val rowBorder = if (isModern) 0x663A4864 else 0xFF242D3F.toInt()

        var y = top

        // Row 1: GUI Style (Modern Glass HUD vs Classic)
        graphics.fill(left, y, right, y + 24, rowBg)
        graphics.outline(left, y, maxW, 24, rowBorder)
        graphics.text(font, "GUI Style", left + 8, y + 8, 0xFFFFFFFF.toInt(), isModern)

        val classicW = font.width("Classic") + 14
        val modernW = font.width("Modern (Glass)") + 14
        val classicX = right - classicW - 6
        val modernX = classicX - modernW - 4
        drawStyleToggle(graphics, modernX, y + 4, modernW, 16, "Modern (Glass)", config.uiStyle == UiStyle.MODERN, mouseX, mouseY) {
            config.uiStyle = UiStyle.MODERN
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, classicX, y + 4, classicW, 16, "Classic", config.uiStyle == UiStyle.CLASSIC, mouseX, mouseY) {
            config.uiStyle = UiStyle.CLASSIC
            SkydreamsConfig.save()
        }

        // Row 2: Background Opacity (draggable slider 20%..100%)
        y += 28
        graphics.fill(left, y, right, y + 26, rowBg)
        graphics.outline(left, y, maxW, 26, rowBorder)
        graphics.text(font, "Background Opacity", left + 8, y + 9, 0xFFFFFFFF.toInt(), isModern)

        val pctLabel = "${config.backgroundOpacity}%"
        val pctW = font.width("100%") + 4
        val sliderW = minOf(160, (maxW - 150).coerceAtLeast(80))
        val sliderH = 12
        val sliderX = right - pctW - sliderW - 10
        val sliderY = y + 7

        opacitySliderX = sliderX
        opacitySliderY = sliderY
        opacitySliderW = sliderW
        opacitySliderH = sliderH

        val sliderRatio = ((config.backgroundOpacity - 20) / 80.0).coerceIn(0.0, 1.0)
        graphics.fill(sliderX, sliderY + 3, sliderX + sliderW, sliderY + sliderH - 3, 0xFF0E121A.toInt())
        val fillW = (sliderW * sliderRatio).roundToInt()
        val accent = resolveAccent(0xFF5CE1FF.toInt())
        if (fillW > 0) {
            graphics.fill(sliderX, sliderY + 3, sliderX + fillW, sliderY + sliderH - 3, accent)
        }
        graphics.outline(sliderX, sliderY + 3, sliderW, sliderH - 6, 0xFF3E4E6E.toInt())
        val knobX = (sliderX + fillW - 3).coerceIn(sliderX, sliderX + sliderW - 6)
        graphics.fill(knobX, sliderY, knobX + 6, sliderY + sliderH, 0xFFFFFFFF.toInt())
        graphics.outline(knobX, sliderY, 6, sliderH, accent)

        graphics.text(font, pctLabel, right - pctW - 4, y + 9, 0xFFE2ECFF.toInt(), isModern)

        // Row 3: Background Tint Color Swatches
        y += 30
        graphics.fill(left, y, right, y + 26, rowBg)
        graphics.outline(left, y, maxW, 26, rowBorder)
        val activeBgName = bgColorPresets.firstOrNull { it.rgb == config.backgroundColorRgb }?.name ?: "Custom"
        graphics.text(font, "Background Color ($activeBgName)", left + 8, y + 9, 0xFFFFFFFF.toInt(), isModern)

        val swatchSize = 16
        val swatchGap = 5
        var swX = right - (bgColorPresets.size * (swatchSize + swatchGap)) - 2
        val swY = y + 5
        for (preset in bgColorPresets) {
            val selected = config.backgroundColorRgb == preset.rgb
            val hovered = isInside(mouseX, mouseY, swX, swY, swatchSize, swatchSize)
            graphics.fill(swX, swY, swX + swatchSize, swY + swatchSize, (0xFF shl 24) or shiftBrightness(preset.rgb, 26))
            val outlineColor = when {
                selected -> 0xFFFFFFFF.toInt()
                hovered -> 0xFF98B4E0.toInt()
                else -> 0xFF3A465C.toInt()
            }
            graphics.outline(swX, swY, swatchSize, swatchSize, outlineColor)
            if (selected) {
                graphics.text(font, "✓", swX + 4, swY + 4, 0xFFFFFFFF.toInt(), true)
            }
            if (hovered) {
                pendingTooltip = listOf(Component.literal("Background: ${preset.name}").withStyle(ChatFormatting.AQUA))
            }
            clickRegions += ClickRegion(swX, swY, swatchSize, swatchSize) {
                config.backgroundColorRgb = preset.rgb
                SkydreamsConfig.save()
            }
            swX += swatchSize + swatchGap
        }

        // Row 4: Accent Color Swatches
        y += 30
        graphics.fill(left, y, right, y + 26, rowBg)
        graphics.outline(left, y, maxW, 26, rowBorder)
        val activeAccName = accentColorPresets.firstOrNull { it.rgb == config.accentColorRgb }?.name ?: "Custom"
        graphics.text(font, "Accent Color ($activeAccName)", left + 8, y + 9, 0xFFFFFFFF.toInt(), isModern)

        var acX = right - (accentColorPresets.size * (swatchSize + swatchGap)) - 2
        val acY = y + 5
        for (preset in accentColorPresets) {
            val selected = config.accentColorRgb == preset.rgb
            val hovered = isInside(mouseX, mouseY, acX, acY, swatchSize, swatchSize)
            if (preset.rgb == 0) {
                // Split Cyan / Purple icon for "Auto"
                graphics.fill(acX, acY, acX + swatchSize / 2, acY + swatchSize, 0xFF5CE1FF.toInt())
                graphics.fill(acX + swatchSize / 2, acY, acX + swatchSize, acY + swatchSize, 0xFFB87BFF.toInt())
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

        // Row 5 & 6: 2x2 Tweaks Grid
        y += 32
        val halfGap = 6
        val halfW = (maxW - halfGap) / 2

        drawTweakRow(
            graphics, left, y, halfW, 22, rowBg, rowBorder, isModern,
            label = "Modern Columns",
            valueLabel = "${config.modernColumns} Cols",
            active = true,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.modernColumns = if (config.modernColumns == 3) 2 else 3
            SkydreamsConfig.save()
        }

        drawTweakRow(
            graphics, left + halfW + halfGap, y, halfW, 22, rowBg, rowBorder, isModern,
            label = "Percentages",
            valueLabel = if (config.showPercentages) "ON" else "OFF",
            active = config.showPercentages,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.showPercentages = !config.showPercentages
            SkydreamsConfig.save()
        }

        y += 26
        drawTweakRow(
            graphics, left, y, halfW, 22, rowBg, rowBorder, isModern,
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
            graphics, left + halfW + halfGap, y, halfW, 22, rowBg, rowBorder, isModern,
            label = "Dim World",
            valueLabel = if (config.dimBehindWindow) "ON" else "OFF",
            active = config.dimBehindWindow,
            mouseX = mouseX,
            mouseY = mouseY,
        ) {
            config.dimBehindWindow = !config.dimBehindWindow
            SkydreamsConfig.save()
        }

        // Bottom Reset GUI button
        y += 30
        val resetLabel = "Reset GUI Defaults"
        val resetW = font.width(resetLabel) + 16
        val resetHover = isInside(mouseX, mouseY, left, y, resetW, 20)
        graphics.fill(left, y, left + resetW, y + 20, if (resetHover) 0xFF3E3524.toInt() else 0xFF28231A.toInt())
        graphics.outline(left, y, resetW, 20, 0xFFFFD155.toInt())
        graphics.text(font, resetLabel, left + 8, y + 6, 0xFFFFE7A0.toInt(), false)
        clickRegions += ClickRegion(left, y, resetW, 20) {
            SkydreamsConfig.resetGuiDefaults()
            settingsFeedback = "✓ GUI defaults restored!"
            settingsFeedbackUntilMs = System.currentTimeMillis() + 3_000L
        }

        if (settingsFeedback.isNotEmpty() && System.currentTimeMillis() < settingsFeedbackUntilMs && y + 25 <= bottom) {
            graphics.text(font, settingsFeedback, left + resetW + 10, y + 6, 0xFF55FF7F.toInt(), false)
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
        graphics.fill(x, y, x + w, y + h, if (hovered) 0x77253249 else rowBg)
        graphics.outline(x, y, w, h, if (hovered) resolveAccent(0xFF5CE1FF.toInt()) else rowBorder)
        graphics.text(font, label, x + 7, y + 7, 0xFFFFFFFF.toInt(), isModern)

        val pillW = font.width(valueLabel) + 10
        val px = x + w - pillW - 4
        val py = y + 3
        graphics.fill(px, py, px + pillW, py + h - 6, if (active) 0xFF204832.toInt() else 0xFF2B2228.toInt())
        graphics.outline(px, py, pillW, h - 6, if (active) 0xFF55FF7F.toInt() else 0xFF6B4850.toInt())
        graphics.text(
            font,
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
        val isModern = config.uiStyle == UiStyle.MODERN
        val maxW = right - left
        val rowBg = if (isModern) 0x55141A26 else 0xFF171C28.toInt()
        val rowBorder = if (isModern) 0x663A4864 else 0xFF242D3F.toInt()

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

        // Row 3: Per-Channel Chat @Mention Alerts (Guild @ | Party @ | All @)
        y += 23
        graphics.fill(left, y, right, y + 20, rowBg)
        graphics.outline(left, y, maxW, 20, rowBorder)
        graphics.text(font, "Chat @ Mention Pings", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)

        val allW = font.width("All @") + 10
        val partyW = font.width("Party @") + 10
        val guildW = font.width("Guild @") + 10
        val allX = right - allW - 5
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

        // Row 4: Extra Trigger Words (comma-separated nicknames alongside automatic IGN!)
        y += 23
        graphics.fill(left, y, right, y + 20, rowBg)
        graphics.outline(left, y, maxW, 20, rowBorder)
        graphics.text(font, "Trigger Words (IGN auto)", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)
        val triggerBoxW = (maxW - font.width("Trigger Words (IGN auto)") - 22).coerceIn(110, 220)
        customMentionBox?.let { box ->
            box.visible = true
            box.x = right - triggerBoxW - 5
            box.y = y + 2
            box.width = triggerBoxW
        }

        // Row 5: DM Badge Overlay (Always | Unread | OFF) + Move button
        y += 23
        graphics.fill(left, y, right, y + 20, rowBg)
        graphics.outline(left, y, maxW, 20, rowBorder)
        graphics.text(font, "DM Badge Overlay", left + 7, y + 6, 0xFFFFFFFF.toInt(), isModern)

        val moveW = font.width("Move") + 10
        val bOffW = font.width("OFF") + 10
        val bUnreadW = font.width("Unread") + 10
        val bAlwaysW = font.width("Always") + 10
        val moveX = right - moveW - 5
        val bOffX = moveX - bOffW - 4
        val bUnreadX = bOffX - bUnreadW - 4
        val bAlwaysX = bUnreadX - bAlwaysW - 4

        drawStyleToggle(graphics, bAlwaysX, y + 2, bAlwaysW, 16, "Always", config.dmBadgeEnabled && !config.dmBadgeOnlyWhenUnread, mouseX, mouseY) {
            config.dmBadgeEnabled = true
            config.dmBadgeOnlyWhenUnread = false
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, bUnreadX, y + 2, bUnreadW, 16, "Unread", config.dmBadgeEnabled && config.dmBadgeOnlyWhenUnread, mouseX, mouseY) {
            config.dmBadgeEnabled = true
            config.dmBadgeOnlyWhenUnread = true
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, bOffX, y + 2, bOffW, 16, "OFF", !config.dmBadgeEnabled, mouseX, mouseY) {
            config.dmBadgeEnabled = false
            SkydreamsConfig.save()
        }
        val moveHover = isInside(mouseX, mouseY, moveX, y + 2, moveW, 16)
        graphics.fill(moveX, y + 2, moveX + moveW, y + 18, if (moveHover) 0xFF3E3524.toInt() else 0xFF28231A.toInt())
        graphics.outline(moveX, y + 2, moveW, 16, 0xFFFFD155.toInt())
        graphics.text(font, "Move", moveX + 5, y + 6, 0xFFFFE7A0.toInt(), false)
        clickRegions += ClickRegion(moveX, y + 2, moveW, 16) {
            minecraft.gui.setScreen(OverlayPositionScreen(this))
        }

        // Row 6: Alert Sound Selector (Built-in + Custom .wav files!)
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
                "Tip: Separate extra trigger words with commas; /sd gui moves & resizes HUD icon."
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
        val isModern = config.uiStyle == UiStyle.MODERN
        val maxW = right - left
        val rowBg = if (isModern) 0x55141A26 else 0xFF171C28.toInt()
        val rowBorder = if (isModern) 0x663A4864 else 0xFF242D3F.toInt()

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
        val bg = when {
            active -> 0xFF284366.toInt()
            hovered -> 0xFF212B3E.toInt()
            else -> 0xFF131822.toInt()
        }
        graphics.fill(x, y, x + w, y + h, bg)
        graphics.outline(x, y, w, h, if (active) resolveAccent(0xFF5CE1FF.toInt()) else 0xFF2E384E.toInt())
        graphics.text(
            font,
            label,
            x + (w - font.width(label)) / 2,
            y + (h - font.lineHeight) / 2,
            if (active) 0xFFFFFFFF.toInt() else 0xFF8C96AA.toInt(),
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
        val mx = event.x()
        val my = event.y()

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
            val scrollableTab = !showTutorialOverlay && (activeTab == MainTab.SOCIAL || activeTab == MainTab.TRACKING || activeTab == MainTab.MAGIC_FIND || activeTab == MainTab.UPGRADES)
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
        if (draggingDurationSlider && event.button() == 0) {
            updateDurationFromMouseX(event.x())
            return true
        }
        if (draggingVolumeSlider && event.button() == 0) {
            updateVolumeFromMouseX(event.x())
            return true
        }
        if (draggingOpacitySlider && event.button() == 0) {
            updateOpacityFromMouseX(event.x())
            return true
        }
        if (draggingScrollbar && event.button() == 0) {
            updateScrollFromMouseY(event.y())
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
        // Scroll inside the floating Emoji Picker if open & hovered
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && emojiPickerOpen && emojiPickerMaxScrollRow > 0) {
            val eb = emojiPopupBounds
            if (mouseX >= eb[0] && mouseX <= eb[0] + eb[2] && mouseY >= eb[1] && mouseY <= eb[1] + eb[3]) {
                val step = if (scrollY > 0) -1 else 1
                emojiPickerScrollRow = (emojiPickerScrollRow + step).coerceIn(0, emojiPickerMaxScrollRow)
                return true
            }
        }
        // Independent chat feed scroll when hovering the right-hand Social chat pane
        if (!showTutorialOverlay && activeTab == MainTab.SOCIAL && socialChatMaxScroll > 0 &&
            mouseX >= socialChatPaneLeft && mouseX <= socialChatPaneRight &&
            mouseY >= socialChatPaneTop && mouseY <= socialChatPaneBottom
        ) {
            socialChatScrollOffset = (socialChatScrollOffset + (scrollY * 18.0).roundToInt()).coerceIn(0, socialChatMaxScroll)
            return true
        }
        val scrollableTab = !showTutorialOverlay && (activeTab == MainTab.SOCIAL || activeTab == MainTab.TRACKING || activeTab == MainTab.MAGIC_FIND || activeTab == MainTab.UPGRADES)
        if (scrollableTab && maxScroll > 0) {
            val contentLeft = panelX + sidebarWidth
            if (mouseX >= contentLeft && mouseX <= panelX + panelWidth &&
                mouseY >= panelY + headerHeight && mouseY <= panelY + panelHeight
            ) {
                targetScroll = (targetScroll - scrollY * 26.0).coerceIn(0.0, maxScroll.toDouble())
                return true
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    private fun trimToWidth(text: String, maxWidth: Int): String {
        if (font.width(text) <= maxWidth) return text
        val ellipsis = "..."
        val target = (maxWidth - font.width(ellipsis)).coerceAtLeast(10)
        return font.plainSubstrByWidth(text, target) + ellipsis
    }

    private fun isInside(mx: Int, my: Int, x: Int, y: Int, w: Int, h: Int): Boolean =
        mx >= x && mx < x + w && my >= y && my < y + h

    override fun isPauseScreen(): Boolean = false
}
