package dev.omega24.geode.game

import dev.omega24.geode.data.Tools
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3

/**
 * Keeps the way to one place while you walk it. The search runs beside the game: when the goal changes, when you leave
 * the line, and when the part that is worked out ends soon.
 */
class RouteUpdater {
    /** The point of the line that is nearest to you, and the points behind it. */
    var here: Vec3 = Vec3.ZERO
        private set
    var next = 0
        private set
    var route: Route? = null
        private set
    private var goal: BlockPos? = null
    private var isBusy = false
    private var ticks = 0
    private var walked = 0.0

    /** What is left to walk, in blocks. */
    val left get() = route?.let { (it.left - walked).toInt().coerceAtLeast(0) }

    fun forget() {
        route = null
        goal = null
    }

    /** With [tools] the way may need them, and there is no map of the island in it. */
    fun tick(game: Minecraft, to: BlockPos?, ahead: Int, tools: Tools? = null) {
        val player = game.player
        val level = game.level
        if (to == null || player == null || level == null) return forget()
        if (to != goal) {
            route = null
            goal = to
            ticks = 0
        }
        val feet = player.position()
        val away = route?.let { move(it, feet) }
        ticks++
        val isDue = when {
            away == null -> ticks % SLOW == 1

            // In the air you are above the line, so wait until you stand.
            away > OFF -> player.onGround() || away > LOST

            route?.isWhole == false -> rest() < ahead / 2.0

            else -> ticks % LATE == 0
        }
        if (!isDue || isBusy) return
        isBusy = true
        val done = { found: Route? ->
            isBusy = false
            if (goal == to && game.level === level) begin(found, feet)
        }
        if (tools == null) Routes.find(level, feet, to, ahead, done) else Routes.find(level, feet, to, tools, done)
    }

    private fun begin(found: Route?, feet: Vec3) {
        route = found
        next = 1
        here = found?.points?.firstOrNull() ?: feet
        walked = 0.0
    }

    /** Moves along the line, never back, and tells how far you are from it. */
    private fun move(route: Route, feet: Vec3): Double {
        var least = Double.MAX_VALUE
        var place = next
        var at = here
        var gone = 0.0
        var before = here
        for (i in next..minOf(next + LOOK, route.points.lastIndex)) {
            val end = route.points[i]
            val near = nearest(before, end, feet)
            val distance = near.distanceTo(feet)
            if (distance < least) {
                least = distance
                place = i
                at = near
                gone = pieces(route, i, near)
            }
            before = end
        }
        if (least == Double.MAX_VALUE) return here.distanceTo(feet)
        walked += gone
        next = place
        here = at
        return least
    }

    private fun pieces(route: Route, to: Int, end: Vec3): Double {
        var from = here
        var sum = 0.0
        for (i in next..<to) {
            sum += from.distanceTo(route.points[i])
            from = route.points[i]
        }
        return sum + from.distanceTo(end)
    }

    private fun rest(): Double {
        val points = route?.points ?: return 0.0
        return pieces(route!!, points.lastIndex, points.last())
    }

    private fun nearest(from: Vec3, to: Vec3, at: Vec3): Vec3 {
        val line = to.subtract(from)
        val length = line.lengthSqr()
        return if (length < 1e-6) from else from.lerp(to, (at.subtract(from).dot(line) / length).coerceIn(0.0, 1.0))
    }

    private companion object {
        const val OFF = 3.5
        const val LOST = 8.0
        const val LOOK = 12

        /** Ticks: until it tries again without a way, and until it looks again as blocks may have come. */
        const val SLOW = 20
        const val LATE = 60
    }
}
