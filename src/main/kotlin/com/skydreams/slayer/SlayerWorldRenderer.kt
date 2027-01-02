package com.skydreams.slayer

import com.skydreams.config.HitboxStyle
import com.skydreams.config.SkydreamsConfig
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.world.phys.Vec3
import kotlin.math.roundToInt

/**
 * Renders crisp 3D world hitboxes & labels for Slayer QOL highlights using Minecraft 26.2's native Gizmos API:
 * - Enderman Yang Glyph Beacon Box
 * - Wolf T5 Possessed Alpha Chief Neon-Purple Box
 * - Spider T3–T5 Web of Lies Egg Sac Boxes
 * - Vampire STAKE NOW! Boss Box + Killer Spring / Blood Ichor Boxes
 * - Blaze Fire Pillar Box
 * - Slayer Miniboss Highlight Box (customizable color, style & fill opacity!)
 */
object SlayerWorldRenderer {
    fun init() {
        LevelRenderEvents.BEFORE_GIZMOS.register { _ ->
            val cfg = SkydreamsConfig.data
            if (!cfg.enabled || !cfg.slayer3dBoxesEnabled) return@register
            val highlights = SlayerTracker.worldHighlights
            if (highlights.isEmpty()) return@register

            val boxStyle = cfg.slayerBoxStyle
            val fillOpacityPct = cfg.slayerBoxFillOpacity.coerceIn(5, 100)
            val miniRgb = cfg.slayerMinibossBoxColorRgb and 0xFFFFFF

            for (item in highlights) {
                val baseRgb = if (item.isMiniboss) miniRgb else (item.strokeColor and 0xFFFFFF)
                val strokeCol = (0xFF shl 24) or baseRgb
                val labelCol = if (item.isMiniboss) strokeCol else item.labelColor

                val gizmoStyle = when (boxStyle) {
                    HitboxStyle.OUTLINE -> GizmoStyle.stroke(strokeCol, item.strokeWidth)
                    HitboxStyle.TRANSLUCENT -> {
                        val alpha = ((fillOpacityPct / 100.0) * 255.0).roundToInt().coerceIn(12, 230)
                        GizmoStyle.strokeAndFill(strokeCol, item.strokeWidth, (alpha shl 24) or baseRgb)
                    }
                    HitboxStyle.SOLID -> {
                        val solidAlpha = ((fillOpacityPct.coerceAtLeast(85) / 100.0) * 255.0).roundToInt().coerceIn(216, 255)
                        GizmoStyle.strokeAndFill(strokeCol, item.strokeWidth, (solidAlpha shl 24) or baseRgb)
                    }
                }

                Gizmos.cuboid(item.box, gizmoStyle).setAlwaysOnTop()

                if (item.label.isNotBlank()) {
                    val topCenter = Vec3(
                        (item.box.minX + item.box.maxX) * 0.5,
                        item.box.maxY + 0.35,
                        (item.box.minZ + item.box.maxZ) * 0.5,
                    )
                    Gizmos.billboardText(
                        item.label,
                        topCenter,
                        TextGizmo.Style.forColorAndCentered(labelCol).withScale(0.032f),
                    ).setAlwaysOnTop()
                }
            }
        }
    }
}
