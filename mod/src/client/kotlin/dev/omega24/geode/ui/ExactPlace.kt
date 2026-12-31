package dev.omega24.geode.ui

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPosition
import dev.omega24.geode.hud.HudPosition.Side
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.field
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import kotlin.math.roundToInt

/** Where a part stands, as numbers that you can type: from which point of the screen, and how far in from there. */
class ExactPlace(private val write: (HudPosition) -> Unit) {
    /** A part at [rect] that would like to be at [place] of [area]. */
    class Standing(val rect: ScreenRectangle, val area: ScreenRectangle, val place: HudPosition)

    private var standing: Standing? = null
    private val across = box("X") { place, area -> inward(place.side, place.x, area.width()) }
    private val down = box("Y") { place, area -> inward(place.level, place.y, area.height()) }

    private class Typed(val name: String, val box: EditBox, val read: (HudPosition, ScreenRectangle) -> Int)

    private fun box(name: String, read: (HudPosition, ScreenRectangle) -> Int): Typed {
        val box = EditBox(Minecraft.getInstance().font, 0, 0, FIELD, HEIGHT, Component.literal(name))
        box.setBordered(false)
        box.setMaxLength(LONGEST)
        box.setResponder { if (box.isFocused) typed() }
        return Typed(name, box, read)
    }

    fun Canvas.draw(clicks: Clickable, x: Int, top: Int, now: Standing) {
        standing = now
        text("Measure from", x, top, Theme.quiet)
        with(clicks) {
            for (level in Side.entries) {
                for (side in Side.entries) {
                    val isChosen = now.place.side == side && now.place.level == level
                    val (left, up) = x + side.ordinal * (CELL + 2) to top + 12 + level.ordinal * (LOW + 2)
                    button("", left, up, CELL, LOW, isChosen) {
                        write(HudPosition.of(now.rect, now.area, side, level))
                    }
                    screen(left + INNER, up + INNER, side, level, isChosen)
                }
            }
        }
        for ((i, number) in listOf(across, down).withIndex()) {
            val (left, up) = x + FIELDS to top + 12 + i * (LOW + 6)
            if (!number.box.isFocused) number.box.value = "${number.read(now.place, now.area)}"
            text(number.name, left, up + 3, Theme.quiet)
            fill(left + 12, up, FIELD + 4, LOW, Theme.meter)
            number.box.setTextColor(Theme.text)
            field(number.box, left + 14, up + 3, FIELD, clicks)
        }
        text(HOW, x, top + 12 + Side.entries.size * (LOW + 2) + 4, Theme.quiet)
    }

    /** A small screen with a part at the side or in the corner that is meant. */
    private fun Canvas.screen(x: Int, y: Int, side: Side, level: Side, isChosen: Boolean) {
        val (width, height) = CELL - 2 * INNER to LOW - 2 * INNER
        fill(x, y, width, height, Theme.quiet)
        fill(x + 1, y + 1, width - 2, height - 2, ARGB.opaque(Theme.panel))
        val (across, down) = side.start(width - 2, PART_WIDTH) to level.start(height - 2, PART_HEIGHT)
        val color = if (isChosen) Theme.title else Theme.text
        fill(x + 1 + across, y + 1 + down, PART_WIDTH, PART_HEIGHT, color)
    }

    private fun typed() {
        val now = standing ?: return
        val (x, y) = listOf(across, down).map {
            it.box.value
                .trim()
                .toIntOrNull() ?: return
        }
        val (side, level) = now.place.side to now.place.level
        write(HudPosition(side, level, outward(side, x, now.area.width()), outward(level, y, now.area.height())))
    }

    private companion object {
        const val HOW = "In pixels from there. Press a number to type."
        const val CELL = 28
        const val LOW = 18
        const val INNER = 3
        const val PART_WIDTH = 7
        const val PART_HEIGHT = 4
        const val HEIGHT = 9
        const val FIELD = 40
        const val FIELDS = 110
        const val LONGEST = 5

        /** From the right and from the bottom you count to the left and up. */
        fun inward(side: Side, share: Double, room: Int) = (share * room).roundToInt() * sign(side)

        fun outward(side: Side, pixels: Int, room: Int) = HudPosition.share(pixels * sign(side), room)

        fun sign(side: Side) = if (side == Side.END) -1 else 1
    }
}
