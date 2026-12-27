package dev.omega24.geode

import dev.omega24.geode.module.hand.Pace
import kotlin.test.Test
import kotlin.test.assertEquals

class PaceTest {
    private fun Pace.run(ticks: Int) = List(ticks) {
        tick()
        at(1f)
    }

    @Test
    fun `the arm comes down when the block breaks`() {
        for (ticks in listOf(6, 9, 12, 20, 37)) {
            val pace = Pace()
            pace.block(ticks.toFloat())
            pace.run(3)
            // Another block of the same kind, in the middle of a swing.
            pace.block(ticks.toFloat())
            val last = pace.run(ticks).last()
            assertEquals(0f, minOf(last, 1 - last), 0.001f, "after $ticks ticks")
        }
    }

    @Test
    fun `blocks that break at once do not make it tremble`() {
        val pace = Pace()
        val steps = List(20) {
            pace.block(1f)
            pace.tick()
            pace.at(1f) - pace.at(0f)
        }
        assertEquals(0.2f, steps.max(), 0.001f)
    }
}
