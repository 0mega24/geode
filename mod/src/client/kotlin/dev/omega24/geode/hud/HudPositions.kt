package dev.omega24.geode.hud

import dev.omega24.geode.game.Weight
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Where you put a part: the nearest of nine points of the screen, and how far from it as a share of the screen. So
 * it stays in its corner in another window and at another GUI scale.
 *
 * After HudPlacement and HudAnchor of Noba (nobaboy, zlib licence). Changed: it is one text, it cannot be changed, and
 * it counts from the area where parts of the HUD stand and not from the screen.
 */
data class HudPosition(val side: Side, val level: Side, val x: Double, val y: Double) {
    enum class Side(val across: String, val down: String) {
        START("left", "top"),
        MIDDLE("middle", "middle"),
        END("right", "bottom"),
        ;

        /** Where something of this [size] starts when it is right at this side of [room]. */
        fun start(room: Int, size: Int) = when (this) {
            START -> 0
            MIDDLE -> (room - size) / 2
            END -> room - size
        }
    }

    fun on(area: ScreenRectangle, width: Int, height: Int) = ScreenRectangle(
        area.left() + side.start(area.width(), width) + (x * area.width()).roundToInt(),
        area.top() + level.start(area.height(), height) + (y * area.height()).roundToInt(),
        width,
        height,
    )

    override fun toString() = "${side.across} ${level.down} $x $y"

    companion object {
        fun of(rect: ScreenRectangle, area: ScreenRectangle) = of(
            rect,
            area,
            nearest(rect.left() - area.left(), rect.width(), area.width()),
            nearest(rect.top() - area.top(), rect.height(), area.height()),
        )

        /** The same place, from the point that you chose. */
        fun of(rect: ScreenRectangle, area: ScreenRectangle, side: Side, level: Side) = HudPosition(
            side,
            level,
            share(rect.left() - area.left() - side.start(area.width(), rect.width()), area.width()),
            share(rect.top() - area.top() - level.start(area.height(), rect.height()), area.height()),
        )

        private fun nearest(at: Int, size: Int, room: Int) =
            Side.entries.minBy { abs(at - it.start(room, size)) }

        /** Finer than a pixel of the largest screen. */
        fun share(pixels: Int, room: Int) =
            ((pixels * FINE / room.coerceAtLeast(1)).roundToInt() / FINE).coerceIn(-1.0, 1.0)

        /** Null for a text that is no place. */
        fun read(text: String): HudPosition? {
            val words = text.split(' ')
            if (words.size != 4) return null
            return HudPosition(
                Side.entries.firstOrNull { it.across == words[0] } ?: return null,
                Side.entries.firstOrNull { it.down == words[1] } ?: return null,
                words[2].toDoubleOrNull()?.takeIf { abs(it) <= 1 } ?: return null,
                words[3].toDoubleOrNull()?.takeIf { abs(it) <= 1 } ?: return null,
            )
        }

        private const val FINE = 100_000.0
    }
}

/** Finds room for parts, so that none is on another one or outside of the screen. */
object HudPositions {
    const val GAP = Space.APART

    /** How near a line has to be to pull a part, and how near another part has to be to have lines. */
    private const val PULL = 3
    private const val NEAR = 60

    /** A part gets shorter by one line of a card at a time. */
    private const val STEP = CardRow.LINE

    /** What a part that you placed would like to have. It can be made as short as [least]. */
    data class Wish(val place: HudPosition, val width: Int, val height: Int, val least: Int, val weight: Weight)

    /** Where the parts of [wishes] stand; null for one that has to wait for room. */
    fun arrange(wishes: List<Wish>, area: ScreenRectangle, limit: ScreenRectangle): List<ScreenRectangle?> {
        val found = arrayOfNulls<ScreenRectangle>(wishes.size)
        val taken = mutableListOf<ScreenRectangle>()
        for (i in wishes.indices.sortedByDescending { wishes[it].weight }) {
            val wish = wishes[i]
            found[i] = ((wish.height downTo wish.least step STEP) + wish.least).firstNotNullOfOrNull {
                beside(wish.place.on(area, wish.width, it), taken, limit)
            }
            found[i]?.let(taken::add)
        }
        return found.asList()
    }

    /** [want] itself when nothing of [others] is there, or else the nearest place beside them; null without one. */
    fun beside(want: ScreenRectangle, others: List<ScreenRectangle>, limit: ScreenRectangle): ScreenRectangle? {
        val mostX = limit.right() - want.width()
        val mostY = limit.bottom() - want.height()
        if (mostX < limit.left() || mostY < limit.top()) return null
        val x = want.left().coerceIn(limit.left(), mostX)
        val y = want.top().coerceIn(limit.top(), mostY)

        fun at(x: Int, y: Int) = ScreenRectangle(x, y, want.width(), want.height())
        if (others.none(at(x, y)::overlaps)) return at(x, y)
        val allX = others.flatMap { listOf(it.left() - GAP - want.width(), it.right() + GAP) } + x
        val allY = others.flatMap { listOf(it.top() - GAP - want.height(), it.bottom() + GAP) } + y
        return allX
            .filter { it in limit.left()..mostX }
            .flatMap { oneX -> allY.filter { it in limit.top()..mostY }.map { at(oneX, it) } }
            .sortedBy { abs(it.left() - x) + abs(it.top() - y) }
            .firstOrNull { others.none(it::overlaps) }
    }

