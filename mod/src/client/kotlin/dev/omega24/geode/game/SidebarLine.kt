package dev.omega24.geode.game

import dev.omega24.geode.data.HypixelValues

/** One line of the sidebar, sorted by what it says. [text] keeps its `§` colours. */
data class SidebarLine(val kind: SidebarLineKind, val text: String, val value: String = "") {
    enum class SidebarLineKind {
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
                SidebarLineKind.LOBBY to HypixelValues.pattern("sidebar.lobby"),
                SidebarLineKind.DATE to HypixelValues.pattern("sidebar.date"),
                SidebarLineKind.TIME to HypixelValues.pattern("sidebar.time"),
                SidebarLineKind.AREA to HypixelValues.pattern("sidebar.area_line"),
                SidebarLineKind.PURSE to HypixelValues.pattern("sidebar.purse"),
                SidebarLineKind.BITS to HypixelValues.pattern("sidebar.bits"),
                SidebarLineKind.ADDRESS to HypixelValues.pattern("sidebar.address"),
                // An event of the island and where it is.
                SidebarLineKind.HAPPENING to HypixelValues.pattern("sidebar.happening"),
                SidebarLineKind.PAIR to HypixelValues.pattern("sidebar.pair"),
                // Slayer quests and contests: shown as they are.
                SidebarLineKind.EVENT to HypixelValues.pattern("sidebar.event"),
            )

        fun read(lines: List<String>): List<SidebarLine> {
            var objective = false
            return lines.mapIndexed { i, text ->
                val plain = text.replace(CODE, "").trim()
                if (plain.isEmpty()) objective = false
                if (plain.startsWith("Objective") || plain.startsWith("Quest")) objective = true
                when {
                    i == 0 -> {
                        SidebarLine(SidebarLineKind.TITLE, text)
                    }

                    plain.isEmpty() -> {
                        SidebarLine(SidebarLineKind.BLANK, "")
                    }

                    else -> {
                        patterns.firstNotNullOfOrNull { (kind, pattern) ->
                            pattern.now.find(plain)?.let { SidebarLine(kind, text, it.groupValues.getOrElse(1) { "" }) }
                        } ?: SidebarLine(if (objective) SidebarLineKind.OBJECTIVE else SidebarLineKind.UNKNOWN, text)
                    }
                }
            }
        }

        private val CODE = Regex("§.")
    }
}
