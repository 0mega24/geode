package dev.omega24.geode.data

import dev.omega24.geode.data.Footing.Companion.CLIMB
import dev.omega24.geode.data.Footing.Companion.JUMP
import dev.omega24.geode.data.Footing.Companion.LEAPING
import dev.omega24.geode.data.Footing.Companion.SAFE
import dev.omega24.geode.data.Footing.Companion.STEP
import dev.omega24.geode.data.Footing.Companion.SWIM
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** Makes a line over the ground from the places of a walk. */
internal class PathLine(private val footing: Footing) {
    /**
     * The line over places that lie side by side: straight to the farthest one that you can go straight to, at any
     * angle, when that is no more work than the way over the places.
     */
    fun over(places: List<BlockPos>): List<Vec3> {
        val points = arrayListOf(middle(places[0]))
        val work = places.zipWithNext(::work).runningFold(0f, Float::plus)
        var at = 0
        while (at < places.lastIndex) {
            val far = minOf(places.lastIndex, at + STRAIGHT)
            val straight = (far downTo at + 1).firstNotNullOfOrNull { to ->
                straight(places[at], places[to], work[to] - work[at])?.let { to to it }
            }
            if (straight != null) points += straight.second else join(points, middle(places[at + 1]))
            at = straight?.first ?: (at + 1)
        }
        return points
    }

    /** What it costs to go from one place to the one beside it, as the search counts it. */
    private fun work(from: BlockPos, to: BlockPos): Float {
        val wide = middle(from).subtract(middle(to)).horizontalDistance().toFloat()
        val rise = (middle(to).y - middle(from).y).toFloat()
        val extra = when {
            wide == 0f -> CLIMB
            wide >= 2 -> LEAPING
            else -> 0f
        }
        return wide + footing.climb(rise, footing.isStairs(to.x, from.y, to.z)) + extra +
            if (footing.isWater(to.x, to.y, to.z)) SWIM else 0f
    }

    private fun middle(at: BlockPos) = Vec3(at.x + 0.5, at.y + height(at.x, at.y, at.z), at.z + 0.5)

    private fun height(x: Int, y: Int, z: Int) = footing.floor(x, y, z).let { if (it.isNaN()) 0.0 else it.toDouble() }

    /** At a step the line goes up or down in front of the edge, so it is never inside a block. */
    private fun join(points: MutableList<Vec3>, to: Vec3) {
        val from = points.last()
        val wide = from.subtract(to).horizontalDistance()
        if (abs(from.y - to.y) > 0.05 && wide in 0.5..1.5) {
            val share = if (to.y > from.y) 0.4 else 0.6
            val edge = from.lerp(to, share)
            points += Vec3(edge.x, from.y, edge.z)
            points += Vec3(edge.x, to.y, edge.z)
        }
        points += to
    }

    /** The points after [from] when you can go straight to [to] with no more than this [work]; else null. */
    private fun straight(from: BlockPos, to: BlockPos, work: Float): List<Vec3>? {
        val start = middle(from)
        val end = middle(to)
        val way = end.subtract(start).multiply(1.0, 0.0, 1.0)
        val length = way.length()
        if (length == 0.0) return null
        val aside = Vec3(-way.z, 0.0, way.x).scale(WIDE / length)
        val floor = follow(start, way, work) ?: return null
        if (abs(floor.last().y - end.y) > 0.05) return null
        // You are not as thin as a line.
        val beside = listOf(start.add(aside), start.subtract(aside))
        if (beside.any { follow(it, way, Float.MAX_VALUE) == null }) return null
        return ArrayList<Vec3>().also { tighten(floor, 0, floor.lastIndex, it) }
    }

    /** The floor below a straight way, two points for each block; null where you cannot go on or it costs over [most]. */
    private fun follow(from: Vec3, way: Vec3, most: Float): List<Vec3>? {
        val floor = arrayListOf(from)
        val length = way.length()
        var at = BlockPos.containing(from.add(0.0, 0.01, 0.0))
        var height = from.y
        var work = length.toFloat()
        var gone = 0.0
        while (true) {
            val nextX = border(from.x, way.x, at.x)
            val nextZ = border(from.z, way.z, at.z)
            val next = min(1.0, min(nextX, nextZ))
            if (footing.isWater(at.x, at.y, at.z)) work += ((next - gone) * length).toFloat() * SWIM
            if (next >= 1.0) {
                floor += from.add(way).with(Direction.Axis.Y, height)
                return floor.takeIf { work <= most + 0.01f }
            }
            val to = if (nextX <= nextZ) at.offset(way.x.sign.toInt(), 0, 0) else at.offset(0, 0, way.z.sign.toInt())
            val there = onward(at, height, to) ?: return null
            val rise = (middle(there).y - height).toFloat()
            work += footing.climb(rise, footing.isStairs(to.x, to.y, to.z))
            if (work > most + 0.01f) return null
            val edge = (next - (if (abs(rise) > STEP) EDGE * rise.sign / length else 0.0)).coerceIn(gone, 1.0)
            val corner = from.add(way.scale(edge))
            floor += corner.with(Direction.Axis.Y, height)
            height += rise
            floor += corner.with(Direction.Axis.Y, height)
            gone = next
            at = there
        }
    }

    /** Where you stand in the next block, [to], after a step, a jump or a small drop; null when it stops you. */
    private fun onward(from: BlockPos, height: Double, to: BlockPos): BlockPos? {
        val highest = if (footing.free(from.x, from.y + 2, from.z)) JUMP else STEP
        for (y in Mth.floor(height + highest) downTo to.y - SAFE) {
            if (footing.stands(to.x, y, to.z)) {
                return BlockPos(to.x, y, to.z).takeIf { y + footing.floor(to.x, y, to.z) - height <= highest + 0.01 }
            }
            if (y <= to.y && !footing.clear(to.x, y, to.z)) return null
        }
        return null
    }

    /** At which share of the way it leaves this block. */
    private fun border(from: Double, way: Double, block: Int) = when {
        way > 0 -> (block + 1 - from) / way
        way < 0 -> (block - from) / way
        else -> Double.MAX_VALUE
    }

    /** As few points as the line needs to be never in the floor and never more than a step above it. */
    private fun tighten(floor: List<Vec3>, from: Int, to: Int, points: MutableList<Vec3>) {
        val start = floor[from]
        val end = floor[to]
        val length = start.subtract(end).horizontalDistance()

        fun over(i: Int): Double {
            val share = if (length < 1e-6) 0.0 else start.subtract(floor[i]).horizontalDistance() / length
            return Mth.lerp(share, start.y, end.y) - floor[i].y
        }
        val low = (from + 1..<to).minByOrNull(::over)
        val high = (from + 1..<to).maxByOrNull(::over)
        val bend = low?.takeIf { over(it) < -0.02 } ?: high?.takeIf { over(it) > STEP }
        if (bend == null) {
            points += end
            return
        }
        tighten(floor, from, bend, points)
        tighten(floor, bend, to, points)
    }

    private companion object {
        const val STRAIGHT = 64

        /** Half of your width. */
        const val WIDE = 0.3

        /** So far beside the edge of a block the line goes up or down, so it is never inside of it. */
        const val EDGE = 0.1
    }
}
