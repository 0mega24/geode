package dev.omega24.geode.module.menu

import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.row
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.world.item.ItemStack
import kotlin.math.max

/**
 * The wardrobe while you change it. All slots are the real ones, so items go in and out as in the chest. [how] is `one`
 * set at a time, all sets in `columns`, or `models` with their slots.
 */
class SetsEdit(screen: GeodeMenu, private val kind: String, private val page: Int, private val how: String) :
    Plan(screen) {
    private inner class Set(val column: Int) {
        val slots = List(4) { column + it * Sets.COLUMNS }
        val items = slots.map(screen::stack).map { if (Outfits.isPane(it)) ItemStack.EMPTY else it }
        val number = (page - 1) * Sets.COLUMNS + column + 1
        val isEmpty = items.all(ItemStack::isEmpty)
        val name = pins.name(kind, number) ?: Pins.name(items).ifEmpty { "Slot $number" }
        val isPinned = pins.isPinned(kind, number)
        val isWorn = MenuItemState.of(screen.stack(Sets.STATUS + column)) == MenuItemState.CHOSEN
        val icon = items.getOrNull(1)?.takeIf { !it.isEmpty } ?: items.firstOrNull { !it.isEmpty } ?: ItemStack.EMPTY
        val picture = ItemPicture()
        val doll = if (kind == Outfits.ARMOR && !isEmpty && how != "columns") Sets.doll(items) else null

        /** The place that wears it. */
        lateinit var wear: Tile
    }

    private val pins = screen.style.pins
    private val sets = List(Sets.COLUMNS, ::Set)
    private val picked get() = sets[screen.picked]
    private val perRow = when (how) {
        "columns" -> Sets.COLUMNS
        else -> ((screen.width - 46) / (MODEL + GAP)).coerceIn(3, Sets.COLUMNS)
    }
    private val rows = (Sets.COLUMNS + perRow - 1) / perRow
    private val setWidth = if (how == "columns") NARROW else MODEL
    private val setHeight = if (how == "columns") 110 else 90
    private val isOne = how == "one"
    private val openX = Sets.PAD + LIST + 6

    /** Where the four slots stand, behind the model. */
    private val slotsX = if (kind == Outfits.ARMOR) 52 else 6
    private val bagX = if (isOne) {
        openX + (CARD - BAG) / 2
    } else {
        (Sets.PAD * 2 + perRow * (setWidth + GAP) - GAP - BAG) /
            2
    }
    private val bagY = Sets.TOP + if (isOne) OPEN + 5 else rows * (setHeight + GAP) + 4

    override val buttons = listOf(Sets.BACK, Sets.BEFORE, Sets.NEXT)
    override val isWhole get() = true
    override val order = sets.map { Sets.STATUS + it.column }
    override val width = if (isOne) openX + CARD + Sets.PAD else 2 * Sets.PAD + perRow * (setWidth + GAP) - GAP
    override val height = max(bagY + 76, if (isOne) Sets.TOP + Sets.COLUMNS * LINE else 0) + Sets.PAD - GAP

    private val shown get() = if (isOne) listOf(picked) else sets

    private fun corner(set: Set) = Sets.PAD + set.column % perRow * (setWidth + GAP) to
        Sets.TOP + set.column / perRow * (setHeight + GAP)

    override fun place(move: (Int, Int, Int) -> Unit) {
        yours(bagX, bagY, move)
        for (set in shown) {
            val (x, y) = corner(set)
            set.slots.forEachIndexed { i, slot ->
                when (how) {
                    "one" -> move(slot, openX + slotsX, Sets.TOP + 5 + i * 20)
                    "columns" -> move(slot, x + (NARROW - 16) / 2, y + 12 + i * 18)
                    else -> move(slot, x + MODEL - 19, y + 14 + i * 18)
                }
            }
            set.wear = when (how) {
                "one" -> spotAt(openX + CARD - BUTTON - 5, Sets.TOP + 5, BUTTON, 14)
                "columns" -> spotAt(x + 1, y + 97, NARROW - 2, 12)
                else -> spotAt(x, y + 13, MODEL - 21, setHeight - 13)
            }
            tiles += set.wear
            move(Sets.STATUS + set.column, set.wear.x, set.wear.y)
        }
    }

    private fun spotAt(x: Int, y: Int, width: Int, height: Int) = Tile(x, y, x, y, width, height)

    override fun Canvas.draw() {
        back(width, height)
        text(Sets.TITLES.getValue(kind), Sets.PAD, Sets.PAD)
        val count = screen.style.outfits.count(kind)
        val pinned = pins.hasAny(kind)
        val isShort = pinned && screen.style.view.value == Sets.PINNED
        tabs(screen, width - Sets.PAD, Sets.tabs(screen.style, screen, kind, count, pinned, isShort))
        when (how) {
            "one" -> one()
            "columns" -> sets.forEach { column(it) }
            else -> sets.forEach { model(it) }
        }
        for (slot in screen.menu.slots) if (slot.x >= 0 && slot.index !in BUTTONS) cell(slot.x, slot.y)
        val real = shown.flatMap { it.slots } + (screen.size until screen.size + 36)
        screen.drawSlots(graphics, real.filterNot { Outfits.isPane(screen.stack(it)) })
        // An empty place has no item, but it takes one.
        screen.hovered?.takeIf { it.index < Sets.STATUS && Outfits.isPane(it.item) }?.let { light(it.x, it.y) }
    }

    private fun Canvas.one() {
        for (set in sets) {
            val y = Sets.TOP + set.column * LINE
            val isOver = screen.over(screen.left + Sets.PAD, screen.top + y, LIST, LINE - GAP)
            at(Sets.PAD.toFloat(), y.toFloat()) {
                row(LIST, LINE - GAP, isOver || set === picked, MenuItemState.CHOSEN.takeIf { set.isWorn })
                set.picture.draw(graphics, set.icon, 2, 0)
                val color = if (set.isEmpty) Theme.dark else Theme.text
                fitted(if (set.isEmpty) "Empty slot" else set.name, 21, 5, LIST - 34, color)
            }
            screen.spot(screen.left + Sets.PAD, screen.top + y, LIST, LINE - GAP) {
                screen.picked = set.column
                screen.changed()
            }
            pin(set, Sets.PAD + LIST - PIN - 1, y + 3, isOver)
        }
        val set = picked
        at(openX.toFloat(), Sets.TOP.toFloat()) { row(CARD, OPEN, false) }
        doll(set, openX + 3, Sets.TOP + 3, slotsX - 6, OPEN - 6)
        set.items.forEachIndexed { i, item ->
            val room = CARD - slotsX - 20 - BUTTON - 10
            if (!item.isEmpty) fitted(item.plainName, openX + slotsX + 20, Sets.TOP + 9 + i * 20, room, Theme.quiet)
        }
        button(set.wear, if (set.isWorn) "Take off" else "Wear")
        val x = set.wear.x
        own("Rename", x, Sets.TOP + 23) { rename(set, Sets.PAD + 19, Sets.TOP + set.column * LINE + 2, LIST - 21) }
        own(if (set.isPinned) "Unpin" else "Pin", x, Sets.TOP + 41) { turn(set) }
    }

    private fun Canvas.column(set: Set) {
        val (x, y) = corner(set)
        at(x.toFloat(), y.toFloat()) {
            row(NARROW, setHeight, false, MenuItemState.CHOSEN.takeIf { set.isWorn })
        }
        name(set, x + 2, y + 2, NARROW - 4)
        if (set.isEmpty) return
        val isOver = screen.over(screen.left + x, screen.top + y + 85, NARROW, 12)
        val color = if (set.isPinned) {
            Theme.pink
        } else if (isOver) {
            Theme.text
        } else {
            Theme.dark
        }
        fitted(if (set.isPinned) "pinned" else "pin", x + 2, y + 87, NARROW - 4, color, isCentered = true)
        screen.spot(screen.left + x, screen.top + y + 85, NARROW, 12) { turn(set) }
        button(set.wear, if (set.isWorn) "worn" else "wear")
    }

    private fun Canvas.model(set: Set) {
        val (x, y) = corner(set)
        at(x.toFloat(), y.toFloat()) {
            row(MODEL, setHeight, screen.isOver(set.wear), MenuItemState.CHOSEN.takeIf { set.isWorn })
        }
        doll(set, x + 1, y + 14, MODEL - 22, setHeight - 16)
        name(set, x + 4, y + 3, MODEL - 8 - PIN)
        pin(set, x + MODEL - PIN - 1, y + 1, true)
    }

    private fun Canvas.name(set: Set, x: Int, y: Int, room: Int) {
        val isOver = screen.over(screen.left + x, screen.top + y, room, 10)
        fitted(
            set.name,
            x,
            y,
            room,
            if (isOver) {
                Theme.title
            } else if (set.isEmpty) {
                Theme.dark
            } else {
                Theme.text
            },
        )
        screen.spot(screen.left + x, screen.top + y, room, 10) { rename(set, x, y - 1, max(room, 80)) }
    }

    private fun Canvas.doll(set: Set, x: Int, y: Int, width: Int, height: Int) {
        val at = ScreenRectangle(screen.left + x, screen.top + y, width, height)
        set.doll?.draw(graphics, at, screen.mouseX, screen.mouseY)
    }

    private fun Canvas.pin(set: Set, x: Int, y: Int, isOver: Boolean) = pin(screen, x, y, set.isPinned, isOver) {
        turn(set)
    }

    private fun turn(set: Set) {
        pins.turn(kind, set.number)
        screen.changed()
    }

    private fun rename(set: Set, x: Int, y: Int, width: Int) =
        screen.write(x, y, width, pins.name(kind, set.number) ?: set.name) { pins.rename(kind, set.number, it) }

    private fun Canvas.button(tile: Tile, text: String) = at(tile.x.toFloat(), tile.y.toFloat()) {
        key(tile.width, tile.height, screen.isOver(tile))
        fitted(text, 2, (tile.height - 8) / 2, tile.width - 4, Theme.text, isCentered = true)
    }

    private fun Canvas.own(text: String, x: Int, y: Int, click: () -> Unit) {
        button(spotAt(x, y, BUTTON, 14), text)
        screen.spot(screen.left + x, screen.top + y, BUTTON, 14, click)
    }

    companion object {
        fun of(screen: GeodeMenu): SetsEdit? {
            val (page, kind) = Outfits.PAGE.find(screen.name)?.destructured ?: return null
            val how = screen.style.edit()
            if (kind !in Sets.SIDES || how == "chest") return null
            return SetsEdit(screen, kind, page.toInt(), if (kind == Outfits.ARMOR || how == "one") how else "columns")
        }

        private const val GAP = 2
        private const val MODEL = 64
        private const val NARROW = 32
        private const val LIST = 108
        private const val LINE = 19
        private const val OPEN = 88
        private const val BAG = 9 * 18 - 2
        private const val CARD = 220
        private const val BUTTON = 42
        private val BUTTONS = Sets.STATUS until 54
    }
}
