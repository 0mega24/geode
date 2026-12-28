package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.Stat

/** Which lines of a tooltip share a row. */
object Rows {
    /**
     * The numbers of the lines, row by row: two stats that follow each other are together. Each line is in it exactly
     * once and in its order, so no text can be lost.
     */
    fun of(lines: List<String>): List<List<Int>> {
        val rows = mutableListOf<List<Int>>()
        var i = 0
        while (i < lines.size) {
            val isPair = i + 1 < lines.size && Stat.isStat(lines[i]) && Stat.isStat(lines[i + 1])
            rows += if (isPair) listOf(i, i + 1) else listOf(i)
            i += if (isPair) 2 else 1
        }
        return rows
    }
}
