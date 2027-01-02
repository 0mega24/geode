package dev.omega24.geode.ui

import dev.omega24.geode.game.OriginalMenu
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.hud.Beside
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
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * From each page of ours to the menu of the server that it stands for, and back. The page only leaves room for it: it is
 * drawn here, so a page that is wrong has it too.
 */
object OriginalButton {
    const val SIDE = 18
    private const val LEFT_BUTTON = 1

    private val LOGO = Identifier.fromNamespaceAndPath("geode", "logo")
    private val block by lazy { ItemStack(Items.GRASS_BLOCK) }
    private val grass = ItemPicture()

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
        val canvas = Canvas(graphics, game.font, game.window.guiScale, 0f)
        canvas.at(at.left().toFloat(), at.top().toFloat()) {
            canvas.key(at.width(), at.height(), isLit)
            val size = minOf(at.width(), at.height()) - 2
            canvas.at(1f, 1f, size / 16f) {
                if (screen is StandsFor) {
                    grass.draw(graphics, block, 0, 0)
                } else {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, LOGO, 0, 0, 16, 16)
                }
            }
        }
    }

    /** What it says under the mouse, at the last moment before the hover text of the game. */
    internal fun look(graphics: GuiGraphicsExtractor) {
        val game = Minecraft.getInstance()
        val screen = game.gui.screen()?.takeIf(::isOn) ?: return
        val (x, y) = game.mouseHandler.run { getScaledXPos(game.window).toInt() to getScaledYPos(game.window).toInt() }
        val at = place(screen)?.takeIf { it.containsPoint(x, y) } ?: return
        val title = if (screen is StandsFor) "Vanilla menu" else "Back to Geode"
        val page = Beside.page(screen) ?: at
        Beside(at, page, isAbove = page.overlaps(at)).show(graphics, title)
    }

    fun isAt(screen: Screen, x: Int, y: Int) = isOn(screen) && place(screen)?.containsPoint(x, y) == true
}
