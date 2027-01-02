package dev.omega24.geode

import dev.omega24.geode.data.Cell
import dev.omega24.geode.data.Graph
import dev.omega24.geode.data.Ground
import dev.omega24.geode.data.Pathfinder
import dev.omega24.geode.data.Walk
import dev.omega24.geode.game.Location
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.ahead
import dev.omega24.geode.game.bend
import dev.omega24.geode.game.raise
import net.minecraft.core.BlockPos
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.TestFactory
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A way that leads into a wall or off a cliff is worse than none. */
class RoutesTest {
    /** Layers from the bottom up, `/` between them: `#` full, `_` slab, `H` ladder, `~` water, `!` lava. */
    private class World(text: String) {
        val layers = text.trimIndent().split("/").map { it.trim('\n').lines() }

        private fun cell(x: Int, y: Int, z: Int) = when (layers.getOrNull(y)?.getOrNull(z)?.getOrNull(x)) {
            null -> if (y in layers.indices || y < 0) Cell.NEVER else Cell.AIR
            '#' -> Cell.FULL
            '_' -> Cell.solid(0.0, 0.5)
            'H' -> Cell.CLIMB
            '~' -> Cell.WATER
            '!' -> Cell.NEVER
            else -> Cell.AIR
        }

        fun find(from: BlockPos, to: BlockPos): Walk = Pathfinder(::cell).find(from, to)!!

        /** Whether this point is inside of something. */
        fun isSolid(at: Vec3): Boolean {
            val pos = BlockPos.containing(at)
            val cell = cell(pos.x, pos.y, pos.z)
            val up = (at.y - pos.y) * 16
            return Cell.top(cell) > 0 && up > Cell.bottom(cell) && up < Cell.top(cell)
        }
    }

    private fun Walk.blocks() = points.map { BlockPos.containing(it.add(0.0, 0.01, 0.0)).toShortString() }.distinct()

    @Test
    fun `over open ground it is one straight line`() {
        val floor = List(8) { "########" }.joinToString("\n")
        val air = List(8) { "........" }.joinToString("\n")
        val walk = World("$floor/\n$air/\n$air/\n$air").find(BlockPos(0, 1, 0), BlockPos(7, 1, 5))
        assertTrue(walk.reached)
        assertEquals(listOf("0, 1, 0", "7, 1, 5"), walk.blocks())
    }

    @Test
    fun `it goes around a wall, not through it`() {
        val wall = ".....\n####.\n....."
        val walk = World("#####\n#####\n#####/\n$wall/\n$wall/\n$wall").find(BlockPos(0, 1, 0), BlockPos(0, 1, 2))
        assertTrue(walk.reached)
        assertTrue(walk.points.any { it.x > 4 }, walk.points.toString())
    }

    @Test
    fun `steps, slabs, ladders, gaps and water are ways, lava is not`() {
        fun row(vararg layers: String) = World(layers.joinToString("/\n"))
        val air = "........"
        // One up, then a slab.
        assertTrue(row("########", "...##_..", air, air, air).find(BlockPos(0, 1, 0), BlockPos(7, 1, 0)).reached)
        // Two up is too high, but not with a ladder.
        assertFalse(
            row("########", "....####", "....####", air, air).find(BlockPos(0, 1, 0), BlockPos(7, 3, 0)).reached,
        )
        assertTrue(
            row("########", "...H####", "...H####", air, air, air).find(BlockPos(0, 1, 0), BlockPos(7, 3, 0)).reached,
        )
        // Three blocks of nothing can be jumped, four cannot.
        assertTrue(row("##...###", air, air, air).find(BlockPos(0, 1, 0), BlockPos(7, 1, 0)).reached)
        assertFalse(row("##....##", air, air, air).find(BlockPos(0, 1, 0), BlockPos(7, 1, 0)).reached)
        assertTrue(row("########", "##~~~~##", air, air, air).find(BlockPos(0, 2, 0), BlockPos(7, 2, 0)).reached)
        assertFalse(row("########", "##!!!!##", air, air, air).find(BlockPos(0, 2, 0), BlockPos(7, 2, 0)).reached)
    }

