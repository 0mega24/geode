package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.row
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** The pets of a page: a grid with the level below each, or a list with the way to the next level. */
class Pets private constructor(screen: GeodeMenu, slots: List<Int>, private val isList: Boolean) : Plan(screen) {
    private inner class Pet(val slot: Int) {
        val stack = screen.stack(slot)
        private val parts = LEVEL.find(stack.plainName)?.destructured
        val level = parts?.component1().orEmpty()
        val name = parts?.component2().orEmpty()
        val color = Rarity.of(stack)?.color ?: Theme.text
        val state = MenuItemState.of(stack).takeIf { it == MenuItemState.CHOSEN }

        /** Null at the highest level. */
        val share = stack.lore.firstNotNullOfOrNull { NEXT.find(it) }?.let { it.groupValues[1].toFloat() / 100 }
        val picture = ItemPicture()
        lateinit var tile: Tile
    }

    private val pets = slots.map(::Pet)
    override val buttons = (0 until screen.size).filter { it !in slots && it != HEAD }
    override val own = Own(ItemStack(Items.WRITABLE_BOOK), "As a chest, with your inventory") { screen.edit(true) }
    private val perColumn = (screen.height - 2 * Hud.STRIP_HEIGHT - TOP - PAD) / LINE
    private val columns = if (isList) maxOf(2, (pets.size + perColumn - 1) / perColumn) else WIDE
    private val rows = (pets.size + columns - 1) / columns
    private val lineWidth = if (columns > 3) 112 else 134
    override val isWhole get() = true
    override val order = slots
    override val width = 2 * PAD - 2 + columns * if (isList) lineWidth + 2 else CELL
    override val height = TOP + rows * (if (isList) LINE else TALL) + PAD - 2

    override fun place(move: (Int, Int, Int) -> Unit) = pets.forEachIndexed { i, pet ->
        pet.tile = if (isList) {
            // Down first, so the best ones stand together.
            val (x, y) = PAD + i / rows * (lineWidth + 2) to TOP + i % rows * LINE
            Tile(x, y, x, y, lineWidth, LINE - 2)
        } else {
            val (x, y) = PAD + i % columns * CELL to TOP + i / columns * TALL
            Tile(x, y, x, y, CELL - 2, TALL - 2)
        }
        tiles += pet.tile
        move(pet.slot, pet.tile.x, pet.tile.y)
    }

    override fun Canvas.draw() {
        back(width, height)
        text("Pets", PAD, PAD)
        pets.firstOrNull { it.state != null }?.let { textRight(it.stack.hoverName, width - PAD, PAD) }
        for (pet in pets) at(pet.tile.x.toFloat(), pet.tile.y.toFloat()) { if (isList) line(pet) else small(pet) }
    }

    private fun Canvas.line(pet: Pet) {
        row(lineWidth, LINE - 2, screen.isOver(pet.tile), pet.state)
        pet.picture.draw(graphics, pet.stack, 3, 3)
        val gold = if (pet.share == null) Theme.coins else Theme.text
        textRight(pet.level, lineWidth - 5, if (pet.share == null) 7 else 5, gold)
        fitted(pet.name, 23, if (pet.share == null) 7 else 5, lineWidth - 50, pet.color)
        pet.share?.let { meter(23, LINE - 7, lineWidth - 28, it, Theme.green) }
    }

    private fun Canvas.small(pet: Pet) {
        val left = (CELL - 18) / 2
        cell(left, 1)
        if (screen.isOver(pet.tile)) light(left, 1)
        if (pet.state != null) at(left - 1f, 0f) { row(18, 18, false, pet.state) }
        pet.picture.draw(graphics, pet.stack, left, 1)
        val color = if (pet.share == null) Theme.coins else Theme.quiet
        fitted(pet.level, 0, 20, CELL - 2, color, isCentered = true)
    }

    companion object {
        private const val PAD = 7
        private const val TOP = 20
        private const val LINE = 24
        private const val WIDE = 10
        private const val CELL = 28
        private const val TALL = 32
        private const val HEAD = 4
        private val TITLE by HypixelValues.pattern("menus.pets")
        private val LEVEL by HypixelValues.pattern("items.pet_name")
        private val NEXT by HypixelValues.pattern("items.pet_progress")

        fun of(screen: GeodeMenu): Pets? {
            val how = screen.style.pets()
            if (how == "chest" || !TITLE.matches(screen.name)) return null
            val slots = (0 until screen.size).filter { LEVEL.containsMatchIn(screen.stack(it).plainName) }
            return if (slots.isEmpty()) null else Pets(screen, slots, how == "list")
        }
    }
}
