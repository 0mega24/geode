package dev.omega24.geode.hud

import dev.omega24.geode.game.ChatSource
import net.minecraft.network.chat.Component
import java.util.IdentityHashMap

/**
 * A tab of the open chat: all of one [source], or the lines that come [from] one channel, with what the server says
 * there. [writes] is the command that sends words to it. One of your own [finds] its lines by their words, too.
 */
class ChatTab(
    val word: String,
    val source: ChatBox.Source? = null,
    val from: ChatSource? = null,
    val writes: String? = null,
    private val finds: ((String) -> Boolean)? = null,
) {
    val title = word.replaceFirstChar(Char::uppercase)
    val isOwn get() = finds != null

    /** Whether a line of the server or of a mod belongs here. */
    fun has(source: ChatSource, text: String) = (from == null || from == source) && finds?.invoke(text) != false

    companion object {
        val PLAYERS = ChatTab("players", ChatBox.Source.PLAYERS)
        val PARTY = ChatTab("party", from = ChatSource.PARTY, writes = "pc")
        val COOP = ChatTab("co-op", from = ChatSource.COOP, writes = "cc")
        val GUILD = ChatTab("guild", from = ChatSource.GUILD, writes = "gc")
        val PRIVATE = ChatTab("private", from = ChatSource.PRIVATE, writes = "msg")
        val entries = listOf(
            PLAYERS,
            PARTY,
            COOP,
            GUILD,
            PRIVATE,
            ChatTab("server", ChatBox.Source.SERVER),
            ChatTab("mods", ChatBox.Source.MODS),
        )

        /** Without the module of the tabs. */
        val PLAIN = entries.filter { it.source != null }

        /** Around the words of a tab, at least so much of it, and from one to the next. */
        const val AROUND = 12
        const val TIGHT = 4

        /** The sign on the list with the gap before it. */
        const val ARROW = 9
        const val BETWEEN = 3

        /** How high the row of tabs is. */
        const val PITCH = 15

        /** The button at the end of the row. */
        const val SEARCH = "Search"

        /** What the list of the others is called while none of them is open. */
        const val MORE = "More"

        /** In the row at first; null is the tab for all. */
        val PINNED = listOf(null, PLAYERS, PARTY, GUILD)

        /** What a row takes at least, for the widths of its [words]. */
        fun wide(words: List<Int>) = words.sumOf { it + TIGHT + BETWEEN } - BETWEEN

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
    val unseen = HashMap<ChatTab, Int>()

    /** With whom you wrote last in private. */
    var partner: String? = null
        private set

    /** With the [name] of the person who wrote it. */
    fun add(line: Component, source: ChatSource, name: String?) {
        if (source == ChatSource.SERVER && name == null) return
        lines[line] = Heard(source, name)
        if (source == ChatSource.PRIVATE && name != null) partner = name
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
