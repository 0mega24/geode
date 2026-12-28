package dev.omega24.geode

import dev.omega24.geode.module.hotspots.Curve
import dev.omega24.geode.module.hotspots.Edge
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FishingTest {
    @Test
    fun `the first sparks of a radar tell where they go`() {
        // A Bezier curve for a level view: such a view starts it by (4, 3, 0).
        val start = listOf(10.0, 70.0, -5.0)
        val ways = listOf(listOf(4.0, 3.0, 0.0), listOf(90.0, 30.0, 45.0), listOf(100.0, 10.0, 50.0))
        val curve = Curve()

        fun spark(t: Double) = start.mapIndexed { axis, from ->
            val (one, two, end) = ways.map { it[axis] }
            from + 3 * (1 - t).pow(2) * t * one + 3 * (1 - t) * t.pow(2) * two + t.pow(3) * end
        }
        for (i in 0..9) {
            val (x, y, z) = spark(i * 0.02)
            check(curve.add(x, y, z)) { "spark $i" }
        }
        val end = assertNotNull(curve.end())
        assertEquals(110.0, end[0], 0.1)
        assertEquals(80.0, end[1], 0.1)
        assertEquals(45.0, end[2], 0.1)
    }

    @Test
    fun `splashes do not change how wide a hotspot is`() {
        val edge = Edge()
        repeat(8) { edge.add(4.0) }
        assertNull(edge.radius)
        for (splash in listOf(1.6, 2.5, 7.0, 6.0)) edge.add(splash)
        assertEquals(4.0, edge.radius)
    }
}