    /**
     * Where a part of a column goes that would like to be at [want]: past what is in [taken], or made shorter down to
     * [least] when it fits nowhere as it is. The column goes on between [from] and [to].
     */
    fun clear(
        want: ScreenRectangle,
        isUpward: Boolean,
        from: Int,
        to: Int,
        least: Int,
        taken: List<ScreenRectangle>,
    ): ScreenRectangle? {
        val across = taken
            .filter { it.left() < want.right() && it.right() > want.left() && it.bottom() > from && it.top() < to }
            .sortedBy { if (isUpward) -it.bottom() else it.top() }
        var edge = if (isUpward) to else from
        val gaps = across.mapTo(mutableListOf()) {
            if (isUpward) {
                (it.bottom() to edge).also { _ -> edge = minOf(edge, it.top() - GAP) }
            } else {
                (edge to it.top()).also { _ -> edge = maxOf(edge, it.bottom() + GAP) }
            }
        }
        gaps += if (isUpward) from to edge else edge to to
        val (top, bottom) = gaps.firstOrNull { (top, bottom) -> bottom - top >= want.height() }
            ?: gaps.firstOrNull { (top, bottom) -> bottom - top >= least }
            ?: return null
        val height = minOf(want.height(), bottom - top)
        return ScreenRectangle(want.left(), if (isUpward) bottom - height else top, want.width(), height)
    }

    /**
     * The lowest room between [from] and [to] that is at least [enough] high, or else the highest one. [taken] is what
     * stands there, each from its top to its bottom.
     */
    fun room(from: Int, to: Int, enough: Int, taken: List<Pair<Int, Int>>): Pair<Int, Int> {
        var edge = to
        val rooms = taken.sortedByDescending { it.second }.map { (top, bottom) ->
            (bottom to edge).also { edge = minOf(edge, top) }
        } + (from to edge)
        return rooms.firstOrNull { (top, bottom) -> bottom - top >= enough } ?: rooms.maxBy { it.second - it.first }
    }

    /** Where it goes from near a line, and those lines; null where there is none. */
    class Snap(val x: Int, val y: Int, val lineX: Int?, val lineY: Int?, val gaps: List<EqualGap> = emptyList()) {
        val isHeldX get() = lineX != null || gaps.any { it.isAcross }
        val isHeldY get() = lineY != null || gaps.any { !it.isAcross }
    }

    /** One of two gaps of the same size, [from] here [to] there, across the screen or down; [at] on the other way. */
    data class EqualGap(val isAcross: Boolean, val from: Int, val to: Int, val at: Int)

    /** Where the gap to the neighbour is as wide as another one in this row, and both of them. */
    private class Even(val at: Int, val gaps: List<IntRange>)

    /** To the edges and the middle of [area], and to the edges of the parts nearby, or a gap away from them. */
    fun snap(rect: ScreenRectangle, others: List<ScreenRectangle>, area: ScreenRectangle): Snap {
        val near = others.filter {
            it.left() - rect.right() < NEAR && rect.left() - it.right() < NEAR &&
                it.top() - rect.bottom() < NEAR && rect.top() - it.bottom() < NEAR
        }
        val (x, lineX) =
            pull(rect.left(), rect.width(), area.left(), area.right(), near.map { it.left() to it.right() })
        val (y, lineY) =
            pull(rect.top(), rect.height(), area.top(), area.bottom(), near.map { it.top() to it.bottom() })
        val rows = others.filter { it.top() < rect.bottom() && it.bottom() > rect.top() }
        val columns = others.filter { it.left() < rect.right() && it.right() > rect.left() }
        val across = even(rect.left(), rect.width(), rows.map { it.left()..it.right() })
            ?.takeIf { lineX == null || abs(it.at - rect.left()) < abs(x - rect.left()) }
        val down = even(rect.top(), rect.height(), columns.map { it.top()..it.bottom() })
            ?.takeIf { lineY == null || abs(it.at - rect.top()) < abs(y - rect.top()) }
        val (left, top) = (across?.at ?: x) to (down?.at ?: y)
        return Snap(
            left,
            top,
            if (across == null) lineX else null,
            if (down == null) lineY else null,
            across?.gaps.orEmpty().map { EqualGap(true, it.first, it.last, top + rect.height() / 2) } +
                down?.gaps.orEmpty().map { EqualGap(false, it.first, it.last, left + rect.width() / 2) },
        )
    }

    /** For something of this [size] near [at], between two others or behind the second one of them. */
    private fun even(at: Int, size: Int, others: List<IntRange>): Even? = others
        .sortedBy { it.first }
        .zipWithNext()
        .flatMap { (one, two) ->
            val gap = two.first - one.last
            if (gap <= 0) return@flatMap emptyList()
            val half = (gap - size) / 2
            listOfNotNull(
                Even(one.last + half, listOf(one.last..one.last + half, two.first - half..two.first))
                    .takeIf { half > 0 && (gap - size) % 2 == 0 },
                Even(two.last + gap, listOf(one.last..two.first, two.last..two.last + gap)),
                Even(one.first - gap - size, listOf(one.first - gap..one.first, one.last..two.first)),
            )
        }.minByOrNull { abs(it.at - at) }
        ?.takeIf { abs(it.at - at) <= PULL }

    private fun pull(at: Int, size: Int, from: Int, to: Int, others: List<Pair<Int, Int>>): Pair<Int, Int?> {
        val lines = mutableListOf(
            from to from,
            to - size to to,
            from + (to - from - size) / 2 to (from + to) / 2,
        )
        for ((start, end) in others) {
            lines += start to start
            lines += end - size to end
            lines += end + GAP to end
            lines += start - GAP - size to start
        }
        return lines.minBy { abs(it.first - at) }.takeIf { abs(it.first - at) <= PULL } ?: (at to null)
    }
}
