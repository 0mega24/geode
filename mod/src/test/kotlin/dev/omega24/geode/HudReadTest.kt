package dev.omega24.geode

import dev.omega24.geode.module.gear.Worn
import dev.omega24.geode.module.music.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HudReadTest {
    @Test
    fun `the player line is a song only while it plays`() {
        assertEquals(Song("A, B", "Onetwo"), Song.read("Playing\tA, B\tOne\ttwo"))
        assertEquals(Song("", "cPodcast"), Song.read("Playing\t\t§cPodcast"))
        for (line in listOf("", "Paused\tA\tB", "Playing\tA\t", "No players found")) assertNull(Song.read(line), line)
    }

    @Test
    fun `equipment is found in each menu that shows it`() {
        assertEquals(listOf(10, 19, 28, 37), Worn.slots("(1/3) Loadouts") { false })
        assertEquals(listOf(2, 11, 20, 29), Worn.slots("(1/2) Equipment Sets") { it == 38 })
        assertNull(Worn.slots("(1/2) Equipment Sets") { false })
        assertNull(Worn.slots("Chest") { true })
    }
}
