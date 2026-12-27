package dev.omega24.geode.data

import it.unimi.dsi.fastutil.floats.FloatArrayList
import it.unimi.dsi.fastutil.ints.IntArrayList
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap
import it.unimi.dsi.fastutil.longs.LongArrayList
import it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import java.util.BitSet
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** What stands in a block, as one number made by [Cell]. */
fun interface Ground {
    fun at(x: Int, y: Int, z: Int): Int
}

/** The lower and the upper end of what stops you in a block, in sixteenths, and what else counts for a walker. */
object Cell {
    const val AIR = 0
    const val CLIMB = 1 shl 16
    const val WATER = 1 shl 17

    /** Never go in and never stand on it: lava, and blocks that are not loaded. */
    const val NEVER = 1 shl 18
    val FULL = solid(0.0, 1.0)

    fun solid(bottom: Double, top: Double) = ((bottom * 16).toInt() shl 8) or ceil(top * 16).toInt()

    fun top(cell: Int) = cell and 0xFF

    fun bottom(cell: Int) = cell shr 8 and 0xFF
}

/** A line on the ground. Without [reached] it ends at the place nearest to the goal. */
class Walk(val points: List<Vec3>, val length: Float, val reached: Boolean)

/** Finds a way on foot over blocks (A*): walk, step up, drop, jump over a gap, climb, swim. Only looks. */
class Steps(private val ground: Ground) {
    private val index = Long2IntOpenHashMap().apply { defaultReturnValue(-1) }
    private val places = LongArrayList()
    private val costs = FloatArrayList()
    private val before = IntArrayList()
    private val done = BitSet()
    private val open = LongHeapPriorityQueue()
    private var goal = BlockPos.ZERO

    /** From where your feet are to where they should be. [most] places are looked at. */
    fun find(from: BlockPos, to: BlockPos, most: Int = 40_000): Walk? {
        val start = settle(from) ?: return null
        val exact = settle(to, 1)
        goal = exact ?: to
        index.clear()
        places.clear()
        costs.clear()
        before.clear()
        done.clear()
        open.clear()
        add(start.x, start.y, start.z, 0f, -1)
        var best = 0
        var least = Float.MAX_VALUE
        var looked = 0
        while (!open.isEmpty && looked < most) {
            val spot = open.dequeueLong().toInt()
            if (done[spot]) continue
            done.set(spot)
            looked++
            val at = places.getLong(spot)
            val x = BlockPos.getX(at)
            val y = BlockPos.getY(at)
            val z = BlockPos.getZ(at)
            val wide = max(abs(x - goal.x), abs(z - goal.z))
            if (abs(y - goal.y) <= 1 && wide <= (if (exact == null) 1 else 0)) return walk(spot, true)
            val rest = rest(x, y, z)
            if (rest < least) {
                least = rest
                best = spot
            }
            spread(spot, x, y, z)
        }
        return walk(best, false)
    }

    /** The place to stand at [at]: there, on top of it, or below it when you are in the air. */
    private fun settle(at: BlockPos, down: Int = DROP): BlockPos? {
        if (stands(at.x, at.y, at.z)) return at
        if (stands(at.x, at.y + 1, at.z)) return at.above()
        return (1..down).firstOrNull { stands(at.x, at.y - it, at.z) }?.let(at::below)
    }

    /** How high above the lower end of this block your feet are when you stand in it; NaN when you cannot. */
    private fun floor(x: Int, y: Int, z: Int): Float {
        val cell = ground.at(x, y, z)
        val top = Cell.top(cell)
        if (cell and Cell.NEVER != 0 || top > HALF) return Float.NaN
        if (top > 0) return top / 16f
        val under = ground.at(x, y - 1, z)
        if (under and Cell.NEVER == 0 && Cell.top(under) >= HIGH) return Cell.top(under) / 16f - 1
        return if (cell and (Cell.WATER or Cell.CLIMB) != 0) 0f else Float.NaN
    }

    private fun stands(x: Int, y: Int, z: Int): Boolean {
        val floor = floor(x, y, z)
        return !floor.isNaN() && free(x, y + 1, z) && (floor < 0.2f || free(x, y + 2, z))
    }

    /** Room for your head. */
    private fun free(x: Int, y: Int, z: Int): Boolean {
        val cell = ground.at(x, y, z)
        return cell and Cell.NEVER == 0 && (Cell.top(cell) == 0 || Cell.bottom(cell) >= HIGH)
    }

    private fun clear(x: Int, y: Int, z: Int): Boolean {
        val cell = ground.at(x, y, z)
        return cell and Cell.NEVER == 0 && Cell.top(cell) == 0 && free(x, y + 1, z)
    }

