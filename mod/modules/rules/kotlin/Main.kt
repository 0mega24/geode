package dev.omega24.geode.module.rules

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.hud.Theme

/** Your own list of what to do with a message, and your tabs. The idea and the options are from Skyblocker (LGPL-3.0). */
class Main : Module() {
    override val help = "/geode rule add slain by > hide"
    override val commands = listOf("rule")

    override fun Scope.start() {
        val rules = Rules(configDir.resolve("chat-rules.json"))
        val hidden = setting("hide", "", Hidden.ROWS) { text -> ChatBox.hidden = Hidden.ofMods(text) }
        ChatBox.hidden = Hidden.ofMods(hidden.value)
        val tabs = OwnTabs()
        val own = setting("tabs", "", OwnTabs.ROWS) { text -> OpenTabs.own = tabs.read(text) }
        OpenTabs.own = tabs.read(own.value)
        val pinned = setting("pinned", PinnedTabs.USUAL, PinnedTabs.ROWS) { OpenTabs.pinned = PinnedTabs.read(it) }
        OpenTabs.pinned = PinnedTabs.read(pinned.value)
        onStop {
            ChatBox.hidden = emptyList()
            OpenTabs.own = emptyList()
            OpenTabs.pinned = OpenTabs.PLAIN
        }
        val mine = Hidden()
        var ticks = 0
        // The file can be edited while the game runs.
        GameEvents.tick.listen { if (++ticks % 40 == 0) rules.refresh() }
        command("rule", "your chat rules: add <text> > hide, remove <number>", { typed ->
            when (typed) {
                emptyList<String>() -> listOf("add", "remove")
                listOf("remove") -> rules.all.indices.map { "${it + 1}" }
                else -> emptyList()
            }
        }) { line ->
            when (line.substringBefore(' ')) {
                "" -> rules.report()
                "add" -> rules.add(line.substringAfter(' ', ""))
                "remove" -> rules.remove(line.substringAfter(' ', "").toIntOrNull())
                else -> "§cAdd or remove?"
            }
        }
        Chats.heard.listen { message ->
            if (mine.has(hidden.value, message.plain)) message.isHidden = true
            for (rule in rules.all) {
                val place = Boards.place
                val done = rule.read(message.plain, place.island, place.area) ?: continue
                when (rule.action) {
                    Action.HIDE -> message.isHidden = true
                    Action.TEXT -> message.shown = Theme.paint(done)
                    else -> Alerts.raise(done.ifEmpty { message.coded.trim() }, rule.action.weight)
                }
                break
            }
        }
    }
}
