package dev.omega24.geode.module.menu

import dev.omega24.geode.game.State
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.row
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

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
class Loadouts private constructor(screen: GeodeMenu, outfits: Outfits) : Plan(screen) {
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
        val name = Rows(listOf(Row("§f${stack.plainName}")), CARD - 8)
        lateinit var tile: Tile
    }

    private val all = PLACES.filter { !screen.stack(it).isEmpty }.map { Card(it, outfits) }
    private val cards = all.filter { !it.loadout.isEmpty }
    private val empty = all.filter { it.loadout.isEmpty }
    private val columns = ((screen.width - 30 - 2 * PAD - OWN) / (CARD + GAP)).coerceIn(1, 5)
    private val rows = maxOf(1, (cards.size + columns - 1) / columns)
    override val buttons = listOf(BACK, BEFORE, NEXT)
    override val own = Own(ItemStack(Items.WRITABLE_BOOK), "Change what is in them") { screen.edit(true) }
    private var pointed: ItemStack? = null

    override val isWhole get() = true

    /** The slots at the left keep their own text. */
    override val tip get() = if (cards.none { screen.isOver(it.tile) }) {
        null
    } else if (screen.style.hasTips()) {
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
        if (cards.any { screen.isOver(it.tile) }) {
            textRight(pointed?.hoverName ?: HINT, width - PAD, PAD)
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
            row(CARD, HIGH, isOver, State.CHOSEN.takeIf { card.loadout.isWorn })
            card.name.draw(this, 4, 4)
            card.pictures.forEachIndexed { i, picture ->
                cell(CARD - 20, 16 + i * 18)
                picture.draw(graphics, card.beside[i], CARD - 20, 16 + i * 18)
            }
            cell(4, 16)
            card.petPicture.draw(graphics, card.pet, 4, 16)
            card.otherPictures.forEachIndexed { i, picture ->
                cell(4, 34 + i * 18)
                picture.draw(graphics, card.others[i], 4, 34 + i * 18)
            }
        }
        card.doll?.draw(graphics, screen.left + x + 21, screen.top + y + 14, 50, 74, screen.mouseX, screen.mouseY)
        if (isOver) pointed = card.under(screen.mouseX - screen.left - x, screen.mouseY - screen.top - y)
    }

    /** The item below the mouse; elsewhere on the card the whole text of the loadout. */
    private fun Card.under(x: Int, y: Int): ItemStack? {
        val row = (y - 15) / 18
        return when {
            y < 15 || row > 3 -> null
            x >= CARD - 21 -> beside[row]
            x < 21 -> if (row == 0) pet else null
            else -> armor[((y - 16) * 4 / 72).coerceIn(0, 3)]
        }?.takeIf { !it.isEmpty }
    }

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
        private val HINT = Theme.paint("§7click: wear, right click: edit")
        private val PLACES = (1..4).flatMap { row -> List(3) { row * 9 + 5 + it } }
        private val WORN = listOf(9, 10, 11, 18, 19, 20, 21, 27, 28, 29, 36, 37, 38)
        private val OTHERS =
            mapOf("HOTM" to 18, "HOTF" to 9, "Power Stone" to 27, "Tuning Template Slot" to 36)

        fun of(screen: GeodeMenu, outfits: Outfits): Loadouts? {
            if (Outfits.PAGE
                    .find(screen.name)
                    ?.groupValues
                    ?.get(2) != Outfits.LOADOUTS
            ) {
                return null
            }
            return Loadouts(screen, outfits)
        }
    }
}
