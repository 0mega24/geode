package dev.omega24.geode.module.menu

import dev.omega24.geode.core.grouped
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.row
import net.minecraft.world.item.ItemStack

/** Your stash: the same things together with their number. A few are lines with a name, many are a grid. */
class Stash private constructor(
    screen: GeodeMenu,
    slots: List<Int>,
    private val fill: Int,
    override val buttons: List<Int>,
) : Plan(screen) {
    private class Kind(val slots: List<Int>, val stack: ItemStack, val count: Int) {
        val picture = ItemPicture()
        lateinit var tile: Tile
    }

    private val kinds = slots
        .groupBy { slot -> slots.first { ItemStack.isSameItemSameComponents(screen.stack(it), screen.stack(slot)) } }
        .map { (first, same) -> Kind(same, screen.stack(first), same.sumOf { screen.stack(it).count }) }
        .sortedByDescending { it.count }
    private val isList = kinds.size <= FEW
    private val body = if (isList) kinds.size * LINE else (kinds.size + 8) / 9 * 18
    private val take = Tile(PAD, TOP + body + 4, PAD, TOP + body + 4, WIDE, 18)

    override val isWhole get() = true
    override val width = WIDE + 2 * PAD
    override val height = take.y + 18 + PAD + 9

    override fun place(move: (Int, Int, Int) -> Unit) {
        kinds.forEachIndexed { i, kind ->
            val x = PAD + if (isList) 0 else i % 9 * 18
            val y = TOP + if (isList) i * LINE else i / 9 * 18
            kind.tile = if (isList) Tile(x, y, x, y, WIDE, LINE - GAP) else Tile(x, y, x - 1, y - 1, 18, 18)
            tiles += kind.tile
            move(kind.slots.first(), x, y)
        }
        tiles += take
        move(fill, take.x, take.y)
    }

    override fun Canvas.draw() {
        back(width, height)
        text("Stash", PAD, PAD)
        val count = kinds.sumOf { it.count }
        textRight(if (count == 1) "1 item" else "${grouped(count)} items", width - PAD, PAD, Theme.quiet)
        for (kind in kinds) if (isList) line(kind) else small(kind)
        at(take.x.toFloat(), take.y.toFloat()) {
            row(take.width, take.height, screen.isOver(take))
            fitted("Take what fits", 0, 5, take.width, isCentered = true)
        }
        val free = (screen.size until screen.size + 36).count { screen.stack(it).isEmpty }
        val says = if (free == 0) "Your inventory is full" else "$free free slots in your inventory"
        small(says, PAD, take.y + 21, WIDE, if (free == 0) Theme.red else Theme.dark, isCentered = true)
    }

    private fun Canvas.line(kind: Kind) = at(kind.tile.x.toFloat(), kind.tile.y.toFloat()) {
        row(WIDE, LINE - GAP, screen.isOver(kind.tile))
        kind.picture.draw(graphics, kind.stack.copyWithCount(1), 3, 2)
        val number = "x${grouped(kind.count)}"
        textRight(number, WIDE - 5, 6, Theme.quiet)
        fitted(kind.stack.hoverName, 23, 6, WIDE - 33 - font.width(number))
    }

    private fun Canvas.small(kind: Kind) {
        val (x, y) = kind.tile.iconX to kind.tile.iconY
        cell(x, y)
        screen.drawSlots(graphics, listOf(kind.slots.first()))
        if (kind.count == kind.stack.count) return
        graphics.nextStratum()
        textRight(short(kind.count.toDouble()), x + 17, y + 9)
    }

    companion object {
        private const val PAD = 7
        private const val GAP = 2
        private const val TOP = 21
        private const val LINE = 22
        private const val WIDE = 9 * 18 - 2

        /** More kinds than this are a grid. */
        private const val FEW = 6
        private val TURNS by HypixelValues.pattern("menus.page_buttons")

        fun of(screen: GeodeMenu): Stash? {
            if (screen.name != "View Stash") return null
            val all = (0 until screen.size).filter { slot ->
                val stack = screen.stack(slot)
                !stack.isEmpty && !GeodeMenu.isFiller(stack) && stack.plainName != "Close"
            }
            val fill = all.firstOrNull { screen.stack(it).plainName == "Fill Inventory" } ?: return null
            val (turns, items) = (all - fill).partition { TURNS.matches(screen.stack(it).plainName) }
            return if (items.isEmpty()) null else Stash(screen, items, fill, turns)
        }
    }
}
