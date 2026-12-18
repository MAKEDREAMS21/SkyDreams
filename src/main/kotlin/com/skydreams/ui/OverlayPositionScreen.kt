package com.skydreams.ui

import com.skydreams.config.SkydreamsConfig
import com.skydreams.social.DmToastHud
import com.skydreams.social.SocialManager
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import java.util.Locale

/**
 * SkyHanni-style drag & zoom editor for the standalone DM Speech Bubble HUD overlay.
 * Open via `/sd gui` or `Settings -> Social -> Move`.
 */
class OverlayPositionScreen(
    private val parent: Screen? = null,
) : Screen(Component.literal("SkyDreams GUI Editor")) {
    private var dragging = false
    private var dragOffsetX = 0
    private var dragOffsetY = 0
    private var curX = 0
    private var curY = 0
    private var curScale = 1.25f

    override fun init() {
        super.init()
        curScale = DmToastHud.clampedScale()
        val (bx, by) = DmToastHud.resolveBadgePosition(width, height, curScale)
        curX = bx
        curY = by
    }

    private fun clampPosition() {
        val size = DmToastHud.badgePixelSize(curScale)
        val margin = 6
        curX = curX.coerceIn(margin, (width - size - margin).coerceAtLeast(margin))
        curY = curY.coerceIn(margin, (height - size - margin).coerceAtLeast(margin))
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        // Keep game world clearly visible behind editor
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        graphics.fill(0, 0, width, height, 0x55000000)

        val scaleStr = String.format(Locale.US, "%.2fx", curScale)
        val title = "Drag the DM Icon to move  •  Scroll wheel to zoom ($scaleStr)"
        val sub = "Position: X=$curX, Y=$curY   (Range: 0.75x – 2.50x  |  ESC to save)"
        val bannerW = maxOf(font.width(title), font.width(sub)) + 24
        val bx = (width - bannerW) / 2
        val by = 12
        graphics.fill(bx, by, bx + bannerW, by + 34, 0xE6121723.toInt())
        graphics.outline(bx, by, bannerW, 34, 0xFF55FFAA.toInt())
        graphics.text(font, title, (width - font.width(title)) / 2, by + 6, 0xFFFFFFFF.toInt(), true)
        graphics.text(font, sub, (width - font.width(sub)) / 2, by + 19, 0xFF98A6BE.toInt(), false)

        // Render live standalone Speech Bubble icon at exact scale (with sample unread "3" so you preview it clearly!)
        val size = DmToastHud.badgePixelSize(curScale)
        DmToastHud.drawSpeechBubbleAt(
            graphics = graphics,
            x = curX,
            y = curY,
            scale = curScale,
            unreadCount = maxOf(3, SocialManager.totalUnreadAlerts()),
            hovered = true,
        )
        // Subtle editor guide border (ONLY shown inside /sd gui editor, never in gameplay!)
        graphics.outline(curX - 2, curY - 2, size + 4, size + 4, 0x88FFFF55.toInt())

        // Bottom controls: [ - ] [ Scale ] [ + ]   [ Reset ]   [ Save & Close ]
        val btnY = height - 34
        val minusW = 22
        val plusW = 22
        val resetLabel = "Reset"
        val saveLabel = if (parent != null) "Save & Back" else "Save & Close"
        val resetW = font.width(resetLabel) + 16
        val saveW = font.width(saveLabel) + 16
        val totalBtnW = minusW + 4 + plusW + 10 + resetW + 8 + saveW
        var cx = (width - totalBtnW) / 2

        drawEditorBtn(graphics, cx, btnY, minusW, 20, "-", 0xFF5CE1FF.toInt(), mouseX, mouseY)
        cx += minusW + 4
        drawEditorBtn(graphics, cx, btnY, plusW, 20, "+", 0xFF5CE1FF.toInt(), mouseX, mouseY)
        cx += plusW + 10
        drawEditorBtn(graphics, cx, btnY, resetW, 20, resetLabel, 0xFFFFD155.toInt(), mouseX, mouseY)
        cx += resetW + 8
        drawEditorBtn(graphics, cx, btnY, saveW, 20, saveLabel, 0xFF55FFAA.toInt(), mouseX, mouseY)

        super.extractRenderState(graphics, mouseX, mouseY, delta)
    }

    private fun drawEditorBtn(
        graphics: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        label: String,
        borderColor: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        val hover = mouseX in x until (x + w) && mouseY in y until (y + h)
        graphics.fill(x, y, x + w, y + h, if (hover) 0xDD273852.toInt() else 0xDD151C29.toInt())
        graphics.outline(x, y, w, h, borderColor)
        graphics.text(font, label, x + (w - font.width(label)) / 2, y + 6, 0xFFFFFFFF.toInt(), false)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == 0) {
            val mx = event.x().toInt()
            val my = event.y().toInt()
            val size = DmToastHud.badgePixelSize(curScale)

            if (mx in (curX - 4)..(curX + size + 4) && my in (curY - 4)..(curY + size + 4)) {
                dragging = true
                dragOffsetX = mx - curX
                dragOffsetY = my - curY
                return true
            }

            val btnY = height - 34
            val minusW = 22
            val plusW = 22
            val resetW = font.width("Reset") + 16
            val saveLabel = if (parent != null) "Save & Back" else "Save & Close"
            val saveW = font.width(saveLabel) + 16
            val totalBtnW = minusW + 4 + plusW + 10 + resetW + 8 + saveW
            var cx = (width - totalBtnW) / 2

            if (mx in cx until (cx + minusW) && my in btnY until (btnY + 20)) {
                curScale = DmToastHud.clampedScale(curScale - 0.15f)
                clampPosition()
                saveConfig()
                return true
            }
            cx += minusW + 4
            if (mx in cx until (cx + plusW) && my in btnY until (btnY + 20)) {
                curScale = DmToastHud.clampedScale(curScale + 0.15f)
                clampPosition()
                saveConfig()
                return true
            }
            cx += plusW + 10
            if (mx in cx until (cx + resetW) && my in btnY until (btnY + 20)) {
                curScale = 1.25f
                SkydreamsConfig.data.dmBadgeX = -1
                SkydreamsConfig.data.dmBadgeY = -1
                SkydreamsConfig.data.dmBadgeScale = curScale
                SkydreamsConfig.save()
                val (dx, dy) = DmToastHud.resolveBadgePosition(width, height, curScale)
                curX = dx
                curY = dy
                return true
            }
            cx += resetW + 8
            if (mx in cx until (cx + saveW) && my in btnY until (btnY + 20)) {
                saveAndClose()
                return true
            }
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        if (dragging && event.button() == 0) {
            curX = event.x().toInt() - dragOffsetX
            curY = event.y().toInt() - dragOffsetY
            clampPosition()
            return true
        }
        return super.mouseDragged(event, dragX, dragY)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        if (dragging && event.button() == 0) {
            dragging = false
            saveConfig()
            return true
        }
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (scrollY != 0.0) {
            val delta = if (scrollY > 0) 0.10f else -0.10f
            curScale = DmToastHud.clampedScale(curScale + delta)
            clampPosition()
            saveConfig()
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    override fun onClose() {
        saveAndClose()
    }

    private fun saveConfig() {
        SkydreamsConfig.data.dmBadgeX = curX
        SkydreamsConfig.data.dmBadgeY = curY
        SkydreamsConfig.data.dmBadgeScale = curScale
        SkydreamsConfig.save()
    }

    private fun saveAndClose() {
        saveConfig()
        minecraft.gui.setScreen(parent)
    }

    override fun isPauseScreen(): Boolean = false
}
