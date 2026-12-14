package com.skydreams.ui

import com.skydreams.magicfind.CheckStatus
import com.skydreams.magicfind.MagicFindCatalog
import com.skydreams.magicfind.MagicFindCategory
import com.skydreams.magicfind.MagicFindEntry
import com.skydreams.magicfind.MagicFindProfile
import com.skydreams.magicfind.MagicFindRepository
import com.skydreams.magicfind.MagicFindScanner
import com.skydreams.magicfind.MagicFindSection
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.max

class SkydreamsScreen : Screen(Component.literal("SkyDreams")) {
    private enum class MainTab {
        TRACKING,
        MAGIC_FIND,
        SETTINGS,
    }

    private enum class StatusFilter(val label: String) {
        ALL("All"),
        MISSING("Missing / Upgrade"),
        OBTAINED("Obtained"),
    }

    private data class SidebarItem(
        val id: String,
        val label: String,
        val indentLevel: Int,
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
        val onClick: () -> Unit,
    )

    private var activeTab: MainTab = MainTab.MAGIC_FIND
    private var activeMfSection: MagicFindSection = MagicFindSection.ALL
    private var magicFindExpanded: Boolean = true
    private var fishingExpanded: Boolean = false
    private var statusFilter: StatusFilter = StatusFilter.ALL

    private var searchQuery: String = ""
    private var searchBox: EditBox? = null
    private var scrollOffset: Int = 0
    private var maxScroll: Int = 0

    private var panelX = 0
    private var panelY = 0
    private var panelWidth = 490
    private var panelHeight = 300

    private val headerHeight = 36
    private val sidebarWidth = 128

    // Populated each frame for crisp hit-testing
    private val clickRegions = mutableListOf<ClickRegion>()
    private var hasScannedOnOpen = false

