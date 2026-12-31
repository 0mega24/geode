package dev.omega24.geode.game

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gizmos.Gizmo
import net.minecraft.gizmos.GizmoPrimitives
import net.minecraft.util.ARGB
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape

/**
 * The outside of a group of blocks as one body: one skin without seams, and a line only where the body has an edge.
 * It is made once for each group and is then the same few corners in every frame.
 */
class BlockGroupOutline private constructor(val skin: Array<Vec3>, private val edges: Array<Vec3>) {
    val isEmpty get() = skin.isEmpty()

    /** How many flat pieces and how many lines it has. */
    val size get() = skin.size / 4 to edges.size / 2

    internal fun shape(inside: Int, line: Int, width: Float) = object : Gizmo {
        override fun emit(primitives: GizmoPrimitives, alphaMultiplier: Float) {
            if (ARGB.alpha(inside) > 0) {
                val color = ARGB.multiplyAlpha(inside, alphaMultiplier)
                for (i in skin.indices step 4) {
                    primitives.addQuad(skin[i], skin[i + 1], skin[i + 2], skin[i + 3], color)
                }
            }
            if (width > 0) {
                val color = ARGB.multiplyAlpha(line, alphaMultiplier)
                for (i in edges.indices step 2) primitives.addLine(edges[i], edges[i + 1], color, width)
            }
        }
    }

