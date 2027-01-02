package dev.omega24.geode.game

import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readCount
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues

/** What the line above the hotbar says. A value is null when the line does not have it. */
data class ActionBar(
    val health: NowAndMax? = null,
    val defense: Int? = null,
    val mana: NowAndMax? = null,
    val skill: Skill? = null,
    val manaUse: ManaUse? = null,
    /** The full amount says nothing, so it is null then. */
    val vitality: NowAndMax? = null,
    /** In percent, deep under water. */
    val pressure: Int? = null,
    /** What a wand gives you back in the next moments. */
    val healing: Int? = null,
    /** Mana over the maximum that Hypixel counts on its own. It comes with [mana]. */
    val overflow: Int = 0,
    /** How long you may stay in the Rift, such as `71m31s`. */
    val riftTime: String? = null,
    /** Hypixel only says it when you have some. It stands in [notes] too, for whoever does not show it. */
    val trueDefense: Int? = null,
    /** Of the room of a dungeon that you stand in. It stands in [notes] too. */
    val secrets: NowAndMax? = null,
    /** Known text that has no place of its own yet, as it came. */
    val notes: List<String> = emptyList(),
    /** The pieces that no pattern knows, as they came. */
    val rest: List<String> = emptyList(),
) {
    data class NowAndMax(val now: Int, val max: Int) {
        val share get() = if (max <= 0) 0f else (now / max.toFloat()).coerceIn(0f, 1f)
    }

    data class ManaUse(val mana: Int, val text: String)

    /** [total] is all XP in the skill, which Hypixel only says when the skill is at its cap. */
    data class Skill(val gain: String, val name: String, val percent: Float?, val total: Double? = null)

    companion object {
        private val HEALTH by HypixelValues.pattern("action_bar.health")
        private val DEFENSE by HypixelValues.pattern("action_bar.defense")
        private val MANA by HypixelValues.pattern("action_bar.mana")
        private val RIFT_TIME by HypixelValues.pattern("action_bar.rift_time")
        private val MANA_USE by HypixelValues.pattern("action_bar.mana_used")
        private val VITALITY by HypixelValues.pattern("action_bar.vitality")

        private val PRESSURE by HypixelValues.pattern("action_bar.pressure")

        // The area is on the strip already.
        private val AREA by HypixelValues.pattern("action_bar.area")
        val TRUE_DEFENSE by HypixelValues.pattern("action_bar.true_defense")
        val SECRETS by HypixelValues.pattern("action_bar.secrets")
        private val NOTE by HypixelValues.pattern("action_bar.note")
        private val SKILL by HypixelValues.pattern("action_bar.skill")
        private val GAP = Regex(" {3,}")

        fun read(text: String): ActionBar {
            var bar = ActionBar()
            for (piece in text.split(GAP)) {
                val plain = piece.plain.trim()
                if (plain.isEmpty()) continue
                bar = HEALTH.find(plain)?.let { bar.copy(health = amount(it), healing = extra(it)) }
                    ?: DEFENSE.find(plain)?.let { bar.copy(defense = number(it.groupValues[1])) }
                    ?: MANA.find(plain)?.let { bar.copy(mana = amount(it), overflow = extra(it) ?: 0) }
                    ?: RIFT_TIME.find(plain)?.let { bar.copy(riftTime = it.groupValues[1]) }
                    ?: MANA_USE.find(plain)?.let {
                        bar.copy(manaUse = ManaUse(number(it.groupValues[1]), plain), notes = bar.notes + piece.trim())
                    }
                    ?: SKILL.find(plain)?.let { bar.copy(skill = skill(it)) }
                    ?: VITALITY.find(plain)?.let { bar.copy(vitality = amount(it).takeIf { v -> v.share < 1 }) }
                    ?: PRESSURE.find(plain)?.let { bar.copy(pressure = number(it.groupValues[1])) }
                    ?: AREA.find(plain)?.let { bar }
                    ?: TRUE_DEFENSE.find(plain)?.let {
                        bar.copy(trueDefense = number(it.groupValues[1]), notes = bar.notes + piece.trim())
                    }
                    ?: SECRETS.find(plain)?.let {
                        bar.copy(secrets = amount(it), notes = bar.notes + piece.trim())
                    }
                    ?: NOTE.find(plain)?.let { bar.copy(notes = bar.notes + piece.trim()) }
                    ?: bar.copy(rest = bar.rest + piece.trim())
            }
            return bar
        }

        private fun amount(match: MatchResult) = NowAndMax(number(match.groupValues[1]), number(match.groupValues[2]))

        private fun extra(match: MatchResult) = match.groupValues[3].ifEmpty { null }?.let(::number)

        private fun number(text: String) = readCount(text)?.takeIf { it <= Int.MAX_VALUE }?.toInt() ?: Int.MAX_VALUE

        private fun skill(match: MatchResult): Skill {
            val (gain, name, percent, now, goal) = match.destructured
            val share =
                percent.toFloatOrNull()
                    ?: readNumber(goal)?.takeIf { it > 0 }?.let { (readNumber(now) ?: 0.0) / it * 100 }?.toFloat()
            return Skill(gain, name, share, readNumber(now)?.takeIf { readNumber(goal) == 0.0 })
        }
    }
}
