package dev.omega24.geode

import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Sources
import kotlin.test.Test
import kotlin.test.assertEquals

/** Colours and sources of the lines, as Hypixel writes them. */
class TooltipRowsTest {
    private val enchants = Enchants.load()

    @Test
    fun `colours of enchants change no letter`() {
        val lines = listOf(
            "§9Triple-Strike IV, §9Vampirism V, §9Venomous V",
            "§9Looting VI, §9Luck of the Sea VI, §9Lure VI,",
            "§d§lFlowstate III",
        )
        for (line in lines) {
            val colored = enchants.names(line, isFirst = true)!!.joinToString(", ") { enchants.paint(it, "§z") }
            assertEquals(line.replace(CODE, "").removeSuffix(","), colored.replace(CODE, ""))
        }
    }

    @Test
    fun `sources add up, without what an enchant gives only at times`() {
        assertEquals(
            listOf("§eWhere it comes from", "§7Mining Speed: §f+300 §7base§8, §f+110 §7enchants"),
            Sources.read(listOf("§7Mining Speed: §6+410"), listOf("§7Mining Speed: §6+300"), emptyList(), 5),
        )
        assertEquals(
            listOf("§eWhere it comes from", "§7Sweep: §f+25 §7base§8, §f+0.5 §7upgrades"),
            Sources.read(listOf("§7Sweep: §2+25.5"), listOf("§7Sweep: §2+25"), listOf(listOf("§7Grants §a+5 §2Sweep"))),
        )
    }

    private companion object {
        val CODE = Regex("§.")
    }
}
