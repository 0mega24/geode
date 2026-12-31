package dev.omega24.geode.module.luck

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.ProfileFile
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/** Sums about a drop, so you know what bad luck is. */
class Main : Module() {
    override val page = SettingsPage.TRACKERS
    override val title = "Drop chances"
    override val help = "/geode chance 1/500 300 mf 150 got 2"

    override fun Scope.start() {
        command(
            "chance",
            "1/500 300 mf 150 meter 40% got 2: the chance after 300 tries. A mob's name takes your kills",
            {
                when (it.size) {
                    0 -> listOf("1/500", "0.2%")
                    1 -> kills().keys.toList()
                    else -> listOf("mf", "meter", "got").filter { word -> word !in it }
                }
            },
        ) { line ->
            val kills = kills()
            Chance.answer(line) { name -> kills.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value }
                ?: "§cSuch as: /geode chance 1/500 300 mf 150 got 2, or a mob that you killed for the 300"
        }
    }

    /** Written by the kill counter once a minute, so it is read again each time. */
    private fun kills() = ProfileFile("kills.json").json.entrySet().associate { it.key to it.value.asInt }
}

/**
 * Magic Find works on the chance itself, and what goes past 100% gives more than one. An RNG Meter at [meter], from 0
 * to 1, makes it up to three times as likely, and a full one makes it sure (Athen, SlayerDropsData).
 */
class Chance(base: Double, magicFind: Int = 0, meter: Double = 0.0) {
    val each = if (meter >= 1) 1.0 else base * (1 + magicFind / 100.0) * (1 + 2 * meter)

    /** That you have at least one after [tries]. */
    fun after(tries: Int) = 1 - (1 - each.coerceAtMost(1.0)).pow(tries)

    fun expected(tries: Int) = each * tries

    /** How many tries it takes until [share] of all players have one. */
    fun tries(share: Double) = if (each >= 1) 1 else ceil(ln(1 - share) / ln(1 - each) - 1e-9).toLong()

    /** Which share of all players has fewer than [got] after [tries], and which has more. */
    fun luck(tries: Int, got: Int): Pair<Double, Double> {
        // What is sure is no luck.
        val sure = each.toInt()
        val chance = each - sure
        val lucky = got - sure.toLong() * tries
        if (lucky < 0) return 0.0 to 1.0
        if (lucky > tries) return 1.0 to 0.0
        if (chance == 0.0) return 0.0 to 0.0
        // The chance of exactly n, as a logarithm, because it can be too small for a number.
        var log = tries * ln(1 - chance)
        var fewer = 0.0
        for (n in 0 until lucky) {
            fewer += exp(log)
            log += ln((tries - n).toDouble() / (n + 1)) + ln(chance / (1 - chance))
        }
        return fewer to (1 - fewer - exp(log)).coerceAtLeast(0.0)
    }

    companion object {
        private val LINE = Regex(
            """(?:1/([\d,.]+)|([\d.]+) ?%)(?: ([\d,]+)| (.+?))??""" +
                """(?: mf (\d+))?(?: meter ([\d.]+)%?)?(?: got (\d+))?""",
        )

        /** [kills] tells how many of a mob you have killed. */
        fun answer(text: String, kills: (String) -> Int? = { null }): String? {
            val (one, percent, typed, mob, magicFind, meter, got) =
                LINE.matchEntire(text.trim().lowercase())?.destructured ?: return null
            val tries = if (mob.isEmpty()) typed else "${kills(mob) ?: return null}"
            val base = if (one.isEmpty()) {
                (percent.toDoubleOrNull() ?: return null) / 100
            } else {
                1 / (one.replace(",", "").toDoubleOrNull() ?: return null)
            }
            if (base <= 0 || base > 1) return null
            val chance = Chance(base, magicFind.toIntOrNull() ?: 0, (meter.toDoubleOrNull() ?: 0.0) / 100)
            val need = listOf(.5, .9, .95).joinToString("§7, ") { "${percent(it)}: §f${number(chance.tries(it))}" }
            val lines = mutableListOf("§f${percent(chance.each)} §7for each try", "§7Tries for $need")
            if (tries.isNotEmpty()) {
                val count = tries.replace(",", "").toIntOrNull() ?: return null
                val average = "%.2f".format(Locale.ROOT, chance.expected(count))
                val has = "§f${percent(chance.after(count))} §7have one"
                lines.add(1, "§7After §f${number(count.toLong())}§7: $has, on average §f$average")
                got.toIntOrNull()?.let {
                    val (fewer, more) = chance.luck(count, it)
                    lines.add(2, "§7With §f$it§7: §a${percent(fewer)} §7have fewer, §c${percent(more)} §7have more")
                }
            }
            return lines.joinToString("\n")
        }

        private fun number(value: Long) = "%,d".format(Locale.ROOT, value)

        private fun percent(share: Double) =
            "${"%.3f".format(Locale.ROOT, share * 100).trimEnd('0').trimEnd('.')}%"
    }
}
