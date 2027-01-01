package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.plainName
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items

/** The armor sets with what you saw last beside them: another page, and your equipment. */
class SetsTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        val sent = ArrayList<String>()
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            fake.chat("§aYou are playing on profile: §eCoconut")
            context.window(1920, 1053, 3)
            open("(1/1) Equipment Sets", LINES, EQUIPMENT)
            open("(2/2) Armor Sets", FAR, ARMOR)
            for ((width, height) in listOf(1920 to 1053, 1440 to 792)) {
                context.window(width, height, 3)
                open("(1/2) Armor Sets", NEAR, ARMOR)
                context.takeScreenshot("sets and equipment ${width / 3}x${height / 3}")
                check(Fits.says(context, "Armor and equipment")) { "not both sides: ${Fits.all(context)}" }
            }
            point(FAR.last())
            context.takeScreenshot("sets with the mouse on another page")
            click()
            check(taken() == "Next Page") { "a set of page 2 took '${taken()}'" }
            open("(1/2) Armor Sets", NEAR, ARMOR)
            point(LINES.first())
            click()
            check(sent.lastOrNull() == "loadouts") { "a line of equipment sent $sent" }
            open("(1/2) Armor Sets", NEAR, ARMOR)
            point(NEAR.first(), up = 60.0)
            check(Fits.all(context).contains("${NEAR.first()} ")) { "no piece is named: ${Fits.all(context)}" }
            context.takeScreenshot("sets with the mouse on a piece")
            scroll()
            edit()
            context.setScreen { null }
        }
    }

    /** A page that is too long can be moved, and it stays where it is when you pin something there. */
    private fun scroll() {
        context.window(960, 720, 3)
        open("(1/2) Armor Sets", NEAR, ARMOR)
        val before = Fits.find(context, "13").second
        context.input.scroll(-50.0)
        context.settle()
        val (x, y) = Fits.find(context, LINES.last())
        context.takeScreenshot("sets at the end of a small window")
        check(Fits.find(context, "13").second < before) { "the page does not move" }
        context.input.setCursorPos(x + DOT, y)
        context.settle()
        click()
        check(context.on { ProfileFile("sets.json").json.toString() }.contains(""""9":{"pin":true}""")) { "no pin" }
        check(Fits.find(context, LINES.last()).second == y) { "the page went back to its top" }
    }

    /** All three ways to change the sets do the same. Each leaves the editor again, as it stays while you turn pages. */
    private fun edit() {
        for (how in listOf("one", "columns", "models")) {
            context.command("menu edit $how")
            for ((width, height) in listOf(1920 to 1053, 1440 to 792)) {
                context.window(width, height, 3)
                open("(1/2) Armor Sets", NEAR, ARMOR)
                hit("Edit")
                context.takeScreenshot("sets to edit in $how ${width / 3}x${height / 3}")
                Fits.screen(context, "sets to edit in $how")
                hit("Edit")
            }
        }
        context.window(1920, 1053, 3)
        open("(1/2) Armor Sets", NEAR, ARMOR)
        hit("Edit")
        named("Tarantula", "Spider") { context.input.pressKey(InputConstants.KEY_RETURN) }
        check("Spider" in Fits.all(context)) { "Enter does not keep the name" }
        named("Superior", "Old") { hit("Divan") }
        check("Old" in Fits.all(context)) { "a click on another name does not keep the name" }
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        named("Mastiff", "Dog") { context.input.pressKey(InputConstants.KEY_ESCAPE) }
        check("Mastiff" in Fits.all(context)) { "Escape changes the name" }
        hit("Edit")
        context.command("menu edit reset")
    }

    private fun named(old: String, new: String, end: () -> Unit) {
        hit(old)
        context.takeScreenshot("sets while you name $old")
        context.input.typeChars("s")
        check("${old}s" in Fits.frame(context)) { "the line does not begin with the old name" }
        repeat(20) { context.input.pressKey(InputConstants.KEY_BACKSPACE) }
        context.input.typeChars(new)
        end()
        context.settle()
    }

    private fun hit(words: String) {
        point(words)
        click()
    }

    private fun open(title: String, names: List<String>, pieces: List<Pair<Item, String>>) {
        fake.closeMenu()
        val items = names.flatMapIndexed { column, name ->
            pieces.mapIndexed { row, (item, piece) ->
                column + row * COLUMNS to FakeSkyBlock.item(item, "", "§6$name $piece")
            }
        }
        val states = names.indices.map { column ->
            val state = if (column == 1) "Equipped" else "Ready"
            COLUMNS * 4 + column to FakeSkyBlock.item(Items.EMERALD, "", "§7Slot ${column + 1}: §a$state")
        }
        val buttons = mapOf(
            45 to FakeSkyBlock.item(Items.ARROW, "", "§aPrevious Page"),
            48 to FakeSkyBlock.item(Items.ARROW, "", "§aGo Back"),
            53 to FakeSkyBlock.item(Items.ARROW, "", "§aNext Page"),
        )
        fake.menu(title, items.toMap() + states + buttons)
        waitFor(context, { "$title does not come" }) { Minecraft.getInstance().gui.screen() is StandsFor }
        context.input.setCursorPos(1.0, 1.0)
        context.settle()
    }

    private fun point(words: String, up: Double = 0.0) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y - up)
        context.settle()
    }

    private fun click() {
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    private fun taken() = context.on {
        it.player!!
            .containerMenu.carried.plainName
    }

    private companion object {
        const val COLUMNS = 9

        /** From the middle of the name of a line to its dot, at scale 2, which is the most that a small window gets. */
        const val DOT = 118.0 * 2
        val NEAR =
            listOf("Divan", "Wise Yog", "Glossy Mineral", "Tarantula", "Superior", "Diver's", "Mastiff", "Frozen Blaze")
        val FAR = listOf("Young Dragon", "Fig", "Shark Scale", "Sorrow")
        val LINES = List(COLUMNS) { "Cape ${'A' + it}" }
        val ARMOR = listOf(
            Items.IRON_HELMET to "Helmet",
            Items.DIAMOND_CHESTPLATE to "Chestplate",
            Items.GOLDEN_LEGGINGS to "Leggings",
            Items.IRON_BOOTS to "Boots",
        )
        val EQUIPMENT = listOf(
            Items.STRING to "Necklace",
            Items.LEATHER to "Cloak",
            Items.LEAD to "Belt",
            Items.PAPER to "Gloves",
        )
    }
}
