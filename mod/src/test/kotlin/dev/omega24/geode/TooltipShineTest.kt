package dev.omega24.geode

import dev.omega24.geode.module.tooltips.Shine
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TooltipShineTest {
    private val sizes = listOf(80 to 24, 178 to 241, 101 to 57, 200 to 180)

    private fun shine(size: Pair<Int, Int>) = Shine(0xFF82F0, size.first, size.second, ROOM, 3)

    @Test
    fun `the lights go round once without a jump`() {
        for (size in sizes) {
            val path = shine(size).path
            assertEquals(path.size, path.distinctBy { it.x to it.y }.size, "$size")
            for ((one, next) in path + path[0] zip path.drop(1) + path[0] + path[1]) {
                assertTrue(abs(one.x - next.x) <= 1 && abs(one.y - next.y) <= 1, "$size: ${one.x} ${one.y}")
            }
        }
    }

    @Test
    fun `no spark gets to the texts`() {
        for (size in sizes) {
            val (wide, high) = size
            val sparks = shine(size).sparks
            assertTrue(sparks.size >= 6, "$size has ${sparks.size}")
            for (spark in sparks) {
                val edge = minOf(spark.x, spark.y, wide - 1 - spark.x, high - 1 - spark.y)
                assertTrue(edge - 1 > 0 && edge + 1 < ROOM, "$size: ${spark.x} ${spark.y}")
            }
        }
    }

    @Test
    fun `it ends as it starts`() {
        val shine = shine(sizes[0])
        for (at in 0..10) {
            val (first, last) = shine.wave(at / 10f, 0f) to shine.wave(at / 10f, 1f)
            // Fractions are rounded, so a part of a colour can be one off.
            for (part in 0..16 step 8) assertTrue(abs((first shr part and 0xFF) - (last shr part and 0xFF)) <= 1)
        }
        shine.shape(0.3f)
    }

    private companion object {
        const val ROOM = 6
    }
}
