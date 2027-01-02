package dev.omega24.geode.module.recipes

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.grouped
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
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageFoot
import dev.omega24.geode.ui.components.Placed
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.bare
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.even
import dev.omega24.geode.ui.components.exact
import dev.omega24.geode.ui.components.gap
import dev.omega24.geode.ui.components.itemTip
import dev.omega24.geode.ui.components.picture
import dev.omega24.geode.ui.components.placed
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.told
import net.minecraft.client.gui.screens.Screen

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
    override val spare get() = page.spare

    /** One that is missing has below it the [parts] that it is made of. */
    private class Line(val need: Need, val parts: List<Line>) {
        val name = RomanLevels.inNumbers(SkyItems.name(need.id))
        val places = Owned.places(need.id)
        val all: List<Line> get() = listOf(this) + parts.flatMap { it.all }
        val stack = SkyItems.stack(need.id)
        val chest = places.firstOrNull { it.isChest }

        /** Without the chests and bags it would not be enough. */
        val needsFetch = need.missing == 0L && places.any { !it.isAtHand } &&
            places.filter { it.isAtHand }.sumOf { it.count } < need.wanted
        val where = places
            .sortedByDescending { needsFetch && !it.isAtHand }
            .joinToString("  ") { "${it.shelf?.at?.run { "Chest $x $y $z" } ?: it.name}: ${grouped(it.count)}" }
    }

    private val crafts = MissingIngredients(catalog, Owned::count)
    private val near = MissingIngredients(catalog) { id -> Owned.places(id).filter { it.isAtHand }.sumOf { it.count } }
    private val isForge = crafts.recipe(id)?.kind == Recipe.RecipeKind.FORGE
    private val scope = Scope("craft") { log.error("The craft helper did not hear about new items", it) }

    private val page = MenuPage(
        PageFoot(hasSpare = true),
        WIDTH..WIDTH,
        still = StillParts(top = { head() }, foot = { groups(rows(notes.map { text(it) }), flow(buttons())) }),
    ) { lines(parts) }

    private var parts = emptyList<Line>()
    private var notes = emptyList<String>()
    private var most = 0L

    /** What the forge takes. */
    private var coins = 0L
    private var needsHome = false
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
        parts = plan.parts.map(::line)
        coins = plan.coins
        most = near.most(id)
        val all = crafts.most(id)
        val fetch = parts.flatMap { it.all }.filter { it.needsFetch }
        needsHome = fetch.any { it.chest != null } && Boards.place.area != StorageContents.ISLAND
        val taken = Goals.all.filter { goal ->
            val used = plan.parts.firstOrNull { it.id == Goals.id(goal) } ?: return@filter false
            used.have - used.wanted < goal.amount
        }
        notes = buildList {
            add("${if (isForge) "The forge" else "Supercraft"} can finish ${grouped(most)} now.")
            if (all > most) {
                add("§eWith what is in your chests and bags it can finish ${grouped(all)}.")
            } else if (fetch.isNotEmpty()) {
                val from = fetch
                    .flatMap { it.places }
                    .filterNot { it.isAtHand }
                    .map { it.name }
                    .distinct()
                add("§eFetch ${fetch.joinToString { it.name }} first, from: ${from.joinToString()}.")
            }
            if (taken.isEmpty()) {
                add("§7Nothing here is needed for a goal of yours.")
            } else {
                add("§cThis takes from your goal: ${taken.joinToString()}")
            }
        }
        page.renew()
    }

    private fun line(need: Need): Line = Line(need, need.parts.map(::line))

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    override fun onClose() = minecraft.gui.setScreen(parent)

    private fun change(new: Long) {
        amount = new.coerceIn(1, MOST)
        Goals.looked = Goal(SkyItems.name(id), amount)
        read()
    }

    override fun Canvas.draw() = page.draw(this, this@CraftScreen)

    private fun StyledComponents.head(): Box {
        val purse = ScreenTextReader.purse?.let(::readNumber)
        val color = if (purse != null && purse < coins) "§c" else "§6"
        val price = if (coins > 0) " for $color${short(coins.toDouble())} coins" else ""
        val what = "§7${if (isForge) "Forge" else "Craft"} ${grouped(amount)}$price"
        val stack = SkyItems.stack(id)
        val says = if (coins > 0) told(row(what), exact(coins, "coins")) else row(what)
        val words = groups(row(RomanLevels.inNumbers(catalog.items[id]?.name ?: id)), says)
        return headline(
            bare(pictured(picture(stack), words), Press(itemTip(stack))),
            beside(
                button("-") { change(amount - 1) },
                wide(centred(row(grouped(amount))), NUMBER),
                button("+") { change(amount + 1) },
                button("Can craft: ${grouped(most)}") { change(most) },
            ),
        )
    }

    /** Where a thing lies stands below its line when one of them has no room for all of it. */
    private fun StyledComponents.lines(all: List<Line>): Box {
        if (all.isEmpty()) return rows()
        val counts = even(0, all.map { count(it) })
        val actions = even(0, all.map { action(it) })
        val places = even(0, all.map { row(where(it)) })
        val beside = all.indices.map { line(all[it], counts[it], places[it], actions[it]) }
        val below = all.indices.map {
            val line = line(all[it], counts[it], actions[it])
            if (all[it].where.isEmpty()) line else rows(line, text(where(all[it])).indented(gap().need))
        }
        return withParts(all, beside).or(withParts(all, below))
    }

    private fun StyledComponents.withParts(all: List<Line>, lines: List<Box>) = rows(
        all.zip(lines).flatMap { (line, box) ->
            val more = "§eFor ${grouped(line.need.missing)} more ${line.name}"
            val parts = if (line.parts.isEmpty()) null else rows(row(more), lines(line.parts)).indented(gap().need)
            listOfNotNull(box, parts)
        },
    )

    private fun where(line: Line) = "§7${line.where}"

    /** All of a line is as high as a picture, so it has one middle. The name has what the [values] leave. */
    private fun StyledComponents.line(line: Line, vararg values: Box): Box {
        val item = bare(pictured(picture(line.stack), row(line.name)), Press(itemTip(line.stack)))
        return plate(ends(item, beside(gap(), *values, gap = Space.APART)), around = Space.NEAR)
    }

    private fun StyledComponents.count(line: Line): Box {
        val need = line.need
        val color = if (need.missing > 0) {
            "§c"
        } else if (line.needsFetch) {
            "§6"
        } else {
            "§a"
        }
        val words = row("$color${short(need.have.toDouble())} / ${short(need.wanted.toDouble())}")
        return told(words, exact(need.have, need.wanted, line.name))
    }

    /** What you can do about it, or how much is missing. */
    private fun StyledComponents.action(line: Line): Box {
        val need = line.need
        val missing = short(need.missing.toDouble())
        val chest = line.chest?.shelf?.at
        return when {
            line.parts.isNotEmpty() -> {
                val more = button("Craft $missing more") {
                    minecraft.gui.setScreen(CraftScreen(catalog, need.id, need.missing, this@CraftScreen))
                }
                told(more, exact(need.missing, line.name))
            }

            line.needsFetch && chest != null -> {
                button("Mark the chest") {
                    Waypoints.mark("Chest", chest, StorageContents.ISLAND)
                    minecraft.gui.setScreen(null)
                }
            }

            else -> {
                if (need.missing > 0) {
                    told(row("§c$missing missing"), exact(need.missing, line.name))
                } else {
                    row("§aenough")
                }
            }
        }
    }

    private fun StyledComponents.wide(box: Box, wide: Int) = placed(wide, listOf(Placed(0, 0, wide, box)))

    private fun StyledComponents.buttons() = buildList {
        if (!isForge) add(button("Supercraft", isChosen = most > 0) { RecipePageOpener.open(id) })
        if (RecipePageOpener.hasButtons) add(button("Recipe book") { RecipePageOpener.openBook() })
        if (needsHome) add(button("Warp home for the chest") { Chats.send("/is") })
        val isGoal = Goals.find(SkyItems.name(id)) != null
        add(
            button(if (isGoal) "In your goals" else "Add to goals") {
                if (!isGoal) Goals.add(Goal(SkyItems.name(id), amount))
                read()
            },
        )
    }

    private companion object {
        /** All in pixels of the game. */
        const val WIDTH = 480
        const val NUMBER = 44
        const val MOST = 100_000L
    }
}
