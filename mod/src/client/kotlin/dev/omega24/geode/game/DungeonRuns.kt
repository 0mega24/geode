package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues

/**
 * The runs of the Catacombs and of Kuudra that you win, by floor and tier. The lines are those of DungeonApi and KuudraApi
 * of SkyHanni (LGPL-2.1).
 */
object DungeonRuns {
    private val FLOORS by HypixelValues.rows("counts.dungeon_runs", columns = 1) { it.single() }
    val tiers by HypixelValues.rows("counts.kuudra_runs", columns = 1) { it.single() }
    private val END by HypixelValues.pattern("counts.dungeon_end")
    private val WON by HypixelValues.pattern("counts.dungeon_won")
    private val TIER by HypixelValues.pattern("counts.kuudra_tier")
    private val DOWN by HypixelValues.pattern("counts.kuudra_won")

    val names get() = FLOORS + tiers

    /** The floor or the tier that you are in, as far as something said it. */
    private var run: String? = null

    /** The same lines come again when you ask for the extra stats, and a world has one run. */
    private var isWon = false

    /** Calls [count] with the name of each run that you win, as long as [scope] lives. */
    fun follow(scope: Scope, count: (String) -> Unit) = with(scope) {
        Chats.heard.listen { won(it.plain)?.let(count) }
        Boards.settled.listen { enter(it.area) }
        GameEvents.world.listen { leave() }
    }

    fun enter(area: String) {
        val tier = TIER
            .find(area)
            ?.groupValues
            ?.get(1)
            ?.toInt() ?: return
        run = tiers.getOrNull(tier - 1)
    }

    fun leave() {
        run = null
        isWon = false
    }

    /** The run that is won with this [line], once. */
    fun won(line: String): String? {
        END.find(line)?.let { run = floor(it) }
        if (isWon || !(WON.containsMatchIn(line) || DOWN.matches(line))) return null
        isWon = run != null
        return run
    }

    private fun floor(end: MatchResult): String {
        val (master, floor) = end.destructured
        val mode = if (master.isEmpty()) "Catacombs" else "Master Mode"
        return "$mode ${roman(floor)?.let { "Floor $it" } ?: "Entrance"}"
    }
}
