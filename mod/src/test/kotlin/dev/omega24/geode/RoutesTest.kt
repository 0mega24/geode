package dev.omega24.geode

import dev.omega24.geode.data.Cell
import dev.omega24.geode.data.Graph
import dev.omega24.geode.data.Steps
import dev.omega24.geode.data.Walk
import dev.omega24.geode.game.Place
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.raise
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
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

        fun find(from: BlockPos, to: BlockPos): Walk = Steps(::cell).find(from, to)!!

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
        assertEquals("glacite_tunnels", Routes.fileOf(Place("Dwarven Mines", "Dwarven Base Camp")))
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
        val steps = Steps { x, y, z -> if (y == 0 || (x == 20 && y < 4 && z < 6)) Cell.FULL else Cell.AIR }
        val route = Routes.find(steps, graph, Vec3(0.5, 1.0, 0.5), BlockPos(82, 2, 0), 60)!!
        assertFalse(route.points.any { it.x in 20.0..21.0 && it.z < 6 }, route.points.toString())
        assertTrue(route.points.any { it.z > 6 })
        assertEquals(82f, route.left, 3f)
        val whole = Routes.find(steps, graph, Vec3(0.5, 1.0, 0.5), BlockPos(82, 2, 0), 200)!!
        assertTrue(whole.isWhole)
        assertTrue(whole.points.last().distanceTo(Vec3(82.5, 1.0, 0.5)) < 2.6)
    }
}
