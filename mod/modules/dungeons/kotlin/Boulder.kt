package dev.omega24.geode.module.dungeons

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB

/**
 * The boxes to push, by the button that you press for each. You see them through the other boxes. From Odin
 * (BSD-3-Clause).
 */
class Boulder(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private class Push(val button: BlockPos, val side: AABB)

    /** Null until the boxes are there. */
    private var pushes: List<Push>? = null

    override fun look() {
        if (pushes != null) return
        val places = ROWS.flatMap { z -> COLUMNS.map { x -> state(x, 66, z) } }
        pushes = KNOWN[places.joinToString("") { if (it.isAir) "0" else "1" }]?.map { (x, z, buttonX, buttonZ) ->
            Push(world(buttonX, 65, buttonZ), AABB(world(x, 65, z)))
        }
    }

    override fun used(at: BlockPos) {
        pushes = pushes?.filter { it.button != at }
    }

    override fun Brush.draw() {
        val next = pushes ?: return
        next.getOrNull(0)?.let { now(it.side, "1", through = true) }
        next.getOrNull(1)?.let { after(it.side, "2", through = true) }
    }

    private companion object {
        val ROWS = 24 downTo 9 step 3
        val COLUMNS = 24 downTo 6 step 3
        val KNOWN by lazy { table<Map<String, List<List<Int>>>>("boulder") }
    }
}
