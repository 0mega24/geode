package dev.omega24.geode.hud

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.without
import dev.omega24.geode.mixin.ChatAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Gui
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.client.multiplayer.chat.GuiMessageSource
import net.minecraft.client.multiplayer.chat.GuiMessageTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.resources.Identifier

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

    /** Null at the start of the game: a module that is on starts before there is a chat. */
    private val gui: Gui? get() = game.gui

    private fun redraw() = gui?.hud?.chat?.rescaleChat()

    /** Every message that can still be scrolled to. */
    val all: List<Component> get() = gui?.let { lines.`geode$all`() }.orEmpty().map { it.content }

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

    /** The only source that shows; null for all. */
    var only: Source? = null
        set(new) {
            if (field == new) return
            field = new
            redraw()
        }

    // Our short form of a line does not always look like one of a person any more.
    internal val said = ArrayDeque<Component>()

    /** Notes that a person wrote [line]. */
    fun wrote(line: Component) {
        said.addLast(line)
        if (said.size > KEPT) said.removeFirst()
    }

    /** Parts of the lines of mods that do not show; `*` is all of them. */
    var hidden = emptyList<String>()
        set(new) {
            if (field == new) return
            field = new
            redraw()
        }

    fun shows(message: GuiMessage) = only.let { it == null || it == source(message) } && !hides(message)

    private fun hides(message: GuiMessage) = hidden.isNotEmpty() && source(message) == Source.MODS &&
        hidden.any { it == "*" || message.content.string.contains(it, ignoreCase = true) }

    private fun source(message: GuiMessage) = when {
        message.source == GuiMessageSource.PLAYER || said.any { it === message.content } -> Source.PLAYERS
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
        OPEN_BOTTOM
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
    fun remove(content: Component) {
        if (lines.`geode$all`().removeIf { it.content() == content }) lines.`geode$refresh`()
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
    private const val APART = 6

    /** A window without room for this is smaller than the game allows. */
    private const val NARROW = 60
    private const val BETWEEN = 14
    private const val OPEN_BOTTOM = 40
    private const val OPEN_TOP = 6
    private const val LEAST = 18
    private const val MOST = 260
}
