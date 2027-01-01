package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.DrawnName
import dev.omega24.geode.game.letters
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
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.TextColor
import net.minecraft.util.ARGB

/** The one wheel of the page. [renew] is for what the buttons show, which does not change while the wheel turns. */
class PageWheel(val renew: () -> Unit) {
    val wheel = ColorWheel()

    fun release() {
        wheel.release()
        renew()
    }
}

/** What a [ColorPicker] changes. Colors are `RRGGBB`; null is the one it has without you. */
class Colored(val now: () -> Int?, val usual: () -> Int, val set: (Int?) -> Unit, val blend: Blended? = null)

/** A thing that can have a gradient, from its first part to its last, and whether that moves, which [told] explains. */
class Blended(val set: (List<Int>) -> Unit, val isMoving: () -> Boolean, val move: (Boolean) -> Unit, val told: String)

/**
 * The colors of the game and ready gradients with one click. The wheel and your own gradient come in their place, so
 * the page does not grow. A thing with one color only has the wheel below its colors.
 */
class ColorPicker(private val page: PageWheel, private val thing: Colored) {
    private enum class Shown { READY, WHEEL, OWN }

    private var shown = Shown.READY

    /** Which color of your own gradient the wheel changes. */
    private var stop = 0

    fun StyledComponents.colors(): Box {
        val blend = thing.blend ?: return groups(single(), wheel(color()))
        val ends = flow(
            listOf(
                animate(blend),
                toggle("Custom", Shown.OWN) { blend.set(own) },
            ),
        )
        val color = ends(row("§eColor"), toggle("Color wheel", Shown.WHEEL))
        val gradient = ends(row("§eGradient"), ends)
        return when (shown) {
            Shown.READY -> groups(rows(color, single()), rows(gradient, ready(blend)))
            Shown.WHEEL -> rows(color, wheel(color()))
            Shown.OWN -> rows(gradient, flow(stops(blend)), wheel(stopColor(blend)))
        }
    }

    /** Its own letters do what it does. */
    private fun StyledComponents.animate(blend: Blended): Box {
        val name = Component.literal("Animate").letters.run {
            DrawnName(gradient(indices, Theme.gradients.values.first()).map { it.copy(isMoving = true) })
        }
        val isMoving = blend.isMoving()
        return button(ANIMATE, TALL, Press(wordTip(blend.told)) { blend.move(!isMoving) }, isMoving) {
            val text = name.now()
            text(text, (ANIMATE - font.width(text) + 1) / 2, (TALL - font.lineHeight) / 2 + 1)
        }
    }

    private fun StyledComponents.toggle(title: String, way: Shown, opened: () -> Unit = {}) =
        button(title, shown == way) {
            shown = if (shown == way) Shown.READY else way
            if (shown == way) opened()
        }

    private fun StyledComponents.wheel(color: WheelColor) =
        controls({ ColorWheel.SIZE }) { clicks, _ -> with(page.wheel) { wheel(color, clicks, 0, 0) } }

    /** Those of the game and not of the theme, in which two of them can be the same. */
    private fun StyledComponents.single() = slots(
        CODES.map { code ->
            val title = code.name
                .replace('_', ' ')
                .lowercase()
                .replaceFirstChar(Char::uppercase)
            val color = TextColor.fromLegacyFormat(code)?.value ?: Theme.text
            swatch(title, { color }, thing.now() == color) { thing.set(color) }
        },
        CODES.size,
    )

    /** Each name shows what it does to a name. */
    private fun StyledComponents.ready(blend: Blended) = slots(
        Theme.gradients.map { (title, colors) ->
            val letters = Component.literal(title).letters.run { gradient(indices, colors) }
            val text = letters.fold(Component.empty()) { all, letter -> all.append(letter.component()) }
            button(WIDE, HIGH, Press { blend.set(colors) }) {
                text(text, (WIDE - font.width(text) + 1) / 2, (HIGH - font.lineHeight) / 2 + 1)
            }
        },
        ACROSS,
    )

    /** The colors of your own gradient; the wheel has the chosen one. */
    private fun StyledComponents.stops(blend: Blended): List<Box> {
        fun put(colors: List<Int>, chosen: Int) {
            own = colors
            stop = chosen
            blend.set(own)
        }
        stop = stop.coerceAtMost(own.lastIndex)
        val stops = own.indices.map { i -> swatch("Color ${i + 1}", { own[i] }, i == stop) { stop = i } }
        val more = sign("+") { put(own + own.last(), own.size) }.takeIf { own.size < MOST }
        val less = sign("-") { put(own.filterIndexed { i, _ -> i != stop }, 0) }.takeIf { own.size > 2 }
        return stops + listOfNotNull(more, less)
    }

    private fun StyledComponents.sign(sign: String, click: () -> Unit) =
        button(NARROW, HIGH, Press(click = click)) { isLit ->
            val y = (HIGH - font.lineHeight) / 2 + 1
            text(sign, (NARROW - font.width(sign) + 1) / 2, y, if (isLit) Theme.text else Theme.quiet)
        }

    private fun StyledComponents.swatch(title: String, color: () -> Int, isChosen: Boolean, click: () -> Unit) =
        button(NARROW, HIGH, Press(wordTip(title), click = click), isChosen) {
            spot(1, 1, NARROW - 2, HIGH - 2, ARGB.opaque(color()))
        }

    private fun color() = WheelColor(
        { thing.now()?.let { Theme.write(ARGB.opaque(it)) }.orEmpty() },
        { ARGB.opaque(thing.usual()) },
    ) { text -> thing.set(Theme.named(text)?.let(ARGB::transparent)) }

    private fun stopColor(blend: Blended) = WheelColor({ Theme.write(own[stop]) }, { own[stop] }) { text ->
        Theme.named(text)?.let { color ->
            own = own.mapIndexed { i, old -> if (i == stop) color else old }
            blend.set(own)
        }
    }

    private companion object {
        const val HIGH = 14

        /** As the other buttons beside it. */
        const val TALL = 16
        const val ANIMATE = 54
        const val NARROW = 11
        const val WIDE = 42
        const val ACROSS = 5
        const val MOST = 8
        val CODES = ChatFormatting.entries.filter { it <= ChatFormatting.WHITE }

        /** Kept until the game closes, so it goes on all that you wear. */
        var own = listOf(Theme.pink, Theme.aqua)
    }
}
