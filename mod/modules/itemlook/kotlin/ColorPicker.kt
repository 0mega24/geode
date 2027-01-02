package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.DrawnName
import dev.omega24.geode.game.letters
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.Pick
import dev.omega24.geode.ui.Picks
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.ColorWheel
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.WheelColor
import dev.omega24.geode.ui.components.WordTip
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.controls
import dev.omega24.geode.ui.components.dropDown
import dev.omega24.geode.ui.components.slots
import dev.omega24.geode.ui.dropDownWidth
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
class Colored(
    val now: () -> Int?,
    val usual: () -> Int,
    val set: (Int?) -> Unit,
    val blend: Blended? = null,
    val hasDefault: Boolean = false,
)

/** A thing that can have a gradient, from its first part to its last, which may also move. */
class Blended(val set: (List<Int>) -> Unit, val isNow: (List<Int>) -> Boolean, val moves: Moves? = null)

/** Whether the colors of a thing move, which [told] explains. */
class Moves(val isOn: () -> Boolean, val turn: (Boolean) -> Unit, val told: String)

/** The [title] of what stands below, with a [button] for it. */
fun StyledComponents.headed(title: String, button: Box) = headed(row("§e$title"), button)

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
        val color = headed("Color", toggle("Color wheel", Shown.WHEEL))
        val gradient =
            headed(
                "Gradient",
                beside(
                    *listOfNotNull(blend.moves?.let { animate(it) }, gradients(blend)).toTypedArray(),
                    gap = Space.APART,
                ),
            )
        return when (shown) {
            Shown.READY -> groups(rows(color, single()), gradient)
            Shown.WHEEL -> rows(color, wheel(color()))
            Shown.OWN -> rows(gradient, flow(stops(blend)), wheel(stopColor(blend)))
        }
    }

    /** Its own letters do what it does. */
    private fun StyledComponents.animate(moves: Moves): Box {
        val name = Component.literal("Animate").letters.run {
            DrawnName(gradient(indices, Theme.gradients.values.first()).map { it.copy(isMoving = true) })
        }
        val isMoving = moves.isOn()
        return button(ANIMATE, TALL, Press(WordTip(moves.told)) { moves.turn(!isMoving) }, isMoving) {
            val text = name.now()
            text(text, (ANIMATE - font.width(text) + 1) / 2, (TALL - font.lineHeight) / 2 + 1)
        }
    }

    private fun StyledComponents.toggle(title: String, way: Shown) =
        button(title, shown == way) { shown = if (shown == way) Shown.READY else way }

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

    /** Each name shows what it does to a name. The last one is your own. */
    private fun StyledComponents.gradients(blend: Blended): Box {
        val ready = Theme.gradients.entries.toList()
        val names = ready.map { (title, colors) ->
            val letters = Component.literal(title).letters.run { gradient(indices, colors) }
            letters.fold(Component.empty()) { all, letter -> all.append(letter.component()) }
        } + Component.literal("Custom")
        val now = if (shown == Shown.OWN) ready.size else ready.indexOfFirst { blend.isNow(it.value) }
        return dropDown(names.getOrNull(now) ?: Component.literal("None"), dropDownWidth(names)) {
            Picks(names.map(::Pick), now) { i ->
                shown = if (i == ready.size) Shown.OWN else Shown.READY
                blend.set(ready.getOrNull(i)?.value ?: own)
                page.renew()
            }
        }
    }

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
        button(NARROW, HIGH, Press(WordTip(title), click = click), isChosen) {
            spot(1, 1, NARROW - 2, HIGH - 2, ARGB.opaque(color()))
        }

    private fun color() = WheelColor(
        { thing.now()?.let { Theme.write(ARGB.opaque(it)) }.orEmpty() },
        { ARGB.opaque(thing.usual()) },
        hasDefault = thing.hasDefault,
    ) { text -> thing.set(Theme.named(text)?.let(ARGB::transparent)) }

    private fun stopColor(blend: Blended) = WheelColor({ Theme.write(own[stop]) }, { own[stop] }, false) { text ->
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
        const val MOST = 8
        val CODES = ChatFormatting.entries.filter { it <= ChatFormatting.WHITE }

        /** Kept until the game closes, so it goes on all that you wear. */
        var own = listOf(Theme.pink, Theme.aqua)
    }
}