    @Test
    fun `the line at the height of your eyes goes through no block`() {
        // Stairs up and down below a ceiling that leaves just the room to walk, then a passage of two blocks.
        val stairs = World(
            """
            ############/
            ...######.../
            ....####..../
            .....##...../
            #.........##/
            ##.......###/
            ###.....####/
            ############
            """,
        )
        val walk = stairs.find(BlockPos(0, 1, 0), BlockPos(11, 1, 0))
        assertTrue(walk.reached)
        for (height in listOf(0.12, 1.0, 1.35, 1.62)) {
            val line = raise(walk.points.first(), walk.points, 1, height)
            val inside = line
                .zipWithNext()
                .flatMap { (from, to) -> (0..50).map { from.lerp(to, it / 50.0) } }
                .firstOrNull(stairs::isSolid)
            assertEquals(null, inside, "at $height: $line")
            assertEquals(walk.points.last().add(0.0, height, 0.0), line.last())
        }
        // Up at the eyes it is one slope for each step, without the hooks that the ground needs.
        assertTrue(raise(walk.points.first(), walk.points, 1, 1.35).size < walk.points.size)
        // On a ladder it stays in front of the wall all the way.
        val ladder = World("########/\n...H####/\n...H####/\n...H####/\n......../\n......../\n........")
        val climb = ladder.find(BlockPos(0, 1, 0), BlockPos(7, 4, 0))
        assertTrue(climb.reached)
        val up = raise(climb.points.first(), climb.points, 1, 1.35)
        assertTrue(up.zipWithNext().none { (from, to) -> (0..50).any { ladder.isSolid(from.lerp(to, it / 50.0)) } })
    }

    /** A room of ten blocks with a floor at 0 and a ceiling at 6, a pit at its end and a wall behind that. */
    private fun room(goal: BlockPos) = Ground { x, y, z ->
        when {
            BlockPos(x, y, z) == goal -> Cell.FULL
            x in 9..10 && y in -3..0 && z == 0 -> Cell.AIR
            y <= 0 || y >= 6 || x !in 0..10 || z !in -3..3 -> Cell.FULL
            else -> Cell.AIR
        }
    }

    /** Where the line ends, for each height that it can have. */
    private fun end(room: Ground, goal: BlockPos) = listOf(0.06, 0.12, 1.0, 1.35)
        .map { height ->
            val route = Routes.find(Pathfinder(room), null, Vec3.atBottomCenterOf(BlockPos(0, 1, 0)), goal, 64)!!
            val line = bend(raise(route.points.first(), route.points, 1, height), route.end, height)
            val through = line
                .zipWithNext()
                .flatMap { (from, to) -> (0..20).map { BlockPos.containing(from.lerp(to, it / 20.0)) } }
                .firstOrNull { it != goal && room.at(it.x, it.y, it.z) == Cell.FULL }
            when (line.last()) {
                Vec3.atCenterOf(goal) -> if (through == null) "the middle" else "through $through"
                route.points.last().add(0.0, height, 0.0) -> "over the way"
                else -> "${line.last()}"
            }
        }.distinct()
        .joinToString()

    @TestFactory
    fun `it ends in the middle of the block that it leads to`() = table(
        Case("on the floor", BlockPos(7, 1, 1), "the middle"),
        Case("in the floor", BlockPos(7, 0, 1), "the middle"),
        Case("in the wall", BlockPos(11, 2, 2), "the middle"),
        Case("high in the wall", BlockPos(11, 4, 2), "the middle"),
        Case("in the ceiling", BlockPos(6, 6, 0), "the middle"),
        Case("in the pit", BlockPos(9, -3, 0), "the middle"),
        Case("where you stand", BlockPos(0, 1, 0), "the middle"),
        Case("behind the wall", BlockPos(14, 2, 0), "over the way"),
        Case("above the ceiling", BlockPos(6, 9, 0), "over the way"),
    ) { goal -> end(room(goal), goal) }

