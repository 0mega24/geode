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
