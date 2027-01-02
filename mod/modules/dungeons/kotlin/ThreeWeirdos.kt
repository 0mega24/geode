package dev.omega24.geode.module.dungeons

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.AABB

/**
 * The chest of the one whose words can only be true for the reward. The words are from Odin (BSD-3-Clause), the places
 * from Skyblocker (LGPL-3.0).
 */
class ThreeWeirdos(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private val places = listOf(BlockPos(13, 69, 24), BlockPos(15, 69, 25), BlockPos(17, 69, 24))
    private var chest: BlockPos? = null

    override fun heard(line: String) {
        val name = right(line) ?: return
        chest = places.firstOrNull { isCalled(room.place(it), name) }?.let { room.place(it.east()) } ?: chest
    }

    private fun isCalled(at: BlockPos, name: String) =
        level.getEntitiesOfClass(ArmorStand::class.java, AABB(at)) { it.name.string.plain == name }.isNotEmpty()

    override fun used(at: BlockPos) {
        if (at == chest) chest = null
    }

    override fun Brush.draw() {
        chest?.let { now(AABB(it), "Click") }
    }

    companion object {
        private val RIGHT by HypixelValues.pattern("puzzles.weirdo_right")

        /** Who said it, when that is the one with the reward. */
        fun right(line: String): String? = RIGHT.find(line)?.groupValues?.get(1)
    }
}
