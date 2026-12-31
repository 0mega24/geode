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
        val (rows, command) = answer(pair.second)
        val lines = Hidden.ROWS.read(rows)
        val source = ChatSource.named(lines.second)
        val isAll = lines.first == Rule.ALL
        if (!pair.isRead || lines.first.isEmpty() || (isAll && source == null)) return null
        val rule = try {
            Rule(lines.first, Action.HIDE)
        } catch (e: PatternSyntaxException) {
            log.warn("The tab {} has a broken pattern: {}", pair.first, e.description)
            return null
        }
        return ChatTab(pair.first, from = source, writes = command) { isAll || rule.read(it, "", "") != null }
    }

    /** The rule and its command. Hypixel writes `Guild > ` too, so in a pattern that is still open it is no command. */
    private fun answer(text: String): Pair<String, String?> {
        val found = ANSWER.find(text) ?: return text to null
        val (rule, command) = found.destructured
        val lines = Hidden.ROWS.read(rule).first
        val isOpen = lines.startsWith('/') && (lines.length == 1 || !lines.endsWith('/'))
        return if (isOpen) text to null else rule to command
    }

    companion object {
        private const val MOST = 4

        /** The last `> /`, with a letter right behind it. */
        private val ANSWER = Regex("""^(.*\S)\s*> /(\p{L}.*)$""")
        val ROWS =
            ListSetting("Add a tab", isPair = true, most = MOST, example = "Trades = /lowball|selling/ public > /ac")
    }
}
