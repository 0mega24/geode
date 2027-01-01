package dev.omega24.geode.module.wiki

import dev.omega24.geode.core.grouped
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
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

/** One thing in a column, [y] from its top. */
internal data class Item(
    val x: Int,
    val y: Int,
    val text: FormattedCharSequence? = null,
    val stack: ItemStack? = null,
    val link: String? = null,
    /** A picture before a text; without it the item has a slot of its own. */
    val isIcon: Boolean = false,
    val box: Box? = null,
    /** What a click copies. */
    val copy: String? = null,
    val goal: Goal? = null,
    val scale: Float = 1f,
    /** How wide the ground of an item is. */
    val slot: Int = WikiColumn.SLOT,
)

internal data class Box(val width: Int, val height: Int, val color: Int)

/** A part of a line that opens the page [name]. */
internal class Link(val name: String, val start: Int, val end: Int)

/** Where each word, picture and slot of the wiki stands below each other, [width] wide. */
internal class WikiColumn(val font: Font, val guiScale: Int, val width: Int, private val isField: Boolean = false) {
    val items = mutableListOf<Item>()
    var height = 0

    /** How far to the right the text goes. */
    var used = 0

    fun add(block: Block) = when (block) {
        is Block.Heading -> heading(block)
        is Block.Text -> words(block)
        is Block.Fact -> fact(block)
        is Block.Grid -> recipe(block)
        is Block.Menu -> menu(block)
        is Block.Table -> table(block)
    }

    private fun heading(block: Block.Heading) {
        height += if (block.level <= 2) 8 else 4
        write(Theme.paint("§e${block.text}"))
        if (block.level <= 2) {
            items += Item(0, height, box = Box(width, 1, Theme.cardEdge))
            height += 4
        }
    }

    private fun words(block: Block.Text) {
        var indent = block.depth * INDENT
        val icon = block.icon?.let(::icon)
        if (icon != null) height += 2
        if (block.depth > 0) items += Item(indent - 8, height, Theme.paint("§7-").visualOrderText)
        if (icon != null) {
            items += Item(indent, height - 2, stack = icon, link = block.icon, isIcon = true)
            indent += ICON + 2
        }
        val goal = goal(block)
        val last = write(paint(block.spans), indent, keep = if (goal == null) 0 else PLUS + 4)
        if (goal != null) {
            val end = last + indent + 4
            items += Item(end, height - LINE - 1, goal = goal)
            used = maxOf(used, end + PLUS)
        }
        height += if (icon != null) {
            2
        } else if (block.depth > 0) {
            1
        } else {
            4
        }
    }

    private fun fact(block: Block.Fact) {
        val whole = block.value.joinToString("") { it.text }
        if (ID.matches(whole)) return id(block.name, whole)
        val value = paint(block.value)
        val room = width - font.width(block.name) - 6
        if (block.name.isNotEmpty()) items += Item(0, height, Theme.paint("§f${block.name}").visualOrderText)
        // Beside its name when it fits there, else below it.
        if (font.width(value) > room && block.name.isNotEmpty()) height += LINE
        write(value, isRight = block.name.isNotEmpty())
    }

