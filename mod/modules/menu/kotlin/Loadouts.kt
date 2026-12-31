package dev.omega24.geode.module.menu

import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.MenuTips
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.row
import net.minecraft.world.item.ItemStack

/** What the text of a loadout says: `Helmet: Wise Yog Helmet ✦`, and `None` for what it leaves as it is. */
class Loadout(lore: List<String>) {
    private val parts = lore.filter { ": " in it }.associate { it.substringBefore(": ") to it.substringAfter(": ") }

    fun part(name: String) = parts[name] ?: NONE

    val isEmpty = parts.values.all { it == NONE }

    /** The one that you wear has no line for it. */
    val isWorn = !isEmpty && "Left-click to equip!" !in lore

    companion object {
        const val NONE = "None"
        val ARMOR = listOf("Helmet", "Chestplate", "Leggings", "Boots")
        val EQUIPMENT = listOf("Necklace", "Cloak", "Belt", "Gloves/Bracelet")
    }
}

/**
 * Your loadouts as cards: you in the armour, the equipment and the pet beside you. A click wears it, a right click
 * edits it, as in the chest. At the left are the real slots of what you wear now, and the empty ones are small.
 */
class Loadouts private constructor(screen: GeodeMenu, outfits: Outfits, private val page: Int) : Plan(screen) {
    private val pins = screen.style.pins

    private inner class Card(val slot: Int, outfits: Outfits) {
        private val stack = screen.stack(slot)
        val loadout = Loadout(stack.lore)
        val armor = Loadout.ARMOR.map { outfits.named(loadout.part(it)) }
        val beside = Loadout.EQUIPMENT.map { outfits.named(loadout.part(it)) }
        val pet = outfits.named(loadout.part("Pet"))

        /** The pictures of the menu for what else it changes, such as the tree. */
        val others = OTHERS.filterKeys { loadout.part(it) != Loadout.NONE }.values.map(screen::stack)
        val doll = if (loadout.isEmpty) null else Sets.doll(armor)
        val pictures = List(4) { ItemPicture() }
        val petPicture = ItemPicture()
        val otherPictures = others.map { ItemPicture() }
        val name = stack.plainName
        val number = (page - 1) * PLACES.size + PLACES.indexOf(slot) + 1
        val isPinned = pins.isPinned(Outfits.LOADOUTS, number)
        lateinit var tile: Tile
    }

    private val all = PLACES.filter { !screen.stack(it).isEmpty }.map { Card(it, outfits) }
    private val filled = all.filter { !it.loadout.isEmpty }
    private val hasPins = filled.any { it.isPinned }
    private val isShort = hasPins && screen.style.view.value == Sets.PINNED
    private val cards = filled.filter { !isShort || it.isPinned }
    private val empty = if (isShort) emptyList() else all.filter { it.loadout.isEmpty }
    override val order = cards.map { it.slot }
    private val columns = ((screen.width - 30 - 2 * PAD - OWN) / (CARD + GAP)).coerceIn(1, 5)
    private val rows = maxOf(1, (cards.size + columns - 1) / columns)
    override val buttons = listOf(BACK, BEFORE, NEXT)
    private val missing = Sets.turn(screen, outfits, Outfits.LOADOUTS, page)
    private var pointed: ItemStack? = null

    init {
        // You wear it now, so nothing is asked for any more.
        val asked = screen.style.outfits
        if (cards.any { it.number == asked.wanted && it.loadout.isWorn }) asked.wanted = 0
    }

    override val isWhole get() = true

    /** The one that you asked for in the inventory, or the way to its page. */
    override val aim: Int?
        get() {
            val wanted = screen.style.outfits.wanted
            // The slot of a tree is on every page.
            if (wanted <= 0) return (-wanted).takeIf { it > 0 }
            val there = (wanted - 1) / PLACES.size + 1
            if (there != page) return if (there > page) NEXT else BEFORE
            return cards.firstOrNull { it.number == wanted }?.slot
        }

    /** The slots at the left keep their own text. */
    override val tip get() = if (cards.none { screen.isOver(it.tile) }) {
        null
    } else if (MenuTips.hasSet()) {
        pointed
    } else {
        ItemStack.EMPTY
    }
    override val width = 2 * PAD + OWN + maxOf(minOf(cards.size, columns) * (CARD + GAP), empty.size * 18 + 40) - GAP
    override val height = TOP + maxOf(rows * (HIGH + GAP), OWN_HEIGHT) + PAD + if (empty.isEmpty()) 0 else SMALL

    override fun place(move: (Int, Int, Int) -> Unit) {
        for (slot in WORN) move(slot, PAD + slot % 9 * 18, TOP + (slot / 9 - 1) * 18)
        cards.forEachIndexed { i, card ->
            card.put(PAD + OWN + i % columns * (CARD + GAP), TOP + i / columns * (HIGH + GAP), CARD, HIGH, move)
        }
        val y = height - PAD - 16
        empty.forEachIndexed { i, card -> card.put(PAD + OWN + 38 + i * 18, y, 16, 16, move) }
    }

