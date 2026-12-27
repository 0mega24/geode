package dev.omega24.geode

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
    fun `missing leaves out what cannot be together`() {
        val missing = enchants.missing("HELMET", setOf("protection", "ultimate_wisdom"))
        assertTrue("Rejuvenate" in missing)
        assertFalse(missing.any { it == "Protection" || it == "Blast Protection" || it == "Legion" })
    }

    @Test
    fun `an enchant with another id in the data is not missing`() {
        assertFalse("Looting" in enchants.missing("SWORD", setOf("looting"), listOf("Chimera V, Looting III")))
        assertTrue("Looting" in enchants.missing("SWORD", setOf("critical"), listOf("Critical VI")))
    }

    @Test
    fun `growing enchants tell the next level`() {
        assertEquals(
            listOf("§7Expertise 3: §f70§7/100"),
            enchants.growing(mapOf("expertise" to 2)) { if (it == "expertise_kills") 70 else null },
        )
    }
}
