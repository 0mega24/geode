package dev.omega24.geode.rei

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.row
import dev.omega24.geode.loader.MixinCalls.ItemListElement
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor

/** REI out of the same parts as our own menus. It names nothing of REI, so it also loads without it. */
object ListLook {
    var isOurs = true

    /** The strip at the bottom stays free. */
    fun bottom() = if (isOurs && Hud.hasStrip) Hud.STRIP_HEIGHT else 0

    private fun canvas(graphics: GuiGraphicsExtractor): Canvas {
        val game = Minecraft.getInstance()
        return Canvas(graphics, game.font, game.window.guiScale, 0f)
    }

    fun draw(
        graphics: GuiGraphicsExtractor,
        part: ItemListElement,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        isLit: Boolean,
    ): Boolean {
        if (!isOurs) return false
        // The second layer of a thing that is one thing with us.
        if (width == 0) return true
        val canvas = canvas(graphics)
        if (part == ItemListElement.SLOT) {
            canvas.cell(x, y)
        } else if (part == ItemListElement.LIGHT) {
            canvas.light(x, y, width, height)
        } else {
            val low = graphics.guiHeight() - bottom() - 2
            canvas.run {
                at(x.toFloat(), y.toFloat()) {
                    when (part) {
                        ItemListElement.CARD -> {
                            if (MenuTheme.hasCard) {
                                tile(
                                    width,
                                    minOf(height, low - y),
                                    MenuTheme.panel,
                                )
                            }
                        }

                        ItemListElement.PANEL -> {
                            tile(width, height, MenuTheme.panel)
                        }

                        ItemListElement.TAB -> {
                            tile(
                                width,
                                height,
                                if (isLit) Theme.selected else Theme.slot,
                                Theme.cardEdge,
                            )
                        }

                        ItemListElement.FIELD -> {
                            row(width, height, isLit)
                        }

                        ItemListElement.BUTTON -> {
                            button(width, height, isLit)
                        }

                        ItemListElement.SLOT, ItemListElement.LIGHT -> {}
                    }
                }
            }
        }
        return true
    }

    /** An arrow says what it is. A button with words needs its edge, or it reads as a text. */
    private fun Canvas.button(width: Int, height: Int, isLit: Boolean) =
        if (width > 2 * height) row(width, height, isLit) else key(width, height, isLit)

    /** An edge where the group ends, and no pixel in a corner where two edges meet, as on a card. */
    fun group(graphics: GuiGraphicsExtractor, x: Int, y: Int, size: Int, joins: Int) = canvas(graphics).run {
        val (left, right, up, down) = List(4) { if (joins shr it and 1 == 1) 0 else 1 }
        val (wide, high) = size - left - right to size - up - down
        fill(x + left, y + up, wide, high, Theme.selected)
        if (left == 1) fill(x, y + up, 1, high, Theme.cardEdge)
        if (right == 1) fill(x + size - 1, y + up, 1, high, Theme.cardEdge)
        if (up == 1) fill(x + left, y, wide, 1, Theme.cardEdge)
        if (down == 1) fill(x + left, y + size - 1, wide, 1, Theme.cardEdge)
    }

    fun arrow(graphics: GuiGraphicsExtractor, x: Int, y: Int, size: Int, isNext: Boolean, isLit: Boolean) {
        val canvas = canvas(graphics)
        val text = if (isNext) ">" else "<"
        val left = x + (size - canvas.font.width(text) + 1) / 2
        canvas.text(text, left, y + (size - 8) / 2, if (isLit) Theme.text else Theme.quiet)
    }
}
