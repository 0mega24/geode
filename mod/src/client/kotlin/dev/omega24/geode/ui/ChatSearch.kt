package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.screen.v1.Screens
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

/**
 * The search of the open chat stands where you write. What you wrote waits below it, and nothing that you type here goes
 * to the server. All words have to be in a message, as in Enhanced Chat.
 */
internal class ChatSearch(private val screen: Screen, private val input: EditBox) {
    private val field = Minecraft.getInstance().font.let { font ->
        val left = input.x + font.width("$TITLE ")
        EditBox(font, left, input.y, screen.width - left - HITS, input.height, Component.literal(TITLE))
    }
    val isOpen get() = field.visible

    init {
        field.setBordered(false)
        field.setMaxLength(60)
        field.visible = false
        field.setResponder { ChatBox.words = it.split(' ').filter(String::isNotBlank) }
        Screens.getWidgets(screen) += field
    }

    /** It stays over the line that you write. */
    fun place() {
        field.y = input.y
        field.width = screen.width - field.x - HITS
    }

    fun turn() = if (isOpen) close() else open()

    private fun open() {
        input.visible = false
        input.setCanLoseFocus(true)
        field.visible = true
        screen.focused = field
    }

    private fun close() {
        field.value = ""
        field.visible = false
        input.visible = true
        screen.focused = input
        input.setCanLoseFocus(false)
    }

    /** True for keys that the chat must not see: Enter would send what you wrote before. */
    fun takes(event: KeyEvent): Boolean {
        if (event.key() == InputConstants.KEY_F && Minecraft.getInstance().hasControlDown()) {
            if (isOpen || (ChatBox.canSearch && !input.value.startsWith("/"))) turn()
            return true
        }
        if (!isOpen) return false
        if (event.isEscape) close() else screen.focused = field
        return event.isEscape || event.isConfirmation || event.key() in OTHERS
    }

    fun Canvas.draw() {
        text(TITLE, input.x, input.y, Theme.quiet)
        if (ChatBox.words.isEmpty()) return
        val hits = ChatBox.hits
        textRight(if (hits == 1) "1 hit" else "$hits hits", screen.width - input.x, input.y, Theme.quiet)
    }

    private companion object {
        const val TITLE = "Search"

        /** For `500 hits`. */
        const val HITS = 56

        /** They bring back what you sent before, or finish a command. */
        val OTHERS = setOf(InputConstants.KEY_UP, InputConstants.KEY_DOWN, InputConstants.KEY_TAB)
    }
}
