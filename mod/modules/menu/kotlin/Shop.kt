package dev.omega24.geode.module.menu

import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.SidebarLine.SidebarLineKind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.middle
import dev.omega24.geode.ui.components.oneOf
import net.minecraft.world.item.ItemStack

/** What the lore says below `Cost`. */
object Costs {
    private val COINS by HypixelValues.pattern("items.coins")

    /** Such as `25k`, `42 Exp Levels` or `10x Ruby +2`; null when the item is not for sale. */
    fun of(lore: List<String>): String? {
        val start = lore.indexOfFirst { it.trim() == "Cost" }
        if (start < 0) return null
        val parts = lore.drop(start + 1).map(String::trim).takeWhile { it.isNotEmpty() && !it.startsWith("Click") }
        val coins = parts.firstNotNullOfOrNull { COINS.find(it) }?.let { readNumber(it.groupValues[1]) }?.let(::short)
        val first = coins ?: parts.firstOrNull() ?: return null
        return if (parts.size > 1) "$first +${parts.size - 1}" else first
    }
}

/** A shop as a list: picture, name and price. Your own items stand beside it, because a click on them sells them. */
class Shop private constructor(screen: GeodeMenu, private val offers: List<Offer>) : PagePlan(screen) {
    private class Offer(val slot: Int, val stack: ItemStack, val cost: String)

    /** All that you can point at, to say how many of it you have. */
    private val ids = screen.menu.slots
        .map { SkyItems.id(it.item) }
        .filter(String::isNotEmpty)
        .distinct()
    override val away = buttons(offers.map { it.slot })
    override val widths get() = 160..WIDEST

    override fun StyledComponents.content(): Box {
        val columns = if (offers.size > LONG) 2 else 1
        val lists = offers.chunked((offers.size + columns - 1) / columns).map { all -> rows(all.map { line(it) }) }
        val purse = ends(row("§7Purse"), row("§6${ScreenTextReader.purse.orEmpty()}"))
        val counts =
            (listOf("§8-") + ids.map { "§b${grouped(Owned.count(it))}" }).map { ends(row("§7You have"), row(it)) }
        val count = oneOf(counts) { ids.indexOf(screen.hovered?.item?.let(SkyItems::id)) + 1 }
        val own = groups(yours(), if (Sidebars.isOwned(SidebarLineKind.PURSE)) count else rows(purse, count))
        return groups(headline(screen.heading), columns(grid(lists, columns, Space.APART), middle(own)))
    }

    private fun StyledComponents.line(offer: Offer) = line(
        offer.stack,
        LineText(offer.stack.hoverName.coded, "§6${offer.cost}"),
        press = Press(slot = offer.slot),
    )

    companion object {
        private const val LONG = 8
        private const val MOST = 16

        /** Two columns and your own slots stand beside each other. */
        private const val WIDEST = 600

        /** Null when it is no shop, or one with so much that a list would be longer than the menu. */
        fun of(screen: GeodeMenu): Shop? {
            if ((0 until screen.size).none { screen.stack(it).plainName == "Sell Item" }) return null
            val offers = (0 until screen.size).mapNotNull { slot ->
                val stack = screen.stack(slot)
                Costs.of(stack.lore)?.let { Offer(slot, stack, it) }
            }
            return if (offers.size in 1..MOST) Shop(screen, offers) else null
        }
    }
}
