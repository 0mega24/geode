package dev.omega24.geode.module.tabs

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Prompt
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatTab
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.ui.ChatButtons
import dev.omega24.geode.ui.TabWriter
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the open chat has around its lines: a tab for each channel, a search, times, and where your words go. */
class Main : Module() {
    override val title = "Open chat"
    override val help = "A tab shows the lines of one channel"

    override fun Scope.start() {
        val tabs = setting("tabs", "Tabs", TABS.join(WORDS), TABS) { OpenTabs.tabs = read(it) }
        OpenTabs.tabs = read(tabs.value)
        val count = switch("count", "Number of new messages on a tab") { OpenTabs.counts = it }
        OpenTabs.counts = count.value
        val search = switch("search", "Search with Ctrl + F") { ChatBox.canSearch = it }
        ChatBox.canSearch = search.value
        val times = setting("times", "Time beside each message", OFF, Kind.Choice(listOf(OFF) + CLOCKS.keys)) {
            ChatBox.clock = CLOCKS[it]
        }
        ChatBox.clock = CLOCKS[times.value]
        val keep = switch("keep", "The open tab stays when you close the chat", false) { OpenTabs.keeps = it }
        OpenTabs.keeps = keep.value
        val send = switch("send", "What you write in a tab goes to its channel", false) { TabWriter.isOn = it }
        TabWriter.isOn = send.value
        val combine = switch("combine", "Right click a tab to see its lines in the open one too", false) {
            ChatButtons.canCombine = it
        }
        ChatButtons.canCombine = combine.value
        val shows by switch("channel", "Channel that you write to")
        val channel = Channel()
        Chats.heard.listen { channel.read(it.plain) }
        ChatBox.channel = { if (shows) channel.name else null }
        extras()
        onStop {
            OpenTabs.keeps = false
            TabWriter.isOn = false
            ChatButtons.canCombine = false
            OpenTabs.tabs = ChatTab.PLAIN
            OpenTabs.counts = false
            ChatBox.canSearch = false
            ChatBox.clock = null
            ChatBox.channel = { null }
        }
    }

    private fun Scope.extras() {
        val hover by switch("hover", "Command of a click when you point at it")
        val heads by switch("heads", "Head of a player before each message")
        Chats.finish = { line, name ->
            val told = if (hover) line.withCommands() else line
            if (heads && name != null) told.withHead(name) else told
        }
        val menu = switch("menu", "Player menu with a right click") { ChatButtons.hasPeople = it }
        ChatButtons.hasPeople = menu.value
        val prompt = Prompt()
        val yes = switch("yes", "Say yes with a click anywhere", false) {
            prompt.forget()
            ChatButtons.prompt = prompt.takeIf { _ -> it }
        }
        ChatButtons.prompt = prompt.takeIf { yes.value }
        Chats.heard.listen { if (yes.value) prompt.read(it.text) }
        GameEvents.world.listen { prompt.forget() }
        onStop {
            Chats.finish = { line, _ -> line }
            ChatButtons.hasPeople = false
            ChatButtons.prompt = null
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
