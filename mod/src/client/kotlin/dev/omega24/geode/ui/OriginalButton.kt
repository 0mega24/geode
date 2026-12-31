package dev.omega24.geode.ui

import dev.omega24.geode.game.OriginalMenu
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.key
import dev.omega24.geode.loader.SwappableListener
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.network.chat.Component
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * From each page of ours to the menu of the server that it stands for, and back. The page only leaves room for it: it is
 * drawn here, so a page that is wrong has it too.
 */
object OriginalButton {
    const val SIDE = 18
    private const val LEFT_BUTTON = 1

    private class Destination(item: Item, title: String) {
        val stack = ItemStack(item)
        val title: Component = Component.literal(title)
        val picture = ItemPicture()
    }

    private val there by lazy { Destination(Items.CHEST, "Original menu") }
    private val back by lazy { Destination(Items.AMETHYST_CLUSTER, "Back to Geode") }

    internal fun start() = SwappableListener.of(ScreenEvents.AFTER_INIT).register { _, screen, _, _ ->
        if (!isOn(screen)) return@register
        ScreenEvents.afterExtract(screen).register { _, graphics, mouseX, mouseY, _ ->
            place(screen)?.let { draw(graphics, screen, it, it.containsPoint(mouseX, mouseY)) }
        }
    }

    /** Before the page and other mods hear of the click: the item list takes some that are not on it. */
    internal fun press(click: MouseButtonInfo): Boolean {
        val game = Minecraft.getInstance()
        val screen = game.gui.screen()?.takeIf { game.gui.overlay() == null } ?: return false
        if (click.button() != LEFT_BUTTON || !isOn(screen)) return false
        val (x, y) = game.mouseHandler.run { getScaledXPos(game.window) to getScaledYPos(game.window) }
        if (place(screen)?.containsPoint(x.toInt(), y.toInt()) != true) return false
        if (screen is StandsFor) OriginalMenu.show(screen) else OriginalMenu.leave(screen)
        return true
    }

    private fun isOn(screen: Screen) = screen is StandsFor || OriginalMenu.isOriginal(screen)

    /** Where it is on this [screen], always inside of the window; null on a menu that you did not ask for. */
    fun place(screen: Screen): ScreenRectangle? {
        val corner = ScreenRectangle(Space.NEAR, Space.NEAR, SIDE, SIDE)
        val at = when {
            screen is StandsFor -> screen.spare ?: corner
            !OriginalMenu.isWanted -> return null
            else -> (screen as MenuSizeAccessor).run { beside(`geode$left`(), `geode$top`()) }
        }
        return ScreenRectangle(maxOf(at.left(), 0), maxOf(at.top(), 0), at.width(), at.height())
    }

    /** At the left of a card with this corner. */
    fun beside(left: Int, top: Int) = ScreenRectangle(left - Space.APART - SIDE, top, SIDE, SIDE)

    private fun draw(graphics: GuiGraphicsExtractor, screen: Screen, at: ScreenRectangle, isLit: Boolean) {
        val game = Minecraft.getInstance()
        val way = if (screen is StandsFor) there else back
        val canvas = Canvas(graphics, game.font, game.window.guiScale, 0f)
        canvas.at(at.left().toFloat(), at.top().toFloat()) {
            canvas.key(at.width(), at.height(), isLit)
            val size = minOf(at.width(), at.height()) - 2
            canvas.at(1f, 1f, size / 16f) { way.picture.draw(graphics, way.stack, 0, 0) }
        }
        if (isLit) graphics.setTooltipForNextFrame(game.font, way.title, at.right(), at.bottom())
    }
}
