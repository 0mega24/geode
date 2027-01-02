package dev.omega24.geode.data

import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import kotlin.math.ceil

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

    /** No tool breaks it, such as bedrock or a chest. */
    const val HARD = 1 shl 20
    val FULL = solid(0.0, 1.0)

    fun solid(bottom: Double, top: Double) = ((bottom * 16).toInt() shl 8) or ceil(top * 16).toInt()

    fun top(cell: Int) = cell and 0xFF

    fun bottom(cell: Int) = cell shr 8 and 0xFF
}

/** Where you can stand and go through, and what a step costs. */
class Footing(private val ground: Ground) {
    /** How high above the lower end of this block your feet are when you stand in it; NaN when you cannot. */
    fun floor(x: Int, y: Int, z: Int): Float {
        val cell = ground.at(x, y, z)
        val top = Cell.top(cell)
        // From there on you stand in the block above it.
        if (cell and Cell.NEVER != 0 || top >= HIGH) return Float.NaN
        if (top > 0) return top / 16f
        val under = ground.at(x, y - 1, z)
        if (under and Cell.NEVER == 0 && Cell.top(under) >= HIGH) return Cell.top(under) / 16f - 1
        return if (cell and (Cell.WATER or Cell.CLIMB) != 0) 0f else Float.NaN
    }

    fun stands(x: Int, y: Int, z: Int): Boolean {
        val floor = floor(x, y, z)
        return !floor.isNaN() && free(x, y + 1, z) && (floor < 0.2f || free(x, y + 2, z))
    }

    /** Room for your head. */
    fun free(x: Int, y: Int, z: Int): Boolean {
        val cell = ground.at(x, y, z)
        return cell and Cell.NEVER == 0 && (Cell.top(cell) == 0 || Cell.bottom(cell) >= HIGH)
    }

    fun clear(x: Int, y: Int, z: Int): Boolean {
        val cell = ground.at(x, y, z)
        return cell and Cell.NEVER == 0 && Cell.top(cell) == 0 && free(x, y + 1, z)
    }

    /** Room to go through beside a corner, when your feet are at [height]: free, or so low that you walk over it. */
    fun passes(x: Int, y: Int, z: Int, height: Float): Boolean {
        val cell = ground.at(x, y, z)
        return cell and Cell.NEVER == 0 && Cell.top(cell) / 16f <= height + STEP && free(x, y + 1, z) &&
            (Cell.top(cell) == 0 || free(x, y + 2, z))
    }

    /** Whether a tool that breaks blocks gets you through here: nothing in it stays, and nothing of it is lava. */
    fun breaks(x: Int, y: Int, z: Int) = ground.at(x, y, z) and (Cell.NEVER or Cell.HARD or Cell.WATER) == 0

    fun isSolid(x: Int, y: Int, z: Int) = Cell.top(ground.at(x, y, z)) > 0

    /** Whether you see through [at], or it is in the block [to] itself. */
    fun isOpen(at: Vec3, to: BlockPos): Boolean {
        val pos = BlockPos.containing(at)
        val cell = ground.at(pos.x, pos.y, pos.z)
        val up = (at.y - pos.y) * 16
        return pos == to || up < Cell.bottom(cell) || up >= Cell.top(cell)
    }

    /** What going up or down costs. Up to [STEP], and on stairs, you just walk; higher is a jump. */
    fun climb(rise: Float, isStairs: Boolean = false) = when {
        rise <= 0 -> -rise * FALL
        rise <= STEP || isStairs -> rise
        else -> rise * JUMPING
    }

    /** Water or a ladder: up and down goes without a jump. */
    fun carries(x: Int, y: Int, z: Int) = ground.at(x, y, z) and (Cell.WATER or Cell.CLIMB) != 0

    fun isStairs(x: Int, y: Int, z: Int) = ground.at(x, y, z) and Cell.STAIRS != 0

    fun isWater(x: Int, y: Int, z: Int) = ground.at(x, y, z) and Cell.WATER != 0

    companion object {
        /** Sixteenths: the lowest block that counts as a full one, such as a chest. */
        private const val HIGH = 13

        /** So high you walk up without a jump, and so high you jump; a jump costs this much for each block. */
        const val STEP = 0.6f
        const val JUMP = 1.25f
        private const val JUMPING = 2.5f
        const val FALL = 0.3f

        /** A way without drops of more than this is better. */
        const val SAFE = 4
        const val LEAPING = 5f
        const val CLIMB = 2f
        const val SWIM = 1f
    }
}
