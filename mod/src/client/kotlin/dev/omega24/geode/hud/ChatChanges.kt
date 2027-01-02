package dev.omega24.geode.hud

import dev.omega24.geode.mixin.ChatAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component
import java.util.IdentityHashMap

/**
 * Messages that go or get another text. What you see of them changes where it stands, and no other line is touched. One
 * that is not on the screen comes as a new line.
 */
object ChatChanges {
    private class NextText(val old: Component, val new: () -> Component?)

    private val game get() = Minecraft.getInstance()
    private val chat get() = game.gui.hud.chat
    private val lines get() = chat as ChatAccessor
    private var change: NextText? = null

    /** When those came that got another text just now, so that they do not slide in again. */
    private val came = IdentityHashMap<GuiMessage, Long>()

    /** The message that shows what [new] says by then is the next text of the [old] one. */
    fun change(old: Component, new: () -> Component?) {
        settle()
        change = NextText(old, new)
    }

    /** The new text was hidden on its way, so only the old one goes. */
    internal fun settle() {
        change?.let { remove(it.old) }
        change = null
    }

    /** When the message of [line] came, for one that got another text since; null for all others. */
    internal fun came(line: GuiMessage.Line) = came[line.parent()]

    /** True when [whole] stands in the place of the one before, so that the game must not add it. */
    fun takesPlace(whole: GuiMessage): Boolean {
        val change = change?.takeIf { it.new() === whole.content } ?: return false
        this.change = null
        if (ChatBox.isOurs && ChatBox.shows(whole) && replace(change.old, whole)) return true
        remove(change.old)
        return false
    }

    /** False when nothing of the [old] one is on the screen. */
    private fun replace(old: Component, whole: GuiMessage): Boolean {
        val all = lines.`geode$all`()
        val index = all.indexOfFirst { it.content() == old }.takeIf { it >= 0 } ?: return false
        val shown = lines.`geode$lines`()
        val before = ChatBox.mark(all[index])
        val at = shown.indexOfFirst { it.parent() == before }.takeIf { it >= 0 } ?: return false
        if (!ChatBox.sees(shown[at])) return false
        val first = shown[at]
        val marked = ChatBox.mark(whole)
        came.keys.removeIf { whole.addedTime - it.addedTime > MOVED }
        came[marked] = ChatBox.came(first) ?: 0
        all[index] = whole
        val count = shown.drop(at).takeWhile { it.parent() === first.parent() }.size
        shown.subList(at, at + count).clear()
        val rows = rowsOf(marked, above = shown.getOrNull(at)) { it.splitLines(game.font, ChatBox.wide) }
        shown.addAll(at, rows.mapIndexed { i, row -> GuiMessage.Line(marked, row, i == rows.lastIndex) }.reversed())
        ChatBox.changed()
        return true
    }

    /** Takes the line away that shows [content]. */
    fun remove(content: Component) = staying {
        if (lines.`geode$all`().removeIf { it.content() == content }) lines.`geode$refresh`()
    }

    /** The game goes to the newest line when it makes the list again; you stay at the message that you read. */
    private fun staying(change: () -> Unit) {
        val old = ChatBox.part(lines.`geode$lines`(), false)
        val scroll = lines.`geode$scroll`()
        val seen = old.drop(scroll).map { it.parent() }
        val below = old.take(scroll).takeLastWhile { it.parent() === seen.firstOrNull() }.size
        change()
        if (scroll == 0) return
        val now = ChatBox.part(lines.`geode$lines`(), false)
        for (message in seen) {
            val start =
                now.indexOfFirst {
                    it.parent().addedTime == message.addedTime && it.parent().content == message.content
                }
            if (start < 0) continue
            chat.resetChatScroll()
            chat.scrollChat(start + if (message === seen[0]) below else 0)
            return
        }
    }

    /** In ticks, longer than a line slides at any speed. */
    private const val MOVED = 100
}
