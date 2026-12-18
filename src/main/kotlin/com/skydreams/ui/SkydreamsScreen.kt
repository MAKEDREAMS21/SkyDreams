package com.skydreams.ui

import com.skydreams.config.SkydreamsConfig
import com.skydreams.config.UiStyle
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
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

class SkydreamsScreen : Screen(Component.literal("SkyDreams")) {
    private enum class MainTab {
        TRACKING,
        MAGIC_FIND,
        UPGRADES,
        SETTINGS,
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

    private data class SidebarItem(
        val id: String,
        val label: String,
        val indentLevel: Int,
        val themeColor: Int,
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

    private var activeTab: MainTab = MainTab.MAGIC_FIND
    private var activeMfSection: MagicFindSection = MagicFindSection.ALL
    private var magicFindExpanded: Boolean = true
    private var fishingExpanded: Boolean = false
    private var statusFilter: StatusFilter = StatusFilter.ALL
    private var upgradeSortMode: UpgradeSortMode = UpgradeSortMode.COINS_PER_MF
    private var showTutorialOverlay: Boolean = !SkydreamsConfig.data.completedSetupTutorial

    private var searchQuery: String = ""
    private var searchBox: EditBox? = null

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

    private var panelX = 0
    private var panelY = 0
    private var panelWidth = 540
    private var panelHeight = 320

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
            MagicFindIcons.clearFallbacks()
            MagicFindScanner.scanLiveState()
        }

        panelWidth = minOf(560, width - 20).coerceAtLeast(340)
        panelHeight = minOf(330, height - 20).coerceAtLeast(220)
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
    }

    private fun resetScroll() {
        targetScroll = 0.0
        visualScroll = 0.0
        draggingScrollbar = false
    }

