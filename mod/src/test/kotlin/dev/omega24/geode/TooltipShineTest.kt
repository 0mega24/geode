package dev.omega24.geode

import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.module.tooltips.Chroma
import dev.omega24.geode.module.tooltips.SignedInk
import dev.omega24.geode.module.tooltips.ink
import dev.omega24.geode.module.tooltips.Shine
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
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
    }

    /** What is one pixel inside of the border at the top, from left to right, by how much of it you see. */
    private fun glow(shape: Shape): List<Int> {
        val numbers = Shape::class.java
            .getDeclaredField("numbers")
            .apply { isAccessible = true }
            .get(shape) as IntArray
        return numbers
            .toList()
            .chunked(5)
            .filter { it[1] == 1 && it[3] == 2 && it[2] == it[0] + 1 }
            .sortedBy { it[0] }
            .map { it[4] ushr 24 }
            .drop(1)
            .dropLast(1)
    }

    @Test
    fun `a light runs along the border`() {
        val shine = shine(sizes[1])
        val (before, after) = listOf(0.05f, 0.15f).map { glow(shine.shape(it)) }
        for (all in listOf(before, after)) assertTrue(all.max() > 2 * all.min(), "$all")
        // A tenth of the time is a tenth of the way round.
        val way = after.indexOf(after.max()) - before.indexOf(before.max())
        assertTrue(abs(way - shine.path.size / 10) <= 3, "$way of ${shine.path.size}")
    }

    @Test
    fun `the border needs no new shape in each frame`() {
        val shine = shine(sizes[0])
        val (one, two, three) = List(3) { shine.shape(it / 3f) }
        // The one before may still wait to be drawn.
        assertNotSame(one, two)
        assertSame(one, three)
    }

    @Test
    fun `the rainbow moves, and one colour stands still`() {
        val clock = TallTooltip.millis
        try {
            fun steps(chroma: Chroma) = listOf(0L, 70L, 140L).map { now ->
                TallTooltip.millis = { now }
                chroma.step()
            }
            assertEquals(listOf(0, 1, 2), steps(Chroma.ALL))
            assertEquals(listOf(0, 0, 0), steps(Chroma(listOf(0xFF0000))))
            TallTooltip.millis = { 0 }
            val ink = ink("§zSharpness VII") as SignedInk
            val first = ink.now()
            TallTooltip.millis = { 70 }
            assertNotEquals(first, ink.now())
        } finally {
            TallTooltip.millis = clock
        }
    }

    private companion object {
        const val ROOM = 6
    }
}
