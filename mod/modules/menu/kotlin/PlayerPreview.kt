package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.Doll
import dev.omega24.geode.game.NameTags
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.TabList
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.Style
import kotlin.math.PI
import kotlin.math.sin
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.entity.LivingEntity

/** You in the window of a menu, with your pet at your shoulder. */
class PlayerPreview(private val hasPet: () -> Boolean, private val sticksOut: () -> Boolean) {
    private class Figure(val at: ScreenRectangle, val size: Int, val mouseX: Int, val mouseY: Int)

    private var waiting: Figure? = null
    private var readFrom: TabList? = null
    private var pet: Doll? = null

    /**
     * All but [size], which is how large a block is, are places on the screen. On a page that scrolls the window may be
     * cut, and what sticks out would then lie on what does not scroll.
     */
    fun draw(graphics: GuiGraphicsExtractor, at: ScreenRectangle, size: Int, mouseX: Int, mouseY: Int) {
        val figure = Figure(at, size, mouseX, mouseY)
        val isWhole = graphics.containsPointInScissor(at.left(), at.top()) &&
            graphics.containsPointInScissor(at.right() - 1, at.bottom() - 1)
        if (isWhole && sticksOut()) waiting = figure else graphics.show(figure, 0)
    }

    /** What sticks out of the window lies on the whole menu, but below what the mouse carries and the tooltips. */
    fun drawLast(graphics: GuiGraphicsExtractor) {
        val figure = waiting ?: return
        waiting = null
        graphics.nextStratum()
        graphics.show(figure, figure.size * REACH)
    }

    private fun GuiGraphicsExtractor.show(figure: Figure, beyond: Int) {
        val at = figure.at
        val player = Minecraft.getInstance().player ?: return
        val field = ScreenRectangle(
            at.left() - beyond,
            at.top() - beyond,
            at.width() + 2 * beyond,
            at.height() + 2 * beyond,
        )
        show(player, field, figure.size, LOW, figure)
        val pet = (if (hasPet()) pet() else null) ?: return
        val small = (figure.size * PET).toInt()
        val x = at.right() - small / 2
        val y = at.top() + (small * HALF).toInt()
        val floats = if (Style.menu.moves) sin(Dates.now() % FLOATS * 2 * PI / FLOATS).toFloat() * HOVER else 0f
        val level = Figure(at, small, figure.mouseX, y)
        show(pet, ScreenRectangle(x - small, y - small, 2 * small, 2 * small), small, FACE + floats, level)
    }

    private fun GuiGraphicsExtractor.show(
        who: LivingEntity,
        field: ScreenRectangle,
        size: Int,
        low: Float,
        figure: Figure,
    ) = NameTags.without {
        InventoryScreen.extractEntityInInventoryFollowsMouse(
            this,
            field.left(),
            field.top(),
            field.right(),
            field.bottom(),
            size,
            low,
            figure.mouseX.toFloat(),
            figure.mouseY.toFloat(),
            who,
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

        /** How large the pet is beside you: in the upper corner of the window it is clear of your head. */
        const val PET = 0.41f

        /** From its middle to its top at the highest, in its own size. It only turns: a head that tips comes down on yours. */
        const val HALF = 0.43f

        /** From the middle of somebody to the middle of the head. */
        const val FACE = 0.74f
        const val HOVER = 0.06f

        /** Milliseconds for one time up and down. */
        const val FLOATS = 3000
    }
}
