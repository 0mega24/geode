package dev.omega24.geode.module.timers

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Due

/** What the text below the tab list says about the God Potion and the Booster Cookie. */
object Buffs {
    const val POTION = "potion"
    const val COOKIE = "cookie"
    private val LINES = mapOf(
        POTION to ("God Potion" to HypixelValues.pattern("tab_list.god_potion")),
        COOKIE to ("Booster Cookie" to HypixelValues.pattern("tab_list.booster_cookie")),
    )
    private val CODE = Regex("§.")
    private val WORD = Regex("""(\d+) ?([dhms])[a-z]*,?""")

    /** Those that are on. A text without one of them means that it is off. */
    fun read(footer: String, now: Long, old: (String) -> Due?): List<Due> {
        val plain = footer.replace(CODE, "")
        return LINES.mapNotNull { (id, line) ->
            val (name, pattern) = line
            // `3 days, 17 hours` as `3d 17h`.
            val left = pattern.now
                .find(plain)
                ?.groupValues
                ?.get(1)
                ?.trim()
                ?.replace(WORD, "$1$2") ?: return@mapNotNull null
            val at = closer(old(id)?.at, now, left) ?: return@mapNotNull null
            old(id)?.takeIf { it.at == at } ?: Due(id, name, at)
        }
    }
}
