package dev.omega24.geode.module.menu

import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.readCount
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.short
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.counted
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.ItemStack.isSameItemSameComponents as isSame

/** Your stash: the same things together with their number. A few are lines with a name, many are a grid. */
class Stash private constructor(
    screen: GeodeMenu,
    slots: List<Int>,
    private val fill: Int,
    private val sacks: Int?,
    override val away: List<Int>,
) : PagePlan(screen) {
    private class Kind(val slot: Int, val stack: ItemStack, count: Int) {
        /** A material has all of its number in its name, `Oak Log x326`, and only one stack in the slot. */
        private val number = AMOUNT.find(stack.plainName)?.groupValues?.get(1)
        val count = number?.let(::readCount) ?: count.toLong()
        val name = stack.hoverName.coded.let { all -> if (number == null) all else all.removeSuffix("x$number") }
        val press = Press(slot = slot)
    }

    private val kinds = slots
        .groupBy { slot -> slots.first { one -> isSame(screen.stack(one), screen.stack(slot)) } }
        .map { (first, same) -> Kind(first, screen.stack(first), same.sumOf { screen.stack(it).count }) }
        .sortedByDescending { it.count }

    override fun StyledComponents.content(): Box {
        val count = kinds.sumOf { it.count }
        val free = (screen.size until screen.size + OWN).count { screen.stack(it).isEmpty }
        val says = if (free == 0) "§cYour inventory is full" else "§8$free free slots in your inventory"
        return groups(
            headline("Stash", if (count == 1L) "§71 item" else "§7${grouped(count)} items"),
            if (kinds.size <= FEW) rows(kinds.map { line(it) }) else slots(kinds.map { small(it) }, WIDE),
            rows(grid(listOfNotNull(button("Take what fits", fill), sacks?.let { intoSacks(it) }), 2), below(says)),
        )
    }

    private fun StyledComponents.line(kind: Kind) =
        line(kind.stack.copyWithCount(1), LineText(kind.name, "§7x${grouped(kind.count)}"), press = kind.press)

    private fun StyledComponents.small(kind: Kind) = counted(
        slot(kind.stack.copyWithCount(1), press = kind.press),
        if (kind.count == 1L) "" else short(kind.count.toDouble()),
    )

    private fun StyledComponents.button(words: String, slot: Int) = plate(
        centred(row(words)),
        press = Press(slot = slot),
    )

    private fun StyledComponents.intoSacks(slot: Int): Box {
        val isOff = screen.stack(slot).lore.any(NONE::matches)
        return button(if (isOff) "§8Put into sacks" else "Put into sacks", slot)
    }

    private fun StyledComponents.below(words: String) = centred(row(words, isSmall = true))

    companion object {
        private const val WIDE = 9
        private const val OWN = 36

        /** More kinds than this are a grid. */
        private const val FEW = 6
        private val TURNS by HypixelValues.pattern("menus.page_buttons")
        private val NONE by HypixelValues.pattern("menus.stash_no_sacks")
        private val AMOUNT by HypixelValues.pattern("menus.stash_amount")

        fun of(screen: GeodeMenu): Stash? {
            if (screen.name != "View Stash") return null
            val all = (0 until screen.size).filter { slot ->
                val stack = screen.stack(slot)
                !stack.isEmpty && !GeodeMenu.isFiller(stack) && stack.plainName != "Close"
            }
            val fill = all.firstOrNull { screen.stack(it).plainName == "Fill Inventory" } ?: return null
            val sacks = all.firstOrNull { screen.stack(it).plainName == "Insert Into Sacks" }
            val (turns, items) = (all - setOfNotNull(fill, sacks)).partition {
                TURNS.matches(screen.stack(it).plainName)
            }
            return if (items.isEmpty()) null else Stash(screen, items, fill, sacks, turns)
        }
    }
}
