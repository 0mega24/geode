package dev.omega24.geode.hud

import dev.omega24.geode.game.State
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.util.ARGB
import kotlin.math.max
import kotlin.math.roundToInt

/** What all menus are made of, so the same thing looks the same everywhere. Each part has its rule in one place. */
object Parts {
    /** Without it the parts of a menu float over the world. */
    var hasCard = true

    /** How much of the theme's ground a menu has, from 0 to 1; with less you see more of the world. */
    var solid = 1f
    val panel get() = ARGB.color((ARGB.alpha(Theme.panel) * solid).toInt(), Theme.panel)

    /** The edge of a thing in this state; null for those that have another sign. */
    fun color(state: State?) = when (state) {
        State.CLAIM -> Theme.coins
        State.CHOSEN -> Theme.accent
        State.DONE -> Theme.green
        State.NEW -> Theme.aqua
        State.LOCKED, null -> null
    }

    /** The second size of text: three quarters, in whole pixels of the screen. */
    fun small(guiScale: Int) = max(1, (guiScale * 0.75f).roundToInt()) / guiScale.toFloat()

    /** How strong the colour of a state is behind the thing. */
    const val BREATH = 0x24
}

/** The ground of a menu. */
fun Canvas.back(width: Int, height: Int) {
    if (Parts.hasCard) tile(width, height, Parts.panel)
}

/**
 * Draws [draw] all around [hole], so that you see the world there as without a menu. The hole counts from [x] and [y].
 */
fun GuiGraphicsExtractor.around(hole: ScreenRectangle?, x: Int = 0, y: Int = 0, draw: () -> Unit) {
    if (hole == null) return draw()
    val (left, right) = x + hole.left() to x + hole.right()
    val (top, bottom) = y + hole.top() to y + hole.bottom()

    fun part(fromX: Int, fromY: Int, toX: Int, toY: Int) {
        enableScissor(fromX, fromY, toX, toY)
        draw()
        disableScissor()
    }
    part(-FAR, -FAR, FAR, top)
    part(-FAR, top, left, bottom)
    part(right, top, FAR, bottom)
    part(-FAR, bottom, FAR, FAR)
}

/** The edge around a hole in the ground. */
fun Canvas.window(hole: ScreenRectangle) = at(hole.left() - 1f, hole.top() - 1f) {
    tile(hole.width() + 2, hole.height() + 2, CLEAR, Theme.cardEdge, cut = 1)
}

/** What the mouse is on, or what you hold: the same light as in the item grid. [x] and [y] are those of the slot. */
fun Canvas.light(x: Int, y: Int, width: Int = 16, height: Int = 16) = at(x - 1f, y - 1f) {
    // Its corners are those of a slot, or the slot would look out from under it.
    tile(width + 2, height + 2, Theme.selected, Theme.selectedTop, Theme.selectedBottom, cut = 1)
}

/** The ground of a slot, also of an empty one. */
fun Canvas.cell(x: Int, y: Int) = spot(x, y, 16, 16, Theme.selected)

/** A line of a list, or a card with one thing. All of it takes the click. */
fun Canvas.row(width: Int, height: Int, isLit: Boolean, state: State? = null) {
    val color = Parts.color(state)
    if (color != null) {
        tile(width, height, ARGB.color(Parts.BREATH, color), color, cut = 1)
    } else if (!isLit) {
        tile(width, height, Theme.slot, Theme.cardEdge, cut = 1)
    }
    if (isLit) tile(width, height, Theme.selected, Theme.selectedTop, Theme.selectedBottom, cut = 1)
}

/** A button: quiet until the mouse comes, then it has the light of a slot. */
fun Canvas.key(width: Int, height: Int, isLit: Boolean) = if (isLit) {
    tile(width, height, Theme.selected, Theme.selectedTop, Theme.selectedBottom)
} else {
    tile(width, height, Theme.slot, CLEAR)
}

private const val CLEAR = 0

/** Outside of every window. */
private const val FAR = 100_000
