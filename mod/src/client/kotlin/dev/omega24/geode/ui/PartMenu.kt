package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.PartAction
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen

/**
 * A right click on a part of the HUD while the chat or a menu is open, and what you can do with the part then. It starts
 * before the chat, which takes a right click on all of a line, also beside its words.
 */
object PartMenu {
    private class Chosen(val part: HudPart, val row: CardRow?, val x: Int, val y: Int)

    var isOn = false
    private var chosen: Chosen? = null
    internal val isOpen get() = chosen != null

    /** The one that you clicked and that asks whether you are sure. */
    private var asked = ""
    private val clicks = Clicks()

    internal fun start() = SwappableListener.of(ScreenEvents.AFTER_INIT).register { _, screen, _, _ ->
        chosen = null
        if (!RowPointer.isFree(screen)) return@register
        ScreenMouseEvents.allowMouseClick(screen).register { _, click ->
            !takes(click.button(), click.x().toInt(), click.y().toInt())
        }
        ScreenKeyboardEvents.allowKeyPress(screen).register { _, event ->
            val isClosing = chosen != null && event.isEscape
            if (isClosing) chosen = null
            !isClosing
        }
        ScreenEvents.afterExtract(screen).register { _, graphics, mouseX, mouseY, _ ->
            val at = chosen ?: return@register
            val game = Minecraft.getInstance()
            clicks.draw(mouseX, mouseY) {
                graphics.nextStratum()
                Canvas(graphics, game.font, game.window.guiScale, 0f).draw(screen, at)
            }
        }
        ScreenEvents.remove(screen).register { chosen = null }
    }

    /** With the menu open any click is for it, or closes it. */
    private fun takes(button: Int, x: Int, y: Int): Boolean {
        val wasOpen = chosen != null
        if (wasOpen && button == InputConstants.MOUSE_BUTTON_LEFT && clicks.click(x, y)) return true
        chosen = null
        asked = ""
        if (!isOn || button != InputConstants.MOUSE_BUTTON_RIGHT) return wasOpen
        val part = RowPointer.part(x, y) ?: return wasOpen
        chosen = Chosen(part, RowPointer.at(x, y), x, y)
        return true
    }

    private fun Canvas.draw(screen: Screen, at: Chosen) {
        val choices = actions(screen, at).map { one ->
            val isAsked = one.asks && asked == one.name
            (if (isAsked) "Sure?" else one.name) to {
                asked = ""
                if (one.asks && !isAsked) {
                    asked = one.name
                } else {
                    if (!one.stays) chosen = null
                    one.run()
                }
            }
        }
        val x = minOf(at.x - 6, screen.width - SmallMenu.width(choices) - 2)
        with(SmallMenu(x, SmallMenu.top(at.y, choices.size, screen.height), choices)) { draw(clicks) }
    }

    private fun actions(screen: Screen, at: Chosen): List<PartAction> {
        val part = at.part
        val lines = (part as? ListPart)?.lineActions(at.row).orEmpty()
        return part.offers(at.row) + lines + listOf(
            PartAction("Settings") {
                SettingsScreen.show(part)
                show(SettingsScreen(screen))
            },
            PartAction("Move HUD") { show(HudEditor(screen, part)) },
        )
    }

    /** Opens Move HUD over the open menu, with the part under the mouse. */
    fun edit() {
        val game = Minecraft.getInstance()
        val (x, y) = game.mouseHandler.run { getScaledXPos(game.window).toInt() to getScaledYPos(game.window).toInt() }
        show(HudEditor(game.gui.screen(), RowPointer.part(x, y)))
    }

    private fun show(screen: Screen) = Minecraft.getInstance().let { it.schedule { it.gui.setScreen(screen) } }
}
