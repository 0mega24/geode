package dev.omega24.geode.game

import net.minecraft.core.BlockPos

/**
 * How a room is turned: the corner of the world in which the corner of its stored form lies. The directions are those
 * of Skyblocker (LGPL-3.0), so its places fit. [alongX] and [alongZ] are where one block along the stored room leads.
 */
enum class RoomTurn(private val alongX: Int, private val alongZ: Int) {
    NW(1, 0),
    NE(0, 1),
    SW(0, -1),
    SE(-1, 0),
    ;

    fun worldX(x: Int, z: Int) = x * alongX - z * alongZ

    fun worldZ(x: Int, z: Int) = x * alongZ + z * alongX

    fun roomX(x: Int, z: Int) = x * alongX + z * alongZ

    fun roomZ(x: Int, z: Int) = z * alongX - x * alongZ
}

/** One of the 6 x 6 squares of a dungeon. A room is one to four of them, and [west] and [north] are its first block. */
data class RoomCell(val x: Int, val z: Int) {
    val west get() = START + x * STEP
    val north get() = START + z * STEP
    val isInside get() = x in 0 until COUNT && z in 0 until COUNT

    companion object {
        /** From one cell to the next: [SIZE] blocks, and the line between them where the doors are. */
        const val STEP = 32
        const val SIZE = 31
        private const val START = -200
        private const val COUNT = 6

        fun of(x: Int, z: Int) = RoomCell(Math.floorDiv(x - START, STEP), Math.floorDiv(z - START, STEP))

        fun isBetween(x: Int, z: Int) =
            Math.floorMod(x - START, STEP) == SIZE || Math.floorMod(z - START, STEP) == SIZE
    }
}

/** A room of the dungeon that you are in. Its own places are those of Skyblocker, whatever way it is turned. */
data class DungeonRoom(val plan: RoomPlan, val turn: RoomTurn, val cornerX: Int, val cornerZ: Int) {
    /** As the file of Skyblocker is called, such as `atlas-6`. SecretRoutes has the same with capitals. */
    val id get() = plan.id
    val cells: Set<RoomCell> by lazy {
        plan.cells.mapTo(HashSet()) { (x, z) ->
            val middle = place(BlockPos(x * RoomCell.STEP + MIDDLE, 0, z * RoomCell.STEP + MIDDLE))
            RoomCell.of(middle.x, middle.z)
        }
    }

    /** From a place of the stored room to the world. */
    fun place(own: BlockPos) =
        BlockPos(cornerX + turn.worldX(own.x, own.z), own.y, cornerZ + turn.worldZ(own.x, own.z))

    /** From the world to a place of the stored room. */
    fun own(place: BlockPos): BlockPos {
        val x = place.x - cornerX
        val z = place.z - cornerZ
        return BlockPos(turn.roomX(x, z), place.y, turn.roomZ(x, z))
    }

    /** What the stored room has there, as its place in [RoomPlans.KINDS] from 1 on. */
    fun block(place: BlockPos) = own(place).let { plan.block(it.x, it.y, it.z) }

    companion object {
        private const val MIDDLE = RoomCell.SIZE / 2

        /** The room that has its cell [own] at [cell] of the dungeon. */
        fun at(plan: RoomPlan, turn: RoomTurn, own: RoomCell, cell: RoomCell): DungeonRoom {
            val x = own.x * RoomCell.STEP + MIDDLE
            val z = own.z * RoomCell.STEP + MIDDLE
            val cornerX = cell.west + MIDDLE - turn.worldX(x, z)
            return DungeonRoom(plan, turn, cornerX, cell.north + MIDDLE - turn.worldZ(x, z))
        }
    }
}
