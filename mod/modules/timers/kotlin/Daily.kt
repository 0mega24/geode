package dev.omega24.geode.module.timers

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Due

/** The list `Daily Quests` of the tab list: ` Fetchur: Available`, or ` Commission Bonus: 21h` when it is done. */
class Daily(val open: List<String>, val waiting: List<Due>) {
    companion object {
        const val KIND = "daily"
        private val CODE = Regex("§.")
        private val LINE by HypixelValues.pattern("tab_list.daily")

        fun read(lines: List<String>, now: Long, old: (String) -> Due?): Daily {
            val open = mutableListOf<String>()
            val waiting = mutableListOf<Due>()
            for (line in lines) {
                val (name, state) = LINE.matchEntire(line.replace(CODE, ""))?.destructured ?: continue
                val id = "$KIND.${name.lowercase()}"
                val before = old(id)
                if (state == "Available") {
                    open += name
                    // It stays until you have heard of it.
                    if (before != null && !before.isTold) waiting += before.copy(at = minOf(before.at, now))
                } else {
                    val at = closer(before?.at, now, state) ?: continue
                    waiting += before?.takeIf { it.at == at } ?: Due(id, name, at)
                }
            }
            return Daily(open, waiting)
        }
    }
}
