package dev.omega24.geode.module.timers

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Due

/**
 * What you did today, from chat, for who has no list `Daily Quests` or for what is not in it. The lines and the times
 * are from NotEnoughUpdates (LGPL-3.0, TimersOverlay): a new day begins [offset] after midnight UTC, and without one
 * it is a whole day from now.
 */
enum class Done(val title: String, private val offset: Long?) {
    FETCHUR("Fetchur", 5 * HOUR),
    PUZZLER("Puzzler", null),
    MITHRIL("First Mithril of the day", 0),
    GEMSTONE("First Gemstone of the day", 0),
    SHOP_LIMIT("Shop limit", 0),
    ;

    private val line by HypixelValues.pattern("timers.${name.lowercase()}")

    private fun next(now: Long) = if (offset == null) now + DAY else now - Math.floorMod(now - offset, DAY) + DAY

    companion object {
        /** It has the id that [Daily] gives it, so with both sources it is one and not two. */
        fun read(line: String, now: Long, old: (String) -> Due?): Due? {
            val done = entries.firstOrNull { it.line in line } ?: return null
            val id = "${Daily.KIND}.${done.title.lowercase()}"
            return Due(id, done.title, done.next(now)).takeIf { (old(id)?.at ?: 0) <= now }
        }
    }
}

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR
