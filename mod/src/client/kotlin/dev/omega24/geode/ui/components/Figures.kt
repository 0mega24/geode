package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Theme
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle

private const val PIN = 8
private const val PIN_DOT = 4

/**
 * A model of the game in a field of [wide] by [high]. The game draws it at a place of the window and knows nothing of
 * our scale. Its [parts] have the same height, from the top down, and tell about themselves.
 */
fun StyledComponents.figure(
    wide: Int,
    high: Int,
    parts: List<Tip?>,
    show: (graphics: GuiGraphicsExtractor, at: ScreenRectangle) -> Unit,
): Box {
    val (width, height) = wide * unit to high * unit
    val model = Drawing { canvas ->
        val pose = canvas.graphics.pose()
        val scale = pose.m00()
        val (x, y) = pose.m20().toInt() to pose.m21().toInt()
        show(canvas.graphics, ScreenRectangle(x, y, (wide * scale).toInt(), (high * scale).toInt()))
    }
    val step = height / maxOf(1, parts.size)
    val tips = parts.mapIndexed { i, tip -> Frame(width, step, Press(tip)) { _, _, _ -> }.mark.moved(0, i * step) }
    return Box(width) {
        FinishedLayout(listOf(Mark(model, 0, 0, width, height, unit.toFloat())) + tips, width, height)
    }
}

/** The dot of a thing that you can pin. It is quiet until it [isOn]. */
fun StyledComponents.pin(isOn: Boolean, click: () -> Unit): Box {
    val side = PIN * unit
    val frame = Frame(side, side, Press(click = click)) { _, _, isLit ->
        val edge = (PIN - PIN_DOT) / 2
        spot(
            edge,
            edge,
            PIN_DOT,
            PIN_DOT,
            if (isOn) {
                Theme.pink
            } else if (isLit) {
                Theme.text
            } else {
                Theme.dark
            },
        )
    }
    return Box(side) { FinishedLayout(listOf(frame.mark), side, side) }
}
