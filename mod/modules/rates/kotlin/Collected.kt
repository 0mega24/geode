package dev.omega24.geode.module.rates

import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues

/** A line of the list `Collection` in the tab list: ` Spruce Log IX: 16,919/25k`. */
class Collected(val name: String, val level: String, val have: Double, val need: Double) {
    /** Hours to the next level when you get [hourly] of it. */
    fun hours(hourly: Double) = (need - have) / hourly

    companion object {
        private val LINE by HypixelValues.pattern("tab_list.collection")

        /** Those at the top level have no numbers. */
        fun read(lines: List<String>) = lines.mapNotNull { line ->
            LINE.matchEntire(line.plain)?.destructured?.let { (name, level, have, a, need, b) ->
                Collected(name, level, number(have + a), number(need + b))
            }
        }

        private fun number(text: String) = readNumber(text) ?: 0.0
    }
}
