package dev.omega24.geode.hud

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.ChatSource
import dev.omega24.geode.game.without
import dev.omega24.geode.mixin.ChatAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.client.multiplayer.chat.GuiMessageSource
import net.minecraft.client.multiplayer.chat.GuiMessageTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.resources.Identifier
import java.time.format.DateTimeFormatter

/**
 * The place of the chat on the HUD. The game still keeps, wraps and scrolls the lines; it only gets the room
 * that is free: under the left column, or all of the left side while you write.
 */
object ChatBox {
    private var owners = 0

    val isOurs get() = owners > 0 && Boards.place.inSkyBlock
    private val game get() = Minecraft.getInstance()
    private val chat get() = game.gui.hud.chat
    private val lines get() = chat as ChatAccessor

    /** Modules that are on start before the game has a chat, and then nothing is in it. */
    private fun redraw() {
        if (game.isGameLoadFinished) chat.rescaleChat()
    }

    /** Every message that can still be scrolled to. */
    val all: List<Component> get() =
        if (game.isGameLoadFinished) lines.`geode$all`().map { it.content } else emptyList()

    val isOpen get() = game.gui.screen() is ChatScreen

    /** Says whether you look at old lines without opening the chat. */
    var peek: () -> Boolean = { false }

    /** The chat needs all of the left side. */
    val isTall get() = isOpen || isPeeking
    val isPeeking get() = isOurs && peek()

    /** Who said a line: a person, the server, or a mod on this PC. */
    enum class Source(val title: String) { PLAYERS("Players"), SERVER("Server"), MODS("Mods") }

    /** How the open chat tells them apart: tabs below, a box for people, or a coloured line before each message. */
    enum class Split(val word: String) { TABS("tabs"), BOXES("boxes"), LINES("lines") }

    var split = Split.TABS
        set(new) {
            if (field == new) return
            field = new
            only = null
            redraw()
        }

    /** In two boxes the chat is drawn twice, once for each. */
    val hasBoxes get() = isOurs && split == Split.BOXES
    private var isUpper = false

    fun upper(draw: Runnable) {
        isUpper = true
        try {
            draw.run()
        } finally {
            isUpper = false
        }
    }

    // Asked for many times in a frame, and other lines come only now and then.
    private var from: List<GuiMessage.Line> = emptyList()
    private var parts = emptyList<GuiMessage.Line>() to emptyList<GuiMessage.Line>()

    /** The lines of the box that is drawn now; for the mouse it is the lower one. */
    @JvmOverloads
    fun part(all: List<GuiMessage.Line>, ofUpper: Boolean = isUpper): List<GuiMessage.Line> {
        if (!hasBoxes) return all
        if (from.size != all.size || from.firstOrNull() !== all.firstOrNull()) {
            from = all.toList()
            parts = from.partition { source(it.parent()) == Source.PLAYERS }
        }
        return if (ofUpper) parts.second else parts.first
    }

    fun scroll(lines: Int) = if (hasBoxes && isUpper) 0 else lines

    /** The message as it stands in the list: in the middle for the width of now, and with its colour in front. */
    fun mark(whole: GuiMessage): GuiMessage {
        val message = center(whole)
        if (whole.addedTime == game.gui.hud.guiTicks) arrived.putIfAbsent(whole.addedTime, Dates.now())
        if (arrived.size > KEPT) arrived.remove(arrived.keys.first())
        if (!isOurs || split != Split.LINES) return message
        val source = source(message)
        val color = when (source) {
            Source.PLAYERS -> Theme.aqua
            Source.SERVER -> Theme.coins
            Source.MODS -> Theme.purple
        }
        val content = message.content
        return GuiMessage(
            message.addedTime,
            if (source == Source.MODS) content.copy().withStyle { it.withFont(SMALL) } else content,
            message.signature,
            message.source,
            GuiMessageTag(color and 0xFFFFFF, null, null, null),
        )
    }