    override fun init() {
        super.init()

        if (!hasScannedOnOpen) {
            hasScannedOnOpen = true
            MagicFindScanner.scanLiveState()
        }

        panelWidth = minOf(510, width - 24).coerceAtLeast(320)
        panelHeight = minOf(310, height - 24).coerceAtLeast(210)
        panelX = (width - panelWidth) / 2
        panelY = (height - panelHeight) / 2

        val searchWidth = minOf(140, panelWidth - sidebarWidth - 96).coerceAtLeast(80)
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
                scrollOffset = 0
            }
        }

        searchBox = addRenderableWidget(editBox)
    }

    private fun buildSidebarItems(): List<SidebarItem> {
        val items = mutableListOf<SidebarItem>()

        items += SidebarItem(
            id = "tracking",
            label = "Tracking",
            indentLevel = 0,
            active = activeTab == MainTab.TRACKING,
            onClick = {
                activeTab = MainTab.TRACKING
                scrollOffset = 0
            },
        )

        items += SidebarItem(
            id = "magic_find",
            label = "Magic Find",
            indentLevel = 0,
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
                scrollOffset = 0
            },
        )

        if (magicFindExpanded) {
            items += SidebarItem(
                id = "mf_fishing",
                label = "Fishing",
                indentLevel = 1,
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
                    scrollOffset = 0
                },
            )

            if (fishingExpanded) {
                items += SidebarItem(
                    id = "mf_fishing_lava",
                    label = "Lava",
                    indentLevel = 2,
                    active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.FISHING_LAVA,
                    onClick = {
                        activeTab = MainTab.MAGIC_FIND
                        activeMfSection = MagicFindSection.FISHING_LAVA
                        scrollOffset = 0
                    },
                )
                items += SidebarItem(
                    id = "mf_fishing_water",
                    label = "Water",
                    indentLevel = 2,
                    active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.FISHING_WATER,
                    onClick = {
                        activeTab = MainTab.MAGIC_FIND
                        activeMfSection = MagicFindSection.FISHING_WATER
                        scrollOffset = 0
                    },
                )
            }

            items += SidebarItem(
                id = "mf_combat",
                label = "Combat",
                indentLevel = 1,
                active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.COMBAT,
                onClick = {
                    activeTab = MainTab.MAGIC_FIND
                    activeMfSection = MagicFindSection.COMBAT
                    scrollOffset = 0
                },
            )

            items += SidebarItem(
                id = "mf_diana",
                label = "Diana",
                indentLevel = 1,
                active = activeTab == MainTab.MAGIC_FIND && activeMfSection == MagicFindSection.DIANA,
                onClick = {
                    activeTab = MainTab.MAGIC_FIND
                    activeMfSection = MagicFindSection.DIANA
                    scrollOffset = 0
                },
            )
        }

        items += SidebarItem(
            id = "settings",
            label = "Settings",
            indentLevel = 0,
            active = activeTab == MainTab.SETTINGS,
            onClick = {
                activeTab = MainTab.SETTINGS
                scrollOffset = 0
            },
        )

        return items
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        // Custom background is drawn in extractRenderState so vanilla blur/dim doesn't draw over the panel.
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        clickRegions.clear()

        // Dim behind window
        graphics.fill(0, 0, width, height, 0x88000000.toInt())

        // Main panel + border
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xF212161F.toInt())
        graphics.outline(panelX, panelY, panelWidth, panelHeight, 0xFF2D364A.toInt())

        // Header bar
        graphics.fill(panelX + 1, panelY + 1, panelX + panelWidth - 1, panelY + headerHeight, 0xFF1A202E.toInt())
        graphics.fill(panelX + 1, panelY + headerHeight, panelX + panelWidth - 1, panelY + headerHeight + 1, 0xFF2D364A.toInt())

        val titleY = panelY + (headerHeight - font.lineHeight) / 2
        graphics.text(font, "SkyDreams", panelX + 12, titleY, 0xFF55FFFF.toInt(), true)

        // Optional live Magic Find badge next to title
        val liveMf = MagicFindProfile.live.liveMagicFind
        if (liveMf != null) {
            val mfText = "✯ ${if (liveMf == liveMf.toLong().toDouble()) liveMf.toLong() else String.format("%.1f", liveMf)}"
            val badgeX = panelX + 12 + font.width("SkyDreams") + 8
            val badgeW = font.width(mfText) + 8
            graphics.fill(badgeX, titleY - 2, badgeX + badgeW, titleY + font.lineHeight + 2, 0xFF1F2D3A.toInt())
            graphics.text(font, mfText, badgeX + 4, titleY, 0xFF55FFFF.toInt(), false)
        }

        // Refresh button right before search box
        val searchX = searchBox?.x ?: (panelX + panelWidth - 140)
        val refreshLabel = "Refresh"
        val refreshW = font.width(refreshLabel) + 12
        val refreshH = 18
        val refreshX = searchX - refreshW - 6
        val refreshY = panelY + (headerHeight - refreshH) / 2
        val refreshHover = isInside(mouseX, mouseY, refreshX, refreshY, refreshW, refreshH)
        graphics.fill(refreshX, refreshY, refreshX + refreshW, refreshY + refreshH, if (refreshHover) 0xFF2C3B55.toInt() else 0xFF222B3D.toInt())
        graphics.outline(refreshX, refreshY, refreshW, refreshH, 0xFF394763.toInt())
        graphics.text(font, refreshLabel, refreshX + 6, refreshY + (refreshH - font.lineHeight) / 2, 0xFFD9E2F2.toInt(), false)
        clickRegions += ClickRegion(refreshX, refreshY, refreshW, refreshH) {
            MagicFindScanner.scanLiveState()
        }

        // Sidebar panel + divider
        val bodyTop = panelY + headerHeight + 1
        val bodyBottom = panelY + panelHeight - 1
        graphics.fill(panelX + 1, bodyTop, panelX + sidebarWidth, bodyBottom, 0xFF161B26.toInt())
        graphics.fill(panelX + sidebarWidth, bodyTop, panelX + sidebarWidth + 1, bodyBottom, 0xFF2D364A.toInt())

        // Render left sidebar tree
        var itemY = bodyTop + 8
        for (item in buildSidebarItems()) {
            val indentPx = item.indentLevel * 10
            val itemX = panelX + 7 + indentPx
            val itemW = sidebarWidth - 14 - indentPx
            val itemH = if (item.indentLevel == 0) 24 else 20

            if (itemY + itemH > bodyBottom - 4) break

            val hovered = isInside(mouseX, mouseY, itemX, itemY, itemW, itemH)
            val bgColor = when {
                item.active -> 0xFF25344D.toInt()
                hovered -> 0xFF1E2638.toInt()
                item.indentLevel == 0 -> 0xFF1A202E.toInt()
                else -> 0x00000000
            }
            if (bgColor != 0) {
                graphics.fill(itemX, itemY, itemX + itemW, itemY + itemH, bgColor)
            }

            if (item.active) {
                graphics.fill(itemX, itemY, itemX + 2, itemY + itemH, 0xFF55FFFF.toInt())
            }

            val prefix = when {
                item.expandable && item.expanded -> "▾ "
                item.expandable -> "▸ "
                item.indentLevel > 0 -> "• "
                else -> ""
            }
            val textColor = when {
                item.active -> 0xFFFFFFFF.toInt()
                hovered -> 0xFFE5ECFA.toInt()
                item.indentLevel == 0 -> 0xFFC5CDDC.toInt()
                else -> 0xFF9AA5BC.toInt()
            }
            val textY = itemY + (itemH - font.lineHeight) / 2
            graphics.text(font, prefix + item.label, itemX + 6, textY, textColor, false)

            clickRegions += ClickRegion(itemX, itemY, itemW, itemH, item.onClick)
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
            MainTab.SETTINGS -> renderSettingsTab(graphics, contentLeft, contentTop, contentRight, contentBottom, mouseX, mouseY)
        }

        // Render search EditBox on top
        super.extractRenderState(graphics, mouseX, mouseY, delta)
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
        val allEntries = MagicFindCatalog.entriesFor(activeMfSection)
        val obtainedCount = allEntries.count { it.status == CheckStatus.OBTAINED }
        val upgradeCount = allEntries.count { it.status == CheckStatus.UPGRADEABLE }
        val missingCount = allEntries.count { it.status == CheckStatus.MISSING || it.status == CheckStatus.UNSCANNED }

        // Breadcrumb heading
        graphics.text(font, activeMfSection.breadcrumb, left, top, 0xFFFFFFFF.toInt(), true)

        // Summary line on right side of heading
        val summary = "✓$obtainedCount  ▲$upgradeCount  ✕$missingCount"
        graphics.text(font, summary, right - font.width(summary), top, 0xFF9AA5BC.toInt(), false)

        // Filter pills row
        val filterY = top + 14
        var chipX = left
        for (filter in StatusFilter.entries) {
            val count = when (filter) {
                StatusFilter.ALL -> allEntries.size
                StatusFilter.MISSING -> upgradeCount + missingCount
                StatusFilter.OBTAINED -> obtainedCount
            }
            val label = "${filter.label} ($count)"
            val chipW = font.width(label) + 10
            val chipH = 15
            val selected = statusFilter == filter
            val hovered = isInside(mouseX, mouseY, chipX, filterY, chipW, chipH)
            val bg = when {
                selected -> 0xFF2B4162.toInt()
                hovered -> 0xFF212C40.toInt()
                else -> 0xFF1A202E.toInt()
            }
            graphics.fill(chipX, filterY, chipX + chipW, filterY + chipH, bg)
            if (selected) {
                graphics.outline(chipX, filterY, chipW, chipH, 0xFF55FFFF.toInt())
            }
            graphics.text(
                font,
                label,
                chipX + 5,
                filterY + (chipH - font.lineHeight) / 2,
                if (selected) 0xFFFFFFFF.toInt() else 0xFFAAB4C8.toInt(),
                false,
            )
            clickRegions += ClickRegion(chipX, filterY, chipW, chipH) {
                statusFilter = filter
                scrollOffset = 0
            }
            chipX += chipW + 5
        }

        // Apply status + search filter
        val query = searchQuery.trim()
        val filtered = allEntries.filter { entry ->
            val matchesStatus = when (statusFilter) {
                StatusFilter.ALL -> true
                StatusFilter.OBTAINED -> entry.status == CheckStatus.OBTAINED
                StatusFilter.MISSING -> entry.status != CheckStatus.OBTAINED
            }
            val matchesSearch = query.isEmpty() ||
                entry.name.contains(query, ignoreCase = true) ||
                entry.detail.contains(query, ignoreCase = true) ||
                entry.category.label.contains(query, ignoreCase = true)
            matchesStatus && matchesSearch
        }

        val listTop = filterY + 21
        val listBottom = bottom
        val listHeight = (listBottom - listTop).coerceAtLeast(20)
        val scrollbarReserve = 8
        val cardRight = right - scrollbarReserve

        if (filtered.isEmpty()) {
            maxScroll = 0
            scrollOffset = 0
            graphics.text(font, "No matching Magic Find entries.", left, listTop + 8, 0xFF8C96AA.toInt(), false)
            return
        }

        // Compute total content height for scrolling
        val grouped = MagicFindCategory.entries.mapNotNull { cat ->
            val list = filtered.filter { it.category == cat }
            if (list.isEmpty()) null else cat to list
        }

        val categoryHeaderHeight = 14
        val cardHeight = 32
        val cardGap = 4
        var totalHeight = 0
        for ((_, list) in grouped) {
            totalHeight += categoryHeaderHeight + list.size * (cardHeight + cardGap) + 4
        }

        maxScroll = max(0, totalHeight - listHeight)
        scrollOffset = scrollOffset.coerceIn(0, maxScroll)

        // Render clipped scrollable list
        graphics.enableScissor(left, listTop, right, listBottom)
        var cursorY = listTop - scrollOffset

        for ((category, list) in grouped) {
            if (cursorY + categoryHeaderHeight >= listTop && cursorY <= listBottom) {
                graphics.text(font, category.label.uppercase(), left, cursorY + 2, 0xFF55FFFF.toInt(), false)
            }
            cursorY += categoryHeaderHeight

            for (entry in list) {
                val cardY = cursorY
                if (cardY + cardHeight >= listTop && cardY <= listBottom) {
                    renderEntryCard(graphics, entry, left, cardY, cardRight - left, cardHeight, listTop, listBottom, mouseX, mouseY)
                }
                cursorY += cardHeight + cardGap
            }
            cursorY += 4
        }

        graphics.disableScissor()

        // Draw scrollbar if needed
        if (maxScroll > 0) {
            val trackX = right - 4
            graphics.fill(trackX, listTop, trackX + 3, listBottom, 0xFF1C2230.toInt())
            val thumbH = max(18, (listHeight.toFloat() * listHeight / totalHeight).toInt()).coerceAtMost(listHeight)
            val thumbY = listTop + ((listHeight - thumbH) * (scrollOffset.toFloat() / maxScroll)).toInt()
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFF4A5B7A.toInt())
        }
    }

    private fun renderEntryCard(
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
            else -> 0xFF181E2B.toInt()
        }
        graphics.fill(x, y, x + w, y + h, bg)

        // Status color bar on left edge
        graphics.fill(x, y, x + 3, y + h, entry.status.color)

        // Status icon + Title
        graphics.text(font, entry.status.symbol, x + 8, y + 5, entry.status.color, true)
        graphics.text(font, entry.name, x + 20, y + 5, 0xFFFFFFFF.toInt(), false)

        // Right-aligned bonus badge
        val bonusW = font.width(entry.bonusText)
        graphics.text(font, entry.bonusText, x + w - bonusW - 6, y + 5, entry.status.color, false)

        // Detail line (truncated cleanly if wider than card)
        val maxDetailW = w - 26
        val detailText = trimToWidth(entry.detail, maxDetailW)
        graphics.text(font, detailText, x + 20, y + 18, 0xFF98A2B8.toInt(), false)

        if (clickable && visibleBottom > visibleTop) {
            clickRegions += ClickRegion(x, visibleTop, w, visibleBottom - visibleTop, entry.onClick)
        }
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
        graphics.text(font, "Settings & Scan Cache", left, top, 0xFFFFFFFF.toInt(), true)
        graphics.text(
            font,
            "Zero background polling: scans only when you open /sd or close a menu.",
            left,
            top + 15,
            0xFF98A2B8.toInt(),
            false,
        )

        val rows = listOf(
            "Magic Find Data" to MagicFindRepository.sourceLabel,
            "Attribute Shards (/am)" to if (profile.shardsScanned) "Scanned (${profile.shardLevels.size}/${MagicFindRepository.current.shards.size})" else "Not scanned — flip through /am",
            "Island Beacon" to if (profile.beaconScanned) "Scanned (Tier ${profile.beaconTier})" else "Not scanned — open your Beacon",
            "Accessory Bag (/ab)" to if (profile.accessoriesScanned) "Scanned (${profile.obtainedAccessoryIds.size} IDs)" else "Not scanned — flip through /ab",
            "Pets / Pet Score" to if (profile.petsScanned) "Scanned (Score: ${profile.petScore})" else "Not scanned — open /pets",
        )

        var y = top + 32
        for ((label, state) in rows) {
            graphics.fill(left, y, right, y + 20, 0xFF181E2B.toInt())
            graphics.text(font, label, left + 8, y + 6, 0xFFFFFFFF.toInt(), false)
            val stateColor = if (state.startsWith("Scanned") || state.startsWith("GitHub") || state.startsWith("Bundled")) 0xFF55FF7F.toInt() else 0xFF8C96AA.toInt()
            graphics.text(font, state, right - font.width(state) - 8, y + 6, stateColor, false)
            y += 24
        }

        // Action buttons
        val btnY = y + 8
        val refreshText = "Refresh Live Gear"
        val refreshW = font.width(refreshText) + 16
        val refreshHover = isInside(mouseX, mouseY, left, btnY, refreshW, 22)
        graphics.fill(left, btnY, left + refreshW, btnY + 22, if (refreshHover) 0xFF2C4263.toInt() else 0xFF22314A.toInt())
        graphics.outline(left, btnY, refreshW, 22, 0xFF55FFFF.toInt())
        graphics.text(font, refreshText, left + 8, btnY + 7, 0xFFFFFFFF.toInt(), false)
        clickRegions += ClickRegion(left, btnY, refreshW, 22) {
            MagicFindScanner.scanLiveState()
        }

        val resetX = left + refreshW + 10
        val resetText = "Reset Cached Scans"
        val resetW = font.width(resetText) + 16
        val resetHover = isInside(mouseX, mouseY, resetX, btnY, resetW, 22)
        graphics.fill(resetX, btnY, resetX + resetW, btnY + 22, if (resetHover) 0xFF552A2A.toInt() else 0xFF3A2024.toInt())
        graphics.outline(resetX, btnY, resetW, 22, 0xFFFF6B6B.toInt())
        graphics.text(font, resetText, resetX + 8, btnY + 7, 0xFFFFD6D6.toInt(), false)
        clickRegions += ClickRegion(resetX, btnY, resetW, 22) {
            MagicFindProfile.resetCachedScans()
            MagicFindScanner.scanLiveState()
        }
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == 0) {
            val mx = event.x()
            val my = event.y()
            for (region in clickRegions) {
                if (mx >= region.x && mx < region.x + region.w && my >= region.y && my < region.y + region.h) {
                    region.onClick()
                    return true
                }
            }
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (activeTab == MainTab.MAGIC_FIND && maxScroll > 0) {
            val contentLeft = panelX + sidebarWidth
            if (mouseX >= contentLeft && mouseX <= panelX + panelWidth && mouseY >= panelY + headerHeight && mouseY <= panelY + panelHeight) {
                scrollOffset = (scrollOffset - (scrollY * 18).toInt()).coerceIn(0, maxScroll)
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
