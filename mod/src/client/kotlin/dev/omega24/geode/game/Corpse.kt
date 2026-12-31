package dev.omega24.geode.game

import dev.omega24.geode.data.HypixelValues

/** The four kinds of corpses, in the order of the pattern of their helmets; from CorpseType of SkyHanni (LGPL-2.1). */
enum class Corpse(val title: String, val color: Char) {
    LAPIS("Lapis", '9'),
    UMBER("Umber", '6'),
    TUNGSTEN("Tungsten", '7'),
    VANGUARD("Vanguard", 'f'),
    ;

    companion object {
        private val LINE by HypixelValues.pattern("mining.corpse")
        private val HELMET by HypixelValues.pattern("mining.corpse_helmet")
        private val LOOT by HypixelValues.pattern("mining.corpse_loot")

        /** By the id of the item on the head. */
        fun wearing(helmet: String) =
            HELMET.find(helmet)?.let { found -> entries[found.groupValues.drop(1).indexOfFirst(String::isNotEmpty)] }

        /** The one that you just opened, by the line that only you get. */
        fun opened(line: String) = LOOT.find(line)?.let { of(it.groupValues[1]) }

        private fun of(name: String) = entries.firstOrNull { it.title.equals(name, ignoreCase = true) }

        /** Each kind in the tab list, with how many are open and how many there are. */
        fun read(tab: List<String>): Map<Corpse, Pair<Int, Int>> = tab
            .mapNotNull { line ->
                val (name, not) = LINE.find(line)?.destructured ?: return@mapNotNull null
                of(name)?.let { it to not.isEmpty() }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, open) -> open.count { it } to open.size }
    }
}
