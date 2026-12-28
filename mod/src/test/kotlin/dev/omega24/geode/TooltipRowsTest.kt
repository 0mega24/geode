package dev.omega24.geode

import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Rows
import dev.omega24.geode.module.tooltips.Sources
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Items as Hypixel writes them. */
class TooltipRowsTest {
    private val enchants = Enchants.load()
    private val items = listOf(
        emptyList(),
        listOf("Health: +10"),
        listOf(
            "Health: +149.2 (+314.65)",
            "Defense: +136.6 (+282.1)",
            "Crit Chance: +11.3% (+6%) (+14.52%)",
            "",
            "RARE",
        ),
        listOf("Breaking Power 9", "", "Mining Speed: +2,110 (+75) (+75)", "Mining Fortune: +235", "", "Efficiency X"),
        listOf(
            "Damage: +55",
            "Strength: +16.5",
            "Damage: text",
            "Sweep: +28.05",
            "Fuel: 9,280/25k",
            "Sweep: +1",
            "Pull: +5",
        ),
    )

    @Test
    fun `each line stays once and in its order`() {
        for (lines in items) assertEquals(lines.indices.toList(), Rows.of(lines).flatten())
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3), listOf(4)), Rows.of(items[2]))
    }

    @Test
    fun `colours of enchants change no letter`() {
        val lines = listOf(
            "§9Triple-Strike IV, §9Vampirism V, §9Venomous V",
            "§9Looting VI, §9Luck of the Sea VI, §9Lure VI,",
            "§d§lFlowstate III",
        )
        for (line in lines) {
            val colored = enchants.color(line, "§z")
            assertTrue(colored != null, line)
            assertEquals(line.replace(CODE, ""), colored.replace(CODE, ""))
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
