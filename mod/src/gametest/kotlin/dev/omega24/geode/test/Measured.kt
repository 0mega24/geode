package dev.omega24.geode.test

import com.mojang.blaze3d.vertex.VertexConsumer
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.ui.SettingsScreen
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import net.minecraft.client.renderer.state.gui.GuiItemRenderState
import net.minecraft.client.renderer.state.gui.GuiRenderState
import net.minecraft.client.renderer.state.gui.GuiTextRenderState
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.inventory.InventoryMenu
import org.joml.Matrix3x2fc
import org.joml.Vector2f
import kotlin.math.abs
import kotlin.math.roundToInt

/** A rectangle in pixels of the window, not rounded. */
data class Area(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top

    fun with(other: Area) =
        Area(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))

    /** What both have; without width or height when there is nothing. */
    fun cut(other: Area?) = if (other == null) {
        this
    } else {
        Area(maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom))
    }

    fun holds(other: Area, slack: Float) = other.left >= left - slack && other.top >= top - slack &&
        other.right <= right + slack && other.bottom <= bottom + slack

    fun isOn(other: Area, least: Float) = cut(other).let { it.width > least && it.height > least }

    val turned get() = Area(top, left, bottom, right)
}

/** A [PLACE] is a picture with its name below it, where it lies on a chart. */
enum class Kind { TEXT, PICTURE, BOX, PLACE }

/** A thing of a page: all of it in [at], and what the edge of the [list] that it scrolls in leaves of it in [seen]. */
class Thing(val kind: Kind, val at: Area, val list: Area?, val words: String = "", val letter: Float = 0f) {
    val seen = at.cut(list)

    override fun toString() = if (kind == Kind.TEXT) "'$words'" else kind.name.lowercase()
}

/** A flat rectangle of one colour. */
class Patch(val at: Area, val color: Int, val isLarge: Boolean)

/** [what] is the same for each place that has it, and [where] says which. */
data class Fault(val what: String, val where: String)

/** All that the open screen draws, with the mouse away from it. */
class Measured(game: Minecraft, private val places: List<Int> = placesOf(game)) {
    private val scale = game.window.guiScale.toFloat()
    private val window = Area(0f, 0f, game.window.guiScaledWidth * scale, game.window.guiScaledHeight * scale)
    private val patches = mutableListOf<Patch>()

    /** All that something is drawn in, pictures too. */
    val colors = mutableSetOf<Int>()

    /** The small HUD in the settings is a picture: its gaps are those of the HUD, only smaller. */
    private val picture = (game.gui.screen() as? SettingsScreen)?.picture?.area()

    /** What the item list of REI draws is not ours. */
    private val itemList = Fits.itemList(game)?.area()

    /** The window without the strip, which has its own size: a page can be drawn smaller above it. */
    private val room = Hud.limit(game.window.guiScaledWidth, game.window.guiScaledHeight).area()

    /** Texts, pictures and boxes; what lies in the same place is one. */
    val things: List<Thing>

    /** Dotted lines go from one thing to another. */
    private var isChart = false

    /** Pixels of the window for one of the game, as large as this page is drawn. */
    val unit: Float

    init {
        val drawn = GuiRenderState()
        val screen = checkNotNull(game.gui.screen()) { "no screen is open" }
        screen.extractRenderStateWithTooltipAndSubtitles(GuiGraphicsExtractor(game, drawn, AWAY, AWAY), AWAY, AWAY, 0f)
        val all = mutableListOf<Thing>()
        drawn.forEachText { state -> text(state)?.let { all += it } }
        unit = minOf(scale, all.filter { room.holds(it.at, 1f) }.maxOfOrNull { it.letter } ?: scale)
        drawn.forEachItem { all += picture(it) }
        drawn.forEachElement({ state -> box(state)?.let { all += it } }, GuiRenderState.TraverseRange.ALL)
        things =
            all
                .filter {
                    it.seen.width > 0 && it.seen.height > 0 && !isInPicture(it.at)
                }.distinctBy { listOf(it.kind, it.at, it.words) }
    }

    /** One dash or corner of a frame has no gaps: each would cut what stands beside the frame into rows of its own. */
    private fun isDash(one: Thing) =
        one.kind == Kind.BOX && maxOf(one.at.width, one.at.height) <= DASH * unit + TINY

