package dev.omega24.geode.module.dungeons

import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.phys.AABB

/** The right one of three answers of Oruo. The places and answers are from Odin (BSD-3-Clause). */
class Quiz(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private val stands = listOf(world(20, 69, 6), world(15, 69, 9), world(10, 69, 6)).map(::AABB)
    private val oruo = Oruo(KNOWN)

    override fun heard(line: String) = oruo.hear(line)

    override fun Brush.draw() {
        oruo.right?.let { now(stands[it], "Click") }
    }

    private companion object {
        val KNOWN by lazy { table<Map<String, List<String>>>("quiz") }
    }
}

/** What Oruo asks and offers, line by line. [known] has the right answers by a part of the question. */
class Oruo(private val known: Map<String, List<String>>) {
    private var answers = emptyList<String>()
    private var hasOffers = false

    /** Which of the three it is. */
    var right: Int? = null
        private set

    /** A long question has two lines, and only the first may be known: the second ends nothing. */
    fun hear(line: String) {
        val text = line.trim()
        val offer = OFFER.find(text)?.destructured
        if (offer != null) {
            val (letter, answer) = offer
            hasOffers = true
            if (answers.any { answer.endsWith(it) }) right = LETTERS.indexOf(letter)
            return
        }
        val found = known.entries.firstOrNull { it.key in text }?.value ?: year().takeIf { YEAR_ASKED.matches(text) }
        val isNext = hasOffers && QUESTION.matches(line)
        if (found == null && !isNext && !DONE.containsMatchIn(text)) return
        answers = found.orEmpty()
        hasOffers = false
        right = null
    }

    private fun year() = listOf("Year ${(Dates.now() / 1000 - FIRST_YEAR) / YEAR + 1}")

    private companion object {
        val OFFER by HypixelValues.pattern("puzzles.quiz_offer")
        val QUESTION by HypixelValues.pattern("puzzles.quiz_question")
        val YEAR_ASKED by HypixelValues.pattern("puzzles.quiz_year")
        val DONE by HypixelValues.pattern("puzzles.quiz_done")
        const val LETTERS = "ⓐⓑⓒ"
        const val FIRST_YEAR = 1_560_276_000L

        /** In seconds of real time. */
        const val YEAR = 446_400
    }
}