    private fun buildSidebarItems(): List<SidebarItem> {
        val items = mutableListOf<SidebarItem>()

        items += SidebarItem(
            id = "tracking",
            label = "Tracking",
            indentLevel = 0,
            themeColor = 0xFFB87BFF.toInt(),
            active = activeTab == MainTab.TRACKING,
            onClick = {
                activeTab = MainTab.TRACKING
                resetScroll()
            },
        )

        items += SidebarItem(
            id = "magic_find",
            label = "Magic Find",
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
            label = "Upgrades",
            indentLevel = 0,
            themeColor = 0xFFFFD155.toInt(),
            active = activeTab == MainTab.UPGRADES,
            onClick = {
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
        clickRegions.clear()
        pendingTooltip = null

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

        // Dim behind window
        graphics.fill(0, 0, width, height, 0x88000000.toInt())

        // Main panel + border
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xF410131C.toInt())
        graphics.outline(panelX, panelY, panelWidth, panelHeight, 0xFF2B3447.toInt())

        // Top header bar
        graphics.fill(panelX + 1, panelY + 1, panelX + panelWidth - 1, panelY + headerHeight, 0xFF171C29.toInt())
        graphics.fill(panelX + 1, panelY + headerHeight, panelX + panelWidth - 1, panelY + headerHeight + 1, 0xFF2B3447.toInt())

        // Styled gradient "✦ SkyDreams" title matching SkyDreams_Logo.png palette (sky-cyan -> pastel cherry-lavender)
        val titleY = panelY + (headerHeight - font.lineHeight) / 2
        val titleEndX = drawGradientTitle(graphics, "✦ SkyDreams", panelX + 12, titleY)

        // Optional live Magic Find badge next to title
        val liveMf = MagicFindProfile.live.liveMagicFind
        if (liveMf != null) {
            val mfText = "✯ ${MagicFindCatalog.formatMf(liveMf)}"
            val badgeX = titleEndX + 8
            val badgeW = font.width(mfText) + 8
            graphics.fill(badgeX, titleY - 2, badgeX + badgeW, titleY + font.lineHeight + 2, 0xFF1D2C3A.toInt())
            graphics.outline(badgeX, titleY - 2, badgeW, font.lineHeight + 4, 0xFF2E4E68.toInt())
            graphics.text(font, mfText, badgeX + 4, titleY, 0xFF5CE1FF.toInt(), false)
        }

        val bodyTop = panelY + headerHeight + 1
        val bodyBottom = panelY + panelHeight - 1

        // Keep searchBox visibility synced with tutorial overlay
        searchBox?.visible = !showTutorialOverlay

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
        graphics.fill(refreshX, refreshY, refreshX + refreshW, refreshY + refreshH, if (refreshHover) 0xFF2A3A54.toInt() else 0xFF1E2738.toInt())
        graphics.outline(refreshX, refreshY, refreshW, refreshH, 0xFF394763.toInt())
        graphics.text(font, refreshLabel, refreshX + 6, refreshY + (refreshH - font.lineHeight) / 2, 0xFFD9E2F2.toInt(), false)
        clickRegions += ClickRegion(refreshX, refreshY, refreshW, refreshH, onClick = {
            MagicFindScanner.scanLiveState()
            if (activeTab == MainTab.UPGRADES && !SkydreamsConfig.data.ironmanMode) {
                MagicFindPriceService.ensureLoadedAsync(force = true)
            }
        })

        // Sidebar panel + divider
        graphics.fill(panelX + 1, bodyTop, panelX + sidebarWidth, bodyBottom, 0xFF141923.toInt())
        graphics.fill(panelX + sidebarWidth, bodyTop, panelX + sidebarWidth + 1, bodyBottom, 0xFF2B3447.toInt())

        // Left sidebar tree with themed colors & crisp chevrons
        var itemY = bodyTop + 8
        for (item in buildSidebarItems()) {
            val indentPx = item.indentLevel * 10
            val itemX = panelX + 7 + indentPx
            val itemW = sidebarWidth - 14 - indentPx
            val itemH = if (item.indentLevel == 0) 24 else 20

            if (itemY + itemH > bodyBottom - 4) break

            val hovered = isInside(mouseX, mouseY, itemX, itemY, itemW, itemH)
            val bgColor = when {
                item.active -> 0xFF212D44.toInt()
                hovered -> 0xFF1B2334.toInt()
                item.indentLevel == 0 -> 0xFF171D2A.toInt()
                else -> 0x00000000
            }
            if (bgColor != 0) {
                graphics.fill(itemX, itemY, itemX + itemW, itemY + itemH, bgColor)
            }

            if (item.active) {
                graphics.fill(itemX, itemY, itemX + 2, itemY + itemH, item.themeColor)
            }

            val textY = itemY + (itemH - font.lineHeight) / 2
            val textX = itemX + 7

            if (item.expandable) {
                val arrow = if (item.expanded) "v" else ">"
                graphics.text(font, arrow, textX, textY, 0xFF7B879E.toInt(), false)
                val labelColor = if (item.active) brighten(item.themeColor) else item.themeColor
                graphics.text(font, item.label, textX + 9, textY, labelColor, item.active)
            } else if (item.indentLevel > 0) {
                // Crisp colored square dot instead of tiny font bullet
                graphics.fill(textX + 1, itemY + itemH / 2 - 1, textX + 4, itemY + itemH / 2 + 2, item.themeColor)
                val labelColor = if (item.active) brighten(item.themeColor) else item.themeColor
                graphics.text(font, item.label, textX + 8, textY, labelColor, item.active)
            } else {
                val labelColor = if (item.active) 0xFFFFFFFF.toInt() else item.themeColor
                graphics.text(font, item.label, textX, textY, labelColor, item.active)
            }

            clickRegions += ClickRegion(itemX, itemY, itemW, itemH, onClick = item.onClick)
            itemY += itemH + 3
        }

        // Right content area
        val contentLeft = panelX + sidebarWidth + 10
        val contentRight = panelX + panelWidth - 10
        val contentTop = bodyTop + 8
        val contentBottom = bodyBottom - 8

        when (activeTab) {
            MainTab.TRACKING -> renderTrackingTab(graphics, contentLeft, contentTop, contentRight, contentBottom)
            MainTab.MAGIC_FIND -> renderMagicFindTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
            MainTab.UPGRADES -> renderUpgradesTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
            MainTab.SETTINGS -> renderSettingsTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
        }

        // Render child widgets (search EditBox)
        super.extractRenderState(graphics, mouseX, mouseY, delta)

        // Render hover tooltip cleanly on top of everything
        pendingTooltip?.let { lines ->
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY)
        }
    }

