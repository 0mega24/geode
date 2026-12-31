package dev.omega24.geode.module.paths

import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import net.minecraft.world.phys.Vec3

/** Several places have one name, such as the Travel Scrolls. The way leads to the one that is the least to walk now. */
class SameName {
    private var all = emptyList<NamedSpot>()
    private var now: NamedSpot? = null
    private var goal: Waypoint? = null

    fun lead(spots: List<NamedSpot>, from: Vec3): String? {
        val spot = nearest(spots, null, ways(from)) ?: return null
        all = spots.filter { it.name == spot.name }
        mark(spot)
        return Main.name(spot)
    }

    /** Another one has to be nearer by some blocks, or the way would turn around at each step in the middle. */
    fun tick(from: Vec3) {
        if (all.size < 2 || goal == null || goal !== Waypoints.goal) return
        val spot = turn(all, now, Routes.spots(), Routes.distances(from)) ?: return
        if (spot !== now) mark(spot)
    }

    private fun mark(spot: NamedSpot) {
        now = spot
        goal = Waypoints.mark(Main.name(spot), spot.at.below(), untilThere = true)
    }

    /** Without the map it is the straight line. */
    private fun ways(from: Vec3): (NamedSpot) -> Double {
        val far = Routes.distances(from) ?: return { it.at.distToCenterSqr(from) }
        val spots = Routes.spots()
        return { far[spots.indexOf(it)].toDouble() }
    }

    companion object {
        private const val MUCH = 10

        /** On another map, such as in the tunnels, none of them is [here], and the way stays until you are back. */
        fun turn(all: List<NamedSpot>, now: NamedSpot?, here: List<NamedSpot>, far: FloatArray?): NamedSpot? =
            if (far == null || !here.containsAll(all)) now else nearest(all, now) { far[here.indexOf(it)].toDouble() }

        fun nearest(all: List<NamedSpot>, now: NamedSpot?, way: (NamedSpot) -> Double): NamedSpot? {
            val best = all.minByOrNull(way) ?: return null
            return if (now != null && way(best) + MUCH > way(now)) now else best
        }
    }
}
