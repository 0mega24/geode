package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.BlockLooks
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import java.awt.Color
import javax.imageio.ImageIO

/** The blocks of your commissions have another color until they are done, and only those parts are drawn anew. */
class OresTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var world: TestSingleplayerContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.window(1920, 1056, 3)
        context.worldBuilder().create().use { world ->
            this.world = world
            fake = FakeSkyBlock(context, world)
            world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0")
            world.server.runCommand("effect give @a night_vision infinite 0 true")
            hollows()
            mines()
            context.command("highlights off")
        }
    }

    private fun hollows() {
        wall(listOf("red", "orange", "purple").flatMap { listOf("${it}_stained_glass", "${it}_stained_glass_pane") })
        fake.sidebar(" §7⏣ §bJungle", PURSE)
        fake.tab("Area: §bCrystal Hollows", "", "§9§lCommissions:", " §fRuby Gemstone Collector: §c40%")
        shot("hollows-before")
        context.command("highlights on")
        shot("hollows-off")
        check(BlockLooks.redrawn == 0) { "off, but ${BlockLooks.redrawn} parts of the world were drawn anew" }
        context.command("highlights blocks color")
        shot("hollows-color", RUBY to PINK_GLASS)
        check(BlockLooks.redrawn in 1..MOST_PARTS) { "${BlockLooks.redrawn} parts were drawn anew for one wall" }
        context.command("highlights blocks color, others gray")
        val gray =
            arrayOf(RUBY to PINK_GLASS, AMBER to Blocks.STAINED_GLASS.gray(), MITHRIL to Blocks.WOOL.gray())
        shot("hollows-gray", *gray)
        context.command("highlights plain key.keyboard.k")
        context.input.pressKey(InputConstants.KEY_K)
        shot("hollows-true")
        context.input.pressKey(InputConstants.KEY_K)
        shot("hollows-again", *gray)
        context.command("highlights plain reset")
        fake.chat("§a§lRUBY GEMSTONE COLLECTOR §eCommission Complete! Visit the King to claim your rewards!")
        shot("hollows-done")
    }

    private fun mines() {
        val mithril = listOf("gray_wool", "cyan_terracotta", "prismarine", "dark_prismarine", "light_blue_wool")
        wall(mithril + "polished_diorite")
        fake.sidebar(" §7⏣ §bRoyal Mines", PURSE)
        fake.tab("Area: §bDwarven Mines", "", "§9§lCommissions:", " §fRoyal Mines Titanium: §c40%")
        shot("mines-titanium", TITANIUM to PINK_WOOL, MITHRIL to Blocks.WOOL.gray())
        fake.tab("Area: §bDwarven Mines", "", "§9§lCommissions:", " §fMithril Miner: §c40%")
        shot("mines-mithril", MITHRIL to PINK_WOOL, TITANIUM to Blocks.WOOL.gray())
        context.command("highlights blocks reset")
        shot("mines-off")
    }

    /** Each of these blocks three times over each other in a wall of stone. */
    private fun wall(blocks: List<String>) {
        at("fill ~-12 ~ ~6 ~12 ~6 ~7 stone")
        blocks.forEachIndexed { i, block ->
            val x = i * 2 - blocks.size + 1
            at("fill ~$x ~1 ~6 ~$x ~3 ~6 $block")
        }
    }

    private fun at(line: String) = world.server.runCommand("execute at @p run $line")

    /** Waits until only these blocks have another picture, and looks whether that is what you see. */
    private fun shot(name: String, vararg shown: Pair<Block, Block>) {
        fun now() = listOf(RUBY, AMBER, TITANIUM, MITHRIL)
            .associateWith { BlockLooks.of(it.defaultBlockState()).block }
            .filter { (real, other) -> real !== other }
        waitFor(context, { "$name: ${now()}" }) { now() == shown.toMap() && BlockLooks.isDone }
        world.connection.waitForChunksRender()
        val picture = ImageIO.read(context.takeScreenshot("ores-$name").toFile())
        val count = WALL.sumOf { y ->
            (0 until picture.width step 2).count { x -> isPink(Color(picture.getRGB(x, y))) }
        }
        check(if (shown.isNotEmpty()) count > MANY else count < FEW) { "$name has $count pink points" }
    }

    private fun isPink(it: Color) = it.red > it.green + PINK && it.blue > it.green + PINK / 2 && it.red > it.blue

    private companion object {
        val RUBY: Block = Blocks.STAINED_GLASS.red()
        val AMBER: Block = Blocks.STAINED_GLASS.orange()
        val PINK_GLASS: Block = Blocks.STAINED_GLASS.pink()
        val PINK_WOOL: Block = Blocks.WOOL.pink()
        val TITANIUM: Block = Blocks.POLISHED_DIORITE
        val MITHRIL: Block = Blocks.PRISMARINE

        /** Below the card of the HUD, which is pink too, and above the hand. */
        val WALL = 180..740 step 2
        const val MOST_PARTS = 4
        const val PINK = 30
        const val MANY = 1500
        const val FEW = 200
    }
}
