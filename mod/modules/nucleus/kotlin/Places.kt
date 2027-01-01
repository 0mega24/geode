package dev.omega24.geode.module.nucleus

import dev.omega24.geode.data.Coordinates
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Channel
import dev.omega24.geode.game.PlayerChat
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.hud.Theme
import net.minecraft.core.BlockPos

/**
 * A place of the Crystal Hollows, which stands somewhere else in each lobby. You are there when the sidebar says its
 * name, or when one of [said] speaks or is in a line of the chat; who stands there has such a name too. Players write
 * one of [called]. From MiningLocationLabel of Skyblocker (LGPL-3.0), and CrystalHollowsEntityAnchor and
 * CrystalHollowsStructure of waypointer (GPL-3.0).
 */
enum class Place(
    val title: String,
    val color: () -> Int,
    private val said: Set<String>,
    called: String,
    val isSmall: Boolean = false,
) {
    TEMPLE("Jungle Temple", { Theme.purple }, setOf("Kalhuiki Door Guardian"), "temple|jt"),
    DIVAN("Mines of Divan", { Theme.green }, Detector.KEEPERS.keys + "Jade", "divan"),
    QUEEN("Goblin Queen's Den", { Theme.coins }, setOf("Goblin Queen", "Amber"), "queen|queens|gqd"),
    CITY("Lost Precursor City", { Theme.aqua }, setOf("Professor Robot", "Sapphire"), "city|lpc"),
    KHAZAD("Khazad-dûm", { Theme.yellow }, setOf("Bal", "Topaz"), "khazad|bal"),
    LAIR("Dragon's Lair", { Theme.coins }, setOf("Golden Dragon"), "dragon|dragons|lair"),
    GROTTO("Fairy Grotto", { Theme.pink }, emptySet(), "fairy|grotto", true),
    CORLEONE("Corleone", { Theme.text }, setOf("Boss Corleone"), "corleone", true),
    YOLKAR("King Yolkar", { Theme.red }, setOf("King Yolkar"), "yolkar|king", true),
    ODAWA("Odawa", { Theme.pink }, setOf("Odawa"), "odawa", true),
    GUARDIAN("Key Guardian", { Theme.quiet }, setOf("Key Guardian"), "key guardian", true),
    XALX("Xalx", { Theme.green }, setOf("Xalx"), "xalx", true),
    ;

    private val words = Regex("""\b(?:$called)\b""", RegexOption.IGNORE_CASE)

    companion object {
        fun said(name: String) = entries.firstOrNull { name in it.said }

        fun called(text: String) = entries.firstOrNull { it.words.containsMatchIn(text) }
    }
}

/**
 * Those of this lobby that you know: where you have been, who you see, and what players write. Nothing is known
 * before. After CrystalsLocationsManager of Skyblocker (LGPL-3.0) and CrystalHollowsTracker of waypointer (GPL-3.0),
 * without their servers.
 */
class Places {
    /** Where it is known from. A later one is better than those before it, and only a better one moves a place. */
    private enum class Source { STRANGER, FRIEND, ENTERED, MET }

    val found = LinkedHashMap<Place, BlockPos>()
    private val sources = HashMap<Place, Source>()
    var signs = emptyList<Waypoint>()
        private set

    /** Where you came in, until you meet someone in the middle of it. */
    fun enter(area: String, at: BlockPos) {
        put(Place.entries.firstOrNull { it.title == area } ?: return, at, Source.ENTERED)
    }

    fun hear(line: String, at: BlockPos) {
        val said = LINE
            .find(line)
            ?.groupValues
            ?.drop(1)
            ?.firstOrNull { it.isNotEmpty() } ?: return
        put(Place.said(said) ?: return, at, Source.MET)
    }

    /** Someone with this [tag] over the head stands at [at]. Who is behind a wall stays unknown. */
    fun see(tag: String, at: BlockPos, isInSight: () -> Boolean) {
        val name = TAG.find(tag)?.groupValues?.get(1) ?: return
        val place = Place.said(name) ?: return
        if (isInSight()) put(place, Detector.KEEPERS[name]?.let { at.offset(it) } ?: at, Source.MET)
    }

    /** `Jungle Temple: 300 90 400`, or more of them in one message as SBE writes it: `Divan@-300,90,400\nCity@-...`. */
    fun told(talk: PlayerChat) {
        val source = if (talk.channel == Channel.ALL) Source.STRANGER else Source.FRIEND
        for (part in talk.text.split("\\n")) {
            val at = Coordinates.readLine(part.replace("@-", " "))?.first ?: continue
            if (at.x in HollowsMap.SIDES && at.z in HollowsMap.SIDES && at.y in HEIGHTS) {
                put(Place.called(part) ?: continue, at, source)
            }
        }
    }

    fun clear() {
        found.clear()
        sources.clear()
        signs = emptyList()
    }

    /** What you only heard of has a question mark. */
    private fun put(place: Place, at: BlockPos, source: Source) {
        val known = sources[place]
        if (known != null && known >= source) return
        sources[place] = source
        found[place] = at
        signs = found.map { (one, where) ->
            val isSure = sources.getValue(one) >= Source.ENTERED
            Waypoint(if (isSure) one.title else "${one.title}?", where, one.color())
        }
    }

    private companion object {
        val LINE by HypixelValues.pattern("chat.hollows_place")
        val TAG by HypixelValues.pattern("mobs.hollows_tag")
        val HEIGHTS = 31..188
    }
}
