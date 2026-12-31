package dev.omega24.geode.module.nucleus

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.hud.Theme
import net.minecraft.core.BlockPos

/**
 * A place of the Crystal Hollows, which stands somewhere else in each lobby. You are there when the sidebar says its
 * name, or when [said] is in a line of the chat; from MiningLocationLabel of Skyblocker (LGPL-3.0).
 */
enum class Place(val title: String, val said: String?, val color: () -> Int, val isSmall: Boolean = false) {
    TEMPLE("Jungle Temple", "Kalhuiki Door Guardian", { Theme.purple }),
    DIVAN("Mines of Divan", "Jade", { Theme.green }),
    QUEEN("Goblin Queen's Den", "Amber", { Theme.coins }),
    CITY("Lost Precursor City", "Sapphire", { Theme.aqua }),
    KHAZAD("Khazad-dûm", "Topaz", { Theme.yellow }),
    LAIR("Dragon's Lair", "Golden Dragon", { Theme.coins }),
    GROTTO("Fairy Grotto", null, { Theme.pink }, true),
    CORLEONE("Corleone", null, { Theme.text }, true),
    YOLKAR("King Yolkar", "King Yolkar", { Theme.red }, true),
    ODAWA("Odawa", "Odawa", { Theme.pink }, true),
    GUARDIAN("Key Guardian", null, { Theme.quiet }, true),
    XALX("Xalx", "Xalx", { Theme.green }, true),
}

/**
 * Those where you have been in this lobby; nothing is known before you were there. After CrystalsLocationsManager of
 * Skyblocker (LGPL-3.0), without its server.
 */
class Places {
    val found = LinkedHashMap<Place, BlockPos>()
    private val exact = HashSet<Place>()
    var signs = emptyList<Waypoint>()
        private set

    /** Where you came in, until something is said in the middle of it. */
    fun enter(area: String, at: BlockPos) {
        val place = Place.entries.firstOrNull { it.title == area } ?: return
        if (place !in found) put(place, at)
    }

    fun hear(line: String, at: BlockPos) {
        val said = LINE
            .find(line)
            ?.groupValues
            ?.drop(1)
            ?.firstOrNull { it.isNotEmpty() } ?: return
        val place = Place.entries.firstOrNull { it.said == said } ?: return
        if (exact.add(place)) put(place, at)
    }

    fun clear() {
        found.clear()
        exact.clear()
        signs = emptyList()
    }

    private fun put(place: Place, at: BlockPos) {
        found[place] = at
        signs = found.map { (one, where) -> Waypoint(one.title, where, one.color()) }
    }

    private companion object {
        val LINE by HypixelValues.pattern("chat.hollows_place")
    }
}
