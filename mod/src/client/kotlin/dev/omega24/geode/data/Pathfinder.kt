package dev.omega24.geode.data

import dev.omega24.geode.data.Footing.Companion.CLIMB
import dev.omega24.geode.data.Footing.Companion.FALL
import dev.omega24.geode.data.Footing.Companion.JUMP
import dev.omega24.geode.data.Footing.Companion.LEAPING
import dev.omega24.geode.data.Footing.Companion.SAFE
import dev.omega24.geode.data.Footing.Companion.STEP
import dev.omega24.geode.data.Footing.Companion.SWIM
import it.unimi.dsi.fastutil.bytes.ByteArrayList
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

/**
 * A line on the ground over these [places]. Without [reached] it ends at the place nearest to the goal. [hops] are the
 * pieces that you do not walk, by the point where you land, and [breaks] the blocks in the way.
 */
class Walk(
    val places: List<BlockPos>,
    val points: List<Vec3>,
    val reached: Boolean,
    val hops: Map<Int, Hop> = emptyMap(),
    val breaks: List<BlockPos> = emptyList(),
) {
    val length = points.zipWithNext { a, b -> a.distanceTo(b) }.sum().toFloat()
}

/**
 * Finds a way on foot over blocks (A*): walk, step up, drop, jump over a gap, climb, swim. With [Tools] also by teleport
 * and through blocks. Only looks.
 */
class Pathfinder(ground: Ground) {
    private val footing = Footing(ground)
    private val line = PathLine(footing)
    private val hops = Hops(footing)
    private val index = Long2IntOpenHashMap().apply { defaultReturnValue(-1) }
    private val places = LongArrayList()
    private val costs = FloatArrayList()
    private val before = IntArrayList()

    /** How you get to each place: 0 on foot, else one more than the place of its [Hop]. */
    private val how = ByteArrayList()
    private val done = BitSet()
    private val open = LongHeapPriorityQueue()
    private var begin = BlockPos.ZERO
    private var goal = BlockPos.ZERO

