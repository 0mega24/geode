package dev.omega24.geode.hud

import dev.omega24.geode.game.ChatSource
import dev.omega24.geode.game.plain
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component

/** Which tabs the open chat has, and whose lines show. */
object OpenTabs {
    val heard = HeardLines()

    /** The tab that is open; null for all. */
    var only: ChatTab? = null
        set(new) {
            if (new == null) heard.unseen.clear() else heard.unseen -= new
            if (field == new) return
            field = new
            ChatBox.redraw()
        }

    /** Tabs whose lines show together with those of the open one. */
    var beside = emptySet<ChatTab>()
        set(new) {
            heard.unseen -= new
            if (field == new) return
            field = new
            ChatBox.redraw()
        }

    /** Whether the open tab stays when the chat closes. */
    var keeps = false
        set(new) {
            if (field == new) return
            field = new
            if (!new && !ChatBox.isOpen) closed()
        }

    fun closed() {
        if (!keeps) beside = emptySet()
        only = only.takeIf { keeps }
    }

    /** The tabs that the open chat has behind the one for all. */
    var tabs = ChatTab.PLAIN
        set(new) {
            field = new
            changed()
        }

    /** Those of your own, behind them. */
    var own = emptyList<ChatTab>()
        set(new) {
            field = new
            changed()
        }
    val all get() = tabs + own

    val areShown get() = ChatBox.split != ChatBox.Split.BOXES && all.isNotEmpty()

    /** Whether they stand along the top edge of the open chat, or below the lines. */
    val areOnTop get() = ChatBox.split == ChatBox.Split.TOP

    /**
     * More than fit along the chat stand in rows. Where three are not enough, all are in one and the last ones go. A count
     * is not reckoned with, or the lines would jump when a message comes.
     */
    val rows: Int get() {
        val titles = (listOf(null) + all).map(ChatTab::title) + listOf(ChatTab.SEARCH).filter { ChatBox.canSearch }
        val font = Minecraft.getInstance().font
        val widths = titles.map(font::width)
        val room = ChatBox.right - 2 * ChatTab.TIGHT
        return (1..3).firstOrNull { rows -> ChatTab.rows(widths, rows).all { ChatTab.wide(it) <= room } } ?: 1
    }
    internal val high get() = if (areShown) rows * ChatTab.PITCH else 0

    /** From the top of the screen to the first row; [line] is where the line that you write starts. */
    fun top(line: Int) = if (areOnTop) ChatInput.top else line - high

    private fun changed() {
        beside = beside.intersect(all.toSet())
        only = only.takeIf { it in all }
    }

    /** Whether a tab says how many lines you did not see yet. */
    var counts = false

    /** Notes where [line] came from, as it shows. */
    fun wrote(line: Component, from: ChatSource, name: String?) {
        heard.add(line, from, name)
        for (tab in all) {
            val isSeen = if (only == null) ChatBox.isOpen else tab == only || tab in beside
            if (!isSeen && tab.source == null && tab.has(from, line.plain)) heard.unseen.merge(tab, 1, Int::plus)
        }
    }

    /** Outside of SkyBlock there are no tabs, and a kept one hides nothing. */
    fun shows(message: GuiMessage) =
        !ChatBox.isOurs || isIn(only, message) || beside.any { isIn(it, message) }

    private fun from(message: GuiMessage) = heard.source(message.content)
        ?: if (ChatBox.source(message) == ChatBox.Source.MODS) ChatSource.MODS else ChatSource.SERVER

    private fun isIn(tab: ChatTab?, message: GuiMessage) = when {
        tab == null -> true
        tab.source != null -> tab.source == ChatBox.source(message)
        else -> tab.has(from(message), message.content.plain)
    }
}
