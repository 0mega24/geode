package dev.omega24.geode.test

import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** The scoreboard has the lines that you choose, in your order, and can go while the chat or F3 is open. */
class BoardTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            context.window(1920, 1056, 3)
            fake.tab(*recorded("tab/dwarven-mines.txt").toTypedArray())
            fake.sidebar(*SIDEBAR)
            stands("Dwarven Mines", "The Mist", "Purse", "Mithril", "Commissions")
            context.shot("board-usual")
            context.command("board powder available / total")
            stands("Mithril", "99,918 / ?")
            Replay(context, world, fake, recorded("menus.jsonl")).show("menu", "Heart of the Mountain")
            context.settle()
            context.setScreen { null }
            context.command("board order purse, powder, skills, island, date, nonsense")
            stands("Purse", "Mithril", "99,918 / 1,099,918", "Skills", "Dwarven Mines", "Late Winter")
            check("The Mist" !in Fits.all(context)) { "a line that was left out is there" }
            context.shot("board-own")
            context.command("board order reset")
            stands("Dwarven Mines", "The Mist", "Purse", "Mithril", "Commissions")
            hides("chat", { context.input.pressKey { it.keyChat } }) { context.setScreen { null } }
            hides("debug", { toggle() }, ::toggle)
        }
    }

    /** All of [words] are drawn, one below the other. */
    private fun stands(vararg words: String) {
        var all = ""
        waitFor(context, { "not ${words.toList()} in this order: $all" }) {
            all = Fits.all(context)
            val places = words.map(all::indexOf)
            -1 !in places && places == places.sorted()
        }
    }

    private fun hides(setting: String, open: () -> Unit, close: () -> Unit) {
        open()
        context.settle()
        check(isThere()) { "the scoreboard hides without board.$setting" }
        context.command("board $setting on")
        waitFor(context, { "the scoreboard stays with board.$setting" }) { !isThere() }
        close()
        waitFor(context, { "the scoreboard did not come back after board.$setting" }) { isThere() }
        context.command("board $setting reset")
    }

    private fun toggle() = context.on { it.debugEntries.toggleDebugOverlay() }

    private fun isThere() = context.on { _ -> Hud.drawn.any { it.key.name == "scoreboard" && it.value.width() > 0 } }

    private companion object {
        val SIDEBAR = arrayOf(
            "§712/26/26 §8m123AB",
            " ",
            " §fLate Winter 16th",
            " §710:50am §e☀",
            " §7⏣ §2The Mist",
            "  ",
            "§f$PURSE",
            "§f$BITS",
            "   ",
            "§2᠅ §fMithril: §299,918",
            "§2᠅ §fGemstone: §d37,670",
            "    ",
            "§ewww.hypixel.net",
        )
    }
}
