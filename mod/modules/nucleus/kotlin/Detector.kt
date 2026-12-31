package dev.omega24.geode.module.nucleus

import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

/**
 * Where the treasure of the metal detector can be. It is always in one of the places around the middle of the mine,
 * so each distance that you read while you stand still leaves fewer of them. After MetalDetector of Skyblocker
 * (LGPL-3.0).
 */
class Detector {
    /** Empty until the first look. */
    var spots = emptyList<BlockPos>()
        private set

    /** How often no place was left. Once can be a mistake, twice is a place that nobody has written down. */
    var misses = 0
        private set

    fun measure(from: Vec3, metres: Double, middle: BlockPos) {
        val before = spots.ifEmpty { PLACES.map(middle::offset) }
        // The distance is that to the block above the chest. None left means a mistake: the next look starts again.
        spots = before.filter { abs(from.distanceTo(Vec3.atLowerCornerOf(it.above())) - metres) < SLACK }
        if (spots.isEmpty()) misses++
    }

    fun clear() {
        spots = emptyList()
        misses = 0
    }

    companion object {
        /** The game writes one decimal. */
        private const val SLACK = 0.06

        /** From a keeper to the middle of the mine. */
        val KEEPERS = mapOf(
            "Keeper of Diamond" to BlockPos(33, 0, 3),
            "Keeper of Lapis" to BlockPos(-33, 0, -3),
            "Keeper of Emerald" to BlockPos(-3, 0, 33),
            "Keeper of Gold" to BlockPos(3, 0, -33),
        )
        private val PLACES = """
            -38 -22 26, 38 -22 -26, -40 -22 18, -41 -20 22, -5 -21 16, 40 -22 -30, -42 -20 -28, -43 -22 -40,
            42 -19 -41, 43 -21 -16, -1 -22 -20, 6 -21 28, 7 -21 11, 7 -21 22, -12 -21 -44, 12 -22 31,
            12 -22 -22, 12 -21 7, 12 -21 -43, -14 -21 43, -14 -21 22, -17 -21 20, -20 -22 0, 1 -21 20,
            19 -22 29, 20 -22 0, 20 -21 -26, -23 -22 40, 22 -21 -14, -24 -22 12, 23 -22 26, 23 -22 -39,
            24 -22 27, 25 -22 17, 29 -21 -44, -31 -21 -12, -31 -21 -40, 30 -21 -25, -32 -21 -40, -36 -20 42,
            -37 -21 -14, -37 -21 -22
        """.split(',').map { place ->
            val (x, y, z) = place.trim().split(' ').map(String::toInt)
            BlockPos(x, y, z)
        }
    }
}
