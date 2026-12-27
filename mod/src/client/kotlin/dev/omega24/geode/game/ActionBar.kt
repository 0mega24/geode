package dev.omega24.geode.game

/** What the line above the hotbar says. A value is null when the line does not have it. */
data class ActionBar(
    val health: Amount? = null,
    val defense: Int? = null,
    val mana: Amount? = null,
    val skill: Skill? = null,
    val manaUse: ManaUse? = null,
    /** The full amount says nothing, so it is null then. */
    val vitality: Amount? = null,
    /** In percent, deep under water. */
    val pressure: Int? = null,
    /** Known text that has no place of its own yet, as it came. */
    val notes: List<String> = emptyList(),
    /** The pieces that no pattern knows, as they came. */
    val rest: List<String> = emptyList(),
) {
    data class Amount(val now: Int, val max: Int) {
        val share get() = if (max <= 0) 0f else (now / max.toFloat()).coerceIn(0f, 1f)
    }

    data class ManaUse(val mana: Int, val text: String)

    /** [total] is all XP in the skill, which Hypixel only says when the skill is at its cap. */
    data class Skill(val gain: String, val name: String, val percent: Float?, val total: Double? = null)

    companion object {
        private const val N = """(\d[\d,]*)"""
        private val HEALTH = Regex("""^$N/$N[\uE010❤].*""")
        private val DEFENSE = Regex("""^$N(?:\uE008|❈ Defense).*""")
        private val MANA = Regex("""^$N/$N[\uE003✎].*""")
        private val MANA_USE = Regex("""^-$N Mana \(.+\)$""")
        private val VITALITY = Regex("""^$N/$N\uE028.*""")

        private val PRESSURE = Regex("""^Pressure: [\uE01B❍]?$N%$""")

        // The area is on the strip already.
        private val AREA = Regex("""^[\uE067⏣].*""")
        private val NOTE =
            Regex(
                """^[\d,.]+/[\d,.]+[kM]? Drill Fuel$|^NOT ENOUGH MANA$|^TREASURE: [\d.]+m$""" +
                    """|^(?:Trunk|Branch) \d+%$|^\+[\d,]+ SkyBlock XP \(.+\)$|^[\d,]+\uE027$""",
            )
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

        private fun amount(match: MatchResult) = Amount(number(match.groupValues[1]), number(match.groupValues[2]))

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
