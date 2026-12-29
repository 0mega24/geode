package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.Stat

/** The short form of a tooltip. It works on the coded text, and Shift shows the whole. */
object Compact {
    private val CODE = Regex("§.")

    /** Without the first line for each of [twice]: the game writes its own enchantments above the lore. */
    fun once(lines: List<String>, twice: Set<String>): List<String> {
        val left = twice.toMutableSet()
        return lines.filterNot { left.remove(it.replace(CODE, "")) }
    }

    /**
     * Stats without their brackets, enchants as names in as few lines as [fits] allows, and never two empty lines. What
     * follows an enchant is its text up to the next empty line, but not below those of the [game] itself: there the
     * stats begin. Without [enchants] those stay as they are.
     */
    fun of(lines: List<String>, enchants: Enchants?, game: Set<String>, fits: (String) -> Boolean): List<String> {
        val out = mutableListOf<String>()
        val names = mutableListOf<String>()
        for (line in lines) {
            val plain = line.replace(CODE, "")
            if (plain.isBlank()) {
                out += pack(names, fits)
                names.clear()
                if (out.lastOrNull()?.isEmpty() != true) out += ""
                continue
            }
            val found = if (plain in game) null else enchants?.names(line, isFirst = names.isEmpty())
            if (found != null) {
                names += found
            } else if (names.isEmpty()) {
                out += Stat.short(line)
            }
        }
        return out + pack(names, fits)
    }

    private fun pack(names: List<String>, fits: (String) -> Boolean): List<String> {
        val out = mutableListOf<String>()
        for (name in names) {
            val longer = out.lastOrNull()?.let { "$it§7, $name" }
            if (longer != null && fits("$longer,")) {
                out[out.lastIndex] = longer
            } else {
                if (out.isNotEmpty()) out[out.lastIndex] += "§7,"
                out += name
            }
        }
        return out
    }
}
