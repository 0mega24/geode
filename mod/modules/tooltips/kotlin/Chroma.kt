package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Theme
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import java.awt.Color

/** Letters that run through [colors], which move slowly along the line. With one colour they stand still. */
class Chroma(colors: List<Int>) {
    private val styles = colors.map { Style.EMPTY.withColor(it and 0xFFFFFF).withItalic(false) }

    /** Where the colours are now. The text stays the same until this is another number. */
    fun step() = (TallTooltip.millis() / EACH % styles.size).toInt()

    fun paint(coded: String, step: Int): Component {
        val out = Component.empty()
        var at = 0
        coded.split(CODE).forEachIndexed { i, part ->
            // Up to the next code it is chroma; what stands before the first one is not.
            val end = if (i == 0) 0 else part.indexOf('§').let { if (it < 0) part.length else it }
            for (letter in part.take(end)) {
                out.append(
                    Component.literal(letter.toString()).withStyle(styles[(step - at++ * PER_LETTER).mod(styles.size)]),
                )
            }
            if (end < part.length) out.append(Theme.paint(part.substring(end)))
            at += part.length - end
        }
        return out
    }

    companion object {
        /** Stands before the letters as the other colour codes do. The game has no `z`. */
        const val CODE = "§z"

        /** Close enough to each other that nobody sees the steps, and only 16 new texts in a second. */
        private const val EACH = 62L
        private const val STEPS = 64
        private const val PER_LETTER = 2
        val ALL = Chroma(List(STEPS) { Color.HSBtoRGB(it / STEPS.toFloat(), 0.55f, 1f) })
    }
}
