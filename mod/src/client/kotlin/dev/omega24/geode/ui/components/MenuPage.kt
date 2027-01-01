package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudSpace
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.around
import dev.omega24.geode.hud.clip
import dev.omega24.geode.hud.window
import dev.omega24.geode.ui.Clickable
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.util.ARGB
import kotlin.math.roundToInt

/** What stands at the left of a page. */
class Rail(
    val back: PageButton? = null,
    val pages: List<PageButton> = emptyList(),
    val buttons: List<PageButton> = emptyList(),
    /** Whether its pages have their names beside them, where there is room for that. */
    val hasNames: Boolean = false,
    /** Its first place stays free for the button to the menu of the server. */
    val hasSpare: Boolean = false,
)

/** How a page takes its room. */
class PageFit(
    /** Always as high as the window lets it be, so nothing moves away from the mouse when something opens. */
    val isFull: Boolean = false,
    /**
     * A page with the slots of the game is never drawn smaller; without room its side goes. It stands as if it was so
     * many pixels high, so no slot moves up or down when a part of it folds.
     */
    val fixed: Int? = null,
    /** Without it the content brings its own. */
    val hasGround: Boolean = true,
    /** In pixels of the game. What is higher scrolls. */
    val most: Int? = null,
) {
    internal fun edge(unit: Int) = if (hasGround) Space.EDGE * unit else 0

    /** As much of [room] as it may be high. */
    internal fun within(room: Int, unit: Int) = minOf(room, most?.times(unit) ?: room)

    /** How high it stands in the window, with [all] of its cards. */
    internal fun high(all: Int, unit: Int) = fixed?.times(unit) ?: all
}

/** What stays while the rest of the card scrolls: [top] above it and [foot] below it. */
class StillParts(val top: (StyledComponents.() -> Box)? = null, val foot: (StyledComponents.() -> Box)? = null)

/**
 * A page in the middle of the screen: [rail], a card with [content], and [side] on a card of its own. The card is as
 * wide as its content asks for, within [widths] in pixels of the game. Without room all of it gets smaller first; then
 * the side goes below the content, and what is too high for the screen scrolls.
 *
 * It is laid out once, and again when the window or the look changes or after [renew].
 */
