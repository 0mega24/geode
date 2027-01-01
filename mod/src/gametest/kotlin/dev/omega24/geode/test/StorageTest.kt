package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OneActionPerPress
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.client.renderer.state.gui.GuiTextRenderState
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.awt.Color
import javax.imageio.ImageIO
import kotlin.io.path.exists
import kotlin.io.path.readText

/** Pages are remembered for each profile, all stand on one screen, and the open one works as any menu. */
class StorageTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        TestClock.readsNumbers = true
        val sent = ArrayList<String>()
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §aYour Island", PURSE, BITS)
            fake.chat("§aYou are playing on profile: §eCoconut§b (Co-op)")
            for (slot in 0 until 5) fake.give(slot, gem("ruby", "§9", 3 + slot))
            fake
                .give(
                    12,
                    FakeSkyBlock.item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "§6Divan's Drill", "§6§lLEGENDARY DRILL"),
                )

            fake.menu("Storage", overview())
            context.waitTicks(3)
            context.shot("storage-new")
            check(context.on { StorageContents.shelves.size } == PAGES) {
                "not all pages of the storage menu are known"
            }
            check(context.words().count { it.first == "not opened" } == 9) { "a new page looks like an empty one" }
            check(context.words().none { it.first == "All" }) {
                "the tab with everything is there without being asked for"
            }
            context.press(PACKS)
            check(context.words().count { it.first == "not opened" } == BACKPACKS) {
                "not all backpacks are on their tab"
            }

            for (page in 1..9) fake.menu("Ender Chest ($page/9)", page(page))
            // The last one stays unknown.
            for (page in 1 until BACKPACKS) {
                val slots = page(page + 9).filterKeys { it < 9 + backpack(page) && (it < 9 || it % 5 != page % 5) }
                fake.menu("${kind(page)} Backpack (Slot #$page)", slots, 1 + backpack(page) / 9)
            }
            fake.menu("Large Gemstone Sack", mapOf(10 to sack("ruby"), 11 to sack("jade")))
            context.waitTicks(3)
            check(context.on { Sacks.count("ROUGH_RUBY_GEM") } == 12_480L) { "the sack was not read" }

            for (scale in listOf(6, 3)) {
                context.input.resizeWindow(2576, 1440)
                context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
                context.waitTicks(3)
                check(context.on { it.window.guiScale } == scale) { "the scale is not $scale" }
                use(context, fake, sent)
            }
            context.input.resizeWindow(2576, 1415)
            context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }

            // The next page puts the cursor where it was. The test cannot see where: it holds the real mouse back.
            fake.menu("Ender Chest (2/9)", page(2))
            context.waitTicks(3)
            context.press(ENDER_1)
            context.setScreen { null }
            fake.menu("Ender Chest (1/9)", page(1))
            context.waitTicks(3)
            check(context.on { Menus.keptCursor() } == null) { "the next page did not take the cursor over" }
            context.setScreen { null }

            swap(context, fake, sent)
            asks(context, fake, sent)

            otherProfile(context, fake)

            context.runOnClient<RuntimeException> { Chats.tell(Commands.run("find 3*160+1.2k")) }
            context.waitTicks(3)
            context.shot("storage-anywhere")
            context.setScreen { null }

            // In full size they do not fit, so they scroll.
            context.runOnClient<RuntimeException> { Commands.run("storage pages full") }
            fake.menu("Large Backpack (Slot #13)", page(22).filterKeys { it < 36 }, 4)
            context.waitTicks(3)
            context.shot("storage-full")
            context.runOnClient<RuntimeException> { Commands.run("storage pages fit") }
            context.setScreen { null }

            layout(context, fake)

            narrow(context, fake)

            usualWindows(context, fake)

            ideas(context, fake)

            world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 25")
            world.server.runCommand("execute at @p run setblock ~ ~ ~2 minecraft:chest")
            chest(context, fake)
            world.server.runCommand("execute at @p run setblock ~-1 ~ ~2 minecraft:chest[facing=north,type=left]")
            double(context)

            usual(context, fake)

            // Without the module the page is a menu like all others.
            context.runOnClient<RuntimeException> { Modules.set("storage", false) }
            fake.menu("Ender Chest (2/9)", page(2))
            check(
                context.on {
                    it.gui
                        .screen()!!
                        .javaClass.simpleName == "GeodeMenu"
                },
            )
            context.setScreen { null }
            context.runOnClient<RuntimeException> { Modules.set("storage", true) }
            Fits.checkScreens()
        }
    }

    /** From page to page as Hypixel does it: the old one closes, and the next one is empty at first. */
    private fun swap(context: ClientGameTestContext, fake: FakeSkyBlock, sent: MutableList<String>) {
        fun go(words: String, title: String, items: Map<Int, ItemStack>) {
            val place = context.find(words)
            sent.clear()
            context.press(words)
            waitFor(context) { sent.isNotEmpty() }
            Frames(context).use { frames ->
                fake.lateMenu(title, items, 3) {}
                frames.check("$words after ${sent.last()}")
            }
            check(sent.size == 1) { "one click sent $sent" }
            check(context.on { Menus.title } == title) { "it shows ${context.on { Menus.title }}, not $title" }
            check(context.find(words) == place) { "$words went from $place to ${context.find(words)}" }
        }
        fake.menu("Ender Chest (1/9)", page(1))
        waitFor(context, { "the first page did not open" }) { Menus.title == "Ender Chest (1/9)" }
        context.press(ENDERS)
        go(ENDER_2, "Ender Chest (2/9)", page(2))
        go(ENDER_1, "Ender Chest (1/9)", page(1))
        context.press(PACKS)
        go(PACK_1, "Jumbo Backpack (Slot #1)", page(10))
        context.setScreen { null }
    }

    /** The page that you ask for has the frame before the server says a word, and loses it when that says nothing. */
    private fun asks(context: ClientGameTestContext, fake: FakeSkyBlock, sent: MutableList<String>) {
        fun placed() = context.on { game ->
            (game.gui.screen() as AbstractContainerScreen<*>)
                .menu.slots
                .subList(9, OWN)
                .count { it.x >= 0 }
        }

        fun isFramed(names: String?, why: String) = context.framed().let {
            check(if (names == null) it.isEmpty() else it.single() in names.split("|")) { "$why: the frame is on $it" }
        }
        fake.menu("Ender Chest (1/9)", page(1))
        waitFor(context, { "the first page did not open" }) { Menus.title == "Ender Chest (1/9)" }
        context.press(ENDERS)
        isFramed(ENDER_1, "it is open")

        context.press(ENDER_2)
        isFramed(ENDER_2, "you clicked it")
        check(placed() == 0) { "${placed()} slots of the old page can be used" }
        context.waitTicks(SLOW)
        isFramed(ENDER_2, "the server is slow")
        context.waitTicks(UNANSWERED)
        isFramed(ENDER_1, "no answer came")
        check(placed() == 45) { "only ${placed()} slots are back" }

        val own = context.on { slot(OWN + 27).item.copy() }
        val before = context.owned(own)
        sent.clear()
        context.press(ENDER_2)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.shiftClick(OWN + 27)
        check(sent.size == 1 && context.carried().isEmpty) { "clicks in between sent $sent" }
        check(!own.isEmpty && context.owned(own) == before) { "$before of $own became ${context.owned(own)}" }
        context.waitTicks(UNANSWERED)

        // A key of yours for a page of another tab.
        context.on {
            OneActionPerPress.begin()
            Chats.send("/backpack 1")
            OneActionPerPress.end()
        }
        isFramed(PACK_1, "you sent its command")
        context.waitTicks(UNANSWERED)
        isFramed(ENDER_1, "no answer came for the other tab")

        context.press(PACKS)
        context.press(PACK_NEW)
        isFramed(PACK_NEW, "nobody knows what is in it")
        check(context.words().any { it.first == "not opened" }) { "a page that was never opened shows something" }
        context.waitTicks(UNANSWERED)
        isFramed(null, "the open page is on the other tab")
        context.setScreen { null }
    }

    /** The page names in the colour of the frame. */
    private fun ClientGameTestContext.framed(): Set<String> {
        val found = HashSet<String>()
        val old = Texts.seen
        val color = GuiTextRenderState::class.java.getDeclaredField("color").apply { isAccessible = true }
        Texts.seen =
            { text, state -> if (HEAD.matches("$text") && color.getInt(state) == Theme.title) found += "$text" }
        waitTick()
        Texts.seen = old
        return found
    }

    /** The same page as Hypixel shows it: all slots have a place again. */
    private fun usual(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fake.menu("Ender Chest (3/9)", page(3))
        context.waitTicks(3)
        context.pressOriginal()
        context.waitTicks(3)
        context.shot("storage-usual")
        val placed = context.on { game ->
            (game.gui.screen() as AbstractContainerScreen<*>).menu.slots.count { it.x > -100 }
        }
        check(placed > 80) { "only $placed slots have a place" }
        context.setScreen { null }
    }

    /** All that you do with a page, right where it stands among the others. */
    private fun use(context: ClientGameTestContext, fake: FakeSkyBlock, sent: MutableList<String>) {
        val scale = context.on { it.window.guiScale }
        fake.menu("Ender Chest (2/9)", page(2))
        context.waitTicks(3)
        context.at(1, 1)
        context.shot("storage-page-$scale")
        check(context.heads().size == 9 && context.heads().all { it.startsWith("E") }) { "${context.heads()}" }
        speed(context, "STORAGE $scale", 2.0)

        // Out and back again.
        val first = context.on { slot(9).item.copy() }
        context.click(9)
        check(ItemStack.matches(context.carried(), first)) { "the mouse should hold $first" }
        context.shot("storage-carried-$scale")

        // With an item on the mouse nothing of the board does anything, and it says so.
        sent.clear()
        for (words in listOf(ENDER_1, "+")) {
            repeat(2) { context.press(words) }
            check(ItemStack.matches(context.carried(), first)) { "the item is lost after a click on $words" }
            check(context.isBoard()) { "the board is gone after a click on $words" }
        }
        check(sent.isEmpty()) { "with an item on the mouse it sent $sent" }
        context.shot("storage-refused-$scale")
        tabs(context, first, sent)
        context.click(9)
        check(context.carried().isEmpty) { "the item did not go back" }
        check(ItemStack.matches(context.on { slot(9).item.copy() }, first)) { "the item is not where it was" }

        // Over two free slots of the page, half in each.
        val free = context.on { shelf("ender_2").items.indices.filter { shelf("ender_2").items[it].isEmpty } }
        context.click(9)
        context.point(9 + free[0])
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        // A slot counts once the mouse has moved in it.
        context.point(9 + free[0], 3)
        context.point(9 + free[1])
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        val halves = free.take(2).map { index -> context.on { slot(9 + index).item.count } }
        check(halves == List(2) { first.count / 2 }) { "dragging ${first.count} over two slots left $halves" }
        if (!context.carried().isEmpty) context.click(9)
        check(context.carried().isEmpty) { "something is left on the mouse" }

        // With shift it goes over by itself.
        val moved = context.on { slot(9 + free[0]).item.copy() }
        val before = context.owned(moved)
        context.shiftClick(9 + free[0])
        check(context.on { slot(9 + free[0]).item.isEmpty }) { "shift and click left the item there" }
        check(context.owned(moved) == before + moved.count) { "shift and click did not bring the item" }
        check(context.on { shelf("ender_2").items[free[0]].isEmpty }) { "the page was not read again" }

        // A click on another page asks for it, once.
        sent.clear()
        context.press(ENDER_1)
        waitFor(context) { sent.isNotEmpty() }
        context.waitTicks(5)
        check(sent == listOf("enderchest 1")) { "a click on the first page sent $sent" }

        val (width, height) = context.on { it.gui.screen()!!.let { screen -> screen.width to screen.height } }
        context.at(width / 2 - 40, height - 9)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.input.typeChars("ruby")
        context.waitTicks(3)
        context.shot("storage-search-$scale")
        val found = context.words().map { it.first }
        check(found.any { it.endsWith("places") } && found.any { it.startsWith("Sacks") }) { "$found" }
        val finds = listOf("ender", "backpack").map { kind ->
            context.on {
                StorageContents.shelves.filter { it.key.startsWith(kind) }.sumOf { page -> page.items.count(::isRuby) }
            }
        }
        check(finds.all { it > 0 && "$it" in found }) { "the tabs should tell of $finds finds: $found" }
        context.press(PACKS)
        context.shot("storage-search-packs-$scale")
        context.press(ENDERS)
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        context.waitTicks(3)
        check(context.on { it.gui.screen() == null }) { "escape did not close the storage" }
        context.runOnClient<RuntimeException> { Commands.run("find") }
        context.waitTicks(3)
        repeat(4) { context.input.pressKey(InputConstants.KEY_BACKSPACE) }
        context.waitTicks(2)
        context.shot("storage-find-$scale")
        context.setScreen { null }
    }

    /** Another tab with an item on the mouse: nothing is sent, nothing moves, and the open page cannot be hit. */
    private fun tabs(context: ClientGameTestContext, held: ItemStack, sent: List<String>) {
        val scale = context.on { it.window.guiScale }
        var uses = 0
        val scope = Scope("test")
        context.runOnClient<RuntimeException> { with(scope) { Menus.slotUsed.listen { if (!it.isStopped) uses++ } } }
        val before =
            context.on { slot(0).let { it.container }.let { page -> (0 until 54).map { page.getItem(it).copy() } } }
        val at = context.on { slot(9).let { it.x + 2 to it.y + 2 } }
        repeat(2) { context.press(PACKS) }
        context.at(1, 100)
        context.shot("storage-packs-$scale")
        check(context.heads().size == BACKPACKS) { "${context.heads()}" }
        check(context.on { (0 until 54).all { slot(it).x < 0 } }) {
            "slots of the open page are on the tab with backpacks"
        }
        // Where a slot of the open page was a moment ago.
        repeat(2) {
            context.at(at.first, at.second)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(3)
        }
        check(ItemStack.matches(context.carried(), held)) { "the item is lost on another tab" }
        check(uses == 0 && sent.isEmpty()) { "another tab made $uses clicks and sent $sent" }
        // Into a free place of your own, and from there with shift: it would go to the page that you do not see.
        val free = context.on { (OWN until OWN + 27).first { slot(it).item.isEmpty } }
        context.click(free)
        check(context.carried().isEmpty) { "your own items take nothing on another tab" }
        context.shiftClick(free)
        check(ItemStack.matches(context.on { slot(free).item.copy() }, held)) { "the item went to a page out of sight" }
        context.click(free)
        context.press(ENDERS)
        check(ItemStack.matches(context.carried(), held)) { "the item is lost on the way back" }
        val after =
            context.on { slot(0).let { it.container }.let { page -> (0 until 54).map { page.getItem(it).copy() } } }
        check(before.zip(after).all { (a, b) -> ItemStack.matches(a, b) }) { "the open page changed out of sight" }
        context.runOnClient<RuntimeException> { scope.stop() }
    }

    /** Three pages under a name of your own, and one of them dragged to the front. */
    private fun layout(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fake.menu("Ender Chest (2/9)", page(2))
        context.waitTicks(3)
        context.press("+")
        context.input.typeChars("Mining")
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.waitTicks(2)
        context.press(PACK_1)
        context.press(ENDER_2)
        context.press(ENDER_1)
        val (x, y) = context.find(ENDER_2)
        context.at(x, y)
        context.shot("storage-arrange")
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        val (toX, toY) = context.find(PACK_1)
        context.at(toX, toY)
        context.shot("storage-drag")
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(2)
        context.press("Done")
        context.shot("storage-layout")
        context.input.resizeWindow(2576, 1440)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
        context.waitTicks(3)
        context.shot("storage-layout-6")
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        context.waitTicks(3)
        val saved = dataDir.resolve("stock/Coconut/layouts.json").readText()
        check("""{"Mining":["ender_2","backpack_1","ender_1"]}""" in saved) { "the layout is $saved" }
        quiet(context, fake)
        context.runOnClient<RuntimeException> { Commands.run("find") }
        quiet(context, fake)
        fake.menu("Ender Chest (2/9)", page(2))
        context.waitTicks(3)
        // Your layout has this page, so it stays. The third page of the ender chest is not in it.
        check(context.heads().size == 3) { "the layout is gone: ${context.heads()}" }
        context.setScreen { null }
        fake.menu("Ender Chest (3/9)", page(3))
        context.waitTicks(3)
        check(context.heads().size == 9) { "the opened page is not on the tab: ${context.heads()}" }
        fake.menu("Large Backpack (Slot #13)", page(22).filterKeys { it < 36 }, 4)
        context.waitTicks(3)
        check(context.heads().size == BACKPACKS) { "the opened backpack is not on the tab: ${context.heads()}" }
        context.setScreen { null }
        context.runOnClient<RuntimeException> { Commands.run("find") }
        check(context.heads().size == BACKPACKS) { "the last tab did not stay: ${context.heads()}" }
        context.press("Mining")
        check(context.heads().size == 3) { "the layout did not come back: ${context.heads()}" }
        context.press(ENDERS)
        context.setScreen { null }
    }

    /** A fresh line of the chat and the hearts do not show around the open screen, and are there once you close it. */
    private fun quiet(context: ClientGameTestContext, fake: FakeSkyBlock) {
        context.waitTicks(3)
        val name = context.on {
            it.gui
                .screen()!!
                .javaClass.simpleName
        }
        fake.chat("§d████████ a fresh line of $name")
        context.waitTicks(5)
        val (behind, hearts) = context.around("storage-chat-$name")
        check(behind == 0) { "$behind pixels of the chat show through $name" }
        check(hearts == 0) { "$hearts pixels of the hearts look out from under $name" }
        context.setScreen { null }
        context.waitTicks(3)
        val (line, heart) = context.around("storage-chat-after-$name")
        check(line > 0 && heart > 0) { "after $name the line has $line pixels and the hearts $heart" }
    }

    /**
     * How many pixels at the lower left, where the chat is and no page of the layout, are pink. And how many are red
     * where the first heart is, just left of your own items.
     */
    private fun ClientGameTestContext.around(name: String): Pair<Int, Int> {
        val picture = ImageIO.read(takeScreenshot(name).toFile())
        val scale = on { it.window.guiScale }

        fun count(across: IntRange, fits: (Color) -> Boolean) = across.sumOf { x ->
            (picture.height * 3 / 4 until picture.height * 15 / 16).count { y -> fits(Color(picture.getRGB(x, y))) }
        }
        val middle = picture.width / 2
        val pink = count(0 until picture.width / 3) { minOf(it.red, it.blue) > it.green + 25 }
        val red = count(middle - 91 * scale until middle - 85 * scale) { it.red > maxOf(it.green, it.blue) + 30 }
        return pink to red
    }

    /** The smallest window at scale 6, where tabs and buttons need a line of their own. */
    private fun narrow(context: ClientGameTestContext, fake: FakeSkyBlock) {
        context.input.resizeWindow(1920, 1440)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
        context.runOnClient<RuntimeException> { Commands.run("storage all on") }
        fake.menu("Ender Chest (2/9)", page(2))
        context.waitTicks(3)
        context.press("All")
        context.at(1, 100)
        context.shot("storage-narrow")
        val words = context.words().map { it.first }
        check(context.heads().size == PAGES) { "not all pages are in sight: $words" }
        check("Mining" in words) { "a button is missing: $words" }
        context.runOnClient<RuntimeException> { Commands.run("storage all off") }
        context.setScreen { null }
        fake.menu("Ender Chest (2/9)", page(2))
        context.waitTicks(3)
        check(context.heads().size == 9) { "without the tab for all it is not the ender chest: ${context.heads()}" }
        context.setScreen { null }
        context.input.resizeWindow(2576, 1440)
    }

    /** All that is in the storage, in the windows that the pictures of a page are taken in: 640x351 and 480x264. */
    private fun usualWindows(context: ClientGameTestContext, fake: FakeSkyBlock) {
        for ((width, height) in listOf(640 to 351, 480 to 264)) {
            context.input.resizeWindow(width * 3, height * 3)
            context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
            fake.menu("Ender Chest (2/9)", page(2))
            context.settle()
            context.at(1, 100)
            context.shot("storage-ender-${width}x$height")
            check(context.heads().size == 9) { "not the whole ender chest at $width: ${context.heads()}" }
            context.press(PACKS)
            context.at(1, 100)
            context.shot("storage-packs-${width}x$height")
            context.setScreen { null }
        }
        context.input.resizeWindow(2576, 1440)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
    }

    /** Sort ideas are there only when you ask for them. */
    private fun ideas(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fake.menu("Ender Chest (2/9)", page(2))
        context.waitTicks(3)
        check(context.words().none { it.first == "Sort ideas" }) { "sort ideas are there without being asked for" }
        context.runOnClient<RuntimeException> { Commands.run("storage ideas on") }
        context.setScreen { null }
        fake.menu("Ender Chest (2/9)", page(2))
        context.waitTicks(3)
        val (x, y) = context.find("Sort ideas")
        context.at(x, y + 16)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        context.shot("storage-ideas")
        context.runOnClient<RuntimeException> { Commands.run("storage ideas off") }
        context.setScreen { null }
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
    }

    /** A chest that the search found is marked, and the server hears that its menu is closed. */
    private fun chest(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fake.fillChest(gem("ruby", "§9", 33))
        context.waitTicks(5)
        context.input.pressKey { it.keyUse }
        waitFor(context) { StorageContents.shelves.any { it.at != null } }
        context.setScreen { null }
        context.waitTicks(3)
        context.runOnClient<RuntimeException> { Commands.run("find ruby") }
        fake.menu("Ender Chest (2/9)", page(2))
        context.waitTicks(3)
        context.shot("storage-chest")
        context.press("Chest 33")
        waitFor(context) { Waypoints.goal?.name == "Chest" }
        check(context.on { it.player!!.containerMenu === it.player!!.inventoryMenu }) { "the menu is still open" }
        context.runOnClient<RuntimeException> { Commands.run("find") }
        context.setScreen { null }
    }

    /** The chest got a second half at its lower side, so it has another corner now. */
    private fun double(context: ClientGameTestContext) {
        // The screen of "find" opens a moment after the command and would take the click.
        context.settle()
        context.setScreen { null }
        context.settle()
        context.input.pressKey { it.keyUse }
        waitFor(context, { "the large chest is not there" }) { chests().any { it.items.size == DOUBLE } }
        check(context.on { chests().size == 1 }) {
            "one chest is there twice: ${context.on { chests().map { it.key } }}"
        }
        context.setScreen { null }
        context.settle()
    }

    private fun chests() = StorageContents.shelves.filter { it.at != null }

    /** The pages of one profile are gone on the other one, and come back from the disk. */
    private fun otherProfile(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val before = context.on { StorageContents.shelves }
        fake.chat("§aYou are playing on profile: §eApple")
        context.waitTicks(3)
        check(context.on { StorageContents.profile == "Apple" && StorageContents.shelves.isEmpty() }) {
            "the pages are those of another profile"
        }
        fake.chat("§aYou are playing on profile: §eCoconut")
        waitFor(context) { StorageContents.shelves.isNotEmpty() }
        check(dataDir.resolve("stock/Coconut/ender_2.nbt").exists())
        val after = context.on { StorageContents.shelves }
        check(before.map { it.key } == after.map { it.key }) { "${after.map { it.key }}" }
        before.zip(after).forEach { (a, b) ->
            check(a.items.indices.all { ItemStack.matches(a.items[it], b.items[it]) }) { "${a.key} came back changed" }
        }
        // The first id belongs to what is there. A new profile with the same name begins empty.
        fake.chat("§8Profile ID: $FIRST")
        context.settle()
        check(context.on { StorageContents.shelves.size == after.size }) { "the id took the pages away" }
        fake.chat("§aYou are playing on profile: §eCoconut")
        fake.chat("§8Profile ID: ${FIRST.replace('1', '2')}")
        waitFor(context, { "the pages of the old Coconut stay" }) { StorageContents.shelves.isEmpty() }
        fake.chat("§8Profile ID: $FIRST")
        waitFor(context, { "the pages do not come back" }) { StorageContents.shelves.size == after.size }
    }

    private fun shelf(key: String) = StorageContents.shelves.first { it.key == key }

    private fun slot(index: Int) =
        (
            net.minecraft.client.Minecraft
                .getInstance()
                .gui
                .screen() as AbstractContainerScreen<*>
        ).menu.slots[index]

    private fun ClientGameTestContext.click(index: Int) {
        point(index)
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        waitTicks(3)
    }

    /** The test input never tells the game about shift, so the screen gets the press itself. */
    private fun ClientGameTestContext.shiftClick(index: Int) {
        point(index)
        runOnClient<RuntimeException> { game ->
            val at = slot(index).let { it.x + 2.5 to it.y + 2.5 }
            val press = MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, SHIFT)
            val event = MouseButtonEvent(at.first, at.second, press)
            game.gui.screen()!!.mouseClicked(event, false)
            game.gui.screen()!!.mouseReleased(event)
        }
        waitTicks(4)
    }

    /** Two pixels into the slot: the slots of a page may be only five wide. */
    private fun ClientGameTestContext.point(index: Int, by: Int = 2) {
        val (x, y) = on { slot(index).let { it.x + by to it.y + by } }
        at(x, y)
    }

    private fun ClientGameTestContext.at(x: Int, y: Int) {
        val scale = on { it.window.guiScale }
        input.setCursorPos((x + 0.5) * scale, (y + 0.5) * scale)
        waitTicks(2)
    }

    /** All texts of the last pictures, each with the middle of its place. */
    private fun ClientGameTestContext.words(): List<Pair<String, Pair<Int, Int>>> {
        val found = LinkedHashSet<Pair<String, Pair<Int, Int>>>()
        val old = Texts.seen
        Texts.seen = { text, state ->
            state.bounds()?.let { found += "$text" to (it.left() + it.width() / 2 to it.top() + it.height() / 2) }
        }
        waitTicks(2)
        Texts.seen = old
        return found.toList()
    }

    /** Where one of these [names], with bars between, is written. */
    private fun ClientGameTestContext.find(names: String): Pair<Int, Int> {
        val all = words()
        return all.lastOrNull { it.first in names.split("|") }?.second ?: error("no $names in ${all.map { it.first }}")
    }

    private fun ClientGameTestContext.press(names: String) {
        val (x, y) = find(names)
        at(x, y)
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        waitTicks(2)
    }

    private fun ClientGameTestContext.heads() = words().map { it.first }.filter { HEAD.matches(it) }.distinct()

    private fun isRuby(stack: ItemStack) = "Ruby" in stack.hoverName.string

    private fun ClientGameTestContext.carried() = on {
        it.player!!
            .containerMenu.carried
            .copy()
    }

    private fun ClientGameTestContext.isBoard() = on {
        it.gui
            .screen()!!
            .javaClass.simpleName == "StorageMenu"
    }

    private fun ClientGameTestContext.owned(stack: ItemStack) = on { game ->
        val inventory = game.player!!.inventory
        (0 until 36).map(inventory::getItem).filter { ItemStack.isSameItemSameComponents(it, stack) }.sumOf { it.count }
    }

    private fun <T> ClientGameTestContext.on(run: (net.minecraft.client.Minecraft) -> T): T =
        computeOnClient<T, RuntimeException> { run(it) }

    private companion object {
        const val DOUBLE = 54
        const val FIRST = "11111111-1111-1111-1111-111111111111"
        const val BACKPACKS = 18
        const val SHIFT = 1
        const val PAGES = 9 + BACKPACKS
        const val ENDERS = "Ender chest|Ender"
        const val PACKS = "Backpacks|Packs"

        /** The first slot of your own items in a menu of six rows. */
        const val OWN = 54

        /** The long name where there is room for it, else the short one. */
        const val ENDER_1 = "Ender Chest 1|Ender 1"
        const val ENDER_2 = "Ender Chest 2|Ender 2"
        const val PACK_1 = "Backpack 1|Pack 1"

        /** The last one, which no test opens. */
        const val PACK_NEW = "Backpack 18|Pack 18"

        /** More ticks than a page waits for the server. */
        const val UNANSWERED = 34

        /** As many as a slow moment of Hypixel. */
        const val SLOW = 20
        val HEAD = Regex("""(Ender Chest |Ender |E|Backpack |Pack |P)\d+""")
    }

    /** As many slots as a real player has: some large ones, more small ones. */
    private fun backpack(page: Int) = if (page <= 2) {
        45
    } else if (page <= 8) {
        36
    } else {
        27
    }

    private fun kind(page: Int) = when (backpack(page)) {
        45 -> "Jumbo"
        36 -> "Greater"
        else -> "Large"
    }

    private fun overview() = buildMap {
        for (page in 1..9) {
            val lore = arrayOf("", "§7Also accessible via §e/enderchest $page", "", "§eLeft-click to open!")
            put(8 + page, FakeSkyBlock.item(Items.PAPER, "", "§aEnder Chest Page $page", *lore))
        }
        for (page in 1..BACKPACKS) {
            val lore = arrayOf("§6${kind(page)} Backpack", "§7This backpack has §a${backpack(page)} §7slots.")
            put(26 + page, FakeSkyBlock.item(Items.PLAYER_HEAD, "", "§aBackpack Slot $page", *lore))
        }
        put(45, FakeSkyBlock.item(Items.GUNPOWDER, "", "§cLocked Backpack Slot 19", "§7Talk to Tia the Fairy"))
    }

    /** The buttons of Hypixel in the first row, and below them a mix that is the same in each run. */
    private fun page(number: Int) = buildMap {
        put(0, FakeSkyBlock.item(Items.BARRIER, "", "§cClose"))
        val things = listOf(
            gem("ruby", "§9", 64),
            gem("jade", "§9", 12),
            gem("opal", "§5", 40),
            FakeSkyBlock.item(Items.EGG, "GOBLIN_EGG", "§9Goblin Egg", "§9§lRARE").copyWithCount(9),
            FakeSkyBlock.item(Items.IRON_INGOT, "REFINED_MITHRIL", "§5Refined Mithril", "§5§lEPIC").copyWithCount(21),
            FakeSkyBlock.item(Items.DIAMOND_SWORD, "ASPECT_OF_THE_END", "§9Aspect of the End", "§9§lRARE SWORD"),
            FakeSkyBlock.item(Items.GOLDEN_APPLE, "TREASURITE", "§6Treasurite", "§6§lLEGENDARY").copyWithCount(3),
        )
        for (slot in 0 until 45) {
            val pick = (slot * 7 + number * 5 + slot / 4) % 11
            if (slot == 0) {
                put(9, things[number % 7])
            } else if (pick < 7) {
                put(9 + slot, things[(pick + number) % 7].copy())
            }
        }
    }

    private fun gem(kind: String, color: String, count: Int) = FakeSkyBlock
        .item(
            if (kind == "ruby") {
                Items.REDSTONE
            } else if (kind == "jade") {
                Items.EMERALD
            } else {
                Items.QUARTZ
            },
            "FLAWLESS_${kind.uppercase()}_GEM",
            "${color}Flawless ${kind.replaceFirstChar { it.uppercase() }} Gemstone",
            "$color§l${if (color == "§5") "EPIC" else "RARE"}",
        ).copyWithCount(count)

    private fun sack(kind: String) = FakeSkyBlock.item(
        Items.PLAYER_HEAD,
        "ROUGH_${kind.uppercase()}_GEM",
        "§a${kind.replaceFirstChar { it.uppercase() }} Gemstones",
        " §fRough: §a12,480",
        " §aFlawed: §a51",
        " §9Fine: §a3",
        "",
        "§7Stored: §e13,040§7/60k",
    )
}
