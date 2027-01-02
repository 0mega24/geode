package dev.omega24.geode.game

import dev.omega24.geode.core.Kind

/** How a level past the highest one is shown. The choices are what something with 134 of 100 levels has. */
object LevelWay {
    const val TRUE = "134"
    const val REST = "100+34"
    const val BOTH = "100 (134)"
    const val WRITTEN = "100"

    /** It was a switch. */
    val KIND = Kind.Choice(
        listOf(TRUE, REST, BOTH, WRITTEN),
        names =
            mapOf(TRUE to "true level", REST to "100+extra", BOTH to "100 (true)", WRITTEN to "SkyBlock level"),
    )

    /** The level that the game has [written], with the [real] one beside it or in its place as [how] says. */
    fun write(written: String, real: Int?, how: String): String {
        val rest = (real ?: return written) - (written.toIntOrNull() ?: return written)
        return when {
            rest <= 0 -> written
            how == TRUE -> "$real"
            how == REST -> "$written+$rest"
            how == BOTH -> "$written ($real)"
            else -> written
        }
    }
}