    /** A way of ten blocks at the height of your eyes, to a block two to the side and one down. */
    @Test
    fun `only the last blocks of it bend, and without a jump as you walk`() {
        val goal = Vec3(10.0, 0.5, 2.0)

        fun bent(from: Double) = bend(raise(Vec3(from, 0.0, 0.0), listOf(Vec3.ZERO, Vec3(10.0, 0.0, 0.0)), 1, 1.35), goal, 1.35)

        fun List<Vec3>.at(x: Double) = zipWithNext().first { (a, b) -> x in a.x..b.x }.let { (a, b) ->
            a.lerp(b, (x - a.x) / (b.x - a.x))
        }
        assertTrue(bent(0.0).filter { it.x <= 7 }.all { it.y == 1.35 && it.z == 0.0 }, "${bent(0.0)}")
        assertTrue(bent(0.0).zipWithNext().drop(1).all { (a, b) -> a.distanceTo(b) < 1 }, "${bent(0.0)}")
        for (x in listOf(1.0, 6.9, 7.0)) {
            val far = bent(x).at(9.0).distanceTo(bent(0.0).at(9.0))
            assertTrue(far < 0.1, "from $x it is $far beside")
        }
        // Where you stand at its end, it still leads from you to the block.
        assertEquals(listOf(Vec3(10.0, 1.35, 0.0), goal), bent(10.0))
        assertEquals(raise(Vec3.ZERO, listOf(Vec3.ZERO, goal), 1, 1.35), bend(raise(Vec3.ZERO, listOf(Vec3.ZERO, goal), 1, 1.35), null, 1.35))
    }

    /** A way with a corner, and how far in front of you the line begins. */
    @TestFactory
    fun `a line may begin in front of you`() = table(
        Case("at your feet", 0.0, "0.0 0.0, 2.0 0.0, 2.0 3.0"),
        Case("before the corner", 1.0, "1.0 0.0, 2.0 0.0, 2.0 3.0"),
        Case("behind the corner", 3.5, "2.0 1.5, 2.0 3.0"),
        Case("you are there", 5.0, ""),
    ) { skip ->
        ahead(listOf(Vec3.ZERO, Vec3(2.0, 0.0, 0.0), Vec3(2.0, 0.0, 3.0)), skip).joinToString { "${it.x} ${it.z}" }
    }

    /** How much it turns, all bends together, in degrees. */
    private fun turns(points: List<Vec3>) = points
        .zipWithNext { a, b -> b.subtract(a).multiply(1.0, 0.0, 1.0) }
        .filter { it.length() > 0.01 }
        .zipWithNext { a, b -> Math.toDegrees(acos((a.normalize().dot(b.normalize())).coerceIn(-1.0, 1.0))) }
        .sum()

    private fun List<Vec3>.length() = zipWithNext { a, b -> a.distanceTo(b) }.sum()

    /**
     * The snow in front of the amber vein in the Glacite Tunnels, geode-play.23. Start, goal, veins and the height of
     * the floor are those of the map and of a recording; the snow is made so that it has each height that snow has.
     */
    private val snow = Pathfinder { x, y, z ->
        val rise = 116 + (x - 38) / 18.0 + 0.2 * sin(x * 0.9) * cos(z * 0.7)
        val floor = (rise * 8).roundToInt() / 8.0
        val rock = when {
            z > 312 || z < 284 -> 130
            z < 292 -> 116 + (292 - z).coerceAtMost(4)
            else -> 0
        }
        val isVein = x in 51..53 && z in 290..292 && y in 116..123
        when {
            isVein || y < rock || y + 1 <= floor -> Cell.FULL
            y < floor && y >= rock -> Cell.solid(0.0, floor - y)
            else -> Cell.AIR
        }
    }

