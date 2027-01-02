package dev.omega24.geode

import dev.omega24.geode.game.Members
import dev.omega24.geode.module.tablist.Pace
import org.junit.jupiter.api.TestFactory
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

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

    private class Answer(val lines: List<String>, val others: List<Int>, val here: Map<Int, String> = emptyMap())

    private fun id(number: Int) = UUID(0, number.toLong())

    /** It says accounts. Only for somebody in this lobby the game knows the name, for others the chat must have said it. */
    @TestFactory
    fun `Hypixel corrects what the chat told`() = table(
        Case(
            "somebody the chat never named is here",
            Answer(emptyList(), listOf(1), mapOf(1 to "One", 2 to "Stranger")),
            listOf("One") to 0,
        ),
        Case("nobody is left", Answer(listOf("One joined the party."), emptyList()), emptyList<String>() to 0),
        Case(
            "one is here and not in the party",
            Answer(listOf("One joined the party.", "Two joined the party."), listOf(2), mapOf(1 to "One", 2 to "Two")),
            listOf("Two") to 0,
        ),
        Case(
            "one is in another lobby",
            Answer(listOf("One joined the party.", "Two joined the party."), listOf(1, 2), mapOf(2 to "Two")),
            listOf("One", "Two") to 1,
        ),
        Case("one without any name", Answer(emptyList(), listOf(1)), emptyList<String>() to 1),
    ) { answer ->
        val party = Members("Me_1")
        answer.lines.forEach { party.read(it) }
        party.correct(answer.others.map(::id).toSet(), false, answer.here.mapKeys { id(it.key) })
        party.names.toList() to party.away.size
    }

    @Test
    fun `the accounts are of the last answer, and gone with the party`() {
        val party = Members("Me_1")
        party.read("One joined the party.")
        assertEquals(emptySet(), party.accounts)
        party.correct(setOf(id(1), id(2)), false, mapOf(id(2) to "Two"))
        assertEquals(setOf(id(1), id(2)), party.accounts)
        party.read("You left the party.")
        assertEquals(emptySet(), party.accounts)
    }

    /** Each of these is a question to Hypixel, so talk is none. */
    @TestFactory
    fun `which lines are news about the party`() = Members("Me_1").let { party ->
        table(
            "[VIP] Other joined the party." gives true,
            "Party > [VIP] Other: hello" gives false,
            "Party > [VIP] Third: hello" gives true,
            "Guild > [VIP] Fourth: hello" gives false,
            "[123] [MVP] Liar: Other has left the party." gives false,
            "Other has left the party." gives true,
            "You found a Flawless Ruby!" gives false,
            "You left the party." gives true,
        ) { party.read(it) }
    }

    /** Hypixel sends the time once in 20 ticks. */
    @TestFactory
    fun `how fast the server runs`() = table(
        Case("too few to say", listOf(0L, 1000, 2000), null),
        Case("as it should", listOf(0L, 1000, 2000, 3000), 20.0),
        Case("half as fast", listOf(0L, 2000, 4000, 6000, 8000, 10_000), 10.0),
    ) { times -> Pace().also { times.forEach(it::tell) }.ticks }
}
