package dev.omega24.geode

import dev.omega24.geode.module.hotspots.Curve
import dev.omega24.geode.module.hotspots.Edge
import dev.omega24.geode.module.hotspots.LastFished
import net.minecraft.world.phys.Vec3
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun `one spark that only the edge has is enough`() {
        val edge = Edge()
        repeat(12) { edge.add(6.0) }
        edge.add(4.0, ofEdge = true)
        assertEquals(4.0, edge.radius)
        repeat(40) { edge.add(6.0) }
        assertEquals(4.0, edge.radius)
    }

    @Test
    fun `a hotspot is gone only while you stand beside it in the same world`() {
        val last = LastFished()
        last.see(7, Vec3.ZERO, 1_000)
        assertFalse(last.isGone(setOf(7), Vec3.ZERO, 1_200), "still there")
        assertFalse(last.isGone(emptySet(), Vec3.ZERO, 1_400), "the world may change")
        assertTrue(last.isGone(emptySet(), Vec3.ZERO, 1_600))
        assertFalse(last.isGone(emptySet(), Vec3.ZERO, 1_800), "once is enough")

        last.see(8, Vec3.ZERO, 2_000)
        last.isGone(emptySet(), Vec3(40.0, 0.0, 0.0), 2_200)
        assertFalse(last.isGone(emptySet(), Vec3(40.0, 0.0, 0.0), 2_400), "you went away")
        last.see(9, Vec3.ZERO, 3_000)
        last.isGone(emptySet(), Vec3.ZERO, 90_000)
        assertFalse(last.isGone(emptySet(), Vec3.ZERO, 90_200), "you fish there no more")
    }
}
