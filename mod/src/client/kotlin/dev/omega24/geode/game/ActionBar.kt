package dev.omega24.geode.game

/** What the line above the hotbar says. A value is null when the line does not have it. */
data class ActionBar(
    val health: Amount? = null,
    val defense: Int? = null,
    val mana: Amount? = null,
    val skill: Skill? = null,
    /** The pieces that no pattern knows, as they came. */
    val rest: List<String> = emptyList(),
) {
    data class Amount(val now: Int, val max: Int) {
        val share get() = if (max <= 0) 0f else (now / max.toFloat()).coerceIn(0f, 1f)
    }

    data class Skill(val gain: String, val name: String, val percent: Float?)

    companion object {
        private const val N = """(\d[\d,]*)"""
        private val HEALTH = Regex("""^$N/$N❤.*""")
        private val DEFENSE = Regex("""^$N❈ Defense.*""")
        private val MANA = Regex("""^$N/$N✎.*""")
        private val SKILL = Regex("""^\+(\d[\d,.]*) (\w[\w ]*?) \((?:([\d.]+)%|(\d[\d,.]*)/(\d[\d,.]*[kKmM]?))\)$""")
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
                    ?: SKILL.find(plain)?.let { bar.copy(skill = skill(it)) }
                    ?: bar.copy(rest = bar.rest + piece.trim())
            }
            return bar
        }

        private fun amount(match: MatchResult) = Amount(number(match.groupValues[1]), number(match.groupValues[2]))

        private fun number(text: String) = text.replace(",", "").toIntOrNull() ?: Int.MAX_VALUE

        private fun skill(match: MatchResult): Skill {
            val (gain, name, percent, now, goal) = match.destructured
            val share =
                percent.toFloatOrNull()
                    ?: long(goal)?.takeIf { it > 0 }?.let { (long(now) ?: 0.0) / it * 100 }?.toFloat()
            return Skill(gain, name, share)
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
