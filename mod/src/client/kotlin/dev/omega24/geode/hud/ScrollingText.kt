package dev.omega24.geode.hud

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import kotlin.math.roundToInt

/**
 * One line that has [room] pixels. A longer one goes slowly to its end and back and waits at both, so you can read all
 * of it. With movement off it stands still and is cut. It sets out from its start at [since].
 */
class ScrollingText(private val text: Component, private val room: Int, private val since: Long = 0) {
    private val font = Minecraft.getInstance().font
    private val beyond = font.width(text) - room
    private val short = font.short(text, room)
    val width = minOf(font.width(text), room)

    fun draw(canvas: Canvas, x: Int, y: Int, color: Int = canvas.look.ink) {
        if (beyond <= 0 || !canvas.look.moves) return canvas.text(short, x, y, color)
        val left = gone(beyond, Util.getMillis() - since)
        val whole = (left * canvas.guiScale).roundToInt().toFloat() / canvas.guiScale
        canvas.graphics.clip(ScreenRectangle(x, y - 1, room, CardRow.LINE)) {
            canvas.at(x - whole, y.toFloat()) { canvas.text(text, 0, 0, color) }
        }
    }

    companion object {
        /** How long it waits at each end, in milliseconds. */
        private const val WAIT = 1500L

        /** So many milliseconds for each pixel. */
        private const val PACE = 40L

        /** How far a line that is [beyond] pixels too long has gone to the left after [time] milliseconds. */
        fun gone(beyond: Int, time: Long): Float {
            val way = beyond * PACE
            val now = time % (2 * (WAIT + way))
            return when {
                now < WAIT -> 0f
                now < WAIT + way -> (now - WAIT).toFloat() / PACE
                now < 2 * WAIT + way -> beyond.toFloat()
                else -> beyond - (now - 2 * WAIT - way).toFloat() / PACE
            }
        }
    }
}
