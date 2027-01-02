package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.BesidePage
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudSpace
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.TallTooltip
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.around
import dev.omega24.geode.hud.clip
import dev.omega24.geode.hud.window
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.navigation.ScreenPosition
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
    /**
     * The widths are those of the card with its rail, in pixels of the game also where it is drawn smaller, and only the
     * window says how large the letters are. So pages of one screen stand in one place, whatever is on them.
     */
    val isSteady: Boolean = false,
) {
    internal fun edge(unit: Int) = if (hasGround) Space.EDGE * unit else 0

    /** How wide a card must be that wants [wish], and that says less than it should with less than [need]. */
    internal fun least(wish: Int, need: Int, unit: Int) =
        if (isSteady) STEADY * unit else minOf(wish, maxOf(LEAST * unit, need))

    /** As much of [room] as it may be high. */
    internal fun within(room: Int, unit: Int) = minOf(room, most?.times(unit) ?: room)

    /** How high it stands in the window, with [all] of its cards. */
    internal fun high(all: Int, unit: Int) = fixed?.times(unit) ?: all

    private companion object {
        /** The narrowest card that is worth having one beside it. */
        const val LEAST = 160

        /** The same for a page that stands in one place: its lines have room in it. */
        const val STEADY = 340
    }
}

/**
 * A page in the middle of the screen: [rail], a card with [content], and [sides] on cards of their own. The card is as
 * wide as its content asks for, within [widths] in pixels of the game. Without room all of it gets smaller first; then
 * the sides go above and below the content, and what is too high for the screen scrolls.
 *
 * It is laid out once, and again when the window or the look changes or after [renew].
 */
