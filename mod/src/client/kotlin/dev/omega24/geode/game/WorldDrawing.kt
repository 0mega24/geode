package dev.omega24.geode.game

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.hud.lighter
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.gizmos.GizmoProperties
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.util.Util
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.ceil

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

    internal fun start() =
        SwappableListener.of(LevelExtractionEvents.END_EXTRACTION).register {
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
    fun area(area: BlockGroupOutline, color: Int, width: Float = 2.5f, fill: Float = 0.2f, through: Boolean = false) {
        if (area.isEmpty) return
        val inside = (color and 0xFFFFFF) or ((fill * 255).toInt() shl 24)
        Gizmos.addGizmo(area.shape(inside, color, width)).show(through)
    }

    fun line(from: Vec3, to: Vec3, color: Int, width: Float = 2.5f, through: Boolean = false) =
        Gizmos.line(from, to, color, width).show(through)

    /**
     * A line to follow, such as the points of any way that was searched for: [PathLook.far] blocks of it, from [from]
     * and then the points from [next] on. Brighter pieces run along it, so you see which way it goes. It fades at its
     * end and where it comes near your eyes, so it never hides what is in front of you.
     */
    fun path(from: Vec3, points: List<Vec3>, next: Int, look: PathLook) {
        if (PathDraft.told != PathDraft.look) {
            PathDraft.told = PathDraft.look
            println("PATHDRAFT ${PathDraft.look} eye $eye from $from next $next points ${points.take(6)}")
        }
        if (PathDraft.look != 0) return draft(from, points, next, look)
        val line = raise(from, points, next, look.height)
        var gone = 0.0
        val run = if (look.moves) (Util.getNanos() / 1e9 * RUN) % APART else -1.0
        for (i in 1..line.lastIndex) {
            val start = line[i - 1]
            val end = line[i]
            val length = start.distanceTo(end)
            if (length < 0.01) continue
            val shown = length.coerceAtMost(look.far - gone)
            val fade = (1 - gone / look.far).coerceIn(0.15, 1.0)
            piece(start, start.lerp(end, shown / length), look.color, fade * 0.7, look.width, look.through)
            if (run >= 0) {
                var at = ((run - gone) % APART + APART) % APART
                while (at < shown) {
                    val tip = (at + PIECE).coerceAtMost(length)
                    val bright = lighter(look.color)
                    piece(
                        start.lerp(end, at / length),
                        start.lerp(end, tip / length),
                        bright,
                        fade,
                        look.width * 2,
                        look.through,
                    )
                    at += APART
                }
            }
            gone += length
            if (gone >= look.far) return
        }
    }

    /** Near your eyes it is cut in short parts, each paler than the next. */
    private fun piece(from: Vec3, to: Vec3, color: Int, strength: Double, width: Float, through: Boolean) {
        val way = to.subtract(from)
        val length = way.length()
        val nearest = (eye.subtract(from).dot(way) / (length * length)).coerceIn(0.0, 1.0)
        if (from.lerp(to, nearest).distanceTo(eye) > CLEAR) return line(from, to, color.fade(strength), width, through)
        val count = ceil(length / PART).toInt()
        for (i in 0 until count) {
            val start = from.lerp(to, i.toDouble() / count)
            val end = from.lerp(to, (i + 1.0) / count)
            val near = ((start.lerp(end, 0.5).distanceTo(eye) - BLIND) / (CLEAR - BLIND)).coerceAtMost(1.0)
            if (near > 0) line(start, end, color.fade(strength * near), width, through)
        }
    }

    private fun draft(from: Vec3, points: List<Vec3>, next: Int, look: PathLook) {
        val isLine = PathDraft.look == 2
        val line = ahead(raise(from, points, next, if (isLine) 0.9 else 0.06), if (isLine) 1.6 else 1.1)
        var gone = 0.0
        for ((a, b) in line.zipWithNext()) {
            val length = a.distanceTo(b)
            if (length < 0.01) continue
            when (PathDraft.look) {
                1 -> {
                    ribbon(a, b, 0.27, (0x101418).fade(0.55 * strong(gone, look)))
                    ribbon(a.add(0.0, 0.01, 0.0), b.add(0.0, 0.01, 0.0), 0.19, look.color.fade(0.8 * strong(gone, look)))
                }

                2 -> {
                    val parts = ceil(length).toInt()
                    for (i in 0 until parts) {
                        val at = a.lerp(b, i.toDouble() / parts)
                        val to = a.lerp(b, (i + 1.0) / parts)
                        val near = (1 + 1.2 * (1 - (gone + i) / 10).coerceAtLeast(0.0)).toFloat()
                        line(at, to, (0x101418).fade(0.6 * strong(gone + i, look)), look.width * near + 6, false)
                        line(at, to, look.color.fade(0.95 * strong(gone + i, look)), look.width * near, false)
                    }
                }

                else -> {
                    var at = (APART / 3 - gone % (APART / 3)) % (APART / 3)
                    while (at < length) {
                        if (abs(a.y - b.y) < 0.05) arrow(a.lerp(b, at / length), b.subtract(a).normalize(), strong(gone + at, look), look.color)
                        at += APART / 3
                    }
                }
            }
            gone += length
            if (gone > look.far) return
        }
    }

    private fun strong(gone: Double, look: PathLook) = (1 - gone / look.far).coerceIn(0.15, 1.0)

    private fun ahead(line: List<Vec3>, skip: Double): List<Vec3> {
        var left = skip
        for (i in 1..line.lastIndex) {
            val length = line[i - 1].distanceTo(line[i])
            if (length > left) return listOf(line[i - 1].lerp(line[i], left / length)) + line.drop(i)
            left -= length
        }
        return emptyList()
    }

    private fun ribbon(a: Vec3, b: Vec3, half: Double, color: Int) {
        val way = b.subtract(a).multiply(1.0, 0.0, 1.0)
        if (way.length() < 0.01) return
        val side = Vec3(-way.z, 0.0, way.x).normalize().scale(half)
        Gizmos.rect(a.add(side), b.add(side), b.subtract(side), a.subtract(side), GizmoStyle.fill(color))
    }

    private fun arrow(at: Vec3, way: Vec3, strong: Double, color: Int) {
        val side = Vec3(-way.z, 0.0, way.x).normalize()
        for (to in listOf(side, side.scale(-1.0))) {
            fun half(out: Double, back: Double, thick: Double, up: Double, tint: Int) {
                val tip = at.add(way.scale(out)).add(0.0, up, 0.0)
                val end = tip.add(to.scale(back)).subtract(way.scale(back * 0.8))
                Gizmos.rect(tip, end, end.subtract(way.scale(thick)), tip.subtract(way.scale(thick)), GizmoStyle.fill(tint))
            }
            half(0.25, 0.42, 0.36, 0.0, (0x101418).fade(0.55 * strong))
            half(0.2, 0.36, 0.24, 0.01, color.fade(0.9 * strong))
        }
    }

    private fun Int.fade(share: Double) = (this and 0xFFFFFF) or ((share * 255).toInt() shl 24)

    /** [text] may have `§` colours, and is in this [color] where it has none. It turns to you. */
    fun text(text: String, at: Vec3, size: Float = 0.4f, through: Boolean = false, color: Int = -1) =
        Gizmos.billboardText(text, at, TextGizmo.Style.forColorAndCentered(color).withScale(size)).show(through)

    private fun GizmoProperties.show(through: Boolean) {
        if (through) setAlwaysOnTop()
    }

    private companion object {
        /** Blocks: how fast the bright pieces run, how long they are, and one from the next. */
        const val RUN = 6.0
        const val PIECE = 0.7
        const val APART = 4.0

        /** Blocks from your eyes: nothing of a path is nearer than the first, and from the second on it is all there. */
        const val BLIND = 1.0
        const val CLEAR = 3.0
        const val PART = 0.5
    }
}

