package dev.omega24.geode.game

import dev.omega24.geode.hud.lighter
import net.minecraft.util.Util
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

/** [starts] is how far in front of you it begins. The flat ones lie on the ground. */
enum class PathStyle(val word: String, val starts: Double, val isFlat: Boolean) {
    LINE("line", 0.0, false),
    BAND("band", 1.1, true),
    EDGED("line with edge", 1.6, false),
    ARROWS("arrows", 1.1, true),
}

/** [far] is how many blocks of it you see, [height] how high above the ground a line is; what is flat has none. */
class PathLook(
    val color: Int,
    val far: Double,
    val width: Float,
    val moves: Boolean,
    val through: Boolean,
    val height: Double,
)

/**
 * A way to follow, such as the points of any that was searched for: [PathLook.far] blocks of it. Brighter pieces run
 * along it, or the arrows do, so you see which way it goes, and it fades at its end.
 */
class PathDrawing(private val brush: Brush, private val style: PathStyle, private val look: PathLook) {
    /** What is flat has its own sizes, for a line of the usual width. */
    private val size = look.width / USUAL
    private val plain = if (style == PathStyle.LINE) THIN else STEEP

    /** From [from], and then the points from [next] on. */
    fun draw(from: Vec3, points: List<Vec3>, next: Int) {
        val height = when (style) {
            PathStyle.LINE -> look.height
            PathStyle.EDGED -> look.height.coerceAtMost(WAIST)
            PathStyle.BAND, PathStyle.ARROWS -> FLAT
        }
        val line = ahead(raise(from, points, next, height), style.starts)
        var gone = 0.0
        for ((start, end) in line.zipWithNext()) {
            val length = start.distanceTo(end)
            if (length < 0.01) continue
            stretch(start, end, gone, length)
            gone += length
            if (gone >= look.far) return
        }
    }

    private fun stretch(start: Vec3, end: Vec3, gone: Double, length: Double) {
        val shown = length.coerceAtMost(look.far - gone)
        val fade = (1 - gone / look.far).coerceIn(0.15, 1.0)
        val isSteep = style.isFlat && start.subtract(end).horizontalDistance() < 0.01
        val isArrows = style == PathStyle.ARROWS && !isSteep
        val tip = start.lerp(end, shown / length)
        if (!isArrows) piece(start, tip, gone, fade, isSteep)
        if (!isArrows && !look.moves) return
        val apart = if (isArrows) APART / 3 else APART
        val run = if (look.moves) Util.getNanos() / 1e9 * RUN else 0.0
        var at = ((run - gone) % apart + apart) % apart
        while (at < shown) {
            val from = start.lerp(end, at / length)
            if (isArrows) {
                arrow(from, end.subtract(start).normalize(), fade)
            } else {
                light(from, start.lerp(end, (at + PIECE).coerceAtMost(length) / length), gone + at, fade, isSteep)
            }
            at += apart
        }
    }

    private fun piece(from: Vec3, to: Vec3, gone: Double, fade: Double, isSteep: Boolean) = when {
        isSteep || style == PathStyle.LINE -> {
            faded(
                from,
                to,
                look.color,
                fade * plain.strength,
                look.width * plain.wider,
            )
        }

        style == PathStyle.BAND -> {
            band(from, to, fade)
        }

        else -> {
            edged(from, to, gone, fade)
        }
    }

    private fun light(from: Vec3, to: Vec3, gone: Double, fade: Double, isSteep: Boolean) {
        val bright = lighter(look.color)
        when {
            isSteep || style == PathStyle.LINE -> {
                faded(from, to, bright, fade, look.width * plain.wider * 2)
            }

            style == PathStyle.BAND -> {
                ribbon(
                    from.add(0.0, ABOVE * 2, 0.0),
                    to.add(0.0, ABOVE * 2, 0.0),
                    INSIDE * size,
                    bright.fade(fade),
                )
            }

            else -> {
                brush.line(from, to, bright.fade(fade), look.width * near(gone), look.through)
            }
        }
    }

    private fun band(from: Vec3, to: Vec3, fade: Double) {
        ribbon(from, to, INSIDE * size + EDGE, DARK.fade(0.55 * fade))
        ribbon(from.add(0.0, ABOVE, 0.0), to.add(0.0, ABOVE, 0.0), INSIDE * size, look.color.fade(0.8 * fade))
    }

    private fun ribbon(from: Vec3, to: Vec3, half: Double, color: Int) {
        val side = side(to.subtract(from)).scale(half)
        brush.quad(listOf(from.add(side), to.add(side), to.subtract(side), from.subtract(side)), color, look.through)
    }

