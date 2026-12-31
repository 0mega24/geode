package dev.omega24.geode.module.rules

import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.log
import dev.omega24.geode.game.ChatSource
import dev.omega24.geode.hud.ChatTab
import java.util.regex.PatternSyntaxException

/** Your own tabs, such as `Trades = /lowball|selling/ public > /ac`: a name, its lines, and where your words go. */
class OwnTabs {
    private var made = emptyMap<String, ChatTab>()

    /** A row that did not change stays the same tab, so it stays open too. */
    fun read(text: String): List<ChatTab> {
        made = ROWS.split(text).mapNotNull { row -> (made[row] ?: tab(row))?.let { row to it } }.toMap()
        return made.values.take(MOST)
    }

    /** Null for a row that is not finished, and for all of the chat, which has a tab already. */
    private fun tab(row: String): ChatTab? {
        val pair = ROWS.read(row)
        val lines = Hidden.ROWS.read(pair.second.substringBeforeLast(ANSWER).trim())
        val source = ChatSource.named(lines.second)
        val isAll = lines.first == Rule.ALL
        if (!pair.isRead || lines.first.isEmpty() || (isAll && source == null)) return null
        val rule = try {
            Rule(lines.first, Action.HIDE)
        } catch (e: PatternSyntaxException) {
            log.warn("The tab {} has a broken pattern: {}", pair.first, e.description)
            return null
        }
        val command = pair.second
            .substringAfterLast(ANSWER, "")
            .trim()
            .ifEmpty { null }
        return ChatTab(pair.first, from = source, writes = command) { isAll || rule.read(it, "", "") != null }
    }

    companion object {
        private const val MOST = 4
        private const val ANSWER = "> /"
        val ROWS = ListSetting("Add a tab", isPair = true, most = MOST)
    }
}
