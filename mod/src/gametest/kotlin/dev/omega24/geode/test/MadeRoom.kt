package dev.omega24.geode.test

import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.game.RoomCell
import dev.omega24.geode.game.RoomPlan
import dev.omega24.geode.game.RoomPlans
import dev.omega24.geode.game.RoomTurn
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.Block

/** A room of the Catacombs in the world of a test, from its stored form: walls and floor, not what stands in it. */
class MadeRoom(private val world: TestSingleplayerContext, id: String, turn: RoomTurn, cell: RoomCell) {
    val room = PLANS.named(id).let { DungeonRoom.at(it, turn, it.cells.first(), cell) }

    fun build() = world.server.runOnServer<RuntimeException> { server ->
        for (own in room.plan.cells) {
            val start = BlockPos(own.x * RoomCell.STEP, 0, own.z * RoomCell.STEP)
            val end = start.offset(RoomCell.STEP - 1, HIGHEST, RoomCell.STEP - 1)
            for (pos in BlockPos.betweenClosed(start, end)) {
                val kind = room.plan.block(pos.x, pos.y, pos.z)
                if (kind == RoomPlan.NONE) continue
                val name = Identifier.withDefaultNamespace(RoomPlans.KINDS[kind - 1])
                val block = BuiltInRegistries.BLOCK.getValue(name)
                server.overworld().setBlock(room.place(pos), block.defaultBlockState(), Block.UPDATE_CLIENTS)
            }
        }
    }

    /** Puts you on this place of the room, with your eyes on that one. */
    fun stand(at: BlockPos, look: BlockPos) {
        val (x, y, z) = room.place(at).middle
        val (toX, toY, toZ) = room.place(look).middle
        world.server.runCommand("execute as @p run tp @s $x ${y - 0.5} $z facing $toX $toY $toZ")
    }

    private val BlockPos.middle get() = listOf(x + 0.5, y + 0.5, z + 0.5)

    private companion object {
        val PLANS = RoomPlans.read()
        const val HIGHEST = 160
    }
}
