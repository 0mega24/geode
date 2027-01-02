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
    override fun Scope.start() {
        val tabs = setting("tabs", TABS.join(WORDS), TABS) { OpenTabs.tabs = read(it) }
        OpenTabs.tabs = read(tabs.value)
        val pinned = setting("pinned", PINNED.join(ChatTab.PINNED.map(::word)), PINNED) { OpenTabs.pinned = pinned(it) }
        OpenTabs.pinned = pinned(pinned.value)
        val count = switch("count") { OpenTabs.counts = it }
        OpenTabs.counts = count.value
        val search = switch("search") { ChatBox.canSearch = it }
        ChatBox.canSearch = search.value
        val times = setting("times", OFF, Kind.Choice(listOf(OFF) + CLOCKS.keys)) {
            ChatBox.clock = CLOCKS[it]
        }
        ChatBox.clock = CLOCKS[times.value]
        val keep = switch("keep", false) { OpenTabs.keeps = it }
        OpenTabs.keeps = keep.value
        val send = switch("send", false) { TabWriter.isOn = it }
        TabWriter.isOn = send.value
        val combine = switch("combine", false) {
            ChatButtons.canCombine = it
        }
        ChatButtons.canCombine = combine.value
        val shows by switch("channel")
        val channel = Channel()
        Chats.heard.listen { channel.read(it.plain) }
        ChatBox.channel = { if (shows) channel.name else null }
        extras()
        onStop {
            OpenTabs.keeps = false
            TabWriter.isOn = false
            ChatButtons.canCombine = false
            OpenTabs.tabs = ChatTab.PLAIN
            OpenTabs.pinned = OpenTabs.PLAIN
            OpenTabs.counts = false
            ChatBox.canSearch = false
            ChatBox.clock = null
            ChatBox.channel = { null }
        }
    }

    private fun Scope.extras() {
        val hover by switch("hover")
        val heads by switch("heads")
        Chats.finish = { line, name ->
            val told = if (hover) line.withCommands() else line
            if (heads && name != null) told.withHead(name) else told
        }
        val menu = switch("menu") { ChatButtons.hasPeople = it }
        ChatButtons.hasPeople = menu.value
        val prompt = Prompt()
        val yes = switch("yes", false) {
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

    private fun word(tab: ChatTab?) = tab?.word ?: ALL

    private fun pinned(text: String) = PINNED.split(text).filter { it in PINNED.known }.map { word ->
        ChatTab.entries.find { it.word == word }
    }

    private companion object {
        const val ALL = "all"
        val WORDS = ChatTab.entries.map { it.word }
        val TABS = ListSetting("", known = WORDS)
        val PINNED = ListSetting("", known = listOf(ALL) + WORDS)
        const val OFF = "off"
        val CLOCKS = mapOf("14:05" to "HH:mm", "14:05:09" to "HH:mm:ss", "2:05 PM" to "h:mm a")
            .mapValues { DateTimeFormatter.ofPattern(it.value, Locale.ENGLISH) }
    }
}
