package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.Ability
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.ui.HudEditor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.world.item.Items

/** A part is dragged to the other column and back with Undo, and the tool shows its fuel and its wait. */
class EditorTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", "§2᠅ §fMithril: §24,012,554", "Purse: §61,204,551")
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
            fake.give(
                0,
                FakeSkyBlock.item(
                    Items.PRISMARINE_SHARD,
                    "DIVAN_DRILL",
                    "§6Divan's Drill",
                    "§7Fuel: §29,280§8/25k",
                    "§6Ability: Maniac Miner  §e§lRIGHT CLICK",
                    "§8Cooldown: §a115s",
                ) { putInt("drill_fuel", 9280) },
            )
            fake.chat("§aYou used your §r§6Maniac Miner §r§aPickaxe Ability!")
            fake.give(
                1,
                FakeSkyBlock.item(
                    Items.GOLDEN_SWORD,
                    "ROGUE_SWORD",
                    "§aRogue Sword",
                    "§6Ability: Speed Boost §e§lRIGHT CLICK",
                    "§8Cooldown: §a5s",
                ),
            )
            fake.select(1)
            fake.actionBar("§c500/500❤     §b-49 Mana (§6Speed Boost§b)     §b100/149✎ Mana")
            world.server.runCommand(
                "execute at @p run summon armor_stand ~ ~ ~3 {NoGravity:1b,CustomNameVisible:1b,CustomName:\"Radiant 4s\"}",
            )
            context.waitTicks(10)
            context.shot("tool-wait")
            val left = context.computeOnClient<Int, RuntimeException> {
                Ability.seconds(System.currentTimeMillis(), "Speed Boost")
            }
            check(left > 0) { "no wait for the sword" }

            edits(context, 3)
            // The window and the scale of the user, where the panel takes half of the screen.
            context.input.resizeWindow(2576, 1440)
            context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
            edits(context, 6)
            Fits.checkScreens()
        }
    }

    private fun edits(context: ClientGameTestContext, scale: Int) {
        context.waitTicks(3)
        // Nothing is moved yet: this picture stays the same with every change of the editor.
        context.shot("hud-$scale")
        println("PLACES $scale ${places(context)}")
        context.setScreen { HudEditor(null) }
        context.waitTicks(3)
        context.shot("editor-$scale")
        val (board, grid) = context.computeOnClient<List<HudPart>, RuntimeException> {
            check(it.window.guiScale == scale) { "scale ${it.window.guiScale} and not $scale" }
            listOf("scoreboard", "grid").map { name -> Hud.movable.first { part -> part.name == name } }
        }
        val old = place(context, grid)
        drag(context, grid, scale, -40)
        context.shot("editor-$scale-fixed")
        check(place(context, grid) == old) { "the grid moved" }

        val (width, left) = context.computeOnClient<Pair<Int, Int>, RuntimeException> {
            it.window.guiScaledWidth to Hud.drawn.getValue(board).let { rect -> rect.left() + rect.width() / 2 }
        }
        click(context, board, scale)
        context.shot("editor-$scale-part")
        drag(context, board, scale, width - 2 * left) {
            context.shot("editor-$scale-drag")
            val by = context.computeOnClient<Int?, RuntimeException> { Hud.lifted?.second }
            check(by != null && by > width / 3) { "the scoreboard is $by beside its place while it is dragged" }
        }
        context.shot("editor-$scale-moved")
        check(board.zone == Zone.NOTES) { "the scoreboard is in ${board.zone}" }
        check(place(context, board) != null) { "the scoreboard cannot be seen" }
        // Undo stands in the middle of the lowest line of the panel, which is beside the part when there is room.
        val (x, y) = context.computeOnClient<Pair<Int, Int>, RuntimeException> {
            val rect = Hud.drawn.getValue(board)
            val height = it.window.guiScaledHeight
            val isBeside = rect.left() - 8 - 232 >= 0
            val top = if (isBeside) rect.top().coerceIn(4, height - 154 - 22) else height / 4
            (if (isBeside) rect.left() - 8 - 116 else width / 2) to top + 154 - 13
        }
        context.input.setCursorPos(x * scale.toDouble(), y * scale.toDouble())
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        check(board.zone == Zone.LEFT) { "Undo left it in ${board.zone}" }
        context.setScreen { null }
    }

    /** Where all parts are, by name. */
    private fun places(context: ClientGameTestContext) =
        context.computeOnClient<Map<String, ScreenRectangle>, RuntimeException> {
            Hud.drawn.mapKeys { it.key.name }.toSortedMap()
        }

    private fun place(context: ClientGameTestContext, part: HudPart) =
        context.computeOnClient<ScreenRectangle?, RuntimeException> { Hud.drawn[part] }

    private fun middle(context: ClientGameTestContext, part: HudPart, scale: Int) =
        place(context, part)!!.let {
            (it.left() + it.width() / 2) * scale.toDouble() to (it.top() + it.height() / 2) * scale.toDouble()
        }

    private fun click(context: ClientGameTestContext, part: HudPart, scale: Int) {
        val (x, y) = middle(context, part, scale)
        context.input.setCursorPos(x, y)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
    }

    /** Moves the middle of [part] by [far] and lets go after [seen]. */
    private fun drag(context: ClientGameTestContext, part: HudPart, scale: Int, far: Int, seen: () -> Unit = {}) {
        val (x, y) = middle(context, part, scale)
        context.input.setCursorPos(x, y)
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        for (step in 1..10) {
            context.input.setCursorPos(x + step * far * scale / 10, y)
            context.waitTick()
        }
        seen()
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(5)
    }
}
