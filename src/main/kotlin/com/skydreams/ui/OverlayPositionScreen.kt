package com.skydreams.ui

import com.skydreams.config.SkydreamsConfig
import com.skydreams.slayer.SlayerHudRenderer
import com.skydreams.social.DmToastHud
import com.skydreams.social.SocialManager
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Unified SkyHanni-style drag & zoom HUD editor for ALL SkyDreams overlays:
 * - DM Speech Bubble Icon
 * - Voidgloom Boss HP & Phase Bar
 * - Enderman Kills-to-Next-Level Tracker
 * Open via `/sd gui`, `Settings -> Social -> Move`, or `Slayers -> Move & Resize HUDs`.
 */
class OverlayPositionScreen(
    private val parent: Screen? = null,
    private val initialSelected: Target = Target.SLAYER_BOSS,
) : Screen(Component.literal("SkyDreams GUI Editor")) {
    enum class Target(val label: String) {
        NONE("None"),
        DM_BADGE("DM Icon"),
        SLAYER_BOSS("Voidgloom Boss HUD"),
        SLAYER_PROGRESS("Kills-to-Level HUD"),
    }

    private var dragging: Target = Target.NONE
    private var selected: Target = if (initialSelected == Target.NONE) Target.SLAYER_BOSS else initialSelected
    private var dragOffsetX = 0
    private var dragOffsetY = 0

    // 1. DM Speech Bubble
    private var dmX = 0
    private var dmY = 0
    private var dmScale = 1.25f

    // 2. Voidgloom Boss HP & Phase Bar
    private var bossX = 0
    private var bossY = 0
    private var bossScale = 1.0f

    // 3. Enderman Kills-to-Next-Level Tracker
    private var progX = 0
    private var progY = 0
    private var progScale = 1.0f

    private var previewPhaseIdx = 0

    override fun init() {
        super.init()
        val cfg = SkydreamsConfig.data

        dmScale = DmToastHud.clampedScale()
        val (dx, dy) = DmToastHud.resolveBadgePosition(width, height, dmScale)
        dmX = dx
        dmY = dy

        bossScale = SlayerHudRenderer.clampedScale(cfg.slayerBossHudScale)
        val (bx, by) = SlayerHudRenderer.resolveBossPos(width, height, bossScale)
        bossX = bx
        bossY = by

        progScale = SlayerHudRenderer.clampedScale(cfg.slayerProgressHudScale)
        val (px, py) = SlayerHudRenderer.resolveProgressPos(width, height, progScale)
        progX = px
        progY = py
    }

    private fun clampPositions() {
        val dmSize = DmToastHud.badgePixelSize(dmScale)
        dmX = dmX.coerceIn(6, (width - dmSize - 6).coerceAtLeast(6))
        dmY = dmY.coerceIn(6, (height - dmSize - 6).coerceAtLeast(6))

        val bw = (SlayerHudRenderer.BOSS_BASE_W * bossScale).roundToInt()
        val bh = (SlayerHudRenderer.BOSS_BASE_H * bossScale).roundToInt()
        bossX = bossX.coerceIn(4, (width - bw - 4).coerceAtLeast(4))
        bossY = bossY.coerceIn(4, (height - bh - 4).coerceAtLeast(4))

        val pw = (SlayerHudRenderer.PROG_BASE_W * progScale).roundToInt()
        val ph = (SlayerHudRenderer.PROG_BASE_H * progScale).roundToInt()
        progX = progX.coerceIn(4, (width - pw - 4).coerceAtLeast(4))
        progY = progY.coerceIn(4, (height - ph - 4).coerceAtLeast(4))
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        // Keep game world clearly visible behind editor
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        graphics.fill(0, 0, width, height, 0x55000000)

        val selScale = when (selected) {
            Target.DM_BADGE -> dmScale
            Target.SLAYER_PROGRESS -> progScale
            else -> bossScale
        }
        val scaleStr = String.format(Locale.US, "%.2fx", selScale)
        val title = "SkyDreams HUD Editor  •  Selected: ${selected.label} ($scaleStr)"
        val sub = "Drag any HUD box to move  •  Scroll wheel to resize  •  ESC to save"
        val bannerW = maxOf(font.width(title), font.width(sub)) + 24
        val bx = (width - bannerW) / 2
        val by = 10
        graphics.fill(bx, by, bx + bannerW, by + 32, 0xE6121723.toInt())
        graphics.outline(bx, by, bannerW, 32, 0xFF55FFAA.toInt())
        graphics.text(font, title, (width - font.width(title)) / 2, by + 5, 0xFFFFFFFF.toInt(), true)
        graphics.text(font, sub, (width - font.width(sub)) / 2, by + 18, 0xFF98A6BE.toInt(), false)

        // 1. DM Speech Bubble overlay
        val dmSize = DmToastHud.badgePixelSize(dmScale)
        DmToastHud.drawSpeechBubbleAt(
            graphics = graphics,
            x = dmX,
            y = dmY,
            scale = dmScale,
            unreadCount = maxOf(3, SocialManager.totalUnreadAlerts()),
            hovered = selected == Target.DM_BADGE,
        )
        graphics.outline(
            dmX - 2,
            dmY - 2,
            dmSize + 4,
            dmSize + 4,
            if (selected == Target.DM_BADGE) 0xCCFFFF55.toInt() else 0x55FFFFFF,
        )

        // 2. Voidgloom Boss HP & Phase Bar
        val sampleBoss = SlayerHudRenderer.sampleBossState(previewPhaseIdx)
        if (sampleBoss.yangGlyphRemainingSec > 0.0) {
            SlayerHudRenderer.renderYangGlyphBanner(graphics, width, sampleBoss.yangGlyphRemainingSec, y = 48)
        }
        SlayerHudRenderer.renderBossHudAt(graphics, bossX, bossY, bossScale, sampleBoss)
        val bw = (SlayerHudRenderer.BOSS_BASE_W * bossScale).roundToInt()
        val bh = (SlayerHudRenderer.BOSS_BASE_H * bossScale).roundToInt()
        graphics.outline(
            bossX - 2,
            bossY - 2,
            bw + 4,
            bh + 4,
            if (selected == Target.SLAYER_BOSS) 0xCCFFFF55.toInt() else 0x55FFFFFF,
        )

        // 3. Enderman Kills-to-Next-Level Tracker
        SlayerHudRenderer.renderProgressHudAt(graphics, progX, progY, progScale, previewOverride = true)
        val pw = (SlayerHudRenderer.PROG_BASE_W * progScale).roundToInt()
        val ph = (SlayerHudRenderer.PROG_BASE_H * progScale).roundToInt()
        graphics.outline(
            progX - 2,
            progY - 2,
            pw + 4,
            ph + 4,
            if (selected == Target.SLAYER_PROGRESS) 0xCCFFFF55.toInt() else 0x55FFFFFF,
        )

        // Bottom controls: [ - ] [ + ]   [ Boss Preview: ... ]   [ Reset All ]   [ Save & Close ]
        val btnY = height - 32
        val phaseNames = arrayOf("Hitshield", "Damage", "Lasers+Glyph")
        val phaseLabel = "Boss: ${phaseNames[previewPhaseIdx % 3]}"
        val resetLabel = "Reset All"
        val saveLabel = if (parent != null) "Save & Back" else "Save & Close"

        val minusW = 22
        val plusW = 22
        val phaseW = font.width(phaseLabel) + 14
        val resetW = font.width(resetLabel) + 14
        val saveW = font.width(saveLabel) + 16
        val totalBtnW = minusW + 4 + plusW + 8 + phaseW + 8 + resetW + 8 + saveW
        var cx = (width - totalBtnW) / 2

        drawEditorBtn(graphics, cx, btnY, minusW, 20, "-", 0xFF5CE1FF.toInt(), mouseX, mouseY)
        cx += minusW + 4
        drawEditorBtn(graphics, cx, btnY, plusW, 20, "+", 0xFF5CE1FF.toInt(), mouseX, mouseY)
        cx += plusW + 8
        drawEditorBtn(graphics, cx, btnY, phaseW, 20, phaseLabel, 0xFFC57BFF.toInt(), mouseX, mouseY)
        cx += phaseW + 8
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

    private fun hitTarget(mx: Int, my: Int): Target {
        val bw = (SlayerHudRenderer.BOSS_BASE_W * bossScale).roundToInt()
        val bh = (SlayerHudRenderer.BOSS_BASE_H * bossScale).roundToInt()
        if (mx in (bossX - 2)..(bossX + bw + 2) && my in (bossY - 2)..(bossY + bh + 2)) {
            return Target.SLAYER_BOSS
        }
        val pw = (SlayerHudRenderer.PROG_BASE_W * progScale).roundToInt()
        val ph = (SlayerHudRenderer.PROG_BASE_H * progScale).roundToInt()
        if (mx in (progX - 2)..(progX + pw + 2) && my in (progY - 2)..(progY + ph + 2)) {
            return Target.SLAYER_PROGRESS
        }
        val dmSize = DmToastHud.badgePixelSize(dmScale)
        if (mx in (dmX - 4)..(dmX + dmSize + 4) && my in (dmY - 4)..(dmY + dmSize + 4)) {
            return Target.DM_BADGE
        }
        return Target.NONE
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == 0) {
            val mx = event.x().toInt()
            val my = event.y().toInt()

            val hit = hitTarget(mx, my)
            if (hit != Target.NONE) {
                dragging = hit
                selected = hit
                when (hit) {
                    Target.DM_BADGE -> {
                        dragOffsetX = mx - dmX
                        dragOffsetY = my - dmY
                    }
                    Target.SLAYER_BOSS -> {
                        dragOffsetX = mx - bossX
                        dragOffsetY = my - bossY
                    }
                    Target.SLAYER_PROGRESS -> {
                        dragOffsetX = mx - progX
                        dragOffsetY = my - progY
                    }
                    Target.NONE -> Unit
                }
                return true
            }

            // Bottom buttons
            val btnY = height - 32
            val phaseNames = arrayOf("Hitshield", "Damage", "Lasers+Glyph")
            val phaseLabel = "Boss: ${phaseNames[previewPhaseIdx % 3]}"
            val resetLabel = "Reset All"
            val saveLabel = if (parent != null) "Save & Back" else "Save & Close"

            val minusW = 22
            val plusW = 22
            val phaseW = font.width(phaseLabel) + 14
            val resetW = font.width(resetLabel) + 14
            val saveW = font.width(saveLabel) + 16
            val totalBtnW = minusW + 4 + plusW + 8 + phaseW + 8 + resetW + 8 + saveW
            var cx = (width - totalBtnW) / 2

            if (mx in cx until (cx + minusW) && my in btnY until (btnY + 20)) {
                adjustScale(selected, -0.05f)
                return true
            }
            cx += minusW + 4
            if (mx in cx until (cx + plusW) && my in btnY until (btnY + 20)) {
                adjustScale(selected, 0.05f)
                return true
            }
            cx += plusW + 8
            if (mx in cx until (cx + phaseW) && my in btnY until (btnY + 20)) {
                previewPhaseIdx = (previewPhaseIdx + 1) % 3
                return true
            }
            cx += phaseW + 8
            if (mx in cx until (cx + resetW) && my in btnY until (btnY + 20)) {
                resetAll()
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

    private fun adjustScale(target: Target, delta: Float) {
        when (target) {
            Target.DM_BADGE -> dmScale = DmToastHud.clampedScale(dmScale + delta)
            Target.SLAYER_PROGRESS -> progScale = SlayerHudRenderer.clampedScale(progScale + delta)
            else -> bossScale = SlayerHudRenderer.clampedScale(bossScale + delta)
        }
        clampPositions()
        saveConfig()
    }

    private fun resetAll() {
        val cfg = SkydreamsConfig.data
        dmScale = 1.25f
        bossScale = 1.0f
        progScale = 1.0f
        cfg.dmBadgeX = -1
        cfg.dmBadgeY = -1
        cfg.dmBadgeScale = dmScale
        cfg.slayerBossHudX = -1
        cfg.slayerBossHudY = -1
        cfg.slayerBossHudScale = bossScale
        cfg.slayerProgressHudX = -1
        cfg.slayerProgressHudY = -1
        cfg.slayerProgressHudScale = progScale
        SkydreamsConfig.save()

        val (dx, dy) = DmToastHud.resolveBadgePosition(width, height, dmScale)
        dmX = dx
        dmY = dy
        val (bx, by) = SlayerHudRenderer.resolveBossPos(width, height, bossScale)
        bossX = bx
        bossY = by
        val (px, py) = SlayerHudRenderer.resolveProgressPos(width, height, progScale)
        progX = px
        progY = py
    }

    override fun mouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        if (event.button() == 0 && dragging != Target.NONE) {
            val mx = event.x().toInt()
            val my = event.y().toInt()
            when (dragging) {
                Target.DM_BADGE -> {
                    dmX = mx - dragOffsetX
                    dmY = my - dragOffsetY
                }
                Target.SLAYER_BOSS -> {
                    bossX = mx - dragOffsetX
                    bossY = my - dragOffsetY
                }
                Target.SLAYER_PROGRESS -> {
                    progX = mx - dragOffsetX
                    progY = my - dragOffsetY
                }
                Target.NONE -> Unit
            }
            clampPositions()
            return true
        }
        return super.mouseDragged(event, dragX, dragY)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        if (event.button() == 0 && dragging != Target.NONE) {
            dragging = Target.NONE
            saveConfig()
            return true
        }
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (scrollY != 0.0) {
            val hovered = hitTarget(mouseX.toInt(), mouseY.toInt())
            if (hovered != Target.NONE) {
                selected = hovered
            }
            adjustScale(selected, if (scrollY > 0) 0.05f else -0.05f)
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    override fun onClose() {
        saveAndClose()
    }

    private fun saveConfig() {
        val cfg = SkydreamsConfig.data
        cfg.dmBadgeX = dmX
        cfg.dmBadgeY = dmY
        cfg.dmBadgeScale = dmScale
        cfg.slayerBossHudX = bossX
        cfg.slayerBossHudY = bossY
        cfg.slayerBossHudScale = bossScale
        cfg.slayerProgressHudX = progX
        cfg.slayerProgressHudY = progY
        cfg.slayerProgressHudScale = progScale
        SkydreamsConfig.save()
    }

    private fun saveAndClose() {
        saveConfig()
        minecraft.gui.setScreen(parent)
    }

    override fun isPauseScreen(): Boolean = false
}
