package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.TabList
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.Style
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import kotlin.math.PI
import kotlin.math.sin

/** You in the window of a menu, with your pet at your shoulder. */
class PlayerPreview(private val hasPet: () -> Boolean, private val sticksOut: () -> Boolean) {
    private class Figure(val at: ScreenRectangle, val size: Int, val mouseX: Int, val mouseY: Int)

    private var waiting: Figure? = null
    private var readFrom: TabList? = null
    private var pet: Doll? = null

    /** All but [size], which is how large a block is, are places on the screen. */
    fun draw(graphics: GuiGraphicsExtractor, at: ScreenRectangle, size: Int, mouseX: Int, mouseY: Int) {
        val figure = Figure(at, size, mouseX, mouseY)
        if (sticksOut()) waiting = figure else graphics.show(figure, 0)
    }

    /** What sticks out of the window lies on the whole menu, but below what the mouse carries and the tooltips. */
    fun drawLast(graphics: GuiGraphicsExtractor) {
        val figure = waiting ?: return
        waiting = null
        graphics.nextStratum()
        graphics.show(figure, figure.size * REACH)
    }

    private fun GuiGraphicsExtractor.show(figure: Figure, beyond: Int) = with(figure) {
        val player = Minecraft.getInstance().player ?: return
        val (x, y) = (at.left() + at.right()) / 2 to (at.top() + at.bottom()) / 2
        InventoryScreen.extractEntityInInventoryFollowsMouse(
            this@show,
            at.left() - beyond,
            at.top() - beyond,
            at.right() + beyond,
            at.bottom() + beyond,
            size,
            LOW,
            mouseX.toFloat(),
            mouseY.toFloat(),
            player,
        )
        val pet = (if (hasPet()) pet() else null) ?: return
        val small = (size * PET).toInt()
        val left = minOf(x + (size * BESIDE).toInt(), at.right() - small / 3)
        val top = y - (size * ABOVE).toInt()
        val floats = if (Style.menu.moves) sin(Dates.now() % FLOATS * 2 * PI / FLOATS).toFloat() * HOVER else 0f
        InventoryScreen.extractEntityInInventoryFollowsMouse(
            this@show,
            left - small,
            top - small,
            left + small,
            top + small,
            small,
            HEAD + floats,
            mouseX.toFloat(),
            mouseY.toFloat(),
            pet,
        )
    }

    /** A pet of SkyBlock is a head that floats, so it is somebody unseen who wears it. */
    private fun pet(): Doll? {
        val game = Minecraft.getInstance()
        val (level, player) = (game.level ?: return null) to (game.player ?: return null)
        val tab = ScreenTextReader.tab
        if (pet != null && readFrom === tab && pet?.level() === level) return pet
        readFrom = tab
        pet = Cards.petHead(tab)?.let { head -> Doll(level, player, listOf(head)).apply { isInvisible = true } }
        return pet
    }

    private companion object {
        const val LOW = 0.0625f

        /** In blocks: how far a weapon in the hand reaches out of the window. */
        const val REACH = 2

        /** How large the pet is beside you, and where its middle is from yours. */
        const val PET = 0.7f
        const val BESIDE = 0.62f
        const val ABOVE = 0.66f

        /** From the middle of somebody to the middle of the head. */
        const val HEAD = 0.74f
        const val HOVER = 0.06f

        /** Milliseconds for one time up and down. */
        const val FLOATS = 3000
    }
}
