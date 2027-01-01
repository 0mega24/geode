package dev.omega24.geode.module.wiki

import com.mojang.blaze3d.Blaze3D
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.RecipePageOpener
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.SideCard
import dev.omega24.geode.ui.components.Sides
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.picture
import dev.omega24.geode.ui.components.plate
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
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
    private val drawing = WikiDrawing(goals, ::open)
    private var found = emptyList<Pair<String, ItemStack>>()
    private val history = ArrayDeque<String>()
    private val search = EditBox(Minecraft.getInstance().font, 0, 0, LIST, 9, Component.literal("Search")).apply {
        setBordered(false)
        setResponder { typed ->
            found = if (typed.isBlank()) emptyList() else Wiki.guess(typed.trim(), GUESSES)
            card.renew()
        }
    }
    private val card: MenuPage = MenuPage(
        widths = TEXT..TEXT,
        sides = Sides(
            SideCard(LIST..LIST, StillParts(top = { field(search, "Search the wiki") }), isFull = true) { list() },
            SideCard(FACTS..FACTS, StillParts(::top, ::foot), isFull = true) { blocks(page?.facts.orEmpty()) },
        ),
        still = StillParts(
            top = { headline("§f${page?.title ?: wanted}") },
            foot = { rows(SOURCE.map { row("§7$it", isSmall = true) }) },
        ),
        fit = PageFit(isFull = true),
    ) { if (page == null) text("§7$message") else blocks(page?.body.orEmpty()) }

    override fun init() {
        if (page == null) load(wanted)
    }

    override fun onClose() = minecraft.gui.setScreen(parent)

    private fun open(name: String) {
        page?.let { history.addLast(it.title) }
        load(name)
    }

    private fun load(name: String) {
        wanted = name
        show(null, "Looking for $name..")
        Wiki.find(name).whenCompleteAsync({ found: WikiPage?, error: Throwable? ->
            // Another page may be wanted by now.
            if (wanted != name) return@whenCompleteAsync
            if (error != null) log.warn("No wiki page for {}: {}", name, error.toString())
            if (found != null) Wiki.opened(found.title)
            show(found, "The wiki has nothing about $name, or does not answer")
        }, minecraft)
    }

    private fun show(new: WikiPage?, otherwise: String) {
        page = new
        message = otherwise
        goals.read()
        picture = new?.let { SkyItems.catalog?.idOf(it.title) }?.let(SkyItems::stack) ?: ItemStack.EMPTY
        card.restart()
    }

    override fun Canvas.draw() = card.draw(this, this@WikiScreen)

    private fun StyledComponents.blocks(all: List<Block>) = with(drawing) { blocks(all) }

    /** What you search for, and below it what you read before. */
    private fun StyledComponents.list(): Box {
        val lately = Wiki.lately.filter { it != page?.title }.map { name ->
            plate(row("§7$name"), press = Press { open(name) }, around = Space.NEAR)
        }
        val new = found.map { (name, stack) -> line(stack, LineText(name), press = Press { open(name) }) }
        val parts = listOfNotNull(
            rows(new).takeIf { new.isNotEmpty() },
            list("Opened lately", lately).takeIf { lately.isNotEmpty() },
        )
        return if (parts.isEmpty()) text("§7Pages that you open stand here.") else groups(*parts.toTypedArray())
    }

    private fun top(pieces: StyledComponents) = with(pieces) {
        if (picture.isEmpty) headline("Facts") else centred(picture(picture))
    }

    /** What you can do with the thing. */
    private fun foot(pieces: StyledComponents): Box {
        val buttons = buildList {
            val recipe = SkyItems.showRecipe
            if (recipe != null && !picture.isEmpty) add("Show recipe" to { recipe(picture) })
            val id = SkyItems.id(picture)
            if (RecipePageOpener.makes(id)) add("Supercraft" to { RecipePageOpener.open(id) })
            if (RecipePageOpener.hasButtons) add("Recipe book" to RecipePageOpener::openBook)
            page?.takeIf { !picture.isEmpty }?.let {
                val goal = Goal(it.title, 1)
                val turn = {
                    goals.turn(goal)
                    card.renew()
                }
                add((if (goal in goals) "No longer my goal" else "Make it my goal") to turn)
            }
            add("Open in browser" to { Blaze3D.openUri(URI(Wiki.address(page?.title ?: wanted))) })
            if (history.isNotEmpty()) add("Back" to ::back)
        }
        return with(pieces) { centred(*buttons.map { (name, click) -> button(name, click = click) }.toTypedArray()) }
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

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = card.wheel(amount)

    private companion object {
        val SOURCE = listOf("Text: SkyBlock Wiki, CC BY-NC-SA.", "Press W on any item to open its page.")

        /** In pixels of the game. */
        const val TEXT = 350
        const val LIST = 140
        const val FACTS = 134
        const val GUESSES = 8
    }
}
