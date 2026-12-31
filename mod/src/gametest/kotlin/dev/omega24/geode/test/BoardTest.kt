package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.renderer.state.gui.GuiTextRenderState
import java.util.concurrent.CopyOnWriteArrayList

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
            val replay = Replay(context, world, fake, recorded("menus.jsonl"))
            replay.show("menu", "Heart of the Mountain")
            context.settle()
            context.setScreen { null }
            context.command("scoreboard order purse, powder, skills, island, date, nonsense")
            stands("Purse", "Mithril", "99.9k / 1.1M", "37.7k / 1.04M", "Skills", "Dwarven Mines", "Late Winter")
            check("The Mist" !in Fits.all(context)) { "a line that was left out is there" }
            context.shot("board-own")
            context.command("scoreboard order reset")
            stands("Dwarven Mines", "The Mist", "Purse", "Mithril", "Commissions")
            replay.show("menu", "SkyBlock Menu")
            context.settle()
            context.setScreen { null }
            extras(fake)
            // On the left it goes for our chat anyway.
            context.command("scoreboard column right")
            clicks(fake)
            hides("chat", { context.input.pressKey { it.keyChat } }) { context.setScreen { null } }
            hides("F3", { toggle() }, ::toggle)
        }
    }

    /** Own title and footer, what stands in no list of Hypixel, and the lines of what you do right now. */
    private fun extras(fake: FakeSkyBlock) {
        context.command("scoreboard title &6&lCoconut mines")
        context.command("scoreboard footer &7play.example")
        context.command("scoreboard order island, date, bits left, power, party")
        context.command("scoreboard hours 24 h")
        fake.chat("Party Members: Ore_Friend ● Second_Friend ●")
        fake.chat("You selected the Sighted power for your Accessory Bag!")
        stands("Coconut mines", "Dwarven Mines", "Bits left", "Power", "Party", "Ore_Friend", "play.example")
        check(Fits.says(context, "1,000,000")) { "the bits of the menu are not there" }
        check(Fits.says(context, "Sighted")) { "the power of the chat is not there" }
        check(Fits.says(context, "10:50") && Fits.says(context, "10:50am", wanted = false)) { "no 24 hours" }
        context.shot("board-extras")
        for (place in listOf("behind the name", "before the name")) {
            context.command("scoreboard values $place")
            context.settle()
            context.shot("board-${place.substringBefore(' ')}")
        }
        context.command("scoreboard order quests")
        // The game takes 15 lines and no more.
        fake.sidebar(*SIDEBAR.take(6).toTypedArray(), *ACTIVITY)
        for (line in listOf("Challenge", "Wave", "Flight Duration", "Queued", "Time Left")) {
            check(Fits.says(context, line)) { "$line of the activity is lost" }
        }
        listOf("title", "footer", "order", "hours", "values").forEach { context.command("scoreboard $it reset") }
        fake.sidebar(*SIDEBAR)
    }

    /** With the mouse free a line says what it does, and one click is one command or one line for a report. */
    private fun clicks(fake: FakeSkyBlock) {
        context.command("scoreboard title {head} &6Rock & &zCoconut mines")
        context.command("scoreboard fade pink")
        fake.sidebar(*SIDEBAR.dropLast(1).toTypedArray(), "Strange new thing")
        stands("Rock & Coconut mines", "Strange new thing")
        context.input.pressKey { it.keyChat }
        // The game draws the hover text by itself, so it is only in what the whole screen drew.
        context.on { game ->
            ScreenEvents.afterExtract(checkNotNull(game.gui.screen())).register { _, graphics, _, _, _ ->
                shown = buildString { graphics.guiRenderState.forEachText { appendLine(Fits.words(TEXT.get(it))) } }
            }
        }
        point("Mithril")
        waitFor(context, { "no text at the powder" }) { "Click for /hotm" in shown }
        context.shot("board-hint")
        val sent = CopyOnWriteArrayList<String>()
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        waitFor(context, { "the click sent $sent" }) { sent == listOf("hotm") }
        point("Strange new thing")
        waitFor(context, { "no text at a line that nobody knows" }) { "Click to copy it for a report" in shown }
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        val copied = context.on { it.keyboardHandler.clipboard }
        check(copied.startsWith("Sidebar, Dwarven Mines") && copied.endsWith("Strange new thing")) { "copied: $copied" }
        context.command("clicks off")
        point("Mithril")
        waitFor(context, { "it says what it does while it is off" }) { "Click for /hotm" !in shown }
        context.command("clicks on")
        context.setScreen { null }
        listOf("title", "fade").forEach { context.command("scoreboard $it reset") }
        fake.sidebar(*SIDEBAR)
    }

    @Volatile private var shown = ""

    private fun point(words: String) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.settle()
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

    private fun hides(what: String, open: () -> Unit, close: () -> Unit) {
        open()
        context.settle()
        check(isThere()) { "the scoreboard hides behind $what before it should" }
        context.command("scoreboard behind $what")
        waitFor(context, { "the scoreboard stays behind $what" }) { !isThere() }
        close()
        waitFor(context, { "the scoreboard did not come back after $what" }) { isThere() }
        context.command("scoreboard behind reset")
    }

    private fun toggle() = context.on { it.debugEntries.toggleDebugOverlay() }

    private fun isThere() = context.on { _ -> Hud.drawn.any { it.key.name == "scoreboard" && it.value.width() > 0 } }

    private companion object {
        /** The sidebar and the tab list are read once a second. */
        const val TRIES = 30
        val TEXT = GuiTextRenderState::class.java.getDeclaredField("text").apply { isAccessible = true }

        /** Dojo, Kuudra, flight, queue and dark auction, as CustomScoreboard knows them. */
        val ACTIVITY = arrayOf(
            "Challenge: §aMastery",
            "Wave: §e3",
            "Flight Duration: §a1:20",
            "Queued: Glacite Mineshafts",
            "Time Left: §b11",
        )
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
