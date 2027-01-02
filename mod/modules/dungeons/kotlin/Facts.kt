package dev.omega24.geode.module.dungeons

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Times
import kotlin.math.roundToInt

/** What the tab list and the sidebar say about the run. */
data class Facts(
    /** All that the party found. */
    val secrets: Int = 0,
    /** In percent of all that there are. */
    val secretShare: Double = 0.0,
    /** Null before the first one is found. */
    val allSecrets: Int? = null,
    val crypts: Int = 0,
    /** How many are done. */
    val rooms: Int = 0,
    /** Null before the first one is done. */
    val allRooms: Int? = null,
    val deaths: Int = 0,
    val puzzles: Puzzles = Puzzles(),
    /** Null before the run begins. */
    val seconds: Int? = null,
    val keys: Keys = Keys(),
) {
    data class Puzzles(val open: Int = 0, val failed: Int = 0)

    data class Keys(val hasBlood: Boolean = false, val wither: Int = 0)

    companion object {
        private val SECRETS by HypixelValues.pattern("dungeon.secrets")
        private val SHARE by HypixelValues.pattern("dungeon.secret_share")
        private val CRYPTS by HypixelValues.pattern("dungeon.crypts")
        private val ROOMS by HypixelValues.pattern("dungeon.rooms")
        private val DEATHS by HypixelValues.pattern("dungeon.deaths")
        private val PUZZLE by HypixelValues.pattern("dungeon.puzzle")
        private val CLEARED by HypixelValues.pattern("dungeon.cleared")
        private val ELAPSED by HypixelValues.pattern("dungeon.elapsed")
        private val KEYS by HypixelValues.pattern("dungeon.keys")

        /** From the lines without colours. */
        fun read(tab: List<String>, sidebar: List<String>): Facts {
            val list = tab.map(String::trim)
            val side = sidebar.map(String::trim)
            val puzzles = list.mapNotNull { PUZZLE.find(it)?.groupValues?.get(1) }
            val secrets = list.number(SECRETS)
            val share = list.first(SHARE)?.toDoubleOrNull() ?: 0.0
            val rooms = list.number(ROOMS)
            return Facts(
                secrets = secrets,
                secretShare = share,
                allSecrets = whole(secrets, share),
                crypts = list.number(CRYPTS),
                rooms = rooms,
                allRooms = whole(rooms, side.number(CLEARED).toDouble()),
                deaths = list.number(DEATHS),
                puzzles = Puzzles(puzzles.count { it == OPEN }, puzzles.count { it == FAILED }),
                seconds = side.first(ELAPSED)?.let(Times::read)?.let { (it / SECOND).toInt() },
                keys = side.firstNotNullOfOrNull(KEYS::find)?.destructured?.let { (blood, wither) ->
                    Keys(blood == HELD, wither.toInt())
                } ?: Keys(),
            )
        }

        /** How many there are, when [some] are so many [percent] of them. */
        private fun whole(some: Int, percent: Double) =
            if (some == 0 || percent <= 0) null else (100 * some / percent).roundToInt()

        private fun List<String>.first(pattern: Regex) =
            firstNotNullOfOrNull { pattern.find(it)?.groupValues?.get(1) }

        private fun List<String>.number(pattern: Regex) = first(pattern)?.toIntOrNull() ?: 0

        private const val OPEN = "✦"
        private const val FAILED = "✖"
        private const val HELD = "✓"
        private const val SECOND = 1000L
    }
}
