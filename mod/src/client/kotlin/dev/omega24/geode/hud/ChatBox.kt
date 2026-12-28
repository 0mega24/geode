package dev.omega24.geode.hud

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.without
import dev.omega24.geode.mixin.ChatAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.client.multiplayer.chat.GuiMessageSource
import net.minecraft.network.chat.Component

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

    /** Every message that can still be scrolled to. */
    val all: List<Component> get() = lines.`geode$all`().map { it.content }

    val isOpen get() = game.gui.screen() is ChatScreen

    /** Says whether you look at old lines without opening the chat. */
    var peek: () -> Boolean = { false }

    /** The chat needs all of the left side. */
    val isTall get() = isOpen || isPeeking
    val isPeeking get() = isOurs && peek()

    /** Who said a line: a person, the server, or a mod on this PC. */
    enum class Source(val title: String) { PLAYERS("Players"), SERVER("Server"), MODS("Mods") }

    /** The only source that shows; null for all. */
    var only: Source? = null
        set(new) {
            if (field == new) return
            field = new
            chat.rescaleChat()
        }

    // Our short form of a line does not always look like one of a person any more.
    private val said = ArrayDeque<Component>()

    /** Notes that a person wrote [line]. */
    fun wrote(line: Component) {
        said.addLast(line)
        if (said.size > KEPT) said.removeFirst()
    }

    fun shows(message: GuiMessage) = only.let { it == null || it == source(message) }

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
    fun bottom() = if (isOpen) OPEN_BOTTOM else Hud.lowBottom

    fun height(vanilla: Int): Int {
        val free = game.window.guiScaledHeight - bottom() - if (isTall) OPEN_TOP else Hud.leftBottom + APART
        return if (isTall) free.coerceIn(LEAST, MOST) else free.coerceIn(LEAST, vanilla.coerceAtLeast(LEAST))
    }

    /** Never as far as the middle, where the bars and the crosshair are. */
    fun width(vanilla: Int) = minOf(vanilla, (game.window.guiScaledWidth - MIDDLE) / 2)

    /** Hypixel puts spaces before a line for the full width of the chat; this is for the width that it has here. */
    fun center(message: Component): Component {
        val spaces = message.string.indexOfFirst { it != ' ' }
        if (!isOurs || spaces < CENTERED || '\n' in message.string) return message
        val bare = message.without(listOf(0 until spaces))
        val room =
            (width(ChatComponent.getWidth(game.options.chatWidth().get())) / game.options.chatScale().get()).toInt() -
                game.font.width(bare)
        return Component.literal(" ".repeat((room / 2 / game.font.width(" ")).coerceAtLeast(0))).append(bare)
    }

    /** Takes the line away that shows [content]. */
    fun remove(content: Component) {
        if (lines.`geode$all`().removeIf { it.content() == content }) lines.`geode$refresh`()
    }

    /** The whole message under the mouse while the chat is open. */
    fun at(mouseY: Double): Component? = row(mouseY)?.let(::shown)

    /** Only the line under the mouse; null when that is all of the message. */
    fun lineAt(mouseY: Double): String? {
        val line = lines.`geode$lines`().getOrNull(row(mouseY) ?: return null) ?: return null
        if (lines.`geode$lines`().count { it.parent() === line.parent() } == 1) return null
        return buildString {
            line.content().accept { _, _, letter ->
                appendCodePoint(letter)
                true
            }
        }.trim()
    }

    private fun row(mouseY: Double): Int? {
        val scale = game.options.chatScale().get()
        val lineHeight = (9 * (game.options.chatLineSpacing().get() + 1)).toInt() * scale
        val row = ((game.window.guiScaledHeight - bottom() - mouseY) / lineHeight).toInt()
        if (row < 0 || row >= chat.linesPerPage) return null
        return row + lines.`geode$scroll`()
    }

    /** The text of one line, counted from the lowest. */
    fun line(index: Int) = shown(index)?.string

    private fun shown(index: Int) =
        lines
            .`geode$lines`()
            .getOrNull(index)
            ?.parent()
            ?.content()

    /** As many as the game keeps. */
    private const val KEPT = 100
    private const val CENTERED = 5
    private const val MIDDLE = 132
    private const val APART = 6
    private const val OPEN_BOTTOM = 40
    private const val OPEN_TOP = 6
    private const val LEAST = 18
    private const val MOST = 260
}