    /** From where your feet are to where they should be. [most] places are looked at. */
    fun find(from: BlockPos, to: BlockPos, most: Int = 40_000, tools: Tools = Tools.NONE): Walk? {
        val start = settle(from) ?: return null
        val exact = settle(to, 1)
        goal = exact ?: to
        index.clear()
        places.clear()
        costs.clear()
        before.clear()
        how.clear()
        done.clear()
        open.clear()
        begin = start
        hops.prepare(goal, tools)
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
            hops.from(x, y, z) { place, cost, hop ->
                add(place.asLong(), costs.getFloat(spot) + cost, spot, hop)
            }
        }
        return walk(best, false)
    }

    /** Whether you can get to [to] from the end of this walk, or see a side of it near you, such as in the ceiling. */
    fun leads(walk: Walk, to: BlockPos): Boolean {
        val eyes = walk.points.last().add(0.0, EYES, 0.0)
        return walk.reached || Direction.entries.any { sees(eyes, Vec3.atCenterOf(to).relative(it, SIDE), to) }
    }

    private fun sees(eyes: Vec3, at: Vec3, to: BlockPos): Boolean {
        val looks = ceil(eyes.distanceTo(at) * LOOKS).toInt()
        return looks <= NEAR * LOOKS && (0..looks).all { footing.isOpen(eyes.lerp(at, it.toDouble() / looks), to) }
    }

    /** The place to stand at [at]: there, on top of it, or below it when you are in the air. */
    private fun settle(at: BlockPos, down: Int = DROP): BlockPos? {
        if (footing.stands(at.x, at.y, at.z)) return at
        if (footing.stands(at.x, at.y + 1, at.z)) return at.above()
        return (1..down).firstOrNull { footing.stands(at.x, at.y - it, at.z) }?.let(at::below)
    }

    /** To all places beside it. Where you broke the blocks there is no floor yet, and it is as high as a full one. */
    private fun spread(spot: Int, x: Int, y: Int, z: Int) {
        val cost = costs.getFloat(spot)
        val floor = footing.floor(x, y, z).let { if (it.isNaN()) 0f else it }
        if (footing.carries(x, y, z)) {
            for (to in intArrayOf(y + 1, y - 1)) if (footing.stands(x, to, z)) add(x, to, z, cost + CLIMB, spot)
        }
        val canJump = footing.free(x, y + 2, z)
        for (dx in -1..1) {
            for (dz in -1..1) {
                if (dx == 0 && dz == 0) continue
                val slant = dx != 0 && dz != 0
                // Around a corner there must be room on both sides.
                if (slant && !(footing.passes(x + dx, y, z, floor) && footing.passes(x, y, z + dz, floor))) continue
                val length = if (slant) SLANT else 1f
                val toX = x + dx
                val toZ = z + dz
                val highest = if (canJump) JUMP else STEP
                if (footing.stands(toX, y, toZ)) {
                    val rise = footing.floor(toX, y, toZ) - floor
                    if (rise <= highest) add(toX, y, toZ, cost + length + footing.climb(rise), spot)
                } else if (footing.clear(toX, y, toZ)) {
                    drop(toX, y, toZ, cost + length, spot)
                    if (canJump && !slant) leap(x, y, z, dx, dz, cost, spot)
                } else if (footing.stands(toX, y + 1, toZ)) {
                    val rise = 1 + footing.floor(toX, y + 1, toZ) - floor
                    val work = length + footing.climb(rise, footing.isStairs(toX, y, toZ))
                    if (rise <= highest) add(toX, y + 1, toZ, cost + work, spot)
                }
            }
        }
    }

    private fun drop(x: Int, y: Int, z: Int, cost: Float, spot: Int) {
        for (down in 1..DROP) {
            if (footing.stands(x, y - down, z)) {
                return add(x, y - down, z, cost + down * FALL + (if (down > SAFE) RISKY else 0f), spot)
            }
            if (!footing.clear(x, y - down, z)) return
        }
    }

    private fun leap(x: Int, y: Int, z: Int, dx: Int, dz: Int, cost: Float, spot: Int) {
        for (far in 2..LEAP) {
            val toX = x + dx * far
            val toZ = z + dz * far
            // The block before it, with the room that a jump needs.
            if (!footing.clear(toX - dx, y, toZ - dz) || !footing.free(toX - dx, y + 2, toZ - dz)) return
            val to = when {
                footing.stands(toX, y, toZ) -> y
                far < LEAP && footing.stands(toX, y + 1, toZ) -> y + 1
                footing.stands(toX, y - 1, toZ) -> y - 1
                else -> continue
            }
            return add(toX, to, toZ, cost + far + LEAPING, spot)
        }
    }

    private fun add(x: Int, y: Int, z: Int, cost: Float, from: Int) = add(BlockPos.asLong(x, y, z), cost, from, null)

    private fun add(at: Long, cost: Float, from: Int, hop: Hop?) {
        val x = BlockPos.getX(at)
        val y = BlockPos.getY(at)
        val z = BlockPos.getZ(at)
        val real = if (footing.isWater(x, y, z)) cost + SWIM else cost
        var spot = index.get(at)
        if (spot < 0) {
            spot = places.size
            index.put(at, spot)
            places.add(at)
            costs.add(real)
            before.add(from)
            how.add(byte(hop))
        } else {
            if (done[spot] || real >= costs.getFloat(spot)) return
            costs.set(spot, real)
            before.set(spot, from)
            how.set(spot, byte(hop))
        }
        val guess = real + rest(x, y, z) * PULL + min(aside(x, z), MOST_ASIDE) * ASIDE
        open.enqueue((guess.toRawBits().toLong() shl 32) or spot.toLong())
    }

    private fun byte(hop: Hop?) = if (hop == null) 0.toByte() else (hop.ordinal + 1).toByte()

    private fun rest(x: Int, y: Int, z: Int): Float {
        val dx = abs(x - goal.x)
        val dz = abs(z - goal.z)
        val up = goal.y - y
        return max(dx, dz) + min(dx, dz) * (SLANT - 1) + if (up > 0) up.toFloat() else -up * FALL
    }

    /** How far this is from the straight line to the goal. Of ways that are as long, the one beside it has no needless bends. */
    private fun aside(x: Int, z: Int): Float {
        val wayX = (goal.x - begin.x).toFloat()
        val wayZ = (goal.z - begin.z).toFloat()
        val length = Mth.sqrt(wayX * wayX + wayZ * wayZ)
        return if (length == 0f) 0f else abs(wayX * (z - begin.z) - wayZ * (x - begin.x)) / length
    }

    /** The line over places that lie side by side. */
    fun line(places: List<BlockPos>) = line.over(places)

    private fun walk(end: Int, reached: Boolean): Walk {
        val spots = generateSequence(end) { before.getInt(it).takeIf { from -> from >= 0 } }.toList().asReversed()
        val steps = spots.map { BlockPos.of(places.getLong(it)) }
        if (spots.all { how.getByte(it) == 0.toByte() }) return Walk(steps, line(steps), reached)
        val points = ArrayList<Vec3>()
        val jumps = HashMap<Int, Hop>()
        val breaks = ArrayList<BlockPos>()
        var start = 0
        for (i in 1..steps.size) {
            val hop = if (i < steps.size) how.getByte(spots[i]) - 1 else Hop.BREAK.ordinal
            if (i < steps.size && hop < 0) continue
            points += line(steps.subList(start, i))
            start = i
            if (i == steps.size) break
            if (hop ==
                Hop.BREAK.ordinal
            ) {
                breaks += hops.blocks(steps[i - 1], steps[i])
            } else {
                jumps[points.size] = Hop.entries[hop]
            }
        }
        return Walk(steps, points, reached, jumps, breaks)
    }

    private companion object {
        const val SLANT = 1.4142f

        /** You go down up to this far. */
        const val DROP = 40
        const val RISKY = 4f
        const val LEAP = 4

        /** Over 1: finds a way that is good instead of the best one, but looks at far fewer blocks. */
        const val PULL = 1.2f
        const val ASIDE = 0.15f
        const val MOST_ASIDE = 3f

        /** Blocks: your eyes above the ground, and how far from them a block is near. A look has [LOOKS] steps a block. */
        const val EYES = 1.62
        const val NEAR = 6
        const val LOOKS = 8

        /** From the middle of a block to just inside its side. */
        const val SIDE = 0.49
    }
}
