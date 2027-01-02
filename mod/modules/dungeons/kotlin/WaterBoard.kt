package dev.omega24.geode.module.dungeons

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.hud.Theme
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LeverBlock
import net.minecraft.world.phys.AABB

/** When to use each lever. The places and times are from Skyblocker (LGPL-3.0). */
class WaterBoard(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private class Label(val box: AABB, val text: String, val row: Int)

    private val places = Lever.entries.associateWith { world(it.x, it.y, it.z) }
    private val isDown = HashMap<Lever, Boolean>()
    private var plan: WaterPlan? = null
    private var labels = emptyList<Label>()

    override fun look() {
        if (plan == null) plan = read()
    }

    /** A lever may be used by somebody else too, so it goes by the levers and not by your clicks. */
    override fun tick() {
        for ((lever, at) in places) {
            val state = level.getBlockState(at)
            if (state.block !is LeverBlock) continue
            val now = state.getValue(LeverBlock.POWERED)
            if (isDown.put(lever, now) == !now && plan?.use(lever) == false) plan = null
        }
        labels = write(plan?.steps().orEmpty())
    }

    override fun serverTick() {
        plan?.serverTick()
    }

    private fun write(steps: List<WaterStep>): List<Label> {
        val above = HashMap<Lever, Int>()
        return steps.mapIndexed { i, step ->
            val box = AABB(places.getValue(step.lever))
            val row = above.merge(step.lever, 1, Int::plus) ?: 1
            Label(box, step.text(i + 1), row - 1)
        }
    }

    /** Null while water is in the board, and when it is not three doors that are shut. */
    private fun read(): WaterPlan? {
        val doors = (0..4).filter { !state(15, 57, 19 - it).isAir }.joinToString("")
        if (doors.length != 3 || hasWater()) return null
        val around = BlockPos.betweenClosed(world(14, 77, 26), world(16, 78, 27)).map { level.getBlockState(it).block }
        val kind = KINDS.indexOfFirst(around::containsAll)
        val times = TIMES["${kind + 1}"]?.get(doors) ?: return null
        val used = Lever.entries.filter { lever ->
            val from = lever.first.getOrNull(kind)
            from != null && level.getBlockState(room.place(ENTRANCE.offset(from))).block != lever.block
        }
        return WaterPlan(times, used)
    }

    private fun hasWater() = BlockPos
        .betweenClosed(world(6, 58, 26), world(24, 81, 26))
        .any { level.getBlockState(it).block == Blocks.WATER }

    override fun Brush.draw() {
        for ((i, label) in labels.withIndex()) {
            when (i) {
                0 -> now(label.box)
                1 -> if (label.box != labels[0].box) after(label.box)
            }
            label(label.text, label.box.top, if (i == 0) Theme.green else DIM, row = label.row)
        }
    }

    private companion object {
        val ENTRANCE = BlockPos(15, 78, 26)
        val TIMES by lazy { table<Map<String, Map<String, Map<String, List<Double>>>>>("water") }

        /** The two switches beside the place where the water comes in tell the four boards apart. */
        val KINDS = listOf(
            listOf(Blocks.GOLD_BLOCK, Blocks.TERRACOTTA),
            listOf(Blocks.EMERALD_BLOCK, Blocks.QUARTZ_BLOCK),
            listOf(Blocks.QUARTZ_BLOCK, Blocks.DIAMOND_BLOCK),
            listOf(Blocks.GOLD_BLOCK, Blocks.QUARTZ_BLOCK),
        )
    }
}
