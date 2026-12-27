package dev.omega24.geode

import dev.omega24.geode.core.pairs
import dev.omega24.geode.module.menu.Costs
import dev.omega24.geode.module.menu.Notes
import dev.omega24.geode.module.slots.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The texts are those of the real menus, from a recording. */
class MenuTextTest {
    @Test
    fun `the price of an offer is read`() {
        val end = listOf("", "Click to trade!", "Right-click for more trading options!")
        assertEquals("8", Costs.of(listOf("COMMON", "", "Cost", "8 Coins") + end))
        assertEquals("25k", Costs.of(listOf("Cost", "25,000 Coins") + end))
        assertEquals("25k +1", Costs.of(listOf("Cost", "Jungle Key x2", "25,000 Coins") + end))
        assertEquals("42 Exp Levels", Costs.of(listOf("Combine the items", "", "Cost", "42 Exp Levels")))
        assertNull(Costs.of(listOf("Click items in your inventory to sell")))
    }

    @Test
    fun `a button of the SkyBlock menu says what matters`() {
        assertEquals("average 32.2", Notes.of("Your Skills", listOf("rewards.", "32.2 Skill Avg. (non-cosmetic)")))
        assertEquals("74/91", Notes.of("Collections", listOf("Collections Unlocked: 81.3%", "        74/91")))
        assertEquals("52/100 XP", Notes.of("SkyBlock Leveling", listOf("Progress to Level 152:", "     52/100 XP")))
        assertEquals("Sheep", Notes.of("Pets", listOf("Selected pet: Sheep")))
        assertEquals("§cnot active", Notes.of("Booster Cookie", listOf("Status: Not active!")))
        val next = listOf("Next Event: 447th Election Booth Opens", "Starting in: 18h 10m 10s")
        assertEquals("§618h 10m §7Election Booth Opens", Notes.of("Calendar and Events", next))
        assertNull(Notes.of("Your Bags", listOf("Different bags allow you to store")))
    }

    @Test
    fun `the state of a thing is read from its text`() {
        assertEquals(State.CLAIM, State.of("Commission #1", listOf("COMPLETED", "", "Click to claim rewards!")))
        assertEquals(State.NEW, State.of("Commission #3 NEW", listOf("Progress", "   0%")))
        assertNull(State.of("Commission #2", listOf("Rewards", "   90%")))
        assertEquals(State.DONE, State.of("Mining LX", listOf("Max Skill level reached!")))
        assertEquals(State.CHOSEN, State.of("Slot 2: Equipped", listOf("Slot 2: Equipped")))
        assertEquals(State.LOCKED, State.of("Gift Milestone X", listOf("Rewards:", " 1 North Star", "Locked")))
        assertNull(State.of("Quests & Chapters", listOf("Complete tasks within a Chapter to")))
    }

    @Test
    fun `buttons are read as you write them`() {
        assertEquals(listOf("Craft" to "/craft", "Pets" to "/pets"), pairs("Craft = /craft,Pets=/pets, , x ="))
    }
}
