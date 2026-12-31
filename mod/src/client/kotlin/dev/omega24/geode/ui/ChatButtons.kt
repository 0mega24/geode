package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatTab
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.util.ARGB
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the open chat has below its lines: who said them, and what to copy after a right click on one. */
object ChatButtons {
    private class Copy(val x: Int, val y: Int, val choices: List<Pair<String, String>>)

    private val clicks = Clicks()
    private var copy: Copy? = null
    private var search: ChatSearch? = null

    internal fun start() = SwappableListener.of(ScreenEvents.AFTER_INIT).register { _, screen, _, _ ->
        if (screen !is ChatScreen) return@register
        copy = null
        ChatBox.words = emptyList()
        search = screen.children().firstNotNullOfOrNull { it as? EditBox }?.let { ChatSearch(screen, it) }
        ScreenKeyboardEvents.allowKeyPress(screen).register { _, event ->
            !ChatBox.isOurs || search?.takes(event) != true
        }
        ScreenEvents.afterExtract(screen).register { _, graphics, mouseX, mouseY, _ ->
            if (!ChatBox.isOurs) return@register
            val game = Minecraft.getInstance()
            clicks.draw(mouseX, mouseY) { Canvas(graphics, game.font, game.window.guiScale, 0f).draw(screen) }
        }
        ScreenMouseEvents.allowMouseClick(screen).register { _, click -> !ChatBox.isOurs || !takes(screen, click) }
        ScreenEvents.remove(screen).register {
            ChatBox.only = null
            ChatBox.words = emptyList()
        }
    }

    private fun Canvas.draw(screen: Screen) = with(clicks) {
        val input = screen.children().firstNotNullOfOrNull { (it as? EditBox)?.value }.orEmpty()
        // The list of commands of the game opens at the same place.
        if (!input.startsWith("/")) {
            if (ChatBox.split == ChatBox.Split.TABS && ChatBox.tabs.isNotEmpty()) tabs(screen)
            search?.takeIf { it.isOpen }?.run { draw() } ?: channel(screen, font.width(input))
        }
        ChatBox.clock?.let { clock ->
            times(clock)
            if (ChatBox.hasBoxes) ChatBox.upper { times(clock) }
        }
        if (ChatBox.hasBoxes) {
            val width = ChatBox.width(
                ChatComponent.getWidth(
                    Minecraft
                        .getInstance()
                        .options
                        .chatWidth()
                        .get(),
                ),
            ) + 12
            val ground = ARGB.black(
                Minecraft
                    .getInstance()
                    .options
                    .textBackgroundOpacity()
                    .get()
                    .toFloat(),
            )
            for ((title, top) in ChatBox.boxes()) {
                fill(0, top - TITLE, width, TITLE, ground)
                at(LEFT.toFloat(), top - TITLE + 2f, MenuTheme.small(guiScale)) { text(title, 0, 0, Theme.quiet) }
            }
        }
        val copy = copy ?: return@with
        val width = copy.choices.maxOf { font.width(it.first) } + 12
        // The lines behind it must not shine through.
        graphics.nextStratum()
        at(copy.x - 2f, copy.y - 2f) { tile(width + 4, copy.choices.size * ROW + 4, ARGB.opaque(Theme.panel)) }
        copy.choices.forEachIndexed { i, (title, text) ->
            button(title, copy.x, copy.y + i * ROW, width, ROW) {
                Minecraft.getInstance().keyboardHandler.clipboard = text
            }
        }
    }

    private class Tab(val title: String, val isOpen: Boolean, val open: () -> Unit)

    private fun all(): List<Tab> {
        val tabs = (listOf(null) + ChatBox.tabs).map { tab ->
            val count = ChatBox.heard.unseen[tab]?.takeIf { ChatBox.counts } ?: 0
            Tab(ChatTab.title(tab) + if (count > 0) " §b$count" else "", tab == ChatBox.only) { ChatBox.only = tab }
        }
        val search = search?.takeIf { ChatBox.canSearch } ?: return tabs
        return tabs + Tab(ChatTab.SEARCH, search.isOpen, search::turn)
    }

    /** With less around the words when there is little room; the last ones go when even that is too wide. */
    private fun Canvas.tabs(screen: Screen) = with(clicks) {
        val all = all()
        val rows = if (ChatBox.hasTwoRows) all.chunked((all.size + 1) / 2) else listOf(all)
        val end = if (ChatBox.hasTwoRows) ChatBox.beforeHearts else screen.width - LEFT
        rows.asReversed().forEachIndexed { up, row ->
            val free = end - LEFT - row.sumOf { font.width(it.title) + ChatTab.BETWEEN }
            val around = (free / row.size).coerceIn(LEFT, ChatTab.AROUND)
            var x = LEFT
            for (tab in row) {
                val width = font.width(tab.title) + around
                if (x + width > end) break
                button(tab.title, x, screen.height - TABS - up * ChatTab.PITCH, width, ROW, tab.isOpen, tab.open)
                x += width + ChatTab.BETWEEN
            }
        }
    }

    /** Beside the lines and not in them, so what you copy has no time in it and no line gets longer. */
    private fun Canvas.times(clock: DateTimeFormatter) {
        for ((y, time) in ChatBox.times()) {
            val text = clock.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))
            at(ChatBox.right + 2f, y.toFloat(), MenuTheme.small(guiScale)) { text(text, 0, 0, Theme.quiet) }
        }
    }

    /** At the end of the line that you write, as long as your words leave room. */
    private fun Canvas.channel(screen: Screen, written: Int) {
        val word = "to ${ChatBox.channel() ?: return}"
        val x = screen.width - font.width(word) - LEFT
        if (written + 2 * ChatTab.AROUND < x) text(word, x, screen.height - INPUT, Theme.quiet)
    }

    private fun takes(screen: Screen, click: MouseButtonEvent): Boolean {
        if (click.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            val message = ChatBox.at(click.y())
            val choices = message?.let {
                listOfNotNull(
                    "Copy" to it.plain,
                    "Copy with formatting" to it.coded,
                    ChatBox.lineAt(click.y())?.let { line -> "Copy this line" to line },
                )
            }
            // The first choice comes up under the mouse, so a second click is enough.
            copy = choices?.let {
                Copy(
                    click.x().toInt() - 6,
                    minOf(click.y().toInt() - ROW / 2, screen.height - it.size * ROW - 4),
                    it,
                )
            }
            return message != null
        }
        val wasOpen = copy != null
        val isUsed = clicks.click(click.x().toInt(), click.y().toInt())
        copy = null
        return isUsed || wasOpen
    }

    private const val LEFT = 4
    private const val ROW = 13
    private const val TITLE = 10

    /** From the bottom of the screen to the top of what you write. */
    private const val INPUT = 12

    /** From the bottom of the screen, between the lines and the one that you write. */
    private const val TABS = 34
}
