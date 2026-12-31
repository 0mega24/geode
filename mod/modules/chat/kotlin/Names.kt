package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Kind
import dev.omega24.geode.data.HypixelValues

/** What you do not want to see in front of the words of a player. */
object Names {
    val RANKS = Kind.Choice(listOf("full", "colour"))
    val CHANNELS = Kind.Choice(listOf("full", "short"))

    private val LEVEL by HypixelValues.pattern("chat.level")
    private val RANK by HypixelValues.pattern("chat.rank")
    private val CHANNEL by HypixelValues.pattern("chat.channel")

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
