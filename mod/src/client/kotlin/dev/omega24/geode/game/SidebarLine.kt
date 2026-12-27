package dev.omega24.geode.game

/** One line of the sidebar, sorted by what it says. [text] keeps its `§` colours. */
data class SidebarLine(val kind: Kind, val text: String, val value: String = "") {
    enum class Kind { TITLE, BLANK, LOBBY, DATE, TIME, AREA, PURSE, BITS, ADDRESS, OBJECTIVE, PAIR, EVENT, UNKNOWN }

    companion object {
        private val patterns =
            listOf(
                Kind.LOBBY to Regex("""^\d\d/\d\d/\d\d\b.*"""),
                Kind.DATE to Regex("""^((?:Early |Late )?(?:Spring|Summer|Autumn|Winter) \d+(?:st|nd|rd|th))$"""),
                Kind.TIME to Regex("""^(\d+:\d\d(?:am|pm)) ?\W*$"""),
                Kind.AREA to Regex("""^[\uE067\uE020⏣ф] ?(.+)$"""),
                Kind.PURSE to Regex("""^(?:Purse|Piggy): ([\d,.]+).*"""),
                Kind.BITS to Regex("""^Bits: ([\d,.]+).*"""),
                Kind.ADDRESS to Regex("""^(?:www|alpha)\.hypixel\.net$"""),
                Kind.PAIR to Regex("""^[^:]{2,28}: .+$"""),
                // Slayer quests and contests: shown as they are.
                Kind.EVENT to
                    Regex(
                        """^(?:Slayer Quest|Slay the boss!|Boss slain!|\w+'s Contest .+|Collected [\d,]+)$""" +
                            """|^[A-Z][\w ]+ (?:I|II|III|IV|V)$""" +
                            """|^\(?[\d,.]+/[\d,.]+[kM]?\)? (?:Combat XP|Kills)$""" +
                            """|^[A-Z][A-Za-z]+ (?:with|requires) \+?[\d,.]+$|^✌ \([\d,]+/[\d,]+\)$""",
                    ),
            )

        fun read(lines: List<String>): List<SidebarLine> {
            var objective = false
            return lines.mapIndexed { i, text ->
                val plain = text.replace(CODE, "").trim()
                if (plain.isEmpty()) objective = false
                if (plain.startsWith("Objective") || plain.startsWith("Quest")) objective = true
                when {
                    i == 0 -> {
                        SidebarLine(Kind.TITLE, text)
                    }

                    plain.isEmpty() -> {
                        SidebarLine(Kind.BLANK, "")
                    }

                    else -> {
                        patterns.firstNotNullOfOrNull { (kind, pattern) ->
                            pattern.find(plain)?.let { SidebarLine(kind, text, it.groupValues.getOrElse(1) { "" }) }
                        } ?: SidebarLine(if (objective) Kind.OBJECTIVE else Kind.UNKNOWN, text)
                    }
                }
            }
        }

        private val CODE = Regex("§.")
    }
}
