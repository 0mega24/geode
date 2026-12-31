package dev.omega24.geode.hud

import kotlin.math.max
import kotlin.math.roundToInt

/** What a part of the HUD is. That says how it gives way when there is not enough room. */
enum class PartKind(
    /** What the settings call all of them. */
    val title: String,
    /** What you can choose for it when there is no room; the first is the default, and one alone is no choice. */
    val ways: List<ShrinkStep>,
    val shrinks: Boolean = true,
) {
    /** One thing that you look up, such as your coins. */
    VALUE("Values", listOf(ShrinkStep.SHORTER, ShrinkStep.SMALLER)),

    /** Lines about the place or your work. */
    LIST("Lists", listOf(ShrinkStep.SHORTER, ShrinkStep.FOLDED, ShrinkStep.SMALLER)),

    /** Comes and goes. */
    PASSING("What comes and goes", listOf(ShrinkStep.SMALLER)),
    PICTURE("Items and pictures", listOf(ShrinkStep.SMALLER)),

    /** Calls you now, so the others give way. */
    CALL("Alerts and boss bars", listOf(ShrinkStep.SMALLER), shrinks = false),
}

enum class ShrinkStep(val word: String) { SHORTER("shorter"), FOLDED("folded"), SMALLER("smaller") }

/** One look of a part. Each next one takes less room: first the small text, then its shorter forms. */
data class Step(val isSmall: Boolean, val form: Int)

object HudSpace {
    fun steps(canShrink: Boolean, forms: Int) =
        listOf(Step(false, 0)) + (if (canShrink) listOf(Step(true, 0)) else emptyList()) +
            (1..forms).map { Step(canShrink, it) }

    /**
     * How many steps each part of a column takes until [fits] is true. [last] is the most for each. They take turns,
     * and the last of the column starts, because what matters most stands first.
     */
    fun choose(last: List<Int>, fits: (List<Int>) -> Boolean): List<Int> {
        var now = last.map { 0 }
        while (!fits(now)) {
            val next = now.indices
                .filter { now[it] < last[it] }
                .minWithOrNull(compareBy({ now[it] }, { -it })) ?: return now
            now = now.mapIndexed { i, step -> if (i == next) step + 1 else step }
        }
        return now
    }

    /** Three quarters of [scale], in whole pixels of the screen. */
    fun small(scale: Float, guiScale: Int) = max(1, (scale * guiScale * 0.75f).roundToInt()) / guiScale.toFloat()
}
