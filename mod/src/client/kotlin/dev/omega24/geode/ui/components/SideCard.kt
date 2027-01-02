package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Space
import net.minecraft.client.gui.navigation.ScreenRectangle

/** What stays while the rest of the card scrolls: [top] above it and [foot] below it. */
class StillParts(val top: (StyledComponents.() -> Box)? = null, val foot: (StyledComponents.() -> Box)? = null)

/** A card beside a page, [widths] in pixels of the game. With [isFull] it is as high as it can be, and scrolls. */
class SideCard(
    val widths: IntRange = 0..140,
    val still: StillParts = StillParts(),
    val isFull: Boolean = false,
    /** Without it the content stands beside the page as it is. */
    val hasGround: Boolean = true,
    val content: StyledComponents.() -> Box,
) {
    /** All of it in a column, for a window that has no room for the card. */
    internal fun parts(pieces: StyledComponents) =
        listOfNotNull(still.top?.invoke(pieces), pieces.content(), still.foot?.invoke(pieces))
}

/** What stands beside a page. */
class Sides(val left: SideCard? = null, val right: SideCard? = null)

/** How far down you are, in pixels of the screen. It stays when the card is laid out again. */
internal class Scroll(var from: Int = 0)

/** A card before its place is known: [content] with the [still] parts around it, [edge] away from where it ends. */
internal class CardParts(
    private val pieces: StyledComponents,
    still: StillParts,
    private val content: Box,
    private val edge: Int,
) {
    private val head = still.top?.invoke(pieces)
    private val foot = still.foot?.invoke(pieces)
    val need = maxOf(content.need, head?.need ?: 0, foot?.need ?: 0) + 2 * edge

    /** A little room that is left over goes below the foot, or it would look like a wrong gap. */
    fun lay(wide: Int, highest: Int, isFull: Boolean, scroll: Scroll): LaidCard {
        val gap = Space.APART * pieces.unit
        val inside = wide - 2 * edge
        val (above, below) = head?.lay(inside) to foot?.lay(inside)
        val under = if (above == null) 0 else above.low + gap
        val around = under + (if (below == null) 0 else below.low + gap) + 2 * edge
        pieces.high = highest - around
        val moving = content.lay(inside)
        val tall = if (isFull) highest else minOf(moving.low + around, highest)
        val ground = pieces.ground(wide, tall, emptyList()).takeIf { edge > 0 }
        val view = ScreenRectangle(edge, edge + under, inside, tall - around)
        val rest = (view.height() - moving.low).takeIf { it in 0..2 * Space.EDGE * pieces.unit } ?: 0
        val still = listOfNotNull(ground, above?.moved(edge, edge), below?.moved(edge, tall - edge - below.low - rest))
        return LaidCard(ScreenRectangle(0, 0, wide, tall), still.flatMap { it.marks }, moving, view, scroll)
    }
}

/** A card in its place, in pixels of the screen. [still] does not scroll, and [moving] is seen through [view]. */
internal class LaidCard(
    val at: ScreenRectangle,
    val still: List<Mark>,
    val moving: FinishedLayout,
    val view: ScreenRectangle,
    private val scroll: Scroll,
) {
    val most get() = maxOf(0, moving.low - view.height())
    val from get() = scroll.from

    private var last = -1 to emptyList<Mark>()

    /** What scrolls, from where you are. It is asked for in each picture, and changes with the wheel. */
    fun moved(): List<Mark> {
        if (last.first != from) last = from to moving.moved(view.left(), view.top() - from).marks
        return last.second
    }

    /** True when it moved. */
    fun go(to: Int): Boolean {
        val old = from
        scroll.from = to.coerceIn(0, most)
        return from != old
    }

    /** Scrolls until [top] to [bottom] is seen. */
    fun show(top: Int, bottom: Int) = go(from + maxOf(bottom - view.bottom(), 0) + minOf(top - view.top(), 0))

    fun moved(x: Int, y: Int) =
        LaidCard(at.moved(x, y), still.map { it.moved(x, y) }, moving, view.moved(x, y), scroll)

    private fun ScreenRectangle.moved(x: Int, y: Int) = ScreenRectangle(left() + x, top() + y, width(), height())
}
