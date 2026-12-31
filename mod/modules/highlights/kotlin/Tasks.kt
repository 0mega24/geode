package dev.omega24.geode.module.highlights

import dev.omega24.geode.data.HypixelValues

/** Which mobs a commission wants. The idea is from HighlightMiningCommissionMobs of SkyHanni (LGPL-2.1). */
object Tasks {
    private val KIND = Regex(" (?:Slayer|Puncher)$")

    /** Hypixel names these by a word that is not over the mob: the members are from its item data and recordings. */
    private val GOBLINS by HypixelValues.pattern("mining.goblins")
    private val ELUSIVE by HypixelValues.pattern("mining.elusive_goblins")
    private val TREASURITES by HypixelValues.pattern("mining.treasurites")

    /** `Glacite Walker Slayer` wants each `Glacite Walker`. */
    fun isFor(commission: String, mob: String): Boolean {
        val wanted = commission.replace(KIND, "")
        return wanted != commission && when (wanted) {
            "Goblin" -> GOBLINS.matches(mob)
            "Elusive Goblin" -> ELUSIVE.matches(mob)
            "Team Treasurite Member" -> TREASURITES.matches(mob)
            else -> mob == wanted
        }
    }
}
