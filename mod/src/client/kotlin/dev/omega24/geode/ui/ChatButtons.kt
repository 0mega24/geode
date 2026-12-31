package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.util.ARGB

/** What the open chat has below its lines: who said them, and what to copy after a right click on one. */
object ChatButtons {
    private class Copy(val x: Int, val y: Int, val choices: List<Pair<String, String>>)

    private val clicks = Clicks()
    private var copy: Copy? = null

    internal fun start() = SwappableListener.of(ScreenEvents.AFTER_INIT).register { _, screen, _, _ ->
        if (screen !is ChatScreen) return@register
        copy = null
        ScreenEvents.afterExtract(screen).register { _, graphics, mouseX, mouseY, _ ->
            if (!ChatBox.isOurs) return@register
            val game = Minecraft.getInstance()
            clicks.draw(mouseX, mouseY) { Canvas(graphics, game.font, game.window.guiScale, 0f).draw(screen) }
        }
        ScreenMouseEvents.allowMouseClick(screen).register { _, click -> !ChatBox.isOurs || !takes(screen, click) }
        ScreenEvents.remove(screen).register { ChatBox.only = null }
    }

    private fun Canvas.draw(screen: Screen) = with(clicks) {
        var x = LEFT
        // The list of commands of the game opens at the same place.
        val isCommand = screen.children().any { it is EditBox && it.value.startsWith("/") }
        if (ChatBox.split == ChatBox.Split.TABS && !isCommand) {
            for (source in listOf(null) + ChatBox.Source.entries) {
                val title = source?.title ?: "All"
                val width = font.width(title) + 12
                button(title, x, screen.height - TABS, width, ROW, source == ChatBox.only) { ChatBox.only = source }
                x += width + 3
            }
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

    /** From the bottom of the screen, between the lines and the one that you write. */
    private const val TABS = 34
}