    private fun isInPicture(at: Area) = listOfNotNull(picture, itemList).any { it.holds(at, scale) }

    private fun Matrix3x2fc.area(left: Float, top: Float, right: Float, bottom: Float): Area {
        val from = transformPosition(Vector2f(left, top)).mul(scale)
        val to = transformPosition(Vector2f(right, bottom)).mul(scale)
        return Area(from.x, from.y, to.x, to.y)
    }

    private fun ScreenRectangle.area() = Area(left() * scale, top() * scale, right() * scale, bottom() * scale)

    private fun text(state: GuiTextRenderState): Thing? {
        val text = TEXT[state] as FormattedCharSequence
        val words = Fits.words(text)
        if (words.isBlank() || words == CURSOR) return null
        val (x, y) = X.getInt(state).toFloat() to Y.getInt(state).toFloat()
        val wide = (FONT[state] as Font).width(text) - 1
        val at = state.pose.area(x, y, x + wide, y + LOW)
        return Thing(Kind.TEXT, at, state.scissor?.area(), words.trim(), at.height / LOW)
    }

    private fun picture(state: GuiItemRenderState): Thing {
        val (x, y) = state.x().toFloat() to state.y().toFloat()
        val at = state.pose().area(x, y, x + SIDE, y + SIDE)
        return Thing(Kind.PICTURE, at, state.scissorArea()?.area())
    }

    /** Null for what is no thing of the page: its ground over the whole window, where a list fades out, and a dotted line. */
    private fun box(state: GuiElementRenderState): Thing? {
        val corners = Corners().also(state::buildVertices)
        val quads = corners.quads()
        if (quads.isEmpty()) return null
        val clip = state.scissorArea()?.area()
        val at = quads.map { it.at }.reduce(Area::with)
        if (isDotted(quads, at)) return null.also { isChart = true }
        val isFlat = state.textureSetup() == TextureSetup.noTexture()
        if (isInPicture(at) || at.cut(window) == window || corners.isFading ||
            quads.all { ARGB.alpha(it.color) == 0 }
        ) {
            return null
        }
        val isLarge = isFlat && at.width > LARGE * unit && at.height > LARGE * unit
        quads.mapTo(colors) { it.color }
        if (isFlat) {
            quads.filter { ARGB.alpha(it.color) > 0 }.mapTo(patches) { Patch(it.at.cut(clip), it.color, isLarge) }
        }
        return Thing(Kind.BOX, at, clip)
    }

    /** The dots between the things on a chart. An icon is made of dots too, but is no larger than a slot. */
    private fun isDotted(quads: List<Patch>, all: Area) = minOf(all.width, all.height) > SLOT * unit &&
        quads.all { maxOf(it.at.width, it.at.height) <= DASH * unit + TINY }

    private inner class Corners : VertexConsumer {
        private val at = mutableListOf<Vector2f>()
        private val colors = mutableListOf<Int>()
        val isFading get() = colors.distinct().size > 1 && colors.any { ARGB.alpha(it) == 0 } && at.size == CORNERS

        fun quads() = at.chunked(CORNERS).mapIndexed { i, all ->
            val (left, right) = all.minOf { it.x } * scale to all.maxOf { it.x } * scale
            val area = Area(left, all.minOf { it.y } * scale, right, all.maxOf { it.y } * scale)
            Patch(area, colors.getOrElse(i * CORNERS) { -1 }, false)
        }

        override fun addVertex(x: Float, y: Float, z: Float) = apply { at += Vector2f(x, y) }

        override fun setColor(color: Int) = apply { colors += color }

        override fun setColor(red: Int, green: Int, blue: Int, alpha: Int) =
            setColor(ARGB.color(alpha, red, green, blue))

        override fun setUv(u: Float, v: Float) = this

        override fun setUv1(u: Int, v: Int) = this

        override fun setUv2(u: Int, v: Int) = this

        override fun setUv3(u: Float, v: Float) = this

        override fun setNormal(x: Float, y: Float, z: Float) = this

        override fun setLineWidth(width: Float) = this
    }

