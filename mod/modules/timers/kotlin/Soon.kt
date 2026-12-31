package dev.omega24.geode.module.timers

import dev.omega24.geode.game.Due
import dev.omega24.geode.game.Times
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.Zone

/** The next things that are due, on the screen. */
class Soon : ListPart("timers", Zone.NOTES, 5) {
    private var shown = emptyList<Pair<String, String>>()
    override var lines = emptyList<CardRow>()
        private set

    fun set(next: List<Pair<String, String>>) {
        if (next == shown) return
        shown = next
        lines = next.map { (name, left) -> CardRow("§7$name", "§f$left") }
    }

    companion object {
        /** The first [most] of [due], and how long until then. The same thing at the same time is one line. */
        fun of(due: List<Due>, now: Long, most: Int) = due
            .filter { it.at > now }
            .map { it.name to Times.write(it.at - now) }
            .groupingBy { it }
            .eachCount()
            .entries
            .take(most)
            .map { (what, count) -> (if (count > 1) "${what.first} x$count" else what.first) to what.second }
    }
}
