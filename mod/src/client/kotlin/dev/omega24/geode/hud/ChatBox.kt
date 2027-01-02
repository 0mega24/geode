package dev.omega24.geode.hud

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.mixin.ChatAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.client.multiplayer.chat.GuiMessageSource
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.resources.Identifier
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

/**
 * The place of the chat on the HUD. The game still keeps, wraps and scrolls the lines. It is as large as the settings of
 * the game say, and stands above the hotbar, the hearts and our bars; less only where the window has no room for that.
 */
object ChatBox {
    private var owners = 0

    val isOurs get() = owners > 0 && Boards.place.inSkyBlock

    /** Whether a message that comes now will stand here, also before the place is known. */
    val takesMessages get() = owners > 0 && Boards.isChatOfSkyBlock
    private val game get() = Minecraft.getInstance()
    private val chat get() = game.gui.hud.chat
    private val lines get() = chat as ChatAccessor

    /** Modules that are on start before the game has a chat, and then nothing is in it. */
    internal fun redraw() {
        if (game.isGameLoadFinished) chat.rescaleChat()
    }

    internal val messages: List<GuiMessage> get() = lines.`geode$all`()

    internal fun rows(ofUpper: Boolean) = part(lines.`geode$lines`(), ofUpper).size

    /** Every message that can still be scrolled to. */
    val all: List<Component> get() = if (game.isGameLoadFinished) messages.map { it.content } else emptyList()

    val isOpen get() = game.gui.screen() is ChatScreen

    /** Says whether you look at old lines without opening the chat. */
    var peek: () -> Boolean = { false }

    /** The chat needs all of the left side. */
    val isTall get() = isOpen || isPeeking
    val isPeeking get() = isOurs && peek()

    /** Who said a line: a person, the server, or a mod on this PC. */
    enum class Source(val title: String) { PLAYERS("Players"), SERVER("Server"), MODS("Mods") }

    /** How the open chat tells them apart: tabs above or below the lines, or a box for people. */
    enum class Split(val word: String) { TOP("top"), BOTTOM("bottom"), BOXES("boxes") }