    /** Nothing moves any more. */
    fun isAs(other: Measured) = things.map { it.at to it.words } == other.things.map { it.at to it.words }

    fun faults() = (texts() + overlaps() + gaps() + twice() + seams()).distinct()

    private val texts get() = things.filter { it.kind == Kind.TEXT }

    /** Rule 1.3 for what you read. A list may end in the middle of a row, but no row may end in the middle of a word. */
    private fun texts(): List<Fault> {
        val boxes = things.filter { it.kind == Kind.BOX && minOf(it.at.width, it.at.height) > LOW * unit }
        return texts.flatMap { text ->
            val middle = Area(text.at.left, text.at.top + text.at.height / 2, text.at.left, text.at.top)
            val card = boxes
                .filter { it.at.cut(text.at).run { width > unit && height > 0 } && it.at.holds(middle, unit) }
                .minByOrNull { it.at.width * it.at.height }
            listOfNotNull(
                Fault("a text runs out of its card", "$text").takeIf { card?.at?.holds(text.at, unit) == false },
                Fault("a text is cut", "$text").takeIf {
                    Fits.isCut(text.words) || text.seen.width < text.at.width - unit
                },
            )
        }
    }

    /** Rule 1.3 for all things: what is not inside of another one lies beside it. */
    private fun overlaps(): List<Fault> {
        val out = things.filter { !window.holds(it.seen, 1f) }.map { Fault("a ${it.name} leaves the window", "$it") }
        return out + things.flatMapIndexed { i, one ->
            things.drop(i + 1).filter { one.liesOn(it) }.map { other ->
                Fault("a ${other.name} lies on a ${one.name}", "$other on $one at ${place(one.at)}")
            }
        }
    }

    /** The edge of a list may cut a row, and then what you see of it is enough. */
    private fun Thing.isIn(other: Thing) = other.at.holds(at, unit) || other.seen.holds(seen, unit)

    /** But for a switch, which is a knob on its line. */
    private fun Thing.liesOn(other: Thing) = seen.isOn(other.seen, unit) && when {
        kind == Kind.TEXT && other.kind == Kind.TEXT -> true
        kind == Kind.BOX && other.kind == Kind.BOX && minOf(at.height, other.at.height) <= BAR * unit -> false
        else -> !isIn(other) && !other.isIn(this)
    }

    private val Thing.name get() = kind.name.lowercase()

    private fun place(at: Area) = "${(at.left / scale).roundToInt()} ${(at.top / scale).roundToInt()}"

    private class Run(val of: String, val gap: String)

    /** Rules 1.1 and 1.2. Each card is cut into rows and those into columns, as you see them, until one thing is left. */
    private fun gaps(): List<Fault> {
        val boxes = whole().filter { !isEdge(it) && !isDash(it) }
        val cards = boxes.filter { it.kind == Kind.BOX && it.at.height > SLOT * unit }
        // A list that scrolls ends anywhere above what stands below it.
        val inside = boxes.groupBy { one ->
            one.list to
                cards.filter { it.at != one.at && it.at.holds(one.at, TINY) }.minByOrNull { it.at.width * it.at.height }
        }
        val slots = boxes.filter { it.kind == Kind.BOX && it.at.height <= SLOT * unit }
        val runs = mutableListOf<Run>()
        val wrong = inside.values.flatMap { all ->
            val outer = all.filter { one -> slots.none { it.at != one.at && it.at.holds(one.at, unit) } }
            val (named, places) = named(outer.distinctBy { it.at })
            named + split(places, isDown = true, isLast = false, runs)
        }
        val uneven = runs.groupBy { it.of }.mapValues { (_, all) -> all.map { it.gap }.toSortedSet() }
        return wrong + uneven.filterValues { it.size > 1 }.map { (of, gaps) ->
            Fault("lists of the same kind have gaps of ${gaps.joinToString(" and ")}", of)
        }
    }

