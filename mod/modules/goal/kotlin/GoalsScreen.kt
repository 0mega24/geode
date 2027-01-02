package dev.omega24.geode.module.goal

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.GoalKind
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.InventoryChanges
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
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
import dev.omega24.geode.ui.components.exact
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.line
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

/**
 * All goals at the left and the chosen one at the right, or the steps to a new one. What you write on top is looked for,
 * and a click adds it.
 */
class GoalsScreen(private val parent: Screen?) :
    CanvasScreen("Goals"),
    CoversHud {
    private var chosen = ""

    /** What you took away last, and where it stood. */
    private var removed: Pair<Int, Goal>? = null
    private val search = box("Search") { page.restart() }
    private val amount = AmountField(box("Amount") { count() })
    private val goal get() = Goals.all.run { firstOrNull { it.item == chosen } ?: firstOrNull() }
    private val scope = Scope("goals") { log.error("The goals screen did not hear about a change", it) }
    private val details = GoalDetails(amount, ::choose, ::remove)
    private val steps: GoalSteps = GoalSteps(box("Name") { find() }, amount, details, ::moved, ::added)

    /** Without a goal there is nothing else to show. */
    private val shown get() = goal.takeIf { !steps.isOpen }
    private val page: MenuPage = MenuPage(
        widths = LIST..LIST,
        sides = Sides(right = SideCard(DETAILS..DETAILS, StillParts(top = { title() }), isFull = true) { side() }),
        still = StillParts(
            top = { groups(headline(row("Goals"), adds()), field(search, "Add goal, e.g. 80 Flawless Ruby")) },
        ),
        fit = PageFit(isFull = true),
    ) { if (search.value.isBlank()) goals() else hits() }

    private fun box(name: String, changed: (String) -> Unit) =
        EditBox(Minecraft.getInstance().font, 0, 0, LIST, 9, Component.literal(name)).apply {
            setBordered(false)
            setResponder(changed)
        }

    override fun init() {
        scope.stop()
        with(scope) {
            Goals.changed.listen { page.renew() }
            Session.changed.listen { page.renew() }
            InventoryChanges.changed.listen { page.renew() }
        }
        shown?.let(::choose)
    }

    override fun setInitialFocus() {
        focused = search
    }

    override fun removed() {
        scope.stop()
        super.removed()
    }

    override fun onClose() = minecraft.gui.setScreen(parent)

    override fun Canvas.draw() {
        page.draw(this, this@GoalsScreen)
        steps.isNew = false
    }

    private fun StyledComponents.adds() = button("Add", isChosen = shown == null, click = steps::open)

    private fun StyledComponents.title() =
        shown?.let { with(details) { title(it) } } ?: with(steps) { title() }

    private fun StyledComponents.side() = shown?.let { with(details) { all(it) } } ?: with(steps) { all() }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    private fun choose(new: Goal) {
        chosen = new.item
        steps.close()
        amount.show(new)
        page.renew()
    }

    /** Another step. What you write goes into its line, or into the one on top. Before the first one is the list, if any. */
    private fun moved() {
        if (!steps.isOpen && goal == null) return onClose()
        shown?.let(amount::show)
        focused = steps.box ?: search
        page.renew()
    }

    private fun find() {
        steps.find()
        page.renew()
    }

    /** What you write beside the goal. Anything that is no number for it changes nothing. */
    private fun count() {
        if (steps.goal != null) return page.renew()
        val old = goal ?: return
        val new = amount.read(old) ?: return
        if (new == old.amount) return
        Goals.change { all -> all.map { if (it == old) old.copy(amount = new, isReached = false) else it } }
    }

    /** A number that you did not write takes nothing from a goal that is there. */
    private fun add(new: Goal) {
        val old = Goals.find(new.item)
        if (old == null || hasNumber()) Goals.add(new)
        search.value = ""
        added(new)
        focused = amount.box.takeIf { new.kind != GoalKind.NOTE } ?: search
    }

    private fun added(new: Goal) {
        Goals.find(new.item)?.let(::choose)
        focused = search
    }

    private fun hasNumber() = (Goals.read(search.value)?.amount ?: 0) > 0

    private fun remove(goal: Goal) {
        removed = Goals.all.indexOf(goal) to goal
        Goals.remove(goal)
        this.goal?.let(::choose)
    }

    private fun undo(at: Int, goal: Goal) {
        removed = null
        Goals.change { all -> all.take(at) + goal + all.drop(at) }
        choose(goal)
    }

    private fun found(): List<Goal> {
        val typed = Goals.read(search.value) ?: return emptyList()

        fun goal(name: String, kind: GoalKind, amount: Long = typed.amount) =
            Goal(name, amount.takeIf { it > 0 } ?: Goals.start(name, kind))

        fun known(kind: GoalKind): List<Goal> {
            val asked = typed.takeIf { kind.find(it.item).isNotEmpty() } ?: Goals.numberLast(search.value) ?: typed
            return kind.find(asked.item).map { goal(it, kind, asked.amount) }.filter(Goals::canReach)
        }
        val items = items(typed.item).map { goal(it, GoalKind.ITEM) }.filter { it.kind == GoalKind.ITEM }
        val (many, few) = GoalKind.entries.partition { it in MANY }
        return few.flatMap(::known) + items + many.flatMap { known(it).take(MOST) } + Goal(search.value.trim(), 0)
    }

    private fun StyledComponents.hits() = rows(
        found().map { new ->
            line(picture(new), LineText("$new", note = new.kind.title), press = Press { add(new) })
        },
    )

    private fun StyledComponents.goals(): Box {
        val now = goal
        val undo = removed?.let { (at, goal) ->
            ends(row("§7Removed: §f$goal"), button("Undo") { undo(at, goal) })
        }
        val all = Goals.all.map { line(it, it == now) }.ifEmpty { listOf(text("§7You have no goals yet")) }
        return rows(listOfNotNull(undo) + all)
    }

    private fun StyledComponents.line(goal: Goal, isChosen: Boolean): Box {
        val have = Goals.have(goal)
        val value = when {
            goal.isReached -> "§aComplete"
            goal.kind == GoalKind.NOTE -> ""
            else -> "§f${have?.let { short(it.toDouble()) } ?: "?"}§7/${short(goal.amount.toDouble())}"
        }
        val exact = if (have == null || "/" !in value) "" else exact(have, goal.amount, goal.item)
        val state = when {
            isChosen -> MenuItemState.CHOSEN
            goal.isReached -> MenuItemState.DONE
            else -> null
        }
        val share = if (goal.kind == GoalKind.NOTE || goal.isReached) null else share(goal, have)
        return line(
            picture(goal),
            LineText(goal.item, value, share = share, exact = exact),
            state,
            Press { choose(goal) },
        )
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (!event.isConfirmation) return super.keyPressed(event)
        when {
            focused == search && search.value.isNotBlank() -> found().firstOrNull()?.let(::add)
            shown == null -> steps.next()
            focused == amount.box -> focused = null
            focused != search -> return super.keyPressed(event)
        }
        return true
    }

    private companion object {
        /** In pixels of the game. */
        const val LIST = 260
        const val DETAILS = 200

        /** They have the names of items and monsters in theirs, so they stand below the items. */
        val MANY = setOf(GoalKind.ESSENCE, GoalKind.TROPHY_FISH, GoalKind.BESTIARY, GoalKind.COLLECTION)
    }
}
