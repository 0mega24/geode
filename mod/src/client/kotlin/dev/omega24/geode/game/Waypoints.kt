package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Scenery.scenery
import dev.omega24.geode.hud.Theme
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.sqrt

/** A place to go to. It shows through walls, because it is about the way and not about what is there. */
class Waypoint(val name: String, val at: BlockPos, val color: Int) {
    val middle: Vec3 = Vec3.atCenterOf(at)
}

/** Boxes with a name and the distance, in the world. Each module hands out its own. */
object Waypoints {
    private var marked: Waypoint? = null
    private var island = ""

    /** Shows the way to this place on the island where you are, until you use the block there or mark another. */
    fun mark(name: String, at: BlockPos, area: String = Boards.place.area) {
        marked = Waypoint(name, at, Theme.aqua)
        island = area
    }

    internal fun start(scope: Scope) = with(scope) {
        Incoming.usedBlock.listen { at -> if (marked?.at?.closerThan(at, 2.0) == true) marked = null }
        waypoints { listOfNotNull(marked.takeIf { Boards.place.area == island }) }
    }

    /** [list] is asked in every frame, so it should only hand out what is known. */
    fun Scope.waypoints(list: () -> List<Waypoint>) = scenery { list().forEach { draw(it) } }

    /** Fog hides what is far, so that is drawn at [NEAR] and smaller, which looks the same. */
    private fun Brush.draw(waypoint: Waypoint) {
        val distance = waypoint.middle.distanceTo(eye)
        val share = (NEAR / distance).coerceAtMost(1.0)

        fun near(point: Vec3) = eye.add(point.subtract(eye).scale(share))
        val color = waypoint.color or 0xFF000000.toInt()
        box(AABB.ofSize(near(waypoint.middle), share, share, share), color, through = true)
        if (distance > TALL) {
            val top = waypoint.middle.add(0.0, 0.5, 0.0)
            line(near(top), near(top.add(0.0, HEIGHT, 0.0)), color, through = true)
        }
        // Far away the name grows, so it can always be read.
        val size = if (share < 1) FAR_TEXT else (sqrt(distance) * GROWTH).coerceAtLeast(LEAST)
        val above = waypoint.middle.add(0.0, 0.8 + size / share, 0.0)
        text("§f${waypoint.name} §7${distance.toInt()}m", near(above), size.toFloat(), through = true)
    }

    private const val TALL = 12.0
    private const val HEIGHT = 60.0
    private const val NEAR = 32.0
    private const val GROWTH = 0.22
    private const val LEAST = 0.4
    private const val FAR_TEXT = 1.7
}
