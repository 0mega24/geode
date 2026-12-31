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
            // Else the purse, the area and the time stand there.
            context.command("strip off")
            fake.tab(*recorded("tab/dwarven-mines.txt").toTypedArray())
            fake.sidebar(*SIDEBAR)
            stands("Dwarven Mines", "The Mist", "Purse", "Mithril", "Commissions")
            check("\uE098" !in Fits.all(context)) { "a sign that the font does not have" }
            context.shot("board-usual")
            context.command("scoreboard amount available / total")
            stands("Mithril", "99,918 / ?")
            Replay(context, world, fake, recorded("menus.jsonl")).show("menu", "Heart of the Mountain")
            context.settle()
            context.setScreen { null }
            context.command("scoreboard order purse, powder, skills, island, date, nonsense")
            stands("Purse", "Mithril", "99.9k / 1.1M", "37.7k / 1.04M", "Skills", "Dwarven Mines", "Late Winter")
            check("The Mist" !in Fits.all(context)) { "a line that was left out is there" }
            context.shot("board-own")
            context.command("scoreboard order reset")
            stands("Dwarven Mines", "The Mist", "Purse", "Mithril", "Commissions")
            // On the left it goes for our chat anyway.
            context.command("scoreboard column right")
            hides("chat", { context.input.pressKey { it.keyChat } }) { context.setScreen { null } }
            hides("debug", { toggle() }, ::toggle)
        }
    }

    /** All of [words] are drawn, one below the other. */
    private fun stands(vararg words: String) {
        var all = ""
        val isThere = (1..TRIES).any {
            all = Fits.all(context)
            val places = words.map(all::indexOf)
            -1 !in places && places == places.sorted()
        }
        check(isThere) { "not ${words.toList()} in this order: $all" }
    }

    private fun hides(setting: String, open: () -> Unit, close: () -> Unit) {
        open()
        context.settle()
        check(isThere()) { "the scoreboard hides without scoreboard.$setting" }
        context.command("scoreboard $setting on")
        waitFor(context, { "the scoreboard stays with scoreboard.$setting" }) { !isThere() }
        close()
        waitFor(context, { "the scoreboard did not come back after scoreboard.$setting" }) { isThere() }
        context.command("scoreboard $setting reset")
    }

    private fun toggle() = context.on { it.debugEntries.toggleDebugOverlay() }

    private fun isThere() = context.on { _ -> Hud.drawn.any { it.key.name == "scoreboard" && it.value.width() > 0 } }

    private companion object {
        /** The sidebar and the tab list are read once a second. */
        const val TRIES = 30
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
