package dev.omega24.geode

import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.game.NearBlock
import dev.omega24.geode.game.RoomCell
import dev.omega24.geode.game.RoomPlan
import dev.omega24.geode.game.RoomPlans
import dev.omega24.geode.game.RoomTurn
import net.minecraft.core.BlockPos
import org.junit.jupiter.api.TestFactory

/** The wrong room or the wrong turn puts each of its marks into a wall. */
class DungeonRoomTest {
    private companion object {
        val PLANS = RoomPlans.read()
        val CELL = RoomCell(2, 2)

        /** One of each shape, and how many cells it has. */
        val SHAPES = mapOf(
            "andesite-2" to 1,
            "archway-3" to 2,
            "catwalk-6" to 3,
            "altar-6" to 3,
            "waterfall-8" to 4,
            "atlas-6" to 4,
            "water-puzzle" to 1,
            "trap-hard-4" to 1,
            "midas-0" to 1,
        )
    }

    private fun placed(id: String, turn: RoomTurn) =
        PLANS.named(id).let { DungeonRoom.at(it, turn, it.cells.first(), CELL) }

    /** What the room is found to be when you come in by a door of each of its cells. */
    private fun RoomPlans.findFromEach(room: DungeonRoom) = room.plan.cells.map { own ->
        val feet = room.place(BlockPos(own.x * RoomCell.STEP + 15, 69, own.z * RoomCell.STEP + 3))
        val cell = RoomCell.of(feet.x, feet.z)
        val near = BlockPos
            .betweenClosed(feet.offset(-7, -7, -7), feet.offset(7, 7, 7))
            .map { NearBlock(it.immutable(), room.block(it)) }
            .filter { it.kind != RoomPlan.NONE && RoomCell.of(it.pos.x, it.pos.z) == cell }
        find(cell, near)
    }

    private val turned = SHAPES.keys.flatMap { id -> RoomTurn.entries.map { id to it } }

    @TestFactory
    fun `each shape is found in each turn, from each of its cells`() =
        each(turned, { (id, turn) -> "$id $turn" }) { (id, turn) ->
            val room = placed(id, turn)
            val found = PLANS.findFromEach(room)
            if (found == List(SHAPES.getValue(id)) { room }) null else "found $found instead of $room"
        }

    @TestFactory
    fun `a room that nobody knows is no room`() = each(SHAPES.keys) { id ->
        val room = placed(id, RoomTurn.NE)
        PLANS
            .without(id)
            .findFromEach(room)
            .firstNotNullOfOrNull { it }
            ?.let { "taken for ${it.id}" }
    }

    /** What `relativeToActual` of Skyblocker gives for 3, 70, 5 in a room of one cell. */
    @TestFactory
    fun `a place of the room lands where Skyblocker has it, and comes back`() = table(
        RoomTurn.NW gives BlockPos(-133, 70, -131),
        RoomTurn.NE gives BlockPos(-111, 70, -133),
        RoomTurn.SW gives BlockPos(-131, 70, -109),
        RoomTurn.SE gives BlockPos(-109, 70, -111),
    ) { turn ->
        val room = placed("andesite-2", turn)
        room.place(BlockPos(3, 70, 5)).takeIf { room.own(it) == BlockPos(3, 70, 5) }
    }

    @TestFactory
    fun `a cell ends at the line of its doors`() = table(
        Case("first block of the dungeon", -200, RoomCell(0, 0) to false),
        Case("last block of a cell", -170, RoomCell(0, 0) to false),
        Case("the line between two", -169, RoomCell(0, 0) to true),
        Case("first block of the next", -168, RoomCell(1, 1) to false),
    ) { RoomCell.of(it, it) to RoomCell.isBetween(it, it) }
}
