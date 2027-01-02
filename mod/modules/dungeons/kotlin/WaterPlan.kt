package dev.omega24.geode.module.dungeons

import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import java.util.Locale

/**
 * The levers of the water board and where each is. [first] is a place, for each of the four boards, where its [block]
 * stands while it was not used, counted from where the water comes in. From Skyblocker (LGPL-3.0).
 */
enum class Lever(val block: Block, val x: Int, val y: Int, val z: Int, val first: List<BlockPos?>) {
    COAL(Blocks.COAL_BLOCK, 20, 61, 10, listOf(BlockPos(0, -2, 0), BlockPos(2, -1, 1), null, BlockPos(5, -1, 0))),
    GOLD(
        Blocks.GOLD_BLOCK,
        20,
        61,
        15,
        listOf(BlockPos(1, -1, 0), BlockPos(3, -2, 0), BlockPos(-4, -1, 1), BlockPos(1, 0, 0)),
    ),
    QUARTZ(
        Blocks.QUARTZ_BLOCK,
        20,
        61,
        20,
        listOf(BlockPos(1, -4, 1), BlockPos(-1, 0, 0), BlockPos(1, 0, 0), BlockPos(-1, 0, 1)),
    ),
    DIAMOND(
        Blocks.DIAMOND_BLOCK,
        10,
        61,
        20,
        listOf(BlockPos(0, -5, 1), BlockPos(-2, -1, 0), BlockPos(-1, 0, 1), BlockPos(-3, -4, 1)),
    ),
    EMERALD(
        Blocks.EMERALD_BLOCK,
        10,
        61,
        15,
        listOf(BlockPos(-1, -10, 1), BlockPos(1, 0, 1), BlockPos(-6, 0, 0), BlockPos(1, -4, 0)),
    ),
    TERRACOTTA(
        Blocks.TERRACOTTA,
        10,
        61,
        10,
        listOf(BlockPos(-1, -1, 1), BlockPos(0, -3, 1), null, BlockPos(-4, -5, 1)),
    ),
    WATER(Blocks.LAVA, 15, 60, 5, emptyList()),
}

/** [wait] is in seconds from now, or from the water while that does not run yet. */
data class WaterStep(val lever: Lever, val wait: Double) {
    fun text(number: Int) = when {
        wait > 0 -> "$number  %.1fs".format(Locale.ROOT, wait)
        number == 1 -> "Click"
        else -> "$number"
    }
}

/**
 * The levers in their order. [times] are seconds from the water on, by the name of the lever, and 0 is before it. A
 * lever in [used] is not as it was at the start, and has to be put back.
 */
class WaterPlan(times: Map<String, List<Double>>, used: List<Lever>) {
    private val left = Lever.entries.associateWith { ArrayList(times[it.name.lowercase()].orEmpty()) }
    private var ticks = 0
    private var isRunning = false

    init {
        used.forEach(::turn)
    }

    fun serverTick() {
        if (isRunning) ticks++
    }

    /** False when the water is turned off again: then the plan is over. */
    fun use(lever: Lever): Boolean {
        if (lever == Lever.WATER) {
            if (isRunning) return false
            isRunning = true
            left.getValue(lever).clear()
        } else if (isRunning) {
            left.getValue(lever).removeFirstOrNull()
        } else {
            turn(lever)
        }
        return true
    }

    /** Before the water a lever that should not be used has to go back. */
    private fun turn(lever: Lever) {
        val times = left.getValue(lever)
        if (times.firstOrNull() == 0.0) times.removeFirst() else times.add(0, 0.0)
    }

    fun steps(): List<WaterStep> = left
        .flatMap { (lever, times) -> times.map { lever to it } }
        .sortedWith(compareBy({ it.second }, { it.first == Lever.WATER }, { it.first }))
        .map { (lever, time) -> WaterStep(lever, (time - ticks / TICKS).coerceAtLeast(0.0)) }

    private companion object {
        const val TICKS = 20.0
    }
}
