package dev.omega24.geode

import dev.omega24.geode.game.Members
import dev.omega24.geode.module.tablist.Pace
import org.junit.jupiter.api.TestFactory

class PartyListTest {
    /** One line after the other, each with who is in the party then. */
    @TestFactory
    fun `the chat tells who is in your party`() = Members("Me_1").let { party ->
        table(
            listOf("You have joined [MVP+] Stranger's party!") gives listOf("Stranger"),
            listOf("[VIP] Other joined the party.") gives listOf("Stranger", "Other"),
            listOf("Party > [MVP+] Third: hello") gives listOf("Stranger", "Other", "Third"),
            listOf("Other has left the party.") gives listOf("Stranger", "Third"),
            listOf(
                "Party Members (4)",
                "Party Leader: [MVP+] Leader ●",
                "Party Members: Me_1 ● [VIP] One ● Two ●",
            ) gives listOf("Leader", "One", "Two"),
            listOf("Party Finder > Four joined the dungeon group! (Mage Level 9)") gives
                listOf("Leader", "One", "Two", "Four"),
            // What a player writes is no news about the party.
            listOf("[123] [MVP] Liar: The party was disbanded because I say so") gives
                listOf("Leader", "One", "Two", "Four"),
            listOf("[MVP+] Leader has disbanded the party!") gives emptyList(),
        ) { lines -> lines.forEach(party::read).let { party.names.toList() } }
    }

    /** Only the leader can warp and transfer. As long as nobody knows who leads, you might. */
    @TestFactory
    fun `the chat tells whether you lead`() = Members("Me_1").let { party ->
        table(
            listOf("Party > [MVP+] Third: hello") gives true,
            listOf("You have joined [MVP+] Stranger's party!") gives false,
            listOf("The party was transferred to Me_1 by [MVP+] Stranger") gives true,
            listOf("The party was transferred to [VIP] Other because Me_1 left") gives false,
            listOf("Party Leader: [MVP+] Me_1 ●", "Party Members: [VIP] One ●") gives true,
            listOf("Party Leader: [MVP+] Leader ●") gives false,
            listOf("[123] [MVP] Liar: Party Leader: Me_1 ●") gives false,
            listOf("You are not in a party.") gives true,
        ) { lines -> lines.forEach(party::read).let { party.canLead } }
    }

    /** Hypixel sends the time once in 20 ticks. */
    @TestFactory
    fun `how fast the server runs`() = table(
        Case("too few to say", listOf(0L, 1000, 2000), null),
        Case("as it should", listOf(0L, 1000, 2000, 3000), 20.0),
        Case("half as fast", listOf(0L, 2000, 4000, 6000, 8000, 10_000), 10.0),
    ) { times -> Pace().also { times.forEach(it::tell) }.ticks }
}
