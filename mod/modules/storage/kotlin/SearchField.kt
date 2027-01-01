package dev.omega24.geode.module.storage

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

/** What gets the name that you are typing, and the name that it has. */
class Naming(val old: String, val set: (String) -> Unit)

/** The field on the line at the bottom: for the search, and for each name that you give. */
class SearchField(private val screen: Screen, private val view: View, private val changed: () -> Unit) {
    private var naming: Naming? = null
    private lateinit var box: EditBox

    val x get() = (screen.width - WIDTH) / 2
    private val y get() = screen.height - Room.STRIP

    /** Whether you type; then no key may do anything else. */
    val isTyping get() = box.isFocused
    val isNaming get() = naming != null

    fun open(): EditBox {
        box = EditBox(Minecraft.getInstance().font, x + 5, y + 5, WIDTH - 10, 9, Component.literal("Search"))
        box.setBordered(false)
        box.setMaxLength(60)
        box.value = view.search
        box.setHint(Component.literal(HINT))
        box.setResponder {
            if (naming != null) return@setResponder
            view.search = it
            changed()
        }
        return box
    }

    fun name(new: Naming) {
        naming = new
        box.value = new.old
        screen.setFocused(box)
    }

    /** With [total] at the right. */
    fun Canvas.field(total: String, mouse: Clickable) {
        at(x.toFloat(), y + 1f) {
            tile(WIDTH, 16, Theme.slot, if (isTyping) Theme.selectedTop else Theme.cardEdge, cut = 1)
        }
        val width = font.width(total)
        textRight(total, x + WIDTH - 5, y + 5, if (total.startsWith("=")) Theme.green else Theme.quiet)
        box.width = WIDTH - 10 - if (width == 0) 0 else width + 6
        box.setHint(Component.literal(if (width == 0) HINT else ""))
        box.extractRenderState(graphics, mouse.mouseX, mouse.mouseY, 0f)
    }

    /** A press on it, but beside its words: those take it themselves. */
    fun click(x: Int, y: Int): Boolean {
        if (x !in this.x until this.x + WIDTH || y < this.y || box.isMouseOver(x.toDouble(), y.toDouble())) return false
        screen.setFocused(box)
        return true
    }

    /** Returns whether the key is used up. Escape goes on, which closes the menu. */
    fun key(event: KeyEvent): Boolean {
        if (event.hasControlDown() && event.key() == InputConstants.KEY_F) {
            screen.setFocused(box)
            return true
        }
        if (!isTyping || event.isEscape) return false
        if (event.isConfirmation) {
            naming?.let {
                it.set(box.value.trim())
                naming = null
                box.value = view.search
                changed()
            }
            screen.setFocused(null)
            return true
        }
        box.keyPressed(event)
        return true
    }

    private companion object {
        const val WIDTH = Room.OWN_WIDTH
        const val HINT = "Search or sum, Ctrl+F"
    }
}
