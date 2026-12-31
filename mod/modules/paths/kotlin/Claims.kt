package dev.omega24.geode.module.paths

import dev.omega24.geode.data.Spot
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.player.Player

/** The emissaries of this map, from when a commission is done until you claimed it. */
class Claims {
    private var places = emptyList<Spot>()
    private var marks = emptyList<Waypoint>()

    /** The way that we showed. It is offered once: when you end it, it stays away until the next claim. */
    private var way: Waypoint? = null
    private var wasOffered = false
    private var ticks = 0

    /** The emissaries that you see. */
    var people = emptyList<Player>()
        private set
    val isWaiting get() = places.isNotEmpty()

    /** The one that you are on the way to has the mark of the way. */
    fun marks() = if (marks.isEmpty()) marks else marks.filter { it.at != Waypoints.goal?.at }

    fun forget() = show(emptyList())

    fun tick(game: Minecraft, isShown: Boolean, leads: Boolean) {
        if (++ticks % OFTEN != 0) return
        val now = if (isShown || leads) Work.emissaries(Stats.tab.commissions, Routes.spots()) else emptyList()
        if (now != places) show(now)
        if (!isWaiting) return
        if (!isShown) {
            marks = emptyList()
        } else if (marks.isEmpty()) {
            marks = places.map { Waypoint(it.name, it.at.below(), Theme.green, isOneOfMany = true) }
        }
        people = seen(game)
        if (leads) {
            lead(game)
        } else {
            Waypoints.clear(way)
            wasOffered = false
        }
    }

    private fun show(now: List<Spot>) {
        Waypoints.clear(way)
        way = null
        wasOffered = false
        places = now
        marks = emptyList()
        people = emptyList()
    }

    private fun lead(game: Minecraft) {
        if (wasOffered || Waypoints.goal != null) return
        val far = Routes.distances(game.player?.position() ?: return) ?: return
        Work.toNearest(places, far)
        way = Waypoints.goal
        wasOffered = true
    }

    /** By their place and not by a name: the King is one too. Other players stand there as well. */
    private fun seen(game: Minecraft): List<Player> {
        val all = game.level
            ?.players()
            ?.filter(Mobs::isNpc)
            .orEmpty()
        return marks
            .mapNotNull { mark ->
                all
                    .minByOrNull { mark.at.distToCenterSqr(it.position()) }
                    ?.takeIf { mark.at.distToCenterSqr(it.position()) < BESIDE * BESIDE }
            }.filter(Mobs::canSee)
    }

    companion object {
        val LOOKS = listOf("off", "outline", "claim", "beam")
        val LINED = setOf("outline", "claim")

        /** Ticks from one look to the next, and how many blocks an emissary stands from his place on the map. */
        private const val OFTEN = 5
        private const val BESIDE = 3.0
    }
}
