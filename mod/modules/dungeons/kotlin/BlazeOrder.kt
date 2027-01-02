package dev.omega24.geode.module.dungeons

import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readCount
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.game.Mobs
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand

/**
 * Blazes in the order of their health: the strongest first when they are under the door that you come in at, and last
 * when they are over it. From Skyblocker (LGPL-3.0).
 */
class BlazeOrder(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private var order = emptyList<LivingEntity>()

    override fun look() {
        val all = level
            .getEntitiesOfClass(ArmorStand::class.java, space(0, HIGHEST))
            .mapNotNull { stand -> health(stand.name.string.plain)?.let { it to stand } }
            .sortedBy { (health, stand) -> if (stand.y < DOOR) -health else health }
        order = all.mapNotNull { (_, stand) -> Mobs.under(stand) }.filter { it.isAlive }.take(2)
    }

    override fun Brush.draw() {
        order.getOrNull(0)?.takeIf { it.isAlive }?.let { now(it.boundingBox, "1") }
        order.getOrNull(1)?.takeIf { it.isAlive }?.let { after(it.boundingBox, "2") }
    }

    companion object {
        private val TEXT by HypixelValues.pattern("puzzles.blaze")
        private const val DOOR = 69
        private const val HIGHEST = 200

        /** All of it, also when the blaze has lost some. */
        fun health(text: String): Long? = TEXT.find(text)?.let { readCount(it.groupValues[1]) }
    }
}
