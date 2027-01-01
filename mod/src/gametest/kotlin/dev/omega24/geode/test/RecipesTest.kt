package dev.omega24.geode.test

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.Tooltip
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Zone
import me.shedaniel.rei.api.client.gui.screen.DisplayScreen
import me.shedaniel.rei.api.client.gui.widgets.Button
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry
import me.shedaniel.rei.api.client.view.ViewSearchBuilder
import me.shedaniel.rei.api.common.plugins.PluginManager
import me.shedaniel.rei.api.common.util.EntryStacks
import me.shedaniel.rei.impl.client.REIRuntimeImpl
import me.shedaniel.rei.impl.client.gui.ScreenOverlayImpl
import me.shedaniel.rei.impl.client.gui.widget.entrylist.EntryListStackEntry
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.gui.components.events.ContainerEventHandler
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.awt.Color
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.outputStream
import kotlin.io.path.writeText
import kotlin.math.abs

/** R and U on an item from Hypixel, and what each kind of recipe looks like in REI. */
class RecipesTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        writeItemData()
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            val start = System.nanoTime()
            context.runOnClient<RuntimeException> {
                Commands.run("recipes off")
                Commands.run("recipes on")
            }
            val sword = FakeSkyBlock.item(Items.DIAMOND_SWORD, "ASPECT_OF_THE_END", "§5Legendary Aspect of the End")
            waitFor(context) { SkyItems.catalog != null }
            val read = System.nanoTime()
            context.waitTicks(5)
            waitFor(context) { !PluginManager.areAnyReloading() && EntryRegistry.getInstance().size() > 0 }
            println("RECIPES read ${(read - start) / 1_000_000} ms, REI ${(System.nanoTime() - read) / 1_000_000} ms")
            val shown = EntryRegistry
                .getInstance()
                .entryStacks
                .toList()
                .map { SkyItems.id(it.value as ItemStack) }
            val missing = SkyItems.catalog!!.items.keys - shown.toSet()
            // REI knows items apart by a hash that differs per start; now and then two of the thousands clash.
            check(missing.size <= 2) { "REI misses ${missing.size} items: ${missing.take(40)}" }

            fake.give(0, sword)
            context.input.pressKey { it.keyInventory }
            context.waitTicks(5)
            // The first slot of the hotbar.
            context.input.setCursorPos(1000.0, 975.0)
            context.waitTicks(2)
            context.runOnClient<RuntimeException> {
                val right = Hud.drawn.keys.filter { it.zone == Zone.NOTES || it.zone == Zone.RIGHT }
                check(right.isEmpty()) { "${right.map { it.name }} lies on the item list" }
            }
            context.shot("recipes-list")
            context.input.pressKey(InputConstants.KEY_R)
            context.waitTicks(5)
            context.shot("recipes-crafting")
            table(context, fake)
            context.setScreen { null }
            for (id in listOf(
                "ENCHANTED_DIAMOND",
                "TOMIOKA_NPC",
                "ZEALOT_BRUISER_MONSTER",
                "BAL;3",
                "GLACITE_JEWEL",
                "HEAVY_PEARL",
            )) {
                val opened = context.computeOnClient<Boolean, RuntimeException> {
                    ViewSearchBuilder.builder().addUsagesFor(EntryStacks.of(SkyItems.stack(id))).open()
                }
                check(opened) { "no uses of $id" }
                context.waitTicks(3)
                context.shot("recipes-uses-${id.lowercase().replace(';', '-')}")
                context.setScreen { null }
            }
            wiki(context)
            minion(context, fake, world)
            units(context, fake)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            for (scale in listOf(3, 6)) list(context, scale)
            context.runOnClient<RuntimeException> { Commands.run("recipes off") }
            context.waitTicks(5)
            waitFor(context) { !PluginManager.areAnyReloading() && EntryRegistry.getInstance().size() > 1000 }
            context.runOnClient<RuntimeException> { Commands.run("recipes on") }
            Fits.checkScreens()
        }
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.input.resizeWindow(1920, 1056)
    }

    /** One click on a recipe of the crafting table opens it there; a forge has no such button, nor has a world of yours. */
    private fun table(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun all(parent: ContainerEventHandler): List<GuiEventListener> =
            parent.children().flatMap { listOf(it) + if (it is ContainerEventHandler) all(it) else emptyList() }

        fun buttons(words: String = "Supercraft") = context.on { game ->
            all(game.gui.screen()!!).filterIsInstance<Button>().filter { it.text.string.trim() == words }.distinct()
        }

        // The first side bar starts the modules anew, so REI may still read the items.
        fun recipes(id: String) = waitFor(context, { "no recipe of $id" }) {
            SkyItems.catalog != null && !PluginManager.areAnyReloading() &&
                ViewSearchBuilder.builder().addRecipesFor(EntryStacks.of(SkyItems.stack(id))).open()
        }
        check(buttons().isEmpty()) { "a button outside of SkyBlock" }
        fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
        context.settle()
        recipes("BEJEWELED_HANDLE")
        context.settle()
        check(buttons().isEmpty()) { "a button to the table for the forge" }
        check(buttons("Recipe book").size == 1) { "no button to the recipe book for the forge" }
        for ((name, window) in SIZES) {
            val (width, height, scale) = window
            context.window(width, height, scale)
            recipes("ASPECT_OF_THE_END")
            context.settle()
            context.shot("recipes-table-$name")
            val found = buttons()
            check(found.size == 1) {
                "${found.size} buttons in ${context.on { all(it.gui.screen()!!).map { one -> one.javaClass.name } }}"
            }
            for ((words, line) in listOf("Supercraft" to "viewrecipe ASPECT_OF_THE_END", "Recipe book" to "recipes")) {
                recipes("ASPECT_OF_THE_END")
                context.settle()
                val at = buttons(words).single().bounds
                sent.clear()
                context.input.setCursorPos(at.centerX * scale + 0.0, at.centerY * scale + 0.0)
                context.settle()
                context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
                waitFor(context, { "the click on $words sent nothing" }) { sent.isNotEmpty() }
                context.settle()
                check(sent == listOf(line)) { "the click on $words sent $sent" }
            }
        }
        context.window(2576, 1415, 4)
    }

    private val sent = mutableListOf<String>()

    /** The search stands above the strip with nothing beside it, and a group is one shape with its corners cut. */
    private fun list(context: ClientGameTestContext, scale: Int) {
        if (scale == 6) context.input.resizeWindow(3840, 2109) else context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
        context.setScreen { null }
        context.input.pressKey { it.keyInventory }
        context.waitTicks(5)
        context.input.setCursorPos(5.0, 5.0)
        context.waitTicks(5)
        // They lie on the list.
        context.runOnClient<RuntimeException> { it.gui.toastManager().clear() }

        fun group() = ScreenOverlayImpl
            .getEntryListWidget()
            .children()
            .filterIsInstance<EntryListStackEntry>()
            .filter { it.collapsedStack?.ingredient?.size == GROUP }

        /** Alt and a click, as you open and close a group. */
        fun turn() {
            context.runOnClient<RuntimeException> {
                val at = group().first()
                val click =
                    MouseButtonEvent(
                        at.bounds.centerX + 0.0,
                        at.bounds.centerY + 0.0,
                        MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOD_ALT),
                    )
                at.mouseClicked(click, false)
                at.mouseReleased(click)
            }
            context.waitTicks(3)
        }
        context.runOnClient<RuntimeException> { game ->
            val field = REIRuntimeImpl.getSearchField()!!.bounds
            val list = ScreenOverlayImpl.getInstance().bounds
            val strip = game.window.guiScaledHeight - Hud.STRIP_HEIGHT
            check(field.maxY in strip - 8..strip) { "the search ends at ${field.maxY} and the strip starts at $strip" }
            check(field.maxX >= list.maxX - 8) { "beside the search is room for a button: $field in $list" }
            val all = ScreenOverlayImpl.getEntryListWidget().children().filterIsInstance<EntryListStackEntry>()
            check(all.isNotEmpty() && all.none { it.bounds.intersects(field) }) { "an item lies on the search" }
        }
        context.shot("list-closed-$scale")
        turn()
        val picture = ImageIO.read(context.takeScreenshot("list-open-$scale").toFile())
        val slots =
            context.computeOnClient<List<Pair<Int, Int>>, RuntimeException> {
                group().map { it.bounds.x to it.bounds.y }
            }
        check(slots.map { it.second }.distinct().size > 1) { "the group has one row only: $slots" }

        fun color(x: Int, y: Int) = Color(picture.getRGB(x * scale + scale / 2, y * scale + scale / 2))

        fun off(a: Color, b: Color) = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))
        val (x, y) = slots.first()
        check(off(color(x, y), color(x + 4, y)) > 8) { "the corner of the group at scale $scale is not cut" }
        check(off(color(x + 17, y + 9), color(x + 18, y + 9)) < 8) { "there is a gap between two items of a group" }
        turn()
        context.runOnClient<RuntimeException> {
            // The button "Open" at "Recipes and crafting" in our settings.
            val open = Modules
                .all()
                .first { info -> info.module.id == "recipes" }
                .module.screen!!
            it.gui.setScreen(open(null))
            check("Config" in "${it.gui.screen()?.javaClass?.simpleName}") { "no settings of REI: ${it.gui.screen()}" }
        }
        context.setScreen { null }
        context.waitTicks(3)
    }

    /** A shop is a table, one click makes a part of a tree your goal, and a long id stays on one line. */
    private fun wiki(context: ClientGameTestContext) {
        fun link(name: String) = "<a href='/w/${name.replace(' ', '_')}'>$name</a>"

        fun item(count: String, name: String) =
            "<span class='spriteicon'><a href='/w/${name.replace(' ', '_')}'><img src='a.png' /></a></span> " +
                "<span class='color-green'>$count</span>&#160;${link(name)}"

        fun slot(name: String, count: Int) = "<span class='invslot'><span class='invslot-item' " +
            "data-minetip-title='$name'><img alt='$name.png' /><span class='invslot-stacksize'>$count</span></span></span>"
        val html = "<div class='infobox'><div class='infobox-header'>Item Metadata</div>" +
            "<div class='infobox-row-label'>Item ID</div><div class='infobox-row-value'>" +
            "<code>ASPECT_OF_THE_END_WITH_A_VERY_LONG_NAME</code></div></div>" +
            "<h3>Shop Purchase</h3><table class='wikitable'><tr><th>Merchant</th><th>Cost</th><th>Stock</th></tr>" +
            "<tr><td>${item("", "Tomioka")}</td><td>${item("1", "Enchanted Diamond")}<br />" +
            "${item("16", "Enchanted Eye of Ender")}</td><td>5</td></tr></table>" +
            "<h3>Forging Tree</h3><ul><li>${item("1", "Bejeweled Handle")}<ul><li>${item("3", "Glacite Jewel")}" +
            "</li><li>${item("20,480", "Diamond")}</li></ul></li></ul><h3>Crafting</h3>" +
            "<div class='mcui'><div class='mcui-row'>${slot("Enchanted Eye of Ender", 16)}</div>" +
            "<div class='mcui-row'>${slot("Enchanted Diamond", 1)}</div>" +
            "<div class='mcui-output'>${slot("Aspect of the End", 1)}</div></div>"
        val page = JsonObject().apply {
            addProperty("title", "Aspect of the End")
            addProperty("text", html.replace('\'', '"'))
        }
        val folder = dataDir.resolve("wiki").createDirectories()
        folder.resolve("aspect+of+the+end.json").writeText(JsonObject().apply { add("parse", page) }.toString())

        fun open(name: String) {
            context.runOnClient<RuntimeException> { Commands.run("wiki-page $name") }
            repeat(20) {
                context.waitTick()
                Thread.sleep(20)
            }
        }
        open("Aspect of the End")
        context.shot("wiki-table")

        fun click(x: Double, y: Double) {
            context.input.setCursorPos(x, y)
            context.waitTicks(2)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(2)
        }
        // The + behind the diamonds, and the id at the right.
        click(1174.0, 647.0)
        val goal = context.computeOnClient<String, RuntimeException> { "${Goals.all.firstOrNull()}" }
        check(goal == "20,480 Diamond") { "the goal is $goal" }
        click(2220.0, 371.0)
        val copied = context.computeOnClient<String, RuntimeException> { it.keyboardHandler.clipboard }
        check(copied.isEmpty() || copied == "ASPECT_OF_THE_END_WITH_A_VERY_LONG_NAME") { "copied: $copied" }
        context.shot("wiki-clicked")
        click(1174.0, 647.0)
        val left = context.computeOnClient<Int, RuntimeException> { Goals.all.size }
        check(left == 0) { "the goal is still there" }
        // Pages of the real wiki on this machine; they are not a part of this repository.
        val real = System.getenv("GEODE_WIKI")?.let { Path.of(it).listDirectoryEntries("*.json") }.orEmpty()
        for ((i, file) in real.withIndex()) {
            file.copyTo(folder.resolve("real+$i.json"), overwrite = true)
            open("real $i")
            context.takeScreenshot("wiki-real-$i")
            for (part in 1..2) {
                context.runOnClient<RuntimeException> { it.gui.screen()!!.mouseScrolled(0.0, 0.0, 0.0, -9.0) }
                context.waitTicks(2)
                context.takeScreenshot("wiki-real-$i-$part")
            }
        }
        context.setScreen { null }
    }

    /** Pressed diamonds count for the collection of diamonds, and the sword says that the museum has none. */
    private fun units(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun run(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }
        fake.sidebar(" §7⏣ §bDwarven Village")
        fake.tab(
            *arrayOf("§b§lInfo", "Area: §bDwarven Mines", ""),
            *arrayOf("§e§lCollection:", " §fDiamond VIII§7: §e10,000§6/§e25k", ""),
            *arrayOf("§e§lDaily Quests:", " Fetchur: §aAvailable", " Commission Bonus: §e21h"),
        )
        run("session new")
        for (slot in 9..16) fake.give(slot, ItemStack.EMPTY)
        context.waitTicks(110)
        val diamond = FakeSkyBlock.item(Items.DIAMOND, "ENCHANTED_DIAMOND", "§aEnchanted Diamond")
        fake.give(9, diamond.copyWithCount(5))
        context.waitTicks(5)
        context.runOnClient<RuntimeException> {
            val items = Session.items
            items.add(items.names().first(), 0.0, Dates.now() + 50_000)
        }
        listOf("rates shown on", "rates unit raw", "rates view both", "tooltips museum on").forEach(::run)
        context.waitTicks(25)
        context.shot("rates-raw")
        val timer = run("timer")
        check("Commission Bonus" in timer && "Open today: §fFetchur" in timer) { timer }
        check("Dwarven Village" in run("times")) { run("times") }

        fun tip(given: Boolean) = context.computeOnClient<Boolean, RuntimeException> {
            val sword = FakeSkyBlock.item(Items.DIAMOND_SWORD, "ASPECT_OF_THE_END", "§9Aspect of the End") {
                if (given) putInt("donated_museum", 1)
            }
            // Another mod may take all lines away, and the next tooltip still has to be ours.
            val empty = Tooltip(sword, mutableListOf()).also(Menus.tooltip::send)
            check(empty.lines.isEmpty()) { "a tooltip without lines got ${empty.lines}" }
            val tip = Tooltip(sword, mutableListOf(sword.hoverName))
            Menus.tooltip.send(tip)
            tip.lines.any { "museum" in it.string }
        }
        // What is missing is what you can do, so it waits for Shift.
        check(!tip(given = false)) { "it says without a key that the museum has none" }
        context.input.holdShift()
        check(tip(given = false)) { "it does not say that the museum has none" }
        check(!tip(given = true)) { "it was given" }
        check(!tip(given = false)) { "it forgot what was given" }
        context.input.releaseShift()
        listOf("rates shown reset", "rates unit reset", "rates view reset", "tooltips museum reset").forEach(::run)
    }

    /** Its menu tells how full it is, the item data what the next tier needs. */
    private fun minion(context: ClientGameTestContext, fake: FakeSkyBlock, world: TestSingleplayerContext) {
        fun run(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }
        fake.sidebar(" §7⏣ §bYour Island")
        fake.tab("§b§lInfo", "Area: §bPrivate Island")
        // Also where REI has no list, its keys show recipes and uses.
        for (key in listOf(InputConstants.KEY_R, InputConstants.KEY_U)) {
            fake.menu("Rewards", mapOf(13 to SkyItems.stack("ENCHANTED_DIAMOND")), 3)
            context.waitTicks(3)
            check(
                !context.computeOnClient<Boolean, RuntimeException> {
                    Menus.hasList(it.gui.screen() as ContainerScreen)
                },
            )
            context.hover(13)
            context.input.pressKey(key)
            context.waitTicks(5)
            check(context.computeOnClient<Boolean, RuntimeException> { it.gui.screen() is DisplayScreen }) {
                "key $key showed no recipe"
            }
            context.setScreen { null }
        }
        world.server.runCommand("execute at @p run summon armor_stand ~ ~ ~2 {NoGravity:1b}")
        world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 20")
        context.waitTicks(5)
        fake.menu(
            "Cow Minion X",
            mapOf(
                4 to FakeSkyBlock.item(
                    Items.PLAYER_HEAD,
                    "COW_GENERATOR_10",
                    "§9Cow Minion X",
                    "§7Time Between Actions: §a13.6s",
                    "§7Max Storage: §e960",
                ),
                21 to FakeSkyBlock.item(Items.LEATHER, "LEATHER", "§fLeather").copyWithCount(64),
            ),
        )
        context.waitTicks(5)
        context.setScreen { null }
        context.waitTicks(25)
        // 12.5 of 15 slots are still free until it is as full as you want it.
        val before = run("timer")
        check("3h 1m §fCow Minion X §8full" in before && "upgrade" !in before) { before }
        val leather = FakeSkyBlock.item(Items.LEATHER, "ENCHANTED_LEATHER", "§aEnchanted Leather")
        for (slot in 9..16) fake.give(slot, leather.copyWithCount(64))
        context.runOnClient<RuntimeException> { StorageContents.changed.send(Unit) }
        context.waitTicks(25)
        check("ready §fCow Minion X §8upgrade" in run("timer")) { run("timer") }
        context.shot("minion-upgrade")
        // Gone from its place.
        world.server.runCommand("kill @e[type=armor_stand]")
        context.waitTicks(30)
        check("Cow Minion" !in run("timer")) { run("timer") }
    }
}

