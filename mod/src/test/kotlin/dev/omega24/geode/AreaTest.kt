package dev.omega24.geode

import dev.omega24.geode.game.Area
import net.minecraft.core.BlockPos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A marked group of blocks is one body, with no line where two of its blocks meet. */
class AreaTest {
    private fun blocks(x: Int, y: Int, z: Int) =
        BlockPos.betweenClosed(BlockPos.ZERO, BlockPos(x - 1, y - 1, z - 1)).map { it.immutable() }

    @Test
    fun `a box of any size has twelve edges, each drawn from both of its sides`() {
        assertEquals(6 to 24, Area.of(blocks(1, 1, 1)).size)
        assertEquals(6 * 9 to 24, Area.of(blocks(3, 3, 3)).size)
        assertEquals(2 * (2 * 3 + 3 * 4 + 2 * 4) to 24, Area.of(blocks(2, 3, 4)).size)
    }

    @Test
    fun `an L has its inner corner, and what lies against a wall is left out`() {
        val l = listOf(BlockPos(0, 0, 0), BlockPos(1, 0, 0), BlockPos(0, 1, 0))
        // 18 edges for a body with six corners in its outline.
        assertEquals(14 to 36, Area.of(l).size)
        assertEquals(1 to 4, Area.of(blocks(1, 1, 1)) { _, side -> side.stepY > 0 }.size)
        assertTrue(Area.of(emptyList()).isEmpty)
    }
}
