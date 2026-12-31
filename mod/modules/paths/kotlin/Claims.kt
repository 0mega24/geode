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

    /**
     * Where you stand before him and claim, so his look is enough: marks of others far behind would lie on him. And the
     * tick at which you saw each last.
     */
    private var close = emptySet<Spot>()
    private val lastSeen = HashMap<Spot, Int>()

    /** The way that we showed. It is offered once: when you end it, it stays away until the next claim. */
    private var way: Waypoint? = null
    private var wasOffered = false
    private var ticks = 0

    /** The emissaries that you see. */
    var people = emptyList<Player>()
        private set
    val isWaiting get() = places.isNotEmpty()

    /** The one that you are on the way to has the mark of the way. */
    fun marks(): List<Waypoint> {
        val goal = Waypoints.goal ?: return marks
        return marks.filterNot { it.at.closerThan(goal.at, BESIDE) }
    }

    fun forget() = show(emptyList())

    fun tick(game: Minecraft, isShown: Boolean, leads: Boolean) {
        if (++ticks % OFTEN != 0) return
        val now = if (isShown || leads) Work.emissaries(Stats.tab.commissions, Routes.spots()) else emptyList()
        if (now != places) show(now)
        if (!isWaiting) return
        look(game, if (isShown) places else emptyList())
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
        close = emptySet()
        lastSeen.clear()
        hush()
    }

    private fun lead(game: Minecraft) {
        if (wasOffered || Waypoints.goal != null) return
        val far = Routes.distances(game.player?.position() ?: return) ?: return
        Work.toNearest(places, far)
        way = Waypoints.goal
        wasOffered = true
    }

    /**
     * By their place and not by a name: the King is one too. Other players stand there as well. The map has the block
     * beside them, so the mark moves onto the one that is loaded.
     */
    private fun look(game: Minecraft, shown: List<Spot>) {
        val all = game.level
            ?.players()
            ?.filter(Mobs::isNpc)
            .orEmpty()
        val loaded = shown.map { spot ->
            fun away(npc: Player) = spot.at.below().distToCenterSqr(npc.position())
            all.minByOrNull(::away)?.takeIf { away(it) < BESIDE * BESIDE }
        }
        people = loaded.filterNotNull().filter(Mobs::canSee)
        val pairs = shown.zip(loaded)
        close = pairs.filter { (spot, npc) -> npc != null && isClose(game, spot, npc) }.mapTo(HashSet()) { it.first }
        marks = if (close.isNotEmpty()) {
            emptyList()
        } else {
            pairs.map { (spot, npc) ->
                Waypoint(spot.name, npc?.blockPosition() ?: spot.at.below(), Theme.green, isOneOfMany = true)
            }
        }
        hush()
    }

    private fun isClose(game: Minecraft, spot: Spot, npc: Player): Boolean {
        if (npc in people) lastSeen[spot] = ticks
        val unseen = ticks - (lastSeen[spot] ?: return false)
        return isClose(spot in close, game.player!!.distanceTo(npc), unseen)
    }

    /** The mark of the way stays, but its text would lie on his face. */
    private fun hush() {
        Waypoints.goal?.let { goal -> goal.isSilent = close.any { it.at.below() == goal.at } }
    }

    companion object {
        val LOOKS = listOf("off", "outline", "claim", "beam")
        val LINED = setOf("outline", "claim")

        /** Ticks from one look to the next, and how many blocks an emissary stands from his place on the map. */
        private const val OFTEN = 5
        private const val BESIDE = 3.0

        /** Blocks to him, and ticks without a clear view. It ends later than it begins, so nothing flickers. */
        fun isClose(was: Boolean, away: Float, unseen: Int) =
            if (was) away <= 24 && unseen < 20 else away <= 20 && unseen == 0
    }
}