class MenuPage(
    private val rail: Rail = Rail(),
    private val widths: IntRange = 120..260,
    private val side: (StyledComponents.() -> Box)? = null,
    private val still: StillParts = StillParts(),
    private val fit: PageFit = PageFit(),
    private val content: StyledComponents.() -> Box,
) {
    /** All in pixels of the screen. [still] does not scroll, and [moving] is seen through [view]. */
    private class Whole(
        val unit: Int,
        val still: List<Mark>,
        val moving: FinishedLayout,
        val view: ScreenRectangle,
        val card: ScreenRectangle,
        val hasSide: Boolean,
    ) {
        val most get() = maxOf(0, moving.low - view.height())

        private var last = -1 to emptyList<Mark>()

        /** What scrolls, when you are [from] pixels down. It is asked for in each picture, and changes with the wheel. */
        fun moved(from: Int): List<Mark> {
            if (last.first != from) last = from to moving.moved(view.left(), view.top() - from).marks
            return last.second
        }
    }

    private data class For(val width: Int, val height: Int, val guiScale: Int, val hasStrip: Boolean, val look: Int)

    private var laidFor: For? = null
    private var whole: Whole? = null
    private var from = 0
    private val scale get() = laidFor?.guiScale ?: 1

    /** What the mouse is on. */
    var pointed: Touch? = null
        private set

    /** The page has something new to say. It stays where you scrolled it. */
    fun renew() {
        whole = null
    }

    /** The page is about something else now, so it begins at its top. */
    fun restart() {
        from = 0
        renew()
    }

    /** True when it moved. */
    fun wheel(by: Double): Boolean {
        val (old, whole) = from to (whole ?: return false)
        from = (from - (by * NOTCH * whole.unit).toInt()).coerceIn(0, whole.most)
        return from != old
    }

    /** Scrolls until [top] to [bottom] of the window is seen, in pixels of the game. */
    private fun show(top: Int, bottom: Int) {
        val whole = whole ?: return
        val by = maxOf(bottom * scale - whole.view.bottom(), 0) + minOf(top * scale - whole.view.top(), 0)
        from = (from + by).coerceIn(0, whole.most)
    }

    /** Stays as far down as [other] was, which this one comes in place of. */
    fun follow(other: MenuPage) {
        from = other.from
    }

    /** Where the card is, in pixels of the game. */
    val card get() = whole?.card?.inGame() ?: ScreenRectangle.empty()

    /** Where the page begins at the left, with its rail. */
    val left get() = whole?.still?.minOfOrNull { it.x }?.floorDiv(scale) ?: 0

    /** Where it ends at the right, with its side. */
    val right get() = whole?.still?.maxOfOrNull { it.x + it.width }?.ceilDiv(scale) ?: 0

    /** The place that the rail leaves free. */
    val spare get() = whole?.still?.firstOrNull { it.what === SPARE }?.let { seen(it, null)?.inGame() }

    /** Where the slots of the open menu are that can be seen now. */
    val slots: Map<Int, ScreenRectangle> get() = whole
        ?.let { whole ->
            (whole.still.map { it to null } + whole.moved(from).map { it to whole.view })
                .mapNotNull { (mark, view) ->
                    val slot = (mark.what as? Touch)?.press?.slot ?: return@mapNotNull null
                    seen(mark, view)?.let { slot to it.inGame() }
                }.toMap()
        }.orEmpty()

    /** Where you see the world as without a page. */
    val hole get() = whole?.let(::hole)?.inGame()

    private fun hole(whole: Whole) =
        whole.moved(from).firstOrNull { it.what is Window }?.let { seen(it, whole.view) }

    private fun seen(mark: Mark, view: ScreenRectangle?): ScreenRectangle? {
        val all = ScreenRectangle(mark.x, mark.y, mark.width, mark.height)
        if (view == null) return all
        return all.intersection(ScreenRectangle(all.left(), view.top(), all.width(), view.height()))
    }

    private fun ScreenRectangle.inGame(): ScreenRectangle {
        val (x, y) = left().floorDiv(scale) to top().floorDiv(scale)
        return ScreenRectangle(x, y, right().ceilDiv(scale) - x, bottom().ceilDiv(scale) - y)
    }

    /** Lays it out for this window. False when it is laid out for that already. */
    fun arrange(font: Font, width: Int, height: Int, guiScale: Int): Boolean {
        val now = For(width, height, guiScale, Hud.hasStrip, Style.version)
        if (whole != null && laidFor == now) return false
        val new = lay(font, now)
        whole = new
        laidFor = now
        new.moving.marks
            .firstOrNull { (it.what as? Touch)?.isWanted == true }
            ?.let { from = it.y - FADE * new.unit }
        from = from.coerceIn(0, new.most)
        return true
    }

    fun draw(canvas: Canvas, clicks: Clickable) {
        arrange(canvas.font, canvas.graphics.guiWidth(), canvas.graphics.guiHeight(), canvas.guiScale)
        val whole = whole ?: return
        pointed = null
        canvas.show(whole, clicks)
        canvas.live(whole, clicks)
        pointed?.press?.tip?.show(canvas.graphics, clicks.mouseX, clicks.mouseY, card)
    }

    /** What lives in the window. It counts in pixels of the game. */
    private fun Canvas.live(whole: Whole, clicks: Clickable) {
        val mark = whole.moved(from).firstOrNull { it.what is Window } ?: return
        val hole = hole?.takeIf { it.height() > 0 } ?: return
        window(hole)
        val all = ScreenRectangle(mark.x, mark.y, mark.width, mark.height).inGame()
        graphics.clip(hole) { (mark.what as Window).show(graphics, all, clicks.mouseX, clicks.mouseY) }
    }

    private fun Canvas.show(whole: Whole, clicks: Clickable) {
        val moved = whole.moved(from)
        val hole = hole
        whole.still.forEach { touch(it, clicks, null, hole) }
        if (whole.most == 0) return moved.forEach { touch(it, clicks, whole.view, hole) }
        val view = whole.view
        val seen = view.inGame()
        val wide = ScreenRectangle(seen.left() - Space.NEAR, seen.top(), seen.width() + 2 * Space.NEAR, seen.height())
        graphics.clip(wide) {
            for (mark in moved) if (mark.bottom > view.top() && mark.y < view.bottom()) touch(mark, clicks, view, hole)
        }
        inPixels {
            fades(view, FADE * whole.unit, from > 0, from < whole.most, Theme.ground)
            val x = view.right() + Space.NEAR * whole.unit
            scrollBar(x, view.top(), view.height(), whole.moving.low, from, whole.unit)
        }
    }

    /**
     * Draws [mark] and notes where it takes a click: only there where it is seen, which is in [view]. What is cut out for
     * the [hole] is cut in pixels of the game: any smaller, and the pieces round to rows that are missing between them.
     */
    private fun Canvas.touch(mark: Mark, clicks: Clickable, view: ScreenRectangle?, hole: ScreenRectangle?) {
        val at = seen(mark, view)?.inGame() ?: return
        (mark.what as? Touch)?.let { touch ->
            touch.isLit = touch.isAlive && clicks.over(at.left(), at.top(), at.width(), at.height())
            if (touch.isLit) pointed = touch
            touch.press.click?.let { clicks.spot(at.left(), at.top(), at.width(), at.height(), it) }
        }
        (mark.what as? Controls)?.let { controls ->
            val unit = mark.scale / guiScale
            val (x, y) = mark.x.toFloat() / guiScale to mark.y.toFloat() / guiScale
            val inside = ScaledClicks(clicks, at, x, y, unit, ::show)
            return at(x, y, unit) { controls.show(this, inside) }
        }
        graphics.around(hole?.takeIf { it.overlaps(at) }) { inPixels { draw(mark) } }
    }

    private fun Canvas.inPixels(draw: () -> Unit) = at(0f, 0f, 1f / guiScale, draw)

    private fun Int.ceilDiv(by: Int) = -(-this).floorDiv(by)

    /**
     * The first way in which all of it has room. Without one it scrolls, and what stands at the side stays in sight, if
     * there is room for it.
     */
    private fun lay(font: Font, now: For): Whole {
        val small = (HudSpace.small(1f, now.guiScale) * now.guiScale).roundToInt()
        val sizes = if (fit.fixed == null) listOf(true, false).map { small to it } else listOf(now.guiScale to false)
        val ways = (listOf(now.guiScale to true) + sizes).flatMap { (unit, isBeside) ->
            listOfNotNull(true.takeIf { rail.hasNames }, false).map { hasNames ->
                lay(font, now, unit, isBeside && side != null, hasNames)
            }
        }
        val good = ways.filter { it.second }.map { it.first }
        return good.firstOrNull { fit.isFull || it.most == 0 } ?: good.lastOrNull { it.hasSide } ?: ways.last().first
    }

    private fun lay(font: Font, now: For, unit: Int, isBeside: Boolean, hasNames: Boolean): Pair<Whole, Boolean> {
        val tiny = (HudSpace.small(1f, now.guiScale) * now.guiScale).roundToInt()
        val pieces = StyledComponents(font.splitter, unit, minOf(unit, tiny))
        val area = Hud.limit(now.width, now.height)
        val margin = Space.APART * now.guiScale
        val room = area.width() * now.guiScale - 2 * margin
        val high = area.height() * now.guiScale - 2 * margin
        val edge = fit.edge(unit)
        val gap = Space.APART * unit
        val left = rail.takeIf { !it.isEmpty }?.let { pieces.rail(it, high, hasNames).lay(room) }
        val before = left.with(gap)
        val about = side?.invoke(pieces)
        val right = about?.takeIf { isBeside }?.let { pieces.card(it).run { lay(minOf(need, SIDE * unit)) } }
        val after = right.with(gap)
        val most = minOf(room - before - after, widths.last * unit) - 2 * edge
        val content = pieces.content().within(most)
        val main = if (about != null && !isBeside && fit.fixed == null) pieces.groups(content, about) else content
        val (head, foot) = listOf(still.top, still.foot).map { it?.invoke(pieces) }
        val need = maxOf(main.need, head?.need ?: 0, foot?.need ?: 0)
        val wish = ((need + unit - 1) / unit * unit + 2 * edge).coerceIn(widths.first * unit, widths.last * unit)
        val wide = minOf(wish, room - before - after) / unit * unit
        val above = head?.lay(wide - 2 * edge)
        val below = foot?.lay(wide - 2 * edge)
        val under = above.high(gap)
        val around = under + below.high(gap) + 2 * edge
        val highest = fit.within(high, unit)
        pieces.high = highest - around
        val laid = main.lay(wide - 2 * edge)
        val tall = if (fit.isFull) highest else minOf(laid.low + around, highest)
        val all = maxOf(tall, left?.height ?: 0, right?.height ?: 0)
        // On whole pixels of the game, or the light of the mouse would lie beside its slot.
        val x = (margin + (room - before - wide - after) / 2 + before) / unit * unit
        val y = (margin + (high - fit.high(all, unit)) / 2) / unit * unit
        val ground = pieces
            .ground(wide, tall, emptyList())
            .takeIf { fit.hasGround }
            .at(x, y)
        val still = ground +
            above.at(x + edge, y + edge) +
            below.at(x + edge, y + tall - edge - below.high(0)) +
            left.at(x - before, y) +
            right.at(x + wide + gap, y)
        val view = ScreenRectangle(x + edge, y + edge + under, wide - 2 * edge, tall - around)
        val fits = wide >= minOf(wish, maxOf(LEAST * unit, main.least + 2 * edge)) && all <= high
        return Whole(unit, still, laid, view, ScreenRectangle(x, y, wide, tall), right != null) to fits
    }

    /** The room that it takes beside the card. */
    private fun FinishedLayout?.with(gap: Int) = if (this == null) 0 else width + gap

    /** The same above or below what scrolls. */
    private fun FinishedLayout?.high(gap: Int) = if (this == null) 0 else low + gap

    private fun FinishedLayout?.at(x: Int, y: Int) = this?.moved(x, y)?.marks.orEmpty()

    private val Rail.isEmpty get() = back == null && pages.isEmpty() && buttons.isEmpty() && !hasSpare

    private companion object {
        /** The widest that a side gets, and the narrowest card that is worth having one beside it. */
        const val SIDE = 140
        const val LEAST = 160
        const val NOTCH = 20
        const val FADE = 10
    }
}

/** Where a text is cut off it goes into the [ground]. */
fun Canvas.fades(view: ScreenRectangle, high: Int, isAbove: Boolean, isBelow: Boolean, ground: Int) {
    val (left, right) = view.left() to view.right()
    val none = ARGB.color(0, ground)
    if (isAbove) graphics.fillGradient(left, view.top(), right, view.top() + high, ground, none)
    if (isBelow) graphics.fillGradient(left, view.bottom() - high, right, view.bottom(), none, ground)
}

/** How far down you are: [from] of [content], of which you see [view]. */
fun Canvas.scrollBar(x: Int, top: Int, view: Int, content: Int, from: Int, unit: Int) {
    val long = maxOf(view * view / content, 4 * unit)
    fill(x, top, unit, view, Theme.meter)
    fill(x, top + (view - long) * from / maxOf(1, content - view), unit, long, Theme.accent)
}