/** [far] is how many blocks of it you see, [height] how high above the ground it is. */
class PathLook(
    val color: Int,
    val far: Double,
    val width: Float,
    val moves: Boolean,
    val through: Boolean,
    val height: Double,
)

/**
 * The line over the ground from [from] and the points from [next] on, [height] blocks up. On the ground it has a hook
 * in front of each step. From your waist up it goes straight from one step to the next: there you have room to walk.
 */
fun raise(from: Vec3, points: List<Vec3>, next: Int, height: Double): List<Vec3> {
    val line = arrayListOf(from.add(0.0, height, 0.0))
    var i = next
    while (i <= points.lastIndex) {
        if (height >= WAIST && isHook(points, i)) i += 2
        line += points[i].add(0.0, height, 0.0)
        i++
    }
    return line
}

/** Whether the line goes level to point [i], straight up or down one step, and on level. */
private fun isHook(points: List<Vec3>, i: Int): Boolean {
    if (i < 1 || i + 2 > points.lastIndex) return false
    val low = points[i]
    val high = points[i + 1]
    return low.x == high.x && low.z == high.z && abs(low.y - high.y) in 0.01..STEP &&
        points[i - 1].y == low.y && points[i + 2].y == high.y
}

private const val WAIST = 1.0
private const val STEP = 1.26

/** Looks to choose from, not for main. */
object PathDraft {
    var look = 0
    var told = -1
}
