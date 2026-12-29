package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.world.item.Items

/** What you see while you mine and chop, at the size of the owner's screen. Look at the pictures. */
class MinesTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var world: TestSingleplayerContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(2576, 1440)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
        context.worldBuilder().create().use { world ->
            this.context = context
            this.world = world
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bRoyal Mines", "Purse: §6189,155")
            fake.tab("Area: §bDwarven Mines")
            for (line in listOf("outline on", "highlights on")) run(line)
            world.server.runCommand("time set noon")
            carpets()
            shapes()
            for (line in listOf("highlights off", "outline off")) run(line)
        }
    }

    /** Carpets of any colour do not break. Beside mithril they have a mark; one in a house, or behind a wall, has none. */
    private fun carpets() {
        at("fill ~-3 ~-1 ~2 ~3 ~-1 ~6 minecraft:light_blue_wool")
        at("fill ~-3 ~ ~6 ~3 ~2 ~6 minecraft:light_blue_wool")
        fake.give(0, item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "Drill", "Ability: Pickobulus  RIGHT CLICK"))
        fake.select(0)
        look(0, 32)
        val before = number("reach")
        check(before > 0) { "Pickobulus takes nothing of the mithril" }
        val colors = listOf("light_blue", "gray", "light_gray", "red")
        colors.forEachIndexed { i, color -> at("setblock ~${i - 2} ~ ~3 minecraft:${color}_carpet") }
        at("setblock ~2 ~1 ~8 minecraft:gray_carpet")
        at("setblock ~-6 ~ ~3 minecraft:gray_carpet")
        context.waitTicks(25)
        context.takeScreenshot("carpets")
        val after = number("reach")
        // What lies under a carpet has no air above it any more, and the carpet does not break.
        check(after == before - colors.size) { "$before blocks without carpets, $after with them" }
        val seen = number("finds")
        check(seen == colors.size) { "$seen carpets have a mark and not ${colors.size}" }
        fake.give(0, item(Items.STICK, "", "Stick"))
        context.waitTicks(10)
        context.takeScreenshot("carpets-no-tool")
        at("fill ~-6 ~-1 ~2 ~3 ~-1 ~6 minecraft:grass_block")
        at("fill ~-6 ~ ~3 ~3 ~2 ~8 minecraft:air")
    }

    /** The fill ends where the lines are. */
    private fun shapes() {
        for (line in listOf("outline fill 60", "outline color white")) run(line)
        val blocks = listOf(
            "purple_stained_glass_pane[north=true,east=true,south=true,west=true]",
            "stone_brick_stairs[facing=south]",
            "oak_fence[east=true,west=true]",
            "light_blue_carpet",
        )
        for (block in blocks) {
            val isFlat = "carpet" in block
            at("setblock ~ ~${if (isFlat) 0 else 1} ~2 minecraft:$block")
            look(0, if (isFlat) 38 else 15)
            context.takeScreenshot("shape-${block.substringBefore('[')}")
            at("fill ~ ~ ~2 ~ ~1 ~2 minecraft:air")
        }
        for (line in listOf("outline fill reset", "outline color reset")) run(line)
    }

    private fun look(side: Int, down: Int) {
        world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ $side $down")
        context.waitTicks(10)
    }

    private fun at(line: String) = world.server.runCommand("execute at @p run $line")

    private fun answer(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }

    private fun number(line: String) = answer(line).toInt()

    private fun run(line: String) = answer(line).let { check(!it.startsWith("§c")) { it } }
}
