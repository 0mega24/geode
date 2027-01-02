package dev.omega24.geode.test

import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.mixin.ChatAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence

/** Old lines are as wide as new ones after a change of the window or of the GUI scale, and you stay where you read. */
class ChatWrapTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
            loud(context, fake)
            counts(context, fake)
            wraps(context, fake)
        }
    }

    /** The bars are as wide as the chat and the text is in its middle, also when its width changes after that. */
    private fun loud(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun rows() = context.computeOnClient<List<Loud>, RuntimeException> { game ->
            (game.gui.hud.chat as ChatAccessor).`geode$lines`().map {
                Loud(words(it), left(game.font, it), game.font.width(it.content()), isBar(it))
            }
        }
        context.settle()
        context.runOnClient<RuntimeException> {
            it.gui.hud.chat
                .clearMessages(false)
        }
        LEVELS.forEach(fake::chat)
        waitFor(context, { "${rows()}" }) { rows().any { "SKYBLOCK LEVEL UP 210 > 211" in it.words } }
        context.takeScreenshot("chat-loud")
        for (part in listOf(1.0, 0.6, 1.0)) {
            val room = context.computeOnClient<Int, RuntimeException> { game ->
                game.options.chatWidth().set(part)
                game.gui.hud.chat
                    .rescaleChat()
                ChatBox.width(ChatComponent.getWidth(part)) + 4
            }
            val seen = rows()
            check(seen.count { it.isBar } == 3) { "two share the bar between them, at $part: $seen" }
            check(seen.all { !it.isBar || it.end == room }) { "a bar is not $room wide: $seen" }
            val off = seen.filter { !it.isBar && it.start + it.end - room !in -2..2 }
            check(off.isEmpty()) { "not in the middle of $room: $off" }
        }
        context.command("chatlines loud left")
        check(rows().all { !it.isBar && (it.start == 0 || it.words.isBlank()) }) { "not at the left: ${rows()}" }
        context.command("chatlines loud reset")
        check(rows().count { it.isBar } == 3) { "the bars do not come back" }
        fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: \u200Clook at me")
        waitFor(context, { "${rows()}" }) { rows().any { "look at me" in it.words } }
        check(rows().count { it.isBar } == 3) { "a player writes a loud line: ${rows()}" }
    }

    /** A row of the chat, and from where to where it has letters. */
    private data class Loud(val words: String, val start: Int, val end: Int, val isBar: Boolean)

    private fun left(font: Font, line: GuiMessage.Line): Int {
        var left = 0
        line.content().accept { _, style, letter ->
            if (letter == ' '.code) left += font.width(FormattedCharSequence.codepoint(letter, style))
            letter == ' '.code
        }
        return left
    }

    private fun isBar(line: GuiMessage.Line): Boolean {
        var isBar = false
        line.content().accept { _, style, _ ->
            isBar = style.isStrikethrough
            isBar
        }
        return isBar
    }

    /** However wide the last word is, the count of a repeated line is in the same row, and the message stays as it was. */
    private fun counts(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val size = SIZES.getValue("3")
        context.window(size.first, size.second, size.third)
        val said = (1..40).map { "§8[§b201§8] §b[MVP§c+§b] Stranger§f: selling my best ${"i".repeat(it * 3)} island" }
        for (line in said) repeat(2) { fake.chat(line) }

        fun rows() = context.computeOnClient<List<String>, RuntimeException> { game ->
            (game.gui.hud.chat as ChatAccessor).`geode$lines`().map(::words)
        }
        waitFor(context, { "${rows().take(3)}" }) { rows().count { it.endsWith("x2") } == said.size }
        val alone = rows().filter { Regex(" *x\\d+").matches(it) }
        check(alone.isEmpty()) { "${alone.size} counts stand alone" }
        val whole = context.computeOnClient<List<String>, RuntimeException> { game ->
            (game.gui.hud.chat as ChatAccessor)
                .`geode$lines`()
                .map { it.parent().content().string }
                .filter { "selling" in it }
        }
        check(whole.none { "\n" in it }) { "what you copy has a break in it" }
    }

    private fun words(line: GuiMessage.Line) = buildString {
        line.content().accept { _, _, letter ->
            appendCodePoint(letter)
            true
        }
    }

    private fun wraps(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun window(name: String) =
            SIZES.getValue(name).let { (width, height, scale) -> context.window(width, height, scale) }

        fun lines(game: Minecraft) = (game.gui.hud.chat as ChatAccessor).`geode$lines`()

        window("3")
        repeat(60) {
            fake
                .chat(
                    "§eLine number $it. §7You received §6$COINS Coins §7and §b123,456 Bits §7from the auction of a drill",
                )
            if (it % 10 == 0) fake.chat(" ".repeat(20) + "§6§lTITLE ${'A' + it / 10}")
        }
        context.input.pressKey { it.keyChat }
        context.settle()
        context.runOnClient<RuntimeException> {
            it.gui.hud.chat
                .scrollChat(30)
        }

        fun lowest() = context.computeOnClient<String, RuntimeException> { game ->
            val at = (game.gui.hud.chat as ChatAccessor).`geode$scroll`()
            lines(game)[at].parent().content().string
        }
        val read = lowest()
        for (name in listOf("6", "small", "3")) {
            window(name)
            val wrong = context.computeOnClient<List<String>, RuntimeException> { game ->
                // The game puts a space before each line that goes on, and does not count it.
                val room = ChatBox.width(ChatComponent.getWidth(game.options.chatWidth().get())) + game.font.width(" ")
                lines(game).filter { game.font.splitter.stringWidth(it.content()) > room }.map {
                    "${game.font.splitter.stringWidth(it.content())} of $room: ${words(it)}"
                }
            }
            check(wrong.isEmpty()) { "${wrong.size} lines do not fit in $name: ${wrong.take(2)}" }
            check(lowest() == read) { "you read $read, and after $name it is ${lowest()}" }
            val off = context.computeOnClient<Int, RuntimeException> { game ->
                val room = ChatBox.width(ChatComponent.getWidth(game.options.chatWidth().get()))
                val title = lines(game).map(::words).first { "TITLE" in it }
                val left = game.font.width(title.takeWhile { it == ' ' })
                room - 2 * left - game.font.width(Component.literal("§lTITLE A"))
            }
            check(off in -8..8) { "the title is $off off the middle in $name" }
        }
        context.setScreen { null }
    }

    private companion object {
        val LEVELS = listOf(
            "  §b§lSKILL LEVEL UP §3Farming §8XXXIII➜§3XXXIV",
            "  §a§lREWARDS",
            "   §8+§c5 Health",
            "   §8+§6450,000 Coins",
            "   §8+§b20 SkyBlock XP",
            "                          §3§lSKYBLOCK LEVEL UP",
            "                             §bLevel §8210 ➡ §8[§b211§8]",
            "                                  §6§lREWARDS",
            "                                 §8+§c5 Health",
            "§3§l" + "▬".repeat(64),
        )
    }
}
