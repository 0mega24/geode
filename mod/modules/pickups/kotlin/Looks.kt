package dev.omega24.geode.module.pickups

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.withoutSign
import dev.omega24.geode.data.Amount
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Trait
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.short
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** What came in, ready to draw. Each look asks for it in each frame, and it is made again only when it changed. */
class Pickups(
    val lines: Lines,
    private val hasPicture: () -> Boolean,
    private val hasTotal: () -> Boolean,
    private val order: () -> String,
) {
    /**
     * [name] has its colour. [isTold] when a picture alone would not say what it is, or it is rare. You [have] so many
     * now; null when nobody asks or knows.
     */
    class Pickup(
        val name: String,
        val count: Int,
        val icon: ItemStack,
        val isSacked: Boolean,
        val isTold: Boolean,
        val have: Long? = null,
    ) {
        val picture = ItemPicture()
        val color get() = if (count > 0) "§a+" else "§c"
    }

    private var made = -1
    private var found = emptyList<Pickup>()

    /** The newest last. */
    val all: List<Pickup> get() {
        if (made != lines.version) {
            made = lines.version
            found = lines.shown.map(::read)
        }
        return found
    }
    val version get() = lines.version
    val isEmpty: Boolean get() {
        lines.expire(Dates.now())
        return lines.shown.isEmpty()
    }

    fun icon(one: Pickup) = one.icon.takeIf { hasPicture() }

    /** Whether the count stands before the name; [usual] is what the look has when you did not choose. */
    fun isCountFirst(usual: Boolean) = if (order() == AUTO) usual else order() == COUNT

    /** The lines of the sacks have no colour of their own, so the item gives it. */
    private fun read(line: Lines.Line): Pickup {
        if (line.name == Purse.COINS) return Pickup(line.name, line.count, COINS, isSacked = false, isTold = false)
        val catalog = SkyItems.catalog
        val known = catalog?.let { it.idOf(line.name) ?: it.shard(line.name) }?.let { catalog.items[it] }
        val item = known ?: line.stack?.let { catalog?.items?.get(SkyItems.id(it)) }
        val name = known?.name?.takeIf { line.name.startsWith("§f") } ?: line.name
        return Pickup(
            name.withoutSign.removeSuffix(" Gemstone"),
            line.count,
            line.stack?.copyWithCount(1) ?: item?.let { SkyItems.stack(it.id) } ?: SkyItems.named(line.name, 1),
            line.isSacked,
            item?.rarity?.let { it >= Rarity.RARE } ?: true,
            item?.takeIf { hasTotal() }?.let { Owned.count(it.id) },
        )
    }

    companion object {
        const val AUTO = "auto"
        const val COUNT = "count first"
        val ORDERS = listOf(AUTO, "name first", COUNT)
        private val COINS by lazy { SkyItems.stack(Amount(Catalog.COINS)) }
    }
}

/**
 * The last card of the right column, as long as it must be, so nothing jumps below it. The newest stands first. Where
 * the list has no room it is a row of pictures.
 */
class PickupCard(private val pickups: Pickups) : HudPart("pickups", Zone.NOTES, LAST) {
    override val kind get() = PartKind.PASSING
    override val hasCard get() = true
    override val comes get() = mapOf<Trait<*>, String>(
        Style.NUMBERS to "full",
        Style.WIDE to "100",
        Style.TALL to "100",
    )
    override val visible get() = !pickups.isEmpty
    override val hasForms get() = true
    override val forms get() = 1
    private val isShort get() = form > 0
    private var tiles = TileRows(pickups, CardRows.CARD)
    private var made = -1
    private var ofLook: Any? = null
    private var list = CardRows(emptyList(), CardRows.CARD)

    override val width get() = wide(CardRows.CARD) + 2 * SIDE
    override val height: Int get() {
        read()
        return if (isShort) tiles.height + 2 * SIDE else list.height + 2 * SIDE - UNDER
    }
    override val least get() = if (isShort) TileRows.CELL + 2 * SIDE else CardRows.LEAST

    private fun read() {
        if (ofLook !== look) tiles = TileRows(pickups, wide(CardRows.CARD))
        tiles.read()
        if (made == pickups.version && ofLook === look) return
        made = pickups.version
        ofLook = look
        list = CardRows(rows(), wide(CardRows.CARD), look)
    }

    private fun rows(): List<CardRow> {
        val isCountFirst = pickups.isCountFirst(false)
        val rows = pickups.all.asReversed().map {
            val count = it.color + grouped(it.count)
            CardRow(
                if (isCountFirst) "$count ${it.name}" else it.name,
                if (isCountFirst) "" else count,
                icon = pickups.icon(it),
                mark = if (it.isSacked) SACK else null,
            ).apply { aside = it.have?.let { have -> "§8(${look.number(have)})" }.orEmpty() }
        }
        val more = pickups.lines.more
        return if (more == 0) rows else rows + CardRow("§8$more more").apply { stands = more }
    }

    override fun Canvas.draw() {
        read()
        if (isShort) {
            val height = minOf(tiles.height, room - 2 * SIDE)
            if (card) tile(width, height + 2 * SIDE)
            return with(tiles) { draw(SIDE, SIDE, height) }
        }
        val rows = list.within(room - 2 * SIDE + UNDER)
        if (card) tile(width, rows.height + 2 * SIDE - UNDER)
        rows.draw(this, SIDE, SIDE)
    }

    private companion object {
        const val SIDE = 6

        /** What the last line has below its letters. */
        const val UNDER = 3
        val SACK by lazy { ItemStack(Items.BUNDLE) }
    }
}

/** Loose text above the hotbar at the right. The newest stands at the bottom. */
class PickupText(private val pickups: Pickups) : HudPart("pickups", Zone.RIGHT, LAST) {
    private class Row(val pickup: Pickups.Pickup, val text: FormattedCharSequence)