    /** In parts of a block, because it is thicker near you. */
    private fun edged(from: Vec3, to: Vec3, gone: Double, fade: Double) {
        val length = from.distanceTo(to)
        val count = ceil(length).toInt()
        for (i in 0 until count) {
            val start = from.lerp(to, i.toDouble() / count)
            val end = from.lerp(to, (i + 1.0) / count)
            val width = look.width * near(gone + i)
            brush.line(start, end, DARK.fade(0.6 * fade), width + LINE_EDGE, look.through)
            brush.line(start, end, look.color.fade(0.95 * fade), width, look.through)
        }
    }

    private fun near(gone: Double) = (1 + 1.2 * (1 - gone / NEAR).coerceAtLeast(0.0)).toFloat()

    /** Two arms that go back from its tip at [at]. Edge and inside lie side by side: one on the other would darken it. */
    private fun arrow(at: Vec3, way: Vec3, fade: Double) {
        val edge = way.scale(EDGE)
        val inside = way.scale(ARROW * size)
        for (side in listOf(side(way), side(way).scale(-1.0))) {
            val arm = side.subtract(way.scale(0.8)).scale(ARM * size)
            strip(at.add(edge), arm, edge, DARK.fade(0.55 * fade))
            strip(at, arm, inside, look.color.fade(0.9 * fade))
            strip(at.subtract(inside), arm, edge, DARK.fade(0.55 * fade))
        }
    }

    private fun strip(tip: Vec3, arm: Vec3, back: Vec3, color: Int) {
        val end = tip.add(arm)
        brush.quad(listOf(tip, end, end.subtract(back), tip.subtract(back)), color, look.through)
    }

    /** Near your eyes it is cut in short parts, each paler than the next, so it never hides what is in front of you. */
    private fun faded(from: Vec3, to: Vec3, color: Int, strength: Double, width: Float) {
        val way = to.subtract(from)
        val length = way.length()
        val nearest = brush.eye.subtract(from).dot(way) / (length * length)
        val beside = from.lerp(to, nearest).distanceToSqr(brush.eye)
        val reach = sqrt((plain.clear * plain.clear - beside).coerceAtLeast(0.0)) / length
        val begin = (nearest - reach).coerceIn(0.0, 1.0)
        val finish = (nearest + reach).coerceIn(0.0, 1.0)
        if (begin > 0) brush.line(from, from.lerp(to, begin), color.fade(strength), width, look.through)
        val count = ceil((finish - begin) * length / PART).toInt()
        for (i in 0 until count) {
            val start = from.lerp(to, begin + (finish - begin) * i / count)
            val end = from.lerp(to, begin + (finish - begin) * (i + 1) / count)
            val away = start.lerp(end, 0.5).distanceTo(brush.eye)
            val near = ((away - plain.blind) / (plain.clear - plain.blind)).coerceAtMost(1.0)
            if (near > 0) brush.line(start, end, color.fade(strength * near), width, look.through)
        }
        if (finish < 1) brush.line(from.lerp(to, finish), to, color.fade(strength), width, look.through)
    }

    private fun Int.fade(share: Double) = (this and 0xFFFFFF) or ((share * 255).toInt() shl 24)

    private fun side(way: Vec3) = Vec3(-way.z, 0.0, way.x).normalize()

    private companion object {
        /** Blocks: how fast the bright pieces run, how long they are, and one from the next. */
        const val RUN = 6.0
        const val PIECE = 0.7
        const val APART = 4.0

        /** Blocks: one of the short parts near your eyes. */
        const val PART = 0.2

        /** Blocks above the ground: one that lies on it, and what lies on that. */
        const val FLAT = 0.06
        const val ABOVE = 0.01

        const val USUAL = 7f

        /** Half of the width of a band and what its dark edge adds, and how far a line is thicker near you. */
        const val INSIDE = 0.19
        const val EDGE = 0.08
        const val LINE_EDGE = 6f
        const val NEAR = 10.0

        /** How thick an arrow is, and how far its arms go to the side. */
        const val ARROW = 0.24
        const val ARM = 0.4
        const val DARK = 0
    }
}

/**
 * A line without an edge: how many times the width that is set, and how much of it you see. Nothing of it is nearer to
 * your eyes than [blind] blocks, and from [clear] on it is all there.
 */
private class PlainLine(val wider: Float, val strength: Double, val blind: Double, val clear: Double)

/** You see it at once, also right in front of your feet. */
private val THIN = PlainLine(1.5f, 0.95, 0.3, 0.9)

/** Where a style that lies on the ground goes straight up or down. */
private val STEEP = PlainLine(1f, 0.7, 1.0, 3.0)

/** The line without its first [skip] blocks. */
fun ahead(line: List<Vec3>, skip: Double): List<Vec3> {
    var left = skip
    for (i in 1..line.lastIndex) {
        val length = line[i - 1].distanceTo(line[i])
        if (length > left) return listOf(line[i - 1].lerp(line[i], left / length)) + line.drop(i)
        left -= length
    }
    return emptyList()
}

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
