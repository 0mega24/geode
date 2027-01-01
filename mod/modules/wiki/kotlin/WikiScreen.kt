package dev.omega24.geode.module.wiki

import com.mojang.blaze3d.Blaze3D
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.RecipePageOpener
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.CanvasScreen
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import java.net.URI

/**
 * Reads the wiki inside the game, as on the look board: search at the left, the text in the middle and the facts
 * at the right. [parent] comes back after it.
 */
class WikiScreen(private var wanted: String, private val parent: Screen?) :
    CanvasScreen("Wiki"),
    CoversHud {
    private var page: WikiPage? = null
    private var picture = ItemStack.EMPTY
    private var message = ""
    private val goals = WikiGoals()
    private val drawing = WikiDrawing(clicks, goals)
    private var text = column(0)
    private var facts = column(0)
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
        goals.read()
        picture = SkyItems.catalog?.idOf(page.title)?.let(SkyItems::stack) ?: ItemStack.EMPTY
        text = column(factsX - PAD - textX)
        facts = column(FACTS)
        page.facts.forEach { facts.add(it) }
        page.body.forEach { text.add(it) }
    }

    private fun column(width: Int) = WikiColumn(font, minecraft.window.guiScale, width)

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
        with(drawing) { column(this@WikiScreen.text, textX, TOP - scroll, TOP..bottom) }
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
            val id = SkyItems.id(picture)
            if (RecipePageOpener.makes(id)) add("Supercraft" to { RecipePageOpener.open(id) })
            if (RecipePageOpener.hasButtons) add("Recipe book" to RecipePageOpener::openBook)
            page?.takeIf { !picture.isEmpty }?.let {
                val goal = Goal(it.title, 1)
                add((if (goal in goals) "No longer my goal" else "Make it my goal") to { goals.turn(goal) })
            }
            add("Open in browser" to { Blaze3D.openUri(URI(Wiki.address(page?.title ?: wanted))) })
            if (history.isNotEmpty()) add("Back" to ::back)
        }
        val end = bottom - buttons.size * 17 - 4
        graphics.enableScissor(factsX, top, factsX + FACTS, end)
        factsScroll = factsScroll.coerceIn(0, (facts.height - (end - top)).coerceAtLeast(0))
        with(drawing) { column(facts, factsX, top - factsScroll, TOP..bottom) }
        graphics.disableScissor()
        buttons.forEachIndexed { i, (name, click) ->
            button(name, factsX, end + 4 + i * 17, FACTS, 14, click = click)
        }
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        if (super.mouseClicked(event, isDouble)) return true
        val x = event.x().toInt()
        val y = event.y().toInt()
        if (page == null || y < EDGE + PAD || y > bottom) return false
        val factsTop = EDGE + PAD + if (picture.isEmpty) 0 else 46
        val name =
            text.linkAt(x - textX, y - TOP + scroll) ?: facts.linkAt(x - factsX, y - factsTop + factsScroll)
                ?: return false
        open(name)
        return true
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
        const val GUESSES = 8
    }
}
