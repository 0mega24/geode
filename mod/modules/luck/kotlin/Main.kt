package dev.omega24.geode.module.luck

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow

/** Sums about a drop, so you know what bad luck is. */
class Main : Module() {
    override val page = Page.TRACKERS
    override val title = "Chance of a drop"
    override val help = "/geode chance 1/500 300: how likely it is after 300 tries. Add mf 150 for your Magic Find"

    override fun Scope.start() {
        command(
            "chance",
            "1/500 300 mf 150: the chance after 300 tries with 150 Magic Find",
            {
                if (it.isEmpty()) {
                    listOf("1/500", "0.2%")
                } else if (it.size == 2) {
                    listOf("mf")
                } else {
                    emptyList()
                }
            },
        ) { Chance.answer(it) ?: "§cSuch as: /geode chance 1/500 300 mf 150" }
    }
}

/** Magic Find works on the chance itself, and what goes past 100% gives more than one. */
class Chance(base: Double, magicFind: Int = 0) {
    val each = base * (1 + magicFind / 100.0)

    /** That you have at least one after [tries]. */
    fun after(tries: Int) = 1 - (1 - each.coerceAtMost(1.0)).pow(tries)

    fun expected(tries: Int) = each * tries

    /** How many tries it takes until [share] of all players have one. */
    fun tries(share: Double) = if (each >= 1) 1 else ceil(ln(1 - share) / ln(1 - each) - 1e-9).toLong()

    companion object {
        private val LINE = Regex("""(?:1/([\d,.]+)|([\d.]+) ?%)(?: ([\d,]+))?(?: mf (\d+))?""")

        fun answer(text: String): String? {
            val (one, percent, tries, magicFind) = LINE.matchEntire(text.trim().lowercase())?.destructured
                ?: return null
            val base = if (one.isEmpty()) {
                (percent.toDoubleOrNull() ?: return null) / 100
            } else {
                1 / (one.replace(",", "").toDoubleOrNull() ?: return null)
            }
            if (base <= 0 || base > 1) return null
            val chance = Chance(base, magicFind.toIntOrNull() ?: 0)
            val need = listOf(.5, .9, .95).joinToString("§7, ") { "${percent(it)}: §f${number(chance.tries(it))}" }
            val lines = mutableListOf("§f${percent(chance.each)} §7for each try", "§7Tries for $need")
            if (tries.isNotEmpty()) {
                val count = tries.replace(",", "").toIntOrNull() ?: return null
                val average = "%.2f".format(Locale.ROOT, chance.expected(count))
                val has = "§f${percent(chance.after(count))} §7have one"
                lines.add(1, "§7After §f${number(count.toLong())}§7: $has, on average §f$average")
            }
            return lines.joinToString("\n")
        }

        private fun number(value: Long) = "%,d".format(Locale.ROOT, value)

        private fun percent(share: Double) =
            "${"%.3f".format(Locale.ROOT, share * 100).trimEnd('0').trimEnd('.')}%"
    }
}
