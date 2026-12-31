package dev.omega24.geode.module.paths

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.Graph
import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.game.Beam
import dev.omega24.geode.game.Beams.beams
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.game.WorldDrawing.scenery
import dev.omega24.geode.game.WorldRenderTweaks.glow
import dev.omega24.geode.hud.Theme
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.player.Player

/** The emissaries of this map, from when a commission is done until you claimed it. */
class Claims(private val part: Scope) {
    private var isDone = false
    private var look = "off"

    /** The map that [places] is from. All of its places are looked through only when it is another one. */
    private var from: Graph? = null
    private var places = emptyList<NamedSpot>()
    private var marks = emptyList<Waypoint>()

    /**
     * Where you stand before him and claim, so his look is enough: marks of others far behind would lie on him. And the
     * tick at which you saw each last.
     */
    private var close = emptySet<NamedSpot>()
    private val lastSeen = HashMap<NamedSpot, Int>()

    /** The way that we showed. It is offered once: when you end it, it stays away until the next claim. */
    private var way: Waypoint? = null
    private var wasOffered = false
    private var ticks = 0

    /** The emissaries that you see. */
    private var people = emptyList<Player>()
    private var lights = emptyList<Beam>()
    private val lit = Int2IntOpenHashMap()
    val isWaiting get() = places.isNotEmpty()

    /** The one that you are on the way to has the mark of the way. */
    private fun marks(): List<Waypoint> {
        val goal = Waypoints.goal ?: return marks
        return marks.filterNot { it.at.closerThan(goal.at, BESIDE) }
    }

    fun read(tab: TabList) {
        isDone = tab.commissions.any { it.percent >= 100 }
    }

    fun forget() {
        from = null
        show(emptyList())
    }

    fun tick(game: Minecraft, look: String, leads: Boolean) {
        if (++ticks % OFTEN != 0) return
        this.look = look
        val map = if (isDone && (look != "off" || leads)) Routes.graph else null
        if (map !== from) {
            from = map
            show(Work.emissaries(ScreenTextReader.tab.commissions, map?.spots.orEmpty()))
        }
        if (!isWaiting) return
        look(game, if (look == "off") emptyList() else places)
        if (leads) {
            lead(game)
        } else {
            Waypoints.clear(way)
            wasOffered = false
        }
    }

    private fun show(now: List<NamedSpot>) {
        Waypoints.clear(way)
        way = null
        wasOffered = false
        places = now
        marks = emptyList()
        people = emptyList()
        close = emptySet()
        lastSeen.clear()
        lights = emptyList()
        lit.clear()
        hush()
        part.stop()
        if (isWaiting) part.draw()
    }

    /** Only while one waits, so that else no frame asks for anything. */
    private fun Scope.draw() {
        waypoints { marks() }
        glow(lit)
        beams { lights }
        scenery {
            if (look == "claim") people.forEach { text("§aClaim", it.position().add(0.0, ABOVE, 0.0)) }
        }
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
    private fun look(game: Minecraft, shown: List<NamedSpot>) {
        val all = game.level
            ?.players()
            ?.filter(Mobs::isNpc)
            .orEmpty()
        val loaded = shown.map { spot ->
            fun away(npc: Player) = spot.at.below().distToCenterSqr(npc.position())
            all.minByOrNull(::away)?.takeIf { away(it) < BESIDE * BESIDE }
        }
        people = loaded.filterNotNull().filter(Mobs::canSee)
        lights = if (look == "beam") people.map { Beam(it, Theme.green, HIGH) } else emptyList()
        lit.clear()
        if (look == "outline" || look == "claim") people.forEach { lit.put(it.id, Theme.green) }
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

    private fun isClose(game: Minecraft, spot: NamedSpot, npc: Player): Boolean {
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

        /** Blocks: how high the light on an emissary is, and where the word stands: above his name. */
        private const val HIGH = 8
        private const val ABOVE = 2.9

        /** Ticks from one look to the next, and how many blocks an emissary stands from his place on the map. */
        private const val OFTEN = 5
        private const val BESIDE = 3.0

        /** Blocks to him, and ticks without a clear view. It ends later than it begins, so nothing flickers. */
        fun isClose(was: Boolean, away: Float, unseen: Int) =
            if (was) away <= 24 && unseen < 20 else away <= 20 && unseen == 0
    }
}