    /**
     * Things with their names on a chart lie where they are in the world, so only what is between each and its own name
     * is a gap. Returns those that are wrong, and all with each name taken as one with its thing.
     */
    private fun named(all: List<Thing>): Pair<List<Fault>, List<Thing>> {
        val pairs = all.filter { it.kind == Kind.PICTURE }.mapNotNull { one ->
            all.firstOrNull { it.isNameOf(one) }?.let { one to it }
        }
        if (!isChart) return emptyList<Fault>() to all
        val places = pairs.map { (one, name) ->
            val at = one.at.with(name.at).copy(bottom = name.end(isDown = true))
            Thing(Kind.PLACE, at, null, name.words)
        }
        val wrong = pairs.mapNotNull { (one, name) -> wrong(listOf(one), listOf(name), isDown = true) }
        return wrong to all - pairs.flatMap { it.toList() }.toSet() + places
    }

    private fun Thing.isNameOf(one: Thing) = kind == Kind.TEXT && at.top - one.at.bottom in 0f..STEPS.last() * unit &&
        abs(at.left + at.right - one.at.left - one.at.right) <= 2 * (unit + TINY)

    /** Boxes with their corners cut are drawn as three. */
    private fun whole(): List<Thing> {
        val (thin, thick) = things.partition { it.kind == Kind.BOX && it.at.height <= unit + TINY }
        val left = thin.toMutableList()
        return thick.map { one ->
            val ends = if (one.kind != Kind.BOX) emptyList() else left.filter { it.caps(one.at) }
            left -= ends
            ends.fold(one) { all, end -> Thing(all.kind, all.at.with(end.at), all.list) }
        } + left
    }

    private fun Thing.caps(box: Area) = (abs(at.bottom - box.top) < TINY || abs(at.top - box.bottom) < TINY) &&
        abs(at.left - box.left - (box.right - at.right)) < TINY && abs(at.left - box.left) <= unit + TINY

    /** A line that is the edge of a box. */
    private fun isEdge(line: Thing) = line.kind == Kind.BOX && minOf(line.at.width, line.at.height) <= unit + TINY &&
        things.any { box ->
            box !== line && box.kind == Kind.BOX && box.at.holds(line.at, TINY) &&
                listOf(
                    line.at.left - box.at.left,
                    line.at.top - box.at.top,
                    box.at.right - line.at.right,
                    box.at.bottom - line.at.bottom,
                ).any { abs(it) < TINY }
        }

    private fun split(all: List<Thing>, isDown: Boolean, isLast: Boolean, runs: MutableList<Run>): List<Fault> {
        if (all.size < 2) return emptyList()
        val groups = mutableListOf<MutableList<Thing>>()
        var end = Float.NEGATIVE_INFINITY
        for (one in all.sortedBy { it.start(isDown) }) {
            if (groups.isEmpty() || one.start(isDown) >= end - TINY) groups += mutableListOf<Thing>()
            groups.last() += one
            end = maxOf(end, one.end(isDown))
        }
        if (groups.size == 1) return if (isLast) emptyList() else split(all, !isDown, isLast = true, runs)
        runs += runs(groups, isDown)
        return groups
            .zipWithNext()
            .filterNot { (one, next) ->
                isEdgeToEdge(one, next, isDown) || isMiddle(groups, one, isDown) || isMiddle(groups, next, isDown) ||
                    isSpread(groups, isDown)
            }.mapNotNull { (one, next) -> if (isDown) below(one, next) else wrong(one, next, false) } +
            groups.flatMap { split(it, !isDown, isLast = false, runs) }
    }

    /** Slots lie edge to edge as in each menu of the game: what you see between them is the room around an item. */
    private fun isEdgeToEdge(one: List<Thing>, next: List<Thing>, isDown: Boolean): Boolean {
        val (from, to) = listOf(one, next).map { all -> all.filter { it.kind == Kind.PICTURE } }
        if (from.isEmpty() || to.isEmpty()) return false
        val pitch = from.first().at.height * PITCH / SIDE
        return abs(to.minOf { it.start(isDown) } - from.minOf { it.start(isDown) } - pitch) < TINY
    }

    /** A card in the middle of its room has what is left over above and below it, to the pixel that cannot be halved. */
    private fun isMiddle(groups: List<List<Thing>>, one: List<Thing>, isDown: Boolean): Boolean {
        val at = groups.indexOf(one)
        if (!isDown || at == 0 || at == groups.lastIndex || one.none { it.at.height > SLOT * unit }) return false
        val above = gap(groups[at - 1], one, true)
        val below = gap(one, groups[at + 1], true)
        return minOf(above, below) > STEPS.last() * unit && abs(above - below) <= unit + TINY
    }