    /** The second size of text, for what you read second. */
    val SMALL = FontDescription.Resource(Identifier.fromNamespaceAndPath("geode", "small"))

    /** The tab that is open; null for all. */
    var only: ChatTab? = null
        set(new) {
            if (new == null) heard.unseen.clear() else heard.unseen -= new
            if (field == new) return
            field = new
            redraw()
        }

    /** The tabs that the open chat has behind the one for all. */
    var tabs = ChatTab.PLAIN

    /** Where the hearts begin, from the left. */
    val beforeHearts get() = game.window.guiScaledWidth / 2 - HEARTS

    /**
     * More tabs than fit before the hearts stand in two rows. In a small window two rows are not enough, and then all are
     * in one over the whole width. A count is not reckoned with, or the lines would jump when a message comes.
     */
    val hasTwoRows: Boolean get() {
        val titles = (listOf(null) + tabs).map(ChatTab::title) + if (canSearch) listOf(ChatTab.SEARCH) else emptyList()
        val widths = titles.map { game.font.width(it) + ChatTab.AROUND + ChatTab.BETWEEN }
        val half = (widths.size + 1) / 2
        return widths.sum() > beforeHearts &&
            maxOf(widths.take(half).sum(), widths.drop(half).sum()) <= beforeHearts
    }

    /** Whether a tab says how many lines you did not see yet. */
    var counts = false

    /** Where your words go, as the open chat says it. */
    var channel: () -> String? = { null }

    val heard = HeardLines()

    /** Notes where [line] came from, as it shows. */
    fun wrote(line: Component, from: ChatSource, isPerson: Boolean) {
        heard.add(line, from, isPerson)
        val tab = ChatTab.entries.firstOrNull { it.from == from } ?: return
        if (!isOpen || (only != null && only != tab)) heard.unseen.merge(tab, 1, Int::plus)
    }

    /** Parts of the lines of mods that do not show; `*` is all of them. */
    var hidden = emptyList<String>()
        set(new) {
            if (field == new) return
            field = new
            redraw()
        }

    /** Only messages with all of these words show, in whatever order. */
    var words = emptyList<String>()
        set(new) {
            if (field == new) return
            field = new
            redraw()
        }

    var canSearch = false

    /** How many messages show, also those that you have to scroll to. */
    val hits get() = lines.`geode$lines`().count { it.endOfEntry() }

    fun shows(message: GuiMessage) = isIn(only, message) && !hides(message) &&
        (words.isEmpty() || message.content.string.let { text -> words.all { text.contains(it, ignoreCase = true) } })

    private fun isIn(tab: ChatTab?, message: GuiMessage) = when {
        tab == null -> true
        tab.source != null -> tab.source == source(message)
        else -> tab.from == heard.source(message.content)
    }

    private fun hides(message: GuiMessage) = hidden.isNotEmpty() && source(message) == Source.MODS &&
        hidden.any { it == "*" || message.content.string.contains(it, ignoreCase = true) }

    private fun source(message: GuiMessage) = when {
        message.source == GuiMessageSource.PLAYER || heard.isPerson(message.content) -> Source.PLAYERS
        message.source == GuiMessageSource.SYSTEM_CLIENT -> Source.MODS
        else -> Source.SERVER
    }

    fun own(scope: Scope) {
        owners++
        scope.onStop { owners-- }
    }

    /** From the bottom of the screen to the lowest line, in screen units. */
    fun bottom() = lowest() + if (hasBoxes && isUpper) lower(whole()) + BETWEEN else 0

    // Only the tabs need room between the lines and what you write.
    private fun lowest() = if (!isOpen) {
        Hud.lowBottom
    } else if (split == Split.TABS) {
        OPEN_BOTTOM + if (hasTwoRows) ChatTab.PITCH else 0
    } else {
        OPEN_BOTTOM - 14
    }

