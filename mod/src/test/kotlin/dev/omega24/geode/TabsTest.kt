package dev.omega24.geode

import dev.omega24.geode.game.ChatSource
import dev.omega24.geode.hud.HeardLines
import dev.omega24.geode.module.tabs.Channel
import net.minecraft.network.chat.Component
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class TabsTest {
    private val conversation =
        "Opened a chat conversation with [MVP+] Somebody for the next 5 minutes. Use /chat a to leave"

    /** The lines are from CurrentChatDisplay of SkyHanni (LGPL-2.1). Each one comes three minutes after the last. */
    @TestFactory
    fun `the channel is what Hypixel said last`() = table(
        Case("nothing said yet", listOf("Welcome to Hypixel SkyBlock!"), null),
        Case("a channel", listOf("You are now in the PARTY channel"), "Party"),
        Case("out of the party", listOf("You are now in the PARTY channel", MOVED), "All"),
        Case("a player", listOf(conversation), "Somebody"),
        Case("a player who is silent", listOf(conversation, "Warping...", "Warping..."), null),
        Case("a player who writes", listOf(conversation, "From [MVP+] Somebody: hi", "Warping..."), "Somebody"),
        Case("a person who says it", listOf("[MVP+] Somebody: You are now in the PARTY channel"), null),
    ) { lines ->
        var time = -THREE
        val channel = Channel { time }
        lines.forEach {
            time += THREE
            channel.read(it)
        }
        channel.name
    }

    /** Two lines with the same words stay two, and new code in a running game knows them again. */
    @Test
    fun `a line keeps its channel`() {
        val (party, other) = List(2) { Component.literal("Somebody: hi") }
        val heard = HeardLines().apply { add(party, ChatSource.PARTY, isPerson = true) }
        val again = HeardLines().apply { again(heard.keep()) }
        for (lines in listOf(heard, again)) {
            assertEquals(listOf(ChatSource.PARTY, null), listOf(party, other).map(lines::source))
            assertEquals(listOf(true, false), listOf(party, other).map(lines::isPerson))
        }
    }

    private companion object {
        const val MOVED = "You are not in a party and were moved to the ALL channel."
        const val THREE = 3 * 60_000L
    }
}
