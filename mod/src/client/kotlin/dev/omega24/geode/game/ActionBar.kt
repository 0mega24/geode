package dev.omega24.geode.game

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
        private val MANA_USE by HypixelValues.pattern("action_bar.mana_used")
        private val VITALITY by HypixelValues.pattern("action_bar.vitality")

        private val PRESSURE by HypixelValues.pattern("action_bar.pressure")

        // The area is on the strip already.
        private val AREA by HypixelValues.pattern("action_bar.area")
        private val NOTE by HypixelValues.pattern("action_bar.note")
        private val SKILL by HypixelValues.pattern("action_bar.skill")
        private val GAP = Regex(" {3,}")
        private val CODE = Regex("§.")

        fun read(text: String): ActionBar {
            var bar = ActionBar()
            for (piece in text.split(GAP)) {
                val plain = piece.replace(CODE, "").trim()
                if (plain.isEmpty()) continue
                bar = HEALTH.find(plain)?.let { bar.copy(health = amount(it)) }
                    ?: DEFENSE.find(plain)?.let { bar.copy(defense = number(it.groupValues[1])) }
                    ?: MANA.find(plain)?.let { bar.copy(mana = amount(it)) }
                    ?: MANA_USE.find(plain)?.let {
                        bar.copy(manaUse = ManaUse(number(it.groupValues[1]), plain), notes = bar.notes + piece.trim())
                    }
                    ?: SKILL.find(plain)?.let { bar.copy(skill = skill(it)) }
                    ?: VITALITY.find(plain)?.let { bar.copy(vitality = amount(it).takeIf { v -> v.share < 1 }) }
                    ?: PRESSURE.find(plain)?.let { bar.copy(pressure = number(it.groupValues[1])) }
                    ?: AREA.find(plain)?.let { bar }
                    ?: NOTE.find(plain)?.let { bar.copy(notes = bar.notes + piece.trim()) }
                    ?: bar.copy(rest = bar.rest + piece.trim())
            }
            return bar
        }

        private fun amount(match: MatchResult) = NowAndMax(number(match.groupValues[1]), number(match.groupValues[2]))

        private fun number(text: String) = text.replace(",", "").toIntOrNull() ?: Int.MAX_VALUE

        private fun skill(match: MatchResult): Skill {
            val (gain, name, percent, now, goal) = match.destructured
            val share =
                percent.toFloatOrNull()
                    ?: long(goal)?.takeIf { it > 0 }?.let { (long(now) ?: 0.0) / it * 100 }?.toFloat()
            return Skill(gain, name, share, long(now)?.takeIf { long(goal) == 0.0 })
        }

        private fun long(text: String): Double? {
            val times = when (text.lastOrNull()) {
                'k', 'K' -> 1e3;
                'm', 'M' -> 1e6;
                else -> 1.0
            }
            return text
                .trimEnd('k', 'K', 'm', 'M')
                .replace(",", "")
                .toDoubleOrNull()
                ?.times(times)
        }
    }
}