    /**
     * What the game draws in a window stands on whole pixels of the game. On a page that is drawn smaller the window goes
     * up to the next one, so less than one of them is missing beside it.
     */
    private fun isWindow(vararg all: Thing) = unit < scale && all.any { one ->
        one.kind == Kind.BOX && one.at.height > SLOT * unit &&
            one.at.run { listOf(left, top, right, bottom) }.all {
                abs(it / scale - (it / scale).roundToInt()) < TINY / scale
            }
    }

    /** The small HUD and slots that are drawn smaller start on a whole pixel: less than one is left over above them. */
    private fun isOnWhole(one: Thing) = one.kind == Kind.BOX && (
        (picture != null && one.at.holds(picture, unit)) ||
            things.any {
                it.kind == Kind.PICTURE && it.at.height < SIDE * unit - TINY && one.at.holds(it.at, TINY)
            }
    )

    /** What stands on whole pixels beside what does not. */
    private fun isRounded(last: Thing, first: Thing, gap: Float): Boolean {
        val over = STEPS.map { gap - it * unit }
        return (isWindow(last, first) && over.any { it in -scale + TINY..0f }) ||
            (isOnWhole(first) && over.any { it in 0f..unit - TINY })
    }

    /** The own inventory has its slots where the game has them. Only from a slot to a slot. */
    private fun isOfGame(one: List<Thing>, next: List<Thing>): Boolean {
        val last = one.filter(::isSlot).maxByOrNull { it.at.bottom } ?: return false
        val first = next.filter(::isSlot).minByOrNull { it.at.top } ?: return false
        val isBetween = abs(gap(listOf(last), listOf(first), true) - gap(one, next, true)) < TINY
        val step = (first.at.top - last.at.top) / unit
        return isBetween && places.any { from -> places.any { abs(it - from - step) * unit < TINY } }
    }

    private fun isSlot(one: Thing) = one.kind != Kind.TEXT && one.at.height <= SLOT * unit &&
        abs(one.at.width - one.at.height) < unit

    /** A text ends where it ends, and a slot can be less wide than its column. */
    private fun isOpen(last: Thing, first: Thing, gap: Float) = (last.kind == Kind.TEXT && gap > STEPS[1] * unit) ||
        isInColumn(last, first)

    /** A slot has one size. A column with slots is as wide as what is widest in it, and the next column stands beside that. */
    private fun isInColumn(slot: Thing, next: Thing) = slot.at.width <= SLOT * unit && things.any {
        it.kind == Kind.BOX && it.at.bottom < slot.at.top && it.at.right > slot.at.right && it.at.left < slot.at.left &&
            STEPS.any { step -> abs(next.at.left - it.at.right - step * unit) < TINY }
    }

    /** Rows of a text that have the same gap from the top to the bottom of a card beside them share its height. */
    private fun isSpread(groups: List<List<Thing>>, isDown: Boolean): Boolean {
        if (!isDown || groups.size < LIST || groups.flatten().any { it.kind != Kind.TEXT }) return false
        val gaps = groups.zipWithNext { one, next -> gap(one, next, true) }
        val top = groups.first().minOf { it.at.top }
        val bottom = groups.last().maxOf { it.end(true) }
        return gaps.max() - gaps.min() <= unit + TINY && things.any {
            it.kind == Kind.BOX && it.at.height > SLOT * unit &&
                maxOf(abs(it.at.top - top), abs(it.at.bottom - bottom)) <= scale + TINY
        }
    }

    private fun Thing.start(isDown: Boolean) = if (isDown) at.top else at.left

    /** Below a text it is under the deepest letter, whether the word has a g or not. */
    private fun Thing.end(isDown: Boolean) = if (isDown) at.bottom + (DEEP - LOW) * letter else at.right

    private fun gap(one: List<Thing>, next: List<Thing>, isDown: Boolean) =
        next.minOf { it.start(isDown) } - one.maxOf { it.end(isDown) }

