package dev.omega24.geode.data

import it.unimi.dsi.fastutil.floats.FloatArrayList
import it.unimi.dsi.fastutil.ints.IntArrayList
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap
import it.unimi.dsi.fastutil.longs.LongArrayList
import it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import java.util.BitSet
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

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

    /** You walk up without a jump. */
    const val STAIRS = 1 shl 19
    val FULL = solid(0.0, 1.0)

    fun solid(bottom: Double, top: Double) = ((bottom * 16).toInt() shl 8) or ceil(top * 16).toInt()

    fun top(cell: Int) = cell and 0xFF

    fun bottom(cell: Int) = cell shr 8 and 0xFF
}

/** A line on the ground over these [places]. Without [reached] it ends at the place nearest to the goal. */
class Walk(val places: List<BlockPos>, val points: List<Vec3>, val reached: Boolean) {
    val length = points.zipWithNext { a, b -> a.distanceTo(b) }.sum().toFloat()
}

/** Finds a way on foot over blocks (A*): walk, step up, drop, jump over a gap, climb, swim. Only looks. */
class Pathfinder(private val ground: Ground) {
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
        // From there on you stand in the block above it.
        if (cell and Cell.NEVER != 0 || top >= HIGH) return Float.NaN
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

    /** Room to go through beside a corner, when your feet are at [height]: free, or so low that you walk over it. */
    private fun passes(x: Int, y: Int, z: Int, height: Float): Boolean {
        val cell = ground.at(x, y, z)
        return cell and Cell.NEVER == 0 && Cell.top(cell) / 16f <= height + STEP && free(x, y + 1, z) &&
            (Cell.top(cell) == 0 || free(x, y + 2, z))
    }

    /** What going up or down costs. Up to [STEP], and on stairs, you just walk; higher is a jump. */
    private fun climb(rise: Float, isStairs: Boolean = false) = when {
        rise <= 0 -> -rise * FALL
        rise <= STEP || isStairs -> rise
        else -> rise * JUMPING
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
                if (slant && !(passes(x + dx, y, z, floor) && passes(x, y, z + dz, floor))) continue
                val length = if (slant) SLANT else 1f
                val toX = x + dx
                val toZ = z + dz
                val highest = if (canJump) JUMP else STEP
                if (stands(toX, y, toZ)) {
                    val rise = floor(toX, y, toZ) - floor
                    if (rise <= highest) add(toX, y, toZ, cost + length + climb(rise), spot)
                } else if (clear(toX, y, toZ)) {
                    drop(toX, y, toZ, cost + length, spot)
                    if (canJump && !slant) leap(x, y, z, dx, dz, cost, spot)
                } else if (stands(toX, y + 1, toZ)) {
                    val rise = 1 + floor(toX, y + 1, toZ) - floor
                    val isStairs = ground.at(toX, y, toZ) and Cell.STAIRS != 0
                    if (rise <= highest) add(toX, y + 1, toZ, cost + length + climb(rise, isStairs), spot)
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
        return Walk(steps, line(steps), reached)
    }

    /** The line over places that lie side by side: straight to the farthest one that you can walk straight to. */
    fun line(places: List<BlockPos>): List<Vec3> {
        val points = arrayListOf(middle(places[0]))
        var at = 0
        while (at < places.lastIndex) {
            val far = minOf(places.lastIndex, at + STRAIGHT)
            val straight = (far downTo at + 1).firstNotNullOfOrNull { to ->
                straight(places[at], places[to])?.let { to to it }
            }
            if (straight != null) points += straight.second else join(points, middle(places[at + 1]))
            at = straight?.first ?: (at + 1)
        }
        return points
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

    /** The points after [from] when you can walk straight to [to] without a jump; else null. */
    private fun straight(from: BlockPos, to: BlockPos): List<Vec3>? {
        val start = middle(from)
        val end = middle(to)
        val way = end.subtract(start).multiply(1.0, 0.0, 1.0)
        val length = way.length()
        if (length == 0.0) return null
        val aside = Vec3(-way.z, 0.0, way.x).scale(WIDE / length)
        val floor = follow(start, way) ?: return null
        if (abs(floor.last().y - end.y) > 0.05) return null
        // You are not as thin as a line.
        if (follow(start.add(aside), way) == null || follow(start.subtract(aside), way) == null) return null
        return ArrayList<Vec3>().also { tighten(floor, 0, floor.lastIndex, it) }
    }

    /** The floor below a straight way, two points for each block; null where you cannot walk on. */
    private fun follow(from: Vec3, way: Vec3): List<Vec3>? {
        val floor = ArrayList<Vec3>()
        var height = from.y
        var x = Mth.floor(from.x)
        var z = Mth.floor(from.z)
        val isDry = ground.at(x, Mth.floor(height), z) and Cell.WATER == 0
        var gone = 0.0
        while (true) {
            val y = (Mth.floor(height + STEP) downTo Mth.floor(height - STEP)).firstOrNull {
                stands(x, it, z) && abs(it + floor(x, it, z) - height) <= STEP + 0.01
            } ?: return null
            if (isDry && ground.at(x, y, z) and Cell.WATER != 0) return null
            height = (y + floor(x, y, z)).toDouble()
            val nextX = border(from.x, way.x, x)
            val nextZ = border(from.z, way.z, z)
            val next = min(1.0, min(nextX, nextZ))
            floor += from.add(way.scale(gone)).with(Direction.Axis.Y, height)
            floor += from.add(way.scale(next)).with(Direction.Axis.Y, height)
            if (next >= 1.0) return floor
            gone = next
            if (nextX <= nextZ) x += way.x.sign.toInt() else z += way.z.sign.toInt()
        }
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
        /** Sixteenths: the lowest block that counts as a full one, such as a chest. */
        const val HIGH = 13

        /** So high you walk up without a jump, and so high you jump; a jump costs this much for each block. */
        const val STEP = 0.6f
        const val JUMP = 1.25f
        const val JUMPING = 2.5f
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
        const val STRAIGHT = 64

        /** Half of your width. */
        const val WIDE = 0.3
    }
}