    private fun drawGradientTitle(graphics: GuiGraphicsExtractor, text: String, startX: Int, y: Int): Int {
        // Palette sampled from SkyDreams_Logo.png: bright cyan -> sky blue -> pastel lavender -> cherry pink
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

    private fun brighten(argb: Int): Int {
        val r = minOf(255, ((argb shr 16) and 0xFF) + 35)
        val g = minOf(255, ((argb shr 8) and 0xFF) + 35)
        val b = minOf(255, (argb and 0xFF) + 35)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun renderTrackingTab(
        graphics: GuiGraphicsExtractor,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        graphics.text(font, "Tracking", left, top, 0xFFFFFFFF.toInt(), true)
        graphics.text(font, "Drop, session, and timer trackers will live here.", left, top + 16, 0xFF98A2B8.toInt(), false)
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

        val obtainedCount = allEntries.count { it.status == CheckStatus.OBTAINED }
        val upgradeCount = allEntries.count { it.status == CheckStatus.UPGRADEABLE }
        val missingCount = allEntries.count { it.status == CheckStatus.MISSING || it.status == CheckStatus.UNSCANNED }

        // Row 1: Colored Breadcrumb + Colored Summary Counters (✓ green, ▲ yellow, ✕ red)
        graphics.text(font, activeMfSection.breadcrumb, left, top, activeMfSection.accentColor, true)
        drawColoredSummaryCounters(graphics, right, top, obtainedCount, upgradeCount, missingCount)

        // Row 2: Total Section Magic Find Progress Bar (like EliteBot)
        val totalBarY = top + 13
        val totalBarH = 12
        val totalCurrentMf = allEntries.sumOf { it.currentMf }
        val totalMaxMf = allEntries.sumOf { it.maxMf }.coerceAtLeast(1.0)
        val totalRatio = (totalCurrentMf / totalMaxMf).coerceIn(0.0, 1.0)
        drawProgressBar(
            graphics = graphics,
            x = left,
            y = totalBarY,
            w = right - left,
            h = totalBarH,
            ratio = totalRatio,
            fillColor = if (totalRatio >= 0.999) 0xFF288248.toInt() else blendWithDark(activeMfSection.accentColor),
            text = "${MagicFindCatalog.formatMf(totalCurrentMf)} / ${MagicFindCatalog.formatMf(totalMaxMf)} ✯",
        )

        // Row 3: Color-coded Filter Pills + optional Show/Hide Global toggle on sub-tabs
        val filterY = totalBarY + totalBarH + 5
        var chipX = left

        // Pill 1: All (Grey)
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

        // Pill 2: Missing (Red) / (Grey) Upgrade (Orange)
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

        // Pill 3: Obtained (Green)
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

        // Bonus toggle chip on sub-tabs: show/hide Global MF
        if (activeMfSection != MagicFindSection.ALL) {
            val globalOn = SkydreamsConfig.data.showGlobalInSubTabs
            val label = if (globalOn) "+ Global: ON" else "Only ${activeMfSection.label}"
            val chipW = font.width(label) + 10
            val chipH = 15
            val gx = (right - chipW).coerceAtLeast(chipX)
            if (gx + chipW <= right + 2) {
                val hovered = isInside(mouseX, mouseY, gx, filterY, chipW, chipH)
                graphics.fill(gx, filterY, gx + chipW, filterY + chipH, if (hovered) 0xFF253249.toInt() else 0xFF1A202E.toInt())
                graphics.outline(gx, filterY, chipW, chipH, if (globalOn) 0xFF495A7A.toInt() else activeMfSection.accentColor)
                graphics.text(
                    font,
                    label,
                    gx + 5,
                    filterY + (chipH - font.lineHeight) / 2,
                    if (globalOn) 0xFFAAB4C8.toInt() else activeMfSection.accentColor,
                    false,
                )
                clickRegions += ClickRegion(gx, filterY, chipW, chipH) {
                    SkydreamsConfig.data.showGlobalInSubTabs = !SkydreamsConfig.data.showGlobalInSubTabs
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

        val listTop = filterY + 20
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(24)
        val scrollbarReserve = 9
        val contentAreaRight = right - scrollbarReserve
        val contentAreaWidth = (contentAreaRight - left).coerceAtLeast(100)

        if (filtered.isEmpty()) {
            maxScroll = 0
            targetScroll = 0.0
            visualScroll = 0.0
            graphics.text(font, "No matching Magic Find entries.", left, listTop + 8, 0xFF8C96AA.toInt(), false)
            return
        }

        // Build clean sections: on sub-tabs put Activity-Specific FIRST and General Magic Find BELOW (like EliteBot!)
        val sections: List<Pair<String, List<MagicFindEntry>>> = if (activeMfSection == MagicFindSection.ALL) {
            MagicFindCategory.entries.mapNotNull { cat ->
                val list = filtered.filter { it.category == cat }
                if (list.isEmpty()) null else cat.label.uppercase() to list
            }
        } else {
            val specific = filtered.filter { !it.isGlobal }
            val general = filtered.filter { it.isGlobal }
            buildList {
                if (specific.isNotEmpty()) {
                    add("${activeMfSection.label.uppercase()} MAGIC FIND" to specific)
                }
                if (general.isNotEmpty()) {
                    add("GENERAL MAGIC FIND" to general)
                }
            }
        }

        val isModern = SkydreamsConfig.data.uiStyle == UiStyle.MODERN
        val sectionHeaderH = 14
        val cols = 2
        val totalHeight = if (isModern) {
            val cardH = 38
            val gapY = 5
            sections.sumOf { (_, list) ->
                val rows = (list.size + cols - 1) / cols
                sectionHeaderH + rows * (cardH + gapY) + 5
            }
        } else {
            val cardH = 32
            val gapY = 4
            sections.sumOf { (_, list) ->
                sectionHeaderH + list.size * (cardH + gapY) + 5
            }
        }

        maxScroll = max(0, totalHeight - listHeight)
        targetScroll = targetScroll.coerceIn(0.0, maxScroll.toDouble())
        visualScroll = visualScroll.coerceIn(0.0, maxScroll.toDouble())

        val scrollPx = visualScroll.roundToInt()

        // Render clipped scrollable content
        graphics.enableScissor(left, listTop, contentAreaRight + 1, listBottom)
        var cursorY = listTop - scrollPx

        if (isModern) {
            val gapX = 6
            val gapY = 5
            val cardW = (contentAreaWidth - gapX * (cols - 1)) / cols
            val cardH = 38

            for ((heading, list) in sections) {
                if (cursorY + sectionHeaderH >= listTop && cursorY <= listBottom) {
                    val headingColor = if (heading.startsWith("GENERAL")) 0xFFAAB4C8.toInt() else activeMfSection.accentColor
                    graphics.text(font, heading, left, cursorY + 2, headingColor, false)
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
                            renderModernCard(graphics, list[idx], cardX, rowY, cardW, cardH, listTop, listBottom, mouseX, mouseY)
                        }
                    }
                    cursorY += cardH + gapY
                    rowIndex += cols
                }
                cursorY += 5
            }
        } else {
            val cardH = 32
            val gapY = 4
            for ((heading, list) in sections) {
                if (cursorY + sectionHeaderH >= listTop && cursorY <= listBottom) {
                    val headingColor = if (heading.startsWith("GENERAL")) 0xFFAAB4C8.toInt() else activeMfSection.accentColor
                    graphics.text(font, heading, left, cursorY + 2, headingColor, false)
                }
                cursorY += sectionHeaderH

                for (entry in list) {
                    val cardY = cursorY
                    if (cardY + cardH >= listTop && cardY <= listBottom) {
                        renderClassicCard(graphics, entry, left, cardY, contentAreaWidth, cardH, listTop, listBottom, mouseX, mouseY)
                    }
                    cursorY += cardH + gapY
                }
                cursorY += 5
            }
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

            graphics.fill(scrollTrackX, listTop, scrollTrackX + 4, listBottom, 0xFF1A202E.toInt())
            val thumbColor = when {
                draggingScrollbar -> 0xFF5CE1FF.toInt()
                trackHover -> 0xFF5D7298.toInt()
                else -> 0xFF3E4E6E.toInt()
            }
            graphics.fill(scrollTrackX, thumbY, scrollTrackX + 4, thumbY + scrollThumbHeight, thumbColor)
        } else {
            scrollTrackHeight = 0
        }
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
                graphics.text(font, text, x, y, color, false)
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
        val textW = segments.sumOf { font.width(it.first) }
        val chipW = textW + 10
        val chipH = 15
        val hovered = isInside(mouseX, mouseY, x, y, chipW, chipH)
        val bg = when {
            selected -> 0xFF23304A.toInt()
            hovered -> 0xFF1E273A.toInt()
            else -> 0xFF161B27.toInt()
        }
        graphics.fill(x, y, x + chipW, y + chipH, bg)
        graphics.outline(x, y, chipW, chipH, if (selected) borderColor else 0xFF2B3447.toInt())

        var tx = x + 5
        val ty = y + (chipH - font.lineHeight) / 2
        for ((segText, segColor) in segments) {
            graphics.text(font, segText, tx, ty, segColor, false)
            tx += font.width(segText)
        }

        clickRegions += ClickRegion(x, y, chipW, chipH, onClick = onClick)
        return x + chipW
    }

    private fun renderModernCard(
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

        // Item icon on top left (16x16 Minecraft item)
        graphics.fakeItem(entry.icon, x + 4, y + 3)

        // Title + info indicator on top row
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

        // Sleek horizontal progress bar below title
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

        // Hover tooltip with full details + click hint
        if (hovered && visibleBottom > visibleTop) {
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

        if ((entry.onClick != null || entry.onRightClick != null) && visibleBottom > visibleTop) {
            clickRegions += ClickRegion(x, visibleTop, w, visibleBottom - visibleTop, onRightClick = entry.onRightClick, onClick = entry.onClick)
        }
    }

    private fun renderClassicCard(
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
        val clickable = entry.onClick != null

        val bg = when {
            hovered && clickable -> 0xFF222C40.toInt()
            hovered -> 0xFF1D2536.toInt()
            else -> 0xFF171C28.toInt()
        }
        graphics.fill(x, y, x + w, y + h, bg)
        graphics.fill(x, y, x + 3, y + h, entry.status.color)

        graphics.text(font, entry.status.symbol, x + 8, y + 5, entry.status.color, true)
        graphics.text(font, entry.name, x + 20, y + 5, 0xFFFFFFFF.toInt(), false)

        val bonusW = font.width(entry.bonusText)
        graphics.text(font, entry.bonusText, x + w - bonusW - 6, y + 5, entry.status.color, false)

        val detailText = trimToWidth(entry.detail, w - 26)
        graphics.text(font, detailText, x + 20, y + 18, 0xFF98A2B8.toInt(), false)

        if ((entry.onClick != null || entry.onRightClick != null) && visibleBottom > visibleTop) {
            clickRegions += ClickRegion(x, visibleTop, w, visibleBottom - visibleTop, onRightClick = entry.onRightClick, onClick = entry.onClick)
        }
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
        val ironman = SkydreamsConfig.data.ironmanMode
        val allEntries = MagicFindCatalog.entriesFor(MagicFindSection.ALL, includeGlobal = true)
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

        // Row 1: Title + Mode badge
        graphics.text(font, "Magic Find Upgrades", left, top, 0xFFFFD155.toInt(), true)
        val modeLabel = if (ironman) "Ironman Mode" else "Normal (BZ / AH)"
        val modeColor = if (ironman) 0xFF55FF7F.toInt() else 0xFF5CE1FF.toInt()
        val modeW = font.width(modeLabel) + 10
        val modeX = right - modeW
        graphics.fill(modeX, top - 2, right, top + 11, 0xFF1A2233.toInt())
        graphics.outline(modeX, top - 2, modeW, 13, modeColor)
        graphics.text(font, modeLabel, modeX + 5, top, modeColor, false)

        // Row 2: Controls (Normal: Sort toggles + Refresh Prices | Ironman: subtitle)
        val controlsY = top + 15
        if (!ironman) {
            var cx = left
            cx = drawFilterPill(
                graphics = graphics,
                x = cx,
                y = controlsY,
                selected = upgradeSortMode == UpgradeSortMode.COINS_PER_MF,
                borderColor = 0xFFFFD155.toInt(),
                segments = listOf("Best Coins / ✯" to 0xFFFFD155.toInt()),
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
                graphics.fill(priceBtnX, controlsY, priceBtnX + priceBtnW, controlsY + 15, if (hovered) 0xFF283752.toInt() else 0xFF1A2130.toInt())
                graphics.outline(priceBtnX, controlsY, priceBtnW, 15, 0xFF495A7A.toInt())
                graphics.text(font, priceBtnLabel, priceBtnX + 5, controlsY + 3, 0xFFC5CDDC.toInt(), false)
                clickRegions += ClickRegion(priceBtnX, controlsY, priceBtnW, 15, onClick = {
                    MagicFindPriceService.ensureLoadedAsync(force = true)
                })
            }
        } else {
            graphics.text(
                font,
                trimToWidth("Sorted by highest +✯ gain — shows where to grind, craft, or buy from NPCs.", right - left),
                left,
                controlsY + 3,
                0xFF98A2B8.toInt(),
                false,
            )
        }

        var listTop = controlsY + 20

        // Status banner if Normal mode prices are still loading or failed
        if (!ironman && (MagicFindPriceService.isLoading || !MagicFindPriceService.hasPrices)) {
            val bannerH = 16
            graphics.fill(left, listTop, right, listTop + bannerH, 0xFF1D2434.toInt())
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
            val emptyMsg = if (query.isEmpty()) "All Magic Find sources maxed! GG!" else "No matching upgrades."
            graphics.text(font, emptyMsg, left, listTop + 8, 0xFF55FF7F.toInt(), false)
            return
        }

        val sections: List<Pair<String, List<MagicFindUpgrade>>> = if (ironman) {
            val sorted = upgrades.sortedWith(compareByDescending<MagicFindUpgrade> { it.mfGain }.thenBy { it.entry.name })
            listOf("IRONMAN UPGRADE ROADMAP (${sorted.size})" to sorted)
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
                        "BUYABLE UPGRADES — BEST COINS / ✯ (${buyable.size})"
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
                val headingColor = if (heading.startsWith("GRIND")) 0xFFAAB4C8.toInt() else 0xFFFFD155.toInt()
                graphics.text(font, heading, left, cursorY + 2, headingColor, false)
            }
            cursorY += sectionHeaderH

            for (upgrade in list) {
                val cardY = cursorY
                if (cardY + cardH >= listTop && cardY <= listBottom) {
                    renderUpgradeRow(graphics, upgrade, ironman, left, cardY, contentAreaWidth, cardH, listTop, listBottom, mouseX, mouseY)
                }
                cursorY += cardH + gapY
            }
            cursorY += 5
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

            graphics.fill(scrollTrackX, listTop, scrollTrackX + 4, listBottom, 0xFF1A202E.toInt())
            val thumbColor = when {
                draggingScrollbar -> 0xFFFFD155.toInt()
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

        val bg = if (hovered) 0xFF1F2739.toInt() else 0xFF151B27.toInt()
        val border = if (hovered) 0xFF4A5C80.toInt() else 0xFF242E42.toInt()
        graphics.fill(x, y, x + w, y + h, bg)
        graphics.outline(x, y, w, h, border)

        val stripeColor = when {
            ironman -> 0xFF55FF7F.toInt()
            upgrade.priceSource == "Bazaar" -> 0xFFFFD155.toInt()
            upgrade.priceSource == "Auction" -> 0xFF5CE1FF.toInt()
            else -> 0xFF8C96AA.toInt()
        }
        graphics.fill(x, y, x + 2, y + h, stripeColor)

        // Item icon
        graphics.fakeItem(entry.icon, x + 6, y + 9)

        val textLeft = x + 26
        val gainText = "+${MagicFindCatalog.formatMf(upgrade.mfGain)} ✯"
        val gainW = font.width(gainText)

        // Right-hand price / efficiency info
        val rightTopText = if (!ironman && upgrade.coinsPerMf != null) {
            "${MagicFindPriceService.formatCoins(upgrade.coinsPerMf)} / ✯"
        } else {
            gainText
        }
        val rightTopColor = if (!ironman && upgrade.coinsPerMf != null) 0xFFFFD155.toInt() else 0xFF55FF7F.toInt()
        val rightTopW = font.width(rightTopText)

        // Title on top row
        val maxNameW = (w - 26 - rightTopW - (if (!ironman && upgrade.coinsPerMf != null) gainW + 18 else 14)).coerceAtLeast(40)
        val nameText = trimToWidth(entry.name, maxNameW)
        graphics.text(font, nameText, textLeft, y + 5, 0xFFFFFFFF.toInt(), false)

        if (!ironman && upgrade.coinsPerMf != null) {
            val gainX = textLeft + font.width(nameText) + 6
            graphics.text(font, gainText, gainX, y + 5, 0xFF55FF7F.toInt(), false)
        }
        graphics.text(font, rightTopText, x + w - rightTopW - 6, y + 5, rightTopColor, false)

        // Second row: cost summary (Normal) or Ironman obtainment guide (Ironman / Grind)
        val subText = if (ironman || upgrade.totalCostCoins == null) {
            upgrade.ironmanGuide.ifBlank { entry.detail }
        } else {
            upgrade.costSummary
        }
        val subColor = if (!ironman && upgrade.totalCostCoins != null) 0xFFB8C4DC.toInt() else 0xFF98A2B8.toInt()
        graphics.text(font, trimToWidth(subText, w - 34), textLeft, y + 19, subColor, false)

        // Hover tooltip
        if (hovered && visibleBottom > visibleTop) {
            val lines = mutableListOf<Component>(
                Component.literal(entry.name).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                Component.literal("Potential Gain: +${MagicFindCatalog.formatMf(upgrade.mfGain)} ✯ (${entry.bonusText})")
                    .withStyle(ChatFormatting.GREEN),
            )
            if (!ironman && upgrade.totalCostCoins != null && upgrade.coinsPerMf != null) {
                lines += Component.literal("Est. Cost: ${upgrade.costSummary}  (${MagicFindPriceService.formatCoins(upgrade.coinsPerMf)} / ✯)")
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

        graphics.fill(left, top, right, bottom, 0xFF131824.toInt())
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
            Triple(profile.flatBonusesScanned, "1. Open /stats ➜ Magic Find ➜ Flat Bonuses", "Scans Beacon, Cookie, God Pot, Combat, Pet Score"),
            Triple(profile.shardsScanned, "2. Open /am (flip through Attribute pages)", "Scans all 18 Fortune Attribute Shards"),
            Triple(profile.accessoriesScanned, "3. Open /ab (flip through Accessory Bag)", "Scans all Magic Find accessory tiers"),
            Triple(profile.petsScanned, "4. Open /pets (flip through Pet pages)", "Scans Pet Score & Fishing / Diana / Combat pets"),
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

        // Bottom info + Continue button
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
        val profile = MagicFindProfile.data
        val config = SkydreamsConfig.data
        val maxW = right - left

        graphics.text(font, "Settings & Scan Cache", left, top, 0xFFFFFFFF.toInt(), true)
        graphics.text(
            font,
            trimToWidth("Zero background polling — scans only on /sd open or menu view.", maxW),
            left,
            top + 12,
            0xFF98A2B8.toInt(),
            false,
        )

        // Row 1: UI Style selector (Modern vs Classic)
        var y = top + 25
        graphics.fill(left, y, right, y + 22, 0xFF171C28.toInt())
        graphics.outline(left, y, maxW, 22, 0xFF242D3F.toInt())
        graphics.text(font, "UI Style", left + 8, y + 7, 0xFFFFFFFF.toInt(), false)

        val classicW = font.width("Classic") + 14
        val modernW = font.width("Modern") + 14
        val classicX = right - classicW - 6
        val modernX = classicX - modernW - 4
        val toggleY = y + 3

        drawStyleToggle(graphics, modernX, toggleY, modernW, 16, "Modern", config.uiStyle == UiStyle.MODERN, mouseX, mouseY) {
            config.uiStyle = UiStyle.MODERN
            SkydreamsConfig.save()
        }
        drawStyleToggle(graphics, classicX, toggleY, classicW, 16, "Classic", config.uiStyle == UiStyle.CLASSIC, mouseX, mouseY) {
            config.uiStyle = UiStyle.CLASSIC
            SkydreamsConfig.save()
        }

        // Row 2: Profile Mode selector (Normal BZ/AH vs Ironman)
        y += 25
        graphics.fill(left, y, right, y + 22, 0xFF171C28.toInt())
        graphics.outline(left, y, maxW, 22, 0xFF242D3F.toInt())
        graphics.text(font, "Upgrades Mode", left + 8, y + 7, 0xFFFFFFFF.toInt(), false)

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

        // Scan cache rows
        y += 26
        val now = System.currentTimeMillis()
        val beaconRem = profile.beaconPowerExpiresAtMs - now
        val beaconState = when {
            beaconRem > 0L -> "Active (${MagicFindCatalog.formatDurationShort(beaconRem)} left)"
            profile.beaconMfFromStats > 0.0 -> "Scanned (+${MagicFindCatalog.formatMf(profile.beaconMfFromStats)} ✯)"
            profile.beaconScanned -> "Scanned (Off / Expired)"
            else -> "Open /stats Flat Bonuses or Beacon"
        }

        val rows = listOf(
            "Magic Find Data" to MagicFindRepository.sourceLabel,
            "/stats Flat Bonuses" to if (profile.flatBonusesScanned) "Scanned" else "Open /stats ➜ Magic Find",
            "Attribute Shards (/am)" to if (profile.shardsScanned) "Scanned (${profile.shardLevels.size}/${MagicFindRepository.current.shards.size})" else "Flip through /am",
            "Island Beacon" to beaconState,
            "Accessory Bag (/ab)" to if (profile.accessoriesScanned) "Scanned (${profile.obtainedAccessoryIds.size} IDs)" else "Flip through /ab",
            "Pets / Pet Score" to if (profile.petsScanned) {
                if (profile.petScore >= 0) "Scanned (Score: ${profile.petScore})" else "Scanned (${profile.ownedPets.size} pets)"
            } else {
                "Open /pets"
            },
        )

        for ((label, state) in rows) {
            graphics.fill(left, y, right, y + 19, 0xFF171C28.toInt())
            graphics.text(font, label, left + 8, y + 5, 0xFFFFFFFF.toInt(), false)
            val good = state.startsWith("Scanned") || state.startsWith("Active") || state.startsWith("GitHub") || state.startsWith("Bundled")
            val stateColor = if (good) 0xFF55FF7F.toInt() else 0xFF8C96AA.toInt()
            val trimmedState = trimToWidth(state, maxW - font.width(label) - 24)
            graphics.text(font, trimmedState, right - font.width(trimmedState) - 8, y + 5, stateColor, false)
            y += 21
        }

        // Action buttons
        val btnY = y + 5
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
        graphics.outline(x, y, w, h, if (active) 0xFF5CE1FF.toInt() else 0xFF2E384E.toInt())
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

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val mx = event.x()
        val my = event.y()
        if (event.button() == 0) {
            // Start dragging scrollbar if clicked on the track
            val scrollableTab = !showTutorialOverlay && (activeTab == MainTab.MAGIC_FIND || activeTab == MainTab.UPGRADES)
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
        if (draggingScrollbar && event.button() == 0) {
            updateScrollFromMouseY(event.y())
            return true
        }
        return super.mouseDragged(event, dragX, dragY)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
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

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val scrollableTab = !showTutorialOverlay && (activeTab == MainTab.MAGIC_FIND || activeTab == MainTab.UPGRADES)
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
