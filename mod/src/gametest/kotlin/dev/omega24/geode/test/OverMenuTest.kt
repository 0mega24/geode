package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.Gained
import dev.omega24.geode.game.Session
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** A right click on a part over a menu: its view, its order, its lines, and the menu is there again after all of it. */
class OverMenuTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            context.window(1920, 1056, 3)
            fake.tab("Area: §bCrystal Hollows")
            SETTINGS.forEach(context::command)
            powder("158,790")
            chest()
            powder("160,902")
            waitFor(context, { "no powder" }) { "powder" in parts() }
            menu()
            isOff()
            context.command("editor menu on")
            order()
            lines()
            again()
            rates()
            board()
            screens()
            chat()
            SETTINGS.drop(1).forEach { context.command(it.substringBeforeLast(' ') + " reset") }
            listOf("editor menu", "editor over", "powder view", "powder sort").forEach { context.command("$it reset") }
            context.command("powder off")
        }
    }

    private fun powder(count: String) =
        fake.sidebar(" §7⏣ §bJungle", "Purse: §6123,456,789", "Bits: §b123,456", "§2᠅ §fGemstone: §d$count")

    private fun chest() {
        fake.chat("  §6§lCHEST LOCKPICKED ")
        fake.chat("    §aSludge Juice §8x25")
        fake.chat("    §9Jade Crystal §8x1")
        fake.chat("    §f\uE010 Rough Ruby Gemstone §8x1,234")
        fake.chat("§e§l" + "▬".repeat(64))
    }

    private fun parts() = Hud.drawn
        .filter { it.value.width() > 0 }
        .keys
        .map { it.name }

    private fun menu() {
        fake.menu("Some Shop", mapOf(13 to ItemStack(Items.DIAMOND)))
        waitFor(context, { "not both parts beside the menu: ${parts()}" }) {
            screen() is AbstractContainerScreen<*> && parts().containsAll(listOf("powder", "scoreboard"))
        }
        context.settle()
    }

    private fun screen(): Screen? = Minecraft.getInstance().gui.screen()

    private fun click(words: String, button: Int = InputConstants.MOUSE_BUTTON_LEFT) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.input.pressMouse(button)
        context.settle()
    }

    private fun open(words: String) = click(words, InputConstants.MOUSE_BUTTON_RIGHT)

    private fun says(words: String, wanted: Boolean = true) = check(Fits.says(context, words, wanted)) {
        "$words: ${if (wanted) "not" else "still"} there in ${Fits.all(context)}"
    }

    /** As Geode comes, a right click does what it did before. */
    private fun isOff() {
        open("Chests")
        says("Move HUD", wanted = false)
    }

    private fun loot() = ordered(LOOT)

    private fun ordered(names: List<String>) = Fits.all(context).let { all -> names.sortedBy { all.indexOf(it) } }

    /** The list stays open for the next view and the next order. */
    private fun order() {
        check(loot() == LOOT) { "the rarest first: ${loot()}" }
        open("Chests")
        context.shot("over-menu-powder")
        click("Totals or per hour: both")
        click("Totals or per hour: hour")
        check(Commands.run("powder view").contains("total")) { Commands.run("powder view") }
        click("Sort loot by: rarest")
        check(loot().first() == "Rough Ruby") { "the most first: ${loot()}" }
        click("Sort loot by: most")
        check(loot() == LOOT.sorted()) { "by name: ${loot()}" }
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        context.settle()
        says("Move HUD", wanted = false)
        check(context.on { screen() is AbstractContainerScreen<*> }) { "Escape closed the menu of the game too" }
    }

    /** A hidden line makes room for the next one, and one click brings all back. */
    private fun lines() {
        context.command("powder loot 2")
        says("Sludge Juice", wanted = false)
        open("Rough Ruby")
        click("Hide: Rough Ruby")
        says("Sludge Juice")
        says("Rough Ruby", wanted = false)
        open("Chests")
        click("Hide: Chests")
        says("Chests", wanted = false)
        context.shot("over-menu-hidden")
        open("Powder")
        click("Show all lines")
        says("Chests")
        says("Rough Ruby")
        context.command("powder loot reset")
    }

    /** What you collected goes only with a second click. */
    private fun again() {
        open("Powder")
        click("Start again")
        says("Sludge Juice")
        context.shot("over-menu-sure")
        click("Sure?")
        waitFor(context, { "the count stays" }) { "powder" !in parts() }
    }

    /** A hidden thing is away from the recent drops too, and the list of all leads back to the menu. */
    private fun rates() {
        context.on {
            Session.clear()
            for ((name, count) in ITEMS) {
                Session.items.add(name, count, Dates.now())
                Session.gained.send(Gained("item", name, count))
            }
        }
        listOf("rates view total", "rates recent 3", "rates menus on", "rates shown on").forEach(context::command)
        waitFor(context, { "no rates" }) { "rates" in parts() }
        says("Recent")
        open("Session")
        context.shot("over-menu-rates")
        click("Hide: Session")
        says("Session", wanted = false)
        open("Diamond")
        click("Hide: Diamond")
        says("Diamond", wanted = false)
        says("Redstone")
        open("Recent")
        click("All items")
        waitFor(context, { "no table: ${screen()}" }) { screen()?.title?.string == "Session items" }
        says("Diamond")
        back()
        open("Recent")
        click("New session")
        click("Sure?")
        waitFor(context, { "the old session stays" }) { "rates" !in parts() }
        listOf("shown", "menus", "view", "recent", "without").forEach { context.command("rates $it reset") }
    }

    /** The scoreboard has a list of its lines already, and that is what changes. */
    private fun board() {
        open("Gemstone")
        check("Click for" !in Fits.frame(context)) { "the text of the line lies behind the list" }
        context.shot("over-menu-board")
        click("Hide: powder")
        says("Gemstone", wanted = false)
        says("Crystal Hollows")
        context.command("scoreboard order reset")
        says("Gemstone")
    }

    private fun screens() {
        open("Crystal Hollows")
        click("Settings")
        waitFor(context, { "no settings: ${screen()}" }) { screen() is SettingsScreen }
        back()
        open("Crystal Hollows")
        click("Move HUD")
        waitFor(context, { "no HUD editor: ${screen()}" }) { screen() is HudEditor }
        says("Scoreboard")
        says("Scoreboard lines")
        context.shot("over-menu-editor")
        back()
        context.command("editor over key.keyboard.j")
        val (x, y) = Fits.find(context, "Crystal Hollows")
        context.input.setCursorPos(x, y)
        context.input.pressKey(InputConstants.KEY_J)
        waitFor(context, { "the key opens ${screen()}" }) { screen() is HudEditor }
        says("Scoreboard")
        back()
    }

    private fun back() {
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        waitFor(context, { "not back in the menu: ${screen()}" }) { screen() is AbstractContainerScreen<*> }
        context.settle()
    }

    /** The open chat takes the left side. */
    private fun chat() {
        context.command("scoreboard column right")
        context.setScreen { null }
        context.input.pressKey { it.keyChat }
        waitFor(context, { "no chat" }) { screen() is ChatScreen }
        context.settle()
        open("Crystal Hollows")
        says("Hide: island")
        says("Copy", wanted = false)
        context.shot("over-menu-chat")
        context.setScreen { null }
    }

    private companion object {
        val SETTINGS = listOf(
            "powder on",
            "powder keeps on",
            "powder menus on",
            "scoreboard menus on",
            "scoreboard column left",
        )

        val ITEMS = mapOf("§bDiamond" to 5.0, "§8Coal" to 2.0, "§cRedstone" to 9.0)

        /** The rarest first. */
        val LOOT = listOf("Jade Crystal", "Sludge Juice", "Rough Ruby")
    }
}
