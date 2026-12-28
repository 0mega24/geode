package dev.omega24.geode.game

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.engine.Relay
import dev.omega24.geode.hud.lighter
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
        Relay.of(LevelExtractionEvents.END_EXTRACTION).register {
            if (entries.isEmpty() || !Boards.place.inSkyBlock) return@register
            val game = Minecraft.getInstance()
            val brush = Brush(game, game.level ?: return@register, game.gameRenderer.mainCamera().position())
            game.levelRenderer.collectPerFrameRenderThreadGizmos().use {
                for (entry in entries) Perf.run(entry.scope, Cost.FRAME) { entry.draw(brush) }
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

    /** A group of blocks as one body, without lines between them. Make the [area] once and keep it. */
    fun area(area: Area, color: Int, width: Float = 2.5f, fill: Float = 0.2f, through: Boolean = false) {
        if (area.isEmpty) return
        val inside = (color and 0xFFFFFF) or ((fill * 255).toInt() shl 24)
        Gizmos.addGizmo(area.shape(inside, color, width)).show(through)
    }

    fun line(from: Vec3, to: Vec3, color: Int, width: Float = 2.5f, through: Boolean = false) =
        Gizmos.line(from, to, color, width).show(through)

    /**
     * A line to follow, such as the points of any way that was searched for: [far] blocks of it, from [from] and then
     * the points from [next] on. Brighter pieces run along it, so you see which way it goes. It fades at its end.
     */
    fun path(from: Vec3, points: List<Vec3>, next: Int, look: PathLook) {
        var start = from
        var gone = 0.0
        val run = if (look.moves) (System.nanoTime() / 1e9 * RUN) % APART else -1.0
        for (i in next..points.lastIndex) {
            val end = points[i]
            val length = start.distanceTo(end)
            if (length < 0.01) continue
            val share = ((look.far - gone) / length).coerceAtMost(1.0)
            val fade = (1 - gone / look.far).coerceIn(0.15, 1.0)
            line(lift(start), lift(start.lerp(end, share)), look.color.fade(fade * 0.7), look.width, look.through)
            if (run >= 0) {
                var at = ((run - gone) % APART + APART) % APART
                while (at < length * share) {
                    val tip = (at + PIECE).coerceAtMost(length)
                    val bright = lighter(look.color).fade(fade)
                    line(
                        lift(start.lerp(end, at / length)),
                        lift(start.lerp(end, tip / length)),
                        bright,
                        look.width * 2,
                        look.through,
                    )
                    at += APART
                }
            }
            gone += length
            if (gone >= look.far) return
            start = end
        }
    }

    private fun lift(at: Vec3) = at.add(0.0, LIFT, 0.0)

    private fun Int.fade(share: Double) = (this and 0xFFFFFF) or ((share * 255).toInt() shl 24)

    /** [text] may have `§` colours. It turns to you. */
    fun text(text: String, at: Vec3, size: Float = 0.4f, through: Boolean = false) =
        Gizmos.billboardText(text, at, TextGizmo.Style.forColorAndCentered(-1).withScale(size)).show(through)

    private fun GizmoProperties.show(through: Boolean) {
        if (through) setAlwaysOnTop()
    }

    private companion object {
        /** Blocks: above the ground, how fast the bright pieces run, how long they are, and one from the next. */
        const val LIFT = 0.12
        const val RUN = 6.0
        const val PIECE = 0.7
        const val APART = 4.0
    }
}

/** [far] is how many blocks of it you see. */
class PathLook(val color: Int, val far: Double, val width: Float, val moves: Boolean, val through: Boolean = false)
