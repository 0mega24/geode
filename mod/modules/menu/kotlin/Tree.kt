package dev.omega24.geode.module.menu

import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.readCount
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OneActionPerPress
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.row
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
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
) : Plan(screen) {
    private inner class Cell(val tier: Int, val column: Int, val stack: ItemStack) {
        val isHere = tier in rows
        val perk = Perk(stack.plainName, stack.lore)
        val picture = ItemPicture()
        lateinit var tile: Tile
        val name by lazy { inTwo(perk.name) }
        val nameScale by lazy { ((cellWidth - TEXT - 2f) / name.maxOf(screen.text::width)).coerceAtMost(1f) }
        val amount = if (perk.isLocked || perk.most == null) "" else "${perk.level}"
    }

    /** On one line if it fits, else on two that are as short as can be. */
    private fun inTwo(name: String): List<String> {
        if (screen.text.width(name) <= cellWidth - TEXT - 2) return listOf(name)
        return name.indices
            .filter { name[it] == ' ' }
            .map { listOf(name.take(it), name.drop(it + 1)) }
            .minByOrNull { it.maxOf(screen.text::width) } ?: listOf(name)
    }

    private val head = screen.stack(HEAD)
    private val coins = head.lore
        .mapNotNull(COIN::find)
        .associate { it.groupValues[1] to (readCount(it.groupValues[2]) ?: 0) }
    private val sky = screen.width - 2 * SIDE - 2 * PAD - LEFT
    private val hasNames = screen.style.perks() == "names" && sky / COLUMNS - GAP >= NAMED
    private val cellWidth = if (hasNames) NAMED else SMALL
    private val all = (tiers downTo 1).toList()
    private val hasAll = TOP + all.size * (CELL + GAP) + PAD <= screen.height - 2 * Hud.STRIP_HEIGHT
    private val shown = if (hasAll) all else all.filter { it in rows }
    override val buttons = listOf(BACK, UP, DOWN) +
        (FOOT until UP + FOOT).filter { it != BACK && it != HEAD && screen.stack(it).plainName != "Close" }
    override val own = Own(ItemStack(Items.WRITABLE_BOOK), "As a chest") { screen.edit(true) }
    private val treeWidth = PAD + LEFT + COLUMNS * (cellWidth + GAP) - GAP
    override val width = treeWidth + PAD + if (screen.style.perks() == "side") Detail.GAP + TELLS + PAD else 0
    override val height = TOP + shown.size * (CELL + GAP) - GAP + PAD
    private val cells = shown.flatMapIndexed { line, tier ->
        val items = rows[tier]?.let { row -> List(1 + COLUMNS) { screen.stack(row * 9 + it) } } ?: known[tier].orEmpty()
        items.mapIndexedNotNull { column, stack ->
            if (stack.isEmpty || GeodeMenu.isFiller(stack)) return@mapIndexedNotNull null
            Cell(tier, column, stack).apply {
                val x = if (column == 0) PAD else PAD + LEFT + (column - 1) * (cellWidth + GAP)
                val y = TOP + line * (CELL + GAP)
                tile = Tile(x, y, x, y, if (column == 0) LEFT - GAP else cellWidth, CELL)
            }
        }
    }
    private val unseen = shown.filter { tier -> cells.none { it.tier == tier } }
    private val detail = if (screen.style.perks() == "side") Detail(TELLS, height - TOP - PAD) else null
    private var pointed: Cell? = null
    private var told: Pair<Cell, ItemStack>? = null
    private var last = cells.firstOrNull { it.isHere && !it.perk.isTier } ?: cells.first()

    override val isWhole get() = true
    override val tip get() = if (detail != null) ItemStack.EMPTY else pointed?.let(::told)

    private fun told(cell: Cell): ItemStack {
        told?.takeIf { it.first === cell }?.let { return it.second }
        return withMore(cell).also { told = cell to it }
    }

    override fun place(move: (Int, Int, Int) -> Unit) {
        for (cell in cells.filter { it.isHere }) {
            tiles += cell.tile
            move(rows.getValue(cell.tier) * 9 + cell.column, cell.tile.x, cell.tile.y)
        }
        move(HEAD, PAD, 3)
    }

    /** The text of the perk, and what the way to its last level costs. */
    private fun withMore(cell: Cell): ItemStack {
        val perk = cell.perk
        val more = buildList {
            val sum = perk.most?.let(perk::costTo)
            if (sum != null) {
                val have = coins[perk.coin] ?: 0
                add("§7To level ${perk.most}: §f${grouped(sum)} ${perk.coin}")
                val reach = perk.levelFor(have)
                if (reach == perk.most) add("§aYou have enough for all of it")
                if (reach in perk.level + 1 until perk.most) add("§7You have enough for level §f$reach")
            }
            if (!cell.isHere) add("§8As you saw it last. Click to go there")
        }
        if (more.isEmpty()) return cell.stack
        return cell.stack.copy().apply {
            val old = get(DataComponents.LORE)?.lines().orEmpty()
            set(DataComponents.LORE, ItemLore(old + Component.empty() + more.map { UPRIGHT.append(Theme.paint(it)) }))
        }
    }

    override fun Canvas.draw() {
        pointed = null
        back(width, height)
        val slot = screen.menu.slots[HEAD]
        screen.drawSlots(graphics, listOf(slot.index))
        var right = width - PAD
        for ((coin, amount) in coins.entries.reversed()) {
            val text = if (coin.startsWith("Token")) "$amount tokens" else short(amount.toDouble())
            textRight(
                text,
                right,
                PAD,
                COLORS.entries
                    .firstOrNull { it.key in coin }
                    ?.value
                    ?.invoke() ?: Theme.text,
            )
            right -= font.width(text) + 8
        }
        // `HotM` where the whole name has no room.
        val title =
            screen.name.takeIf { PAD + 20 + font.width(it) <= right } ?: "Hot${screen.name.split(' ').last()[0]}"
        text(title, PAD + 20, PAD)
        cells.forEach { draw(it) }
        for (tier in unseen) {
            val y = TOP + shown.indexOf(tier) * (CELL + GAP)
            text("Tier $tier: click to look at it once", PAD + LEFT, y + 8, Theme.dark)
            go(tier, PAD, y, treeWidth - PAD)
        }
        pointed?.let { last = it }
        if (detail != null) with(detail) { draw(told(last), treeWidth + 2 * Detail.GAP, TOP) }
    }

    private fun Canvas.draw(cell: Cell) {
        val (perk, tile) = cell.perk to cell.tile
        val isOver = screen.isOver(tile)
        if (isOver) pointed = cell
        val hasToken = coins.any { it.key.startsWith("Token") && it.value > 0 }
        val state = when {
            perk.isReady && hasToken -> MenuItemState.CLAIM
            perk.isTier || perk.isLocked || perk.isOff -> null
            else -> MenuItemState.DONE
        }
        val ink = when {
            perk.isOff -> Theme.red
            perk.isLocked -> Theme.dark
            perk.isFull -> Theme.green
            else -> Theme.text
        }
        at(tile.x.toFloat(), tile.y.toFloat()) {
            row(tile.width, CELL, isOver, state)
            if (perk.isTier) {
                val number = perk.name.removePrefix("Tier ")
                // The colour of the glass tells whether you have the tier.
                val isOpen = "lime" in cell.stack.item.descriptionId
                text(number, (tile.width - font.width(number)) / 2, 9, if (isOpen) Theme.green else Theme.dark)
            } else {
                val iconX = if (hasNames) 3 else (cellWidth - 16) / 2
                cell.picture.draw(graphics, cell.stack, iconX, 3)
                graphics.nextStratum()
                if (hasNames) {
                    val top = if (cell.name.size == 1) 8 else 3
                    cell.name.forEachIndexed { i, line ->
                        at(TEXT.toFloat(), top + i * 9f, cell.nameScale) { text(line, 0, 0, ink) }
                    }
                }
                textRight(cell.amount, iconX + 17, 11, ink)
            }
            // Not in the chest at this moment: the first click brings it there.
            if (!cell.isHere) {
                graphics.nextStratum()
                spot(0, 0, tile.width, CELL, Theme.shade)
            }
        }
        if (!cell.isHere) go(cell.tier, tile.x, tile.y, tile.width)
    }

    private var scrolledAt = 0L

    /** One notch of the wheel is one click on the arrow, as if you had pointed at it. */
    override fun scroll(by: Int): Boolean {
        val arrow = if (by > 0) DOWN else UP
        val now = Util.getMillis()
        if (by == 0 || now - scrolledAt < FASTEST || !screen.stack(arrow).plainName.startsWith("Scroll")) return false
        scrolledAt = now
        OneActionPerPress.begin()
        try {
            Menus.click(arrow)
        } finally {
            OneActionPerPress.end()
        }
        return false
    }

    /** With the right button an arrow goes to the last tier, so each tier is one click away. */
    private fun go(tier: Int, x: Int, y: Int, width: Int) = screen.spot(screen.left + x, screen.top + y, width, CELL) {
        Menus.click(if (tier > rows.keys.max()) UP else DOWN, button = 1)
    }

    companion object {
        /** The game slants the text of an item that has no style. */
        private val UPRIGHT get() = Component.empty().withStyle { it.withItalic(false) }
        private const val FASTEST = 150L
        private const val PAD = 7
        private const val GAP = 2
        private const val SIDE = 4
        private const val TOP = 21
        private const val LEFT = 20
        private const val COLUMNS = 7
        private const val CELL = 24
        private const val SMALL = 30
        private const val NAMED = 80
        private const val TEXT = 23
        private const val TELLS = 170
        private const val ROWS = 5
        private const val UP = 8
        private const val FOOT = 45
        private const val BACK = 48
        private const val HEAD = 49
        private const val DOWN = 53
        private val COIN by HypixelValues.pattern("items.tree_currency")
        private val COLORS = mapOf(
            "Token" to { Theme.purple },
            "Mithril" to { Theme.green },
            "Gemstone" to { Theme.pink },
            "Glacite" to { Theme.aqua },
            "Forest" to { Theme.green },
            "Desert" to { Theme.coins },
        )

        /** How many tiers there are, for those that you have not looked at yet. */
        val TIERS = mapOf("Heart of the Mountain" to 10, "Heart of the Forest" to 8)

        /** The number of the tier in each row of the chest. */
        fun rows(slots: List<ItemStack>) = (0 until ROWS)
            .mapNotNull { row -> Perk.TIER.find(slots[row * 9].plainName)?.let { it.groupValues[1].toInt() to row } }
            .toMap()

        fun of(screen: GeodeMenu, outfits: Outfits): Tree? {
            val tiers = TIERS[screen.name] ?: return null
            if (screen.size != FOOT + 9) return null
            val rows = rows(screen.menu.slots.map { it.item }).ifEmpty { return null }
            return Tree(screen, outfits.pages(screen.name), rows, maxOf(tiers, rows.keys.max()))
        }
    }
}
