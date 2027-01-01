package dev.omega24.geode.module.wiki

import dev.omega24.geode.core.grouped
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import net.minecraft.client.gui.Font
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore
import kotlin.math.roundToInt

/** One thing in a column. What it draws has pixels of its own, [scale] pixels of the screen large. */
internal data class Item(
    val x: Int,
    val y: Int,
    val scale: Float,
    val text: FormattedCharSequence? = null,
    val stack: ItemStack? = null,
    val link: String? = null,
    /** A picture before a text; without it the item has a slot of its own. */
    val isIcon: Boolean = false,
    val box: Box? = null,
    /** What a click copies. */
    val copy: String? = null,
    val goal: Goal? = null,
    /** How wide the ground of an item is. */
    val slot: Int = WikiColumn.SLOT,
)

internal data class Box(val width: Int, val height: Int, val color: Int, val isArrow: Boolean = false)

/** A part of a line that opens the page [name]. */
internal class Link(val name: String, val start: Int, val end: Int)

/** The pixels of the screen for one of the [page] and for one of a [letter], which is smaller in a wide table. */
internal data class Sizes(val page: Int, val letter: Int = page) {
    /** What belongs together, what does not, and what begins something new. */
    val near get() = Space.NEAR * page
    val apart get() = Space.APART * page
    val edge get() = Space.EDGE * page

    /** What you see of a row of text, and the picture or the + in it. */
    val row get() = WikiColumn.LETTER * letter
    val icon get() = row + 3 * page
}

/** Where each word, picture and slot of the wiki stands below each other, [width] wide; all in pixels of the screen. */
internal class WikiColumn(val font: Font, val sizes: Sizes, val width: Int, private val isField: Boolean = false) {
    val items = mutableListOf<Item>()

    /** Where the last thing ends. */
    var height = 0
        private set

    /** How far to the right it goes. */
    var used = 0
        private set
    private val letter = sizes.letter

    /** After a heading: what comes next belongs to it. */
    private var isHeaded = false

    fun add(block: Block) = when (block) {
        is Block.Heading -> heading(block)
        is Block.Text -> words(block)
        is Block.Fact -> fact(block)
        is Block.Grid -> recipe(block)
        is Block.Menu -> menu(block)
        is Block.Table -> table(block)
    }

    /** Goes on below, [gap] away from what is there. */
    fun space(gap: Int) {
        if (height > 0) height += if (isHeaded) sizes.near else gap
        isHeaded = false
    }

    /** All of [more] is there now, down to [low] and as far to the right as [right]. */
    fun put(more: List<Item>, low: Int, right: Int) {
        items += more
        height = low
        used = maxOf(used, right)
    }

    private fun box(x: Int, y: Int, width: Int, height: Int, color: Int) =
        Item(x, y, 1f, box = Box(width, height, color))

    private fun heading(block: Block.Heading) {
        space(sizes.edge)
        write(Theme.paint("§e${block.text}"))
        isHeaded = true
        if (block.level > 2) return
        space(sizes.near)
        put(listOf(box(0, height, width, sizes.page, Theme.cardEdge)), height + sizes.page, 0)
        isHeaded = true
    }

    /** Its letters stand on the ground of the picture and the button beside them, which are higher. */
    private fun words(block: Block.Text) {
        val icon = block.icon?.let(::icon)
        val goal = goal(block)
        val above = if (icon == null && goal == null) 0 else sizes.icon - sizes.row
        space(if (above > 0 || block.depth == 0) sizes.apart else sizes.near)
        val top = height
        var indent = block.depth * INDENT * letter
        if (block.depth > 0) {
            items += box(indent - 2 * DOT * letter, top + above + DOT * letter, DOT * letter, letter, Theme.quiet)
        }
        if (icon != null) {
            items += Item(indent, top, sizes.icon / SIDE, stack = icon, link = block.icon, isIcon = true)
            indent += sizes.icon + sizes.near
        }
        height += above
        val long = write(paint(block.spans), indent, keep = if (goal == null) 0 else sizes.icon + sizes.apart)
        if (goal == null) return
        val end = indent + long + sizes.apart
        put(listOf(Item(end, top, sizes.icon / PLUS.toFloat(), goal = goal)), height, end + sizes.icon)
    }

