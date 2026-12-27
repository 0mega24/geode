package dev.omega24.geode.module.rules

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.hud.Theme

/** Your own list of what to do with a message. The idea and the options are from Skyblocker (LGPL-3.0). */
class Main : Module() {
    override val page = Page.CHAT
    override val title = "Chat rules"
    override val help = "Hide, change or shout a message. Such as: /geode rule add slain by > hide"

    override fun Scope.start() {
        val rules = Rules(configDir.resolve("chat-rules.json"))
        var ticks = 0
        // The file can be edited while the game runs.
        Incoming.tick.listen { if (++ticks % 40 == 0) rules.refresh() }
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