    /** People get two of five lines. Over the game the other box must not jump when a line of theirs fades. */
    private fun lower(all: Int): Int {
        val most = maxOf(2 * LINE, all * 2 / 5 / LINE * LINE)
        return if (isOpen) minOf(most, maxOf(1, part(lines.`geode$lines`(), false).size) * LINE) else most
    }

    /** The names of both boxes, and where the first line of each starts, in screen units. */
    fun boxes(): List<Pair<String, Int>> {
        fun top() = game.window.guiScaledHeight - bottom() -
            (minOf(chat.linesPerPage, part(lines.`geode$lines`()).size) * lineHeight).toInt()
        val lower = "Players" to top()
        var upper = lower
        upper { upper = "Server and mods" to top() }
        return listOf(upper, lower)
    }

    private val lineHeight
        get() = (9 * (game.options.chatLineSpacing().get() + 1)).toInt() * game.options.chatScale().get()

    private fun whole() = whole(ChatComponent.getHeight(game.options.chatHeightUnfocused().get()))

    fun height(vanilla: Int): Int {
        val all = whole(vanilla)
        if (!hasBoxes) return all
        // Without room for both there is one, for people.
        if (Hud.isChatTight && !isTall && all < LEAST + 2 * BETWEEN + LINE) return if (isUpper) 0 else all
        val lower = lower(all)
        return if (isUpper) (all - lower - 2 * BETWEEN).coerceAtLeast(LINE) else lower
    }

    private fun whole(vanilla: Int): Int {
        val free = game.window.guiScaledHeight - lowest() - if (isTall) OPEN_TOP else Hud.leftBottom + APART
        // What you put at this side goes before the chat, which has all of the side again when you open it.
        if (Hud.isChatTight && !isTall) return free.coerceIn(0, vanilla.coerceAtLeast(LEAST))
        return if (isTall) free.coerceIn(LEAST, MOST) else free.coerceIn(LEAST, vanilla.coerceAtLeast(LEAST))
    }

    /** Never as far as the crosshair, or what else stands in the middle. */
    fun width(vanilla: Int) =
        minOf(vanilla, (game.window.guiScaledWidth - MIDDLE) / 2, maxOf(NARROW, Hud.chatRight - 2 * APART))

    /** Where it ends, from the left edge of the screen, with the ground behind the lines. */
    val right get() = width(ChatComponent.getWidth(game.options.chatWidth().get())) + 2 * APART

    private var wrapped = 0

    /** The next [wrap] breaks all lines anew, for letters that are not as wide as before. */
    fun newLetters() {
        wrapped = 0
    }

    /**
     * The game keeps the lines as they are when the window or the GUI scale changes, and ours have another width on
     * SkyBlock. You stay at the message that you read.
     */
    fun wrap() {
        val vanilla = ChatComponent.getWidth(game.options.chatWidth().get())
        val now = if (isOurs) width(vanilla) else vanilla
        if (wrapped == now) return
        wrapped = now
        val scroll = lines.`geode$scroll`()
        // The lowest line of each message is its end, so the messages can be counted before and after.
        val below = part(lines.`geode$lines`(), false).take(scroll + 1)
        chat.rescaleChat()
        if (scroll == 0) return
        val again = part(lines.`geode$lines`(), false)
        val ends = again.indices.filter { again[it].endOfEntry() }
        val message = below.count { it.endOfEntry() } - 1
        val start = ends.getOrNull(message) ?: return
        val rows = (ends.getOrNull(message + 1) ?: again.size) - start
        chat.scrollChat(start + (below.size - 1 - below.indexOfLast { it.endOfEntry() }).coerceAtMost(rows - 1))
    }

