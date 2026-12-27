package dev.omega24.geode.module.menu

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import net.minecraft.world.item.ItemStack

/** What the lore says below `Cost`. */
object Costs {
    private val COINS = Regex("""^([\d,.]+) Coins?$""")

    /** Such as `25k`, `42 Exp Levels` or `10x Ruby +2`; null when the item is not for sale. */
    fun of(lore: List<String>): String? {
        val start = lore.indexOfFirst { it.trim() == "Cost" }
        if (start < 0) return null
        val parts = lore.drop(start + 1).map(String::trim).takeWhile { it.isNotEmpty() && !it.startsWith("Click") }
        val coins = parts.firstNotNullOfOrNull { COINS.find(it) }?.let {
            short(it.groupValues[1].replace(",", "").toDouble())
        }
        val first = coins ?: parts.firstOrNull() ?: return null
        return if (parts.size > 1) "$first +${parts.size - 1}" else first
    }
}

/** A shop as a list: picture, name and price. Your own items stand beside it, because a click on them sells them. */
class Shop private constructor(screen: GeodeMenu, private val offers: List<Offer>) : Plan(screen) {
    private class Offer(val slot: Int, stack: ItemStack, cost: String) {
        val row = Rows(listOf(Row(stack.hoverName.coded, "§6$cost")), ROW - 26)
        val tile get() = checkNotNull(place)
        var place: Tile? = null
    }

    private val columns = if (offers.size > LONG) 2 else 1
    private val perColumn = (offers.size + columns - 1) / columns
    private val others = (0 until screen.size).filter { slot ->
        !screen.isHidden(slot) && !screen.stack(slot).isEmpty && offers.none { it.slot == slot }
    }
    private val listWidth = columns * (ROW + GAP) - GAP + 2 * PAD
    private val listHeight = HEAD + perColumn * PITCH + (if (others.isEmpty()) 0 else 20) + PAD - 2
    private val ownX = listWidth + GAP
    private var facts: Rows? = null
    private var factsFor: ItemStack? = null

    override val width = listWidth + GAP + OWN
    override val height = maxOf(listHeight, OWN_HEIGHT)

    override fun place(move: (Int, Int, Int) -> Unit) {
        offers.forEachIndexed { i, offer ->
            val x = PAD + i / perColumn * (ROW + GAP)
            val y = HEAD + i % perColumn * PITCH
            offer.place = Tile(x + 3, y + 2, x, y, ROW, PITCH - 2).also(tiles::add)
            move(offer.slot, x + 3, y + 2)
        }
        val y = HEAD + perColumn * PITCH + 2
        others.take((listWidth - PAD) / 20).forEachIndexed { i, slot -> move(slot, PAD + i * 20, y) }
        for (i in 0 until screen.places.size - screen.size) {
            // The three rows of the bag, then the hotbar a bit lower.
            move(screen.size + i, ownX + 8 + i % 9 * 18, PAD + i / 9 * 18 + if (i >= 27) 4 else 0)
        }
    }

    override fun Canvas.draw() {
        tile(listWidth, listHeight, Theme.panel)
        text(screen.name, PAD, PAD)
        val pointed = screen.hovered?.item
        for (offer in offers) {
            val isOver = screen.isOver(offer.tile)
            at(offer.tile.x.toFloat(), offer.tile.y.toFloat()) {
                tile(
                    ROW,
                    PITCH - 2,
                    if (isOver) Theme.cardEdge else Theme.slot,
                    if (isOver) Theme.selectedTop else Theme.cardEdge,
                    cut = 1,
                )
                offer.row.draw(this, 22, 6)
            }
        }
        at(ownX.toFloat(), 0f) { tile(OWN, OWN_HEIGHT, Theme.panel) }
        for (slot in screen.menu.slots) {
            if (slot.x >= 0 && offers.none { it.slot == slot.index }) spot(slot.x, slot.y, 16, 16, Theme.selected)
        }
        facts(pointed).draw(this, ownX + 8, PAD + 4 * 18 + 10)
    }

    private fun facts(pointed: ItemStack?): Rows {
        facts?.let { if (factsFor === pointed) return it }
        factsFor = pointed
        val purse = Stats.sidebar
            .firstOrNull { it.kind == SidebarLine.Kind.PURSE }
            ?.value
            .orEmpty()
        val id = pointed?.let(SkyItems::id).orEmpty()
        return Rows(
            listOfNotNull(
                Row("§fPurse", "§6$purse"),
                if (id.isEmpty()) null else Row("§fYou have", "§b${Side.number(Owned.count(id))}"),
            ),
            OWN - 16,
        ).also { facts = it }
    }

    companion object {
        private const val PAD = 7
        private const val GAP = 4
        private const val HEAD = 20
        private const val ROW = 168
        private const val PITCH = 22
        private const val OWN = 178
        private const val OWN_HEIGHT = 114
        private const val LONG = 8
        private const val MOST = 16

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
