package dev.omega24.geode.ui.kit

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Room
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.Clickable
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.util.ARGB
import kotlin.math.roundToInt

/** What stands at the left of a page. */
class Rail(val back: Press? = null, val pages: List<Press> = emptyList(), val buttons: List<Press> = emptyList())

/**
 * A page in the middle of the screen: [rail], a card with [content], and [side] on a card of its own. The card is as
 * wide as its content asks for, within [widths] in pixels of the game. Without room all of it gets smaller first; then
 * the side goes below the content, and what is too high for the screen scrolls.
 *
 * It is laid out once, and again when the window or the look changes or after [renew].
 */
class Page(
    private val rail: Rail = Rail(),
    private val widths: IntRange = 120..260,
    private val side: (Pieces.() -> Box)? = null,
    private val content: Pieces.() -> Box,
) {
    /** All in pixels of the screen. [still] does not scroll, and [moving] is seen through [view]. */
    private class Whole(val unit: Int, val still: List<Mark>, val moving: Laid, val view: ScreenRectangle) {
        val most get() = maxOf(0, moving.low - view.height())
    }

    private data class For(val width: Int, val height: Int, val guiScale: Int, val hasStrip: Boolean, val look: Int)

    private var laidFor: For? = null
    private var whole: Whole? = null
    private var from = 0

    /** What the mouse is on. */
    var pointed: Touch? = null
        private set

    /** The page has something new to say. It stays where you scrolled it. */
    fun renew() {
        whole = null
    }

    fun wheel(by: Double) {
        from -= (by * NOTCH * (whole?.unit ?: 1)).toInt()
    }

    fun draw(canvas: Canvas, clicks: Clickable) {
        val (width, height) = canvas.graphics.guiWidth() to canvas.graphics.guiHeight()
        val now = For(width, height, canvas.guiScale, Hud.hasStrip, Style.version)
        val whole = whole?.takeIf { laidFor == now } ?: lay(canvas, now).also {
            whole = it
            laidFor = now
        }
        from = from.coerceIn(0, whole.most)
        pointed = null
        canvas.at(0f, 0f, 1f / canvas.guiScale) { canvas.show(whole, clicks) }
        pointed?.tip?.show(canvas.graphics, clicks.mouseX, clicks.mouseY)
    }

    private fun Canvas.show(whole: Whole, clicks: Clickable) {
        val view = whole.view
        val moved = whole.moving.moved(view.left(), view.top() - from).marks
        whole.still.forEach { touch(it, clicks, null) }
        if (whole.most == 0) return moved.forEach { touch(it, clicks, view) }
        val edge = Space.NEAR * whole.unit
        graphics.enableScissor(view.left() - edge, view.top(), view.right() + edge, view.bottom())
        for (mark in moved) if (mark.bottom > view.top() && mark.y < view.bottom()) touch(mark, clicks, view)
        graphics.disableScissor()
        fades(view, FADE * whole.unit, from > 0, from < whole.most, Theme.ground)
        val x = view.right() + (Space.EDGE - 1) * whole.unit / 2
        scrollBar(x, view.top(), view.height(), whole.moving.low, from, whole.unit)
    }

    /** Draws [mark] and notes where it takes a click: only there where it is seen, which is in [view]. */
    private fun Canvas.touch(mark: Mark, clicks: Clickable, view: ScreenRectangle?) {
        val touch = mark.what as? Touch ?: return draw(mark)
        val top = maxOf(mark.y, view?.top() ?: mark.y)
        val bottom = minOf(mark.bottom, view?.bottom() ?: mark.bottom)
        val (x, y) = mark.x.floorDiv(guiScale) to top.floorDiv(guiScale)
        val (width, height) = (mark.x + mark.width).ceilDiv(guiScale) - x to bottom.ceilDiv(guiScale) - y
        touch.isLit = (touch.click != null || touch.tip != null) && clicks.over(x, y, width, height)
        if (touch.isLit) pointed = touch
        touch.click?.let { clicks.spot(x, y, width, height, it) }
        draw(mark)
    }

    private fun Int.ceilDiv(by: Int) = -(-this).floorDiv(by)

    /** The first way in which all of it has room; the last one may still be too high, and then it scrolls. */
    private fun lay(canvas: Canvas, now: For): Whole {
        val small = (Room.small(1f, now.guiScale) * now.guiScale).roundToInt()
        val ways = listOf(now.guiScale to true, small to true, small to false).map { (unit, isBeside) ->
            lay(canvas, now, unit, isBeside && side != null)
        }
        return ways.firstOrNull { (whole, fits) -> fits && whole.most == 0 }?.first ?: ways.last().first
    }

    private fun lay(canvas: Canvas, now: For, unit: Int, isBeside: Boolean): Pair<Whole, Boolean> {
        val tiny = (Room.small(1f, now.guiScale) * now.guiScale).roundToInt()
        val pieces = Pieces(canvas.font.splitter, unit, minOf(unit, tiny))
        val area = Hud.limit(now.width, now.height)
        val margin = Space.APART * now.guiScale
        val room = area.width() * now.guiScale - 2 * margin
        val high = area.height() * now.guiScale - 2 * margin
        val edge = Space.EDGE * unit
        val gap = Space.APART * unit
        val left = with(rail) { pieces.rail(back, pages, buttons, high) }.takeIf { !rail.isEmpty }?.lay(room)
        val before = left?.let { it.width + gap } ?: 0
        val about = side?.invoke(pieces)
        val right = about?.takeIf { isBeside }?.let { pieces.card(it).run { lay(minOf(need, SIDE * unit)) } }
        val after = right?.let { it.width + gap } ?: 0
        val main = pieces.content().let { if (about != null && !isBeside) pieces.groups(it, about) else it }
        val wish = (main.need + 2 * edge).coerceIn(widths.first * unit, widths.last * unit)
        val wide = minOf(wish, room - before - after) / unit * unit
        val laid = main.lay(wide - 2 * edge)
        val tall = minOf(laid.low + 2 * edge, high)
        val all = maxOf(tall, left?.height ?: 0, right?.height ?: 0)
        // On whole pixels of the game, or the light of the mouse would lie beside its slot.
        val x = (margin + (room - before - wide - after) / 2 + before) / unit * unit
        val y = (margin + (high - all) / 2) / unit * unit
        val still = pieces.ground(wide, tall, emptyList()).moved(x, y).marks +
            left?.moved(x - before, y)?.marks.orEmpty() +
            right?.moved(x + wide + gap, y)?.marks.orEmpty()
        val view = ScreenRectangle(x + edge, y + edge, wide - 2 * edge, tall - 2 * edge)
        val fits = wide >= minOf(wish, LEAST * unit) && all <= high
        return Whole(unit, still, laid, view) to fits
    }

    private val Rail.isEmpty get() = back == null && pages.isEmpty() && buttons.isEmpty()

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
