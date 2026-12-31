package dev.omega24.geode

import dev.omega24.geode.core.plain
import dev.omega24.geode.game.ChatSource
import dev.omega24.geode.game.Prompt
import dev.omega24.geode.hud.HeardLines
import dev.omega24.geode.module.tabs.Channel
import dev.omega24.geode.module.tabs.withCommands
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.resources.Identifier
import org.junit.jupiter.api.TestFactory
import java.util.Optional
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
        val heard = HeardLines().apply { add(party, ChatSource.PARTY, "Somebody") }
        val again = HeardLines().apply { again(heard.keep()) }
        for (lines in listOf(heard, again)) {
            assertEquals(listOf(ChatSource.PARTY, null), listOf(party, other).map(lines::source))
            assertEquals(listOf("Somebody", null), listOf(party, other).map(lines::name))
        }
    }

    /** The words, commands and ids are from Skyblocker and CaribouStonks (both LGPL-3.0). */
    @TestFactory
    fun `a click says yes, or the only answer`() = table(
        Case("yes and no", listOf("[YES]" to "/chatprompt a yes", "[NO]" to "/chatprompt a no"), "[YES]"),
        Case("no first", listOf("[NO]" to "/chatprompt a no", "[YES]" to "/chatprompt a yes"), "[YES]"),
        Case("an answer in two pieces", listOf("[PICK" to CALL, " UP]" to CALL), "[PICKUP]"),
        Case("only a no", listOf("[NO]" to "/chatprompt a no"), null),
        Case("two answers without a yes", listOf("[TEA]" to "/chatprompt a 1", "[MILK]" to "/chatprompt a 2"), null),
        Case("another command", listOf("[YES]" to "/warp hub"), null),
        Case("after a slayer boss", listOf("RNG Meter" to CALL), null),
    ) { pieces ->
        val line = Component.literal("A question: ")
        for ((words, command) in pieces) {
            line.append(Component.literal(words).withStyle { it.withClickEvent(ClickEvent.RunCommand(command)) })
        }
        Prompt { 0 }.apply { read(line) }.answer?.words
    }

    @Test
    fun `a question waits ten seconds and takes one answer`() {
        var time = 0L
        val prompt = Prompt { time }
        val click = ClickEvent.Custom(Identifier.parse("skyblock:dialogue_response"), Optional.empty())
        val line = Component.literal("[GIVE ITEM]").withStyle { it.withClickEvent(click) }
        prompt.read(line)
        prompt.read(Component.literal("Warping..."))
        assertEquals(click, prompt.answer?.click)
        prompt.forget()
        assertEquals(null, prompt.answer)
        prompt.read(line)
        time = 10_000
        assertEquals(null, prompt.answer)
    }

    /** A piece keeps what it showed before, and gets the command of the whole line when it has none of its own. */
    @Test
    fun `pointing at a click shows what it does`() {
        val line = Component
            .empty()
            .append(
                Component.literal("Somebody").withStyle {
                    it.withHoverEvent(HoverEvent.ShowText(Component.literal("Rank")))
                },
            ).append(": hi")
            .withStyle { it.withClickEvent(ClickEvent.RunCommand("/visit Somebody")) }
        val shown = line.withCommands()

        fun hover(text: Component) = (text.style.hoverEvent as? HoverEvent.ShowText)?.value?.string
        assertEquals(line.string, shown.string)
        assertEquals("Click: /visit Somebody", hover(shown)?.plain)
        assertEquals("Rank\nClick: /visit Somebody", hover(shown.siblings[0])?.plain)
        assertEquals(shown, shown.withCommands())
    }

    private companion object {
        const val CALL = "/cb 01234567-89ab-cdef-0123-456789abcdef"
        const val MOVED = "You are not in a party and were moved to the ALL channel."
        const val THREE = 3 * 60_000L
    }
}
