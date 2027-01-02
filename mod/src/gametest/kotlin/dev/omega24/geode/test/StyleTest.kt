package dev.omega24.geode.test

import com.google.gson.JsonObject
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.LockedItems
import dev.omega24.geode.game.OneActionPerPress
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Style
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Optional

/** Recorded menus in our look: a click or a key reaches the slot that it reached before, and one press is one command. */
class StyleTest : FabricClientGameTest {
    /** A click so far to the [right] and [down] from the corner of [slot] has to take that thing. */
    private class Click(
        val menu: String,
        val slot: Int,
        val takes: String,
        val right: Double = 8.0,
        val down: Double = 8.0,
    )

    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private lateinit var replay: Replay
    private val sent = mutableListOf<String>()
    private var sentAt = 0L

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            replay = Replay(context, world, fake, recorded("menus.jsonl"))
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            fake.tab("Area: §bHub", "Profile: §aApple", " ", "§6§lPet:", " §7[Lvl 100] §6Bal", " §b§lMAX LEVEL")
            val server = context.on { it.singleplayerServer }
            ClientSendMessageEvents.ALLOW_COMMAND.register { line ->
                // It cannot be taken off again, and the next test in this game sends commands too.
                if (Minecraft.getInstance().singleplayerServer !== server) return@register true
                sent += line
                sentAt = Dates.now()
                false
            }
            for (size in listOf(SMALL, LARGE)) {
                context.window(size.first, size.second, size.third)
                jumps()
                claims()
                claimKeys()
            }
            context.window(SMALL.first, SMALL.second, SMALL.third)
            CLICKS.forEach(::reaches)
            claimWord()
            late()
            sets()
            keys()
            world.server.runCommand("clear @p")
            bag()
            Fits.checkScreens()
        }
    }

    private fun open(menu: String, back: Int = 0) = check(replay.show("menu", menu, back)) { "$menu is not recorded" }

    private fun item(menu: String, slot: Int, back: Int = 0) = replay
        .item(
            JsonObject().apply {
                addProperty("m", menu)
                addProperty("s", slot)
                addProperty("b", back)
            },
        ).copy()

    private fun slots() = (context.on { it.gui.screen() } as AbstractContainerScreen<*>).menu.slots

    private fun carried() = context.on {
        val stack = it.player!!.containerMenu.carried
        if (stack.isEmpty) "" else stack.plainName
    }

    private fun pointed() = context.on { (it.gui.screen() as MenuSizeAccessor).`geode$pointed`()?.index }

    private fun click(slot: Int, right: Double = 8.0, down: Double = 8.0) {
        context.hover(slot, right, down)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    /** What is on the mouse goes with the menu. */
    private fun took(wanted: String, by: String) {
        check(carried() == wanted) { "$by took '${carried()}' and not '$wanted'" }
        fake.closeMenu()
    }

    private fun reaches(row: Click) {
        open(row.menu)
        Fits.screen(context, row.menu)
        click(row.slot, row.right, row.down)
        took(row.takes, "${row.menu}: a click at slot ${row.slot}")
    }

    /** Runs [press], and says what it sent. Geode sends nothing right after another line, so that has to be over. */
    private fun sentBy(press: () -> Unit): List<String> {
        waitFor(context) { Dates.now() - sentAt > CALM_MS }
        sent.clear()
        press()
        return sent.toList()
    }

    /** A click on a point that counts from the corner of the menu. */
    private fun press(x: Int, y: Int) {
        val (at, scale) = context.on {
            val screen = it.gui.screen() as AbstractContainerScreen<*>
            (field(screen, "leftPos") + x to field(screen, "topPos") + y) to it.window.guiScale
        }
        context.input.setCursorPos((at.first + 0.5) * scale, (at.second + 0.5) * scale)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    private fun inventory() {
        context.setScreen { null }
        context.input.pressKey { it.keyInventory }
        waitFor(context, { "no inventory" }) { Minecraft.getInstance().gui.screen() is AbstractContainerScreen<*> }
        context.settle()
    }

    /** One press is one command, and the list says what stands where. */
    private fun jumps() {
        fun all(rows: Int, pitch: Int, pad: Int = 0) = (0 until rows).flatMap { row ->
            inventory()
            sentBy { press(140, 8 + pad + row * pitch + pitch / 2) }.ifEmpty { listOf("nothing") }
        }
        inventory()
        Fits.screen(context, "jumps")
        val eight = all(8, 8, pad = 3)
        val usual = listOf("stats", "pets", "wd", "equipment", "loadout", "loadout", "loadout", "storage")
        check(eight == usual) { "the jumps sent $eight" }
        context.command("menu jumps storage, Nothing, Stats, Pets")
        val own = all(4, 18)
        check(own == listOf("storage", "stats", "pets", "nothing")) { "in the order of the setting they sent $own" }
        // After a jump to a tree the mouse stands on the slot of that tree.
        context.command("menu jumps HotM loadout, HotF loadout")
        for ((row, slot) in listOf(18, 9).withIndex()) {
            inventory()
            sentBy { press(140, 8 + row * 18 + 9) }
            open("(1/3) Loadouts")
            waitFor(context, { "the mouse is on ${pointed()} and not on the tree, $slot" }) { pointed() == slot }
            fake.closeMenu()
        }
        context.command("menu jumps reset")
    }

    /** Two that are finished take two clicks and no move, and the reward is told when the next one is there. */
    private fun claims() {
        val heard = mutableListOf<String>()
        ClientReceiveMessageEvents.GAME.register { text, _ -> heard += text.string }

        fun points(slot: Int?, at: String) =
            waitFor(context, { "$at the mouse is on ${pointed()} and not on $slot" }) { pointed() == slot }

        fun told(task: String) = heard.count { it.startsWith("$task: ") && "Mithril Powder x1,000" in it }

        fun isWaiting() = context.on { ChatBox.all.any { "Commission done: Royal Mines Titanium" in it.string } }
        fake.chat("§a§lROYAL MINES TITANIUM §eCommission Complete! Visit the King to claim your rewards!")
        waitFor(context, { "the commission that is done is not in the chat" }) { isWaiting() }
        context.input.setCursorPos(5.0, 5.0)
        open(TASKS, back = 1)
        Fits.screen(context, TASKS)
        points(12, "at first")
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        waitFor(context, { "the first click took ${carried()}" }) { carried() == "Commission #2" }
        // One row less makes the card lower for a moment.
        fake.answer(mapOf(12 to ItemStack.EMPTY))
        points(14, "while the slot is empty")
        check(told("Royal Mines Titanium") == 0) { "told before the server answered" }
        fake.answer(mapOf(12 to item(TASKS, 14)))
        points(14, "after the claim")
        waitFor(context, { "the reward was not told: $heard" }) { told("Royal Mines Titanium") == 1 }
        check(!isWaiting()) { "the claimed commission still asks to be claimed" }
        // As recorded: the third was claimed, and the whole menu comes again.
        fake.closeMenu()
        open(TASKS, back = 1)
        click(14)
        check(carried() == "Commission #3") { "the click on the third took ${carried()}" }
        open(TASKS)
        points(12, "in the menu that came again")
        waitFor(context, { "the reward was not told: $heard" }) { told("Glacite Walker Slayer") == 1 }
        // Who moves the mouse away keeps it there.
        context.input.setCursorPos(5.0, 5.0)
        fake.answer(mapOf(15 to item(TASKS, 14, back = 1)))
        check(pointed() == null) { "the mouse was taken back to ${pointed()}" }
        fake.closeMenu()
    }

    /** A number claims the commission that has it, only when it is done, and never two. The second and third are done. */
    private fun claimKeys() {
        fun press(key: Int) {
            context.input.pressKey(key)
            context.settle()
        }
        open(TASKS, back = 1)
        // The mouse rests on the second, and the game would send that slot for each number.
        waitFor(context, { "the mouse is on ${pointed()}" }) { pointed() == 12 }

        fun names() = context.on { slots().take(16).map { it.item.plainName } }
        val before = names()
        press(InputConstants.KEY_1)
        check(carried() == "") { "a key took '${carried()}', which is not done" }
        check(names() == before) { "a key for what is not done changed the menu to ${names()}" }
        press(InputConstants.KEY_3)
        check(carried() == "Commission #3") { "3 took '${carried()}'" }
        press(InputConstants.KEY_3)
        press(InputConstants.KEY_2)
        check(carried() == "Commission #3") { "a second key took '${carried()}' before the answer" }
        fake.answer(mapOf(14 to item(TASKS, 14)))
        press(InputConstants.KEY_2)
        took("Commission #2", "2")
        context.command("menu claimKeys off")
        open(TASKS, back = 1)
        press(InputConstants.KEY_3)
        took("", "3 while it is off")
        context.command("menu claimKeys reset")
    }

    /** Only the word is a button. */
    private fun claimWord() {
        fake.contact("Queen Mismyla")

        fun button(how: String): List<String> {
            context.command("chat claim $how")
            fake.chat("§a§lTITANIUM MINER §eCommission Complete! Visit the King to claim your rewards!")
            val found = ArrayList<String>()
            waitFor(context, { "no line" }) { ChatBox.all.any { "Titanium Miner" in it.string } }
            context.on {
                ChatBox.all.first { "Titanium Miner" in it.string }.visit({ style, text ->
                    (style.clickEvent as? ClickEvent.RunCommand)?.let { found += "$text: ${it.command()}" }
                    Optional.empty<Unit>()
                }, Style.EMPTY)
            }
            return found
        }
        for ((how, runs) in CLAIM) check(button(how) == runs) { "$how: ${button(how)}" }
        context.command("chat claim reset")
    }

    /** Between two menus there is never an empty one, and what you pressed stays in its place. */
    private fun late() {
        val pets = (0..53).associateWith { item(PETS, it) }
        val seen = LinkedHashSet<String>()
        open("SkyBlock Menu")
        click(30)
        fake.lateMenu(PETS, pets, 3) {
            val title = context.on {
                it.gui
                    .screen()
                    ?.title
                    ?.string
            }
            seen += "$title ${if (slots().take(54).all { it.item.isEmpty }) "empty" else "full"}"
        }
        fake.closeMenu()
        check(seen.toList() == listOf("SkyBlock Menu full", "$PETS full")) { "you saw $seen" }
    }

    /** The wardrobe: a page that was seen before is a click or a key away, pins come first, a set takes a name. */
    private fun sets() {
        open("(2/3) Armor Sets")
        press(40, 60)
        took("Previous Page", "a click on a set of page 1")
        open("(2/3) Armor Sets")
        context.input.pressKey(InputConstants.KEY_1)
        context.settle()
        took("Previous Page", "the key of a set on page 1")
        open("(1/3) Armor Sets")
        // The dot of the fourth set pins it. Then it is the first one, for the key as well.
        click(39, (slots()[40].x - slots()[39].x).toDouble() - 10, 6.0)
        check(carried().isEmpty()) { "the dot took ${carried()}" }
        context.input.pressKey(InputConstants.KEY_1)
        context.settle()
        took("Slot 4: Ready", "the key of the first pinned set")
        open("(1/3) Armor Sets")
        rename()
        fake.closeMenu()
    }

    /** The slots of the set that is open are the real ones, and its name is typed in the headline. */
    private fun rename() {
        for (words in listOf("Edit", "Wise Yog", "Rename")) {
            val (x, y) = Fits.find(context, words)
            context.input.setCursorPos(x, y)
            context.settle()
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
        }
        repeat(20) { context.input.pressKey(InputConstants.KEY_BACKSPACE) }
        context.input.typeChars("Eel")
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.settle()
        Fits.screen(context, "a set that is open")
        val saved = context.on { ProfileFile("sets.json").json.toString() }
        check(""""3":{"name":"Eel"}""" in saved && """"4":{"pin":true}""" in saved) { saved }
        click(2)
        check("Yog Helmet" in carried()) { "the helmet of the third set is ${carried()}" }
        click(2)
        context.on { ProfileFile("sets.json").change { remove("Armor Sets") } }
    }

    private fun keys() {
        for ((key, takes) in PET_KEYS) {
            open(PETS)
            context.input.pressKey(key)
            context.settle()
            took(takes, "a key in the pets")
        }
        // One notch of the wheel is one click on the arrow.
        open(TREE)
        context.hover(13)
        context.input.scroll(-1.0)
        context.settle()
        took("Scroll Down", "the wheel")
    }

    /** The [names] of one group are written in one size. */
    private fun alike(vararg names: String) {
        val sizes = Fits
            .measure(context)
            .things
            .filter { it.words in names }
            .associate { it.words to "%.2f".format(it.letter) }
        check(sizes.keys == names.toSet() && sizes.values.distinct().size == 1) { "one group has the sizes $sizes" }
    }

    private fun bag() {
        listOf(0 to Items.DIAMOND_SWORD, 1 to Items.PRISMARINE_SHARD, 9 to Items.COMPASS, 12 to Items.TRIPWIRE_HOOK)
            .forEach { (slot, item) -> fake.give(slot, ItemStack(item)) }
        context.command("menu beside loadouts")
        open("(1/3) Loadouts")
        fake.closeMenu()
        inventory()
        Fits.screen(context, "inventory")
        alike("Powder Mining", "Gemstone Mining", "Sven", "Foraging")
        fold()
        // The second loadout is where the crafting was, the first button below the hotbar.
        check(sentBy { click(9, 116.0, -50.0) } == listOf("loadout")) { "the second loadout sent $sent" }
        check(sentBy { click(9, 8.0, 88.0) } == listOf("craft")) { "the first button sent $sent" }
        open("(1/3) Loadouts")
        waitFor(context, { "the mouse is on ${pointed()} and not on the second loadout" }) { pointed() == 15 }
        fake.closeMenu()
        inventory()
        click(9)
        check(
            context.on {
                it.player!!
                    .containerMenu.carried.item
            } == Items.COMPASS,
        ) { "a click took ${carried()}" }
        // The first button and the headline: the item stays on the mouse, and nothing is sent.
        for (down in listOf(88.0, -88.0)) {
            check(sentBy { click(9, 8.0, down) }.isEmpty()) {
                "with an item it sent $sent"
            }
        }
        click(10)
        check(own(10) == Items.COMPASS) { "it was not put down but ${own(10)} is there" }
        pair()

        fun top() = context.on { field(it.gui.screen() as AbstractContainerScreen<*>, "topPos") }
        val usual = top()
        for (look in listOf("strip off", "bagSide off", "buttonNames on", "inventory light", "craft on")) {
            context.command("menu $look")
            inventory()
            Fits.screen(context, "inventory with $look")
            context.takeScreenshot("inventory with $look")
            if (look == "buttonNames on") alike("Craft", "Storage", "Sacks", "Pets", "Loadouts", "Skills")
            if (look.endsWith("off")) check(top() == usual) { "$look moved the slots from $usual to ${top()}" }
            context.command("menu ${look.substringBefore(' ')} reset")
        }
        // In a fight there is nothing to click by mistake.
        fake.sidebar(" §7⏣ §cKuudra's Hollow §8(T1)", PURSE)
        inventory()
        check(sentBy { click(9, 8.0, 88.0) }.isEmpty()) { "a button in a fight sent $sent" }
        context.command("menu beside reset")
        context.setScreen { null }
    }

    private fun own(slot: Int) = context.on {
        it.player!!
            .inventory
            .getItem(slot)
            .item
    }

    /** Folding makes the next screen while this one is open; the slots must not wander down. */
    private fun fold() {
        fun places() = context.on { game ->
            game.player!!
                .inventoryMenu.slots
                .map { it.x to it.y }
        }
        val before = places()
        repeat(4) {
            context.on { it.gui.setScreen(InventoryScreen(it.player!!)) }
            context.waitTick()
        }
        check(places() == before) { "the slots moved from $before to ${places()}" }
    }

    /** The key on a slot of the bag and on the second one of the hotbar; then a shift click swaps them, and back. */
    private fun pair() {
        waits()
        for (slot in listOf(10, 37)) {
            context.hover(slot)
            context.input.pressKey(InputConstants.KEY_B)
        }
        for ((slot, bag, bar) in listOf(
            Triple(10, Items.PRISMARINE_SHARD, Items.COMPASS),
            Triple(37, Items.COMPASS, Items.PRISMARINE_SHARD),
        )) {
            context.hover(slot)
            shiftClick()
            check(own(10) == bag && own(1) == bar) { "a shift click on $slot left ${own(10)} and ${own(1)}" }
        }
        context.input.pressKey(InputConstants.KEY_B)
        context.settle()
        check(context.on { LockedItems.partner(10) } == null) { "the key did not end the pair" }
        context.command("protect pairKey reset")
    }

    /** Without a key it does nothing. A slot that waits says so at the mouse, until Escape or until the menu closes. */
    private fun waits() {
        fun says() = "Same key, other slot" in Fits.frame(context)

        fun start() {
            context.hover(10)
            context.input.pressKey(InputConstants.KEY_B)
            context.hover(12)
        }
        start()
        check(!says()) { "a slot waits without a key for that" }
        context.command("protect pairKey key.keyboard.b")
        start()
        for (scale in listOf(4, 3)) {
            context.window(SMALL.first, SMALL.second, scale)
            context.hover(12)
            context.takeScreenshot("pair-waits-$scale")
            check(says()) { "nothing says in one line that a slot waits: ${Fits.frame(context)}" }
        }
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        check(context.on { it.gui.screen() } != null) { "Escape closed the menu" }
        check(!says()) { "after Escape the slot still waits" }
        start()
        context.setScreen { null }
        context.on { it.gui.setScreen(InventoryScreen(it.player!!)) }
        context.hover(12)
        check(!says()) { "in the next menu the slot still waits" }
    }

    /** A click of the test input never has Shift in it. */
    private fun shiftClick() {
        context.on { game ->
            val mouse = game.mouseHandler
            val scale = game.window.guiScale.toDouble()
            val click = MouseButtonEvent(mouse.xpos() / scale, mouse.ypos() / scale, MouseButtonInfo(1, 1))
            OneActionPerPress.begin()
            game.gui.screen()!!.mouseClicked(click, false)
            game.gui.screen()!!.mouseReleased(click)
            OneActionPerPress.end()
        }
        context.settle()
    }

    private companion object {
        const val TASKS = "Commissions"
        const val PETS = "(1/2) Pets"
        const val TREE = "Heart of the Mountain"

        /** A bit more than `Chats` waits between two lines. */
        const val CALM_MS = 260
        val SMALL = Triple(1920, 1056, 3)

        /** The larger one is what the owner plays with. */
        val LARGE = Triple(2576, 1440, 6)

        val CLICKS = listOf(
            // The right end of a button or a row: all of it takes the click.
            Click("SkyBlock Menu", 29, "Your Bags", right = 75.0),
            Click(TASKS, 15, "Commission #4", right = 150.0),
            Click("Cow Minion X", 48, "Collect All", right = 60.0),
            Click("View Stash", 0, "Fig Log x1,000,000", right = 120.0),
            Click("(1/3) Armor Sets", 40, "Slot 5: Ready", right = 30.0, down = 40.0),
            Click(TREE, 13, "Powder Buff"),
            // Tiers that are out of sight are one click away.
            Click(TREE, 4, "Scroll Up", down = -10.0),
            Click(TREE, 40, "Scroll Down", down = 26.0),
            Click(TREE, 53, "Scroll Down"),
        )

        val CLAIM = mapOf(
            "path" to listOf("claim: /geode emissary"),
            "call" to listOf("claim: /call mismyla"),
            "nothing" to emptyList(),
        )

        /** The ninth pet is out, and a click would put it away. */
        val PET_KEYS = listOf(
            InputConstants.KEY_2 to "[Lvl 100] Armadillo ✦",
            InputConstants.KEY_9 to "",
            InputConstants.KEY_BACKSPACE to "[Lvl 94] Ammonite",
            InputConstants.KEY_RIGHT to "Next Page",
        )
    }
}
