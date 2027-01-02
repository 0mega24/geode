package dev.omega24.geode.ui.options

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.Pick
import dev.omega24.geode.ui.Picks
import dev.omega24.geode.ui.dropDown
import dev.omega24.geode.ui.dropDownWidth
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.world.item.DyeColor

/** Up to three short ones side by side; more of them are a list that opens. */
internal fun Canvas.choice(
    clicks: Clickable,
    setting: Setting<*>,
    kind: Kind.Choice,
    place: OptionPlace,
    set: (String) -> Unit,
) {
    val now = setting.now()
    if (isLong(kind, place.width)) {
        val wide = minOf(listWidth(kind), place.width)
        val at = ScreenRectangle(place.right - wide, place.line + 1, wide, 14)
        return dropDown(clicks, at, choiceName(kind, now)) { picks(kind, now, set) }
    }
    var left = place.right
    for (choice in kind.choices.asReversed()) {
        val name = kind.name(choice)
        val wide = font.width(name) + 10
        left -= wide
        with(clicks) { button(name, left, place.line + 1, wide, 14, now == choice) { set(choice) } }
        left -= 2
    }
}

/** How wide it is where there is room for [width]. */
internal fun choiceWidth(kind: Kind.Choice, width: Int) = if (isLong(kind, width)) listWidth(kind) else sideBySide(kind)

/** The list of [kind] with [now] marked. */
internal fun picks(kind: Kind.Choice, now: String, set: (String) -> Unit) =
    Picks(kind.choices.map { Pick(choiceName(kind, it)) }, kind.choices.indexOf(now)) { set(kind.choices[it]) }

internal fun choiceName(kind: Kind.Choice, value: String) =
    if (isColors(kind)) colorName(value) else Component.literal(kind.name(value))

private fun isColors(kind: Kind.Choice) =
    kind.choices.containsAll(Theme.names) || kind.choices.all { DyeColor.byName(it, null) != null }

/** The name of a colour as it looks. What is no colour, such as `game`, stays plain, and `off` steps back. */
internal fun colorName(name: String): Component {
    if (name == "rainbow") {
        return name.foldIndexed(Component.empty()) { i, out, letter ->
            out.append(Component.literal("$letter").withColor(Theme.readable(Theme.rainbow(i / 7f))))
        }
    }
    val color = if (name == "off") Theme.quiet else named(name)?.let(Theme::readable) ?: Theme.text
    return Component.literal(name.replace('_', ' ')).withColor(color)
}

private fun named(name: String) =
    Theme.named(name) ?: DyeColor.byName(name, null)?.let { ARGB.opaque(it.textColor) }

private val font get() = Minecraft.getInstance().font

private fun sideBySide(kind: Kind.Choice) = kind.choices.sumOf { font.width(kind.name(it)) + 12 }

private fun isLong(kind: Kind.Choice, width: Int) = kind.choices.size > SIDE_BY_SIDE || sideBySide(kind) > width

/** Most are as wide as the steps of a number, so they stand in one line. */
private fun listWidth(kind: Kind.Choice) = maxOf(STEPPER, dropDownWidth(kind.choices.map { choiceName(kind, it) }))

private const val SIDE_BY_SIDE = 3
