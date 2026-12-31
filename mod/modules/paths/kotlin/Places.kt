package dev.omega24.geode.module.paths

import dev.omega24.geode.core.log
import dev.omega24.geode.data.Graph
import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Commissions
import dev.omega24.geode.game.Happening
import dev.omega24.geode.game.IslandEvents
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.bossBars
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3

/** Signs where your open commissions are done. After CommissionLabels of Skyblocker (LGPL-3.0). */
class Places {
    private var shown = emptyList<Waypoint>()
    private var close = emptySet<NamedSpot>()
    private val unknown = HashSet<String>()
    private var ticks = 0

    /** What they were worked out for. The way on foot is asked again only when one of it is another. */
    private var from: List<Any?> = emptyList()

    /** The place that you are on the way to has the mark of the way. */
    val marks get() = Waypoints.goal?.let { goal -> shown.filterNot { it.at == goal.at } } ?: shown

    fun forget() {
        shown = emptyList()
        close = emptySet()
        from = emptyList()
    }

    fun tick(game: Minecraft, which: String) {
        if (++ticks % OFTEN != 0) return
        val map = Routes.graph
        val feet = game.player?.position()
        val open = if (which == "off" || Routes.map !in Work.MAPS) emptyList() else Commissions.open().map { it.name }
        if (open.isEmpty() || map == null || feet == null) {
            if (from.isNotEmpty()) forget()
            return
        }
        val event = game.bossBars.firstNotNullOfOrNull(IslandEvents::bar)
        val area = Boards.place.area
        val now = listOf(map, which, open, event?.copy(left = ""), area, game.player?.blockPosition())
        if (now == from) return
        from = now
        shown = signs(map, open, event, area, feet, which == "nearest")
    }

    private fun signs(map: Graph, open: List<String>, event: Happening?, area: String, feet: Vec3, one: Boolean) =
        open
            .map { it to of(it, map.spots, event) }
            .onEach { (work, spots) -> if (spots.isEmpty()) miss(work) }
            .let { all ->
                close = all.flatMap { it.second }.filterTo(HashSet()) { isClose(it in close, it, area, feet) }
                val far = Routes.distances(feet) ?: return@let emptyList()
                all.flatMap { (work, spots) -> left(spots, close, far, map, one).map { it to work } }
            }.groupBy({ it.first }, { it.second })
            .map { (spot, work) ->
                val name = work.singleOrNull() ?: spot.name.replace(Work.CODES, "")
                Waypoint(name, spot.at.below(), Theme.aqua, isOneOfMany = true)
            }

    /** Where you do one already, the nearest other place for it is of no use. */
    private fun left(spots: List<NamedSpot>, close: Set<NamedSpot>, far: FloatArray, map: Graph, one: Boolean) = when {
        !one -> spots - close
        spots.any(close::contains) -> emptyList()
        else -> listOfNotNull(spots.minByOrNull { far[map.spots.indexOf(it)] })
    }

    private fun miss(work: String) {
        if (unknown.add(work)) log.info("No place is known for the commission {}", work)
    }

    companion object {
        val WHICH = listOf("off", "nearest", "all")
        private const val OFTEN = 10

        /** An event is where its boss bar says, and nowhere without one. */
        fun of(commission: String, spots: List<NamedSpot>, event: Happening?): List<NamedSpot> {
            val zone = event?.takeIf { it.zone.isNotEmpty() && it.name.replace(Work.CODES, "") in commission }?.zone
                ?: return Work.spots(commission, spots)
            return spots.filter { it.name.equals(zone, ignoreCase = true) }
        }

        /** You stand in that area, or at that vein. It ends later than it begins, so nothing flickers. */
        fun isClose(was: Boolean, spot: NamedSpot, area: String, feet: Vec3) =
            spot.name.replace(Work.CODES, "") == area || spot.at.closerToCenterThan(feet, if (was) 24.0 else 20.0)
    }
}
