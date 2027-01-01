package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.colorAt
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.ColorWheel
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.WheelColor
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.controls
import dev.omega24.geode.ui.components.slots
import dev.omega24.geode.ui.components.wordTip
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.TextColor
import net.minecraft.util.ARGB

/** The one wheel of the page. It stands where you asked for it last. */
class PageWheel(val renew: () -> Unit) {
    val wheel = ColorWheel()
    var owner: ColorPicker? = null

    /** What the buttons show is made anew only now, and not while the wheel turns. */
    fun release() {
        wheel.release()
        renew()
    }
}

/** What a [ColorPicker] changes. Colors are `RRGGBB`; null is the one it has without you. */
class Colored(
    val now: () -> Int?,
    val usual: () -> Int,
    val set: (Int?) -> Unit,
    /** From its first part to its last. Null for a thing that has one color only. */
    val blend: ((List<Int>) -> Unit)? = null,
)

/** The colors of the game, ready gradients and one of your own, all with one click, and the wheel for any other. */
class ColorPicker(private val page: PageWheel, private val thing: Colored) {
    /** Which color of your own gradient the wheel changes. Without one it is that of the thing. */
    private var stop: Int? = null
    private val isOpen get() = page.owner === this

    fun StyledComponents.colors(): Box {
        val stop = stop.takeIf { isOpen }
        val rows = listOfNotNull(
            slots(single(), CODES.size + 1),
            thing.blend?.let { slots(gradients(it), Theme.gradients.size + 1) },
            stop?.let { flow(own(it)) },
            controls({ ColorWheel.SIZE }) { clicks, _ -> with(page.wheel) { wheel(target(), clicks, 0, 0) } }
                .takeIf { isOpen },
        )
        return groups(*rows.toTypedArray())
    }

    /** Those of the game and not of the theme, in which two of them can be the same. */
    private fun StyledComponents.single() = CODES.map { code ->
        val title = code.name
            .replace('_', ' ')
            .lowercase()
            .replaceFirstChar(Char::uppercase)
        val color = TextColor.fromLegacyFormat(code)?.value ?: Theme.text
        swatch(NARROW, title, { listOf(color) }) {
            stop = null
            thing.set(color)
        }
    } + swatch(NARROW, "Color wheel", { Theme.gradients.values.first() }, isOpen && stop == null) {
        val isShown = isOpen && stop == null
        open(null)
        if (isShown) page.owner = null
    }

    private fun StyledComponents.gradients(blend: (List<Int>) -> Unit) = Theme.gradients.map { (title, colors) ->
        swatch(WIDE, title, { colors }) {
            stop = null
            blend(colors)
        }
    } + swatch(WIDE, "Own colors", { own }, isOpen && stop != null) { put(own, 0) }

    private fun open(stop: Int?) {
        this.stop = stop
        page.owner = this
        page.renew()
    }

    /** The colors of your own gradient, of which the wheel has the one at [chosen]. */
    private fun StyledComponents.own(chosen: Int): List<Box> {
        val stops = own.indices.map { i -> swatch(WIDE, "Color ${i + 1}", { listOf(own[i]) }, i == chosen) { open(i) } }
        val more = swatchButton("+") { put(own + own.last(), own.size) }.takeIf { own.size < MOST }
        val less = swatchButton("-") { put(own.filterIndexed { i, _ -> i != chosen }, 0) }.takeIf { own.size > 2 }
        return stops + listOfNotNull(more, less)
    }

    private fun StyledComponents.swatchButton(sign: String, click: () -> Unit) =
        button(HIGH, HIGH, Press(click = click)) { isLit ->
            text(sign, (HIGH - font.width(sign) + 1) / 2, 2, if (isLit) Theme.text else Theme.quiet)
        }

    private fun put(colors: List<Int>, chosen: Int) {
        own = colors
        thing.blend?.invoke(own)
        open(chosen)
    }

    private fun StyledComponents.swatch(
        wide: Int,
        title: String,
        colors: () -> List<Int>,
        isChosen: Boolean = false,
        click: () -> Unit,
    ): Box {
        var shown = colors()
        var shape = shape(wide, shown)
        return button(wide, HIGH, Press(wordTip(title), click = click), isChosen) {
            val now = colors()
            if (now != shown) shape = shape(wide, now)
            shown = now
            shape.draw(graphics)
        }
    }

    private fun shape(wide: Int, colors: List<Int>) = Shape(wide, HIGH, wide).apply {
        val step = (colors.size - 1.0) / (wide - 3)
        for (x in 1..wide - 2) fill(x, 1, 1, HIGH - 2, ARGB.opaque(colors.colorAt((x - 1) * step)))
    }

    private fun target() = stop?.let { at ->
        WheelColor({ Theme.write(own[at]) }, { own[at] }) { text ->
            Theme.named(text)?.let { color ->
                own = own.mapIndexed { i, old -> if (i == at) color else old }
                thing.blend?.invoke(own)
            }
        }
    } ?: WheelColor(
        { thing.now()?.let { Theme.write(ARGB.opaque(it)) }.orEmpty() },
        { ARGB.opaque(thing.usual()) },
    ) { text -> thing.set(Theme.named(text)?.let(ARGB::transparent)) }

    private companion object {
        const val HIGH = 11
        const val NARROW = 10
        const val WIDE = 20
        const val MOST = 8
        val CODES = ChatFormatting.entries.filter { it <= ChatFormatting.WHITE }

        /** Kept until the game closes, so it goes on all that you wear. */
        var own = listOf(Theme.pink, Theme.aqua)
    }
}
