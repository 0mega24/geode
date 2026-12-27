package dev.omega24.geode

import dev.omega24.geode.game.Place
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class PlaceTest {
    @Test
    fun `reads island and area`() {
        val tab = listOf("Players (12)", "Info", "Area: Crystal Hollows", " Server: mini12A")
        assertEquals(
            Place("Crystal Hollows", "Jungle Temple"),
            Place.read(listOf("SKYBLOCK", "Early Winter 3rd", " ⏣ Jungle Temple"), tab),
        )
        assertEquals(Place("The Rift", "Wyld Woods"), Place.read(listOf(" ф Wyld Woods"), listOf("Area: The Rift")))
        assertEquals(
            Place("Catacombs", "The Catacombs (F7)"),
            Place.read(listOf(" ⏣ The Catacombs (F7)"), listOf("Dungeon: Catacombs")),
        )
        assertFalse(Place.read(listOf("HYPIXEL", "Rank: MVP"), listOf("Someone")).inSkyBlock)
    }
}
