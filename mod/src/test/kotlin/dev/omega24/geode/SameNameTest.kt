package dev.omega24.geode

import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.module.paths.SameName
import net.minecraft.core.BlockPos
import kotlin.test.Test
import kotlin.test.assertSame

class SameNameTest {
    private val spots = List(3) { NamedSpot("Fast Travel", setOf("warp"), BlockPos(it, 0, 0)) }

    private fun nearest(now: NamedSpot?, vararg ways: Double) =
        SameName.nearest(spots, now) { ways[spots.indexOf(it)] }

    @Test
    fun `it leads to the least to walk, and turns only for much less`() {
        assertSame(spots[1], nearest(null, 50.0, 40.0, 60.0))
        assertSame(spots[0], nearest(spots[0], 50.0, 45.0, 60.0))
        assertSame(spots[1], nearest(spots[0], 50.0, 39.0, 60.0))
        // One that no way leads to comes last.
        assertSame(spots[2], nearest(null, Float.MAX_VALUE.toDouble(), 90.0, 60.0))
    }
}
