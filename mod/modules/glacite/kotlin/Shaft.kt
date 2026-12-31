package dev.omega24.geode.module.glacite

import dev.omega24.geode.data.HypixelValues

/** Which mineshaft it is, by the code in the sidebar; names from MineshaftDetection of SkyHanni (LGPL-2.1). */
object Shaft {
    private val KINDS = mapOf(
        "TOPA" to "§eTopaz",
        "SAPP" to "§9Sapphire",
        "AMET" to "§5Amethyst",
        "AMBE" to "§6Amber",
        "JADE" to "§aJade",
        "TITA" to "§7Titanium",
        "UMBE" to "§6Umber",
        "TONGUE" to "§8Tungsten",
        "FAIR" to "§fVanguard",
        "RUBY" to "§cRuby",
        "ONYX" to "§8Onyx",
        "AQUA" to "§9Aquamarine",
        "CITR" to "§eCitrine",
        "PERI" to "§2Peridot",
        "JASP" to "§dJasper",
        "OPAL" to "§fOpal",
        "LITT" to "§bLittlefoot's Den",
    )

    /** Of these there is only one without a crystal. */
    private val SINGLE = setOf("TITA", "UMBE", "TONGUE", "FAIR", "JASP", "OPAL", "LITT")
    private val CODE by HypixelValues.pattern("mining.shaft_code")

    /** `§cRuby Crystal`, `§eTopaz 2`; null outside of a mineshaft. The lines have no colours. */
    fun read(sidebar: List<String>) = sidebar.firstNotNullOfOrNull { line ->
        CODE.find(line)?.destructured?.let { (gem, kind) ->
            KINDS[gem]?.let {
                when {
                    kind == "C" -> "$it Crystal"
                    gem in SINGLE -> it
                    else -> "$it $kind"
                }
            }
        }
    }
}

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

        /** By the id of the item on the head. */
        fun wearing(helmet: String) =
            HELMET.find(helmet)?.let { found -> entries[found.groupValues.drop(1).indexOfFirst(String::isNotEmpty)] }

        fun of(name: String) = entries.firstOrNull { it.title.equals(name, ignoreCase = true) }

        /** Each kind in the tab list, with how many are open and how many there are. */
        fun read(tab: List<String>): Map<Corpse, Pair<Int, Int>> = tab
            .mapNotNull { line ->
                val (name, not) = LINE.find(line)?.destructured ?: return@mapNotNull null
                of(name)?.let { it to not.isEmpty() }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, open) -> open.count { it } to open.size }
    }
}