private const val GROUP = 14

/** A few real files of the item data, or with -Pneu all of it. */
internal fun writeItemData() {
    val zip = dataDir.createDirectories().resolve("neu.zip")
    System.getProperty("geode.neu")?.let {
        Path.of(it).copyTo(zip, overwrite = true)
        return
    }
    val files = JsonParser.parseString(RecipesTest::class.java.getResource("/neu.json")!!.readText()).asJsonObject
    // One group that is longer than a row of the list.
    val gems = List(GROUP) { "AA_GEM_${'A' + it}" }
    for (id in gems) {
        val gem = files.getAsJsonObject("items/DIAMOND.json").deepCopy()
        gem.addProperty("internalname", id)
        gem.addProperty("displayname", "§aAa Gem ${id.last()}")
        gem.addProperty("nbttag", gem["nbttag"].asString.replace("\"DIAMOND\"", "\"$id\""))
        listOf("vanilla", "recipe").forEach(gem::remove)
        files.add("items/$id.json", gem)
    }
    files.getAsJsonObject("constants/parents.json").add(gems[0], JsonArray().apply { gems.drop(1).forEach(::add) })
    ZipOutputStream(zip.outputStream()).use { out ->
        for ((name, json) in files.entrySet()) {
            out.putNextEntry(ZipEntry("repo/$name"))
            out.write(json.toString().toByteArray())
        }
    }
}
