package dev.omega24.geode.game

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gizmos.Gizmo
import net.minecraft.gizmos.GizmoPrimitives
import net.minecraft.util.ARGB
import net.minecraft.world.phys.Vec3

/**
 * The outside of a group of blocks as one body: one skin without seams, and a line only where the body has an edge.
 * It is made once for each group and is then the same few corners in every frame.
 */
class Area private constructor(private val skin: Array<Vec3>, private val edges: Array<Vec3>) {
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

        val NONE = Area(emptyArray(), emptyArray())

        /**
         * Sides where [isOpen] is false lie against another block and are left out. With [onlyRim] the steps inside a
         * rough wall get no lines, only the way around all of it.
         */
        fun of(
            blocks: Collection<BlockPos>,
            onlyRim: Boolean = false,
            isOpen: (BlockPos, Direction) -> Boolean = { _, _ -> true },
        ): Area {
            if (blocks.isEmpty()) return NONE
            val all = blocks.toHashSet()

            fun shows(pos: BlockPos, side: Direction) = pos in all && pos.relative(side) !in all && isOpen(pos, side)
            val skin = ArrayList<Vec3>()
            // Lines in a row become one. The key is the line that it lies on, the value where it starts there.
            val runs = HashMap<Run, MutableSet<Int>>()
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
                            val key = Run(along, start.get(across), start.get(side.axis), across)
                            runs.getOrPut(key) { HashSet() } += pos.get(along)
                        }
                    }
                }
            }
            return Area(skin.toTypedArray(), runs.flatMap { (run, starts) -> run.lines(starts) }.toTypedArray())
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
    private data class Run(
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
