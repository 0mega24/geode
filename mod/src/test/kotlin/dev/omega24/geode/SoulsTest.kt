package dev.omega24.geode

import dev.omega24.geode.module.souls.Guide
import kotlin.test.Test
import kotlin.test.assertEquals

/** The texts are those of the tests in SkyHanni. */
class SoulsTest {
    @Test
    fun `an island with all fairy souls is complete`() {
        val entries = listOf(
            Guide.Entry("Hub", listOf("§7Fairy Souls: §e80§7/§d80")),
            Guide.Entry("The End", listOf("§7Fairy Souls: §e3§7/§d12")),
            Guide.Entry("Go Back", emptyList()),
        )
        assertEquals(listOf("Hub"), Guide.complete("Fairy Souls Guide", entries))
        assertEquals(emptyList(), Guide.complete("SkyBlock Menu", entries))
    }

    @Test
    fun `the guide of the Rift tells of each soul`() {
        val entries = listOf(
            Guide.Entry("✔ Enigma: Woods Flower Pot", listOf("§7Found")),
            Guide.Entry("Enigma: Tough Bark", listOf("§7Somewhere", "§c✖ §cNot completed yet!")),
            Guide.Entry("Enigma: Wither Cage", listOf("§7No word about it")),
            Guide.Entry("Close", emptyList()),
        )
        assertEquals(
            mapOf("Woods Flower Pot" to true, "Tough Bark" to false),
            Guide.enigmas("Rift Guide ➜ Enigma Souls", entries),
        )
        assertEquals(emptyMap(), Guide.enigmas("Rift Guide", entries))
    }
}
