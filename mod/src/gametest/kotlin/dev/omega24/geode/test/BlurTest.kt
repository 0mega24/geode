package dev.omega24.geode.test

import dev.omega24.geode.game.WorldRenderTweaks
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.PopupScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.network.chat.Component
import javax.imageio.ImageIO
import kotlin.math.abs

/** The world behind a menu is blurred and dark where it is safe, and clear where you have to see it. */
class BlurTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.window(1920, 1080, 3)
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            build(world)
            for (line in listOf("dim on", "dim menus 30", "dim where safe places")) context.command(line)
            check(!isBlurred(context)) { "it is blurred by itself" }
            context.command("dim blur $STRENGTH")
            fake.tab("Area: §bHub")
            context.settle()
            check(isBlurred(context)) { "no blur in the hub" }
            check(context.on { WorldRenderTweaks.menuDim() } > 0) { "not dark in the hub" }
            context.takeScreenshot("blur-hub")
            twice(context)
            comes(context, world)
            fake.tab("Dungeon: §cCatacombs")
            context.settle()
            check(!isBlurred(context)) { "blurred in a dungeon" }
            check(context.on { WorldRenderTweaks.menuDim() } == 0f) { "dark in a dungeon" }
            context.takeScreenshot("blur-dungeon")
            context.command("dim where everywhere")
            check(isBlurred(context)) { "not everywhere" }
            context.window(1280, 720, 2)
            check(isBlurred(context)) { "no blur in a smaller window" }
            context.setScreen { null }
        }
    }

    private fun isBlurred(context: ClientGameTestContext): Boolean {
        context.setScreen { null }
        context.settle()
        context.setScreen { InventoryScreen(Minecraft.getInstance().player!!) }
        context.settle()
        return now(context)
    }

    /** The edges of the yellow wool and the books, left of the menu, are no longer steps from one pixel to the next. */
    private fun now(context: ClientGameTestContext): Boolean {
        val picture = ImageIO.read(context.takeScreenshot("blur-look").toFile())
        val y = picture.height * 2 / 5
        val greens = (picture.width / 10..picture.width / 4).map { picture.getRGB(it, y) shr 8 and 0xFF }
        return greens.zipWithNext { one, next -> abs(one - next) }.max() < STEP
    }

    /** The game stops when it has to blur a second time. */
    private fun twice(context: ClientGameTestContext) {
        context.setScreen {
            PopupScreen
                .Builder(InventoryScreen(Minecraft.getInstance().player!!), Component.literal("Sure?"))
                .addButton(Component.literal("Yes")) { it.onClose() }
                .build()
        }
        context.settle()
        check(now(context)) { "no blur behind a window over your bag" }
    }

    private fun comes(context: ClientGameTestContext, world: TestSingleplayerContext) {
        check(isBlurred(context)) { "no blur before it comes" }

        fun summon(tag: String) = world.server.runCommand(
            "execute at @p run summon armor_stand ~ ~ ~9 " +
                "{NoGravity:1b,CustomNameVisible:1b,CustomName:\"$tag\",Tags:[\"foe\"]}",
        )
        summon("[Lv100] Bal")
        check(isBlurred(context)) { "a pet counts as a monster" }
        summon("[Lv55] Zealot 12k/13k❤")
        waitFor(context, { "it does not see the monster" }) { WorldRenderTweaks.menuBlur() == 0 }
        context.settle()
        check(!now(context)) { "still blurred beside a monster" }
        world.server.runCommand("kill @e[tag=foe]")
    }

    private fun build(world: TestSingleplayerContext) {
        world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 5")
        for ((x, block) in listOf(-7 to "oak_log", -4 to "red_wool", 3 to "bookshelf", 6 to "yellow_wool")) {
            world.server.runCommand("execute at @p run fill ~$x ~ ~7 ~${x + 1} ~4 ~7 $block")
        }
    }

    private companion object {
        const val STRENGTH = 9
        const val STEP = 15
    }
}