    private fun Card.put(x: Int, y: Int, width: Int, height: Int, move: (Int, Int, Int) -> Unit) {
        tile = Tile(x, y, x, y, width, height)
        tiles += tile
        move(slot, x, y)
    }

    override fun Canvas.draw() {
        pointed = null
        back(width, height)
        text("Loadouts", PAD, PAD)
        for (slot in WORN) cell(PAD + slot % 9 * 18, TOP + (slot / 9 - 1) * 18)
        screen.drawSlots(graphics, WORN)
        cards.forEach { draw(it) }
        val tabs = listOfNotNull(missing) +
            Sets.tabs(screen.style, screen, Outfits.LOADOUTS, filled.size, hasPins, isShort)
        tabs(screen, width - PAD, tabs)
        if (cards.any { screen.isOver(it.tile) }) {
            val left = PAD + font.width("Loadouts") + 6
            val used = tabs.sumOf { font.width(it.text) + 12 }
            fitted(pointed?.hoverName?.string ?: HINT, left, PAD, width - PAD - used - left, Theme.dark)
        }
        if (empty.isEmpty()) return
        text("Empty", PAD + OWN, empty[0].tile.y + 4, Theme.quiet)
        for (card in empty) {
            val isOver = screen.isOver(card.tile)
            at(card.tile.x.toFloat(), card.tile.y.toFloat()) {
                key(16, 16, isOver)
                val number = "${PLACES.indexOf(card.slot) + 1}"
                text(number, (17 - font.width(number)) / 2, 4, Theme.quiet)
            }
        }
    }

    private fun Canvas.draw(card: Card) {
        val isOver = screen.isOver(card.tile)
        val (x, y) = card.tile.x to card.tile.y
        at(x.toFloat(), y.toFloat()) {
            row(CARD, HIGH, isOver, MenuItemState.CHOSEN.takeIf { card.loadout.isWorn })
            text("${card.number}", 4, 4, Theme.quiet)
            fitted(card.name, 3, HIGH - 12, CARD - 6, if (isOver) Theme.text else Theme.quiet, isCentered = true)
            card.pictures.forEachIndexed { i, picture ->
                cell(CARD - 20, 3 + i * 18)
                picture.draw(graphics, card.beside[i], CARD - 20, 3 + i * 18)
            }
            cell(4, 14)
            card.petPicture.draw(graphics, card.pet, 4, 14)
            card.otherPictures.forEachIndexed { i, picture ->
                cell(4, 32 + i * 18)
                picture.draw(graphics, card.others[i], 4, 32 + i * 18)
            }
        }
        card.doll?.draw(graphics, screen.left + x + 21, screen.top + y + 6, 50, 72, screen.mouseX, screen.mouseY)
        pin(screen, x + CARD - PIN - 21, y + 1, card.isPinned, isOver) {
            pins.turn(Outfits.LOADOUTS, card.number)
            screen.changed()
        }
        if (screen.style.outfits.wanted == card.number && !card.loadout.isWorn) {
            at(x.toFloat(), y.toFloat()) { tile(CARD, HIGH, 0, Theme.accent, cut = 1) }
        }
        if (isOver) pointed = card.under(screen.mouseX - screen.left - x, screen.mouseY - screen.top - y)
    }

    /** The item below the mouse; elsewhere on the card the whole text of the loadout. */
    private fun Card.under(x: Int, y: Int): ItemStack? =
        when {
            y !in 3 until HIGH - 14 -> null
            x >= CARD - 21 -> beside[((y - 3) / 18).coerceAtMost(3)]
            x < 21 -> if (y in 14 until 32) pet else null
            else -> armor[((y - 13) * 4 / 64).coerceIn(0, 3)]
        }?.takeIf { !it.isEmpty }

    companion object {
        private const val PAD = 7
        private const val GAP = 2
        private const val TOP = 20
        private const val CARD = 92
        private const val HIGH = 90
        private const val OWN = 80
        private const val OWN_HEIGHT = 72
        private const val SMALL = 20
        private const val BEFORE = 17
        private const val BACK = 48
        private const val NEXT = 44
        private val HINT = "click: wear, right click: edit"

        /** The slots that open the loadouts of the trees. */
        const val HOTM = 18
        const val HOTF = 9
        val PLACES = (1..4).flatMap { row -> List(3) { row * 9 + 5 + it } }
        private val WORN = listOf(9, 10, 11, 18, 19, 20, 21, 27, 28, 29, 36, 37, 38)
        private val OTHERS =
            mapOf("HOTM" to HOTM, "HOTF" to HOTF, "Power Stone" to 27, "Tuning Template Slot" to 36)

        fun of(screen: GeodeMenu, outfits: Outfits): Loadouts? {
            val (page, kind) = Outfits.PAGE.find(screen.name)?.destructured ?: return null
            return if (kind == Outfits.LOADOUTS) Loadouts(screen, outfits, page.toInt()) else null
        }
    }
}
