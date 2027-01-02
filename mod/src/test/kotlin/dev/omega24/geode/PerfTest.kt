package dev.omega24.geode

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.TimeHistogram
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** All limits depend on these numbers. */
class PerfTest {
    @Test
    fun `the report of perf can be written`() {
        check("slowest 1% " in Perf.report()) { Perf.report() }
    }

    private fun work() {
        val end = System.nanoTime() + 20_000_000
        while (System.nanoTime() < end) Thread.onSpinWait()
    }

    @Test
    fun `a spread is right to an eighth and knows the exact mean and longest`() {
        val spread = TimeHistogram()
        for (i in 1L..1000L) spread.add(i * 1000)
        assertEquals(0.5, spread.millis(0.5), 0.5 / 8)
        assertEquals(0.99, spread.millis(0.99), 0.99 / 8)
        assertEquals(1_000_000, spread.most)
        assertEquals(0.5005, spread.mean, 1e-9)
        spread.clear()
        spread.add(3)
        assertEquals(3 / 1e6, spread.mean)
        assertEquals(3 / 1e6, spread.millis(0.5))
    }

    @Test
    fun `a call inside another counts for its own scope only`() {
        val outer = Scope("outer")
        val inner = Scope("inner")
        Perf.run(outer, Cost.TICK) { Perf.run(inner, Cost.TICK, ::work) }
        outer.meter.roll()
        inner.meter.roll()
        assertTrue(inner.meter.last(Cost.TICK) >= 20_000_000)
        assertTrue(outer.meter.last(Cost.TICK) < 10_000_000)
    }

    @Test
    fun `work that is meant to take long is no reason for a warning`() {
        val scope = Scope("scope")
        Perf.run(scope, Cost.TICK) { Perf.meant(::work) }
        scope.meter.roll()
        // What is logged goes by the same number.
        assertTrue(scope.meter.last(Cost.TICK) < 5_000_000)
    }
}
