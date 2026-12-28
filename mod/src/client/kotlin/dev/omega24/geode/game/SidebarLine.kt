package dev.omega24.geode.game

import dev.omega24.geode.data.Values

/** One line of the sidebar, sorted by what it says. [text] keeps its `§` colours. */
data class SidebarLine(val kind: Kind, val text: String, val value: String = "") {
    enum class Kind {
        TITLE,
        BLANK,
        LOBBY,
        DATE,
        TIME,
        AREA,
        PURSE,
        BITS,
        ADDRESS,
        OBJECTIVE,
        HAPPENING,
        PAIR,
        EVENT,
        UNKNOWN,
    }

    companion object {
        private val patterns =
            listOf(
                Kind.LOBBY to Values.pattern("sidebar.lobby"),
                Kind.DATE to Values.pattern("sidebar.date"),
                Kind.TIME to Values.pattern("sidebar.time"),
                Kind.AREA to Values.pattern("sidebar.area_line"),
                Kind.PURSE to Values.pattern("sidebar.purse"),
                Kind.BITS to Values.pattern("sidebar.bits"),
                Kind.ADDRESS to Values.pattern("sidebar.address"),
                // An event of the island and where it is.
                Kind.HAPPENING to Values.pattern("sidebar.happening"),
                Kind.PAIR to Values.pattern("sidebar.pair"),
                // Slayer quests and contests: shown as they are.
                Kind.EVENT to Values.pattern("sidebar.event"),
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
                            pattern.now.find(plain)?.let { SidebarLine(kind, text, it.groupValues.getOrElse(1) { "" }) }
                        } ?: SidebarLine(if (objective) Kind.OBJECTIVE else Kind.UNKNOWN, text)
                    }
                }
            }
        }

        private val CODE = Regex("§.")
    }
}
