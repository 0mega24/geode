package dev.omega24.geode.module.menu

import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.MenuTips
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.row
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.figure
import dev.omega24.geode.ui.components.itemTip
import dev.omega24.geode.ui.components.pin
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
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
class Loadouts private constructor(screen: GeodeMenu, outfits: Outfits, private val page: Int) : PagePlan(screen) {
    private val pins = screen.style.pins

    private inner class Card(val slot: Int, outfits: Outfits) {
        private val stack = screen.stack(slot)
        val loadout = Loadout(stack.lore)
        val armor = Loadout.ARMOR.map { outfits.named(loadout.part(it)) }
        val equipment = Loadout.EQUIPMENT.map { outfits.named(loadout.part(it)) }

        /** The pet, and the pictures of the menu for what else it changes, such as the tree. */
        val others = listOf(outfits.named(loadout.part("Pet"))) +
            OTHERS.filterKeys { loadout.part(it) != Loadout.NONE }.values.map(screen::stack)
        val doll = if (loadout.isEmpty) null else Sets.doll(armor)
        val name = stack.plainName
        val place = PLACES.indexOf(slot) + 1
        val number = (page - 1) * PLACES.size + place
        val isPinned = pins.isPinned(Outfits.LOADOUTS, number)
        val state = when {
            loadout.isWorn -> MenuItemState.CHOSEN
            screen.style.outfits.wanted == number -> MenuItemState.CLAIM
            else -> null
        }
    }

    private val all = PLACES.filter { !screen.stack(it).isEmpty }.map { Card(it, outfits) }
    private val filled = all.filter { !it.loadout.isEmpty }
    private val hasPins = filled.any { it.isPinned }
    private val isShort = hasPins && screen.style.view.value == Sets.PINNED
    private val cards = filled.filter { !isShort || it.isPinned }
    private val empty = if (isShort) emptyList() else all.filter { it.loadout.isEmpty }
    private val tabs = listOfNotNull(Sets.turn(screen, outfits, Outfits.LOADOUTS, page)) +
        Sets.tabs(screen.style, screen, Outfits.LOADOUTS, filled.size, hasPins, isShort)
    override val order = cards.map { it.slot }
    override val away = listOf(BACK, BEFORE, NEXT)
    override val widths get() = 160..600

    init {
        // You wear it now, so nothing is asked for any more.
        val asked = screen.style.outfits
        if (cards.any { it.number == asked.wanted && it.loadout.isWorn }) asked.wanted = 0
    }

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
    override val tip get() =
        if (!MenuTips.hasSet() && cards.any { it.slot == screen.hovered?.index }) ItemStack.EMPTY else super.tip

    override fun StyledComponents.content(): Box {
        val worn = list("Worn now", listOf(live(WORN, WORN_WIDE) { it % ROW == WORN_WIDE - 1 && it != PET }))
        val sets = if (cards.isEmpty()) emptyList() else listOf(grid(cards.map { card(it) }, minOf(cards.size, MOST)))
        val rest = if (empty.isEmpty()) emptyList() else listOf(list("Empty", listOf(numbers())))
        return groups(
            headline("Loadouts", HINT),
            flow(tabs.map { button(it.text, it.isOn, click = it.click) }),
            columns(worn, groups(*(sets + rest).toTypedArray())),
        )
    }

    private fun StyledComponents.numbers() = grid(
        empty.map { plate(centred(row("§7${it.place}", isSmall = true)), press = Press(slot = it.slot)) },
        PLACES.size,
        Space.APART,
    )

    private fun StyledComponents.card(card: Card): Box {
        val pin = pin(card.isPinned) {
            pins.turn(Outfits.LOADOUTS, card.number)
            screen.changed()
        }
        val figure = figure(WIDE, HIGH, card.armor.map(::tip)) { graphics, at ->
            card.doll?.draw(graphics, at, screen.mouseX, screen.mouseY)
        }
        val pieces = beside(pictures(card.others), figure, pictures(card.equipment))
        return plate(rows(ends(row(card.name), pin), centred(pieces)), card.state, Press(slot = card.slot))
    }

    private fun StyledComponents.pictures(all: List<ItemStack>) = slots(all.map { slot(it, press = Press(tip(it))) }, 1)

    private fun tip(stack: ItemStack) = if (stack.isEmpty || !MenuTips.hasSet()) null else itemTip(stack)

    companion object {
        private const val WIDE = 50

        /** As high as the four slots beside it. */
        private const val HIGH = 70
        private const val MOST = 5
        private const val ROW = 9
        private const val WORN_WIDE = 4
        private const val PET = 21
        private const val BEFORE = 17
        private const val BACK = 48
        private const val NEXT = 44
        private const val HINT = "§8click: wear, right click: edit"

        /** The slots that open the loadouts of the trees. */
        const val HOTM = 18
        const val HOTF = 9
        val PLACES = (1..4).flatMap { row -> List(3) { row * ROW + 5 + it } }
        private val WORN = (1..4).flatMap { row -> List(WORN_WIDE) { row * ROW + it } }
        private val OTHERS =
            mapOf("HOTM" to HOTM, "HOTF" to HOTF, "Power Stone" to 27, "Tuning Template Slot" to 36)

        fun of(screen: GeodeMenu, outfits: Outfits): Loadouts? {
            val (page, kind) = Outfits.PAGE.find(screen.name)?.destructured ?: return null
            return if (kind == Outfits.LOADOUTS) Loadouts(screen, outfits, page.toInt()) else null
        }
    }
}
