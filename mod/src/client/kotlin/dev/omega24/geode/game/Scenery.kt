package dev.omega24.geode.game

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Scope
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.gizmos.GizmoProperties
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** Boxes, lines and text in the world. What a module draws goes when the module stops. */
object Scenery {
    private class Entry(val scope: Scope, val draw: Brush.() -> Unit)

    private var entries = emptyList<Entry>()

    /** [draw] runs in every frame, in SkyBlock only, so it should only draw what is known. */
    fun Scope.scenery(draw: Brush.() -> Unit) {
        val entry = Entry(this, draw)
        entries += entry
        onStop { entries -= entry }
    }

    internal fun start() =
        LevelExtractionEvents.END_EXTRACTION.register {
            if (entries.isEmpty() || !Boards.place.inSkyBlock) return@register
            val game = Minecraft.getInstance()
            val brush = Brush(game, game.level ?: return@register, game.gameRenderer.mainCamera().position())
            game.levelRenderer.collectPerFrameRenderThreadGizmos().use {
                for (entry in entries) {
                    val start = System.nanoTime()
                    try {
                        entry.draw(brush)
                    } catch (e: RuntimeException) {
                        entry.scope.fail(e)
                    }
                    entry.scope.meter.add(Cost.FRAME, System.nanoTime() - start)
                }
            }
        }
}

/** Colours are ARGB. Things hide behind blocks as all of the world does, unless [through] is asked for. */
class Brush(val game: Minecraft, val level: ClientLevel, val eye: Vec3) {
    fun box(box: AABB, color: Int, width: Float = 2.5f, fill: Float = 0.25f, through: Boolean = false) {
        val inside = (color and 0xFFFFFF) or ((fill * 255).toInt() shl 24)
        val style = when {
            width <= 0 -> GizmoStyle.fill(inside)
            fill <= 0 -> GizmoStyle.stroke(color, width)
            else -> GizmoStyle.strokeAndFill(color, width, inside)
        }
        Gizmos.cuboid(box, style).show(through)
    }

    fun line(from: Vec3, to: Vec3, color: Int, width: Float = 2.5f, through: Boolean = false) =
        Gizmos.line(from, to, color, width).show(through)

    /** [text] may have `§` colours. It turns to you. */
    fun text(text: String, at: Vec3, size: Float = 0.4f, through: Boolean = false) =
        Gizmos.billboardText(text, at, TextGizmo.Style.forColorAndCentered(-1).withScale(size)).show(through)

    private fun GizmoProperties.show(through: Boolean) {
        if (through) setAlwaysOnTop()
    }
}
