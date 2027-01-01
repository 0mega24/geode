package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.plain
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatTab
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.ui.TabWriter
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents

/** A tab of your own has the lines of its rule, counts them, and says where your words go. */
class ChatTabsTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        val sent = ArrayList<String>()
        ClientSendMessageEvents.COMMAND.register { sent += it }

        fun lines() = context.on { ChatBox.all.indices.mapNotNull(ChatBox::line) }.distinct()
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            // The events of SkyBlock go by the real clock, and one that is near is a line in the chat.
            context.command("timers off")
            context.window(2576, 1415, 4)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            waitFor(context, { "not on SkyBlock" }) { context.on { ChatBox.isOurs } }
            context.command("rules tabs Trades = /boat|sword/ public > /ac, Waves = wave")
            fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: selling a boat")
            fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: a wave to you")
            fake.chat("§2Guild §8> §b[MVP§c+§b] Stranger§f: this boat is not for sale")
            waitFor(context, { "${lines()}" }) { lines().any { "not for sale" in it } }
            val counts = context.on { OpenTabs.heard.unseen.mapKeys { it.key.title } }
            check(counts == mapOf("Trades" to 1, "Waves" to 1, "Guild" to 1)) { "new: $counts" }

            context.input.pressKey { it.keyChat }
            context.settle()
            context.on { OpenTabs.only = OpenTabs.own.first() }
            check("selling a boat" in lines().single()) { "of the trades: ${lines()}" }
            check(context.on { TabWriter.target } == "to /ac") { "you write ${context.on { TabWriter.target }}" }
            context.input.typeChars("how much")
            context.settle()
            context.takeScreenshot("chat-tabs-own")
            context.input.pressKey(InputConstants.KEY_RETURN)
            waitFor(context, { "sent: $sent" }) { sent == listOf("ac how much") }
            context.command("rules tabs reset")
            check(context.on { OpenTabs.all } == ChatTab.entries) { "a tab is left" }
            words(context, fake)
            context.command("timers on")
        }
    }

    /** What a player meant with marks and emotes; what Hypixel says stays as it is. */
    private fun words(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun last() = context.on { ChatBox.line(0)?.plain }
        val said = "this is **bold**, *italic* and ~~struck~~ <3 :star: o/ :shrug:"
        fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: $said")
        waitFor(context, { "${last()}" }) { last()?.endsWith(said) == true }
        for (name in listOf("markdown", "emotes")) context.command("chatlines $name on")
        fake.chat("§9Party §8> §b[MVP§c+§b] Stranger§f: $said")
        waitFor(context, { "${last()}" }) { "this is bold, italic and struck ❤ ✮" in last().orEmpty() }
        fake.chat("§eThe server says **this** :star:")
        waitFor(context, { "${last()}" }) { last()?.endsWith("says **this** :star:") == true }
        context.takeScreenshot("chat-words")
        for (name in listOf("markdown", "emotes")) context.command("chatlines $name reset")
    }
}
