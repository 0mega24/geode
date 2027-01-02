package dev.omega24.geode.module.dungeons

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.hud.Theme
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.monster.Silverfish
import net.minecraft.world.phys.Vec3

/** Where the silverfish has to slide. After Skyblocker (LGPL-3.0). */
class IcePath(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private var way = emptyList<Vec3>()
    private var last: IceSlide? = null

    override fun look() {
        val now = slide()
        if (now == last) return
        last = now
        way = now?.way().orEmpty().map { Vec3.atBottomCenterOf(world(WEST - it.column, FLOOR, NORTH - it.row)) }
    }

    /** Null when the fish is not there: dead, or out at the gate. */
    private fun slide(): IceSlide? {
        val all = level.getEntitiesOfClass(Silverfish::class.java, space(FLOOR - 1, FLOOR + 1))
        val fish = all.firstOrNull { it.isAlive } ?: return null
        val own = room.own(fish.blockPosition())
        val start = IcePlace(NORTH - own.z, WEST - own.x)
        if (!start.isOnIce) return null
        val size = IcePlace.SIZE
        return IceSlide(List(size * size) { !state(WEST - it % size, FLOOR, NORTH - it / size).isAir }, start)
    }

    override fun Brush.draw() {
        if (way.size < 2) return
        way(way[0], way, 1)
        label("1", way[1].add(0.0, 1.0, 0.0), Theme.green)
        way.getOrNull(2)?.let { label("2", it.add(0.0, 1.0, 0.0), DIM) }
    }

    private companion object {
        const val WEST = 23
        const val NORTH = 24
        const val FLOOR = 67
    }
}

data class IcePlace(val row: Int, val column: Int) {
    val isOnIce get() = row in 0 until SIZE && column in 0 until SIZE
    val isOut get() = row == 0 && column in GATE

    companion object {
        const val SIZE = 17
        private val GATE = 7..9
    }
}

/** It slides until something stops it. [walls] is row after row, from that of the gate on. */
data class IceSlide(private val walls: List<Boolean>, private val start: IcePlace) {
    /** The fewest pushes to the gate, with the start as the first place; empty when there is no way. */
    fun way(): List<IcePlace> {
        val from = HashMap<IcePlace, IcePlace?>()
        from[start] = null
        val open = ArrayDeque(listOf(start))
        while (open.isNotEmpty()) {
            val at = open.removeFirst()
            if (at.isOut) return generateSequence(at) { from[it] }.toList().reversed()
            for ((down, right) in WAYS) {
                val end = generateSequence(at) { IcePlace(it.row + down, it.column + right).takeIf(::isFree) }.last()
                if (end in from) continue
                from[end] = at
                open += end
            }
        }
        return emptyList()
    }

    private fun isFree(at: IcePlace) = at.isOnIce && !walls[at.row * IcePlace.SIZE + at.column]

    private companion object {
        val WAYS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    }
}
