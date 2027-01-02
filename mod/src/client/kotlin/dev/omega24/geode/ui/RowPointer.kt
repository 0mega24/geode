package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Signal
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.RecipeViewer
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.loader.SwappableListener
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen

/** The rows of the cards of the HUD while the mouse is free: with the chat or a menu open. */
object RowPointer {
    /** [at] is as wide as the card. */
    class PointedRow(val row: CardRow, val graphics: GuiGraphicsExtractor, val at: ScreenRectangle)

    class PressedRow(val row: CardRow) {
        /** The chat or the menu does not get the click then. */
        var isUsed = false
    }

    val pointed = Signal<PointedRow>(Cost.FRAME)
    val pressed = Signal<PressedRow>()

    internal fun start() = SwappableListener.of(ScreenEvents.AFTER_INIT).register { _, screen, _, _ ->
        if (!isFree(screen)) return@register
        ScreenMouseEvents.allowMouseClick(screen).register { _, click ->
            if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return@register true
            val (x, y) = click.x().toInt() to click.y().toInt()
            part(x, y)?.click?.let {
                it()
                return@register false
            }
            val row = at(x, y).takeIf { pressed.isHeard } ?: return@register true
            !PressedRow(row).also(pressed::send).isUsed
        }
    }

    /** At the last moment before the hover text of the game: a text that comes later is not drawn. */
    internal fun look(graphics: GuiGraphicsExtractor) {
        if (!pointed.isHeard || PartMenu.isOpen) return
        val game = Minecraft.getInstance()
        if (!isFree(game.gui.screen())) return
        val (x, y) = game.mouseHandler.run { getScaledXPos(game.window).toInt() to getScaledYPos(game.window).toInt() }
        val row = at(x, y) ?: return
        val card = Hud.drawn.getValue(part(x, y) ?: return)
        pointed.send(PointedRow(row, graphics, ScreenRectangle(card.left(), y - HIGH / 2, card.width(), HIGH)))
    }

    internal fun isFree(screen: Screen?) = screen is ChatScreen || screen is AbstractContainerScreen<*>

    /** The part that stands there, when nothing else lies on it. */
    internal fun part(x: Int, y: Int): HudPart? = Hud.drawn.entries
        .lastOrNull { (part, at) -> part.zone != Zone.OVER && at.containsPoint(x, y) }
        ?.key
        ?.takeUnless { isUnder(x, y) }

    internal fun at(x: Int, y: Int): CardRow? = Hud.drawn.entries
        .firstOrNull { (part, at) -> part is ListPart && at.containsPoint(x, y) }
        ?.let { (part, at) -> (part as ListPart).rowAt((y - at.top()).toFloat() / at.height()) }
        ?.takeUnless { isUnder(x, y) }

    /** Whether a menu, its button or the item list lies there, or the click is for the item on the mouse. */
    private fun isUnder(x: Int, y: Int): Boolean {
        val screen = Minecraft.getInstance().gui.screen() as? AbstractContainerScreen<*> ?: return false
        val menu = screen as MenuSizeAccessor
        return !screen.menu.carried.isEmpty ||
            !menu.`geode$isOutside`(x.toDouble(), y.toDouble(), menu.`geode$left`(), menu.`geode$top`()) ||
            OriginalButton.isAt(screen, x, y) || RecipeViewer.isOnList(x, y)
    }

    /** As high as a line of the card. */
    private const val HIGH = 10
}
