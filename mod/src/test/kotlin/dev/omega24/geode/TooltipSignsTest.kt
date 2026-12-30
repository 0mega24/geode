package dev.omega24.geode

import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Way
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TooltipSignsTest {
    @Test
    fun `a kind of a stat has the sign of that stat, and keeps its name`() {
        val families = mapOf(
            "Farming Fortune" to listOf("Wheat Fortune", "Cocoa Beans Fortune", "Wild Rose Fortune"),
            "Mining Fortune" to listOf("Ore Fortune", "Dwarven Metal Fortune"),
            "Foraging Fortune" to listOf("Fig Fortune", "Mangrove Fortune"),
            "Hunting Fortune" to listOf("Hunter Fortune"),
        )
        for ((stat, kinds) in families) {
            assertTrue(Signs.isKnown(stat), stat)
            for (kind in kinds) {
                assertSame(Signs.of(stat), assertNotNull(Signs.of(kind), kind), kind)
                assertFalse(Signs.isKnown(kind), kind)
            }
        }
        assertSame(Signs.of("Mining Wisdom"), Signs.of("Combat Wisdom"))
        // Those that had one before the others need no name.
        for (stat in listOf("Combat Wisdom", "Vitality", "Mending")) assertTrue(Signs.isKnown(stat), stat)
        // It has a sign of its own.
        assertTrue(Signs.isKnown("Gemstone Fortune") && Signs.of("Gemstone Fortune") !== Signs.of("Mining Fortune"))
    }

    @Test
    fun `new stats have a sign, and what is no stat has none`() {
        val new = listOf(
            "Gear Score",
            "Accessory Power",
            "Trophy Chance",
            "Overbloom",
            "Fear",
            "Mana Regen",
            "Rift Time",
            "Pull",
            "Tetanus Chance",
        ).map { assertNotNull(Signs.of(it), it) }
        val old = listOf("Damage", "Defense", "Health", "Pristine", "Treasure Chance", "Combat Wisdom").map(Signs::of)
        assertEquals(new.size + old.size, (new + old).distinct().size)
        assertNull(Signs.of("On axes"))
    }

    @Test
    fun `a long text in capitals after a sign does not stop the module`() {
        val enchants = Enchants.load()
        val lore = listOf("§6Ability: Odd", "§7Grants \uE053 Abc") + List(100) { "§7" + "Abc ".repeat(14) }
        val blocks = Reader(enchants).read(listOf("§6Odd Thing") + lore, emptySet(), isItem = true, isPet = false)
        val text = View.text(View(Way(hasTexts = true), enchants).short(blocks)).joinToString(" ")
        assertEquals(1 + 100 * 14, Regex("Abc").findAll(text).count())
    }

    @Test
    fun `a text has the sign of the stat that it names`() {
        val enchants = Enchants.load()
        val lore =
            listOf(
                "§6Ability: Odd",
                "§7Grants §6+5\uE053 Gemstone",
                "§6Fortune §7and",
                "§6+5\uE053 Ore Fortune§7 and §d\uE077 Tracking",
                "§7on §d\uE077 Elusive §7mobs.",
            )
        val blocks = Reader(enchants).read(listOf("§6Odd Thing") + lore, emptySet(), isItem = true, isPet = false)
        val text = View.text(View(Way(hasTexts = true), enchants).short(blocks)).joinToString(" ")
        assertTrue("${Signs.letter("Gemstone Fortune")}${Signs.BESIDE}Gemstone §6Fortune" in text, text)
        assertTrue("${Signs.letter("Mining Fortune")}${Signs.BESIDE}Ore" in text, text)
        // The same sign of Hypixel is a stat and a kind of mob.
        assertTrue("${Signs.letter("Hunting Fortune")}${Signs.BESIDE}Tracking" in text, text)
        assertTrue("on§d Elusive" in text, text)
    }
}