    private fun spread(spot: Int, x: Int, y: Int, z: Int) {
        val cost = costs.getFloat(spot)
        val floor = floor(x, y, z)
        if (ground.at(x, y, z) and (Cell.WATER or Cell.CLIMB) != 0) {
            for (to in intArrayOf(y + 1, y - 1)) if (stands(x, to, z)) add(x, to, z, cost + CLIMB, spot)
        }
        val canJump = free(x, y + 2, z)
        for (dx in -1..1) {
            for (dz in -1..1) {
                if (dx == 0 && dz == 0) continue
                val slant = dx != 0 && dz != 0
                // Around a corner there must be room on both sides.
                if (slant && !(clear(x + dx, y, z) && clear(x, y, z + dz))) continue
                val length = if (slant) SLANT else 1f
                val toX = x + dx
                val toZ = z + dz
                if (stands(toX, y, toZ)) {
                    add(toX, y, toZ, cost + length, spot)
                } else if (clear(toX, y, toZ)) {
                    drop(toX, y, toZ, cost + length, spot)
                    if (canJump && !slant) leap(x, y, z, dx, dz, cost, spot)
                } else if (canJump && stands(toX, y + 1, toZ) && 1 + floor(toX, y + 1, toZ) - floor <= JUMP) {
                    add(toX, y + 1, toZ, cost + length + 1, spot)
                }
            }
        }
    }

    private fun drop(x: Int, y: Int, z: Int, cost: Float, spot: Int) {
        for (down in 1..DROP) {
            if (stands(x, y - down, z)) {
                return add(x, y - down, z, cost + down * FALL + (if (down > SAFE) RISKY else 0f), spot)
            }
            if (!clear(x, y - down, z)) return
        }
    }

    private fun leap(x: Int, y: Int, z: Int, dx: Int, dz: Int, cost: Float, spot: Int) {
        for (far in 2..LEAP) {
            val toX = x + dx * far
            val toZ = z + dz * far
            // The block before it, with the room that a jump needs.
            if (!clear(toX - dx, y, toZ - dz) || !free(toX - dx, y + 2, toZ - dz)) return
            val to = when {
                stands(toX, y, toZ) -> y
                far < LEAP && stands(toX, y + 1, toZ) -> y + 1
                stands(toX, y - 1, toZ) -> y - 1
                else -> continue
            }
            return add(toX, to, toZ, cost + far + LEAPING, spot)
        }
    }

    private fun add(x: Int, y: Int, z: Int, cost: Float, from: Int) {
        val at = BlockPos.asLong(x, y, z)
        val real = if (ground.at(x, y, z) and Cell.WATER != 0) cost + SWIM else cost
        var spot = index.get(at)
        if (spot < 0) {
            spot = places.size
            index.put(at, spot)
            places.add(at)
            costs.add(real)
            before.add(from)
        } else {
            if (done[spot] || real >= costs.getFloat(spot)) return
            costs.set(spot, real)
            before.set(spot, from)
        }
        val guess = real + rest(x, y, z) * PULL
        open.enqueue((guess.toRawBits().toLong() shl 32) or spot.toLong())
    }

    private fun rest(x: Int, y: Int, z: Int): Float {
        val dx = abs(x - goal.x)
        val dz = abs(z - goal.z)
        val up = goal.y - y
        return max(dx, dz) + min(dx, dz) * (SLANT - 1) + if (up > 0) up.toFloat() else -up * FALL
    }

    private fun walk(end: Int, reached: Boolean): Walk {
        val steps = generateSequence(end) { before.getInt(it).takeIf { from -> from >= 0 } }
            .map { BlockPos.of(places.getLong(it)) }
            .toList()
            .asReversed()
        val points = ArrayList<Vec3>()
        var at = 0
        points += middle(steps[0])
        while (at < steps.lastIndex) {
            var next = at + 1
            // Straight over open ground, not in the corners of the blocks.
            while (next < steps.lastIndex && next - at < STRAIGHT && isOpen(steps[at], steps[next + 1])) next++
            join(points, middle(steps[next]))
            at = next
        }
        return Walk(points, points.zipWithNext { a, b -> a.distanceTo(b).toFloat() }.sum(), reached)
    }

    private fun middle(at: BlockPos) = Vec3(at.x + 0.5, at.y + height(at.x, at.y, at.z), at.z + 0.5)

    private fun height(x: Int, y: Int, z: Int) = floor(x, y, z).let { if (it.isNaN()) 0.0 else it.toDouble() }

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

    private fun isOpen(from: BlockPos, to: BlockPos): Boolean {
        if (from.y != to.y) return false
        val dx = (to.x - from.x).toDouble()
        val dz = (to.z - from.z).toDouble()
        val length = sqrt(dx * dx + dz * dz)
        if (length == 0.0) return false
        val height = floor(from.x, from.y, from.z)
        val count = ceil(length * 3).toInt()
        for (i in 0..count) {
            for (side in doubleArrayOf(-0.3, 0.3)) {
                val x = Math.floor(from.x + 0.5 + dx * i / count - dz / length * side).toInt()
                val z = Math.floor(from.z + 0.5 + dz * i / count + dx / length * side).toInt()
                if (!stands(x, from.y, z) || abs(floor(x, from.y, z) - height) > 0.05f) return false
            }
        }
        return true
    }

    private companion object {
        /** Sixteenths: a slab, and the lowest block that counts as a full one, such as a chest. */
        const val HALF = 8
        const val HIGH = 13
        const val JUMP = 1.25f
        const val SLANT = 1.4142f

        /** You go down up to this far, and a way without such drops is better from [SAFE] on. */
        const val DROP = 40
        const val SAFE = 4
        const val RISKY = 4f
        const val FALL = 0.3f

        const val LEAP = 4
        const val LEAPING = 5f
        const val CLIMB = 2f
        const val SWIM = 1f

        /** Over 1: finds a way that is good instead of the best one, but looks at far fewer blocks. */
        const val PULL = 1.2f
        const val STRAIGHT = 24
    }
}
