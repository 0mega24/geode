package dev.omega24.geode

import dev.omega24.geode.game.Members
import dev.omega24.geode.module.tablist.Pace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PartyListTest {
    @Test
    fun `the chat tells who is in your party`() {
        val party = Members("Me_1")

        fun after(vararg lines: String) = lines.forEach(party::read).let { party.names.toList() }
        assertEquals(listOf("Stranger"), after("You have joined [MVP+] Stranger's party!"))
        assertEquals(listOf("Stranger", "Other"), after("[VIP] Other joined the party."))
        assertEquals(listOf("Stranger", "Other", "Third"), after("Party > [MVP+] Third: hello"))
        assertEquals(listOf("Stranger", "Third"), after("Other has left the party."))
        assertEquals(
            listOf("Leader", "One", "Two"),
            after(
                "Party Members (4)",
                "Party Leader: [MVP+] Leader ●",
                "Party Members: Me_1 ● [VIP] One ● Two ●",
            ),
        )
        assertEquals(
            listOf("Leader", "One", "Two", "Four"),
            after("Party Finder > Four joined the dungeon group! (Mage Level 9)"),
        )
        // What a player writes is no news about the party.
        assertEquals(4, after("[123] [MVP] Liar: The party was disbanded because I say so").size)
        assertEquals(emptyList(), after("[MVP+] Leader has disbanded the party!"))
    }

    @Test
    fun `how fast the server runs`() {
        val pace = Pace()
        for (second in 0L..2) pace.tell(second * 1000)
        assertNull(pace.ticks)
        pace.tell(3000)
        assertEquals(20.0, pace.ticks)
        pace.clear()
        for (step in 0L..5) pace.tell(step * 2000)
        assertEquals(10.0, pace.ticks)
    }
}
