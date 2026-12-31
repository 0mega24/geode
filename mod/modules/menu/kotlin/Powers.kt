package dev.omega24.geode.module.menu

import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.row
import net.minecraft.world.item.ItemStack

/** The powers of your accessories as a list, and beside it what the one under the mouse gives. */
class Powers private constructor(
    screen: GeodeMenu,
    slots: List<Int>,
    override val buttons: List<Int>,
) : Plan(screen) {
    private inner class Power(val slot: Int, i: Int) {
        val stack = screen.stack(slot)
        val state = MenuItemState.of(stack)
        val picture = ItemPicture()
        val tile = (PAD + i % COLUMNS * (WIDE + GAP) to TOP + i / COLUMNS * PITCH).let { (x, y) ->
            Tile(x, y, x, y, WIDE, PITCH - GAP)
        }
    }

    private val powers = slots.mapIndexed { i, slot -> Power(slot, i) }
    private val listHeight = ((slots.size + COLUMNS - 1) / COLUMNS * PITCH - GAP).coerceAtLeast(LEAST)
    private val listWidth = COLUMNS * (WIDE + GAP) - GAP
    private val detail = Detail(TEXT, listHeight)
    private var shown = powers.firstOrNull { it.state == MenuItemState.CHOSEN } ?: powers.first()

    override val isWhole get() = true
    override val tip: ItemStack get() = ItemStack.EMPTY
    override val width = PAD + listWidth + 2 * Detail.GAP + TEXT + PAD
    override val height = TOP + listHeight + PAD

    override fun place(move: (Int, Int, Int) -> Unit) = powers.forEach {
        tiles += it.tile
        move(it.slot, it.tile.x, it.tile.y)
    }

    override fun Canvas.draw() {
        back(width, height)
        text("Power", PAD, PAD)
        for (power in powers) {
            val isOver = screen.isOver(power.tile)
            if (isOver) shown = power
            at(power.tile.x.toFloat(), power.tile.y.toFloat()) {
                row(WIDE, PITCH - GAP, isOver, power.state)
                // The one you have is a pane of glass, which tells nothing.
                if (!Outfits.isPane(power.stack)) power.picture.draw(graphics, power.stack, 2, 1)
                fitted(power.stack.hoverName, 22, 5, WIDE - 25)
            }
        }
        with(detail) { draw(shown.stack, PAD + listWidth + 2 * Detail.GAP, TOP) }
    }

    companion object {
        private const val PAD = 7
        private const val GAP = 2
        private const val TOP = 21
        private const val PITCH = 20
        private const val WIDE = 92
        private const val COLUMNS = 2
        private const val TEXT = 150
        private const val LEAST = 128

        fun of(screen: GeodeMenu): Powers? {
            if (screen.name != "Accessory Bag Thaumaturgy") return null
            val all = (0 until screen.size).filter { slot ->
                val stack = screen.stack(slot)
                !stack.isEmpty && !GeodeMenu.isFiller(stack) && stack.plainName != "Close"
            }
            val (powers, buttons) = all.partition { it < screen.size - 9 }
            return if (powers.isEmpty()) null else Powers(screen, powers, buttons)
        }
    }
}
