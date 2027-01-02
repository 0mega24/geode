package dev.omega24.geode.module.dungeons

import kotlin.math.ceil
import kotlin.math.roundToInt

/** What gives points and stands in no list: it comes from the chat and from where you are. */
data class Extras(
    val isBloodDone: Boolean = false,
    val isInBoss: Boolean = false,
    val hasMimic: Boolean = false,
    val hasPrince: Boolean = false,
    val hasBat: Boolean = false,
)

enum class Letter(val word: String, val from: Int) {
    D("D", 0),
    C("C", 100),
    B("B", 160),
    A("A", 230),
    S("S", 270),
    S_PLUS("S+", 300),
    ;

    val next get() = entries.getOrNull(ordinal + 1)

    companion object {
        fun of(score: Int) = entries.last { score >= it.from }
    }
}

/**
 * The score as it is now, after DungeonScore of Skyblocker (LGPL-3.0). One thing is other than there: the room of the
 * Watcher counts ahead on all floors but the Entrance, where the real score of a run is without it.
 */
class Score(private val floor: Floor, private val facts: Facts, private val extras: Extras) {
    /** The Watcher and the boss, as far as they still wait for the end. */
    private val lastRooms = when {
        extras.isInBoss -> 0
        extras.isBloodDone -> 1
        else -> 2
    } - if (floor == Floor.E) 1 else 0

    /** Rooms that the score counts already although they are not done. */
    private val ahead = if (floor == Floor.E) 0 else lastRooms

    val total: Int = run {
        val parts = listOf(skill(), explore(), speed(), bonus())
        if (floor == Floor.E) parts.sumOf { (it * ENTRANCE).roundToInt() } else parts.sum()
    }

    val letter = Letter.of(total)

    /** On the Entrance the room of the Watcher is in the list a moment before the run is over. */
    private fun rooms(points: Int): Int {
        val all = facts.allRooms ?: return 0
        val most = if (floor == Floor.E) all - 1 else all
        return points * (facts.rooms + ahead).coerceAtMost(most) / all
    }

    private fun skill(): Int {
        val lost = (facts.puzzles.open + facts.puzzles.failed) * PUZZLE + facts.deaths * DEATH
        return BASE + (rooms(80) - lost).coerceAtLeast(0)
    }

    private fun explore() = rooms(60) + (SECRETS * facts.secretShare / floor.secrets).toInt().coerceAtMost(SECRETS)

    private fun bonus(): Int {
        val isMimicDead = floor.hasMimic && (extras.hasMimic || facts.secretShare >= 100)
        return facts.crypts.coerceAtMost(CRYPTS) + (if (isMimicDead) 2 else 0) +
            listOf(extras.hasPrince, extras.hasBat).count { it }
    }

    private fun speed(): Int {
        val over = ((facts.seconds ?: 0) - floor.seconds) * 100.0 / floor.seconds
        val lost = when {
            over < 0 -> 0.0
            over < 20 -> over / 2
            over < 40 -> 10 + (over - 20) / 4
            over < 50 -> 15 + (over - 40) / 5
            over < 60 -> 17 + (over - 50) / 6
            else -> 18 + 2.0 / 3 + (over - 60) / 7
        }
        return (100 - lost.toInt()).coerceAtLeast(0)
    }

    /** Rooms that somebody can still do before the Watcher and the boss; null while nobody knows how many there are. */
    val roomsLeft: Int? = facts.allRooms?.let { (it - facts.rooms - lastRooms).coerceAtLeast(0) }

    /**
     * What is still missing for the next letter, in as few things as can be: what gives most comes first. Empty when it
     * cannot be had any more, null when there is none or too little is known.
     */
    val missing: List<String>? by lazy { nextLetter() }

    private fun nextLetter(): List<String>? {
        val goal = letter.next ?: return null
        val rooms = roomsLeft ?: return null
        val steps = steps(rooms)
        val counts = LinkedHashMap<String, Int>()
        var now = facts
        for (step in steps) {
            now = step.take(now)
            counts.merge(step.name, 1, Int::plus)
            if (Score(floor, now, extras).total >= goal.from) return counts.map { (name, count) -> name.times(count) }
        }
        return emptyList()
    }

    private class Step(val name: String, val take: (Facts) -> Facts)

    private fun steps(rooms: Int): List<Step> {
        val puzzles = facts.puzzles.open
        val all = facts.allSecrets
        val wanted = all?.let { ceil(it * floor.secrets / 100.0).toInt() }
        val secrets = when {
            facts.secretShare >= floor.secrets -> emptyList()
            all == null || wanted == null -> steps(1, "secrets") { it.copy(secretShare = 100.0) }
            else -> steps(wanted - facts.secrets, "secret") { it.found(all) }
        }
        return steps(puzzles, "puzzle") { it.solved() } +
            steps(rooms - puzzles, "room") { it.copy(rooms = it.rooms + 1) } +
            secrets +
            steps(CRYPTS - facts.crypts, "crypt") { it.copy(crypts = it.crypts + 1) }
    }

    private fun steps(count: Int, name: String, take: (Facts) -> Facts): List<Step> {
        val step = Step(name, take)
        return List(count.coerceAtLeast(0)) { step }
    }

    private fun Facts.solved() = copy(rooms = rooms + 1, puzzles = puzzles.copy(open = puzzles.open - 1))

    private fun Facts.found(all: Int) = copy(secrets = secrets + 1, secretShare = 100.0 * (secrets + 1) / all)

    companion object {
        private const val ENTRANCE = .7f
        private const val BASE = 20
        private const val PUZZLE = 10
        private const val DEATH = 2
        private const val SECRETS = 40
        private const val CRYPTS = 5

        /** `1 room`, `3 rooms`; a word that is many already says no number. */
        private fun String.times(count: Int) = when {
            endsWith("s") -> this
            count == 1 -> "1 $this"
            else -> "$count ${this}s"
        }
    }
}
