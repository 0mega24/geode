package dev.omega24.geode.game

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.loader.SwappableListener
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
object WorldDrawing {
    private class Drawer(val scope: Scope, val draw: Brush.() -> Unit)

    private var entries = emptyList<Drawer>()

    /** [draw] runs in every frame, in SkyBlock only, so it should only draw what is known. */
    fun Scope.scenery(draw: Brush.() -> Unit) {
        val entry = Drawer(this, draw)
        entries += entry
        onStop { entries -= entry }
    }

    /** All that the modules have for this frame. */
    fun draw(brush: Brush) {
        for (entry in entries) Perf.run(entry.scope, Cost.FRAME) { entry.draw(brush) }
    }

    /** Texts are only there while [hasTexts]: under a page they would shine through its own. */
    internal fun start(hasTexts: () -> Boolean) =
        SwappableListener.of(LevelExtractionEvents.END_EXTRACTION).register {
            if (entries.isEmpty() || !Boards.place.inSkyBlock) return@register
            val game = Minecraft.getInstance()
            val eye = game.gameRenderer.mainCamera().position()
            val brush = Brush(game, game.level ?: return@register, eye, hasTexts())
            game.levelRenderer.collectPerFrameRenderThreadGizmos().use { draw(brush) }
        }
}

/** Colours are ARGB. Things hide behind blocks as all of the world does, unless [through] is asked for. */
class Brush(val game: Minecraft, val level: ClientLevel, val eye: Vec3, private val hasTexts: Boolean = true) {
    fun box(box: AABB, color: Int, width: Float = 2.5f, fill: Float = 0.25f, through: Boolean = false) {
        val inside = (color and 0xFFFFFF) or ((fill * 255).toInt() shl 24)
        val style = when {
            width <= 0 -> GizmoStyle.fill(inside)
            fill <= 0 -> GizmoStyle.stroke(color, width)
            else -> GizmoStyle.strokeAndFill(color, width, inside)
        }
        Gizmos.cuboid(box, style).show(through)
    }

    /** A group of blocks as one body, without lines between them. Make the [area] once and keep it. */
    fun area(area: BlockGroupOutline, color: Int, width: Float = 2.5f, fill: Float = 0.2f, through: Boolean = false) {
        if (area.isEmpty) return
        val inside = (color and 0xFFFFFF) or ((fill * 255).toInt() shl 24)
        Gizmos.addGizmo(area.shape(inside, color, width)).show(through)
    }

    fun line(from: Vec3, to: Vec3, color: Int, width: Float = 2.5f, through: Boolean = false) =
        Gizmos.line(from, to, color, width).show(through)

    /** A flat shape between four corners. */
    fun quad(corners: List<Vec3>, color: Int, through: Boolean = false) {
        val (a, b, c, d) = corners
        Gizmos.rect(a, b, c, d, GizmoStyle.fill(color)).show(through)
    }

    /** [text] may have `§` colours, and is in this [color] where it has none. It turns to you. */
    fun text(text: String, at: Vec3, size: Float = 0.4f, through: Boolean = false, color: Int = -1) {
        if (!hasTexts) return
        Gizmos.billboardText(text, at, TextGizmo.Style.forColorAndCentered(color).withScale(size)).show(through)
    }

    private fun GizmoProperties.show(through: Boolean) {
        if (through) setAlwaysOnTop()
    }
}