    /** The grid, an arrow and what comes out; beside it what all of it takes. */
    private fun recipe(grid: Block.Grid) {
        val top = height
        grid.rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, cell -> put(cell, x * PITCH, top + y * PITCH) }
        }
        val size = grid.rows.maxOf { it.size } * PITCH
        val tall = grid.rows.size * PITCH - 1
        val middle = top + tall / 2
        items += Item(size + 5, middle - 1, box = Box(8, 2, Theme.quiet))
        for (i in 0 until 4) items += Item(size + 13 + i, middle - 4 + i, box = Box(1, 8 - 2 * i, Theme.quiet))
        put(grid.result, size + 22, middle - RESULT / 2, RESULT)
        used = maxOf(used, size + 22 + RESULT)
        height += tall + 6
        // The tables of the wiki say it in the field before the grid.
        if (isField) return
        val parts = grid.rows.flatten().filterNotNull().groupBy { it.name }.map { (name, all) ->
            val count = Span("${grouped(all.sumOf { it.count })} ", 'a')
            Block.Text(listOf(count, Span(name, 'b', name)), icon = name)
        }
        val left = size + 22 + RESULT + 12
        val isBeside = width - left >= LEAST
        val list = WikiColumn(font, guiScale, if (isBeside) width - left else width).apply { parts.forEach { add(it) } }
        val from = if (isBeside) top + maxOf(0, (tall - list.height) / 2) else height
        list.items.mapTo(items) { it.copy(x = it.x + if (isBeside) left else 0, y = it.y + from) }
        used = maxOf(used, list.used + if (isBeside) left else 0)
        height = maxOf(height, from + list.height + 4)
    }

    /** A menu without its empty rows and columns, and with the pictures and texts that the wiki has for it. */
    private fun menu(menu: Block.Menu) {
        val rows = menu.rows.indices.filter { y -> menu.rows[y].any { it != null } }
        val columns = (0 until menu.rows.maxOf { it.size }).filter { x -> menu.rows.any { it.getOrNull(x) != null } }
        for (y in rows.first()..rows.last()) {
            for (x in columns.first()..columns.last()) {
                val cell = menu.rows[y].getOrNull(x) ?: continue
                put(cell, (x - columns.first()) * PITCH, height + (y - rows.first()) * PITCH)
            }
        }
        used = maxOf(used, (columns.last() - columns.first() + 1) * PITCH)
        height += (rows.last() - rows.first() + 1) * PITCH + 5
    }

    /** A name that only the game reads: on one line however long it is, and a click copies it. */
    private fun id(name: String, id: String) {
        items += Item(0, height, Theme.paint("§f$name").visualOrderText)
        val text = Component.literal(id)
        val length = font.width(text)
        if (length > width - font.width(name) - 6) height += LINE
        val scale = minOf(1f, width.toFloat() / length)
        items +=
            Item(width - (length * scale).toInt(), height, text.visualOrderText, copy = id, scale = scale)
        height += LINE
    }

    /** `128 Enchanted Titanium` can become your goal with one click. */
    private fun goal(text: Block.Text): Goal? {
        val (count, name) = COUNTED.matchEntire(text.spans.joinToString("") { it.text })?.destructured ?: return null
        if (SkyItems.catalog?.idOf(name) == null) return null
        return Goal(name, count.replace(",", "").toLongOrNull() ?: return null)
    }

    private fun icon(name: String) = SkyItems.catalog?.let { it.idOf(name) ?: it.npc(name) }?.let(SkyItems::stack)

    private fun put(cell: Cell?, x: Int, y: Int, slot: Int = SLOT) {
        items += Item(x, y, stack = cell?.let(::stack) ?: ItemStack.EMPTY, link = cell?.name, slot = slot)
    }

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

    /** Says how long the last line is. */
    private fun write(text: Component, indent: Int = 0, isRight: Boolean = false, keep: Int = 0): Int {
        var long = 0
        for (line in font.split(text, maxOf(LINE, width - indent - keep))) {
            long = font.width(line)
            items += Item(if (isRight) width - long else indent, height, line)
            used = maxOf(used, indent + long)
            height += LINE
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

    /** The link at a place in the column, counted from where it starts. */
    fun linkAt(x: Int, y: Int): String? = items.firstNotNullOfOrNull { item ->
        val top = item.y
        when {
            item.stack != null -> {
                val size = ((if (item.isIcon) ICON else item.slot) * item.scale).toInt()
                item.link?.takeIf { x in item.x until item.x + size && y in top until top + size }
            }

            item.text != null && y in top until top + (LINE * item.scale).toInt() -> {
                link(item.text, ((x - item.x) / item.scale).toInt())?.name
            }

            else -> {
                null
            }
        }
    }

    companion object {
        const val LINE = 10
        private const val INDENT = 10

        /** A picture may stand out of its slot a little, as those of Hypixel do. */
        const val SLOT = 20
        private const val PITCH = 21
        private const val RESULT = 26

        /** The least room for the list beside a recipe. */
        private const val LEAST = 110
        const val ICON = 12
        const val PLUS = 11

        /** `SWEEP_BOOSTER_UNCOMMON`, and nothing that a person would write. */
        private val ID = Regex("[A-Z0-9]+(?:[_:;][A-Z0-9]+)+")
        private val COUNTED = Regex("""([\d,]+)x? (.+)""")
    }
}