    override val kind get() = PartKind.PASSING
    override val comes get() = TEXT + (Style.NUMBERS to "full")
    override val visible get() = !pickups.isEmpty
    override val least get() = LEAST * CardRow.LINE
    private var made = -1
    private var ofLook: Any? = null
    private var rows = emptyList<Row>()
    private var widest = 0

    override val width: Int get() {
        read()
        return widest
    }
    override val height get() = (pickups.all.size + if (pickups.lines.more > 0) 1 else 0) * CardRow.LINE

    private fun read() {
        if (made == pickups.version && ofLook === look) return
        made = pickups.version
        ofLook = look
        val font = Minecraft.getInstance().font
        val isCountFirst = pickups.isCountFirst(true)
        rows = pickups.all.map {
            val count = it.color + look.number(it.count.toLong())
            val have = it.have?.let { have -> " §8(${look.number(have)})" }.orEmpty()
            val text = Theme.paint((if (isCountFirst) "$count ${it.name}" else "${it.name} $count") + have, look.ink)
            Row(it, font.short(text, MOST_WIDE))
        }
        widest = rows.maxOfOrNull { font.width(it.text) + indent(it) } ?: 0
    }

    private fun indent(row: Row) = if (pickups.icon(row.pickup) == null) 0 else ICON

    override fun Canvas.draw() {
        read()
        val fit = room / CardRow.LINE
        val hasMore = pickups.lines.more > 0 || rows.size > fit
        val shown = if (hasMore) rows.takeLast((fit - 1).coerceAtLeast(1)) else rows
        var y = 0
        if (hasMore) {
            text("${pickups.lines.more + rows.size - shown.size} more", 0, 0, Theme.quiet)
            y = CardRow.LINE
        }
        for (row in shown) {
            val x = indent(row)
            pickups.icon(row.pickup)?.let { icon ->
                at(0f, y.toFloat(), 0.5f) { row.pickup.picture.draw(graphics, icon, 0, 0) }
            }
            text(row.text, x, y)
            y += CardRow.LINE
        }
    }

    private companion object {
        const val ICON = 11
        const val MOST_WIDE = 160
        const val LEAST = 3
    }
}

/** A picture and a count for each, in rows of [most] pixels, the newest first. What has no room is said at the end, in the room of the last ones. */
class TileRows(private val pickups: Pickups, private val most: Int) {
    private class Tile(val pickup: Pickups.Pickup, val count: Component, val x: Int, val row: Int, val wide: Int)

    private var made = -1
    private var tiles = emptyList<Tile>()
    var width = 0
        private set
    var height = 0
        private set

    /** True when they are others than before. */
    fun read(): Boolean {
        if (made == pickups.version) return false
        made = pickups.version
        val font = Minecraft.getInstance().font
        var x = 0
        var row = 0
        tiles = pickups.all.asReversed().map {
            val count = Theme.paint((if (it.count > 0) "§f" else "§c") + short(it.count.toDouble()))
            val wide = maxOf(PICTURE, font.width(count))
            if (x + wide > most) {
                x = 0
                row++
            }
            Tile(it, count, x, row, wide).also { x += wide + Space.APART }
        }
        width = tiles.maxOfOrNull { it.x + it.wide } ?: 0
        height = (row + 1) * CELL
        return true
    }

    fun Canvas.draw(left: Int, top: Int, height: Int) {
        val rows = height / CELL
        var shown = tiles.filter { it.row < rows }
        var more = pickups.lines.more + tiles.size - shown.size
        if (more > 0) {
            shown = shown.filter { it.row < rows - 1 || it.x + it.wide <= most - TEXT_ROOM }
            more = pickups.lines.more + tiles.size - shown.size
            text(
                "$more more",
                left + most - TEXT_ROOM + Space.APART,
                top + (rows - 1) * CELL + PICTURE - UP,
                Theme.quiet,
            )
        }
        for (tile in shown) {
            val x = left + tile.x
            val y = top + tile.row * CELL
            tile.pickup.picture.draw(graphics, tile.pickup.icon, x + (tile.wide - PICTURE) / 2, y)
            textRight(tile.count, x + tile.wide, y + PICTURE - UP)
        }
    }

    companion object {
        const val CELL = 20
        private const val PICTURE = 16
        private const val UP = 6
        private const val TEXT_ROOM = 48
    }
}

/** The pictures above the hotbar, and above them the names of what is rare or has no picture of its own. */
class PickupTiles(private val pickups: Pickups) : HudPart("pickups", Zone.RIGHT, LAST) {
    override val kind get() = PartKind.PASSING
    override val visible get() = !pickups.isEmpty
    private val tiles = TileRows(pickups, MOST_WIDE)
    private var names = emptyList<Component>()
    override val width: Int get() {
        read()
        return if (pickups.lines.more > 0) MOST_WIDE else maxOf(tiles.width, names.maxOfOrNull(font::width) ?: 0)
    }
    override val height: Int get() {
        read()
        return names.size * CardRow.LINE + tiles.height
    }
    private val font get() = Minecraft.getInstance().font

    private fun read() {
        if (tiles.read()) {
            names = pickups.all
                .filter { it.isTold }
                .takeLast(MOST_NAMES)
                .map { Theme.paint(it.name) }
        }
    }

    override fun Canvas.draw() {
        read()
        names.forEachIndexed { i, name -> text(name, 0, i * CardRow.LINE) }
        with(tiles) { draw(0, names.size * CardRow.LINE, height) }
    }

    private companion object {
        const val MOST_WIDE = 160
        const val MOST_NAMES = 3
    }
}

/** Behind all others of its column, since it comes and goes the most. */
private const val LAST = 9
