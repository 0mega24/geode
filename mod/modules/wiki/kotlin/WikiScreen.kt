package dev.omega24.geode.module.wiki

import com.mojang.blaze3d.Blaze3D
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.key
import dev.omega24.geode.ui.CanvasScreen
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import java.net.URI
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Reads the wiki inside the game, as on the look board: search at the left, the text in the middle and the facts
 * at the right. [parent] comes back after it.
 */
class WikiScreen(private var wanted: String, private val parent: Screen?) :
    CanvasScreen("Wiki"),
    CoversHud {
    /** One thing in a column, [y] from its top. */
    private data class Item(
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
    )

    private data class Box(val width: Int, val height: Int, val color: Int)

    private class Column(val width: Int) {
        val items = mutableListOf<Item>()
        var height = 0

        /** How far to the right the text goes. */
        var used = 0
    }

    private var page: WikiPage? = null
    private var picture = ItemStack.EMPTY
    private var message = ""
    private var goals = emptySet<String>()
    private var copied = ""
    private var text = Column(0)
    private var facts = Column(0)
    private var scroll = 0
    private var factsScroll = 0
    private var found = emptyList<Pair<String, ItemStack>>()
    private val history = ArrayDeque<String>()
    private lateinit var search: EditBox

    private val panelWidth get() = minOf(width - 2 * EDGE, WIDEST)
    private val panelX get() = (width - panelWidth) / 2
    private val bottom get() = height - EDGE - 14
    private val textX get() = panelX + LIST + 2 * PAD
    private val factsX get() = panelX + panelWidth - FACTS - PAD

    override fun init() {
        val old = if (::search.isInitialized) search.value else ""
        search = EditBox(font, panelX + PAD, EDGE + PAD, LIST, 18, Component.literal("Search the wiki"))
        search.setHint(Component.literal("Search the wiki"))
        search.value = old
        search.setResponder { typed -> found = if (typed.isBlank()) emptyList() else Wiki.guess(typed.trim(), GUESSES) }
        addRenderableWidget(search)
        if (page == null) load(wanted) else layout()
    }

    override fun onClose() = minecraft.gui.setScreen(parent)

    private fun open(name: String) {
        page?.let { history.addLast(it.title) }
        load(name)
    }

    private fun load(name: String) {
        wanted = name
        page = null
        message = "Looking for $name.."
        Wiki.find(name).whenCompleteAsync({ found: WikiPage?, error: Throwable? ->
            // Another page may be wanted by now.
            if (wanted != name) return@whenCompleteAsync
            if (error != null) log.warn("No wiki page for {}: {}", name, error.toString())
            page = found
            message = "The wiki has nothing about $name, or does not answer"
            scroll = 0
            factsScroll = 0
            layout()
            if (found != null) Wiki.opened(found.title)
        }, minecraft)
    }

    private fun layout() {
        val page = page ?: return
        readGoals()
        picture = SkyItems.catalog?.idOf(page.title)?.let(SkyItems::stack) ?: ItemStack.EMPTY
        text = Column(factsX - PAD - textX)
        facts = Column(FACTS)
        page.facts.forEach { facts.add(it) }
        page.body.forEach { text.add(it) }
    }

    private fun Column.add(block: Block) {
        when (block) {
            is Block.Heading -> {
                height += if (block.level <= 2) 8 else 4
                write(Theme.paint("§e${block.text}"))
                if (block.level <= 2) {
                    items += Item(0, height, box = Box(width, 1, Theme.cardEdge))
                    height += 4
                }
            }

            is Block.Text -> {
                var indent = block.depth * INDENT
                val icon = block.icon?.let(::icon)
                if (icon != null) height += 2
                if (block.depth > 0) items += Item(indent - 8, height, Theme.paint("§7-").visualOrderText)
                if (icon != null) {
                    items += Item(indent, height - 2, stack = icon, link = block.icon, isIcon = true)
                    indent += ICON + 2
                }
                val goal = goal(block)
                write(paint(block.spans), indent, keep = if (goal == null) 0 else PLUS + 4)
                if (goal != null) {
                    val end = font.width(items.last().text!!) + indent + 4
                    items += Item(end, height - LINE - 1, goal = goal)
                    used = maxOf(used, end + PLUS)
                }
                height += if (icon != null) 2 else if (block.depth > 0) 1 else 4
            }

            is Block.Fact -> if (ID.matches(block.value.joinToString("") { it.text })) {
                id(block.name, block.value.joinToString("") { it.text })
            } else {
                val value = paint(block.value)
                val room = width - font.width(block.name) - 6
                if (block.name.isNotEmpty()) items += Item(0, height, Theme.paint("§f${block.name}").visualOrderText)
                // Beside its name when it fits there, else below it.
                if (font.width(value) > room && block.name.isNotEmpty()) height += LINE
                write(value, isRight = block.name.isNotEmpty())
            }

            is Block.Grid -> {
                block.rows.forEachIndexed { y, row ->
                    row.forEachIndexed { x, cell -> put(cell, x * SLOT, height + y * SLOT) }
                }
                val size = block.rows.maxOf { it.size } * SLOT
                val middle = height + (block.rows.size - 1) * SLOT / 2
                items += Item(size + 6, middle + 5, Theme.paint("§7>").visualOrderText)
                put(block.result, size + 18, middle)
                height += block.rows.size * SLOT + 5
                used = maxOf(used, size + 18 + SLOT)
            }

            is Block.Table -> {
                table(block)
            }
        }
    }

    /** A name that only the game reads: on one line however long it is, and a click copies it. */
    private fun Column.id(name: String, id: String) {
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

    private fun readGoals() {
        goals = Goals.all.mapTo(HashSet()) { it.item.lowercase() }
    }

    private fun isGoal(goal: Goal) = goal.item.lowercase() in goals

    /** The newest is the one that you work for now. */
    private fun turn(goal: Goal) {
        if (isGoal(goal)) {
            Goals.all.filter { it.item.equals(goal.item, ignoreCase = true) }.forEach(Goals::remove)
        } else {
            Goals.first(goal)
        }
        readGoals()
    }

    private class Place(val field: Field, val x: Int, val y: Int)

    /** Every field in the columns and rows that it takes, as a browser does it. */
    private fun places(table: Block.Table): List<Place> {
        val taken = HashSet<Pair<Int, Int>>()
        return table.rows.flatMapIndexed { y, row ->
            var x = 0
            row.map { field ->
                while (x to y in taken) x++
                for (right in 0 until field.across) for (low in 0 until field.down) taken += x + right to y + low
                Place(field, x, y).also { x += field.across }
            }
        }
    }

    private fun content(field: Field, width: Int) = Column(width).apply {
        field.blocks.forEach { add(it) }
        // The last text needs no room to the next one.
        height = maxOf(LINE, height - 3)
    }

    private fun Column.table(table: Block.Table) {
        val places = places(table)
        val wish = IntArray(places.maxOf { it.x + it.field.across })
        for (place in places.sortedBy { it.field.across }) {
            val columns = place.x until place.x + place.field.across
            val more = content(place.field, WIDEST).used + 2 * IN - columns.sumOf { wish[it] }
            if (more > 0) wish[columns.last] += more
        }
        // Smaller letters before broken lines, in whole pixels of the screen.
        val gui = minecraft.window.guiScale
        val steps = (gui downTo ceil(gui * SMALLEST).toInt()).map { it / gui.toFloat() }
        val scale = steps.firstOrNull { wish.sum() * it <= width } ?: steps.last()
        val wide = share(wish, (width / scale).toInt())
        val left = wide.runningFold(0, Int::plus)
        val cells = places.map { it to content(it.field, left[it.x + it.field.across] - left[it.x] - 2 * IN) }
        val high = IntArray(places.maxOf { it.y + it.field.down }) { LINE }
        for ((place, content) in cells.sortedBy { it.first.field.down }) {
            val rows = place.y until place.y + place.field.down
            val more = content.height + 2 * IN - rows.sumOf { high[it] }
            if (more > 0) high[rows.last] += more
        }
        val top = high.runningFold(0, Int::plus)

        fun at(length: Int) = (length * scale).roundToInt()
        height += 2
        for ((place, content) in cells) {
            val (x, y) = left[place.x] to top[place.y]
            val boxWidth = at(left[place.x + place.field.across]) - at(x)
            val boxHeight = at(top[place.y + place.field.down]) - at(y)

            fun box(right: Int, low: Int, width: Int, height: Int, color: Int) {
                items += Item(at(x) + right, this.height + at(y) + low, box = Box(width, height, color))
            }
            if (place.field.isHead) box(0, 0, boxWidth, boxHeight, Theme.selected)
            // Each field has the line at its right and below it; the first ones close the frame.
            box(0, boxHeight, boxWidth + 1, 1, Theme.cardEdge)
            box(boxWidth, 0, 1, boxHeight, Theme.cardEdge)
            if (y == 0) box(0, 0, boxWidth, 1, Theme.cardEdge)
            if (x == 0) box(0, 0, 1, boxHeight, Theme.cardEdge)
            for (item in content.items) {
                items += item.copy(
                    x = at(x + IN + item.x),
                    y = height + at(y + IN + item.y),
                    scale = scale * item.scale,
                    box = item.box?.let { it.copy(width = at(it.width)) },
                )
            }
        }
        used = maxOf(used, at(left.last()))
        height += at(top.last()) + 7
    }

    /** Narrow columns keep what they want; the wide ones share the rest. */
    private fun share(wish: IntArray, room: Int): IntArray {
        val wide = wish.copyOf()
        var left = room
        wish.indices.sortedBy { wish[it] }.forEachIndexed { i, column ->
            wide[column] = minOf(wish[column], left / (wish.size - i)).coerceAtLeast(2 * IN + LINE)
            left -= wide[column]
        }
        return wide
    }

    private fun Column.put(cell: Cell?, x: Int, y: Int) {
        items +=
            Item(x, y, stack = cell?.let { SkyItems.named(it.name, it.count) } ?: ItemStack.EMPTY, link = cell?.name)
    }

    private fun Column.write(text: Component, indent: Int = 0, isRight: Boolean = false, keep: Int = 0) {
        for (line in font.split(text, maxOf(LINE, width - indent - keep))) {
            items += Item(if (isRight) width - font.width(line) else indent, height, line)
            used = maxOf(used, indent + font.width(line))
            height += LINE
        }
    }

    /** The name of the page goes along as the insertion of the text, which the game keeps through the line breaks. */
    private fun paint(spans: List<Span>): Component = Component.empty().also { out ->
        for (span in spans) {
            val text = Component.empty().append(Theme.paint("§${span.color}${span.text}"))
            out.append(if (span.link == null) text else text.withStyle { it.withInsertion(span.link) })
        }
    }

    override fun Canvas.draw() {
        at(panelX.toFloat(), EDGE.toFloat()) { tile(panelWidth, height - 2 * EDGE, Theme.panel) }
        list()
        text(
            "Text: SkyBlock Wiki, CC BY-NC-SA. Press W on any item to open its page.",
            panelX + PAD,
            bottom + 2,
            Theme.quiet,
        )
        val page = page
        if (page == null) {
            text(message, textX, EDGE + PAD + 4, Theme.quiet)
            return
        }
        val size = minOf(2f, this@WikiScreen.text.width.toFloat() / font.width(page.title))
        at(textX.toFloat(), EDGE + PAD.toFloat(), size) { text(page.title, 0, 0) }
        scroll =
            scroll.coerceIn(0, (this@WikiScreen.text.height - (bottom - TOP)).coerceAtLeast(0))
        graphics.enableScissor(textX - 2, TOP, factsX - 4, bottom - 2)
        draw(this@WikiScreen.text, textX, TOP - scroll)
        graphics.disableScissor()
        side()
    }

    /** What you search for, and below it what you read before. */
    private fun Canvas.list() {
        var y = EDGE + PAD + 22
        for ((name, stack) in found) {
            row(name, panelX + PAD, y, LIST, 17, stack)
            y += 17
        }
        val lately = Wiki.lately
        if (lately.isEmpty()) return
        y += 4
        text("Opened lately", panelX + PAD, y, Theme.title)
        y += 11
        for (name in lately) {
            row(name, panelX + PAD, y, LIST, 12)
            y += 12
        }
    }

    private fun Canvas.row(
        name: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        stack: ItemStack? = null,
    ) {
        spot(x, y, width, height) { open(name) }
        val isOver = over(x, y, width, height)
        val isOpen = name == page?.title
        if (isOver || isOpen) spot(x, y, width, height, Theme.selected)
        stack?.let { graphics.item(it, x + 3, y) }
        val left = if (stack == null) 3 else 22
        val color = if (isOpen) {
            Theme.title
        } else if (isOver || stack != null) {
            Theme.text
        } else {
            Theme.quiet
        }
        text(font.plainSubstrByWidth(name, width - left - 2), x + left, y + (height - 8) / 2, color)
    }

    /** The picture, the facts and what you can do with the thing. */
    private fun Canvas.side() {
        var top = EDGE + PAD
        if (!picture.isEmpty) {
            at(factsX + (FACTS - 40) / 2f, top.toFloat(), 2.5f) { graphics.item(picture, 0, 0) }
            top += 46
        }
        val buttons = buildList {
            val recipe = SkyItems.showRecipe
            if (recipe != null && !picture.isEmpty) add("Show recipe" to { recipe(picture) })
            page?.takeIf { !picture.isEmpty }?.let {
                val goal = Goal(it.title, 1)
                add((if (isGoal(goal)) "No longer my goal" else "Make it my goal") to { turn(goal) })
            }
            add("Open in browser" to { Blaze3D.openUri(URI(Wiki.address(page?.title ?: wanted))) })
            if (history.isNotEmpty()) add("Back" to ::back)
        }
        val end = bottom - buttons.size * 17 - 4
        graphics.enableScissor(factsX, top, factsX + FACTS, end)
        factsScroll = factsScroll.coerceIn(0, (facts.height - (end - top)).coerceAtLeast(0))
        draw(facts, factsX, top - factsScroll)
        graphics.disableScissor()
        buttons.forEachIndexed { i, (name, click) ->
            button(name, factsX, end + 4 + i * 17, FACTS, 14, click = click)
        }
    }

    private fun Canvas.draw(column: Column, x: Int, top: Int) {
        for (item in column.items) {
            val y = top + item.y
            if (y > bottom || y + maxOf(SLOT, item.box?.height ?: 0) < 0) continue
            item.box?.let { fill(x + item.x, y, it.width, it.height, it.color) }
            item.goal?.let { plus(it, x + item.x, y, item.scale) }
            item.stack?.takeIf { item.isIcon }?.let {
                val size = (ICON * item.scale).toInt()
                at((x + item.x).toFloat(), y.toFloat(), item.scale * ICON / 16) { graphics.item(it, 0, 0) }
                if (over(x + item.x, y, size, size) && y in TOP..bottom) {
                    graphics.setTooltipForNextFrame(font, it, mouseX, mouseY)
                }
            }
            item.stack?.takeIf { !item.isIcon }?.let {
                spot(x + item.x, y, 18, 16, Theme.selected)
                if (!it.isEmpty) {
                    graphics.item(it, x + item.x + 1, y)
                    graphics.itemDecorations(font, it, x + item.x + 1, y)
                    if (mouseX in x + item.x until x + item.x + 18 && mouseY in y until y + 16) {
                        graphics.setTooltipForNextFrame(font, it, mouseX, mouseY)
                    }
                }
            }
            val line = item.text ?: continue
            val isOver = mouseY in y until y + (LINE * item.scale).toInt() && mouseX >= x + item.x
            // A line under the link that the mouse points at.
            val link = if (isOver) link(line, ((mouseX - x - item.x) / item.scale).toInt()) else null
            at((x + item.x).toFloat(), y.toFloat(), item.scale) {
                text(line, 0, 0)
                link?.let { fill(it.start, 8, it.end - it.start, 1, Theme.aqua) }
            }
            item.copy?.let { copy(it, x, y, column.width, isOver) }
        }
    }

    private fun Canvas.copy(id: String, x: Int, y: Int, width: Int, isOver: Boolean) {
        spot(x, y - 1, width, LINE) {
            minecraft.keyboardHandler.clipboard = id
            copied = id
        }
        if (!isOver) return
        fill(x, y + 8, width, 1, Theme.aqua)
        val tip = if (copied == id) "Copied" else "Click: copy"
        graphics.setTooltipForNextFrame(font, Component.literal(tip), mouseX, mouseY)
    }

    /** Only where the column shows it: what was scrolled away takes no click. */
    private fun Canvas.plus(goal: Goal, x: Int, y: Int, scale: Float) {
        val size = (PLUS * scale).roundToInt()
        if (y < TOP || y + size > bottom) return
        val isOver = over(x, y, size, size)
        at(x.toFloat(), y.toFloat(), scale) {
            key(PLUS, PLUS, isOver || isGoal(goal))
            text(if (isGoal(goal)) "-" else "+", 3, 2, if (isOver) Theme.text else Theme.quiet)
        }
        spot(x, y, size, size) { turn(goal) }
        if (!isOver) return
        val tip = if (isGoal(goal)) "No longer my goal" else "Make it my goal: $goal"
        graphics.setTooltipForNextFrame(font, Component.literal(tip), mouseX, mouseY)
    }

    private class Link(val name: String, val start: Int, val end: Int)

    /** The link at [x] in the line. */
    private fun link(line: FormattedCharSequence, x: Int): Link? {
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
            if (name != null && x in start until at) found = Link(name!!, start, at)
            // The rest of the link still belongs to it.
            found == null || style.insertion == found.name
        }
        return found
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        if (super.mouseClicked(event, isDouble)) return true
        val x = event.x().toInt()
        val y = event.y().toInt()
        if (page == null || y < EDGE + PAD || y > bottom) return false
        val factsTop = EDGE + PAD + if (picture.isEmpty) 0 else 46
        val name =
            at(text, x - textX, y - TOP + scroll) ?: at(facts, x - factsX, y - factsTop + factsScroll) ?: return false
        open(name)
        return true
    }

    /** The link at a place in the column, counted from where it starts. */
    private fun at(column: Column, x: Int, y: Int): String? = column.items.firstNotNullOfOrNull { item ->
        val top = item.y
        when {
            item.stack != null -> {
                val size = if (item.isIcon) (ICON * item.scale).toInt() else 18
                item.link?.takeIf { x in item.x until item.x + size && y in top until top + minOf(size, 16) }
            }

            item.text != null && y in top until top + (LINE * item.scale).toInt() -> {
                link(item.text, ((x - item.x) / item.scale).toInt())?.name
            }

            else -> null
        }
    }

    private fun back() {
        history.removeLastOrNull()?.let(::load) ?: onClose()
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val key = InputConstants.getKey(event).name
        if (search.isFocused && key == "key.keyboard.enter" && search.value.isNotBlank()) {
            open(search.value.trim())
            search.value = ""
            return true
        }
        if (!search.isFocused && key == "key.keyboard.backspace") {
            back()
            return true
        }
        return super.keyPressed(event)
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        val by = (amount * 30).toInt()
        if (x >= factsX) factsScroll -= by else scroll -= by
        return true
    }

    private companion object {
        const val EDGE = 14
        const val WIDEST = 600
        const val PAD = 7
        const val LIST = 140
        const val FACTS = 120
        const val TOP = EDGE + PAD + 22
        const val LINE = 10
        const val INDENT = 10
        const val SLOT = 19
        const val GUESSES = 8

        /** The room between the lines of a table and what is in it. */
        const val IN = 3
        const val ICON = 12
        const val PLUS = 11
        const val SMALLEST = 0.6f

        /** `SWEEP_BOOSTER_UNCOMMON`, and nothing that a person would write. */
        val ID = Regex("[A-Z0-9]+(?:[_:;][A-Z0-9]+)+")
        val COUNTED = Regex("""([\d,]+)x? (.+)""")
    }
}
