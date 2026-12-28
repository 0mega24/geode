package dev.omega24.geode.module.tooltips

import dev.omega24.geode.hud.Theme
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.Util
import java.awt.Color

/** Letters in all colours, which move slowly along the line. */
object Chroma {
    /** Stands before the letters as the other colour codes do. The game has no `z`. */
    const val CODE = "§z"
    private const val TURN = 4000L

    /** Close enough to each other that nobody sees the steps, and only 16 new texts in a second. */
    private const val STEPS = 64
    private const val PER_LETTER = 2
    private val styles = List(STEPS) {
        Style.EMPTY.withColor(Color.HSBtoRGB(it / STEPS.toFloat(), 0.55f, 1f) and 0xFFFFFF).withItalic(false)
    }

    /** Where the colours are now. The text stays the same until this is another number. */
    fun step() = (Util.getMillis() % TURN * STEPS / TURN).toInt()

    fun paint(coded: String, step: Int): Component {
        val out = Component.empty()
        var at = 0
        coded.split(CODE).forEachIndexed { i, part ->
            // Up to the next code it is chroma; what stands before the first one is not.
            val end = if (i == 0) 0 else part.indexOf('§').let { if (it < 0) part.length else it }
            for (letter in part.take(end)) {
                out.append(
                    Component.literal(letter.toString()).withStyle(styles[(step - at++ * PER_LETTER).mod(STEPS)]),
                )
            }
            if (end < part.length) out.append(Theme.paint(part.substring(end)))
            at += part.length - end
        }
        return out
    }
}
