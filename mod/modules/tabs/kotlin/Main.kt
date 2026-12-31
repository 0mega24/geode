package dev.omega24.geode.module.tabs

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatTab
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the open chat has around its lines: a tab for each channel, a search, times, and where your words go. */
class Main : Module() {
    override val title = "Open chat"
    override val help = "A tab shows the lines of one channel"

    override fun Scope.start() {
        val tabs = setting("tabs", "Tabs", TABS.join(WORDS), TABS) { ChatBox.tabs = read(it) }
        ChatBox.tabs = read(tabs.value)
        val count = switch("count", "Number of new messages on a tab") { ChatBox.counts = it }
        ChatBox.counts = count.value
        val search = switch("search", "Search with Ctrl + F") { ChatBox.canSearch = it }
        ChatBox.canSearch = search.value
        val times = setting("times", "Time beside each message", OFF, Kind.Choice(listOf(OFF) + CLOCKS.keys)) {
            ChatBox.clock = CLOCKS[it]
        }
        ChatBox.clock = CLOCKS[times.value]
        val shows by switch("channel", "Channel that you write to")
        val channel = Channel()
        Chats.heard.listen { channel.read(it.plain) }
        ChatBox.channel = { if (shows) channel.name else null }
        onStop {
            ChatBox.tabs = ChatTab.PLAIN
            ChatBox.counts = false
            ChatBox.canSearch = false
            ChatBox.clock = null
            ChatBox.channel = { null }
        }
    }

    private fun read(text: String) = TABS.split(text).mapNotNull { word -> ChatTab.entries.find { it.word == word } }

    private companion object {
        val WORDS = ChatTab.entries.map { it.word }
        val TABS = ListSetting("", known = WORDS)
        const val OFF = "off"
        val CLOCKS = mapOf("14:05" to "HH:mm", "14:05:09" to "HH:mm:ss", "2:05 PM" to "h:mm a")
            .mapValues { DateTimeFormatter.ofPattern(it.value, Locale.ENGLISH) }
    }
}