    @Test
    fun `over snow of any height it goes straight to the vein and climbs over nothing`() {
        val from = BlockPos(38, 116, 293)
        val to = BlockPos(74, 118, 304)
        val walk = snow.find(from, to)!!
        val straight = Vec3.atCenterOf(from).distanceTo(Vec3.atCenterOf(to))
        assertTrue(walk.reached)
        val told = "${walk.length} blocks and not $straight, ${turns(walk.points)} degrees: ${walk.points}"
        assertTrue(walk.length < straight * 1.05, told)
        assertTrue(turns(walk.points) < 45, told)
        // Not over the rocks at the side, and never below the snow.
        assertTrue(walk.points.all { it.z > 292 && it.y < 118.8 }, told)
    }

    /** How high the ground is at a place, and how far the goal is. */
    @TestFactory
    fun `steps in open ground give no bends`() = table(
        Case("up", { x: Int -> Math.floorDiv(x, 8) } to BlockPos(40, 5, 15), STRAIGHT),
        Case("up, steeper to the side", { x: Int -> Math.floorDiv(x, 8) } to BlockPos(30, 3, 47), STRAIGHT),
        Case("down", { x: Int -> -Math.floorDiv(x, 8) } to BlockPos(40, -5, 15), STRAIGHT),
        Case("down by three", { x: Int -> Math.floorDiv(x, 20) * -3 } to BlockPos(41, -6, 11), STRAIGHT),
        Case("up and down", { x: Int -> if (x in 9..20) 1 else 0 } to BlockPos(37, 0, 8), STRAIGHT),
    ) { (height, to) ->
        val steps = Pathfinder { x, y, _ -> if (y < height(x)) Cell.FULL else Cell.AIR }
        val walk = steps.find(BlockPos.ZERO, to)!!
        val inside = listOf(0.12, 1.0, 1.35).any { up ->
            raise(walk.points.first(), walk.points, 1, up)
                .zipWithNext()
                .flatMap { (from, end) -> (0..200).map { from.lerp(end, it / 200.0) } }
                .any { it.y < height(Mth.floor(it.x)) }
        }
        "${walk.reached}, ${turns(walk.points).roundToInt()} degrees, in a block: $inside"
    }

    @Test
    fun `a climb costs more than a few steps around it, and stairs are no climb`() {
        val flat = Pathfinder { x, y, z ->
            when {
                y < 0 -> Cell.FULL

                // A wall of two steps, open at the side; the goal is behind it.
                x in 9..11 && z in -4..4 && y < (if (x == 10) 2 else 1) -> Cell.FULL

                else -> Cell.AIR
            }
        }
        val around = flat.find(BlockPos(0, 0, 0), BlockPos(20, 0, 0))!!
        assertTrue(around.reached && around.points.all { it.y < 0.1 }, around.points.toString())
        assertTrue(around.length < 23, "${around.length}: ${around.points}")
        // Up to the same place by blocks at once, or by stairs a bit further away.
        val house = Pathfinder { x, y, z ->
            val high = (x - 4).coerceIn(0, 4)
            when {
                y < 0 || y < high - 1 || (x > 8 && y < 4) -> Cell.FULL
                y < high -> if (z in 3..4) Cell.FULL or Cell.STAIRS else Cell.FULL
                else -> Cell.AIR
            }
        }
        val up = house.find(BlockPos(0, 0, 0), BlockPos(12, 4, 0))!!
        assertTrue(up.reached && up.points.filter { it.y in 0.5..3.5 }.all { it.z in 3.0..5.0 }, up.points.toString())
    }

