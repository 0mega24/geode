package dev.omega24.geode.test

import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.mixin.ChatAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component

/** Old lines are as wide as new ones after a change of the window or of the GUI scale, and you stay where you read. */
class ChatWrapTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
            wraps(context, fake)
        }
    }

    private fun wraps(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun window(name: String) = SIZES.getValue(name).let { (width, height, scale) ->
            context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
            context.input.resizeWindow(width, height)
            context.waitTicks(3)
        }

        fun lines(game: Minecraft) = (game.gui.hud.chat as ChatAccessor).`geode$lines`()

        fun words(line: GuiMessage.Line) = buildString {
            line.content().accept { _, _, letter ->
                appendCodePoint(letter)
                true
            }
        }
        window("3")
        repeat(60) {
            fake
                .chat(
                    "§eLine number $it. §7You received §6$COINS Coins §7and §b123,456 Bits §7from the auction of a drill",
                )
            if (it % 10 == 0) fake.chat(" ".repeat(20) + "§6§lTITLE ${'A' + it / 10}")
        }
        context.input.pressKey { it.keyChat }
        context.waitTicks(3)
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
            context.takeScreenshot("chat-wrap-$name")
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
        context.waitTicks(3)
        for (name in listOf("6", "small")) {
            window(name)
            context.takeScreenshot("chat-wrap-closed-$name")
        }
    }
}