class MenuPage(
    private val rail: Rail = Rail(),
    private val widths: IntRange = 120..260,
    private val sides: Sides = Sides(),
    private val still: StillParts = StillParts(),
    private val fit: PageFit = PageFit(),
    private val content: StyledComponents.() -> Box,
) {
    /** All in pixels of the screen: the [rail], the [main] card and those at its sides. */
    private class Whole(val unit: Int, val rail: List<Mark>, val main: LaidCard, val sides: List<LaidCard>) {
        val cards = sides + main
        val still = rail + cards.flatMap { it.still }
    }

    private data class For(val width: Int, val height: Int, val guiScale: Int, val hasStrip: Boolean, val look: Int)

    private var laidFor: For? = null
    private var whole: Whole? = null

    /** Of the main card, and of those at its left and right. */
    private val scrolls = List(3) { Scroll() }
    private var mouse = ScreenPosition(0, 0)
    private val hasSides = sides.left != null || sides.right != null
    private val scale get() = laidFor?.guiScale ?: 1

    /** What the mouse is on, and where that is in pixels of the game. */
    var pointed: Touch? = null
        private set
    private var pointedAt = ScreenRectangle.empty()
    private val isOnRail get() = pointed != null && whole?.rail.orEmpty().any { it.what === pointed }

    /** Where the tooltip of a button of the rail stands while the mouse is on one. */
    val besideRail get() = if (isOnRail) BesidePage.ofRail(pointedAt) else null

    /** The page has something new to say. It stays where you scrolled it. */
    fun renew() {
        whole = null
    }

    /** The page is about something else now, so it begins at its top. */
    fun restart() {
        scrolls.forEach { it.from = 0 }
        renew()
    }

    /** Moves the card under the mouse, or the main one when that has nothing to scroll. True when it moved. */
    fun wheel(by: Double): Boolean {
        val whole = whole ?: return false
        val card = whole.sides.firstOrNull { it.most > 0 && it.at.inGame().containsPoint(mouse.x, mouse.y) }
        return (card ?: whole.main).run { go(from - (by * NOTCH * whole.unit).toInt()) }
    }

    /** Stays as far down as [other] was, which this one comes in place of. */
    fun follow(other: MenuPage) {
        for ((mine, old) in scrolls.zip(other.scrolls)) mine.from = old.from
    }

    /** Where the card is, in pixels of the game. */
    val card get() = whole?.main?.at?.inGame() ?: ScreenRectangle.empty()

    /** Where all of it is, with its rail and its sides. */
    val place get() = ScreenRectangle(left, card.top(), right - left, card.height())

    /** Where the page begins at the left, with its rail. */
    val left get() = whole?.still?.minOfOrNull { it.x }?.floorDiv(scale) ?: 0

    /** Where it ends at the right, with its side. */
    val right get() = whole?.still?.maxOfOrNull { it.x + it.width }?.ceilDiv(scale) ?: 0

    /** The place that the rail leaves free. */
    val spare get() = whole?.still?.firstOrNull { it.what === SPARE }?.let { seen(it, null)?.inGame() }

    /** Where the slots of the open menu are that can be seen now. */
    val slots: Map<Int, ScreenRectangle> get() = whole
        ?.let { whole ->
            (whole.still.map { it to null } + whole.cards.flatMap { card -> card.moved().map { it to card.view } })
                .mapNotNull { (mark, view) ->
                    val slot = (mark.what as? Touch)?.press?.slot ?: return@mapNotNull null
                    seen(mark, view)?.let { slot to it.inGame() }
                }.toMap()
        }.orEmpty()

    /** Where you see the world as without a page. */
    val hole get() = whole?.let { whole -> hole(whole)?.framed(whole.unit) }

    private fun hole(whole: Whole) =
        whole.main
            .moved()
            .firstOrNull { it.what is Window }
            ?.let { seen(it, whole.main.view) }

    private fun seen(mark: Mark, view: ScreenRectangle?): ScreenRectangle? {
        val all = ScreenRectangle(mark.x, mark.y, mark.width, mark.height)
        if (view == null) return all
        return all.intersection(ScreenRectangle(all.left(), view.top(), all.width(), view.height()))
    }

    private fun ScreenRectangle.inGame(): ScreenRectangle {
        val (x, y) = left().floorDiv(scale) to top().floorDiv(scale)
        return ScreenRectangle(x, y, right().ceilDiv(scale) - x, bottom().ceilDiv(scale) - y)
    }

    /** A window has an edge of one [unit], and of one pixel of the game once it is drawn. Both together are rounded. */
    private fun ScreenRectangle.framed(unit: Int): ScreenRectangle {
        val all = ScreenRectangle(left() - unit, top() - unit, width() + 2 * unit, height() + 2 * unit).inGame()
        return ScreenRectangle(all.left() + 1, all.top() + 1, all.width() - 2, all.height() - 2)
    }

    /** Lays it out for this window. False when it is laid out for that already. */
    fun arrange(font: Font, width: Int, height: Int, guiScale: Int): Boolean {
        val now = For(width, height, guiScale, Hud.hasStrip, Style.version)
        if (whole != null && laidFor == now) return false
        val new = lay(font, now)
        whole = new
        laidFor = now
        for (card in new.cards) {
            val wanted = card.moving.marks.firstOrNull { (it.what as? Touch)?.isWanted == true }
            card.go(if (wanted == null) card.from else wanted.y - FADE * new.unit)
        }
        return true
    }

    fun draw(canvas: Canvas, clicks: Clickable) {
        arrange(canvas.font, canvas.graphics.guiWidth(), canvas.graphics.guiHeight(), canvas.guiScale)
        val whole = whole ?: return
        pointed = null
        mouse = ScreenPosition(clicks.mouseX, clicks.mouseY)
        if (whole.cards.any { it.most > 0 && it.at.inGame().containsPoint(mouse.x, mouse.y) }) TallTooltip.giveWay()
        whole.still.forEach { canvas.touch(it, clicks, null, hole) }
        whole.cards.forEach { canvas.show(it, whole.unit, clicks) }
        canvas.live(whole, clicks)
        val beside = besideRail ?: BesidePage(pointedAt, place)
        pointed?.press?.tip?.show(canvas.graphics, clicks.mouseX, clicks.mouseY, beside)
    }

    /** What lives in the window. It counts in pixels of the game. */
    private fun Canvas.live(whole: Whole, clicks: Clickable) {
        val mark = whole.main.moved().firstOrNull { it.what is Window } ?: return
        val hole = hole?.takeIf { it.height() > 0 } ?: return
        window(hole)
        val all = ScreenRectangle(mark.x, mark.y, mark.width, mark.height).framed(whole.unit)
        graphics.clip(hole) { (mark.what as Window).show(graphics, all, clicks.mouseX, clicks.mouseY) }
    }

    private fun Canvas.show(card: LaidCard, unit: Int, clicks: Clickable) {
        val moved = card.moved()
        val hole = hole
        if (card.most == 0) return moved.forEach { touch(it, clicks, card, hole) }
        val view = card.view
        val seen = view.inGame()
        val wide = ScreenRectangle(seen.left() - Space.NEAR, seen.top(), seen.width() + 2 * Space.NEAR, seen.height())
        graphics.clip(wide) {
            for (mark in moved) if (mark.bottom > view.top() && mark.y < view.bottom()) touch(mark, clicks, card, hole)
        }
        inPixels {
            fades(view, FADE * unit, card.from > 0, card.from < card.most, Theme.ground)
            val x = view.right() + Space.NEAR * unit
            scrollBar(x, view.top(), view.height(), card.moving.low, card.from, unit)
        }
    }

    /**
     * Draws [mark] and notes where it takes a click: only there where it is seen, if it scrolls in [card]. What is cut out for
     * the [hole] is cut in pixels of the game: any smaller, and the pieces round to rows that are missing between them.
     */
    private fun Canvas.touch(mark: Mark, clicks: Clickable, card: LaidCard?, hole: ScreenRectangle?) {
        val at = seen(mark, card?.view)?.inGame() ?: return
        (mark.what as? Touch)?.let { touch ->
            touch.isLit = touch.isAlive && clicks.over(at.left(), at.top(), at.width(), at.height())
            if (touch.isLit) {
                pointed = touch
                pointedAt = at
            }
            touch.press.click?.let { clicks.spot(at.left(), at.top(), at.width(), at.height(), it) }
        }
        (mark.what as? Controls)?.let { controls ->
            val unit = mark.scale / guiScale
            val (x, y) = mark.x.toFloat() / guiScale to mark.y.toFloat() / guiScale
            val inside = ScaledClicks(clicks, at, x, y, unit) { top, bottom -> card?.show(top * scale, bottom * scale) }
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
                lay(font, now, unit, isBeside && hasSides, hasNames)
            }
        }
        val good = ways.filter { it.second }.map { it.first }
        return good.firstOrNull { fit.isFull || it.main.most == 0 } ?: good.lastOrNull { it.sides.isNotEmpty() }
            ?: ways.last().first
    }

    private fun lay(font: Font, now: For, unit: Int, isBeside: Boolean, hasNames: Boolean): Pair<Whole, Boolean> {
        val tiny = (HudSpace.small(1f, now.guiScale) * now.guiScale).roundToInt()
        val pieces = StyledComponents(font.splitter, unit, minOf(unit, tiny))
        val area = Hud.limit(now.width, now.height)
        val margin = Space.APART * now.guiScale
        val room = area.width() * now.guiScale - 2 * margin
        val high = area.height() * now.guiScale - 2 * margin
        val gap = Space.APART * unit
        val left = rail.takeIf { !it.isEmpty }?.let { pieces.rail(it, high, hasNames).lay(room) }
        val beside = listOf(sides.left, sides.right).zip(scrolls.drop(1)) { side, scroll ->
            side?.takeIf { isBeside }?.run {
                val parts = CardParts(pieces, still, pieces.content(), Space.EDGE * unit)
                val wide = parts.need.coerceIn(widths.first * unit, widths.last * unit)
                parts.lay(wide, if (isFull) high else Int.MAX_VALUE, isFull, scroll)
            }
        }
        val (first, second) = beside.map { if (it == null) 0 else it.at.width() + gap }
        val before = first + if (left == null) 0 else left.width + gap
        val edge = fit.edge(unit)
        val (narrow, broad) = listOf(widths.first, widths.last).map {
            if (fit.isSteady) it * now.guiScale - before else it * unit
        }
        val most = minOf(room - before - second, broad) - 2 * edge
        val content = pieces.content().within(most)
        val isBelow = hasSides && !isBeside && fit.fixed == null
        val all = if (isBelow) sides.left.parts(pieces) + content + sides.right.parts(pieces) else listOf(content)
        val inside = if (all.size > 1) pieces.groups(*all.toTypedArray()) else content
        val parts = CardParts(pieces, still, inside, edge)
        val wish = ((parts.need + unit - 1) / unit * unit).coerceIn(narrow, broad)
        val wide = minOf(wish, room - before - second) / unit * unit
        val card = parts.lay(wide, fit.within(high, unit), fit.isFull, scrolls[0])
        val tall = maxOf(left?.height ?: 0, (beside + card).maxOf { it?.at?.height() ?: 0 })
        // On whole pixels of the game, or the light of the mouse would lie beside its slot.
        val x = (margin + (room - before - wide - second) / 2 + before) / unit * unit
        val y = (margin + (high - fit.high(tall, unit)) / 2) / unit * unit
        val placed =
            beside.zip(listOf(x - first, x + wide + gap)) { one, start -> one?.moved(start, y) }.filterNotNull()
        val fits = wide >= fit.least(wish, inside.least + 2 * edge, unit) && tall <= high
        return Whole(unit, left?.moved(x - before, y)?.marks.orEmpty(), card.moved(x, y), placed) to fits
    }

    private fun SideCard?.parts(pieces: StyledComponents) = this?.parts(pieces).orEmpty()

    private val Rail.isEmpty get() = back == null && pages.isEmpty() && buttons.isEmpty() && !hasSpare

    private companion object {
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
