package dev.omega24.geode.hud

import dev.omega24.geode.core.Kind
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.util.Util
import org.joml.Matrix3x2fStack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** A short movement of an item that you used, so you see that the click arrived. The grid and all menus share it. */
class UseMotion(private val look: () -> PartStyle = { Style.menu }) {
    private val starts = HashMap<Int, Long>()

    fun start(slot: Int) {
        val now = Util.getNanos()
        // A held button uses the item again and again; each movement may end first.
        if (style != "off" && look().moves && (now - (starts[slot] ?: 0)) / 1e9 > LENGTH) starts[slot] = now
    }

    /** Seconds since the use; negative when nothing moves. */
    fun time(slot: Int): Float {
        val time = (Util.getNanos() - (starts[slot] ?: return -1f)) / 1e9f * look().speed
        if (time <= LENGTH) return time
        starts.remove(slot)
        return -1f
    }

    companion object {
        private const val LENGTH = 0.3f
        val STYLES = Kind.Choice(listOf("press", "flash", "tilt", "off"))

        /** The grid module owns the setting. */
        var style = "press"

        /** Moves the item around the middle of the slot, which is at [x], [y]. */
        fun move(pose: Matrix3x2fStack, x: Float, y: Float, time: Float) {
            if (time < 0) return
            when (style) {
                "press" -> pose.scaleAround(press(time), x, y)
                "tilt" -> pose.rotateAbout(tilt(time), x, y)
            }
        }

        /** Light over the slot that fades. */
        fun light(graphics: GuiGraphicsExtractor, x: Int, y: Int, width: Int, height: Int, time: Float) {
            if (time < 0 || (style != "flash" && style != "press")) return
            val most = if (style == "flash") 0x70 else 0x30
            val alpha = (most * (1 - time / LENGTH)).toInt()
            if (alpha > 0) graphics.spot(x, y, width, height, alpha shl 24 or 0xFFFFFF)
        }

        /** Down fast, back slower, as a button. */
        fun press(time: Float): Float {
            val down = if (time < DOWN) time / DOWN else 1 - (time - DOWN) / (LENGTH - DOWN)
            return 1 - DEEP * down * down * (3 - 2 * down)
        }

        /** Once to the side and back, not a shake. */
        private fun tilt(time: Float) = (sin(time / LENGTH * 2 * PI) * exp(-time * 6.0) * 0.16).toFloat()

        private const val DOWN = 0.06f
        private const val DEEP = 0.2f
    }
}
