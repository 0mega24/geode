package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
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
            gains(fake)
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
            pet(fake)
            fake.tab(*recorded("tab/dwarven-mines.txt").toTypedArray())
            fake.sidebar(*SIDEBAR)
            // On the left it goes for our chat anyway.
            context.command("scoreboard column right")
            clicks(fake)
            hides("chat", open = { context.input.pressKey { it.keyChat } }, close = { context.setScreen { null } })
            hides("F3", open = ::toggle, close = ::toggle)
            context.on { Modules.set("tablist", false) }
            hides(
                "tab",
                open = { context.input.holdKey { it.keyPlayerList } },
                close = { context.input.releaseKey { it.keyPlayerList } },
            )
            context.on { Modules.set("tablist", true) }
        }
    }

    /** What came or went stands beside the value, which stays where it is. The list of pickups has the coins first. */
    private fun gains(fake: FakeSkyBlock) {
        fun have(coins: String, bits: String) {
            fake.sidebar(*SIDEBAR.map { it.replace(COINS, coins).replace("123,456", bits) }.toTypedArray())
            waitFor(context, { "the sidebar is not read" }) {
                ScreenTextReader.purse == coins && ScreenTextReader.bits == bits
            }
            context.settle()
        }
        have("1,234,567,890", "5,000")
        check(Fits.says(context, "+", wanted = false)) { "a gain is there at first" }
        listOf("pickups board on", "pickups seconds 15").forEach(context::command)
        have(COINS, "123,456")
        context.command("pickups board off")
        context.command("pickups board on")
        have("1,234,567,890", "123,456")
        have("1,235,802,457", "123,206")
        for (place in listOf("at the edge", "behind the name", "before the name")) {
            context.command("scoreboard values $place")
            stands("Purse", "Bits")
            check(Fits.says(context, "+1.2M") && Fits.says(context, "-250")) {
                "no gain with the values $place: ${Fits.all(context)}"
            }
            context.shot("board-gains-${place.substringBefore(' ')}")
        }
        context.command("pickups coins on")
        have("1,235,802,458", "123,206")
        check(Fits.says(context, "+1.2M", wanted = false)) { "the gain of coins is there twice" }
        check(Fits.says(context, "-250")) { "the bits went with the coins" }
        listOf("pickups coins reset", "pickups seconds reset", "pickups board reset", "scoreboard values reset")
            .forEach(context::command)
        have(COINS, "123,456")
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
        check(hints("Mithril", "Click for /hotm")) { "no text at the powder" }
        context.shot("board-hint")
        val sent = CopyOnWriteArrayList<String>()
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        waitFor(context, { "the click sent $sent" }) { sent == listOf("hotm") }
        point("Strange new thing")
        check("Click to copy it for a report" in Fits.frame(context)) { "no text at a line that nobody knows" }
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        val copied = context.on { it.keyboardHandler.clipboard }
        check(copied.startsWith("Sidebar, Dwarven Mines") && copied.endsWith("Strange new thing")) { "copied: $copied" }
        queen(fake, sent)
        context.command("clicks off")
        point("Mithril")
        check("Click for /hotm" !in Fits.frame(context)) { "it says what it does while it is off" }
        context.command("clicks on")
        context.setScreen { null }
        under(fake, sent)
        listOf("title", "fade").forEach { context.command("scoreboard $it reset") }
        fake.sidebar(*SIDEBAR)
    }

    /** A commission that is done leads to the emissary, and calls the queen once the Abiphone has shown her. */
    private fun queen(fake: FakeSkyBlock, sent: MutableList<String>) {
        fun pointed(percent: Int, says: String) {
            val tab = recorded("tab/dwarven-mines.txt").map {
                it.replace("Titanium: §c0%", "Titanium: §aDONE").replace("§640%", "§6$percent%")
            }
            fake.tab(*tab.toTypedArray())
            stands("Commissions", "$percent%", "done")
            context.input.pressKey { it.keyChat }
            check(hints("Royal Mines Titanium", "Click for /$says")) {
                "not /$says at what is done: ${Fits.frame(context)}"
            }
            context.shot("board-done-$percent")
        }
        context.setScreen { null }
        pointed(41, "geode emissary")
        context.setScreen { null }
        fake.contact("Queen Mismyla")
        pointed(42, "call mismyla")
        sent.clear()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        waitFor(context, { "the click sent $sent" }) { sent == listOf("call mismyla") }
        context.setScreen { null }
        fake.tab(*recorded("tab/dwarven-mines.txt").toTypedArray())
        context.input.pressKey { it.keyChat }
    }

    /** Where a menu lies on the scoreboard, or an item hangs on the mouse, the click is not for a line. */
    private fun under(fake: FakeSkyBlock, sent: MutableList<String>) {
        listOf("scoreboard column left", "scoreboard menus on").forEach(context::command)
        context.window(960, 720, 3)
        fake.menu("Some Shop", (0 until 54).associateWith { ItemStack(Items.DIAMOND) })
        waitFor(context, { "no scoreboard beside the menu" }) { isThereNow() }
        context.settle()
        sent.clear()
        val slot = context.on { game ->
            val screen = game.gui.screen() as AbstractContainerScreen<*>
            val sizes = screen as MenuSizeAccessor
            screen.menu.slots.indexOfFirst { slot ->
                rowAt(sizes.`geode$left`() + slot.x + 8, sizes.`geode$top`() + slot.y + 8)?.command?.isNotEmpty() ==
                    true
            }
        }
        check(slot >= 0) { "the menu lies on no line with a command" }
        context.hover(slot)
        check("Click for /" !in Fits.frame(context)) { "a line under the menu says what it does" }
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        check(sent.isEmpty()) { "a click on slot $slot sent $sent" }
        // That click took the item of the slot.
        carry(fake, Items.AIR)

        // Beside the menu the line has the mouse, but not with an item on it.
        val (x, y) = context.on { game ->
            val at = Hud.drawn.entries
                .first { it.key.name == "scoreboard" }
                .value
            val row = (at.top() until at.bottom()).first { rowAt(at.left() + 4, it)?.command?.isNotEmpty() == true }
            (at.left() + 4.0) * game.window.guiScale to (row + 2.0) * game.window.guiScale
        }
        context.input.setCursorPos(x, y)
        context.settle()
        context.shot("board-menu")
        check("Click for /" in Fits.frame(context)) { "no text at a line beside the menu" }
        carry(fake, Items.COMPASS)
        check("Click for /" !in Fits.frame(context)) { "a line says what it does with an item on the mouse" }
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        check(sent.isEmpty()) { "a click with an item on the mouse sent $sent" }
        carry(fake, Items.AIR)
        fake.closeMenu()
        context.window(1920, 1053, 3)
        listOf("scoreboard column right", "scoreboard menus reset").forEach(context::command)
    }

    private fun carry(fake: FakeSkyBlock, item: Item) {
        fake.carry(ItemStack(item))
        waitFor(context, { "the mouse does not have $item" }) {
            Minecraft
                .getInstance()
                .player
                ?.containerMenu
                ?.carried
                ?.item == item
        }
    }

    private fun rowAt(x: Int, y: Int) = Hud.drawn.entries
        .firstOrNull { (part, at) -> part.name == "scoreboard" && at.containsPoint(x, y) }
        ?.let { (part, at) -> (part as ListPart).rowAt((y - at.top()).toFloat() / at.height()) }

    /** Whether the line [words] says so under the mouse. The cards may still move when the chat has just opened. */
    private fun hints(words: String, says: String) = (1..TRIES).any {
        point(words)
        says in Fits.frame(context)
    }

    private fun point(words: String) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.settle()
    }

    /** It stands once: above the item grid with its level, or on the scoreboard where that does not show it. */
    private fun pet(fake: FakeSkyBlock) {
        fake.sidebar(" §7⏣ §aYour Island", PURSE, BITS)

        fun tab(level: String, xp: String, name: String = "Bal") =
            fake.tab("§b§lInfo", "Area: §bPrivate Island", "", "§e§lPet:", " §7[Lvl $level] §6$name", " $xp", "")
        tab("100", "§b§lMAX LEVEL")
        context.command("gear on")
        for (style in listOf("gear pet on", "gear petHidden everywhere", "gear pet off")) {
            context.command(style)
            context.settle()
            val isOnBoard = style != "gear pet on"
            check(Fits.says(context, "Pet level 100", wanted = isOnBoard)) { "$style: ${Fits.all(context)}" }
            check(Fits.says(context, if (isOnBoard) "Bal max" else "Bal level 100 max")) {
                "$style: ${Fits.all(context)}"
            }
            context.shot("board-pet-${style.substringAfter(' ').replace(' ', '-')}")
            context.command("gear petHidden reset")
        }
        context.command("gear pet reset")
        tab("43", "§e12,345§6/§e20k XP §6(61.7%)")
        check(Fits.says(context, "Bal level 43 12,345/20k XP (61.7%)")) { Fits.all(context) }
        tab("200", "§b§lMAX LEVEL", "Golden Dragon")
        check(Fits.says(context, "Golden Dragon level 200 max")) { "a long name: ${Fits.all(context)}" }
        context.command("gear off")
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

    private fun hides(
        what: String,
        open: () -> Unit,
        close: () -> Unit,
    ) {
        val setting = "scoreboard behind${what.replaceFirstChar(Char::uppercase)}"
        open()
        context.settle()
        check(isThere()) { "the scoreboard hides behind $what before it should" }
        context.command("$setting on")
        waitFor(context, { "the scoreboard stays behind $what" }) { !isThere() }
        close()
        waitFor(context, { "the scoreboard did not come back after $what" }) { isThere() }
        context.command("$setting reset")
    }

    private fun toggle() = context.on<Unit> { it.debugEntries.toggleDebugOverlay() }

    private fun isThere() = context.on { isThereNow() }

    private fun isThereNow() = Hud.drawn.any { it.key.name == "scoreboard" && it.value.width() > 0 }

    private companion object {
        /** The sidebar and the tab list are read once a second. */
        const val TRIES = 30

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