    companion object {
        /** A bit outside of the blocks, or both would fight for the same place. */
        private const val OUT = 0.004

        val NONE = BlockGroupOutline(emptyArray(), emptyArray())

        /** As they stand in the world: each in its own shape, and without the sides that no one can see. */
        fun of(level: BlockGetter, blocks: Collection<BlockPos>, onlyRim: Boolean = false) =
            of(blocks, onlyRim, { level.getBlockState(it).getShape(level, it) }) { pos, side ->
                !VisibleBlocks.isCovered(level, pos, side)
            }

        /**
         * Sides where [isOpen] is false lie against another block and are left out. With [onlyRim] the steps inside a
         * rough wall get no lines, only the way around all of it.
         */
        fun of(
            blocks: Collection<BlockPos>,
            onlyRim: Boolean = false,
            shape: (BlockPos) -> VoxelShape = { Shapes.block() },
            isOpen: (BlockPos, Direction) -> Boolean = { _, _ -> true },
        ): BlockGroupOutline {
            if (blocks.isEmpty()) return NONE
            val group = blocks.toHashSet()
            val shapes = group.associateWith(shape)
            val all = group.filterTo(HashSet()) { Block.isShapeFullBlock(shapes.getValue(it)) }

            fun shows(pos: BlockPos, side: Direction) = pos in all && pos.relative(side) !in all && isOpen(pos, side)
            val skin = ArrayList<Vec3>()
            // Lines in a row become one. The key is the line that it lies on, the value where it starts there.
            val runs = HashMap<BlockRun, MutableSet<Int>>()
            for (pos in all) {
                for (side in Direction.entries) {
                    if (!shows(pos, side)) continue
                    val (u, v) = Direction.Axis.entries.filter { it != side.axis }
                    for ((a, b) in CORNERS) skin += corner(pos, side, u, a, v, b)
                    for ((along, across) in listOf(u to v, v to u)) {
                        for (end in 0..1) {
                            val out = Direction.get(DIRECTIONS[end], across)
                            // The skin goes on around no corner: there is no edge.
                            if (shows(pos.relative(out), side)) continue
                            // It goes on around the corner, outwards or inwards.
                            if (onlyRim && (shows(pos, out) || goesUp(pos, side, out, ::shows))) continue
                            val start = corner(pos, side, along, 0, across, end)
                            // An inner corner has a skin on its other side too; both lie a bit apart.
                            val key = BlockRun(along, start.get(across), start.get(side.axis), across)
                            runs.getOrPut(key) { HashSet() } += pos.get(along)
                        }
                    }
                }
            }
            val edges = runs.flatMapTo(ArrayList()) { (run, starts) -> run.lines(starts) }
            for (pos in group - all) {
                val corner = Vec3.atLowerCornerOf(pos)
                val joined = Direction.entries.filterTo(HashSet()) { pos.relative(it) in group }
                val open = Direction.entries.filterTo(HashSet()) { it !in joined && isOpen(pos, it) }
                piece(shapes.getValue(pos), skin, edges, corner, open, joined)
            }
            return BlockGroupOutline(skin.toTypedArray(), edges.toTypedArray())
        }

        /** The outside of one block that is not full. Of its six sides, some are [open] and some [joined] to the group. */
        private fun piece(
            shape: VoxelShape,
            skin: MutableList<Vec3>,
            edges: MutableList<Vec3>,
            corner: Vec3,
            open: Set<Direction>,
            joined: Set<Direction>,
        ) {
            if (shape.isEmpty) return
            val boxes = shape.toAabbs()
            // Its boxes cut the block into cells; a cell shows a side where the next one is empty.
            val cuts = Direction.Axis.entries.associateWith { axis ->
                boxes.flatMap { listOf(it.min(axis), it.max(axis)) }.distinct().sorted()
            }

            fun isIn(at: Vec3) = boxes.any { it.contains(at) }

            /** The side of the whole block that this plane lies on. */
            fun border(axis: Direction.Axis, at: Double) = when (at) {
                0.0 -> Direction.get(Direction.AxisDirection.NEGATIVE, axis)
                1.0 -> Direction.get(Direction.AxisDirection.POSITIVE, axis)
                else -> null
            }
            for (side in Direction.entries) {
                val (u, v) = Direction.Axis.entries.filter { it != side.axis }
                val isUp = side.axisDirection == Direction.AxisDirection.POSITIVE
                for ((low, high) in cuts.getValue(side.axis).zipWithNext()) {
                    val plane = if (isUp) high else low
                    if (border(side.axis, plane).let { it != null && it !in open }) continue
                    for ((u0, u1) in cuts.getValue(u).zipWithNext()) {
                        for ((v0, v1) in cuts.getValue(v).zipWithNext()) {
                            val middle = Vec3.ZERO.with(u, (u0 + u1) / 2).with(v, (v0 + v1) / 2)
                            if (!isIn(middle.with(side.axis, (low + high) / 2))) continue
                            if (isIn(middle.with(side.axis, plane + if (isUp) OUT else -OUT))) continue
                            val far = plane + if (isUp) OUT else -OUT
                            for ((a, b) in CORNERS) {
                                skin += corner.add(
                                    Vec3.ZERO
                                        .with(side.axis, far)
                                        .with(u, if (a == 0) u0 else u1)
                                        .with(v, if (b == 0) v0 else v1),
                                )
                            }
                        }
                    }
                }
            }
            val bounds = shape.bounds()
            shape.forAllEdges { x0, y0, z0, x1, y1, z1 ->
                val ends = listOf(Vec3(x0, y0, z0), Vec3(x1, y1, z1))
                // Where the next block of the group goes on there is no edge.
                val isSeam = Direction.Axis.entries.any { axis ->
                    ends[0].get(axis) == ends[1].get(axis) && border(axis, ends[0].get(axis)) in joined
                }
                if (!isSeam) ends.mapTo(edges) { corner.add(it.outside(bounds)) }
            }
        }

        private fun Vec3.outside(bounds: AABB) = Direction.Axis.entries.fold(this) { at, axis ->
            when (at.get(axis)) {
                bounds.min(axis) -> at.with(axis, at.get(axis) - OUT)
                bounds.max(axis) -> at.with(axis, at.get(axis) + OUT)
                else -> at
            }
        }

        private fun goesUp(
            pos: BlockPos,
            side: Direction,
            out: Direction,
            shows: (BlockPos, Direction) -> Boolean,
        ) = shows(pos.relative(out).relative(side), out.opposite)

        private val CORNERS = listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1)
        private val DIRECTIONS = listOf(Direction.AxisDirection.NEGATIVE, Direction.AxisDirection.POSITIVE)

        private fun corner(
            pos: BlockPos,
            side: Direction,
            u: Direction.Axis,
            a: Int,
            v: Direction.Axis,
            b: Int,
        ): Vec3 {
            val far = if (side.axisDirection == Direction.AxisDirection.POSITIVE) 1 + OUT else -OUT
            return Vec3
                .atLowerCornerOf(pos)
                .with(side.axis, pos.get(side.axis) + far)
                .with(u, (pos.get(u) + a).toDouble())
                .with(v, (pos.get(v) + b).toDouble())
        }
    }

    /** A straight line along [along]; [first] and [second] are where it lies on the two other axes. */
    private data class BlockRun(
        val along: Direction.Axis,
        val first: Double,
        val second: Double,
        val firstAxis: Direction.Axis,
    ) {
        fun lines(starts: Set<Int>): List<Vec3> {
            val secondAxis = Direction.Axis.entries.first { it != along && it != firstAxis }

            fun at(where: Int) = Vec3.ZERO
                .with(along, where.toDouble())
                .with(firstAxis, first)
                .with(secondAxis, second)
            val out = ArrayList<Vec3>()
            for (start in starts) {
                if (start - 1 in starts) continue
                var end = start + 1
                while (end in starts) end++
                out += at(start)
                out += at(end)
            }
            return out
        }
    }
}