    /** A card is not above what stands at its side, such as the list of the settings: those have their own gaps. */
    private fun below(one: List<Thing>, next: List<Thing>): Fault? {
        fun List<Thing>.without(other: List<Thing>) = filterNot { card ->
            card.kind == Kind.BOX && card.at.height > SLOT * unit &&
                other.all { card.at.right <= it.at.left || it.at.right <= card.at.left }
        }
        return wrong(one.without(next), next.without(one), isDown = true)
    }

    private fun wrong(one: List<Thing>, next: List<Thing>, isDown: Boolean): Fault? {
        if (one.isEmpty() || next.isEmpty() || (one + next).all { it.kind == Kind.PLACE }) return null
        val gap = gap(one, next, isDown)
        val last = one.maxBy { it.end(isDown) }
        val first = next.minBy { it.start(isDown) }
        val unit = unitOf(last)
        val isFine = isOnPage(last) != isOnPage(first) || gap < TINY || gap > FREE * unit ||
            STEPS.any { abs(gap - it * unit) < TINY } || isRounded(last, first, gap) ||
            (if (isDown) isWritten(one + next, gap) || isOfGame(one, next) else isOpen(last, first, gap))
        val way = if (isDown) "below" else "beside"
        return Fault("a gap of ${size(gap, unit)}", "$first $way $last at ${place(last.at)}").takeIf { !isFine }
    }

    /** Rows of one text have the room of their letters, and an empty row between them is one too. */
    private fun isWritten(all: List<Thing>, gap: Float): Boolean {
        val letter = all.maxOf { it.letter }
        return all.all { it.kind == Kind.TEXT && abs(it.letter - letter) < TINY } &&
            (0..1).any { abs(gap - (ROW - DEEP + it * ROW) * letter) < TINY }
    }

    /** Three or more of the same after each other are a list. A larger gap in it begins a new group. */
    private fun runs(groups: List<List<Thing>>, isDown: Boolean): List<Run> {
        val lists = mutableListOf<Pair<String?, MutableList<List<Thing>>>>()
        for (group in groups) {
            val sort = group.map { it.sort }.distinct().singleOrNull()
            if (lists.isEmpty() || lists.last().first != sort) lists += sort to mutableListOf()
            lists.last().second += group
        }
        return lists.mapNotNull { (sort, all) ->
            val least = all.zipWithNext { one, next -> gap(one, next, isDown) }.minOrNull() ?: 0f
            val unit = unitOf(all.first().first())
            Run(kindOf(sort, isDown), size(least, unit)).takeIf {
                sort != null && all.size >= LIST && least <= FREE * unit &&
                    (isDown || !(isUnderSlots(all) || isTitled(all)))
            }
        }
    }

    /** Texts in the middle of slots are as far apart as those are, so a short one has more room beside it. */
    private fun isUnderSlots(all: List<List<Thing>>): Boolean {
        if (all.flatten().any { it.kind != Kind.TEXT }) return false
        val middles = all.map { one -> (one.minOf { it.at.left } + one.maxOf { it.at.right }) / 2 }
        val steps = middles.zipWithNext { one, next -> next - one }
        return steps.max() - steps.min() <= unit + TINY
    }

    /** Columns with a title each are lists of their own, and stand further apart than what is in them. */
    private fun isTitled(all: List<List<Thing>>): Boolean {
        val titles = all.map { one ->
            val (left, top) = one.minOf { it.at.left } to one.minOf { it.at.top }
            texts.filter { it.at.bottom < top && abs(it.at.left - left) <= unit + TINY }.map { it.at.top }.toSet()
        }
        return titles.reduce(Set<Float>::intersect).isNotEmpty()
    }

    /** The words in a line are another list than the lines, which stand as close as the letters need. */
    private fun kindOf(sort: String?, isDown: Boolean) =
        if (isDown && sort?.startsWith("text") == true) "lines of $sort" else "$sort"

    /** All pictures and boxes as wide and high as a slot are slots. A wider box is a button, and those stand further apart. */
    private val Thing.sort get() =
        when {
            kind == Kind.TEXT -> "text of ${size(letter)}"
            at.width > at.height + unit -> "buttons ${size(at.height)} high"
            else -> "things ${size(at.height)} high"
        }

