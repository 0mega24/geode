package dev.omega24.geode.rei

import dev.omega24.geode.engine.Ports.ListPart
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Parts
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.row
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** REI out of the same parts as our own menus. It names nothing of REI, so it also loads without it. */
object ListLook {
    var isOurs = true
    private val table by lazy { ItemStack(Items.CRAFTING_TABLE) }
    private val picture = ItemPicture()

    fun draw(
        graphics: GuiGraphicsExtractor,
        part: ListPart,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        isLit: Boolean,
        tint: Int,
    ): Boolean {
        if (!isOurs) return false
        // The second layer of a thing that is one thing with us.
        if (width == 0) return true
        val game = Minecraft.getInstance()
        // The strip at the bottom stays free.
        val low = game.window.guiScaledHeight - if (Hud.hasStrip) Hud.STRIP_HEIGHT + 2 else 0
        val canvas = Canvas(graphics, game.font, game.window.guiScale, 0f)
        if (part == ListPart.SLOT) {
            canvas.cell(x, y)
        } else if (part == ListPart.LIGHT) {
            canvas.light(x, y, width, height)
        } else {
            canvas.run {
                at(x.toFloat(), y.toFloat()) {
                    when (part) {
                        ListPart.CARD -> if (Parts.hasCard) tile(width, minOf(height, low - y), Parts.panel)
                        ListPart.PANEL -> tile(width, height, Parts.panel)
                        ListPart.TAB -> tile(width, height, if (isLit) Theme.selected else Theme.slot, Theme.cardEdge)
                        ListPart.FIELD -> row(width, height, isLit)
                        else -> key(width, height, isLit || tint == ONLY_CRAFTABLE)
                    }
                }
            }
        }
        if (tint == ALL || tint == ONLY_CRAFTABLE) picture.draw(graphics, table, x + 2, y + 2)
        return true
    }

    fun color(color: Int) = when {
        !isOurs -> color
        color == ALL || color == ONLY_CRAFTABLE -> 0
        color == GROUP || color == OPEN_GROUP -> ARGB.color(ARGB.alpha(Theme.selected), Theme.selected)
        color == GROUP_EDGE -> Theme.cardEdge
        else -> color
    }

    // The colours that REI has for these things.
    private const val ALL = 0x38FF0000
    private const val ONLY_CRAFTABLE = 0x3800D907
    private const val GROUP = 0x53FFFFFF
    private const val OPEN_GROUP = 0x34FFFFFF
    private const val GROUP_EDGE = 0x67FFFFFF
}
