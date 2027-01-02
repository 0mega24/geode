package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.world.item.Items

/** From "what does it need" over a goal to taking the parts out of the sacks, with one command for each click. */
class CraftTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private val sent = ArrayList<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        writeItemData()
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            context.window(2576, 1415, 4)
            listOf("recipes off", "recipes on").forEach(context::command)
            waitFor(context, { "no recipes" }) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §aYour Island", PURSE, BITS)
            fake.tab("§b§lInfo", "Area: §bPrivate Island", "")
            fake.chat("§aYou are playing on profile: §eMango")
            fake.give(0, item(Items.DIAMOND, "ENCHANTED_DIAMOND", "§aEnchanted Diamond"))
            fake.menu("Large Enchanted Sack", mapOf(10 to eyes(1, "§7Stored: §e40§7/20k")))
            fake.menu("Ender Chest (1/9)", mapOf(9 to eyes(8)))
            fake.closeMenu()
            chest(world, fake)

            // Two swords take 64 eyes: 40 in the sack, 8 in the ender chest, 20 in a chest on the island.
            open("craft 2 Aspect of the End")
            waitFor(context, { "eyes: ${Owned.places(EYE).map { "${it.name} ${it.count}" }}" }) {
                Owned.count(EYE) == 68L
            }
            sizes()
            click("Add to goals")
            check(context.on { Goals.all } == listOf(Goal("Aspect of the End", 2))) { "the goals are ${Goals.all}" }

            original()

            open("pull")
            sent.clear()
            click("40 in sacks")
            check(sent == listOf("gfs $EYE 40")) { "a click on the first item sent $sent" }
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
            check(sent.size == 1) { "a second click right after it sent $sent" }
            fake.chat("§aMoved §r§e24 Enchanted Eye of Ender§r§a from your Sacks to your inventory.")
            waitFor(context, { "${Sacks.count(EYE)} are left in the sack" }) { Sacks.count(EYE) == 16L }

            // The key works on any item that you point at.
            context.setScreen { null }
            context.input.pressKey { it.keyInventory }
            context.settle()
            context.hover(HOTBAR)
            context.input.pressKey(InputConstants.KEY_C)
            context.settle()
            Fits.screen(context, "the key of a craft")

            // With more in the sack than it takes, only what is missing.
            fake.menu("Large Enchanted Sack", mapOf(10 to eyes(1, "§7Stored: §e100§7/20k")))
            fake.closeMenu()
            open("pull")
            sent.clear()
            waitFor(context, { "the sacks stay grey" }) { Sacks.isReady }
            context.settle()
            click("100 in sacks")
            check(sent == listOf("gfs $EYE 64")) { "a click on more than is missing sent $sent" }
            sacks(fake)
            vault(fake)
            also(fake)
            large(fake)
            forge()
            context.command("goals remove Aspect of the End")
            Fits.checkScreens()
        }
    }

    /** Each way to choose the items and the number, in each window without a fault. */
    private fun sacks(fake: FakeSkyBlock) {
        for ((width, height) in listOf(1920 to 1053, 1440 to 792, 960 to 720)) {
            context.window(width, height, 3)
            for ((name, line) in listOf("goal" to "pull", "search" to "pull eye")) {
                open(line)
                context.input.setCursorPos(1.0, 1.0)
                context.settle()
                context.takeScreenshot("pull $name ${width / 3}")
                val faults = Fits.measure(context).faults()
                check(faults.isEmpty()) { "the sacks, $name, in $width x $height: $faults" }
            }
        }
        context.window(2576, 1415, 4)
        open("pull eye")
        waitFor(context, { "the sacks stay grey" }) { Sacks.isReady }
        context.settle()
        click("Type amount")
        context.input.typeChars("2x4")
        sent.clear()
        click("100 in sacks")
        check(sent == listOf("gfs $EYE 8")) { "a click with 2x4 sent $sent" }
        context.takeScreenshot("pull typed")
        // A right click marks it, and then it is one of the favourites.
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT)
        context.settle()
        click("Favorites")
        Fits.find(context, "100 in sacks")
        context.takeScreenshot("pull favourites")
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        // Enough of it is with you, and the number still says so.
        fake.give(0, item(Items.DIAMOND, "ENCHANTED_DIAMOND", "§aEnchanted Diamond").copyWithCount(2))
        open("pull")
        for (words in listOf("2/2", "done")) Fits.find(context, words)
        context.takeScreenshot("pull done")
    }

    /** What lies in the vault is yours, but Supercraft does not take it from there. */
    private fun vault(fake: FakeSkyBlock) {
        fun places() = Owned.places(EYE).filterNot { it.isAtHand || it.isChest }.map { "${it.name} ${it.count}" }
        fake.menu("Personal Vault", mapOf(10 to eyes(3), 12 to eyes(2)))
        waitFor(context, { "the vault has ${places()}" }) { places() == listOf("Vault 5") }
        fake.closeMenu()
        // Four take more than sacks and storage have, so the vault stands first.
        open("craft 4 Aspect of the End")
        context.takeScreenshot("craft-vault")
        fake.menu("Personal Vault", mapOf(12 to eyes(2)))
        waitFor(context, { "the vault still has ${places()}" }) { places() == listOf("Vault 2") }
        fake.closeMenu()
    }

    /** Its tooltip says where you have more than where you point, and nothing when that is all. */
    private fun also(fake: FakeSkyBlock) {
        fake.give(1, eyes(1))
        context.input.pressKey { it.keyInventory }
        context.settle()
        context.hover(HOTBAR + 1)
        check(Fits.says(context, "You also have")) { "nothing tells where more eyes are: ${Fits.all(context)}" }
        val said = Fits.all(context)
        for (words in listOf("Ender Chest 1: 8", "Vault: 2")) check(words in said) { "no '$words' in $said" }
        check("Here:" !in said) { "it tells of the one that you point at: $said" }
        context.takeScreenshot("also have")
        context.hover(HOTBAR)
        check(Fits.says(context, "You also have", false)) { "you have no other: ${Fits.all(context)}" }
        context.setScreen { null }
    }

    /** What a short number says under the mouse: all of it, and of what. */
    private fun says(short: String, whole: String) {
        val (x, y) = Fits.find(context, short)
        context.input.setCursorPos(x, y)
        check(Fits.says(context, whole)) { "'$short' does not say '$whole': ${Fits.all(context)}" }
    }

    private fun forge() {
        open("craft 3 Travel Scroll to the Dwarven Forge")
        says("Forge 3 for 75k coins", "75,000 coins")
        context.takeScreenshot("craft-coins")
    }

    /** Numbers of four digits at both sides, and a button with one: no column is too narrow for what is in it. */
    private fun large(fake: FakeSkyBlock) {
        fake.menu("Large Enchanted Sack", mapOf(10 to eyes(1, "§7Stored: §e3,931§7/20k")))
        fake.closeMenu()
        for ((width, height, scale) in LARGE) {
            context.window(width, height, scale)
            open("craft 160 Aspect of the End")
            context.input.setCursorPos(1.0, 1.0)
            context.settle()
            context.on { it.gui.toastManager().clear() }
            context.takeScreenshot("craft large ${width / scale}")
            val faults = Fits.measure(context).faults()
            says("3,962 / 5,120", "3,962 of 5,120 Enchanted Eye of Ender")
            check(faults.isEmpty()) { "large numbers in $width x $height at $scale: $faults" }
        }
        context.window(2576, 1415, 4)
        open("craft 160 Aspect of the End")
        says("25.3k missing", "25,280 Diamond")
        context.takeScreenshot("craft number")
    }

    /** Opens a real chest with twenty eyes in it, as you would on your island. */
    private fun chest(world: TestSingleplayerContext, fake: FakeSkyBlock) {
        world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 25")
        world.server.runCommand("execute at @p run setblock ~ ~ ~2 minecraft:chest")
        fake.fillChest(eyes(20))
        context.input.pressKey { it.keyUse }
        waitFor(context, { "the chest is not remembered" }) { StorageContents.shelves.any { it.at != null } }
        context.setScreen { null }
        context.settle()
    }

    /** In each window without a fault, and its foot stays in sight. */
    private fun sizes() {
        for ((width, height) in listOf(1920 to 1053, 1440 to 792, 960 to 720)) {
            context.window(width, height, 3)
            open("craft 2 Aspect of the End")
            context.input.setCursorPos(1.0, 1.0)
            context.settle()
            context.on { it.gui.toastManager().clear() }
            context.takeScreenshot("craft ${width / 3}x${height / 3}")
            check("Add to goals" in Fits.all(context)) { "no foot in $width x $height" }
            val faults = Fits.measure(context).faults()
            check(faults.isEmpty()) { "the craft page in $width x $height: $faults" }
        }
        // More lines than there is room for.
        context.window(960, 240, 3)
        open("craft 1 Titanium Drill DR-X655")
        context.on { it.gui.toastManager().clear() }
        context.takeScreenshot("craft many")
        check("Add to goals" in Fits.all(context)) { "no foot below many lines" }
        val before = Fits.all(context)
        context.input.scroll(-3.0)
        context.settle()
        check(Fits.all(context) != before) { "the wheel moves nothing" }
        context.window(2576, 1415, 4)
        open("craft 2 Aspect of the End")
    }

    private fun original() {
        context.takeScreenshot("craft with its button")
        sent.clear()
        context.pressOriginal()
        check(sent == listOf("craft")) { "the button to the original menu sent $sent" }
    }

    private fun open(line: String) {
        context.setScreen { null }
        context.command(line)
        context.settle()
        Fits.screen(context, line)
    }

    private fun eyes(count: Int, vararg lore: String) =
        item(Items.ENDER_EYE, EYE, "§aEnchanted Eye of Ender", *lore).copyWithCount(count)

    private fun click(words: String) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    private companion object {
        const val EYE = "ENCHANTED_EYE_OF_ENDER"
        val LARGE = listOf(Triple(2576, 1415, 4), Triple(2576, 1415, 5), Triple(1440, 792, 3), Triple(960, 720, 3))

        /** The first slot of the hotbar in the inventory. */
        const val HOTBAR = 36
    }
}