    /** Hypixel puts spaces before a line for the full width of the chat; this is for the width that it has here. */
    private fun center(whole: GuiMessage): GuiMessage {
        if (!isOurs || whole.source == GuiMessageSource.SYSTEM_CLIENT) return whole
        val message = whole.content
        val spaces = message.string.indexOfFirst { it != ' ' }
        if (spaces < CENTERED || '\n' in message.string) return whole
        val bare = message.without(listOf(0 until spaces))
        val room =
            (width(ChatComponent.getWidth(game.options.chatWidth().get())) / game.options.chatScale().get()).toInt() -
                game.font.width(bare)
        val middle = Component.literal(" ".repeat((room / 2 / game.font.width(" ")).coerceAtLeast(0))).append(bare)
        return GuiMessage(whole.addedTime, middle, whole.signature, whole.source, whole.tag)
    }

    /** Takes the line away that shows [content]. */
    fun remove(content: Component) = staying {
        if (lines.`geode$all`().removeIf { it.content() == content }) lines.`geode$refresh`()
    }

    /** The game goes to the newest line when it makes the list again; you stay at the message that you read. */
    private fun staying(change: () -> Unit) {
        val old = part(lines.`geode$lines`(), false)
        val scroll = lines.`geode$scroll`()
        val seen = old.drop(scroll).map { it.parent() }
        val below = old.take(scroll).takeLastWhile { it.parent() === seen.firstOrNull() }.size
        change()
        if (scroll == 0) return
        val now = part(lines.`geode$lines`(), false)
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

    private val arrived = LinkedHashMap<Int, Long>()

    /** How the open chat writes the time beside a message; null for not at all. */
    var clock: DateTimeFormatter? = null

    /** When each message came that shows, and the top of its first line on the screen. */
    fun times(): List<Pair<Int, Long>> {
        val all = part(lines.`geode$lines`())
        val first = scroll(lines.`geode$scroll`())
        val low = game.window.guiScaledHeight - bottom()
        return (first until minOf(first + chat.linesPerPage, all.size))
            .filter { all.getOrNull(it + 1)?.endOfEntry() != false }
            .mapNotNull { i ->
                arrived[all[i].parent().addedTime]?.let { (low - (i - first + 1) * lineHeight).toInt() + 1 to it }
            }
    }

    /** The whole message under the mouse while the chat is open. */
    fun at(mouseY: Double): Component? = lineOf(mouseY)?.parent()?.content()

    private fun lineOf(mouseY: Double): GuiMessage.Line? {
        fun find() = row(mouseY)?.let(part(lines.`geode$lines`())::getOrNull)
        find()?.let { return it }
        if (!hasBoxes) return null
        var line: GuiMessage.Line? = null
        upper { line = find() }
        return line
    }

    /** Only the line under the mouse; null when that is all of the message. */
    fun lineAt(mouseY: Double): String? {
        val line = lineOf(mouseY) ?: return null
        if (lines.`geode$lines`().count { it.parent() === line.parent() } == 1) return null
        return buildString {
            line.content().accept { _, _, letter ->
                appendCodePoint(letter)
                true
            }
        }.trim()
    }

    private fun row(mouseY: Double): Int? {
        val row = ((game.window.guiScaledHeight - bottom() - mouseY) / lineHeight).toInt()
        if (row < 0 || row >= chat.linesPerPage) return null
        return row + scroll(lines.`geode$scroll`())
    }

    /** The text of one line, counted from the lowest. */
    fun line(index: Int) = lines
        .`geode$lines`()
        .getOrNull(index)
        ?.parent()
        ?.content()
        ?.string

    /** The game keeps 100, which a busy hub fills in a minute. */
    const val KEPT = 500
    private const val LINE = 9
    private const val CENTERED = 5
    private const val MIDDLE = 132
    private const val HEARTS = 95
    private const val APART = 6

    /** A window without room for this is smaller than the game allows. */
    private const val NARROW = 60
    private const val BETWEEN = 14
    private const val OPEN_BOTTOM = 40
    private const val OPEN_TOP = 6
    private const val LEAST = 18
    private const val MOST = 260
}
