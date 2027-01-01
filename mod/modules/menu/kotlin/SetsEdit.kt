package dev.omega24.geode.module.menu

import dev.omega24.geode.core.VANILLA
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.Placed
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.bare
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.figure
import dev.omega24.geode.ui.components.middle
import dev.omega24.geode.ui.components.picture
import dev.omega24.geode.ui.components.pin
import dev.omega24.geode.ui.components.placed
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import net.minecraft.world.item.ItemStack

/**
 * The wardrobe while you change it. All slots are the real ones, so items go in and out as in the chest. [how] is `one`
 * set at a time, all sets in `columns`, or `models` with their slots.
 */
class SetsEdit private constructor(
    screen: GeodeMenu,
    private val kind: String,
    private val page: Int,
    private val how: String,
) : PagePlan(screen) {
    private inner class Edited(val column: Int) {
        val slots = List(4) { column + it * Sets.COLUMNS }
        val items = slots.map(screen::stack).map { if (Outfits.isPane(it)) ItemStack.EMPTY else it }
        val number = (page - 1) * Sets.COLUMNS + column + 1
        val isEmpty = items.all(ItemStack::isEmpty)
        val name = pins.name(kind, number) ?: Pins.name(items).ifEmpty { "Slot $number" }
        val isPinned = pins.isPinned(kind, number)
        val state = MenuItemState.CHOSEN.takeIf { MenuItemState.of(screen.stack(Sets.STATUS + column)) == it }
        val icon = items[1].takeIf { !it.isEmpty } ?: items.firstOrNull { !it.isEmpty } ?: ItemStack.EMPTY
        val doll = if (kind == Outfits.ARMOR && !isEmpty && how != "columns") Sets.doll(items) else null

        /** The place that wears it. */
        val wear = Press(slot = Sets.STATUS + column)
    }

    private val pins = screen.style.pins
    private val sets = List(Sets.COLUMNS, ::Edited)
    override val away = listOf(Sets.BACK, Sets.BEFORE, Sets.NEXT)
    override val order = sets.map { Sets.STATUS + it.column }
    override val widths get() = 160..WIDEST

    override fun StyledComponents.content(): Box {
        val own = middle(yours())
        return when (how) {
            "one" -> groups(head(), columns(rows(sets.map { line(it) }), groups(open(sets[screen.picked]), own)))
            "columns" -> groups(head(), middle(grid(sets.map { named(column(it)) }, Sets.COLUMNS)), own)
            else -> groups(head(), middle(grid(sets.map { model(it) }, Sets.COLUMNS)), own)
        }
    }

    /** While you name a set, you write it here: a card has no room for that. */
    private fun StyledComponents.head(): Box {
        val isShort = pins.hasAny(kind) && screen.style.view.value == Sets.PINNED
        val count = screen.style.outfits.count(kind)
        val tabs = Sets
            .tabs(screen.style, screen, kind, count, pins.hasAny(kind), isShort)
            .map { button(it.text, it.isOn, click = it.click) }
        val naming = screen.naming
        val words = if (naming == null) {
            ends(row(Sets.TITLES.getValue(kind)), row(""))
        } else {
            beside(row("Name"), field(naming.box, sets[screen.picked].name))
        }
        return headline(words, beside(*tabs.toTypedArray()))
    }

    private fun StyledComponents.line(set: Edited): Box {
        val color = if (set.column == screen.picked) {
            "§f"
        } else if (set.isEmpty) {
            "§8"
        } else {
            "§7"
        }
        val name = wide(row(color + if (set.isEmpty) "Empty slot" else set.name))
        val press = Press {
            screen.picked = set.column
            screen.changed()
        }
        return plate(beside(picture(set.icon), name, pin(set)), set.state, press, Space.NEAR)
    }

    private fun StyledComponents.open(set: Edited): Box {
        val pieces = rows(
            set.slots.zip(set.items) { slot, item ->
                pictured(real(slot), row(if (item.isEmpty) "" else "§7${item.plainName}"))
            },
        )
        val buttons = rows(
            act(if (set.state == null) "Wear" else "Take off", set.wear),
            act("Rename", Press { rename(set) }),
            act(if (set.isPinned) "Unpin" else "Pin", Press { turn(set) }),
        )
        val main = pictured(wide(pieces, PIECES), buttons)
        return plate(if (kind == Outfits.ARMOR) pictured(doll(set, OPEN, OPEN_HIGH), main) else main)
    }

    private fun StyledComponents.column(set: Edited) = plate(
        rows(centred(name(set)), centred(real(set)), centred(pin(set))),
        set.state,
        set.wear,
        Space.NEAR,
    )

    /** A [card] as wide as the short names need, where the window has room for that. */
    private fun StyledComponents.named(card: Box): Box {
        val names = sets.map { it.name }
        val words = plate(rows(names.map { row(Pins.shortest(it, names), isSmall = true) }), around = Space.NEAR)
        return Box(maxOf(card.need, words.need), card.need, lay = card.lay)
    }

    private fun StyledComponents.model(set: Edited) = plate(
        rows(ends(name(set), pin(set)), ends(doll(set, MODEL, MODEL_HIGH), real(set))),
        set.state,
        set.wear,
        Space.NEAR,
    )

    private fun StyledComponents.doll(set: Edited, wide: Int, high: Int) = figure(wide, high, emptyList()) {
        graphics,
        at,
        ->
        set.doll?.draw(graphics, at, screen.mouseX, screen.mouseY)
    }

    private fun StyledComponents.real(set: Edited) = slots(set.slots.map { real(it) }, 1)

    /** An empty place has a pane and no item, but it takes one. */
    private fun StyledComponents.real(slot: Int) = slot(slot) { canvas ->
        if (!Outfits.isPane(screen.stack(slot))) screen.drawSlot(canvas, slot)
    }

    private fun StyledComponents.wide(box: Box, wide: Int = NAME) = placed(wide, listOf(Placed(0, 0, wide, box)))

    private fun StyledComponents.name(set: Edited): Box {
        val names = sets.map { it.name }
        val color = if (set.isEmpty) "§8" else "§7"
        return bare(setName(set.name, names, color, names.maxOf { row(it).need }), Press { rename(set) })
    }

    private fun StyledComponents.act(words: String, press: Press) = plate(
        centred(row(words)),
        press = press,
        around = Space.NEAR,
    )

    private fun StyledComponents.pin(set: Edited) = pin(set.isPinned) { turn(set) }

    private fun turn(set: Edited) {
        pins.turn(kind, set.number)
        screen.changed()
    }

    private fun rename(set: Edited) {
        screen.picked = set.column
        screen.write(pins.name(kind, set.number) ?: set.name) { pins.rename(kind, set.number, it) }
    }

    companion object {
        private const val NAME = 84
        private const val PIECES = 124
        private const val OPEN = 46
        private const val OPEN_HIGH = 78

        /** All nine models stand in one row of it. */
        private const val WIDEST = 612
        private const val MODEL = 36
        private const val MODEL_HIGH = 70

        fun of(screen: GeodeMenu): SetsEdit? {
            val (page, kind) = Outfits.PAGE.find(screen.name)?.destructured ?: return null
            val how = screen.style.edit()
            if (kind !in Sets.SIDES || how == VANILLA) return null
            return SetsEdit(screen, kind, page.toInt(), if (kind == Outfits.ARMOR || how == "one") how else "columns")
        }
    }
}
