package dev.omega24.geode

import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.module.souls.Guide
import dev.omega24.geode.module.souls.SoulCounts
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The texts are those of the tests in SkyHanni. */
class SoulsTest {
    @Test
    fun `the guide tells how many fairy souls you have on each island`() {
        val entries = listOf(
            Guide.Entry("Hub", listOf("§7Fairy Souls: §e80§7/§d80")),
            Guide.Entry("The End", listOf("§7Fairy Souls: §e3§7/§d12")),
            Guide.Entry("Go Back", emptyList()),
        )
        val found = listOf(Guide.Found("Hub", 80, 80), Guide.Found("The End", 3, 12))
        assertEquals(found, Guide.fairies("Fairy Souls Guide", entries))
        assertEquals(emptyList(), Guide.fairies("SkyBlock Menu", entries))
    }

    private fun counts(folder: Path, profile: () -> String) =
        SoulCounts(ProfileFile("souls.json", { folder }, profile))

    private fun SoulCounts.line(island: String) =
        counts(ALL).first { it.island == island }.run { "$have/$all, $unknown unknown" }

    /** The file of version 0.1, a second start, another profile and back. */
    @Test
    fun `souls stay after an update, a restart and a change of the profile`() {
        val folder = createTempDirectory("geode")
        folder.resolve("Mango").createDirectories().resolve("souls.json").writeText(
            """{"hub":["1 2 3","4 5 6"],"the_end":["all"]}""",
        )
        var profile = "Mango"
        val first = counts(folder) { profile }
        assertEquals("2/81, 0 unknown", first.line("Hub"))
        assertEquals("12/12, 0 unknown", first.line("The End"))
        first.take("hub", "7 8 9", true)
        profile = "Apple"
        assertEquals("0/81, 0 unknown", first.line("Hub"))
        first.take("hub", "1 2 3", true)
        profile = "Mango"
        assertEquals("3/81, 0 unknown", first.line("Hub"))
        assertEquals("3/81, 0 unknown", counts(folder) { profile }.line("Hub"), "after a restart")
    }

    @Test
    fun `the guide also counts souls from before Geode, and the tunnels with the mines`() {
        val counts = counts(createTempDirectory("geode")) { "Mango" }
        assertFalse(counts.isGuideSeen)
        counts.take("hub", "1 2 3", true)
        assertEquals(null, counts.here("hub", 81))
        counts.read("Hub", 24, 81)
        assertTrue(counts.isGuideSeen)
        assertEquals("24/81, 23 unknown", counts.line("Hub"))
        // One from before Geode is known by its place now, and a new one is one more.
        counts.take("hub", "4 5 6", false)
        assertEquals("24/81, 22 unknown", counts.line("Hub"))
        counts.take("hub", "7 8 9", true)
        assertEquals("25/81, 22 unknown", counts.line("Hub"))
        assertEquals("25/81", counts.here("hub", 81))
        counts.read("Dwarven Mines", 15, 15)
        assertEquals("15/15, 0 unknown", counts.line("Dwarven Mines"))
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

    private companion object {
        val ALL = mapOf("hub" to 81, "the_end" to 12, "dwarven_mines" to 12, "glacite_tunnels" to 3)
    }
}
