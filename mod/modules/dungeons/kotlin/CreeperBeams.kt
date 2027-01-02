package dev.omega24.geode.module.dungeons

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.hud.Theme
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/**
 * Two lanterns whose beam goes through the creeper. After Skyblocker (LGPL-3.0); that the one under it belongs to the
 * one [above] is from Odin (BSD-3-Clause).
 */
class CreeperBeams(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private class Beam(val from: BlockPos, val to: BlockPos) {
        val ends = listOf(AABB(from), AABB(to))
    }

    private val base = world(15, 74, 15)
    private val above = world(15, 84, 13)
    private var all = emptyList<Beam>()
    private var open = emptyList<Beam>()
    private var isLooking = false

    override fun look() {
        open = if (isLantern(base)) all.filterNot { isHit(it.from) && isHit(it.to) } else emptyList()
        if (all.isNotEmpty() || isLooking || !isLantern(base) || !isLoaded) return
        isLooking = true
        beside(::pairs) { found ->
            all = found.orEmpty().map { (from, to) -> Beam(from, to) }
            isLooking = false
        }
    }

    private fun pairs(): List<Pair<BlockPos, BlockPos>> {
        val all = lanterns()
        val found = Beams.pairs(all - setOf(base, above), Vec3.atBottomCenterOf(base).add(0.0, MIDDLE, 0.0))
        return if (above in all) found + (base to above) else found
    }

    private fun lanterns() = BlockPos
        .betweenClosed(world(0, LOW, 0), world(LAST, HIGH, LAST))
        .map { it.immutable() }
        .filter(::isLantern)

    /** One that is hit is prismarine, and one of them is so from the start. */
    private fun isLantern(at: BlockPos) = isHit(at) || level.getBlockState(at).block == Blocks.SEA_LANTERN

    private fun isHit(at: BlockPos) = level.getBlockState(at).block == Blocks.PRISMARINE

    override fun Brush.draw() {
        open.getOrNull(1)?.let { beam ->
            beam.ends.forEach { after(it, "2") }
            line(beam.ends[0].center, beam.ends[1].center, DIM)
        }
        open.getOrNull(0)?.let { beam ->
            beam.ends.forEach { now(it, "1") }
            line(beam.ends[0].center, beam.ends[1].center, Theme.green, width = 4f)
        }
    }

    private companion object {
        const val LOW = 68
        const val HIGH = 86

        /** The middle of the creeper over the bottom of the lantern that it stands on. */
        const val MIDDLE = 1.75
    }
}

object Beams {
    /** The nearest to the middle of the [creeper] first, and no lantern twice. */
    fun pairs(lanterns: List<BlockPos>, creeper: Vec3): List<Pair<BlockPos, BlockPos>> {
        val used = HashSet<BlockPos>()
        return lanterns
            .flatMapIndexed { i, from -> lanterns.drop(i + 1).map { from to it } }
            .associateWith { (from, to) -> distance(creeper, Vec3.atCenterOf(from), Vec3.atCenterOf(to)) }
            .filterValues { it < THROUGH }
            .entries
            .sortedBy { it.value }
            .map { it.key }
            .filter { (from, to) -> (from !in used && to !in used).also { if (it) used += listOf(from, to) } }
    }

    private fun distance(point: Vec3, from: Vec3, to: Vec3): Double {
        val way = to.subtract(from)
        return point.subtract(from).cross(way).length() / way.length()
    }

    /** All that count are nearer than 1.9 blocks, those that do not are 2.9 and more away. */
    private const val THROUGH = 2.0
}
