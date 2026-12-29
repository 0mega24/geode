package dev.omega24.geode

import dev.omega24.geode.game.Stat
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.module.tooltips.Compact
import dev.omega24.geode.module.tooltips.Enchants
import kotlin.test.Test
import kotlin.test.assertEquals

/** The lines are those of real items, from recordings. */
class TooltipCompactTest {
    private val enchants = Enchants.load()

    private fun short(lines: List<String>, own: Set<String> = emptySet()) =
        Compact.of(lines, enchants, own) { it.replace(CODE, "").length <= 40 }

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
    fun `enchants are a list of names, and what stands around them stays`() {
        assertEquals(
            listOf(
                "§8Breaking Power 9",
                "",
                "§7Mining Speed: §6+410",
                "",
                "§d§lFlowstate III§7, §9Efficiency V§7, §9Fortune IV",
                "",
                "§7Grants §d+10% §dGemstone Powder§7, and",
            ),
            short(
                listOf(
                    "§8Breaking Power 9",
                    "",
                    "",
                    "§7Mining Speed: §6+410 §9(+10)",
                    "",
                    "§d§lFlowstate III",
                    "§7Consecutive blocks broken grant",
                    "§7of not mining and caps at §a200",
                    "§9Efficiency V",
                    "§7Grants §a+110 §6Mining Speed§7.",
                    "§9Fortune IV",
                    "§7drops.",
                    "",
                    "§7Grants §d+10% §dGemstone Powder§7, and",
                ),
            ),
        )
    }

    @Test
    fun `a long list is packed again, and an enchant that nobody knows yet stays`() {
        assertEquals(
            listOf(
                "§9Sharpness VII§7, §9Critical VI§7,",
                "§9Brand New Thing IV§7, §9§d§lChimera V§7,",
                "§9Looting III",
            ),
            short(listOf("§9Sharpness VII, Critical VI,", "§9Brand New Thing IV", "§9§d§lChimera V§9, Looting III")),
        )
    }

    @Test
    fun `an enchant that game and lore name stands once`() {
        val own = mapOf("Efficiency V" to "efficiency", "Aqua Affinity I" to "aqua_affinity")
        val lore = listOf("Sweep: +25.5", "", "Efficiency X", "Increases how quickly your tool")
        val twice = enchants.twice(own, lore)
        assertEquals(setOf("Efficiency V"), twice)
        // The other one stands only there: it is kept, and the stats below it are not its text.
        val lines = Compact.once(listOf("Treecapitator", "Efficiency V", "Aqua Affinity I") + lore, twice)
        assertEquals(listOf("Treecapitator", "Aqua Affinity I") + lore, lines)
        assertEquals(
            listOf("Treecapitator", "Aqua Affinity I", "Sweep: +25.5", "", "Efficiency X"),
            short(lines, own.keys - twice),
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

    private companion object {
        val CODE = Regex("§.")
    }
}
