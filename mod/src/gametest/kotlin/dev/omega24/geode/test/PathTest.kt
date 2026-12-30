package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Perf
import dev.omega24.geode.data.Graph
import dev.omega24.geode.data.Steps
import dev.omega24.geode.game.Blocks
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Route
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Waypoints
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.core.BlockPos

/** The way to a waypoint: around walls over real blocks, and over the map of an island to a soul. */
class PathTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            world.server.runCommand("time set noon")
            blocks(context, world, fake)
            stairs(context, world)
            souls(context, world, fake)
            rift(context, world, fake)
            mines(context, world, fake)
            tunnels(context, world, fake)
            own(context, world, fake)
        }
    }

    private fun blocks(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fake.sidebar(" §7⏣ §aYour Island", "Purse: §6123,456,789", "Bits: §b123,456")
        fake.tab("§b§lInfo", "Area: §aPrivate Island")
        // Two walls to go around, then a step and a tower with a ladder.
        for (line in BUILD) world.server.runCommand(line)
        world.server.runCommand("tp @p 0.5 -60 -6.5 0 25")
        context.waitTicks(20)
        run(context, "go 0 -55 24")
        waitFor(context) { Waypoints.walk != null }
        val walk = context.computeOnClient<Int, RuntimeException> { Waypoints.walk!! }
        check(walk in 40..80) { "the walk is $walk blocks" }
        context.waitTicks(3)
        context.takeScreenshot("path-start")
        // From above, the whole way is in one picture.
        world.server.runCommand("gamemode spectator @p")
        world.server.runCommand("gamerule spectators_generate_chunks true")
        world.server.runCommand("tp @p 0.5 -60 -6.5 0 25")
        world.server.runCommand("summon armor_stand -13 -42 5 {NoGravity:1b,Rotation:[-90f,50f],Tags:[\"eye\"]}")
        context.waitTicks(5)
        context.runOnClient<RuntimeException> { game ->
            game.level!!
                .entitiesForRendering()
                .firstOrNull { it.y > -45 && it !== game.player }
                ?.let(game::setCameraEntity)
        }
        context.waitTicks(5)
        context.takeScreenshot("path-above")
        context.film("path", 2.6)
        context.runOnClient<RuntimeException> { it.setCameraEntity(it.player!!) }
        world.server.runCommand("gamemode creative @p")
        run(context, "go stop")
        context.waitTicks(3)
        check(context.computeOnClient<Boolean, RuntimeException> { Waypoints.walk == null }) { "the way stayed" }
    }

    /** Up the stairs of a mine, with a ceiling just above your head. */
    private fun stairs(context: ClientGameTestContext, world: TestSingleplayerContext) {
        world.server.runCommand("effect give @p night_vision infinite 0 true")
        world.server.runCommand("fill 36 -60 0 44 -48 20 stone")
        world.server.runCommand("fill 39 -60 0 41 -58 3 air")
        for (step in 0..5) {
            val y = -60 + step
            val z = 4 + step
            world.server.runCommand("fill 39 $y $z 41 ${y + 3} $z air")
            world.server.runCommand("fill 39 $y $z 41 $y $z stone_brick_stairs[facing=south]")
        }
        world.server.runCommand("fill 39 -54 10 41 -53 18 air")
        world.server.runCommand("tp @p 40.5 -60 0.5 0 5")
        context.waitTicks(20)
        run(context, "go 40 -54 17")
        waitFor(context) { Waypoints.walk != null }
        context.waitTicks(3)
        context.takeScreenshot("path-stairs")
        world.server.runCommand("tp @p 40.5 -57 7.0 0 0")
        context.waitTicks(10)
        context.takeScreenshot("path-stairs-middle")
        run(context, "go stop")
        world.server.runCommand("effect clear @p")
    }

    private fun souls(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fake.sidebar(" §7⏣ §bVillage", "Purse: §6123,456,789", "Bits: §b123,456")
        fake.tab("§b§lInfo", "Area: §bHub")
        waitFor(context) { Routes.graph != null }
        val start = context.computeOnClient<String, RuntimeException> {
            Routes
                .spots("npc")
                .first { it.name.isNotEmpty() }
                .at
                .below()
                .let { "${it.x} ${it.y} ${it.z}" }
        }
        world.server.runCommand("gamemode creative @p")
        world.server.runCommand("tp @p $start 0 20")
        context.waitTicks(10)
        world.server.runCommand("execute at @p run fill ~-20 ~-1 ~-20 ~20 ~-1 ~20 grass_block")
        context.waitTicks(20)
        run(context, "souls on")
        waitFor(context) { Waypoints.goal?.name == "Fairy Soul" && Waypoints.walk != null }
        context.waitTicks(3)
        context.takeScreenshot("path-soul")
        val (first, where) = context.computeOnClient<Pair<Int, String>, RuntimeException> {
            val at = Waypoints.goal!!.at
            Waypoints.walk!! to "${at.x} ${at.y - 1} ${at.z}"
        }
        check(first > 0) { "no way to the soul" }
        // A floor, so you do not fall past it.
        val (x, y, z) = where.split(' ').map { it.toInt() }
        world.server.runCommand("forceload add $x $z")
        world.server.runCommand("setblock $x ${y - 1} $z stone")
        world.server.runCommand("tp @p $where")
        context.waitTicks(20)
        fake.chat("SOUL! You found a Fairy Soul!")
        waitFor(context) { Waypoints.goal.let { it != null && "${it.at.x} ${it.at.y - 1} ${it.at.z}" != where } }
        val told = context.computeOnClient<String, RuntimeException> { Commands.run("soul") }
        check("§f1§7/§f81" in told) { told }
        search(context)
        run(context, "souls off")
        context.waitTicks(2)
        println("PATH ${context.computeOnClient<String, RuntimeException> { Perf.report() }}")
    }

    private fun rift(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fake.sidebar(" §7ф §dWyld Woods")
        fake.tab("§b§lInfo", "Area: §dThe Rift")
        waitFor(context) { Routes.map == "the_rift" && Routes.graph != null }
        run(context, "souls on")
        waitFor(context) { Waypoints.goal != null }
        fly(world, "-15 91 94")
        context.waitTicks(10)
        fake.chat("SOUL! You unlocked an Enigma Soul!")
        waitFor(context) { "§f1§7/§f52" in Commands.run("soul") }
        run(context, "souls off")
    }

    /** The nearest place for a commission, and the block that Puzzler means. */
    private fun mines(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fake.sidebar(" §7⏣ §bDwarven Village", "Purse: §6123,456,789", "Bits: §b123,456")
        fake.tab(
            "§b§lInfo",
            "Area: §bDwarven Mines",
            "",
            "§9§lCommissions:",
            " §fRoyal Mines Titanium: §c0%",
            " §fLucky Raffle: §c0%",
        )
        waitFor(context) { Routes.map == "dwarven_mines" && Routes.graph != null }
        world.server.runCommand("tp @p 181.5 198 130.5 0 50")
        context.waitTicks(30)
        world.server.runCommand("fill 176 194 130 186 194 140 stone")
        world.server.runCommand("fill 176 195 130 186 195 140 spruce_planks")
        context.waitTicks(10)
        val answer = context.computeOnClient<String, RuntimeException> { Commands.run("commission") }
        check("§fRoyal Mines §7for §fRoyal Mines Titanium" in answer) { answer }
        fake.chat("§e[NPC] §dPuzzler§f: §b◀▲◀▲▲▶▶◀▲▼")
        fake.chat("§e[NPC] Fetchur§f: theyre red and soft")
        context.waitTicks(5)
        context.takeScreenshot("puzzler")
        run(context, "go stop")
    }

    /** A vein that you see comes before the places on the map, and never the same one twice in a row. */
    private fun tunnels(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fake.sidebar(" §7⏣ §bDwarven Base Camp", "Purse: §6123,456,789", "Bits: §b123,456")
        fake.tab(
            "§b§lInfo",
            "Area: §bDwarven Mines",
            "",
            "§9§lCommissions:",
            " §fAmber Gemstone Collector: §c0%",
        )
        waitFor(context) { Routes.map == "glacite_tunnels" && Routes.graph != null }
        world.server.runCommand("tp @p 9.5 121 233.5 0 5")
        context.waitTicks(30)
        world.server.runCommand("fill 0 120 222 18 120 250 stone")
        world.server.runCommand("tp @p 9.5 121 233.5 0 5")
        // One behind a wall and near, one that you see; and another gem.
        world.server.runCommand("fill 4 121 229 14 126 229 stone")
        world.server.runCommand("fill 8 121 226 10 122 227 orange_stained_glass")
        world.server.runCommand("fill 7 121 245 9 123 246 orange_stained_glass")
        world.server.runCommand("fill 2 121 238 2 122 238 blue_stained_glass")
        context.waitTicks(20)

        fun next(): BlockPos {
            run(context, "commission")
            return context.computeOnClient<BlockPos, RuntimeException> { Waypoints.goal!!.at }
        }
        val first = next()
        context.waitTicks(20)
        context.takeScreenshot("path-vein")
        check(first.z == 245) { "not the vein in sight but $first" }
        val places = List(9) { next() }
        check((listOf(first) + places).zipWithNext().none { (a, b) -> a.closerThan(b, 8.0) }) { "twice: $places" }
        check(places.take(5).toSet().size == 5) { "the same place again: $places" }
        // One that comes in sight on the way to a place of the map.
        context.waitTicks(25)
        world.server.runCommand("fill 16 121 235 16 122 236 orange_stained_glass_pane")
        waitFor(context) { Waypoints.goal?.at?.x == 16 }
        run(context, "go stop")
    }

    /** Your own places: near ones with their name, two that touch, one in another colour, and out and in again. */
    private fun own(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fake.sidebar(" §7⏣ §bRoyal Mines", "Purse: §6123,456,789", "Bits: §b123,456")
        fake.tab("§b§lInfo", "Area: §bDwarven Mines")
        waitFor(context) { Boards.place.island == "Dwarven Mines" }
        for ((name, at) in listOf("Forge" to "4 -60 20", "Puzzler" to "-6 -60 11", "Emissary" to "5 -60 26")) {
            fly(world, at)
            context.waitTicks(4)
            run(context, "waypoint add $name")
        }
        run(context, "waypoint group Rubies")
        for (at in listOf("12 -59 14", "-12 -59 40")) {
            fly(world, at)
            context.waitTicks(4)
            run(context, "waypoint add")
        }
        run(context, "waypoint color Rubies pink")
        fly(world, "0 -60 0")
        context.waitTicks(8)
        context.takeScreenshot("waypoints")
        run(context, "waypoint export")
        val before = context.computeOnClient<String, RuntimeException> { Commands.run("waypoint") }
        run(context, "waypoint delete Rubies")
        run(context, "waypoint import")
        val after = context.computeOnClient<String, RuntimeException> { Commands.run("waypoint") }
        check(before.substringAfter("Rubies") == after.substringAfter("Rubies")) { "$before\n$after" }
        run(context, "waypoint order Rubies")
        context.waitTicks(8)
        context.takeScreenshot("waypoints-order")
        println("PATH ${context.computeOnClient<String, RuntimeException> { Perf.report() }}")
    }

    private fun fly(world: TestSingleplayerContext, at: String) {
        world.server.runCommand("gamemode spectator @p")
        world.server.runCommand("tp @p $at 0 0")
    }

    /** From here to the soul with the longest way, and over blocks to a place that no way leads to. */
    private fun search(context: ClientGameTestContext) = context.runOnClient<RuntimeException> { game ->
        val from = game.player!!.position()
        val far = Routes.distances(from)!!
        val spots = Routes.graph!!.spots
        val to = spots.indices.filter { "fairy_soul" in spots[it].tags }.maxBy { far[it] }

        fun time(graph: Graph?, to: BlockPos): String {
            var route: Route? = null
            val times = List(8) {
                val start = System.nanoTime()
                route = Routes.find(Steps(Blocks(game.level!!)), graph, from, to, 64)
                (System.nanoTime() - start) / 1e6
            }
            check(times.last() < MOST_MS) { "a search takes ${times.last()} ms" }
            return "%.1f ms first, %.1f then, %.0f blocks".format(times[0], times.last(), route!!.left)
        }
        println("PATH search on the map: ${time(Routes.graph, spots[to].at)}")
        println("PATH search without a way: ${time(null, BlockPos.containing(from.add(20.0, 30.0, 20.0)))}")
    }

    private fun run(context: ClientGameTestContext, line: String) = context.runOnClient<RuntimeException> {
        val answer = Commands.run(line)
        check(!answer.startsWith("§c")) { answer }
    }

    private companion object {
        const val MOST_MS = 100
        val BUILD = listOf(
            "fill -12 -60 0 4 -57 0 stone_bricks",
            "fill -4 -60 8 12 -57 8 stone_bricks",
            "fill 12 -60 0 12 -57 8 stone_bricks",
            "fill -12 -60 0 -12 -57 20 stone_bricks",
            "fill -4 -60 14 4 -60 26 smooth_stone",
            "fill -2 -59 20 2 -56 26 polished_andesite",
            "fill 0 -59 19 0 -56 19 ladder[facing=north]",
        )
    }
}
