package dev.omega24.geode.ui.options

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/** All choices side by side, or one of them with steps to the next where there is no room for all. */
internal fun Canvas.choice(clicks: Clickable, setting: Setting<*>, kind: Kind.Choice, place: OptionPlace) {
    val now = setting.now()
    if (isLong(kind, place.width)) {
        val wide = minOf(steps(kind), place.width)
        val shown = if (isColors(kind)) colorName(now) else stepperText(kind.name(now), wide)
        return stepper(clicks, place, shown, wide) { by -> setting.set(kind.after(now, by)) }
    }
    var left = place.right
    for (choice in kind.choices.asReversed()) {
        val name = kind.name(choice)
        val wide = font.width(name) + 10
        left -= wide
        with(clicks) { button(name, left, place.line + 1, wide, 14, now == choice) { setting.set(choice) } }
        left -= 2
    }
}

/** How wide it is where there is room for [width]. */
internal fun choiceWidth(kind: Kind.Choice, width: Int) = if (isLong(kind, width)) steps(kind) else sideBySide(kind)

/** The choice that is [by] steps from [now]; behind the last one comes the first. */
internal fun Kind.Choice.after(now: String, by: Int) = choices[(choices.indexOf(now) + by).mod(choices.size)]

internal fun isColors(kind: Kind.Choice) = kind.choices.containsAll(Theme.names)

/** The name of a colour as it looks. What is no colour, such as `game`, stays plain, and `off` steps back. */
internal fun colorName(name: String): Component {
    if (name == "rainbow") {
        return name.foldIndexed(Component.empty()) { i, out, letter ->
            out.append(Component.literal("$letter").withColor(Theme.readable(Theme.rainbow(i / 7f))))
        }
    }
    val color = if (name == "off") Theme.quiet else Theme.named(name)?.let(Theme::readable) ?: Theme.text
    return Component.literal(name).withColor(color)
}

private val font get() = Minecraft.getInstance().font

private fun sideBySide(kind: Kind.Choice) = kind.choices.sumOf { font.width(kind.name(it)) + 12 }

/** Too many to stand side by side, such as all colours: then you step through them. */
private fun isLong(kind: Kind.Choice, width: Int) = sideBySide(kind) > width

/** How wide the steps are: a choice shows the longest name of its own. */
private fun steps(kind: Kind.Choice) = if (isColors(kind)) {
    STEPPER
} else {
    maxOf(STEPPER, kind.choices.maxOf { font.width(kind.name(it)) } + STEPPER_BUTTONS)
}
