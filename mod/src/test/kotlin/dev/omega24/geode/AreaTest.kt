package dev.omega24.geode

import dev.omega24.geode.game.BlockGroupOutline
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A marked group of blocks is one body, with no line where two of its blocks meet. */
class AreaTest {
    private fun blocks(x: Int, y: Int, z: Int) =
        BlockPos.betweenClosed(BlockPos.ZERO, BlockPos(x - 1, y - 1, z - 1)).map { it.immutable() }

    /** How many pieces of skin and how many lines; a box has twelve edges, each drawn from both of its sides. */
    @TestFactory
    fun `a body has lines only where it ends`() = table(
        Case("one block", blocks(1, 1, 1), 6 to 24),
        Case("a cube", blocks(3, 3, 3), 6 * 9 to 24),
        Case("a box", blocks(2, 3, 4), 2 * (2 * 3 + 3 * 4 + 2 * 4) to 24),
        // 18 edges for a body with six corners in its outline.
        Case("an L", listOf(BlockPos(0, 0, 0), BlockPos(1, 0, 0), BlockPos(0, 1, 0)), 14 to 36),
        Case("nothing", emptyList(), 0 to 0),
    ) { BlockGroupOutline.of(it).size }

    @Test
    fun `what lies against a wall is left out`() =
        assertEquals(1 to 4, BlockGroupOutline.of(blocks(1, 1, 1)) { _, side -> side.stepY > 0 }.size)

    /** The skin of all pieces together, in square blocks. */
    private fun BlockGroupOutline.surface() = skin.toList().chunked(4).sumOf { (a, b, _, d) ->
        a.distanceTo(b) * a.distanceTo(d)
    }

    @Test
    fun `a block that is not full keeps its own shape`() {
        val carpet = Shapes.box(0.0, 0.0, 0.0, 1.0, 1 / 16.0, 1.0)
        val pane = Shapes.or(
            Shapes.box(7 / 16.0, 0.0, 0.0, 9 / 16.0, 1.0, 1.0),
            Shapes.box(0.0, 0.0, 7 / 16.0, 1.0, 1.0, 9 / 16.0),
        )
        val stairs = Shapes.or(Shapes.box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0), Shapes.box(0.0, 0.5, 0.0, 1.0, 1.0, 0.5))

        fun one(shape: VoxelShape) = BlockGroupOutline.of(blocks(1, 1, 1), shape = { shape })
        assertEquals(2.25, one(carpet).surface(), 0.01)
        // The two plates share their middle, which has no skin inside.
        assertEquals(2 * 15 / 64.0 + 4, one(pane).surface(), 0.05)
        assertEquals(5.5, one(stairs).surface(), 0.05)
        assertEquals(12, one(carpet).size.second)
        assertTrue(one(Shapes.empty()).isEmpty)
    }

    @Test
    fun `a full block shows its side behind a carpet, and two panes have no line between them`() {
        val carpet = Shapes.box(0.0, 0.0, 0.0, 1.0, 1 / 16.0, 1.0)
        val both = BlockGroupOutline.of(blocks(1, 2, 1), shape = { if (it.y == 1) carpet else Shapes.block() })
        assertEquals(6 + 5, both.size.first)
        val plate = Shapes.box(7 / 16.0, 0.0, 0.0, 9 / 16.0, 1.0, 1.0)
        val panes = BlockGroupOutline.of(blocks(1, 1, 2), shape = { plate })
        assertEquals(10, panes.size.first)
        assertEquals(16, panes.size.second)
    }
}
