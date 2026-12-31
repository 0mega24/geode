package dev.omega24.geode.module.rates

import dev.omega24.geode.data.HypixelValues

/** A line of the list `Collection` in the tab list: ` Spruce Log IX: 16,919/25k`. */
class Collected(val name: String, val level: String, val have: Double, val need: Double) {
    /** Hours to the next level when you get [hourly] of it. */
    fun hours(hourly: Double) = (need - have) / hourly

    companion object {
        private val CODE = Regex("§.")
        private val LINE by HypixelValues.pattern("tab_list.collection")
        private val SIZE = mapOf("" to 1.0, "k" to 1e3, "M" to 1e6)

        /** Those at the top level have no numbers. */
        fun read(lines: List<String>) = lines.mapNotNull { line ->
            LINE.matchEntire(line.replace(CODE, ""))?.destructured?.let { (name, level, have, a, need, b) ->
                Collected(name, level, number(have, a), number(need, b))
            }
        }

        private fun number(text: String, size: String) = text.replace(",", "").toDouble() * SIZE.getValue(size)
    }
}
