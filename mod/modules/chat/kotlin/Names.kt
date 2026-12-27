package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Kind

/** What you do not want to see in front of the words of a player. */
object Names {
    val RANKS = Kind.Choice(listOf("full", "colour"))
    val CHANNELS = Kind.Choice(listOf("full", "short"))

    private const val C = "(?:§.)*"
    private val LEVEL = Regex("""$C\[$C\d{1,3}$C]$C """)
    private val RANK = Regex("""$C\[$C(?:VIP|MVP|YOUTUBE|ADMIN|GM|MOD|HELPER|OWNER|EVENTS|PIG|INNIT)(?:§.|\+)*]$C """)
    private val CHANNEL = Regex("""^$C(?:P(arty)|G(uild)|O(fficer)|C(o-op))(?= $C>)""")

    /** The letters of [text] that can go, where [text] still has its `§` codes. */
    fun extra(text: String, ranks: String, levels: Boolean, channels: String): List<IntRange> {
        // The words of the player start behind the first ": ", and they may hold anything.
        val head = text.substringBefore(": ")
        return listOfNotNull(
            if (levels) null else LEVEL.find(head)?.range,
            if (ranks == "full") null else RANK.find(head)?.range,
            if (channels == "full") {
                null
            } else {
                CHANNEL
                    .find(head)
                    ?.groups
                    ?.drop(1)
                    ?.firstNotNullOfOrNull { it?.range }
            },
        )
    }
}
