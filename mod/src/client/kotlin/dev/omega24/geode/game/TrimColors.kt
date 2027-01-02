package dev.omega24.geode.game

import net.minecraft.util.ARGB

/** The colors of a trim, from the lightest shade of its pattern to the darkest. */
object TrimColors {
    /** From light to dark, as the game has [count] of them for a material. */
    fun shades(color: Int, count: Int) = List(count) { i ->
        val place = i / (count - 1.0)
        ARGB.opaque(
            if (place < LIGHT) {
                ARGB.srgbLerp(((LIGHT - place) * SHINE / LIGHT).toFloat(), color, WHITE)
            } else {
                ARGB.scaleRGB(color, (1 - (place - LIGHT) * DARK).toFloat())
            },
        )
    }

    /**
     * Most patterns have half of the shades, so [colors] go over those that are [there], and all of them are seen. In a
     * [turn] from 0 to 1 they run through the shades, back and forth, and end where they began.
     */
    fun spread(colors: List<Int>, there: List<Boolean>, turn: Double = 0.0): List<Int> {
        val last = (there.count { it } - 1).coerceAtLeast(1)
        return there.indices.map { i ->
            val place = there.take(i).count { it } / last.toDouble() - 2 * turn
            ARGB.opaque(colors.colorAt(place * colors.lastIndex))
        }
    }

    private const val WHITE = -1

    /** Where the color itself is, how white the lightest shade is, and how dark the last one. */
    private const val LIGHT = 1 / 7.0
    private const val SHINE = 0.4
    private const val DARK = 0.95
}