    private fun fact(block: Block.Fact) {
        space(sizes.near)
        val whole = block.value.joinToString("") { it.text }
        if (ID.matches(whole)) return id(block.name, whole)
        val value = paint(block.value)
        if (block.name.isEmpty()) {
            write(value)
            return
        }
        val name = Theme.paint("§f${block.name}")
        items += Item(0, height, letter.toFloat(), name.visualOrderText)
        // Beside its name when it fits there, else below it.
        if ((font.width(value) + font.width(name)) * letter + sizes.edge > width) height += sizes.row + sizes.near
        write(value, isRight = true)
    }

    /** The grid, an arrow and what comes out; beside it what all of it takes. */
    private fun recipe(grid: Block.Grid) {
        space(sizes.apart)
        val (slot, result) = SLOT * letter to RESULT * letter
        val pitch = slot + sizes.near
        val across = grid.rows.maxOf { it.size } * pitch - sizes.near
        val tall = grid.rows.size * pitch - sizes.near
        val high = maxOf(tall, result) // What comes out can be higher than the grid.
        val (from, middle) = height + (high - tall) / 2 to height + high / 2
        grid.rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, cell -> items += slot(cell, x * pitch, from + y * pitch) }
        }
        val arrow = across + sizes.edge
        items += Item(arrow, middle - 4 * letter, letter.toFloat(), box = Box(ARROW, 8, Theme.quiet, isArrow = true))
        val out = arrow + ARROW * letter + sizes.edge
        val end = out + result
        put(listOf(slot(grid.result, out, middle - result / 2, RESULT)), height + high, end)
        // The tables of the wiki say it in the field before the grid.
        if (!isField) parts(grid, height - high, end + sizes.edge)
    }

    /** What the [grid] takes, at [left] beside it, or below it where that has no room. */
    private fun parts(grid: Block.Grid, top: Int, left: Int) {
        val isBeside = width - left >= LEAST * sizes.page
        val list = WikiColumn(font, sizes, if (isBeside) width - left else width)
        for ((name, all) in grid.rows
            .flatten()
            .filterNotNull()
            .groupBy { it.name }) {
            val count = Span("${grouped(all.sumOf { it.count })} ", 'a')
            list.add(Block.Text(listOf(count, Span(name, 'b', name)), icon = name))
        }
        val from = if (isBeside) top + maxOf(0, (height - top - list.height) / 2) else height + sizes.apart
        val x = if (isBeside) left else 0
        put(list.items.map { it.copy(x = it.x + x, y = it.y + from) }, maxOf(height, from + list.height), x + list.used)
    }

    /** A menu without its empty rows and columns, and with the pictures and texts that the wiki has for it. */
    private fun menu(menu: Block.Menu) {
        space(sizes.apart)
        val rows = menu.rows.indices.filter { y -> menu.rows[y].any { it != null } }
        val columns = (0 until menu.rows.maxOf { it.size }).filter { x -> menu.rows.any { it.getOrNull(x) != null } }
        val pitch = SLOT * letter + sizes.near
        val all = (rows.first()..rows.last()).flatMap { y ->
            (columns.first()..columns.last()).mapNotNull { x ->
                val cell = menu.rows[y].getOrNull(x) ?: return@mapNotNull null
                slot(cell, (x - columns.first()) * pitch, height + (y - rows.first()) * pitch)
            }
        }
        val low = height + (rows.last() - rows.first() + 1) * pitch - sizes.near
        put(all, low, (columns.last() - columns.first() + 1) * pitch - sizes.near)
    }

    /**
     * A name that only the game reads: on one line however long it is, and a click copies it. It gets so small that the
     * row still ends on a pixel of the screen.
     */
    private fun id(name: String, id: String) {
        items += Item(0, height, letter.toFloat(), Theme.paint("§f$name").visualOrderText)
        val text = Component.literal(id)
        val long = font.width(text)
        if ((long + font.width(name)) * letter + sizes.edge > width) height += sizes.row + sizes.near
        val scale = minOf(letter.toFloat(), (LETTER * width / long) / LETTER.toFloat())
        items += Item(width - ((long - 1) * scale).roundToInt(), height, scale, text.visualOrderText, copy = id)
        height += (LETTER * scale).toInt()
    }

    /** `128 Enchanted Titanium` can become your goal with one click. */
    private fun goal(text: Block.Text): Goal? {
        val (count, name) = COUNTED.matchEntire(text.spans.joinToString("") { it.text })?.destructured ?: return null
        if (SkyItems.catalog?.idOf(name) == null) return null
        return Goal(name, count.replace(",", "").toLongOrNull() ?: return null)
    }

    private fun icon(name: String) = SkyItems.catalog?.let { it.idOf(name) ?: it.npc(name) }?.let(SkyItems::stack)

    private fun slot(cell: Cell?, x: Int, y: Int, slot: Int = SLOT) = Item(
        x,
        y,
        letter.toFloat(),
        stack = cell?.let(::stack) ?: ItemStack.EMPTY,
        link = cell?.name,
        slot = slot,
    )

    /** The item of the game, or the picture and the text that the wiki has. */
    private fun stack(cell: Cell): ItemStack {
        val catalog = SkyItems.catalog
        if (catalog?.idOf(cell.name) != null || cell.picture == null) return SkyItems.named(cell.name, cell.count)
        val vanilla = Identifier
            .tryParse(cell.picture.lowercase().replace(' ', '_'))
            ?.let { BuiltInRegistries.ITEM.getOptional(it).orElse(null) }
        val stack = when {
            vanilla != null -> ItemStack(vanilla)
            catalog?.idOf(cell.picture) != null -> SkyItems.named(cell.picture, 1).copy()
            else -> return SkyItems.named(cell.name, cell.count)
        }
        stack.count = cell.count.coerceIn(1, 99)

        fun line(text: String) = Theme.paint(text).copy().withStyle { it.withItalic(false) }
        stack.set(DataComponents.CUSTOM_NAME, line(cell.name))
        stack.set(DataComponents.LORE, ItemLore(cell.lore.map(::line)))
        return stack
    }

    /** Says how long the longest line is. Behind the last letter is a free pixel, which needs no room. */
    private fun write(text: Component, indent: Int = 0, isRight: Boolean = false, keep: Int = 0): Int {
        var long = 0
        val room = maxOf(LETTER, (width - indent - keep) / letter + 1)
        font.split(text, room).forEachIndexed { i, line ->
            if (i > 0) height += sizes.near
            val seen = (font.width(line) - 1) * letter
            val x = if (isRight) width - seen else indent
            put(listOf(Item(x, height, letter.toFloat(), line)), height + sizes.row, indent + seen)
            long = maxOf(long, seen)
        }
        return long
    }

    /** The name of the page goes along as the insertion of the text, which the game keeps through the line breaks. */
    private fun paint(spans: List<Span>): Component = Component.empty().also { out ->
        for (span in spans) {
            val text = Component.empty().append(Theme.paint("§${span.color}${span.text}"))
            out.append(if (span.link == null) text else text.withStyle { it.withInsertion(span.link) })
        }
    }

    /** The link at [x] in the line. */
    fun link(line: FormattedCharSequence, x: Int): Link? {
        var at = 0
        var start = 0
        var name: String? = null
        var found: Link? = null
        line.accept { _, style: Style, sign ->
            if (style.insertion != name) {
                start = at
                name = style.insertion
            }
            at += font.width(Component.literal(Character.toString(sign)).withStyle(style))
            if (x in start until at) found = name?.let { Link(it, start, at) }
            // The rest of the link still belongs to it.
            found == null || style.insertion == found?.name
        }
        return found
    }

    companion object {
        /** What you see of a letter that goes below its line. */
        const val LETTER = 8
        private const val INDENT = 10

        /** How long the line before a row of a list is. */
        private const val DOT = 3

        /** A picture may stand out of its slot a little, as those of Hypixel do. */
        const val SLOT = 20
        private const val RESULT = 26
        private const val ARROW = 12

        /** The least room for the list beside a recipe. */
        private const val LEAST = 110

        /** An item of the game, and the button with a + or a -. */
        const val SIDE = 16f
        const val PLUS = 11

        /** `SWEEP_BOOSTER_UNCOMMON`, and nothing that a person would write. */
        private val ID = Regex("[A-Z0-9]+(?:[_:;][A-Z0-9]+)+")
        private val COUNTED = Regex("""([\d,]+)x? (.+)""")
    }
}