    /** A page stands in the middle of its room, so what is free between it and the strip is left over. */
    private fun isOnPage(one: Thing) = room.holds(one.seen, 1f)

    private fun unitOf(one: Thing) = if (isOnPage(one)) unit else scale

    private fun size(pixels: Float, unit: Float = this.unit) = "%.1f".format(pixels / unit).removeSuffix(".0")

    /** Rule 3.1. Values below each other in a list may be the same, and a sentence of a longer text; a title may not. */
    private fun twice() = texts
        .filter { text -> text.words.count(Char::isLetter) >= LETTERS }
        .groupBy { it.words }
        .filterValues { it.size > 1 && !it.all(::isValue) && !isAbout(it) && !isListed(it) && !isInText(it) }
        .filterValues { !isShortcut(it) }
        .map { (words, all) -> Fault("the same text ${all.size} times", "'$words'") }

    /** Each on a button of its own, all as large, that says something else too: two pets of one kind. */
    private fun isListed(all: List<Thing>): Boolean {
        val buttons = all.mapNotNull { one ->
            things.filter { it.kind == Kind.BOX && it.at.holds(one.at, unit) }.minByOrNull {
                it.at.width * it.at.height
            }
        }
        val sizes = buttons.map { it.at.width to it.at.height }
        val others = buttons.map { button -> texts.filter { button.at.holds(it.at, unit) }.map { it.words }.toSet() }
        return buttons.distinctBy { it.at }.size == all.size &&
            (others.distinct().size == all.size || all[0].words == FREE_PLACE) &&
            sizes.all { (width, height) -> abs(width - sizes[0].first) <= unit && abs(height - sizes[0].second) < TINY }
    }

    /** The list of what you use often may have one button that stands in a titled list below it too. */
    private fun isShortcut(all: List<Thing>): Boolean {
        val often = texts.singleOrNull { it.words == OFTEN_USED } ?: return false
        val below = texts.filter { it.at.top > often.at.bottom }
        val titles = below.filter { abs(it.at.left - often.at.left) < TINY && !isOnButton(it) }
        val nextTitle = titles.minOfOrNull { it.at.top } ?: return false
        val (inOwnList, others) = all.partition { it.at.top > nextTitle }
        return inOwnList.size == 1 && others.size == 1 && others[0] in below && all.all(::isOnButton)
    }

    private fun isOnButton(text: Thing) =
        things.any { it.kind == Kind.BOX && it.at.height <= SLOT * unit && it.at.holds(text.at, unit) }

    /** A card at the side with what one of the buttons is about begins with the name of that. */
    private fun isAbout(all: List<Thing>) = all.size == 2 && all.any { title ->
        val button = all.first { it !== title }
        val ground = things.filter { it.kind == Kind.BOX && it.at.holds(button.at, unit) }.minByOrNull {
            it.at.width * it.at.height
        }
        val card = cardOf(title)
        ground != null && card != null && !card.at.holds(ground.at, unit) &&
            texts.count { ground.at.holds(it.at, unit) } == 1 &&
            texts.filter { card.at.holds(it.at, unit) }.minBy { it.at.top } === title
    }

    /** Lines of one text on one card: each has the next one right above or below it. */
    private fun isInText(all: List<Thing>) = all.distinctBy { cardOf(it)?.at }.size == 1 && all.all { line ->
        abs(line.at.left - all[0].at.left) < TINY && texts.any {
            abs(it.letter - line.letter) < TINY && abs(it.at.left - line.at.left) < TINY &&
                abs(abs(it.at.top - line.at.top) - ROW * line.letter) < TINY
        }
    }

    private fun cardOf(one: Thing) = things
        .filter { it.kind == Kind.BOX && it.at.height > SLOT * unit && it.at.holds(one.at, unit) }
        .minByOrNull { it.at.width * it.at.height }

    private fun isValue(text: Thing) = texts.any { name ->
        val isBeside = name.at.top < text.at.bottom && text.at.top < name.at.bottom
        isBeside && name.at.right < text.at.left && cardOf(name) == cardOf(text)
    }

