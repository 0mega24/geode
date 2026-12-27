package dev.omega24.geode.module.paths

import dev.omega24.geode.data.Spot
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.Waypoints
import net.minecraft.client.Minecraft

/** Where a commission can be done: at the known place whose name stands in the name of the commission. */
object Work {
    private val CODES = Regex("§.")

    /** The Crystal Hollows are made anew each time, so its map knows no places for them. */
    private val MAPS = setOf("dwarven_mines", "glacite_tunnels")

    /** The longest name says the most: `Glacite Walker` and not `Glacite`. People are no place to mine. */
    fun spots(commission: String, all: List<Spot>): List<Spot> {
        val fitting = all.filter { spot ->
            val name = spot.name.replace(CODES, "")
            name.length > 3 && "npc" !in spot.tags && " $name " in " $commission "
        }
        val longest = fitting.maxOfOrNull { it.name.replace(CODES, "").length }
        return fitting.filter { it.name.replace(CODES, "").length == longest }
    }

    /** Marks the nearest place on foot for one that is open, or an emissary when one is ready and none is open. */
    fun next(typed: String): String {
        if (Routes.map !in MAPS) return "§cOnly in the Dwarven Mines and the Glacite Tunnels"
        val feet = Minecraft.getInstance().player?.position() ?: return "§cYou are nowhere"
        val all = Stats.tab.commissions.filter { it.name.contains(typed, ignoreCase = true) }
        if (all.isEmpty()) return "§cNo such commission in the tab list"
        val (done, open) = all.partition { it.percent >= 100 }
        val spots = Routes.spots()
        val far = Routes.distances(feet) ?: return "§7The map is not ready yet"

        fun nearest(among: List<Spot>) = among.minByOrNull { far[spots.indexOf(it)] }
        val found = open
            .mapNotNull { work -> nearest(spots(work.name, spots))?.let { work to it } }
            .minByOrNull { (_, spot) -> far[spots.indexOf(spot)] }
        if (found != null) return mark(found.second, found.first)
        if (done.isEmpty()) return "§7No known place for §f${open.joinToString { it.name }}"
        val emissary = nearest(spots.filter { it.name.startsWith("Emissary") }) ?: return "§7No emissary on this map"
        return mark(emissary, null)
    }

    private fun mark(spot: Spot, work: TabList.Commission?): String {
        val name = spot.name.replace(CODES, "")
        Waypoints.mark(name, spot.at.below(), where = Boards.place.island, untilThere = true)
        return if (work == null) "§7To §f$name§7 to claim" else "§7To §f$name §7for §f${work.name}"
    }
}
