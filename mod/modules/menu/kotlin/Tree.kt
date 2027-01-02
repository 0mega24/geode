package dev.omega24.geode.module.menu

import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.readCount
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OneActionPerPress
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.Tip
import dev.omega24.geode.ui.components.amount
import dev.omega24.geode.ui.components.asWide
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.counted
import dev.omega24.geode.ui.components.details
import dev.omega24.geode.ui.components.exact
import dev.omega24.geode.ui.components.gap
import dev.omega24.geode.ui.components.itemTip
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.middle
import dev.omega24.geode.ui.components.oneOf
import dev.omega24.geode.ui.components.picture
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import dev.omega24.geode.ui.components.told
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore

/**
 * Heart of the Mountain and Heart of the Forest with all tiers at once. The chest shows five of them; the others are as
 * you saw them last, and a click there takes the chest to its top or bottom, which is where they all are.
 */
class Tree private constructor(
    screen: GeodeMenu,
    known: Map<Int, List<ItemStack>>,
    private val rows: Map<Int, Int>,
    private val tiers: Int,
) : PagePlan(screen) {
    private inner class Cell(tier: Int, column: Int, val stack: ItemStack) {
        val slot = rows[tier]?.let { it * WIDE + column }
        val perk = Perk(stack.plainName, stack.lore)
        val told by lazy { withMore(this) }
        val press = Press(
            Tip { graphics, beside ->
                last = this
                if (!hasSide) beside.show(graphics, told)
            },
            slot,
            click = if (slot == null) ({ go(tier) }) else null,
        )

        /** One that the chest does not show is dark. */
        val state = when {
            slot == null -> MenuItemState.LOCKED
            perk.isReady && hasToken -> MenuItemState.CLAIM
            perk.isTier || perk.isLocked || perk.isOff -> null
            else -> MenuItemState.DONE
        }
        val ink = when {
            perk.isOff -> "§c"
            perk.isLocked -> "§8"
            perk.isFull -> "§a"
            else -> "§f"
        }
        val level = if (perk.isLocked || perk.most == null) "" else "$ink${perk.level}"
    }

    private val coins = screen
        .stack(HEAD)
        .lore
        .mapNotNull(COIN::find)
        .associate { it.groupValues[1] to (readCount(it.groupValues[2]) ?: 0) }
    private val hasToken = coins.any { it.key.startsWith("Token") && it.value > 0 }
    private val hasSide = screen.style.perks() == "side"
    private val hasNames = screen.style.perks() == "names" && screen.width >= NAMED + BESIDE
    private val cells = (tiers downTo 1).associateWith { tier ->
        val items = rows[tier]?.let { row -> List(COLUMNS) { screen.stack(row * WIDE + it) } } ?: known[tier].orEmpty()
        items.take(COLUMNS).mapIndexed { column, stack ->
            Cell(tier, column, stack).takeIf { !stack.isEmpty && !GeodeMenu.isFiller(stack) }
        }
    }
    private val seen = cells.values.flatten().filterNotNull()
    private var last = seen.firstOrNull { it.slot != null && !it.perk.isTier } ?: seen.first()

    override val away = (listOf(BACK, UP, DOWN) + (FOOT until FOOT + WIDE))
        .distinct()
        .filter { screen.stack(it).plainName != "Close" }
    override val widths get() = if (hasNames) NAMED..NAMED else super.widths
    override val side: (StyledComponents.() -> Box)? =
        if (hasSide) ({ oneOf(seen.map { about(it) }) { seen.indexOf(last) } }) else null

    /** The perk tells about itself, with what the way to its last level costs. */
    override val isSilent get() = seen.any { it.slot == screen.hovered?.index } || super.isSilent

    override fun StyledComponents.content() = groups(
        if (coins.isEmpty()) headline(screen.name) else headline(row(screen.name), coins()),
        rows(cells.map { (tier, all) -> tier(tier, all) }),
    )

    private fun StyledComponents.coins(): Box {
        val all = coins.map { (coin, amount) ->
            val color = COLORS.entries
                .firstOrNull { it.key in coin }
                ?.value
                .orEmpty()
            if (coin.startsWith("Token")) {
                told(row("$color$amount tokens"), exact(amount, coin))
            } else {
                amount(amount, coin, color)
            }
        }
        return beside(*all.toTypedArray(), gap = Space.EDGE)
    }

    /** The tree is what you look at, so the column of the tiers is as wide as their text. */
    private fun StyledComponents.tier(tier: Int, all: List<Cell?>): Box {
        if (all.all { it == null }) {
            val press = Press(click = { go(tier) })
            return line(null, LineText("§8Tier $tier: click to look at it once"), press = press)
        }
        val boxes = all.map { if (it == null) gap() else cell(it) }
        val perks = boxes.drop(1).let { if (hasNames) grid(it, COLUMNS - 1) else slots(it, COLUMNS - 1) }
        val widest = plate(row(if (hasNames) "$tiers" else "Tier $tiers"))
        val tree = beside(asWide(boxes.first(), widest), perks, gap = Space.APART)
        return if (hasNames) tree else middle(tree)
    }

    private fun StyledComponents.cell(cell: Cell): Box {
        val perk = cell.perk
        if (perk.isTier) {
            // The colour of the glass tells whether you have the tier.
            val color = if ("lime" in cell.stack.item.descriptionId) "§a" else "§8"
            return if (hasNames) {
                plate(centred(row(color + perk.name.removePrefix("Tier "))), null, cell.press, HIGH)
            } else {
                plate(centred(row(color + perk.name)), press = cell.press)
            }
        }
        if (hasNames) {
            val picture = counted(picture(cell.stack), cell.level)
            val name = text(cell.ink + perk.name, isSmall = true)
            return plate(pictured(picture, name), cell.state, cell.press, Space.NEAR)
        }
        return counted(slot(cell.stack.copyWithCount(1), cell.state, press = cell.press), cell.level)
    }

    private fun StyledComponents.about(cell: Cell): Box {
        val lines = cell.told
            .get(DataComponents.LORE)
            ?.lines()
            .orEmpty()
        return details(cell.stack, cell.stack.hoverName.coded, lines.map { it.coded })
    }

    private fun withMore(cell: Cell): ItemStack {
        val perk = cell.perk
        val more = buildList {
            val sum = perk.most?.let(perk::costTo)
            if (sum != null) {
                add("§7To level ${perk.most}: §f${grouped(sum)} ${perk.coin}")
                val reach = perk.levelFor(coins[perk.coin] ?: 0)
                if (reach == perk.most) add("§aYou have enough for all of it")
                if (reach in perk.level + 1 until perk.most) add("§7You have enough for level §f$reach")
            }
            if (cell.slot == null) add("§8As you saw it last. Click to go there")
        }
        if (more.isEmpty()) return cell.stack
        return cell.stack.copy().apply {
            val old = get(DataComponents.LORE)?.lines().orEmpty()
            set(DataComponents.LORE, ItemLore(old + Component.empty() + more.map { UPRIGHT.append(Theme.paint(it)) }))
        }
    }

    private var scrolledAt = 0L

    /** One notch of the wheel is one click on the arrow, as if you had pointed at it. A page that is too high moves. */
    override fun scroll(by: Int): Boolean {
        if (super.scroll(by)) return true
        val arrow = if (by > 0) DOWN else UP
        val now = Util.getMillis()
        if (by == 0 || now - scrolledAt < FASTEST || !isArrow(arrow)) return false
        scrolledAt = now
        OneActionPerPress.begin()
        try {
            Menus.click(arrow)
        } finally {
            OneActionPerPress.end()
        }
        return false
    }

    override val hasArrow get() = isArrow(UP) || isArrow(DOWN)

    private fun isArrow(slot: Int) = screen.stack(slot).plainName.startsWith("Scroll")

    /** With the right button an arrow goes to the last tier, so each tier is one click away. */
    private fun go(tier: Int) = Menus.click(if (tier > rows.keys.max()) UP else DOWN, button = 1)

    companion object {
        /** The game slants the text of an item that has no style. */
        private val UPRIGHT get() = Component.empty().withStyle { it.withItalic(false) }
        private const val FASTEST = 150L
        private const val WIDE = 9

        /** The tier and its seven places. */
        private const val COLUMNS = 8

        /** How wide the page is when each perk has its name, what is beside it, and the tier in front of them. */
        private const val NAMED = 594
        private const val BESIDE = 40

        /** So a tier is as high as a perk with its name. */
        private const val HIGH = Space.APART + Space.NEAR
        private const val ROWS = 5
        private const val UP = 8
        private const val FOOT = 45
        private const val BACK = 48
        private const val HEAD = 49
        private const val DOWN = 53
        private val COIN by HypixelValues.pattern("items.tree_currency")
        private val COLORS = mapOf(
            "Token" to "§5",
            "Mithril" to "§a",
            "Gemstone" to "§d",
            "Glacite" to "§b",
            "Forest" to "§a",
            "Desert" to "§6",
        )

        /** How many tiers there are, for those that you have not looked at yet. */
        val TIERS = mapOf("Heart of the Mountain" to 10, "Heart of the Forest" to 8)

        /** The number of the tier in each row of the chest. */
        fun rows(slots: List<ItemStack>) = (0 until ROWS)
            .mapNotNull { row -> Perk.TIER.find(slots[row * WIDE].plainName)?.let { it.groupValues[1].toInt() to row } }
            .toMap()

        fun of(screen: GeodeMenu, outfits: Outfits): Tree? {
            val tiers = TIERS[screen.name] ?: return null
            if (screen.size != FOOT + WIDE) return null
            val rows = rows(screen.menu.slots.map { it.item }).ifEmpty { return null }
            return Tree(screen, outfits.pages(screen.name), rows, maxOf(tiers, rows.keys.max()))
        }
    }
}
