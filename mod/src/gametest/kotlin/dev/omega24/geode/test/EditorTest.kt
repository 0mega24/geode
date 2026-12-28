package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.Ability
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.ui.HudEditor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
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

            context.setScreen { HudEditor(null) }
            context.waitTicks(3)
            context.shot("editor")
            val board =
                context.computeOnClient<HudPart, RuntimeException> { Hud.movable.first { it.name == "scoreboard" } }
            click(context, board)
            context.shot("editor-part")
            drag(context, board)
            context.waitTicks(3)
            context.shot("editor-moved")
            check(board.zone == Zone.NOTES) { "the scoreboard is in ${board.zone}" }
            // The panel stands at the left of the part now, with Undo in the middle of its lowest line.
            val (x, y) = context.computeOnClient<Pair<Double, Double>, RuntimeException> {
                Hud.drawn.getValue(board).let { (it.left() - 8 - 116) * 3.0 to (it.top() + 154 - 13) * 3.0 }
            }
            context.input.setCursorPos(x, y)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(3)
            check(board.zone == Zone.LEFT) { "Undo left it in ${board.zone}" }
            context.setScreen { null }
            Fits.checkScreens()
        }
    }

    private fun middle(context: ClientGameTestContext, part: HudPart) =
        context.computeOnClient<Pair<Double, Double>, RuntimeException> {
            val rect = Hud.drawn.getValue(part)
            (rect.left() + rect.width() / 2) * 3.0 to (rect.top() + rect.height() / 2) * 3.0
        }

    private fun click(context: ClientGameTestContext, part: HudPart) {
        val (x, y) = middle(context, part)
        context.input.setCursorPos(x, y)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
    }

    private fun drag(context: ClientGameTestContext, part: HudPart) {
        val (x, y) = middle(context, part)
        context.input.setCursorPos(x, y)
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        for (step in 1..10) {
            context.input.setCursorPos(x + step * 150, y)
            context.waitTick()
        }
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
    }
}
