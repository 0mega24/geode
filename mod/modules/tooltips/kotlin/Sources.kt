package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.Stat
import java.math.BigDecimal

/**
 * Where a stat comes from. Hypixel writes the reforge in blue, potato books in yellow and gems in pink; what the bare
 * item and each enchant give stands in the item data. What is left are stars and other upgrades.
 */
object Sources {
    private val CODES = Regex("§.|[\\uE000-\\uF8FF]")
    private val GRANTS = Regex("""Grants \+?([\d.]+)%?[^A-Za-z]*([A-Z][a-z]+(?: [A-Z][a-z]+)*)""")
    private val INCREASES = Regex("""Increases [^A-Za-z]*([A-Z][a-z]+(?: [A-Z][a-z]+)*) by ([\d.]+)%""")
    private val COLORS = listOf('9' to "reforge", 'e' to "potato books", '6' to "Art of War", 'd' to "gems")

    /** The book of Efficiency has no number: it gives 10 Mining Speed and 20 more for each level. */
    fun read(lines: List<String>, base: List<String>, books: List<List<String>>, efficiency: Int = 0): List<String> {
        val bare = base.mapNotNull(Stat::read).associate { it.name to it.value }
        val speed = if (efficiency > 0) listOf("Mining Speed" to BigDecimal(10 + 20 * efficiency)) else emptyList()
        val given = (books.mapNotNull(::given) + speed).groupBy({ it.first }, { it.second })
        val out = lines
            .mapNotNull(Stat::read)
            .distinctBy { it.name }
            .mapNotNull { stat -> line(stat, bare[stat.name], given[stat.name].orEmpty().sumOf { it }) }
        return if (out.isEmpty()) out else listOf("§eWhere it comes from") + out
    }

    /** What one enchant gives; null when that is no plain stat. */
    private fun given(lore: List<String>): Pair<String, BigDecimal>? {
        val text = lore.takeWhile { "Sources:" !in it }.joinToString(" ") { it.replace(CODES, "").trim() }
        GRANTS.find(text)?.let { return it.groupValues[2] to BigDecimal(it.groupValues[1]) }
        return INCREASES.find(text)?.let { it.groupValues[1] to BigDecimal(it.groupValues[2]) }
    }

    /**
     * What an enchant gives only at times, as First Impression, is not in the number on the item. Without the bare item
     * the rest is all of it, and not only the upgrades.
     */
    private fun line(stat: Stat, base: BigDecimal?, given: BigDecimal): String? {
        val sure =
            (base ?: BigDecimal.ZERO) +
                stat.parts.filter { (color, _) -> COLORS.any { it.first == color } }.sumOf { it.second }
        val enchants = if (sure + given > stat.value) BigDecimal.ZERO else given
        val known = buildList {
            base?.let { add("base" to it) }
            if (enchants.signum() != 0) add("enchants" to enchants)
            for ((color, name) in COLORS) stat.parts.filter { it.first == color }.forEach { add(name to it.second) }
        }
        if (known.isEmpty() || (known.size == 1 && known[0].second.compareTo(stat.value) == 0)) return null
        val rest = stat.value - known.sumOf { it.second }
        val all = if (rest.signum() == 0) known else known + ((if (base == null) "item" else "upgrades") to rest)
        return "§7${stat.name}: " + all.joinToString("§8, ") { (name, value) ->
            "§f${if (value.signum() > 0) "+" else ""}${value.stripTrailingZeros().toPlainString()}${stat.unit} §7$name"
        }
    }
}