    /** The ground of a card is one colour: none of its pieces lie on each other or leave a line between them. */
    private fun seams(): List<Fault> {
        val grounds = patches.filter { it.isLarge && ARGB.alpha(it.color) < OPAQUE && it.at.isOn(it.at, 0f) }
        return grounds.flatMapIndexed { i, one ->
            grounds.drop(i + 1).mapNotNull { other -> seam(one, other)?.let { Fault(it, "at ${place(other.at)}") } }
        }
    }

    private fun seam(one: Patch, other: Patch): String? {
        if (ARGB.transparent(one.color) != ARGB.transparent(other.color)) return null
        val line = between(one.at, other.at) ?: between(one.at.turned, other.at.turned)?.turned
        return when {
            one.at.isOn(other.at, TINY) -> "a ground lies on itself"
            line == null -> null
            minOf(line.width, line.height) < TINY -> "a ground has two strengths".takeIf { one.color != other.color }
            patches.none { it.at.holds(line, TINY) } -> "a ground has a line in it"
            else -> null
        }
    }

    /** The room between two that stand beside each other, when it is no wider than a line. */
    private fun between(one: Area, other: Area): Area? {
        val (left, right) = if (one.left <= other.left) one to other else other to one
        val line = Area(left.right, maxOf(one.top, other.top), right.left, minOf(one.bottom, other.bottom))
        return line.takeIf { it.width > -TINY && it.width <= unit + TINY && it.height > unit }
    }

    /**
     * Rule 1.7: what stands elsewhere than in [other], the same page with other numbers. A number may grow to one side.
     */
    fun jumps(other: Measured): List<Fault> {
        val (mine, its) = named() to other.named()
        val moved = mine.filter { (name, one) -> its[name]?.let { one.isAt(it) } == false }
        val lost = (mine.keys - its.keys) + (its.keys - mine.keys)
        return moved.map { Fault("a ${it.value.name} jumps when a number grows", it.key) } +
            lost.map { Fault("a thing comes or goes when a number grows", it) }
    }

    private fun named() = things
        .groupBy { NUMBER.replace("$it", "#") }
        .flatMap { (name, all) -> all.mapIndexed { i, one -> "$name $i" to one } }
        .toMap()

    private fun Thing.isAt(other: Thing): Boolean {
        val left = abs(at.left - other.at.left) < TINY
        val right = abs(at.right - other.at.right) < TINY
        val isAcross = if (NUMBER.containsMatchIn(words)) left || right else left && right
        return isAcross && abs(at.top - other.at.top) < TINY && abs(at.bottom - other.at.bottom) < TINY
    }

    private companion object {
        /** Rule 1.1, in pixels of the game. */
        val STEPS = listOf(2f, 4f, 7f)

        /** From here on it is room that is left over. */
        const val FREE = 14

        /** Of a pixel of the window: what adding up may cost. */
        const val TINY = 0.3f
        const val DASH = 3

        /** What you see of a letter, of one that goes below its line, and one row of them. */
        const val LOW = 7
        const val DEEP = 8
        const val ROW = 9
        const val SIDE = 16

        /** From one slot to the next. */
        const val PITCH = 18
        const val SLOT = 20
        const val LARGE = 40
        const val BAR = 4
        const val LIST = 3
        const val LETTERS = 3
        const val CORNERS = 4
        const val OPAQUE = 255

        /** It comes and goes in a field for text. */
        const val CURSOR = "_"

        /** Where the mouse is on nothing. */
        const val AWAY = -1000

        /** A minion has two places for an upgrade, and both can be free. */
        const val FREE_PLACE = "No upgrade"
        const val OFTEN_USED = "Often used"

        /** How far down the game has each slot, when it is the own inventory that is open. */
        fun placesOf(game: Minecraft) = ((game.gui.screen() as? AbstractContainerScreen<*>)?.menu as? InventoryMenu)
            ?.run { slots.map { it.y } }
            .orEmpty()

        val NUMBER = Regex("""\d[\d,.:]*""")

        /** The game keeps them to itself. */
        private fun part(name: String) =
            GuiTextRenderState::class.java.getDeclaredField(name).apply { isAccessible = true }

        val TEXT = part("text")
        val FONT = part("font")
        val X = part("x")
        val Y = part("y")
    }
}
