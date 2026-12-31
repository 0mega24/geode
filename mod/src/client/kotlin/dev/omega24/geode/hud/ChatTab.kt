package dev.omega24.geode.hud

import dev.omega24.geode.game.ChatSource
import net.minecraft.network.chat.Component
import java.util.EnumMap
import java.util.IdentityHashMap

/** A tab below the open chat: all of one [source], or one channel, with what the server says there. */
enum class ChatTab(val word: String, val source: ChatBox.Source? = null, val from: ChatSource? = null) {
    PLAYERS("players", ChatBox.Source.PLAYERS),
    PARTY("party", from = ChatSource.PARTY),
    COOP("co-op", from = ChatSource.COOP),
    GUILD("guild", from = ChatSource.GUILD),
    PRIVATE("private", from = ChatSource.PRIVATE),
    SERVER("server", ChatBox.Source.SERVER),
    MODS("mods", ChatBox.Source.MODS),
    ;

    val title = word.replaceFirstChar(Char::uppercase)

    companion object {
        /** Without the module of the tabs. */
        val PLAIN = entries.filter { it.source != null }

        /** Around the words of a tab, and from one to the next. */
        const val AROUND = 12
        const val BETWEEN = 3

        /** From one row of tabs to the next. */
        const val PITCH = 15

        /** The button behind the tabs. */
        const val SEARCH = "Search"

        /** Null is the tab for all. */
        fun title(tab: ChatTab?) = tab?.title ?: "All"
    }
}

/**
 * Where each line of the server came from. It goes by the line itself and not by its words, because our short form does
 * not always look like one of a person or a channel any more.
 */
class HeardLines {
    private class Heard(val source: ChatSource, val name: String?)

    private val lines = IdentityHashMap<Component, Heard>()
    private val order = ArrayDeque<Component>()

    /** How many came in a channel that you did not see in the open chat yet. */
    val unseen = EnumMap<ChatTab, Int>(ChatTab::class.java)

    /** With the [name] of the person who wrote it. */
    fun add(line: Component, source: ChatSource, name: String?) {
        if (source == ChatSource.SERVER && name == null) return
        lines[line] = Heard(source, name)
        order += line
        if (order.size > ChatBox.KEPT) lines -= order.removeFirst()
    }

    fun name(line: Component) = lines[line]?.name

    fun source(line: Component) = lines[line]?.source

    /** For new code in a running game, which has other classes of its own. */
    fun keep(): List<List<Any>> = order.mapNotNull { line ->
        lines[line]?.let { listOf(line, it.source.word, it.name.orEmpty()) }
    }

    fun again(kept: List<*>) {
        for (one in kept) {
            val (line, word, name) = one as? List<*> ?: continue
            val source = (word as? String)?.let(ChatSource::named) ?: continue
            if (line is Component) add(line, source, (name as? String)?.ifEmpty { null })
        }
    }
}
