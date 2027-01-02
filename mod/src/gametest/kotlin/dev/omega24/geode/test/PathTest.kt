package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.data.Graph
import dev.omega24.geode.data.Pathfinder
import dev.omega24.geode.game.Blocks
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.PathDrawing
import dev.omega24.geode.game.PathLook
import dev.omega24.geode.game.PathStyle
import dev.omega24.geode.game.Route
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Waypoints
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.LineGizmo
import net.minecraft.gizmos.SimpleGizmoCollector
import net.minecraft.util.ARGB
import net.minecraft.world.phys.Vec3

/** The way to a waypoint: around walls over real blocks, and over the map of an island to a soul or a commission. */
class PathTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var world: TestSingleplayerContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            this.world = world
            fake = FakeSkyBlock(context, world)
            world.server.runCommand("gamerule spectators_generate_chunks true")
            blocks()
            nearYou()
            ends()
            marks()
            souls()
            rift()
            mines()
            signs()
            tunnels()
            own()
        }
    }

    private fun isAt(island: String, line: String, vararg more: String) {
        fake.sidebar(line, PURSE, BITS)
        fake.tab("§b§lInfo", "Area: $island", *more)
    }

    private fun map(name: String) =
        waitFor(context, { "the map is ${Routes.map}" }) { Routes.map == name && Routes.graph != null }

    /** Two walls to go around, then a step and a tower with a ladder. */
    private fun blocks() {
        isAt("§aPrivate Island", " §7⏣ §aYour Island")
        BUILD.forEach(world.server::runCommand)
        fly("0.5 -60 -6.5")
        context.command("go 0 -55 24")
        waitFor(context, { "no way" }) { Waypoints.walk != null }
        val walk = context.on { Waypoints.walk!! }
        check(walk in 40..80) { "the walk is $walk blocks" }
        context.command("go stop")
        waitFor(context, { "the way stayed" }) { Waypoints.walk == null }
    }

    /** The thin line begins right in front of you, but not in your eyes. */
    private fun nearYou() = context.on { game ->
        val feet = game.player!!.position()
        val eye = feet.add(0.0, 1.62, 0.0)
        val drawn = SimpleGizmoCollector()
        Gizmos.withCollector(drawn).use {
            PathDrawing(Brush(game, game.level!!, eye), PathStyle.LINE, PathLook(-1, 64.0, 7f, false, false, 1.35))
                .draw(feet, listOf(feet, feet.add(0.0, 0.0, 30.0)), 1, null)
        }
        val lines = drawn.drainGizmos().map { it.gizmo() as LineGizmo }

        fun seen(ahead: Double) = lines
            .filter { feet.z + ahead in it.start.z..it.end.z }
            .maxOfOrNull { ARGB.alpha(it.color) / 255.0 } ?: 0.0
        check(seen(0.02) == 0.0) { "it is in your eyes: ${seen(0.02)}" }
        check(seen(0.7) > 0.5) { "before your feet you see ${seen(0.7)} of it" }
        check(seen(3.0) > 0.85) { "ahead you see ${seen(3.0)} of it" }
    }

    /** From each distance the line leads to a block up in a wall, and a piece of it stays when you are close. */
    private fun ends() {
        context.window(1280, 720, 2)
        fill("-8 -60 60 8 -54 60 stone_bricks")
        fill("2 -58 60 2 -58 60 gold_block")
        val goal = BlockPos(2, -58, 60)
        for (height in listOf("eyes", "waist", "ground")) {
            context.command("paths height $height")
            for (far in listOf(10, 4, 2)) end("$height-$far", goal, far)
        }
        context.command("paths height reset")
        for (style in PathStyle.entries.drop(1)) {
            context.command("paths style ${style.word}")
            end("${style.name.lowercase()}-4", goal, 4)
        }
        context.command("paths style reset")
        context.command("go stop")
    }

    private fun end(name: String, goal: BlockPos, far: Int) {
        world.server.runCommand("gamemode spectator @p")
        world.server.runCommand("tp @p 0.5 -60 ${goal.z - far}.5 facing ${goal.x}.5 ${goal.y - 1.5} ${goal.z}.5")
        context.on { Waypoints.clear() }
        context.settle()
        context.on { Waypoints.mark("Chest", goal) }
        waitFor(context, { "no way to the wall" }) { Waypoints.walk != null }
        context.settle()
        context.shot("path-end-$name")
    }

    /** The square of a mark stands on the side that you see of a block in a wall, in the floor and in the ceiling. */
    private fun marks() {
        fill("20 -61 60 20 -61 60 gold_block")
        fill("32 -56 50 48 -56 66 stone_bricks")
        fill("40 -56 60 40 -56 60 gold_block")
        val wall = Vec3(2.5, -57.5, 60.0)
        mark("wall", BlockPos(2, -58, 60), wall, 0.0)
        mark("wall-side", BlockPos(2, -58, 60), wall, 1.3)
        mark("floor", BlockPos(20, -61, 60), Vec3(20.5, -60.0, 60.5), 0.5)
        mark("ceiling", BlockPos(40, -56, 60), Vec3(40.5, -56.0, 60.5), 0.5)
        context.on { Waypoints.clear() }
    }

    /** From 10, 4 and 2 blocks before [side], and [beside] times as far to the side. */
    private fun mark(name: String, goal: BlockPos, side: Vec3, beside: Double) {
        for (far in listOf(10, 4, 2)) {
            world.server.runCommand(
                "tp @p ${side.x - far * beside} -60 ${side.z - far} facing ${side.x} ${side.y - 1.62} ${side.z}",
            )
            context.on { Waypoints.mark("Chest", goal) }
            repeat(2) { context.settle() }
            context.shot("mark-$name-$far")
            val spot = context.on { Waypoints.spot(Waypoints.goal!!, it.gameRenderer.mainCamera().position()) }
            check(far == 10 || spot.distanceTo(side) < 0.01) { "$name from $far blocks: the mark is at $spot, not $side" }
        }
    }

    private fun souls() {
        isAt("§bHub", " §7⏣ §bVillage")
        map("hub")
        fly(
            context.on {
                text(
                    Routes
                        .spots("npc")
                        .first { it.name.isNotEmpty() }
                        .at
                        .below(),
                )
            },
        )
        context.command("souls on")
        waitFor(context, { "goal ${Waypoints.goal?.name}, ${Waypoints.walk} blocks" }) {
            Waypoints.goal?.name == "Fairy Soul" && (Waypoints.walk ?: 0) > 0
        }
        val first = context.on { Waypoints.goal!!.at }
        fly(text(first.below()))
        use(first)
        fake.chat("SOUL! You found a Fairy Soul!")
        waitFor(context, { "after $first the goal is ${Waypoints.goal?.at}" }) {
            Waypoints.goal.let { it != null && it.at != first }
        }
        check("§f1§7/§f81" in context.command("soul")) { context.command("soul") }
        soulAgain()
        search()
    }

    /** The line comes back after a click without an answer and after another goal, but not when you end it. */
    private fun soulAgain() {
        fun isBack(why: String, soul: BlockPos) =
            waitFor(context, { "$why: the goal is ${Waypoints.goal?.at}, not $soul" }) { Waypoints.goal?.at == soul }

        val soul = context.on { Waypoints.goal!!.at }
        use(soul)
        isBack("no answer", soul)
        val chest = soul.above(20)
        context.on { Waypoints.mark("Chest", chest) }
        looks()
        use(chest)
        isBack("the chest is open", soul)
        context.command("go stop")
        looks()
        check(context.on { Waypoints.goal } == null) { "the way that you ended is back" }
        context.command("soul next")
        isBack("asked for", soul)
    }

    private fun use(at: BlockPos) {
        context.on { GameEvents.usedBlock.send(at) }
        looks()
    }

    /** The souls look each half second where the way leads. */
    private fun looks() = repeat(4) { context.settle() }

    private fun rift() {
        isAt("§dThe Rift", " §7ф §dWyld Woods")
        map("the_rift")
        waitFor(context, { "no soul on a new island" }) { Waypoints.goal != null }
        fly("-15 91 94")
        fake.chat("SOUL! You unlocked an Enigma Soul!")
        waitFor(context, { Commands.run("soul") }) { "§f1§7/§f52" in Commands.run("soul") }
        page()
        context.command("souls off")
    }

    /** What you have on each island, in each window without a fault. */
    private fun page() {
        for ((width, height, scale) in listOf(Triple(2576, 1415, 4), Triple(2576, 1415, 5), Triple(960, 720, 3))) {
            context.window(width, height, scale)
            context.setScreen { null }
            context.command("soul all")
            context.settle()
            context.input.setCursorPos(1.0, 1.0)
            check(Fits.says(context, "Hub 1/81")) { "the maps are not read: ${Fits.all(context)}" }
            context.takeScreenshot("souls-${width / scale}")
            val faults = Fits.measure(context).faults()
            check(faults.isEmpty()) { "the souls page in $width x $height at $scale: $faults" }
            context.input.setCursorPos(width / 2.0, height / 2.0)
            context.input.scroll(-50.0)
            check(Fits.says(context, "The Rift: Enigma Souls")) { "no Rift below: ${Fits.all(context)}" }
        }
        context.setScreen { null }
    }

    /** The nearest place for a commission. */
    private fun mines() {
        isAt(
            "§bDwarven Mines",
            " §7⏣ §bDwarven Village",
            "",
            "§9§lCommissions:",
            " §fRoyal Mines Titanium: §c0%",
            " §fLucky Raffle: §c0%",
        )
        map("dwarven_mines")
        fly("181.5 198 130.5")
        val answer = context.command("commission")
        check("§fRoyal Mines §7for §fRoyal Mines Titanium" in answer) { answer }
        claim()
    }

    /**
     * Your own goal stays; without one the way leads to an emissary, until you claimed. From here the King is 94 blocks
     * on foot, the next one 279.
     */
    private fun claim() {
        fun raffle(state: String) = isAt(
            "§bDwarven Mines",
            " §7⏣ §bDwarven Village",
            "",
            "§9§lCommissions:",
            " §fLucky Raffle: $state",
        )

        fun isGoal(name: String?) = waitFor(context, { "goal ${Waypoints.goal?.name}, not $name" }) {
            Waypoints.goal?.name == name
        }
        context.command("paths leads on")
        raffle("§aDONE")
        context.waitTicks(20)
        isGoal("Royal Mines")
        context.command("go stop")
        isGoal("King")
        raffle("§c0%")
        isGoal(null)
        raffle("§aDONE")
        isGoal("King")
        context.command("go stop")
        context.waitTicks(20)
        isGoal(null)
        context.command("paths leads reset")
    }

    /** At the nearest place of what is open, not where you stand, and back when you leave. */
    private fun signs() {
        fun isAt(area: String, state: String) = isAt(
            "§bDwarven Mines",
            " §7⏣ §b$area",
            "",
            "§9§lCommissions:",
            " §fRoyal Mines Titanium: $state",
            " §fLucky Raffle: §c0%",
        )

        fun shows(vararg names: String) = waitFor(context, { "signs ${Waypoints.names}, not ${names.toList()}" }) {
            Waypoints.names == names.toList()
        }
        fly("181.5 198 130.5")
        isAt("Dwarven Village", "§c0%")
        shows("Royal Mines Titanium")
        isAt("Royal Mines", "§c0%")
        shows()
        isAt("Dwarven Village", "§c0%")
        shows("Royal Mines Titanium")
        isAt("Dwarven Village", "§aDONE")
        waitFor(context, { "signs ${Waypoints.names}" }) { "Royal Mines Titanium" !in Waypoints.names }
        isAt("Dwarven Village", "§c0%")
        shows("Royal Mines Titanium")
        context.command("paths signs off")
        shows()
        context.command("paths signs reset")
    }

    /** A vein that you see comes before the places on the map, and never the same one twice in a row. */
    private fun tunnels() {
        isAt(
            "§bDwarven Mines",
            " §7⏣ §bDwarven Base Camp",
            "",
            "§9§lCommissions:",
            " §fAmber Gemstone Collector: §c0%",
        )
        map("glacite_tunnels")
        fly("9.5 121 233.5")
        // One behind a wall and near, one that you see; and another gem.
        fill("4 121 229 14 126 229 stone")
        fill("8 121 226 10 122 227 orange_stained_glass")
        fill("2 121 238 2 122 238 blue_stained_glass")
        fill("7 121 245 9 123 246 orange_stained_glass")

        fun next(): BlockPos {
            context.command("commission")
            return context.on { Waypoints.goal!!.at }
        }
        val first = next()
        check(first.z == 245) { "not the vein in sight but $first" }
        val places = List(9) { next() }
        check((listOf(first) + places).zipWithNext().none { (a, b) -> a.closerThan(b, 8.0) }) { "twice: $places" }
        check(places.take(5).toSet().size == 5) { "the same place again: $places" }
        // One that comes in sight on the way to a place of the map.
        fill("16 121 235 16 122 236 orange_stained_glass_pane")
        waitFor(context, { "it leads to ${Waypoints.goal?.at}" }) { Waypoints.goal?.at?.x == 16 }
        context.command("go stop")
    }

    /** Your own places, and a group of them out and in again. */
    private fun own() {
        isAt("§bDwarven Mines", " §7⏣ §bRoyal Mines")
        waitFor(context, { "the area is ${Boards.place.area}" }) { Boards.place.area == "Royal Mines" }
        fly("4 -60 20")
        context.command("waypoint add Forge")
        context.command("waypoint group Rubies")
        for (at in listOf("12 -59 14", "-12 -59 40")) {
            fly(at)
            context.command("waypoint add")
        }
        context.command("waypoint color Rubies pink")
        context.command("waypoint export")
        val before = context.command("waypoint").substringAfter("Rubies")
        context.command("waypoint delete Rubies")
        check("Rubies" !in context.command("waypoint")) { "the group is still there" }
        context.command("waypoint import")
        val after = context.command("waypoint").substringAfter("Rubies")
        check(before == after) { "$before\n$after" }
        context.command("waypoint order Rubies")
        // They are kept for good, so a test after this one would have them too.
        listOf("My waypoints", "Rubies").forEach { context.command("waypoint delete $it") }
        waitFor(context, { "left behind: ${Waypoints.names}" }) { Waypoints.names.isEmpty() }
    }

    private fun text(at: BlockPos) = "${at.x} ${at.y} ${at.z}"

    private fun fill(line: String) {
        world.server.runCommand("fill $line")
        context.settle()
    }

    /** There without a fall, with the world around it. */
    private fun fly(at: String) {
        world.server.runCommand("gamemode spectator @p")
        world.server.runCommand("tp @p $at 0 5")
        context.settle()
        world.connection.waitForChunksDownload()
    }

    /** From here to the soul with the longest way, and over blocks to a place that no way leads to. */
    private fun search() = context.on { game ->
        val from = game.player!!.position()
        val far = Routes.distances(from)!!
        val spots = Routes.graph!!.spots
        val to = spots.indices.filter { "fairy_soul" in spots[it].tags }.maxBy { far[it] }

        fun time(graph: Graph?, to: BlockPos): String {
            var route: Route? = null
            val times = List(8) {
                val start = System.nanoTime()
                route = Routes.find(Pathfinder(Blocks(game.level!!)), graph, from, to, 64)
                (System.nanoTime() - start) / 1e6
            }
            check(times.min() < MOST_MS) { "a search takes ${times.min()} ms" }
            return "%.1f ms first, %.1f at best, %.0f blocks".format(times[0], times.min(), route!!.left)
        }
        println("PATH search on the map: ${time(Routes.graph, spots[to].at)}")
        println("PATH search without a way: ${time(null, BlockPos.containing(from.add(20.0, 30.0, 20.0)))}")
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
