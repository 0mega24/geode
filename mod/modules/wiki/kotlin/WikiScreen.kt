package dev.omega24.geode.module.wiki

import com.mojang.blaze3d.Blaze3D
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Theme
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import java.net.URI

/**
 * Reads the wiki inside the game, as on the look board: search at the left, the text in the middle and the facts
 * at the right. [parent] comes back after it.
 */
class WikiScreen(private var wanted: String, private val parent: Screen?) :
    Screen(Component.literal("Wiki")),
    CoversHud {
    /** One thing in a column, [y] from its top. */
    private class Item(
        val x: Int,
        val y: Int,
        val text: FormattedCharSequence? = null,
        val stack: ItemStack? = null,
        val link: String? = null,
        val isLine: Boolean = false,
    )

    private class Column(val width: Int) {
        val items = mutableListOf<Item>()
        var height = 0
    }

    /** A button or a row of the list. Filled while drawing, so what you see is what you can click. */
    private class Spot(val x: Int, val y: Int, val width: Int, val height: Int, val click: () -> Unit) {
        fun has(mouseX: Int, mouseY: Int) = mouseX in x until x + width && mouseY in y until y + height
    }

    private var page: WikiPage? = null
    private var picture = ItemStack.EMPTY
    private var message = ""
    private var text = Column(0)
    private var facts = Column(0)
    private var scroll = 0
    private var factsScroll = 0
    private var found = emptyList<Pair<String, ItemStack>>()
    private val history = ArrayDeque<String>()
    private val spots = mutableListOf<Spot>()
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

    override fun isPauseScreen() = false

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
                    items += Item(0, height, isLine = true)
                    height += 4
                }
            }

            is Block.Text -> {
                val indent = block.depth * INDENT
                if (block.depth > 0) items += Item(indent - 8, height, Theme.paint("§7-").visualOrderText)
                write(paint(block.spans), indent)
                height += if (block.depth > 0) 1 else 4
            }

            is Block.Fact -> {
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
            }
        }
    }

    private fun Column.put(cell: Cell?, x: Int, y: Int) {
        items +=
            Item(x, y, stack = cell?.let { SkyItems.named(it.name, it.count) } ?: ItemStack.EMPTY, link = cell?.name)
    }

    private fun Column.write(text: Component, indent: Int = 0, isRight: Boolean = false) {
        for (line in font.split(text, width - indent)) {
            items += Item(if (isRight) width - font.width(line) else indent, height, line)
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

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        spots.clear()
        with(Canvas(graphics, font, minecraft.window.guiScale, 0f)) {
            at(panelX.toFloat(), EDGE.toFloat()) { tile(panelWidth, height - 2 * EDGE, Theme.panel) }
            list(mouseX, mouseY)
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
            draw(this@WikiScreen.text, textX, TOP - scroll, mouseX, mouseY)
            graphics.disableScissor()
            side(mouseX, mouseY)
        }
    }

    /** What you search for, and below it what you read before. */
    private fun Canvas.list(mouseX: Int, mouseY: Int) {
        var y = EDGE + PAD + 22
        for ((name, stack) in found) {
            row(name, panelX + PAD, y, LIST, 17, mouseX, mouseY, stack)
            y += 17
        }
        val lately = Wiki.lately
        if (lately.isEmpty()) return
        y += 4
        text("Opened lately", panelX + PAD, y, Theme.title)
        y += 11
        for (name in lately) {
            row(name, panelX + PAD, y, LIST, 12, mouseX, mouseY)
            y += 12
        }
    }

    private fun Canvas.row(
        name: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        mouseX: Int,
        mouseY: Int,
        stack: ItemStack? = null,
    ) {
        val spot = Spot(x, y, width, height) { open(name) }.also(spots::add)
        val isOver = spot.has(mouseX, mouseY)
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
    private fun Canvas.side(mouseX: Int, mouseY: Int) {
        var top = EDGE + PAD
        if (!picture.isEmpty) {
            at(factsX + (FACTS - 40) / 2f, top.toFloat(), 2.5f) { graphics.item(picture, 0, 0) }
            top += 46
        }
        val buttons = buildList {
            val recipe = SkyItems.showRecipe
            if (recipe != null && !picture.isEmpty) add("Show recipe" to { recipe(picture) })
            add("Open in browser" to { Blaze3D.openUri(URI(Wiki.address(page?.title ?: wanted))) })
            if (history.isNotEmpty()) add("Back" to ::back)
        }
        val end = bottom - buttons.size * 17 - 4
        graphics.enableScissor(factsX, top, factsX + FACTS, end)
        factsScroll = factsScroll.coerceIn(0, (facts.height - (end - top)).coerceAtLeast(0))
        draw(facts, factsX, top - factsScroll, mouseX, mouseY)
        graphics.disableScissor()
        buttons.forEachIndexed { i, (name, click) ->
            val spot = Spot(factsX, end + 4 + i * 17, FACTS, 14, click).also(spots::add)
            val isOver = spot.has(mouseX, mouseY)
            at(spot.x.toFloat(), spot.y.toFloat()) {
                tile(FACTS, 14, Theme.slot, if (isOver) Theme.selectedTop else Theme.cardEdge, cut = 1)
                text(name, (FACTS - font.width(name)) / 2, 3)
            }
        }
    }

    private fun Canvas.draw(column: Column, x: Int, top: Int, mouseX: Int, mouseY: Int) {
        for (item in column.items) {
            val y = top + item.y
            if (y > bottom || y < -SLOT) continue
            if (item.isLine) fill(x, y, column.width, 1, Theme.cardEdge)
            item.stack?.let {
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
            text(line, x + item.x, y)
            // A line under the link that the mouse points at.
            if (mouseY in y until y + LINE && mouseX >= x) {
                link(line, mouseX - x - item.x)?.let {
                    fill(x + item.x + it.start, y + 8, it.end - it.start, 1, Theme.aqua)
                }
            }
        }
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
        val spot = spots.lastOrNull { it.has(x, y) }
        if (spot != null) {
            spot.click()
            return true
        }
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
            item.stack != null -> item.link?.takeIf { x in item.x until item.x + 18 && y in top until top + 16 }
            item.text != null && y in top until top + LINE -> link(item.text, x - item.x)?.name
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
    }
}
