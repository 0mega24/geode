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

    @Test
    fun `on another map the way stays as it is`() {
        val other = List(5) { NamedSpot("Fossil", setOf("npc"), BlockPos(it, 9, 0)) }
        assertSame(spots[0], SameName.turn(spots, spots[0], other, floatArrayOf(1f, 2f, 3f, 4f, 5f)))
        assertSame(spots[0], SameName.turn(spots, spots[0], emptyList(), null))
        assertSame(spots[2], SameName.turn(spots, spots[0], other + spots, FloatArray(8) { 100f - 10 * it }))
    }
}
