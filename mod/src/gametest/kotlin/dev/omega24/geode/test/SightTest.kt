package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.Area
import dev.omega24.geode.game.Sight
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.sounds.SoundEventListener
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What a tool will take, titanium that you can see, your slayer boss, and larger menus. Look at the pictures. */
class SightTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bRoyal Mines", PURSE)
            fake.tab("Area: §bDwarven Mines")
            for (line in listOf("outline on", "highlights on", "highlights titanium pink")) run(context, line)
            world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0")
            tools(context, world, fake)
            titanium(context, world, fake)
            beside(context, world)
            galatea(context, world, fake)
            slayer(context, world)
            hotspot(context, world, fake)
            menu(context, fake)
            chests(context, world, fake)
            nucleus(context, world, fake)
            for (line in listOf("highlights titanium reset", "highlights off", "outline off")) run(context, line)
        }
    }

    private fun tools(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        at(world, "fill ~ ~ ~4 ~ ~5 ~4 minecraft:oak_log")
        at(world, "fill ~-2 ~4 ~4 ~2 ~4 ~4 minecraft:oak_log")
        fake.tab("Area: §bDwarven Mines", "Stats:", " Sweep: §2\uE02320")
        fake.give(0, item(Items.GOLDEN_AXE, "TREECAPITATOR_AXE", "Treecapitator", "Sweep: +20", "EPIC AXE"))
        fake.select(0)
        context.waitTicks(10)
        context.takeScreenshot("tool-tree")
        at(world, "fill ~-3 ~ ~4 ~3 ~5 ~6 minecraft:prismarine")
        fake.give(0, item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "Drill", "Ability: Pickobulus  RIGHT CLICK"))
        context.waitTicks(10)
        context.takeScreenshot("tool-pickobulus")
        fake.give(0, item(Items.STICK, "", "Stick"))
    }

    /** The splitter takes as many logs as your Sweep gives, and a golem of the Crystal Hollows has a line. */
    private fun galatea(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fake.tab("Info", "Area: §bGalatea", "Stats:", " Sweep: §2\uE02350")
        at(world, "fill ~-3 ~ ~4 ~3 ~5 ~8 minecraft:air")
        at(world, "fill ~-1 ~ ~4 ~1 ~5 ~4 minecraft:stripped_spruce_wood")
        fake.give(0, item(Items.GOLDEN_AXE, "FIGSTONE_AXE", "Figstone Splitter", "Sweep: +25", "RARE AXE"))
        fake.select(0)
        context.waitTicks(10)
        context.takeScreenshot("tool-figstone")
        val taken = context.computeOnClient<String, RuntimeException> { Commands.run("reach") }
        check(taken == "9") { "$taken logs and not 9" }
        at(world, "fill ~-3 ~ ~4 ~3 ~5 ~8 minecraft:air")
        fake.give(0, item(Items.STICK, "", "Stick"))
        fake.tab("Area: §bCrystal Hollows")
        at(world, "summon iron_golem ~ ~ ~6 {NoAI:1b,Silent:1b}")
        context.waitTicks(15)
        context.takeScreenshot("automaton")
        at(world, "kill @e[type=!player]")
        fake.tab("Area: §bDwarven Mines")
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

    /** In a wall, each with only its front open, and there stands something that is no full block. */
    private fun beside(context: ClientGameTestContext, world: TestSingleplayerContext) {
        at(world, "fill ~-7 ~ ~4 ~7 ~3 ~6 minecraft:stone")
        // How high it is, what stands in front of it, and whether you see it from here.
        val front = listOf(
            Triple(0, "light_blue_carpet", true),
            Triple(0, "snow[layers=1]", true),
            Triple(0, "snow[layers=5]", true),
            Triple(0, "snow[layers=7]", true),
            Triple(0, "smooth_stone_slab[type=bottom]", true),
            Triple(2, "smooth_stone_slab[type=top]", true),
            Triple(0, "stone_stairs[facing=east]", true),
            Triple(0, "glass", true),
            Triple(0, "oak_fence", true),
            // Its high side covers the block, and the others are full.
            Triple(0, "stone_stairs[facing=south]", false),
            Triple(0, "snow[layers=8]", false),
            Triple(0, "smooth_stone_slab[type=double]", false),
            Triple(0, "stone", false),
        )
        front.forEachIndexed { i, (up, block, _) ->
            at(world, "setblock ~${i - 6} ~$up ~4 minecraft:polished_diorite")
            at(world, "setblock ~${i - 6} ~$up ~3 minecraft:$block")
        }
        // Behind the wall, with a carpet beside it.
        at(world, "fill ~-1 ~ ~7 ~1 ~1 ~7 minecraft:polished_diorite")
        at(world, "fill ~-1 ~ ~8 ~1 ~ ~8 minecraft:light_blue_carpet")
        context.waitTicks(25)
        context.takeScreenshot("titanium-beside")
        val wrong = context.computeOnClient<List<String>, RuntimeException> { game ->
            val level = game.level!!
            val player = game.player!!
            front.mapIndexedNotNull { i, (up, block, isOpen) ->
                val pos = player.blockPosition().offset(i - 6, up, 4)
                val seen = Sight.isSeen(level, player, pos)
                val sides = Area.of(level, listOf(pos)).size.first
                "$block: seen $seen, $sides sides".takeIf { seen != isOpen || (sides == 1) != isOpen }
            } +
                listOfNotNull(
                    "behind the wall".takeIf { Sight.isSeen(level, player, player.blockPosition().offset(0, 0, 7)) },
                )
        }
        check(wrong.isEmpty()) { wrong.joinToString("; ") }
        val seen = context.computeOnClient<Int, RuntimeException> { Commands.run("finds").toInt() }
        check(seen == front.count { it.third }) { "$seen titanium blocks have a line" }
        at(world, "fill ~-7 ~ ~3 ~7 ~3 ~8 minecraft:air")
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

    /** The ring goes where the sparks are, and turns green when the bobber lands inside. */
    private fun hotspot(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        at(world, "kill @e[type=!player]")
        at(world, "fill ~-6 ~-1 ~1 ~6 ~-1 ~13 minecraft:water")
        for ((text, up) in listOf("HOTSPOT" to 2.0, "+2 Double Hook Chance" to 1.7)) {
            at(
                world,
                "summon armor_stand ~ ~$up ~7 {Invisible:1b,NoGravity:1b,Marker:1b,CustomNameVisible:1b,CustomName:\"$text\"}",
            )
        }
        context.waitTicks(6)
        for (i in 0 until 40) {
            val turn = 2 * PI * i / 40
            val place = "~%.3f ~ ~%.3f".format(Locale.ROOT, 3.5 * cos(turn), 7 + 3.5 * sin(turn))
            at(world, "particle minecraft:end_rod $place 0 0 0 0 1 force")
        }
        context.waitTicks(5)
        context.takeScreenshot("hotspot")
        fake.give(0, item(Items.FISHING_ROD, "ROD_OF_THE_SEA", "Rod"))
        fake.select(0)
        context.input.pressKey { it.keyUse }
        context.waitTicks(50)
        context.takeScreenshot("hotspot-bobber")
        bite(context, world)
        context.input.pressKey { it.keyUse }
        val told = context.computeOnClient<String, RuntimeException> { Commands.run("hotspot") }
        check("Enter" in told) { told }
        context.waitTicks(3)
        context.takeScreenshot("hotspot-share")
        context.setScreen { null }
        at(world, "kill @e[type=!player]")
        at(world, "fill ~-6 ~-1 ~1 ~6 ~-1 ~13 minecraft:grass_block")
        fake.give(0, item(Items.STICK, "", "Stick"))
    }

    /** A bite makes one sound, ours, whichever of the two of Hypixel comes first. Other plings are still there. */
    private fun bite(context: ClientGameTestContext, world: TestSingleplayerContext) {
        val pling = "playsound minecraft:block.note_block.pling master @p ~ ~ ~ 1"
        val sign =
            "execute as @e[type=fishing_bobber] at @s run summon armor_stand ~ ~0.5 ~ {Tags:[bite],Invisible:1b,NoGravity:1b,Marker:1b,CustomName:\"!!!\"}"
        val heard = mutableListOf<Float>()
        val ear = SoundEventListener { sound, _, _ ->
            if (sound.identifier.path == "block.note_block.pling") heard += sound.pitch
        }

        fun hears(name: String, wanted: List<Float>, act: () -> Unit) {
            context.runOnClient<RuntimeException> { heard.clear() }
            act()
            context.waitTicks(20)
            val got = context.computeOnClient<List<Float>, RuntimeException> { heard.toList() }
            check(got == wanted) { "$name: heard $got and not $wanted" }
            at(world, "kill @e[tag=bite]")
            context.waitTicks(5)
        }
        context.runOnClient<RuntimeException> { it.soundManager.addListener(ear) }
        hears("bite sound off", listOf(1f)) {
            at(world, pling)
            at(world, sign)
        }
        run(context, "alerts bite on")
        hears("pling first", listOf(1.6f)) {
            at(world, pling)
            context.waitTicks(3)
            at(world, sign)
        }
        hears("sign first", listOf(1.6f)) {
            at(world, sign)
            context.waitTicks(3)
            at(world, pling)
        }
        hears("no bite", listOf(1f)) { at(world, pling) }
        hears("other pitch", listOf(0.5f)) { at(world, "$pling 0.5") }
        run(context, "alerts bite reset")
        context.runOnClient<RuntimeException> { it.soundManager.removeListener(ear) }
    }

    private fun chests(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fake.tab("Area: §bCrystal Hollows")
        for (line in listOf("chests on", "chests lead on")) run(context, line)
        at(world, "kill @e[type=!player]")
        at(world, "setblock ~1 ~ ~4 minecraft:chest[facing=north]")
        context.waitTicks(30)
        at(world, "setblock ~-1 ~1 ~4 minecraft:chest[facing=north]")
        context.waitTicks(10)
        context.takeScreenshot("powder-chests")
        val goal =
            context.computeOnClient<String, RuntimeException> { "${Waypoints.goal?.name} ${Waypoints.goal?.at?.y}" }
        at(world, "setblock ~1 ~ ~4 minecraft:air")
        context.waitTicks(10)
        val next =
            context.computeOnClient<String, RuntimeException> { "${Waypoints.goal?.name} ${Waypoints.goal?.at?.y}" }
        check(goal != next && goal.startsWith("Chest") && next.startsWith("Chest")) { "$goal, then $next" }
        at(world, "setblock ~-1 ~1 ~4 minecraft:air")
        context.waitTicks(10)
        context.runOnClient<RuntimeException> { check(Waypoints.goal == null) { "it still leads to a chest" } }
        for (line in listOf("chests lead reset", "chests off")) run(context, line)
    }

    /** One look at the metal detector is enough here, and a corpse in plain sight. */
    private fun nucleus(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fake.sidebar(" §7⏣ §bMines of Divan")
        run(context, "nucleus on")
        at(world, "summon armor_stand ~ ~ ~5 {NoGravity:1b,CustomNameVisible:1b,CustomName:\"Keeper of Gold\"}")
        world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 45")
        context.waitTicks(20)
        val metres = context.computeOnClient<Double, RuntimeException> { game ->
            val player = game.player!!
            player.position().distanceTo(Vec3.atLowerCornerOf(player.blockPosition().offset(-11, -20, 15)))
        }
        fake.actionBar("§3§lTREASURE: §b${"%.1f".format(Locale.ROOT, metres)}m")
        context.waitTicks(5)
        context.takeScreenshot("metal-detector")
        fake.chat("You found §bJade Crystal §7with your Metal Detector!")
        run(context, "nucleus off")
        at(world, "kill @e[type=!player]")
        fake.tab("Area: §bMineshaft")
        val lapis = "{id:\"minecraft:lapis_block\",components:{\"minecraft:custom_data\":{id:\"LAPIS_ARMOR_HELMET\"}}}"
        at(world, "summon armor_stand ~ ~ ~4 {NoGravity:1b,equipment:{head:$lapis}}")
        context.waitTicks(20)
        context.takeScreenshot("corpse")
        at(world, "kill @e[type=!player]")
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
