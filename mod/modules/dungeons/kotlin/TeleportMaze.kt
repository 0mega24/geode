package dev.omega24.geode.module.dungeons

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.PositionMoveRotation
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.atan2

/** Which pad to take. The places and the idea are from Odin (BSD-3-Clause). */
class TeleportMaze(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private val search = PadSearch(PadSearch.PADS.map { (x, z) -> world(x, PadSearch.FLOOR, z) })
    private var before = Vec3.ZERO
    private var next: AABB? = null
    private var exit: AABB? = null

    override fun tick() {
        before = Minecraft.getInstance().player?.position() ?: return
    }

    override fun jumped(to: PositionMoveRotation) {
        search.jump(before, to)
        next = search.next?.let(::AABB)
        exit = search.exit?.takeIf { it != search.next }?.let(::AABB)
    }

    override fun Brush.draw() {
        exit?.let { after(it, "2") }
        next?.let {
            now(it, "1")
            val you = game.player?.getPosition(game.deltaTracker.getGameTimeDeltaPartialTick(true)) ?: return
            way(you, listOf(it.bottomCenter))
        }
    }
}

/**
 * The way out of the maze: after each jump you look at the pad that leads there, so it lies on each of those lines.
 * [pads] are four for each of the seven cells, then the end and the start.
 */
class PadSearch(private val pads: List<BlockPos>) {
    private val used = HashSet<BlockPos>()
    private var left = pads

    /** In the cell where you are. */
    var next: BlockPos? = null
        private set

    /** Null while it can be one of several. */
    val exit get() = left.singleOrNull()

    /** [before] is where you stood until then. */
    fun jump(before: Vec3, to: PositionMoveRotation) {
        val at = to.position()
        if (at.x % HALF != 0.0 || at.y != FLOOR + HALF || at.z % HALF != 0.0) return
        val now = listOfNotNull(near(at), near(before))
        used += now
        val seen = seen(at, to)
        left = left.filter { it in seen && it !in used }
        if (left.isEmpty()) {
            used.clear()
            used += now
            left = seen - now.toSet()
        }
        next = next(at, to.yRot())
    }

    private fun seen(at: Vec3, to: PositionMoveRotation): List<BlockPos> {
        val end = at.add(Vec3.directionFromRotation(0f, to.yRot()).scale(FAR))
        return pads.filter { AABB(it).inflate(BESIDE, 0.0, BESIDE).clip(at, end).isPresent }
    }

    private fun next(at: Vec3, yaw: Float): BlockPos? {
        val here = pads.indexOf(near(at))
        if (here !in 0 until CELLS * 4) return null
        val cell = pads.subList(here / 4 * 4, here / 4 * 4 + 4).filter { it !in used }
        return cell.firstOrNull { it in left } ?: cell.minByOrNull {
            val turn = Math.toDegrees(atan2(it.z + HALF - at.z, it.x + HALF - at.x)) - 90 - yaw
            abs(Math.floorMod(turn.toInt() + 180, 360) - 180)
        }
    }

    private fun near(at: Vec3) = pads
        .filter { AABB(it).inflate(NEAR, 1.0, NEAR).contains(at) }
        .minByOrNull { Vec3.atCenterOf(it).distanceToSqr(at) }

    companion object {
        const val FLOOR = 69
        private const val HALF = 0.5
        private const val FAR = 32.0
        private const val BESIDE = 0.75
        private const val NEAR = 1.5
        private const val CELLS = 7

        val PADS = listOf(
            listOf(4 to 12, 4 to 6, 10 to 12, 10 to 6),
            listOf(4 to 20, 4 to 14, 10 to 20, 10 to 14),
            listOf(4 to 28, 4 to 22, 10 to 28, 10 to 22),
            listOf(12 to 28, 12 to 22, 18 to 28, 18 to 22),
            listOf(20 to 28, 20 to 22, 26 to 28, 26 to 22),
            listOf(26 to 20, 26 to 14, 20 to 20, 20 to 14),
            listOf(26 to 12, 26 to 6, 20 to 12, 20 to 6),
            listOf(15 to 14, 15 to 12),
        ).flatten()
    }
}
