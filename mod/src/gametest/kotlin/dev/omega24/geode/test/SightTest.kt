package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.world.item.Items

/** What a tool will take, titanium that you can see, your slayer boss, and larger menus. Look at the pictures. */
class SightTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bRoyal Mines", "Purse: §6189,155")
            fake.tab("Area: §bDwarven Mines")
            for (line in listOf("outline on", "highlights on", "highlights titanium pink")) run(context, line)
            world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0")
            tools(context, world, fake)
            titanium(context, world, fake)
            slayer(context, world)
            menu(context, fake)
            for (line in listOf("highlights titanium reset", "highlights off", "outline off")) run(context, line)
        }
    }

    private fun tools(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        at(world, "fill ~ ~ ~4 ~ ~5 ~4 minecraft:oak_log")
        at(world, "fill ~-2 ~4 ~4 ~2 ~4 ~4 minecraft:oak_log")
        fake.give(0, item(Items.GOLDEN_AXE, "TREECAPITATOR_AXE", "Treecapitator"))
        fake.select(0)
        context.waitTicks(10)
        context.takeScreenshot("tool-tree")
        at(world, "fill ~-3 ~ ~4 ~3 ~5 ~6 minecraft:prismarine")
        fake.give(0, item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "Drill", "Ability: Pickobulus  RIGHT CLICK"))
        context.waitTicks(10)
        context.takeScreenshot("tool-pickobulus")
        fake.give(0, item(Items.STICK, "", "Stick"))
    }

    private fun titanium(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        // Five in front, one inside the wall, one behind it: one line goes around the five.
        at(world, "fill ~1 ~1 ~4 ~2 ~2 ~4 minecraft:polished_diorite")
        at(world, "setblock ~3 ~2 ~4 minecraft:polished_diorite")
        at(world, "setblock ~-1 ~1 ~5 minecraft:polished_diorite")
        at(world, "setblock ~-2 ~1 ~8 minecraft:polished_diorite")
        fake.select(1)
        context.waitTicks(25)
        context.takeScreenshot("titanium")
        val seen = context.computeOnClient<Int, RuntimeException> { Commands.run("finds").toInt() }
        check(seen == 5) { "$seen of 7 titanium blocks have a line" }
        at(world, "fill ~-3 ~ ~4 ~3 ~5 ~8 minecraft:air")
    }

    private fun slayer(context: ClientGameTestContext, world: TestSingleplayerContext) {
        val me = context.computeOnClient<String, RuntimeException> { it.user.name }
        at(world, "summon wolf ~ ~ ~6 {NoAI:1b,Silent:1b}")
        val names = listOf("☠ Sven Packmaster III 1.25M/2M❤", "02:41", "Spawned by: $me")
        names.forEachIndexed { i, name ->
            at(
                world,
                "summon armor_stand ~ ~${2 - i * 0.3} ~6 {Invisible:1b,NoGravity:1b,Marker:1b,CustomNameVisible:1b,CustomName:\"$name\"}",
            )
        }
        context.waitTicks(15)
        context.takeScreenshot("slayer-bar")
    }

    private fun menu(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun scale() = context.computeOnClient<Int, RuntimeException> { it.window.guiScale }
        run(context, "menu size 4")
        fake.menu("Chest", mapOf(10 to item(Items.DIAMOND, "", "Diamond")))
        context.waitTicks(3)
        check(scale() == 4) { "the menu has scale ${scale()}" }
        context.takeScreenshot("menu-size")
        fake.closeMenu()
        context.waitTicks(3)
        check(scale() == 3) { "after the menu the scale is ${scale()}" }
        run(context, "menu size reset")
    }

    private fun at(world: TestSingleplayerContext, line: String) = world.server.runCommand("execute at @p run $line")

    private fun run(context: ClientGameTestContext, line: String) =
        context.runOnClient<RuntimeException> { Commands.run(line).let { check(!it.startsWith("§c")) { it } } }
}
