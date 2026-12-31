package dev.omega24.geode.game

import dev.omega24.geode.data.HypixelValues

/** A line in chat that says a stat, an enchantment or your luck gave you more, such as Compact or a tree gift. */
object Procs {
    private val PROC by HypixelValues.pattern("chat.proc")
    private val GIFT by HypixelValues.pattern("chat.gift_head")

    /** `Compact procs`; null for any other line. */
    fun read(plain: String): String? {
        if (GIFT.containsMatchIn(plain)) return "Tree gifts"
        val word = PROC
            .find(plain)
            ?.groupValues
            ?.get(1)
            ?.lowercase() ?: return null
        return word.replaceFirstChar(Char::uppercase) + " procs"
    }
}
