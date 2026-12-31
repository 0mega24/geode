package dev.omega24.geode.module.recipes

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.MissingIngredients
import dev.omega24.geode.data.Need
import dev.omega24.geode.data.Recipe
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.RecipePageOpener
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.OriginalButton
import net.minecraft.client.gui.screens.Screen
import kotlin.math.max

/**
 * What a craft takes: how many you have, where they are, and what the missing ones are made of. As the "Craft helper"
 * of the look board. Supercraft itself stays Hypixel's; the button opens its menu.
 */
class CraftScreen(
    private val catalog: Catalog,
    private val id: String,
    private var amount: Long,
    private val parent: Screen?,
) : CanvasScreen("Craft helper"),
    CoversHud,
    StandsFor {
    override val command = "/craft"
    override val spare get() = OriginalButton.beside(left, top)

    private class Line(val need: Need, val depth: Int, val name: String, val places: List<Owned.HeldAt>) {
        val picture = ItemPicture()
        val stack = SkyItems.stack(need.id)
        val chest = places.firstOrNull { it.isChest }

        /** Without the chests and bags it would not be enough. */
        val needsFetch = need.missing == 0L && places.any { !it.isAtHand } &&
            places.filter { it.isAtHand }.sumOf { it.count } < need.wanted
        val where = places
            .sortedByDescending { needsFetch && !it.isAtHand }
            .joinToString("  ") { "${it.shelf?.at?.run { "Chest $x $y $z" } ?: it.name}: ${"%,d".format(it.count)}" }
    }

    private val crafts = MissingIngredients(catalog, Owned::count)
    private val near = MissingIngredients(catalog) { id -> Owned.places(id).filter { it.isAtHand }.sumOf { it.count } }
    private val isForge = crafts.recipe(id)?.kind == Recipe.RecipeKind.FORGE
    private val shown = Theme.paint(catalog.items[id]?.name ?: id)
    private val head = ItemPicture()
    private val scope = Scope("craft") { log.error("The craft helper did not hear about new items", it) }

    /** Lines, and between them the headings of parts that have to be made first. */
    private var rows = emptyList<Any>()
    private var notes = emptyList<Pair<String, Int>>()
    private var most = 0L

    /** What the forge takes. */
    private var coins = 0L
    private var needsHome = false
    private var scroll = 0
    private var ticks = 0

    override fun init() {
        super.init()
        Goals.looked = Goal(SkyItems.name(id), amount)
        scope.stop()
        with(scope) { StorageContents.changed.listen { read() } }
        read()
    }

    override fun removed() {
        scope.stop()
        super.removed()
    }

    override fun tick() {
        // What you carry changes without a word.
        if (++ticks % 20 == 0) read()
    }

    private fun read() {
        val plan = crafts.plan(id, amount)
        rows = buildList { add(plan.parts, 0) }
        coins = plan.coins
        most = near.most(id)
        val all = crafts.most(id)
        val fetch = rows.filterIsInstance<Line>().filter { it.needsFetch }
        needsHome = fetch.any { it.chest != null } && Boards.place.area != StorageContents.ISLAND
        val taken = Goals.all.filter { goal ->
            val used = plan.parts.firstOrNull { it.id == Goals.id(goal) } ?: return@filter false
            used.have - used.wanted < goal.amount
        }
        notes = buildList {
            add("${if (isForge) "The forge" else "Supercraft"} can finish ${"%,d".format(most)} now." to Theme.text)
            if (all > most) {
                add("With what is in your chests and bags it can finish ${"%,d".format(all)}." to Theme.title)
            } else if (fetch.isNotEmpty()) {
                val from = fetch
                    .flatMap { it.places }
                    .filterNot { it.isAtHand }
                    .map { it.name }
                    .distinct()
                add("Fetch ${fetch.joinToString { it.name }} first, from: ${from.joinToString()}." to Theme.title)
            }
            if (taken.isEmpty()) {
                add("Nothing here is needed for a goal of yours." to Theme.quiet)
            } else {
                add("This takes from your goal: ${taken.joinToString()}" to Theme.red)
            }
        }
        place()
    }

    private fun MutableList<Any>.add(needs: List<Need>, depth: Int) {
        for (need in needs) {
            add(Line(need, depth, SkyItems.name(need.id), Owned.places(need.id)))
            if (need.parts.isEmpty()) continue
            add(Heading("For ${"%,d".format(need.missing)} more ${SkyItems.name(need.id)}", depth + 1))
            add(need.parts, depth + 1)
        }
    }

    private class Heading(val text: String, val depth: Int)

    private fun heightOf(row: Any) = if (row is Line) ROW + GAP else HEADING

    private val left get() = (width - WIDTH) / 2
    private val rowsHeight get() = rows.sumOf(::heightOf)

    /** The part of the window that the rows may take. */
    private val room get() = minOf(rowsHeight, height - 2 * EDGE - HEAD - FOOT - STRIP)
    private val panelHeight get() = HEAD + room + FOOT
    private val top get() = (height - STRIP - panelHeight) / 2

    private fun place() {
        scroll = scroll.coerceIn(0, max(0, rowsHeight - room))
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        scroll -= (amount * (ROW + GAP)).toInt()
        place()
        return true
    }

    override fun onClose() = minecraft.gui.setScreen(parent)

    private fun change(new: Long) {
        amount = new.coerceIn(1, MOST)
        Goals.looked = Goal(SkyItems.name(id), amount)
        read()
    }

    override fun Canvas.draw() {
        at(left.toFloat(), top.toFloat()) { tile(WIDTH, panelHeight, Theme.panel) }
        at(left + 6f, top + 6f, 1.5f) { head.draw(graphics, SkyItems.stack(id), 0, 0) }
        text(shown, left + 35, top + 10)
        val what = "${if (isForge) "Forge" else "Craft"} ${"%,d".format(amount)}" + if (coins > 0) " for " else ""
        text(what, left + 35, top + 21, Theme.quiet)
        if (coins > 0) {
            val purse = ScreenTextReader.purse?.let(::readNumber)
            val color = if (purse != null && purse < coins) Theme.red else Theme.coins
            text("${short(coins.toDouble())} coins", left + 35 + font.width(what), top + 21, color)
        }
        val right = left + WIDTH - 7
        val number = "%,d".format(amount)
        val numberWidth = max(20, font.width(number) + 8)
        button("Most I can: ${"%,d".format(most)}", right - 84, top + 10, 84, 17) { change(most) }
        button("+", right - 107, top + 10, 17, 17) { change(amount + 1) }
        text(number, right - 107 - (numberWidth + font.width(number)) / 2, top + 15)
        button("-", right - 107 - numberWidth - 17, top + 10, 17, 17) { change(amount - 1) }

        val first = top + HEAD
        graphics.enableScissor(left, first, left + WIDTH, first + room)
        var y = first - scroll
        for (row in rows) {
            val isSeen = y + heightOf(row) > first && y < first + room
            if (isSeen && row is Line) line(row, y, first)
            if (isSeen && row is Heading) text(row.text, left + 7 + row.depth * INDENT, y + 3, Theme.title)
            y += heightOf(row)
        }
        graphics.disableScissor()

        y = first + room + 5
        for ((note, color) in notes) {
            text(font.plainSubstrByWidth(note, WIDTH - 20), left + 9, y, color)
            y += 10
        }
        buttons(top + panelHeight - 25)
    }

    private fun Canvas.line(line: Line, y: Int, first: Int) {
        val need = line.need
        val x = left + 7 + line.depth * INDENT
        val right = left + WIDTH - 7
        spot(x, y, right - x, ROW, Theme.slot)
        line.picture.draw(graphics, line.stack, x + 5, y + 3)
        text(font.plainSubstrByWidth(line.name, COUNT - 30), x + 26, y + 7)
        val color = if (need.missing > 0) {
            Theme.red
        } else if (line.needsFetch) {
            Theme.coins
        } else {
            Theme.green
        }
        text("${short(need.have.toDouble())} / ${short(need.wanted.toDouble())}", x + COUNT, y + 7, color)
        text(font.plainSubstrByWidth(line.where, right - x - WHERE - ACTION - 8), x + WHERE, y + 7, Theme.quiet)
        if (mouseY in first until first + room && over(x, y, COUNT, ROW)) {
            graphics.setTooltipForNextFrame(font, line.stack, mouseX, mouseY)
        }
        val chest = line.chest?.shelf?.at
        val at = right - ACTION - 2
        // Behind the edge of the list nothing can be clicked.
        val isWhole = y >= first && y + ROW <= first + room
        when {
            need.missing > 0 && need.parts.isNotEmpty() && isWhole -> {
                button("Craft ${short(need.missing.toDouble())} more", at, y + 2, ACTION, ROW - 4) {
                    minecraft.gui.setScreen(CraftScreen(catalog, need.id, need.missing, this@CraftScreen))
                }
            }

            line.needsFetch && chest != null && isWhole -> {
                button("Mark the chest", at, y + 2, ACTION, ROW - 4) {
                    Waypoints.mark("Chest", chest, StorageContents.ISLAND)
                    minecraft.gui.setScreen(null)
                }
            }

            need.missing > 0 -> {
                text("${short(need.missing.toDouble())} missing", at + 2, y + 7, Theme.red)
            }

            else -> {
                text("enough", at + 2, y + 7, Theme.green)
            }
        }
    }

    private fun Canvas.buttons(y: Int) {
        val all = buildList<Triple<String, Boolean, () -> Unit>> {
            if (!isForge) {
                add(Triple("Supercraft", most > 0) { RecipePageOpener.open(id) })
            }
            if (RecipePageOpener.hasButtons) add(Triple("Recipe book", false) { RecipePageOpener.openBook() })
            if (needsHome) add(Triple("Warp home for the chest", false) { Chats.send("/is") })
            val isGoal = Goals.all.any { it.item == SkyItems.name(id) }
            add(
                Triple(if (isGoal) "Is one of your goals" else "Add to my goals", false) {
                    if (!isGoal) Goals.add(Goal(SkyItems.name(id), amount))
                },
            )
        }
        val wide = (WIDTH - 14 - (all.size - 1) * 4) / all.size
        all.forEachIndexed { i, (text, isMain, click) ->
            button(text, left + 7 + i * (wide + 4), y, wide, 18, isMain, click)
        }
    }

    private companion object {
        const val WIDTH = 480
        const val EDGE = 6
        const val STRIP = 14
        const val HEAD = 36
        const val FOOT = 66
        const val ROW = 22
        const val GAP = 3
        const val HEADING = 14
        const val INDENT = 20
        const val COUNT = 158
        const val WHERE = 220
        const val ACTION = 88
        const val MOST = 100_000L
    }
}
