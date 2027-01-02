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

        fun lines() = lines(context)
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

            // The chat keeps what the test before typed and did not send.
            context.on {
                it.gui.hud.chat
                    .discardDraft()
            }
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
            listed(context, fake)
            words(context, fake)
            context.command("timers on")
        }
    }

    /** Tabs that are not pinned are in the list at the end of the row, with what is new in them. */
    private fun listed(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun open() {
            context.input.pressKey { it.keyChat }
            context.settle()
        }
        open()
        context.setScreen { null }
        context.settle()
        fake.chat("§bCo-op §8> §b[MVP§c+§b] Stranger§f: for the island")
        fake.chat("§dFrom §b[MVP§c+§b] Stranger§7: a word for you")
        waitFor(context, { "nothing new" }) { context.on { OpenTabs.heard.unseen.size == 2 } }
        open()
        context.takeScreenshot("chat-tabs-more")
        check(Regex("More (§b)?2").containsMatchIn(Fits.all(context))) { "no count: ${Fits.all(context)}" }
        context.on { OpenTabs.only = null }
        check(context.on { OpenTabs.row() } == ChatTab.PINNED) { "pinned: ${context.on { OpenTabs.row().size }}" }

        Fits.press(context, "More", InputConstants.MOUSE_BUTTON_LEFT)
        context.takeScreenshot("chat-tabs-list")
        context.input.pressKey(InputConstants.KEY_DOWN)
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.settle()
        check(context.on { OpenTabs.only } == ChatTab.PRIVATE) { "open: ${context.on { OpenTabs.only?.title }}" }
        check("a word for you" in lines(context).single()) { "private: ${lines(context)}" }
        fake.chat("§bCo-op §8> §b[MVP§c+§b] Stranger§f: the chest is full")
        waitFor(context, { "nothing new" }) { context.on { OpenTabs.heard.unseen[ChatTab.COOP] == 1 } }
        context.takeScreenshot("chat-tabs-list-open")
        val (private, _) = Fits.find(context, "Private")
        val (count, _) = Fits.find(context, " §b1")
        val between = (count - private) / context.on { it.window.guiScale }
        check(between > BEHIND_ARROW) { "the count of the others is $between behind the name of the open tab" }
        context.on { OpenTabs.heard.unseen.clear() }

        context.command("tabs combine on")
        Fits.press(context, "Private", InputConstants.MOUSE_BUTTON_LEFT)
        Fits.press(context, "Co-op", InputConstants.MOUSE_BUTTON_RIGHT)
        check(context.on { OpenTabs.beside } == setOf(ChatTab.COOP)) {
            "beside: ${context.on { OpenTabs.beside.size }}"
        }
        check(lines(context).size == 3) { "both: ${lines(context)}" }
        context.command("tabs combine reset")

        context.command("rules pinned co-op, all")
        check(context.on { OpenTabs.row() } == listOf(ChatTab.COOP, null)) { "other ones are pinned" }
        context.command("rules pinned reset")
        context.window(SMALL, SMALL * 3 / 4, 3)
        val (row, others) = context.on { OpenTabs.row().let { it to OpenTabs.listed(it) } }
        check((row + others).toSet() == (ChatTab.entries + null).toSet()) { "a tab is nowhere" }
        context.takeScreenshot("chat-tabs-small-list")
        context.window(2576, 1415, 4)
        context.setScreen { null }
    }

    private fun lines(context: ClientGameTestContext) =
        context.on { ChatBox.all.indices.mapNotNull(ChatBox::line) }.distinct()

    private companion object {
        /** At a GUI scale of 3 the least that the game allows. */
        const val SMALL = 960

        /** From the middle of `Private` to its end and over the arrow behind it. */
        const val BEHIND_ARROW = 24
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
