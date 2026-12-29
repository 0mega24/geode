package dev.omega24.geode

import dev.omega24.geode.game.Stat
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Way
import kotlin.test.Test
import kotlin.test.assertEquals

/** The lines are those of real items, from recordings. */
class TooltipCompactTest {
    private val enchants = Enchants.load()

    @Test
    fun `a stat keeps its number and loses the brackets`() {
        assertEquals("§7Mining Fortune: §6+55", Stat.short("§7Mining Fortune: §6+55 §d(+10)"))
        assertEquals("§7Strength: §c+182", Stat.short("§7Strength: §c+182 §e(+30) §9(+40)§d (+12)"))
        assertEquals("§7Crit Chance: §c+11.3%", Stat.short("§7Crit Chance: §c+11.3% §9(+6%) §d(+14.52%)"))
        for (other in listOf("§7Sweep: §2+25.5", "§7Fuel: §23,000§8/3k", "§7Grants (+5) more", "")) {
            assertEquals(other, Stat.short(other))
        }
    }

    @Test
    fun `an enchant that game and lore name stands once`() {
        val own = mapOf("Efficiency V" to "efficiency", "Aqua Affinity I" to "aqua_affinity")
        val lore = listOf("Sweep: +25.5", "", "Efficiency X", "Increases how quickly your tool")
        val twice = enchants.twice(own, lore)
        assertEquals(setOf("Efficiency V"), twice)
        // The other one stands only there: it is kept, and the stats below it are not its text.
        val lines = Reader.once(listOf("Treecapitator", "Efficiency V", "Aqua Affinity I") + lore, twice)
        assertEquals(listOf("Treecapitator", "Aqua Affinity I") + lore, lines)
        val blocks = Reader.read(lines, enchants, own.keys - twice, isItem = true, isPet = false)
        assertEquals(
            listOf("Treecapitator", "Aqua Affinity I", "", "§7Sweep: +25.5", "", "Efficiency X"),
            View.text(View(Way(), enchants).short(blocks)),
        )
    }

    @Test
    fun `a tooltip is as large as you want, smaller when it is tall, and never below half`() {
        // The window of the user: 240 high at scale 6, less the strip.
        assertEquals(4, TallTooltip.dots(6, 70, 222, 200))
        assertEquals(3, TallTooltip.dots(6, 70, 222, 400))
        assertEquals(3, TallTooltip.dots(6, 70, 222, 4000))
        assertEquals(6, TallTooltip.dots(6, 100, 222, 100))
        assertEquals(2, TallTooltip.dots(3, 70, 334, 4000))
        assertEquals(1, TallTooltip.dots(1, 70, 334, 4000))
    }
}
