package dev.omega24.geode

import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Sources
import dev.omega24.geode.module.tooltips.plain
import org.junit.jupiter.api.TestFactory

/** Colours and sources of the lines, as Hypixel writes them. */
class TooltipRowsTest {
    private val enchants = Enchants.load()

    @TestFactory
    fun `colours of enchants change no letter`() = table(
        "§9Triple-Strike IV, §9Vampirism V, §9Venomous V" gives "Triple-Strike IV, Vampirism V, Venomous V",
        "§9Looting VI, §9Luck of the Sea VI, §9Lure VI," gives "Looting VI, Luck of the Sea VI, Lure VI",
        "§d§lFlowstate III" gives "Flowstate III",
        rule = { line -> enchants.names(line, isFirst = true)?.joinToString { plain(enchants.paint(it, "§z")) } },
    )

    private class Given(val now: String, val base: String, val texts: List<List<String>>, val efficiency: Int = 0)

    @TestFactory
    fun `sources add up, without what an enchant gives only at times`() = table(
        Case(
            "the enchant that has no number in its book",
            Given("§7Mining Speed: §6+410", "§7Mining Speed: §6+300", emptyList(), efficiency = 5),
            "§eWhere it comes from|§7Mining Speed: §f+300 §7base§8, §f+110 §7enchants",
        ),
        Case(
            "an enchant that gives more",
            Given("§7Sweep: §2+25.5", "§7Sweep: §2+25", listOf(listOf("§7Grants §a+5 §2Sweep"))),
            "§eWhere it comes from|§7Sweep: §f+25 §7base§8, §f+0.5 §7upgrades",
        ),
        rule = { given ->
            Sources.read(listOf(given.now), listOf(given.base), given.texts, given.efficiency).joinToString("|")
        },
    )
}
