package dev.omega24.geode.module.dungeons

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3

/**
 * The way over each of the three floors; clear ice would hide it, so it lies over all. The places and the search are
 * from Skyblocker (LGPL-3.0).
 */
class IceFill(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private inner class Floor(private val x: Int, private val y: Int, private val z: Int, private val size: Int) {
        private var walls: List<Boolean>? = null
        private var ice = emptyList<BlockPos>()
        var way = emptyList<Vec3>()
            private set

        /** The first one of the way that is still ice: what you walked over is packed. */
        var next = 0
            private set
        val isOpen get() = next < way.size

        fun look() {
            val places = List(size * size) { world(x - it % size, y, z - it / size) }
            if (places.any { level.getBlockState(it.below()).isAir }) return
            val now = places.map { !level.getBlockState(it).isAir }
            if (now != walls) {
                walls = now
                solve(now, places)
            }
            next = ice.indexOfFirst { level.getBlockState(it).block == Blocks.ICE }.let { if (it < 0) ice.size else it }
        }

        private fun solve(now: List<Boolean>, places: List<BlockPos>) = beside({ IceFloor(now, size).way() }) { found ->
            if (now !== walls) return@beside
            ice = found.orEmpty().map { places[it].below() }
            way = found.orEmpty().map { Vec3.atBottomCenterOf(places[it]) }
        }
    }

    private val floors = listOf(Floor(16, 70, 9, 3), Floor(17, 71, 16, 5), Floor(18, 72, 25, 7))

    override fun look() = floors.forEach(Floor::look)

    override fun Brush.draw() {
        val floor = floors.firstOrNull { it.isOpen } ?: return
        way(floor.way[(floor.next - 1).coerceAtLeast(0)], floor.way, floor.next, through = true)
    }
}

/** [size] rows from the far one on. You come in at the middle of the last row and leave at that of the first. */
class IceFloor(walls: List<Boolean>, private val size: Int) {
    private val seen = walls.toBooleanArray()
    private val way = ArrayList<Int>()
    private var left = walls.count { !it }
    private var tries = 0

    /** Over each free place once; empty when there is none. */
    fun way(): List<Int> = if (go(size * size - 1 - size / 2)) way else emptyList()

    private fun go(at: Int): Boolean {
        if (seen[at] || ++tries > MOST) return false
        seen[at] = true
        way += at
        left--
        if (left == 0 && at == size / 2) return true
        if (around(at).any(::go)) return true
        seen[at] = false
        way.removeLast()
        left++
        return false
    }

    private fun around(at: Int) = listOfNotNull(
        (at + size).takeIf { it < size * size },
        (at - size).takeIf { it >= 0 },
        (at + 1).takeIf { it % size > 0 },
        (at - 1).takeIf { at % size > 0 },
    )

    private companion object {
        /** A floor that nobody can fill would take years. */
        const val MOST = 20_000_000
    }
}
