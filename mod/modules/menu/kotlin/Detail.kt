package dev.omega24.geode.module.menu

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import net.minecraft.core.component.DataComponents
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack

/** The whole text of one thing at a fixed place of a card, so that it covers nothing. */
class Detail(private val width: Int, private val height: Int) {
    private var stack: ItemStack? = null
    private val picture = ItemPicture()
    private var lines = emptyList<FormattedCharSequence>()

    /** The same item must be the same object, or its text is laid out again. */
    fun Canvas.draw(new: ItemStack, x: Int, y: Int) {
        val small = MenuTheme.small(guiScale)
        if (new !== stack) {
            stack = new
            val text = new.get(DataComponents.LORE)?.lines().orEmpty()
            lines =
                text.flatMap { font.split(it, (width / small).toInt()).ifEmpty { listOf(FormattedCharSequence.EMPTY) } }
        }
        fill(x - GAP, y, 1, height, Theme.cardEdge)
        at(x.toFloat(), y.toFloat()) { picture.draw(graphics, new, 0, 0) }
        fitted(new.hoverName, x + 20, y + 4, width - 20)
        at(x.toFloat(), y + HEAD, small) {
            val room = ((height - HEAD) / small / LINE).toInt()
            lines.take(room).forEachIndexed { i, line -> text(line, 0, i * LINE) }
        }
    }

    companion object {
        private const val HEAD = 20f
        private const val LINE = 10

        /** Between the line and the text. */
        const val GAP = 7
    }
}
