package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.configDir
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.network.chat.Component
import kotlin.io.path.readText

/** The page of the tooltips: a row that you drag gives the card another order, and it is still there afterwards. */
class TooltipOptionsTest : FabricClientGameTest {
    @Volatile private var lines = emptyList<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        ItemTooltipCallback.EVENT.register { _, _, _, all -> lines = all.map { it.string } }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            window(context, 2576, 1440, 6)
            val item = context.computeOnClient<RealItem, RuntimeException> { realItems().getValue("drill") }

            /** Whether the enchants stand above the stats. */
            fun isTurned(): Boolean {
                fake.menu("Chest", mapOf(0 to item.stack), 3)
                context.waitTicks(3)
                context.hover(0)
                val (enchants, stats) = listOf("Flowstate", "+1,960").map { word ->
                    lines.indexOfFirst { word in it }.also { check(it > 0) { "no $word in $lines" } }
                }
                context.setScreen { null }
                return enchants < stats
            }

            fun order() = run(context, "tooltips order").substringAfter("is ").replace(Regex("§."), "")
            check(!isTurned()) { "the usual order is another one: $lines" }
            val usual = order()

            open(context)
            context.shot("options-page")
            context.input.setCursorPos(2100.0, 1000.0)
            for (part in 1..5) {
                context.input.scroll(-8.0)
                context.waitTicks(2)
                context.shot("options-section-$part")
            }

            open(context)
            drag(context, "options-order")
            val own = order()
            check(own != usual) { "the row did not move: $own" }
            // The keys move the row that you picked.
            context.input.pressKey(InputConstants.KEY_DOWN)
            context.waitTicks(2)
            check(order() != own) { "the key did not move the row" }
            context.input.pressKey(InputConstants.KEY_UP)
            context.waitTicks(2)
            check(order() == own) { "the row is not back: ${order()}" }
            check(isTurned()) { "the card does not follow: $lines" }

            // As at the next start: from the file, by a module that starts anew.
            check("\"tooltips.order\"" in configDir.resolve("settings.json").readText()) { "it is not saved" }
            context.runOnClient<RuntimeException> {
                Modules.set("tooltips", false)
                Modules.set("tooltips", true)
            }
            check(order() == own) { "it is gone after a start: ${order()}" }
            check(isTurned()) { "the card has forgotten it: $lines" }

            window(context, 960, 720, 3)
            open(context)
            context.shot("options-small-page")
            drag(context, "options-small-order")
            run(context, "tooltips order reset")
            check(order() == usual)
            window(context, 2576, 1440, 6)
            check(!isTurned()) { "Reset leaves another order: $lines" }
        }
    }

    private fun run(context: ClientGameTestContext, line: String) =
        context.computeOnClient<String, RuntimeException> { Commands.run(line) }

    private fun window(context: ClientGameTestContext, width: Int, height: Int, scale: Int) {
        context.input.resizeWindow(width, height)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
        context.waitTicks(5)
    }

    private fun open(context: ClientGameTestContext) {
        context.runOnClient<RuntimeException> {
            SettingsScreen.page = Page.ITEMS
            SettingsScreen.module = "tooltips"
        }
        context.setScreen(::SettingsScreen)
        context.waitTicks(3)
    }

    /** Takes the row of the enchants, the fifth, to the second place. */
    private fun drag(context: ClientGameTestContext, name: String) {
        context.input.typeChars("order")
        context.waitTicks(3)
        val (x, y) = context.computeOnClient<Pair<Int, Int>, RuntimeException> { game ->
            // As the screen lays it out: the columns, then the title, the help and the heading above the list.
            val font = game.font
            val side = Page.entries.maxOf { font.width(it.title) } + 34
            val all = minOf(game.window.guiScaledWidth - 10, 620)
            val x = (game.window.guiScaledWidth - all) / 2 + side + 6 + (all - side) * 2 / 5 + 14
            val width = (game.window.guiScaledWidth + all) / 2 - 10 - x
            val help = Modules
                .all()
                .first { it.module.id == "tooltips" }
                .module.help
            x + 40 to 35 + 3 + 14 + 10 * font.split(Component.literal(help), width).size + 4 + 23 + 17
        }
        val scale = context.computeOnClient<Int, RuntimeException> { it.window.guiScale }
        context.shot("$name-before")

        fun row(row: Int) = context.input.setCursorPos(x * scale.toDouble(), (y + 13.0 * row + 6) * scale)
        row(4)
        context.waitTicks(2)
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        for (row in 4 downTo 1) {
            row(row)
            context.waitTicks(2)
        }
        context.shot("$name-dragging")
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(2)
    }
}