    var split = Split.TOP
        set(new) {
            if (field == new) return
            field = new
            OpenTabs.only = null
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

    /** When the page that lies over the chat opened, in ticks of the HUD; null without one. */
    private var pageSince: Int? = null

    /** Under a page only what came after it opened, or the old lines would look out from behind its texts. */
    private fun overPage(all: List<GuiMessage.Line>): List<GuiMessage.Line> {
        val since = if (VanillaHud.isPageOpen) pageSince ?: game.gui.hud.guiTicks else null
        pageSince = since
        return if (since == null) all else all.takeWhile { it.parent().addedTime > since }
    }

    /** The lines of the box that is drawn now, the newest first; for the mouse it is the lower one. */
    @JvmOverloads
    fun part(all: List<GuiMessage.Line>, ofUpper: Boolean = isUpper) = box(overPage(all), ofUpper)

    private fun box(all: List<GuiMessage.Line>, ofUpper: Boolean): List<GuiMessage.Line> {
        if (!hasBoxes) return all
        if (from.size != all.size || from.firstOrNull() !== all.firstOrNull()) {
            from = all.toList()
            parts = from.partition { source(it.parent()) == Source.PLAYERS }
        }
        return if (ofUpper) parts.second else parts.first
    }

    fun scroll(lines: Int) = if (hasBoxes && isUpper) 0 else lines

    /** Whether you stay at the line that you read when this comes: only the lower box can be scrolled. */
    fun pushes(message: GuiMessage) = !hasBoxes || source(message) == Source.PLAYERS

    /** The message as it stands in the list, for the width of now. */
    fun mark(whole: GuiMessage): GuiMessage {
        if (whole.addedTime == game.gui.hud.guiTicks) arrived.putIfAbsent(whole.addedTime, Dates.now())
        if (arrived.size > KEPT) arrived.remove(arrived.keys.first())
        if (!isOurs || !fits || whole.source == GuiMessageSource.SYSTEM_CLIENT) return whole
        val text = fit(whole.content, wide) { game.font.width(it) }
        if (text === whole.content) return whole
        return GuiMessage(whole.addedTime, text, whole.signature, whole.source, whole.tag)
    }

    /** Whether the text in the middle and the dividers of Hypixel are for the width that the chat has. */
    var fits = false
        set(new) {
            if (field == new) return
            field = new
            redraw()
        }

    /** The room for one line, in its own units. */
    internal val wide
        get() = (width(ChatComponent.getWidth(game.options.chatWidth().get())) / game.options.chatScale().get()).toInt()

    /** When a line came that you did not have yet; null for one from before. */
    internal fun came(line: GuiMessage.Line) = arrived[line.parent().addedTime]

    /** The last time that one came. */
    internal val newest get() = arrived.lastEntry()?.value ?: 0L

    /** The second size of text, for what you read second. */
    val SMALL = FontDescription.Resource(Identifier.fromNamespaceAndPath("geode", "small"))

    /** Where your words go, as the open chat says it. */
    var channel: () -> String? = { null }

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

    fun shows(message: GuiMessage) = OpenTabs.shows(message) && !hides(message) &&
        (words.isEmpty() || message.content.string.let { text -> words.all { text.contains(it, ignoreCase = true) } })

    internal fun hides(message: GuiMessage) = hidden.isNotEmpty() && source(message) == Source.MODS &&
        hidden.any { it == "*" || message.content.string.contains(it, ignoreCase = true) }

    internal fun source(message: GuiMessage) = when {
        message.source == GuiMessageSource.PLAYER || OpenTabs.heard.name(message.content) != null -> Source.PLAYERS
        message.source == GuiMessageSource.SYSTEM_CLIENT -> Source.MODS
        else -> Source.SERVER
    }

    fun own(scope: Scope) {
        owners++
        scope.onStop { owners-- }
    }

    /** The same for the chat of the game, which would lie on a line that stands higher than its own. */
    fun bottom(vanilla: Int) = when {
        isOurs -> bottom()
        isOpen -> vanilla + ChatInput.floor
        else -> vanilla
    }

    /** From the bottom of the screen to the lowest line, in screen units. */
    fun bottom() = lowest() + if (hasBoxes && isUpper) (ChatRows.ofPeople(whole()) * scale).toInt() + BETWEEN else 0

    private fun lowest() = when {
        !isOpen -> ChatRoom.lowBottom
        OpenTabs.areShown && !OpenTabs.areOnTop -> ChatInput.floor + ChatInput.HIGH + OpenTabs.high
        else -> ChatInput.floor + ChatInput.HIGH
    }

    /** A part of the open chat, in screen units: where it starts, and its first line, which is lower with few of them. */
    class Lines(val name: String?, val top: Int, val first: Int)

    /** With what stands above the lines of each: its name, or the tabs. */
    fun boxes(): List<Lines> {
        if (!hasBoxes) return listOf(Lines(null, ChatInput.top, firstLine()))
        val lower = Lines("Players", firstLine() - BETWEEN, firstLine())
        var upper = lower
        upper { upper = Lines("Server and mods", ChatInput.top, firstLine()) }
        return listOf(upper, lower)
    }

    private fun firstLine() = game.window.guiScaledHeight - bottom() -
        (minOf(chat.linesPerPage, part(lines.`geode$lines`()).size) * lineHeight).toInt()

    internal val names get() = if (hasBoxes) (2 * BETWEEN / scale).toInt() else 0
    internal val rowHeight get() = (9 * (game.options.chatLineSpacing().get() + 1)).toInt()
    internal val scale get() = game.options.chatScale().get()
    private val lineHeight get() = rowHeight * scale
    private val closedHeight get() = ChatComponent.getHeight(game.options.chatHeightUnfocused().get())

    private fun whole() = whole(closedHeight)

    /** What the closed chat takes of the screen where it has the room. */
    internal val usualHeight get() = (closedHeight * scale).toInt()

    /** Over the game no message starts in its middle; the open chat is a list that you scroll line by line. */
    fun height(vanilla: Int): Int {
        val room = room(vanilla)
        return if (isTall) room else room - cutRows(room / rowHeight) * rowHeight
    }

    /**
     * How many of the highest [rows] belong to a message that starts above them; 0 when it is longer than all of them. Asked
     * for many times in a frame, so it makes nothing new.
     */
    private fun cutRows(rows: Int): Int {
        val all = part(lines.`geode$lines`())
        val above = scroll(lines.`geode$scroll`()) + rows
        var cut = 0
        while (cut < rows && all.getOrNull(above - cut)?.endOfEntry() == false) cut++
        return if (cut < rows) cut else 0
    }

    private fun room(vanilla: Int): Int {
        val all = whole(vanilla)
        if (!hasBoxes) return all
        // Without room for both there is one, for people.
        if (ChatRoom.isTight && !isTall && all < LEAST + 2 * BETWEEN + LINE) return if (isUpper) 0 else all
        val lower = ChatRows.ofPeople(all)
        return if (isUpper) (all - lower - names).coerceAtLeast(LINE) else lower
    }

    private fun whole(vanilla: Int): Int {
        val screen = game.window.guiScaledHeight
        val top = when {
            isOpen -> ChatInput.linesTop
            isTall -> HudPositions.GAP
            ChatRoom.isTight -> ChatRoom.leftBottom + APART
            else -> maxOf(ChatRoom.leftBottom + APART, ChatRoom.belowCrosshair(screen))
        }
        val free = ((screen - lowest() - top) / scale).toInt()
        // What you put at this side goes before the chat, which has all of the side again when you open it.
        if (ChatRoom.isTight && !isTall) return free.coerceIn(0, vanilla.coerceAtLeast(LEAST))
        if (isOpen) return free.coerceIn(rowHeight, maxOf(rowHeight, ChatInput.linesHeight))
        return free.coerceIn(LEAST, maxOf(LEAST, if (isTall) ChatInput.heightOfGame else vanilla))
    }

    /** As in the game, open and closed, but for what stands at the right in a narrow window. */
    fun width(vanilla: Int) =
        minOf(vanilla, maxOf(NARROW, ZoneColumns.leftOfRight - 2 * APART - if (clock == null) 0 else TIME))

    /** Where it ends, from the left edge of the screen, with the ground behind the lines. */
    val right get() = width(ChatComponent.getWidth(game.options.chatWidth().get())) + ceil(2 * APART * scale).toInt()

    /** The width at the last [wrap]; below zero outside of SkyBlock, where other lines show. */
    private var wrapped = 0

    /** The next [wrap] breaks all lines anew, for letters that are not as wide as before. */
    fun newLetters() {
        wrapped = 0
        ChatRows.forget()
    }

    /**
     * The game keeps the lines as they are when the window or the GUI scale changes, and ours have another width on
     * SkyBlock. You stay at the message that you read.
     */
    fun wrap() {
        val vanilla = ChatComponent.getWidth(game.options.chatWidth().get())
        val now = if (isOurs) width(vanilla) else -vanilla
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
    internal const val LINE = 9
    private const val APART = 6

    /** A window without room for this is smaller than the game allows. */
    private const val NARROW = 60
    private const val BETWEEN = 14
    private const val LEAST = 18

    /** For the time beside a line. */
    private const val TIME = 36
}
