package dev.omega24.geode

import dev.omega24.geode.data.SkyItem
import dev.omega24.geode.module.tooltips.Enchants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EnchantsTest {
    private val enchants = Enchants.load()

    @Test
    fun `enchants show how high they are, and other lines stay`() {
        assertEquals("§6Sharpness VII§7, §7Smite II", enchants.color("§9Sharpness VII, Smite II"))
        assertNull(enchants.color("§7Gain §a+5 Strength II"))
        assertNull(enchants.color(""))
    }

    @Test
    fun `an unknown enchant keeps its text, and its line keeps its colours`() {
        assertEquals("§6Sharpness VII§7, §9Brand New Thing IV", enchants.color("§9Sharpness VII, Brand New Thing IV"))
        assertEquals("§9Compact IX §8899,493", enchants.color("§9Compact IX §8899,493")?.replace("§5", "§9"))
        assertEquals(listOf("§9Compact IX"), enchants.names("§9Compact IX §8899,493", isFirst = true))
    }

    @Test
    fun `new enchants come from the item data`() {
        fun book(level: Int, name: String) = SkyItem(
            "BRAND_NEW;$level",
            "§fEnchanted Book",
            listOf("§8Combinable in Anvil", "", "§9$name"),
            "minecraft:enchanted_book",
            0,
            "",
        )
        assertNull(enchants.color("§9Brand New II"))
        enchants.learn(listOf(book(1, "Brand New I"), book(2, "Brand New II")))
        assertEquals("§6Brand New II§7, §7Brand New I", enchants.color("§9Brand New II, §9Brand New I"))
        // A higher level of one that we have, which counts nothing.
        enchants.learn(listOf(book(9, "Sharpness IX")))
        assertEquals("§5Sharpness VIII", enchants.color("§9Sharpness VIII"))
    }

    @Test
    fun `missing leaves out what cannot be together`() {
        val missing = enchants.missing("HELMET", setOf("protection", "ultimate_wisdom"))
        assertTrue("Rejuvenate" in missing)
        assertFalse(missing.any { it == "Protection" || it == "Blast Protection" || it == "Legion" })
    }

    @Test
    fun `an item has one ultimate`() {
        val none = enchants.ultimates("DRILL", setOf("experience"))
        assertTrue("Flowstate" in none, "$none")
        assertFalse(enchants.missing("DRILL", setOf("experience")).any(none::contains))
        assertEquals(emptyList(), enchants.ultimates("DRILL", setOf("ultimate_flowstate")))
        // Its name is on the item, also when our list has another id for it.
        assertEquals(emptyList(), enchants.ultimates("DRILL", setOf("experience"), listOf("Flowstate III")))
    }

    @Test
    fun `an enchant with another id in the data is not missing`() {
        assertFalse("Looting" in enchants.missing("SWORD", setOf("looting"), listOf("Chimera V, Looting III")))
        assertTrue("Looting" in enchants.missing("SWORD", setOf("critical"), listOf("Critical VI")))
    }

    /** Hypixel's own book: "Looting VI ... Applicable on: Axes, Fishing Rods, Mining Tools, Weapons". */
    @Test
    fun `looting goes on each tool and weapon that its book names`() {
        for (type in listOf("AXE", "FISHING_ROD", "PICKAXE", "DRILL", "GAUNTLET", "SWORD", "BOW")) {
            assertTrue("Looting" in enchants.missing(type, setOf("experience")), type)
        }
        assertFalse("Looting" in enchants.missing("HELMET", setOf("growth")))
        // "Applied To: Sword, Longsword, Bow"
        assertTrue("Swarm" in enchants.ultimates("BOW", setOf("power")))
        assertFalse("Swarm" in enchants.ultimates("GAUNTLET", setOf("experience")))
    }

    @Test
    fun `growing enchants tell the next level`() {
        assertEquals(
            listOf("§7Expertise 3: §f70§7/100"),
            enchants.growing(mapOf("expertise" to 2)) { if (it == "expertise_kills") 70 else null },
        )
    }
}