    @Test
    fun `where the floor is open the places of the map give no bends`() {
        // Places to the left and to the right of the straight line, as the maps have them.
        val spots = (0..8).joinToString(",") { i ->
            val next = if (i < 8) """"${i + 1}": 8.5""" else ""
            """"$i": {"Position": "${i * 8}.0:2.0:${if (i % 2 == 0) 0 else 3}.0", "Neighbours": {$next}}"""
        }
        val floor = Pathfinder { _, y, _ -> if (y == 0) Cell.FULL else Cell.AIR }
        val route = Routes.find(floor, Graph.read("{$spots}".reader()), Vec3(0.5, 1.0, 0.5), BlockPos(64, 1, 0), 128)!!
        assertTrue(route.isWhole)
        val told = "${turns(route.points)} degrees, ${route.left} blocks: ${route.points}"
        assertEquals(64.0, route.points.length(), 1.0, told)
        assertEquals(64f, route.left, 1f, told)
        assertTrue(turns(route.points) < 20, told)
    }

    @Test
    fun `the graph takes the shortest way and knows what is one way only`() {
        val graph = Graph.read(
            """{
            "3": {"Position": "0.0:70.0:0.0", "Neighbours": {"9": 10.0, "12": 2.0}},
            "9": {"Position": "10.0:70.0:0.0", "Name": "Bank", "Tags": ["npc"], "Neighbours": {"3": 10.0}},
            "12": {"Position": "2.0:70.0:0.0", "Name": "no_area", "Neighbours": {"9": 3.0}}
            }""".reader(),
        )
        val way = graph.to(1)
        assertEquals(listOf(0, 2, 1), way.from(0))
        assertEquals(5f, way.left[0])
        // From the bank there is no edge to the third place, only the long way.
        assertEquals(12f, graph.from(1)[2])
        assertEquals(listOf(1, 2), graph.nearest(Vec3(9.0, 70.0, 0.0), 2))
        assertEquals("", graph.spots[2].name)
    }

    @Test
    fun `each island that has a map finds it, and all its fairy souls`() {
        val souls = Routes.MAPS.values.toSet().plus("glacite_tunnels").associateWith { file ->
            val graph = Routes.read(file)
            assertTrue(graph.to(0).left.count { it < Float.MAX_VALUE } > graph.spots.size * 0.9, file)
            graph.spots.count { "fairy_soul" in it.tags }
        }
        assertEquals(277, souls.values.sum())
        // The tab list of the Dwarven Mines says 15, with the tunnels.
        assertEquals(15, souls.getValue("dwarven_mines") + souls.getValue("glacite_tunnels"))
        assertEquals("glacite_tunnels", Routes.fileOf(Location("Dwarven Mines", "Dwarven Base Camp")))
    }

    @Test
    fun `it follows the map and walks each piece of it over the blocks`() {
        val graph = Graph.read(
            """{
            "0": {"Position": "2.0:2.0:0.0", "Neighbours": {"1": 40.0}},
            "1": {"Position": "42.0:2.0:0.0", "Neighbours": {"2": 40.0}},
            "2": {"Position": "82.0:2.0:0.0", "Tags": ["fairy_soul"]}
            }""".reader(),
        )
        // A wall across the way, open only far to the side.
        val steps = Pathfinder { x, y, z -> if (y == 0 || (x == 20 && y < 4 && z < 6)) Cell.FULL else Cell.AIR }
        val route = Routes.find(steps, graph, Vec3(0.5, 1.0, 0.5), BlockPos(82, 2, 0), 60)!!
        assertFalse(route.points.any { it.x in 20.0..21.0 && it.z < 6 }, route.points.toString())
        assertTrue(route.points.any { it.z > 6 })
        assertEquals(82f, route.left, 3f)
        val whole = Routes.find(steps, graph, Vec3(0.5, 1.0, 0.5), BlockPos(82, 2, 0), 200)!!
        assertTrue(whole.isWhole)
        assertTrue(whole.points.last().distanceTo(Vec3(82.5, 1.0, 0.5)) < 2.6)
    }

    private companion object {
        const val STRAIGHT = "true, 0 degrees, in a block: false"
    }
}
