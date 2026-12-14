package com.skydreams.ui

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

class SkydreamsScreen : Screen(Component.literal("SkyDreams")) {
    private data class SidebarOption(
        val id: String,
        val label: String,
        val subtitle: String,
    )

    private val allOptions = listOf(
        SidebarOption("option_1", "Option 1", "Placeholder content for Option 1."),
        SidebarOption("option_2", "Option 2", "Placeholder content for Option 2."),
        SidebarOption("option_3", "Option 3", "Placeholder content for Option 3."),
    )

    private var selectedOptionId: String = allOptions.first().id
    private var searchQuery: String = ""
    private var searchBox: EditBox? = null

    private var panelX = 0
    private var panelY = 0
    private var panelWidth = 360
    private var panelHeight = 220

    private val headerHeight = 36
    private val sidebarWidth = 112
    private val optionHeight = 26
    private val optionSpacing = 4

    override fun init() {
        super.init()

        panelWidth = minOf(380, width - 32).coerceAtLeast(240)
        panelHeight = minOf(230, height - 32).coerceAtLeast(160)
        panelX = (width - panelWidth) / 2
        panelY = (height - panelHeight) / 2

        val searchWidth = minOf(130, panelWidth - sidebarWidth - 28).coerceAtLeast(80)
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
                val filtered = filteredOptions()
                if (filtered.isNotEmpty() && filtered.none { it.id == selectedOptionId }) {
                    selectedOptionId = filtered.first().id
                }
            }
        }

        searchBox = addRenderableWidget(editBox)
    }

    private fun filteredOptions(): List<SidebarOption> {
        val query = searchQuery.trim()
        if (query.isEmpty()) return allOptions
        return allOptions.filter { it.label.contains(query, ignoreCase = true) }
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        // Custom background is drawn in extractRenderState so vanilla blur/dim doesn't draw over the panel.
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        // Subtle dark dim behind the window
        graphics.fill(0, 0, width, height, 0x88000000.toInt())

        // Main panel background + border
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xF0141720.toInt())
        graphics.outline(panelX, panelY, panelWidth, panelHeight, 0xFF2D364A.toInt())

        // Top header bar
        graphics.fill(panelX + 1, panelY + 1, panelX + panelWidth - 1, panelY + headerHeight, 0xFF1A1F2C.toInt())
        graphics.fill(panelX + 1, panelY + headerHeight, panelX + panelWidth - 1, panelY + headerHeight + 1, 0xFF2D364A.toInt())

        // Title on top left
        val titleY = panelY + (headerHeight - font.lineHeight) / 2
        graphics.text(font, "SkyDreams", panelX + 12, titleY, 0xFF55FFFF.toInt(), true)

        // Left sidebar panel + divider
        val bodyTop = panelY + headerHeight + 1
        val bodyBottom = panelY + panelHeight - 1
        graphics.fill(panelX + 1, bodyTop, panelX + sidebarWidth, bodyBottom, 0xFF171B26.toInt())
        graphics.fill(panelX + sidebarWidth, bodyTop, panelX + sidebarWidth + 1, bodyBottom, 0xFF2D364A.toInt())

        // Left sidebar options
        val options = filteredOptions()
        if (options.isEmpty()) {
            graphics.text(font, "No matches", panelX + 10, bodyTop + 12, 0xFF7B8498.toInt(), false)
        } else {
            options.forEachIndexed { index, option ->
                val itemX = panelX + 8
                val itemY = bodyTop + 10 + index * (optionHeight + optionSpacing)
                val itemW = sidebarWidth - 16
                val itemH = optionHeight

                val hovered = mouseX in itemX until (itemX + itemW) && mouseY in itemY until (itemY + itemH)
                val selected = option.id == selectedOptionId

                val bgColor = when {
                    selected -> 0xFF253248.toInt()
                    hovered -> 0xFF1F2636.toInt()
                    else -> 0xFF1B202E.toInt()
                }
                graphics.fill(itemX, itemY, itemX + itemW, itemY + itemH, bgColor)

                if (selected) {
                    // Left aqua accent bar for active option
                    graphics.fill(itemX, itemY, itemX + 2, itemY + itemH, 0xFF55FFFF.toInt())
                }

                val textColor = if (selected) 0xFFFFFFFF.toInt() else 0xFFC5CDDC.toInt()
                val textY = itemY + (itemH - font.lineHeight) / 2
                graphics.text(font, option.label, itemX + 10, textY, textColor, false)
            }
        }

        // Right content area
        val contentX = panelX + sidebarWidth + 14
        val contentY = bodyTop + 14
        val activeOption = options.firstOrNull { it.id == selectedOptionId } ?: options.firstOrNull()

        if (activeOption != null) {
            graphics.text(font, activeOption.label, contentX, contentY, 0xFFFFFFFF.toInt(), true)
            graphics.text(font, activeOption.subtitle, contentX, contentY + 16, 0xFF98A2B8.toInt(), false)
        } else {
            graphics.text(font, "No options found", contentX, contentY, 0xFF98A2B8.toInt(), false)
        }

        // Render child widgets (the search EditBox)
        super.extractRenderState(graphics, mouseX, mouseY, delta)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == 0) {
            val mouseX = event.x()
            val mouseY = event.y()
            val bodyTop = panelY + headerHeight + 1

            filteredOptions().forEachIndexed { index, option ->
                val itemX = panelX + 8
                val itemY = bodyTop + 10 + index * (optionHeight + optionSpacing)
                val itemW = sidebarWidth - 16
                val itemH = optionHeight

                if (mouseX >= itemX && mouseX < itemX + itemW && mouseY >= itemY && mouseY < itemY + itemH) {
                    selectedOptionId = option.id
                    return true
                }
            }
        }

        return super.mouseClicked(event, doubleClick)
    }

    override fun isPauseScreen(): Boolean = false
}
