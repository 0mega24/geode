package dev.omega24.geode.ui

import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.HudPositions
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Where a dragged part is, with the lines that hold it, and where it stands when you let go; null without room. */
class HudTarget(val snap: HudPositions.Snap, val land: ScreenRectangle?)

/**
 * Where the mouse took the parts at [rects], and where all [others] stood then. A column can change while you drag, and
 * makes room for what you drop. Several parts keep their distance to each other. [ofGame] is what the game draws in its
 * usual place, which only gives lines.
 */
class HudGrip(
    val x: Double,
    val y: Double,
    private val rects: List<ScreenRectangle>,
    private val others: List<ScreenRectangle>,
    private val ofGame: List<ScreenRectangle>,
) {
    private val box = box(rects)

    /** Where [size], which you see as [seen] now, goes. Without room for it, it stays as small as it is. */
    fun target(seen: ScreenRectangle, size: ScreenRectangle, drag: Pair<Double, Double>, holds: Holds): HudTarget {
        val window = Minecraft.getInstance().window
        val area = Hud.area(window.guiScaledWidth, window.guiScaledHeight)
        val limit = Hud.limit(window.guiScaledWidth, window.guiScaledHeight)
        val x = within(box.left() + drag.first.toInt(), seen.width(), size.width(), area.right())
        val y = within(box.top() + drag.second.toInt(), seen.height(), size.height(), area.bottom())
        val at = ScreenRectangle(x, y, size.width(), size.height())
        val lines = if (holds.lines) {
            HudPositions.snap(at, others + ofGame, area)
        } else {
            HudPositions
                .Snap(x, y, null, null)
        }
        val snap = if (holds.grid) grid(lines, area) else lines
        val to = ScreenRectangle(snap.x, snap.y, size.width(), size.height())
        val land = to.takeIf { rects.size > 1 && fits(it, limit) }
            ?: HudPositions.beside(to, others, limit)
            ?: HudPositions.beside(to.sized(seen), others, limit)
        return HudTarget(snap, land)
    }

    /** Between the parts of a group there may be another one. */
    private fun fits(to: ScreenRectangle, limit: ScreenRectangle) = limit.encompasses(to) &&
        rects.map { it.moved(to.left() - box.left(), to.top() - box.top()) }.none { others.any(it::overlaps) }

    private fun grid(snap: HudPositions.Snap, area: ScreenRectangle) = HudPositions.Snap(
        if (snap.isHeldX) snap.x else onGrid(snap.x, area.left()),
        if (snap.isHeldY) snap.y else onGrid(snap.y, area.top()),
        snap.lineX,
        snap.lineY,
        snap.gaps,
    )

    private fun onGrid(at: Int, from: Int) = from + ((at - from) / GRID.toFloat()).roundToInt() * GRID

    /** What pulls the parts: the lines of the others, and the grid where no line is near. */
    class Holds(val lines: Boolean, val grid: Boolean)

    companion object {
        /** Pixels of the game between two lines of the grid. */
        const val GRID = 8
    }
}

/** The corner of a part that you pull. It has three sizes, and gets the one that is nearest to the mouse. */
class CornerGrip private constructor(
    private val rect: ScreenRectangle,
    private val isLeft: Boolean,
    private val isTop: Boolean,
) {
    /** For something that had the size [scale] when you took it. */
    fun size(x: Double, y: Double, scale: Float, scales: Map<String, Float>): String {
        val wide = (if (isLeft) rect.right() - x else x - rect.left()) / rect.width()
        val high = (if (isTop) rect.bottom() - y else y - rect.top()) / rect.height()
        val wanted = scale * (wide + high) / 2
        return scales.minBy { abs(it.value - wanted) }.key
    }

    /** With this [size] the corner on the other side stays where it is. */
    fun land(size: ScreenRectangle) = ScreenRectangle(
        if (isLeft) rect.right() - size.width() else rect.left(),
        if (isTop) rect.bottom() - size.height() else rect.top(),
        size.width(),
        size.height(),
    )

    companion object {
        /** The squares of the corners stand around the part, so inside of it you always move it. */
        const val REACH = 5

        fun at(rect: ScreenRectangle, x: Double, y: Double): CornerGrip? {
            val left = x in rect.left() - REACH.toDouble()..rect.left().toDouble()
            val top = y in rect.top() - REACH.toDouble()..rect.top().toDouble()
            val right = x in rect.right().toDouble()..rect.right() + REACH.toDouble()
            val bottom = y in rect.bottom().toDouble()..rect.bottom() + REACH.toDouble()
            if (!(left || right) || !(top || bottom)) return null
            return CornerGrip(rect, left, top)
        }
    }
}

/** What holds all of [rects]. */
fun box(rects: List<ScreenRectangle>): ScreenRectangle {
    val (left, top) = rects.minOf { it.left() } to rects.minOf { it.top() }
    return ScreenRectangle(left, top, rects.maxOf { it.right() } - left, rects.maxOf { it.bottom() } - top)
}

internal fun ScreenRectangle.moved(x: Int, y: Int) = ScreenRectangle(left() + x, top() + y, width(), height())

/**
 * The size of [part] once you put it somewhere. A full column makes it smaller than that, so with the size that it has
 * there, [seen], it would grow away from where you dropped it.
 */
fun placedSize(part: HudPart, seen: ScreenRectangle): ScreenRectangle {
    if (!part.visible) return seen
    val (form, isPlaced) = part.form to part.isPlaced
    part.form = 0
    part.isPlaced = true
    val scale = part.layout.scale(Minecraft.getInstance().window.guiScale)
    val width = ceil(part.fullWidth * scale).toInt()
    val height = ceil(part.fullHeight * scale).toInt()
    part.form = form
    part.isPlaced = isPlaced
    return ScreenRectangle(seen.left(), seen.top(), width, height)
}

/** Where something starts that you hold at [at]: when it ends before [end] as [seen], it does so with its own [size]. */
private fun within(at: Int, seen: Int, size: Int, end: Int) = if (at + seen <= end) minOf(at, end - size) else at

internal fun ScreenRectangle.sized(other: ScreenRectangle) =
    ScreenRectangle(left(), top(), other.width(), other.height())
