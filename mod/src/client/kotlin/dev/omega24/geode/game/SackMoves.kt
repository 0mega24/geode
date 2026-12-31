package dev.omega24.geode.game

import dev.omega24.geode.core.withoutSign
import dev.omega24.geode.data.HypixelValues

/**
 * Tells which changes of the sacks you made yourself: by hand in a sack menu, or with Supercraft. They are no gain and
 * no loss. The rules and times are those of SkyHanni's ItemAddManager (LGPL-2.1).
 */
class SackMoves {
    private var menuSeen: Long? = null
    private val crafted = HashMap<String, Long>()

    /** Called while a menu is open. */
    fun menu(title: String, now: Long) {
        if (MENU.containsMatchIn(title)) menuSeen = now
    }

    fun chat(line: String, now: Long) {
        CRAFTED.matchEntire(line)?.let { crafted[it.groupValues[1].withoutSign] = now }
    }

    /** Marks them in the [gains] of one message. [parts] says by name what a thing is crafted from. */
    fun mark(gains: List<Gain>, now: Long, parts: (String) -> Set<String>): List<Gain> {
        if (gains.isEmpty()) return gains
        if (menuSeen?.let { now - it < AFTER_MENU } == true) return gains.map { it.copy(isMoved = true) }
        val made = crafted.filterValues { now - it < AFTER_CRAFT }.keys.toSet()
        crafted.clear()
        val used = made.flatMap(parts).toSet()
        return gains.map { it.copy(isMoved = it.plainName in if (it.count > 0) made else used) }
    }

    private companion object {
        const val AFTER_MENU = 10_000L
        const val AFTER_CRAFT = 30_000L
        val MENU by HypixelValues.pattern("sacks.menu")
        val CRAFTED by HypixelValues.pattern("sacks.crafted")
    }
}
