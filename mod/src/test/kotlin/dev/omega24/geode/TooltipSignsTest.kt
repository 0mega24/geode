package dev.omega24.geode

import dev.omega24.geode.TooltipItems.item
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Signs
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class TooltipSignsTest {
    @TestFactory
    fun `a kind of a stat has the sign of that stat, and keeps its name`() = table(
        "Wheat Fortune" gives "Farming Fortune",
        "Cocoa Beans Fortune" gives "Farming Fortune",
        "Wild Rose Fortune" gives "Farming Fortune",
        "Ore Fortune" gives "Mining Fortune",
        "Dwarven Metal Fortune" gives "Mining Fortune",
        "Fig Fortune" gives "Foraging Fortune",
        "Mangrove Fortune" gives "Foraging Fortune",
        "Hunter Fortune" gives "Hunting Fortune",
        rule = { kind -> KNOWN.find { Signs.of(it) === Signs.of(kind) && !Signs.isKnown(kind) } },
    ) + table(
        "Combat Wisdom" gives "Mining Wisdom",
        rule = { kind -> "Mining Wisdom".takeIf { Signs.of(it) === Signs.of(kind) } },
    )

    @TestFactory
    fun `these say enough without a name`() =
        each(KNOWN + listOf("Combat Wisdom", "Vitality", "Mending", "Gemstone Fortune")) { stat ->
            "it needs its name".takeIf { !Signs.isKnown(stat) }
        }

    @TestFactory
    fun `each of these has a sign of its own`() = each(OWN) { stat ->
        val sign = Signs.of(stat) ?: return@each "it has none"
        (OWN - stat).find { Signs.of(it) === sign }?.let { "it has that of $it" }
    }

    @Test
    fun `what is no stat has none`() = assertEquals(null, Signs.of("On axes"))

    private fun text(vararg lore: String): String {
        val options = Options().apply { hasEnchantTexts = true }
        return TooltipItems.lines(item("§6Odd Thing", *lore), options = options).flatMap { it.texts }.joinToString(" ")
    }

    @Test
    fun `a long text in capitals after a sign does not stop the module`() {
        val lore = listOf("§6Ability: Odd", "§7Grants \uE053 Abc") + List(100) { "§7" + "Abc ".repeat(14) }
        assertEquals(1 + 100 * 14, Regex("Abc").findAll(text(*lore.toTypedArray())).count())
    }

    /** The same sign of Hypixel is a stat and a kind of mob. */
    @TestFactory
    fun `a text has the sign of the stat that it names`() = each(
        listOf(
            "${Signs.letter("Gemstone Fortune")}${Signs.BESIDE}Gemstone §6Fortune",
            "${Signs.letter("Mining Fortune")}${Signs.BESIDE}Ore",
            "${Signs.letter("Hunting Fortune")}${Signs.BESIDE}Tracking",
            "on§d Elusive",
        ),
    ) { part ->
        val text = text(
            "§6Ability: Odd",
            "§7Grants §6+5\uE053 Gemstone",
            "§6Fortune §7and",
            "§6+5\uE053 Ore Fortune§7 and §d\uE077 Tracking",
            "§7on §d\uE077 Elusive §7mobs.",
        )
        text.takeIf { part !in it }
    }

    private companion object {
        val KNOWN = listOf("Farming Fortune", "Mining Fortune", "Foraging Fortune", "Hunting Fortune")
        val OWN = listOf(
            "Gear Score",
            "Accessory Power",
            "Trophy Chance",
            "Overbloom",
            "Fear",
            "Mana Regen",
            "Rift Time",
            "Pull",
            "Tetanus Chance",
            "Damage",
            "Defense",
            "Health",
            "Pristine",
            "Treasure Chance",
            "Combat Wisdom",
            "Gemstone Fortune",
            "Mining Fortune",
        )
    }
}
