package dev.omega24.geode.data

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** A piece of a way that takes a tool, by what you do and what it is called. */
enum class Hop(val word: String, val tool: String) {
    TELEPORT("Teleport", "AOTE or AOTV"),
    ETHERWARP("Etherwarp", "Etherwarp"),
    BREAK("Break", "Dungeonbreaker"),
}

/** What you have to get ahead with beside your feet. */
data class Tools(val all: Set<Hop>) {
    operator fun plus(hop: Hop) = Tools(all + hop)

    operator fun contains(hop: Hop) = hop in all

    companion object {
        val NONE = Tools(emptySet())
    }
}

/** Where the tools of the player take them from a place. */
internal class Hops(private val footing: Footing) {
    private var tools = Tools.NONE

    /** Places near the goal to stand on, for an etherwarp from anywhere that sees them. */
    private var landings = emptyList<BlockPos>()

    fun prepare(goal: BlockPos, tools: Tools) {
        this.tools = tools
        landings = if (Hop.ETHERWARP in tools) landings(goal) else emptyList()
    }

    fun from(x: Int, y: Int, z: Int, add: (BlockPos, Float, Hop) -> Unit) {
        if (Hop.TELEPORT in tools) for (way in WAYS) land(x, y, z, way)?.let { add(it, TELEPORTING, Hop.TELEPORT) }
        if (Hop.BREAK in tools) dig(x, y, z, add)
        if (landings.isEmpty() || (x + 2 * z) % SPARSE != 0) return
        val eyes = Vec3(x + 0.5, y + SNEAKING_EYES, z + 0.5)
        landings.firstOrNull { sees(eyes, it) }?.let { add(it, WARPING, Hop.ETHERWARP) }
    }

    /** The blocks that are in your way when you go from one place to the one beside or below it. */
    fun blocks(from: BlockPos, to: BlockPos) = room(from, to).filter { footing.isSolid(it.x, it.y, it.z) }

    /** Going up you need more above your head, going down above the lower place. */
    private fun room(from: BlockPos, to: BlockPos) = when {
        from.x == to.x && from.z == to.z -> listOf(from.below())
        to.y > from.y -> listOf(to, to.above(), from.above(2))
        to.y < from.y -> listOf(to, to.above(), to.above(2))
        else -> listOf(to, to.above())
    }

    /** You go [REACH] blocks where you look, or to the wall before that, and then you fall. */
    private fun land(x: Int, y: Int, z: Int, way: Vec3): BlockPos? {
        val start = Vec3(x + 0.5, y + 0.1, z + 0.5)
        val end = (1..REACH)
            .map { BlockPos.containing(start.add(way.scale(it.toDouble()))) }
            .takeWhile { footing.clear(it.x, it.y, it.z) }
            .lastOrNull() ?: return null
        val down = (0..FALL).firstOrNull { !footing.clear(end.x, end.y - it, end.z) || stands(end.below(it)) }
        return down?.let(end::below)?.takeIf { stands(it) && it.distManhattan(BlockPos(x, y, z)) > WALKED }
    }

    /** One step to the side, or up or down like a stair, where the blocks that you break leave a floor; or straight down. */
    private fun dig(x: Int, y: Int, z: Int, add: (BlockPos, Float, Hop) -> Unit) {
        val from = BlockPos(x, y, z)
        for (side in Direction.Plane.HORIZONTAL) {
            for (up in -1..1) {
                val to = from.offset(side.stepX, up, side.stepZ)
                if (footing.isSolid(to.x, to.y - 1, to.z)) dig(from, to, add)
            }
        }
        val down = (1..FALL).firstOrNull { footing.isSolid(x, y - it - 1, z) } ?: return
        dig(from, from.below(down), add)
    }

    private fun dig(from: BlockPos, to: BlockPos, add: (BlockPos, Float, Hop) -> Unit) {
        val solid = blocks(from, to)
        if (solid.isEmpty() || !room(from, to).all { footing.breaks(it.x, it.y, it.z) }) return
        add(to, 1 + solid.size * BREAKING, Hop.BREAK)
    }

    private fun landings(goal: BlockPos) = BlockPos
        .betweenClosed(goal.offset(-AROUND, -AROUND, -AROUND), goal.offset(AROUND, AROUND, AROUND))
        .asSequence()
        .filter(::stands)
        .map(BlockPos::immutable)
        .sortedBy { it.distSqr(goal) }
        .filter { at -> Direction.entries.any { looks(at.eyes, Vec3.atCenterOf(goal).relative(it, 0.49), goal) } }
        .take(MOST)
        .toList()

    private val BlockPos.eyes get() = Vec3(x + 0.5, y + 1.62, z + 0.5)

    private fun stands(at: BlockPos) = footing.stands(at.x, at.y, at.z)

    /** Whether an etherwarp from there takes you to [landing]: it has to hit the block that you stand on. */
    private fun sees(eyes: Vec3, landing: BlockPos): Boolean {
        val floor = landing.below()
        if (eyes.y < landing.y || !footing.isSolid(floor.x, floor.y, floor.z)) return false
        val top = Vec3.atBottomCenterOf(landing).add(0.0, 0.01, 0.0)
        return eyes.distanceTo(top) <= WARP && looks(eyes, top, floor)
    }

    private fun looks(from: Vec3, to: Vec3, block: BlockPos): Boolean {
        val looks = ceil(from.distanceTo(to) * LOOKS).toInt()
        return (0..looks).all { footing.isOpen(from.lerp(to, it.toDouble() / looks), block) }
    }

    private companion object {
        /** Blocks: how far an AOTE takes you, how far you then fall at most, and what you would rather walk. */
        const val REACH = 8
        const val FALL = 12
        const val WALKED = 3

        /** As long a walk is as good. */
        const val TELEPORTING = 20f
        const val WARPING = 30f
        const val BREAKING = 8f

        /** How far an etherwarp goes without a tuner, and how high your eyes are then. */
        const val WARP = 57.0
        const val SNEAKING_EYES = 1.27

        /** Landings: how far around the goal, how many, and one in how many places is asked whether it sees them. */
        const val AROUND = 5
        const val MOST = 12
        const val SPARSE = 3
        const val LOOKS = 4

        /** Eight ways around, level and up. */
        val WAYS = (0 until 8).flatMap { side ->
            listOf(0.0, PI / 6, PI / 3).map { up ->
                Vec3(cos(side * PI / 4) * cos(up), sin(up), sin(side * PI / 4) * cos(up))
            }
        }
    }
}
