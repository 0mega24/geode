package dev.omega24.geode

import dev.omega24.geode.data.Cell
import dev.omega24.geode.data.Ground
import dev.omega24.geode.data.Hop
import dev.omega24.geode.data.Pathfinder
import dev.omega24.geode.data.Tools
import dev.omega24.geode.game.RoomCell
import dev.omega24.geode.game.RoomPlan
import dev.omega24.geode.game.RoomPlans
import dev.omega24.geode.game.Route
import dev.omega24.geode.game.Routes
import dev.omega24.geode.module.dungeons.RoomSecrets
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** The way to a secret with each of the tools that a player may have or lack. */
class SecretWaysTest {
    /** Two floors with [wall] between them, from a drawing: each letter is a column of blocks along x. */
    private class Hall(private val columns: String) : Ground {
        override fun at(x: Int, y: Int, z: Int): Int {
            if (z !in 0..2 || x !in columns.indices || y < 0) return Cell.NEVER or Cell.FULL
            return when (columns[x]) {
                // A floor.
                '_' -> if (y == 20) Cell.FULL else Cell.AIR

                // A hole, and you do not get out of it.
                ' ' -> if (y == 0) Cell.FULL else Cell.AIR

                // A wall, and one that no tool breaks.
                '#' -> Cell.FULL

                else -> Cell.FULL or Cell.HARD
            }
        }
    }

    private fun way(columns: String, tools: Set<Hop>): Route {
        val goal = BlockPos(columns.length - 1, 21, 1)
        return Routes.find(Pathfinder(Hall(columns)), Vec3(0.5, 21.0, 1.5), goal, Tools(tools))!!
    }

    private fun told(route: Route) = when {
        route.end != null -> (route.hops.values + List(route.breaks.size) { Hop.BREAK }).joinToString().ifEmpty { "on foot" }
        else -> "needs ${route.needs}"
    }

    private val none = emptySet<Hop>()
    private val aote = setOf(Hop.TELEPORT)
    private val warp = setOf(Hop.ETHERWARP)
    private val breaker = setOf(Hop.BREAK)
    private val floor = "________"
    private val gap = floor + " ".repeat(6) + floor
    private val chasm = floor + " ".repeat(30) + floor
    private val wall = "$floor#$floor"
    private val bedrock = "$floor=$floor"

    @TestFactory
    fun `a way asks only for a tool that you have, and names the one that you lack`() = table(
        Case("a floor, nothing", floor to none, "on foot"),
        Case("a floor, all", floor to Hop.entries.toSet(), "on foot"),
        Case("a gap, nothing", gap to none, "needs TELEPORT"),
        Case("a gap, AOTE", gap to aote, "TELEPORT"),
        Case("a chasm, AOTE", chasm to aote, "needs ETHERWARP"),
        Case("a chasm, Etherwarp", chasm to warp, "ETHERWARP"),
        Case("a chasm, Dungeonbreaker", chasm to breaker, "needs ETHERWARP"),
        Case("a wall, nothing", wall to none, "needs BREAK"),
        Case("a wall, AOTE and Etherwarp", wall to aote + warp, "needs BREAK"),
        Case("a wall, Dungeonbreaker", wall to breaker, "BREAK, BREAK"),
        Case("a wall, both", wall to warp + breaker, "BREAK, BREAK"),
        Case("bedrock, all", bedrock to Hop.entries.toSet(), "needs null"),
    ) { (columns, tools) -> told(way(columns, tools)) }

    /**
     * A stored room has no stairs, ladders and cracked walls, so it is a little harder to climb than the real one and the
     * walls to blow up are open.
     */
    private class Stored(private val room: RoomPlan) : Ground {
        override fun at(x: Int, y: Int, z: Int): Int {
            val isInside = RoomCell(Math.floorDiv(x, RoomCell.STEP), Math.floorDiv(z, RoomCell.STEP)) in room.cells
            val kind = room.block(x, y, z)
            return when {
                !isInside || y < LOWEST -> Cell.NEVER
                kind == RoomPlan.NONE -> Cell.AIR
                RoomPlans.KINDS[kind - 1] == "bedrock" -> Cell.FULL or Cell.HARD
                else -> Cell.FULL
            }
        }

        /** Where you come in: in the middle of each side, or the floor near it. */
        val doors get() = room.cells
            .flatMap { cell ->
                listOf(MIDDLE to 2, MIDDLE to FAR, 2 to MIDDLE, FAR to MIDDLE).map { (x, z) ->
                    BlockPos(cell.x * RoomCell.STEP + x, DOOR, cell.z * RoomCell.STEP + z)
                }
            }.mapNotNull { near(it) }

        private fun near(at: BlockPos) = BlockPos
            .betweenClosed(at.offset(-6, -3, -6), at.offset(6, 3, 6))
            .map(BlockPos::immutable)
            .filter(::stands)
            .minByOrNull { it.distSqr(at) }

        private fun stands(at: BlockPos) = isAir(at) && isAir(at.above()) && !isAir(at.below())

        private fun isAir(at: BlockPos) = at(at.x, at.y, at.z) == Cell.AIR
    }

    /** From the first door that has a way, else what one of them says. */
    private fun ways(id: String, secrets: RoomSecrets): List<String> {
        val room = Stored(PLANS.named(id))
        val steps = Pathfinder(room)
        return secrets.numbers.map { number ->
            val goal = secrets.steps(number).last().at
            val told = room.doors
                .asSequence()
                .mapNotNull { Routes.find(steps, Vec3.atBottomCenterOf(it), goal, Tools(aote)) }
                .map { if (it.end == null) told(it) else "a way" }
            told.firstOrNull { it == "a way" } ?: told.min()
        }
    }

    /** With an AOTE alone, as a new player has it. */
    @Test
    fun `nearly every secret can be had without an etherwarp`() {
        val found = RoomSecrets.all.entries
            .parallelStream()
            .map { (id, secrets) -> ways(id, secrets) }
            .toList()
            .flatten()
            .groupingBy { it }
            .eachCount()
            .toSortedMap()
        assertEquals("{a way=369, needs BREAK=10, needs ETHERWARP=10, needs null=12}", "$found")
    }

    private companion object {
        val PLANS = RoomPlans.read()
        const val DOOR = 69
        const val MIDDLE = 15
        const val FAR = 28
        const val LOWEST = 20
    }
}
